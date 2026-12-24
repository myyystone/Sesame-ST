package io.github.stone.sesame.util;

import android.app.Application;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;

import java.io.File;
import java.util.List;

/**
 * 钉钉 / 支付宝 互相保活。
 *
 * <p>运行在宿主主进程内的后台线程：按上游 2.1.4 的语义定时互探（每 5 分钟发一次 ping，
 * 超过 12 分钟没有任何来自对方的回应即判掉线并尝试静默唤醒，唤醒后 2 分钟复查），
 * 但“心跳”不再经过共享目录里的文件，而是双向广播：
 * 本侧向对方包内动态注册的导出接收器发 {@link #ACTION_PING}，对方收到后回到
 * {@link #ACTION_PONG}，双方都以此刷新“对方最近回应时间”。</p>
 *
 * <p>这样不依赖任何存储权限（Android 11+ 跨应用读对方 Android/media 文件需要「所有文件
 * 访问权限」，宿主应用并未声明），也不受部分机型共享存储 mtime 不刷新的影响。只用公开 API：
 * Android 13+ 注册接收器带 RECEIVER_EXPORTED，旧版本走原重载；广播用 setPackage 定向并加
 * FLAG_RECEIVER_FOREGROUND 降低后台冻结导致的延迟。</p>
 *
 * <p>为便于后续跟随上游版本合并，{@link #start}、{@link #wake} 的签名与上游 2.1.4 一致；
 * ownHeartbeat / otherHeartbeat 两个参数仅为兼容保留，内部不再读写。</p>
 */
public final class KeepAliveHelper {

    /** 读取开关和保活检测间隔。 */
    public interface Source {
        boolean enabled();

        int intervalMinutes();
    }

    /** 日志输出，由各侧决定写入自己的运行日志。 */
    public interface Sink {
        void log(String message);
    }

    /** 一个可用于静默拉起的显式广播目标。 */
    public static final class WakeTarget {
        private final ComponentName component;
        private final String action;

        public WakeTarget(String packageName, String className, String action) {
            this.component = new ComponentName(packageName, className);
            this.action = action;
        }
    }

    private static final long TICK_MILLIS = 60_000L;
    /** 心跳探测周期：固定 5 分钟（对应上游每 5 分钟写一次心跳文件），不受保活开关影响。 */
    private static final long PING_INTERVAL_MILLIS = 5 * 60_000L;
    /** 存活判定阈值：固定 12 分钟没有任何来自对方的回应即认为掉线。 */
    private static final long PEER_TIMEOUT_MILLIS = 12 * 60_000L;
    /** 唤醒后多久复查对方是否已回应：2 分钟足够对方进程起来并回应首条 ping。 */
    private static final long VERIFY_AFTER_WAKE_MILLIS = 2 * 60_000L;
    /** 线程被休眠挂起的判定阈值，超过即视为设备刚从睡眠恢复。 */
    private static final long SLEEP_GAP_MILLIS = TICK_MILLIS * 3;
    /** 睡眠恢复后先等 90 秒再做掉线判定，避免把刚醒来还没回应的对方误判成死亡。 */
    private static final long WAKE_AFTER_SLEEP_DELAY_MILLIS = 90_000L;
    /** 心跳正常状态的日志间隔，避免每个 tick 都写日志。 */
    private static final long ALIVE_LOG_INTERVAL_MILLIS = 30 * 60_000L;

    /** 双向心跳广播动作：发往对方包内动态注册的导出接收器。 */
    public static final String ACTION_PING = "io.github.stone.sesame.keepalive.PING";
    public static final String ACTION_PONG = "io.github.stone.sesame.keepalive.PONG";

    private static volatile boolean started;
    /** 最近一次收到对方心跳（ping 或 pong）的时刻，由接收器更新；0 表示还没收到过。 */
    private static volatile long lastPeerSeen;
    /** 是否真的收到过对方至少一次心跳回应。 */
    private static volatile boolean peerReplied;

    private KeepAliveHelper() {
    }

    /**
     * 启动保活。签名与上游 2.1.4 保持一致，ownHeartbeat / otherHeartbeat 仅兼容保留。
     */
    public static void start(Context context, String otherPackage, File ownHeartbeat,
                             File otherHeartbeat, List<WakeTarget> wakeTargets,
                             Source source, Sink sink) {
        if (started || context == null) {
            return;
        }
        Context appContext = context.getApplicationContext() != null
                ? context.getApplicationContext() : context;
        // 只在宿主主进程运行，避免同应用多进程各起一条保活线程重复发广播、重复写日志
        if (!isMainProcess(appContext)) {
            return;
        }
        // 只安装了一个应用时无需互相保活，直接跳过检测
        if (!isPackageInstalled(appContext, otherPackage)) {
            sink.log("对方应用未安装，跳过保活检测");
            return;
        }
        if (!registerPingReceiver(appContext, otherPackage)) {
            sink.log("心跳接收器注册失败，跳过保活检测");
            return;
        }
        started = true;
        // 以启动时刻为基准，启动后 12 分钟内不会把还没回应过的对方误判为掉线
        lastPeerSeen = System.currentTimeMillis();
        Thread thread = new Thread(
                () -> loop(appContext, otherPackage, wakeTargets, source, sink),
                "Sesame-KeepAlive");
        thread.setDaemon(true);
        thread.start();
    }

    /** 当前进程是否宿主主进程（API 28+ 用 Application.getProcessName，旧系统读 /proc/self/cmdline）。 */
    private static boolean isMainProcess(Context context) {
        try {
            String pkg = context.getPackageName();
            String proc = null;
            if (Build.VERSION.SDK_INT >= 28) {
                try {
                    proc = Application.getProcessName();
                } catch (Throwable ignored) {
                }
            }
            if (proc == null || proc.isEmpty()) {
                try (java.io.FileInputStream in = new java.io.FileInputStream("/proc/self/cmdline")) {
                    byte[] buf = new byte[256];
                    int n = in.read(buf);
                    if (n > 0) {
                        int len = 0;
                        while (len < n && buf[len] != 0) {
                            len++;
                        }
                        proc = new String(buf, 0, len, "UTF-8");
                    }
                } catch (Throwable ignored) {
                }
            }
            return proc == null || proc.isEmpty() || pkg.equals(proc);
        } catch (Throwable t) {
            return true;
        }
    }

    /** 对方应用是否已安装（应用可见性受限时回退到启动入口判断）。 */
    private static boolean isPackageInstalled(Context context, String packageName) {
        if (packageName == null || packageName.isEmpty()) {
            return false;
        }
        try {
            context.getPackageManager().getPackageInfo(packageName, 0);
            return true;
        } catch (Throwable ignored) {
            // 继续用启动入口判断
        }
        try {
            return context.getPackageManager().getLaunchIntentForPackage(packageName) != null;
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * 注册动态导出的心跳接收器：收到对方 ping 立即回 pong，收到 ping/pong 都刷新对方存活时间。
     * 动态接收器不受 Android 8+ 隐式广播对清单接收器的限制。
     */
    private static boolean registerPingReceiver(Context context, String otherPackage) {
        try {
            IntentFilter filter = new IntentFilter();
            filter.addAction(ACTION_PING);
            filter.addAction(ACTION_PONG);
            BroadcastReceiver receiver = new BroadcastReceiver() {
                @Override
                public void onReceive(Context c, Intent intent) {
                    if (intent == null) {
                        return;
                    }
                    String action = intent.getAction();
                    if (ACTION_PING.equals(action)) {
                        lastPeerSeen = System.currentTimeMillis();
                        peerReplied = true;
                        sendPong(c, otherPackage);
                    } else if (ACTION_PONG.equals(action)) {
                        lastPeerSeen = System.currentTimeMillis();
                        peerReplied = true;
                    }
                }
            };
            if (Build.VERSION.SDK_INT >= 33) {
                context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED);
            } else {
                context.registerReceiver(receiver, filter);
            }
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private static void loop(Context context, String otherPackage, List<WakeTarget> wakeTargets,
                             Source source, Sink sink) {
        long lastTick = System.currentTimeMillis();
        long lastPing = 0L;
        long lastCheck = 0L;
        long lastWake = 0L;
        long wakeAt = 0L;
        long lastAliveLog = 0L;
        long judgeAllowedAt = 0L;
        while (!Thread.currentThread().isInterrupted()) {
            try {
                long now = System.currentTimeMillis();
                // 设备休眠 / 深度 Doze 时线程被挂起，恢复后先发 ping，并延迟 90 秒再做掉线判定
                boolean resumedFromSleep = now - lastTick > SLEEP_GAP_MILLIS;
                lastTick = now;
                if (resumedFromSleep) {
                    judgeAllowedAt = now + WAKE_AFTER_SLEEP_DELAY_MILLIS;
                }
                // 定时 ping：等同上游固定 5 分钟写心跳，不受保活开关影响
                if (lastPing == 0L || now - lastPing >= PING_INTERVAL_MILLIS) {
                    lastPing = now;
                    sendPing(context, otherPackage);
                }
                // 判活并唤醒：按设置间隔（默认 15 分钟）检查，超过 12 分钟无回应才唤醒
                int interval = Math.max(1, source.intervalMinutes());
                if (now >= judgeAllowedAt && source.enabled()
                        && now - lastCheck >= interval * 60_000L) {
                    lastCheck = now;
                    if (now - lastPeerSeen > PEER_TIMEOUT_MILLIS
                            && now - lastWake >= interval * 60_000L) {
                        lastWake = now;
                        wakeAt = now;
                        sink.log("超过" + (PEER_TIMEOUT_MILLIS / 60_000L)
                                + "分钟未收到对方心跳, 判定对方未运行");
                        wake(context, otherPackage, wakeTargets, sink);
                    }
                }
                // 唤醒后 2 分钟复查：对方已回应则保活生效
                if (wakeAt > 0L && now - wakeAt >= VERIFY_AFTER_WAKE_MILLIS) {
                    boolean alive = lastPeerSeen > wakeAt;
                    wakeAt = 0L;
                    sink.log(alive ? "唤醒后收到对方心跳回应, 保活生效"
                            : "唤醒后2分钟仍无对方心跳回应");
                }
                // 心跳正常时定期出一条状态，证明双向链路正常（每 30 分钟一条）
                long age = now - lastPeerSeen;
                if (peerReplied && age <= PEER_TIMEOUT_MILLIS
                        && (lastAliveLog == 0L
                        || now - lastAliveLog >= ALIVE_LOG_INTERVAL_MILLIS)) {
                    lastAliveLog = now;
                    sink.log("互保心跳正常: 最近" + Math.max(0L, age / 1000L) + "秒内有对方回应");
                }
            } catch (Throwable ignored) {
                // 单次异常不影响后续轮询
            }
            try {
                Thread.sleep(TICK_MILLIS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    private static void sendPing(Context context, String otherPackage) {
        try {
            Intent intent = new Intent(ACTION_PING);
            intent.setPackage(otherPackage);
            intent.addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES
                    | Intent.FLAG_RECEIVER_FOREGROUND);
            context.sendBroadcast(intent);
        } catch (Throwable ignored) {
        }
    }

    private static void sendPong(Context context, String otherPackage) {
        try {
            Intent intent = new Intent(ACTION_PONG);
            intent.setPackage(otherPackage);
            intent.addFlags(Intent.FLAG_RECEIVER_FOREGROUND);
            context.sendBroadcast(intent);
        } catch (Throwable ignored) {
        }
    }

    /**
     * 支付宝共享目录中的心跳文件路径（仅保持上游 API 兼容，内部不再读写）。
     */
    public static File getAlipayHeartbeatFile() {
        return new File(FileUtil.MAIN_DIRECTORY_FILE, "keepalive_heartbeat");
    }

    /**
     * 钉钉共享目录中的心跳文件路径（仅保持上游 API 兼容，内部不再读写）。
     */
    public static File getDingTalkHeartbeatFile() {
        return new File(io.github.stone.sesame.dingtalk.DdConfig.getBaseDirectory(),
                "keepalive_heartbeat");
    }

    /** 不检查心跳，直接尝试拉起对端；供超时判定、开机和静态闹钟恢复入口复用。 */
    public static void wake(Context context, String otherPackage,
                            List<WakeTarget> wakeTargets, Sink sink) {
        String lastError = null;
        boolean sent = false;
        if (wakeTargets != null) {
            // 逐个发送而不是命中即停：不同版本里可用的接收器不同，
            // 不存在的组件不会抛异常，只有全部发送才能覆盖各版本。
            for (WakeTarget target : wakeTargets) {
                try {
                    sendWakeBroadcast(context, target);
                    sent = true;
                } catch (Throwable t) {
                    lastError = t.getClass().getSimpleName() + " " + t.getMessage();
                }
            }
        }
        if (sent) {
            sink.log("已向对方发送静默唤醒广播");
            return;
        }
        if (lastError != null) {
            sink.log("静默唤醒广播被拒绝: " + lastError);
        }
        // 静默方式都不可用时，最后尝试启动对端界面
        Intent launch;
        try {
            launch = context.getPackageManager().getLaunchIntentForPackage(otherPackage);
        } catch (Throwable t) {
            launch = null;
        }
        if (launch == null) {
            sink.log("无法获取对方启动入口，可能受应用可见性限制");
            return;
        }
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        try {
            context.startActivity(launch);
            sink.log("静默唤醒失败，已尝试启动对方界面");
        } catch (Throwable t) {
            sink.log("启动失败: " + t.getClass().getSimpleName() + " " + t.getMessage());
        }
    }

    /**
     * 显式广播到对方已导出的接收器。
     * FLAG_INCLUDE_STOPPED_PACKAGES 允许投递给被停止的应用，这是能拉起被杀进程的关键。
     */
    private static void sendWakeBroadcast(Context context, WakeTarget target) {
        Intent intent = new Intent();
        intent.setComponent(target.component);
        if (target.action != null && !target.action.isEmpty()) {
            intent.setAction(target.action);
        }
        intent.addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES);
        context.sendBroadcast(intent);
    }
}
