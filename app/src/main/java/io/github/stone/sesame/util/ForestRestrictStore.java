package io.github.stone.sesame.util;

import org.json.JSONObject;

import java.io.File;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.github.stone.sesame.util.FileUtil;
import io.github.stone.sesame.util.idMap.UserIdMap;

/**
 * 森林受限记录（GRR 新增，用于配置页/账号设置页显示受限提示条）。
 * 文件：config/<uid>/forest_restrict.json
 * 内容：{"uid":"...","tip":"原始提示","detectedAt":毫秒,"until":毫秒}
 */
public final class ForestRestrictStore {

    private static final String FILE_NAME = "forest_restrict.json";
    private static final Pattern DAYS = Pattern.compile("请\\s*(\\d+)\\s*天?后再试");

    private ForestRestrictStore() {
    }

    private static File file(String uid) {
        return new File(FileUtil.getUserConfigDirectoryFile(uid), FILE_NAME);
    }

    /** 记录一次受限；按提示里的“请X天后再试”推算到期时间，解析不到默认 1 天。 */
    public static synchronized void record(String tip) {
        record(UserIdMap.getCurrentUid(), tip);
    }

    /** 记录指定账号一次受限（显式 uid，避免切号时落到当前登录账号）。 */
    public static synchronized void record(String uid, String tip) {
        try {
            if (uid == null || uid.isEmpty()) {
                return;
            }
            long now = System.currentTimeMillis();
            long days = 1;
            if (tip != null) {
                Matcher m = DAYS.matcher(tip);
                if (m.find()) {
                    try {
                        days = Long.parseLong(m.group(1));
                    } catch (Throwable ignored) {
                    }
                }
            }
            // 按整天算：从检测当天 00:00 起算，取第 days 天的 23:59:59.999
            // 例：12-08 10:00 检测到 1 天 → 12-08 23:59:59；2 天 → 12-09 23:59:59
            java.util.Calendar cal = java.util.Calendar.getInstance();
            cal.setTimeInMillis(now);
            cal.set(java.util.Calendar.HOUR_OF_DAY, 0);
            cal.set(java.util.Calendar.MINUTE, 0);
            cal.set(java.util.Calendar.SECOND, 0);
            cal.set(java.util.Calendar.MILLISECOND, 0);
            long dayStart = cal.getTimeInMillis();
            // 保留已有的“上次试探时间”，否则试探失败后会立刻再试
            long lastProbeAt = 0L;
            File old = file(uid);
            if (old.exists()) {
                try {
                    lastProbeAt = new JSONObject(FileUtil.readFromFile(old)).optLong("lastProbeAt", 0L);
                } catch (Throwable ignored) {
                }
            }
            JSONObject json = new JSONObject();
            json.put("uid", uid);
            json.put("tip", tip == null ? "" : tip);
            json.put("detectedAt", now);
            json.put("until", dayStart + days * 24L * 60L * 60L * 1000L - 1L);
            json.put("lastProbeAt", lastProbeAt);
            File f = file(uid);
            File parent = f.getParentFile();
            if (parent != null && !parent.exists()) {
                parent.mkdirs();
            }
            FileUtil.write2File(json.toString(2), f);
        } catch (Throwable ignored) {
        }
    }

    /** 读取上次试探时间；没有返回 0。 */
    public static synchronized long readLastProbe(String uid) {
        if (uid == null || uid.isEmpty()) {
            return 0L;
        }
        try {
            File f = file(uid);
            if (f.exists()) {
                return new JSONObject(FileUtil.readFromFile(f)).optLong("lastProbeAt", 0L);
            }
        } catch (Throwable ignored) {
        }
        return 0L;
    }

    /** 读取首次检测时间；没有返回 0。 */
    public static synchronized long readDetectedAt(String uid) {
        if (uid == null || uid.isEmpty()) {
            return 0L;
        }
        try {
            File f = file(uid);
            if (f.exists()) {
                return new JSONObject(FileUtil.readFromFile(f)).optLong("detectedAt", 0L);
            }
        } catch (Throwable ignored) {
        }
        return 0L;
    }

    /** 记录本次试探时间（保留其它字段）。 */
    public static synchronized boolean markProbe(String uid, long probeAt) {
        if (uid == null || uid.isEmpty()) {
            return false;
        }
        try {
            File f = file(uid);
            if (!f.exists()) {
                return false;
            }
            JSONObject json = new JSONObject(FileUtil.readFromFile(f));
            json.put("lastProbeAt", probeAt);
            FileUtil.write2File(json.toString(2), f);
            return true;
        } catch (Throwable ignored) {
        }
        return false;
    }

    /** 读取指定账号的受限到期时间。 */
    public static synchronized long readUntil(String uid) {
        if (uid == null || uid.isEmpty()) {
            return 0L;
        }
        long now = System.currentTimeMillis();
        long until = 0L;
        try {
            File f = file(uid);
            if (f.exists()) {
                JSONObject json = new JSONObject(FileUtil.readFromFile(f));
                until = Math.max(until, json.optLong("until", 0L));
            }
        } catch (Throwable ignored) {
        }
        return until > now ? until : 0L;
    }

    /** 读取指定账号的受限原文；没有则返回空字符串。 */
    public static synchronized String readTip(String uid) {
        if (uid == null || uid.isEmpty()) {
            return "";
        }
        try {
            File f = file(uid);
            if (f.exists()) {
                JSONObject json = new JSONObject(FileUtil.readFromFile(f));
                long until = json.optLong("until", 0L);
                if (until > System.currentTimeMillis()) {
                    return json.optString("tip", "");
                }
            }
        } catch (Throwable ignored) {
        }
        try {
            File f = FileUtil.runtimeInfoFile(uid);
            if (f.exists()) {
                JSONObject json = new JSONObject(FileUtil.readFromFile(f));
                JSONObject one = json.optJSONObject(uid);
                if (one != null && one.optLong("ForestRestrictUntil", 0L) > System.currentTimeMillis()) {
                    return one.optString("ForestRestrictTip", "");
                }
            }
        } catch (Throwable ignored) {
        }
        return "";
    }

    /** 读取当前账号的受限记录；已过期返回空字符串。 */
    public static String readJson() {
        try {
            String uid = UserIdMap.getCurrentUid();
            if (uid == null || uid.isEmpty()) {
                return "";
            }
            long until = readUntil(uid);
            if (until <= System.currentTimeMillis()) {
                return "";
            }
            JSONObject json = new JSONObject();
            json.put("uid", uid);
            json.put("tip", readTip(uid));
            json.put("until", until);
            return json.toString();
        } catch (Throwable t) {
            return "";
        }
    }

    /** 解除受限（清除当前账号记录）。 */
    public static synchronized void clear() {
        clear(UserIdMap.getCurrentUid());
    }

    /** 解除指定账号的受限记录。 */
    public static synchronized void clear(String uid) {
        try {
            if (uid == null || uid.isEmpty()) {
                return;
            }
            File f = file(uid);
            if (f.exists()) {
                f.delete();
            }
            File rf = FileUtil.runtimeInfoFile(uid);
            if (rf.exists()) {
                JSONObject json = new JSONObject(FileUtil.readFromFile(rf));
                JSONObject one = json.optJSONObject(uid);
                if (one != null) {
                    one.put("ForestRestrictUntil", 0L);
                    one.put("ForestRestrictTip", "");
                    FileUtil.write2File(json.toString(2), rf);
                }
            }
        } catch (Throwable ignored) {
        }
    }
}
