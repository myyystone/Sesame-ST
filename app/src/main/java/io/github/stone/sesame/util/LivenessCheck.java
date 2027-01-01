package io.github.stone.sesame.util;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.SystemClock;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * 低频存活巡检（P19 · D54，照 F 3.9.7 LivenessCheck 移植；只做「拉起」，不做退出原因记录）。
 *
 * <p>每 15 分钟由不精确重复闹钟叫醒 App，问一句「支付宝还在吗」：在就什么都不做，
 * 不在就用现成的静默广播把支付宝拉起来。用不精确闹钟：15 分钟级别的巡检差几分钟无所谓，
 * 不必申请精确闹钟权限、也不会在状态栏出现闹钟图标。整个过程无声（不响铃、不震动、不发通知）。
 *
 * <p>探活问话：App 发 {@code com.eg.android.AlipayGphone.sesame.status} 到支付宝包，
 * 宿主（ST 注入后注册的导出接收器）收到会回一条 {@code io.github.stone.sesame.status} 定向广播到
 * ST 包；只有活着的宿主才可能回包，避免把别的应用误判成「宿主还活着」而漏拉起。
 */
public final class LivenessCheck {

    public static final String ACTION = "io.github.stone.sesame.keepalive.liveness";

    /** 巡检间隔：15 分钟 */
    public static final long INTERVAL_MS = 15 * 60_000L;

    /** 探活等待：宿主在线时回包通常在百毫秒内，1.5 秒足够覆盖冷启动边缘 */
    private static final long PING_TIMEOUT_MS = 1500L;

    /** 宿主（支付宝）包名 */
    public static final String ALIPAY_PACKAGE = "com.eg.android.AlipayGphone";
    /** 问宿主在不在的动作（宿主动态注册的导出接收器） */
    public static final String ACTION_ASK = "com.eg.android.AlipayGphone.sesame.status";
    /** 宿主回包动作（宿主发往 ST 包，App 侧动态接收） */
    public static final String ACTION_REPLY = "io.github.stone.sesame.status";

    private static final int REQUEST_CODE = 0x5E5B;
    private static final String TAG = "Sesame-Liveness";

    private LivenessCheck() {
    }

    /** 排下一次巡检；重复排期会先取消旧的。打开首页、开机广播都调这个。 */
    public static void schedule(Context context) {
        if (context == null) {
            return;
        }
        try {
            Context app = context.getApplicationContext();
            AlarmManager manager = (AlarmManager) app.getSystemService(Context.ALARM_SERVICE);
            if (manager == null) {
                return;
            }
            PendingIntent pending = pendingIntent(app);
            manager.cancel(pending);
            long first = SystemClock.elapsedRealtime() + INTERVAL_MS;
            manager.setInexactRepeating(AlarmManager.ELAPSED_REALTIME_WAKEUP, first, INTERVAL_MS, pending);
        } catch (Throwable t) {
            android.util.Log.w(TAG, "存活巡检排期失败", t);
        }
    }

    public static void cancel(Context context) {
        if (context == null) {
            return;
        }
        try {
            AlarmManager manager = (AlarmManager) context.getApplicationContext()
                    .getSystemService(Context.ALARM_SERVICE);
            if (manager != null) {
                manager.cancel(pendingIntent(context.getApplicationContext()));
            }
        } catch (Throwable t) {
            android.util.Log.w(TAG, "取消存活巡检失败", t);
        }
    }

    /**
     * 问一句宿主在不在：发 status 问话，等最多 {@code timeoutMs} 有没有回包。
     * 会阻塞等待，必须在子线程调用。
     */
    public static boolean ping(Context context, long timeoutMs) {
        if (context == null) {
            return false;
        }
        Context app = context.getApplicationContext();
        final CountDownLatch latch = new CountDownLatch(1);
        final BroadcastReceiver receiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent intent) {
                latch.countDown();
            }
        };
        boolean registered = false;
        try {
            IntentFilter filter = new IntentFilter(ACTION_REPLY);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                app.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED);
            } else {
                app.registerReceiver(receiver, filter);
            }
            registered = true;
            Intent ask = new Intent(ACTION_ASK);
            ask.setPackage(ALIPAY_PACKAGE);
            app.sendBroadcast(ask);
            return latch.await(timeoutMs, TimeUnit.MILLISECONDS);
        } catch (Throwable t) {
            return false;
        } finally {
            if (registered) {
                try {
                    app.unregisterReceiver(receiver);
                } catch (Throwable ignored) {
                }
            }
        }
    }

    /**
     * 巡检一次：宿主在线就什么都不做，离线则用广播/界面把宿主拉起来。
     * 会阻塞等待探活回包，必须在子线程调用。
     */
    public static void checkAndRevive(Context context) {
        if (context == null) {
            return;
        }
        Context app = context.getApplicationContext();
        try {
            if (ping(app, PING_TIMEOUT_MS)) {
                android.util.Log.i(TAG, "巡检：支付宝在线");
                return;
            }
            android.util.Log.i(TAG, "巡检：支付宝不在，尝试拉起");
            KeepAliveHelper.wake(app, ALIPAY_PACKAGE, alipayWakeTargets(),
                    message -> android.util.Log.i(TAG, message));
        } catch (Throwable t) {
            android.util.Log.w(TAG, "巡检失败", t);
        }
    }

    /** 支付宝主进程里稳定存在的两个导出接收器（与钉钉侧保活 Alipay 用的是同一组）。 */
    public static List<KeepAliveHelper.WakeTarget> alipayWakeTargets() {
        List<KeepAliveHelper.WakeTarget> targets = new ArrayList<>();
        targets.add(new KeepAliveHelper.WakeTarget(
                ALIPAY_PACKAGE,
                "com.alipay.mobile.security.widget.receiver.WidgetJSAddReceiver",
                "com.alipay.widget.js.add"));
        targets.add(new KeepAliveHelper.WakeTarget(
                ALIPAY_PACKAGE,
                "com.alipay.android.msp.core.component.CertPayReceiver",
                "com.alipay.android.app.pay.certpay"));
        return targets;
    }

    private static PendingIntent pendingIntent(Context context) {
        Intent intent = new Intent(context, io.github.stone.sesame.ui.KeepAliveReceiver.class);
        intent.setAction(ACTION);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            flags |= PendingIntent.FLAG_IMMUTABLE;
        }
        return PendingIntent.getBroadcast(context, REQUEST_CODE, intent, flags);
    }
}
