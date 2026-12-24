package io.github.stone.sesame.dingtalk;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

import io.github.stone.sesame.util.FileUtil;

/**
 * DD 自己的配置备份。不要把 FileUtil 的支付宝配置备份用在 DD 清理前：
 * 两者根目录、包名和文件名都不同。
 */
public final class DdConfigBackup {

    private static final String BACKUP_DIR = "backup";

    private DdConfigBackup() {
    }

    /** 备份账号 config_v2.json + config_inherit.json；失败返回 null。 */
    public static File backupAccount(String accountId) {
        if (accountId == null || accountId.trim().isEmpty()) {
            return null;
        }
        String key = accountId.trim();
        File sourceDir = DdConfigV2.getUserConfigDirectory(key);
        File config = new File(sourceDir, "config_v2.json");
        if (!config.isFile()) {
            return null;
        }
        File backupDir = newBackupDir("account-" + safe(key));
        if (backupDir == null) {
            return null;
        }
        if (!copyVerified(config, new File(backupDir, "config_v2.json"))) {
            return null;
        }
        File inherit = DdGlobalConfig.getInheritFile(key);
        if (inherit.isFile() && !copyVerified(inherit, new File(backupDir, "config_inherit.json"))) {
            return null;
        }
        return backupDir;
    }

    /** 备份 DD global_config.json；失败返回 null。 */
    public static File backupGlobal() {
        File global = DdGlobalConfig.getFile();
        if (!global.isFile()) {
            // 还没有全局文件时没有旧数据可丢；目录创建失败才算备份失败。
            return newBackupDir("global");
        }
        File backupDir = newBackupDir("global");
        if (backupDir == null) {
            return null;
        }
        if (!copyVerified(global, new File(backupDir, "global_config.json"))) {
            return null;
        }
        return backupDir;
    }

    private static File newBackupDir(String scope) {
        File configDir = new File(DdConfig.getConfigDirectory(), "config");
        File root = new File(configDir, BACKUP_DIR);
        String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss-SSS", Locale.US).format(new Date());
        File dir = new File(new File(root, scope), stamp);
        for (int i = 0; i < 20 && dir.exists(); i++) {
            dir = new File(new File(root, scope), stamp + "-" + (i + 1));
        }
        return dir.mkdirs() || dir.isDirectory() ? dir : null;
    }

    private static boolean copyVerified(File source, File dest) {
        try {
            return source.isFile() && dest.getParentFile() != null
                    && (dest.getParentFile().exists() || dest.getParentFile().mkdirs())
                    && FileUtil.copyTo(source, dest)
                    && dest.isFile() && dest.length() == source.length();
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static String safe(String value) {
        if (value == null || value.isEmpty()) {
            return "unknown";
        }
        return value.replaceAll("[^0-9A-Za-z_-]", "_");
    }
}
