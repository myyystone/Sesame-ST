package io.github.stone.sesame.model.task.otherTask;

import org.json.JSONObject;

import java.util.Iterator;

import io.github.stone.sesame.hook.ApplicationHook;

/**
 * 好家无忧卡接口（自 love 1.5.38/1.5.39 的 {@code HaoJiaRpcCall} 移植）。
 *
 * <p>走支付宝「缴费频道」的小程序组件调用：channel=jiaofei_card_promo，
 * operationParamIdentify=independent_component_program2023082800847098。
 */
public final class HaoJiaRpcCall {

    private static final String CHANNEL = "jiaofei_card_promo";
    private static final String OPERATION_PARAM_ID = "independent_component_program2023082800847098";

    private HaoJiaRpcCall() {
    }

    /** 查询签到状态。 */
    public static String querySignIn() throws Exception {
        return request("independent_component_sign_in_00966139_independent_component_sign_in_recall", null);
    }

    /** 执行签到。 */
    public static String doSignIn(String code) throws Exception {
        JSONObject param = new JSONObject();
        param.put("code", code);
        return request("independent_component_sign_in_00966139_independent_component_sign_in", param);
    }

    /** 查询任务列表。 */
    public static String queryTaskList() throws Exception {
        return request("independent_component_task_reward_00793835_independent_component_task_reward_query", null);
    }

    /** 申请（完成）任务。 */
    public static String applyTask(String code) throws Exception {
        JSONObject param = new JSONObject();
        param.put("code", code);
        return request("independent_component_task_reward_00793835_independent_component_task_reward_apply", param);
    }

    private static String request(String componentCode, JSONObject param) throws Exception {
        JSONObject componentBody = new JSONObject();
        componentBody.put("channel", CHANNEL);
        if (param != null) {
            Iterator<String> keys = param.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                componentBody.put(key, param.get(key));
            }
        }
        JSONObject components = new JSONObject();
        components.put(componentCode, componentBody);

        JSONObject body = new JSONObject();
        body.put("channel", CHANNEL);
        body.put("components", components);
        body.put("operationParamIdentify", OPERATION_PARAM_ID);
        body.put("source", "jiaofei");
        return ApplicationHook.requestString("alipay.imasp.program.programInvoke", "[" + body + "]");
    }
}
