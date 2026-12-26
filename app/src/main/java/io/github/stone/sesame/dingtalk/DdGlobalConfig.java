package io.github.stone.sesame.dingtalk;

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
import io.github.stone.sesame.util.FileUtil;
import io.github.stone.sesame.util.Log;

/**
 * 钉钉 DD 全局配置（ST 新增）。
 *
 * <p>文件：{@code <DD base>/config/global_config.json}；
 * 每个钉钉账号的{@code config_inherit.json}记录跟随/独立字段。
 * 保存账号级标量字段、群配置块和公共设置；群组字段级跟随标记存于 config_inherit.json。</p>
 */
public final class DdGlobalConfig {

    public static final String FILE_NAME = "global_config.json";
    public static final String INHERIT_FILE_NAME = "config_inherit.json";
    private static final String TAG = "DdGlobalConfig";
    private static final int VERSION = 2;

    /**
     * 强独字段：只保存在账号配置，不进入全局值，也不参与跟随/独立切换。
     *
     * <p>钉钉侧目前没有强独项。原本的 muteGroups / quitGroups 已放开：
     * 可以写进全局配置，账号可跟随/独立；吃全局时按“全局名单 ∩ 本账号群快照”生效
     * （见 DdGroupFieldFilter），单账号页只显示本账号有的群。</p>
     */
    private static final Set<String> FORCE_INDEPENDENT = new LinkedHashSet<>();

    private DdGlobalConfig() {
    }

    /** DD 配置根目录下的 config/global_config.json。 */
    public static File getFile() {
        return new File(new File(DdConfig.getConfigDirectory(), "config"), FILE_NAME);
    }

    public static File getInheritFile(String uid) {
        return new File(DdConfigV2.getUserConfigDirectory(uid), INHERIT_FILE_NAME);
    }

    public static synchronized List<String> readGroupViewAccounts() {
        JSONObject root = readRoot();
        if (!root.has("groupView")) {
            return null;
        }
        List<String> result = new ArrayList<>();
        JSONArray arr = root.optJSONObject("groupView").optJSONArray("accounts");
        if (arr != null) {
            for (int i = 0; i < arr.length(); i++) {
                String id = arr.optString(i, "").trim();
                if (!id.isEmpty()) {
                    result.add(id);
                }
            }
        }
        return result;
    }

    public static synchronized String readGroupViewMode() {
        JSONObject root = readRoot();
        JSONObject view = root.optJSONObject("groupView");
        return view == null ? "union" : view.optString("mode", "union");
    }

    public static synchronized boolean writeGroupView(List<String> accounts, String mode) {
        try {
            JSONObject root = readRoot();
            JSONObject view = new JSONObject();
            JSONArray arr = new JSONArray();
            if (accounts != null) {
                for (String id : accounts) {
                    if (id != null && !id.trim().isEmpty()) {
                        arr.put(id.trim());
                    }
                }
            }
            view.put("accounts", arr);
            view.put("mode", "intersection".equals(mode) ? "intersection" : "union");
            root.put("groupView", view);
            return writeRoot(root);
        } catch (Throwable t) {
            Log.printStackTrace(TAG + "#保存 groupView 失败", t);
            return false;
        }
    }

    public static boolean hasValues() {
        return !readFresh().isEmpty();
    }

    public static synchronized boolean initialize(Map<String, String> defaults) {
        if (hasValues()) {
            return false;
        }
        Map<String, String> values = new LinkedHashMap<>();
        if (defaults != null) {
            values.putAll(defaults);
        }
        return writeValues(values);
    }

    public static synchronized Map<String, String> readFresh() {
        Map<String, String> values = new LinkedHashMap<>();
        File file = getFile();
        if (!file.isFile()) {
            return values;
        }
        try {
            String text = FileUtil.readFromFile(file);
            if (text == null || text.trim().isEmpty()) {
                return values;
            }
            JSONObject root = new JSONObject(text);
            JSONObject map = root.optJSONObject("values");
            if (map == null) {
                return values;
            }
            for (java.util.Iterator<String> it = map.keys(); it.hasNext(); ) {
                String key = it.next();
                if (key != null && !key.isEmpty() && !isForceIndependent(key)) {
                    values.put(key, map.optString(key, ""));
                }
            }
        } catch (Throwable t) {
            Log.i(TAG, "读取 global_config.json 失败: " + t.getMessage());
        }
        return values;
    }

    public static String get(String fieldCode) {
        if (isForceIndependent(fieldCode)) {
            return null;
        }
        return readFresh().get(fieldCode);
    }

    public static boolean isForceIndependent(String fieldCode) {
        return fieldCode != null && FORCE_INDEPENDENT.contains(fieldCode);
    }

    /** 保存一个全局字段并重写整份全局文件。 */
    public static synchronized boolean put(String fieldCode, String value) {
        if (fieldCode == null || fieldCode.isEmpty()) {
            return false;
        }
        if (isForceIndependent(fieldCode)) {
            return false;
        }
        Map<String, String> values = readFresh();
        if (value == null) {
            values.remove(fieldCode);
        } else {
            values.put(fieldCode, value);
        }
        return writeValues(values);
    }

    public static synchronized boolean remove(String fieldCode) {
        Map<String, String> values = readFresh();
        if (values.remove(fieldCode) == null) {
            return true;
        }
        return writeValues(values);
    }

    private static boolean writeValues(Map<String, String> values) {
        try {
            JSONObject root = readRoot();
            root.put("version", VERSION);
            JSONObject map = new JSONObject();
            for (Map.Entry<String, String> entry : values.entrySet()) {
                if (isForceIndependent(entry.getKey())) {
                    continue;
                }
                map.put(entry.getKey(), entry.getValue() == null ? "" : entry.getValue());
            }
            root.put("values", map);
            return writeRoot(root);
        } catch (Throwable t) {
            Log.printStackTrace(TAG + "#保存 global_config.json 失败", t);
            return false;
        }
    }

    /** 读取 global_config.json 根对象；不存在/损坏时返回空对象。 */
    private static JSONObject readRoot() {
        File file = getFile();
        if (!file.isFile()) {
            return new JSONObject();
        }
        try {
            String text = FileUtil.readFromFile(file);
            if (text == null || text.trim().isEmpty()) {
                return new JSONObject();
            }
            return new JSONObject(text);
        } catch (Throwable t) {
            Log.i(TAG, "读取 global_config.json 根对象失败: " + t.getMessage());
            return new JSONObject();
        }
    }

    private static boolean writeRoot(JSONObject root) {
        try {
            return FileUtil.write2File(root.toString(2), getFile());
        } catch (Throwable t) {
            Log.printStackTrace(TAG + "#保存 global_config.json 失败", t);
            return false;
        }
    }

    /** DD 群配置块：盲贴/群消息/互贴/应贴/浇水，同存 global_config.json。 */
    public static synchronized JSONObject readGroupBlocks() {
        JSONObject root = readRoot();
        JSONObject blocks = root.optJSONObject("groupBlocks");
        return blocks == null ? new JSONObject() : blocks;
    }

    public static synchronized boolean writeGroupBlocks(JSONObject blocks) {
        try {
            JSONObject root = readRoot();
            root.put("version", VERSION);
            root.put("groupBlocks", blocks == null ? new JSONObject() : blocks);
            return writeRoot(root);
        } catch (Throwable t) {
            Log.printStackTrace(TAG + "#保存 groupBlocks 失败", t);
            return false;
        }
    }

    /** 应贴角色组：全局共用一份列表，存于 global_config.json 顶层 roleGroups。 */
    private static final String ROLE_GROUPS_KEY = "roleGroups";
    private static final String ROLE_GROUPS_SEEDED_KEY = "roleGroupsSeeded";

    /** v21139 一次性标记：muteGroups/quitGroups 由强独放开后，空名单账号已归一为跟随全局。 */
    private static final String MUTE_QUIT_FOLLOW_FIXED_KEY = "muteQuitFollowFixed";

    public static synchronized boolean isMuteQuitFollowFixed() {
        return readRoot().optBoolean(MUTE_QUIT_FOLLOW_FIXED_KEY, false);
    }

    public static synchronized void markMuteQuitFollowFixed() {
        try {
            JSONObject root = readRoot();
            root.put("version", VERSION);
            root.put(MUTE_QUIT_FOLLOW_FIXED_KEY, true);
            writeRoot(root);
        } catch (Throwable t) {
            Log.printStackTrace(TAG + "#保存 muteQuitFollowFixed 失败", t);
        }
    }

    private static final String BASIC_UNIFIED_KEY = "basicUnified";

    /** v21174 P5-2 一次性迁移标记：基础字段已统一归全局（账号不再单独设置基础项）。 */
    public static synchronized boolean isBasicUnified() {
        return readRoot().optBoolean(BASIC_UNIFIED_KEY, false);
    }

    public static synchronized void markBasicUnified() {
        try {
            JSONObject root = readRoot();
            root.put("version", VERSION);
            root.put(BASIC_UNIFIED_KEY, true);
            writeRoot(root);
        } catch (Throwable t) {
            Log.printStackTrace(TAG + "#保存 basicUnified 失败", t);
        }
    }

    /**
     * 把指定字段恢复为跟随全局：只从 fields 独立列表移除给定 code，
     * 其它模块字段、群块跟随与角色组标记一律保持原样。
     */
    public static synchronized boolean setInheritFollow(String uid, java.util.Collection<String> codes) {
        if (uid == null || uid.trim().isEmpty() || codes == null || codes.isEmpty()) {
            return true;
        }
        try {
            InheritState state = readInherit(uid);
            boolean changed = state.fields.removeAll(new LinkedHashSet<>(codes));
            if (!changed) {
                return true;
            }
            return writeInherit(uid, state);
        } catch (Throwable t) {
            Log.printStackTrace(TAG + "#清理基础独立标记失败", t);
            return false;
        }
    }

    public static synchronized boolean isRoleGroupsSeeded() {
        return readRoot().optBoolean(ROLE_GROUPS_SEEDED_KEY, false);
    }

    public static synchronized JSONArray readRoleGroupsJson() {
        JSONArray arr = readRoot().optJSONArray(ROLE_GROUPS_KEY);
        return arr == null ? new JSONArray() : arr;
    }

    public static synchronized boolean writeRoleGroups(JSONArray roleGroups) {
        try {
            JSONObject root = readRoot();
            root.put("version", VERSION);
            root.put(ROLE_GROUPS_KEY, roleGroups == null ? new JSONArray() : roleGroups);
            return writeRoot(root);
        } catch (Throwable t) {
            Log.printStackTrace(TAG + "#保存全局角色组失败", t);
            return false;
        }
    }

    /** 首次升级初始化全局角色组：写入合并后的列表并标记已补过内置默认组。 */
    public static synchronized boolean initializeRoleGroups(JSONArray roleGroups) {
        try {
            JSONObject root = readRoot();
            root.put("version", VERSION);
            root.put(ROLE_GROUPS_KEY, roleGroups == null ? new JSONArray() : roleGroups);
            root.put(ROLE_GROUPS_SEEDED_KEY, true);
            return writeRoot(root);
        } catch (Throwable t) {
            Log.printStackTrace(TAG + "#初始化全局角色组失败", t);
            return false;
        }
    }

    /** DD 公共设置（自动切号/账号顺序/账号关联/保活等）在全局文件中的 public 段。 */
    public static synchronized JSONObject readPublicJson() {
        JSONObject root = readRoot();
        JSONObject publicJson = root.optJSONObject("public");
        return publicJson == null ? new JSONObject() : publicJson;
    }

    public static synchronized boolean writePublicJson(JSONObject publicJson) {
        try {
            JSONObject root = readRoot();
            root.put("version", VERSION);
            root.put("public", publicJson == null ? new JSONObject() : publicJson);
            return writeRoot(root);
        } catch (Throwable t) {
            Log.printStackTrace(TAG + "#保存 public 段失败", t);
            return false;
        }
    }

    /** 账号字段的跟随状态；独立字段保存在 fields 中。 */
    public static synchronized InheritState readInherit(String uid) {
        InheritState state = new InheritState();
        if (uid == null || uid.trim().isEmpty()) {
            return state;
        }
        File file = getInheritFile(uid.trim());
        if (!file.isFile()) {
            return state;
        }
        try {
            String text = FileUtil.readFromFile(file);
            if (text == null || text.trim().isEmpty()) {
                return state;
            }
            JSONObject root = new JSONObject(text);
            state.useGlobal = root.optBoolean("useGlobal", true);
            JSONArray arr = root.optJSONArray("fields");
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    String field = arr.optString(i, "");
                    if (!field.isEmpty()) {
                        state.fields.add(field);
                    }
                }
            }
            JSONArray blocks = root.optJSONArray("groupFollow");
            if (blocks != null) {
                for (int i = 0; i < blocks.length(); i++) {
                    String block = blocks.optString(i, "");
                    if (!block.isEmpty()) {
                        state.groupFollow.add(block);
                    }
                }
            }
            state.groupFieldsMigrated = root.optBoolean("groupFieldsMigrated", false);
        } catch (Throwable t) {
            Log.i(TAG, "读取 config_inherit.json 失败: " + t.getMessage());
        }
        return state;
    }

    private static boolean writeInherit(String uid, InheritState state) {
        try {
            JSONObject root = new JSONObject();
            root.put("version", VERSION);
            root.put("useGlobal", state.useGlobal);
            JSONArray arr = new JSONArray();
            for (String field : state.fields) {
                arr.put(field);
            }
            root.put("fields", arr);
            JSONArray groupArr = new JSONArray();
            for (String block : state.groupFollow) {
                groupArr.put(block);
            }
            root.put("groupFollow", groupArr);
            root.put("groupFieldsMigrated", state.groupFieldsMigrated);
            return FileUtil.write2File(root.toString(2), getInheritFile(uid));
        } catch (Throwable t) {
            Log.printStackTrace(TAG + "#保存 config_inherit.json 失败", t);
            return false;
        }
    }

    public static boolean isUseGlobal(String uid) {
        return readInherit(uid).useGlobal;
    }

    /**
     * 把旧的整块 groupFollow 状态迁移为字段级独立标记。
     * 已有账号旧块未跟随 = 其所有子字段保持独立；新账号无文件 = 字段默认跟随全局。
     */
    public static synchronized void ensureGroupFieldInherit(String uid, boolean newAccount) {
        if (uid == null || uid.trim().isEmpty()) {
            return;
        }
        InheritState state = readInherit(uid);
        if (state.groupFieldsMigrated) {
            return;
        }
        boolean hadFile = getInheritFile(uid.trim()).isFile();
        if (hadFile) {
            for (String block : new String[]{DdGroupBlocks.WATER, DdGroupBlocks.BLIND,
                    DdGroupBlocks.DAILY_MESSAGE, DdGroupBlocks.EMOTION, DdGroupBlocks.BE}) {
                if (!state.groupFollow.contains(block)) {
                    for (String field : DdGroupBlocks.fieldsForBlock(block)) {
                        state.fields.add(field);
                    }
                }
            }
        } else if (!newAccount) {
            // 旧账号没有 inherit 文件时，旧逻辑默认群块独立；迁移后也保持独立。
            for (String field : DdGroupBlocks.ALL_GROUP_FIELDS) {
                state.fields.add(field);
            }
        }
        state.groupFieldsMigrated = true;
        writeInherit(uid, state);
    }

    public static synchronized boolean setUseGlobal(String uid, boolean useGlobal) {
        if (uid == null || uid.trim().isEmpty()) {
            return false;
        }
        InheritState state = readInherit(uid);
        state.useGlobal = useGlobal;
        return writeInherit(uid, state);
    }

    public static boolean isInherit(String uid, String fieldCode) {
        if (isForceIndependent(fieldCode)) {
            return false;
        }
        if (uid == null || uid.trim().isEmpty()) {
            return true;
        }
        InheritState state = readInherit(uid);
        return state.useGlobal && !state.fields.contains(fieldCode);
    }

    public static synchronized boolean setInherit(String uid, String fieldCode, boolean inherit) {
        if (uid == null || uid.trim().isEmpty() || fieldCode == null || fieldCode.isEmpty()) {
            return false;
        }
        if (isForceIndependent(fieldCode)) {
            return false;
        }
        InheritState state = readInherit(uid);
        boolean changed = inherit ? state.fields.remove(fieldCode) : state.fields.add(fieldCode);
        if (!changed) {
            return true;
        }
        return writeInherit(uid, state);
    }

    /**
     * 把全局值应用到账号字段（只应用于跟随全局的字段）。
     * 宿主继续读取账号 config_v2.json，不新增运行时合并结构。
     */
    public static int applyTo(ModelFields fields, String uid) {
        return applyTo(fields, uid, null);
    }

    /**
     * 只应用指定字段集合；供后续按模块切换时复用。
     */
    public static int applyTo(ModelFields fields, String uid, Set<String> onlyCodes) {
        if (fields == null || fields.isEmpty()) {
            return 0;
        }
        Map<String, String> values = readFresh();
        InheritState state = readInherit(uid);
        if (!state.useGlobal || values.isEmpty()) {
            return 0;
        }
        int applied = 0;
        for (Map.Entry<String, ModelField<?>> entry : fields.entrySet()) {
            ModelField<?> field = entry.getValue();
            if (field == null) {
                continue;
            }
            String code = field.getCode();
            if (isForceIndependent(code)) {
                continue;
            }
            if (onlyCodes != null && !onlyCodes.contains(code)) {
                continue;
            }
            if (state.fields.contains(code) || !values.containsKey(code)) {
                continue;
            }
            try {
                field.setConfigValue(values.get(code));
                applied++;
            } catch (Throwable ignored) {
            }
        }
        return applied;
    }

    public static final class InheritState {
        public boolean useGlobal = true;
        public final Set<String> fields = new LinkedHashSet<>();
        public boolean groupFieldsMigrated = false;
        /** 明确选择跟随全局的群配置块；默认空 = 独立。 */
        public final Set<String> groupFollow = new LinkedHashSet<>();
    }
}
