package io.github.stone.sesame.rpc.bridge;

import org.json.JSONException;
import org.json.JSONObject;
import io.github.stone.sesame.data.RuntimeInfo;
import io.github.stone.sesame.entity.RpcEntity;
import io.github.stone.sesame.hook.ApplicationHook;
import io.github.stone.sesame.data.SettingsStore;
import io.github.stone.sesame.model.base.TaskCommon;
import io.github.stone.sesame.rpc.intervallimit.RpcIntervalLimit;
import io.github.stone.sesame.util.*;
import io.github.stone.sesame.util.idMap.UserIdMap;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

public class OldRpcBridge implements RpcBridge {

    private static final String TAG = OldRpcBridge.class.getSimpleName();

    private ClassLoader loader;

    private Class<?> h5PageClazz;

    private Method rpcCallMethod;

    private Method getResponseMethod;

    private Object curH5PageImpl;

    @Override
    public RpcVersion getVersion() {
        return RpcVersion.NEW;
    }

    public void load() throws Exception {
        loader = ApplicationHook.getClassLoader();
        try {
            h5PageClazz = loader.loadClass(ClassUtil.H5PAGE_NAME);
            Log.i(TAG, "rpc loadClass successfully");
        } catch (ClassNotFoundException t) {
            Log.error(TAG, "rpc loadClass err:");
            Log.printStackTrace(TAG, t);
            throw new RuntimeException(t);
        } catch (Throwable t) {
            Log.error(TAG, "rpc loadClass err:");
            Log.printStackTrace(TAG, t);
            throw t;
        }
        if (rpcCallMethod == null) {
            try {
                rpcCallMethod = loader.loadClass("com.alipay.mobile.nebulaappproxy.api.rpc.H5RpcUtil").getMethod(
                        "rpcCall", String.class, String.class, String.class,
                        boolean.class, loader.loadClass(ClassUtil.JSON_OBJECT_NAME), String.class, boolean.class, h5PageClazz,
                        int.class, String.class, boolean.class, int.class, String.class);
                getResponseMethod = loader.loadClass("com.alipay.mobile.nebulaappproxy.api.rpc.H5Response").getMethod("getResponse");
                Log.i(TAG, "get oldRpcCallMethod successfully");
            } catch (Exception e) {
                Log.error(TAG, "get oldRpcCallMethod err:");
                throw e;
            }
        }
    }

    @Override
    public void unload() {
        getResponseMethod = null;
        rpcCallMethod = null;
        h5PageClazz = null;
        loader = null;
    }

    public String requestString(RpcEntity rpcEntity, int tryCount, int retryInterval) {
        RpcEntity resRpcEntity = requestObject(rpcEntity, tryCount, retryInterval);
        if (resRpcEntity != null) {
            return resRpcEntity.getResponseString();
        }
        return null;
    }

    @Override
    public RpcEntity requestObject(RpcEntity rpcEntity, int tryCount, int retryInterval) {
        if (ApplicationHook.isOffline()) {
            return null;
        }
        int id = rpcEntity.hashCode();
        String method = rpcEntity.getRequestMethod();
        String args = rpcEntity.getRequestData();
        final String requestUid = UserIdMap.getCurrentUid();
        try {
            int count = 0;
            do {
                count++;
                Object resp;
                try {
                    io.github.stone.sesame.util.ThrottleFeedback.awaitBefore(method);
                    RpcIntervalLimit.enterIntervalLimit(method);
                    if (rpcCallMethod.getParameterTypes().length == 12) {
                        resp = rpcCallMethod.invoke(
                                null, method, args, "", true, null, null, false, curH5PageImpl, 0, "", false, -1);
                    } else {
                        resp = rpcCallMethod.invoke(
                                null, method, args, "", true, null, null, false, curH5PageImpl, 0, "", false, -1, "");
                    }
                } catch (Throwable t) {
                    rpcEntity.setError();
                    Log.error("old rpc request | id: " + id + " | method: " + method + " err:");
                    Log.printStackTrace(t);
                    if (t instanceof InvocationTargetException) {
                        Throwable cause = t.getCause();
                        if (cause != null) {
                            String msg = cause.getMessage();
                            if (!StringUtil.isEmpty(msg)) {
                                if (msg.contains("登录超时")) {
                                    if (!ApplicationHook.isOffline()) {
                                        ApplicationHook.setOffline(true);
                                        NotificationUtil.updateStatusText("登录超时");
                                        if (SettingsStore.getTimeoutRestart().getValue()) {
                                            Log.record("尝试重新登录");
                                            ApplicationHook.reLoginByBroadcast();
                                        }
                                    }
                                } else if (msg.contains("[1004]") && "alipay.antmember.forest.h5.collectEnergy".equals(method)) {
                                    if (SettingsStore.getWaitWhenException().getValue() > 0) {
                                        long waitTime = System.currentTimeMillis() + SettingsStore.getWaitWhenException().getValue();
                                        RuntimeInfo.getInstance().put(RuntimeInfo.RuntimeInfoKey.ForestPauseTime, waitTime);
                                        NotificationUtil.updateStatusText("异常");
                                        Log.record("触发异常,等待至" + TimeUtil.getCommonDate(waitTime));
                                        Log.error("触发异常,等待至" + TimeUtil.getCommonDate(waitTime));
                                    }
                                    if (retryInterval < 0) {
                                        try {
                                            Thread.sleep(600 + RandomUtil.delay());
                                        } catch (InterruptedException e) {
                                            Log.printStackTrace(e);
                                        }
                                    } else if (retryInterval > 0) {
                                        try {
                                            Thread.sleep(retryInterval);
                                        } catch (InterruptedException e) {
                                            Log.printStackTrace(e);
                                        }
                                    }
                                } else if (msg.contains("MMTPException")) {
                                    try {
                                        String jsonString = "{\"resultCode\":\"FAIL\",\"memo\":\"MMTPException\",\"resultDesc\":\"MMTPException\"}";
                                        rpcEntity.setResponseObject(new JSONObject(jsonString), jsonString);
                                        return rpcEntity;
                                    } catch (JSONException e) {
                                        Log.printStackTrace(e);
                                    }
                                    if (retryInterval < 0) {
                                        try {
                                            Thread.sleep(600 + RandomUtil.delay());
                                        } catch (InterruptedException e) {
                                            Log.printStackTrace(e);
                                        }
                                    } else if (retryInterval > 0) {
                                        try {
                                            Thread.sleep(retryInterval);
                                        } catch (InterruptedException e) {
                                            Log.printStackTrace(e);
                                        }
                                    }
                                    continue;
                                }
                            }
                        }
                    }
                    return null;
                }
                try {
                    String resultStr = (String) getResponseMethod.invoke(resp);
                    JSONObject resultObject = new JSONObject(resultStr);
                    rpcEntity.setResponseObject(resultObject, resultStr);
                    // v21233 今日概览：每条响应统一识别风控并计数一次（只读识别，不改响应/流程）
                    try {
                        MessageUtil.noteRiskFromRpcResponse(method, args, resultStr);
                    } catch (Throwable ignored) {
                    }
                    try {
                        String resultDesc = resultObject.optString("resultDesc", "");
                        if (resultDesc.isEmpty()) {
                            resultDesc = resultObject.optString("errorMessage", "");
                        }
                        if (resultDesc.isEmpty()) {
                            resultDesc = resultStr;
                        }
                        TaskCommon.checkForestRestrictFromRpc(method, resultDesc, requestUid);
                    } catch (Throwable ignored) {
                    }
                    if (resultObject.optString("memo", "").contains("系统繁忙")) {
                        ApplicationHook.setOffline(true);
                        NotificationUtil.updateStatusText("系统繁忙，可能需要滑动验证");
                        Log.record("系统繁忙，可能需要滑动验证");
                        io.github.stone.sesame.util.ThrottleFeedback.onRpcFailure(method);
                        return null;
                    }
                    if (!resultObject.optBoolean("success")
                            && !resultObject.optBoolean("isSuccess")) {
                        rpcEntity.setError();
                        // P20（D64）：缺 success 的响应走统一降噪出口（风控/广告位/预期结果不进异常日志，其余截断）
                        MessageUtil.logRpcResponseWithoutSuccess("old rpc response", id, method, args, rpcEntity.getResponseString());
                    }
                    // P19（D55）：桥层退避反馈——成功复位、失败（含 1009）让该接口下次放慢
                    if (rpcEntity.getHasError()) {
                        io.github.stone.sesame.util.ThrottleFeedback.onRpcFailure(method);
                    } else {
                        io.github.stone.sesame.util.ThrottleFeedback.onRpcSuccess(method);
                    }
                    return rpcEntity;
                } catch (Throwable t) {
                    io.github.stone.sesame.util.ThrottleFeedback.onRpcFailure(method);
                    Log.error("old rpc response | id: " + id + " | method: " + method + " get err:");
                }
                return null;
            } while (count < tryCount);
            return null;
        } finally {
            Log.i("Old RPC\n方法: " + method + "\n参数: " + args + "\n数据: " + rpcEntity.getResponseString() + "\n");
        }
    }

}
