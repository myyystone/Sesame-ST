package io.github.stone.sesame.util;

import org.json.JSONObject;

import java.util.Set;

import io.github.stone.sesame.data.ConfigV2;
import io.github.stone.sesame.model.base.TaskCommon;
import io.github.stone.sesame.data.ModelFields;
import io.github.stone.sesame.data.modelFieldExt.SelectModelField;
import io.github.stone.sesame.model.task.antGame.TaskAlternative;
import io.github.stone.sesame.model.task.antMember.AntMember;
import io.github.stone.sesame.util.idMap.UserIdMap;

public class MessageUtil {
    private static final String[] FAIL_TEXT_FIELDS = {
            "desc", "resultDesc", "resultView", "memo", "errorMsg", "errorMessage", "resultMsg"
    };

    private static final String TAG = MessageUtil.class.getSimpleName();
    private static final String UNKNOWN_TAG = "Unknown TAG";

    /** 400000040「不支持rpc调用」；它不等于任务做不了，见 {@link TaskAlternative}。 */
    public static final String CODE_UNSUPPORTED_RPC = "400000040";

    /**
     * 是否服务端繁忙：`resultCode=102` 或文案为"服务器正在开小差"。
     * 这类错误是临时性的，既不该拉黑，也不该几秒内连续重试。
     */
    public static boolean isServerBusy(JSONObject jo) {
        if (jo == null) {
            return false;
        }
        if ("102".equals(jo.optString("resultCode", "").trim())) {
            return true;
        }
        return jo.optString("memo", "").contains("服务器正在开小差");
    }

    /** 失败响应是否命中"接口不支持调用"（按错误码优先，文案兜底）。 */
    public static boolean isUnsupportedRpc(JSONObject jo) {
        if (jo == null) {
            return false;
        }
        if (CODE_UNSUPPORTED_RPC.equals(jo.optString("code", "").trim())
                || CODE_UNSUPPORTED_RPC.equals(jo.optString("errorCode", "").trim())) {
            return true;
        }
        String desc = jo.optString("desc", "");
        return desc.contains("不支持rpc调用") || desc.contains("不支持RPC调用");
    }

    /**
     * 是否命中安全验证（风控）：服务端返回 error=1009「为了保障您的操作安全，请进行验证后继续。」。
     * 该类失败不代表任务逻辑完成，不输出完成日志，也不计入每日执行次数。
     */
    public static boolean isSecurityVerify(JSONObject jo) {
        if (jo == null) {
            return false;
        }
        boolean hit = jo.optInt("error") == 1009 || "1009".equals(jo.optString("errorTip", "").trim());
        if (hit) {
            // v21233：风控计数改由 RPC 桥对每条响应统一记一次（noteRiskFromRpcResponse），这里不再重复计数
            // P19（D55）：命中风控(1009)时给当前模块整体降速 5 分钟（只降速，不改判定/执行）
            try {
                io.github.stone.sesame.model.base.TaskRateLimiter.reportModuleRisk(
                        ModuleStats.currentModule(), 1000L);
            } catch (Throwable ignored) {
            }
        }
        return hit;
    }

    public static JSONObject newJSONObject(String str) {
        if (str == null || str.trim().isEmpty()) {
            return null;
        }
        try {
            return new JSONObject(str);
        } catch (Throwable t) {
            Log.error(TAG, "newJSONObject err:");
            Log.printStackTrace(TAG, t);
        }
        return null;
    }

    // ==================== P20（D64）：错误输出降噪（照 F 3.9.7；只改记不记日志，不改任何判定） ====================

    private static final Set<String> LOG_ONCE_KEYS = java.util.concurrent.ConcurrentHashMap.newKeySet();

    /** 同一 key 每天只打印一次（风控/预期业务结果/繁忙等降噪用） */
    public static boolean shouldLogOncePerDay(String key) {
        try {
            return LOG_ONCE_KEYS.add(Log.getFormatDate() + '#' + key);
        } catch (Throwable t) {
            return true;
        }
    }

    // ==================== v21233 今日概览：风控分类（类型 / 功能名） ====================

    /** 风控类型：安全验证（1009 编号） */
    public static final String RISK_KIND_1009 = "1009";
    /** 风控类型：验证文案（无 1009 编号，但文案要求验证） */
    public static final String RISK_KIND_TEXT = "text";

    /** 识别验证文案时扫描的字段（只扫这些标准文案字段，不扫整包，避免正常数据误判） */
    private static final String[] RISK_TEXT_FIELDS = {
            "errorMessage", "errorMsg", "resultDesc", "resultMsg", "desc", "memo", "msg", "sub_msg"
    };

    /** 验证文案关键词（与 1009 同等对待的提示语） */
    private static final String[] RISK_TEXT_KEYWORDS = {
            "验证后继续", "人气太旺", "请进行验证", "操作安全", "访问被拒绝", "操作频繁", "安全验证"
    };

    /**
     * 识别一条响应属于哪类风控：{@link #RISK_KIND_1009} / {@link #RISK_KIND_TEXT} / null（不是风控）。
     * 只做识别，不计数、不改判定；限流/繁忙（102、系统繁忙）不算风控。
     * v21238：成功响应一律不算风控（防止正常返回的 desc/memo 里带“安全验证”等字样被误计）。
     */
    public static String riskKindOf(JSONObject jo) {
        if (jo == null) {
            return null;
        }
        if (looksSuccess(jo)) {
            return null;
        }
        if (looksLikeRiskControlFields(jo)) {
            return RISK_KIND_1009;
        }
        JSONObject data = jo.optJSONObject("data");
        if (data != null && looksLikeRiskControlFields(data)) {
            return RISK_KIND_1009;
        }
        if (containsRiskText(jo) || (data != null && containsRiskText(data))) {
            return RISK_KIND_TEXT;
        }
        return null;
    }

    /** 响应是否明确成功（success / isSuccess 为真，或 resultCode 为成功码）；成功响应不参与风控识别 */
    private static boolean looksSuccess(JSONObject jo) {
        if (jo == null) {
            return false;
        }
        if (jo.optBoolean("success", false) || jo.optBoolean("isSuccess", false)) {
            return true;
        }
        String rc = jo.optString("resultCode", "").trim();
        return "SUCCESS".equalsIgnoreCase(rc) || "100".equals(rc) || "200".equals(rc) || "00000".equals(rc);
    }

    private static boolean containsRiskText(JSONObject jo) {
        for (String field : RISK_TEXT_FIELDS) {
            String text = jo.optString(field, "");
            if (text.isEmpty()) {
                continue;
            }
            for (String keyword : RISK_TEXT_KEYWORDS) {
                if (text.contains(keyword)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * 今日概览风控计数（v21233）：RPC 桥每拿到一条响应调用一次，每条响应最多记一次。
     * 只读识别 + 计数，不改响应内容、不改任何流程；识别失败静默忽略。
     */
    public static void noteRiskFromRpcResponse(String method, String requestArgs, String response) {
        try {
            if (response == null || response.isEmpty()) {
                return;
            }
            JSONObject jo = new JSONObject(response);
            String kind = riskKindOf(jo);
            if (kind == null) {
                return;
            }
            String scene = RiskSceneMap.sceneOf(method, requestArgs);
            ModuleStats.noteRisk(kind, scene);
        } catch (Throwable ignored) {
        }
    }

    /** 纯识别风控（1009 / 验证后继续 / 人气太旺），不计数、不改判定；风控计数由 RPC 桥统一做（v21233） */
    private static boolean looksLikeRiskControl(JSONObject jo) {
        if (jo == null) {
            return false;
        }
        if (looksLikeRiskControlFields(jo)) {
            return true;
        }
        JSONObject data = jo.optJSONObject("data");
        return data != null && looksLikeRiskControlFields(data);
    }

    private static boolean looksLikeRiskControlFields(JSONObject jo) {
        String[] fields = {"error", "errorTip", "code", "resultCode"};
        for (String field : fields) {
            if ("1009".equals(jo.optString(field, "").trim())) {
                return true;
            }
        }
        String msg = jo.optString("errorMessage", "");
        return msg.contains("验证后继续") || msg.contains("人气太旺");
    }

    /** 已领取/已完结这类幂等应答不是故障：不打印 */
    public static boolean isAlreadyDone(JSONObject jo) {
        if (jo == null) {
            return false;
        }
        for (String field : FAIL_TEXT_FIELDS) {
            String text = jo.optString(field, "");
            if (text.isEmpty()) {
                continue;
            }
            if (text.contains("已领取") || text.contains("已完结")
                    || text.contains("无法重复领取") || text.contains("重复领取")
                    || text.contains("已经领取") || text.contains("已领完")) {
                return true;
            }
        }
        return false;
    }

    /**
     * 可预期的业务结果：不是程序故障，不进异常日志（照 F 3.9.7：次数上限、饲料槽满、任务未完成、
     * 今日已满、非好友、小鸡已起床等常态返回）。
     */
    public static boolean isExpectedBusinessResult(JSONObject jo) {
        if (jo == null) {
            return false;
        }
        if ("UNREGISTER".equals(jo.optString("userStatus", "").trim())) {
            return true;
        }
        String[] codeFields = {"resultCode", "errorCode", "code"};
        for (String field : codeFields) {
            String code = jo.optString(field, "").trim();
            switch (code) {
                case "B_NOT_OPEN_SHOP":
                case "B_USER_SHOP_OPENING":
                case "10000801":
                case "MAP_BRANCH_STATUS_WRONG":
                case "AE13116030004263":
                case "2600000021":
                case "USER_PATROL_CURRENT_NODE_DIFFERENT":
                case "RAIN_ENERGY_GRANTED_CHANCE_NOT_ENOUGH":
                case "RAIN_ENERGY_DAILY_CHANCE_NOT_ENOUGH":
                case "RAIN_ENERGY_GRANT_CHANCE_NOT_ENOUGH":
                case "RAIN_ENERGY_GRANT_EXCEED":
                case "TEAM_NOT_ACTIVATED":
                case "CLUB_MEMBER_TRADE_PROTECT":
                case "NO_TOUCH_CHANCE":
                case "CAMP_TRIGGER_ERROR":
                case "400000004":
                case "600000027":
                case "600000028":
                case "600000031":
                case "331":
                case "311":
                case "3D16":
                case "DRAW_MACHINE01":
                case "NPC_ANIMAL05":
                case "BUSINESS_CONCURRENCE_INTERCEPT":
                    return true;
                default:
            }
        }
        for (String field : FAIL_TEXT_FIELDS) {
            String text = jo.optString(field, "");
            if (text.contains("次数超过限制") || text.contains("已全部满额")) {
                return true;
            }
            if (text.contains("有效的合约条款不存在") || text.contains("用户资产不足")
                    || text.contains("暂无可用机会")) {
                return true;
            }
            if (text.contains("非好友") || text.contains("该行动已打卡")
                    || text.contains("小鸡已经起床")
                    || text.contains("未绑定淘宝账号") || text.contains("淘宝账户未绑定")) {
                return true;
            }
            if (text.contains("有能量球收取失败") && !jo.optBoolean("retriable", false)) {
                return true;
            }
            if (text.contains("次数超过上限") || text.contains("没有可砸蛋机会")
                    || text.contains("加饭卡生效中") || text.contains("无状态转换处理")) {
                return true;
            }
            if (text.contains("饲料槽已满") || text.contains("还没吃完")
                    || text.contains("任务未完成") || text.contains("今日已满")
                    || text.contains("给Ta一段独处的时间吧") || text.contains("抽奖次数不足")
                    || text.contains("每天只能赠送一个好友")) {
                return true;
            }
        }
        return false;
    }

    /** 日志里只保留 JSON 前后各 200 字符，避免整包失败应答把错误日志撑爆 */
    private static String briefJson(String s) {
        if (s == null) {
            return "null";
        }
        if (s.length() <= 400) {
            return s;
        }
        return s.substring(0, 200) + "...(len=" + s.length() + ")..." + s.substring(s.length() - 200);
    }

    /** 无明确失败文案时的兜底记录：风控/预期业务结果不再整段打印 JSON */
    private static void logUnclassifiedFailure(String tag, JSONObject jo) {
        try {
            if (jo == null) {
                return;
            }
            if (looksLikeRiskControl(jo)) {
                if (shouldLogOncePerDay("risk::" + tag)) {
                    Log.i(tag, "命中风控(1009)，同类响应今日不再打印");
                }
                return;
            }
            if (isExpectedBusinessResult(jo)) {
                return;
            }
            if (!isServerBusy(jo)) {
                Log.i(tag, briefJson(jo.toString()));
            }
        } catch (Throwable ignored) {
        }
    }

    /**
     * RPC 响应缺 success/isSuccess 时统一出口（P20 D64，照 F 3.9.7）：
     * 风控、广告位、预期业务结果不进异常日志；其余截断请求/响应后记错误。
     */
    public static void logRpcResponseWithoutSuccess(String prefix, int id, String method, String request, String response) {
        JSONObject jo = null;
        try {
            jo = new JSONObject(response);
        } catch (Throwable ignored) {
        }
        if (looksLikeRiskControl(jo)) {
            if (shouldLogOncePerDay("rpc::" + method)) {
                Log.i("风控1009 | method: " + method + "，同类响应今日不再打印");
            }
            Log.debug(prefix + " risk | id: " + id + " | method: " + method + " | args: " + request + " | data: " + response);
            return;
        }
        if (isAdResponse(method, jo)) {
            Log.debug(prefix + " ad | id: " + id + " | method: " + method + " | data: " + StringUtil.truncate(response, 200));
            return;
        }
        if (isExpectedBusinessResult(jo)) {
            Log.debug(prefix + " expected | id: " + id + " | method: " + method + " | args: " + request + " | data: " + response);
            return;
        }
        Log.error(prefix + " | id: " + id + " | method: " + method
                + " args: " + StringUtil.truncate(request, 300) + " | data: " + StringUtil.truncate(response, 300));
    }

    /** 支付宝广告位 SDK 的响应：无库存/无广告时固定返回 sspErrorMsg，属正常业务态 */
    private static boolean isAdResponse(String method, JSONObject jo) {
        if (method != null && method.startsWith("com.alipay.adexchange")) {
            return true;
        }
        return jo != null && jo.has("sspErrorMsg");
    }

    public static void printErrorMessage(String tag, JSONObject jo, String errorMessageField) {
        try {
            String errMsg = tag + " error:";
            String memo = jo.getString(errorMessageField);
            // P20（D64）：照 F 3.9.7 错误输出降噪（只改记不记日志，不改判定）
            if (memo.contains(TaskCommon.FOREST_RESTRICT_NOTICE)) {
                return;
            }
            if (isAlreadyDone(jo)) {
                return;
            }
            if (looksLikeRiskControl(jo)) {
                if (shouldLogOncePerDay("risk::" + tag)) {
                    Log.i(tag, "命中风控(1009)，同类响应今日不再打印");
                }
                return;
            }
            if (isExpectedBusinessResult(jo)) {
                if (shouldLogOncePerDay("expected::" + tag + "::" + memo)) {
                    Log.i(tag, memo);
                }
                return;
            }
            if (isUnsupportedRpc(jo)) {
                if (shouldLogOncePerDay("unsupported::" + tag)) {
                    Log.error(tag + ", " + briefJson(jo.toString()));
                }
                return;
            }
            if (isServerBusy(jo)) {
                if (!shouldLogOncePerDay("busy::" + tag)) {
                    return;
                }
                Log.error(tag + ", " + briefJson(jo.toString()));
                return;
            }
            Log.record(errMsg + memo);
            Log.error(memo, briefJson(jo.toString()));
        } catch (Throwable t) {
            Log.error(TAG, "printErrorMessage err:");
            Log.printStackTrace(TAG, t);
        }
    }

    public static Boolean checkMemo(JSONObject jo) {
        return checkMemo(UNKNOWN_TAG, jo);
    }

    public static Boolean checkMemo(String tag, JSONObject jo) {
        try {
            String memo = jo.optString("memo");
            // 部分RPC成功时memo为"成功"(如orchardLazyIndex)
            if (!"SUCCESS".equals(memo) && !"成功".equals(memo)) {
                if (jo.has("memo")) {
                    printErrorMessage(tag, jo, "memo");
                } else {
                    Log.i(tag, jo.toString());
                }
                return false;
            }
            return true;
        } catch (Throwable t) {
            Log.error(TAG, "checkMemo err:");
            Log.printStackTrace(TAG, t);
        }
        return false;
    }

    public static Boolean checkResultCode(JSONObject jo) {
        return checkResultCode(UNKNOWN_TAG, jo);
    }

    public static Boolean checkResultCode(String tag, JSONObject jo) {
        try {
            /// 添加空值检查
            if (jo == null) {
                Log.i(tag, "JSON对象为空");
                return false;
            }

            if (jo.optBoolean("success") && jo.optString("desc").equals("处理成功")) {
                return true;
            }

            Object resultCode = jo.opt("resultCode");
            if (resultCode == null) {
                Log.i(tag, jo.toString());
                return false;
            }
            if (resultCode instanceof Integer) {
                return checkResultCodeInteger(tag, jo);
            } else if (resultCode instanceof String) {
                return checkResultCodeString(tag, jo);
            }
            Log.i(tag, jo.toString());
            return false;
        } catch (Throwable t) {
            Log.error(TAG, "checkResultCode err:");
            Log.printStackTrace(TAG, t);
        }
        return false;
    }

    public static Boolean checkResultCodeString(String tag, JSONObject jo) {
        try {
            String resultCode = jo.optString("resultCode");
            if (!resultCode.equalsIgnoreCase("SUCCESS") && !resultCode.equals("100")) {
                if (jo.has("resultDesc")) {
                    printErrorMessage(tag, jo, "resultDesc");
                } else if (jo.has("resultView")) {
                    printErrorMessage(tag, jo, "resultView");
                } else {
                    Log.i(tag, jo.toString());
                }
                return false;
            }
            return true;
        } catch (Throwable t) {
            Log.error(TAG, "checkResultCodeString err:");
            Log.printStackTrace(TAG, t);
        }
        return false;
    }

    public static Boolean checkResultCodeInteger(String tag, JSONObject jo) {
        try {
            int resultCode = jo.optInt("resultCode");
            if (resultCode != 200) {
                if (jo.has("resultMsg")) {
                    printErrorMessage(tag, jo, "resultMsg");
                } else {
                    Log.i(tag, jo.toString());
                }
                return false;
            }
            return true;
        } catch (Throwable t) {
            Log.error(TAG, "checkResultCodeInteger err:");
            Log.printStackTrace(TAG, t);
        }
        return false;
    }

    public static Boolean checkSuccess(JSONObject jo) {
        return checkSuccess(UNKNOWN_TAG, jo);
    }

    public static Boolean checkSuccess(String tag, JSONObject jo) {
        try {
            if (!jo.optBoolean("success") && !jo.optBoolean("isSuccess")) {
                if (jo.has("errorMsg")) {
                    printErrorMessage(tag, jo, "errorMsg");
                } else if (jo.has("errorMessage")) {
                    printErrorMessage(tag, jo, "errorMessage");
                } else if (jo.has("desc")) {
                    printErrorMessage(tag, jo, "desc");
                } else if (jo.has("resultDesc")) {
                    printErrorMessage(tag, jo, "resultDesc");
                } else if (jo.has("resultView")) {
                    printErrorMessage(tag, jo, "resultView");
                } else {
                    Log.i(tag, jo.toString());
                }
                return false;
            }
            return true;
        } catch (Throwable t) {
            Log.error(TAG, "checkSuccess err:");
            Log.printStackTrace(TAG, t);
        }
        return false;
    }

    /**
     * 任务列表（listTitle）的中文名称，用于日志与设置界面显示；未登记的返回原值。
     *
     * <p>与 {@link #checkResultCodeAndMarkTaskBlackList} 里各 case 的备注保持一致。
     */
    public static String getTaskListName(String listTitle) {
        if (listTitle == null || listTitle.isEmpty()) {
            return "";
        }
        switch (listTitle) {
            case "AntForestVitalityTaskList":
                return "活力值";
            case "AntForestHuntTaskList":
                return "森林抽抽乐";
            case "MonopolyTaskList":
                return "保护地";
            case "AntFarmDoFarmTaskList":
                return "饲料";
            case "AntFarmDrawMachineTaskList":
                return "装扮抽抽乐";
            case "AntFarmChickenChefTaskList":
                return "小鸡大厨";
            case "AntDodoTaskList":
                return "神奇物种";
            case "AntOceanAntiepTaskList":
                return "海洋普通任务";
            case "AntOceanFishBlackList":
                return "海洋去摸鱼";
            case "AntOrchardTaskList":
                return "肥料";
            case "AntOrchardDrawTaskList":
                return "农场抽抽乐";
            case "GoldenBeansTaskList":
                return "金豆";
            case "AntStallTaskList":
                return "新村";
            case "AntSportsTaskList":
                return "运动";
            case "AntMemberTaskList":
                return "会员";
            case "WelfareFundTaskList":
                return "福利金";
            case "GoldTicketTaskList":
                return "黄金票任务";
            case "MemberCreditSesameTaskList":
                return "芝麻信用芝麻粒";
            default:
                return listTitle;
        }
    }

    /**
     * 按任务列表来源输出日志：森林类写森林日志，庄园/农场类写庄园日志，其余写其他日志。
     */
    public static void logByTaskList(String listTitle, String message) {
        switch (listTitle == null ? "" : listTitle) {
            case "AntForestVitalityTaskList":
            case "AntForestHuntTaskList":
            case "MonopolyTaskList":
            case "AntDodoTaskList":
            case "AntOceanAntiepTaskList":
            case "AntOceanFishBlackList":
                Log.forest(message);
                break;
            case "AntFarmDoFarmTaskList":
            case "AntFarmDrawMachineTaskList":
            case "AntFarmChickenChefTaskList":
            case "AntOrchardTaskList":
            case "AntOrchardDrawTaskList":
                Log.farm(message);
                break;
            case "GoldenBeansTaskList":
                Log.goldenBeans(message);
                break;
            default:
                Log.other(message);
        }
    }

    public static void checkResultCodeAndMarkTaskBlackList(String listTitle, String taskTitle, JSONObject jo) {
        try {
            if (jo == null) {
                Log.i(listTitle, "JSON对象为空");
                return;
            }
            // 服务端繁忙(102)属临时故障，不拉黑
            if (isServerBusy(jo)) {
                return;
            }
            //标记是否加黑
            boolean canAddBlackList = false;

            //共性返回失败关键字
            if (jo.has("desc")) {
                String desc = jo.optString("desc");
                if (desc.contains("不支持rpc调用") || desc.contains("不支持RPC调用")) {
                    canAddBlackList = true;
                }
            }

            //这里根据对应任务返回异常的值精准设置拉黑条件
            switch (listTitle) {
                //蚂蚁森林活力值任务AntForestV2
                case "AntForestVitalityTaskList":
                    if (canAddBlackList) {
                        MarkTaskBlackList("AntForestV2", listTitle, "蚂蚁森林活力值任务", taskTitle);
                    }
                    break;

                //蚂蚁森林抽抽乐任务AntForestV2
                case "AntForestHuntTaskList":
                    if (canAddBlackList) {
                        MarkTaskBlackList("AntForestV2", listTitle, "蚂蚁森林抽抽乐任务", taskTitle);
                    }
                    break;

                //蚂蚁森林保护地任务
                case "MonopolyTaskList":
                    if (canAddBlackList) {
                        MarkTaskBlackList("AntForestV2", listTitle, "蚂蚁森林保护地任务", taskTitle);
                    }
                    break;

                //庄园饲料任务AntFarm
                case "AntFarmDoFarmTaskList":
                    if (jo.has("memo")) {
                        String memo = jo.optString("memo");
                        if (memo.contains("服务器正在开小差，请稍后再试～")) {
                            canAddBlackList = true;
                        }
                    }
                    if (canAddBlackList) {
                        MarkTaskBlackList("AntFarm", listTitle, "庄园饲料任务", taskTitle);
                    }
                    break;

                //庄园装扮抽抽乐任务AntFarm
                case "AntFarmDrawMachineTaskList":
                    if (jo.has("memo")) {
                        String memo = jo.optString("memo");
                        if (memo.contains("服务器正在开小差，请稍后再试～")) {
                            canAddBlackList = true;
                        }
                    }
                    if (canAddBlackList) {
                        MarkTaskBlackList("AntFarm", listTitle, "庄园装扮抽抽乐任务", taskTitle);
                    }
                    break;

                //庄园小鸡大厨任务AntFarm
                case "AntFarmChickenChefTaskList":
                    if (jo.has("memo")) {
                        String memo = jo.optString("memo");
                        if (memo.contains("服务器正在开小差，请稍后再试～")) {
                            canAddBlackList = true;
                        }
                    }
                    if (canAddBlackList) {
                        MarkTaskBlackList("AntFarm", listTitle, "庄园小鸡大厨任务", taskTitle);
                    }
                    break;

                //神奇物种任务AntDodo
                case "AntDodoTaskList":
                    if (canAddBlackList) {
                        MarkTaskBlackList("AntDodo", listTitle, "神奇物种任务", taskTitle);
                    }
                    break;

                //神奇海洋普通任务AntOcean
                case "AntOceanAntiepTaskList":
                    if (canAddBlackList) {
                        MarkTaskBlackList("AntOcean", listTitle, "神奇海洋普通任务", taskTitle);
                    }
                    break;

                //神奇海洋去摸鱼任务AntOcean
                case "AntOceanFishBlackList":
                    if (canAddBlackList) {
                        MarkTaskBlackList("AntOcean", listTitle, "神奇海洋去摸鱼任务", taskTitle);
                    }
                    break;

                //农场肥料任务AntOrchard
                case "AntOrchardTaskList":
                    if (jo.has("desc")) {
                        String desc = jo.optString("desc");
                        if (desc.contains("任务全局配置不存在")) {
                            canAddBlackList = true;
                        }
                    }
                    if (canAddBlackList) {
                        MarkTaskBlackList("AntOrchard", listTitle, "农场肥料任务", taskTitle);
                    }
                    break;

                //农场抽抽乐任务AntOrchardDrawTime
                case "AntOrchardDrawTaskList":
                    if (canAddBlackList) {
                        MarkTaskBlackList("AntOrchard", listTitle, "农场抽抽乐任务", taskTitle);
                    }
                    break;

                // 金豆任务（由独立 GoldenBeansModule 维护）
                case "GoldenBeansTaskList":
                    if (canAddBlackList) {
                        MarkTaskBlackList("GoldenBeansModule", listTitle, "金豆任务", taskTitle);
                    }
                    break;

                //新村任务AntStall
                case "AntStallTaskList":
                    if (canAddBlackList) {
                        MarkTaskBlackList("AntStall", listTitle, "新村任务", taskTitle);
                    }
                    break;

                //运动任务AntSports
                case "AntSportsTaskList":
                    if (jo.has("errorCode")) {
                        String errorCode = jo.optString("errorCode");
                        // {"ariverRpcTraceId":"21a4804717677001946607240e1734","errorCode":"TASK_ID_INVALID","errorMsg":"海豚任务id非法","retryable":false,"success":false}
                        if (errorCode.contains("TASK_ID_INVALID")) {
                            canAddBlackList = true;
                        }

                    }
                    if (jo.has("errorMsg")) {
                        String errorMsg = jo.optString("errorMsg");
                        if (errorMsg.contains("海豚活动触发不可重试错误")) {
                            canAddBlackList = true;
                        }
                    }
                    if (canAddBlackList) {
                        MarkTaskBlackList("AntSports", listTitle, "运动任务", taskTitle);
                    }
                    break;

                //会员任务AntMember
                case "AntMemberTaskList":
                    if (canAddBlackList) {
                        MarkTaskBlackList("AntMember", listTitle, "会员任务", taskTitle);

                    }
                    break;

                //网商银行福利金任务AntMember（C0019）
                case "WelfareFundTaskList":
                    if (canAddBlackList) {
                        MarkTaskBlackList("AntMember", listTitle, "福利金任务", taskTitle);
                    }
                    break;

                //黄金票任务AntMember（C0022）
                case "GoldTicketTaskList":
                    if (canAddBlackList) {
                        MarkTaskBlackList("AntMember", listTitle, "黄金票任务", taskTitle);
                    }
                    break;

                //会员芝麻信用任务芝麻粒AntMember
                case "MemberCreditSesameTaskList":
                    if (jo.has("resultView")) {
                        String resultView = jo.optString("resultView");
                        if (resultView.contains("不是有效的入参") || resultView.contains("存在进行中的生活记录")|| resultView.contains("生活记录模板不存在")) {
                            canAddBlackList = true;
                        }
                    }
                    if (canAddBlackList) {
                        MarkTaskBlackList("AntMember", listTitle, "会员芝麻信用任务芝麻粒", taskTitle);
                    }
                    break;

            }
        } catch (Throwable t) {
            Log.error(TAG, "checkSuccess err:");
            Log.printStackTrace(TAG, t);
        }
    }

    public static void MarkTaskBlackList(String ModelFieldsType, String listTitle, String TaskListName, String taskTitle) {
        ConfigV2 config = ConfigV2.INSTANCE;
        ModelFields TaskModelFields = config.getModelFieldsMap().get(ModelFieldsType);
        SelectModelField TaskSelectModelField = (SelectModelField) TaskModelFields.get(listTitle);
        if (TaskSelectModelField == null) {
            Log.record("添加" + TaskListName + "黑名单失败：" + taskTitle);
            Log.error("添加" + TaskListName + "黑名单失败：" + taskTitle);
            return;
        }
        if (!TaskSelectModelField.contains(taskTitle)) {
            TaskSelectModelField.add(taskTitle, 0); // 数组类型忽略count，传0
        }
        if (ConfigV2.save(UserIdMap.getCurrentUid(), false)) {
            Log.record("自动拉黑🏴在[" + TaskListName + "]中添加[" + taskTitle + "]黑名单:" + TaskSelectModelField.getValue());
        } else {
            Log.record("添加" + TaskListName + "黑名单失败：" + taskTitle);
            Log.error("添加" + TaskListName + "黑名单失败：" + taskTitle);
        }
    }

}
