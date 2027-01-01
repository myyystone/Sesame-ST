package io.github.stone.sesame.model.task.antForest;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import io.github.stone.sesame.data.Model;
import io.github.stone.sesame.data.modelFieldExt.BooleanModelField;
import io.github.stone.sesame.data.modelFieldExt.SelectModelField;
import io.github.stone.sesame.data.task.ModelTask;
import io.github.stone.sesame.util.Log;
import io.github.stone.sesame.util.Status;

/**
 * 蚂蚁森林 | 活力值 12 点整点秒杀（三源移植 P2 / D33，按 F 3.9.1 ForestVitalitySecKill 精简移植）。
 *
 * <p>流程：11:59 校时 → 11:59:40 强刷 5 类商品清单并重建候选 → 11:59:55 轻量请求焐热通道
 * → 12:00 起按 0/150/300/500/800/1200/1800/2500/4000/7000ms 连打 10 枪 → 30/60/120/180/300 秒补抢；
 * 窗口（整点后 5 分钟）内进程才启动的补一枪；窗口末次结束后重排次日。</p>
 *
 * <p>候选：只来自「活力值丨秒杀列表」的勾选，且必须在<b>本账号</b>商品清单（skuInfo）里有 spuId，
 * 找不到的跳过并只记一次日志、不发请求（F 原版做法）。</p>
 *
 * <p>结果分级：成功 / 已兑换过 / 未开始 / 系统繁忙 / 已抢光 / 达上限或已结束 / 活力值不足 / 风控 / 终态 / 未知。
 * 风控立即停本整点；已抢光/达上限/已兑换/活力值不足/终态写当日停抢标记（次日恢复）；
 * 未开始/繁忙/未知下一枪继续。单轮最多 250 次请求、单商品每整点最多 20 枪、连续异常 30 次熔断。</p>
 */
public final class ForestVitalitySecKill {

    private static final String TAG = "ForestVitalitySecKill";

    /** 子任务分组：与森林主流程一致，复用 ModelTask 调度。 */
    private static final String CHILD_GROUP = "antForest";
    /** 每天开抢整点：中午 12 点。 */
    static final int SECKILL_HOUR = 12;
    /** 预热提前量：整点前 20 秒强刷商品清单、重建候选。 */
    static final long PREWARM_MS = 20_000L;
    /** 校时提前量：整点前 60 秒开始采样（校时结果 60 秒过期，刚好覆盖到整点）。 */
    static final long CLOCK_EARLY_MS = 60_000L;
    /** 通道预热提前量：整点前 5 秒发一次轻量请求。 */
    static final long HOT_MS = 5_000L;
    /** 到点后的密集连打偏移：首枪踩整点，随后毫秒级补枪。 */
    static final long[] BURST_OFFSETS_MS = {
            0L, 150L, 300L, 500L, 800L, 1_200L, 1_800L, 2_500L, 4_000L, 7_000L
    };
    /** 密集连打之后的稀疏补抢，直到 5 分钟窗口结束。 */
    static final long[] LATE_OFFSETS_MS = {
            30_000L, 60_000L, 120_000L, 180_000L, 300_000L
    };
    /** 补抢窗口：整点后 5 分钟内仍可补枪。 */
    static final long RETRY_WINDOW_MS = 300_000L;
    /** 首枪并发件数：勾选靠前的几件同时发，省掉串行排队的几百毫秒。 */
    static final int FIRST_SHOT_PARALLEL = 5;
    /** 单轮（一个整点）最多请求次数。 */
    static final int MAX_ROUND_REQUESTS = 250;
    /** 单个商品一个整点最多尝试次数。 */
    static final int MAX_ATTEMPTS_PER_SKU = 20;
    /** 连续异常熔断阈值（只在请求异常/无响应时累加，业务失败不计入）。 */
    static final int MAX_CONSECUTIVE_FAILURES = 30;
    /** 当日不再抢的持久化标记前缀（已抢光/达上限/已兑换/活力值不足/终态）。 */
    private static final String FLAG_SECKILL_END = "forest::secKillEnd::";
    /** 校时结果有效期。 */
    private static final long CLOCK_TTL_MS = 60_000L;
    /** 偏差绝对值上限，超过视为解析到错误字段，整批作废。 */
    private static final long MAX_ABS_OFFSET_MS = 120_000L;
    /** 北京时间（业务时区）。 */
    private static final TimeZone BUSINESS_TZ = TimeZone.getTimeZone("Asia/Shanghai");

    private static volatile String roundKey = "";
    private static volatile long roundTarget = 0L;
    /** 命中风控的本轮目标整点：本轮不再发请求。 */
    private static volatile long riskTarget = -1L;
    private static volatile long serverOffsetMs = 0L;
    private static volatile boolean serverOffsetKnown = false;
    private static volatile long serverOffsetSyncedAt = 0L;
    private static final List<String> candidates = new java.util.concurrent.CopyOnWriteArrayList<>();
    private static volatile String deadDayKey = "";
    private static final Set<String> deadSkus = Collections.synchronizedSet(new HashSet<>());
    private static final Set<String> roundSuccess = Collections.synchronizedSet(new HashSet<>());
    private static volatile boolean emptyLogged = false;
    private static final Set<String> missingLogged = Collections.synchronizedSet(new HashSet<>());
    private static volatile long lastScheduleAt = 0L;
    private static volatile long lastScheduleTarget = 0L;

    private static final AtomicInteger roundRequests = new AtomicInteger(0);
    private static final AtomicInteger consecutiveFailures = new AtomicInteger(0);
    private static final Map<String, Integer> skuAttempts = new ConcurrentHashMap<>();
    private static volatile boolean roundStopped = false;

    private static final AtomicInteger THREAD_SEQ = new AtomicInteger(1);
    private static volatile ExecutorService POOL;

    private ForestVitalitySecKill() {
    }

    /** 兑换响应分级（与常规活力值兑换分开口径：秒杀未开始/已抢光等语义不同）。 */
    enum Outcome {
        SUCCESS, ALREADY_DONE, NOT_STARTED, BUSY, SOLD_OUT, LIMIT, INSUFFICIENT, RISK, TERMINAL, UNKNOWN
    }

    /* ==================== 调度入口 ==================== */

    /** 模型启动 / 重载 / 切号后补排（ModelTask.stopTask 会清空模型下全部子任务）。 */
    public static void rearm() {
        try {
            AntForestV2 model = Model.getModel(AntForestV2.class);
            if (model == null || !isEnabled(model)) {
                return;
            }
            lastScheduleTarget = 0L;
            lastScheduleAt = 0L;
            scheduleIfNeeded(model);
        } catch (Throwable t) {
            Log.err(TAG, "rearm err:", t);
        }
    }

    /**
     * 森林每轮入口调用：开启时按最近一个 12:00 排预热、校时、连打与补枪。
     * <p>整点前 25 秒到整点后 5 分钟的窗口内不重排（避免打断已排好的连打/补枪）；
     * 其余时间每轮重排一次，子任务同 id 会被替换，顺带修正深度休眠后定时器漂移。</p>
     */
    public static void scheduleIfNeeded(AntForestV2 model) {
        try {
            if (model == null || !isEnabled(model)) {
                return;
            }
            long now = System.currentTimeMillis();
            long target = nextNoonMillis(now);
            if (now >= target - PREWARM_MS - 5_000L && now <= target + RETRY_WINDOW_MS + 5_000L) {
                return;
            }
            if (target == lastScheduleTarget && now - lastScheduleAt < 30_000L) {
                return;
            }
            schedule(model, target, now);
        } catch (Throwable t) {
            Log.err(TAG, "scheduleIfNeeded err:", t);
        }
    }

    private static boolean isEnabled(AntForestV2 model) {
        BooleanModelField field = model.getVitalitySecKill();
        return field != null && Boolean.TRUE.equals(field.getValue());
    }

    private static boolean isEnabledNow() {
        AntForestV2 model = Model.getModel(AntForestV2.class);
        return model != null && isEnabled(model);
    }

    /** 最近一个整点（中午 12:00，北京时间）；仍在 5 分钟补抢窗口内返回今天的 12:00，完全过窗后滚到明天。 */
    static long nextNoonMillis(long nowMillis) {
        Calendar c = Calendar.getInstance(BUSINESS_TZ);
        c.setTimeInMillis(nowMillis);
        c.set(Calendar.HOUR_OF_DAY, SECKILL_HOUR);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        long t = c.getTimeInMillis();
        if (t + RETRY_WINDOW_MS + 5_000L < nowMillis) {
            c.add(Calendar.DAY_OF_YEAR, 1);
            t = c.getTimeInMillis();
        }
        return t;
    }

    private static void schedule(AntForestV2 model, long target, long now) {
        int scheduled = 0;
        long prewarmAt = target - PREWARM_MS;
        if (prewarmAt > now && model.addChildTask(new ModelTask.ChildModelTask(
                "ForestVitalityWarm_" + target, CHILD_GROUP,
                () -> prewarm(target), prewarmAt))) {
            scheduled++;
        }
        long clockAt = target - CLOCK_EARLY_MS;
        if (clockAt > now && model.addChildTask(new ModelTask.ChildModelTask(
                "ForestVitalityClock_" + target, CHILD_GROUP,
                ForestVitalitySecKill::calibrateClock, clockAt))) {
            scheduled++;
        }
        long hotAt = target - HOT_MS;
        if (hotAt > now && model.addChildTask(new ModelTask.ChildModelTask(
                "ForestVitalityHot_" + target, CHILD_GROUP,
                () -> hotChannel(target), hotAt))) {
            scheduled++;
        }
        // P19（D56）：整点前 30 秒拿短时唤醒锁（3 分钟上限）；之后每枪续锁，窗口结束才放
        long wakeAt = target - 30_000L;
        if (wakeAt > now && model.addChildTask(new ModelTask.ChildModelTask(
                "ForestVitalityWake_" + target, CHILD_GROUP,
                () -> io.github.stone.sesame.util.TaskWakeLock.hold("forestSecKill", 180_000L), wakeAt))) {
            scheduled++;
        }
        for (long offset : BURST_OFFSETS_MS) {
            if (scheduleShot(model, target, offset, now)) {
                scheduled++;
            }
        }
        for (long offset : LATE_OFFSETS_MS) {
            if (scheduleShot(model, target, offset, now)) {
                scheduled++;
            }
        }
        long lateBy = now - target;
        if (lateBy > 0 && lateBy < RETRY_WINDOW_MS && model.addChildTask(new ModelTask.ChildModelTask(
                "ForestVitalityShot_" + target + "_resume", CHILD_GROUP,
                () -> executeShot(target, lateBy), 0L))) {
            scheduled++;
            Log.i(TAG, "活力值秒杀已过整点 " + (lateBy / 1000) + "s，立即补一枪");
        }
        if (scheduled > 0) {
            lastScheduleTarget = target;
            lastScheduleAt = now;
            Log.i(TAG, "已调度活力值秒杀 12:00（" + Math.max(0, target - now) / 1000
                    + "s 后，预热1次+连打" + BURST_OFFSETS_MS.length
                    + "次+补抢" + LATE_OFFSETS_MS.length + "次）");
        }
    }

    private static boolean scheduleShot(AntForestV2 model, long target, long offset, long now) {
        long execTime = target + offset;
        if (execTime < now) {
            return false;
        }
        return model.addChildTask(new ModelTask.ChildModelTask(
                "ForestVitalityShot_" + target + "_" + offset, CHILD_GROUP,
                () -> executeShot(target, offset), execTime));
    }

    /** 本轮秒杀计数只在一个整点内重置；同一整点的多档补枪共用轮内计数。 */
    private static void beginSecKillRound(long target) {
        String key = todayKey(target) + "#" + SECKILL_HOUR;
        if (!key.equals(roundKey)) {
            roundKey = key;
            roundTarget = target;
            riskTarget = -1L;
            roundStopped = false;
            roundRequests.set(0);
            consecutiveFailures.set(0);
            skuAttempts.clear();
            emptyLogged = false;
            missingLogged.clear();
            roundSuccess.clear();
            resetDeadIfNewDay(target);
        }
    }

    private static String todayKey(long millis) {
        Calendar c = Calendar.getInstance(BUSINESS_TZ);
        c.setTimeInMillis(millis);
        return c.get(Calendar.YEAR) + "-" + (c.get(Calendar.MONTH) + 1) + "-" + c.get(Calendar.DAY_OF_MONTH);
    }

    private static void resetDeadIfNewDay(long target) {
        String day = todayKey(target);
        if (!day.equals(deadDayKey)) {
            deadDayKey = day;
            deadSkus.clear();
        }
    }

    private static boolean isStopped() {
        return roundStopped;
    }

    /* ==================== 候选 / 预热 / 校时 / 通道预热 ==================== */

    /** 读取勾选列表（保持勾选顺序、去重去空）。 */
    static List<String> orderedSkus(Set<String> selected) {
        List<String> list = new ArrayList<>();
        if (selected == null) {
            return list;
        }
        for (String s : selected) {
            if (s == null) {
                continue;
            }
            String id = s.trim();
            if (!id.isEmpty() && !list.contains(id)) {
                list.add(id);
            }
        }
        return list;
    }

    private static List<String> selectedSkus() {
        try {
            AntForestV2 model = Model.getModel(AntForestV2.class);
            if (model == null || model.getVitality_SecKillList() == null) {
                return new ArrayList<>();
            }
            return orderedSkus(model.getVitality_SecKillList().getValue());
        } catch (Throwable t) {
            return new ArrayList<>();
        }
    }

    /** 整点前预热：校时（如未校）→ 强刷 5 类商品清单 → 按勾选顺序重建候选并写一条计划日志。 */
    private static void prewarm(long target) {
        try {
            if (!isEnabledNow()) {
                return;
            }
            beginSecKillRound(target);
            List<String> selected = selectedSkus();
            if (selected.isEmpty()) {
                emptyLogged = true;
                Log.record("活力值秒杀[12点]预热：未勾选商品（配置-森林-「活力值丨秒杀列表」），整点不发起兑换");
                return;
            }
            if (!serverOffsetKnown || expired(serverOffsetSyncedAt, System.currentTimeMillis())) {
                calibrateClock();
            }
            AntForestV2 model = Model.getModel(AntForestV2.class);
            boolean refreshed = model != null && model.refreshSkuInfoForSecKill();
            buildCandidates(selected, true);
            Log.record("活力值秒杀[12点]预热完成#候选" + candidates.size() + "件"
                    + (refreshed ? "" : "#商品清单刷新失败，沿用旧缓存")
                    + "#已校时" + (serverOffsetKnown ? serverOffsetMs + "ms" : "未取到服务端时间"));
            Log.i(TAG, "距整点 " + Math.max(0, target - System.currentTimeMillis()) + "ms");
        } catch (Throwable t) {
            Log.err(TAG, "prewarm err:", t);
        }
    }

    /** 整点前 5 秒：发一次轻量查询焐热连接，并用最新配置/缓存重建候选（防用户刚改勾选）。 */
    private static void hotChannel(long target) {
        try {
            if (!isEnabledNow()) {
                return;
            }
            beginSecKillRound(target);
            long t0 = System.currentTimeMillis();
            parse(AntForestRpcCall.queryVitalityStoreIndex());
            long rtt = System.currentTimeMillis() - t0;
            List<String> selected = selectedSkus();
            if (!selected.isEmpty()) {
                buildCandidates(selected, false);
            }
            Log.i(TAG, "通道预热完成 rtt=" + rtt + "ms 候选" + candidates.size() + "件");
        } catch (Throwable t) {
            Log.err(TAG, "hotChannel err:", t);
        }
    }

    private static void buildCandidates(List<String> selected, boolean logPlan) {
        candidates.clear();
        AntForestV2 model = Model.getModel(AntForestV2.class);
        Map<String, JSONObject> skuMap = model == null ? null : model.getSkuInfoMap();
        for (String skuId : selected) {
            JSONObject sku = skuMap == null ? null : skuMap.get(skuId);
            if (sku == null || sku.optString("spuId").isEmpty()) {
                if (missingLogged.add(skuId)) {
                    Log.i(TAG, "活力值秒杀：本账号清单没有商品[" + skuId + "]（或缺少 spuId），已跳过");
                }
                continue;
            }
            candidates.add(skuId);
        }
        if (logPlan && !candidates.isEmpty()) {
            StringBuilder plan = new StringBuilder("活力值秒杀[12点]候选顺序：");
            for (int i = 0; i < candidates.size(); i++) {
                String skuId = candidates.get(i);
                JSONObject sku = skuMap == null ? null : skuMap.get(skuId);
                String name = sku == null ? skuId : sku.optString("skuName", skuId);
                plan.append(i == 0 ? "" : " → ").append(i + 1).append('.').append(name);
            }
            Log.record(plan.toString());
        }
    }

    /** 用主页查询的 now 采样服务端时间，采用多点中位数降低 RTT 抖动误差。 */
    private static void calibrateClock() {
        try {
            if (!isEnabledNow()) {
                return;
            }
            List<long[]> samples = new ArrayList<>(3);
            for (int i = 0; i < 3; i++) {
                long t0 = System.currentTimeMillis();
                JSONObject jo = parse(AntForestRpcCall.queryHomePage());
                long t1 = System.currentTimeMillis();
                if (jo == null) {
                    continue;
                }
                long server = jo.optLong("now", 0L);
                if (server <= 0) {
                    server = jo.optLong("serverTime", 0L);
                }
                if (server <= 0) {
                    continue;
                }
                if (server < 100_000_000_000L) {
                    server *= 1000L;
                }
                samples.add(new long[]{t0, server, t1});
                if (isStopped()) {
                    break;
                }
            }
            long offset = medianOffset(samples);
            if (offset == Long.MIN_VALUE) {
                return;
            }
            serverOffsetMs = offset;
            serverOffsetKnown = true;
            serverOffsetSyncedAt = System.currentTimeMillis();
            Log.i(TAG, "时钟校准 offset=" + offset + "ms 样本=" + samples.size());
        } catch (Throwable t) {
            Log.err(TAG, "calibrateClock err:", t);
        }
    }

    /** 多点采样取中位数：丢弃无效样本，按 RTT 升序取前 5 个，取偏差中位数；无有效样本返回 Long.MIN_VALUE。 */
    private static long medianOffset(List<long[]> samples) {
        if (samples == null || samples.isEmpty()) {
            return Long.MIN_VALUE;
        }
        List<long[]> valid = new ArrayList<>();
        for (long[] s : samples) {
            if (s == null || s.length < 3 || s[2] < s[0]) {
                continue;
            }
            long offset = s[1] - (s[0] + s[2]) / 2L;
            if (Math.abs(offset) > MAX_ABS_OFFSET_MS) {
                continue;
            }
            valid.add(s);
        }
        if (valid.isEmpty()) {
            return Long.MIN_VALUE;
        }
        Collections.sort(valid, (a, b) -> Long.compare(a[2] - a[0], b[2] - b[0]));
        int n = Math.min(5, valid.size());
        long[] offsets = new long[n];
        for (int i = 0; i < n; i++) {
            long[] s = valid.get(i);
            offsets[i] = s[1] - (s[0] + s[2]) / 2L;
        }
        Arrays.sort(offsets);
        if ((n & 1) == 1) {
            return offsets[n / 2];
        }
        return (offsets[n / 2 - 1] + offsets[n / 2]) / 2L;
    }

    private static boolean expired(long syncedAt, long nowMillis) {
        return syncedAt <= 0L || nowMillis - syncedAt >= CLOCK_TTL_MS;
    }

    /** 服务端目标时刻 → 本机应触发时刻（校时有效且未过期才叠加偏差）。 */
    private static long localFireMillis(long serverTargetMillis) {
        if (!serverOffsetKnown || expired(serverOffsetSyncedAt, System.currentTimeMillis())) {
            return serverTargetMillis;
        }
        return serverTargetMillis - serverOffsetMs;
    }

    /* ==================== 到点连打 ==================== */

    private static void executeShot(long target, long offset) {
        try {
            AntForestV2 model = Model.getModel(AntForestV2.class);
            if (model != null && !isEnabled(model)) {
                return;
            }
            // P19（D56）：每枪续一次唤醒锁（3 分钟上限），窗口结束才放（放在开关检查之后，关了就不拿锁）
            io.github.stone.sesame.util.TaskWakeLock.hold("forestSecKill", 180_000L);
            beginSecKillRound(target);
            // 服务端按自己的整点放库存：本机快/慢多少就整体挪多少
            long fireLocal = localFireMillis(target + offset);
            spinUntil(fireLocal);
            long delta = System.currentTimeMillis() - fireLocal;
            Log.i(TAG, "活力值秒杀触达+" + offset + "ms#实际偏差" + delta + "ms"
                    + (serverOffsetKnown ? "#已校时" + serverOffsetMs + "ms" : "#未校时"));
            burst(target, offset);
        } catch (Throwable t) {
            Log.err(TAG, "executeShot err:", t);
        } finally {
            // 仅窗口末次尝试滚动到下一轮，避免同一整点的多次尝试各排一遍下一轮
            if (offset >= RETRY_WINDOW_MS) {
                rescheduleNextDay(target);
                // P19（D56）：窗口结束（末次补枪）归还唤醒锁
                try {
                    io.github.stone.sesame.util.TaskWakeLock.release();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    /** 最后几十毫秒用自旋对齐，避免 Thread.sleep 的毫秒抖动错过库存。 */
    private static void spinUntil(long targetMillis) {
        long remain = targetMillis - System.currentTimeMillis();
        if (remain <= 0) {
            return;
        }
        if (remain > 25) {
            try {
                Thread.sleep(remain - 20);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        while (System.currentTimeMillis() < targetMillis) {
            Thread.yield();
        }
    }

    private static void burst(long target, long offset) {
        try {
            boolean finalPass = offset >= RETRY_WINDOW_MS;
            if (riskTarget == target || isStopped()) {
                return;
            }
            if (candidates.isEmpty()) {
                List<String> selected = selectedSkus();
                if (!selected.isEmpty()) {
                    buildCandidates(selected, false);
                }
            }
            if (candidates.isEmpty()) {
                if (!emptyLogged) {
                    emptyLogged = true;
                    Log.record("活力值秒杀[12点]#没有可抢商品（先在「活力值丨兑换权益」刷新清单，再到「活力值丨秒杀列表」勾选）");
                }
                return;
            }
            long startedAt = System.currentTimeMillis();
            int done = 0;
            int skipped = 0;
            Map<String, Integer> reasons = new LinkedHashMap<>();
            AntForestV2 model = Model.getModel(AntForestV2.class);
            Map<String, JSONObject> skuMap = model == null ? null : model.getSkuInfoMap();
            List<String> todo = new ArrayList<>();
            for (String skuId : candidates) {
                if (isSettledToday(skuId)) {
                    skipped++;
                    continue;
                }
                JSONObject sku = skuMap == null ? null : skuMap.get(skuId);
                if (sku == null || sku.optString("spuId").isEmpty()) {
                    skipped++;
                    continue;
                }
                todo.add(skuId);
            }
            Set<String> attempted = new HashSet<>();
            if (offset == 0 && todo.size() > 1 && !isStopped()) {
                done += firstShotParallel(target, todo, reasons, attempted);
            }
            for (String skuId : todo) {
                if (riskTarget == target || isStopped()) {
                    break;
                }
                if (attempted.contains(skuId)) {
                    continue;
                }
                if (isSettledToday(skuId)) {
                    continue;
                }
                if (attempt(target, skuId, reasons)) {
                    done++;
                }
            }
            Log.i(TAG, "活力值秒杀+" + offset + "ms：候选" + todo.size() + "件，成功" + done
                    + "件，跳过" + skipped + "件，耗时" + (System.currentTimeMillis() - startedAt) + "ms"
                    + (riskTarget == target ? "（命中风控，本整点停止尝试）"
                    : isStopped() ? "（本轮已熔断：请求异常过多）" : ""));
            if (finalPass) {
                int pending = 0;
                for (String skuId : candidates) {
                    if (!isSettledToday(skuId)) {
                        pending++;
                    }
                }
                Log.other("活力值秒杀[12点]结束：本轮成功" + roundSuccess.size() + "件（本枪" + done
                        + "件），本日已停抢" + deadSkus.size() + "件，仍在售未抢到" + pending + "件"
                        + (reasons.isEmpty() ? "" : "#未中原因" + describeReasons(reasons)));
            }
        } catch (Throwable t) {
            Log.err(TAG, "burst err:", t);
        }
    }

    /** 首枪并发：勾选靠前的几件同时发，最多等 2.5 秒；后续档位走串行补枪。 */
    private static int firstShotParallel(long target, List<String> todo,
                                         Map<String, Integer> reasons, Set<String> attempted) {
        List<String> heads = new ArrayList<>();
        for (String skuId : todo) {
            heads.add(skuId);
            if (heads.size() >= FIRST_SHOT_PARALLEL) {
                break;
            }
        }
        int n = heads.size();
        if (n <= 1) {
            return 0;
        }
        AtomicInteger ok = new AtomicInteger();
        Map<String, Integer> syncReasons = Collections.synchronizedMap(reasons);
        Set<String> syncAttempted = Collections.synchronizedSet(attempted);
        AntForestV2 model = Model.getModel(AntForestV2.class);
        Map<String, JSONObject> skuMap = model == null ? null : model.getSkuInfoMap();
        List<Runnable> tasks = new ArrayList<>(n);
        StringBuilder names = new StringBuilder();
        for (String skuId : heads) {
            JSONObject sku = skuMap == null ? null : skuMap.get(skuId);
            String name = sku == null ? skuId : sku.optString("skuName", skuId);
            names.append(names.length() == 0 ? "" : "、").append(name);
            syncAttempted.add(skuId);
            tasks.add(() -> {
                if (attempt(target, skuId, syncReasons)) {
                    ok.incrementAndGet();
                }
            });
        }
        runAndWait(tasks, 2_500L);
        Log.i(TAG, "首枪并发" + n + "件（" + names + "），成功" + ok.get());
        return ok.get();
    }

    /** 固定 5 线程的小线程池，提交若干任务最多等 timeoutMs。 */
    private static void runAndWait(List<Runnable> tasks, long timeoutMs) {
        if (tasks == null || tasks.isEmpty()) {
            return;
        }
        CountDownLatch latch = new CountDownLatch(tasks.size());
        ExecutorService executor = pool();
        for (Runnable task : tasks) {
            executor.execute(() -> {
                try {
                    if (task != null) {
                        task.run();
                    }
                } catch (Throwable ignored) {
                } finally {
                    latch.countDown();
                }
            });
        }
        try {
            latch.await(timeoutMs, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static synchronized ExecutorService pool() {
        if (POOL == null || POOL.isShutdown()) {
            POOL = Executors.newFixedThreadPool(FIRST_SHOT_PARALLEL, runnable -> {
                Thread t = new Thread(runnable, "Sesame-SecKill-" + THREAD_SEQ.getAndIncrement());
                t.setDaemon(true);
                return t;
            });
        }
        return POOL;
    }

    /** 单件兑换一次；返回是否抢到。 */
    private static boolean attempt(long target, String skuId, Map<String, Integer> reasons) {
        try {
            if (riskTarget == target || isStopped()) {
                return false;
            }
            AntForestV2 model = Model.getModel(AntForestV2.class);
            Map<String, JSONObject> skuMap = model == null ? null : model.getSkuInfoMap();
            JSONObject sku = skuMap == null ? null : skuMap.get(skuId);
            if (sku == null) {
                return false;
            }
            String spuId = sku.optString("spuId");
            String name = sku.optString("skuName", skuId);
            if (spuId.isEmpty()) {
                return false;
            }
            if (consecutiveFailures.get() >= MAX_CONSECUTIVE_FAILURES) {
                roundStopped = true;
                return false;
            }
            synchronized (skuAttempts) {
                int used = skuAttempts.containsKey(skuId) ? skuAttempts.get(skuId) : 0;
                if (used >= MAX_ATTEMPTS_PER_SKU) {
                    return false;
                }
                skuAttempts.put(skuId, used + 1);
            }
            if (roundRequests.incrementAndGet() > MAX_ROUND_REQUESTS) {
                roundStopped = true;
                return false;
            }
            long t0 = System.currentTimeMillis();
            String raw;
            try {
                raw = AntForestRpcCall.exchangeBenefitUngated(spuId, skuId);
            } catch (Throwable t) {
                consecutiveFailures.incrementAndGet();
                Log.i(TAG, "活力值秒杀[" + name + "]请求异常：" + t.getClass().getSimpleName());
                return false;
            }
            long cost = System.currentTimeMillis() - t0;
            JSONObject jo = parse(raw);
            if (jo == null) {
                consecutiveFailures.incrementAndGet();
                Log.i(TAG, "活力值秒杀[" + name + "]无响应 " + cost + "ms");
                return false;
            }
            consecutiveFailures.set(0);
            Outcome outcome = classifyExchange(jo);
            switch (outcome) {
                case SUCCESS: {
                    Status.vitalityExchangeBenefitToday(skuId);
                    roundSuccess.add(skuId);
                    int count = Status.getVitalityExchangeBenefitCountToday(skuId);
                    Log.forest("活力值秒杀🎯[" + name + "]#第" + count + "次#用时" + cost + "ms");
                    return true;
                }
                case ALREADY_DONE:
                    markDead(skuId);
                    addReason(reasons, "已兑换过");
                    Log.other("活力值秒杀[" + name + "]#今日已兑换过，本日不再抢");
                    return false;
                case NOT_STARTED:
                    addReason(reasons, "秒杀未开始");
                    Log.i(TAG, "活力值秒杀[" + name + "]秒杀未开始，等下一枪 " + cost + "ms");
                    return false;
                case BUSY:
                    addReason(reasons, "系统繁忙");
                    Log.i(TAG, "活力值秒杀[" + name + "]系统繁忙，等下一枪 " + cost + "ms");
                    return false;
                case SOLD_OUT:
                    markDead(skuId);
                    addReason(reasons, "已抢光/库存不足");
                    Log.other("活力值秒杀[" + name + "]#已抢光或库存不足，本日不再抢");
                    return false;
                case LIMIT:
                    markDead(skuId);
                    addReason(reasons, "达上限/已结束");
                    Log.other("活力值秒杀[" + name + "]#" + reasonText(jo, "达上限或已结束") + "，本日不再抢");
                    return false;
                case INSUFFICIENT:
                    markDead(skuId);
                    addReason(reasons, "活力值不足");
                    Log.record("活力值秒杀[" + name + "]#活力值不足，跳过");
                    return false;
                case RISK:
                    riskTarget = target;
                    addReason(reasons, "风控");
                    Log.record("活力值秒杀[12点]#命中风控验证，本整点停止尝试");
                    return false;
                case TERMINAL:
                    markDead(skuId);
                    addReason(reasons, "终态失败");
                    Log.other("活力值秒杀[" + name + "]#" + reasonText(jo, "终态失败") + "，本日不再抢");
                    return false;
                case UNKNOWN:
                default:
                    addReason(reasons, "未知结果");
                    Log.i(TAG, "活力值秒杀[" + name + "]未抢到 " + cost + "ms " + reasonText(jo, ""));
                    return false;
            }
        } catch (Throwable t) {
            Log.err(TAG, "attempt err:", t);
            return false;
        }
    }

    private static void addReason(Map<String, Integer> reasons, String text) {
        Integer c = reasons.get(text);
        reasons.put(text, c == null ? 1 : c + 1);
    }

    private static String describeReasons(Map<String, Integer> reasons) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, Integer> e : reasons.entrySet()) {
            if (sb.length() > 0) {
                sb.append('；');
            }
            sb.append(e.getKey()).append('×').append(e.getValue());
        }
        return sb.toString();
    }

    /** 是否今日已结束（成功过 / 已判无货下架 / 已写当日停抢标记）。 */
    private static boolean isSettledToday(String skuId) {
        return Status.getVitalityExchangeBenefitCountToday(skuId) > 0
                || deadSkus.contains(skuId)
                || Boolean.TRUE.equals(Status.hasFlagToday(FLAG_SECKILL_END + skuId));
    }

    private static void markDead(String skuId) {
        deadSkus.add(skuId);
        Status.flagToday(FLAG_SECKILL_END + skuId);
    }

    /* ==================== 秒杀响应分级（照 F 3.9.1 关键词表） ==================== */

    /**
     * 顺序：风控 > 成功/幂等 > 未开始 > 活力值不足 > 抢光/库存 > 达上限/已结束 > 繁忙 > 终态 > 未知。
     * 「未开始」优先于其它失败：整点前后服务端可能回「秒杀未开始」，此时下一枪还有机会。
     */
    static Outcome classifyExchange(JSONObject jo) {
        if (jo == null) {
            return Outcome.UNKNOWN;
        }
        if (isExchangeOk(jo)) {
            return Outcome.SUCCESS;
        }
        String text = textOf(jo);
        String lower = text.toLowerCase(Locale.ROOT);
        if (text.contains("1009") || text.contains("人气太旺") || text.contains("验证后继续")
                || text.contains("风控") || text.contains("安全验证") || text.contains("操作频繁")
                || text.contains("操作过于频繁") || text.contains("风险操作") || text.contains("账号异常")
                || text.contains("CAPTCHA") || text.contains("封禁") || text.contains("CHEATING")) {
            // v21233：风控计数改由 RPC 桥对每条响应统一记一次，这里不再重复计数
            // P19（D55）：自己判出的风控（1009 等）也触发“当前模块降速 5 分钟”（只降速、不改行为）
            try {
                io.github.stone.sesame.model.base.TaskRateLimiter.reportModuleRisk(
                        io.github.stone.sesame.util.ModuleStats.currentModule(), 1000L);
            } catch (Throwable ignored) {
            }
            return Outcome.RISK;
        }
        if (text.contains("秒杀未开始") || text.contains("尚未开始") || text.contains("还未开始")
                || text.contains("还没开始") || text.contains("活动未开始") || text.contains("未开始")
                || lower.contains("not start")) {
            return Outcome.NOT_STARTED;
        }
        if (text.contains("已兑换") || text.contains("已经兑换") || text.contains("重复兑换")
                || text.contains("已参与")) {
            return Outcome.ALREADY_DONE;
        }
        if (text.contains("活力值不足") || text.contains("活力值不够") || text.contains("活力值余额不足")) {
            return Outcome.INSUFFICIENT;
        }
        if (text.contains("库存不足") || text.contains("库存量不足") || text.contains("已抢光")
                || text.contains("已抢完") || text.contains("已售罄") || text.contains("已兑完")
                || text.contains("兑完") || text.contains("抢光") || text.contains("抢完")) {
            return Outcome.SOLD_OUT;
        }
        if (text.contains("兑换达上限") || text.contains("已达上限") || text.contains("达到上限")
                || text.contains("超过上限") || text.contains("超出限购") || text.contains("限购")
                || text.contains("今日上限") || text.contains("次数上限") || text.contains("次数已达")
                || text.contains("秒杀已结束") || text.contains("活动已结束") || text.contains("活动结束")
                || text.contains("已结束") || text.contains("已下架") || text.contains("下架")) {
            return Outcome.LIMIT;
        }
        if (text.contains("系统繁忙") || text.contains("服务繁忙") || text.contains("稍后再试")
                || text.contains("稍后重试") || text.contains("开小差") || text.contains("系统拥挤")
                || text.contains("系统异常") || text.contains("超时") || lower.contains("timeout")
                || text.contains("3000") || text.contains("102")) {
            return Outcome.BUSY;
        }
        if (text.contains("1004") || text.contains("参数非法") || text.contains("参数错误")
                || text.contains("未登录") || text.contains("登录") || text.contains("SESSION")
                || text.contains("TOKEN") || text.contains("token") || text.contains("400000040")) {
            return Outcome.TERMINAL;
        }
        return Outcome.UNKNOWN;
    }

    /** 兑换成功判定：与 MessageUtil.checkResultCode 口径一致，但不在每次补枪时打印错误日志。 */
    private static boolean isExchangeOk(JSONObject jo) {
        if (jo == null) {
            return false;
        }
        if (jo.optBoolean("success", false) && "处理成功".equals(jo.optString("desc"))) {
            return true;
        }
        if (jo.optBoolean("isSuccess", false) && !jo.has("resultCode")) {
            return true;
        }
        Object rc = jo.opt("resultCode");
        if (rc instanceof String) {
            String code = ((String) rc).trim();
            return "SUCCESS".equalsIgnoreCase(code) || "100".equals(code);
        }
        if (rc instanceof Integer) {
            return ((Integer) rc) == 200;
        }
        return false;
    }

    /** 响应里拼接常见错误文案字段，便于统一判词。 */
    private static String textOf(JSONObject jo) {
        if (jo == null) {
            return "";
        }
        String[] fields = {"errorMessage", "errorMsg", "desc", "resultDesc", "resultView",
                "memo", "resultMsg", "resultCode", "code", "msg", "message"};
        StringBuilder sb = new StringBuilder();
        for (String f : fields) {
            String v = jo.optString(f, "");
            if (v != null && !v.isEmpty()) {
                sb.append(v).append(' ');
            }
        }
        return sb.toString().trim();
    }

    private static String reasonText(JSONObject jo, String fallback) {
        String text = textOf(jo);
        if (text.isEmpty()) {
            return fallback;
        }
        return text.length() > 60 ? text.substring(0, 60) : text;
    }

    private static JSONObject parse(String raw) {
        if (raw == null) {
            return null;
        }
        String text = raw.trim();
        if (text.isEmpty()) {
            return null;
        }
        try {
            return new JSONObject(text);
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** 本轮结束后滚动到下一个整点（明天 12:00）并重排。 */
    private static void rescheduleNextDay(long target) {
        try {
            AntForestV2 model = Model.getModel(AntForestV2.class);
            if (model == null || !isEnabled(model)) {
                return;
            }
            long next = nextNoonMillis(target + RETRY_WINDOW_MS + 60_000L);
            schedule(model, next, System.currentTimeMillis());
        } catch (Throwable t) {
            Log.err(TAG, "rescheduleNextDay err:", t);
        }
    }
}
