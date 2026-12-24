package io.github.stone.sesame.model.task.friend;

import io.github.stone.sesame.hook.ApplicationHook;
import io.github.stone.sesame.util.Log;
import io.github.stone.sesame.util.StringUtil;
import io.github.stone.sesame.util.idMap.UserIdMap;
import de.robv.android.xposed.XposedHelpers;

/**
 * 好友删除（自芝麻粒-Lovesky 1.5.38 的 FriendCleanup.a 移植）。
 *
 * <p>走支付宝原生关系服务：
 * RpcService#getRpcProxy(MobileRelationManageService) → HandleRelationReq
 * （targetUserId / bizType=2 / alipayAccount）→ handleRelation，
 * resultCode == 100 视为删除成功。
 *
 * @return null 表示成功；非 null 为失败原因
 */
public final class FriendDelete {

    private static final String TAG = FriendDelete.class.getSimpleName();

    private static final String RPC_SERVICE = "com.alipay.mobile.framework.service.common.RpcService";
    private static final String RELATION_SERVICE = "com.alipay.mobilerelation.rpc.MobileRelationManageService";
    private static final String HANDLE_REQ = "com.alipay.mobilerelation.biz.shared.req.HandleRelationReq";

    private FriendDelete() {
    }

    public static String delete(String userId, String account) {
        try {
            Object rpcService = ApplicationHook.getServiceObject(RPC_SERVICE);
            if (rpcService == null) {
                return "RpcService 不可用";
            }
            ClassLoader classLoader = ApplicationHook.getClassLoader();
            if (classLoader == null) {
                return "ClassLoader 不可用";
            }
            Class<?> serviceClass = XposedHelpers.findClass(RELATION_SERVICE, classLoader);
            Object proxy = XposedHelpers.callMethod(rpcService, "getRpcProxy", serviceClass);
            Class<?> reqClass = XposedHelpers.findClass(HANDLE_REQ, classLoader);
            Object req = XposedHelpers.newInstance(reqClass);
            XposedHelpers.setObjectField(req, "targetUserId", userId);
            XposedHelpers.setObjectField(req, "bizType", "2");
            if (!StringUtil.isEmpty(account)) {
                XposedHelpers.setObjectField(req, "alipayAccount", account);
            }
            Object result = XposedHelpers.callMethod(proxy, "handleRelation", req);
            if (result == null) {
                return "返回为空";
            }
            int resultCode = readResultCode(result);
            if (resultCode == 100) {
                return null;
            }
            return "(" + resultCode + ")" + readResultDesc(result);
        } catch (Throwable t) {
            Log.printStackTrace(TAG, t);
            String message = t.getMessage();
            return "异常:" + (StringUtil.isEmpty(message) ? t.getClass().getSimpleName() : message);
        }
    }

    /** 服务端删除成功后，清理支付宝进程里的本地好友缓存与 ST 内存好友表。 */
    public static void removeLocalFriend(String userId) {
        if (StringUtil.isEmpty(userId)) {
            return;
        }
        try {
            ClassLoader classLoader = ApplicationHook.getClassLoader();
            Class<?> cacheClass = XposedHelpers.findClass(
                    "com.alipay.mobile.socialcommonsdk.bizdata.UserIndependentCache", classLoader);
            Class<?> daoClass = XposedHelpers.findClass(
                    "com.alipay.mobile.socialcommonsdk.bizdata.contact.data.AliAccountDaoOp", classLoader);
            Object dao;
            try {
                dao = XposedHelpers.callStaticMethod(cacheClass, "getCacheObj",
                        UserIdMap.getCurrentUid(), daoClass);
            } catch (Throwable ignored) {
                dao = XposedHelpers.callStaticMethod(cacheClass, "getCacheObj", daoClass);
            }
            XposedHelpers.callMethod(dao, "deleteAccountById", userId);
        } catch (Throwable t) {
            Log.i(TAG, "removeLocalFriend err: " + userId);
        }
        try {
            UserIdMap.remove(userId);
        } catch (Throwable ignored) {
        }
    }

    private static int readResultCode(Object result) {
        try {
            Object code = XposedHelpers.getObjectField(result, "resultCode");
            if (code instanceof Number) {
                return ((Number) code).intValue();
            }
            if (code != null) {
                return Integer.parseInt(String.valueOf(code).trim());
            }
        } catch (Throwable ignored) {
        }
        return -1;
    }

    private static String readResultDesc(Object result) {
        try {
            Object desc = XposedHelpers.getObjectField(result, "resultDesc");
            if (desc != null) {
                return String.valueOf(desc);
            }
        } catch (Throwable ignored) {
        }
        return "";
    }
}
