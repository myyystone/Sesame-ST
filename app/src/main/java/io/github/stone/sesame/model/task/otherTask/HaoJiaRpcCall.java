package io.github.stone.sesame.model.task.otherTask;

import org.json.JSONObject;

import java.util.Iterator;

import io.github.stone.sesame.hook.ApplicationHook;

/**
 * 好家无忧卡接口。
 *
 * <p>2026-12-27 按 love 1.6.9 {@code HaoJiaRpcCall} 换成活动页当前协议（P14）：
 * <ul>
 *   <li>{@code operationParamIdentify}：independent_component_program2026062903615094</li>
 *   <li>签到组件：independent_component_sign_in_03386004_...</li>
 *   <li>任务组件：independent_component_task_reward_v2_03385041_...</li>
 *   <li>body 与组件体都不再带 {@code channel}；组件体为空时传空对象</li>
 *   <li>任务从「只有 apply」改为 apply（领 recordNo）→ process（提交完成）两段式</li>
 * </ul>
 */
public final class HaoJiaRpcCall {

    /** 好家缴费金活动页当前使用的组件程序 ID */
    private static final String OPERATION_PARAM_ID = "independent_component_program2026062903615094";
    private static final String SIGN_COMPONENT_PREFIX = "independent_component_sign_in_03386004";
    private static final String TASK_COMPONENT_PREFIX = "independent_component_task_reward_v2_03385041";

    private HaoJiaRpcCall() {
    }

    /** 查询签到状态。 */
    public static String querySignIn() throws Exception {
        return request(SIGN_COMPONENT_PREFIX + "_independent_component_sign_in_recall", null);
    }

    /** 执行签到。 */
    public static String doSignIn(String code) throws Exception {
        JSONObject body = new JSONObject();
        body.put("code", code);
        return request(SIGN_COMPONENT_PREFIX + "_independent_component_sign_in", body);
    }

    /** 查询任务列表。 */
    public static String queryTaskList() throws Exception {
        return request(TASK_COMPONENT_PREFIX + "_independent_component_task_reward_query", null);
    }

    /** 任务领取：拿到 recordNo。 */
    public static String applyTask(String code) throws Exception {
        JSONObject body = new JSONObject();
        body.put("code", code);
        return request(TASK_COMPONENT_PREFIX + "_independent_component_task_reward_apply", body);
    }

    /** 任务提交完成：带 apply 拿到的 recordNo。 */
    public static String processTask(String code, String recordNo) throws Exception {
        JSONObject body = new JSONObject();
        body.put("code", code);
        body.put("recordNo", recordNo);
        return request(TASK_COMPONENT_PREFIX + "_independent_component_task_reward_process", body);
    }

    private static String request(String componentCode, JSONObject param) throws Exception {
        JSONObject componentBody = new JSONObject();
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
        body.put("components", components);
        body.put("operationParamIdentify", OPERATION_PARAM_ID);
        body.put("source", "jiaofei");
        return ApplicationHook.requestString("alipay.imasp.program.programInvoke", "[" + body + "]");
    }
}
