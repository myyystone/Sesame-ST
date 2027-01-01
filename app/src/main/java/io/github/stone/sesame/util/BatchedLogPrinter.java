package io.github.stone.sesame.util;

import com.elvishew.xlog.flattener.Flattener2;
import com.elvishew.xlog.flattener.PatternFlattener;
import com.elvishew.xlog.printer.Printer;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 合批日志打印器（P20 D51，对齐 Love 1.7.1 的日志合批）。
 *
 * <p>取代 XLog 的 FilePrinter：各线程写日志只入队，一个共享后台线程每 300ms 把一批日志
 * 按目标文件拼成一段，一次写入、一次 flush，减少外部存储写次数。
 * 文件名、目录、行格式与原来完全一致（&lt;name&gt;.yyyy-MM-dd.log、PatternFlattener 同款格式串）；
 * maxSize &gt; 0 时（运行日志）写满后仍按原名+.N.log 分页备份。</p>
 *
 * <p>代价：日志最多晚 0.3 秒落盘；进程被杀的瞬间，最后 0.3 秒内的日志可能来不及写。
 * 写失败静默（日志不能影响业务流程）。</p>
 */
public final class BatchedLogPrinter implements Printer {

    /** 合批等待窗口：这段窗口内的日志一次写盘 */
    private static final long COALESCE_MS = 300L;
    /** 队列上限（防内存涨爆；满了就丢新日志） */
    private static final int MAX_QUEUE = 20000;

    private static final Object LOCK = new Object();
    private static final ArrayList<Record> QUEUE = new ArrayList<>();
    private static boolean workerStarted = false;

    private final String folderPath;
    private final String baseName;
    private final long maxSize;
    private final Flattener2 flattener;
    private final SimpleDateFormat dayFormat = new SimpleDateFormat("yyyy-MM-dd", Locale.getDefault());

    public BatchedLogPrinter(String folderPath, String baseName, String pattern, long maxSize) {
        this.folderPath = folderPath;
        this.baseName = baseName;
        this.maxSize = maxSize > 0L ? maxSize : 0L;
        this.flattener = new PatternFlattener(pattern);
    }

    @Override
    public void println(int logLevel, String tag, String msg) {
        try {
            Record r = new Record(System.currentTimeMillis(), logLevel, tag == null ? "" : tag,
                    msg == null ? "" : msg, this);
            synchronized (LOCK) {
                if (QUEUE.size() >= MAX_QUEUE) {
                    return;
                }
                QUEUE.add(r);
                if (!workerStarted) {
                    workerStarted = true;
                    Thread worker = new Thread(BatchedLogPrinter::workerLoop, "sesame-log-batch");
                    worker.setDaemon(true);
                    worker.start();
                }
                LOCK.notifyAll();
            }
        } catch (Throwable ignored) {
        }
    }

    private static final class Record {
        final long time;
        final int level;
        final String tag;
        final String msg;
        final BatchedLogPrinter owner;

        Record(long time, int level, String tag, String msg, BatchedLogPrinter owner) {
            this.time = time;
            this.level = level;
            this.tag = tag;
            this.msg = msg;
            this.owner = owner;
        }
    }

    private static void workerLoop() {
        while (true) {
            try {
                synchronized (LOCK) {
                    while (QUEUE.isEmpty()) {
                        LOCK.wait();
                    }
                }
                Thread.sleep(COALESCE_MS);
                List<Record> batch;
                synchronized (LOCK) {
                    batch = new ArrayList<>(QUEUE);
                    QUEUE.clear();
                }
                if (!batch.isEmpty()) {
                    writeBatch(batch);
                }
            } catch (InterruptedException ignored) {
                // 继续处理已入队的日志
            } catch (Throwable ignored) {
            }
        }
    }

    private static void writeBatch(List<Record> batch) {
        Map<String, StringBuilder> grouped = new LinkedHashMap<>();
        Map<String, BatchedLogPrinter> owners = new LinkedHashMap<>();
        for (Record r : batch) {
            try {
                String line = r.owner.format(r);
                String fileName = r.owner.baseName + "." + r.owner.dayFormat.format(new Date(r.time)) + ".log";
                String path = new File(r.owner.folderPath, fileName).getAbsolutePath();
                StringBuilder sb = grouped.get(path);
                if (sb == null) {
                    sb = new StringBuilder();
                    grouped.put(path, sb);
                    owners.put(path, r.owner);
                }
                sb.append(line);
                if (line.isEmpty() || line.charAt(line.length() - 1) != '\n') {
                    sb.append('\n');
                }
            } catch (Throwable ignored) {
            }
        }
        for (Map.Entry<String, StringBuilder> e : grouped.entrySet()) {
            try {
                File target = new File(e.getKey());
                File parent = target.getParentFile();
                if (parent != null && !parent.exists()) {
                    parent.mkdirs();
                }
                BatchedLogPrinter owner = owners.get(e.getKey());
                String text = e.getValue().toString();
                if (owner != null && owner.maxSize > 0L && target.exists()
                        && target.length() + text.getBytes(StandardCharsets.UTF_8).length >= owner.maxSize) {
                    pageOut(target);
                }
                FileOutputStream fos = new FileOutputStream(target, true);
                try {
                    fos.write(text.getBytes(StandardCharsets.UTF_8));
                    fos.flush();
                } finally {
                    try {
                        fos.close();
                    } catch (Throwable ignored) {
                    }
                }
            } catch (Throwable ignored) {
            }
        }
    }

    /** 运行日志写满分页：原名 + .N + 后缀（与 SizePagedBackupStrategy 同款命名） */
    private static void pageOut(File target) {
        try {
            String name = target.getName();
            int dot = name.lastIndexOf('.');
            String base = dot > 0 ? name.substring(0, dot) : name;
            String ext = dot > 0 ? name.substring(dot) : "";
            File dir = target.getParentFile();
            for (int i = 1; i < 10000; i++) {
                File backup = new File(dir, base + "." + i + ext);
                if (!backup.exists()) {
                    target.renameTo(backup);
                    return;
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private String format(Record r) {
        try {
            CharSequence s = flattener.flatten(r.time, r.level, r.tag, r.msg);
            return s == null ? r.msg : s.toString();
        } catch (Throwable t) {
            return r.msg;
        }
    }
}
