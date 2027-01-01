package io.github.stone.sesame.data;

import org.json.JSONObject;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

import io.github.stone.sesame.util.FileUtil;

/**
 * 「今日概览」当天快照文件（P18-A）：{@code config/<账号>/runToday.json}。
 *
 * <p>宿主每轮任务收尾时写一次（{@code ModuleStats} 调用 {@link #save}）；模块 App 的今日概览页只读。
 * 结构：{@code {"day":"yyyyMMdd","updatedAt":毫秒,"modules":{模块名:{...}}}}。
 * {@code day} 不是今天即视为过期（跨天清零）；同一天内进程重启后读回接着累加。
 */
public final class RunTodayStore {

    public static final String FILE_NAME = "runToday.json";

    private RunTodayStore() {
    }

    /** 北京时间当天 yyyyMMdd */
    public static String today() {
        SimpleDateFormat format = new SimpleDateFormat("yyyyMMdd", Locale.ROOT);
        format.setTimeZone(TimeZone.getTimeZone("Asia/Shanghai"));
        return format.format(new Date());
    }

    public static File fileOf(String uid) {
        if (uid == null || uid.isEmpty()) {
            return null;
        }
        return new File(new File(FileUtil.CONFIG_DIRECTORY_FILE, uid), FILE_NAME);
    }

    /** 读原始文件（不做日期校验）；不存在/读坏返回 null */
    public static JSONObject readRaw(String uid) {
        try {
            File f = fileOf(uid);
            if (f == null || !f.exists() || !f.isFile()) {
                return null;
            }
            String text = FileUtil.readFromFile(f);
            if (text == null || text.trim().isEmpty()) {
                return null;
            }
            return new JSONObject(text);
        } catch (Throwable t) {
            return null;
        }
    }

    /** 原始文件里「今天」的 modules；日期不是今天或文件缺失返回 null */
    public static JSONObject modulesForToday(JSONObject raw) {
        if (raw == null) {
            return null;
        }
        if (!today().equals(raw.optString("day", ""))) {
            return null;
        }
        return raw.optJSONObject("modules");
    }

    /** 读今天该账号的 modules（日期不符返回 null） */
    public static JSONObject readTodayModules(String uid) {
        return modulesForToday(readRaw(uid));
    }

    /** 宿主写当天快照（每次整文件覆盖） */
    public static void save(String uid, JSONObject modules) {
        if (uid == null || uid.isEmpty() || modules == null) {
            return;
        }
        try {
            JSONObject root = new JSONObject();
            root.put("day", today());
            root.put("updatedAt", System.currentTimeMillis());
            root.put("modules", modules);
            File f = fileOf(uid);
            if (f == null) {
                return;
            }
            File dir = f.getParentFile();
            if (dir != null && !dir.exists()) {
                dir.mkdirs();
            }
            FileUtil.write2File(root.toString(), f);
        } catch (Throwable ignored) {
        }
    }
}
