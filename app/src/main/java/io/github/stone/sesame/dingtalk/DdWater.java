package io.github.stone.sesame.dingtalk;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;

import io.github.stone.sesame.util.FileUtil;
import io.github.stone.sesame.util.Log;

/**
 * 贴浇 water 日志。
 *
 * <p>要情通道只记录实际动作结果（浇水、退群、贴贴、提醒、群设置等）。
 * water 日志不再写入 record，也不再镜像到 runtime；运行日志只保留技术排查信息。</p>
 */
public class DdWater {

    private static final String PREFIX = "water";

    private static final String TIME_PATTERN = "HH:mm:ss.SSS";

    private static final BlockingQueue<String> WRITE_QUEUE = new LinkedBlockingQueue<>(4096);

    private static boolean writerStarted;

    /** 要情日志开关（v21174 P5-2：全局一份，默认开；只挡写文件，不影响任务） */
    private static volatile boolean enabled = true;

    public static void setEnabled(boolean value) {
        enabled = value;
    }

    public static boolean isEnabled() {
        return enabled;
    }

    private DdWater() {
    }

    public static File getLogFile() {
        File selected = null;
        for (File dir : getLogDirs()) {
            File file = new File(dir, logFileName());
            if (file.exists() && file.length() > 0
                    && (selected == null || file.lastModified() > selected.lastModified())) {
                selected = file;
            }
        }
        if (selected != null) {
            return selected;
        }
        File preferred = new File(getLogDirs().get(0), logFileName());
        File parent = preferred.getParentFile();
        if (parent != null && !parent.exists()) {
            parent.mkdirs();
        }
        try {
            if (!preferred.exists()) {
                preferred.createNewFile();
            }
        } catch (Throwable ignored) {
        }
        return preferred;
    }

    private static String logFileName() {
        return Log.getLogFileName(PREFIX);
    }

    private static List<File> getLogDirs() {
        List<File> dirs = new ArrayList<>();
        dirs.add(DdConfig.getLogDirectory());
        return dirs;
    }

    /** 写入一条 water 日志。 */
    public static void log(String action, String detail) {
        log(action, detail, detail);
    }

    /**
     * 写 water 日志（执行结果）。
     * runtimeDetail 参数保留兼容旧调用，不再镜像写入 runtime。
     */
    public static void log(String action, String detail, String runtimeDetail) {
        if (!enabled) {
            return;
        }
        // 只写 water 要情；不写入 record，也不镜像到 runtime
        String text = detail == null ? "" : detail;
        String actionText = action == null ? "" : action;
        String time = new SimpleDateFormat(TIME_PATTERN, Locale.getDefault()).format(new Date());
        String line = time + " " + actionText + DdRecord.actionIcon(actionText) + text + "\n";
        enqueue(line);
    }

    private static void enqueue(String line) {
        startWriter();
        if (!WRITE_QUEUE.offer(line)) {
            WRITE_QUEUE.poll();
            WRITE_QUEUE.offer(line);
        }
    }

    private static synchronized void startWriter() {
        if (writerStarted) {
            return;
        }
        writerStarted = true;
        Thread thread = new Thread(() -> {
            while (true) {
                String line;
                try {
                    line = WRITE_QUEUE.take();
                } catch (InterruptedException e) {
                    return;
                }
                writeLine(line);
            }
        }, "dd-water-log");
        thread.setDaemon(true);
        thread.start();
    }

    private static void writeLine(String line) {
        for (File dir : getLogDirs()) {
            try {
                if (!dir.exists()) {
                    dir.mkdirs();
                }
                if (!dir.isDirectory()) {
                    continue;
                }
                if (FileUtil.append2File(line, new File(dir, logFileName()))) {
                    break;
                }
            } catch (Throwable ignored) {
            }
        }
    }
}
