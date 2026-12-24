package io.github.stone.sesame.model.task.friend;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import io.github.stone.sesame.entity.FriendWatch;
import io.github.stone.sesame.entity.IdAndName;
import io.github.stone.sesame.entity.UserEntity;
import io.github.stone.sesame.model.task.antForest.AntForestRpcCall;
import io.github.stone.sesame.util.FileUtil;
import io.github.stone.sesame.util.Log;
import io.github.stone.sesame.util.NicknameStore;
import io.github.stone.sesame.util.StringUtil;
import io.github.stone.sesame.util.TimeUtil;
import io.github.stone.sesame.util.idMap.UserIdMap;

/**
 * 好友清理引擎（自芝麻粒-Lovesky 1.5.38 的 FriendCleanup 移植，按 ST 数据结构重写）。
 *
 * <p>数据来源：friend.json 好友表、friendWatch.json 统计、queryFriendHomePage 的保护罩。
 *
 * <p>扫描只负责"把人找出来"：命中任一条件、或没有任何统计记录的人，都进待删除名单，
 * 默认一个都不勾；是否删除由模型在"仅预演=关"时按用户勾选执行。
 *
 * <p>日志统一带 {@code [账号昵称]} 前缀，多账号时能分清是谁在查、谁在删。
 */
public final class FriendCleanup {

    private static final String TAG = FriendCleanup.class.getSimpleName();
    private static final String STATE_FILE = "friendCleanup.json";
    private static final String SHIELD_CACHE_FILE = "friendShieldCache.json";

    /** 查询好友主页的间隔（毫秒），避免连续请求过密 */
    private static final int SHIELD_QUERY_INTERVAL = 700;

    private FriendCleanup() {
    }

    public static String accountName(String userId) {
        if (StringUtil.isEmpty(userId)) {
            return "未知账号";
        }
        String name = NicknameStore.get(userId);
        if (StringUtil.isEmpty(name) || name.equals(userId)) {
            return userId;
        }
        return name;
    }

    public static final class Candidate {
        public final String uid;
        public final String name;
        public final String reason;
        public final int weekGet;
        public final int dayGet;
        public final int allGet;
        public final int totalEnergy;
        public final int shieldHours;

        Candidate(String uid, String name, String reason, int weekGet, int dayGet,
                  int allGet, int totalEnergy, int shieldHours) {
            this.uid = uid;
            this.name = name;
            this.reason = reason;
            this.weekGet = weekGet;
            this.dayGet = dayGet;
            this.allGet = allGet;
            this.totalEnergy = totalEnergy;
            this.shieldHours = shieldHours;
        }
    }

    /** 条件参数（由模型字段传入） */
    public static final class Options {
        public boolean dryRun = true;
        public boolean shieldEnable;
        public int shieldHours = 24;
        public boolean weekEnable;
        public int weekEnergy = 10;
        public boolean avgEnable;
        public int avgEnergy = 5;
        public boolean totalEnable;
        public int totalEnergy = 1000;
        public Set<String> whiteList = new HashSet<>();
        public int maxPerDay = 100;
        public int keepMin = 20;
    }

    /**
     * 扫描：所有命中条件的好友 + 无任何统计记录的好友，都进待删除名单
     * （不做"至少保留/每日上限"截断），已勾选的保留，新候选一律不勾。
     */
    public static List<Candidate> scan(String userId, Options options) {
        String who = "[" + accountName(userId) + "]";
        if (StringUtil.isEmpty(userId)) {
            Log.friend("好友清理⏭当前账号未识别，跳过");
            return new ArrayList<>();
        }
        UserIdMap.load(userId);
        Map<String, UserEntity> userMap = UserIdMap.getUserMap();
        if (userMap == null || userMap.isEmpty()) {
            Log.friend(who + "好友清理⏭好友列表为空，跳过（不标记为已完成）");
            return new ArrayList<>();
        }
        Map<String, JSONObject> watchMap = loadWatchMap(userId);
        boolean hasWeekRecord = false;
        for (JSONObject watch : watchMap.values()) {
            if (watch != null && watch.optInt("weekGet", 0) > 0) {
                hasWeekRecord = true;
                break;
            }
        }
        Log.friend(who + "好友清理🧹开始扫描：好友" + userMap.size() + "人");

        JSONObject shieldCache = loadShieldCache(userId);
        String today = dateStr();
        int shieldQueried = 0;

        List<Candidate> candidates = new ArrayList<>();
        for (Map.Entry<String, UserEntity> entry : userMap.entrySet()) {
            String uid = entry.getKey();
            UserEntity user = entry.getValue();
            if (user == null) {
                continue;
            }
            Integer friendStatus = user.getFriendStatus();
            if (friendStatus == null || friendStatus != 1) {
                continue;
            }
            if (options.whiteList != null && options.whiteList.contains(uid)) {
                continue;
            }
            JSONObject watch = watchMap.get(uid);
            boolean hasWatch = watch != null;
            int weekGet = watch == null ? 0 : watch.optInt("weekGet", 0);
            int dayGet = watch == null ? 0 : watch.optInt("dayGet", 0);
            int allGet = watch == null ? 0 : watch.optInt("allGet", 0);
            int totalEnergy = watch == null ? 0 : watch.optInt("totalEnergy", 0);
            int days = watch == null ? 0 : daysSince(watch.optString("startTime", ""));

            String reason = null;
            if (!hasWatch) {
                // 无任何统计记录：不查保护罩、不判统计条件，直接标僵尸，由用户判断
                reason = "无统计记录";
            } else {
                if (options.weekEnable && hasWeekRecord && weekGet < options.weekEnergy) {
                    reason = "周偷取" + weekGet + "g<" + options.weekEnergy + "g";
                }
                if (reason == null && options.avgEnable && days > 0
                        && allGet / days < options.avgEnergy) {
                    reason = "日均" + (allGet / days) + "g<" + options.avgEnergy + "g";
                }
                if (reason == null && options.totalEnable && totalEnergy > 0
                        && totalEnergy < options.totalEnergy) {
                    reason = "总能量" + totalEnergy + "g<" + options.totalEnergy + "g";
                }
            }

            int shieldHours = 0;
            // 只有"有统计数据、且没被其他条件命中"的人才查保护罩；当天查过直接用缓存
            if (reason == null && hasWatch && options.shieldEnable) {
                shieldHours = cachedShieldHours(shieldCache, uid, today);
                if (shieldHours < 0) {
                    shieldHours = queryShieldHours(uid);
                    putShieldCache(shieldCache, uid, today, shieldHours);
                    shieldQueried++;
                }
                if (shieldHours > 0 && shieldHours >= options.shieldHours) {
                    reason = "保护罩剩余" + shieldHours + "h";
                } else {
                    shieldHours = 0;
                }
            }

            if (reason == null) {
                continue;
            }
            candidates.add(new Candidate(uid, displayName(user, uid), reason, weekGet, dayGet,
                    allGet, totalEnergy, shieldHours));
        }
        saveShieldCache(userId, shieldCache, today);
        if (!hasWeekRecord && options.weekEnable) {
            Log.friend(who + "好友清理⏭本周还没有偷取记录，跳过周条件（避免把整周数据误判为0）");
        }
        Log.friend(who + "好友清理🧹本轮查询保护罩" + shieldQueried + "人（其余用当天缓存或无需查询）");

        Set<String> previousSelected = readSelected(userId);
        LinkedHashSet<String> selected = new LinkedHashSet<>();
        for (Candidate candidate : candidates) {
            if (previousSelected.contains(candidate.uid)) {
                selected.add(candidate.uid);
            }
        }
        saveState(userId, candidates, selected);
        markScanned(userId, options.dryRun);

        if (candidates.isEmpty()) {
            Log.friend(who + "好友清理✅没有满足删除条件的好友");
            return candidates;
        }
        Collections.sort(candidates, (a, b) -> Integer.compare(a.weekGet, b.weekGet));
        Log.friend(who + "好友清理🧹本轮候选" + candidates.size() + "人（含无统计记录），"
                + "已全部放入待删除名单（默认不勾选）"
                + (selected.isEmpty() ? "" : "，保留上次勾选" + selected.size() + "人"));
        return candidates;
    }

    /** 待删除名单（扫描结果，全部列出，不受保留数/上限限制） */
    public static List<IdAndName> getPendingList(String userId) {
        List<IdAndName> list = new ArrayList<>();
        try {
            JSONArray candidates = loadState(userId).optJSONArray("candidates");
            if (candidates == null) {
                return list;
            }
            for (int i = 0; i < candidates.length(); i++) {
                JSONObject item = candidates.optJSONObject(i);
                if (item == null) {
                    continue;
                }
                IdAndName row = new PendingItem(item.optString("uid"), item.optString("name") + "｜"
                        + item.optString("reason") + "｜周偷取" + item.optInt("weekGet") + "g");
                row.icon = null;
                list.add(row);
            }
        } catch (Throwable t) {
            Log.printStackTrace(t);
        }
        return list;
    }

    public static final class PendingItem extends IdAndName {
        public PendingItem(String id, String name) {
            this.id = id;
            this.name = name;
        }
    }

    public static Set<String> readSelected(String userId) {
        LinkedHashSet<String> selected = new LinkedHashSet<>();
        try {
            JSONArray array = loadState(userId).optJSONArray("selected");
            if (array != null) {
                for (int i = 0; i < array.length(); i++) {
                    String uid = array.optString(i, "");
                    if (!StringUtil.isEmpty(uid)) {
                        selected.add(uid);
                    }
                }
            }
        } catch (Throwable t) {
            Log.printStackTrace(t);
        }
        return selected;
    }

    /**
     * 供好友统计列表长按「删除好友」使用：调用支付宝通讯录删除接口，
     * 成功后清理 Alipay 本地好友缓存、好友统计、待删名单。
     */
    public static boolean deleteFriendNow(String userId, String account, String name) {
        if (StringUtil.isEmpty(userId)) {
            return false;
        }
        String selfId = UserIdMap.getCurrentUid();
        String who = "[" + accountName(selfId) + "]";
        String error = FriendDelete.delete(userId, account);
        if (error != null) {
            Log.friend(who + "好友统计删除⚠️[" + (StringUtil.isEmpty(name) ? userId : name) + "]#" + error);
            return false;
        }
        FriendDelete.removeLocalFriend(userId);
        if (!StringUtil.isEmpty(selfId)) {
            removeFromState(selfId, userId);
            FriendWatch.remove(selfId, userId);
        }
        Log.friend(who + "好友统计删除🗑已删除[" + (StringUtil.isEmpty(name) ? userId : name) + "]");
        return true;
    }

    /** 删除成功后：从候选与勾选中移除，并落盘 */
    public static void removeFromState(String userId, String deletedUid) {
        try {
            JSONObject state = loadState(userId);
            JSONArray candidates = state.optJSONArray("candidates");
            if (candidates != null) {
                JSONArray next = new JSONArray();
                for (int i = 0; i < candidates.length(); i++) {
                    JSONObject item = candidates.optJSONObject(i);
                    if (item != null && !deletedUid.equals(item.optString("uid"))) {
                        next.put(item);
                    }
                }
                state.put("candidates", next);
            }
            JSONArray selected = state.optJSONArray("selected");
            if (selected != null) {
                JSONArray next = new JSONArray();
                for (int i = 0; i < selected.length(); i++) {
                    String uid = selected.optString(i, "");
                    if (!deletedUid.equals(uid)) {
                        next.put(uid);
                    }
                }
                state.put("selected", next);
            }
            writeState(userId, state);
        } catch (Throwable t) {
            Log.printStackTrace(t);
        }
    }

    /** 把勾选保存进状态文件（模型在勾选变化时调用） */
    public static void saveSelected(String userId, Set<String> selected) {
        try {
            JSONObject state = loadState(userId);
            JSONArray array = new JSONArray();
            if (selected != null) {
                for (String uid : selected) {
                    array.put(uid);
                }
            }
            state.put("selected", array);
            writeState(userId, state);
        } catch (Throwable t) {
            Log.printStackTrace(t);
        }
    }

    private static void saveState(String userId, List<Candidate> candidates, Set<String> selected) {
        try {
            JSONObject state = loadState(userId);
            state.put("uid", userId);
            JSONArray array = new JSONArray();
            for (Candidate candidate : candidates) {
                JSONObject item = new JSONObject();
                item.put("uid", candidate.uid);
                item.put("name", candidate.name);
                item.put("reason", candidate.reason);
                item.put("weekGet", candidate.weekGet);
                item.put("dayGet", candidate.dayGet);
                item.put("allGet", candidate.allGet);
                item.put("totalEnergy", candidate.totalEnergy);
                item.put("shieldHours", candidate.shieldHours);
                array.put(item);
            }
            state.put("candidates", array);
            JSONArray selectedArray = new JSONArray();
            if (selected != null) {
                for (String uid : selected) {
                    selectedArray.put(uid);
                }
            }
            state.put("selected", selectedArray);
            state.put("pendingDate", TimeUtil.getDateStr());
            writeState(userId, state);
        } catch (Throwable t) {
            Log.printStackTrace(t);
        }
    }

    private static void markScanned(String userId, boolean dryRun) {
        try {
            JSONObject state = loadState(userId);
            Calendar calendar = Calendar.getInstance();
            state.put("lastDailyScanDate", dateStr());
            state.put("lastDailyScanDryRun", dryRun);
            int week = calendar.get(Calendar.WEEK_OF_YEAR);
            int year = calendar.get(Calendar.YEAR);
            state.put("lastWeekScanKey", year + "-W" + week);
            state.put("lastWeekScanDryRun", dryRun);
            writeState(userId, state);
        } catch (Throwable t) {
            Log.printStackTrace(t);
        }
    }

    public static boolean scannedToday(String userId, boolean dryRun) {
        try {
            JSONObject state = loadState(userId);
            return dateStr().equals(state.optString("lastDailyScanDate"))
                    && state.optBoolean("lastDailyScanDryRun") == dryRun;
        } catch (Throwable t) {
            return false;
        }
    }

    private static String dateStr() {
        return new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(new Date());
    }

    private static JSONObject loadState(String userId) {
        try {
            File file = stateFile(userId);
            if (file != null && file.exists()) {
                String body = FileUtil.readFromFile(file);
                if (!StringUtil.isEmpty(body)) {
                    return new JSONObject(body);
                }
            }
        } catch (Throwable t) {
            Log.printStackTrace(t);
        }
        return new JSONObject();
    }

    private static void writeState(String userId, JSONObject state) {
        File file = stateFile(userId);
        if (file == null) {
            return;
        }
        try {
            FileUtil.write2File(state.toString(), file);
        } catch (Throwable t) {
            Log.printStackTrace(t);
        }
    }

    private static File stateFile(String userId) {
        try {
            File configFile = FileUtil.getConfigV2File(userId);
            if (configFile == null) {
                return null;
            }
            return new File(configFile.getParentFile(), STATE_FILE);
        } catch (Throwable t) {
            return null;
        }
    }

    private static File shieldCacheFile(String userId) {
        try {
            File configFile = FileUtil.getConfigV2File(userId);
            if (configFile == null) {
                return null;
            }
            return new File(configFile.getParentFile(), SHIELD_CACHE_FILE);
        } catch (Throwable t) {
            return null;
        }
    }

    private static JSONObject loadShieldCache(String userId) {
        try {
            File file = shieldCacheFile(userId);
            if (file != null && file.exists()) {
                String body = FileUtil.readFromFile(file);
                if (!StringUtil.isEmpty(body)) {
                    return new JSONObject(body);
                }
            }
        } catch (Throwable t) {
            Log.printStackTrace(t);
        }
        return new JSONObject();
    }

    /** 当天缓存：返回小时数；-1 表示当天没查过 */
    private static int cachedShieldHours(JSONObject cache, String uid, String today) {
        JSONObject item = cache.optJSONObject(uid);
        if (item == null || !today.equals(item.optString("date", ""))) {
            return -1;
        }
        return item.optInt("hours", 0);
    }

    private static void putShieldCache(JSONObject cache, String uid, String today, int hours) {
        try {
            JSONObject item = new JSONObject();
            item.put("date", today);
            item.put("hours", hours);
            cache.put(uid, item);
        } catch (Throwable t) {
            Log.printStackTrace(t);
        }
    }

    /** 只保留当天的缓存，避免文件越滚越大 */
    private static void saveShieldCache(String userId, JSONObject cache, String today) {
        try {
            JSONObject next = new JSONObject();
            Iterator<String> keys = cache.keys();
            while (keys.hasNext()) {
                String uid = keys.next();
                JSONObject item = cache.optJSONObject(uid);
                if (item != null && today.equals(item.optString("date", ""))) {
                    next.put(uid, item);
                }
            }
            File file = shieldCacheFile(userId);
            if (file != null) {
                FileUtil.write2File(next.toString(), file);
            }
        } catch (Throwable t) {
            Log.printStackTrace(t);
        }
    }

    private static Map<String, JSONObject> loadWatchMap(String userId) {
        Map<String, JSONObject> map = new HashMap<>();
        try {
            File file = FileUtil.getFriendWatchFile(userId);
            if (file == null || !file.exists()) {
                return map;
            }
            String body = FileUtil.readFromFile(file);
            if (StringUtil.isEmpty(body)) {
                return map;
            }
            JSONObject root = new JSONObject(body);
            Iterator<String> keys = root.keys();
            while (keys.hasNext()) {
                String id = keys.next();
                JSONObject item = root.optJSONObject(id);
                if (item != null) {
                    map.put(id, item);
                }
            }
        } catch (Throwable t) {
            Log.printStackTrace(t);
        }
        return map;
    }

    private static int daysSince(String startTime) {
        if (StringUtil.isEmpty(startTime)) {
            return 0;
        }
        try {
            java.text.SimpleDateFormat format = new java.text.SimpleDateFormat("yyyy年MM月dd日",
                    java.util.Locale.CHINA);
            Date date = format.parse(startTime);
            if (date == null) {
                return 0;
            }
            long days = (System.currentTimeMillis() - date.getTime()) / (24L * 60 * 60 * 1000);
            return (int) Math.max(1, days + 1);
        } catch (Throwable t) {
            return 0;
        }
    }

    /** 查询好友保护罩剩余小时；失败返回 0（视为无保护罩，不参与该条件） */
    private static int queryShieldHours(String uid) {
        try {
            TimeUtil.sleep(SHIELD_QUERY_INTERVAL);
            String body = AntForestRpcCall.queryFriendHomePage(uid);
            if (StringUtil.isEmpty(body)) {
                return 0;
            }
            JSONObject jo = new JSONObject(body);
            long remainMs = jo.optLong("shieldRemainMs", 0L);
            if (remainMs <= 0) {
                JSONObject data = jo.optJSONObject("data");
                if (data != null) {
                    remainMs = data.optLong("shieldRemainMs", 0L);
                }
            }
            return (int) (remainMs / 3600000L);
        } catch (Throwable t) {
            Log.friend("好友清理⚠️保护罩查询失败");
            return 0;
        }
    }

    private static String displayName(UserEntity p, String uid) {
        if (p == null) {
            return uid;
        }
        String show = p.getShowName();
        if (StringUtil.isEmpty(show)) {
            show = p.getNickName();
        }
        if (StringUtil.isEmpty(show)) {
            show = uid;
        }
        String real = p.getRealName();
        if (!StringUtil.isEmpty(real)) {
            return show + "|" + real;
        }
        return show;
    }
}
