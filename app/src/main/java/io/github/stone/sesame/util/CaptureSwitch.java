package io.github.stone.sesame.util;

import android.os.Environment;

import org.json.JSONObject;

import java.io.File;

/**
 * 抓包相关四个独立开关的唯一读取入口（v21174 P5-2）。
 *
 * <p>四项各管各的，互不引用、互不牵连：</p>
 * <ul>
 *   <li>抓包日志：普通 Log.debug 是否写文件</li>
 *   <li>小程序/小游戏抓包：是否安装小程序监听并把记录写进 mini 日志</li>
 *   <li>原始报文 trace：是否安装 trace 监听并落盘 trace 目录</li>
 *   <li>PC 调试接口：是否启动 127.0.0.1:8080 调试服务</li>
 * </ul>
 *
 * <p>值来自 settings.json 的 {@code values.capture_*}；所有进程（含小程序子进程）都按磁盘值判断，
 * 避免各进程静态字段造成“界面关着仍在写”。</p>
 */
public final class CaptureSwitch {

    private static final long CACHE_TTL_MILLIS = 1000L;

    private static final String KEY_DEBUG_LOG = "capture_debugLogEnabled";
    private static final String KEY_MINI_PROGRAM = "capture_miniProgramEnabled";
    private static final String KEY_TRACE = "capture_traceEnabled";
    private static final String KEY_PC_DEBUG = "capture_pcDebugEnabled";

    private static volatile Snapshot cached;
    private static volatile long expiresAt;

    private CaptureSwitch() {
    }

    /** 抓包日志（普通 debug 日志写不写） */
    public static boolean isDebugLogEnabled() {
        return snapshot().debugLog;
    }

    /** 小程序/小游戏抓包 */
    public static boolean isMiniProgramEnabled() {
        return snapshot().miniProgram;
    }

    /** 原始报文 trace */
    public static boolean isTraceEnabled() {
        return snapshot().trace;
    }

    /** PC 调试接口（本机 8080） */
    public static boolean isPcDebugEnabled() {
        return snapshot().pcDebug;
    }

    public static void invalidate() {
        expiresAt = 0L;
        cached = null;
    }

    private static Snapshot snapshot() {
        long now = System.currentTimeMillis();
        Snapshot current = cached;
        if (current != null && now < expiresAt) {
            return current;
        }
        Snapshot loaded = read();
        cached = loaded;
        expiresAt = now + CACHE_TTL_MILLIS;
        return loaded;
    }

    private static Snapshot read() {
        boolean debugLog = false;
        boolean mini = false;
        boolean trace = false;
        boolean pc = false;
        try {
            File file = settingsFile();
            if (file != null && file.isFile()) {
                String text = FileUtil.readFromFile(file);
                if (text != null && !text.trim().isEmpty()) {
                    JSONObject root = new JSONObject(text);
                    JSONObject values = root.optJSONObject("values");
                    JSONObject src = values != null ? values : root;
                    debugLog = flag(src, KEY_DEBUG_LOG);
                    mini = flag(src, KEY_MINI_PROGRAM);
                    trace = flag(src, KEY_TRACE);
                    pc = flag(src, KEY_PC_DEBUG);
                }
            }
        } catch (Throwable ignored) {
        }
        return new Snapshot(debugLog, mini, trace, pc);
    }

    private static boolean flag(JSONObject src, String key) {
        Object raw = src.opt(key);
        if (raw instanceof Boolean) {
            return (Boolean) raw;
        }
        return raw != null && Boolean.parseBoolean(String.valueOf(raw));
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

    private static final class Snapshot {
        final boolean debugLog;
        final boolean miniProgram;
        final boolean trace;
        final boolean pcDebug;

        Snapshot(boolean debugLog, boolean miniProgram, boolean trace, boolean pcDebug) {
            this.debugLog = debugLog;
            this.miniProgram = miniProgram;
            this.trace = trace;
            this.pcDebug = pcDebug;
        }
    }
}
