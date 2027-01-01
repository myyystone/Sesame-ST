package io.github.stone.sesame.model.task.antOrchard;

import org.json.JSONArray;
import org.json.JSONObject;

import io.github.stone.sesame.util.Log;
import io.github.stone.sesame.util.RandomUtil;
import io.github.stone.sesame.util.Status;
import io.github.stone.sesame.util.TimeUtil;

/**
 * 芭芭农场「百县百品助农行动」（P10 · Love 1.6.9）。
 * <p>完整链路：查助农进度 → 领可领成就档位 → 好农货连抽（最多 3 轮、每轮最多 5 次）→ 再查一次 → 补领新解锁档位。
 * <p>由 {@code AntOrchard.orchardAgriSupport} 开关控制；关闭时仍走 ST 原有 {@code supportAgriDrawAndClaim}，两者不叠加。
 */
public class AgriSupport {

    private static final String TAG = "AgriSupport";

    /** 期次标识（昭通苹果）；服务端会回新的 periodId，这里仅作首次请求参数 */
    private static final String PERIOD_ID = "ZHAOTONG_APPLE";
    private static final String DEFAULT_ACTIVITY_ID = "20261117";
    private static final String DEFAULT_SCENE_CODE = "ORCHARD_GOODS_DRAW";

    /** 连抽一次最多 5 次 */
    private static final int BATCH_MAX = 5;
    /** 单轮最多连抽 3 轮，防死循环 */
    private static final int MAX_BATCH_ROUND = 3;

    private static final String FLAG_SUMMARY = "AgriSupport::summary";

    private AgriSupport() {
    }

    /** 完整跑一遍：查 → 领 → 抽 → 再查 → 补领。 */
    public static void execute() {
        try {
            // 复盘修正：期次不再用 static 共享，避免多账号之间串用；仅在本轮内逐参传递
            String periodId = PERIOD_ID;
            JSONObject first = query(periodId);
            if (first == null) {
                return;
            }
            periodId = first.optString("periodId", periodId);
            int valueBefore = personalInt(first, "supportAgriValue");
            int[] claimBefore = claimAll(first, periodId);
            int claimedBefore = claimBefore[0];
            int unclaimed = claimBefore[1];

            int[] drawResult = draw(first);
            int drawnTimes = drawResult[0];
            int drawnManure = drawResult[1];
            int leftoverDraw = drawResult.length > 2 ? drawResult[2] : 0;
            boolean drawStopped = drawResult.length > 3 && drawResult[3] == 1;

            JSONObject last = first;
            int claimedAfter = 0;
            if (drawnTimes > 0 || claimedBefore > 0) {
                JSONObject again = query(periodId);
                if (again != null) {
                    last = again;
                    int[] claimAfter = claimAll(again, periodId);
                    claimedAfter = claimAfter[0];
                    unclaimed = claimAfter[1];
                }
            }
            // 今日概览（P18 收尾）：只把“被拦/失败打断后确实还剩”的报成没弄完，按设计留给下轮的不报
            if (unclaimed > 0) {
                io.github.stone.sesame.util.ModuleStats.addLeft("农场：助农奖励还有 " + unclaimed + " 档没领到");
            }
            if (drawStopped && leftoverDraw > 0) {
                io.github.stone.sesame.util.ModuleStats.addLeft("农场：助农抽奖还剩 " + leftoverDraw + " 次没抽");
            }

            boolean acted = drawnTimes > 0 || claimedBefore > 0 || claimedAfter > 0;
            if (acted || !Status.hasFlagToday(FLAG_SUMMARY)) {
                Status.flagToday(FLAG_SUMMARY);
                int valueAfter = personalInt(last, "supportAgriValue");
                String stage = personalString(last, "currentStageId");
                int available = personalInt(last, "availableDrawTimes");
                StringBuilder sb = new StringBuilder("芭芭农场🤝助农[值").append(valueBefore);
                if (valueAfter != valueBefore) {
                    sb.append("→").append(valueAfter);
                }
                sb.append("][阶段").append(stageLabel(stage)).append("]");
                if (drawnTimes > 0) {
                    sb.append("#抽奖[").append(drawnTimes).append("次]");
                    if (drawnManure > 0) {
                        sb.append("#获肥[").append(drawnManure).append("g]");
                    }
                }
                sb.append("#剩余[").append(available).append("]");
                Log.orchard(sb.toString());
            }
        } catch (Throwable t) {
            Log.error(TAG, "execute err:");
            Log.printStackTrace(TAG, t);
        }
    }

    /** 查询进度；失败只报当日首次，避免每轮都刷 */
    private static JSONObject query(String periodId) {
        try {
            String res = AntOrchardRpcCall.querySupportAgriActivity(periodId);
            if (res == null || res.isEmpty()) {
                if (!Status.hasFlagToday("AgriSupport::queryNull")) {
                    Status.flagToday("AgriSupport::queryNull");
                    Log.error("助农行动查询失败：无返回");
                }
                return null;
            }
            JSONObject jo = new JSONObject(res);
            JSONObject info = jo.optJSONObject("supportAgriInfo");
            if (info == null) {
                info = jo;
            }
            if (info.optJSONObject("activity") == null && info.optJSONObject("personal") == null) {
                if (!Status.hasFlagToday("AgriSupport::queryFail")) {
                    Status.flagToday("AgriSupport::queryFail");
                    Log.error("助农行动查询失败：" + brief(res));
                }
                return null;
            }
            // 期次由调用方从返回体读取（服务端可能换期），不在此处写共享状态
            return info;
        } catch (Throwable t) {
            Log.error(TAG, "query err:");
            Log.printStackTrace(TAG, t);
            return null;
        }
    }

    /** 逐档领取，服务端一次只认一个 stageId，按返回顺序领取；返回 {已领档数, 该领未领到的档数} */
    private static int[] claimAll(JSONObject res, String periodId) {
        int claimed = 0;
        int unclaimed = 0;
        try {
            JSONObject personal = res.optJSONObject("personal");
            if (personal == null) {
                return new int[]{0, 0};
            }
            JSONArray stages = personal.optJSONArray("stages");
            if (stages == null) {
                return new int[]{0, 0};
            }
            for (int i = 0; i < stages.length(); i++) {
                JSONObject stage = stages.optJSONObject(i);
                if (stage == null || !stage.optBoolean("claimable")) {
                    continue;
                }
                String stageId = stage.optString("stageId");
                if (stageId.isEmpty()) {
                    continue;
                }
                if (claimOne(periodId, stageId, stageRewardName(stage))) {
                    claimed++;
                } else {
                    unclaimed++;
                }
                TimeUtil.sleep(RandomUtil.nextInt(1200, 2600));
            }
        } catch (Throwable t) {
            Log.error(TAG, "claimAll err:");
            Log.printStackTrace(TAG, t);
        }
        return new int[]{claimed, unclaimed};
    }

    private static boolean claimOne(String periodId, String stageId, String prizeName) {
        try {
            String res = AntOrchardRpcCall.claimSupportAgriReward(periodId, stageId);
            if (res == null || res.isEmpty()) {
                return false;
            }
            JSONObject jo = new JSONObject(res);
            if (!jo.optBoolean("success")) {
                Log.i(TAG, "claim " + stageId + " 未成功：" + brief(res));
                return false;
            }
            boolean received = false;
            JSONArray receipts = jo.optJSONArray("itemReceipts");
            if (receipts != null && receipts.length() > 0) {
                JSONObject receipt = receipts.optJSONObject(0);
                received = receipt != null && receipt.optBoolean("completed");
            }
            if (received) {
                Log.orchard("芭芭农场🤝助农[领取][" + stageLabel(stageId) + "][" + prizeName + "]");
            }
            return received;
        } catch (Throwable t) {
            Log.error(TAG, "claimOne err:");
            Log.printStackTrace(TAG, t);
            return false;
        }
    }

    /** 抽奖：按响应里的剩余次数决定连抽几轮；返回 {次数, 肥料, 结束后剩余次数, 是否因失败中断(1/0)} */
    private static int[] draw(JSONObject res) {
        int times = 0;
        int manure = 0;
        int remainAfter = 0;
        int failedStop = 0;
        try {
            int available = personalInt(res, "availableDrawTimes");
            remainAfter = Math.max(0, available);
            if (available <= 0) {
                Log.i(TAG, "助农行动本轮无抽奖次数，跳过刮卡");
                return new int[]{0, 0, 0, 0};
            }
            String activityId = DEFAULT_ACTIVITY_ID;
            String sceneCode = DEFAULT_SCENE_CODE;
            JSONObject activity = res.optJSONObject("activity");
            if (activity != null) {
                String id = activity.optString("drawActivityId");
                String scene = activity.optString("drawScene");
                if (!id.isEmpty()) {
                    activityId = id;
                }
                if (!scene.isEmpty()) {
                    sceneCode = scene;
                }
            }

            int round = 0;
            while (available > 0 && round < MAX_BATCH_ROUND) {
                round++;
                int batch = Math.min(available, BATCH_MAX);
                String batchRes = AntOrchardRpcCall.batchDrawAgriGoods(activityId, sceneCode, batch);
                if (batchRes == null || batchRes.isEmpty()) {
                    failedStop = 1;
                    break;
                }
                JSONObject jo = new JSONObject(batchRes);
                if (!"100000000".equals(jo.optString("code"))) {
                    Log.i(TAG, "batchDraw 未成功：" + brief(batchRes));
                    failedStop = 1;
                    break;
                }
                int okCount = 0;
                int roundManure = 0;
                StringBuilder prizeLine = new StringBuilder();
                JSONArray list = jo.optJSONArray("drawResultList");
                if (list != null) {
                    for (int i = 0; i < list.length(); i++) {
                        JSONObject item = list.optJSONObject(i);
                        if (item == null) {
                            continue;
                        }
                        JSONObject prize = item.optJSONObject("prizeVO");
                        if (prize == null) {
                            continue;
                        }
                        okCount++;
                        roundManure += prizeManure(prize);
                        String label = prizeLabel(prize);
                        if (!label.isEmpty()) {
                            if (prizeLine.length() > 0) {
                                prizeLine.append("+");
                            }
                            prizeLine.append(label);
                        }
                    }
                }
                times += okCount;
                manure += roundManure;
                if (okCount > 0) {
                    String head = okCount > 1 ? okCount + "连抽" : "抽奖";
                    Log.orchard("芭芭农场🤝助农[" + head + "][" + (prizeLine.length() > 0 ? prizeLine : "未知奖品") + "]");
                }
                int balance = drawBalance(jo);
                if (balance >= 0) {
                    available = balance;
                } else {
                    available -= okCount;
                }
                if (okCount == 0) {
                    failedStop = 1;
                    break;
                }
                remainAfter = Math.max(0, available);
                TimeUtil.sleep(RandomUtil.nextInt(2500, 4500));
            }
        } catch (Throwable t) {
            failedStop = 1;
            Log.error(TAG, "draw err:");
            Log.printStackTrace(TAG, t);
        }
        return new int[]{times, manure, remainAfter, failedStop};
    }

    private static int drawBalance(JSONObject jo) {
        JSONObject asset = jo.optJSONObject("drawAsset");
        if (asset != null) {
            if (asset.has("blance")) {
                return asset.optInt("blance", -1);
            }
            if (asset.has("balance")) {
                return asset.optInt("balance", -1);
            }
        }
        return -1;
    }

    private static int prizeManure(JSONObject prize) {
        int count = toInt(prize.optString("decideAwardCount"), 0);
        if (count > 1) {
            return count;
        }
        if (count == 1 && prize.optString("prizeName").contains("肥")) {
            return count;
        }
        return 0;
    }

    private static String prizeLabel(JSONObject prize) {
        String name = prize.optString("prizeName");
        if (name.isEmpty()) {
            return "";
        }
        int count = toInt(prize.optString("decideAwardCount"), 0);
        String label = count > 0 && !name.matches(".*\\d.*") ? name + count : name;
        return label.replaceAll("^肥料(\\d+)$", "$1g").replaceAll("(肥料|肥)$", "g");
    }

    private static String stageRewardName(JSONObject stage) {
        try {
            JSONArray prizes = stage.optJSONArray("prizes");
            if (prizes != null && prizes.length() > 0) {
                JSONObject prize = prizes.optJSONObject(0);
                if (prize != null && prize.optInt("amount", 0) > 0) {
                    return prize.optInt("amount") + "克肥料";
                }
            }
            JSONObject badge = stage.optJSONObject("badge");
            if (badge != null) {
                JSONObject info = badge.optJSONObject("badgeDisplayInfo");
                if (info != null && !info.optString("rewardManureAmount").isEmpty()) {
                    return info.optString("rewardManureAmount") + "克肥料";
                }
            }
        } catch (Throwable ignored) {
        }
        return "成就奖励";
    }

    private static String stageLabel(String stageId) {
        if (stageId == null || stageId.isEmpty()) {
            return "-";
        }
        int idx = stageId.lastIndexOf('_');
        if (idx >= 0 && idx + 1 < stageId.length()) {
            return "Lv." + stageId.substring(idx + 1);
        }
        return stageId;
    }

    private static int personalInt(JSONObject res, String key) {
        JSONObject personal = res.optJSONObject("personal");
        if (personal == null) {
            return 0;
        }
        return personal.optInt(key, 0);
    }

    private static String personalString(JSONObject res, String key) {
        JSONObject personal = res.optJSONObject("personal");
        if (personal == null) {
            return "";
        }
        return personal.optString(key);
    }

    private static int toInt(String s, int def) {
        try {
            return Integer.parseInt(s.trim());
        } catch (Throwable ignored) {
            return def;
        }
    }

    private static String brief(String res) {
        if (res == null) {
            return "null";
        }
        return res.length() > 200 ? res.substring(0, 200) + "…" : res;
    }
}
