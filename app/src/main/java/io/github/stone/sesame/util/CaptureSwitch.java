package io.github.stone.sesame.util;

import android.os.Environment;

import org.json.JSONObject;

import java.io.File;

/**
 * 抓包/调试日志总开关的唯一读取入口。
 *
 * <p>值来自 settings.json 的 {@code values.debugMode}；所有进程（含小程序子进程）都按磁盘值判断，
 * 避免再用 log_switch.json 的旧 debug 键或各进程静态字段造成“界面关着仍在写”。</p>
 */
public final class CaptureSwitch {

    private static final long CACHE_TTL_MILLIS = 1000L;
    private static volatile boolean cached;
    private static volatile long expiresAt;

    private CaptureSwitch() {
    }

    public static boolean isEnabled() {
        long now = System.currentTimeMillis();
        if (now < expiresAt) {
            return cached;
        }
        boolean enabled = read();
        cached = enabled;
        expiresAt = now + CACHE_TTL_MILLIS;
        return enabled;
    }

    public static void invalidate() {
        expiresAt = 0L;
    }

    private static boolean read() {
        try {
            File file = settingsFile();
            if (file == null || !file.isFile()) {
                return false;
            }
            String text = FileUtil.readFromFile(file);
            if (text == null || text.trim().isEmpty()) {
                return false;
            }
            JSONObject root = new JSONObject(text);
            JSONObject values = root.optJSONObject("values");
            Object raw = values != null ? values.opt("debugMode") : root.opt("debugMode");
            if (raw instanceof Boolean) {
                return (Boolean) raw;
            }
            return raw != null && Boolean.parseBoolean(String.valueOf(raw));
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static File settingsFile() {
        try {
            File file = new File(FileUtil.CONFIG_DIRECTORY_FILE, "settings.json");
            if (file.isFile()) {
                return file;
            }
        } catch (Throwable ignored) {
        }
        try {
            File mainDir = new File(Environment.getExternalStorageDirectory(),
                    "Android/media/" + io.github.stone.sesame.util.ClassUtil.PACKAGE_NAME
                            + "/" + FileUtil.CONFIG_DIRECTORY_NAME);
            return new File(new File(mainDir, "config"), "settings.json");
        } catch (Throwable ignored) {
            return null;
        }
    }
}
