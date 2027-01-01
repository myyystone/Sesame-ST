package io.github.stone.sesame.ui;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import io.github.stone.sesame.util.LivenessCheck;

/**
 * 存活巡检落地（P19 · D54，照 F 3.9.7 KeepAliveReceiver 移植）：闹钟一到就起线程探活，离线则拉起支付宝。
 *
 * <p>探活要等 1.5 秒回包，不能占着 {@code onReceive} 的主线程，也不能用 {@code goAsync} 和闹钟抢超时窗口，
 * 这里直接起短命线程。
 */
public final class KeepAliveReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || !LivenessCheck.ACTION.equals(intent.getAction())) {
            return;
        }
        final Context app = context.getApplicationContext();
        Thread thread = new Thread(() -> LivenessCheck.checkAndRevive(app), "Sesame-Liveness");
        thread.setDaemon(true);
        thread.start();
    }
}
