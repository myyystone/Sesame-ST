package io.github.stone.sesame.util.idMap;

import com.fasterxml.jackson.core.type.TypeReference;

import java.util.Collections;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import io.github.stone.sesame.util.FileUtil;
import io.github.stone.sesame.util.JsonUtil;
import io.github.stone.sesame.util.Log;

/**
 * 网商银行福利金任务候选（key=value=任务标题 title），
 * 落盘在配置根目录 {@code WelfareFundTask.json}，全局共享一份（不按账号分文件）。
 * 移植自 Love 1.6.4。
 */
public class WelfareFundTaskListMap {

    private static final Map<String, String> idMap = new ConcurrentHashMap<>();

    private static final Map<String, String> readOnlyIdMap = Collections.unmodifiableMap(idMap);

    public static Map<String, String> getMap() {
        return readOnlyIdMap;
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
            String body = FileUtil.readFromFile(FileUtil.getWelfareFundTaskListMapFile());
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
        return FileUtil.write2File(JsonUtil.toJsonString(idMap), FileUtil.getWelfareFundTaskListMapFile());
    }

    public synchronized static void clear() {
        idMap.clear();
    }
}
