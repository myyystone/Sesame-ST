package io.github.stone.sesame.dingtalk;

import org.json.JSONObject;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

import io.github.stone.sesame.util.FileUtil;

/**
 * 当天已完成浇水目标缓存：只缓存确认完成/达到上限的群，跨天或目标指纹变化自动失效。
 * 用于下一轮跳过已完成群的浇水前置查询；不缓存失败/能量不足等未完成跳过。
 */
public final class DdWaterDoneCache {

    /** 已完成目标复检间隔：默认 12 小时（比正常 240 分钟执行间隔更低频）。 */
    public static final long RECHECK_MINUTES = 720L;

    private DdWaterDoneCache() {
    }

    public static boolean isDone(String cid, String fingerprint) {
        return isDone(cid, fingerprint, RECHECK_MINUTES);
    }

    public static boolean isDone(String cid, String fingerprint, long recheckMinutes) {
        if (cid == null || cid.isEmpty() || fingerprint == null) {
            return false;
        }
        try {
            JSONObject root = read();
            if (!today().equals(root.optString("date", ""))) {
                return false;
            }
            JSONObject done = root.optJSONObject("done");
            if (done == null) {
                return false;
            }
            JSONObject entry = done.optJSONObject(cid);
            if (entry == null) {
                // 旧格式只有指纹、没有时间戳；不再盲信，按待复检处理。
                return false;
            }
            if (!fingerprint.equals(entry.optString("fp", ""))) {
                return false;
            }
            long at = entry.optLong("at", 0L);
            if (at <= 0L) {
                return false;
            }
            long interval = Math.max(1L, recheckMinutes) * 60_000L;
            return System.currentTimeMillis() - at < interval;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static void markDone(String cid, String fingerprint) {
        if (cid == null || cid.isEmpty() || fingerprint == null) {
            return;
        }
        try {
            JSONObject root = read();
            if (!today().equals(root.optString("date", ""))) {
                root = new JSONObject();
            }
            root.put("date", today());
            JSONObject done = root.optJSONObject("done");
            if (done == null) {
                done = new JSONObject();
            }
            JSONObject entry = new JSONObject();
            entry.put("fp", fingerprint);
            entry.put("at", System.currentTimeMillis());
            done.put(cid, entry);
            root.put("done", done);
            FileUtil.write2File(root.toString(), file());
        } catch (Throwable ignored) {
        }
    }

    private static JSONObject read() {
        try {
            File file = file();
            if (file.isFile()) {
                String text = FileUtil.readFromFile(file);
                if (text != null && !text.trim().isEmpty()) {
                    return new JSONObject(text);
                }
            }
        } catch (Throwable ignored) {
        }
        return new JSONObject();
    }

    private static File file() {
        String key = DdGroupCache.currentAccountKey();
        if (key == null || key.trim().isEmpty()) {
            key = "default";
        }
        key = key.trim().replaceAll("[^0-9A-Za-z_-]", "_");
        return new File(DdConfig.getConfigDirectory(), "water_done_" + key + ".json");
    }

    private static String today() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
    }
}
