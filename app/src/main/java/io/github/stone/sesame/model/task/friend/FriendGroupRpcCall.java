package io.github.stone.sesame.model.task.friend;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import de.robv.android.xposed.XposedHelpers;
import io.github.stone.sesame.hook.ApplicationHook;
import io.github.stone.sesame.util.FileUtil;
import io.github.stone.sesame.util.Log;
import io.github.stone.sesame.util.StringUtil;

/**
 * 支付宝群好友数据源（2026-12-11 自 love 1.5.39 移植）。
 *
 * <p>群列表/群成员在本地 contactsdb（GroupInfoDaoOp）里，本地读取不发请求；
 * 设置页运行在模块进程读不到支付宝库，所以由支付宝进程抓取后落盘 friendGroupList.json。
 */
public final class FriendGroupRpcCall {

    private static final String TAG = "FriendGroup";
    private static final String CACHE_DAO = "com.alipay.mobile.socialcommonsdk.bizdata.group.data.GroupInfoDaoOp";
    private static final String CACHE_HELPER = "com.alipay.mobile.socialcommonsdk.bizdata.UserIndependentCache";
    private static final String FILE_NAME = "friendGroupList.json";

    private FriendGroupRpcCall() {
    }

    private static File groupFile() {
        return new File(FileUtil.CONFIG_DIRECTORY_FILE, FILE_NAME);
    }

    /** 群条目。 */
    public static final class Group {
        public final String groupId;
        public final String groupName;
        public final int memberCount;

        Group(String groupId, String groupName, int memberCount) {
            this.groupId = groupId;
            this.groupName = groupName;
            this.memberCount = memberCount;
        }
    }

    /** 设置页用：读取上次抓取到的群列表（可能为空）。 */
    public static List<Group> listGroups() {
        List<Group> groups = new ArrayList<>();
        try {
            String body = FileUtil.readFromFile(groupFile());
            if (StringUtil.isEmpty(body)) {
                return groups;
            }
            JSONObject root = new JSONObject(body);
            JSONArray array = root.optJSONArray("groups");
            if (array == null) {
                return groups;
            }
            for (int i = 0; i < array.length(); i++) {
                JSONObject item = array.optJSONObject(i);
                if (item == null) {
                    continue;
                }
                String id = item.optString("groupId", "");
                if (StringUtil.isEmpty(id)) {
                    continue;
                }
                String name = item.optString("groupName", "");
                if (StringUtil.isEmpty(name)) {
                    name = "群" + id.substring(Math.max(0, id.length() - 4));
                }
                groups.add(new Group(id, name, item.optInt("memberCount", 0)));
            }
        } catch (Throwable t) {
            Log.error(TAG, "listGroups err:");
        }
        return groups;
    }

    /** 支付宝进程内执行：从本地通讯录库抓取群列表并落盘。返回群数量，失败 -1。 */
    public static int refreshGroups(String uid) {
        try {
            List<Object[]> raw = loadRawGroups(uid);
            if (raw == null) {
                return -1;
            }
            JSONArray array = new JSONArray();
            long now = System.currentTimeMillis();
            for (Object[] item : raw) {
                JSONObject jo = new JSONObject();
                jo.put("groupId", item[0]);
                jo.put("groupName", item[1]);
                jo.put("memberCount", item[2]);
                array.put(jo);
            }
            JSONObject root = new JSONObject();
            root.put("time", now);
            root.put("count", array.length());
            root.put("groups", array);
            FileUtil.write2File(root.toString(), groupFile());
            Log.friend("自动加好友📚已抓取群列表 " + array.length() + " 个");
            return array.length();
        } catch (Throwable t) {
            Log.error(TAG, "refreshGroups err:");
            return -1;
        }
    }

    /** 群成员 userId 列表；取不到返回空列表。 */
    public static List<String> memberIds(String uid, String groupId) {
        List<String> ids = new ArrayList<>();
        try {
            Object dao = dao(uid);
            if (dao == null) {
                return ids;
            }
            Object group = XposedHelpers.callMethod(dao, "queryGroupById", groupId);
            if (group == null) {
                return ids;
            }
            Object members = XposedHelpers.getObjectField(group, "groupMemberIds");
            if (members instanceof List) {
                for (Object m : (List<?>) members) {
                    if (m != null && !StringUtil.isEmpty(String.valueOf(m))) {
                        ids.add(String.valueOf(m));
                    }
                }
            }
        } catch (Throwable t) {
            Log.error(TAG, "memberIds err:");
        }
        return ids;
    }

    /** 群成员「userId -> 支付宝账号」映射。 */
    public static Map<String, String> memberAccounts(String uid, String groupId) {
        Map<String, String> map = new LinkedHashMap<>();
        try {
            Object dao = dao(uid);
            if (dao == null) {
                return map;
            }
            Object group = XposedHelpers.callMethod(dao, "queryGroupById", groupId);
            if (group == null) {
                return map;
            }
            Object accounts = XposedHelpers.getObjectField(group, "memberAccounts");
            if (!(accounts instanceof List)) {
                return map;
            }
            for (Object acc : (List<?>) accounts) {
                if (acc == null) {
                    continue;
                }
                String userId = str(XposedHelpers.getObjectField(acc, "userId"));
                String account = str(XposedHelpers.getObjectField(acc, "account"));
                if (StringUtil.isEmpty(userId)) {
                    userId = str(XposedHelpers.getObjectField(acc, "userIdStr"));
                }
                if (!StringUtil.isEmpty(userId) && !StringUtil.isEmpty(account)) {
                    map.put(userId, account);
                }
            }
        } catch (Throwable ignored) {
        }
        return map;
    }

    private static List<Object[]> loadRawGroups(String uid) {
        List<Object[]> result = new ArrayList<>();
        try {
            Object dao = dao(uid);
            if (dao == null) {
                Log.friend("自动加好友⚠️群数据不可用（联系人库未初始化）");
                return null;
            }
            Set<String> seen = new LinkedHashSet<>();
            Object listObj = XposedHelpers.callMethod(dao, "queryGroupsInContact");
            if (listObj instanceof List) {
                for (Object group : (List<?>) listObj) {
                    addGroup(result, seen, group);
                }
            }
            if (result.isEmpty()) {
                Object idsObj = XposedHelpers.callMethod(dao, "queryAllLocalGroups");
                if (idsObj instanceof List) {
                    for (Object idObj : (List<?>) idsObj) {
                        String gid = String.valueOf(idObj);
                        if (StringUtil.isEmpty(gid) || seen.contains(gid)) {
                            continue;
                        }
                        Object group = XposedHelpers.callMethod(dao, "queryGroupById", gid);
                        addGroup(result, seen, group);
                    }
                }
            }
            return result;
        } catch (Throwable t) {
            Log.error(TAG, "loadRawGroups err:");
            return null;
        }
    }

    private static void addGroup(List<Object[]> result, Set<String> seen, Object group) {
        if (group == null) {
            return;
        }
        try {
            String groupId = str(XposedHelpers.getObjectField(group, "groupId"));
            if (StringUtil.isEmpty(groupId) || seen.contains(groupId)) {
                return;
            }
            String groupName = str(XposedHelpers.getObjectField(group, "groupName"));
            if (StringUtil.isEmpty(groupName)) {
                groupName = str(XposedHelpers.getObjectField(group, "aliasGroupName"));
            }
            Object memberIds = XposedHelpers.getObjectField(group, "groupMemberIds");
            int count = memberIds instanceof List ? ((List<?>) memberIds).size() : 0;
            seen.add(groupId);
            result.add(new Object[]{groupId, groupName, count});
        } catch (Throwable ignored) {
        }
    }

    private static Object dao(String uid) {
        ClassLoader cl = ApplicationHook.getClassLoader();
        if (cl == null) {
            return null;
        }
        Class<?> helper = XposedHelpers.findClassIfExists(CACHE_HELPER, cl);
        Class<?> daoClass = XposedHelpers.findClassIfExists(CACHE_DAO, cl);
        if (helper == null || daoClass == null) {
            return null;
        }
        return XposedHelpers.callStaticMethod(helper, "getCacheObj", uid, daoClass);
    }

    private static String str(Object v) {
        return v == null ? "" : String.valueOf(v);
    }
}
