package io.github.stone.sesame.dingtalk;

import com.fasterxml.jackson.annotation.JsonIgnore;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import io.github.stone.sesame.data.ModelField;
import io.github.stone.sesame.data.ModelFields;
import io.github.stone.sesame.data.modelFieldExt.BooleanModelField;
import io.github.stone.sesame.data.modelFieldExt.ChoiceModelField;
import io.github.stone.sesame.data.modelFieldExt.IntegerModelField;
import io.github.stone.sesame.data.modelFieldExt.ListModelField;
import io.github.stone.sesame.data.modelFieldExt.StringModelField;
import io.github.stone.sesame.util.FileUtil;
import io.github.stone.sesame.util.JsonUtil;
import lombok.Data;

/**
 * 钉钉侧独立配置(ConfigV2 风格)。
 *
 * <p>整份配置使用 Jackson 序列化为 {@code config_v2_<账号>.json}, 基础项以
 * {@link ModelFields} 声明, 群/成员与合种水量列表作为附加段落一起持久化。
 * 与支付宝侧 ConfigV2 完全独立, 仅在设置页复用 ModelField 组件。</p>
 */
@Data
public class DdConfigV2 {

    public static final String MODEL_CODE = "DdBasic";

    private static final String DEFAULT_FILE_NAME = "config_v2.json";

    /** 账号配置子目录名 */
    private static final String USER_DIR_NAME = "config";

    @JsonIgnore
    public static final DdConfigV2 INSTANCE = new DdConfigV2();

    public static final String F_ENABLED = "enabled";
    public static final String F_INTERVAL = "intervalMinutes";
    public static final String F_EXEC_AT_TIMES = "execAtTimes";
    public static final String F_CAPTURE = "captureEnabled";
    public static final String F_RUNTIME_LOG = "runtimeLogEnabled";
    public static final String F_WATERING_ENABLED = "wateringEnabled";
    public static final String F_EMOTION_ENABLED = "emotionEnabled";
    public static final String F_BLIND_ENABLED = "blindEnabled";
    public static final String F_REMIND_ENABLED = "remindEnabled";
    public static final String F_DAILY_MESSAGE_ENABLED = "dailyMessageEnabled";
    public static final String F_SPECIAL_MAX_DEPTH = "specialMaxDepth";
    public static final String F_SPECIAL_MAX_JOIN = "specialMaxJoin";
    public static final String F_PER_USER_LIMIT = "perUserDailyLimit";
    public static final String F_DAILY_MSG_LIMIT = "dailyEmotionMessageLimit";
    public static final String F_DAILY_USER_LIMIT = "dailyEmotionUserLimit";
    public static final String F_MAX_SCAN = "maxMessagesScan";
    public static final String F_HISTORY_TIMEOUT = "messageHistoryTimeoutMs";
    public static final String F_EMOTION_PER_MINUTE = "emotionPerMinuteLimit";
    public static final String F_EMOTION_GAP_MS = "emotionSendGapMs";
    public static final String F_EMOTION_CONFIRM_MS = "emotionConfirmTimeoutMs";
    public static final String F_RECONCILE_GAP = "reconcileRequestGapMs";
    public static final String F_WATER_RANK_REFRESH = "waterRankRefreshMinutes";
    public static final String F_EMOTION_ANY_DAY = "emotionAnyDay";
    /** 强独的手动群工具字段：不存全局、不跟随全局。 */
    public static final String F_MUTE_TOOL_ENABLED = "muteToolEnabled";
    public static final String F_MUTE_GROUPS = "muteGroups";
    public static final String F_QUIT_TOOL_ENABLED = "quitToolEnabled";
    public static final String F_QUIT_GROUPS = "quitGroups";
    public static final String F_WATER_CONTINUE_OVER200 = "waterContinueOver200";
    public static final String F_REMIND_MODE = "noMessageRemindMode";
    public static final String F_REMIND_INTERVAL = "remindIntervalMinutes";
    public static final String F_REMIND_UNSENT_ENABLED = "remindUnsentEnabled";
    public static final String F_REMIND_UNSENT_RANGE = "remindUnsentRange";
    public static final String F_NO_MESSAGE_TEMPLATE = "noMessageTemplate";
    public static final String F_EMOTION_SHORTFALL_TEMPLATE = "emotionShortfallTemplate";
    public static final String F_NO_MESSAGE_MAX = "noMessageMaxPerUserPerDay";
    public static final String F_GROUP_INTERVAL = "groupIntervalSeconds";
    public static final String F_RETRY = "retry";
    public static final String F_MESSAGE_KEEP_DAYS = "messageKeepDays";
    public static final String F_LOG_KEEP_DAYS = "logKeepDays";
    public static final String F_KEEP_ALIVE_ALIPAY = "keepAliveAlipayEnabled";
    public static final String F_KEEP_ALIVE_INTERVAL = "keepAliveIntervalMinutes";
    public static final String F_MESSAGE_INTERVAL = "messageSendIntervalSeconds";
    public static final String F_REMIND_LIKE_ENABLED = "remindLikeEnabled";
    public static final String F_REMIND_LIKE_RANGE = "remindLikeRange";
    public static final String F_REMIND_LIKE_TEMPLATE = "remindLikeTemplate";
    public static final String F_REMIND_WATER_ENABLED = "remindWaterEnabled";
    public static final String F_REMIND_WATER_RANGE = "remindWaterRange";
    public static final String F_REMIND_WATER_TEMPLATE = "remindWaterTemplate";
    public static final String F_REMIND_BE_ENABLED = "remindBeEnabled";
    public static final String F_REMIND_BE_RANGE = "remindBeRange";
    public static final String F_REMIND_BE_TEMPLATE = "remindBeTemplate";
    public static final String F_AUTH_REBIND = "alipayAuthRebindEnabled";
    public static final String F_VERIFY_DEVIATION = "verifyDeviationMs";
    /** 应贴角色组：所有群共用一份，跟随/独立标记复用 config_inherit.json 的 fields。 */
    public static final String F_ROLE_GROUPS = "roleGroups";

    /** 基础页字段顺序, wateringEnabled 放在合种页 */
    public static final String[] BASIC_FIELD_CODES = {
            F_ENABLED, F_INTERVAL, F_EXEC_AT_TIMES,
            F_PER_USER_LIMIT, F_DAILY_MSG_LIMIT, F_DAILY_USER_LIMIT,
            F_MAX_SCAN, F_HISTORY_TIMEOUT, F_EMOTION_ANY_DAY,
            F_EMOTION_PER_MINUTE, F_EMOTION_GAP_MS, F_EMOTION_CONFIRM_MS, F_RECONCILE_GAP,
            F_WATER_RANK_REFRESH,
            F_WATER_CONTINUE_OVER200,
            F_GROUP_INTERVAL, F_RETRY,
            F_MESSAGE_KEEP_DAYS, F_LOG_KEEP_DAYS,
            F_KEEP_ALIVE_ALIPAY, F_KEEP_ALIVE_INTERVAL,
            F_RUNTIME_LOG, F_CAPTURE
    };

    /** 提醒页字段顺序 */
    public static final String[] REMIND_FIELD_CODES = {
            F_REMIND_ENABLED,
            F_DAILY_MESSAGE_ENABLED,
            F_MESSAGE_INTERVAL,
            F_NO_MESSAGE_MAX, F_REMIND_INTERVAL,
            F_REMIND_MODE,
            F_REMIND_UNSENT_ENABLED, F_REMIND_UNSENT_RANGE, F_NO_MESSAGE_TEMPLATE,
            F_EMOTION_SHORTFALL_TEMPLATE,
            F_REMIND_LIKE_ENABLED, F_REMIND_LIKE_RANGE, F_REMIND_LIKE_TEMPLATE,
            F_REMIND_BE_ENABLED, F_REMIND_BE_RANGE, F_REMIND_BE_TEMPLATE,
            F_REMIND_WATER_ENABLED, F_REMIND_WATER_RANGE, F_REMIND_WATER_TEMPLATE
    };

    private static final String[] REMIND_LABELS = {"逐一提醒", "统一提醒"};
    private static final String[] REMIND_VALUES = {"each", "all"};

    /** ConfigV2 结构: 模型编码 -> 字段集合, Jackson 直接序列化该 Map */
    private Map<String, ModelFields> modelFieldsMap = new LinkedHashMap<>();

    /** 群与成员配置 */
    private List<DdConfig.Group> groups = new ArrayList<>();

    /** 应贴角色组: 所有群共用一份 */
    private List<DdConfig.RoleGroup> roleGroups = new ArrayList<>();

    /** 是否已补过内置默认角色组(防止用户删空后被重复补回) */
    private boolean roleGroupsSeeded;

    /** 合种日浇水量: cid -> 每日克数 */
    private Map<String, Integer> cooperateWaterList = new LinkedHashMap<>();

    /** 合种总水量: cid -> 累计上限克数 */
    private Map<String, Integer> cooperateWaterTotalLimitList = new LinkedHashMap<>();

    /** 专列浇水: cid -> 累计总水量目标克数(单日浇水上限 500g, 跨天累计直到目标) */
    private Map<String, Integer> specialWaterList = new LinkedHashMap<>();

    /** 浇水未浇够提醒: 需要发送提醒的群 cid 集合 */
    private Set<String> remindWaterGroups = new LinkedHashSet<>();

    private long accountUid;

    /** 核贴判断偏离间隔(毫秒): 钉钉贴贴时间与支付宝能量到账时间相差不超过该值时视为已确认。 */
    private int verifyDeviationMs = 800;

    /** 配置保存版本号(毫秒), 多目录并存时以最新保存的那份为准。 */
    private long revision;

    private String accountUserId = "";

    private String accountCorpId = "";

    @JsonIgnore
    private transient boolean init;

    public DdConfigV2() {
        modelFieldsMap.put(MODEL_CODE, createDefaultFields());
    }

    @JsonIgnore
    public ModelFields getFields() {
        return modelFieldsMap.get(MODEL_CODE);
    }

    @JsonIgnore
    public ModelField<?> get(String code) {
        ModelFields fields = getFields();
        return fields == null ? null : fields.get(code);
    }

    public List<DdConfig.Group> getGroups() {
        return groups;
    }

    public Map<String, Integer> getCooperateWaterList() {
        return cooperateWaterList;
    }

    public Map<String, Integer> getCooperateWaterTotalLimitList() {
        return cooperateWaterTotalLimitList;
    }

    public Map<String, Integer> getSpecialWaterList() {
        return specialWaterList;
    }

    public Set<String> getRemindWaterGroups() {
        return remindWaterGroups;
    }

    @JsonIgnore
    public void applyGlobalGroupBlocks(String uid) {
        if (uid == null || uid.trim().isEmpty()) {
            return;
        }
        JSONObject blocks = DdGlobalConfig.readGroupBlocks();
        if (blocks.length() == 0) {
            return;
        }
        DdGlobalConfig.InheritState state = DdGlobalConfig.readInherit(uid);
        if (!state.useGlobal) {
            return;
        }
        Set<String> followFields = new LinkedHashSet<>();
        for (String field : DdGroupBlocks.ALL_GROUP_FIELDS) {
            if (!state.fields.contains(field)) {
                followFields.add(field);
            }
        }
        DdGroupBlocks.applyFields(this, blocks, followFields);
    }

    /**
     * 应用全局角色组：跟随全局时直接取全局列表；独立账号保留自己的列表，
     * 首次升级且没有旧角色组时补内置四组。
     */
    @JsonIgnore
    public void applyGlobalRoleGroups(String uid) {
        if (DdGlobalConfig.isInherit(uid, F_ROLE_GROUPS)) {
            // 全局列表已初始化就整体以全局为准(全局删空也会同步清掉账号侧旧值)
            if (DdGlobalConfig.isRoleGroupsSeeded()) {
                roleGroups = parseRoleGroups(DdGlobalConfig.readRoleGroupsJson());
                roleGroupsSeeded = true;
            }
        } else if (!roleGroupsSeeded) {
            mergeRoleGroups(roleGroups, defaultRoleGroups());
            roleGroupsSeeded = true;
        }
    }

    /** 内置默认角色组: 50贴手组 / 50收贴组 / 2小号贴手组 / 大号收贴组。 */
    public static List<DdConfig.RoleGroup> defaultRoleGroups() {
        List<DdConfig.RoleGroup> list = new ArrayList<>();
        list.add(new DdConfig.RoleGroup("50贴手组", 9900, 0));
        list.add(new DdConfig.RoleGroup("50收贴组", 0, 9900));
        list.add(new DdConfig.RoleGroup("2小号贴手组", 396, 0));
        list.add(new DdConfig.RoleGroup("大号收贴组", 0, 396));
        return list;
    }

    /** 同名去重合并(已存在的保留原值，仅补缺少的组)。 */
    public static void mergeRoleGroups(List<DdConfig.RoleGroup> target,
                                       List<DdConfig.RoleGroup> source) {
        if (target == null || source == null) {
            return;
        }
        for (DdConfig.RoleGroup role : source) {
            if (role == null || role.name == null || role.name.trim().isEmpty()) {
                continue;
            }
            mergeRoleGroupIfAbsent(target, role.name.trim(),
                    Math.max(0, role.energy), Math.max(0, role.beEmotionEnergy));
        }
    }

    public static void mergeRoleGroupIfAbsent(List<DdConfig.RoleGroup> target,
                                              String name, int energy, int beEmotionEnergy) {
        if (target == null || name == null || name.trim().isEmpty()) {
            return;
        }
        String safeName = name.trim();
        for (DdConfig.RoleGroup existing : target) {
            if (existing != null && safeName.equals(existing.name)) {
                return;
            }
        }
        target.add(new DdConfig.RoleGroup(safeName, Math.max(0, energy),
                Math.max(0, beEmotionEnergy)));
    }

    public static JSONArray roleGroupsToJson(List<DdConfig.RoleGroup> roles) {
        JSONArray arr = new JSONArray();
        try {
            if (roles != null) {
                for (DdConfig.RoleGroup role : roles) {
                    if (role == null || role.name == null || role.name.trim().isEmpty()) {
                        continue;
                    }
                    JSONObject item = new JSONObject();
                    item.put("name", role.name.trim());
                    item.put("energy", Math.max(0, role.energy));
                    item.put("beEmotionEnergy", Math.max(0, role.beEmotionEnergy));
                    arr.put(item);
                }
            }
        } catch (Throwable ignored) {
        }
        return arr;
    }

    public static List<DdConfig.RoleGroup> parseRoleGroups(JSONArray arr) {
        List<DdConfig.RoleGroup> result = new ArrayList<>();
        if (arr == null) {
            return result;
        }
        for (int i = 0; i < arr.length(); i++) {
            JSONObject item = arr.optJSONObject(i);
            if (item == null) {
                continue;
            }
            String name = item.optString("name", "").trim();
            if (name.isEmpty()) {
                continue;
            }
            result.add(new DdConfig.RoleGroup(name,
                    Math.max(0, item.optInt("energy", 0)),
                    Math.max(0, item.optInt("beEmotionEnergy", 0))));
        }
        return result;
    }

    /** 把旧配置各群下的角色组合并到顶层列表(只读旧字段, 不改写)。 */
    private static void mergeLegacyGroupRoles(List<DdConfig.RoleGroup> target,
                                              List<DdConfig.Group> groups) {
        if (target == null || groups == null) {
            return;
        }
        for (DdConfig.Group group : groups) {
            if (group != null) {
                mergeRoleGroups(target, group.roleGroups);
            }
        }
    }

    @JsonIgnore
    public JSONObject exportGroupBlocks() {
        return DdGroupBlocks.extract(this);
    }

    @JsonIgnore
    public boolean enabledValue() {
        return bool(F_ENABLED);
    }

    /** 上一轮执行结束后, 等待多少分钟再执行下一轮 */
    @JsonIgnore
    public int intervalMinutesValue() {
        return integer(F_INTERVAL);
    }

    /** 固定的定时执行时间点(HH/HHmm/HHmmss, 逗号分隔; -1 表示关闭) */
    @JsonIgnore
    public List<String> execAtTimesValue() {
        return stringList(F_EXEC_AT_TIMES);
    }

    @JsonIgnore
    public boolean captureEnabledValue() {
        return bool(F_CAPTURE);
    }

    @JsonIgnore
    public boolean runtimeLogEnabledValue() {
        return bool(F_RUNTIME_LOG);
    }

    @JsonIgnore
    public boolean hasAccount() {
        return accountUid > 0L || (accountUserId != null && !accountUserId.isEmpty());
    }

    @JsonIgnore
    public boolean matchesAccount(long uid, String userId, String corpId) {
        if (accountUid > 0L && uid > 0L && accountUid != uid) {
            return false;
        }
        if (accountUserId != null && !accountUserId.isEmpty()
                && userId != null && !userId.isEmpty() && !accountUserId.equals(userId)) {
            return false;
        }
        if (accountCorpId != null && !accountCorpId.isEmpty()
                && corpId != null && !corpId.isEmpty() && !accountCorpId.equals(corpId)) {
            return false;
        }
        return true;
    }

    /** 账号配置目录: 钉钉媒体目录/config/&lt;userId&gt; */
    public static File getUserConfigDirectory(String userId) {
        return new File(new File(DdConfig.getConfigDirectory(), USER_DIR_NAME),
                safeUserId(userId));
    }

    /** 账号配置文件: sesame/config/&lt;userId&gt;/config_v2.json */
    public static File getUserConfigFile(String userId) {
        return new File(getUserConfigDirectory(userId), DEFAULT_FILE_NAME);
    }

    /** 首次创建 global_config.json 时使用的 39 个账号级标量默认值。 */
    public static Map<String, String> defaultGlobalValues() {
        DdConfigV2 defaults = new DdConfigV2();
        Map<String, String> result = new LinkedHashMap<>();
        if (defaults.modelFieldsMap == null) {
            return result;
        }
        ModelFields fields = defaults.modelFieldsMap.get(MODEL_CODE);
        if (fields == null) {
            return result;
        }
        for (Map.Entry<String, ModelField<?>> entry : fields.entrySet()) {
            String code = entry.getKey();
            if (code == null || F_KEEP_ALIVE_ALIPAY.equals(code)
                    || F_KEEP_ALIVE_INTERVAL.equals(code)) {
                continue;
            }
            ModelField<?> field = entry.getValue();
            if (field != null) {
                runCatching(() -> result.put(code, field.getConfigValue()));
            }
        }
        result.put(F_VERIFY_DEVIATION, "800");
        return result;
    }

    /** 核贴判断偏离间隔(毫秒)也纳入全局/账号跟随，不属于 ModelField。 */
    private void applyGlobalVerifyDeviation(String uid) {
        String value = DdGlobalConfig.get(F_VERIFY_DEVIATION);
        if (value == null || value.trim().isEmpty()) {
            return;
        }
        if (!DdGlobalConfig.isInherit(uid, F_VERIFY_DEVIATION)) {
            return;
        }
        try {
            int parsed = Integer.parseInt(value.trim());
            verifyDeviationMs = parsed > 0 ? parsed : 800;
        } catch (Throwable ignored) {
        }
    }

    private static void runCatching(Runnable runnable) {
        try {
            runnable.run();
        } catch (Throwable ignored) {
        }
    }

    /**
     * v21141: 免打扰/退群名单吃全局时，加载后立刻按本账号群快照取交集再交给 UI/执行，
     * 对齐支付宝 FriendFieldFilter：全局存原值，账号只看到/只处理自己也在的群；
     * 同时也避免后续页面保存把别的账号的群号写进账号配置。
     */
    @JsonIgnore
    private void filterFollowedGroupFields(String uid) {
        if (uid == null || uid.trim().isEmpty()) {
            return;
        }
        try {
            java.util.Map<String, String> own = DdGroupCache.loadGroupsForAccount(uid.trim());
            if (own == null || own.isEmpty()) {
                return;
            }
            for (String code : new String[]{F_MUTE_GROUPS, F_QUIT_GROUPS}) {
                if (!DdGlobalConfig.isInherit(uid, code)) {
                    continue;
                }
                ModelField<?> field = get(code);
                if (field == null) {
                    continue;
                }
                Object value = field.getValue();
                if (!(value instanceof java.util.List)) {
                    continue;
                }
                java.util.List<String> raw = new java.util.ArrayList<>();
                for (Object item : (java.util.List<?>) value) {
                    if (item != null) {
                        raw.add(String.valueOf(item));
                    }
                }
                java.util.List<String> kept = DdGroupFieldFilter.filterList(code, raw, own.keySet());
                field.setConfigValue(String.join(",", kept));
            }
        } catch (Throwable ignored) {
        }
    }

    private static void ensureGlobalInitialized() {
        if (!DdGlobalConfig.hasValues()) {
            DdGlobalConfig.initialize(defaultGlobalValues());
        } else {
            migrateMissingGlobalKeys();
        }
        // 旧 global_config 没有核贴字段时补一次默认值。
        if (DdGlobalConfig.get(F_VERIFY_DEVIATION) == null) {
            DdGlobalConfig.put(F_VERIFY_DEVIATION, "800");
        }
        ensureGlobalRoleGroups();
        normalizeMuteQuitFollowOnce();
        // v21174 P5-2：基础统一归全局（一次性迁移）
        unifyBasicFollowOnce();
    }

    /**
     * v21174 P5-2 一次性迁移：基础字段统一归全局，账号不再单独设置基础项。
     * 只按 20 个基础字段白名单清理独立标记，绝不碰其它模块（提醒/互贴/核贴/群块/角色组）的标记。
     * 迁移前先备份钉钉配置；全部账号处理成功才写标记，失败下次启动重试。
     */
    private static void unifyBasicFollowOnce() {
        try {
            if (DdGlobalConfig.isBasicUnified()) {
                return;
            }
            List<String> codes = java.util.Arrays.asList(BASIC_UNIFIED_FIELDS);
            Map<String, DdConfigV2> profiles = listProfiles();
            try {
                DdConfigBackup.backupGlobal();
            } catch (Throwable ignored) {
            }
            boolean ok = true;
            for (Map.Entry<String, DdConfigV2> entry : profiles.entrySet()) {
                String uid = entry.getKey();
                if (uid == null || uid.trim().isEmpty()) {
                    continue;
                }
                try {
                    DdConfigBackup.backupAccount(uid);
                } catch (Throwable ignored) {
                }
                if (!DdGlobalConfig.setInheritFollow(uid, codes)) {
                    ok = false;
                }
            }
            if (ok) {
                DdGlobalConfig.markBasicUnified();
            }
        } catch (Throwable ignored) {
        }
    }

    /** v21174 P5-2：基础 20 个标量字段（原基础 22 项去抓包/运行日志） */
    private static final String[] BASIC_UNIFIED_FIELDS = {
            F_ENABLED,
            F_INTERVAL,
            F_EXEC_AT_TIMES,
            F_GROUP_INTERVAL,
            F_RETRY,
            F_PER_USER_LIMIT,
            F_DAILY_MSG_LIMIT,
            F_DAILY_USER_LIMIT,
            F_EMOTION_ANY_DAY,
            F_EMOTION_PER_MINUTE,
            F_EMOTION_GAP_MS,
            F_EMOTION_CONFIRM_MS,
            F_RECONCILE_GAP,
            F_MAX_SCAN,
            F_HISTORY_TIMEOUT,
            F_WATER_RANK_REFRESH,
            F_WATER_CONTINUE_OVER200,
            F_MESSAGE_KEEP_DAYS,
            F_LOG_KEEP_DAYS,
            F_AUTH_REBIND
    };

    /**
     * v21139 一次性归一：muteGroups/quitGroups 去掉强独后，首升级迁移可能把空名单账号也标成独立；
     * 这里把“名单为空”的账号改回跟随全局（有自己名单的账号保持独立、不动）。用全局根标记只跑一次。
     */
    private static void normalizeMuteQuitFollowOnce() {
        try {
            if (DdGlobalConfig.isMuteQuitFollowFixed()) {
                return;
            }
            Map<String, DdConfigV2> profiles = listProfiles();
            for (Map.Entry<String, DdConfigV2> entry : profiles.entrySet()) {
                String uid = entry.getKey();
                DdConfigV2 profile = entry.getValue();
                if (uid == null || uid.trim().isEmpty() || profile == null) {
                    continue;
                }
                for (String code : new String[]{F_MUTE_GROUPS, F_QUIT_GROUPS}) {
                    ModelField<?> field = profile.get(code);
                    Object value = field == null ? null : field.getValue();
                    boolean empty = value == null
                            || (value instanceof java.util.Collection
                            && ((java.util.Collection<?>) value).isEmpty())
                            || (value instanceof String && ((String) value).trim().isEmpty());
                    if (empty) {
                        DdGlobalConfig.setInherit(uid, code, true);
                    }
                }
            }
            DdGlobalConfig.markMuteQuitFollowFixed();
        } catch (Throwable ignored) {
        }
    }

    /**
     * 首次升级初始化全局角色组：合并所有账号旧配置里的角色组(顶层与各群旧字段)
     * 以及旧全局群块里的角色组，再补入内置四组；之后不再自动补(用户可删除)。
     */
    private static void ensureGlobalRoleGroups() {
        if (DdGlobalConfig.isRoleGroupsSeeded()) {
            return;
        }
        List<DdConfig.RoleGroup> merged = new ArrayList<>();
        try {
            for (DdConfigV2 profile : listProfiles().values()) {
                if (profile == null) {
                    continue;
                }
                mergeRoleGroups(merged, profile.roleGroups);
                mergeLegacyGroupRoles(merged, profile.groups);
            }
        } catch (Throwable ignored) {
        }
        try {
            JSONObject blocks = DdGlobalConfig.readGroupBlocks();
            JSONArray be = blocks.optJSONArray(DdGroupBlocks.BE);
            if (be != null) {
                for (int i = 0; i < be.length(); i++) {
                    JSONObject entry = be.optJSONObject(i);
                    if (entry != null) {
                        mergeRoleGroups(merged, parseRoleGroups(entry.optJSONArray("roleGroups")));
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        mergeRoleGroups(merged, defaultRoleGroups());
        DdGlobalConfig.initializeRoleGroups(roleGroupsToJson(merged));
    }

    /**
     * 升级旧 global_config：补新增全局键，但已有账号的旧值若与默认值不同则先标独立，
     * 避免新增全局默认值突然覆盖账号原值。
     */
    private static void migrateMissingGlobalKeys() {
        Map<String, String> defaults = defaultGlobalValues();
        Map<String, String> existing = DdGlobalConfig.readFresh();
        Set<String> missing = new LinkedHashSet<>();
        for (Map.Entry<String, String> entry : defaults.entrySet()) {
            String code = entry.getKey();
            if (code != null && !existing.containsKey(code)
                    && !DdGlobalConfig.isForceIndependent(code)) {
                missing.add(code);
            }
        }
        if (missing.isEmpty()) {
            return;
        }
        try {
            Map<String, DdConfigV2> profiles = listProfiles();
            for (Map.Entry<String, DdConfigV2> profileEntry : profiles.entrySet()) {
                DdConfigV2 profile = profileEntry.getValue();
                if (profile == null || profileEntry.getKey() == null) {
                    continue;
                }
                for (String code : missing) {
                    ModelField<?> field = profile.get(code);
                    String value = field == null ? null : field.getConfigValue();
                    String defaultValue = defaults.get(code);
                    if (value != null && defaultValue != null
                            && !value.equals(defaultValue)) {
                        DdGlobalConfig.setInherit(profileEntry.getKey(), code, false);
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        for (String code : missing) {
            DdGlobalConfig.put(code, defaults.get(code));
        }
    }

    /**
     * 读取指定用户的独立配置。
     *
     * <p>ST 没有默认配置文件：账号不存在时从 global_config.json 初始化；
     * global_config.json 也不存在时先用内置初值创建它。</p>
     */
    public static synchronized DdConfigV2 load(String userId) {
        String safeId = userId == null ? "" : userId.trim();
        ensureGlobalInitialized();
        DdConfigV2 parsed = safeId.isEmpty() ? null : readFile(getUserConfigFile(safeId));
        boolean created = false;
        if (parsed == null) {
            parsed = new DdConfigV2();
            created = !safeId.isEmpty();
            if (!safeId.isEmpty()) {
                try {
                    parsed.accountUid = Long.parseLong(safeId);
                } catch (Throwable ignored) {
                }
            }
        }
        INSTANCE.applyParsed(parsed);
        INSTANCE.init = true;
        if (!safeId.isEmpty()) {
            DdGlobalConfig.ensureGroupFieldInherit(safeId, created);
            DdGlobalConfig.applyTo(INSTANCE.getFields(), safeId);
            INSTANCE.applyGlobalGroupBlocks(safeId);
            INSTANCE.applyGlobalRoleGroups(safeId);
            INSTANCE.applyGlobalVerifyDeviation(safeId);
            INSTANCE.filterFollowedGroupFields(safeId);
            if (created) {
                INSTANCE.save(safeId);
            }
        } else {
            DdGlobalConfig.applyTo(INSTANCE.getFields(), "");
            INSTANCE.applyGlobalGroupBlocks("");
            INSTANCE.applyGlobalRoleGroups("");
            INSTANCE.applyGlobalVerifyDeviation("");
        }
        return INSTANCE;
    }

    /**
     * 读取指定账号的生效配置副本，不修改静态 INSTANCE，也不创建/保存账号文件。
     * 供设置页确认当前登录号的执行目标时使用，避免覆盖正在查看的其它账号配置。
     */
    public static synchronized DdConfigV2 loadSnapshot(String userId) {
        String safeId = userId == null ? "" : userId.trim();
        ensureGlobalInitialized();
        DdConfigV2 snapshot = safeId.isEmpty() ? null : readFile(getUserConfigFile(safeId));
        if (snapshot == null) {
            snapshot = new DdConfigV2();
        }
        if (!safeId.isEmpty()) {
            DdGlobalConfig.ensureGroupFieldInherit(safeId,
                    !getUserConfigFile(safeId).isFile());
            DdGlobalConfig.applyTo(snapshot.getFields(), safeId);
            snapshot.applyGlobalGroupBlocks(safeId);
            snapshot.applyGlobalRoleGroups(safeId);
            snapshot.applyGlobalVerifyDeviation(safeId);
            snapshot.filterFollowedGroupFields(safeId);
        } else {
            DdGlobalConfig.applyTo(snapshot.getFields(), "");
            snapshot.applyGlobalGroupBlocks("");
            snapshot.applyGlobalRoleGroups("");
            snapshot.applyGlobalVerifyDeviation("");
        }
        snapshot.init = true;
        return snapshot;
    }

    /**
     * 钉钉进程读取与当前账号匹配的配置; 返回单例, 后续通过 {@link #toRuntimeConfig()} 使用。
     */
    public static synchronized DdConfigV2 loadActive(long uid, String userId, String corpId) {
        ensureGlobalInitialized();
        DdConfigV2 newest = null;
        File newestFile = null;
        String newestId = null;
        DdConfigV2 matched = null;
        File matchedFile = null;
        String matchedId = null;
        File configRoot = new File(DdConfig.getConfigDirectory(), USER_DIR_NAME);
        File[] userDirs = configRoot.listFiles();
        if (userDirs != null) {
            for (File userDir : userDirs) {
                if (userDir == null || !userDir.isDirectory()) {
                    continue;
                }
                File file = new File(userDir, DEFAULT_FILE_NAME);
                if (!file.isFile()) {
                    continue;
                }
                DdConfigV2 candidate = readFile(file);
                if (candidate == null) {
                    continue;
                }
                if (newestFile == null || file.lastModified() > newestFile.lastModified()) {
                    newest = candidate;
                    newestFile = file;
                    newestId = userDir.getName();
                }
                if (candidate.hasAccount() && candidate.matchesAccount(uid, userId, corpId)
                        && newerConfig(candidate, file, matched, matchedFile)) {
                    matched = candidate;
                    matchedFile = file;
                    matchedId = userDir.getName();
                }
            }
        }
        if (matched != null) {
            INSTANCE.applyParsed(matched);
            DdGlobalConfig.ensureGroupFieldInherit(matchedId, false);
            DdGlobalConfig.applyTo(INSTANCE.getFields(), matchedId);
            INSTANCE.applyGlobalGroupBlocks(matchedId);
            INSTANCE.applyGlobalRoleGroups(matchedId);
            INSTANCE.applyGlobalVerifyDeviation(matchedId);
            INSTANCE.filterFollowedGroupFields(matchedId);
            DdRuntime.log("配置", "加载 " + matchedFile.getAbsolutePath()
                    + " revision=" + matched.revision
                    + " 提醒时间范围=" + matched.string(F_REMIND_UNSENT_RANGE));
        } else if (newest != null) {
            INSTANCE.applyParsed(newest);
            DdGlobalConfig.ensureGroupFieldInherit(newestId, false);
            DdGlobalConfig.applyTo(INSTANCE.getFields(), newestId);
            INSTANCE.applyGlobalGroupBlocks(newestId);
            INSTANCE.applyGlobalRoleGroups(newestId);
            INSTANCE.applyGlobalVerifyDeviation(newestId);
            INSTANCE.filterFollowedGroupFields(newestId);
        } else {
            INSTANCE.resetToDefaults();
            String fallbackId = userId != null && !userId.trim().isEmpty()
                    ? userId.trim() : (uid > 0L ? String.valueOf(uid) : "");
            if (!fallbackId.isEmpty()) {
                DdGlobalConfig.ensureGroupFieldInherit(fallbackId, false);
            }
            DdGlobalConfig.applyTo(INSTANCE.getFields(), fallbackId);
            INSTANCE.applyGlobalGroupBlocks(fallbackId);
            INSTANCE.applyGlobalRoleGroups(fallbackId);
            INSTANCE.applyGlobalVerifyDeviation(fallbackId);
            INSTANCE.filterFollowedGroupFields(fallbackId);
        }
        INSTANCE.init = true;
        return INSTANCE;
    }

    /**
     * 列出已存在的钉钉账号配置: userId(目录名) -&gt; 配置。
     *
     * <p>扫描 sesame/config/&lt;userId&gt;/config_v2.json, 供设置页展示钉钉账号列表。</p>
     */
    public static synchronized Map<String, DdConfigV2> listProfiles() {
        Map<String, File> newest = new LinkedHashMap<>();
        File configRoot = new File(DdConfig.getConfigDirectory(), USER_DIR_NAME);
        File[] userDirs = configRoot.listFiles();
        if (userDirs != null) {
            for (File userDir : userDirs) {
                if (userDir == null || !userDir.isDirectory()) {
                    continue;
                }
                File file = new File(userDir, DEFAULT_FILE_NAME);
                if (!file.isFile()) {
                    continue;
                }
                String id = userDir.getName();
                if (id.isEmpty()) {
                    continue;
                }
                File old = newest.get(id);
                if (old == null || file.lastModified() > old.lastModified()) {
                    newest.put(id, file);
                }
            }
        }
        Map<String, DdConfigV2> result = new LinkedHashMap<>();
        for (Map.Entry<String, File> entry : newest.entrySet()) {
            DdConfigV2 config = readFile(entry.getValue());
            if (config != null) {
                result.put(entry.getKey(), config);
            }
        }
        return result;
    }

    public boolean save(String userId) {
        if (userId == null || userId.trim().isEmpty()) {
            // ST 没有默认账号/默认配置文件；账号保存必须指定钉钉账号。
            return false;
        }
        this.revision = System.currentTimeMillis();
        String json = JsonUtil.toFormatJsonString(this);
        File file = getUserConfigFile(userId.trim());
        File parent = file.getParentFile();
        if (parent != null) {
            parent.mkdirs();
        }
        return FileUtil.write2File(json, file);
    }

    /**
     * 安全导入配置: 先读入内存并解析校验, 通过后再写入目标账号配置文件。
     */
    public static synchronized boolean importConfig(String userId, java.io.InputStream inputStream) {
        try {
            if (userId == null || userId.trim().isEmpty()) {
                return false;
            }
            byte[] bytes = FileUtil.readAllBytes(inputStream);
            if (bytes == null || bytes.length == 0) {
                return false;
            }
            String json = new String(bytes, java.nio.charset.StandardCharsets.UTF_8);
            try {
                JsonUtil.copyMapper().readValue(json, DdConfigV2.class);
            } catch (Throwable parseError) {
                return false;
            }
            File file = getUserConfigFile(userId.trim());
            File parent = file.getParentFile();
            if (parent != null) {
                parent.mkdirs();
            }
            return FileUtil.write2File(json, file);
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * 生成执行器使用的运行时快照; 群与水量列表在保存前由设置页同步回本对象。
     */
    @JsonIgnore
    public DdConfig toRuntimeConfig() {
        DdConfig config = new DdConfig();
        config.enabled = bool(F_ENABLED);
        config.alipayAuthRebindEnabled = bool(F_AUTH_REBIND);
        config.wateringEnabled = bool(F_WATERING_ENABLED);
        config.emotionEnabled = bool(F_EMOTION_ENABLED);
        config.blindEnabled = bool(F_BLIND_ENABLED);
        config.remindEnabled = bool(F_REMIND_ENABLED);
        config.dailyMessageEnabled = bool(F_DAILY_MESSAGE_ENABLED);
        config.specialMaxDepth = integer(F_SPECIAL_MAX_DEPTH);
        config.specialMaxJoin = integer(F_SPECIAL_MAX_JOIN);
        config.perUserDailyLimit = integer(F_PER_USER_LIMIT);
        config.dailyEmotionMessageLimit = integer(F_DAILY_MSG_LIMIT);
        config.dailyEmotionUserLimit = integer(F_DAILY_USER_LIMIT);
        config.maxMessagesScan = integer(F_MAX_SCAN);
        config.messageHistoryTimeoutMs = integer(F_HISTORY_TIMEOUT);
        config.emotionPerMinuteLimit = integer(F_EMOTION_PER_MINUTE);
        config.emotionSendGapMs = integer(F_EMOTION_GAP_MS);
        config.emotionConfirmTimeoutMs = integer(F_EMOTION_CONFIRM_MS);
        config.reconcileRequestGapMs = integer(F_RECONCILE_GAP);
        config.waterRankRefreshMinutes = integer(F_WATER_RANK_REFRESH);
        config.emotionAnyDay = bool(F_EMOTION_ANY_DAY);
        config.waterContinueOver200 = bool(F_WATER_CONTINUE_OVER200);
        config.noMessageRemindMode = valueOf(REMIND_VALUES, integer(F_REMIND_MODE), "each");
        config.remindIntervalMinutes = integer(F_REMIND_INTERVAL);
        config.remindUnsentEnabled = bool(F_REMIND_UNSENT_ENABLED);
        config.remindUnsentRange = string(F_REMIND_UNSENT_RANGE);
        config.noMessageTemplate = string(F_NO_MESSAGE_TEMPLATE);
        config.emotionShortfallTemplate = string(F_EMOTION_SHORTFALL_TEMPLATE);
        config.noMessageMaxPerUserPerDay = integer(F_NO_MESSAGE_MAX);
        config.groupIntervalSeconds = integer(F_GROUP_INTERVAL);
        config.retry = integer(F_RETRY);
        config.messageKeepDays = integer(F_MESSAGE_KEEP_DAYS);
        config.logKeepDays = integer(F_LOG_KEEP_DAYS);
        config.messageSendIntervalSeconds = integer(F_MESSAGE_INTERVAL);
        config.remindLikeEnabled = bool(F_REMIND_LIKE_ENABLED);
        config.remindLikeRange = string(F_REMIND_LIKE_RANGE);
        config.remindLikeTemplate = string(F_REMIND_LIKE_TEMPLATE);
        config.remindWaterEnabled = bool(F_REMIND_WATER_ENABLED);
        config.remindWaterRange = string(F_REMIND_WATER_RANGE);
        config.remindWaterTemplate = string(F_REMIND_WATER_TEMPLATE);
        config.remindBeEnabled = bool(F_REMIND_BE_ENABLED);
        config.remindBeRange = string(F_REMIND_BE_RANGE);
        config.remindBeTemplate = string(F_REMIND_BE_TEMPLATE);
        config.accountUid = accountUid;
        config.accountUserId = accountUserId == null ? "" : accountUserId;
        config.accountCorpId = accountCorpId == null ? "" : accountCorpId;
        config.groups.clear();
        if (groups != null) {
            config.groups.addAll(groups);
        }
        // 全局角色组: 加载时已把旧配置各群角色组合并到顶层(或按跟随取全局), 这里直接带出
        config.roleGroups.clear();
        mergeRoleGroups(config.roleGroups, roleGroups);
        config.cooperateWaterList.clear();
        if (cooperateWaterList != null) {
            config.cooperateWaterList.putAll(cooperateWaterList);
        }
        config.cooperateWaterTotalLimitList.clear();
        if (cooperateWaterTotalLimitList != null) {
            config.cooperateWaterTotalLimitList.putAll(cooperateWaterTotalLimitList);
        }
        config.specialWaterList.clear();
        if (specialWaterList != null) {
            config.specialWaterList.putAll(specialWaterList);
        }
        config.remindWaterGroups.clear();
        if (remindWaterGroups != null) {
            config.remindWaterGroups.addAll(remindWaterGroups);
        }
        return config;
    }

    /** 多目录配置选择: 先比保存版本号, 再比文件修改时间。 */
    private static boolean newerConfig(DdConfigV2 candidate, File candidateFile,
                                       DdConfigV2 current, File currentFile) {
        if (current == null || currentFile == null) {
            return true;
        }
        if (candidate.revision != current.revision) {
            return candidate.revision > current.revision;
        }
        return candidateFile.lastModified() > currentFile.lastModified();
    }

    private void applyParsed(DdConfigV2 parsed) {
        ModelFields defaults = createDefaultFields();
        ModelFields loaded = parsed.modelFieldsMap == null ? null : parsed.modelFieldsMap.get(MODEL_CODE);
        if (loaded != null) {
            for (Map.Entry<String, ModelField<?>> entry : loaded.entrySet()) {
                ModelField<?> target = defaults.get(entry.getKey());
                ModelField<?> source = entry.getValue();
                if (target != null && source != null) {
                    target.setObjectValue(source.getValue());
                }
            }
        }
        modelFieldsMap.clear();
        modelFieldsMap.put(MODEL_CODE, defaults);
        groups = parsed.groups == null ? new ArrayList<>() : parsed.groups;
        roleGroups = parsed.roleGroups == null ? new ArrayList<>() : parsed.roleGroups;
        roleGroupsSeeded = parsed.roleGroupsSeeded;
        if (roleGroups.isEmpty()) {
            // 旧配置升级: 各群旧角色组按名字合并到顶层, 保证不丢
            mergeLegacyGroupRoles(roleGroups, groups);
        }
        cooperateWaterList = parsed.cooperateWaterList == null
                ? new LinkedHashMap<>() : parsed.cooperateWaterList;
        cooperateWaterTotalLimitList = parsed.cooperateWaterTotalLimitList == null
                ? new LinkedHashMap<>() : parsed.cooperateWaterTotalLimitList;
        specialWaterList = parsed.specialWaterList == null
                ? new LinkedHashMap<>() : parsed.specialWaterList;
        remindWaterGroups = parsed.remindWaterGroups == null
                ? new LinkedHashSet<>() : parsed.remindWaterGroups;
        accountUid = parsed.accountUid;
        revision = parsed.revision;
        verifyDeviationMs = parsed.verifyDeviationMs > 0 ? parsed.verifyDeviationMs : 800;
        accountUserId = parsed.accountUserId == null ? "" : parsed.accountUserId;
        accountCorpId = parsed.accountCorpId == null ? "" : parsed.accountCorpId;
    }

    private void resetToDefaults() {
        modelFieldsMap.clear();
        modelFieldsMap.put(MODEL_CODE, createDefaultFields());
        groups = new ArrayList<>();
        roleGroups = new ArrayList<>();
        roleGroupsSeeded = false;
        cooperateWaterList = new LinkedHashMap<>();
        cooperateWaterTotalLimitList = new LinkedHashMap<>();
        specialWaterList = new LinkedHashMap<>();
        remindWaterGroups = new LinkedHashSet<>();
        accountUid = 0L;
        accountUserId = "";
        accountCorpId = "";
        verifyDeviationMs = 800;
    }


    private boolean bool(String code) {
        ModelField<?> field = get(code);
        return field != null && Boolean.TRUE.equals(field.getValue());
    }

    private int integer(String code) {
        ModelField<?> field = get(code);
        return field != null && field.getValue() instanceof Number
                ? ((Number) field.getValue()).intValue() : 0;
    }

    private String string(String code) {
        ModelField<?> field = get(code);
        Object value = field == null ? null : field.getValue();
        return value == null ? "" : String.valueOf(value);
    }

    private List<String> stringList(String code) {
        List<String> result = new ArrayList<>();
        ModelField<?> field = get(code);
        Object value = field == null ? null : field.getValue();
        if (value instanceof List) {
            for (Object item : (List<?>) value) {
                if (item != null) {
                    result.add(String.valueOf(item));
                }
            }
        }
        return result;
    }

    private static DdConfigV2 readFile(File file) {
        if (file == null || !file.exists()) {
            return null;
        }
        try {
            String json = FileUtil.readFromFile(file);
            if (json == null || json.trim().isEmpty()) {
                return null;
            }
            return JsonUtil.copyMapper().readValue(json, DdConfigV2.class);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static String safeUserId(String userId) {
        if (userId == null || userId.isEmpty()) {
            return "default";
        }
        return userId.replaceAll("[^0-9A-Za-z_-]", "_");
    }

    private static ModelFields createDefaultFields() {
        ModelFields f = new ModelFields();
        f.addField(new BooleanModelField(F_ENABLED, "启用钉钉", false));
        f.addField(new IntegerModelField(F_INTERVAL, "执行间隔(分钟)", 50, 1, 1440));
        f.addField(new ListModelField.ListJoinCommaToStringModelField(F_EXEC_AT_TIMES,
                "定时执行(关闭:-1)", new ArrayList<>(java.util.Collections.singletonList("-1"))));
        f.addField(new BooleanModelField(F_CAPTURE, "抓包 | 记录手动操作调用", false));
        f.addField(new BooleanModelField(F_RUNTIME_LOG, "运行 | 记录执行过程日志", true));
        f.addField(new BooleanModelField(F_AUTH_REBIND, "授权凭证过期续绑", true));

        f.addField(new BooleanModelField(F_WATERING_ENABLED, "浇水 | 开启（公益林）", false));
        f.addField(new BooleanModelField(F_EMOTION_ENABLED, "互贴 | 开启", true));
        f.addField(new BooleanModelField(F_BLIND_ENABLED, "盲贴 | 开启", true));
        f.addField(new BooleanModelField(F_REMIND_ENABLED, "提醒 | 开启", true));
        f.addField(new BooleanModelField(F_DAILY_MESSAGE_ENABLED, "每日群消息 | 开启", true));
        f.addField(new IntegerModelField(F_SPECIAL_MAX_DEPTH, "专列 | 读取置顶链接上限", 5, 1, 20));
        f.addField(new IntegerModelField(F_SPECIAL_MAX_JOIN, "专列 | 单次执行加群上限", 10, 1, 100));

        f.addField(new IntegerModelField(F_PER_USER_LIMIT, "每日给单人可贴能量上限g(0不限)", 200, 0, 1000));
        f.addField(new IntegerModelField(F_DAILY_MSG_LIMIT, "每日可贴消息数(0不限)", 100, 0, 100000));
        f.addField(new IntegerModelField(F_DAILY_USER_LIMIT, "每日可贴人数(0不限)", 50, 0, 10000));
        f.addField(new IntegerModelField(F_MAX_SCAN, "每次扫描消息条数", 300, 1, 10000));
        f.addField(new IntegerModelField(F_HISTORY_TIMEOUT, "扫描 | 历史单页超时(毫秒)", 3000, 500, 30000));
        f.addField(new BooleanModelField(F_EMOTION_ANY_DAY, "贴消息不限当天", false));
        f.addField(new IntegerModelField(F_EMOTION_PER_MINUTE, "贴贴 | 每分钟上限(0不限)", 20, 0, 600));
        f.addField(new IntegerModelField(F_EMOTION_GAP_MS, "贴贴 | 发送最小间隔(毫秒)", 100, 0, 10000));
        f.addField(new IntegerModelField(F_EMOTION_CONFIRM_MS, "贴贴 | 发送确认超时(毫秒,0不确认)", 1200, 0, 8000));
        f.addField(new IntegerModelField(F_RECONCILE_GAP, "贴贴 | 查漏请求间隔(毫秒)", 150, 0, 2000));
        f.addField(new IntegerModelField(F_WATER_RANK_REFRESH, "浇水 | 日榜刷新间隔(分钟,0每次)", 30, 0, 1440));
        f.addField(new BooleanModelField(F_MUTE_TOOL_ENABLED, "群消息免打扰", false));
        f.addField(new ListModelField.ListJoinCommaToStringModelField(
                F_MUTE_GROUPS, "群消息免打扰 | 选择群", new ArrayList<>()));
        f.addField(new BooleanModelField(F_QUIT_TOOL_ENABLED, "批量退群", false));
        f.addField(new ListModelField.ListJoinCommaToStringModelField(
                F_QUIT_GROUPS, "批量退群 | 选择群", new ArrayList<>()));
        f.addField(new BooleanModelField(F_WATER_CONTINUE_OVER200, "超200人继续浇水", false));

        f.addField(new ChoiceModelField(F_REMIND_MODE, "群成员提醒方式", 1, REMIND_LABELS));
        f.addField(new BooleanModelField(F_REMIND_UNSENT_ENABLED, "提醒未发被贴消息", false));
        f.addField(new StringModelField(F_REMIND_UNSENT_RANGE,
                "提醒未发被贴消息时间范围(如13:00-23:00)", "13:00-23:00"));
        f.addField(new StringModelField(F_NO_MESSAGE_TEMPLATE, "提醒未发被贴文案(可用 {name})（无消息）", "@{name} 在吗?该发消息了"));
        f.addField(new StringModelField(F_EMOTION_SHORTFALL_TEMPLATE,
                "设贴不足且无可贴消息文案",
                "@{name} 今天已无可贴消息，我已给你贴{given}/{target}g，记得发新消息哦"));
        f.addField(new IntegerModelField(F_NO_MESSAGE_MAX, "不同提醒最多提醒次数", 1, 0, 100));
        f.addField(new IntegerModelField(F_REMIND_INTERVAL, "提醒方式提醒间隔(分钟)", 30, 0, 1440));

        f.addField(new IntegerModelField(F_GROUP_INTERVAL, "群间隔(秒)", 3, 0, 3600));
        f.addField(new IntegerModelField(F_RETRY, "LWP 重试次数", 1, 0, 5));
        f.addField(new IntegerModelField(F_MESSAGE_KEEP_DAYS, "消息保存天数", 5));
        f.addField(new IntegerModelField(F_LOG_KEEP_DAYS, "日志记录保存天数", 2));
        // 以下两项统一读写 sesame/config/config_common.json（不区分登录账号）
        f.addField(new DdCommonBooleanField(F_KEEP_ALIVE_ALIPAY, "保活Alipay", true,
                DdCommonBooleanField.KIND_KEEP_ALIVE_ALIPAY));
        f.addField(new DdCommonIntervalField(F_KEEP_ALIVE_INTERVAL, "保活检测间隔(分钟)",
                DdCommonIntervalField.KIND_KEEP_ALIVE));

        f.addField(new IntegerModelField(F_MESSAGE_INTERVAL, "消息发送间隔(秒)", 5, 0, 3600));

        f.addField(new BooleanModelField(F_REMIND_LIKE_ENABLED, "消息未被贴提醒", false));
        f.addField(new StringModelField(F_REMIND_LIKE_RANGE,
                "提醒发送未被贴时间范围(如13:00-23:00)", "13:00-23:00"));
        f.addField(new StringModelField(F_REMIND_LIKE_TEMPLATE, "消息未被贴提醒文案",
                "@{name} 记得互贴哦"));
        f.addField(new BooleanModelField(F_REMIND_BE_ENABLED, "应贴不足提醒", false));
        f.addField(new StringModelField(F_REMIND_BE_RANGE,
                "应贴不足提醒时间范围(如13:00-23:00)", "13:00-23:00"));
        f.addField(new StringModelField(F_REMIND_BE_TEMPLATE, "应贴不足提醒文案",
                "@{name} 记得给TA贴贴哦"));
        f.addField(new BooleanModelField(F_REMIND_WATER_ENABLED, "浇水 | 未浇够提醒", false));
        f.addField(new StringModelField(F_REMIND_WATER_RANGE,
                "浇水 | 未浇够提醒时间范围(如13:00-23:00)", "13:00-23:00"));
        f.addField(new StringModelField(F_REMIND_WATER_TEMPLATE, "浇水 | 未浇够提醒文案",
                "@{name} 今天还没浇够水哦"));
        return f;
    }


    private static String valueOf(String[] values, int index, String defValue) {
        if (index < 0 || index >= values.length) {
            return defValue;
        }
        return values[index];
    }
}
