package io.github.stone.sesame.model.task.plantingFlowers;

import org.json.JSONObject;

import io.github.stone.sesame.data.task.ModelTask;
import io.github.stone.sesame.util.Log;
import io.github.stone.sesame.util.LoveRewardSupport;
import io.github.stone.sesame.util.TimeUtil;
import io.github.stone.sesame.util.idMap.UserIdMap;

/**
 * 种花大作战（2026-12-11 按 love 1.5.39 {@code PlantingFlowers} 重写第一步：登录 + 签到 + 收花豆）。
 *
 * <p>与旧版差异：
 * <ul>
 *   <li>请求带 love 的专属加签头（{@code PlantingFlowersRpcCall}），旧版无签名导致登录常失败</li>
 *   <li>签到判定改 {@code obj.todayAlreadySign}，签到参数 {@code {"rewardSource":3}}</li>
 *   <li>主流程 4 小时一次（love 的 RUN_INTERVAL），强制执行绕过</li>
 * </ul>
 *
 * <p>后续步骤（自动任务/口令助力/其余奖励）见总控 2-6 分步计划。
 */
public final class PlantingFlowersRunner {

    private static final String TAG = "PlantingFlowers";
    private static final String SCENE = "种花大作战";
    private static final String DISPLAY_NAME = "种花大作战";
    /** 主流程执行间隔（小时），love 为 4 小时 */
    private static final int RUN_INTERVAL_HOURS = 4;

    private PlantingFlowersRunner() {
    }

    private static String who() {
        try {
            return UserIdMap.getShowName(UserIdMap.getCurrentUid());
        } catch (Throwable t) {
            return "";
        }
    }

    /**
     * 执行一次。
     *
     * @param autoTask    自动任务开关
     * @param manualToken 手动 token（动态登录不可用时回退）
     */
    public static void runOnce(boolean autoTask, String manualToken) {
        String who = who();
        if (PlantingFlowersRpcCall.isStoppedToday()) {
            Log.sports("种花大作战🌸今日已触发非法访问限制，停止执行#[" + who + "]");
            return;
        }
        if (!autoTask) {
            Log.sports("种花大作战🌸「自动任务」开关未开启#[" + who + "]");
            return;
        }
        LoveRewardSupport.beginRun();
        try {
            boolean forced = ModelTask.isCurrentRunForced();
            if (!forced && !LoveRewardSupport.takeQuerySlot(SCENE, RUN_INTERVAL_HOURS)) {
                Log.sports("种花大作战🌸未到执行间隔（" + RUN_INTERVAL_HOURS + "小时），本轮跳过（强制执行可绕过）#[" + who + "]");
                return;
            }
            Log.sports("种花大作战🌸开始执行" + (forced ? "（强制执行）" : "") + "#[" + who + "]");

            PlantingFlowersRpcCall.LoginSession session = PlantingFlowersRpcCall.login(manualToken);
            if (session == null) {
                Log.sports("种花大作战🌸登录失败，跳过本轮#[" + who + "]");
                return;
            }
            doSignIn(session);
            TimeUtil.sleep(600);
            collectBeans(session);
        } catch (Throwable t) {
            Log.error(TAG, "种花大作战执行异常:");
            Log.printStackTrace(TAG, t);
        }
    }

    /** 签到：查状态 → 未签则 finish2（rewardSource=3）。 */
    private static void doSignIn(PlantingFlowersRpcCall.LoginSession session) {
        try {
            JSONObject res = PlantingFlowersRpcCall.requestApi("/plantingFlowers/api/signTask/querySignInStatus", "GET",
                    null, session.token, session.uid);
            JSONObject obj = PlantingFlowersRpcCall.extractObj(res);
            if (obj == null) {
                Log.sports("种花大作战🌸签到状态查询无数据#[" + who() + "]");
                return;
            }
            if (obj.optBoolean("todayAlreadySign")) {
                Log.sports("种花大作战🌸今日已签到#[" + who() + "]");
                return;
            }
            if (!LoveRewardSupport.onceToday(SCENE, "finish2")) {
                return;
            }
            JSONObject body = new JSONObject();
            body.put("rewardSource", 3);
            JSONObject signRes = PlantingFlowersRpcCall.requestApi("/plantingFlowers/api/signTask/finish2", "POST",
                    body, session.token, session.uid);
            if (PlantingFlowersRpcCall.isOk(signRes)) {
                Log.sports("种花大作战🌸签到成功#[" + who() + "]");
            } else {
                Log.sports("种花大作战🌸签到失败: " + PlantingFlowersRpcCall.extractMessage(signRes) + "#[" + who() + "]");
            }
        } catch (Throwable t) {
            Log.error(TAG, "种花大作战签到异常:");
            Log.printStackTrace(TAG, t);
        }
    }

    /** 收取花豆。 */
    private static void collectBeans(PlantingFlowersRpcCall.LoginSession session) {
        try {
            JSONObject res = PlantingFlowersRpcCall.requestApi("/plantingFlowers/api/collect/goldenBeans", "POST",
                    new JSONObject(), session.token, session.uid);
            if (PlantingFlowersRpcCall.isOk(res)) {
                Log.sports("种花大作战🌸收取花豆成功#[" + who() + "]");
            }
        } catch (Throwable t) {
            Log.error(TAG, "种花大作战收豆异常:");
            Log.printStackTrace(TAG, t);
        }
    }
}
