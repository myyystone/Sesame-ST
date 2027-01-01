package io.github.stone.sesame.ui;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import io.github.stone.sesame.util.KeepAliveHelper;
import io.github.stone.sesame.util.LivenessCheck;

/**
 * 秒杀唤醒闹钟落地（P19 · D56 配套）：到点先探活——支付宝在就不打扰（秒杀任务早排好了），
 * 不在就把它拉起来（静默广播优先，不行再退回启动界面），最后排好下一次。
 */
public final class SecKillWakeReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || !SecKillWake.ACTION.equals(intent.getAction())) {
            return;
        }
        final Context app = context.getApplicationContext();
        Thread thread = new Thread(() -> {
            try {
                if (!LivenessCheck.ping(app, 1500L)) {
                    android.util.Log.i(SecKillWake.TAG, "秒杀唤醒：支付宝不在，尝试拉起");
                    KeepAliveHelper.wake(app, LivenessCheck.ALIPAY_PACKAGE,
                            LivenessCheck.alipayWakeTargets(),
                            message -> android.util.Log.i(SecKillWake.TAG, "秒杀唤醒：" + message));
                } else {
                    android.util.Log.i(SecKillWake.TAG, "秒杀唤醒：支付宝在线，不打扰");
                }
            } catch (Throwable t) {
                android.util.Log.w(SecKillWake.TAG, "秒杀唤醒失败", t);
            } finally {
                SecKillWake.rescheduleSaved(app);
            }
        }, "Sesame-SecKillWake");
        thread.setDaemon(true);
        thread.start();
    }
}
