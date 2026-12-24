package io.github.stone.sesame.util.idMap;

import com.fasterxml.jackson.core.type.TypeReference;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import io.github.stone.sesame.util.FileUtil;
import io.github.stone.sesame.util.JsonUtil;
import io.github.stone.sesame.util.Log;

public class PathThemeMapListMap {

    // 保序：按 JSON 文件里的主题顺序保存（原 ConcurrentHashMap 迭代顺序随机，单选下标会错位）
    private static final Map<String, String> idMap = new LinkedHashMap<>();

    public static Map<String, String> getMap() {
        synchronized (PathThemeMapListMap.class) {
            return Collections.unmodifiableMap(new LinkedHashMap<>(idMap));
        }
    }

    public static String get(String key) {
        return idMap.get(key);
    }

    public synchronized static void add(String key, String value) {
        idMap.put(key, value);
    }

    public synchronized static void remove(String key) {
        idMap.remove(key);
    }

    public synchronized static void load() {
        idMap.clear();
        try {
            String body = FileUtil.readFromFile(FileUtil.getPathThemeMapListMapFile());
            if (!body.isEmpty()) {
                Map<String, String> newMap = JsonUtil.parseObject(body, new TypeReference<Map<String, String>>() {
                });
                idMap.putAll(newMap);
            }
        } catch (Exception e) {
            Log.printStackTrace(e);
        }
    }

    public synchronized static boolean save() {
        return FileUtil.write2File(JsonUtil.toJsonString(idMap), FileUtil.getPathThemeMapListMapFile());
    }

    public synchronized static void clear() {
        idMap.clear();
    }

}
