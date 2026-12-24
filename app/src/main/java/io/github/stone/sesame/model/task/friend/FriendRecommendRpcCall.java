package io.github.stone.sesame.model.task.friend;

import java.util.ArrayList;
import java.util.List;

import de.robv.android.xposed.XposedHelpers;
import io.github.stone.sesame.hook.ApplicationHook;
import io.github.stone.sesame.util.Log;
import io.github.stone.sesame.util.StringUtil;

/**
 * 支付宝「可能认识的人 / 好友推荐」（2026-12-11 自 love 1.5.39 移植）。
 *
 * <p>接口：RpcService#getRpcProxy(RelationRecommendRpc)#getRecommendList
 */
public final class FriendRecommendRpcCall {

    private static final String TAG = "FriendRecommendRpc";

    private FriendRecommendRpcCall() {
    }

    /** 推荐好友资料（字段取不到时为 null）。 */
    public static final class RecUser {
        public String userId;
        public String name;
        public String headImg;
        public String realNameStatus;

        boolean noAvatar() {
            return headImg != null && StringUtil.isEmpty(headImg);
        }

        boolean notRealName() {
            if (realNameStatus == null) {
                return false;
            }
            String v = realNameStatus.trim().toLowerCase();
            return "0".equals(v) || "false".equals(v) || "no".equals(v) || "n".equals(v);
        }
    }

    public static List<String> getRecommendUserIds() {
        List<String> ids = new ArrayList<>();
        for (RecUser u : getRecommendUsers()) {
            if (!StringUtil.isEmpty(u.userId)) {
                ids.add(u.userId);
            }
        }
        return ids;
    }

    @SuppressWarnings("unchecked")
    public static List<RecUser> getRecommendUsers() {
        List<RecUser> users = new ArrayList<>();
        try {
            ClassLoader cl = ApplicationHook.getClassLoader();
            if (cl == null) {
                return users;
            }
            Object rpcService = ApplicationHook.getServiceObject(
                    "com.alipay.mobile.framework.service.common.RpcService");
            if (rpcService == null) {
                return users;
            }
            Class<?> rpcClass = XposedHelpers.findClass(
                    "com.alipay.mobilerelation.rpc.RelationRecommendRpc", cl);
            if (rpcClass == null) {
                return users;
            }
            Object proxy = XposedHelpers.callMethod(rpcService, "getRpcProxy", rpcClass);
            if (proxy == null) {
                return users;
            }
            Class<?> reqClass = XposedHelpers.findClass(
                    "com.alipay.mobilerelation.rpc.protobuf.request.RelationRecommendRequest", cl);
            if (reqClass == null) {
                return users;
            }
            Object req = XposedHelpers.newInstance(reqClass);
            XposedHelpers.setObjectField(req, "bizId", "");
            XposedHelpers.setObjectField(req, "queryNo", "");
            XposedHelpers.setObjectField(req, "sceneId", "");
            XposedHelpers.setObjectField(req, "allowQueryContact", "");

            Object result = XposedHelpers.callMethod(proxy, "getRecommendList", req);
            if (result == null) {
                return users;
            }
            Object code = XposedHelpers.getObjectField(result, "resultCode");
            Object desc = XposedHelpers.getObjectField(result, "resultDesc");
            List<Object> list = (List<Object>) XposedHelpers.getObjectField(result, "recommendUserInfoList");
            if (list != null) {
                for (Object item : list) {
                    if (item == null) {
                        continue;
                    }
                    RecUser u = new RecUser();
                    u.userId = str(XposedHelpers.getObjectField(item, "userId"));
                    u.name = firstNonEmpty(
                            str(XposedHelpers.getObjectField(item, "viewName")),
                            str(XposedHelpers.getObjectField(item, "remark")));
                    u.headImg = strNullable(XposedHelpers.getObjectField(item, "headImg"));
                    u.realNameStatus = strNullable(XposedHelpers.getObjectField(item, "realNameStatus"));
                    if (!StringUtil.isEmpty(u.userId)) {
                        users.add(u);
                    }
                }
            }
            Log.i(TAG, "getRecommendList 返回 code=" + code + " desc=" + desc + " 推荐人数=" + users.size());
        } catch (Throwable t) {
            Log.i(TAG, "getRecommendList 异常: " + t);
        }
        return users;
    }

    private static String str(Object v) {
        return v == null ? "" : String.valueOf(v);
    }

    private static String strNullable(Object v) {
        return v == null ? null : String.valueOf(v);
    }

    private static String firstNonEmpty(String a, String b) {
        return StringUtil.isEmpty(a) ? b : a;
    }
}
