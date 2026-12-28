package io.github.stone.sesame.model.task.antMember;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Calendar;

import io.github.stone.sesame.data.ModelFields;
import io.github.stone.sesame.data.modelFieldExt.BooleanModelField;
import io.github.stone.sesame.data.modelFieldExt.IntegerModelField;
import io.github.stone.sesame.data.task.TaskCancelledException;
import io.github.stone.sesame.util.JsonUtil;
import io.github.stone.sesame.util.Log;
import io.github.stone.sesame.util.MessageUtil;
import io.github.stone.sesame.util.Status;
import io.github.stone.sesame.util.TimeUtil;

/**
 * 赚工分（职业权益中心 job-right-center）自动任务，由会员模块在「赚工分」开启时调用。
 * D01，GR 2.1.5：每日签到走 sign_in 组件（固定 code）；任务按 query → apply（拿 recordNo）→ process 提交，
 * 任务列表按小时刷新并限流；遇到风控验证立即中止本轮。
 */
public class ZhuanGongFen {

    private static final String TAG = "ZhuanGongFen";

    /** 小时限流标记前缀：具体标记为 前缀+小时数，每小时一个独立标记 */
    private static final String FLAG_HOUR_PREFIX = "AntMember::zhuanGongFenHour::";
    /** 当天已全部完成任务的标记 */
    private static final String FLAG_ALL_DONE = "AntMember::zhuanGongFenAllDone";
    /** 当天已签到标记 */
    private static final String FLAG_SIGN_IN = "AntMember::zhuanGongFenSignIn";
    /** 当天命中安全验证标记：命中后今天不再重试，避免切号回来反复调接口 */
    private static final String FLAG_RISK_STOP = "AntMember::zhuanGongFenRiskStop";

    private final BooleanModelField enabled;
    private final BooleanModelField signIn;
    private final IntegerModelField interval;

    /** 本轮是否已撞到风控验证（撞到就立刻停，不要连撞） */
    private boolean hitVerifyThisRound;

    public ZhuanGongFen() {
        enabled = new BooleanModelField("zhuanGongFen", "赚工分", false);
        enabled.setDescription("自动完成职业权益中心（赚工分）的每日签到与任务；任务列表按小时限流，遇风控验证立即停止本轮");
        signIn = new BooleanModelField("zhuanGongFenSignIn", "赚工分 | 每日签到", false);
        signIn.setDescription("每天执行一次赚工分签到；需主开关开启");
        signIn.setParentCode("zhuanGongFen");
        interval = new IntegerModelField("zhuanGongFenInterval", "赚工分 | 任务间隔(毫秒)", 1500, 1500, 3000);
        interval.setDescription("每个任务之间的等待时间（毫秒），范围 1500～3000");
        interval.setParentCode("zhuanGongFen");
    }

    /** 把配置项按顺序挂到会员模块的配置页。 */
    public void addFields(ModelFields modelFields) {
        modelFields.addField(enabled);
        modelFields.addField(signIn);
        modelFields.addField(interval);
    }

    public BooleanModelField getEnabledField() {
        return enabled;
    }

    /** 赚工分：签到 + 做任务 */
    public void run() {
        // 今天命中安全验证过，整个赚工分今天不再跑，避免切号回来反复调接口
        if (Status.hasFlagToday(FLAG_RISK_STOP)) {
            return;
        }
        // 签到：调 sign_in 组件，回包带 playSignInResultInfo 才是真的签上了
        if (Boolean.TRUE.equals(signIn.getValue()) && !Status.hasFlagToday(FLAG_SIGN_IN)) {
            try {
                String signResp = AntMemberRpcCall.jiaoFeiCardSignIn();
                if (signResp == null || signResp.isEmpty()) {
                    Log.member("赚工分: 签到失败：无响应");
                } else if (checkVerify(signResp)) {
                    // 签到遇到风控：停止整个赚工分本轮，不再继续任务
                    return;
                } else if (signResp.contains("playSignInResultInfo")
                        && signResp.contains("accumulativeSignInCount")) {
                    Status.flagToday(FLAG_SIGN_IN);
                    int total = extractSignCount(signResp, "accumulativeSignInCount");
                    int cont = extractSignCount(signResp, "continuousSignInCount");
                    Log.member("去赚工分📅签到成功"
                            + (total > 0 ? "#累计[" + total + "天]#连签[" + cont + "天]" : ""));
                } else {
                    // 把服务端原话带出来，否则失败时完全看不出原因
                    String tip = signResp.length() > 200
                            ? signResp.substring(0, 200) + "..." : signResp;
                    Log.member("赚工分: 签到失败：" + tip);
                }
            } catch (TaskCancelledException e) {
                throw e;
            } catch (Throwable th) {
                Log.error(TAG, "zhuanGongFenSignIn err:" + th);
            }
        }
        runTasks();
    }

    /** 赚工分：做任务 */
    private void runTasks() {
        // 按「小时」限流，不是按天：任务列表按小时刷新，
        // 凌晨那轮可能只有 1 个任务，后面几小时还会冒出新的。
        int currentHour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        if (Status.hasFlagToday(FLAG_ALL_DONE) || Status.hasFlagToday(FLAG_HOUR_PREFIX + currentHour)) {
            // 当天已全部做完，或本小时已处理过，不再请求
            return;
        }
        hitVerifyThisRound = false;
        try {
            String resp = AntMemberRpcCall.jiaoFeiCardQueryTask();
            if (resp == null || resp.isEmpty()) {
                Log.member("赚工分: 查询无响应");
                return;
            }
            JSONObject jo = new JSONObject(resp);
            if (checkVerify(jo)) {
                return;
            }
            if (!Boolean.TRUE.equals(MessageUtil.checkResultCode(TAG, jo))) {
                return;
            }
            JSONArray taskList = (JSONArray) JsonUtil.getValueByPathObject(jo,
                    "components.independent_component_task_reward_01961455_independent_component_task_reward_query"
                            + ".content.playTaskOrderInfoList");
            if (taskList == null) {
                Log.member("赚工分: 无任务列表");
                markDoneForToday();
                return;
            }
            int done = 0;
            int pending = 0;
            Integer sleepMs = interval == null ? null : interval.getValue();
            for (int i = 0; i < taskList.length(); i++) {
                JSONObject task = taskList.getJSONObject(i);
                String status = task.optString("taskStatus");
                String advanceType = task.optString("advanceType");
                String code = task.optString("code");
                // finish = 已完成；eventPush = 事件推送型（不能主动提交）
                if ("finish".equals(status) || "eventPush".equals(advanceType) || code.isEmpty()) {
                    continue;
                }
                pending++;
                if (doTask(code)) {
                    done++;
                }
                if (hitVerifyThisRound) {
                    // 本轮撞到验证：立刻停止，不再继续做后面的任务
                    break;
                }
                TimeUtil.sleep(sleepMs == null ? 1500 : sleepMs);
            }
            if (pending == 0) {
                // 列表里没有任何待办 ⇒ 当天的活干完了，后续轮次不必再请求
                Log.member("去赚工分✅全部完成#今日无待办任务");
                markDoneForToday();
                return;
            }
            if (hitVerifyThisRound) {
                // 本轮撞到验证：不写小时标记，下一轮直接重试（用户可能已手动过验证）
                Log.member("去赚工分⚠️本轮完成任务[" + done + "个]#待办[" + pending + "个]#因验证中断");
                return;
            }
            Log.member("去赚工分🪙本轮完成任务[" + done + "个]#待办[" + pending + "个]");
            // 记录本小时已处理，同一小时内不再重复
            Status.flagToday(FLAG_HOUR_PREFIX + currentHour);
        } catch (TaskCancelledException e) {
            throw e;
        } catch (Throwable th) {
            Log.error(TAG, "runZhuanGongFenTasks err:" + th);
        }
    }

    /** 标记当天已无待办任务，后续轮次直接跳过 */
    private static void markDoneForToday() {
        Status.flagToday(FLAG_ALL_DONE);
    }

    /** 单个任务：apply 拿 recordNo → process 提交。返回是否真的拿到工分。 */
    private boolean doTask(String code) {
        try {
            String applyResp = AntMemberRpcCall.jiaoFeiCardApplyTask(code);
            if (applyResp == null || applyResp.isEmpty()) {
                return false;
            }
            JSONObject applyJo = new JSONObject(applyResp);
            if (checkVerify(applyJo)) {
                return false;
            }
            if (!Boolean.TRUE.equals(MessageUtil.checkResultCode(TAG, applyJo))) {
                return false;
            }
            String recordNo = JsonUtil.getValueByPath(applyJo,
                    "components.independent_component_task_reward_01961455_independent_component_task_reward_apply"
                            + ".content.claimedTask.recordNo");
            if (recordNo == null || recordNo.isEmpty()) {
                return false;
            }
            String processResp = AntMemberRpcCall.jiaoFeiCardProcessTask(code, recordNo);
            if (processResp == null || processResp.isEmpty()) {
                return false;
            }
            JSONObject processJo = new JSONObject(processResp);
            if (checkVerify(processJo)) {
                return false;
            }
            if (!Boolean.TRUE.equals(MessageUtil.checkResultCode(TAG, processJo))) {
                return false;
            }
            JSONObject displayInfo = (JSONObject) JsonUtil.getValueByPathObject(processJo,
                    "components.independent_component_task_reward_01961455_independent_component_task_reward_process"
                            + ".content.processedTask.displayInfo");
            if (displayInfo != null) {
                Log.member("去赚工分🧾完成[" + displayInfo.optString("activityName") + "]#获得["
                        + displayInfo.optString("activityValue") + displayInfo.optString("activitySubTitle") + "]");
            }
            return true;
        } catch (TaskCancelledException e) {
            throw e;
        } catch (Throwable th) {
            Log.error(TAG, "doZhuanGongFenTask err:" + th);
            return false;
        }
    }

    /**
     * 识别风控验证要求：同时兼容 ST 现有 1009 与 GR 的文本提示。
     * 命中后立刻停，并记住今天不再重试（避免切号回来反复调接口）。
     */
    private boolean checkVerify(JSONObject jo) {
        if (jo == null) {
            return false;
        }
        if (MessageUtil.isSecurityVerify(jo)) {
            hitVerifyThisRound = true;
            Status.flagToday(FLAG_RISK_STOP);
            Log.member("赚工分: 触发风控验证，已记住今天不再跑");
            return true;
        }
        String text = jo.toString();
        if (text.contains("请进行验证") || text.contains("操作安全")) {
            hitVerifyThisRound = true;
            Status.flagToday(FLAG_RISK_STOP);
            Log.member("赚工分: 触发风控验证，已记住今天不再跑");
            return true;
        }
        return false;
    }

    /** 原始回包文本的风控判断（签到回包不强制按 JSON 解析）。 */
    private boolean checkVerify(String raw) {
        if (raw == null || raw.isEmpty()) {
            return false;
        }
        try {
            if (checkVerify(new JSONObject(raw))) {
                return true;
            }
        } catch (Throwable ignored) {
        }
        if (raw.contains("请进行验证") || raw.contains("操作安全")) {
            hitVerifyThisRound = true;
            Status.flagToday(FLAG_RISK_STOP);
            Log.member("赚工分: 触发风控验证，已记住今天不再跑");
            return true;
        }
        return false;
    }

    /** 从签到响应里抠出某个计数字段的值，取不到返回 -1 */
    private static int extractSignCount(String resp, String key) {
        try {
            int idx = resp.indexOf("\"" + key + "\"");
            if (idx < 0) {
                return -1;
            }
            int colon = resp.indexOf(':', idx);
            if (colon < 0) {
                return -1;
            }
            int end = colon + 1;
            while (end < resp.length()
                    && (resp.charAt(end) == ' ' || resp.charAt(end) == '\t')) {
                end++;
            }
            int start = end;
            while (end < resp.length() && Character.isDigit(resp.charAt(end))) {
                end++;
            }
            if (end == start) {
                return -1;
            }
            return Integer.parseInt(resp.substring(start, end));
        } catch (Throwable ignore) {
            return -1;
        }
    }
}
