package io.github.stone.sesame.data;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.Data;

import io.github.stone.sesame.data.task.ModelTask;
import io.github.stone.sesame.entity.KVNode;
import io.github.stone.sesame.entity.UserEntity;
import io.github.stone.sesame.util.*;
import io.github.stone.sesame.util.idMap.UserIdMap;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

@Data
public class ConfigV2 {

    private static final String TAG = ConfigV2.class.getSimpleName();

    public static final ConfigV2 INSTANCE = new ConfigV2();

    /** v21242（T-17）：旧农场/会员金豆字段迁到独立 GoldenBeansModule。 */
    private static final String GOLDEN_BEANS_MODEL = "GoldenBeansModule";
    private static final String[] GOLDEN_BEANS_ORCHARD_FIELDS = {
            "goldenBeans", "goldenBeansTask", "AutoGoldenBeansTaskList", "GoldenBeansTaskList",
            "GoldenBeansGameCenter", "goldenBeansMallExchange", "GoldenBeansMallItemList",
            "goldenBeanExchangeManure", "goldenBeanDailyManureLimit", "goldenBeanReserveManure"
    };
    private static final String[] GOLDEN_BEANS_MEMBER_FIELDS = {
            "sesameAlchemyGoldenBean", "sesameAlchemyGoldBeanGame", "sesameAlchemyBeanExchange",
            "sesameAlchemyBeanLimit", "sesameAlchemyReserveZml"
    };
    private static volatile boolean goldenBeansAllAccountsScanDone = false;

    @JsonIgnore
    private boolean init;

    private final Map<String, ModelFields> modelFieldsMap = new ConcurrentHashMap<>();

    /**
     * 最近一次与磁盘同步（load 或 save）后的配置文本。
     * 模块 App 与注入进程各持一份 ConfigV2 快照、都会整份落盘，靠它识别"文件被别的进程改过"，
     * 防止任务运行中注入进程的整份保存把模块App刚改的配置（如关闭保护罩）覆盖回去。
     */
    @JsonIgnore
    private static String lastSyncedText;

    /** 上次同步时各字段的值快照（key = modelCode|fieldCode），用于挑出本进程真正改过的字段 */
    @JsonIgnore
    private static final Map<String, String> valueBaseline = new ConcurrentHashMap<>();

    /** 当前内存配置所属账号（load 时记录）。save 的目标账号与其不一致时拒绝写入，防止切换竞态把上一账号配置写进新账号文件 */
    @JsonIgnore
    private static String loadedUserId;

    /**
     * 全局下发期间为 true：逐账号的加载/应用/写盘过程日志降级到记录日志，
     * 系统日志只留下发结束后的逐字段汇总，免得一次下发刷出几十行。
     */
    @JsonIgnore
    private static volatile boolean quietSync;

    public static void beginQuietSync() {
        quietSync = true;
    }

    public static void endQuietSync() {
        quietSync = false;
    }

    public static boolean isQuietSync() {
        return quietSync;
    }

    /** 过程日志：下发的细节写记录日志，平时（切号等）写系统日志。 */
    private static void logProcess(String tag, String msg) {
        if (quietSync) {
            Log.record(tag + ", " + msg);
        } else {
            Log.system(tag, msg);
        }
    }

    public void setModelFieldsMap(Map<String, ModelFields> newModels) {
        modelFieldsMap.clear();
        Map<String, ModelConfig> modelConfigMap = ModelTask.getModelConfigMap();
        if (newModels == null) {
            newModels = new HashMap<>();
        }
        for (ModelConfig modelConfig : modelConfigMap.values()) {
            String modelCode = modelConfig.getCode();
            ModelFields newModelFields = new ModelFields();
            ModelFields configModelFields = modelConfig.getFields();
            ModelFields modelFields = newModels.get(modelCode);
            if (modelFields != null) {
                for (ModelField<?> configModelField : configModelFields.values()) {
                    ModelField<?> modelField = modelFields.get(configModelField.getCode());
                    try {
                        if (modelField != null) {
                            Object value = modelField.getValue();
                            if (value != null) {
                                configModelField.setObjectValue(value);
                            } else {
                                // 磁盘该键值为null：重置为代码默认值，不保留上一账号/上一轮的内存残留
                                configModelField.reset();
                            }
                        } else {
                            // 磁盘缺该键（如旧版本生成的配置文件）：重置为代码默认值。
                            // 不重置的话静态字段单例会保留上一个load账号的值，造成配置串号（如大号保护罩串到小号）
                            configModelField.reset();
                        }
                    } catch (Exception e) {
                        Log.printStackTrace(e);
                    }
                    newModelFields.addField(configModelField);
                }
            } else {
                for (ModelField<?> configModelField : configModelFields.values()) {
                    // 磁盘缺整个模型（新模型或旧版本配置）：全部重置为代码默认值
                    configModelField.reset();
                    newModelFields.addField(configModelField);
                }
            }
            modelFieldsMap.put(modelCode, newModelFields);
        }
    }

    public Boolean hasModelFields(String modelCode) {
        return modelFieldsMap.containsKey(modelCode);
    }




    public Boolean hasModelField(String modelCode, String fieldCode) {
        ModelFields modelFields = modelFieldsMap.get(modelCode);
        if (modelFields == null) {
            return false;
        }
        return modelFields.containsKey(fieldCode);
    }





    public static Boolean isModify(String userId) {
        // ST 不存在“默认账号配置”：无账号时没有可比较的配置。
        if (StringUtil.isEmpty(userId)) {
            return false;
        }
        // 有字段级基线时，以基线为准：自上次同步以来有任何字段改动才算修改。
        // 这样磁盘上旧版本残留的多余字段不会被误判为「内存与磁盘不一致」。
        if (!valueBaseline.isEmpty()) {
            return !collectChangedFields().isEmpty();
        }
        // 无基线（load 未执行等场景）时，退回到磁盘包含关系判断：
        // 内存中的配置全部被磁盘包含 → 用户没改过配置，不走保存/重载流程
        String json = null;
        File configV2File = FileUtil.getConfigV2File(userId);
        if (configV2File.exists()) {
            json = FileUtil.readFromFile(configV2File);
        }
        if (json != null) {
            String formatted = INSTANCE.toSaveStr();
            if (formatted == null) {
                return true;
            }
            if (JsonUtil.isRewriteLossless(formatted, json)) {
                return false;
            }
            return true;
        }
        return true;
    }

    /**
     * 全局下发专用：把当前内存（已应用全局值）合并后写入指定账号文件。
     * 不走 isModify 的"无改动跳过"短路——load 时已应用全局值并重建基线，
     * 用它判断会永远得到"没改动"，导致账号文件一直不落盘。
     */
    public static synchronized boolean saveForGlobalSync(String userId) {
        if (StringUtil.isEmpty(userId)) {
            Log.record("配置下发跳过#未指定账号");
            return false;
        }
        String targetUserId = userId;
        // 跨账号写守卫：内存配置属于另一账号时拒绝写入，防止串号
        if (loadedUserId != null && !Objects.equals(targetUserId, loadedUserId)) {
            Log.record("配置下发跳过#内存配置属于[" + (loadedUserId.isEmpty() ? "未指定账号" : loadedUserId)
                    + "]#拒绝写入[" + targetUserId + "]");
            return false;
        }
        String json = INSTANCE.toSaveStr();
        if (json == null) {
            return false;
        }
        File diskFile = FileUtil.getConfigV2File(userId);
        if (diskFile.exists()) {
            String merged = JsonUtil.mergeKeepingSourceKeys(FileUtil.readFromFile(diskFile), json);
            if (merged != null) {
                json = merged;
            }
        }
        boolean success = FileUtil.setConfigV2File(userId, json);
        if (success) {
            if (!isAllDefaults()) {
                FileUtil.backupConfigV2WithRolling(userId);
            }
            lastSyncedText = json;
            captureBaseline();
            Log.record(TAG + ", 全局下发写盘: " + FileUtil.displayName(userId));
        }
        return success;
    }

    public static synchronized Boolean save(String userId, Boolean force) {
        // 任务线程里好友字段 getValue() 会按当前账号好友过滤；保存时必须按原始配置序列化，
        // 避免把过滤后的 20 个好友写回配置（全局的 70 个不能被任务线程裁掉）。
        int suppressToken = FriendFieldFilter.suppressDuringSave();
        try {
            return saveInternal(userId, force);
        } finally {
            FriendFieldFilter.restoreSuppress(suppressToken);
        }
    }

    private static Boolean saveInternal(String userId, Boolean force) {
        if (StringUtil.isEmpty(userId)) {
            Log.record("配置保存跳过#未指定账号");
            return false;
        }
        String targetUserId = userId;
        // 跨账号写守卫：内存配置属于另一账号时（initUser 与 load 之间的残留任务线程 save），拒绝写入，防止把上一账号配置整份写进新账号文件
        if (loadedUserId != null && !Objects.equals(targetUserId, loadedUserId)) {
            Log.record("配置保存跳过#内存配置属于[" + (loadedUserId.isEmpty() ? "未指定账号" : loadedUserId) + "]#拒绝写入[" + targetUserId + "]");
            return false;
        }
        // 全局开关（滑动验证、解除账号限制、自动切号）统一存放在 config_common.json，
        // 不随账号配置保存，这里只处理账号级字段。
        if (!valueBaseline.isEmpty() && collectChangedFields().isEmpty()) {
            return true;
        }
        // 磁盘在本进程上次同步之后被别的进程（如模块App）改过时，先把磁盘内容合并进来再落盘
        if (mergeDiskChanges(targetUserId)) {
            // 本进程没有可写内容、磁盘上的是更新版本：跳过写入，别把别人的改动覆盖掉
            return true;
        }
        String json = INSTANCE.toSaveStr();
        // 落盘时保留磁盘上旧版本遗留/已删除字段的键，避免升级后保存把旧数据删掉
        File diskFile = FileUtil.getConfigV2File(userId);
        if (diskFile.exists()) {
            String merged = JsonUtil.mergeKeepingSourceKeys(FileUtil.readFromFile(diskFile), json);
            if (merged != null) {
                json = merged;
            }
        }
        boolean success = FileUtil.setConfigV2File(userId, json);

        // ========== 保存成功后触发滚动备份 ==========
        if (success) {
            // 全默认配置不滚动备份，避免把以前能用的好备份覆盖成默认值
            if (!isAllDefaults()) {
                FileUtil.backupConfigV2WithRolling(userId);
            }
            lastSyncedText = json;
            captureBaseline();
        }

        Log.record(TAG + ", 保存配置: " + FileUtil.displayName(userId));
        return success;
    }
    
    /**
     * 备份当前账号配置后，把它重置为代码默认值。
     * 供 P0-B 的“删除配置”使用；为避免 P0-A 的自动恢复把旧配置又找回来，不采用物理删除文件。
     * 统计、日志、好友等文件不动。
     *
     * @return true=已备份并写入默认配置
     */
    public static synchronized boolean resetToDefaults(String userId) {
        if (StringUtil.isEmpty(userId)) {
            Log.error(TAG, "重置配置失败：必须指定账号");
            return false;
        }
        if (loadedUserId != null && !Objects.equals(userId, loadedUserId)) {
            Log.record(TAG + ", 重置配置跳过#内存配置属于[" + (loadedUserId.isEmpty() ? "未指定账号" : loadedUserId)
                    + "]#拒绝操作[" + userId + "]");
            return false;
        }
        File file = FileUtil.getConfigV2File(userId);
        if (file.exists()) {
            if (!backupCurrentConfigForReplace(userId, "delete")) {
                Log.error(TAG, "重置配置失败：旧配置备份失败");
                return false;
            }
        }
        INSTANCE.setModelFieldsMap(null);
        unload();
        boolean success = FileUtil.write2File(INSTANCE.toSaveStr(), file);
        if (success) {
            loadedUserId = userId;
            lastSyncedText = FileUtil.readFromFile(file);
            captureBaseline();
            Log.record(TAG + ", 重置配置为初始值: " + FileUtil.displayName(userId));
        }
        return success;
    }

    /**
     * 导入/删除配置前强制留一份带时间戳的备份，不受“每天只备份一次”限制。
     * 文件名使用 ..._backup_<时间>.json，不会被 findLatestBackupFile 当作普通滚动备份自动恢复。
     */
    private static boolean backupCurrentConfigForReplace(String userId, String tag) {
        if (StringUtil.isEmpty(userId)) {
            return true;
        }
        File file = FileUtil.getConfigV2File(userId);
        if (file == null || !file.exists()) {
            return true;
        }
        try {
            File backupDir = new File(FileUtil.MAIN_DIRECTORY_FILE, "bak");
            if (!backupDir.exists() && !backupDir.mkdirs()) {
                return false;
            }
            String safeTag = tag == null ? "" : tag;
            File backup = new File(backupDir, "config_v2_" + userId + "_" + safeTag
                    + "_backup_" + System.currentTimeMillis() + ".json");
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

    /**
     * 安全导入配置：
     * 1. 先把导入内容读入内存；
     * 2. 解析为 ConfigV2 校验合法性（坏文件直接拒绝，不碰原配置）；
     * 3. 备份旧配置后，用 write2File 原子写入。
     * 仅提供 API，P0-B 的导入菜单接入。
     *
     * @return true=导入成功
     */
    public static synchronized boolean importConfig(String userId, java.io.InputStream inputStream) {
        if (inputStream == null) {
            Log.error(TAG, "导入失败：输入流为空");
            return false;
        }
        if (StringUtil.isEmpty(userId)) {
            Log.error(TAG, "导入失败：未指定账号");
            return false;
        }
        byte[] bytes = FileUtil.readAllBytes(inputStream);
        if (bytes == null || bytes.length == 0) {
            Log.error(TAG, "导入失败：文件内容为空");
            return false;
        }
        String original;
        try {
            original = new String(bytes, java.nio.charset.StandardCharsets.UTF_8);
            String migrated = migrateMiscJson(migrateFeatureJson(migrateFriendJson(original)));
            String json = migrated == null ? original : migrated;
            // 完整解析校验，坏文件不落盘
            JsonUtil.copyMapper().readValue(json, ConfigV2.class);
            File configV2File = FileUtil.getConfigV2File(userId);
            if (configV2File.exists()) {
                if (!backupCurrentConfigForReplace(userId, "import")) {
                    Log.error(TAG, "导入失败：旧配置备份失败");
                    return false;
                }
            }
            boolean success = FileUtil.write2File(json, configV2File);
            if (success) {
                Log.record(TAG + ", 导入配置成功: " + FileUtil.displayName(userId));
                return true;
            }
            Log.error(TAG, "导入失败：写入磁盘失败");
            return false;
        } catch (Throwable t) {
            Log.error(TAG, "导入失败：文件不是有效的配置 JSON");
            Log.printStackTrace(TAG, t);
            return false;
        }
    }

    /**
     * v21169 P4-1：用该账号最新滚动备份恢复配置。
     * 复用 importConfig 同一条已验证路径（解析校验 → 强制留底 → 原子写），
     * 留底文件名带 _backup_ 时间戳，不会被滚动机制误用。
     * 仅当恢复的是当前内存账号时才重载内存；其他账号只做文件级恢复，避免污染 INSTANCE。
     *
     * @return true=恢复成功
     */
    public static synchronized boolean restoreLatestBackup(String userId) {
        if (StringUtil.isEmpty(userId)) {
            return false;
        }
        try {
            File backup = FileUtil.findLatestBackupFile(userId);
            if (backup == null || !backup.exists()) {
                return false;
            }
            try (java.io.InputStream in = new java.io.FileInputStream(backup)) {
                boolean ok = importConfig(userId, in);
                if (ok && Objects.equals(userId, loadedUserId)) {
                    load(userId);
                }
                if (ok) {
                    Log.record(TAG + ", 恢复最近备份: " + FileUtil.displayName(userId) + "#源: " + backup.getName());
                }
                return ok;
            }
        } catch (Throwable t) {
            Log.printStackTrace(TAG, t);
            return false;
        }
    }

    // ========== v21173 P5-1：清空全部账号任务黑名单 ==========

    /**
     * 允许清空的黑名单字段白名单（model|field|日志标签）。
     * 明确不含 sendBackShopBlackList（手动送回好友名单）与 dontCollectList（能量不帮收好友偏好）。
     */
    private static final String[][] BLACKLIST_FIELDS = {
            {"AntFarm", "AntFarmDoFarmTaskList", "庄园饲料黑名单"},
            {"AntFarm", "AntFarmChickenChefTaskList", "庄园大厨任务黑名单"},
            {"AntFarm", "AntFarmDrawMachineTaskList", "庄园抽抽乐黑名单"},
            {"AntForestV2", "AntForestVitalityTaskList", "森林活力值黑名单"},
            {"AntForestV2", "AntForestHuntTaskList", "森林抽抽乐黑名单"},
            {"AntForestV2", "MonopolyTaskList", "森林保护地黑白名单"},
            {"AntDodo", "AntDodoTaskList", "物种任务黑名单"},
            {"AntMember", "AntMemberTaskList", "会员任务黑名单"},
            {"AntMember", "AntMemberAdTaskList", "会员广告任务黑名单"},
            {"AntMember", "GoldTicketTaskList", "黄金票任务黑名单"},
            {"AntMember", "MemberCreditSesameTaskList", "芝麻粒任务黑名单"},
            {"AntMember", "WelfareFundTaskList", "福利金任务黑名单"},
            {"AntOcean", "AntOceanAntiepTaskList", "海洋任务黑名单"},
            {"AntOcean", "AntOceanFishBlackList", "海洋摸鱼任务黑名单"},
            {"AntOrchard", "AntOrchardTaskList", "农场任务黑名单"},
            {"AntOrchard", "AntOrchardDrawTaskList", "农场抽抽乐黑名单"},
            {"GoldenBeansModule", "GoldenBeansTaskList", "金豆任务黑名单"},
            {"AntSports", "AntSportsTaskList", "运动任务黑名单"},
            {"AntStall", "AntStallTaskList", "新村任务黑名单"},
    };

    /** 清空结果：供设置页 Toast 与宿主日志使用 */
    public static class BlacklistClearResult {
        /** 涉及到的账号全部处理成功（无留底失败/写失败/解析失败） */
        public boolean allSucceeded = true;
        public int accountsChanged;
        public int clearedItems;
        public int backupFailed;
        public int writeFailed;
        public int parseFailed;
    }

    /**
     * 清空黑名单后，去掉该账号 status.json 里的「推荐黑白名单已初始化」今日标记（BlackList::init*），
     * 让该账号下次运行重新自动设置推荐黑白名单（与 GR 每次按推荐名单预置一致）。
     */
    private static void clearBlackListInitFlagsFile(File statusFile) {
        try {
            if (statusFile == null || !statusFile.isFile()) {
                return;
            }
            String s = FileUtil.readFromFile(statusFile);
            if (StringUtil.isEmpty(s)) {
                return;
            }
            JsonNode parsed = JsonUtil.copyMapper().readTree(s);
            if (!(parsed instanceof ObjectNode)) {
                return;
            }
            ObjectNode root = (ObjectNode) parsed;
            JsonNode flagsNode = root.get("flagLogList");
            if (!(flagsNode instanceof ArrayNode)) {
                return;
            }
            ArrayNode flags = (ArrayNode) flagsNode;
            boolean changed = false;
            for (int i = flags.size() - 1; i >= 0; i--) {
                String tag = flags.get(i) == null ? "" : flags.get(i).asText("");
                if (tag.startsWith("BlackList::init")) {
                    flags.remove(i);
                    changed = true;
                }
            }
            if (changed) {
                FileUtil.write2File(JsonUtil.toFormatJsonString(root), statusFile);
            }
        } catch (Throwable t) {
            Log.printStackTrace(TAG, t);
        }
    }

    /**
     * 清空所有账号 19 个任务黑名单列表的 value（文件级逐个账号处理，必要时重载当前内存账号）。
     * 每个有改动的账号先强制滚动留底（复用 bak A→B→C 槽位），留底失败的账号不写。
     * 可在模块 App 进程或宿主进程调用。
     */
    public static synchronized BlacklistClearResult clearAllBlacklists() {
        BlacklistClearResult result = new BlacklistClearResult();
        File configDir = FileUtil.CONFIG_DIRECTORY_FILE;
        File[] dirs = configDir == null ? null : configDir.listFiles();
        if (dirs == null || dirs.length == 0) {
            Log.record(TAG + ", 清空黑名单：未发现账号配置目录");
            return result;
        }
        java.util.Arrays.sort(dirs, (a, b) -> a.getName().compareTo(b.getName()));
        boolean loadedAccountCleared = false;
        for (File dir : dirs) {
            if (dir == null || !dir.isDirectory()) {
                continue;
            }
            String uid = dir.getName();
            if (StringUtil.isEmpty(uid) || "ali_config".equals(uid)) {
                continue;
            }
            File file = new File(dir, "config_v2.json");
            if (!file.isFile()) {
                continue;
            }
            String uidDisplay = FileUtil.displayName(uid);
            ObjectNode root;
            try {
                String original = FileUtil.readFromFile(file);
                if (StringUtil.isEmpty(original)) {
                    result.parseFailed++;
                    Log.record(TAG + ", 清空黑名单跳过[" + uidDisplay + "]#读取配置为空");
                    continue;
                }
                JsonNode parsed = JsonUtil.copyMapper().readTree(original);
                if (!(parsed instanceof ObjectNode)) {
                    result.parseFailed++;
                    Log.record(TAG + ", 清空黑名单跳过[" + uidDisplay + "]#配置根不是对象");
                    continue;
                }
                root = (ObjectNode) parsed;
            } catch (Throwable t) {
                result.parseFailed++;
                Log.record(TAG + ", 清空黑名单跳过[" + uidDisplay + "]#解析失败: " + t.getMessage());
                continue;
            }
            JsonNode modelsNode = root.get("modelFieldsMap");
            if (!(modelsNode instanceof ObjectNode)) {
                continue;
            }
            ObjectNode models = (ObjectNode) modelsNode;
            int accountItems = 0;
            StringBuilder detail = new StringBuilder();
            for (String[] def : BLACKLIST_FIELDS) {
                JsonNode modelNode = models.get(def[0]);
                if (!(modelNode instanceof ObjectNode)) {
                    continue;
                }
                JsonNode fieldNode = ((ObjectNode) modelNode).get(def[1]);
                if (!(fieldNode instanceof ObjectNode)) {
                    continue;
                }
                ObjectNode fieldObj = (ObjectNode) fieldNode;
                JsonNode valueNode = fieldObj.get("value");
                if (valueNode == null || valueNode.isNull()) {
                    continue;
                }
                int cleared;
                if (valueNode instanceof ArrayNode) {
                    cleared = valueNode.size();
                    if (cleared == 0) {
                        continue;
                    }
                    ((ArrayNode) valueNode).removeAll();
                } else {
                    // 非数组脏数据（旧版本/手改）：置为空数组，保持配置可读
                    cleared = 1;
                    fieldObj.putArray("value");
                }
                accountItems += cleared;
                if (detail.length() > 0) {
                    detail.append("、");
                }
                detail.append(def[2]).append("×").append(cleared);
            }
            if (accountItems == 0) {
                continue;
            }
            // 先留底再写：复用现有滚动备份槽位，留底失败则该账号不写
            if (!FileUtil.forceBackupConfigV2Rolling(uid)) {
                result.backupFailed++;
                Log.record(TAG + ", 清空黑名单跳过[" + uidDisplay + "]#留底备份失败");
                continue;
            }
            boolean written;
            try {
                written = FileUtil.write2File(JsonUtil.toFormatJsonString(root), file);
            } catch (Throwable t) {
                written = false;
            }
            if (!written) {
                result.writeFailed++;
                Log.record(TAG + ", 清空黑名单失败[" + uidDisplay + "]#写入磁盘失败");
                continue;
            }
            result.accountsChanged++;
            result.clearedItems += accountItems;
            if (Objects.equals(uid, loadedUserId)) {
                loadedAccountCleared = true;
            }
            // 黑名单清空后：去掉该账号的「推荐黑白名单已初始化」今日标记，下次运行会自动重新设置推荐名单
            clearBlackListInitFlagsFile(new File(dir, "status.json"));
            Log.record(TAG + ", 清空黑名单[" + uidDisplay + "]: " + detail + "，共" + accountItems + "项");
        }
        // 当前内存账号被清过：重读磁盘，避免任务线程/设置页继续用清空前的内存配置
        if (loadedAccountCleared && INSTANCE.isInit() && !StringUtil.isEmpty(loadedUserId)) {
            try {
                load(loadedUserId);
            } catch (Throwable t) {
                Log.printStackTrace(TAG, t);
            }
        }
        // 当前账号的内存标记同步去掉（与上面文件级处理保持一致）
        if (result.accountsChanged > 0) {
            try {
                io.github.stone.sesame.util.Status.clearBlackListInitFlags();
            } catch (Throwable t) {
                Log.printStackTrace(TAG, t);
            }
        }
        if (result.backupFailed > 0 || result.writeFailed > 0 || result.parseFailed > 0) {
            result.allSucceeded = false;
        }
        if (result.accountsChanged > 0 || !result.allSucceeded) {
            Log.record(TAG + ", 清空黑名单完成：账号" + result.accountsChanged + "个，清空" + result.clearedItems + "项"
                    + (result.backupFailed > 0 ? "，留底失败" + result.backupFailed + "个" : "")
                    + (result.writeFailed > 0 ? "，写入失败" + result.writeFailed + "个" : "")
                    + (result.parseFailed > 0 ? "，解析失败" + result.parseFailed + "个" : ""));
        }
        return result;
    }

    public static synchronized ConfigV2 load(String userId) {
        // ST 已取消“默认账号配置”。没有当前账号就不加载账号配置，绝不读写根目录默认文件。
        if (StringUtil.isEmpty(userId)) {
            Log.record(TAG + "#配置加载跳过：未指定账号");
            return INSTANCE;
        }
        migrateAllGoldenBeansConfigsIfNeeded();
        Log.i(TAG, "开始加载配置");
        String userName = "";
        File configV2File = null;
        boolean diskValid = false;
        try {
            configV2File = FileUtil.getConfigV2File(userId);
            UserEntity userEntity = UserIdMap.get(userId);
            if (userEntity == null) {
                userName = userId;
            } else {
                userName = userEntity.getShowName();
            }
            logProcess(TAG, "加载配置: " + (userName == null ? "" : userName));
            if (configV2File.exists()) {
                boolean loaded = false;
                try {
                    String originalJson = FileUtil.readFromFile(configV2File);
                    String goldenMigratedJson = migrateGoldenBeansJson(originalJson);
                    if (goldenMigratedJson != null && !goldenMigratedJson.equals(originalJson)) {
                        if (FileUtil.forceBackupConfigV2Rolling(userId)) {
                            if (FileUtil.write2File(goldenMigratedJson, configV2File)) {
                                originalJson = goldenMigratedJson;
                            }
                        } else {
                            Log.record("金豆配置迁移跳过[" + userName + "]#留底备份失败");
                        }
                    }
                    String json = migrateMiscJson(migrateFeatureJson(migrateFriendJson(originalJson)));
                    boolean migrated = json != null && !json.equals(originalJson);
                    if (json == null) {
                        json = originalJson;
                    }
                    // 先解析到独立对象，全部成功后再应用到 INSTANCE，避免解析失败把内存改一半。
                    ConfigV2 parsed = JsonUtil.copyMapper().readValue(json, ConfigV2.class);
                    INSTANCE.setModelFieldsMap(parsed.getModelFieldsMap());
                    loaded = true;
                    diskValid = true;
                    if (migrated) {
                        if (FileUtil.write2File(json, configV2File)) {
                            Log.record("配置迁移♻️已应用");
                        } else {
                            Log.error(TAG, "配置迁移写盘失败: " + userName);
                        }
                    }
                } catch (Throwable parseError) {
                    Log.printStackTrace(TAG, parseError);
                }
                if (!loaded) {
                    if (recoverFromTmp(configV2File, userName)) {
                        diskValid = true;
                        Log.record("配置文件损坏恢复♻️已从临时文件恢复: " + userName);
                    } else if (restoreFromBackup(userId, configV2File, userName)) {
                        diskValid = true;
                        Log.record("配置文件损坏恢复♻️已从备份恢复: " + userName);
                    } else {
                        // 没有 tmp、没有可用备份：先保留损坏文件，再初始化默认值，避免静默覆盖现场。
                        boolean preserved = false;
                        File corruptFile = new File(configV2File.getParentFile(),
                                configV2File.getName() + ".corrupt." + System.currentTimeMillis());
                        try {
                            preserved = configV2File.renameTo(corruptFile);
                        } catch (Throwable ignored) {
                        }
                        INSTANCE.setModelFieldsMap(null);
                        unload();
                        Log.error(TAG, "配置损坏且无可恢复备份: " + userName);
                        if (preserved) {
                            Log.system(TAG, "损坏配置已保留: " + corruptFile.getName());
                            if (FileUtil.write2File(INSTANCE.toSaveStr(), configV2File)) {
                                diskValid = true;
                            }
                        } else {
                            Log.system(TAG, "损坏配置保留失败，未覆盖磁盘原文件: " + configV2File.getPath());
                        }
                    }
                }
            } else {
                // 账号配置文件不存在：优先从崩溃残留 tmp / 滚动备份恢复；否则按代码字段默认值初始化新账号配置。
                if (recoverFromTmp(configV2File, userName)) {
                    diskValid = true;
                    Log.record("配置文件缺失恢复♻️已从临时文件恢复: " + userName);
                } else if (restoreFromBackup(userId, configV2File, userName)) {
                    diskValid = true;
                    Log.record("配置文件缺失恢复♻️已从备份恢复: " + userName);
                } else {
                    INSTANCE.setModelFieldsMap(null);
                    unload();
                    Log.i(TAG, "初始新配置: " + userName);
                    Log.system(TAG, "初始新配置: " + userName);
                    diskValid = FileUtil.write2File(INSTANCE.toSaveStr(), configV2File);
                }
            }
        } catch (Throwable t) {
            Log.printStackTrace(TAG, t);
            // 兜底：内存回退默认，不动磁盘。磁盘上的文件留给 tmp/备份恢复或用户排查。
            try {
                INSTANCE.setModelFieldsMap(null);
                unload();
            } catch (Throwable ignored) {
            }
            Log.error(TAG, "配置加载异常，内存使用默认值（未覆盖磁盘）: " + userName);
            diskValid = false;
        }
        // 全局开关统一存放在 config_common.json，不参与账号配置的加载与基线
        INSTANCE.setInit(true);
        // 仅在本次从有效配置（或刚成功初始化）加载时才做字段补全/格式化；
        // 加载失败时跳过，避免把损坏或未恢复的文件再写一次。
        if (diskValid && configV2File != null && configV2File.exists()) {
            try {
                String diskJson = FileUtil.readFromFile(configV2File);
                String merged = JsonUtil.mergeKeepingSourceKeys(diskJson, INSTANCE.toSaveStr());
                if (merged != null && !JsonUtil.isSameData(diskJson, merged)) {
                    Log.i(TAG, "补充新增字段并格式化配置: " + userName);
                    FileUtil.write2File(merged, configV2File);
                }
            } catch (Throwable t) {
                Log.printStackTrace(TAG, t);
            }
        }
        // 记录内存配置归属账号与同步文本基线，供 save() 的跨账号守卫与磁盘冲突合并使用
        loadedUserId = userId;
        lastSyncedText = configV2File != null && configV2File.exists() ? FileUtil.readFromFile(configV2File) : null;
        // ST 移植：加载前自动补全所有可进全局的字段键（防复发），再应用全局配置（账号跟随全局的字段用全局值覆盖）
        try {
            GlobalConfig.ensureAllFieldKeys();
            applyGlobalConfig(userId);
        } catch (Throwable t) {
            Log.printStackTrace(TAG, t);
        }
        // ST 移植：字段分组信息
        try {
            for (ModelConfig modelConfig : ModelTask.getModelConfigMap().values()) {
                FieldGroups.apply(modelConfig);
            }
        } catch (Throwable ignored) {
        }
        captureBaseline();
        Log.i(TAG, "加载配置结束");
        return INSTANCE;
    }

    /**
     * 全局配置页专用的内存加载。
     *
     * <p>ST 不再有“默认账号配置”，全局页也不需要根目录 config_v2.json：
     * 用字段定义初值建立渲染底，再套用 global_config.json 的全局值。</p>
     */
    public static synchronized ConfigV2 loadGlobal() {
        Log.i(TAG, "开始加载全局配置页");
        try {
            INSTANCE.setModelFieldsMap(null);
            INSTANCE.setInit(true);
            loadedUserId = "";
            lastSyncedText = null;
            GlobalConfig.ensureAllFieldKeys();
            applyGlobalConfig("");
            for (ModelConfig modelConfig : ModelTask.getModelConfigMap().values()) {
                FieldGroups.apply(modelConfig);
            }
            captureBaseline();
        } catch (Throwable t) {
            Log.printStackTrace(TAG, t);
        }
        Log.i(TAG, "加载全局配置页结束");
        return INSTANCE;
    }

    /** ST 移植：把全局配置应用到当前内存中的全部模块字段。 */
    public static void applyGlobalConfig(String userId) {
        try {
            // P0-B：全局配置导入/清空后，确保两个进程都按磁盘最新内容应用，不沿用旧缓存
            GlobalConfig.readFresh();
            int total = 0;
            for (java.util.Map.Entry<String, ModelFields> entry : INSTANCE.modelFieldsMap.entrySet()) {
                total += GlobalConfig.applyTo(entry.getValue(), userId == null ? "" : userId, entry.getKey());
            }
            Log.record(TAG + ", 全局配置应用: " + total + " 项 (uid=" + FileUtil.displayName(userId) + ")");
        } catch (Throwable t) {
            Log.printStackTrace(TAG, t);
        }
    }

    public static synchronized void unload() {
        for (ModelFields modelFields : INSTANCE.modelFieldsMap.values()) {
            for (ModelField<?> modelField : modelFields.values()) {
                if (modelField != null) {
                    modelField.reset();
                }
            }
        }
    }

    /**
     * 从崩溃残留的临时文件恢复配置。
     * write2File 先写 文件名.tmp.<pid>_<ts>_<counter> 再替换正式文件；
     * 若进程在替换前被杀，临时文件保留了用户上一次正要写入的最新完整配置。
     * 这是写入事务的善后，不是备份恢复，不会触碰 bak 目录。
     * 兼容旧版本留下的固定 文件名.tmp。
     *
     * @return true=已从临时文件恢复并写回正式文件
     */
    private static boolean recoverFromTmp(File configV2File, String userName) {
        if (configV2File == null || configV2File.getParentFile() == null) {
            return false;
        }
        final String legacyName = configV2File.getName() + ".tmp";
        final String tmpPrefix = legacyName + ".";
        File[] candidates = configV2File.getParentFile().listFiles((dir, name) ->
                name.startsWith(tmpPrefix) || name.equals(legacyName));
        if (candidates == null || candidates.length == 0) {
            return false;
        }
        // 按修改时间从新到旧，优先尝试最近一次写入留下的临时文件
        java.util.Arrays.sort(candidates, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        for (File tmpFile : candidates) {
            if (tmpFile == null || !tmpFile.isFile()) {
                continue;
            }
            try {
                String tmpJson = FileUtil.readFromFile(tmpFile);
                if (StringUtil.isEmpty(tmpJson)) {
                    continue;
                }
                String migrated = migrateMiscJson(migrateFeatureJson(migrateFriendJson(tmpJson)));
                if (migrated == null) {
                    migrated = tmpJson;
                }
                ConfigV2 parsed = JsonUtil.copyMapper().readValue(migrated, ConfigV2.class);
                INSTANCE.setModelFieldsMap(parsed.getModelFieldsMap());
                boolean success = FileUtil.write2File(migrated, configV2File);
                if (success) {
                    Log.i(TAG, "临时文件恢复成功: " + userName + "#临时文件: " + tmpFile.getName());
                    try {
                        tmpFile.delete();
                    } catch (Throwable ignored) {
                    }
                    return true;
                }
            } catch (Throwable t) {
                // 这份临时文件损坏：跳过并清理，继续找更旧的一份
                Log.printStackTrace(TAG, t);
                try {
                    tmpFile.delete();
                } catch (Throwable ignored) {
                }
            }
        }
        return false;
    }

    /**
     * 从滚动备份恢复账号配置（取该账号最新的一份备份）。
     * 仅当备份内容能完整解析进内存时才认为恢复成功并写回配置文件；解析失败自动尝试下一份。
     *
     * @return true=已恢复并写回磁盘
     */
    private static boolean restoreFromBackup(String userId, File configV2File, String userName) {
        try {
            for (int attempt = 0; attempt < 3; attempt++) {
                File backupFile = FileUtil.findLatestBackupFile(userId);
                if (backupFile == null || !backupFile.exists()) {
                    return false;
                }
                String backupJson = FileUtil.readFromFile(backupFile);
                if (StringUtil.isEmpty(backupJson)) {
                    Log.i(TAG, "备份内容为空，跳过: " + backupFile.getName());
                    return false;
                }
                try {
                    // 先解析到独立对象，避免备份内容损坏时污染内存
                    ConfigV2 parsed = JsonUtil.copyMapper().readValue(backupJson, ConfigV2.class);
                    INSTANCE.setModelFieldsMap(parsed.getModelFieldsMap());
                    boolean success = FileUtil.write2File(backupJson, configV2File);
                    Log.i(TAG, "备份恢复成功: " + userName + "#备份文件: " + backupFile.getName());
                    return success;
                } catch (Throwable parseError) {
                    // 最新备份也损坏：删掉它让下次循环取到上一份备份
                    Log.printStackTrace(TAG, parseError);
                    Log.error(TAG, "备份损坏，尝试上一份: " + backupFile.getName());
                    backupFile.delete();
                }
            }
        } catch (Throwable t) {
            Log.printStackTrace(TAG, t);
        }
        return false;
    }

    public String toSaveStr() {
        return JsonUtil.toFormatJsonString(this);
    }

    /** 当前内存配置是否全部为默认值。 */
    private static boolean isAllDefaults() {
        for (ModelFields modelFields : INSTANCE.modelFieldsMap.values()) {
            for (ModelField<?> field : modelFields.values()) {
                if (field != null && !field.isDefault()) {
                    return false;
                }
            }
        }
        return true;
    }

    /**
     * 值的稳定文本形式：集合/映射先排序再拼接，避免顺序抖动把「没改」误判成「本进程改过」
     */
    private static String stableValueText(Object value) {
        if (value instanceof List) {
            // List 的顺序就是值本身，不能排序
            return String.valueOf(value);
        }
        if (value instanceof java.util.Collection) {
            java.util.List<String> parts = new ArrayList<>();
            for (Object item : (java.util.Collection<?>) value) {
                parts.add(String.valueOf(item));
            }
            java.util.Collections.sort(parts);
            return parts.toString();
        }
        if (value instanceof Map) {
            java.util.List<String> parts = new ArrayList<>();
            for (Map.Entry<?, ?> entry : ((Map<?, ?>) value).entrySet()) {
                parts.add(entry.getKey() + "=" + entry.getValue());
            }
            java.util.Collections.sort(parts);
            return parts.toString();
        }
        return String.valueOf(value);
    }

    /** 记录当前各字段的值快照，用于之后判断"本进程改过哪些字段" */
    private static void captureBaseline() {
        Map<String, String> baseline = new HashMap<>();
        for (Map.Entry<String, ModelFields> modelEntry : INSTANCE.modelFieldsMap.entrySet()) {
            for (ModelField<?> field : modelEntry.getValue().values()) {
                if (field != null && field.getCode() != null) {
                    baseline.put(fieldKey(modelEntry.getKey(), field.getCode()), stableValueText(field.getValue()));
                }
            }
        }
        valueBaseline.clear();
        valueBaseline.putAll(baseline);
    }

    /**
     * 收集本进程相对上次同步改过的字段（key = {@code modelCode|fieldCode}）。
     * 没有基线的字段一律不算本进程改动——宁可少合并，也不拿旧值覆盖新值。
     */
    private static Map<String, Object> collectChangedFields() {
        Map<String, Object> changed = new LinkedHashMap<>();
        for (Map.Entry<String, ModelFields> modelEntry : INSTANCE.modelFieldsMap.entrySet()) {
            for (ModelField<?> field : modelEntry.getValue().values()) {
                if (field == null || field.getCode() == null) {
                    continue;
                }
                String key = fieldKey(modelEntry.getKey(), field.getCode());
                String baseline = valueBaseline.get(key);
                if (baseline == null || baseline.equals(stableValueText(field.getValue()))) {
                    continue;
                }
                changed.put(key, copyFieldValue(field.getValue()));
            }
        }
        return changed;
    }

    /**
     * 落盘前把「磁盘上更新的内容」和「本进程自己的改动」合到一起：
     * 磁盘被别的进程改过时先重载，再把本进程改过的字段压回去，两边都不会丢。
     *
     * @return true 表示本进程没有可写内容（已采纳磁盘上的更新），调用方应跳过本次写入
     */
    private static boolean mergeDiskChanges(String userId) {
        try {
            if (StringUtil.isEmpty(userId)) {
                return false;
            }
            File configV2File = FileUtil.getConfigV2File(userId);
            if (!configV2File.exists() || lastSyncedText == null) {
                return false;
            }
            String disk = FileUtil.readFromFile(configV2File);
            if (disk == null || disk.equals(lastSyncedText)) {
                return false;
            }
            Map<String, Object> changed = collectChangedFields();
            // 先重载，让本进程也看到别的进程刚写入的内容
            JsonUtil.copyMapper().readerForUpdating(INSTANCE).readValue(disk);
            if (changed.isEmpty()) {
                // 本进程没有改动：直接采纳磁盘更新。
                lastSyncedText = disk;
                captureBaseline();
                Log.record("配置已被其他进程更新，本进程无改动，已重载并跳过写入");
                return true;
            }
            for (Map.Entry<String, Object> entry : changed.entrySet()) {
                int separator = entry.getKey().indexOf('|');
                ModelFields modelFields = INSTANCE.modelFieldsMap.get(entry.getKey().substring(0, separator));
                ModelField<?> field = modelFields == null ? null : modelFields.get(entry.getKey().substring(separator + 1));
                if (field != null) {
                    field.setObjectValue(entry.getValue());
                }
            }
            Log.record("配置已被其他进程更新，已合并本进程改动后再保存");
        } catch (Throwable t) {
            Log.printStackTrace(TAG, t);
        }
        return false;
    }

    private static String fieldKey(String modelCode, String fieldCode) {
        return modelCode + "|" + fieldCode;
    }

    /** 字段值的浅拷贝：集合/Map/KVNode 复制一份，避免重载时被就地改掉；其余按不可变类型处理 */
    private static Object copyFieldValue(Object value) {
        if (value instanceof Set) {
            return new LinkedHashSet<>((Set<?>) value);
        }
        if (value instanceof Map) {
            return new LinkedHashMap<>((Map<?, ?>) value);
        }
        if (value instanceof List) {
            return new ArrayList<>((List<?>) value);
        }
        if (value instanceof KVNode) {
            KVNode<?, ?> node = (KVNode<?, ?>) value;
            return new KVNode<>(node.getKey(), node.getValue());
        }
        return value;
    }


    /**
     * v21242（T-17）：首次加载前一次性迁移所有账号的金豆配置。
     * 每个账号先做滚动备份，再把农场/会员的 15 个金豆字段迁到 GoldenBeansModule，
     * 最后删除旧 goldenbeans 残留组。迁移可重复执行，旧字段/旧组已不存在时不做任何改动。
     */
    private static synchronized void migrateAllGoldenBeansConfigsIfNeeded() {
        if (goldenBeansAllAccountsScanDone) {
            return;
        }
        goldenBeansAllAccountsScanDone = true;
        try {
            File root = FileUtil.CONFIG_DIRECTORY_FILE;
            File[] dirs = root == null ? null : root.listFiles();
            if (dirs == null) {
                return;
            }
            int migratedAccounts = 0;
            for (File dir : dirs) {
                if (dir == null || !dir.isDirectory()) {
                    continue;
                }
                File configFile = new File(dir, "config_v2.json");
                if (!configFile.isFile()) {
                    continue;
                }
                String original = FileUtil.readFromFile(configFile);
                String migrated = migrateGoldenBeansJson(original);
                if (migrated == null || migrated.equals(original)) {
                    continue;
                }
                String uid = dir.getName();
                if (!FileUtil.forceBackupConfigV2Rolling(uid)) {
                    Log.record("金豆配置迁移跳过[" + uid + "]#留底备份失败");
                    continue;
                }
                if (FileUtil.write2File(migrated, configFile)) {
                    migratedAccounts++;
                    Log.record("金豆配置迁移♻️[" + uid + "]15 个字段和入口开关迁到独立模块，旧 goldenbeans 已删除");
                } else {
                    Log.error(TAG, "金豆配置迁移写盘失败: " + uid);
                }
            }
            if (migratedAccounts > 0) {
                Log.record("金豆配置迁移♻️完成账号数=" + migratedAccounts);
            }
        } catch (Throwable t) {
            Log.printStackTrace(TAG, t);
        }
    }

    /**
     * 账号配置原始 JSON 的金豆迁移：只搬现有值，不启用旧 goldenbeans 残组；
     * 新模块字段已存在时不覆盖，旧 goldenbeans 组无论如何都删除。
     */
    private static String migrateGoldenBeansJson(String json) {
        if (json == null || json.isEmpty()) {
            return json;
        }
        if (!json.contains("\"goldenbeans\"") && !json.contains("\"AntOrchard\"")
                && !json.contains("\"AntMember\"") && !json.contains("\"GoldenBeansModule\"")) {
            return json;
        }
        try {
            java.util.Map<String, Object> root = JsonUtil.parseObject(json,
                    new com.fasterxml.jackson.core.type.TypeReference<java.util.Map<String, Object>>() {});
            if (root == null) {
                return json;
            }
            Object mfmObj = root.get("modelFieldsMap");
            if (!(mfmObj instanceof java.util.Map)) {
                return json;
            }
            @SuppressWarnings("unchecked")
            java.util.Map<String, Object> map = (java.util.Map<String, Object>) mfmObj;
            java.util.Map<String, Object> orchard = asStringMap(map.get("AntOrchard"));
            java.util.Map<String, Object> member = asStringMap(map.get("AntMember"));
            java.util.Map<String, Object> target = asStringMap(map.get(GOLDEN_BEANS_MODEL));
            if (target == null) {
                target = new LinkedHashMap<>();
            }
            boolean changed = false;
            if (orchard != null) {
                for (String field : GOLDEN_BEANS_ORCHARD_FIELDS) {
                    if (orchard.containsKey(field)) {
                        Object value = orchard.remove(field);
                        if (value != null && !target.containsKey(field)) {
                            target.put(field, value);
                        }
                        changed = true;
                    }
                }
            }
            if (member != null) {
                for (String field : GOLDEN_BEANS_MEMBER_FIELDS) {
                    if (member.containsKey(field)) {
                        Object value = member.remove(field);
                        if (value != null && !target.containsKey(field)) {
                            target.put(field, value);
                        }
                        changed = true;
                    }
                }
            }
            if (!target.containsKey("enable")) {
                Object oldEnable = orchard == null ? null : orchard.get("enable");
                if (oldEnable == null && member != null) {
                    oldEnable = member.get("enable");
                }
                if (oldEnable instanceof java.util.Map) {
                    @SuppressWarnings("unchecked")
                    java.util.Map<String, Object> old = (java.util.Map<String, Object>) oldEnable;
                    java.util.Map<String, Object> enable = new LinkedHashMap<>();
                    enable.put("value", old.get("value"));
                    enable.put("default", false);
                    target.put("enable", enable);
                    changed = true;
                }
            }
            if (map.remove("goldenbeans") != null) {
                changed = true;
            }
            if (!changed) {
                return json;
            }
            if (!target.isEmpty()) {
                map.put(GOLDEN_BEANS_MODEL, target);
            }
            return JsonUtil.toFormatJsonString(root);
        } catch (Throwable t) {
            Log.printStackTrace(TAG, t);
            return json;
        }
    }

    @SuppressWarnings("unchecked")
    private static java.util.Map<String, Object> asStringMap(Object value) {
        return value instanceof java.util.Map ? (java.util.Map<String, Object>) value : null;
    }

    /** v20803：把好友三个模型（清理/单向/自动加）的配置合并进 FriendModel，保留用户原值 */
    private static String migrateFriendJson(String json) {
        try {
            if (json == null || json.isEmpty()) {
                return json;
            }
            if (!json.contains("FriendCleanupModel") && !json.contains("FriendManageModel")
                    && !json.contains("FriendAddModel")) {
                return json;
            }
            java.util.Map<String, Object> root = JsonUtil.parseObject(json,
                    new com.fasterxml.jackson.core.type.TypeReference<java.util.Map<String, Object>>() {});
            if (root == null) {
                return json;
            }
            Object mfmObj = root.get("modelFieldsMap");
            if (!(mfmObj instanceof java.util.Map)) {
                return json;
            }
            @SuppressWarnings("unchecked")
            java.util.Map<String, Object> map = (java.util.Map<String, Object>) mfmObj;
            if (map.containsKey("FriendModel")) {
                return json;
            }
            java.util.Map<String, Object> merged = new java.util.LinkedHashMap<>();
            Object cleanupObj = map.get("FriendCleanupModel");
            if (cleanupObj instanceof java.util.Map) {
                @SuppressWarnings("unchecked")
                java.util.Map<String, Object> cleanup = (java.util.Map<String, Object>) cleanupObj;
                merged.putAll(cleanup);
            }
            Object manageObj = map.get("FriendManageModel");
            if (manageObj instanceof java.util.Map) {
                @SuppressWarnings("unchecked")
                java.util.Map<String, Object> manage = (java.util.Map<String, Object>) manageObj;
                for (java.util.Map.Entry<String, Object> e : manage.entrySet()) {
                    String k = e.getKey();
                    String nk = "enable".equals(k) ? "manageEnable" : k;
                    merged.put(nk, e.getValue());
                }
            }
            Object addObj = map.get("FriendAddModel");
            if (addObj instanceof java.util.Map) {
                @SuppressWarnings("unchecked")
                java.util.Map<String, Object> add = (java.util.Map<String, Object>) addObj;
                for (java.util.Map.Entry<String, Object> e : add.entrySet()) {
                    String k = e.getKey();
                    String nk;
                    if ("enable".equals(k)) {
                        nk = "addEnable";
                    } else if ("preview".equals(k)) {
                        nk = "addPreview";
                    } else if ("sourcePk".equals(k)) {
                        nk = "addSourcePk";
                    } else if ("sourcePvp".equals(k)) {
                        nk = "addSourcePvp";
                    } else if ("sourceFish".equals(k)) {
                        nk = "addSourceFish";
                    } else if ("startHour".equals(k)) {
                        nk = "addStartHour";
                    } else if ("failPauseMin".equals(k)) {
                        nk = "addFailPauseMin";
                    } else if ("maxFailPerDay".equals(k)) {
                        nk = "addMaxFailPerDay";
                    } else {
                        nk = k;
                    }
                    merged.put(nk, e.getValue());
                }
            }
            if (merged.isEmpty()) {
                return json;
            }
            map.put("FriendModel", merged);
            map.remove("FriendCleanupModel");
            map.remove("FriendManageModel");
            map.remove("FriendAddModel");
            return JsonUtil.toJsonString(root);
        } catch (Throwable t) {
            Log.printStackTrace(TAG, t);
            return json;
        }
    }

    /** v20804：把 love 移植时新建的独立模型配置，并入宿主模型（AntSports / AntMember / OtherTask） */
    private static String migrateFeatureJson(String json) {
        try {
            if (json == null || json.isEmpty()) {
                return json;
            }
            String[] olds = {"SesameSportsModel", "SesameDogModel", "DailyCashModel", "DayDaySaveModel",
                    "LuckCardModel", "VideoRewardsModel", "AntAnimalGuessModel",
                    "LocalThemeModel"};
            boolean any = false;
            for (String o : olds) {
                if (json.contains("\"" + o + "\"")) {
                    any = true;
                    break;
                }
            }
            if (!any) {
                return json;
            }
            java.util.Map<String, Object> root = JsonUtil.parseObject(json,
                    new com.fasterxml.jackson.core.type.TypeReference<java.util.Map<String, Object>>() {});
            if (root == null) {
                return json;
            }
            Object mfmObj = root.get("modelFieldsMap");
            if (!(mfmObj instanceof java.util.Map)) {
                return json;
            }
            @SuppressWarnings("unchecked")
            java.util.Map<String, Object> map = (java.util.Map<String, Object>) mfmObj;
            moveFields(map, "SesameSportsModel", "AntSports", new String[][]{
                    {"enable", "sportsPlayEnable"}, {"preview", "sportsPlayPreview"},
                    {"autoSupplyPoints", "sportsPlaySupply"}, {"autoDoTasks", "sportsPlayTasks"},
                    {"autoClaimTaskReward", "sportsPlayClaim"}, {"autoSwitchRecord", "sportsPlaySwitchCity"},
                    {"maxForwardPerRun", "sportsPlayMaxForward"}, {"maxTaskPerRun", "sportsPlayMaxTask"}});
            moveFields(map, "SesameDogModel", "AntSports", new String[][]{
                    {"enable", "dogEnable"}, {"preview", "dogPreview"},
                    {"autoDoTask", "dogDoTask"}, {"autoSwitchCity", "dogSwitchCity"},
                    {"maxForwardPerCity", "dogMaxForward"}});
            moveFields(map, "DailyCashModel", "AntMember", new String[][]{
                    {"enable", "dailyCashEnable"}, {"preview", "dailyCashPreview"}});
            moveFields(map, "DayDaySaveModel", "AntMember", new String[][]{
                    {"enable", "dayDaySaveEnable"}, {"preview", "dayDaySavePreview"}});
            moveFields(map, "LuckCardModel", "AntMember", new String[][]{
                    {"enable", "luckCardEnable"}});
            moveFields(map, "VideoRewardsModel", "AntMember", new String[][]{
                    {"enable", "videoEnable"}, {"preview", "videoPreview"},
                    {"minPlaybackSeconds", "videoMinSeconds"}, {"intervalHours", "videoIntervalHours"}});
            moveFields(map, "AntAnimalGuessModel", "AntMember", new String[][]{
                    {"enable", "animalEnable"}, {"preview", "animalPreview"}});
            moveFields(map, "LocalThemeModel", "OtherTask", new String[][]{
                    {"enable", "localThemeEnable"}, {"themeName", "localThemeName"}});
            // 2026-12-11：love 玩法从「会员」迁到「其他任务」（字段 code 不变，只换宿主模块）
            moveFieldsKeepHost(map, "AntMember", "OtherTask", new String[][]{
                    {"dailyCashEnable", "dailyCashEnable"}, {"dailyCashCheckIn", "dailyCashCheckIn"},
                    {"dailyCashReceive", "dailyCashReceive"}, {"dailyCashIntervalHours", "dailyCashIntervalHours"},
                    {"dayDaySaveEnable", "dayDaySaveEnable"}, {"dayDaySaveCheckIn", "dayDaySaveCheckIn"},
                    {"dayDaySaveIntervalHours", "dayDaySaveIntervalHours"},
                    {"luckCardEnable", "luckCardEnable"}, {"luckCardInspect", "luckCardInspect"},
                    {"luckCardIntervalHours", "luckCardIntervalHours"},
                    {"videoEnable", "videoEnable"}, {"videoMinSeconds", "videoMinSeconds"},
                    {"videoIntervalHours", "videoIntervalHours"}, {"videoReserve", "videoReserve"},
                    {"animalEnable", "animalEnable"}, {"animalGuess", "animalGuess"},
                    {"signinCalendar", "signinCalendar"}});
            return JsonUtil.toJsonString(root);
        } catch (Throwable t) {
            Log.printStackTrace(TAG, t);
            return json;
        }
    }

    @SuppressWarnings("unchecked")
    private static void moveFields(java.util.Map<String, Object> map, String oldModel, String hostModel,
                                   String[][] mapping) {
        Object oldObj = map.get(oldModel);
        if (!(oldObj instanceof java.util.Map)) {
            return;
        }
        java.util.Map<String, Object> oldFields = (java.util.Map<String, Object>) oldObj;
        Object hostObj = map.get(hostModel);
        java.util.Map<String, Object> host = hostObj instanceof java.util.Map
                ? (java.util.Map<String, Object>) hostObj : new java.util.LinkedHashMap<>();
        for (String[] pair : mapping) {
            Object v = oldFields.get(pair[0]);
            if (v != null && !host.containsKey(pair[1])) {
                host.put(pair[1], v);
            }
        }
        map.put(hostModel, host);
        map.remove(oldModel);
    }

    /** 与 {@link #moveFields} 相同，但保留旧模型（仅把这几个字段复制过去，旧模型其它字段不动） */
    @SuppressWarnings("unchecked")
    private static void moveFieldsKeepHost(java.util.Map<String, Object> map, String oldModel, String hostModel,
                                           String[][] mapping) {
        Object oldObj = map.get(oldModel);
        if (!(oldObj instanceof java.util.Map)) {
            return;
        }
        java.util.Map<String, Object> oldFields = (java.util.Map<String, Object>) oldObj;
        Object hostObj = map.get(hostModel);
        java.util.Map<String, Object> host = hostObj instanceof java.util.Map
                ? (java.util.Map<String, Object>) hostObj : new java.util.LinkedHashMap<>();
        for (String[] pair : mapping) {
            Object v = oldFields.get(pair[0]);
            if (v != null && !host.containsKey(pair[1])) {
                host.put(pair[1], v);
            }
        }
        map.put(hostModel, host);
    }

    /** v20805：庄园「大厨任务 | 推荐黑名单」在 GR2.0.4 里字段 code 是空串，修正为 AutoAntFarmChickenChefTaskList，旧值迁移过来 */
    private static String migrateMiscJson(String json) {
        try {
            if (json == null || json.isEmpty()) {
                return json;
            }
            // v21179（P4）：旧布尔开关「施肥合并（施肥219保底204）」迁移为「常规施肥方式」选择项
            if (json.contains("\"orchardBreakthrough219\"")) {
                json = migrateOrchardSpreadMode(json);
            }
            if (!json.contains("\"AntFarm\"")) {
                return json;
            }
            java.util.Map<String, Object> root = JsonUtil.parseObject(json,
                    new com.fasterxml.jackson.core.type.TypeReference<java.util.Map<String, Object>>() {});
            if (root == null) {
                return json;
            }
            Object mfmObj = root.get("modelFieldsMap");
            if (!(mfmObj instanceof java.util.Map)) {
                return json;
            }
            @SuppressWarnings("unchecked")
            java.util.Map<String, Object> map = (java.util.Map<String, Object>) mfmObj;
            Object farmObj = map.get("AntFarm");
            if (!(farmObj instanceof java.util.Map)) {
                return json;
            }
            @SuppressWarnings("unchecked")
            java.util.Map<String, Object> farm = (java.util.Map<String, Object>) farmObj;
            Object emptyKey = farm.remove("");
            if (emptyKey == null) {
                return json;
            }
            if (!farm.containsKey("AutoAntFarmChickenChefTaskList")) {
                farm.put("AutoAntFarmChickenChefTaskList", emptyKey);
            }
            return JsonUtil.toJsonString(root);
        } catch (Throwable t) {
            Log.printStackTrace(TAG, t);
            return json;
        }
    }

    /**
     * v21179：旧字段 orchardBreakthrough219（布尔：施肥合并219保底204）迁移为 spreadMode（Choice：0设置值/1常规200/2超额204/3超额219）。
     * 旧值 true 且未设置过 spreadMode 时写成 3（超额219），旧键移除。
     */
    private static String migrateOrchardSpreadMode(String json) {
        try {
            java.util.Map<String, Object> root = JsonUtil.parseObject(json,
                    new com.fasterxml.jackson.core.type.TypeReference<java.util.Map<String, Object>>() {});
            if (root == null) {
                return json;
            }
            Object mfmObj = root.get("modelFieldsMap");
            if (!(mfmObj instanceof java.util.Map)) {
                return json;
            }
            @SuppressWarnings("unchecked")
            java.util.Map<String, Object> map = (java.util.Map<String, Object>) mfmObj;
            Object orchardObj = map.get("AntOrchard");
            if (!(orchardObj instanceof java.util.Map)) {
                return json;
            }
            @SuppressWarnings("unchecked")
            java.util.Map<String, Object> orchard = (java.util.Map<String, Object>) orchardObj;
            Object old = orchard.remove("orchardBreakthrough219");
            if (old == null) {
                return json;
            }
            // 字段在磁盘上的结构是 {"value":..., "default":...}，旧布尔值取内层 value
            Object oldValue = old;
            if (old instanceof java.util.Map) {
                oldValue = ((java.util.Map<?, ?>) old).get("value");
            }
            if (!orchard.containsKey("spreadMode") && Boolean.TRUE.equals(oldValue)) {
                java.util.Map<String, Object> mode = new java.util.LinkedHashMap<>();
                mode.put("value", 3);
                mode.put("default", false);
                orchard.put("spreadMode", mode);
            }
            return JsonUtil.toJsonString(root);
        } catch (Throwable t) {
            Log.printStackTrace(TAG, t);
            return json;
        }
    }
}
