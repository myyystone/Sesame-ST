package io.github.stone.sesame.model.base;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import io.github.stone.sesame.data.SettingsStore;
import io.github.stone.sesame.util.ForestRestrictStore;
import io.github.stone.sesame.util.Log;
import io.github.stone.sesame.util.TimeUtil;
import io.github.stone.sesame.util.idMap.UserIdMap;

public class TaskCommon {

    public static volatile Boolean IS_ENERGY_TIME = false;

    public static volatile Boolean IS_AFTER_6AM = false;

    public static volatile Boolean IS_AFTER_8AM = false;

    /** 蚂蚁森林账号受限提示文案（"您暂时无法使用蚂蚁森林，请X天后再试…"）。 */
    public static final String FOREST_RESTRICT_NOTICE = "您暂时无法使用蚂蚁森林";

    /**
     * 是否为"森林受限"原文。除天数外文案固定，三个关键词都要有，
     * 避免别的风控文案碰巧含受限关键词造成误判。
     * 例：您暂时无法使用蚂蚁森林，请6天后再试，同时遵守《蚂蚁森林用户使用须知》
     */
    public static boolean isForestRestrictText(String resultDesc) {
        return resultDesc != null
                && resultDesc.contains(FOREST_RESTRICT_NOTICE)
                && resultDesc.contains("后再试")
                && resultDesc.contains("蚂蚁森林用户使用须知");
    }

    /** 账号受限原文，仅用于拼接跳过日志；受限状态以 ForestRestrictStore 的到期时间为准。 */
    private static volatile String forestRestrictTip = "";

    /** 上次输出跳过日志的时间：账号|动作 → 时间戳；同一动作 2 小时内最多输出一次。 */
    private static final Map<String, Long> forestRestrictSkipAt = new ConcurrentHashMap<>();

    /** 跳过日志节流间隔：2 小时。 */
    private static final long RESTRICT_SKIP_LOG_INTERVAL_MILLIS = 2L * 60L * 60L * 1000L;

    /** 自动试探默认间隔：4 小时；字段未配置或非法时使用。 */
    private static final int DEFAULT_FOREST_PROBE_INTERVAL_HOURS = 4;
    private static final int MIN_FOREST_PROBE_INTERVAL_HOURS = 1;
    private static final int MAX_FOREST_PROBE_INTERVAL_HOURS = 24;

    /** 本轮处于森林试探中的账号集合（按账号隔离）。 */
    private static final Map<String, Boolean> forestProbeActiveMap = new ConcurrentHashMap<>();

    /** 手动试探请求（按账号），由下一次森林任务 run() 消费 */
    private static final java.util.Set<String> forceProbeUids = ConcurrentHashMap.newKeySet();

    /**
     * 本轮森林任务锁定的账号（防串号核心）。
     * 有值时，受限状态的读/写一律以它为准，而不是"当前登录账号"；
     * 切号瞬间"当前账号"会先变，用它会把手上的响应记到别人头上。
     */
    private static volatile String forestTaskUid;

    /** 森林任务开始：锁定本轮账号。 */
    public static void beginForestTask(String uid) {
        forestTaskUid = uid;
    }

    /** 森林任务结束：只有仍是自己锁的才清空，避免误清新任务。 */
    public static void endForestTask(String uid) {
        if (uid != null && uid.equals(forestTaskUid)) {
            forestTaskUid = null;
        }
    }

    /** 受限状态归属账号：任务期间用锁定账号，任务外退回当前账号。 */
    private static String forestUid() {
        String uid = forestTaskUid;
        return (uid == null || uid.isEmpty()) ? UserIdMap.getCurrentUid() : uid;
    }

    /**
     * 响应是否仍属于本轮锁定的账号。
     * 切号后旧任务收到的响应一律丢弃，绝不写受限状态（防串号）。
     */
    public static boolean isForestOwnerSwitched() {
        return isStaleOwner();
    }

    private static boolean isStaleOwner() {
        String owner = forestTaskUid;
        if (owner == null || owner.isEmpty()) {
            return false;
        }
        String current = UserIdMap.getCurrentUid();
        if (current == null || current.isEmpty()) {
            return false;
        }
        return !owner.equals(current);
    }

    /** 登记一次"强制试探"请求，等森林任务启动时消费。 */
    public static void requestForceProbe(String uid) {
        if (uid != null && !uid.isEmpty()) {
            forceProbeUids.add(uid);
        }
    }

    /** 取走并清除该账号的强制试探请求。 */
    public static synchronized boolean consumeForceProbe(String uid) {
        return uid != null && !uid.isEmpty() && forceProbeUids.remove(uid);
    }

    /** 每轮开始只清本轮提示缓存；受限状态与节流记录不重置。 */
    public static synchronized void resetForestRestrict() {
        forestRestrictTip = "";
        forestProbeActiveMap.clear();
    }

    /** 当前账号是否处于森林试探中。 */
    public static boolean isForestProbeActive() {
        String uid = UserIdMap.getCurrentUid();
        return uid != null && !uid.isEmpty() && Boolean.TRUE.equals(forestProbeActiveMap.get(uid));
    }

    /**
     * 森林任务开始时调用：判断本轮是否进入试探。
     * 进入条件：该账号受限、且距上次试探达到设定间隔；默认 4 小时。
     * 自动试探开关由森林字段 forestProbeEnabled 在调用方控制。
     *
     * @return true 表示本轮进入试探模式，只做受限动作
     */
    public static synchronized boolean beginForestProbe() {
        return beginForestProbe(false, DEFAULT_FOREST_PROBE_INTERVAL_HOURS);
    }

    /**
     * 开始试探模式。
     *
     * @param force true 表示手动触发，忽略试探间隔
     */
    public static synchronized boolean beginForestProbe(boolean force) {
        return beginForestProbe(force, DEFAULT_FOREST_PROBE_INTERVAL_HOURS);
    }

    /**
     * 开始试探模式。
     *
     * @param force true 表示手动触发，忽略试探间隔
     * @param intervalHours 自动试探间隔（小时），1~24
     */
    public static synchronized boolean beginForestProbe(boolean force, int intervalHours) {
        String uid = forestUid();
        if (uid == null || uid.isEmpty()) {
            return false;
        }
        long until = ForestRestrictStore.readUntil(uid);
        if (until <= 0) {
            return false;
        }
        long now = System.currentTimeMillis();
        long lastProbe = ForestRestrictStore.readLastProbe(uid);
        if (lastProbe <= 0) {
            lastProbe = ForestRestrictStore.readDetectedAt(uid);
        }
        if (lastProbe <= 0) {
            lastProbe = now;
        }
        int effectiveIntervalHours = Math.max(MIN_FOREST_PROBE_INTERVAL_HOURS,
                Math.min(MAX_FOREST_PROBE_INTERVAL_HOURS, intervalHours));
        long intervalMillis = effectiveIntervalHours * 60L * 60L * 1000L;
        if (!force && now - lastProbe < intervalMillis) {
            return false;
        }
        if (!ForestRestrictStore.markProbe(uid, now)) {
            return false;
        }
        forestProbeActiveMap.put(uid, true);
        String name = UserIdMap.getShowName(uid);
        if (name == null || name.isEmpty()) {
            name = uid;
        }
        Log.switchVerify(force
                ? "森林受限试探♻️[" + name + "]手动触发，本轮只做试探动作"
                : "森林受限试探♻️[" + name + "]距上次试探超过" + effectiveIntervalHours
                        + "小时，本轮只做试探动作");
        return true;
    }

    /** 结束当前账号的森林试探模式。 */
    public static synchronized void endForestProbe() {
        String uid = forestUid();
        if (uid != null && !uid.isEmpty()) {
            forestProbeActiveMap.remove(uid);
        }
    }

    /**
     * 当前登录账号是否仍在受限期内。
     * 试探中返回 false（放行受限动作，让它真正执行以得到结果）。
     */
    public static synchronized boolean isForestRestricted() {
        String uid = forestUid();
        if (uid == null || uid.isEmpty()) {
            return false;
        }
        if (Boolean.TRUE.equals(forestProbeActiveMap.get(uid))) {
            return false;
        }
        return ForestRestrictStore.readUntil(uid) > System.currentTimeMillis();
    }

    /**
     * 好友浇水、收取好友/PK能量、合种浇水任一返回受限文案时调用。
     * 非试探期：已受限则不重复记录。
     * 试探期：按新提示重新计算到期日，并结束本次试探。
     */
    public static synchronized void checkForestRestrict(String resultDesc) {
        if (!isForestRestrictText(resultDesc)) {
            return;
        }
        if (isStaleOwner()) {
            Log.switchVerify("森林受限：切号后收到旧账号响应，已丢弃（不写受限状态）");
            return;
        }
        String uid = forestUid();
        if (uid == null || uid.isEmpty()) {
            return;
        }
        recordForestRestrict(uid, resultDesc);
    }

    /**
     * RPC 统一回包兜底：森林接口响应命中受限文案时记录。
     * requestUid 为发起请求时捕获的账号，切号后旧响应不写新账号。
     */
    public static synchronized void checkForestRestrictFromRpc(String method, String resultDesc, String requestUid) {
        if (method == null || resultDesc == null || requestUid == null || requestUid.isEmpty()) {
            return;
        }
        if (!method.toLowerCase(java.util.Locale.ROOT).contains("forest")) {
            return;
        }
        if (!isForestRestrictText(resultDesc)) {
            return;
        }
        String current = UserIdMap.getCurrentUid();
        if (current == null || current.isEmpty() || !requestUid.equals(current)) {
            return;
        }
        String owner = forestTaskUid;
        if (owner != null && !owner.isEmpty() && !owner.equals(requestUid)) {
            return;
        }
        recordForestRestrict(requestUid, resultDesc);
    }

    private static void recordForestRestrict(String uid, String resultDesc) {
        long now = System.currentTimeMillis();
        boolean probing = Boolean.TRUE.equals(forestProbeActiveMap.get(uid));
        if (!probing && ForestRestrictStore.readUntil(uid) > now) {
            return;
        }
        ForestRestrictStore.record(uid, resultDesc);
        // 今日概览（P18-A）：记一次“被限制”，只计数不改流程
        io.github.stone.sesame.util.ModuleStats.noteRestricted();
        forestRestrictTip = resultDesc;
        if (probing) {
            forestProbeActiveMap.remove(uid);
        }
        String name = UserIdMap.getShowName(uid);
        if (name == null || name.isEmpty()) {
            name = uid;
        }
        long newUntil = ForestRestrictStore.readUntil(uid);
        String untilText = newUntil > 0
                ? new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault())
                        .format(new java.util.Date(newUntil))
                : "未知";
        if (probing) {
            Log.switchVerify("森林受限试探结果🔴[" + name + "]仍受限，已按新提示更新到期日[" + untilText + "]");
        } else {
            Log.switchVerify("受限🚫[" + name + "] 命中受限提示，已在受限期·到期" + untilText);
        }
    }

    /** 受限动作执行成功时调用：解除该账号受限并记日志。 */
    public static synchronized void clearForestRestrict() {
        try {
            if (isStaleOwner()) {
                Log.switchVerify("森林受限：切号后收到旧账号响应，已丢弃（不解封）");
                return;
            }
            String uid = forestUid();
            if (uid == null || uid.isEmpty()) {
                return;
            }
            if (ForestRestrictStore.readUntil(uid) <= 0) {
                return;
            }
            ForestRestrictStore.clear(uid);
            forestProbeActiveMap.remove(uid);
            forestRestrictTip = "";
            String name = UserIdMap.getShowName(uid);
            if (name == null || name.isEmpty()) {
                name = uid;
            }
            Log.switchVerify("森林受限解除✅[" + name + "]试探成功，恢复正常执行");
        } catch (Throwable ignored) {
        }
    }

    /** 各模块在进入时标记；同一账号同一动作 2 小时内最多输出一次跳过日志。 */
    public static boolean markForestRestrictSkip(String module) {
        if (!isForestRestricted()) {
            return false;
        }
        String uid = forestUid();
        String key = (uid == null ? "" : uid) + "|" + module;
        long now = System.currentTimeMillis();
        Long last = forestRestrictSkipAt.get(key);
        if (last != null && now - last < RESTRICT_SKIP_LOG_INTERVAL_MILLIS) {
            return false;
        }
        forestRestrictSkipAt.put(key, now);
        return true;
    }

    /** 按受限到期时间动态生成日志前缀：非最后一天含今天向上取整显示天数，最后一天显示小时/分钟。 */
    public static String forestRestrictShortTip() {
        String uid = forestUid();
        long until = (uid == null || uid.isEmpty()) ? 0L : ForestRestrictStore.readUntil(uid);
        long now = System.currentTimeMillis();
        if (until > now) {
            String untilText = new java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.getDefault())
                    .format(new java.util.Date(until));
            java.util.Calendar nowCal = java.util.Calendar.getInstance();
            java.util.Calendar untilCal = java.util.Calendar.getInstance();
            untilCal.setTimeInMillis(until);
            boolean sameDay = nowCal.get(java.util.Calendar.YEAR) == untilCal.get(java.util.Calendar.YEAR)
                    && nowCal.get(java.util.Calendar.DAY_OF_YEAR) == untilCal.get(java.util.Calendar.DAY_OF_YEAR);
            if (!sameDay) {
                // 含今天向上取整：到期日 - 今天 + 1
                java.util.Calendar today = java.util.Calendar.getInstance();
                today.set(java.util.Calendar.HOUR_OF_DAY, 0);
                today.set(java.util.Calendar.MINUTE, 0);
                today.set(java.util.Calendar.SECOND, 0);
                today.set(java.util.Calendar.MILLISECOND, 0);
                java.util.Calendar untilDay = java.util.Calendar.getInstance();
                untilDay.setTimeInMillis(until);
                untilDay.set(java.util.Calendar.HOUR_OF_DAY, 0);
                untilDay.set(java.util.Calendar.MINUTE, 0);
                untilDay.set(java.util.Calendar.SECOND, 0);
                untilDay.set(java.util.Calendar.MILLISECOND, 0);
                long days = (untilDay.getTimeInMillis() - today.getTimeInMillis()) / (24L * 60L * 60L * 1000L) + 1L;
                return "受限中(还剩" + Math.max(1L, days) + "天，到期" + untilText + ")";
            }
            // 最后一天：显示小时，不足 1 小时显示分钟
            long remain = until - now;
            long hourMs = 60L * 60L * 1000L;
            if (remain >= hourMs) {
                return "受限中(还剩" + (remain / hourMs) + "小时，到期" + untilText + ")";
            }
            return "受限中(还剩" + Math.max(1L, remain / (60L * 1000L)) + "分钟，到期" + untilText + ")";
        }
        // 兜底：按受限原文显示（没有到期时间时）
        String tip = forestRestrictTip;
        if (tip == null || tip.isEmpty()) {
            tip = (uid == null || uid.isEmpty()) ? "" : ForestRestrictStore.readTip(uid);
        }
        if (tip == null) {
            tip = "";
        }
        int start = tip.indexOf("请");
        int end = tip.indexOf("后再试");
        if (start >= 0 && end > start) {
            return "检测到受限" + tip.substring(start, end + 3);
        }
        return "检测到受限，请稍后再试";
    }

    public static void update() {
        long currentTimeMillis = System.currentTimeMillis();
        IS_ENERGY_TIME = TimeUtil.checkInTimeRange(currentTimeMillis, SettingsStore.getEnergyTime().getValue());
        IS_AFTER_6AM = TimeUtil.isAfterOrCompareTimeStr(currentTimeMillis, "0600");
        IS_AFTER_8AM = TimeUtil.isAfterOrCompareTimeStr(currentTimeMillis, "0800");
    }

}
