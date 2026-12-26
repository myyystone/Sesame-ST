package io.github.stone.sesame.util;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.os.Build;
import android.os.PowerManager;

import io.github.stone.sesame.hook.ApplicationHook;

/**
 * v21167 P2：网络就绪探测与唤醒（自 F 3.8.1.2 NetworkUtil 精简移植）。
 *
 * <p>背景：设备深睡后系统省电策略会关掉 WiFi 射频、挂起移动数据，
 * 闹钟唤醒（RTC_WAKEUP）只保证 CPU 醒，不保证无线电已恢复。
 * 此时立刻发 RPC 会打在链路空档上，探活失败。
 *
 * <p>设计原则：
 * ①「判未就绪」只用来决定等不等，不作为放弃本轮的依据；
 * ② 取不到信息时按「已就绪」处理，宁可照常跑一轮；
 * ③ 亮屏 45 秒内不重复，防止多处调用叠加唤醒锁。
 */
public final class NetworkUtil {

    /** 网络就绪轮询间隔 */
    private static final long POLL_INTERVAL_MS = 1000L;

    /** 上次亮屏时间戳：45 秒内不重复点（防叠加唤醒锁） */
    private static long lastWakeScreenAt = 0L;

    /** 主动拉起网络的请求；等待窗口结束后要撤掉，否则一直占系统资源 */
    private static ConnectivityManager.NetworkCallback wakeCallback;

    private NetworkUtil() {
    }

    /**
     * 当前网络是否已就绪（能正常收发数据）。
     * 判据用 NET_CAPABILITY_VALIDATED（系统已验证链路可用），
     * 老系统/定制 ROM 不回报该标志时退回「有 WiFi/移动数据/以太网」的宽松判定。
     */
    public static boolean isNetworkReady() {
        try {
            Context context = ApplicationHook.getContext();
            if (context == null) {
                return true;
            }
            ConnectivityManager cm = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) {
                return true;
            }
            Network network = cm.getActiveNetwork();
            if (network == null) {
                return false;
            }
            NetworkCapabilities caps = cm.getNetworkCapabilities(network);
            if (caps == null) {
                return false;
            }
            if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
                return false;
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
                    && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) {
                return true;
            }
            return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                    || caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
                    || caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET);
        } catch (Throwable ignored) {
            return true;
        }
    }

    /**
     * 主动请求系统把网络拉起来：唤醒 WiFi 射频 / 重新激活移动数据。
     * 相当于替用户「点一下」重连；请求存续期间系统会维持网络。
     * 需要宿主（支付宝）持有的 CHANGE_NETWORK_STATE 权限，拿不到静默放弃。
     */
    public static synchronized void wakeNetwork() {
        try {
            Context context = ApplicationHook.getContext();
            if (context == null) {
                return;
            }
            ConnectivityManager cm = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) {
                return;
            }
            releaseWakeRequest(cm);
            NetworkRequest request = new NetworkRequest.Builder()
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    .build();
            wakeCallback = new ConnectivityManager.NetworkCallback() {
                private volatile boolean availableLogged = false;

                @Override
                public void onAvailable(Network network) {
                    if (!availableLogged) {
                        availableLogged = true;
                        Log.record("网络唤醒#系统已分配可用网络");
                    }
                }

                @Override
                public void onUnavailable() {
                    Log.record("网络唤醒#系统无法建立网络（onUnavailable）");
                }
            };
            cm.requestNetwork(request, wakeCallback);
            Log.record("网络唤醒#已向系统请求建立网络");
        } catch (Throwable t) {
            wakeCallback = null;
            Log.record("网络唤醒失败#" + t.getClass().getSimpleName() + ":" + t.getMessage());
        }
    }

    /** 撤掉 wakeNetwork() 的网络请求；幂等，可重复调用 */
    public static synchronized void releaseWakeRequest() {
        try {
            Context context = ApplicationHook.getContext();
            if (context == null) {
                wakeCallback = null;
                return;
            }
            ConnectivityManager cm = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) {
                wakeCallback = null;
                return;
            }
            releaseWakeRequest(cm);
        } catch (Throwable ignored) {
            wakeCallback = null;
        }
    }

    private static void releaseWakeRequest(ConnectivityManager cm) {
        if (wakeCallback == null) {
            return;
        }
        try {
            cm.unregisterNetworkCallback(wakeCallback);
        } catch (Throwable ignored) {
            // 已注册过或系统已回收，都无需处理
        } finally {
            wakeCallback = null;
        }
    }

    /**
     * 点亮屏幕，把设备从深度睡眠里拽出来。
     * 深度休眠会连应用的网络请求一起停掉，requestNetwork 也未必拉得回；
     * 亮屏会打断深度休眠，给网络重连一个机会。
     * acquire(timeout) 到点自动释放，不会泄漏；45 秒内重复调用直接跳过。
     */
    public static void wakeScreen(long holdMillis) {
        try {
            Context context = ApplicationHook.getContext();
            if (context == null) {
                Log.record("亮屏#context 为空，放弃");
                return;
            }
            long now = System.currentTimeMillis();
            if (now - lastWakeScreenAt < 45_000L) {
                Log.record("亮屏#" + (45_000L - (now - lastWakeScreenAt)) / 1000L + " 秒内刚点亮过，跳过");
                return;
            }
            lastWakeScreenAt = now;
            PowerManager pm = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
            if (pm == null) {
                Log.record("亮屏#PowerManager 为空，放弃");
                return;
            }
            // ACQUIRE_CAUSES_WAKEUP：获取锁的同时立刻点亮屏幕
            PowerManager.WakeLock lock = pm.newWakeLock(
                    PowerManager.SCREEN_BRIGHT_WAKE_LOCK | PowerManager.ACQUIRE_CAUSES_WAKEUP,
                    "sesame-ST:networkFailWakeScreen");
            lock.setReferenceCounted(false);
            lock.acquire(holdMillis);
            Log.record("亮屏#已点亮，保持" + holdMillis + "ms");
        } catch (Throwable t) {
            Log.record("亮屏失败#" + t.getClass().getSimpleName() + ":" + t.getMessage());
        }
    }

    /**
     * 等网络就绪，最长等 timeoutMillis 毫秒。
     *
     * @return true=已就绪；false=超时仍未就绪（调用方仍应继续执行，不当作放弃依据）
     */
    public static boolean awaitNetworkReady(long timeoutMillis) {
        if (timeoutMillis <= 0 || isNetworkReady()) {
            return isNetworkReady();
        }
        long deadline = System.currentTimeMillis() + timeoutMillis;
        while (System.currentTimeMillis() < deadline) {
            TimeUtil.sleep(POLL_INTERVAL_MS);
            if (isNetworkReady()) {
                return true;
            }
        }
        return false;
    }
}
