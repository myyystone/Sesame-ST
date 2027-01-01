package io.github.stone.sesame.model.base;

import java.util.concurrent.ConcurrentHashMap;

import io.github.stone.sesame.util.TimeUtil;

/**
 * 公共节流器（P19 · D55，照 F 3.9.7 TaskRateLimiter 移植，去掉 F 的 PerformanceMode 总开关）。
 *
 * <p>语义：
 * <ul>
 *   <li>{@link #await(String, long)}：距上一次同 key 调用至少间隔 {@code minIntervalMs} 才返回；
 *       首次调用不等待（只快不慢）。</li>
 *   <li>{@link #reportFailure(String, long)}：失败后把该 key 的最小间隔翻倍（上限 60s），
 *       避免对失败/风控接口保持原节奏空撞。</li>
 *   <li>{@link #reportSuccess(String)}：成功后复位退避。</li>
 *   <li>{@link #awaitIfBackoff(String, String)}：只在「接口退避态」或「当前模块被风控降速」时补足间隔
 *       （单次等待上限 15s），正常态零等待。给 RPC 桥统一入口用。</li>
 *   <li>{@link #reportModuleRisk(String, long)}：命中风控(1009)后给整个模块降速（当前模块的所有
 *       RPC 都按模块间隔放慢），5 分钟后自然过期。</li>
 * </ul>
 *
 * <p>与 F 的差异：F 的模块降速靠节流键的「模块前缀」，ST 的桥层节流键是 {@code rpc.<接口名>}、
 * 没有模块前缀，所以模块级降速按「当前任务线程的模块名」（{@code ModuleStats.currentModule()}）
 * 来匹配，由 {@code ThrottleFeedback.awaitBefore} 传入。
 *
 * <p>状态为进程内内存态，不落盘。
 */
public class TaskRateLimiter {

    private static final long DEFAULT_MIN_INTERVAL_MS = 1000L;
    private static final long MAX_INTERVAL_MS = 60_000L;
    /** RPC 桥统一退避的上限：按接口名记，一次抖动别把接口拖太久。 */
    private static final long MAX_RPC_BACKOFF_MS = 15_000L;
    /** 模块级降速的有效期：命中风控后 5 分钟内该模块整体放慢，过期自动恢复。 */
    private static final long MODULE_BACKOFF_WINDOW_MS = 5 * 60_000L;

    /** key -> 上一次放行时刻（毫秒） */
    private static final ConcurrentHashMap<String, Long> LAST_CALL = new ConcurrentHashMap<>();

    /** key -> 当前生效的最小间隔（失败退避后增大；无退避时为 null） */
    private static final ConcurrentHashMap<String, Long> BACKOFF_INTERVAL = new ConcurrentHashMap<>();

    /** 模块名 -> 模块级降速（命中风控 1009 后用） */
    private static final ConcurrentHashMap<String, ModuleBackoff> MODULE_BACKOFF = new ConcurrentHashMap<>();

    private static final class ModuleBackoff {
        final long intervalMs;
        final long untilMs;

        ModuleBackoff(long intervalMs, long untilMs) {
            this.intervalMs = intervalMs;
            this.untilMs = untilMs;
        }
    }

    private TaskRateLimiter() {
    }

    /** 保证两次同 key 调用之间的最小间隔；空闲时间已超过间隔则立即返回（只快不慢）。 */
    public static void await(String key, long minIntervalMs) {
        if (key == null || key.isEmpty()) {
            return;
        }
        long base = minIntervalMs > 0 ? minIntervalMs : DEFAULT_MIN_INTERVAL_MS;
        long now = System.currentTimeMillis();
        long effective = effectiveInterval(key, base, now);
        Long last = LAST_CALL.get(key);
        if (last != null) {
            long wait = last + effective - now;
            if (wait > 0) {
                TimeUtil.sleep(Math.min(wait, MAX_INTERVAL_MS));
            }
        }
        LAST_CALL.put(key, System.currentTimeMillis());
    }

    /** 该 key 当前是否处于失败退避态。 */
    public static boolean hasBackoff(String key) {
        return key != null && BACKOFF_INTERVAL.containsKey(key);
    }

    /** 仅当该 key 处于退避态时才补足间隔；正常态零等待。 */
    public static void awaitIfBackoff(String key) {
        awaitIfBackoff(key, null);
    }

    /**
     * 仅当该 key 处于退避态、或当前模块被风控降速时才补足间隔；正常态零等待。
     *
     * @param key       节流键（rpc.接口名）
     * @param moduleTag 当前模块名（ModuleStats.currentModule()），可为空
     */
    public static void awaitIfBackoff(String key, String moduleTag) {
        if (key == null || key.isEmpty()) {
            return;
        }
        long now = System.currentTimeMillis();
        Long backoff = BACKOFF_INTERVAL.get(key);
        long module = moduleInterval(moduleTag, now);
        long effective = Math.max(backoff == null ? 0L : backoff, module);
        if (effective <= 0L) {
            return;
        }
        Long last = LAST_CALL.get(key);
        if (last != null) {
            long wait = last + Math.min(effective, MAX_RPC_BACKOFF_MS) - now;
            if (wait > 0) {
                TimeUtil.sleep(wait);
            }
        }
        LAST_CALL.put(key, System.currentTimeMillis());
    }

    /** 成功后复位该 key 的退避。 */
    public static void reportSuccess(String key) {
        if (key != null) {
            BACKOFF_INTERVAL.remove(key);
        }
    }

    /** 失败后指数退避：该 key 的最小间隔翻倍（首次失败即为基础间隔的 2 倍），上限 60s。 */
    public static void reportFailure(String key, long baseIntervalMs) {
        if (key == null || key.isEmpty()) {
            return;
        }
        long base = baseIntervalMs > 0 ? baseIntervalMs : DEFAULT_MIN_INTERVAL_MS;
        BACKOFF_INTERVAL.merge(key, Math.min(base * 2, MAX_INTERVAL_MS),
                (old, v) -> Math.min(Math.max(old, 1L) * 2, MAX_INTERVAL_MS));
    }

    /** 清空指定 key 的节流状态。 */
    public static void reset(String key) {
        if (key == null) {
            return;
        }
        LAST_CALL.remove(key);
        BACKOFF_INTERVAL.remove(key);
    }

    /**
     * 模块命中风控(1009)后的整体降速：该模块接下来的 RPC 至少等待 min(interval, 15s)；
     * 重复命中继续翻倍（上限 60s），5 分钟后过期。
     */
    public static void reportModuleRisk(String moduleTag, long baseIntervalMs) {
        if (moduleTag == null || moduleTag.isEmpty()) {
            return;
        }
        long base = baseIntervalMs > 0 ? baseIntervalMs : DEFAULT_MIN_INTERVAL_MS;
        long now = System.currentTimeMillis();
        MODULE_BACKOFF.compute(moduleTag, (tag, old) -> {
            long next = old == null || old.untilMs <= now
                    ? Math.min(base * 2, MAX_INTERVAL_MS)
                    : Math.min(Math.max(old.intervalMs, 1L) * 2, MAX_INTERVAL_MS);
            return new ModuleBackoff(next, now + MODULE_BACKOFF_WINDOW_MS);
        });
    }

    /** 该模块当前是否处于风控降速期。 */
    public static boolean hasModuleBackoff(String moduleTag) {
        if (moduleTag == null || moduleTag.isEmpty()) {
            return false;
        }
        ModuleBackoff backoff = MODULE_BACKOFF.get(moduleTag);
        return backoff != null && backoff.untilMs > System.currentTimeMillis();
    }

    /** 键级退避与模块级降速取最大值；模块级已过期的不参与。 */
    private static long effectiveInterval(String key, long base, long now) {
        long keyInterval = BACKOFF_INTERVAL.getOrDefault(key, base);
        return Math.min(keyInterval, MAX_INTERVAL_MS);
    }

    private static long moduleInterval(String moduleTag, long now) {
        if (moduleTag == null || moduleTag.isEmpty()) {
            return 0L;
        }
        ModuleBackoff backoff = MODULE_BACKOFF.get(moduleTag);
        if (backoff == null || backoff.untilMs <= now) {
            return 0L;
        }
        return backoff.intervalMs;
    }
}
