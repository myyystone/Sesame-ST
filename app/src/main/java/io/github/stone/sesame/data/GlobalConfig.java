package io.github.stone.sesame.data;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import io.github.stone.sesame.util.FileUtil;
import io.github.stone.sesame.util.Log;

/**
 * 全局配置 + 账号继承（自 ST 20572 移植，GR 2.0.2 底座重建用）。
 *
 * <p>文件：
 * <ul>
 *   <li>config/global_config.json —— {"version":2,"values":{"Model|field":"value"}}</li>
 *   <li>config/&lt;uid&gt;/config_inherit.json —— {"version":2,"useGlobal":true,"fields":["Model|field"]}</li>
 * </ul>
 */
public final class GlobalConfig {

    public static final String FILE_NAME = "global_config.json";
    public static final String INHERIT_FILE_NAME = "config_inherit.json";
    private static final String TAG = "GlobalConfig";
    private static final int VERSION = 2;

    /**
     * 强制独立的字段：任务黑名单类。
     * 这类列表是每个账号跑任务时自己积累的（如"庄园饲料·黑名单列表"自动记录本账号做不了的任务），
     * 各账号互不相同，不能跟随全局，也不出现在"本账号独立配置"清单里以免刷屏。
     */
    private static final Set<String> FORCE_INDEPENDENT_KEYS = new HashSet<>(Arrays.asList(
            "AntFarm|AntFarmDoFarmTaskList",
            "AntFarm|AntFarmChickenChefTaskList",
            "AntFarm|AntFarmDrawMachineTaskList",
            "AntForestV2|AntForestVitalityTaskList",
            "AntForestV2|AntForestHuntTaskList",
            "AntForestV2|MonopolyTaskList",
            "AntDodo|AntDodoTaskList",
            "AntMember|AntMemberTaskList",
            "AntMember|AntMemberAdTaskList",
            "AntMember|GoldTicketTaskList",
            "AntMember|MemberCreditSesameTaskList",
            "AntMember|WelfareFundTaskList",
            "AntOcean|AntOceanAntiepTaskList",
            "AntOcean|AntOceanFishBlackList",
            "AntOrchard|AntOrchardTaskList",
            "AntOrchard|AntOrchardDrawTaskList",
            "GoldenBeansModule|GoldenBeansTaskList",
            "AntSports|AntSportsTaskList",
            "AntStall|AntStallTaskList",
            // 单向好友名单：每个账号的"对方已删你"名单各不相同，必须独立，不能跟随全局
            "FriendModel|singleDeletedList",
            "FriendModel|deleteSingle",
            "FriendModel|whiteList",
            "FriendModel|pendingList"
    ));

    /** 从农场迁到独立金豆模块的字段（只搬字段归属，不改字段代码和值）。 */
    private static final String[] GOLDEN_BEANS_ORCHARD_FIELDS = {
            "goldenBeans", "goldenBeansTask", "AutoGoldenBeansTaskList", "GoldenBeansTaskList",
            "GoldenBeansGameCenter", "goldenBeansMallExchange", "GoldenBeansMallItemList",
            "goldenBeanExchangeManure", "goldenBeanDailyManureLimit", "goldenBeanReserveManure"
    };

    /** 从会员迁到独立金豆模块的炼金金豆字段。 */
    private static final String[] GOLDEN_BEANS_MEMBER_FIELDS = {
            "sesameAlchemyGoldenBean", "sesameAlchemyGoldBeanGame", "sesameAlchemyBeanExchange",
            "sesameAlchemyBeanLimit", "sesameAlchemyReserveZml"
    };

    /**
     * 明确不进全局的普通配置字段：各账号自己的令牌 / 私人网址。
     * 按钮、只读文字、网址展示类字段按类型（EMPTY / READ_TEXT / URL_TEXT）自动跳过，无需逐个登记。
     * 原种花大作战的 5 个键（口令池网址 / 手动令牌）已随 D52 下架删除，当前无条目。
     */
    private static final Set<String> GLOBAL_EXCLUDED_KEYS = Collections.emptySet();

    private static final Map<String, String> values = new ConcurrentHashMap<>();
    private static final Map<String, InheritState> inheritCache = new ConcurrentHashMap<>();

    private GlobalConfig() {
    }

    public static String key(String modelCode, String fieldCode) {
        return modelCode + "|" + fieldCode;
    }

    public static File getFile() {
        return new File(FileUtil.CONFIG_DIRECTORY_FILE, FILE_NAME);
    }

    public static File getInheritFile(String uid) {
        return new File(FileUtil.getUserConfigDirectoryFile(uid), INHERIT_FILE_NAME);
    }

    public static synchronized Map<String, String> read() {
        if (values.isEmpty()) {
            loadGlobal();
        }
        return values;
    }

    public static synchronized Map<String, String> readFresh() {
        loadGlobal();
        return values;
    }

    private static void loadGlobal() {
        values.clear();
        File file = getFile();
        if (!file.exists()) {
            return;
        }
        try (InputStreamReader reader = new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8)) {
            StringBuilder sb = new StringBuilder();
            char[] buf = new char[8192];
            int n;
            while ((n = reader.read(buf)) > 0) {
                sb.append(buf, 0, n);
            }
            JSONObject root = new JSONObject(sb.toString());
            JSONObject map = root.optJSONObject("values");
            if (map != null) {
                boolean dirty = false;
                for (java.util.Iterator<String> it = map.keys(); it.hasNext(); ) {
                    String k = it.next();
                    // 强制独立字段不应出现在全局配置里（历史遗留会残留），读到即剔除并重写文件
                    if (isForceIndependent(k)) {
                        dirty = true;
                        continue;
                    }
                    values.put(k, String.valueOf(map.opt(k)));
                }
                // v21242（T-17）：把金豆字段从农场/会员迁到独立模块，并清掉旧 goldenbeans 残留组。
                boolean goldenBeansMigrated = migrateGoldenBeansValues(values);
                if (goldenBeansMigrated) {
                    dirty = true;
                }
                // v21179（P4）：旧「施肥合并（219保底204）」全局值迁移为「常规施肥方式」
                String oldSpread = values.remove("AntOrchard|orchardBreakthrough219");
                if (oldSpread != null) {
                    if (!values.containsKey("AntOrchard|spreadMode") && "true".equalsIgnoreCase(oldSpread)) {
                        values.put("AntOrchard|spreadMode", "3");
                    }
                    dirty = true;
                }
                if (dirty) {
                    if (goldenBeansMigrated) {
                        backupGlobalGoldenBeansOnce(file);
                    }
                    writeGlobal();
                    if (goldenBeansMigrated) {
                        Log.record("金豆配置迁移♻️全局配置已迁移到 GoldenBeansModule，旧 goldenbeans 已移除");
                    }
                }
            }
        } catch (Exception ignored) {
        }
    }

    public static String get(String modelCode, String fieldCode) {
        return read().get(key(modelCode, fieldCode));
    }

    /** 全局 values 中的金豆键迁移；返回是否发生过迁移。 */
    private static boolean migrateGoldenBeansValues(Map<String, String> values) {
        boolean changed = false;
        for (String field : GOLDEN_BEANS_ORCHARD_FIELDS) {
            changed |= moveGoldenBeansValue(values, "AntOrchard|" + field, "GoldenBeansModule|" + field);
        }
        for (String field : GOLDEN_BEANS_MEMBER_FIELDS) {
            changed |= moveGoldenBeansValue(values, "AntMember|" + field, "GoldenBeansModule|" + field);
        }
        String oldEnable = values.get("AntOrchard|enable");
        if (oldEnable != null && !values.containsKey("GoldenBeansModule|enable")) {
            values.put("GoldenBeansModule|enable", oldEnable);
            changed = true;
        }
        for (String k : new java.util.ArrayList<>(values.keySet())) {
            if (k != null && k.startsWith("goldenbeans|")) {
                values.remove(k);
                changed = true;
            }
        }
        return changed;
    }

    private static boolean moveGoldenBeansValue(Map<String, String> values, String oldKey, String newKey) {
        if (!values.containsKey(oldKey)) {
            return false;
        }
        String oldValue = values.remove(oldKey);
        if (oldValue != null && !values.containsKey(newKey)) {
            values.put(newKey, oldValue);
        }
        return true;
    }

    private static void backupGlobalGoldenBeansOnce(File file) {
        try {
            File backup = new File(file.getParentFile(), file.getName() + ".bak_v21242_goldenbeans");
            if (backup.exists()) {
                return;
            }
            String text = FileUtil.readFromFile(file);
            if (text != null && !text.isEmpty()) {
                FileUtil.write2File(text, backup);
            }
        } catch (Throwable t) {
            Log.printStackTrace(TAG, t);
        }
    }

    /**
     * 全字段自动补键（2026-12-18 防复发，替代原 4 组手工白名单）：
     * 遍历当前已注册的全部模块字段，凡可进全局但 global_config.json 里还没有键的，
     * 一律按代码出厂默认值补键并写盘；已存在的键绝不覆盖。
     *
     * <p>排除项：
     * <ul>
     *   <li>强独清单 FORCE_INDEPENDENT_KEYS（任务黑名单、单向好友名单）</li>
     *   <li>GLOBAL_EXCLUDED_KEYS（种花令牌/私人网址，各账号自己管）</li>
     *   <li>按钮 / 只读文字 / 网址展示类字段（EMPTY / READ_TEXT / URL_TEXT，不是设置项）</li>
     * </ul>
     * 新增字段或新增模块只要注册进模型列表，就会在下次加载配置时自动纳入全局，无需再手写白名单。
     */
    public static synchronized void ensureAllFieldKeys() {
        readFresh();
        Map<String, ModelConfig> configMap = io.github.stone.sesame.data.task.ModelTask.getModelConfigMap();
        boolean changed = false;
        int added = 0;
        int skippedNoDefault = 0;
        StringBuilder addedKeys = new StringBuilder();
        for (Map.Entry<String, ModelConfig> entry : configMap.entrySet()) {
            String modelCode = entry.getKey();
            ModelConfig modelConfig = entry.getValue();
            if (modelCode == null || modelCode.isEmpty() || modelConfig == null || modelConfig.getFields() == null) {
                continue;
            }
            for (ModelField<?> field : modelConfig.getFields().values()) {
                if (field == null) {
                    continue;
                }
                String fieldCode = field.getCode();
                if (fieldCode == null || fieldCode.isEmpty()) {
                    continue;
                }
                String k = key(modelCode, fieldCode);
                if (values.containsKey(k) || isForceIndependent(k) || GLOBAL_EXCLUDED_KEYS.contains(k)) {
                    continue;
                }
                String type = field.getType();
                if ("EMPTY".equals(type) || "READ_TEXT".equals(type) || "URL_TEXT".equals(type)) {
                    continue;
                }
                String defaultConfigValue = field.getDefaultConfigValue();
                if (defaultConfigValue == null) {
                    skippedNoDefault++;
                    Log.record(TAG + ", 全局配置自动补键跳过(无默认值): " + k);
                    continue;
                }
                values.put(k, defaultConfigValue);
                added++;
                changed = true;
                if (addedKeys.length() > 0) {
                    addedKeys.append(',');
                }
                addedKeys.append(k);
            }
        }
        if (changed) {
            boolean ok = writeGlobal();
            Log.record(TAG + ", 全局配置自动补键 " + added + " 个" + (ok ? "" : "(写盘失败)") + ": " + addedKeys);
        }
        if (skippedNoDefault > 0) {
            Log.error(TAG, "全局配置自动补键跳过 " + skippedNoDefault + " 个无默认值字段");
        }
    }


    public static synchronized boolean put(String modelCode, String fieldCode, String value) {
        read();
        values.put(key(modelCode, fieldCode), value);
        return writeGlobal();
    }

    public static synchronized boolean remove(String modelCode, String fieldCode) {
        read();
        values.remove(key(modelCode, fieldCode));
        return writeGlobal();
    }

    public static synchronized boolean clear() {
        values.clear();
        return writeGlobal();
    }

    public static boolean isEmpty() {
        return read().isEmpty();
    }

    private static boolean writeGlobal() {
        try {
            JSONObject root = new JSONObject();
            root.put("version", VERSION);
            JSONObject map = new JSONObject();
            for (Map.Entry<String, String> e : values.entrySet()) {
                map.put(e.getKey(), e.getValue());
            }
            root.put("values", map);
            // 走 P0-A 的写入链路：唯一临时文件 + fsync + 原子替换
            return FileUtil.write2File(root.toString(2), getFile());
        } catch (Throwable e) {
            Log.printStackTrace(TAG, e);
            return false;
        }
    }

    /** 当前全局配置的完整 JSON 文本（用于导出）。 */
    public static synchronized String exportJson() {
        try {
            readFresh();
            JSONObject root = new JSONObject();
            root.put("version", VERSION);
            JSONObject map = new JSONObject();
            for (Map.Entry<String, String> e : values.entrySet()) {
                map.put(e.getKey(), e.getValue());
            }
            root.put("values", map);
            return root.toString(2);
        } catch (Throwable t) {
            Log.printStackTrace(TAG, t);
            return null;
        }
    }

    /**
     * 安全导入全局配置：先校验 JSON，再备份旧文件，最后用 write2File 原子写入。
     * 不触碰 config_inherit.json 与各账号自己的其他文件。
     */
    public static synchronized boolean importJson(String json) {
        if (json == null || json.trim().isEmpty()) {
            Log.error(TAG, "导入全局配置失败：内容为空");
            return false;
        }
        try {
            JSONObject root = new JSONObject(json);
            if (root.optJSONObject("values") == null) {
                Log.error(TAG, "导入全局配置失败：缺少 values 对象");
                return false;
            }
        } catch (Throwable t) {
            Log.error(TAG, "导入全局配置失败：不是有效 JSON");
            Log.printStackTrace(TAG, t);
            return false;
        }
        File file = getFile();
        if (file.exists() && !backupGlobalFile()) {
            Log.error(TAG, "导入全局配置失败：旧配置备份失败");
            return false;
        }
        if (!FileUtil.write2File(json, file)) {
            Log.error(TAG, "导入全局配置失败：写入失败");
            return false;
        }
        readFresh();
        Log.record(TAG + ", 全局配置导入成功");
        return true;
    }

    /** 备份全局配置并清空（删除配置菜单的“重置”实现）。 */
    public static synchronized boolean clearWithBackup() {
        File file = getFile();
        if (file.exists() && !backupGlobalFile()) {
            Log.error(TAG, "清空全局配置失败：备份失败");
            return false;
        }
        values.clear();
        boolean success = writeGlobal();
        if (success) {
            Log.record(TAG + ", 全局配置已清空（旧配置已备份）");
        }
        return success;
    }

    /** 把现有 global_config.json 复制到 bak/global_config_<时间戳>.json。 */
    private static boolean backupGlobalFile() {
        File file = getFile();
        if (!file.exists()) {
            return true;
        }
        try {
            File backupDir = new File(FileUtil.MAIN_DIRECTORY_FILE, "bak");
            if (!backupDir.exists() && !backupDir.mkdirs()) {
                return false;
            }
            File backup = new File(backupDir, FILE_NAME.replace(".json", "") + "_" + System.currentTimeMillis() + ".json");
            String json = FileUtil.readFromFile(file);
            if (json == null) {
                return false;
            }
            return FileUtil.write2File(json, backup);
        } catch (Throwable t) {
            Log.printStackTrace(TAG, t);
            return false;
        }
    }

    public static synchronized InheritState readInherit(String uid) {
        if (uid == null || uid.isEmpty()) {
            return new InheritState();
        }
        InheritState cached = inheritCache.get(uid);
        if (cached != null) {
            return cached;
        }
        InheritState state = new InheritState();
        File file = getInheritFile(uid);
        if (file.exists()) {
            try (InputStreamReader reader = new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8)) {
                StringBuilder sb = new StringBuilder();
                char[] buf = new char[4096];
                int n;
                while ((n = reader.read(buf)) > 0) {
                    sb.append(buf, 0, n);
                }
                JSONObject root = new JSONObject(sb.toString());
                state.useGlobal = root.optBoolean("useGlobal", true);
                JSONArray arr = root.optJSONArray("fields");
                if (arr != null) {
                    for (int i = 0; i < arr.length(); i++) {
                        state.fields.add(arr.optString(i));
                    }
                }
            } catch (Exception ignored) {
            }
        }
        inheritCache.put(uid, state);
        return state;
    }

    private static boolean writeInherit(String uid, InheritState state) {
        try {
            File file = getInheritFile(uid);
            File parent = file.getParentFile();
            if (parent != null && !parent.exists() && !parent.mkdirs()) {
                return false;
            }
            JSONObject root = new JSONObject();
            root.put("version", VERSION);
            root.put("useGlobal", state.useGlobal);
            JSONArray arr = new JSONArray();
            for (String f : state.fields) {
                arr.put(f);
            }
            root.put("fields", arr);
            try (OutputStreamWriter writer = new OutputStreamWriter(new FileOutputStream(file), StandardCharsets.UTF_8)) {
                writer.write(root.toString(2));
            }
            inheritCache.put(uid, state);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public static boolean isUseGlobal(String uid) {
        return readInherit(uid).useGlobal;
    }

    public static synchronized boolean setUseGlobal(String uid, boolean useGlobal) {
        InheritState state = readInherit(uid);
        state.useGlobal = useGlobal;
        return writeInherit(uid, state);
    }

    public static Set<String> getInheritFields(String uid) {
        // 强制独立的字段不进“独立配置”清单展示
        Set<String> out = new LinkedHashSet<>();
        for (String k : readInherit(uid).fields) {
            if (!isForceIndependent(k)) {
                out.add(k);
            }
        }
        return Collections.unmodifiableSet(out);
    }

    public static boolean isInherit(String uid, String modelCode, String fieldCode) {
        String k = key(modelCode, fieldCode);
        if (isForceIndependent(k)) {
            return false;
        }
        InheritState state = readInherit(uid);
        return state.useGlobal && !state.fields.contains(k);
    }

    public static synchronized boolean setInherit(String uid, String modelCode, String fieldCode, boolean inherit) {
        String k = key(modelCode, fieldCode);
        InheritState state = readInherit(uid);
        boolean changed = inherit ? state.fields.remove(k) : state.fields.add(k);
        if (!changed) {
            return true;
        }
        return writeInherit(uid, state);
    }

    public static boolean isForceIndependent(String fieldKey) {
        return fieldKey != null && FORCE_INDEPENDENT_KEYS.contains(fieldKey);
    }

    public static void clearCache() {
        inheritCache.clear();
        values.clear();
    }


    /** 把全局值应用到已加载的模块字段（仅对“跟随全局”的字段生效）。 */
    public static int applyTo(ModelFields fields, String uid, String modelCode) {
        if (fields == null || fields.isEmpty()) {
            return 0;
        }
        if (!isUseGlobal(uid)) {
            return 0;
        }
        Set<String> independent = readInherit(uid).fields;
        int applied = 0;
        for (java.util.Map.Entry<String, ModelField<?>> entry : fields.entrySet()) {
            ModelField<?> field = entry.getValue();
            if (field == null) {
                continue;
            }
            String fieldCode = field.getCode();
            String k = key(modelCode, fieldCode);
            if (independent.contains(k) || isForceIndependent(k)) {
                continue;
            }
            String globalValue = get(modelCode, fieldCode);
            if (globalValue == null) {
                continue;
            }
            try {
                // 走 setConfigValue：它内部按字段类型做 JSON 解析，
                // 列表/键值对类型的字段（好友列表、限制表等）才能被正确还原；
                // 旧写法 fromConfigValue+setObjectValue 对集合类型会转换失败并被吞掉，导致全局值应用不上。
                field.setConfigValue(globalValue);
                applied++;
            } catch (Throwable ignored) {
            }
        }
        return applied;
    }

    /**
     * 全局保存后：把本次改动的字段写入各账号的 config_v2 文件（不再等各账号下次加载）。
     * 只做文件级字段更新，不调用 ConfigV2.load/saveForGlobalSync，避免后台把每个账号的整份
     * 配置加载进当前进程的 ModelFields 单例，从而覆盖正在显示的全局页/账号页字段。
     * 日志按「本次真正改动过的字段」逐个统计：每个字段更新了几个账号、哪些账号该字段独立。
     * 独立账号（useGlobal=false）不改它的任何字段；单个账号异常只计失败，不中断整体。
     *
     * @param modelCode  本次改动所属模块
     * @param fieldCodes 本次真正改了值的字段（调用方已与旧值比对过）
     * @return 一行一个字段的日志文案；没有可下发的字段时返回空列表
     */
    public static synchronized java.util.List<String> applyGlobalToAllAccounts(
            String modelCode, java.util.List<String> fieldCodes) {
        java.util.List<String> lines = new java.util.ArrayList<>();
        if (modelCode == null || modelCode.isEmpty() || fieldCodes == null || fieldCodes.isEmpty()) {
            return lines;
        }
        // 只保留全局配置里确实有值的字段（强制独立字段不会出现在全局配置里，这里自然过滤掉）
        java.util.List<String> fields = new java.util.ArrayList<>();
        for (String fc : fieldCodes) {
            if (fc == null || fc.isEmpty() || fields.contains(fc)) {
                continue;
            }
            if (get(modelCode, fc) != null) {
                fields.add(fc);
            }
        }
        if (fields.isEmpty()) {
            return lines;
        }
        // 账号列表全部取（不区分是否参与切号），去重并排除空值
        java.util.List<String> uids = new java.util.ArrayList<>();
        try {
            for (AccountSwitchConfig.Account account : AccountSwitchConfig.read().getAccountSwitchAccounts()) {
                if (account == null) {
                    continue;
                }
                String uid = account.getUid();
                if (uid == null || uid.trim().isEmpty() || uids.contains(uid)) {
                    continue;
                }
                uids.add(uid);
            }
        } catch (Throwable ignored) {
        }

        int[] updated = new int[fields.size()];
        java.util.List<java.util.List<String>> independent = new java.util.ArrayList<>();
        for (int i = 0; i < fields.size(); i++) {
            independent.add(new java.util.ArrayList<String>());
        }
        java.util.List<String> wholeAccountIndependent = new java.util.ArrayList<>();
        java.util.List<String> failedNames = new java.util.ArrayList<>();

        // 只改磁盘 config_v2 里的目标字段，不调用 ConfigV2.load/saveForGlobalSync。
        // 旧实现会把每个账号的整份配置加载进当前进程的 ModelFields 单例，
        // 而配置页正在使用同一批字段对象，导致全局页/当前账号页被最后处理的账号覆盖。
        for (String uid : uids) {
            String name = FileUtil.displayName(uid);
            if (!isUseGlobal(uid)) {
                wholeAccountIndependent.add(name);
                continue;
            }
            File file = FileUtil.getConfigV2File(uid);
            if (file == null || !file.exists() || !file.isFile()) {
                failedNames.add(name);
                continue;
            }
            JSONObject root;
            try {
                String json = FileUtil.readFromFile(file);
                if (json == null || json.trim().isEmpty()) {
                    failedNames.add(name);
                    continue;
                }
                root = new JSONObject(json);
            } catch (Throwable t) {
                failedNames.add(name);
                continue;
            }

            JSONObject models = root.optJSONObject("modelFieldsMap");
            if (models == null) {
                try {
                    models = new JSONObject();
                    root.put("modelFieldsMap", models);
                } catch (Throwable t) {
                    failedNames.add(name);
                    continue;
                }
            }
            boolean[] inherited = new boolean[fields.size()];
            boolean patched = false;
            boolean parseFailed = false;
            for (int i = 0; i < fields.size(); i++) {
                String fieldCode = fields.get(i);
                if (!isInherit(uid, modelCode, fieldCode)) {
                    continue;
                }
                inherited[i] = true;
                String globalValue = get(modelCode, fieldCode);
                if (globalValue == null) {
                    continue;
                }
                Object parsed;
                try {
                    parsed = new org.json.JSONTokener(globalValue).nextValue();
                } catch (Throwable t) {
                    parseFailed = true;
                    break;
                }
                try {
                    JSONObject model = models.optJSONObject(modelCode);
                    if (model == null) {
                        model = new JSONObject();
                        models.put(modelCode, model);
                    }
                    JSONObject field = model.optJSONObject(fieldCode);
                    if (field == null) {
                        field = new JSONObject();
                        model.put(fieldCode, field);
                    }
                    field.put("value", parsed);
                    patched = true;
                } catch (Throwable t) {
                    parseFailed = true;
                    break;
                }
            }
            if (parseFailed) {
                failedNames.add(name);
                continue;
            }
            if (patched) {
                try {
                    if (!FileUtil.write2File(root.toString(2), file)) {
                        failedNames.add(name);
                        continue;
                    }
                    try {
                        FileUtil.backupConfigV2WithRolling(uid);
                    } catch (Throwable ignored) {
                    }
                } catch (Throwable t) {
                    failedNames.add(name);
                    continue;
                }
            }
            for (int i = 0; i < fields.size(); i++) {
                if (inherited[i]) {
                    updated[i]++;
                } else {
                    independent.get(i).add(name);
                }
            }
        }

        for (int i = 0; i < fields.size(); i++) {
            StringBuilder sb = new StringBuilder();
            sb.append("全局配置下发|").append(fieldName(modelCode, fields.get(i)))
                    .append(":更新").append(updated[i]).append("账号");
            java.util.List<String> indep = independent.get(i);
            if (!indep.isEmpty()) {
                sb.append(",字段独立").append(indep.size()).append("个(")
                        .append(joinNames(indep)).append(")");
            }
            if (!wholeAccountIndependent.isEmpty()) {
                sb.append(",整号独立").append(wholeAccountIndependent.size()).append("个(")
                        .append(joinNames(wholeAccountIndependent)).append(")");
            }
            lines.add(sb.toString());
        }
        for (String name : failedNames) {
            lines.add("全局配置下发|写盘失败(" + name + ")");
        }
        return lines;
    }

    /** 取字段显示名，取不到就退回字段代码。 */
    private static String fieldName(String modelCode, String fieldCode) {
        try {
            ModelConfig cfg = io.github.stone.sesame.data.task.ModelTask.getModelConfigMap().get(modelCode);
            if (cfg != null) {
                ModelField<?> f = cfg.getFields().get(fieldCode);
                if (f != null && f.getName() != null && !f.getName().isEmpty()) {
                    return f.getName();
                }
            }
        } catch (Throwable ignored) {
        }
        return fieldCode;
    }

    /** minSdk 21 没有 String.join，这里手工拼。 */
    private static String joinNames(java.util.List<String> names) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < names.size(); i++) {
            if (i > 0) {
                sb.append(",");
            }
            sb.append(names.get(i));
        }
        return sb.toString();
    }

    public static final class InheritState {
        public boolean useGlobal = true;
        public final Set<String> fields = new LinkedHashSet<>();
    }
}
