package io.github.stone.sesame.util;

import static io.github.stone.sesame.util.idMap.UserIdMap.getShowName;
import android.os.Build;
import android.os.Environment;
import io.github.stone.sesame.hook.Toast;
import io.github.stone.sesame.data.SettingsStore;
import java.io.*;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;

public class FileUtil {
    private static final String TAG = FileUtil.class.getSimpleName();
    //路径
    // 数据目录名由 Gradle flavor 决定：ST 正式包 = Sesame-ST，STT 测试包 = Sesame-STT。
    // 以前写死 "Sesame-ST"，导致测试包和正式包共用同一份数据，测 STT 会直接改 ST 的真实配置。
    public static final String CONFIG_DIRECTORY_NAME = io.github.stone.sesame.BuildConfig.CONFIG_DIR_NAME;
    public static final File MAIN_DIRECTORY_FILE = getMainDirectoryFile();
    public static final File CONFIG_DIRECTORY_FILE = getConfigDirectoryFile();
    public static final File LOG_DIRECTORY_FILE = getLogDirectoryFile();
    private static File cityCodeFile;
    private static File wuaFile;
    
    // 备份相关配置（可根据需求调整n值，比如n=3则A/B/C循环）
    private static int BACKUP_MAX_COUNT = 5; // 配置读取失败时的默认值
    private static final String BACKUP_DIR_NAME = "bak"; // 备份子目录名
    public static final String BACKUP_FILE_PREFIX = "config_v2_";
    public static final String BACKUP_FILE_EXT = ".json";
    /** write2File 临时文件名的进程内自增计数器，配合 PID/时间戳保证唯一。 */
    private static final AtomicInteger TMP_FILE_COUNTER = new AtomicInteger(0);
    
    /**
     * 从 BaseModel 动态读取备份保留份数（核心修改）
     *
     * @return 配置中的备份份数，失败则返回默认值5
     */
    public static int getBackupMaxCountFromConfig() {
        try {
            //获取 BaseModel 实例（注意：原代码bakupConfigDays有拼写错误，建议修正为backupConfigDays）
            Integer configCount = SettingsStore.backupConfigDays.getValue();
            
            //校验配置值有效性（非正数则用默认值）
            if (configCount != null && configCount > 0) {
                // 限制最大备份数量，防止配置错误导致问题
                int maxLimit = 26; // A-Z最多26个
                return Math.min(configCount, maxLimit);
            } else {
                Log.error("BaseModel中备份份数配置无效（值：" + configCount + "），使用默认值" + 5);
                return 5;
            }
        } catch (Exception e) {
            // 捕获所有异常（BaseModel实例获取失败/方法调用失败等）
            Log.error("读取BaseModel备份配置失败，使用默认值" + 5);
            Log.printStackTrace("FileUtil.getBackupMaxCountFromConfig", e);
            return 5;
        }
    }
    
    /**
     * 获取备份根目录（sesame/bak）
     */
    public static File getBackupDirectoryFile() {
        File mainDir = getMainDirectoryFile();
        File backupDir = new File(mainDir, BACKUP_DIR_NAME);
        if (!backupDir.exists()) {
            backupDir.mkdirs(); // 不存在则创建
        }
        return backupDir;
    }
    
    /**
     * 生成备份文件的后缀（A/B/C...）
     *
     * @param index 索引（0=A,1=B,2=C...）
     */
    public static String getBackupSuffix(int index) {
        return String.valueOf((char) ('A' + index));
    }
    
    /**
     * 检查指定用户当天是否已备份过config_v2
     *
     * @param userId 用户ID（空则为默认用户）
     */
    public static boolean isConfigV2BackedUpTodayForUser(String userId) {
        String safeUserId = StringUtil.isEmpty(userId) ? "default" : userId;
        File backupDir = getBackupDirectoryFile();
        int maxCount = getBackupMaxCountFromConfig(); // 动态获取份数
        
        // 遍历所有可能的备份后缀（A/B/C...）
        for (int i = 0; i < maxCount; i++) {
            String suffix = getBackupSuffix(i);
            File backupFile = new File(backupDir, BACKUP_FILE_PREFIX + safeUserId + "_" + suffix + BACKUP_FILE_EXT);
            if (backupFile.exists() && isFileModifiedToday(backupFile)) {
                return true; // 当天已有备份
            }
        }
        return false;
    }
    
    /**
     * 判断文件是否为当天修改（复用项目日志工具的日期格式化）
     */
    private static boolean isFileModifiedToday(File file) {
        long fileLastModified = file.lastModified();
        // 防护：文件不存在/无修改时间
        if (fileLastModified == 0L) {
            return false;
        }
        // 复用 Log 类的线程安全日期格式化器
        SimpleDateFormat dateFormat = Log.DATE_FORMAT_THREAD_LOCAL.get();
        if (dateFormat == null) {
            dateFormat = new SimpleDateFormat("yyyy-MM-dd", Locale.getDefault());
        }
        // 格式化文件修改日期和当前日期
        String fileDate = dateFormat.format(new Date(fileLastModified));
        String todayDate = dateFormat.format(new Date());
        // 对比日期字符串
        return fileDate.equals(todayDate);
    }
    
    /**
     * 找到指定用户下「下一个要使用的备份文件」（按A→B→C顺序，循环覆盖）
     * 核心修改：不再找最早修改的文件，而是按后缀顺序分配
     *
     * @param userId 用户ID（空则为默认用户）
     */
    private static File findNextBackupFileForUser(String userId) {
        String safeUserId = StringUtil.isEmpty(userId) ? "default" : userId;
        File backupDir = getBackupDirectoryFile();
        int maxCount = getBackupMaxCountFromConfig(); // 动态获取份数
        
        // 步骤1：遍历所有后缀（A→B→C），找到第一个「不存在」的文件
        for (int i = 0; i < maxCount; i++) {
            String suffix = getBackupSuffix(i);
            File file = new File(backupDir, BACKUP_FILE_PREFIX + safeUserId + "_" + suffix + BACKUP_FILE_EXT);
            if (!file.exists()) {
                return file; // 找到未使用的后缀，返回该文件
            }
        }
        
        // 步骤2：所有后缀都已使用，找到「修改时间最早」的后缀文件（循环覆盖）
        // （注：这里保留时间排序是为了循环时覆盖最早的，保证A→B→C→A的逻辑）
        File oldestFile = null;
        long oldestTime = Long.MAX_VALUE;
        for (int i = 0; i < maxCount; i++) {
            String suffix = getBackupSuffix(i);
            File file = new File(backupDir, BACKUP_FILE_PREFIX + safeUserId + "_" + suffix + BACKUP_FILE_EXT);
            long fileTime = file.lastModified();
            if (fileTime < oldestTime) {
                oldestTime = fileTime;
                oldestFile = file;
            }
        }
        
        // 兜底：理论上不会为空，因为步骤1已确认所有文件都存在
        return oldestFile != null ? oldestFile : new File(backupDir, BACKUP_FILE_PREFIX + safeUserId + "_A" + BACKUP_FILE_EXT);
    }
    
    /**
     * 执行用户config_v2的n天滚动备份（每日一次，按A→B→C顺序循环）
     *
     * @param userId 用户ID（空则为默认用户）
     */
    public static void backupConfigV2WithRolling(String userId) {
        if (StringUtil.isEmpty(userId)) {
            Log.error("备份跳过：未指定账号");
            return;
        }
        BACKUP_MAX_COUNT = getBackupMaxCountFromConfig();
        // 1. 校验：当天已备份则跳过
        if (isConfigV2BackedUpTodayForUser(userId)) {
            Log.record("FileUtil, #用户[" + (StringUtil.isEmpty(userId) ? "default" : FileUtil.displayName(userId)) + "]当天已备份，跳过");
            return;
        }
        
        // 2. 获取原配置文件
        File originalFile = getConfigV2File(userId);
        if (!originalFile.exists()) {
            Log.error("原配置文件不存在，跳过备份: " + originalFile.getPath());
            return;
        }
        
        // 3. 找到该用户下一个要使用的备份文件（按A→B→C顺序）
        File targetFile = findNextBackupFileForUser(userId); // 替换为新的方法
        
        // 5. 执行备份（覆盖目标文件）
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Files.copy(originalFile.toPath(), targetFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
            Log.system("FileUtil", "备份成功🔄配置覆盖滚动" + BACKUP_MAX_COUNT + "次循环#用户:" + (StringUtil.isEmpty(userId) ? "default" : getShowName(getShowName(userId))) + "#备份文件:" + getBackupDirectoryFile().getPath() + "/" + targetFile.getName());
        } catch (IOException e) {
            Log.printStackTrace(FileUtil.class.getSimpleName(), e);
            Log.error("备份失败|用户: " + (StringUtil.isEmpty(userId) ? "default" : userId) + "|原因: " + e.getMessage());
        }
    }
    
    /**
     * v21173 P5-1：强制为指定账号滚动备份一份当前 config_v2.json（不受“当天已备份”限制）。
     * 用于清空黑名单前留底：复用现有 A→B→C 滚动槽位，不新增备份文件类型。
     *
     * @return true=备份文件写入成功
     */
    public static boolean forceBackupConfigV2Rolling(String userId) {
        if (StringUtil.isEmpty(userId)) {
            return false;
        }
        try {
            BACKUP_MAX_COUNT = getBackupMaxCountFromConfig();
            File originalFile = getConfigV2File(userId);
            if (!originalFile.exists()) {
                return false;
            }
            File targetFile = findNextBackupFileForUser(userId);
            boolean copied = false;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                try {
                    Files.copy(originalFile.toPath(), targetFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
                    copied = targetFile.exists() && targetFile.length() > 0;
                } catch (Throwable ignored) {
                    copied = false;
                }
            }
            if (!copied) {
                String json = readFromFile(originalFile);
                if (StringUtil.isEmpty(json) || !write2File(json, targetFile)) {
                    return false;
                }
            }
            Log.system("FileUtil", "留底备份🔄配置覆盖滚动" + BACKUP_MAX_COUNT + "次循环#用户:" + displayName(userId) + "#备份文件:" + getBackupDirectoryFile().getPath() + "/" + targetFile.getName());
            return targetFile.exists();
        } catch (Throwable t) {
            Log.printStackTrace(FileUtil.class.getSimpleName(), t);
            Log.error("留底备份失败|用户: " + userId + "|原因: " + t.getMessage());
            return false;
        }
    }

    /**
     * 查找最新的备份文件
     * @param userId 用户ID
     * @return 最新的备份文件
     */
    public static File findLatestBackupFile(String userId) {
        String safeUserId = StringUtil.isEmpty(userId) ? "default" : userId;
        File backupDir = getBackupDirectoryFile();
        int maxCount = getBackupMaxCountFromConfig();
        
        File latestFile = null;
        long latestTime = 0;
        
        for (int i = 0; i < maxCount; i++) {
            String suffix = getBackupSuffix(i);
            File file = new File(backupDir, BACKUP_FILE_PREFIX + safeUserId + "_" + suffix + BACKUP_FILE_EXT);
            if (file.exists()) {
                long fileTime = file.lastModified();
                if (fileTime > latestTime) {
                    latestTime = fileTime;
                    latestFile = file;
                }
            }
        }
        
        return latestFile;
    }
    
    @SuppressWarnings("deprecation")
    private static File getMainDirectoryFile() {
        String storageDirStr = Environment.getExternalStorageDirectory() + File.separator + "Android" + File.separator + "media" + File.separator + ClassUtil.PACKAGE_NAME;
        File storageDir = new File(storageDirStr);
        File mainDir = new File(storageDir, CONFIG_DIRECTORY_NAME);
        if (mainDir.exists()) {
            if (mainDir.isFile()) {
                mainDir.delete();
                mainDir.mkdirs();
            }
        }
        else {
            mainDir.mkdirs();
        }
        return mainDir;
    }
    
    private static File getLogDirectoryFile() {
        File logDir = new File(MAIN_DIRECTORY_FILE, "log");
        if (logDir.exists()) {
            if (logDir.isFile()) {
                logDir.delete();
                logDir.mkdirs();
            }
        }
        else {
            logDir.mkdirs();
        }
        return logDir;
    }
    
    private static File getConfigDirectoryFile() {
        File configDir = new File(MAIN_DIRECTORY_FILE, "config");
        if (configDir.exists()) {
            if (configDir.isFile()) {
                configDir.delete();
                configDir.mkdirs();
            }
        }
        else {
            configDir.mkdirs();
        }
        return configDir;
    }
    
    // ========== STT 测试包首次启动：从正式包目录复制一份数据 ==========
    // 正式包 CONFIG_SEED_FROM 为空 → 直接返回，不产生任何行为。
    private static final String SEED_MARK_FILE = ".seeded";

    public static boolean seedConfigDirectoryIfNeeded() {
        String from = io.github.stone.sesame.BuildConfig.CONFIG_SEED_FROM;
        if (from == null || from.isEmpty() || from.equals(CONFIG_DIRECTORY_NAME)) {
            return true;
        }
        File mark = new File(MAIN_DIRECTORY_FILE, SEED_MARK_FILE);
        if (mark.exists()) {
            return true;
        }
        File storageDir = new File(Environment.getExternalStorageDirectory() + File.separator
                + "Android" + File.separator + "media" + File.separator + ClassUtil.PACKAGE_NAME);
        File source = new File(storageDir, from);
        if (!source.isDirectory()) {
            // 正式包还没跑过、没有数据可复制，下次启动再试
            return false;
        }
        if (!copyDirectory(source, MAIN_DIRECTORY_FILE)) {
            Log.error("测试包首次复制数据目录失败（多半是没给「所有文件访问」权限），下次启动自动重试");
            return false;
        }
        try {
            mark.createNewFile();
        } catch (IOException ignored) {
        }
        Log.system("测试包首次启动：已从 " + from + " 复制数据目录 → " + CONFIG_DIRECTORY_NAME);
        return true;
    }

    private static boolean copyDirectory(File from, File to) {
        if (from == null || !from.isDirectory()) {
            return false;
        }
        if (!to.exists() && !to.mkdirs()) {
            return false;
        }
        File[] children = from.listFiles();
        if (children == null) {
            return true;
        }
        for (File child : children) {
            File target = new File(to, child.getName());
            if (child.isDirectory()) {
                if (!copyDirectory(child, target)) {
                    return false;
                }
            } else if (!copyFile(child, target)) {
                return false;
            }
        }
        return true;
    }

    private static boolean copyFile(File from, File to) {
        FileInputStream in = null;
        FileOutputStream out = null;
        try {
            in = new FileInputStream(from);
            out = new FileOutputStream(to);
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
            }
            out.flush();
            return true;
        } catch (Exception e) {
            Log.error("复制文件失败：" + from.getAbsolutePath() + " → " + to.getAbsolutePath());
            return false;
        } finally {
            if (out != null) {
                try { out.close(); } catch (IOException ignored) { }
            }
            if (in != null) {
                try { in.close(); } catch (IOException ignored) { }
            }
        }
    }

    public static File getUserConfigDirectoryFile(String userId) {
        File configDir = new File(CONFIG_DIRECTORY_FILE, userId);
        if (configDir.exists()) {
            if (configDir.isFile()) {
                configDir.delete();
                configDir.mkdirs();
            }
        }
        else {
            configDir.mkdirs();
        }
        return configDir;
    }
    
    public static File getConfigV2File(String userId) {
        return new File(CONFIG_DIRECTORY_FILE + "/" + userId, "config_v2.json");
    }
    
    public static boolean setConfigV2File(String userId, String json) {
        return write2File(json, new File(CONFIG_DIRECTORY_FILE + "/" + userId, "config_v2.json"));
    }
    
    public static File getTokenConfigFile() {
        return new File(MAIN_DIRECTORY_FILE, "token_config.json");
    }
    
    public static boolean setTokenConfigFile(String json) {
        return write2File(json, new File(MAIN_DIRECTORY_FILE, "token_config.json"));
    }
    
    public static File getSelfIdFile(String userId) {
        File file = new File(CONFIG_DIRECTORY_FILE + "/" + userId, "self.json");
        if (file.exists() && file.isDirectory()) {
            file.delete();
        }
        return file;
    }
    
    /** 日志显示用：uid → 昵称（取不到则掩码，再不行用 uid）。 */
    public static String displayName(String uid) {
        if (StringUtil.isEmpty(uid)) {
            return "default";
        }
        try {
            String n = io.github.stone.sesame.util.idMap.UserIdMap.getShowName(uid);
            if (!StringUtil.isEmpty(n) && !n.equals(uid)) {
                return n;
            }
        } catch (Throwable ignored) {
        }
        try {
            String n = NicknameStore.get(uid);
            if (!StringUtil.isEmpty(n) && !n.equals(uid)) {
                return n;
            }
        } catch (Throwable ignored) {
        }
        try {
            String n = io.github.stone.sesame.util.idMap.UserIdMap.getMaskName(uid);
            if (!StringUtil.isEmpty(n)) {
                return n;
            }
        } catch (Throwable ignored) {
        }
        return uid;
    }

    public static File getFriendIdMapFile(String userId) {
        File file = new File(CONFIG_DIRECTORY_FILE + "/" + userId, "friend.json");
        if (file.exists() && file.isDirectory()) {
            file.delete();
        }
        return file;
    }
    
    public static File runtimeInfoFile(String userId) {
        File runtimeInfoFile = new File(CONFIG_DIRECTORY_FILE + "/" + userId, "runtimeInfo.json");
        if (!runtimeInfoFile.exists()) {
            try {
                runtimeInfoFile.createNewFile();
            }
            catch (Throwable ignored) {
            }
        }
        return runtimeInfoFile;
    }
    
    public static File getCooperationIdMapFile(String userId) {
        File file = new File(CONFIG_DIRECTORY_FILE + "/" + userId, "cooperation.json");
        if (file.exists() && file.isDirectory()) {
            file.delete();
        }
        return file;
    }
    
    public static File getVitalityBenefitIdMap(String userId) {
        File file = new File(CONFIG_DIRECTORY_FILE + "/" + userId, "vitalityBenefit.json");
        if (file.exists() && file.isDirectory()) {
            file.delete();
        }
        return file;
    }
    
    public static File getGameCenterMallItemMap(String userId) {
        File file = new File(CONFIG_DIRECTORY_FILE + "/" + userId, "gameCenterMallItem.json");
        if (file.exists() && file.isDirectory()) {
            file.delete();
        }
        return file;
    }
    
    public static File getFarmOrnamentsIdMapFile(String userId) {
        File file = new File(CONFIG_DIRECTORY_FILE + "/" + userId, "farmOrnaments.json");
        if (file.exists() && file.isDirectory()) {
            file.delete();
        }
        return file;
    }
    
    public static File getMemberBenefitIdMapFile(String userId) {
        File file = new File(CONFIG_DIRECTORY_FILE + "/" + userId, "memberBenefit.json");
        if (file.exists() && file.isDirectory()) {
            file.delete();
        }
        return file;
    }

    /** 会员积分权益详情（C0021，与 memberBenefit.json 同目录） */
    public static File getMemberBenefitDetailMapFile(String userId) {
        File file = new File(CONFIG_DIRECTORY_FILE + "/" + userId, "memberBenefitDetail.json");
        if (file.exists() && file.isDirectory()) {
            file.delete();
        }
        return file;
    }
    
    public static File getPromiseSimpleTemplateIdMapFile(String userId) {
        File file = new File(CONFIG_DIRECTORY_FILE + "/" + userId, "promiseSimpleTemplate.json");
        if (file.exists() && file.isDirectory()) {
            file.delete();
        }
        return file;
    }
    
    public static File getStatusFile(String userId) {
        File file = new File(CONFIG_DIRECTORY_FILE + "/" + userId, "status.json");
        if (file.exists() && file.isDirectory()) {
            file.delete();
        }
        return file;
    }
    
    public static File getStatisticsFile() {
        File statisticsFile = new File(MAIN_DIRECTORY_FILE, "statistics.json");
        if (statisticsFile.exists() && statisticsFile.isDirectory()) {
            statisticsFile.delete();
        }
        if (statisticsFile.exists()) {
            Log.i(TAG, "[statistics]读:" + statisticsFile.canRead() + ";写:" + statisticsFile.canWrite());
        }
        else {
            Log.i(TAG, "statisticsFile.json文件不存在");
        }
        return statisticsFile;
    }

    /** 全局统计文件（无账号兜底）。 */
    public static File getDefaultStatisticsFile() {
        return new File(MAIN_DIRECTORY_FILE, "statistics.json");
    }

    /** 指定账号的统计文件；userId 为空时回退全局。 */
    public static File getStatisticsFile(String userId) {
        if (userId == null || userId.trim().isEmpty()) {
            return getStatisticsFile();
        }
        File dir = getUserConfigDirectoryFile(userId);
        if (dir == null) {
            return getStatisticsFile();
        }
        File f = new File(dir, "statistics.json");
        if (f.exists() && f.isDirectory()) {
            f.delete();
        }
        return f;
    }

    public static File getTreeIdMapFile() {
        File file = new File(MAIN_DIRECTORY_FILE, "tree.json");
        if (file.exists() && file.isDirectory()) {
            file.delete();
        }
        return file;
    }
    
    public static File getReserveIdMapFile() {
        File file = new File(MAIN_DIRECTORY_FILE, "reserve.json");
        if (file.exists() && file.isDirectory()) {
            file.delete();
        }
        return file;
    }
    
    public static File getAnimalIdMapFile() {
        File file = new File(MAIN_DIRECTORY_FILE, "animal.json");
        if (file.exists() && file.isDirectory()) {
            file.delete();
        }
        return file;
    }
    
    public static File getMarathonIdMapFile() {
        File file = new File(MAIN_DIRECTORY_FILE, "marathon.json");
        if (file.exists() && file.isDirectory()) {
            file.delete();
        }
        return file;
    }
    
    public static File getNewAncientTreeIdMapFile() {
        File file = new File(MAIN_DIRECTORY_FILE, "newAncientTree.json");
        if (file.exists() && file.isDirectory()) {
            file.delete();
        }
        return file;
    }
    
    public static File getPlantSceneIdMapFile() {
        File file = new File(MAIN_DIRECTORY_FILE, "PlantScene.json");
        if (file.exists() && file.isDirectory()) {
            file.delete();
        }
        return file;
    }
    
    public static File getrpcRequestMapFile() {
        File file = new File(MAIN_DIRECTORY_FILE, "rpcRequest.json");
        if (file.exists() && file.isDirectory()) {
            file.delete();
        }
        return file;
    }
    
    public static File getBeachIdMapFile() {
        File file = new File(MAIN_DIRECTORY_FILE, "beach.json");
        if (file.exists() && file.isDirectory()) {
            file.delete();
        }
        return file;
    }
    
    public static File getForestHuntIdMapFile() {
        File file = new File(MAIN_DIRECTORY_FILE, "ForestHunt.json");
        if (file.exists() && file.isDirectory()) {
            file.delete();
        }
        return file;
    }
    
    public static File getMemberCreditSesameTaskListMapFile() {
        File file = new File(MAIN_DIRECTORY_FILE, "MemberCreditSesameTask.json");
        if (file.exists() && file.isDirectory()) {
            file.delete();
        }
        return file;
    }
    
    public static File getAntForestVitalityTaskListMapFile() {
        File file = new File(MAIN_DIRECTORY_FILE, "AntForestVitalityTask.json");
        if (file.exists() && file.isDirectory()) {
            file.delete();
        }
        return file;
    }
    
    public static File getAntForestHuntTaskListMapFile() {
        File file = new File(MAIN_DIRECTORY_FILE, "AntForestHuntTask.json");
        if (file.exists() && file.isDirectory()) {
            file.delete();
        }
        return file;
    }
    
    public static File getAntFarmDoFarmTaskListMapFile() {
        File file = new File(MAIN_DIRECTORY_FILE, "AntFarmDoFarmTask.json");
        if (file.exists() && file.isDirectory()) {
            file.delete();
        }
        return file;
    }
    
    public static File getAntFarmDrawMachineTaskListMapFile() {
        File file = new File(MAIN_DIRECTORY_FILE, "AntFarmDrawMachineTask.json");
        if (file.exists() && file.isDirectory()) {
            file.delete();
        }
        return file;
    }

    public static File getAntFarmChickenChefTaskListMapFile() {
        File file = new File(MAIN_DIRECTORY_FILE, "AntFarmChickenChefTask.json");
        if (file.exists() && file.isDirectory()) {
            file.delete();
        }
        return file;
    }

    /** 小鸡大厨食材缓存：每次执行庄园时写入最近一次厨房食材列表（含 0 份），供配置页排序使用。 */
    public static File getAiKitchenIngredientsFile() {
        return new File(MAIN_DIRECTORY_FILE, "aiKitchenIngredients.json");
    }

    public static File getAntDodoTaskListMapFile() {
        File file = new File(MAIN_DIRECTORY_FILE, "AntDodoTask.json");
        if (file.exists() && file.isDirectory()) {
            file.delete();
        }
        return file;
    }

    public static File getAntOceanAntiepTaskListMapFile() {
        File file = new File(MAIN_DIRECTORY_FILE, "AntOceanAntiepTask.json");
        if (file.exists() && file.isDirectory()) {
            file.delete();
        }
        return file;
    }

    public static File getAntOceanFishBlackListMapFile() {
        File file = new File(MAIN_DIRECTORY_FILE, "AntOceanFishBlack.json");
        if (file.exists() && file.isDirectory()) {
            file.delete();
        }
        return file;
    }
    
    public static File getAntOrchardTaskListMapFile() {
        File file = new File(MAIN_DIRECTORY_FILE, "AntOrchardTask.json");
        if (file.exists() && file.isDirectory()) {
            file.delete();
        }
        return file;
    }

    public static File getAntOrchardDrawTaskListMapFile() {
        File file = new File(MAIN_DIRECTORY_FILE, "AntOrchardDrawTask.json");
        if (file.exists() && file.isDirectory()) {
            file.delete();
        }
        return file;
    }

    public static File getGoldenBeansTaskListMapFile() {
        File file = new File(MAIN_DIRECTORY_FILE, "GoldenBeansTask.json");
        if (file.exists() && file.isDirectory()) {
            file.delete();
        }
        return file;
    }

    /** 金豆商城可兑商品候选（根目录全局共享一份，不按账号分） */
    public static File getGoldenBeansMallItemMapFile() {
        File file = new File(MAIN_DIRECTORY_FILE, "GoldenBeansMallItem.json");
        if (file.exists() && file.isDirectory()) {
            file.delete();
        }
        return file;
    }

    /** 网商银行福利金任务候选（根目录全局共享一份，不按账号分；C0019） */
    public static File getWelfareFundTaskListMapFile() {
        File file = new File(MAIN_DIRECTORY_FILE, "WelfareFundTask.json");
        if (file.exists() && file.isDirectory()) {
            file.delete();
        }
        return file;
    }

    /** 黄金票任务候选（根目录全局共享一份，不按账号分；C0022） */
    public static File getGoldTicketTaskListMapFile() {
        File file = new File(MAIN_DIRECTORY_FILE, "GoldTicketTask.json");
        if (file.exists() && file.isDirectory()) {
            file.delete();
        }
        return file;
    }

    public static File getMonopolyTaskListMapFile() {
        File file = new File(MAIN_DIRECTORY_FILE, "MonopolyTask.json");
        if (file.exists() && file.isDirectory()) {
            file.delete();
        }
        return file;
    }
    
    public static File getAntStallTaskListMapFile() {
        File file = new File(MAIN_DIRECTORY_FILE, "AntStallTask.json");
        if (file.exists() && file.isDirectory()) {
            file.delete();
        }
        return file;
    }

    public static File getMiniGameTaskListMapFile() {
        File file = new File(MAIN_DIRECTORY_FILE, "MiniGameTask.json");
        if (file.exists() && file.isDirectory()) {
            file.delete();
        }
        return file;
    }

    /** 游戏任务适配表（MiniGameTaskTable），与 MiniGameTask.json 平级；缺失/损坏时由默认表重建。 */
    public static File getMiniGameTaskTableFile() {
        File file = new File(MAIN_DIRECTORY_FILE, "MiniGameTaskTable.json");
        if (file.exists() && file.isDirectory()) {
            file.delete();
        }
        return file;
    }

    /** 游戏任务收集表的图标缓存（key=任务名[描述]，value=图标地址），与 MiniGameTask.json 平级 */
    public static File getMiniGameTaskIconMapFile() {
        File file = new File(MAIN_DIRECTORY_FILE, "MiniGameTaskIcon.json");
        if (file.exists() && file.isDirectory()) {
            file.delete();
        }
        return file;
    }

    public static File getAntSportsTaskListMapFile() {
        File file = new File(MAIN_DIRECTORY_FILE, "AntSportsTask.json");
        if (file.exists() && file.isDirectory()) {
            file.delete();
        }
        return file;
    }

    public static File getPathThemeMapListMapFile() {
        File file = new File(MAIN_DIRECTORY_FILE, "PathThemeMapList.json");
        if (file.exists() && file.isDirectory()) {
            file.delete();
        }
        return file;
    }
    
    public static File getAntMemberTaskListMapFile() {
        File file = new File(MAIN_DIRECTORY_FILE, "AntMemberTask.json");
        if (file.exists() && file.isDirectory()) {
            file.delete();
        }
        return file;
    }
    
    public static File getWalkPathIdMapFile() {
        File file = new File(MAIN_DIRECTORY_FILE, "walkPath.json");
        if (file.exists() && file.isDirectory()) {
            file.delete();
        }
        return file;
    }
    
    public static File getExportedStatisticsFile() {
        String storageDirStr = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS) + File.separator + CONFIG_DIRECTORY_NAME;
        File storageDir = new File(storageDirStr);
        if (!storageDir.exists()) {
            storageDir.mkdirs();
        }
        File exportedStatisticsFile = new File(storageDir, "statistics.json");
        if (exportedStatisticsFile.exists() && exportedStatisticsFile.isDirectory()) {
            exportedStatisticsFile.delete();
        }
        return exportedStatisticsFile;
    }
    
    /**
     * 按账号分目录的好友统计文件, 与friend.json/self.json同目录, 多账号互不干扰
     */
    public static File getFriendWatchFile(String userId) {
        File file = new File(CONFIG_DIRECTORY_FILE + "/" + userId, "friendWatch.json");
        if (file.exists() && file.isDirectory()) {
            file.delete();
        }
        return file;
    }
    
    public static File getWuaFile() {
        if (wuaFile == null) {
            wuaFile = new File(MAIN_DIRECTORY_FILE, "wua.list");
        }
        return wuaFile;
    }
    
    public static File exportFile(File file) {
        String exportDirStr = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS) + File.separator + CONFIG_DIRECTORY_NAME;
        File exportDir = new File(exportDirStr);
        if (!exportDir.exists()) {
            exportDir.mkdirs();
        }
        File exportFile = new File(exportDir, file.getName());
        if (exportFile.exists() && exportFile.isDirectory()) {
            exportFile.delete();
        }
        if (FileUtil.copyTo(file, exportFile)) {
            return exportFile;
        }
        return null;
    }
    
    public static File getCityCodeFile() {
        if (cityCodeFile == null) {
            cityCodeFile = new File(MAIN_DIRECTORY_FILE, "cityCode.json");
            if (cityCodeFile.exists() && cityCodeFile.isDirectory()) {
                cityCodeFile.delete();
            }
        }
        return cityCodeFile;
    }
    
    public static File getRuntimeLogFile() {
        File runtimeLogFile = new File(LOG_DIRECTORY_FILE, Log.getLogFileName("runtime"));
        if (runtimeLogFile.exists() && runtimeLogFile.isDirectory()) {
            runtimeLogFile.delete();
        }
        if (!runtimeLogFile.exists()) {
            try {
                runtimeLogFile.createNewFile();
            }
            catch (Throwable ignored) {
            }
        }
        return runtimeLogFile;
    }
    
    public static File getRecordLogFile() {
        File recordLogFile = new File(LOG_DIRECTORY_FILE, Log.getLogFileName("record"));
        if (recordLogFile.exists() && recordLogFile.isDirectory()) {
            recordLogFile.delete();
        }
        if (!recordLogFile.exists()) {
            try {
                recordLogFile.createNewFile();
            }
            catch (Throwable ignored) {
            }
        }
        return recordLogFile;
    }
    
    public static File getSystemLogFile() {
        File systemLogFile = new File(LOG_DIRECTORY_FILE, Log.getLogFileName("system"));
        if (systemLogFile.exists() && systemLogFile.isDirectory()) {
            systemLogFile.delete();
        }
        if (!systemLogFile.exists()) {
            try {
                systemLogFile.createNewFile();
            }
            catch (Throwable ignored) {
            }
        }
        return systemLogFile;
    }
    
    public static File getDebugLogFile() {
        File debugLogFile = new File(LOG_DIRECTORY_FILE, Log.getLogFileName("debug"));
        if (debugLogFile.exists() && debugLogFile.isDirectory()) {
            debugLogFile.delete();
        }
        if (!debugLogFile.exists()) {
            try {
                debugLogFile.createNewFile();
            }
            catch (Throwable ignored) {
            }
        }
        return debugLogFile;
    }
    
    public static File getForestLogFile() {
        File forestLogFile = new File(LOG_DIRECTORY_FILE, Log.getLogFileName("forest"));
        if (forestLogFile.exists() && forestLogFile.isDirectory()) {
            forestLogFile.delete();
        }
        if (!forestLogFile.exists()) {
            try {
                forestLogFile.createNewFile();
            }
            catch (Throwable ignored) {
            }
        }
        return forestLogFile;
    }
    
    public static File getFarmLogFile() {
        File farmLogFile = new File(LOG_DIRECTORY_FILE, Log.getLogFileName("farm"));
        if (farmLogFile.exists() && farmLogFile.isDirectory()) {
            farmLogFile.delete();
        }
        if (!farmLogFile.exists()) {
            try {
                farmLogFile.createNewFile();
            }
            catch (Throwable ignored) {
            }
        }
        return farmLogFile;
    }
    
    public static File getOtherLogFile() {
        File otherLogFile = new File(LOG_DIRECTORY_FILE, Log.getLogFileName("other"));
        if (otherLogFile.exists() && otherLogFile.isDirectory()) {
            otherLogFile.delete();
        }
        if (!otherLogFile.exists()) {
            try {
                otherLogFile.createNewFile();
            }
            catch (Throwable ignored) {
            }
        }
        return otherLogFile;
    }

    public static File getInfoLogFile() {
        File infoLogFile = new File(LOG_DIRECTORY_FILE, Log.getLogFileName("info"));
        if (infoLogFile.exists() && infoLogFile.isDirectory()) {
            infoLogFile.delete();
        }
        if (!infoLogFile.exists()) {
            try {
                infoLogFile.createNewFile();
            }
            catch (Throwable ignored) {
            }
        }
        return infoLogFile;
    }
    
    public static File getErrorLogFile() {
        File errorLogFile = new File(LOG_DIRECTORY_FILE, Log.getLogFileName("error"));
        if (errorLogFile.exists() && errorLogFile.isDirectory()) {
            errorLogFile.delete();
        }
        if (!errorLogFile.exists()) {
            try {
                errorLogFile.createNewFile();
            }
            catch (Throwable ignored) {
            }
        }
        return errorLogFile;
    }
    
    public static void clearLog() {
        File[] files = LOG_DIRECTORY_FILE.listFiles();
        if (files == null) {
            return;
        }
        //保留之前日志天数: 0=按原逻辑删除全部非当天日志; N>0=保留前N天的日志(含runtime及其分页文件)
        int keepDays = 0;
        try {
            Integer configDays = SettingsStore.backupLogDays.getValue();
            if (configDays != null && configDays > 0) {
                keepDays = configDays;
            }
        } catch (Throwable t) {
            keepDays = 0;
        }
        SimpleDateFormat sdf = Log.DATE_FORMAT_THREAD_LOCAL.get();
        if (sdf == null) {
            sdf = new SimpleDateFormat("yyyy-MM-dd", Locale.getDefault());
        }
        sdf.setLenient(false);
        String today = sdf.format(new Date());
        long todayMillis;
        try {
            todayMillis = sdf.parse(today).getTime();
        } catch (Throwable t) {
            todayMillis = System.currentTimeMillis();
        }
        for (File file : files) {
            String name = file.getName();
            boolean keep = false;
            //文件名格式: {type}.yyyy-MM-dd.log 或分页文件 {type}.yyyy-MM-dd.{序号}.log
            Long fileDateMillis = parseLogDateMillis(name, sdf);
            if (fileDateMillis != null) {
                long diffDays = Math.round((todayMillis - fileDateMillis) / 86_400_000.0);
                if (diffDays == 0) {
                    // 当天：带序号的是"写满 50MB 已封存"的历史分卷，直接删除（只保留正在写的主文件），
                    // 否则分卷每个 50MB 都小于阈值会一直堆着（实测 runtime 一天能堆 300MB+）
                    if (isPagedLogFile(name)) {
                        keep = false;
                    } else {
                        // 主文件（正在写）：小于100MB保留, 超过100MB删除后由日志框架重建
                        keep = file.length() < 104_857_600;
                    }
                } else if (keepDays > 0) {
                    //仅保留日期距今1~keepDays天的日志, 其余(含无法解析日期的文件)按原逻辑删除
                    keep = diffDays >= 1 && diffDays <= keepDays;
                }
            }
            if (!keep) {
                try {
                    file.delete();
                }
                catch (Exception e) {
                    Log.printStackTrace(e);
                }
            }
        }
    }

    /**
     * 是否为分页日志文件（{type}.yyyy-MM-dd.{序号}.log）。
     * 这类文件是写满分页大小后由日志框架切出去的旧块，主文件不带序号。
     */
    private static boolean isPagedLogFile(String name) {
        if (name == null || !name.endsWith(".log")) {
            return false;
        }
        String base = name.substring(0, name.length() - 4);
        int dot = base.lastIndexOf('.');
        if (dot <= 0 || dot >= base.length() - 1) {
            return false;
        }
        return base.substring(dot + 1).matches("\\d+");
    }

    /**
     * 从日志文件名解析日期(文件名格式 {type}.yyyy-MM-dd.log 或 {type}.yyyy-MM-dd.{序号}.log), 无法解析返回null
     */
    private static Long parseLogDateMillis(String name, SimpleDateFormat sdf) {
        if (!name.endsWith(".log")) {
            return null;
        }
        String base = name.substring(0, name.length() - 4);
        int dot = base.lastIndexOf('.');
        if (dot <= 0) {
            return null;
        }
        //去掉分页序号后缀, 如 runtime.2026-11-07.1 -> runtime.2026-11-07
        String page = base.substring(dot + 1);
        if (!page.isEmpty() && page.matches("\\d+")) {
            base = base.substring(0, dot);
            dot = base.lastIndexOf('.');
            if (dot <= 0) {
                return null;
            }
        }
        String dateStr = base.substring(dot + 1);
        if (dateStr.length() != 10) {
            return null;
        }
        try {
            Date date = sdf.parse(dateStr);
            if (date == null || !sdf.format(date).equals(dateStr)) {
                return null;
            }
            return date.getTime();
        } catch (Throwable t) {
            return null;
        }
    }
    
    /** 读取文件末尾最多 maxBytes 字节（对齐 ST 的日志查看：只读尾部 0x2000）。 */
    public static String readFromFileEnd(File f, int maxBytes) {
        if (f == null || !f.exists()) {
            return "";
        }
        java.io.RandomAccessFile raf = null;
        try {
            raf = new java.io.RandomAccessFile(f, "r");
            long len = raf.length();
            long start = Math.max(0, len - maxBytes);
            raf.seek(start);
            byte[] buf = new byte[(int) (len - start)];
            raf.readFully(buf);
            int offset = 0;
            // 从新的一行开始，避免截断多字节字符
            if (start > 0) {
                for (int i = 0; i < buf.length; i++) {
                    if (buf[i] == '\n') {
                        offset = i + 1;
                        break;
                    }
                }
            }
            return new String(buf, offset, buf.length - offset, java.nio.charset.StandardCharsets.UTF_8);
        } catch (Throwable t) {
            return "";
        } finally {
            try {
                if (raf != null) {
                    raf.close();
                }
            } catch (Throwable ignored) {
            }
        }
    }

    public static String readFromFile(File f) {
        if (!f.exists()) {
            return "";
        }
        if (!f.canRead()) {
            Toast.show(f.getName() + "没有读取权限！", true);
            return "";
        }
        StringBuilder result = new StringBuilder();
        FileInputStream fis = null;
        InputStreamReader isr = null;
        try {
            fis = new FileInputStream(f);
            // 显式指定 UTF-8，与 write2File 保持一致
            isr = new InputStreamReader(fis, StandardCharsets.UTF_8);
            char[] chs = new char[1024];
            int len;
            while ((len = isr.read(chs)) >= 0) {
                result.append(chs, 0, len);
            }
        }
        catch (Throwable t) {
            Log.printStackTrace(TAG, t);
        }
        finally {
            close(isr);
            close(fis);
        }
        return result.toString();
    }
    
    /** 读取输入流的全部字节到内存（用于导入配置前的校验）。 */
    public static byte[] readAllBytes(InputStream in) {
        if (in == null) {
            return null;
        }
        ByteArrayOutputStream bos = null;
        try {
            bos = new ByteArrayOutputStream();
            byte[] buffer = new byte[8 * 1024];
            int read;
            while ((read = in.read(buffer)) >= 0) {
                if (read > 0) {
                    bos.write(buffer, 0, read);
                }
            }
            return bos.toByteArray();
        } catch (Throwable t) {
            Log.printStackTrace(TAG, t);
            return null;
        } finally {
            close(bos);
        }
    }

    public static boolean write2File(String s, File f) {
        if (f.exists()) {
            if (!f.canWrite()) {
                Toast.show(f.getAbsoluteFile() + "没有写入权限！", true);
                return false;
            }
            if (f.isDirectory()) {
                f.delete();
                f.getParentFile().mkdirs();
            }
        }
        else {
            f.getParentFile().mkdirs();
        }
        if (s == null) {
            s = "";
        }
        // 原子写入：先写同目录的唯一临时文件，fsync 后再替换目标文件，防止写入中途进程被杀/存储抖动把原文件截断成损坏 JSON。
        // 临时文件名 = 原名.tmp.<PID>_<时间戳>_<进程内自增计数>，确保跨进程、同进程并发都不重名。
        String uniqueId = android.os.Process.myPid() + "_" + System.currentTimeMillis() + "_" + TMP_FILE_COUNTER.getAndIncrement();
        File tmp = new File(f.getParentFile(), f.getName() + ".tmp." + uniqueId);
        boolean success = false;
        FileOutputStream fos = null;
        OutputStreamWriter osw = null;
        try {
            fos = new FileOutputStream(tmp);
            osw = new OutputStreamWriter(fos, StandardCharsets.UTF_8);
            osw.write(s);
            osw.flush();
            // 强制落盘：防止数据只停留在系统缓存中，进程被杀/断电后留下空文件或半截文件
            fos.getFD().sync();
            success = true;
        }
        catch (Throwable t) {
            Log.printStackTrace(TAG, t);
        }
        close(osw);
        close(fos);
        if (success) {
            success = replaceFileAtomic(tmp, f);
            if (!success) {
                Log.error(TAG + "#原子写入替换失败: " + f.getPath());
            } else if (!isContentMatch(f, s)) {
                // ST 旧机共享存储上曾出现 rename 返回成功但内容未真正替换；
                // 以回读内容为准，必要时代价较大地直接覆盖一次（保留这段 ST 兜底）。
                Log.error(TAG + "#原子写入未生效，改直接覆盖: " + f.getPath());
                success = writeDirect(s, f);
                if (!success) {
                    Log.error(TAG + "#直接覆盖也失败: " + f.getPath());
                }
            }
            try {
                if (tmp.exists()) {
                    tmp.delete();
                }
            } catch (Throwable ignored) {
            }
        } else {
            try {
                if (tmp.exists()) {
                    tmp.delete();
                }
            } catch (Throwable ignored) {
            }
        }
        return success;
    }

    /**
     * 用临时文件原子替换目标文件：
     * - API 26+ 优先 Files.move(REPLACE_EXISTING, ATOMIC_MOVE)；
     * - 低版本/移动失败时退回 renameTo；
     * - 仍失败则用带排他锁的 FileChannel 覆盖目标，不预先删除目标文件，避免空窗。
     */
    private static boolean replaceFileAtomic(File tmp, File target) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                Files.move(tmp.toPath(), target.toPath(),
                        StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE);
                return true;
            } catch (Throwable t) {
                try {
                    Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
                    return true;
                } catch (Throwable t2) {
                    Log.printStackTrace(TAG, t2);
                }
            }
        }
        if (tmp.renameTo(target)) {
            return true;
        }
        FileInputStream in = null;
        FileOutputStream out = null;
        FileLock lock = null;
        try {
            in = new FileInputStream(tmp);
            out = new FileOutputStream(target, false);
            FileChannel inChannel = in.getChannel();
            FileChannel outChannel = out.getChannel();
            // 非阻塞排他锁：拿不到说明其他进程正在写，本次放弃，不破坏对方写入
            lock = outChannel.tryLock();
            if (lock == null) {
                Log.error(TAG + "#FileChannel覆盖失败：目标文件被其他进程锁定: " + target.getPath());
                return false;
            }
            long position = 0;
            long count = inChannel.size();
            while (count > 0) {
                long transferred = inChannel.transferTo(position, count, outChannel);
                if (transferred <= 0) {
                    break;
                }
                position += transferred;
                count -= transferred;
            }
            out.getFD().sync();
            return position == inChannel.size();
        } catch (Throwable t) {
            Log.printStackTrace(TAG, t);
            return false;
        } finally {
            if (lock != null) {
                try {
                    lock.release();
                } catch (Throwable ignored) {
                }
            }
            close(in);
            close(out);
        }
    }

    /** 写入后回读，判断磁盘内容是否与期望一致（忽略首尾空白）。 */
    private static boolean isContentMatch(File f, String expected) {
        try {
            String actual = readFromFile(f);
            return actual != null && actual.trim().equals(expected == null ? "" : expected.trim());
        } catch (Throwable t) {
            return false;
        }
    }

    /** 不走临时文件，直接覆盖原文件。仅在原子替换未生效时兜底使用。 */
    private static boolean writeDirect(String s, File f) {
        FileWriter fw = null;
        try {
            fw = new FileWriter(f, false);
            fw.write(s);
            fw.flush();
            return true;
        } catch (Throwable t) {
            Log.printStackTrace(TAG, t);
            return false;
        } finally {
            close(fw);
        }
    }
    
    public static boolean append2File(String s, File f) {
        if (f.exists() && !f.canWrite()) {
            Toast.show(f.getAbsoluteFile() + "没有写入权限！", true);
            return false;
        }
        boolean success = false;
        FileWriter fw = null;
        try {
            fw = new FileWriter(f, true);
            fw.append(s);
            fw.flush();
            success = true;
        }
        catch (Throwable t) {
            Log.printStackTrace(TAG, t);
        }
        close(fw);
        return success;
    }
    
    public static boolean copyTo(File source, File dest) {
        FileChannel inputChannel = null;
        FileChannel outputChannel = null;
        try {
            inputChannel = new FileInputStream(source).getChannel();
            outputChannel = new FileOutputStream(createFile(dest)).getChannel();
            outputChannel.transferFrom(inputChannel, 0, inputChannel.size());
            return true;
        }
        catch (IOException e) {
            Log.printStackTrace(e);
        }
        finally {
            try {
                if (inputChannel != null) {
                    inputChannel.close();
                }
            }
            catch (IOException e) {
                Log.printStackTrace(e);
            }
            try {
                if (outputChannel != null) {
                    outputChannel.close();
                }
            }
            catch (IOException e) {
                Log.printStackTrace(e);
            }
        }
        return false;
    }
    
    public static boolean streamTo(InputStream source, OutputStream dest) {
        try {
            byte[] b = new byte[1024];
            int length;
            while ((length = source.read(b)) > 0) {
                dest.write(b, 0, length);
                dest.flush();
            }
            return true;
        }
        catch (IOException e) {
            Log.printStackTrace(e);
        }
        finally {
            try {
                if (source != null) {
                    source.close();
                }
            }
            catch (IOException e) {
                Log.printStackTrace(e);
            }
            try {
                if (dest != null) {
                    dest.close();
                }
            }
            catch (IOException e) {
                Log.printStackTrace(e);
            }
        }
        return false;
    }
    
    public static void close(Closeable c) {
        try {
            if (c != null) {
                c.close();
            }
        }
        catch (Throwable t) {
            Log.printStackTrace(TAG, t);
        }
    }
    
    public static File createFile(File file) {
        if (file.exists() && file.isDirectory()) {
            if (!file.delete()) {
                return null;
            }
        }
        if (!file.exists()) {
            try {
                File parentFile = file.getParentFile();
                if (parentFile != null) {
                    boolean ignore = parentFile.mkdirs();
                }
                if (!file.createNewFile()) {
                    return null;
                }
            }
            catch (Exception e) {
                Log.printStackTrace(e);
                return null;
            }
        }
        return file;
    }
    
    public static File createDirectory(File file) {
        if (file.exists() && file.isFile()) {
            if (!file.delete()) {
                return null;
            }
        }
        if (!file.exists()) {
            try {
                if (!file.mkdirs()) {
                    return null;
                }
            }
            catch (Exception e) {
                Log.printStackTrace(e);
                return null;
            }
        }
        return file;
    }
    
    public static Boolean clearFile(File file) {
        if (file.exists()) {
            FileWriter fileWriter = null;
            try {
                fileWriter = new FileWriter(file);
                fileWriter.write("");
                fileWriter.flush();
                return true;
            }
            catch (IOException e) {
                Log.printStackTrace(e);
            }
            finally {
                try {
                    if (fileWriter != null) {
                        fileWriter.close();
                    }
                }
                catch (IOException e) {
                    Log.printStackTrace(e);
                }
            }
        }
        return false;
    }
    
    public static Boolean deleteFile(File file) {
        if (!file.exists()) {
            return false;
        }
        if (file.isFile()) {
            return file.delete();
        }
        File[] files = file.listFiles();
        if (files == null) {
            return file.delete();
        }
        for (File innerFile : files) {
            deleteFile(innerFile);
        }
        return file.delete();
    }
}
