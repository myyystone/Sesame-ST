package io.github.stone.sesame.model.task.luckCard;

import org.json.JSONArray;
import org.json.JSONObject;

import io.github.stone.sesame.data.task.ModelTask;
import io.github.stone.sesame.util.Log;
import io.github.stone.sesame.util.LoveRewardSupport;
import io.github.stone.sesame.util.idMap.UserIdMap;

/**
 * 好运卡任务状态（2026-12-10 按 love 1.5.39 {@code LuckCardStatus} 重写，v20867 对齐 3 项）。
 *
 * <p>对齐点：
 * <ul>
 *   <li>「查询任务状态」开关控制是否查询</li>
 *   <li>{@code consult} 读 {@code result.taskInfo.taskCenterId}，为空视为「当前没有任务中心」</li>
 *   <li>{@code queryTaskList} 读 {@code result[]}，按 {@code taskProcessStatus} 统计：
 *       {@code RECEIVE_SUCCESS}=已完成、{@code NONE_SIGNUP}/{@code SIGNUP_COMPLETE}=待处理、其余=其他</li>
 *   <li>任务列表 &gt;100 条视为格式异常</li>
 *   <li>查询间隔取「查询间隔(小时)」，强制执行绕过；1009 风控暂停 24h</li>
 * </ul>
 */
public final class LuckCardRunner {

    private static final String TAG = "LuckCard";
    private static final String SCENE = "好运卡";
    private static final String API_CONSULT = "com.alipay.pcreditcardweb.activity.LuckCard.consult";
    private static final String API_QUERY_TASKS = "com.alipay.pcreditcardweb.activity.LuckCard.queryTaskList";
    private static final String EMPTY_PAYLOAD = "[]";

    private LuckCardRunner() {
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
     * @param inspect       查询任务状态开关
     * @param intervalHours 查询间隔（小时）
     */
    public static void runOnce(boolean inspect, int intervalHours) {
        String who = who();
        int interval = intervalHours <= 0 ? 6 : intervalHours;
        LoveRewardSupport.beginRun();
        try {
            boolean forced = ModelTask.isCurrentRunForced();
            if (!forced && !LoveRewardSupport.takeQuerySlot(SCENE, interval)) {
                Log.sports("好运卡🎴未到查询间隔（" + interval + "小时），本轮跳过（强制执行可绕过）#[" + who + "]");
                return;
            }
            if (!inspect) {
                Log.sports("好运卡🎴查询开关未开启#[" + who + "]");
                return;
            }
            Log.sports("好运卡🎴开始执行" + (forced ? "（强制执行）" : "") + "#[" + who + "]");

            JSONObject consult = LoveRewardSupport.query(SCENE, API_CONSULT, EMPTY_PAYLOAD);
            JSONObject result = consult.optJSONObject("result");
            JSONObject taskInfo = result == null ? null : result.optJSONObject("taskInfo");
            String taskCenterId = taskInfo == null ? "" : taskInfo.optString("taskCenterId", "");
            if (taskCenterId.isEmpty()) {
                Log.sports("好运卡🎴当前没有任务中心#[" + who + "]");
                return;
            }

            JSONObject taskResp = LoveRewardSupport.query(SCENE, API_QUERY_TASKS, EMPTY_PAYLOAD);
            JSONArray tasks = taskResp.optJSONArray("result");
            if (tasks == null || tasks.length() > 100) {
                Log.sports("好运卡🎴任务列表格式不明确#[" + who + "]");
                return;
            }
            int total = 0;
            int done = 0;
            int pending = 0;
            int other = 0;
            for (int i = 0; i < tasks.length(); i++) {
                JSONObject task = tasks.optJSONObject(i);
                if (task == null) {
                    other++;
                    continue;
                }
                total++;
                String status = task.optString("taskProcessStatus", "");
                if ("RECEIVE_SUCCESS".equals(status)) {
                    done++;
                } else if ("NONE_SIGNUP".equals(status) || "SIGNUP_COMPLETE".equals(status)) {
                    pending++;
                } else {
                    other++;
                }
            }
            Log.sports("好运卡🎴任务=" + total + "，已完成=" + done + "，待处理=" + pending + "，其他=" + other + "#[" + who + "]");
        } catch (LoveRewardSupport.Stopped e) {
            Log.sports("好运卡🎴" + e.getMessage() + "#[" + who + "]");
        } catch (Throwable t) {
            Log.error(TAG, "好运卡查询异常:");
            Log.printStackTrace(TAG, t);
        }
    }

}
