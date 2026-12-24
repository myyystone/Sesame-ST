package io.github.stone.sesame.util;

import org.json.JSONObject;

import java.io.File;
import java.util.LinkedHashMap;
import java.util.Map;

import io.github.stone.sesame.util.FileUtil;

/**
 * 日志分类开关（ST 重建：日志中心每个分类的“是否记录”开关）。
 * 文件：config/log_switch.json，例如 {"record":false}
 * 抓包/调试日志（Log.debug）由 SettingsStore.debugMode 统一控制，不再使用本文件的旧 debug 键。
 * 未写入的 key 默认开启。
 */
public final class LogConfig {

    private static final String FILE_NAME = "log_switch.json";
    private static final long CACHE_TTL_MILLIS = 800L;

    private static final Object LOCK = new Object();
    private static Map<String, Boolean> cache;
    private static long loadedAt;

    private LogConfig() {
    }

    private static File file() {
        return new File(FileUtil.CONFIG_DIRECTORY_FILE, FILE_NAME);
    }

    private static Map<String, Boolean> read() {
        long now = System.currentTimeMillis();
        synchronized (LOCK) {
            if (cache != null && now - loadedAt < CACHE_TTL_MILLIS) {
                return cache;
            }
            loadedAt = now;
            Map<String, Boolean> map = new LinkedHashMap<>();
            try {
                File f = file();
                if (f.exists()) {
                    JSONObject json = new JSONObject(FileUtil.readFromFile(f));
                    for (java.util.Iterator<String> it = json.keys(); it.hasNext(); ) {
                        String key = it.next();
                        map.put(key, json.optBoolean(key, true));
                    }
                }
            } catch (Throwable ignored) {
            }
            cache = map;
            return map;
        }
    }

    /** 是否记录该类日志（未设置 = 记录）。抓包日志不走本方法，由 CaptureSwitch 统一判断。 */
    public static boolean isEnabled(String key) {
        try {
            Map<String, Boolean> map = read();
            Boolean value = map.get(key);
            return value == null || value;
        } catch (Throwable t) {
            return true;
        }
    }

    /** 日志开关文件里是否已显式设置过该通道。 */
    public static boolean hasKey(String key) {
        try {
            return read().containsKey(key);
        } catch (Throwable t) {
            return true;
        }
    }

    public static boolean setEnabled(String key, boolean enabled) {
        if (key == null || key.isEmpty()) {
            return false;
        }
        synchronized (LOCK) {
            try {
                Map<String, Boolean> map = new LinkedHashMap<>(read());
                map.put(key, enabled);
                File f = file();
                File parent = f.getParentFile();
                if (parent != null && !parent.exists() && !parent.mkdirs()) {
                    return false;
                }
                JSONObject json = new JSONObject();
                for (Map.Entry<String, Boolean> e : map.entrySet()) {
                    json.put(e.getKey(), e.getValue());
                }
                FileUtil.write2File(json.toString(2), f);
                loadedAt = 0;
                cache = null;
                return true;
            } catch (Throwable t) {
                return false;
            }
        }
    }
}
