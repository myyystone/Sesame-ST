package io.github.stone.sesame.model.task.antForest;

import org.json.JSONArray;
import org.json.JSONObject;

import io.github.stone.sesame.hook.ApplicationHook;
import io.github.stone.sesame.util.Log;
import io.github.stone.sesame.util.Status;
import io.github.stone.sesame.util.TimeUtil;

/**
 * 绿植浏览任务（GUANG_TASK，页面上叫「浏览精选商品赚水滴」）与绿植页浇水。
 * 移植自 Love 1.6.3 GreenPlantBrowse。
 */
public class GreenPlantBrowse {

    private static final String TAG = GreenPlantBrowse.class.getSimpleName();

    /** 只处理这一个任务 */
    private static final String TASK_CODE = "GUANG_TASK";

    /** 当日已完成的标记：一天只做一次，重跑不再翻页也不再领奖 */
    private static final String FLAG_DONE = "forest::marketBrowseDone";

    private static final int FIRST_PAGE = 2;
    private static final int LAST_PAGE = 3;
    private static final int PAGE_SIZE = 20;
    private static final long PAGE_INTERVAL_MS = 7000L;
    private static final long STAY_BEFORE_AWARD_MS = 21000L;

    private GreenPlantBrowse() {
    }

    /**
     * 跑一轮；调用方按开关决定是否调用。
     */
    public static void run() {
        try {
            if (Status.hasFlagToday(FLAG_DONE)) {
                Log.record("绿植浏览⏭️今日已做，跳过");
                return;
            }
            JSONObject task = queryGuangTask();
            if (task == null) {
                Log.record("绿植浏览⏭️任务列表中无此任务，跳过");
                return;
            }
            if (task.optBoolean("completed", false)) {
                Status.flagToday(FLAG_DONE);
                Log.record("绿植浏览⏭️服务端已是已完成，跳过");
                return;
            }
            browseFeeds();
            TimeUtil.sleep(STAY_BEFORE_AWARD_MS);
            if (receiveAward()) {
                Status.flagToday(FLAG_DONE);
            } else {
                Log.forest("绿植浏览⚠️领奖失败#下次重试");
            }
        } catch (Throwable t) {
            Log.err(TAG, "run err:", t);
        }
    }

    /** 在任务列表里找 GUANG_TASK；找不到（今日已下线）返回 null */
    private static JSONObject queryGuangTask() {
        JSONObject jo = parse(rpc("com.alipay.ugshopping.biz.service.rpc.plant.PlantFacade.queryPlantTaskList",
                "[{\"bizType\":\"forestMemberCorp\",\"chInfo\":\"forestWater\"}]"));
        JSONArray list = jo == null ? null : jo.optJSONArray("taskList");
        for (int i = 0; list != null && i < list.length(); i++) {
            JSONObject task = list.optJSONObject(i);
            if (task != null && TASK_CODE.equals(task.optString("taskCode"))) {
                return task;
            }
        }
        return null;
    }

    /** 按官方轨迹浏览：翻第 2、3 页，页间停留 */
    private static void browseFeeds() {
        for (int page = FIRST_PAGE; page <= LAST_PAGE; page++) {
            JSONObject jo = parse(rpc("com.alipay.ugshopping.biz.service.rpc.plant.PlantFacade.queryPlantFeedsItemList",
                    "[{\"bizType\":\"forestMemberCorp\",\"blackItemIds\":[],\"chInfo\":\"forestWater\","
                            + "\"pageNum\":" + page + ",\"pageSize\":" + PAGE_SIZE + ","
                            + "\"sessionId\":\"forestWater\",\"version\":\"forest_oasis_v2\"}]"));
            JSONArray items = jo == null ? null : jo.optJSONArray("itemDTOList");
            if (items == null || items.length() == 0) {
                break;
            }
            TimeUtil.sleep(PAGE_INTERVAL_MS);
        }
    }

    /**
     * 给绿植浇一次水（森林活力值任务「每日浇水免费拿绿植」的真实完成动作）。
     * 依据抓包：进绿植页先拉第 1 页商品流，随后 plantAward(awardType=WATER, awardSpeed=ten) 即浇水本身。
     *
     * @return 浇水接口是否回成功；任务是否真完成仍由调用方按森林任务列表探针确认
     */
    public static boolean waterOnce() {
        // 先调绿植任务列表初始化活动流（否则 plantAward 返回 PLANT_WATER_FLOW_ERROR: userActivityFlowInfo is null）
        rpc("com.alipay.ugshopping.biz.service.rpc.plant.PlantFacade.queryPlantTaskList",
                "[{\"bizType\":\"forestMemberCorp\",\"chInfo\":\"forestWater\"}]");
        rpc("com.alipay.ugshopping.biz.service.rpc.plant.PlantFacade.queryPlantFeedsItemList",
                "[{\"bizType\":\"forestMemberCorp\",\"blackItemIds\":[],\"chInfo\":\"forestWater\","
                        + "\"pageNum\":1,\"pageSize\":" + PAGE_SIZE + ","
                        + "\"sessionId\":\"forestWater\",\"version\":\"forest_oasis_v2\"}]");
        String waterRaw = rpc("com.alipay.ugshopping.biz.service.rpc.plant.PlantFacade.plantAward",
                "[{\"awardSpeed\":\"ten\",\"awardType\":\"WATER\",\"source\":\"forestWater\"}]");
        Log.i(TAG, "waterOnce plantAward resp=" + (waterRaw == null ? ""
                : (waterRaw.length() > 600 ? waterRaw.substring(0, 600) + "…" : waterRaw)));
        JSONObject jo = parse(waterRaw);
        if (jo != null && (jo.optBoolean("success") || "SUCCESS".equals(jo.optString("resultCode")))) {
            Log.forest("绿植浇水💧已浇水#awardWater[" + jo.optString("awardWater", "?") + "]");
            return true;
        }
        Log.forest("绿植浇水⚠️浇水未成功#下次重试");
        return false;
    }

    /** 领奖：awardType 传任务类型，响应里的 awardResult 即本次奖励数 */
    private static boolean receiveAward() {
        JSONObject jo = parse(rpc("com.alipay.ugshopping.biz.service.rpc.plant.PlantFacade.plantAward",
                "[{\"awardType\":\"" + TASK_CODE + "\",\"source\":\"forestWater\"}]"));
        if (jo != null && (jo.optBoolean("success") || "SUCCESS".equals(jo.optString("resultCode")))) {
            Log.forest("绿植浏览🛒完成#三项收益[能量15g|积分5|水滴" + jo.optString("awardResult", "?") + "]");
            return true;
        }
        return false;
    }

    private static String rpc(String operationType, String requestData) {
        return ApplicationHook.requestString(operationType, requestData);
    }

    /** 这族接口回 resultCode:SUCCESS 且不带 desc，故按 resultCode 判定；解析失败返回 null */
    private static JSONObject parse(String raw) {
        if (raw == null || raw.isEmpty()) {
            return null;
        }
        try {
            return new JSONObject(raw);
        } catch (Throwable t) {
            String brief = raw.length() > 200 ? raw.substring(0, 200) + "..." : raw;
            Log.err(TAG, "响应解析失败:" + brief, t);
            return null;
        }
    }
}
