package io.github.stone.sesame.util;

import org.json.JSONObject;

import io.github.stone.sesame.data.RuntimeInfo;
import io.github.stone.sesame.hook.ApplicationHook;
import io.github.stone.sesame.util.idMap.UserIdMap;

/**
 * love 移植公共能力层（阶段 1，2026-12-10 新建）。
 *
 * <p>对应 love 1.5.39 {@code IsolatedRewardTask} 的通用能力，用 ST 的
 * {@link RuntimeInfo} / {@link Status} 实现，供后续逐项重写的 Runner 套用：
 * <ul>
 *   <li>请求间隔：两次调用至少间隔 1.5 秒</li>
 *   <li>次数上限：每轮最多 6 次请求</li>
 *   <li>风控：响应 {@code error==1009} 或「访问被拒绝」→ 暂停 24 小时</li>
 *   <li>每日一次：同一动作一天只执行一次</li>
 *   <li>查询间隔：按小时控制"多久查一次"（默认 6 小时）</li>
 *   <li>账号一致性：执行中切号即中止，避免串号</li>
 * </ul>
 *
 * <p>本类只提供能力，不主动调用、不注册到任何模块。
 */
public final class LoveRewardSupport {

    private static final String TAG = "LoveReward";
    /** 两次请求最小间隔（毫秒） */
    private static final long MIN_GAP_MS = 1500L;
    /** 每轮最多请求次数 */
    private static final int MAX_CALLS = 6;
    /** 风控默认暂停时长（小时） */
    private static final int DEFAULT_PAUSE_HOURS = 24;
    /** 今日标记前缀，避免与 ST 现有标记冲突 */
    private static final String FLAG_PREFIX = "Love::";
    /** RuntimeInfo 键前缀 */
    private static final String KEY_PREFIX = "Love::";

    private static final Object LOCK = new Object();
    private static int callCount = 0;
    private static long lastCallAt = 0L;
    private static String runUid = null;

    private LoveRewardSupport() {
    }

    /** 本轮执行开始：重置请求计数并记住当前账号。 */
    public static void beginRun() {
        synchronized (LOCK) {
            callCount = 0;
            lastCallAt = 0L;
            runUid = currentUid();
        }
    }

    /** 本轮已发出的请求数。 */
    public static int callCount() {
        synchronized (LOCK) {
            return callCount;
        }
    }

    /** 当前账号是否仍是本轮开始时的账号。 */
    public static boolean sameAccount() {
        return sameAccount(runUid);
    }

    public static boolean sameAccount(String uid) {
        String cur = currentUid();
        return uid != null && !uid.isEmpty() && uid.equals(cur);
    }

    public static String currentUid() {
        try {
            String uid = UserIdMap.getCurrentUid();
            return uid == null ? "" : uid;
        } catch (Throwable t) {
            return "";
        }
    }

    /**
     * 统一请求入口：1.5 秒间隔 + 每轮最多 6 次 + 1009 暂停 24 小时。
     *
     * <p>任何失败都会抛出 {@link Stopped}，调用方直接结束本轮（与 love 的
     * {@code IsolatedRewardTask.Run.query} 行为一致）。
     *
     * @param scene  场景名（用于日志与暂停键，如"稳当当"）
     * @param method mtop / RPC 方法名
     * @param data   请求参数
     * @return 明确成功（error==0 且 success==true）的响应
     */
    public static JSONObject query(String scene, String method, String data) throws Stopped {
        // 1. 执行前置校验 + 节流
        synchronized (LOCK) {
            if (!sameAccount(runUid)) {
                throw new Stopped(scene + "：账号已切换，停止本轮");
            }
            if (callCount >= MAX_CALLS) {
                throw new Stopped(scene + "：本轮请求已达上限 " + MAX_CALLS + " 次");
            }
            long now = System.currentTimeMillis();
            if (lastCallAt > 0) {
                long wait = MIN_GAP_MS - (now - lastCallAt);
                if (wait > 0) {
                    try {
                        Thread.sleep(wait);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new Stopped(scene + "：线程被中断");
                    }
                }
            }
            callCount++;
            lastCallAt = System.currentTimeMillis();
        }

        // 2. 发请求
        String resp;
        try {
            resp = ApplicationHook.requestString(method, data, 1, -1);
        } catch (Throwable t) {
            Log.error(TAG, scene + " 请求异常: " + method);
            throw new Stopped(scene + "：请求异常");
        }
        if (resp == null || resp.isEmpty()) {
            Log.sports("[" + scene + "]无响应，停止本轮 method=" + method);
            throw new Stopped(scene + "：无响应");
        }

        // 3. 解析与风控判定
        JSONObject jo;
        try {
            jo = new JSONObject(resp);
        } catch (Throwable t) {
            Log.sports("[" + scene + "]响应解析失败，停止本轮 method=" + method);
            throw new Stopped(scene + "：响应解析失败");
        }
        int error = jo.optInt("error", 0);
        if (error == 1009 || "访问被拒绝".equals(jo.optString("errorMessage"))) {
            Log.sports("[" + scene + "]访问被拒绝，暂停 24 小时 method=" + method);
            markQuery(scene, DEFAULT_PAUSE_HOURS);
            throw new Stopped(scene + "：访问被拒绝");
        }
        if (error != 0 || !Boolean.TRUE.equals(jo.opt("success"))) {
            throw new Stopped(scene + "：响应未明确成功");
        }
        return jo;
    }

    /**
     * 今日首次执行该动作返回 true 并打标；今天已经做过返回 false。
     *
     * <p>等同于 love 的 {@code Run.onceToday(...)} 的"今日是否已尝试"判断，
     * 但只负责打标，不负责发请求。
     */
    public static boolean onceToday(String scene, String action) {
        String tag = FLAG_PREFIX + scene + "::" + action;
        if (Status.hasFlagToday(tag)) {
            Log.sports("[" + scene + "]今日已尝试「" + action + "」，等待下一日");
            return false;
        }
        Status.flagToday(tag);
        return true;
    }

    /** 今天是否已经做过该动作（不写标记）。 */
    public static boolean alreadyToday(String scene, String action) {
        return Status.hasFlagToday(FLAG_PREFIX + scene + "::" + action);
    }

    /**
     * 按小时判断查询间隔是否已到（会话内用 {@link RuntimeInfo} 持久化，按账号）。
     */
    public static boolean mayQuery(String scene, int hours) {
        long next = RuntimeInfo.getInstance().getLong(KEY_PREFIX + scene, 0L);
        return System.currentTimeMillis() >= next;
    }

    /** 记录下次可查询时间：now + hours 小时。 */
    public static void markQuery(String scene, int hours) {
        long next = System.currentTimeMillis() + hours * 3600000L;
        RuntimeInfo.getInstance().put(KEY_PREFIX + scene, next);
    }

    /** 风控后暂停：now + hours 小时。 */
    public static void pause(String scene, int hours) {
        markQuery(scene, hours);
    }

    /** 查询间隔校验 + 打标一步完成：到点则打标并返回 true，未到点返回 false。 */
    public static boolean takeQuerySlot(String scene, int hours) {
        if (!mayQuery(scene, hours)) {
            return false;
        }
        markQuery(scene, hours);
        return true;
    }

    /** 用于中断当前轮次的受检异常，语义同 love 的 {@code Stopped}。 */
    public static final class Stopped extends Exception {
        public Stopped(String message) {
            super(message);
        }
    }
}
