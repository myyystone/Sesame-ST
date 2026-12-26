package io.github.stone.sesame.util;

import android.os.Build;
import android.os.Environment;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * v21169 P4-2：本地整包备份 / 恢复 / 包内统计提取。
 *
 * 包结构（zip 条目）：
 *   config/...   配置目录全部（各账号 uid 子目录、切号 config_common、global_config、settings 等）
 *   bak/...      滚动备份目录全部
 *   root/<名>    主目录必要业务 json（统计、token、好友等；排除 rpcRequest.json）
 * 排除：log/、图标 zip、任务清单缓存等可自动重建内容。
 *
 * 恢复安全：调用方负责先留底；本类恢复时先自动打 restore_before 整包，
 * 解包逐条做路径校验（防 Zip Slip），只接受 config/ bak/ root/ 三个前缀。
 */
public final class FullBackupUtil {

    private static final String TAG = "FullBackupUtil";
    private static final String PREFIX_ROOT = "root/";

    private FullBackupUtil() {
    }

    /** 整包输出目录：Download/<配置目录名>/full_backup/ */
    public static File getFullBackupDir() {
        File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                + File.separator + FileUtil.CONFIG_DIRECTORY_NAME, "full_backup");
        if (!dir.exists()) {
            dir.mkdirs();
        }
        return dir;
    }

    public static File[] listBackupPackages() {
        File[] files = getFullBackupDir().listFiles((d, name) -> name.toLowerCase(Locale.ROOT).endsWith(".zip"));
        if (files == null) {
            return new File[0];
        }
        Arrays.sort(files, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        return files;
    }

    private static String timestamp() {
        return new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
    }

    private static String deviceName() {
        String model = Build.MODEL == null ? "device" : Build.MODEL;
        return model.replaceAll("[\\\\/:*?\"<>|\\s]+", "_");
    }

    /**
     * 打一份整包。
     *
     * @param tag 空串=手动备份（SesameST_设备_时间.zip）；否则 <tag>_时间.zip（如 restore_before）
     * @return 生成的 zip；失败返回 null
     */
    public static File createFullBackup(String tag) {
        File main = FileUtil.MAIN_DIRECTORY_FILE;
        File out;
        String name = (tag == null || tag.isEmpty())
                ? "SesameST_" + deviceName() + "_" + timestamp() + ".zip"
                : tag + "_" + timestamp() + ".zip";
        out = new File(getFullBackupDir(), name);
        try (ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(out))) {
            zipTree(zos, FileUtil.CONFIG_DIRECTORY_FILE, "config/");
            zipTree(zos, FileUtil.getBackupDirectoryFile(), "bak/");
            File[] rootJson = main.listFiles((d, n) ->
                    n.toLowerCase(Locale.ROOT).endsWith(".json") && !"rpcRequest.json".equals(n));
            if (rootJson != null) {
                for (File f : rootJson) {
                    if (f.isFile()) {
                        zipFile(zos, f, PREFIX_ROOT + f.getName());
                    }
                }
            }
            zos.finish();
            Log.record(TAG + ", 整包备份完成: " + out.getName());
            return out;
        } catch (Throwable t) {
            Log.printStackTrace(TAG, t);
            try {
                out.delete();
            } catch (Throwable ignored) {
            }
            return null;
        }
    }

    private static void zipTree(ZipOutputStream zos, File dir, String entryPrefix) throws Exception {
        if (dir == null || !dir.exists()) {
            return;
        }
        File[] children = dir.listFiles();
        if (children == null) {
            return;
        }
        for (File f : children) {
            // v21170 P4-3：WebDAV 凭据文件永不入包（本地整包/云端包都排除）
            if (f.isFile() && WebDavClient.AUTH_FILE.equals(f.getName())) {
                continue;
            }
            String entry = entryPrefix + f.getName();
            if (f.isDirectory()) {
                zipTree(zos, f, entry + "/");
            } else if (f.isFile()) {
                zipFile(zos, f, entry);
            }
        }
    }

    private static void zipFile(ZipOutputStream zos, File f, String entryName) throws Exception {
        zos.putNextEntry(new ZipEntry(entryName));
        try (InputStream in = new FileInputStream(f)) {
            byte[] buf = new byte[16 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) {
                zos.write(buf, 0, n);
            }
        }
        zos.closeEntry();
    }

    /**
     * 列出包内统计条目。
     *
     * @return 每项 {uid, entryName}；root/statistics.json 的 uid 为空串（全局兜底）
     */
    public static List<String[]> listStatisticsEntries(File zip) {
        List<String[]> result = new ArrayList<>();
        try (ZipFile zf = new ZipFile(zip)) {
            Enumeration<? extends ZipEntry> en = zf.entries();
            while (en.hasMoreElements()) {
                ZipEntry e = en.nextElement();
                if (e.isDirectory()) {
                    continue;
                }
                String name = e.getName();
                if (name.startsWith("config/") && name.endsWith("/statistics.json")) {
                    String[] parts = name.split("/");
                    if (parts.length == 3 && !parts[1].isEmpty()) {
                        result.add(new String[]{parts[1], name});
                    }
                } else if ((PREFIX_ROOT + "statistics.json").equals(name)) {
                    result.add(new String[]{"", name});
                }
            }
        } catch (Throwable t) {
            Log.printStackTrace(TAG, t);
        }
        return result;
    }

    /** 读取包内某条目内容（用于统计提取），失败返回 null。 */
    public static String readEntry(File zip, String entryName) {
        try (ZipFile zf = new ZipFile(zip)) {
            ZipEntry e = zf.getEntry(entryName);
            if (e == null) {
                return null;
            }
            try (InputStream in = zf.getInputStream(e)) {
                byte[] bytes = FileUtil.readAllBytes(in);
                return bytes == null ? null : new String(bytes, java.nio.charset.StandardCharsets.UTF_8);
            }
        } catch (Throwable t) {
            Log.printStackTrace(TAG, t);
            return null;
        }
    }

    /**
     * 整包恢复：先自动打 restore_before 留底包 → 清空 config/ 与 bak/ → 解包还原。
     * 主目录 root/ json 覆盖写回。调用方负责后续设置重载与重启引导。
     *
     * @return true=恢复成功
     */
    public static synchronized boolean restoreFullBackup(File zip) {
        if (zip == null || !zip.exists()) {
            return false;
        }
        File before = createFullBackup("restore_before");
        if (before == null) {
            Log.error(TAG, "整包恢复中止：恢复前留底包生成失败");
            return false;
        }
        File main = FileUtil.MAIN_DIRECTORY_FILE;
        String mainCanonical;
        try {
            mainCanonical = main.getCanonicalPath() + File.separator;
        } catch (Throwable t) {
            Log.printStackTrace(TAG, t);
            return false;
        }
        try (ZipFile zf = new ZipFile(zip)) {
            // 先整体校验所有条目，任何一个非法都中止，避免清了一半才报错
            Enumeration<? extends ZipEntry> en = zf.entries();
            while (en.hasMoreElements()) {
                ZipEntry e = en.nextElement();
                String name = e.getName();
                boolean okPrefix = name.startsWith("config/") || name.startsWith("bak/") || name.startsWith(PREFIX_ROOT);
                if (!okPrefix || name.contains("..") || name.startsWith("/") || name.contains(":")) {
                    Log.error(TAG, "整包恢复中止：非法条目 " + name);
                    return false;
                }
            }
            deleteContents(FileUtil.CONFIG_DIRECTORY_FILE);
            deleteContents(FileUtil.getBackupDirectoryFile());
            en = zf.entries();
            while (en.hasMoreElements()) {
                ZipEntry e = en.nextElement();
                String name = e.getName();
                File target;
                if (name.startsWith(PREFIX_ROOT)) {
                    target = new File(main, name.substring(PREFIX_ROOT.length()));
                } else {
                    target = new File(main, name);
                }
                if (!target.getCanonicalPath().startsWith(mainCanonical)) {
                    Log.error(TAG, "整包恢复跳过越界条目: " + name);
                    continue;
                }
                if (e.isDirectory()) {
                    target.mkdirs();
                    continue;
                }
                File parent = target.getParentFile();
                if (parent != null) {
                    parent.mkdirs();
                }
                try (InputStream in = zf.getInputStream(e);
                     FileOutputStream fos = new FileOutputStream(target)) {
                    byte[] buf = new byte[16 * 1024];
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        fos.write(buf, 0, n);
                    }
                }
            }
            Log.record(TAG + ", 整包恢复完成: " + zip.getName() + "，留底包: " + before.getName());
            return true;
        } catch (Throwable t) {
            Log.printStackTrace(TAG, t);
            return false;
        }
    }

    private static void deleteContents(File dir) {
        if (dir == null || !dir.exists()) {
            return;
        }
        File[] children = dir.listFiles();
        if (children == null) {
            return;
        }
        for (File f : children) {
            // v21171：云端凭据/状态不进整包，恢复清 config 时也必须保留，否则每次恢复都要重填坚果云凭据
            if (dir.equals(FileUtil.CONFIG_DIRECTORY_FILE)
                    && (WebDavClient.AUTH_FILE.equals(f.getName()) || WebDavClient.STATE_FILE.equals(f.getName()))) {
                continue;
            }
            deleteRecursive(f);
        }
    }

    private static void deleteRecursive(File f) {
        if (f.isDirectory()) {
            File[] children = f.listFiles();
            if (children != null) {
                for (File c : children) {
                    deleteRecursive(c);
                }
            }
        }
        f.delete();
    }
}
