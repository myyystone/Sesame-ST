package io.github.stone.sesame.util;

import org.json.JSONObject;

import java.io.File;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 昵称库（自 ST 20572 移植）：从日志/页面里抓 [昵称](uid)，存 config/nickname.json。
 * 用于日志与设置页显示昵称而不是 uid。
 */
public final class NicknameStore {

    private static final String TAG = "NicknameStore";
    private static final String FILE_NAME = "nickname.json";
    private static final Pattern PATTERN = Pattern.compile("\\[([^\\]]+)\\]\\((\\d{10,20})\\)");

    private static final Object LOCK = new Object();
    private static Map<String, String> cache;

    private NicknameStore() {
    }

    private static File file() {
        return new File(FileUtil.CONFIG_DIRECTORY_FILE, FILE_NAME);
    }

    private static Map<String, String> load() {
        Map<String, String> map = new HashMap<>();
        try {
            File f = file();
            if (f.exists()) {
                JSONObject json = new JSONObject(FileUtil.readFromFile(f));
                for (java.util.Iterator<String> it = json.keys(); it.hasNext(); ) {
                    String key = it.next();
                    map.put(key, json.optString(key, ""));
                }
            }
        } catch (Throwable ignored) {
        }
        return map;
    }

    public static String get(String uid) {
        if (uid == null || uid.isEmpty()) {
            return uid;
        }
        synchronized (LOCK) {
            if (cache == null) {
                cache = load();
            }
            String name = cache.get(uid);
            return name == null || name.isEmpty() ? uid : name;
        }
    }

    /** 从任意文本里抓 [昵称](uid)，有更新时写盘。 */
    public static void syncFromLog(String text) {
        if (text == null || text.isEmpty()) {
            return;
        }
        synchronized (LOCK) {
            if (cache == null) {
                cache = load();
            }
            boolean changed = false;
            Matcher matcher = PATTERN.matcher(text);
            while (matcher.find()) {
                String name = matcher.group(1);
                String uid = matcher.group(2);
                if (name == null || uid == null) {
                    continue;
                }
                name = name.trim();
                if (name.isEmpty()) {
                    continue;
                }
                if (!name.equals(cache.get(uid))) {
                    cache.put(uid, name);
                    changed = true;
                }
            }
            if (changed) {
                try {
                    JSONObject json = new JSONObject();
                    for (Map.Entry<String, String> e : cache.entrySet()) {
                        json.put(e.getKey(), e.getValue());
                    }
                    File f = file();
                    File parent = f.getParentFile();
                    if (parent != null && !parent.exists() && !parent.mkdirs()) {
                        return;
                    }
                    FileUtil.write2File(json.toString(2), f);
                } catch (Throwable ignored) {
                }
            }
        }
    }

    public static void invalidate() {
        synchronized (LOCK) {
            cache = null;
        }
    }
}
