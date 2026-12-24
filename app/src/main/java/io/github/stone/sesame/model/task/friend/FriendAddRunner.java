package io.github.stone.sesame.model.task.friend;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import de.robv.android.xposed.XposedHelpers;
import io.github.stone.sesame.hook.ApplicationHook;
import io.github.stone.sesame.model.task.antFarm.AntFarmRpcCall;
import io.github.stone.sesame.model.task.antForest.AntForestRpcCall;
import io.github.stone.sesame.model.task.antOcean.AntOceanRpcCall;
import io.github.stone.sesame.model.task.antStall.AntStallRpcCall;
import io.github.stone.sesame.util.FileUtil;
import io.github.stone.sesame.util.Log;
import io.github.stone.sesame.util.StringUtil;
import io.github.stone.sesame.util.TimeUtil;
import io.github.stone.sesame.util.idMap.UserIdMap;

/**
 * 自动加好友执行器（2026-12-11 按 love 1.5.39 {@code FriendAddRunner} 完整重写）。
 *
 * <p>七路来源：好友推荐 / 群好友 / AI摸鱼 / 1v1 / PK榜 / 其他功能好友（庄园/海洋/摆摊/甜品排行）/ 手机号搜索 / 通讯录。
 * 发送前过滤：保护罩、头像、实名、性别、森林总能量。
 * 加好友走 {@code MobileRelationManagePBService#addFriendRequest(AddFriendReqPB)}，
 * source={@value #SOURCE_ANTFOREST_STRANGER}、bizType=9、showRealName=true。
 */
public final class FriendAddRunner {

    private static final String TAG = "FriendAddRunner";

    private static final String SOURCE_ANTFOREST_STRANGER = "by_antforest_stranger_to_profilepage";
    private static final int RESULT_SUCCESS = 100;
    private static final int RESULT_REQUEST_SENT = 342;
    private static final int RESULT_ALREADY_FRIEND = 306;
    private static final int RESULT_POPULAR = 201;
    private static final int RESULT_RISK = 1009;

    private static final int TRIED_KEEP_DAYS = 7;
    private static final int CONTACT_SEARCH_MAX_PER_RUN = 300;
    private static final long CONTACT_SEARCH_GAP_MS = 800L;
    private static final long CONTACT_SEARCH_MAX_MS = 600_000L;
    private static final int POOL_REFILL_PER_RUN = 20;

    private static final String STATE_UID = "uid";
    private static final String STATE_DATE = "date";
    private static final String STATE_ATTEMPTED = "attempted";
    private static final String STATE_SUCCESS = "success";
    private static final String STATE_FAILED = "failed";
    private static final String STATE_ADDED = "added";
    private static final String STATE_SKIPPED = "skipped";
    private static final String STATE_TRIED = "tried";
    private static final String STATE_LAST_ERROR = "lastError";
    private static final String STATE_NEXT_AT = "nextAt";

    private static final String CONTACTS_IMPORT_FILE = "friendContacts.txt";
    private static final String CONTACTS_GEN_FILE = "friendContactsGen.txt";
    private static final String PHONE_POOL_FILE = "friendPhonePool.json";

    private FriendAddRunner() {
    }

    // ================== 数据结构 ==================

    public static final class Options {
        public boolean sourceRecommend = true;
        public boolean sourceGroup;
        public boolean sourceFish;
        public boolean sourcePvp;
        public boolean sourcePk;
        public boolean sourceFarm;
        public boolean sourceOceanRank;
        public boolean sourceStall;
        public boolean sourceDessert;
        public boolean sourcePhoneSearch;
        public boolean sourceContacts;
        public boolean contactsSearchOnly;
        public boolean contactsCommonOnly;
        public boolean contactPrefixEnabled;
        public String contactPrefix;
        public Set<String> groupIds = new LinkedHashSet<>();
        public int intervalMaxMin = 10;
        public int dailyLimit = 40;
        public int failPauseMin = 2;
        public int maxFailPerDay = 5;
        public boolean filterNoAvatar = true;
        public boolean filterNotRealName;
        public boolean filterProtected;
        public boolean filterNoGender;
        public int targetGender;
        public int minForestEnergy;
        public String selfId;
        public String greetingTemplates;
    }

    private static final class Candidate {
        String userId;
        String displayName;
        String sourceLabel;
        String alipayAccount;
        boolean avatarKnown;
        String avatar;
        boolean realNameKnown;
        boolean realNameVerified;
    }

    private static final class AddResult {
        final boolean ok;
        final boolean softFail;
        final String desc;

        private AddResult(boolean ok, boolean softFail, String desc) {
            this.ok = ok;
            this.softFail = softFail;
            this.desc = desc;
        }

        static AddResult ok(String desc) {
            return new AddResult(true, false, desc);
        }

        static AddResult fail(String desc) {
            return new AddResult(false, false, desc);
        }

        static AddResult softFail(String desc) {
            return new AddResult(false, true, desc);
        }

        String describe() {
            return desc;
        }
    }

    private static final class ProfileInfo {
        boolean realFriend;
        boolean hasAvatar;
        boolean realNameVerified;
        String alipayAccount;
        String gender;
        String nickName;
    }

    private static final class ForestInfo {
        boolean protectedBubble;
        boolean energyKnown;
        int totalEnergy;
        boolean profileKnown;
        boolean hasAvatar;
        boolean realNameVerified;
        String loginId;
    }

    // ================== 状态文件 ==================

    private static File stateFile() {
        return new File(FileUtil.CONFIG_DIRECTORY_FILE, "friendAddState.json");
    }

    private static File candidatesFile() {
        return new File(FileUtil.CONFIG_DIRECTORY_FILE, "friendAddCandidates.json");
    }

    private static File poolFile() {
        return new File(FileUtil.CONFIG_DIRECTORY_FILE, PHONE_POOL_FILE);
    }

    private static JSONObject loadState(String selfId) {
        JSONObject state = new JSONObject();
        try {
            String body = FileUtil.readFromFile(stateFile());
            if (!StringUtil.isEmpty(body)) {
                state = new JSONObject(body);
            }
        } catch (Throwable t) {
            Log.error(TAG, "loadState err:");
        }
        if (!selfId.equals(state.optString(STATE_UID, selfId))) {
            state = new JSONObject();
            try {
                state.put(STATE_UID, selfId);
            } catch (Throwable ignored) {
            }
        }
        return state;
    }

    private static void saveState(JSONObject state) {
        try {
            FileUtil.write2File(state.toString(), stateFile());
        } catch (Throwable t) {
            Log.error(TAG, "saveState err:");
        }
    }

    public static void clearIntervalGate() {
        try {
            String selfId = UserIdMap.getCurrentUid();
            if (StringUtil.isEmpty(selfId)) {
                return;
            }
            JSONObject state = loadState(selfId);
            if (state.has(STATE_NEXT_AT)) {
                state.remove(STATE_NEXT_AT);
                saveState(state);
                Log.friend("自动加好友⏱强制执行：已清除加好友间隔门槛");
            }
        } catch (Throwable t) {
            Log.error(TAG, "clearIntervalGate err:");
        }
    }

    private static void saveCandidates(List<Candidate> candidates) {
        try {
            JSONArray array = new JSONArray();
            long now = System.currentTimeMillis();
            for (Candidate c : candidates) {
                JSONObject item = new JSONObject();
                item.put("userId", c.userId);
                item.put("name", c.displayName);
                item.put("source", c.sourceLabel);
                item.put("time", now);
                array.put(item);
            }
            JSONObject root = new JSONObject();
            root.put("time", now);
            root.put("count", candidates.size());
            root.put("list", array);
            FileUtil.write2File(root.toString(), candidatesFile());
        } catch (Throwable t) {
            Log.error(TAG, "saveCandidates err:");
        }
    }

    private static Set<String> loadStringSet(JSONArray array) {
        Set<String> set = new LinkedHashSet<>();
        if (array == null) {
            return set;
        }
        for (int i = 0; i < array.length(); i++) {
            String id = array.optString(i, "");
            if (!StringUtil.isEmpty(id)) {
                set.add(id);
            }
        }
        return set;
    }

    private static JSONArray toJsonArray(Set<String> set) {
        JSONArray array = new JSONArray();
        for (String id : set) {
            array.put(id);
        }
        return array;
    }

    private static Map<String, String> loadTried(JSONObject obj, String today) {
        Map<String, String> map = new LinkedHashMap<>();
        if (obj == null) {
            return map;
        }
        Iterator<String> keys = obj.keys();
        while (keys.hasNext()) {
            String uid = keys.next();
            String date = obj.optString(uid, "");
            if (StringUtil.isEmpty(uid) || !withinKeepDays(date, today)) {
                continue;
            }
            map.put(uid, date);
        }
        return map;
    }

    private static void saveTried(JSONObject state, Map<String, String> tried, String today) {
        try {
            JSONObject obj = new JSONObject();
            int keep = 0;
            for (Map.Entry<String, String> e : tried.entrySet()) {
                if (!withinKeepDays(e.getValue(), today)) {
                    continue;
                }
                obj.put(e.getKey(), e.getValue());
                if (++keep >= 2000) {
                    break;
                }
            }
            state.put(STATE_TRIED, obj);
        } catch (Throwable t) {
            Log.error(TAG, "saveTried err:");
        }
    }

    private static boolean withinKeepDays(String date, String today) {
        try {
            if (StringUtil.isEmpty(date) || StringUtil.isEmpty(today)) {
                return false;
            }
            long d1 = java.time.LocalDate.parse(date.trim()).toEpochDay();
            long d2 = java.time.LocalDate.parse(today.trim()).toEpochDay();
            return d2 - d1 >= 0 && d2 - d1 <= TRIED_KEEP_DAYS;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static String todayStr() {
        return new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.ROOT)
                .format(new java.util.Date());
    }

    // ================== 主流程 ==================

    /** 仅预演：采集候选并在内存里对比好友（不写文件、不发送申请）。 */
    public static int dryRun(Options o) {
        try {
            List<Candidate> list = collect(o);
            int alreadyFriend = 0;
            try {
                UserIdMap.initUser(o.selfId);
                Set<String> friends = UserIdMap.getUserIdSet();
                for (Candidate c : list) {
                    if (friends.contains(c.userId)) {
                        alreadyFriend++;
                    }
                }
            } catch (Throwable t) {
                Log.error(TAG, "dryRun 好友对比失败:");
            }
            int canAdd = list.size() - alreadyFriend;
            Log.friend("自动加好友🔍仅预演: 本轮候选" + list.size() + "人; 已是好友"
                    + alreadyFriend + "人; 可加" + canAdd + "人(不发送申请).");
            return canAdd;
        } catch (Throwable t) {
            Log.error(TAG, "dryRun err:");
            Log.printStackTrace(TAG, t);
            return 0;
        }
    }

    public static void run(Options options) {
        if (options == null || StringUtil.isEmpty(options.selfId)) {
            return;
        }
        try {
            String selfId = options.selfId;
            int pauseMin = Math.max(1, Math.min(10, options.failPauseMin));
            int failLimit = Math.max(1, Math.min(10, options.maxFailPerDay));
            int dailyLimit = Math.max(1, Math.min(200, options.dailyLimit));
            int intervalMs = Math.max(0, Math.min(1440, options.intervalMaxMin)) * 60_000;
            String today = todayStr();

            JSONObject state = loadState(selfId);
            if (!today.equals(state.optString(STATE_DATE, ""))) {
                state = new JSONObject();
                state.put(STATE_UID, selfId);
                state.put(STATE_DATE, today);
            }
            long nextAt = state.optLong(STATE_NEXT_AT, 0L);
            if (nextAt > System.currentTimeMillis()) {
                return;
            }
            int failedToday = state.optInt(STATE_FAILED, 0);
            if (failedToday >= failLimit) {
                Log.friend("自动加好友⏹今日失败已达" + failedToday + "/" + failLimit + "次，今天不再添加好友");
                return;
            }
            int attempted = state.optInt(STATE_ATTEMPTED, 0);
            if (attempted >= dailyLimit) {
                Log.friend("自动加好友⏹今日尝试已达上限 " + attempted + "/" + dailyLimit + " 人");
                return;
            }

            List<Candidate> candidates = collect(options);
            if (candidates.isEmpty() && !options.contactsSearchOnly) {
                Map<String, Candidate> fromPool = new LinkedHashMap<>();
                int pooled = refillFromPool(fromPool);
                if (pooled > 0) {
                    Log.friend("自动加好友📦主池为空，从通讯录备用池补充 " + pooled + " 人");
                    candidates = new ArrayList<>(fromPool.values());
                }
            }
            if (candidates.isEmpty()) {
                Log.friend("自动加好友⏭本轮没抓到可添加的陌生用户ID（来源开关是否全关？）");
                saveCandidates(new ArrayList<>());
                return;
            }
            saveCandidates(candidates);

            Set<String> friends = new LinkedHashSet<>(UserIdMap.getUserIdSet());
            Set<String> addedToday = loadStringSet(state.optJSONArray(STATE_ADDED));
            Set<String> skippedToday = loadStringSet(state.optJSONArray(STATE_SKIPPED));
            Map<String, String> tried = loadTried(state.optJSONObject(STATE_TRIED), today);

            List<Candidate> queue = new ArrayList<>();
            int dupAdded = 0, dupTried = 0, dupFriend = 0;
            for (Candidate c : candidates) {
                if (selfId.equals(c.userId)) {
                    continue;
                }
                if (friends.contains(c.userId)) {
                    dupFriend++;
                    continue;
                }
                if (addedToday.contains(c.userId) || skippedToday.contains(c.userId)) {
                    dupAdded++;
                    continue;
                }
                String triedDate = tried.get(c.userId);
                if (triedDate != null && withinKeepDays(triedDate, today)) {
                    dupTried++;
                    continue;
                }
                queue.add(c);
            }
            if (queue.isEmpty() && !options.contactsSearchOnly) {
                Map<String, Candidate> fromPool = new LinkedHashMap<>();
                refillFromPool(fromPool);
                for (Candidate c : fromPool.values()) {
                    if (selfId.equals(c.userId) || friends.contains(c.userId)) {
                        continue;
                    }
                    if (addedToday.contains(c.userId) || skippedToday.contains(c.userId)) {
                        continue;
                    }
                    String triedDate = tried.get(c.userId);
                    if (triedDate != null && withinKeepDays(triedDate, today)) {
                        continue;
                    }
                    queue.add(c);
                }
                if (!queue.isEmpty()) {
                    Log.friend("自动加好友📦主池已处理完，从通讯录备用池补充 " + queue.size() + " 人");
                }
            }
            if (queue.isEmpty()) {
                Log.friend("自动加好友✅候选 " + candidates.size() + " 人全部处理过：已是好友 " + dupFriend
                        + "、今天加过/跳过 " + dupAdded + "、近 " + TRIED_KEEP_DAYS + " 天试过 " + dupTried);
                return;
            }

            Log.friend("自动加好友👥候选 " + candidates.size() + " 人，去重后待加 " + queue.size()
                    + " 人（每次加 1 个，固定间隔 " + (intervalMs == 0 ? "0（连续加）" : options.intervalMaxMin + " 分钟")
                    + "，今日上限 " + dailyLimit + " 人）");

            int success = state.optInt(STATE_SUCCESS, 0);
            boolean stoppedByFailLimit = false;
            int triedThisRun = 0;
            int filteredThisRun = 0;

            for (Candidate c : queue) {
                if (state.optInt(STATE_FAILED, 0) >= failLimit) {
                    stoppedByFailLimit = true;
                    break;
                }
                if (attempted >= dailyLimit) {
                    Log.friend("自动加好友⏹今日尝试已达上限 " + dailyLimit + " 人，明天继续");
                    break;
                }

                String reason = filterReason(c, options);
                if (reason != null) {
                    filteredThisRun++;
                    skippedToday.add(c.userId);
                    state.put(STATE_SKIPPED, toJsonArray(skippedToday));
                    saveState(state);
                    Log.friend("🚫 " + c.displayName + " · " + c.sourceLabel + " · " + reason);
                    continue;
                }

                triedThisRun++;
                attempted++;
                state.put(STATE_ATTEMPTED, attempted);
                AddResult result = addFriend(c, options);
                if (result.ok) {
                    success++;
                    addedToday.add(c.userId);
                    state.put(STATE_SUCCESS, success);
                    state.put(STATE_ADDED, toJsonArray(addedToday));
                    markPoolAdded(c.userId);
                    Log.friend("✅ " + c.displayName + " · " + c.sourceLabel + " · 已发送");
                    Log.friend("加好友成功 target=" + c.userId + " " + result.describe());
                    saveState(state);
                } else if (result.softFail) {
                    skippedToday.add(c.userId);
                    state.put(STATE_SKIPPED, toJsonArray(skippedToday));
                    state.put(STATE_LAST_ERROR, result.describe());
                    saveState(state);
                    Log.friend("↪️ " + c.displayName + " · " + c.sourceLabel + " · 对方暂不可加");
                } else {
                    int failed = state.optInt(STATE_FAILED, 0) + 1;
                    state.put(STATE_FAILED, failed);
                    state.put(STATE_LAST_ERROR, result.describe());
                    saveState(state);
                    Log.friend("⚠️ " + c.displayName + " · " + c.sourceLabel + " · " + brief(result.describe())
                            + " · 今日失败 " + failed + "/" + failLimit);
                    if (failed >= failLimit) {
                        stoppedByFailLimit = true;
                        break;
                    }
                    Log.friend("自动加好友⏳暂停" + pauseMin + "分钟后继续");
                    TimeUtil.sleep(pauseMin * 60_000L);
                }
                tried.put(c.userId, today);

                if (attempted >= dailyLimit || state.optInt(STATE_FAILED, 0) >= failLimit) {
                    state.put(STATE_NEXT_AT, 0L);
                    saveState(state);
                    break;
                }
                int wait = intervalMs;
                if (wait > 0) {
                    state.put(STATE_NEXT_AT, System.currentTimeMillis() + wait);
                    saveState(state);
                    Log.friend("自动加好友⏱等 " + (wait / 60_000) + " 分钟后加下一个");
                    TimeUtil.sleep(wait);
                    state.put(STATE_NEXT_AT, 0L);
                    saveState(state);
                }
            }

            state.put(STATE_ATTEMPTED, attempted);
            state.put(STATE_SUCCESS, success);
            state.put(STATE_ADDED, toJsonArray(addedToday));
            state.put(STATE_SKIPPED, toJsonArray(skippedToday));
            state.put(STATE_NEXT_AT, 0L);
            saveTried(state, tried, today);
            saveState(state);

            if (stoppedByFailLimit) {
                Log.friend("自动加好友⏹今日失败达到" + failLimit + "次，停止添加；成功" + success
                        + "，尝试" + attempted);
            } else {
                Log.friend("自动加好友🧾本轮结束：成功" + success + "，尝试" + attempted
                        + "，跳过 " + filteredThisRun + "，今日失败" + state.optInt(STATE_FAILED, 0));
            }
        } catch (Throwable t) {
            Log.error(TAG, "friend add err:");
            Log.printStackTrace(TAG, t);
        }
    }

    // ================== 过滤 ==================

    private static String filterReason(Candidate c, Options o) {
        boolean fromGroup = c.sourceLabel != null && c.sourceLabel.contains("群");

        ForestInfo forest = probeForest(c.userId);
        if (forest == null) {
            return "森林主页读取失败（无法确认保护罩）";
        }
        if (StringUtil.isEmpty(c.alipayAccount) && !StringUtil.isEmpty(forest.loginId)) {
            c.alipayAccount = forest.loginId;
        }
        if (o.filterProtected && forest.protectedBubble) {
            return "森林有保护罩";
        }

        ProfileInfo profile = probeProfile(c.userId, forest.loginId);
        if (profile != null && profile.realFriend) {
            return "已是好友";
        }
        if (profile != null && !StringUtil.isEmpty(profile.alipayAccount)) {
            c.alipayAccount = profile.alipayAccount;
        }

        if (o.filterNoAvatar) {
            boolean hasAvatar = forest.hasAvatar || (profile != null && profile.hasAvatar);
            if (!hasAvatar) {
                return "无头像";
            }
        }
        if (o.filterNotRealName && !fromGroup) {
            boolean verified = forest.realNameVerified || (profile != null && profile.realNameVerified);
            if (profile == null && !forest.realNameVerified) {
                return "未实名认证（资料未取到）";
            }
            if (!verified) {
                return "未实名认证";
            }
        }
        if (o.targetGender != 0 || o.filterNoGender) {
            String g = profile == null ? "" : profile.gender;
            if (g == null) {
                g = "";
            }
            g = g.trim().toLowerCase(java.util.Locale.ROOT);
            if (o.filterNoGender && StringUtil.isEmpty(g)) {
                return "性别未公开";
            }
            if (o.targetGender == 1 && !"m".equals(g)) {
                return "性别不符（只要男）";
            }
            if (o.targetGender == 2 && !"f".equals(g)) {
                return "性别不符（只要女）";
            }
        }
        if (o.minForestEnergy > 0 && forest.energyKnown && forest.totalEnergy < o.minForestEnergy) {
            return "森林能量 " + forest.totalEnergy + "g 低于阈值 " + o.minForestEnergy + "g";
        }
        return null;
    }

    // ================== 资料探测 ==================

    private static ProfileInfo probeProfile(String userId, String alipayAccount) {
        try {
            ClassLoader cl = ApplicationHook.getClassLoader();
            Object rpcService = ApplicationHook.getServiceObject(
                    "com.alipay.mobile.framework.service.common.RpcService");
            if (rpcService == null) {
                return null;
            }
            Class<?> socialClass = XposedHelpers.findClass(
                    "com.alipay.mobilerelation.rpc.ScocialInfoQueryRpc", cl);
            if (socialClass == null) {
                return null;
            }
            Object social = XposedHelpers.callMethod(rpcService, "getRpcProxy", socialClass);
            Class<?> v2ReqClass = XposedHelpers.findClass(
                    "com.alipay.mobilerelation.rpc.protobuf.profilemessage.Request", cl);
            Object v2Req = XposedHelpers.newInstance(v2ReqClass);
            XposedHelpers.setObjectField(v2Req, "targetUserId", userId);
            if (!StringUtil.isEmpty(alipayAccount)) {
                XposedHelpers.setObjectField(v2Req, "alipayAccount", alipayAccount);
            }
            Object v2Result = XposedHelpers.callMethod(social, "getProfileV2", v2Req);
            Object baseInfo = v2Result == null ? null : XposedHelpers.getObjectField(v2Result, "baseInfo");
            if (baseInfo == null) {
                return null;
            }
            ProfileInfo info = new ProfileInfo();
            info.realFriend = Boolean.TRUE.equals(XposedHelpers.getObjectField(baseInfo, "realFriend"));
            info.hasAvatar = !StringUtil.isEmpty(str(XposedHelpers.getObjectField(baseInfo, "headImg")));
            String account = str(XposedHelpers.getObjectField(baseInfo, "alipayAccount"));
            if (!StringUtil.isEmpty(account)) {
                info.alipayAccount = account;
            }
            info.gender = str(XposedHelpers.getObjectField(baseInfo, "gender"));
            info.nickName = str(XposedHelpers.getObjectField(baseInfo, "nickName"));
            info.realNameVerified = isRealNameVerified(
                    str(XposedHelpers.getObjectField(baseInfo, "realNameStatus")),
                    str(XposedHelpers.getObjectField(baseInfo, "realName")),
                    false);
            return info;
        } catch (Throwable t) {
            return null;
        }
    }

    private static ForestInfo probeForest(String userId) {
        try {
            String text = AntForestRpcCall.queryFriendHomePage(userId);
            if (StringUtil.isEmpty(text)) {
                return null;
            }
            JSONObject jo = new JSONObject(text);
            String code = jo.optString("resultCode", "");
            if (!code.isEmpty() && !"SUCCESS".equalsIgnoreCase(code) && !"100".equals(code)) {
                return null;
            }
            ForestInfo info = new ForestInfo();
            JSONObject base = jo.optJSONObject("userBaseInfo");
            if (base != null) {
                info.profileKnown = true;
                info.hasAvatar = !StringUtil.isEmpty(base.optString("headPortrait", ""));
                info.realNameVerified = isRealNameVerified(
                        base.optString("realNameStatus", ""),
                        base.optString("realName", ""),
                        base.optBoolean("realNameVisable", false)
                                || base.optBoolean("certified", false)
                                || base.optBoolean("realNameAuth", false));
                String loginId = base.optString("loginId", "");
                if (!StringUtil.isEmpty(loginId)) {
                    info.loginId = loginId;
                }
            }
            JSONArray props = jo.optJSONArray("usingUserPropsNew");
            if (props != null) {
                long now = System.currentTimeMillis();
                for (int i = 0; i < props.length(); i++) {
                    JSONObject p = props.optJSONObject(i);
                    if (p == null) {
                        continue;
                    }
                    String group = p.optString("propGroup", "");
                    long endTime = p.optLong("endTime", 0L);
                    if ("shield".equalsIgnoreCase(group) && endTime > now) {
                        info.protectedBubble = true;
                    }
                }
            }
            JSONArray bubbles = jo.optJSONArray("bubbles");
            if (bubbles != null) {
                int sum = 0;
                boolean any = false;
                for (int i = 0; i < bubbles.length(); i++) {
                    JSONObject b = bubbles.optJSONObject(i);
                    if (b == null) {
                        continue;
                    }
                    int e = b.optInt("energy", 0);
                    if (e > 0) {
                        any = true;
                        sum += e;
                    }
                    if (b.optBoolean("isProtected", false) || b.optBoolean("protectFlag", false)) {
                        info.protectedBubble = true;
                    }
                }
                info.totalEnergy = sum;
                info.energyKnown = any;
            }
            return info;
        } catch (Throwable t) {
            return null;
        }
    }

    private static boolean isRealNameVerified(String status, String realName, boolean visible) {
        if (!StringUtil.isEmpty(status)) {
            String s = status.trim().toUpperCase();
            if ("N".equals(s) || "NO".equals(s) || "0".equals(s) || "FALSE".equals(s)
                    || "UNVERIFIED".equals(s) || "NONE".equals(s) || "UNREALNAME".equals(s)) {
                return false;
            }
            return true;
        }
        if (!StringUtil.isEmpty(realName) && !"null".equals(realName)) {
            return true;
        }
        return visible;
    }

    // ================== 采集 ==================

    private static List<Candidate> collect(Options o) {
        Map<String, Candidate> map = new LinkedHashMap<>();
        // 群列表每天刷新一次（预演模式下也要刷新，否则设置页选不到群）
        if (o.sourceGroup) {
            if (o.groupIds.isEmpty()) {
                int count = FriendGroupRpcCall.refreshGroups(o.selfId);
                Log.friend(count > 0
                        ? "自动加好友📚本人共有 " + count + " 个群，但还没勾选要从哪些群加人，请到设置页勾选"
                        : "自动加好友⚠️群好友来源已开，但没读到群列表，请稍后在设置页重试");
            } else {
                FriendGroupRpcCall.refreshGroups(o.selfId);
            }
        }
        if (o.sourceRecommend) {
            collectRecommend(map, o.selfId);
        }
        if (o.sourceGroup && !o.groupIds.isEmpty()) {
            collectGroups(map, o);
        } else if (o.sourceGroup) {
            Log.friend("自动加好友⚠️群好友来源已开，但没勾选任何群，本轮不抓群成员");
        }
        if (o.sourceFish) {
            collectFish(map, o.selfId);
        }
        if (o.sourcePvp) {
            collectPvp(map, o.selfId);
        }
        if (o.sourcePk) {
            collectPk(map, o.selfId);
        }
        int rankBefore = map.size();
        if (o.sourceFarm) {
            collectFarmRank(map, o.selfId);
        }
        if (o.sourceOceanRank) {
            collectOceanRank(map, o.selfId);
        }
        if (o.sourceStall) {
            collectStallRank(map, o.selfId);
        }
        if (o.sourceDessert) {
            collectDessertRank(map, o.selfId);
        }
        if (o.sourceRecommend || o.sourceFarm || o.sourceOceanRank || o.sourceStall || o.sourceDessert) {
            Log.friend("自动加好友📥其他功能好友合计新增 " + (map.size() - rankBefore) + " 个ID");
        }
        collectManualTargets(map, o.selfId);
        if (o.sourcePhoneSearch) {
            collectPhoneSearch(map, o.selfId);
        }
        if (o.sourceContacts) {
            collectContacts(map, o);
        }
        List<Candidate> list = new ArrayList<>(map.values());
        list.sort((a, b) -> Integer.compare(priority(a), priority(b)));
        return list;
    }

    private static int priority(Candidate c) {
        String s = c.sourceLabel == null ? "" : c.sourceLabel;
        if (s.contains("指定")) {
            return 0;
        }
        if (s.contains("群")) {
            return 1;
        }
        if (s.contains("推荐")) {
            return 2;
        }
        if (s.contains("1v1")) {
            return 4;
        }
        return 3;
    }

    private static void collectRecommend(Map<String, Candidate> map, String selfId) {
        try {
            int before = map.size();
            CollectStats st = new CollectStats();
            for (FriendRecommendRpcCall.RecUser u : FriendRecommendRpcCall.getRecommendUsers()) {
                if (u.userId == null || u.userId.equals(selfId)) {
                    continue;
                }
                st.hits++;
                if (map.containsKey(u.userId)) {
                    st.dups++;
                    continue;
                }
                Candidate c = new Candidate();
                c.userId = u.userId;
                c.sourceLabel = "好友推荐";
                c.displayName = StringUtil.isEmpty(u.name) ? maskName(u.userId) : u.name;
                c.avatarKnown = u.headImg != null;
                c.avatar = u.headImg;
                c.realNameKnown = u.realNameStatus != null;
                c.realNameVerified = !u.notRealName();
                map.put(u.userId, c);
                st.added++;
            }
            Log.friend(st.line("好友推荐", map.size()));
        } catch (Throwable t) {
            Log.error(TAG, "collectRecommend err:");
        }
    }

    private static void collectGroups(Map<String, Candidate> map, Options o) {
        try {
            int before = map.size();
            CollectStats st = new CollectStats();
            for (String groupId : o.groupIds) {
                List<String> members = FriendGroupRpcCall.memberIds(o.selfId, groupId);
                Map<String, String> accounts = FriendGroupRpcCall.memberAccounts(o.selfId, groupId);
                int added = 0;
                for (String userId : members) {
                    if (StringUtil.isEmpty(userId) || !looksLikeUserId(userId)) {
                        continue;
                    }
                    st.hits++;
                    if (userId.equals(o.selfId) || map.containsKey(userId)) {
                        st.dups++;
                        continue;
                    }
                    Candidate c = new Candidate();
                    c.userId = userId;
                    c.sourceLabel = "群好友";
                    c.displayName = maskName(userId);
                    c.alipayAccount = accounts.get(userId);
                    map.put(userId, c);
                    st.added++;
                    added++;
                }
                Log.friend("自动加好友📥群 " + groupId + " 成员 " + members.size() + " 人，新候选 " + added + " 人");
            }
            Log.friend(st.line("群好友", map.size()));
        } catch (Throwable t) {
            Log.error(TAG, "collectGroups err:");
        }
    }

    private static void collectPk(Map<String, Candidate> map, String selfId) {
        try {
            String raw = AntForestRpcCall.queryTopEnergyChallengeRanking();
            JSONObject jo = new JSONObject(raw);
            if (!isOk(jo)) {
                Log.friend("自动加好友⚠️PK榜返回异常: " + jo.optString("resultDesc"));
                return;
            }
            int before = map.size();
            CollectStats st = new CollectStats();
            collectArray(jo.optJSONArray("friendRanking"), "PK榜", map, selfId, st);
            collectArray(jo.optJSONArray("totalData"), "PK榜", map, selfId, st);
            collectObject(jo.optJSONObject("myself"), "PK榜", map, selfId, st);
            Log.friend(st.line("PK榜", map.size()));
        } catch (Throwable t) {
            Log.error(TAG, "collectPk err:");
        }
    }

    private static void collectPvp(Map<String, Candidate> map, String selfId) {
        try {
            JSONObject jo = new JSONObject(AntForestRpcCall.queryPvpHomeInfo());
            if (!isOk(jo)) {
                Log.friend("自动加好友⚠️1v1返回异常: " + jo.optString("resultDesc"));
                return;
            }
            int before = map.size();
            CollectStats st = new CollectStats();
            collectObject(jo, "1v1", map, selfId, st);
            Log.friend(st.line("1v1", map.size()));
        } catch (Throwable t) {
            Log.error(TAG, "collectPvp err:");
        }
    }

    private static void collectFish(Map<String, Candidate> map, String selfId) {
        try {
            int before = map.size();
            CollectStats st = new CollectStats();
            String uniqueId = AntOceanRpcCall.getAntfishUniqueId();
            String args = "[{\"source\":\"ANT_OCEAN\",\"uniqueId\":\"" + uniqueId + "\"}]";
            collectObject(new JSONObject(ApplicationHook.requestString(
                    "alipay.antaifish.h5.homepage", args)), "AI摸鱼", map, selfId, st);
            collectObject(new JSONObject(ApplicationHook.requestString(
                    "alipay.antaifish.h5.queryNeedAppraiseFishList", args)), "AI摸鱼", map, selfId, st);
            Log.friend(st.line("AI摸鱼", map.size()));
        } catch (Throwable t) {
            Log.error(TAG, "collectFish err:");
        }
    }

    private static void collectFarmRank(Map<String, Candidate> map, String selfId) {
        try {
            int before = map.size();
            CollectStats st = new CollectStats();
            for (int start : new int[]{0, 20}) {
                JSONObject jo = new JSONObject(AntFarmRpcCall.rankingList(start));
                if (!isOk(jo)) {
                    Log.friend("自动加好友⚠️庄园排行返回异常: " + jo.optString("resultDesc"));
                    break;
                }
                collectObject(jo, "庄园排行", map, selfId, st);
            }
            Log.friend(st.line("庄园排行", map.size()));
        } catch (Throwable t) {
            Log.error(TAG, "collectFarmRank err:");
        }
    }

    private static void collectOceanRank(Map<String, Candidate> map, String selfId) {
        try {
            int before = map.size();
            CollectStats st = new CollectStats();
            String raw = AntOceanRpcCall.queryUserRanking();
            JSONObject jo = new JSONObject(raw);
            if (!isOk(jo)) {
                Log.friend("自动加好友⚠️海洋排行返回异常: " + jo.optString("resultDesc"));
                return;
            }
            collectObject(jo, "海洋排行", map, selfId, st);
            Log.friend(st.line("海洋排行", map.size()));
        } catch (Throwable t) {
            Log.error(TAG, "collectOceanRank err:");
        }
    }

    private static void collectStallRank(Map<String, Candidate> map, String selfId) {
        try {
            int before = map.size();
            CollectStats st = new CollectStats();
            String rawDonate = AntStallRpcCall.rankCoinDonate();
            collectObject(new JSONObject(rawDonate), "摆摊排行", map, selfId, st);
            String rawReg = AntStallRpcCall.rankInviteRegister();
            collectObject(new JSONObject(rawReg), "摆摊排行", map, selfId, st);
            String rawOpen = AntStallRpcCall.rankInviteOpen();
            collectObject(new JSONObject(rawOpen), "摆摊排行", map, selfId, st);
            Log.friend(st.line("摆摊排行", map.size()));
        } catch (Throwable t) {
            Log.error(TAG, "collectStallRank err:");
        }
    }

    private static void collectDessertRank(Map<String, Candidate> map, String selfId) {
        try {
            int before = map.size();
            String raw = AntForestRpcCall.queryDessertBattleRankInfo();
            JSONObject jo = new JSONObject(raw);
            if (!isOk(jo)) {
                Log.friend("自动加好友⚠️甜品大战排行返回异常: " + jo.optString("resultDesc"));
                return;
            }
            CollectStats st = new CollectStats();
            collectObject(jo, "甜品排行", map, selfId, st);
            Log.friend(st.line("甜品大战", map.size()));
        } catch (Throwable t) {
            Log.error(TAG, "collectDessertRank err:");
        }
    }

    private static boolean isOk(JSONObject jo) {
        String code = jo.optString("resultCode", "");
        return code.isEmpty() || "SUCCESS".equalsIgnoreCase(code) || "100".equals(code);
    }

    /** 单个来源的抓取统计：命中（含重复）/ 去重（被前面来源占坑）/ 新增。 */
    private static final class CollectStats {
        int hits;
        int dups;
        int added;

        String line(String source, int total) {
            return "自动加好友📥" + source + ": 抓到" + hits + "个ID; 去重" + dups
                    + "个; 新增" + added + "个; 合计" + total + ".";
        }
    }

    private static void collectArray(JSONArray array, String source, Map<String, Candidate> map,
                                     String selfId, CollectStats stats) {
        if (array == null) {
            return;
        }
        for (int i = 0; i < array.length(); i++) {
            collectObject(array.optJSONObject(i), source, map, selfId, stats);
        }
    }

    private static void collectObject(Object value, String source, Map<String, Candidate> map,
                                      String selfId, CollectStats stats) {
        if (value instanceof JSONObject) {
            JSONObject jo = (JSONObject) value;
            Iterator<String> keys = jo.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                Object child = jo.opt(key);
                if (child instanceof String || child instanceof Number) {
                    String text = String.valueOf(child);
                    String lower = key.toLowerCase();
                    if (isUserIdKey(lower) && looksLikeUserId(text)) {
                        if (stats != null) {
                            stats.hits++;
                        }
                        if (text.equals(selfId) || map.containsKey(text)) {
                            if (stats != null) {
                                stats.dups++;
                            }
                        } else {
                            Candidate c = new Candidate();
                            c.userId = text;
                            c.sourceLabel = source;
                            c.displayName = maskName(text);
                            map.put(text, c);
                            if (stats != null) {
                                stats.added++;
                            }
                        }
                    }
                } else {
                    collectObject(child, source, map, selfId, stats);
                }
            }
        } else if (value instanceof JSONArray) {
            JSONArray array = (JSONArray) value;
            for (int i = 0; i < array.length(); i++) {
                collectObject(array.opt(i), source, map, selfId, stats);
            }
        }
    }

    private static boolean isUserIdKey(String lowerKey) {
        return lowerKey.contains("userid")
                || "friendid".equals(lowerKey)
                || "attackerid".equals(lowerKey)
                || "defenderid".equals(lowerKey)
                || "opponentid".equals(lowerKey)
                || "targetuserid".equals(lowerKey);
    }

    private static boolean looksLikeUserId(String text) {
        return text != null && text.startsWith("2088") && text.length() >= 12 && text.length() <= 32;
    }

    private static String maskName(String userId) {
        try {
            String name = UserIdMap.getMaskName(userId);
            return StringUtil.isEmpty(name) ? "用户" + userId.substring(userId.length() - 4) : name;
        } catch (Throwable ignored) {
            if (userId == null || userId.length() <= 4) {
                return "用户?";
            }
            return "用户" + userId.substring(userId.length() - 4);
        }
    }

    // ================== 手动名单 / 手机号 / 通讯录 ==================

    private static void collectManualTargets(Map<String, Candidate> map, String selfId) {
        try {
            File file = new File(FileUtil.CONFIG_DIRECTORY_FILE, "friendAddTargets.txt");
            if (!file.exists()) {
                return;
            }
            String body = FileUtil.readFromFile(file);
            if (StringUtil.isEmpty(body)) {
                return;
            }
            int before = map.size();
            CollectStats st = new CollectStats();
            for (String line : body.split("\n")) {
                String id = line.trim();
                if (id.isEmpty() || id.startsWith("#")) {
                    continue;
                }
                String account = null;
                int comma = id.indexOf(',');
                if (comma < 0) {
                    comma = id.indexOf(' ');
                }
                if (comma > 0) {
                    account = id.substring(comma + 1).trim();
                    id = id.substring(0, comma).trim();
                    if (account.isEmpty()) {
                        account = null;
                    }
                }
                if (!looksLikeUserId(id)) {
                    continue;
                }
                st.hits++;
                if (id.equals(selfId) || map.containsKey(id)) {
                    st.dups++;
                    continue;
                }
                Candidate c = new Candidate();
                c.userId = id;
                c.alipayAccount = account;
                c.sourceLabel = "指定名单";
                c.displayName = maskName(id);
                map.put(id, c);
                st.added++;
            }
            if (st.hits > 0) {
                Log.friend(st.line("指定名单", map.size()));
            }
        } catch (Throwable t) {
            Log.error(TAG, "collectManualTargets err:");
        }
    }

    private static void collectPhoneSearch(Map<String, Candidate> map, String selfId) {
        try {
            File file = new File(FileUtil.CONFIG_DIRECTORY_FILE, "friendAddPhones.txt");
            if (!file.exists()) {
                Log.friend("自动加好友📱手机号搜索：没有 friendAddPhones.txt，本轮跳过");
                return;
            }
            String body = FileUtil.readFromFile(file);
            if (StringUtil.isEmpty(body)) {
                return;
            }
            Object service = manageService();
            if (service == null) {
                return;
            }
            int total = 0;
            int hit = 0;
            int miss = 0;
            CollectStats st = new CollectStats();
            for (String line : body.split("\n")) {
                String text = line == null ? "" : line.trim();
                if (text.isEmpty() || text.startsWith("#")) {
                    continue;
                }
                int comma = text.indexOf(',');
                String phone = comma > 0 ? text.substring(0, comma).trim() : text;
                if (phone.isEmpty()) {
                    continue;
                }
                total++;
                if (phone.matches("\\d{16}")) {
                    st.hits++;
                    if (map.containsKey(phone)) {
                        st.dups++;
                    } else {
                        Candidate c = new Candidate();
                        c.userId = phone;
                        c.sourceLabel = "手机号搜索";
                        c.displayName = maskName(phone);
                        map.put(phone, c);
                        st.added++;
                        hit++;
                    }
                    continue;
                }
                List<Candidate> found = searchAccounts(service, phone, selfId, false);
                if (!found.isEmpty()) {
                    st.hits++;
                    if (map.containsKey(found.get(0).userId)) {
                        st.dups++;
                    } else {
                        map.put(found.get(0).userId, found.get(0));
                        st.added++;
                        hit++;
                    }
                } else {
                    miss++;
                }
            }
            Log.friend(st.line("手机号搜索", map.size()) + "，未命中 " + miss);
        } catch (Throwable t) {
            Log.error(TAG, "collectPhoneSearch err:");
        }
    }

    @SuppressWarnings("unchecked")
    private static List<Candidate> searchAccounts(Object service, String text, String selfId, boolean commonOnly) {
        List<Candidate> out = new ArrayList<>();
        try {
            ClassLoader cl = ApplicationHook.getClassLoader();
            Class<?> reqClass = XposedHelpers.findClass(
                    "com.alipay.mobilerelation.rpc.request.SearchContactReqPB", cl);
            if (reqClass == null) {
                return out;
            }
            Object req = XposedHelpers.newInstance(reqClass);
            XposedHelpers.setObjectField(req, "searchString", text);
            Object result = XposedHelpers.callMethod(service, "searchUser", req);
            if (result == null) {
                return out;
            }
            List<Candidate> active = new ArrayList<>();
            Object listObj = XposedHelpers.getObjectField(result, "searchResultVOList");
            if (listObj instanceof List) {
                for (Object item : (List<?>) listObj) {
                    if (item == null) {
                        continue;
                    }
                    Object idObj = XposedHelpers.getObjectField(item, "userId");
                    if (idObj == null) {
                        continue;
                    }
                    String id = String.valueOf(idObj);
                    if (StringUtil.isEmpty(id) || id.equals(selfId)) {
                        continue;
                    }
                    Object accObj = XposedHelpers.getObjectField(item, "userAccount");
                    Object nameObj = XposedHelpers.getObjectField(item, "showName");
                    Candidate c = new Candidate();
                    c.userId = id;
                    c.alipayAccount = accObj == null ? text : String.valueOf(accObj);
                    String showName = nameObj == null ? "" : String.valueOf(nameObj);
                    c.displayName = StringUtil.isEmpty(showName) || "null".equals(showName)
                            ? maskName(id) : showName;
                    c.sourceLabel = "手机号搜索";
                    out.add(c);
                    if (Boolean.TRUE.equals(XposedHelpers.getObjectField(item, "active"))) {
                        active.add(c);
                    }
                }
            }
            if (commonOnly) {
                if (!active.isEmpty()) {
                    return active;
                }
                if (!out.isEmpty()) {
                    return new ArrayList<>(out.subList(0, 1));
                }
            }
            return out;
        } catch (Throwable t) {
            return out;
        }
    }

    private static void collectContacts(Map<String, Candidate> map, Options o) {
        try {
            File dir = FileUtil.CONFIG_DIRECTORY_FILE;
            LinkedHashSet<String> numbers = new LinkedHashSet<>();
            numbers.addAll(readNumbers(new File(dir, CONTACTS_IMPORT_FILE)));
            int importedCount = numbers.size();
            int genCount = 0;
            if (o.contactPrefixEnabled) {
                List<String> gen = readNumbers(new File(dir, CONTACTS_GEN_FILE));
                genCount = gen.size();
                numbers.addAll(gen);
            }
            numbers.remove(o.selfId);
            if (numbers.isEmpty()) {
                Log.friend("自动加好友📇通讯录：没有号码可搜（导入 " + importedCount + " 个、生成 " + genCount
                        + " 个）；把 TXT 放到数据目录 " + CONTACTS_IMPORT_FILE);
                return;
            }
            Object service = manageService();
            if (service == null) {
                Log.friend("自动加好友📇通讯录：RpcService 不可用，本轮跳过");
                return;
            }
            long deadline = System.currentTimeMillis() + CONTACT_SEARCH_MAX_MS;
            int searched = 0;
            int hit = 0;
            int miss = 0;
            int added = 0;
            int overflow = 0;
            for (String phone : numbers) {
                if (searched >= CONTACT_SEARCH_MAX_PER_RUN || System.currentTimeMillis() > deadline) {
                    overflow = numbers.size() - searched;
                    break;
                }
                List<Candidate> list = searchAccounts(service, phone, o.selfId, o.contactsCommonOnly);
                searched++;
                if (list.isEmpty()) {
                    miss++;
                } else {
                    for (Candidate c : list) {
                        hit++;
                        savePoolEntry(c, phone);
                        if (o.contactsSearchOnly) {
                            continue;
                        }
                        c.sourceLabel = "通讯录";
                        if (!map.containsKey(c.userId)) {
                            map.put(c.userId, c);
                            added++;
                        }
                    }
                }
                TimeUtil.sleep(CONTACT_SEARCH_GAP_MS);
            }
            Log.friend("自动加好友📇通讯录：号码 " + numbers.size() + " 个（导入 " + importedCount
                    + "、生成 " + genCount + "），本轮搜索 " + searched + "，命中 " + hit + "，未命中 " + miss
                    + (overflow > 0 ? "，超单轮上限未搜 " + overflow : "")
                    + (o.contactsSearchOnly ? "，只搜索模式：已存入备用池" : "，加入候选 " + added));
        } catch (Throwable t) {
            Log.error(TAG, "collectContacts err:");
        }
    }

    private static List<String> readNumbers(File f) {
        List<String> out = new ArrayList<>();
        try {
            if (f == null || !f.exists()) {
                return out;
            }
            String body = FileUtil.readFromFile(f);
            if (StringUtil.isEmpty(body)) {
                return out;
            }
            for (String line : body.split("\n")) {
                String s = line == null ? "" : line.trim();
                if (s.isEmpty() || s.startsWith("#")) {
                    continue;
                }
                String digits = s.replaceAll("[^0-9]", "");
                if (digits.length() > 11 && digits.startsWith("86")) {
                    digits = digits.substring(2);
                }
                if (digits.length() == 11) {
                    out.add(digits);
                }
            }
        } catch (Throwable t) {
            Log.error(TAG, "readNumbers err:");
        }
        return out;
    }

    private static JSONObject loadPool() {
        try {
            File f = poolFile();
            if (!f.exists()) {
                return new JSONObject();
            }
            String text = FileUtil.readFromFile(f);
            if (StringUtil.isEmpty(text)) {
                return new JSONObject();
            }
            return new JSONObject(text);
        } catch (Throwable t) {
            return new JSONObject();
        }
    }

    private static void savePool(JSONObject pool) {
        try {
            FileUtil.write2File(pool.toString(), poolFile());
        } catch (Throwable t) {
            Log.error(TAG, "savePool err:");
        }
    }

    private static void savePoolEntry(Candidate c, String phone) {
        try {
            JSONObject pool = loadPool();
            JSONArray items = pool.optJSONArray("items");
            JSONArray out = new JSONArray();
            boolean found = false;
            for (int i = 0; items != null && i < items.length(); i++) {
                JSONObject it = items.optJSONObject(i);
                if (it == null) {
                    continue;
                }
                if (!c.userId.equals(it.optString("userId"))) {
                    out.put(it);
                    continue;
                }
                it.put("account", c.alipayAccount == null ? "" : c.alipayAccount);
                it.put("name", c.displayName == null ? "" : c.displayName);
                it.put("phone", phone);
                it.put("ts", System.currentTimeMillis());
                out.put(it);
                found = true;
            }
            if (!found) {
                JSONObject it = new JSONObject();
                it.put("userId", c.userId);
                it.put("account", c.alipayAccount == null ? "" : c.alipayAccount);
                it.put("name", c.displayName == null ? "" : c.displayName);
                it.put("phone", phone);
                it.put("ts", System.currentTimeMillis());
                it.put("added", false);
                out.put(it);
            }
            pool.put("items", out);
            savePool(pool);
        } catch (Throwable ignored) {
        }
    }

    private static int refillFromPool(Map<String, Candidate> map) {
        try {
            JSONObject pool = loadPool();
            JSONArray items = pool.optJSONArray("items");
            if (items == null || items.length() == 0) {
                return 0;
            }
            List<JSONObject> pending = new ArrayList<>();
            for (int i = 0; i < items.length(); i++) {
                JSONObject it = items.optJSONObject(i);
                if (it == null || it.optBoolean("added", false)) {
                    continue;
                }
                String id = it.optString("userId", "");
                if (StringUtil.isEmpty(id) || map.containsKey(id)) {
                    continue;
                }
                pending.add(it);
            }
            pending.sort((a, b) -> Long.compare(b.optLong("ts", 0L), a.optLong("ts", 0L)));
            int n = 0;
            for (JSONObject it : pending) {
                if (n >= POOL_REFILL_PER_RUN) {
                    break;
                }
                Candidate c = new Candidate();
                c.userId = it.optString("userId");
                String acc = it.optString("account", "");
                c.alipayAccount = StringUtil.isEmpty(acc) ? null : acc;
                String name = it.optString("name", "");
                c.displayName = StringUtil.isEmpty(name) ? maskName(c.userId) : name;
                c.sourceLabel = "通讯录备用池";
                map.put(c.userId, c);
                n++;
            }
            return n;
        } catch (Throwable t) {
            return 0;
        }
    }

    private static void markPoolAdded(String userId) {
        try {
            JSONObject pool = loadPool();
            JSONArray items = pool.optJSONArray("items");
            if (items == null) {
                return;
            }
            boolean changed = false;
            for (int i = 0; i < items.length(); i++) {
                JSONObject it = items.optJSONObject(i);
                if (it != null && userId.equals(it.optString("userId")) && !it.optBoolean("added", false)) {
                    it.put("added", true);
                    changed = true;
                }
            }
            if (changed) {
                savePool(pool);
            }
        } catch (Throwable ignored) {
        }
    }

    public static int poolSize() {
        try {
            JSONArray items = loadPool().optJSONArray("items");
            return items == null ? 0 : items.length();
        } catch (Throwable t) {
            return 0;
        }
    }

    public static String contactsSummary() {
        try {
            File dir = FileUtil.CONFIG_DIRECTORY_FILE;
            int imp = readNumbers(new File(dir, CONTACTS_IMPORT_FILE)).size();
            int gen = readNumbers(new File(dir, CONTACTS_GEN_FILE)).size();
            return "导入 " + imp + " 个 · 生成 " + gen + " 个 · 备用池 " + poolSize() + " 人";
        } catch (Throwable t) {
            return "读取失败";
        }
    }

    public static String importContacts() {
        try {
            File dir = FileUtil.CONFIG_DIRECTORY_FILE;
            File dest = new File(dir, CONTACTS_IMPORT_FILE);
            LinkedHashSet<String> all = new LinkedHashSet<>(readNumbers(dest));
            int before = all.size();
            String[] candidates = {
                    FileUtil.MAIN_DIRECTORY_FILE.getAbsolutePath() + "/" + CONTACTS_IMPORT_FILE,
                    "/storage/emulated/0/Download/" + CONTACTS_IMPORT_FILE,
                    "/sdcard/Download/" + CONTACTS_IMPORT_FILE,
                    "/storage/emulated/0/" + CONTACTS_IMPORT_FILE,
                    "/sdcard/" + CONTACTS_IMPORT_FILE
            };
            boolean any = false;
            for (String p : candidates) {
                File f = new File(p);
                if (!f.exists() || f.getAbsolutePath().equals(dest.getAbsolutePath())) {
                    continue;
                }
                List<String> nums = readNumbers(f);
                if (nums.isEmpty()) {
                    continue;
                }
                all.addAll(nums);
                any = true;
            }
            if (!any && before == 0) {
                return "没找到通讯录文件：请把 TXT（一行一个手机号）放到 Sesame-ST/" + CONTACTS_IMPORT_FILE
                        + "（也支持 Download/" + CONTACTS_IMPORT_FILE + "）";
            }
            StringBuilder sb = new StringBuilder();
            for (String n : all) {
                sb.append(n).append('\n');
            }
            FileUtil.write2File(sb.toString(), dest);
            return "导入完成：通讯录共 " + all.size() + " 个号码（新增 " + (all.size() - before) + "）";
        } catch (Throwable t) {
            return "导入失败：" + t;
        }
    }

    public static String generateContacts(String prefix8) {
        try {
            String p = prefix8 == null ? "" : prefix8.trim().replaceAll("[^0-9]", "");
            if (!p.matches("1\\d{7}")) {
                return "前缀要 8 位手机号段，例如 13980853";
            }
            File dir = FileUtil.CONFIG_DIRECTORY_FILE;
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 1000; i++) {
                sb.append(p).append(String.format(java.util.Locale.ROOT, "%03d", i)).append('\n');
            }
            FileUtil.write2File(sb.toString(), new File(dir, CONTACTS_GEN_FILE));
            return "已生成 " + p + "000 ~ " + p + "999 共 1000 个号码";
        } catch (Throwable t) {
            return "生成失败：" + t;
        }
    }

    public static String clearContacts() {
        try {
            File dir = FileUtil.CONFIG_DIRECTORY_FILE;
            int keep = poolSize();
            FileUtil.write2File("", new File(dir, CONTACTS_IMPORT_FILE));
            FileUtil.write2File("", new File(dir, CONTACTS_GEN_FILE));
            return "通讯录已清空（导入 + 生成两份号码），备用池保留 " + keep + " 人";
        } catch (Throwable t) {
            return "清空失败：" + t;
        }
    }

    // ================== 发送 ==================

    private static String buildGreeting(Options o) {
        String nick = "";
        try {
            if (o != null && !StringUtil.isEmpty(o.selfId)) {
                io.github.stone.sesame.entity.UserEntity ue = UserIdMap.get(o.selfId);
                if (ue != null && !StringUtil.isEmpty(ue.getShowName())) {
                    nick = ue.getShowName().trim();
                }
            }
        } catch (Throwable ignored) {
        }
        String prefix = StringUtil.isEmpty(nick) ? "" : "我是" + nick + "，";
        String pick = "";
        if (o != null && !StringUtil.isEmpty(o.greetingTemplates)) {
            List<String> list = new ArrayList<>();
            for (String s : o.greetingTemplates.split("\\|")) {
                if (s != null && !s.trim().isEmpty()) {
                    list.add(s.trim());
                }
            }
            if (!list.isEmpty()) {
                pick = list.get(io.github.stone.sesame.util.RandomUtil.nextInt(0, list.size()));
            }
        }
        String msg = prefix + pick;
        if (msg.length() > 40) {
            msg = msg.substring(0, 40);
        }
        return msg;
    }

    private static String brief(String desc) {
        if (desc == null) {
            return "";
        }
        int sp = desc.indexOf(' ');
        String head = sp > 0 ? desc.substring(0, sp) : desc;
        return head.length() > 24 ? head.substring(0, 24) : head;
    }

    private static Object manageService() {
        try {
            Object rpcService = ApplicationHook.getServiceObject(
                    "com.alipay.mobile.framework.service.common.RpcService");
            if (rpcService == null) {
                return null;
            }
            ClassLoader cl = ApplicationHook.getClassLoader();
            Class<?> serviceClass = XposedHelpers.findClass(
                    "com.alipay.mobilerelation.rpc.MobileRelationManagePBService", cl);
            return XposedHelpers.callMethod(rpcService, "getRpcProxy", serviceClass);
        } catch (Throwable t) {
            return null;
        }
    }

    private static AddResult addFriend(Candidate c, Options o) {
        try {
            ClassLoader classLoader = ApplicationHook.getClassLoader();
            Object rpcService = ApplicationHook.getServiceObject(
                    "com.alipay.mobile.framework.service.common.RpcService");
            if (rpcService == null) {
                return AddResult.fail("RpcService 不可用");
            }
            Class<?> serviceClass = XposedHelpers.findClass(
                    "com.alipay.mobilerelation.rpc.MobileRelationManagePBService", classLoader);
            Object service = XposedHelpers.callMethod(rpcService, "getRpcProxy", serviceClass);

            Class<?> reqClass = XposedHelpers.findClass(
                    "com.alipay.mobilerelation.biz.shared.req.AddFriendReqPB", classLoader);
            Object req = XposedHelpers.newInstance(reqClass);
            String greeting = buildGreeting(o);
            XposedHelpers.setObjectField(req, "targetUserId", c.userId);
            XposedHelpers.setObjectField(req, "source", SOURCE_ANTFOREST_STRANGER);
            XposedHelpers.setObjectField(req, "bizType", "9");
            XposedHelpers.setObjectField(req, "message", greeting);
            XposedHelpers.setObjectField(req, "showRealName", Boolean.TRUE);
            if (StringUtil.isEmpty(c.alipayAccount)) {
                c.alipayAccount = queryLoginId(c.userId);
            }
            if (StringUtil.isEmpty(c.alipayAccount)) {
                c.alipayAccount = queryAccount(service, c.userId);
            }
            if (!StringUtil.isEmpty(c.alipayAccount)) {
                XposedHelpers.setObjectField(req, "alipayAccount", c.alipayAccount);
            }
            Object extInfo = newExtInfo(classLoader);
            if (extInfo != null) {
                XposedHelpers.setObjectField(req, "extInfo", extInfo);
            }

            Object result = XposedHelpers.callMethod(service, "addFriendRequest", req);
            if (result == null) {
                return AddResult.fail("返回为空");
            }
            int code = intField(result, "resultCode", -1);
            String desc = stringField(result, "resultDesc");
            Boolean success = boolField(result, "success");
            if (code == RESULT_REQUEST_SENT) {
                return AddResult.ok("已发送申请(342)");
            }
            if (code == RESULT_ALREADY_FRIEND) {
                return AddResult.ok("对方已是好友(306)");
            }
            if (code == RESULT_SUCCESS || Boolean.TRUE.equals(success)) {
                return AddResult.ok("添加成功(" + code + ")");
            }
            if (code == RESULT_RISK
                    || (desc != null && (desc.contains("风控") || desc.contains("设备可能")))) {
                return AddResult.fail("风控拦截(" + code + ")" + (StringUtil.isEmpty(desc) ? "" : " " + desc));
            }
            if (code == RESULT_POPULAR
                    || (desc != null && (desc.contains("人气太旺") || desc.contains("请求已失败")
                    || desc.contains("稍候") || desc.contains("频繁")))) {
                return AddResult.softFail("对方暂不可加(" + code + ")" + (StringUtil.isEmpty(desc) ? "" : " " + desc));
            }
            return AddResult.fail("失败(" + code + ")" + (StringUtil.isEmpty(desc) ? "" : " " + desc));
        } catch (Throwable t) {
            Throwable cause = t;
            while ((cause instanceof java.lang.reflect.InvocationTargetException
                    || cause instanceof RuntimeException)
                    && cause.getCause() != null && cause.getCause() != cause) {
                cause = cause.getCause();
            }
            String message = cause.getMessage();
            return AddResult.fail("调用异常: " + cause.getClass().getSimpleName()
                    + (StringUtil.isEmpty(message) ? "" : " " + message));
        }
    }

    private static Object newExtInfo(ClassLoader cl) {
        try {
            Class<?> c = XposedHelpers.findClassIfExists(
                    "com.alipay.mobilerelation.biz.shared.resp.MapStringString", cl);
            return c == null ? null : XposedHelpers.newInstance(c);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static String queryLoginId(String userId) {
        try {
            String body = AntForestRpcCall.queryFriendHomePage(userId);
            if (StringUtil.isEmpty(body)) {
                return null;
            }
            JSONObject root = new JSONObject(body);
            JSONObject base = root.optJSONObject("userBaseInfo");
            if (base == null) {
                return null;
            }
            String loginId = base.optString("loginId", "");
            if (!StringUtil.isEmpty(loginId) && loginId.contains("*")) {
                return loginId;
            }
        } catch (Throwable t) {
            Log.error(TAG, "queryLoginId err:");
        }
        return null;
    }

    private static String queryAccount(Object service, String userId) {
        try {
            Object result = null;
            ClassLoader cl = ApplicationHook.getClassLoader();
            Class<?> reqClass = XposedHelpers.findClass(
                    "com.alipay.mobilerelation.rpc.request.SearchContactReqPB", cl);
            if (reqClass != null) {
                Object req = XposedHelpers.newInstance(reqClass);
                XposedHelpers.setObjectField(req, "searchString", userId);
                result = XposedHelpers.callMethod(service, "searchUser", req);
            }
            if (result == null) {
                return null;
            }
            Object listObj = XposedHelpers.getObjectField(result, "searchResultVOList");
            if (listObj instanceof List) {
                for (Object item : (List<?>) listObj) {
                    if (item == null) {
                        continue;
                    }
                    Object id = XposedHelpers.getObjectField(item, "userId");
                    Object acc = XposedHelpers.getObjectField(item, "userAccount");
                    if (acc != null && (id == null || userId.equals(String.valueOf(id)))) {
                        return String.valueOf(acc);
                    }
                }
            }
            return null;
        } catch (Throwable t) {
            return null;
        }
    }

    private static int intField(Object obj, String name, int def) {
        try {
            Object v = XposedHelpers.getObjectField(obj, name);
            return v instanceof Number ? ((Number) v).intValue() : def;
        } catch (Throwable ignored) {
            return def;
        }
    }

    private static String stringField(Object obj, String name) {
        try {
            Object v = XposedHelpers.getObjectField(obj, name);
            return v == null ? "" : String.valueOf(v);
        } catch (Throwable ignored) {
            return "";
        }
    }

    private static Boolean boolField(Object obj, String name) {
        try {
            Object v = XposedHelpers.getObjectField(obj, name);
            return v instanceof Boolean ? (Boolean) v : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static String str(Object v) {
        return v == null ? "" : String.valueOf(v);
    }

}
