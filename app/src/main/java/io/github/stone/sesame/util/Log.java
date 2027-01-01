package io.github.stone.sesame.util;

import com.elvishew.xlog.LogLevel;
import com.elvishew.xlog.Logger;
import com.elvishew.xlog.XLog;
import com.elvishew.xlog.flattener.PatternFlattener;
import com.elvishew.xlog.printer.file.FilePrinter;
import com.elvishew.xlog.printer.file.backup.BackupStrategy2;
import com.elvishew.xlog.printer.file.backup.NeverBackupStrategy;
import com.elvishew.xlog.printer.file.clean.NeverCleanStrategy;
import com.elvishew.xlog.printer.file.naming.FileNameGenerator;
import io.github.stone.sesame.data.SettingsStore;

import java.io.File;
import java.io.FileWriter;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class Log {

    private static boolean crashHandlerInstalled;

    static {
        XLog.init(LogLevel.ALL);
    }

    /**
     * 安装全局未捕获异常处理器，把崩溃堆栈同步写入日志目录的 crash.log。
     * 安装一次后交给系统原来的未捕获异常处理器继续处理。
     */
    public static synchronized void installCrashHandler() {
        if (crashHandlerInstalled) {
            return;
        }
        crashHandlerInstalled = true;
        final Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, throwable) -> {
            try {
                java.io.StringWriter buffer = new java.io.StringWriter();
                throwable.printStackTrace(new java.io.PrintWriter(buffer));
                String content = DATE_TIME_FORMAT_THREAD_LOCAL.get().format(new Date())
                        + " thread=" + thread.getName() + "\n" + buffer + "\n";
                FileWriter writer = new FileWriter(new File(FileUtil.LOG_DIRECTORY_FILE, "crash.log"), true);
                writer.write(content);
                writer.flush();
                writer.close();
            } catch (Throwable ignored) {
            }
            if (previous != null) {
                previous.uncaughtException(thread, throwable);
            }
        });
    }

    public static final ThreadLocal<SimpleDateFormat> DATE_FORMAT_THREAD_LOCAL = new ThreadLocal<SimpleDateFormat>() {

        @Override
        protected SimpleDateFormat initialValue() {
            return new SimpleDateFormat("yyyy-MM-dd", Locale.getDefault());
        }

    };

    public static final ThreadLocal<SimpleDateFormat> DATE_TIME_FORMAT_THREAD_LOCAL = new ThreadLocal<SimpleDateFormat>() {

        @Override
        protected SimpleDateFormat initialValue() {
            return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault());
        }

    };

    public static final ThreadLocal<SimpleDateFormat> OTHER_DATE_TIME_FORMAT_THREAD_LOCAL = new ThreadLocal<SimpleDateFormat>() {

        @Override
        protected SimpleDateFormat initialValue() {
            return new SimpleDateFormat("yyyy.MM.dd HH:mm:ss", Locale.getDefault());
        }

    };

    private static final Logger runtimeLogger = XLog.tag("RUNTIME").printers(
            new BatchedLogPrinter(FileUtil.LOG_DIRECTORY_FILE.getPath(), "runtime", "{d HH:mm:ss.SSS} {t}: {m}", 50L * 1024 * 1024)).build();

    private static final Logger recordLogger = XLog.tag("RECORD").printers(
            new BatchedLogPrinter(FileUtil.LOG_DIRECTORY_FILE.getPath(), "record", "{d HH:mm:ss.SSS} {m}", 0L)).build();

    private static final Logger systemLogger = XLog.tag("SYSTEM").printers(
            new BatchedLogPrinter(FileUtil.LOG_DIRECTORY_FILE.getPath(), "system", "{d HH:mm:ss.SSS} {m}", 0L)).build();

    private static final Logger debugLogger = XLog.tag("DEBUG").printers(
            new BatchedLogPrinter(FileUtil.LOG_DIRECTORY_FILE.getPath(), "debug", "{d HH:mm:ss.SSS} {t}: {m}", 0L)).build();

    /** v21174 P5-2：小程序/小游戏抓包日志独立文件 mini.yyyy-MM-dd.log */
    private static final Logger miniLogger = XLog.tag("MINI").printers(
            new BatchedLogPrinter(FileUtil.LOG_DIRECTORY_FILE.getPath(), "mini", "{d HH:mm:ss.SSS} {t}: {m}", 0L)).build();

    private static final Logger forestLogger = XLog.tag("FOREST").printers(
            new BatchedLogPrinter(FileUtil.LOG_DIRECTORY_FILE.getPath(), "forest", "{d HH:mm:ss.SSS} {m}", 0L)).build();

    private static final Logger friendLogger = XLog.tag("FRIEND").printers(
            new BatchedLogPrinter(FileUtil.LOG_DIRECTORY_FILE.getPath(), "friend", "{d HH:mm:ss.SSS} {m}", 0L)).build();

private static final Logger stallLogger = XLog.tag("STALL").printers(
            new BatchedLogPrinter(FileUtil.LOG_DIRECTORY_FILE.getPath(), "stall", "{d HH:mm:ss.SSS} {m}", 0L)).build();

private static final Logger orchardLogger = XLog.tag("ORCHARD").printers(
            new BatchedLogPrinter(FileUtil.LOG_DIRECTORY_FILE.getPath(), "orchard", "{d HH:mm:ss.SSS} {m}", 0L)).build();

private static final Logger dodoLogger = XLog.tag("DODO").printers(
            new BatchedLogPrinter(FileUtil.LOG_DIRECTORY_FILE.getPath(), "dodo", "{d HH:mm:ss.SSS} {m}", 0L)).build();

private static final Logger oceanLogger = XLog.tag("OCEAN").printers(
            new BatchedLogPrinter(FileUtil.LOG_DIRECTORY_FILE.getPath(), "ocean", "{d HH:mm:ss.SSS} {m}", 0L)).build();

private static final Logger sportsLogger = XLog.tag("SPORTS").printers(
            new BatchedLogPrinter(FileUtil.LOG_DIRECTORY_FILE.getPath(), "sports", "{d HH:mm:ss.SSS} {m}", 0L)).build();

private static final Logger memberLogger = XLog.tag("MEMBER").printers(
            new BatchedLogPrinter(FileUtil.LOG_DIRECTORY_FILE.getPath(), "member", "{d HH:mm:ss.SSS} {m}", 0L)).build();

private static final Logger protectLogger = XLog.tag("PROTECT").printers(
            new BatchedLogPrinter(FileUtil.LOG_DIRECTORY_FILE.getPath(), "protect", "{d HH:mm:ss.SSS} {m}", 0L)).build();

private static final Logger switchVerifyLogger = XLog.tag("SWITCHVERIFY").printers(
            new BatchedLogPrinter(FileUtil.LOG_DIRECTORY_FILE.getPath(), "switchVerify", "{d HH:mm:ss.SSS} {m}", 0L)).build();

    private static final Logger farmLogger = XLog.tag("FARM").printers(
            new BatchedLogPrinter(FileUtil.LOG_DIRECTORY_FILE.getPath(), "farm", "{d HH:mm:ss.SSS} {m}", 0L)).build();

    private static final Logger otherLogger = XLog.tag("OTHER").printers(
            new BatchedLogPrinter(FileUtil.LOG_DIRECTORY_FILE.getPath(), "other", "{d HH:mm:ss.SSS} {m}", 0L)).build();

    private static final Logger infoLogger = XLog.tag("INFO").printers(
            new BatchedLogPrinter(FileUtil.LOG_DIRECTORY_FILE.getPath(), "info", "{d HH:mm:ss.SSS} {m}", 0L)).build();

    private static final Logger errorLogger = XLog.tag("ERROR").printers(
            new BatchedLogPrinter(FileUtil.LOG_DIRECTORY_FILE.getPath(), "error", "{d HH:mm:ss.SSS} {t}: {m}", 0L)).build();

    public static void i(String s) {
        // 运行日志是否写入由日志中心「运行日志」开关控制（不再受设置页旧开关影响）
        runtime(s);
    }

    public static void i(String tag, String s) {
        i(tag + ", " + s);
    }

    private static void runtime(String s) {
        try {
            if (LogConfig.isEnabled("runtime")) {
                runtimeLogger.i(s);
            }
        } catch (Throwable ignored) {
        }
    }

    /** 本轮动作条数计数（P18-A）：本轮该模块写了几条业务日志，由 ModelTask 开跑/收尾取数。 */
    /** v21238：改成 InheritableThreadLocal，模块线程里新开的子线程自动共享同一个计数数组 */
    private static final ThreadLocal<int[]> ACTION_COUNTER = new InheritableThreadLocal<>();
    /** v21233：跨线程兜底——非继承线程（线程池/宿主回调）里写的日志也算到最近开跑的这一轮 */
    private static volatile int[] CURRENT_ACTION_COUNTER;

    public static void startActionCount() {
        int[] c = new int[]{0};
        ACTION_COUNTER.set(c);
        CURRENT_ACTION_COUNTER = c;
    }

    public static int stopActionCount() {
        int[] c = ACTION_COUNTER.get();
        if (c == null) {
            c = CURRENT_ACTION_COUNTER;
        }
        int value = 0;
        if (c != null) {
            synchronized (c) {
                value = c[0];
            }
        }
        ACTION_COUNTER.remove();
        if (c != null && CURRENT_ACTION_COUNTER == c) {
            CURRENT_ACTION_COUNTER = null;
        }
        return value;
    }

    private static void countAction() {
        int[] c = ACTION_COUNTER.get();
        if (c == null) {
            c = CURRENT_ACTION_COUNTER;
        }
        if (c != null) {
            synchronized (c) {
                c[0]++;
            }
        }
    }

    public static void record(String str) {
        countAction();
        runtime(str);
        // 是否写入「全部记录」由日志中心开关控制（不再受设置页旧开关影响）
        if (!LogConfig.isEnabled("record")) {
            return;
        }
        recordLogger.i(str);
    }

    public static void system(String tag, String s) {
        if (LogConfig.isEnabled("system")) {
            systemLogger.i(tag + ", " + s);
        }
    }

    /** 不带来源标记的系统日志：消息本身已说明来源时用，行首不再多一截前缀。 */
    public static void system(String s) {
        if (LogConfig.isEnabled("system")) {
            systemLogger.i(s);
        }
    }

    public static void debug(String s) {
        if (CaptureSwitch.isDebugLogEnabled()) {
            debugLogger.d(s);
        }
    }

    /** 小程序/小游戏抓包记录（独立开关 + 独立文件，与抓包日志互不牵连） */
    public static void mini(String s) {
        if (CaptureSwitch.isMiniProgramEnabled()) {
            miniLogger.d(s);
        }
    }

    public static void forest(String s) {
        record(s);
        if (LogConfig.isEnabled("forest")) {
            forestLogger.i(s);
        }
    }

public static void stall(String s) {
        record(s);
        if (LogConfig.isEnabled("stall")) {
            stallLogger.i(s);
        }
    }

public static void orchard(String s) {
        record(s);
        if (LogConfig.isEnabled("orchard")) {
            orchardLogger.i(s);
        }
    }

public static void dodo(String s) {
        record(s);
        if (LogConfig.isEnabled("dodo")) {
            dodoLogger.i(s);
        }
    }

public static void ocean(String s) {
        record(s);
        if (LogConfig.isEnabled("ocean")) {
            oceanLogger.i(s);
        }
    }

public static void sports(String s) {
        record(s);
        if (LogConfig.isEnabled("sports")) {
            sportsLogger.i(s);
        }
    }

public static void member(String s) {
        record(s);
        if (LogConfig.isEnabled("member")) {
            memberLogger.i(s);
        }
    }

public static void protect(String s) {
        record(s);
        if (LogConfig.isEnabled("protect")) {
            protectLogger.i(s);
        }
    }

public static void switchVerify(String s) {
        record(s);
        if (LogConfig.isEnabled("switchVerify")) {
            switchVerifyLogger.i(s);
        }
    }

    private static final Logger goldenBeansLogger = XLog.tag("GOLDENBEANS").printers(
            new BatchedLogPrinter(FileUtil.LOG_DIRECTORY_FILE.getPath(), "goldenbeans", "{d HH:mm:ss.SSS} {m}", 0L)).build();

    /** 金豆模块日志（独立文件 goldenbeans.yyyy-MM-dd.log，日志中心「金豆」分组） */
    public static void goldenBeans(String s) {
        record(s);
        if (LogConfig.isEnabled("goldenbeans")) {
            goldenBeansLogger.i(s);
        }
    }

    /** 本线程本轮是否还有未处理完的任务（Love 金豆模块调用） */
    private static final ThreadLocal<Boolean> MODULE_UNRESOLVED = ThreadLocal.withInitial(() -> false);

    public static void resetUnresolved() {
        MODULE_UNRESOLVED.set(false);
    }

    public static void markUnresolved() {
        MODULE_UNRESOLVED.set(true);
    }

    public static boolean isUnresolved() {
        Boolean v = MODULE_UNRESOLVED.get();
        return v != null && v;
    }

    public static void farm(String s) {
        record(s);
        if (LogConfig.isEnabled("farm")) {
            farmLogger.i(s);
        }
    }

    public static void friend(String s) {
        record(s);
        if (LogConfig.isEnabled("friend")) {
            friendLogger.i(s);
        }
    }

    public static void other(String s) {
        record(s);
        if (LogConfig.isEnabled("other")) {
            otherLogger.i(s);
        }
    }

    /* 信息记录: 写入信息日志文件(界面"信息记录"查看)及运行日志, 不写入record记录日志(避免与forest/other等重复) */
    public static void info(String s) {
        runtime(s);
        if (LogConfig.isEnabled("info")) {
            infoLogger.i(s);
        }
    }

    /**
     * 信息记录数值展示: null(接口失败/字段缺失)显示空格, 读到真实值(含0)正常显示
     */
    public static String n(Integer value) {
        return value == null ? " " : Integer.toString(value);
    }

    /* 信息记录: 仅在信息日志文件追加一个空行, 用于分隔每轮模块执行的信息(绕过XLog时间戳前缀, 不写运行/记录日志) */
    public static void infoNewLine() {
        FileWriter writer = null;
        try {
            writer = new FileWriter(FileUtil.getInfoLogFile(), true);
            writer.write("\n");
        } catch (Throwable ignored) {
        } finally {
            if (writer != null) {
                try {
                    writer.close();
                } catch (Exception ignored) {
                }
            }
        }
    }

    public static void error(String s) {
        if (LogConfig.isEnabled("error")) {
            errorLogger.i(s);
        }
        runtime(s);  // 错误日志无条件写入 runtime，不受 recordRuntimeInfo 开关影响
    }

    public static void error(String tag, String s) {
        error(tag + ", " + s);
    }

    private static boolean isTaskCancelled(Throwable t) {
        Throwable cur = t;
        int depth = 0;
        while (cur != null && depth++ < 16) {
            if (cur instanceof io.github.stone.sesame.data.task.TaskCancelledException) {
                return true;
            }
            cur = cur.getCause();
        }
        return false;
    }

    public static void printStackTrace(Throwable t) {
        if (isTaskCancelled(t)) {
            return;
        }
        String str = android.util.Log.getStackTraceString(t);
        if (LogConfig.isEnabled("error")) {
            errorLogger.i(str);
        }
        runtime(str);
    }

    public static void printStackTrace(String tag, Throwable t) {
        if (isTaskCancelled(t)) {
            return;
        }
        String str = tag + ", " + android.util.Log.getStackTraceString(t);
        if (LogConfig.isEnabled("error")) {
            errorLogger.i(str);
        }
        runtime(str);
    }

    /** 记录异常：一次调用同时写异常日志与运行日志（Love 移植代码的 Log.err 兼容写法）。 */
    public static void err(String tag, String msg, Throwable t) {
        if (isTaskCancelled(t)) {
            return;
        }
        String str = tag + ", " + msg + "\n" + android.util.Log.getStackTraceString(t);
        if (LogConfig.isEnabled("error")) {
            errorLogger.i(str);
        }
        runtime(str);
    }

    public static String getLogFileName(String logName) {
        SimpleDateFormat sdf = DATE_FORMAT_THREAD_LOCAL.get();
        if (sdf == null) {
            sdf = new SimpleDateFormat("yyyy-MM-dd", Locale.getDefault());
        }
        return logName + "." + sdf.format(new Date()) + ".log";
    }

    public static String getFormatDateTime() {
        SimpleDateFormat simpleDateFormat = DATE_TIME_FORMAT_THREAD_LOCAL.get();
        if (simpleDateFormat == null) {
            simpleDateFormat = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault());
        }
        return simpleDateFormat.format(new Date());
    }

    public static String getFormatDate() {
        return getFormatDateTime().split(" ")[0];
    }

    public static String getFormatTime() {
        return getFormatDateTime().split(" ")[1];
    }

    /* //日期转换为时间戳 */
    public static long timeToStamp(String timers) {
        Date d = new Date();
        long timeStamp;
        try {
            SimpleDateFormat simpleDateFormat = OTHER_DATE_TIME_FORMAT_THREAD_LOCAL.get();
            if (simpleDateFormat == null) {
                simpleDateFormat = new SimpleDateFormat("yyyy.MM.dd HH:mm:ss", Locale.getDefault());
            }
            Date newD = simpleDateFormat.parse(timers);
            if (newD != null) {
                d = newD;
            }
        } catch (ParseException ignored) {
        }
        timeStamp = d.getTime();
        return timeStamp;
    }

    /**
     * 按文件大小分页的备份策略同名日志继续写入.: 当前日志文件达到maxSize后, 重命名为 名称.序号.log(如 runtime.2026-11-07.1.log), 再新建
     * 份数不限制(NO_LIMIT), 由 FileUtil.clearLog() 按保存天数统一清理.
     */
    public static class SizePagedBackupStrategy implements BackupStrategy2 {

        private final long maxSize;

        public SizePagedBackupStrategy(long maxSize) {
            this.maxSize = maxSize;
        }

        @Override
        public boolean shouldBackup(File file) {
            return file.length() >= maxSize;
        }

        @Override
        public int getMaxBackupIndex() {
            return NO_LIMIT;
        }

        @Override
        public String getBackupFileName(String fileName, int index) {
            int dot = fileName.lastIndexOf('.');
            if (dot <= 0) {
                return fileName + "." + index;
            }
            return fileName.substring(0, dot) + "." + index + fileName.substring(dot);
        }
    }

    public static class CustomDateFileNameGenerator implements FileNameGenerator {

        ThreadLocal<SimpleDateFormat> mLocalDateFormat = new ThreadLocal<SimpleDateFormat>() {

            @Override
            protected SimpleDateFormat initialValue() {
                return new SimpleDateFormat("yyyy-MM-dd", Locale.getDefault());
            }

        };

        private final String name;

        public CustomDateFileNameGenerator(String name) {
            this.name = name;
        }

        @Override
        public boolean isFileNameChangeable() {
            return true;
        }

        /**
         * Generate a file name which represent a specific date.
         */
        @Override
        public String generateFileName(int logLevel, long timestamp) {
            SimpleDateFormat sdf = mLocalDateFormat.get();
            if (sdf == null) {
                sdf = new SimpleDateFormat("yyyy-MM-dd", Locale.getDefault());
            }
            return name + "." + sdf.format(new Date(timestamp)) + ".log";
        }
    }

}
