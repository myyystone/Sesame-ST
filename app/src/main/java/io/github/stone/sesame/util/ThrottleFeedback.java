package io.github.stone.sesame.util;

import io.github.stone.sesame.model.base.TaskRateLimiter;

/**
 * RPC 失败退避联动（P19 · D55，照 F 3.9.7 ThrottleFeedback 移植，去掉 ServerGuard 依赖）。
 *
 * <p>把「请求是否失败」「是否命中风控」两类信号接到公共节流器 {@link TaskRateLimiter}：
 * <ul>
 *   <li>桥层每个请求发出前：{@link #awaitBefore(String)} —— 只有该接口处于退避态、或当前模块被
 *       风控降速时才等一会儿，正常态零等待；</li>
 *   <li>桥层请求失败（异常 / 无响应 / 应答带错误）：{@link #onRpcFailure(String)} —— 该接口下次自动放慢；</li>
 *   <li>桥层请求正常成功：{@link #onRpcSuccess(String)} —— 复位该接口退避；</li>
 *   <li>命中风控(1009)：由 {@code MessageUtil.isSecurityVerify} 调
 *       {@link TaskRateLimiter#reportModuleRisk(String, long)} 给当前模块整体降速 5 分钟。</li>
 * </ul>
 *
 * <p>key 统一用 {@code "rpc." + method}，与各模块手工 {@code TaskRateLimiter.await("模块.接口")} 互不干扰。
 */
public final class ThrottleFeedback {

    /** 失败后的基础退避间隔；首次失败即为 2 倍，之后翻倍，桥层上限 15s。 */
    private static final long BASE_INTERVAL_MS = 1000L;

    private ThrottleFeedback() {
    }

    /** 构造节流键；method 为空时返回 null，调用方据此跳过。 */
    public static String keyOf(String method) {
        return method == null || method.isEmpty() ? null : "rpc." + method;
    }

    /** 请求发出前调用：只有该接口处于失败退避态（或当前模块被风控降速）时才等待，正常态零等待。 */
    public static void awaitBefore(String method) {
        String key = keyOf(method);
        if (key == null) {
            return;
        }
        try {
            TaskRateLimiter.awaitIfBackoff(key, ModuleStats.currentModule());
        } catch (Throwable ignored) {
            // 退避只是降速，任何异常都不能挡住真正的请求
        }
    }

    /** 请求失败（异常 / 空响应 / 应答错误）回报：让该接口后续调用自动降速。 */
    public static void onRpcFailure(String method) {
        String key = keyOf(method);
        if (key == null) {
            return;
        }
        try {
            TaskRateLimiter.reportFailure(key, BASE_INTERVAL_MS);
        } catch (Throwable ignored) {
        }
    }

    /** 请求正常成功回报：复位该接口的退避。 */
    public static void onRpcSuccess(String method) {
        String key = keyOf(method);
        if (key == null) {
            return;
        }
        try {
            TaskRateLimiter.reportSuccess(key);
        } catch (Throwable ignored) {
        }
    }

    /** 该接口当前是否处于退避态（供日志/观察）。 */
    public static boolean isBackingOff(String method) {
        String key = keyOf(method);
        return key != null && TaskRateLimiter.hasBackoff(key);
    }
}
