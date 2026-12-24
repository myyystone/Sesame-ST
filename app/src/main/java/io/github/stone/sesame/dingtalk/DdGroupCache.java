package io.github.stone.sesame.dingtalk;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

import io.github.stone.sesame.util.FileUtil;

/**
 * 钉钉群与成员缓存。
 *
 * <p>由钉钉进程在查询群列表、拉取成员或执行任务时写入, 设置页跨进程读取。
 * 群格式: cid -&gt; 群名; 成员格式: uid -&gt; 昵称(未知时为空)。</p>
 */
public class DdGroupCache {

    private static final String GROUPS_FILE = "groups.json";

    private static final String ACCOUNTS_DIR = "accounts";

    private static final String GROUP_ICONS_FILE = "icons.json";

    private static final String GROUP_CUSTOM_ICONS_FILE = "custom_icons.json";

    private static final String MEMBER_PREFIX = "members_";

    private static final String AVATAR_PREFIX = "avatars_";

    private static final String AVATAR_URLS_FILE = "avatar_urls.json";

    private static final String WATER_RANK_PREFIX = "water_rank_";

    private static final String WATER_TOTAL_RANK_PREFIX = "water_total_rank_";

    private static final String CACHE_DIR = "group";

    /** 当前钉钉账号在配置目录中的 key：优先 userId，其次 uid。 */
    public static String currentAccountKey() {
        try {
            JSONObject account = DdAccount.load();
            String userId = account.optString("userId", "").trim();
            if (!userId.isEmpty()) {
                return userId;
            }
            long uid = account.optLong("uid", 0L);
            if (uid > 0L) {
                return String.valueOf(uid);
            }
        } catch (Throwable ignored) {
        }
        return "";
    }

    private static boolean isCurrentAccountKey(String accountKey) {
        if (accountKey == null || accountKey.trim().isEmpty()) {
            return false;
        }
        String key = accountKey.trim();
        if (key.equals(currentAccountKey())) {
            return true;
        }
        try {
            JSONObject account = DdAccount.load();
            if (key.equals(account.optString("userId", "").trim())) {
                return true;
            }
            long uid = account.optLong("uid", 0L);
            return uid > 0L && key.equals(String.valueOf(uid));
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static Map<String, String> loadGroups() {
        return loadGroupsForAccount(currentAccountKey());
    }

    /**
     * 读取指定账号的群列表快照。其它账号只读自己的快照，不借用当前登录号的 legacy 缓存。
     * 当前账号首次升级时若还没有快照，退回旧 groups.json。
     */
    public static Map<String, String> loadGroupsForAccount(String accountKey) {
        String key = accountKey == null ? "" : accountKey.trim();
        if (key.isEmpty()) {
            key = currentAccountKey();
        }
        if (key.isEmpty()) {
            return new LinkedHashMap<>();
        }
        File accountFile = findReadableAccount(key);
        if (accountFile != null) {
            return readGroupsFile(accountFile);
        }
        if (isCurrentAccountKey(key)) {
            File legacy = findReadable(GROUPS_FILE);
            if (legacy != null) {
                return readGroupsFile(legacy);
            }
        }
        return new LinkedHashMap<>();
    }

    public static boolean hasAccountSnapshot(String accountKey) {
        String key = accountKey == null ? "" : accountKey.trim();
        if (key.isEmpty()) {
            return false;
        }
        if (findReadableAccount(key) != null) {
            return true;
        }
        return isCurrentAccountKey(key) && findReadable(GROUPS_FILE) != null;
    }

    /** 所有已有账号群快照的 key（含当前账号；缺快照的账号不在此列表）。 */
    public static Set<String> listAccountSnapshotKeys() {
        Set<String> keys = new LinkedHashSet<>();
        for (File dir : DdConfig.getSharedDirectories()) {
            File accountsDir = new File(new File(dir, CACHE_DIR), ACCOUNTS_DIR);
            File[] files = accountsDir.listFiles();
            if (files == null) {
                continue;
            }
            for (File file : files) {
                if (file == null || !file.isFile()) {
                    continue;
                }
                String name = file.getName();
                if (!name.endsWith(".json")) {
                    continue;
                }
                String key = name.substring(0, name.length() - 5);
                if (!key.isEmpty()) {
                    keys.add(key);
                }
            }
        }
        String current = currentAccountKey();
        if (!current.isEmpty()) {
            keys.add(current);
        }
        return keys;
    }

    private static Map<String, String> readGroupsFile(File file) {
        Map<String, String> result = new LinkedHashMap<>();
        if (file == null) {
            return result;
        }
        try {
            JSONObject json = new JSONObject(FileUtil.readFromFile(file));
            Iterator<String> keys = json.keys();
            while (keys.hasNext()) {
                String cid = keys.next();
                if (cid == null || cid.isEmpty()) {
                    continue;
                }
                result.put(cid, json.optString(cid, cid));
            }
        } catch (Throwable ignored) {
        }
        return result;
    }

    public static void saveGroups(Map<String, String> groups) {
        String key = currentAccountKey();
        if (key.isEmpty()) {
            return;
        }
        saveGroupsForAccount(key, groups);
    }

    /** 按账号保存群列表快照；只有当前账号同时更新旧的 groups.json 以兼容旧版本。 */
    public static void saveGroupsForAccount(String accountKey, Map<String, String> groups) {
        String key = accountKey == null ? "" : accountKey.trim();
        if (key.isEmpty()) {
            return;
        }
        JSONObject json = new JSONObject();
        if (groups != null) {
            for (Map.Entry<String, String> entry : groups.entrySet()) {
                try {
                    json.put(entry.getKey(), entry.getValue() == null ? "" : entry.getValue());
                } catch (Throwable ignored) {
                }
            }
        }
        String body = json.toString();
        writeAccount(key, body);
        if (isCurrentAccountKey(key)) {
            write(GROUPS_FILE, body);
        }
    }

    /** 群头像原始值: cid -> Conversation.icon()(mediaId 或 uids:/$: 组合头像数据)。 */
    public static Map<String, String> loadGroupIcons() {
        Map<String, String> result = new LinkedHashMap<>();
        File file = findReadable(GROUP_ICONS_FILE);
        if (file == null) {
            return result;
        }
        try {
            JSONObject json = new JSONObject(FileUtil.readFromFile(file));
            Iterator<String> keys = json.keys();
            while (keys.hasNext()) {
                String cid = keys.next();
                if (cid != null && !cid.isEmpty()) {
                    result.put(cid, json.optString(cid, ""));
                }
            }
        } catch (Throwable ignored) {
        }
        return result;
    }

    public static void saveGroupIcons(Map<String, String> icons) {
        JSONObject json = new JSONObject();
        if (icons != null) {
            for (Map.Entry<String, String> entry : icons.entrySet()) {
                try {
                    json.put(entry.getKey(), entry.getValue() == null ? "" : entry.getValue());
                } catch (Throwable ignored) {
                }
            }
        }
        write(GROUP_ICONS_FILE, json.toString());
    }

    /** 合并群头像: 本次返回的非空 icon 覆盖旧值, 未返回的群保留旧缓存。 */
    public static void mergeGroupIcons(Map<String, String> icons) {
        if (icons == null || icons.isEmpty()) {
            return;
        }
        Map<String, String> merged = loadGroupIcons();
        for (Map.Entry<String, String> entry : icons.entrySet()) {
            String icon = entry.getValue();
            if (icon != null && !icon.isEmpty()) {
                merged.put(entry.getKey(), icon);
            }
        }
        saveGroupIcons(merged);
    }

    /** 群专属头像: cid -> Conversation.groupIcon()(自定义/自动群头像 mediaId), 不参与成员拼图。 */
    public static Map<String, String> loadGroupCustomIcons() {
        Map<String, String> result = new LinkedHashMap<>();
        File file = findReadable(GROUP_CUSTOM_ICONS_FILE);
        if (file == null) {
            return result;
        }
        try {
            JSONObject json = new JSONObject(FileUtil.readFromFile(file));
            Iterator<String> keys = json.keys();
            while (keys.hasNext()) {
                String cid = keys.next();
                if (cid != null && !cid.isEmpty()) {
                    result.put(cid, json.optString(cid, ""));
                }
            }
        } catch (Throwable ignored) {
        }
        return result;
    }

    /** 合并专属群头像, 非空值覆盖旧值。 */
    public static void mergeGroupCustomIcons(Map<String, String> icons) {
        if (icons == null || icons.isEmpty()) {
            return;
        }
        Map<String, String> merged = loadGroupCustomIcons();
        for (Map.Entry<String, String> entry : icons.entrySet()) {
            if (entry.getValue() != null && !entry.getValue().isEmpty()) {
                merged.put(entry.getKey(), entry.getValue());
            }
        }
        JSONObject json = new JSONObject();
        for (Map.Entry<String, String> entry : merged.entrySet()) {
            try {
                json.put(entry.getKey(), entry.getValue());
            } catch (Throwable ignored) {
            }
        }
        write(GROUP_CUSTOM_ICONS_FILE, json.toString());
    }

    public static Map<Long, String> loadMembers(String cid) {
        Map<Long, String> result = new LinkedHashMap<>();
        File file = findReadable(memberFileName(cid));
        if (file == null) {
            return result;
        }
        try {
            JSONObject json = new JSONObject(FileUtil.readFromFile(file));
            Iterator<String> keys = json.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                try {
                    result.put(Long.parseLong(key), json.optString(key, ""));
                } catch (Throwable ignored) {
                }
            }
        } catch (Throwable ignored) {
        }
        return result;
    }

    /** 群名; 缓存里找不到时退回 cid, 供日志使用。 */
    public static String groupName(String cid) {
        String name = loadGroups().get(cid);
        return name == null || name.isEmpty() ? cid : name;
    }

    /** 群成员昵称; 缓存里找不到时退回 uid, 供日志使用。 */
    public static String memberName(String cid, long uid) {
        String name = loadMembers(cid).get(uid);
        return name == null || name.isEmpty() ? String.valueOf(uid) : name;
    }

    public static void saveMembers(String cid, Map<Long, String> members) {
        JSONObject json = new JSONObject();
        if (members != null) {
            for (Map.Entry<Long, String> entry : members.entrySet()) {
                try {
                    json.put(String.valueOf(entry.getKey()), entry.getValue() == null ? "" : entry.getValue());
                } catch (Throwable ignored) {
                }
            }
        }
        write(memberFileName(cid), json.toString());
    }

    /**
     * 合并成员昵称: 只覆盖非空昵称, 保留已有记录。
     */
    public static void mergeMembers(String cid, Map<Long, String> members) {
        if (members == null || members.isEmpty()) {
            return;
        }
        Map<Long, String> merged = loadMembers(cid);
        for (Map.Entry<Long, String> entry : members.entrySet()) {
            String name = entry.getValue();
            if (name != null && !name.isEmpty()) {
                merged.put(entry.getKey(), name);
            } else if (!merged.containsKey(entry.getKey())) {
                merged.put(entry.getKey(), "");
            }
        }
        saveMembers(cid, merged);
    }

    /** 读取某群成员头像: uid -> avatarMediaId。 */
    public static Map<Long, String> loadAvatars(String cid) {
        Map<Long, String> result = new LinkedHashMap<>();
        File file = findReadable(avatarFileName(cid));
        if (file == null) {
            return result;
        }
        try {
            JSONObject json = new JSONObject(FileUtil.readFromFile(file));
            Iterator<String> keys = json.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                try {
                    result.put(Long.parseLong(key), json.optString(key, ""));
                } catch (Throwable ignored) {
                }
            }
        } catch (Throwable ignored) {
        }
        return result;
    }

    public static void saveAvatars(String cid, Map<Long, String> avatars) {
        JSONObject json = new JSONObject();
        if (avatars != null) {
            for (Map.Entry<Long, String> entry : avatars.entrySet()) {
                try {
                    json.put(String.valueOf(entry.getKey()), entry.getValue() == null ? "" : entry.getValue());
                } catch (Throwable ignored) {
                }
            }
        }
        write(avatarFileName(cid), json.toString());
    }

    /** 合并头像缓存: 只覆盖非空 avatarMediaId, 未返回头像的成员保留旧值。 */
    public static void mergeAvatars(String cid, Map<Long, String> avatars) {
        if (avatars == null || avatars.isEmpty()) {
            return;
        }
        Map<Long, String> merged = loadAvatars(cid);
        for (Map.Entry<Long, String> entry : avatars.entrySet()) {
            String mediaId = entry.getValue();
            if (mediaId != null && !mediaId.isEmpty()) {
                merged.put(entry.getKey(), mediaId);
            } else if (!merged.containsKey(entry.getKey())) {
                merged.put(entry.getKey(), "");
            }
        }
        saveAvatars(cid, merged);
    }

    /** mediaId -> 实际下载 URL, 设置页据此从 avatar.zip 按相同 md5 条目读取图片。 */
    public static Map<String, String> loadAvatarUrls() {
        Map<String, String> result = new LinkedHashMap<>();
        File file = findReadable(AVATAR_URLS_FILE);
        if (file == null) {
            return result;
        }
        try {
            JSONObject json = new JSONObject(FileUtil.readFromFile(file));
            Iterator<String> keys = json.keys();
            while (keys.hasNext()) {
                String mediaId = keys.next();
                result.put(mediaId, json.optString(mediaId, ""));
            }
        } catch (Throwable ignored) {
        }
        return result;
    }

    public static void mergeAvatarUrls(Map<String, String> updates) {
        if (updates == null || updates.isEmpty()) {
            return;
        }
        Map<String, String> merged = loadAvatarUrls();
        for (Map.Entry<String, String> entry : updates.entrySet()) {
            if (entry.getKey() != null && entry.getValue() != null && !entry.getValue().isEmpty()) {
                merged.put(entry.getKey(), entry.getValue());
            }
        }
        JSONObject json = new JSONObject();
        for (Map.Entry<String, String> entry : merged.entrySet()) {
            try {
                json.put(entry.getKey(), entry.getValue());
            } catch (Throwable ignored) {
            }
        }
        write(AVATAR_URLS_FILE, json.toString());
    }

    /** 保存某群当日浇水榜原始数组及查询时间。 */
    public static void saveWaterRank(String cid, long queryTime, JSONArray rank) {
        saveWaterRank(cid, queryTime, rank, -1L);
    }

    /** 保存某群当日浇水榜, 同时记录查询时蓄水池剩余总能量(克), -1 表示未知。 */
    public static void saveWaterRank(String cid, long queryTime, JSONArray rank, long remainEnergy) {
        saveRank(WATER_RANK_PREFIX, cid, queryTime, rank, remainEnergy);
    }

    /** 返回 {time,list,remainEnergy}, 未查询过时 time=0、list 为空。 */
    public static JSONObject loadWaterRank(String cid) {
        return loadRank(WATER_RANK_PREFIX, cid);
    }

    /** 保存某群累计总榜原始数组及查询时间。 */
    public static void saveWaterTotalRank(String cid, long queryTime, JSONArray rank) {
        saveWaterTotalRank(cid, queryTime, rank, -1L);
    }

    /** 保存某群累计总榜, 同时记录查询时蓄水池剩余总能量(克), -1 表示未知。 */
    public static void saveWaterTotalRank(String cid, long queryTime, JSONArray rank, long remainEnergy) {
        saveRank(WATER_TOTAL_RANK_PREFIX, cid, queryTime, rank, remainEnergy);
    }

    /** 返回 {time,list,remainEnergy}, 未查询过时 time=0、list 为空。 */
    public static JSONObject loadWaterTotalRank(String cid) {
        return loadRank(WATER_TOTAL_RANK_PREFIX, cid);
    }

    private static void saveRank(String prefix, String cid, long queryTime, JSONArray rank,
                                 long remainEnergy) {
        try {
            JSONObject json = new JSONObject();
            json.put("time", queryTime);
            json.put("list", rank == null ? new JSONArray() : rank);
            json.put("remainEnergy", remainEnergy);
            write(prefix + safe(cid) + ".json", json.toString());
        } catch (Throwable ignored) {
        }
    }

    private static JSONObject loadRank(String prefix, String cid) {
        File file = findReadable(prefix + safe(cid) + ".json");
        if (file != null) {
            try {
                return new JSONObject(FileUtil.readFromFile(file));
            } catch (Throwable ignored) {
            }
        }
        JSONObject empty = new JSONObject();
        try {
            empty.put("time", 0L);
            empty.put("list", new JSONArray());
        } catch (Throwable ignored) {
        }
        return empty;
    }

    private static String memberFileName(String cid) {
        return MEMBER_PREFIX + safe(cid) + ".json";
    }

    private static String avatarFileName(String cid) {
        return AVATAR_PREFIX + safe(cid) + ".json";
    }

    private static String safe(String cid) {
        if (cid == null || cid.isEmpty()) {
            return "unknown";
        }
        return cid.replaceAll("[^0-9A-Za-z_-]", "_");
    }

    private static File findReadable(String name) {
        File newest = null;
        for (File dir : DdConfig.getSharedDirectories()) {
            File file = new File(new File(dir, CACHE_DIR), name);
            if (file.exists() && (newest == null || file.lastModified() > newest.lastModified())) {
                newest = file;
            }
        }
        return newest;
    }

    private static File findReadableAccount(String accountKey) {
        String fileName = safe(accountKey) + ".json";
        File newest = null;
        for (File dir : DdConfig.getSharedDirectories()) {
            File file = new File(new File(new File(dir, CACHE_DIR), ACCOUNTS_DIR), fileName);
            if (file.exists() && (newest == null || file.lastModified() > newest.lastModified())) {
                newest = file;
            }
        }
        return newest;
    }

    private static void writeAccount(String accountKey, String content) {
        String fileName = safe(accountKey) + ".json";
        for (File dir : DdConfig.getSharedDirectories()) {
            try {
                File accountsDir = new File(new File(dir, CACHE_DIR), ACCOUNTS_DIR);
                if (!accountsDir.exists()) {
                    accountsDir.mkdirs();
                }
                if (!accountsDir.isDirectory()) {
                    continue;
                }
                if (FileUtil.write2File(content, new File(accountsDir, fileName))) {
                    return;
                }
            } catch (Throwable ignored) {
            }
        }
    }

    private static void write(String name, String content) {
        for (File dir : DdConfig.getSharedDirectories()) {
            try {
                File cacheDir = new File(dir, CACHE_DIR);
                if (!cacheDir.exists()) {
                    cacheDir.mkdirs();
                }
                if (!cacheDir.isDirectory()) {
                    continue;
                }
                if (FileUtil.write2File(content, new File(cacheDir, name))) {
                    return;
                }
            } catch (Throwable ignored) {
            }
        }
    }
}
