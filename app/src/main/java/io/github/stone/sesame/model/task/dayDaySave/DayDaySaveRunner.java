package io.github.stone.sesame.model.task.dayDaySave;

import org.json.JSONObject;

import io.github.stone.sesame.data.task.ModelTask;
import io.github.stone.sesame.util.Log;
import io.github.stone.sesame.util.LoveRewardSupport;
import io.github.stone.sesame.util.idMap.UserIdMap;

/**
 * 稳当当签到（2026-12-10 按 love 1.5.39 {@code DayDaySave} 重写，v20868 对齐 3 项设置）。
 *
 * <p>对齐点：
 * <ul>
 *   <li>签到状态优先读 {@code result.hasSignIn}，兼容 {@code data.hasSignIn} 与字符串布尔</li>
 *   <li>「每日签到」开关控制是否执行签到</li>
 *   <li>「查询间隔(小时)」控制查询频率，强制执行绕过</li>
 *   <li>请求间隔 1.5 秒、每轮最多 6 次、1009 风控暂停 24 小时</li>
 * </ul>
 *
 * <p>接口：
 * {@code com.alipay.ficcscenepromobff.needle.daydaysave.index}（查询，参数 {@code [{"bizScenario":"huangjinpiao"}]}）
 * {@code com.alipay.ficcscenepromobff.needle.daydaysave.signIn}（签到，参数 {@code [null]}）
 */
public final class DayDaySaveRunner {

    private static final String TAG = "DayDaySave";
    private static final String SCENE = "稳当当";
    private static final String API_INDEX = "com.alipay.ficcscenepromobff.needle.daydaysave.index";
    private static final String API_SIGN = "com.alipay.ficcscenepromobff.needle.daydaysave.signIn";
    private static final String INDEX_PAYLOAD = "[{\"bizScenario\":\"huangjinpiao\"}]";
    private static final String SIGN_PAYLOAD = "[null]";

    private DayDaySaveRunner() {
    }

    private static String who() {
        try {
            return UserIdMap.getShowName(UserIdMap.getCurrentUid());
        } catch (Throwable t) {
            return "";
        }
    }


    private static JSONObject firstObject(JSONObject jo, String... keys) {
        if (jo == null) {
            return null;
        }
        for (String k : keys) {
            JSONObject o = jo.optJSONObject(k);
            if (o != null) {
                return o;
            }
        }
        return null;
    }

    private static Boolean asBoolean(Object v) {
        if (v instanceof Boolean) {
            return (Boolean) v;
        }
        if (v instanceof String) {
            String s = ((String) v).trim();
            if ("true".equalsIgnoreCase(s)) {
                return Boolean.TRUE;
            }
            if ("false".equalsIgnoreCase(s)) {
                return Boolean.FALSE;
            }
        }
        return null;
    }

    /**
     * 执行一次。
     *
     * @param checkIn       每日签到开关
     * @param intervalHours 查询间隔（小时）
     */
    public static void runOnce(boolean checkIn, int intervalHours) {
        String who = who();
        int interval = intervalHours <= 0 ? 6 : intervalHours;
        LoveRewardSupport.beginRun();
        try {
            boolean forced = ModelTask.isCurrentRunForced();
            if (!forced && !LoveRewardSupport.takeQuerySlot(SCENE, interval)) {
                Log.sports("稳当当🏦未到查询间隔（" + interval + "小时），本轮跳过（强制执行可绕过）#[" + who + "]");
                return;
            }
            Log.sports("稳当当🏦开始执行" + (forced ? "（强制执行）" : "") + "#[" + who + "]");

            JSONObject resp = LoveRewardSupport.query(SCENE, API_INDEX, INDEX_PAYLOAD);

            JSONObject node = firstObject(resp, "result", "data");
            Boolean signed = node == null ? null : asBoolean(node.opt("hasSignIn"));
            if (signed == null) {
                Log.sports("稳当当🏦缺少明确签到状态，停止本轮#[" + who + "]");
                return;
            }
            if (signed) {
                Log.sports("稳当当🏦已经签到#[" + who + "]");
                return;
            }
            if (!checkIn) {
                Log.sports("稳当当🏦今日未签到，但「每日签到」开关未开启#[" + who + "]");
                return;
            }
            if (!LoveRewardSupport.onceToday(SCENE, "signIn")) {
                return;
            }
            try {
                LoveRewardSupport.query(SCENE, API_SIGN, SIGN_PAYLOAD);
                Log.sports("稳当当🏦签到接口返回成功#[" + who + "]");
            } catch (LoveRewardSupport.Stopped e) {
                Log.sports("稳当当🏦签到未成功：" + e.getMessage() + "#[" + who + "]");
            }
        } catch (LoveRewardSupport.Stopped e) {
            Log.sports("稳当当🏦" + e.getMessage() + "#[" + who + "]");
        } catch (Throwable t) {
            Log.error(TAG, "稳当当执行异常:");
            Log.printStackTrace(TAG, t);
        }
    }
}
