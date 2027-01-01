package io.github.stone.sesame.util;

/**
 * 风控事件「功能名」映射表（v21233 今日概览分类用）：
 * 把 RPC 接口名 + 请求参数翻成用户看得懂的中文功能名（如「医疗健康查询」「赚工分」「芝麻树」）。
 *
 * <p>只做字符串匹配、不发请求、不改任何流程；没登记的接口返回 null，页面归到「其他」。
 * 规则按顺序匹配，先命中先用；新增接口时在这里补一行即可。
 */
public final class RiskSceneMap {

    private RiskSceneMap() {
    }

    /** 规则：text 里包含任一关键字 → 功能名 */
    private static final String[][] RULES = {
            // ===== 金豆（放最前：金豆复用农场/游戏中心接口，靠请求参数里的 source/sceneCode/bizType 区分） =====
            {"\"source\":\"babafarm\"", "金豆"},
            {"\"sceneCode\":\"GOLDEN_BEAN", "金豆"},
            {"\"sceneCode\":\"GOLDENBEAN\"", "金豆乐园"},
            {"\"bizType\":\"GOLDENBEAN\"", "金豆乐园"},
            {"\"source\":\"gameFramework\"", "金豆乐园"},
            // ===== 森林 =====
            {"query_forest_energy", "医疗健康查询"},
            {"produce_forest_energy", "医疗健康查询"},
            {"harvest_forest_energy", "医疗健康查询"},
            {"queryPvpHomeInfo", "1V1竞猜"},
            {"receivePvpRewards", "1V1竞猜"},
            {"matchEnergyChallenge", "1V1竞猜"},
            {"submitQuizAnswer", "1V1竞猜"},
            {"claimQuizReward", "1V1竞猜"},
            {"queryAdContent", "1V1竞猜"},
            {"consumeProp", "倍卡/道具"},
            {"collectProp", "倍卡/道具"},
            {"collectRebornEnergy", "复活能量"},
            {"forFriendCollectEnergy", "帮好友收能量"},
            {"antmember.forest.h5.collectEnergy", "收能量"},
            {"forest.h5.collectEnergy", "收能量"},
            // ===== 会员 =====
            {"independent_component_task_reward_01961455", "赚工分"},
            {"independent_component_sign_in_01961456", "赚工分"},
            {"ZHIMA_TREE", "芝麻树"},
            {"RENT_GREEN_TASK", "芝麻树"},
            {"AlchemyRpcManager", "炼金"},
            {"membertask.h5", "会员任务"},
            {"biz.rpc.member.h5", "会员权益"},
            {"sportshealth.biz.rpc", "运动金币任务"},
            // ===== 庄园 =====
            {"antfarm.doFarmTask", "饲料任务"},
            {"antfarm.listFarmTask", "饲料任务"},
            {"finishTaskantfarm", "饲料任务"},
            {"antfarm.receiveFarmTaskAward", "饲料任务"},
            {"antfarm.feedAnimal", "喂食"},
            {"antfarm.feedFriendAnimal", "帮喂好友"},
            {"antfarm.makeSnack", "厨房做面包"},
            {"antfarm.cook", "厨房做饭"},
            {"antfarm.enterKitchen", "厨房"},
            {"antfarm.sleep", "睡觉"},
            {"antfarm.wakeUp", "睡觉"},
            {"antfarm.recordFarmGame", "庄园游戏"},
            {"antfarm.initFarmGame", "庄园游戏"},
            // ===== 农场 =====
            {"orchardSpreadManure", "农场施肥"},
            {"orchardListTask", "农场任务"},
            {"listTaskantorchard", "农场任务"},
            {"finishTaskantorchard", "农场任务"},
            {"receiveTaskAwardantorchard", "农场任务"},
            {"antorchard", "农场其他"},
            {"antfarm.orchard", "农场其他"},
            // ===== 金豆 =====
            {"goldenbean", "金豆"},
            // ===== 其他任务 / 领奖励 =====
            {"promoprod.task", "其他任务领奖励"},
            {"promoprod.applet", "其他任务领奖励"},
            {"payawardprod", "其他任务领奖励"},
            // ===== 运动 =====
            {"sportsplay.biz.rpc.walk.receiveEvent", "运动宝箱"},
            {"sportsplay", "运动走路"},
            {"neverland", "运动乐园"},
            {"antsports", "运动"},
            {"tiyubiz", "运动"},
            // ===== 物种 / 海洋 / 新村 =====
            {"antdodo", "物种"},
            {"antaifish", "海洋"},
            {"antocean", "海洋"},
            {"antstall", "新村"},
            // ===== 游戏中心 / 权益 =====
            {"charitygamecenter", "游戏中心"},
            {"gamecenteruprod", "游戏中心"},
            {"gameevent", "游戏中心"},
            {"antcommonweal.exchange", "权益兑换"},
            {"antiep.finishTask", "通用任务"},
            {"antiep.receiveTaskAward", "通用任务"}
    };

    /**
     * 把一次风控响应对应的接口 + 请求参数翻成中文功能名；没登记返回 null。
     *
     * @param method      RPC 接口名（可能为 null）
     * @param requestArgs 请求参数原文（可能为 null）
     */
    public static String sceneOf(String method, String requestArgs) {
        try {
            String text = (method == null ? "" : method) + "\n" + (requestArgs == null ? "" : requestArgs);
            if (text.trim().isEmpty()) {
                return null;
            }
            for (String[] rule : RULES) {
                if (text.contains(rule[0])) {
                    return rule[1];
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }
}
