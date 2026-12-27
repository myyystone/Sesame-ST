package io.github.stone.sesame.util.idMap;

import com.fasterxml.jackson.core.type.TypeReference;

import java.io.File;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import io.github.stone.sesame.util.FileUtil;
import io.github.stone.sesame.util.JsonUtil;
import io.github.stone.sesame.util.Log;

public class VitalityBenefitIdMap {
    private static final Map<String, String> idMap = new ConcurrentHashMap<>();

    private static final Map<String, String> readOnlyIdMap = Collections.unmodifiableMap(idMap);

    public static Map<String, String> getMap() {
        return readOnlyIdMap;
    }

    public static synchronized void add(String key, String value) {
        idMap.put(key, value);
    }

    public static synchronized void remove(String key) {
        idMap.remove(key);
    }

    public static synchronized void load(String userId) {
        idMap.clear();
        try {
            String body = FileUtil.readFromFile(FileUtil.getVitalityBenefitIdMap(userId));
            if (!body.isEmpty()) {
                Map<String, String> newMap = JsonUtil.parseObject(body, new TypeReference<Map<String, String>>() {
                });
                idMap.putAll(newMap);
            }
        } catch (Exception e) {
            Log.printStackTrace(e);
        }
    }

    public static synchronized boolean save(String userId) {
        return FileUtil.write2File(JsonUtil.toJsonString(idMap), FileUtil.getVitalityBenefitIdMap(userId));
    }

    private static volatile Map<String, String> unionCache;
    private static volatile long unionCachedAt;

    /**
     * 所有账号商品清单的并集（全局配置页的候选来源）：只读各账号的 vitalityBenefit.json，内存合并，不落盘。
     * 同一商品编号只留一条（先读到的名字为准）；带 2 秒缓存避免反复扫盘。
     */
    public static synchronized Map<String, String> getUnionMap() {
        long now = System.currentTimeMillis();
        Map<String, String> cached = unionCache;
        if (cached != null && now - unionCachedAt < 2000L) {
            return cached;
        }
        Map<String, String> union = new LinkedHashMap<>();
        try {
            File configDir = FileUtil.CONFIG_DIRECTORY_FILE;
            File[] dirs = configDir == null ? null : configDir.listFiles();
            if (dirs != null) {
                java.util.Arrays.sort(dirs, (a, b) -> a.getName().compareTo(b.getName()));
                for (File dir : dirs) {
                    if (dir == null || !dir.isDirectory()) {
                        continue;
                    }
                    String uid = dir.getName();
                    if (uid.isEmpty() || "ali_config".equals(uid)) {
                        continue;
                    }
                    File f = FileUtil.getVitalityBenefitIdMap(uid);
                    if (f == null || !f.isFile()) {
                        continue;
                    }
                    try {
                        String body = FileUtil.readFromFile(f);
                        if (body == null || body.isEmpty()) {
                            continue;
                        }
                        Map<String, String> m = JsonUtil.parseObject(body, new TypeReference<Map<String, String>>() {
                        });
                        if (m == null) {
                            continue;
                        }
                        for (Map.Entry<String, String> e : m.entrySet()) {
                            if (e.getKey() != null && !union.containsKey(e.getKey())) {
                                union.put(e.getKey(), e.getValue() == null ? e.getKey() : e.getValue());
                            }
                        }
                    } catch (Throwable ignored) {
                    }
                }
            }
        } catch (Throwable t) {
            Log.printStackTrace(t);
        }
        unionCache = union;
        unionCachedAt = now;
        return union;
    }
}
