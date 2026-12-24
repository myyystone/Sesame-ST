package io.github.stone.sesame.model.task.videoRewards;

import org.json.JSONArray;
import org.json.JSONObject;

import io.github.stone.sesame.data.task.ModelTask;
import io.github.stone.sesame.util.Log;
import io.github.stone.sesame.util.LoveRewardSupport;
import io.github.stone.sesame.util.idMap.UserIdMap;

/**
 * 视频红包钱包查询（2026-12-11 按 love 1.5.39 {@code VideoRewards} 重写）。
 *
 * <p>对齐点：
 * <ul>
 *   <li>{@code wallet.v2} 拉 {@code envelopeDetailList}，逐页统计 {@code hasMore} 与 {@code envelopeVOList}</li>
 *   <li>统计 {@code status=="progressing"}（进行中）与其他状态数量</li>
 *   <li>{@code reserve} 开关开启才调预约接口；成功即停，失败不重试</li>
 *   <li>查询间隔取「两轮间隔(小时)」，强制执行绕过；1009 暂停 24h</li>
 * </ul>
 *
 * <p>注：love 的「最小真实播放时长(秒)」字段在 1.5.39 的 run() 中未被使用，这里同样不使用。
 */
public final class VideoRewardsRunner {

    private static final String TAG = "VideoRewards";
    private static final String SCENE = "视频红包";
    private static final String API_WALLET = "alipay.content.interact.task.wallet.v2";
    private static final String API_RESERVE = "alipay.content.interact.task.reserve";
    private static final String WALLET_PAYLOAD = "[{\"pageIndex\":1,\"pageSize\":10,\"walletTab\":\"available\"}]";
    private static final String RESERVE_PAYLOAD = "[{\"sourcePage\":\"\",\"taskType\":\"reserve\"}]";

    private VideoRewardsRunner() {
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
     * @param intervalHours 两轮间隔（小时）
     * @param reserve       是否预约可用视频任务
     */
    public static void runOnce(int intervalHours, boolean reserve) {
        String who = who();
        int interval = intervalHours <= 0 ? 6 : intervalHours;
        LoveRewardSupport.beginRun();
        try {
            boolean forced = ModelTask.isCurrentRunForced();
            if (!forced && !LoveRewardSupport.takeQuerySlot(SCENE, interval)) {
                Log.sports("视频红包🎬未到查询间隔（" + interval + "小时），本轮跳过（强制执行可绕过）#[" + who + "]");
                return;
            }
            Log.sports("视频红包🎬开始执行" + (forced ? "（强制执行）" : "") + "#[" + who + "]");

            JSONObject jo = LoveRewardSupport.query(SCENE, API_WALLET, WALLET_PAYLOAD);

            JSONArray pages = jo.optJSONArray("envelopeDetailList");
            if (pages == null) {
                Log.sports("视频红包🎬响应缺少红包列表，停止解析#[" + who + "]");
                return;
            }
            boolean hasMore = false;
            int total = 0;
            int progressing = 0;
            int other = 0;
            for (int p = 0; p < pages.length(); p++) {
                JSONObject page = pages.optJSONObject(p);
                if (page == null) {
                    other++;
                    continue;
                }
                hasMore |= page.optBoolean("hasMore", false);
                JSONArray list = page.optJSONArray("envelopeVOList");
                if (list == null) {
                    continue;
                }
                for (int j = 0; j < list.length(); j++) {
                    total++;
                    JSONObject item = list.optJSONObject(j);
                    if (item == null || !"progressing".equals(item.optString("status"))) {
                        other++;
                    } else {
                        progressing++;
                    }
                }
            }
            Log.sports("视频红包🎬首屏红包=" + total + "，进行中=" + progressing + "，其他=" + other + "，还有分页=" + hasMore + "#[" + who + "]");

            if (!reserve) {
                Log.sports("视频红包🎬「预约可用视频任务」开关未开启#[" + who + "]");
                return;
            }
            try {
                LoveRewardSupport.query(SCENE, API_RESERVE, RESERVE_PAYLOAD);
                Log.sports("视频红包🎬预约接口返回成功#[" + who + "]");
            } catch (LoveRewardSupport.Stopped e) {
                Log.sports("视频红包🎬预约未成功：" + e.getMessage() + "#[" + who + "]");
            }
        } catch (LoveRewardSupport.Stopped e) {
            Log.sports("视频红包🎬" + e.getMessage() + "#[" + who + "]");
        } catch (Throwable t) {
            Log.error(TAG, "视频红包执行异常:");
            Log.printStackTrace(TAG, t);
        }
    }
}
