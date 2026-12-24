package io.github.stone.sesame.model.task.dailyCash;

import org.json.JSONArray;
import org.json.JSONObject;

import java.math.BigDecimal;
import java.util.Calendar;
import java.util.TimeZone;

import io.github.stone.sesame.data.task.ModelTask;
import io.github.stone.sesame.hook.ApplicationHook;
import io.github.stone.sesame.util.Log;
import io.github.stone.sesame.util.LoveRewardSupport;
import io.github.stone.sesame.util.idMap.UserIdMap;

/**
 * 天天赚现金：签到 + 满 5 元领取。
 *
 * <p>2026-12-17 按 Love 1.6.2 {@code DailyCash} 更新：
 * <ul>
 *   <li>签到场景字段多重键兼容（signSceneCode/sceneCode/signScene/scene/taskSceneCode），取不到只跳过签到，不中断整轮；</li>
 *   <li>今日签到标记兼容 boolean / "Y" / 1 三种写法；签到日历按 signDate 精确匹配当天 00:00（Asia/Shanghai）；</li>
 *   <li>doSign 带 signSceneCode + curDay；返回 CAPTCHA_BLOCK 记「签到需人工完成（安全校验拦截）」，当天不再重试；</li>
 *   <li>累计金额改从 benefitInfosQuery 的 signTotalAmount 读取；满 5 元且开关开启才领取，每日最多一次。</li>
 * </ul>
 * 字段沿用 ST 的 4 项：开启 / 每日签到 / 累计满5元领取 / 查询间隔。
 */
public final class DailyCashRunner {

    private static final String TAG = "DailyCash";
    private static final String SCENE = "天天赚现金";
    private static final String PREFIX = "alipay.membertangram.biz.rpc.newtaskcenter.";
    private static final String ACTIVITY_ID = "SIGN_TASK_CENTER";
    private static final String SOURCE = "sousuo";
    private static final String QUERY_PAYLOAD = "[{\"activityId\":\"" + ACTIVITY_ID + "\",\"source\":\"" + SOURCE + "\"}]";
    private static final String API_SIGN_STATUS = PREFIX + "signStatusQuery";
    private static final String API_DO_SIGN = PREFIX + "doSign";
    private static final String API_BENEFIT = PREFIX + "benefitInfosQuery";
    private static final String API_RECEIVE_CASH = PREFIX + "receiveCash";
    private static final BigDecimal CASH_THRESHOLD = new BigDecimal("5");
    /** 签到场景字段的候选键，服务端不同版本叫法不一样。 */
    private static final String[] SCENE_KEYS = {"signSceneCode", "sceneCode", "signScene", "scene", "taskSceneCode"};

    private DailyCashRunner() {
    }

    private static String who() {
        try {
            return UserIdMap.getShowName(UserIdMap.getCurrentUid());
        } catch (Throwable t) {
            return "";
        }
    }

    private static String cut(String s) {
        if (s == null) {
            return "";
        }
        return s.length() > 900 ? s.substring(0, 900) + "…" : s;
    }

    /** 业务字段既可能在根上，也可能包在 result 里。 */
    private static JSONObject payload(JSONObject resp) {
        if (resp == null) {
            return new JSONObject();
        }
        JSONObject result = resp.optJSONObject("result");
        return result == null ? resp : result;
    }

    /** 先读 result 层级，再退回根层级。 */
    private static JSONObject child(JSONObject resp, String key) {
        if (resp == null) {
            return null;
        }
        JSONObject node = payload(resp).optJSONObject(key);
        return node != null ? node : resp.optJSONObject(key);
    }

    private static String text(JSONObject resp, String key) {
        if (resp == null) {
            return "";
        }
        String value = payload(resp).optString(key, "");
        return value.isEmpty() ? resp.optString(key, "") : value;
    }

    /** 今日签到标记兼容 boolean / "Y" / 1 三种写法，读不出返回 null。 */
    private static Boolean signFlag(JSONObject day) {
        if (day == null) {
            return null;
        }
        Object raw = day.opt("todaySignFlag");
        if (raw instanceof Boolean) {
            return (Boolean) raw;
        }
        if (raw instanceof String) {
            String s = ((String) raw).trim();
            if ("true".equalsIgnoreCase(s) || "Y".equalsIgnoreCase(s) || "1".equals(s)) {
                return Boolean.TRUE;
            }
            if ("false".equalsIgnoreCase(s) || "N".equalsIgnoreCase(s) || "0".equals(s)) {
                return Boolean.FALSE;
            }
        }
        if (raw instanceof Number) {
            return Boolean.valueOf(((Number) raw).intValue() != 0);
        }
        return null;
    }

    /** 按候选键依次找签到场景。 */
    private static String signScene(JSONObject day) {
        if (day == null) {
            return "";
        }
        for (String key : SCENE_KEYS) {
            Object raw = day.opt(key);
            if (raw == null || raw == JSONObject.NULL) {
                continue;
            }
            String value = String.valueOf(raw).trim();
            if (!value.isEmpty() && value.length() <= 128 && !"null".equals(value)) {
                return value;
            }
        }
        return "";
    }

    /** 今天 00:00（Asia/Shanghai）毫秒时间戳。 */
    private static long todayStartMillis() {
        Calendar calendar = Calendar.getInstance(TimeZone.getTimeZone("Asia/Shanghai"));
        calendar.set(Calendar.HOUR_OF_DAY, 0);
        calendar.set(Calendar.MINUTE, 0);
        calendar.set(Calendar.SECOND, 0);
        calendar.set(Calendar.MILLISECOND, 0);
        return calendar.getTimeInMillis();
    }

    /** 签到状态：今日是否已签（TRUE/FALSE/null 无法判断） */
    private static Boolean signedToday(JSONObject signInfo) {
        if (signInfo == null) {
            return null;
        }
        Boolean top = signFlag(signInfo);
        if (top != null) {
            return top;
        }
        long todayMs = todayStartMillis();
        JSONArray days = signInfo.optJSONArray("signDayInfos");
        if (days != null) {
            for (int i = 0; i < days.length(); i++) {
                JSONObject day = days.optJSONObject(i);
                if (day != null && day.optLong("signDate", -1L) == todayMs) {
                    return signFlag(day);
                }
            }
        }
        // 兼容旧结构：calendarItemList 中今天条目
        JSONArray cal = signInfo.optJSONArray("calendarItemList");
        if (cal != null) {
            String today = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.ROOT)
                    .format(new java.util.Date(todayMs));
            for (int i = 0; i < cal.length(); i++) {
                JSONObject item = cal.optJSONObject(i);
                if (item == null || !today.equals(item.optString("signDate"))) {
                    continue;
                }
                String status = item.optString("signStatus", "");
                if ("SIGNED".equals(status) || "FINISHED".equals(status)) {
                    return Boolean.TRUE;
                }
                if ("UNSIGNED".equals(status) || "EXPIRED".equals(status)) {
                    return Boolean.FALSE;
                }
                return signFlag(item);
            }
        }
        return null;
    }

    /**
     * 执行一次。
     *
     * @param checkIn       每日签到开关
     * @param receiveCash   累计满 5 元领取开关
     * @param intervalHours 查询间隔（小时）
     */
    public static void runOnce(boolean checkIn, boolean receiveCash, int intervalHours) {
        String who = who();
        int interval = intervalHours <= 0 ? 6 : intervalHours;
        LoveRewardSupport.beginRun();
        try {
            boolean forced = ModelTask.isCurrentRunForced();
            if (!forced && !LoveRewardSupport.takeQuerySlot(SCENE, interval)) {
                Log.sports("天天赚现金💰未到查询间隔（" + interval + "小时），本轮跳过（强制执行可绕过）#[" + who + "]");
                return;
            }
            Log.sports("天天赚现金💰开始执行" + (forced ? "（强制执行）" : "") + "#[" + who + "]");

            // 1. 签到状态
            JSONObject signStatus = null;
            try {
                signStatus = LoveRewardSupport.query(SCENE, API_SIGN_STATUS, QUERY_PAYLOAD);
            } catch (LoveRewardSupport.Stopped e) {
                Log.sports("天天赚现金💰签到状态查询未成功：" + e.getMessage() + "#[" + who + "]");
            }
            JSONObject signInfo = child(signStatus, "signInfo");
            JSONArray days = signInfo == null ? null : signInfo.optJSONArray("signDayInfos");
            JSONObject today = null;
            if (days != null && days.length() <= 62) {
                long todayMs = todayStartMillis();
                for (int i = 0; i < days.length(); i++) {
                    JSONObject day = days.optJSONObject(i);
                    if (day != null && day.optLong("signDate", -1L) == todayMs) {
                        if (today != null) {
                            today = null;
                            break;
                        }
                        today = day;
                    }
                }
            }
            Boolean todaySigned = today != null ? signFlag(today) : signedToday(signInfo);
            if (todaySigned == null) {
                Log.sports("天天赚现金💰签到日历无法确认今天（signStatus=" + cut(String.valueOf(signStatus))
                        + "），跳过签到#[" + who + "]");
            } else if (todaySigned) {
                Log.sports("天天赚现金💰今日已签到#[" + who + "]");
            } else if (!checkIn) {
                Log.sports("天天赚现金💰今日未签到，但「每日签到」开关未开启#[" + who + "]");
            } else if (LoveRewardSupport.onceToday(SCENE, "doSign")) {
                doSign(today, who);
            }

            // 2. 累计金额与满 5 元领取
            JSONObject benefit;
            try {
                benefit = LoveRewardSupport.query(SCENE, API_BENEFIT, QUERY_PAYLOAD);
            } catch (LoveRewardSupport.Stopped e) {
                Log.sports("天天赚现金💰累计金额查询未成功：" + e.getMessage() + "#[" + who + "]");
                return;
            }
            String totalText = text(benefit, "signTotalAmount");
            if (!totalText.matches("[0-9]{1,9}(\\.[0-9]{1,2})?")) {
                Log.sports("天天赚现金💰累计金额格式不明确（" + totalText + "），跳过领取#[" + who + "]");
                return;
            }
            BigDecimal total = new BigDecimal(totalText);
            Log.sports("天天赚现金💰累计金额 " + total.toPlainString() + " 元#[" + who + "]");
            if (total.compareTo(CASH_THRESHOLD) < 0) {
                Log.sports("天天赚现金💰累计 " + total.toPlainString() + " 元，未到 5 元领取门槛#[" + who + "]");
                return;
            }
            if (!receiveCash) {
                Log.sports("天天赚现金💰达到门槛，领取开关未开启#[" + who + "]");
                return;
            }
            if (LoveRewardSupport.onceToday(SCENE, "receiveCash")) {
                try {
                    JSONObject req = new JSONObject();
                    req.put("activityId", ACTIVITY_ID);
                    req.put("source", SOURCE);
                    req.put("cashAmount", "5.0");
                    req.put("totalAmount", total.toPlainString());
                    LoveRewardSupport.query(SCENE, API_RECEIVE_CASH, "[" + req.toString() + "]");
                    Log.sports("天天赚现金💰领取接口返回成功，请在官方页面核对到账#[" + who + "]");
                } catch (LoveRewardSupport.Stopped e) {
                    Log.sports("天天赚现金💰领取未成功：" + e.getMessage() + "#[" + who + "]");
                }
            }
        } catch (Throwable t) {
            Log.error(TAG, "天天赚现金执行异常:");
            Log.printStackTrace(TAG, t);
        }
    }

    /**
     * 签到。真机实测该接口可能返回 resultCode=CAPTCHA_BLOCK（安全校验拦截），
     * 命中后当天不再重试，避免每轮都撞风控。
     */
    private static void doSign(JSONObject today, String who) {
        int curDay = today == null ? 0 : today.optInt("curDay", 0);
        JSONObject body;
        try {
            body = new JSONObject();
            body.put("activityId", ACTIVITY_ID);
            body.put("source", SOURCE);
            body.put("signSceneCode", ACTIVITY_ID);
            if (curDay > 0) {
                body.put("curDay", curDay);
            }
        } catch (Throwable t) {
            Log.sports("天天赚现金💰构造签到参数失败：" + t + "#[" + who + "]");
            return;
        }
        String scene = signScene(today);
        if (!scene.isEmpty() && !ACTIVITY_ID.equals(scene)) {
            try {
                body.put("signSceneCode", scene);
            } catch (Throwable ignored) {
            }
        }
        try {
            String raw = ApplicationHook.requestString(API_DO_SIGN, new JSONArray().put(body).toString(), 1, -1);
            JSONObject resp = raw == null || raw.isEmpty() ? null : new JSONObject(raw);
            Log.i(TAG, "doSign 响应=" + cut(raw));
            if (resp != null && resp.optInt("error", 0) == 0 && Boolean.TRUE.equals(resp.opt("success"))) {
                Log.sports("天天赚现金💰签到成功#[" + who + "]");
                return;
            }
            String code = resp == null ? "" : resp.optString("resultCode", "");
            if ("CAPTCHA_BLOCK".equals(code)) {
                Log.sports("天天赚现金💰签到需人工完成（安全校验拦截）#[" + who + "]");
                return;
            }
            Log.sports("天天赚现金💰签到未成功" + (code.isEmpty() ? "" : "[" + code + "]") + "#[" + who + "]");
        } catch (Throwable t) {
            Log.sports("天天赚现金💰doSign 异常：" + t + "#[" + who + "]");
        }
    }
}
