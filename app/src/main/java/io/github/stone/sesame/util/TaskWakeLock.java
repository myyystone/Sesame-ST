package io.github.stone.sesame.util;

import android.content.Context;
import android.os.PowerManager;

import io.github.stone.sesame.hook.ApplicationHook;

/**
 * 任务级短时唤醒锁（P19 · D56，照 F 3.9.7 TaskWakeLock 原样移植）：
 * 只在「必须准点、且屏幕大概率已熄灭」的窗口里持有 PARTIAL_WAKE_LOCK，
 * 防止 CPU 深睡让宿主进程内的定时子任务（uptime 计时）一起停摆。
 *
 * <p>约束：锁按时长自动释放（默认上限 3 分钟），绝不长期持有；
 * 宿主未声明 WAKE_LOCK 权限时只记一行日志后放弃，不影响主流程。
 */
public final class TaskWakeLock {

    private static final String TAG = "TaskWakeLock";
    /** 单次持有的硬上限：超过这个时长说明排程有问题，宁可放弃也不拖垮耗电。 */
    private static final long MAX_HOLD_MS = 3 * 60_000L;

    private static PowerManager.WakeLock lock;

    private TaskWakeLock() {
    }

    /**
     * 持有唤醒锁直到 {@code durationMs} 到期（自动释放）。
     * 重复调用会先把旧锁放掉再拿新锁（用于窗口内续锁）。
     *
     * @param tag        标识，仅用于系统电池统计与日志
     * @param durationMs 需要 CPU 保持清醒的时长；非正数按 1 秒处理，最长 3 分钟
     */
    public static synchronized void hold(String tag, long durationMs) {
        Context context = ApplicationHook.getContext();
        if (context == null) {
            Log.i(TAG, "宿主上下文未就绪，跳过唤醒锁[" + tag + "]");
            return;
        }
        try {
            release();
            PowerManager manager = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
            if (manager == null) {
                return;
            }
            long hold = Math.max(1000L, Math.min(durationMs, MAX_HOLD_MS));
            lock = manager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Sesame:" + tag);
            lock.setReferenceCounted(false);
            lock.acquire(hold);
            Log.i(TAG, "已持有唤醒锁[" + tag + "] " + hold + "ms");
        } catch (Throwable t) {
            // 宿主没有 WAKE_LOCK 权限时这里会抛 SecurityException：放弃即可，定时任务照常跑
            Log.i(TAG, "唤醒锁不可用[" + tag + "]：" + t.getClass().getSimpleName());
            lock = null;
        }
    }

    /** 提前释放（窗口结束时调用；不调用也会按时长自动释放）。 */
    public static synchronized void release() {
        PowerManager.WakeLock current = lock;
        lock = null;
        if (current == null) {
            return;
        }
        try {
            if (current.isHeld()) {
                current.release();
            }
        } catch (Throwable ignored) {
        }
    }
}
