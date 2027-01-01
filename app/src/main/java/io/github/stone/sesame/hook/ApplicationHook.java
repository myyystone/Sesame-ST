package io.github.stone.sesame.hook;

import static io.github.stone.sesame.hook.SimplePageManager.addHandler;
import static io.github.stone.sesame.hook.SimplePageManager.enableWindowMonitoring;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlarmManager;
import android.app.Application;
import android.app.Dialog;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.app.AlertDialog;

import de.robv.android.xposed.XC_MethodHook;

import androidx.fragment.app.Fragment;

import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.net.URLDecoder;
import java.util.Objects;
import java.util.Set;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.IXposedHookZygoteInit;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XC_MethodReplacement;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;
import io.github.stone.sesame.BuildConfig;
import io.github.stone.sesame.data.AccountSwitchConfig;
import io.github.stone.sesame.data.ConfigV2;
import io.github.stone.sesame.data.Model;
import io.github.stone.sesame.data.RunType;
import io.github.stone.sesame.data.TokenConfig;
import io.github.stone.sesame.data.ViewAppInfo;
import io.github.stone.sesame.data.task.BaseTask;
import io.github.stone.sesame.data.task.ModelTask;
import io.github.stone.sesame.dingtalk.DdHostEntry;
import io.github.stone.sesame.entity.AlipayVersion;
import io.github.stone.sesame.entity.FriendWatch;
import io.github.stone.sesame.entity.RpcEntity;
import io.github.stone.sesame.model.base.TaskCommon;
import io.github.stone.sesame.model.extensions.TestRpc;
import io.github.stone.sesame.data.SettingsStore;
import io.github.stone.sesame.model.task.antMember.AntMemberRpcCall;
import io.github.stone.sesame.model.task.friend.FriendCleanup;
import io.github.stone.sesame.rpc.bridge.NewRpcBridge;
import io.github.stone.sesame.rpc.bridge.OldRpcBridge;
import io.github.stone.sesame.rpc.bridge.RpcBridge;
import io.github.stone.sesame.rpc.bridge.RpcVersion;
import io.github.stone.sesame.rpc.intervallimit.RpcIntervalLimit;
import io.github.stone.sesame.util.ClassUtil;
import io.github.stone.sesame.util.FileUtil;
import io.github.stone.sesame.util.FeatureFlagStore;
import io.github.stone.sesame.model.task.antGame.MiniGameVendorReporter;
import io.github.stone.sesame.util.Log;
import io.github.stone.sesame.util.NetworkUtil;

import io.github.stone.sesame.util.NotificationUtil;
import io.github.stone.sesame.util.PermissionUtil;
import io.github.stone.sesame.util.Statistics;
import io.github.stone.sesame.util.Status;
import io.github.stone.sesame.util.StringUtil;
import io.github.stone.sesame.util.TimeUtil;
import io.github.stone.sesame.util.idMap.UserIdMap;
import lombok.Getter;

public class ApplicationHook implements IXposedHookLoadPackage, IXposedHookZygoteInit {

    private static final String TAG = ApplicationHook.class.getSimpleName();

    /** v21119 ST 账号列表手动直切指令(支付宝进程内处理) */
    public static final String ACTION_ALIPAY_MANUAL_SWITCH =
            "com.eg.android.AlipayGphone.sesame.manualSwitch";

    /** 宿主包名校验只执行一次，等价于原 libsesame.so 的 JNI_OnLoad 只执行一次 */
    private static final AtomicBoolean HOST_CHECKED = new AtomicBoolean(false);

    /** zygote 入口（无临时 hook 需求时留空实现） */
    @Override
    public void initZygote(StartupParam startupParam) {
    }

    /**
     * 等价替换原 libsesame.so 在支付宝分支的「芝麻开门:阿里巴巴」提示。
     * 注意：必须在 mainHandler 初始化之后调用，否则 Toast 会静默失败。
     */
    private static void checkHostPackage(Context context) {
        if (context == null || !HOST_CHECKED.compareAndSet(false, true)) {
            return;
        }
        String pkg = context.getPackageName();
        if (ClassUtil.PACKAGE_NAME.equals(pkg)) {
            Toast.show("芝麻开门:阿里巴巴", true);
        } else if (BuildConfig.APPLICATION_ID.equals(pkg)) {
            // 芝麻粒自身进程，不提示
        } else {
            Toast.show("芝麻关门:四十大盗(" + pkg + ")", true);
        }
    }

    @Getter
    private static final String modelVersion = BuildConfig.VERSION_NAME;

    private static final Map<Object, Object[]> rpcHookMap = new ConcurrentHashMap<>();

    private static final Map<String, PendingIntent> wakenAtTimeAlarmMap = new ConcurrentHashMap<>();

    @Getter
    private static ClassLoader classLoader = null;

    @Getter
    private static Object microApplicationContextObject = null;

    // 新增：全局静态变量，存储当前进程名
    public static String processName; // 供其他方法（如 startIfNeeded）调用

    @Getter
    private static Context context = null; // 全局上下文，对应 Kotlin 的 appContext
    @SuppressLint("StaticFieldLeak")
    private static Service service; // 目标 Service 实例，也是 Context 子类

    @Getter
    private static AlipayVersion alipayVersion = new AlipayVersion("");

    @Getter
    private static volatile boolean hooked = false;

    private static volatile boolean init = false;

    /** 验证/账号限制 Hook 是否已有后台任务在执行，避免重复提交。 */
    private static final AtomicBoolean featureHooksScheduled = new AtomicBoolean();

    private static volatile Calendar dayCalendar;

    @Getter
    private static volatile boolean offline = false;

    @Getter
    private static final AtomicInteger reLoginCount = new AtomicInteger(0);

    @Getter
    private static Handler mainHandler;

    /** 已排定的下一轮执行任务，重新初始化时需取消，避免旧定时器重复触发。 */
    private static Runnable delayedExecRunnable;

    private static BaseTask mainTask;

    /** v21119 手动直切去重(界面每秒重发同一 reqId, 同一请求只切一次) */
    private static final Object MANUAL_SWITCH_LOCK = new Object();
    private static String manualSwitchActiveReq = "";
    private static String manualSwitchLastReq = "";
    private static String manualSwitchLastStatus = "";
    private static String manualSwitchLastMsg = "";

    /** 自动切号调度器与宿主交互入口。 */
    private final AccountSwitchController.Host accountSwitchHost =
            new AccountSwitchController.Host() {
                @Override
                public String currentUid() {
                    return getUserId();
                }

                @Override
                public boolean isReadyForSwitch() {
                    return init && !offline && service != null && getUserId() != null;
                }

                @Override
                public boolean initialize(String uid, boolean startMain) {
                    String current = getUserId();
                    if (!StringUtil.isEmpty(uid) && !uid.equals(current)) {
                        // 实际登录账号还没切过来时不能初始化，否则会把上一个账号的配置加载进内存
                        Log.switchVerify("自动切号🔄️ 已登录账号与目标不一致，跳过配置加载: 目标["
                                + uid + "] 实际[" + current + "]");
                        return false;
                    }
                    // 自动切号不像 onResume 手动切换那样经过 init=false 的放通分支；
                    // init 若还是上一账号的 true，initHandler 会直接返回，新账号既不会加载配置，
                    // 也不会触发 onAccountRunStarted，导致切号间隔继续沿用旧起点、连续切号。
                    init = false;
                    return initHandler(true, startMain);
                }

                @Override
                public void pause() {
                    try {
                        mainTask.stopTask();
                    } catch (Throwable t) {
                        Log.printStackTrace(TAG + "#暂停主任务失败", t);
                    }
                    ModelTask.stopAllTask();
                    // 任务停止后把当前账号的内存配置落盘，保证切完号后 UI 从磁盘读到的是最新配置
                    try {
                        ConfigV2.save(UserIdMap.getCurrentUid(), false);
                    } catch (Throwable t) {
                        Log.printStackTrace(TAG + "#切号前保存配置失败", t);
                    }
                    try {
                        Statistics.save();
                    } catch (Throwable t) {
                        Log.printStackTrace(TAG + "#切号前保存统计失败", t);
                    }
                }

                @Override
                public void resume() {
                    offline = false;
                    String uid = getUserId();
                    // 失败恢复：登录账号与内存配置不一致（切号已生效但初始化失败/登录态抖动）时，
                    // 按实际登录的账号重新加载配置，避免用上一个账号的配置继续跑任务
                    if (!StringUtil.isEmpty(uid) && !uid.equals(UserIdMap.getCurrentUid())) {
                        Log.switchVerify("自动切号🔄️ 恢复运行：登录账号与内存配置不一致，重新加载配置");
                        if (initHandler(true, true)) {
                            return;
                        }
                    }
                    AccountSwitchController.onAccountRunStarted(uid);
                    execHandler();
                }
            };

    /** 切号/重登期间会被置空，所有静态 RPC 入口都要按「未就绪」处理，不能直接调用。 */
    private static volatile RpcBridge rpcBridge;

    @Getter
    private static RpcVersion rpcVersion;

    private static PowerManager.WakeLock wakeLock;

    // ========== v21167 P2-1：WiFi 锁（只在任务执行窗口持有，空闲自动释放） ==========
    private static android.net.wifi.WifiManager.WifiLock wifiLock;
    private static boolean wifiLockWarned = false;
    /** WiFi 锁空闲释放倒计时：每轮任务/闹钟唤醒都会刷新；15 分钟无活动自动释放，让 WiFi 回省电 */
    private static final long WIFI_LOCK_HOLD_MS = 15 * 60_000L;
    /** v21167 P2-2：断网恢复时亮屏与等待网络就绪的时长 */
    private static final long NETWORK_RECOVER_WAIT_MS = 30_000L;
    private static final Runnable WIFI_LOCK_RELEASE = ApplicationHook::releaseWifiLock;

    /** v21167 P2：给 NetworkUtil 等工具类提供全局上下文 */
    public static Context getContext() {
        return context;
    }

    /**
     * v21167 P2-1：申请 WiFi 锁并刷新释放倒计时。
     * 只在执行窗口持有：每次调用把「15 分钟后自动释放」重新排期，
     * 任务连续进行时锁一直在，空闲 15 分钟自动放——不需要判断任务是否存活。
     * 开关 net_keepWifiOnWake 关闭时完全不动，行为与旧版一致。
     */
    private static synchronized void keepWifiForRound() {
        try {
            if (!Boolean.TRUE.equals(SettingsStore.getNetKeepWifiOnWake().getValue())) {
                return;
            }
            if (mainHandler != null) {
                mainHandler.removeCallbacks(WIFI_LOCK_RELEASE);
                mainHandler.postDelayed(WIFI_LOCK_RELEASE, WIFI_LOCK_HOLD_MS);
            }
            if (wifiLock != null && wifiLock.isHeld()) {
                return;
            }
            Context ctx = context != null ? context : service;
            if (ctx == null) {
                return;
            }
            android.net.wifi.WifiManager wm =
                    (android.net.wifi.WifiManager) ctx.getSystemService(Context.WIFI_SERVICE);
            if (wm == null) {
                return;
            }
            // WIFI_MODE_FULL 即可：不强制 HIGH_PERF，半夜跑几分钟没必要拉满功耗
            wifiLock = wm.createWifiLock(android.net.wifi.WifiManager.WIFI_MODE_FULL, "Sesame-ST:WifiKeepAlive");
            wifiLock.setReferenceCounted(false);
            wifiLock.acquire();
            wifiLockWarned = false;
            Log.record("WiFi锁#已申请，" + (WIFI_LOCK_HOLD_MS / 60_000L) + " 分钟无活动自动释放");
        } catch (Throwable t) {
            if (!wifiLockWarned) {
                wifiLockWarned = true;
                Log.record("WiFi锁申请失败#" + t.getClass().getSimpleName() + ":" + t.getMessage());
            }
        }
    }

    /** v21167 P2-1：释放 WiFi 锁并撤销释放倒计时；幂等可重复调用 */
    private static synchronized void releaseWifiLock() {
        try {
            if (mainHandler != null) {
                mainHandler.removeCallbacks(WIFI_LOCK_RELEASE);
            }
            if (wifiLock != null) {
                if (wifiLock.isHeld()) {
                    wifiLock.release();
                    Log.record("WiFi锁#已释放");
                }
                wifiLock = null;
            }
        } catch (Throwable t) {
            Log.printStackTrace(TAG, t);
        }
    }

    /**
     * v21167 P2-2：探活失败时的断网恢复——亮屏打断深度休眠 + 主动拉网 + 最多等 30 秒。
     * 开关 net_wakeScreenOnNetworkFail 关闭时直接返回，行为与旧版完全一致（原来就直接 reLogin）。
     * 只插入恢复环节，不改 reLogin 主流程；恢复成不成都由调用方继续原逻辑。
     */
    private static void handleNetworkRecover() {
        try {
            if (!Boolean.TRUE.equals(SettingsStore.getNetWakeScreenOnNetworkFail().getValue())) {
                return;
            }
            Log.record("断网恢复#探活失败，尝试亮屏+拉网抢救");
            NetworkUtil.wakeNetwork();
            NetworkUtil.wakeScreen(NETWORK_RECOVER_WAIT_MS);
            boolean ready = NetworkUtil.awaitNetworkReady(NETWORK_RECOVER_WAIT_MS);
            Log.record("断网恢复#等待结束，网络" + (ready ? "已就绪" : "仍未就绪（照常走原流程）"));
        } catch (Throwable t) {
            Log.printStackTrace(TAG, t);
        }
    }

    private static PendingIntent alarm0Pi;

    private static XC_MethodHook.Unhook rpcRequestUnhook;

    private static XC_MethodHook.Unhook rpcResponseUnhook;

    private static BroadcastReceiver broadcastReceiver = null;

    private static volatile boolean broadcastReceiverRegistered = false;

    public static void setOffline(boolean offline) {
        ApplicationHook.offline = offline;
    }

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) {
        // 先提取进程名并赋值给全局变量
        processName = lpparam.processName; // 新增：将 Xposed 提供的进程名赋值给全局变量
        // 注入探针：无条件记录（不依赖开关/配置/context），用于确认小程序子进程是否被 Xposed 注入
        try {
            XposedBridge.log("[Sesame] inject pkg=" + lpparam.packageName
                    + " proc=" + lpparam.processName + " ver=" + modelVersion);
        } catch (Throwable ignored) {
        }
        try {
            Log.debug("Xposed注入: pkg=" + lpparam.packageName
                    + " proc=" + lpparam.processName + " ver=" + modelVersion);
        } catch (Throwable ignored) {
        }
        // 钉钉: 仅主进程部署“贴贴浇水/浇水”核心, 失败不影响支付宝侧
        if (DdHostEntry.PACKAGE_NAME.equals(lpparam.packageName)
                && DdHostEntry.PACKAGE_NAME.equals(lpparam.processName)) {
            try {
                DdHostEntry.install(lpparam);
            } catch (Throwable t) {
                Log.printStackTrace(TAG, t);
            }
            return;
        }
        // Hook验证码关闭功能
        if (Objects.equals(BuildConfig.APPLICATION_ID, lpparam.packageName)) {
            try {
                XposedHelpers.callStaticMethod(lpparam.classLoader.loadClass(ViewAppInfo.class.getName()), "setRunTypeByCode", RunType.MODEL.getCode());
            } catch (ClassNotFoundException e) {
                Log.printStackTrace(e);
            }
        } else if (ClassUtil.PACKAGE_NAME.equals(lpparam.packageName) && ClassUtil.PACKAGE_NAME.equals(lpparam.processName)) {
            if (hooked) {
                return;
            }
            classLoader = lpparam.classLoader;


            XposedHelpers.findAndHookMethod(Application.class, "attach", Context.class, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) throws Throwable {
                    context = (Context) param.args[0];
                    // 主进程启动即注册状态广播接收器, 不再只依赖 RuntimePowerService.onCreate
                    // (服务未启动时状态探测没人回包, 模块状态会被误显示为"已关闭")
                    try {
                        registerBroadcastReceiver(context);
                    } catch (Throwable t) {
                        Log.printStackTrace(TAG, t);
                    }
                    alipayVersion = new AlipayVersion(context.getPackageManager().getPackageInfo(context.getPackageName(), 0).versionName);
                    // 各初始化独立try-catch, 互不影响, 避免一个失败导致AuthCodeHelper未初始化
                    try {
                        AlipayMiniMarkHelper.init(classLoader);
                    } catch (Throwable t) {
                        Log.printStackTrace(t);
                    }
                    try {
                        AuthCodeHelper.init(classLoader);
                        // 反射调用授权服务可能较慢，放到后台线程，避免阻塞宿主启动/登录
                        runInBackground("Sesame-AuthCode",
                                () -> AuthCodeHelper.getAuthCode("2021005114632037"));
                    } catch (Throwable t) {
                        Log.printStackTrace(t);
                    }
                    // 体育游乐记（Love 1.6.1）：MTOP/HTTP 观察点，延后挂载等宿主服务就绪
                    try {
                        new Handler(Looper.getMainLooper()).postDelayed(() -> {
                            try {
                                // v21174 P5-2：trace 独立开关，关=不挂观察点
                                if (io.github.stone.sesame.util.CaptureSwitch.isTraceEnabled()) {
                                    MtopTraceHook.schedule(classLoader, new Handler(Looper.getMainLooper()));
                                }
                            } catch (Throwable ignored) {
                            }
                        }, 1000L);
                        new Handler(Looper.getMainLooper()).postDelayed(() -> {
                            try {
                                if (io.github.stone.sesame.util.CaptureSwitch.isTraceEnabled()) {
                                    HttpTraceHook.schedule(classLoader, new Handler(Looper.getMainLooper()));
                                }
                            } catch (Throwable ignored) {
                            }
                        }, 2000L);
                    } catch (Throwable t) {
                        Log.err(TAG, "schedule sports trace hooks err:", t);
                    }
                    // Hook 安装（含账号包 dex 扫描）同样移到后台，避免拖慢登录页首帧
                    scheduleFeatureHooks();
                    super.afterHookedMethod(param);
                }
            });
            try {
                XposedHelpers.findAndHookMethod("com.alipay.mobile.nebulaappproxy.api.rpc.H5AppRpcUpdate", classLoader, "matchVersion", classLoader.loadClass(ClassUtil.H5PAGE_NAME), Map.class, String.class, XC_MethodReplacement.returnConstant(false));
                Log.i(TAG, "hook matchVersion successfully");
            } catch (Throwable t) {
                Log.error(TAG, "hook matchVersion err:");
                Log.printStackTrace(TAG, t);
            }
            // 体育游乐记（Love 1.6.1）：模块打开的 Nebula H5 容器 → 全屏透明 + 不挡触摸 + 不抢焦点
            try {
                XposedHelpers.findAndHookMethod("android.app.Instrumentation", classLoader,
                        "callActivityOnResume", Activity.class, new XC_MethodHook() {
                            @Override
                            protected void beforeHookedMethod(MethodHookParam param) {
                                io.github.stone.sesame.model.task.sesameSports.SesameSportsWindow
                                        .applyIfArmed((Activity) param.args[0]);
                            }

                            @Override
                            protected void afterHookedMethod(MethodHookParam param) {
                                Activity act = (Activity) param.args[0];
                                io.github.stone.sesame.model.task.sesameSports.SesameSportsWindow
                                        .reinforce(act);
                                io.github.stone.sesame.model.task.sesameSports.SesameSportsWindow
                                        .reinforceDelayed(act);
                            }
                        });
                Log.i(TAG, "hook Instrumentation.callActivityOnResume(invisible h5) successfully");
            } catch (Throwable t) {
                Log.err(TAG, "hook invisible h5 err:", t);
            }
            // 本模块发起 Mtop 调用时，禁止宿主 MtopServiceImpl 自动登录拉起淘宝账号绑定页
            try {
                Class<?> mtopImpl = XposedHelpers.findClass(
                        "com.alipay.android.phone.mobilesdk.mtop.impl.MtopServiceImpl", classLoader);
                java.util.Set<XC_MethodHook.Unhook> unhooks = XposedBridge.hookAllMethods(
                        mtopImpl, "autoLogin", new XC_MethodHook() {
                            @Override
                            protected void beforeHookedMethod(MethodHookParam param) {
                                if (!io.github.stone.sesame.mtop.bridge.MtopCaller.isAutoLoginSuppressed()) {
                                    return;
                                }
                                Class<?> rt = ((java.lang.reflect.Method) param.method).getReturnType();
                                if (rt == boolean.class || rt == Boolean.class) {
                                    param.setResult(Boolean.FALSE);
                                } else if (rt == int.class || rt == Integer.class) {
                                    param.setResult(0);
                                } else if (rt == long.class || rt == Long.class) {
                                    param.setResult(0L);
                                } else {
                                    // 返回非空失败结果，避免宿主 ssoLoginToRegisterSessionInfo 读 AliAuthResult.success 时空指针
                                    if (rt != null && rt.getName().contains("AliAuthResult")) {
                                        try {
                                            Object authResult = XposedHelpers.newInstance(rt);
                                            XposedHelpers.setBooleanField(authResult, "success", false);
                                            param.setResult(authResult);
                                            return;
                                        } catch (Throwable ignored) {
                                        }
                                    }
                                    param.setResult(null);
                                }
                            }
                        });
                Log.i(TAG, "hook MtopServiceImpl.autoLogin successfully, count=" + unhooks.size());
            } catch (Throwable t) {
                Log.err(TAG, "hook MtopServiceImpl.autoLogin err:", t);
            }
            // 体育游乐记（Love 1.6.1）：真容器打开页面后 dump window 全局变量 + AlipayJSBridge 结构
            try {
                io.github.stone.sesame.model.task.sesameSports.SesameSportsProbe.install(classLoader);
            } catch (Throwable t) {
                Log.err(TAG, "hook sports probe err:", t);
            }
            try {
                XposedHelpers.findAndHookMethod("com.alipay.mobile.quinox.LauncherActivity", classLoader, "onResume", new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        Log.i(TAG, "Activity onResume");
                        String targetUid = getUserId();
                        if (targetUid == null) {
                            Log.i("用户未登录");
                            Toast.show("用户未登录");
                            return;
                        }
                        if (!init) {
                            initHandler(true);
                            return;
                        }
                        String currentUid = UserIdMap.getCurrentUid();
                        if (!targetUid.equals(currentUid)) {
                            if (currentUid != null) {
                                // 用户手动切换：轮次等待不应被打断
                                AccountSwitchController.markManualSwitch();
                                try {
                                    init = false;   // 临时放通，让 initHandler 执行切号流程
                                    initHandler(true);
                                } finally {
                                    init = true;    // 恢复
                                    AccountSwitchController.clearManualSwitch();
                                }
                                Log.switchVerify("用户已切换");
                                Toast.show("用户已切换");
                                return;
                            }
                            UserIdMap.initUser(targetUid);
                        }
                        if (offline) {
                            offline = false;
                            execHandler();
                            ((Activity) param.thisObject).finish();
                            Log.i(TAG, "Activity reLogin");
                        }
                    }
                });
                Log.i(TAG, "hook login successfully");
            } catch (Throwable t) {
                Log.error(TAG, "hook login err:");
                Log.printStackTrace(TAG, t);
            }
            try {
                XposedHelpers.findAndHookMethod("android.app.Service", classLoader, "onCreate", new XC_MethodHook() {

                    @SuppressLint({"WakelockTimeout", "UnsafeDynamicallyLoadedCode"})
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        // 1. 获取目标 Service 实例（appService 是 Service 子类，也是 Context 类型）
                        Service appService = (Service) param.thisObject;
                        if (!ClassUtil.CURRENT_USING_SERVICE.equals(appService.getClass().getCanonicalName())) {
                            return;// 非目标 Service，直接返回，保障只处理支付宝前台服务
                        }

                        // 2. 兜底赋值全局 context（对应 Kotlin appContext 的二次赋值）
                        context = appService.getApplicationContext(); // 获取应用全局上下文，更新全局变量
                        service = appService; // 存储 Service 实例，供后续复用

                        // 3. 调用 registerBroadcastReceiver，传入参数 Context（appService）
                        // 这里的 appService 就是对应 Kotlin registerBroadcastReceiver(appContext!!) 的参数
                        registerBroadcastReceiver(appService);

                        Log.i(TAG, "Service onCreate");
                        context = appService.getApplicationContext();
                        service = appService;
                        mainHandler = new Handler(Looper.getMainLooper());
                        checkHostPackage(context);
                        mainTask = BaseTask.newInstance("MAIN_TASK", new Runnable() {

                            private volatile long lastExecTime = 0;

                            @Override
                            public void run() {
                                if (!init) {
                                    return;
                                }
                                // 自动切号：切号中/轮次等待中不再启动新一轮任务
                                if (AccountSwitchController.isPaused()) {
                                    Log.switchVerify("自动切号中，暂停任务执行");
                                    return;
                                }
                                Log.i("应用版本：" + alipayVersion.getVersionString());
                                Log.i("模块版本：" + modelVersion + "（芝麻粒-ST：https://github.com/myyystone/Sesame-ST）");
                                Log.i("开始执行");
                                // 每轮信息日志空行分隔(扩展功能按钮的森林日志输出保持不变)
                                Log.infoNewLine();
                                // v21167 P2-1：每轮任务开始保 WiFi（开关关时无操作）
                                keepWifiForRound();
                                try {
                                    int checkInterval = SettingsStore.getCheckInterval().getValue();
                                    if (lastExecTime + 2000 > System.currentTimeMillis()) {
                                        Log.i("执行间隔较短，跳过执行");
                                        execDelayedHandler(checkInterval);
                                        return;
                                    }
                                    updateDay();
                                    // v21170 P4-3：每日云端自动上传（开关关时零执行；独立线程，不影响主任务）
                                    io.github.stone.sesame.util.WebDavClient.autoUploadIfNeeded();
                                    String targetUid = getUserId();
                                    String currentUid = UserIdMap.getCurrentUid();
                                    if (targetUid == null || currentUid == null) {
                                        Log.i("用户为空，放弃执行");
                                        reLogin();
                                        return;
                                    }
                                    if (!targetUid.equals(currentUid)) {
                                        Log.switchVerify("开始切换用户");
                                        Toast.show("开始切换用户");
                                        reLogin();
                                        return;
                                    }
                                    // 自动统计被浇水与浇水情况(必须在账号一致性校验之后: 多账号切换时UserIdMap好友表已确认是当前账号的,getShowName才能正确转昵称)
                                    try {
                                        Status.getWateredFriendToday(true);
                                        Status.getWateringFriendToday(true);
                                    } catch (Throwable t) {
                                        Log.error(TAG, "自动统计浇水情况失败:");
                                        Log.printStackTrace(TAG, t);
                                    }
                                    lastExecTime = System.currentTimeMillis();
                                    try {
                                        FutureTask<Boolean> checkTask = new FutureTask<>(AntMemberRpcCall::check);
                                        Thread checkThread = new Thread(checkTask);
                                        checkThread.start();
                                        if (!checkTask.get(10, TimeUnit.SECONDS)) {
                                            long waitTime = 10000 - System.currentTimeMillis() + lastExecTime;
                                            if (waitTime > 0) {
                                                Thread.sleep(waitTime);
                                            }
                                            Log.i("执行失败：检查超时");
                                            // v21167 P2-2：先尝试断网恢复（开关关时无操作），再走原流程
                                            handleNetworkRecover();
                                            reLogin();
                                            return;
                                        }
                                        reLoginCount.set(0);
                                    } catch (InterruptedException | ExecutionException |
                                             TimeoutException e) {
                                        Log.i("执行失败：检查中断");
                                        handleNetworkRecover();
                                        reLogin();
                                        return;
                                    } catch (Exception e) {
                                        Log.i("执行失败：检查异常");
                                        handleNetworkRecover();
                                        reLogin();
                                        Log.printStackTrace(TAG, e);
                                        return;
                                    }
                                    TaskCommon.update();
                                    ModelTask.startAllTask(false);
                                    AccountSwitchController.onTasksStarted();
                                    lastExecTime = System.currentTimeMillis();

                                    try {
                                        List<String> execAtTimeList = SettingsStore.getExecAtTimeList().getValue();
                                        if (execAtTimeList != null) {
                                            Calendar lastExecTimeCalendar = TimeUtil.getCalendarByTimeMillis(lastExecTime);
                                            Calendar nextExecTimeCalendar = TimeUtil.getCalendarByTimeMillis(lastExecTime + checkInterval);
                                            for (String execAtTime : execAtTimeList) {
                                                Calendar execAtTimeCalendar = TimeUtil.getTodayCalendarByTimeStr(execAtTime);
                                                if (execAtTimeCalendar != null && lastExecTimeCalendar.compareTo(execAtTimeCalendar) < 0 && nextExecTimeCalendar.compareTo(execAtTimeCalendar) > 0) {
                                                    Log.i("设置定时执行:" + execAtTime);
                                                    execDelayedHandler(execAtTimeCalendar.getTimeInMillis() - lastExecTime);
                                                    FileUtil.clearLog();
                                                    return;
                                                }
                                            }
                                        }
                                    } catch (Exception e) {
                                        Log.error(TAG, "execAtTime err:");
                                        Log.printStackTrace(TAG, e);
                                    }

                                    execDelayedHandler(checkInterval);
                                    FileUtil.clearLog();
                                } catch (Exception e) {
                                    Log.i("执行异常:");
                                    Log.printStackTrace(e);
                                }
                            }
                        });
                        dayCalendar = Calendar.getInstance();
                        Statistics.load();
                        FriendWatch.load();
                        initHandler(true);
                    }
                });
                Log.i(TAG, "hook service onCreate successfully");
            } catch (Throwable t) {
                Log.error(TAG, "hook service onCreate err:");
                Log.printStackTrace(TAG, t);
            }
            try {
                XposedHelpers.findAndHookMethod("android.app.Service", classLoader, "onDestroy", new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        Service service = (Service) param.thisObject;
                        if (!ClassUtil.CURRENT_USING_SERVICE.equals(service.getClass().getCanonicalName())) {
                            return;
                        }
                        Log.i("支付宝前台服务被销毁");
                        NotificationUtil.updateStatusText("支付宝前台服务被销毁");
                        destroyHandler(true);
                        FriendWatch.unload();
                        Statistics.unload();
                        restartByBroadcast();
                    }
                });
            } catch (Throwable t) {
                Log.error(TAG, "hook service onDestroy err:");
                Log.printStackTrace(TAG, t);
            }
            try {
                XposedHelpers.findAndHookMethod("com.alipay.mobile.common.fgbg.FgBgMonitorImpl", classLoader, "isInBackground", XC_MethodReplacement.returnConstant(false));
            } catch (Throwable t) {
                Log.error(TAG, "hook FgBgMonitorImpl method 1 err:");
                Log.printStackTrace(TAG, t);
            }
            try {
                XposedHelpers.findAndHookMethod("com.alipay.mobile.common.fgbg.FgBgMonitorImpl", classLoader, "isInBackground", boolean.class, XC_MethodReplacement.returnConstant(false));
            } catch (Throwable t) {
                Log.error(TAG, "hook FgBgMonitorImpl method 2 err:");
                Log.printStackTrace(TAG, t);
            }
            try {
                XposedHelpers.findAndHookMethod("com.alipay.mobile.common.fgbg.FgBgMonitorImpl", classLoader, "isInBackgroundV2", XC_MethodReplacement.returnConstant(false));
            } catch (Throwable t) {
                Log.error(TAG, "hook FgBgMonitorImpl method 3 err:");
                Log.printStackTrace(TAG, t);
            }
            try {
                XposedHelpers.findAndHookMethod("com.alipay.mobile.common.transport.utils.MiscUtils", classLoader, "isAtFrontDesk", classLoader.loadClass("android.content.Context"), XC_MethodReplacement.returnConstant(true));
                Log.i(TAG, "hook MiscUtils successfully");
            } catch (Throwable t) {
                Log.error(TAG, "hook MiscUtils err:");
                Log.printStackTrace(TAG, t);
            }
            hooked = true;
            Log.i(TAG, "load success: " + lpparam.packageName);
        } else if (ClassUtil.PACKAGE_NAME.equals(lpparam.packageName)) {
            // 支付宝非主进程（如小程序独立进程 :nebula/:tinyapp 等）：仅安装小程序网络记录hook，不动其他逻辑
            final ClassLoader remoteClassLoader = lpparam.classLoader;
            try {
                XposedBridge.log("[Sesame] mini process inject proc=" + processName);
            } catch (Throwable ignored) {
            }
            try {
                XposedHelpers.findAndHookMethod(Application.class, "attach", Context.class, new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        String attachMsg = "小程序子进程attach[" + processName + "]";
                        try {
                            context = (Context) param.args[0];
                            classLoader = remoteClassLoader;
                            Log.debug(attachMsg);
                            XposedBridge.log("[Sesame] " + attachMsg);
                            // 跳过无业务流量的后台辅助进程（避免多余线程和日志噪音）
                            if (processName == null || !(processName.endsWith(":gpu_process")
                                    || processName.endsWith(":widgetProvider")
                                    || processName.endsWith(":push"))) {
                                // 注册子进程小游戏页面追踪与关闭广播，供自动退出小游戏使用
                                if (param.thisObject instanceof Application) {
                                    installMiniGameCloseSupport((Application) param.thisObject, processName);
                                }
                                // 立即尝试安装一次，开关未就绪时后台持续低频轮询等待热生效
                                scheduleMiniHookInstall();
                            }
                            // 子进程同样可能弹出验证弹窗，按开关安装拼图 Hook。
                            if (FeatureFlagStore.isSlideCaptchaEnabled()) {
                                PuzzleCaptchaHook.install(remoteClassLoader);
                                Log.i(TAG, "子进程拼图 Hook 已安装: " + processName);
                            }
                        } catch (Throwable t) {
                            try {
                                Log.debug(attachMsg + "失败: " + t.getMessage());
                            } catch (Throwable ignored) {
                            }
                        }
                    }
                });
            } catch (Throwable t) {
                try {
                    Log.debug("小程序抓包attach hook安装失败[" + processName + "]: " + t.getMessage());
                } catch (Throwable ignored) {
                }
            }
        }
    }


    /**
     * 递归遍历View树，收集所有TextView的文本内容（适配自定义布局）
     *
     * @param rootView 根布局
     * @param info     拼接日志的StringBuilder
     */
    private void collectAllTextViewText(View rootView, StringBuilder info) {
        if (rootView instanceof ViewGroup) {
            ViewGroup viewGroup = (ViewGroup) rootView;
            // 遍历ViewGroup的所有子View
            for (int i = 0; i < viewGroup.getChildCount(); i++) {
                View child = viewGroup.getChildAt(i);
                collectAllTextViewText(child, info); // 递归
            }
        } else if (rootView instanceof TextView) {
            // 是TextView，记录ID（若有）和文本
            TextView textView = (TextView) rootView;
            String viewId = textView.getId() != View.NO_ID ? rootView.getResources().getResourceEntryName(textView.getId()) : "无ID";
            String text = textView.getText().toString().trim();
            if (!text.isEmpty()) { // 只记录非空文本
                info.append("TextView(ID: ").append(viewId).append(")：").append(text).append("\n");
            }
        }
    }

    private static void setWakenAtTimeAlarm() {
        try {
            unsetWakenAtTimeAlarm();
            try {
                PendingIntent pendingIntent = PendingIntent.getBroadcast(context, 0, new Intent("com.eg.android.AlipayGphone.sesame.execute"), getPendingIntentFlag());
                Calendar calendar = Calendar.getInstance();
                calendar.add(Calendar.DAY_OF_MONTH, 1);
                calendar.set(Calendar.HOUR_OF_DAY, 0);
                calendar.set(Calendar.MINUTE, 0);
                calendar.set(Calendar.SECOND, 0);
                calendar.set(Calendar.MILLISECOND, 0);
                if (setAlarmTask(calendar.getTimeInMillis(), pendingIntent)) {
                    alarm0Pi = pendingIntent;
                    Log.i("设置定时唤醒:0|000000");
                }
            } catch (Exception e) {
                Log.error(TAG, "setWakenAt0 err:");
                Log.printStackTrace(TAG, e);
            }
            List<String> wakenAtTimeList = SettingsStore.getWakenAtTimeList().getValue();
            if (wakenAtTimeList != null && !wakenAtTimeList.isEmpty()) {
                Calendar nowCalendar = Calendar.getInstance();
                for (int i = 1, len = wakenAtTimeList.size(); i < len; i++) {
                    try {
                        String wakenAtTime = wakenAtTimeList.get(i);
                        Calendar wakenAtTimeCalendar = TimeUtil.getTodayCalendarByTimeStr(wakenAtTime);
                        if (wakenAtTimeCalendar != null) {
                            if (wakenAtTimeCalendar.compareTo(nowCalendar) > 0) {
                                PendingIntent wakenAtTimePendingIntent = PendingIntent.getBroadcast(context, i, new Intent("com.eg.android.AlipayGphone.sesame.execute"), getPendingIntentFlag());
                                if (setAlarmTask(wakenAtTimeCalendar.getTimeInMillis(), wakenAtTimePendingIntent)) {
                                    String wakenAtTimeKey = i + "|" + wakenAtTime;
                                    wakenAtTimeAlarmMap.put(wakenAtTimeKey, wakenAtTimePendingIntent);
                                    Log.i("设置定时唤醒:" + wakenAtTimeKey);
                                }
                            }
                        }
                    } catch (Exception e) {
                        Log.error(TAG, "setWakenAtTime err:");
                        Log.printStackTrace(TAG, e);
                    }
                }
            }
        } catch (Exception e) {
            Log.error(TAG, "setWakenAtTimeAlarm err:");
            Log.printStackTrace(TAG, e);
        }
    }

    private static void unsetWakenAtTimeAlarm() {
        try {
            for (Map.Entry<String, PendingIntent> entry : wakenAtTimeAlarmMap.entrySet()) {
                try {
                    String wakenAtTimeKey = entry.getKey();
                    PendingIntent wakenAtTimePendingIntent = entry.getValue();
                    if (unsetAlarmTask(wakenAtTimePendingIntent)) {
                        wakenAtTimeAlarmMap.remove(wakenAtTimeKey);
                        Log.i("取消定时唤醒:" + wakenAtTimeKey);
                    }
                } catch (Exception e) {
                    Log.error(TAG, "unsetWakenAtTime err:");
                    Log.printStackTrace(TAG, e);
                }
            }
            try {
                if (unsetAlarmTask(alarm0Pi)) {
                    alarm0Pi = null;
                    Log.i("取消定时唤醒:0|000000");
                }
            } catch (Exception e) {
                Log.error(TAG, "unsetWakenAt0 err:");
                Log.printStackTrace(TAG, e);
            }
        } catch (Exception e) {
            Log.error(TAG, "unsetWakenAtTimeAlarm err:");
            Log.printStackTrace(TAG, e);
        }
    }

    /** 保活 Rimet（钉钉）：按 config_common.json 的开关与间隔，定时检查并尝试拉起。 */
    private static void startKeepAliveRimet() {
        try {
            if (context == null || processName == null
                    || !processName.equals(context.getPackageName())) {
                return;
            }
            java.io.File ownHeartbeat =
                    new java.io.File(FileUtil.MAIN_DIRECTORY_FILE, "keepalive_heartbeat");
            java.io.File otherHeartbeat = io.github.stone.sesame.util.KeepAliveHelper.getDingTalkHeartbeatFile();
            // 钉钉主进程里稳定存在的导出接收器（7.6.55 / 8.2.0 / 9.0.5 均核对过）
            java.util.List<io.github.stone.sesame.util.KeepAliveHelper.WakeTarget> targets =
                    new java.util.ArrayList<>();
            targets.add(new io.github.stone.sesame.util.KeepAliveHelper.WakeTarget(
                    "com.alibaba.android.rimet",
                    "com.alibaba.android.smallwidgetsdk.checkin.CheckInWidgetProvider",
                    "dingtalk.appwidget.action.DINGTALK_APPWIDGET_UPDATE"));
            targets.add(new io.github.stone.sesame.util.KeepAliveHelper.WakeTarget(
                    "com.alibaba.android.rimet",
                    "com.alibaba.android.smallwidgetsdk.general.GeneralDynamicWidgetProvider",
                    "dingtalk.appwidget.action.DINGTALK_APPWIDGET_UPDATE"));
            targets.add(new io.github.stone.sesame.util.KeepAliveHelper.WakeTarget(
                    "com.alibaba.android.rimet",
                    "com.alibaba.android.calendar.appwidget.provider.TodayCalendarWidgetProvider",
                    "dingtalk.appwidget.action.DINGTALK_APPWIDGET_UPDATE"));
            io.github.stone.sesame.util.KeepAliveHelper.start(context, "com.alibaba.android.rimet",
                    ownHeartbeat, otherHeartbeat, targets,
                    new io.github.stone.sesame.util.KeepAliveHelper.Source() {
                        @Override
                        public boolean enabled() {
                            return AccountSwitchConfig.isKeepAliveRimetEnabled();
                        }

                        @Override
                        public int intervalMinutes() {
                            return AccountSwitchConfig.getKeepAliveIntervalMinutes();
                        }
                    },
                    message -> Log.record("KeepAlive Rimet " + message));
        } catch (Throwable t) {
            Log.record("KeepAlive Rimet 启动失败: " + t);
            Log.printStackTrace("KeepAlive Rimet#启动失败", t);
        }
    }

    @SuppressLint("WakelockTimeout")
    private synchronized Boolean initHandler(Boolean force) {
        return initHandler(force, true);
    }

    /**
     * @param startMain false 时只加载账号配置、不启动任务（用于切号轮次等待）。
     */
    @SuppressLint("WakelockTimeout")
    private synchronized Boolean initHandler(Boolean force, Boolean startMain) {
        if (service == null) {
            return false;
        }
        // 防首次启动多入口重入（同线程 synchronized 可重入，靠 init 标志挡）
        if (init) {
            return true;
        }

        destroyHandler(force);
        try {
            if (force) {
                String userId = getUserId();
                if (StringUtil.isEmpty(userId)) {
                    Log.i("用户未登录");
                    Toast.show("用户未登录");
                    return false;
                }
                if (!PermissionUtil.checkAlarmPermissions()) {
                    Log.i("支付宝无闹钟权限");
                    mainHandler.postDelayed(() -> {
                        if (!PermissionUtil.checkOrRequestAlarmPermissions(context)) {
                            android.widget.Toast.makeText(context, "请授予支付宝使用闹钟权限", android.widget.Toast.LENGTH_SHORT).show();
                        }
                    }, 2000);
                    return false;
                }

                // ✓ 基本条件通过，上锁防重入
                init = true;

                //调用 startIfNeeded 方法，参数与 Kotlin 保持一致
                ModuleHttpServerManager.getInstance().startIfNeeded(8080, "ET3vB^#td87sQqKaY*eMUJXP", processName, "com.eg.android.AlipayGphone");

                UserIdMap.initUser(userId);
                Model.initAllModel();
                Log.i("模块版本：" + modelVersion);
                Log.i("开始加载");
                // 启动自检: 首次加载任务表(旧版磁盘表会被自动备份 .bak 并重建), 日志核对表版本
                try {
                    Thread tableCheck = new Thread(() -> {
                        try {
                            Log.record("任务表自检📋 "
                                    + io.github.stone.sesame.model.task.antGame.MiniGameTaskTable.selfCheckText());
                        } catch (Throwable t) {
                            Log.record("任务表自检📋 失败: " + t);
                        }
                    }, "Sesame-TableCheck");
                    tableCheck.setDaemon(true);
                    tableCheck.start();
                } catch (Throwable ignored) {
                }
                ConfigV2.load(userId);
                // 统计按账号切换：先存旧账号、再读当前账号
                Statistics.load(userId);
                // 后台安装 Hook，避免 initHandler 在主线程执行时阻塞界面
                scheduleFeatureHooks();
                // 启动时读取支付宝登录账号并合并到公共配置（已有顺序不变，新账号追加）
                // 放到后台线程延迟执行：反射调用支付宝服务不能在主线程做，否则会卡住宿主
                AccountSwitchController.configure(accountSwitchHost);
                AccountSwitchController.requestAccountSync();
                startKeepAliveRimet();

                // 恢复 20970 的总开关检查：BaseModel 的 enable（“启用模块”）在分家时
                // 被删掉了字段和运行时检查，导致设置页没有“启用模块”，关闭时也不会停止。
                if (!Boolean.TRUE.equals(SettingsStore.getEnable().getValue())) {
                    Log.i("芝麻粒已禁用");
                    Toast.show("芝麻粒已禁用");
                    return false;
                }

                if (SettingsStore.getBatteryPerm().getValue() && !init && !PermissionUtil.checkBatteryPermissions()) {
                    Log.i("支付宝无始终在后台运行权限");
                    mainHandler.postDelayed(() -> {
                        if (!PermissionUtil.checkOrRequestBatteryPermissions(context)) {
                            android.widget.Toast.makeText(context, "请授予支付宝终在后台运行权限", android.widget.Toast.LENGTH_SHORT).show();
                        }
                    }, 2000);
                }
                // 只有 load() 成功才挂到全局：先赋值后 load 时，load 抛异常会残留反射成员为 null 的桥，
                // 后续请求对 null Method invoke 直接 NPE（F 3.9.1 修复）
                RpcBridge loadingBridge;
                if (SettingsStore.getNewRpc().getValue()) {
                    loadingBridge = new NewRpcBridge();
                } else {
                    loadingBridge = new OldRpcBridge();
                }
                loadingBridge.load();
                rpcBridge = loadingBridge;
                rpcVersion = rpcBridge.getVersion();
                // 抓取支付宝小程序网络请求/响应数据（未开启时后台低频监听，打开开关后自动热装）
                scheduleMiniHookInstall();
                if (SettingsStore.getStayAwake().getValue()) {
                    try {
                        PowerManager pm = (PowerManager) service.getSystemService(Context.POWER_SERVICE);
                        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, service.getClass().getName());
                        wakeLock.acquire();
                    } catch (Throwable t) {
                        Log.printStackTrace(t);
                    }
                }
                setWakenAtTimeAlarm();
                if (SettingsStore.getNewRpc().getValue() && io.github.stone.sesame.util.CaptureSwitch.isMiniProgramEnabled()) {
                    try {
                        rpcRequestUnhook = XposedHelpers.findAndHookMethod("com.alibaba.ariver.commonability.network.rpc.RpcBridgeExtension", classLoader, "rpc", String.class, boolean.class, boolean.class, String.class, classLoader.loadClass(ClassUtil.JSON_OBJECT_NAME), String.class, classLoader.loadClass(ClassUtil.JSON_OBJECT_NAME), boolean.class, boolean.class, int.class, boolean.class, String.class, classLoader.loadClass("com.alibaba.ariver.app.api.App"), classLoader.loadClass("com.alibaba.ariver.app.api.Page"), classLoader.loadClass("com.alibaba.ariver.engine.api.bridge.model.ApiContext"), classLoader.loadClass("com.alibaba.ariver.engine.api.bridge.extension" + ".BridgeCallback"), new XC_MethodHook() {

                            @SuppressLint("WakelockTimeout")
                            @Override
                            protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
                                Object[] args = param.args;
                                Object object = args[15];
                                Object[] recordArray = new Object[4];
                                recordArray[0] = System.currentTimeMillis();
                                recordArray[1] = args[0];
                                recordArray[2] = args[4];
                                rpcHookMap.put(object, recordArray);
                            }

                            @SuppressLint("WakelockTimeout")
                            @Override
                            protected void afterHookedMethod(MethodHookParam param) throws Throwable {
                                Object object = param.args[15];
                                Object[] recordArray = rpcHookMap.remove(object);
                                if (recordArray != null) {
                                    Log.mini("记录\n时间: " + recordArray[0] + "\n方法: " + recordArray[1] + "\n参数: " + recordArray[2] + "\n数据: " + recordArray[3] + "\n");
                                } else {
                                    Log.mini("删除记录ID: " + object.hashCode());
                                }
                            }

                        });
                        Log.i(TAG, "hook record request successfully");
                    } catch (Throwable t) {
                        Log.error(TAG, "hook record request err:");
                        Log.printStackTrace(TAG, t);
                    }
                    try {
                        rpcResponseUnhook = XposedHelpers.findAndHookMethod("com.alibaba.ariver.engine.common.bridge.internal.DefaultBridgeCallback", classLoader, "sendJSONResponse", classLoader.loadClass(ClassUtil.JSON_OBJECT_NAME), new XC_MethodHook() {

                            @SuppressLint("WakelockTimeout")
                            @Override
                            protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
                                Object object = param.thisObject;
                                Object[] recordArray = rpcHookMap.get(object);
                                if (recordArray != null) {
                                    recordArray[3] = String.valueOf(param.args[0]);
                                }
                            }

                        });
                        Log.i(TAG, "hook record response successfully");
                    } catch (Throwable t) {
                        Log.error(TAG, "hook record response err:");
                        Log.printStackTrace(TAG, t);
                    }
                }
                NotificationUtil.start(service);
                Model.bootAllModel(classLoader);
                Status.load();
                TokenConfig.load();
                updateDay();
                SettingsStore.initData();
                SettingsStore.initRpcRequest();
                Log.i("加载完成");
                Log.i("解除登录账号数限制：" + (FeatureFlagStore.isUnlockAccountLimitEnabled() ? "已开启" : "已关闭"));
                Log.i("自动切换登录账号：" + (AccountSwitchConfig.isAccountSwitchEnabled() ? "已开启" : "已关闭")
                        + "，切号间隔：" + AccountSwitchConfig.getAccountSwitchIntervalMinutes() + " 分钟"
                        + "，轮次间隔：" + AccountSwitchConfig.getAccountSwitchRoundIntervalMinutes() + " 分钟"
                        + "，账号数：" + AccountSwitchConfig.getAccountSwitchAccounts().size());
                Toast.show("芝麻粒加载成功");
            }
            offline = false;
            if (startMain) {
                AccountSwitchController.onAccountRunStarted(getUserId());
                execHandler();
            }
            return true;
        } catch (Throwable th) {
            Log.error(TAG, "startHandler err:");
            Log.printStackTrace(TAG, th);
            Toast.show("芝麻粒加载失败");
            return false;
        }
    }

    private synchronized static void destroyHandler(Boolean force) {
        try {
            if (force) {
                if (service != null) {
                    stopHandler();
                    SettingsStore.destroyData();
                    Status.unload();
                    NotificationUtil.stop();
                    RpcIntervalLimit.clearIntervalLimit();
                    ConfigV2.unload();
                    Model.destroyAllModel();
                    UserIdMap.unload();
                }
                if (rpcResponseUnhook != null) {
                    try {
                        rpcResponseUnhook.unhook();
                    } catch (Exception e) {
                        Log.printStackTrace(e);
                    }
                }
                if (rpcRequestUnhook != null) {
                    try {
                        rpcRequestUnhook.unhook();
                    } catch (Exception e) {
                        Log.printStackTrace(e);
                    }
                }
                if (wakeLock != null) {
                    wakeLock.release();
                    wakeLock = null;
                }
                if (rpcBridge != null) {
                    rpcVersion = null;
                    rpcBridge.unload();
                    rpcBridge = null;
                }
            } else {
                ModelTask.stopAllTask();
            }
        } catch (Throwable th) {
            Log.error(TAG, "stopHandler err:");
            Log.printStackTrace(TAG, th);
        }
    }

    private static void execHandler() {
        // 启动/重载/切号后补排活力值 12 点秒杀子任务（stopTask 会清空模型下全部子任务）
        try {
            io.github.stone.sesame.model.task.antForest.ForestVitalitySecKill.rearm();
        } catch (Throwable ignored) {
        }
        mainTask.startTask(false);
    }

    private static void execDelayedHandler(long delayMillis) {
        if (delayedExecRunnable != null) {
            mainHandler.removeCallbacks(delayedExecRunnable);
        }
        delayedExecRunnable = () -> mainTask.startTask(false);
        mainHandler.postDelayed(delayedExecRunnable, delayMillis);
        try {
            NotificationUtil.updateNextExecText(System.currentTimeMillis() + delayMillis);
        } catch (Exception e) {
            Log.printStackTrace(e);
        }
    }

    private static void stopHandler() {
        if (mainHandler != null && delayedExecRunnable != null) {
            mainHandler.removeCallbacks(delayedExecRunnable);
            delayedExecRunnable = null;
        }
        mainTask.stopTask();
        ModelTask.stopAllTask();
    }

    /**
     * v21173 P5-1：黑名单周期重置（仅宿主主进程，updateDay 每轮开头/init 末尾调用）。
     * - 开关关：存在排期则清掉（写 0/0），不执行；
     * - 未排期或周期天数改了：重新排期 now+N 天的 00:00，不立即清；
     * - 到期：清空所有账号黑名单，全部成功才排下一次，失败保留到期时间下轮重试。
     */
    private static void resetBlacklistsIfDue() {
        try {
            if (!SettingsStore.readGovernanceBlacklistResetEnabledFresh()) {
                if (SettingsStore.readBlacklistResetNextAt() != 0L || SettingsStore.readBlacklistResetDaysState() != 0) {
                    SettingsStore.clearBlacklistResetState();
                    Log.record(TAG + ", 黑名单周期重置：已关闭，清除排期");
                }
                return;
            }
            int days = SettingsStore.readGovernanceBlacklistResetDaysFresh();
            long nextAt = SettingsStore.readBlacklistResetNextAt();
            int stateDays = SettingsStore.readBlacklistResetDaysState();
            long now = System.currentTimeMillis();
            if (nextAt <= 0L || (stateDays > 0 && stateDays != days)) {
                long scheduled = calcNextBlacklistResetTime(now, days);
                SettingsStore.writeBlacklistResetState(scheduled, days);
                Log.record(TAG + ", 黑名单周期重置：已排期每" + days + "天，下次 "
                        + new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(new java.util.Date(scheduled)));
                return;
            }
            if (now < nextAt) {
                return;
            }
            ConfigV2.BlacklistClearResult result = ConfigV2.clearAllBlacklists();
            if (result.allSucceeded) {
                long scheduled = calcNextBlacklistResetTime(now, days);
                SettingsStore.writeBlacklistResetState(scheduled, days);
                Log.record(TAG + ", 黑名单周期重置：到期清空完成，账号" + result.accountsChanged + "个，清空"
                        + result.clearedItems + "项，下次 "
                        + new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(new java.util.Date(scheduled)));
            } else {
                Log.record(TAG + ", 黑名单周期重置：到期清空部分失败（留底" + result.backupFailed + " 写入"
                        + result.writeFailed + " 解析" + result.parseFailed + "），保留到期时间下轮重试");
            }
        } catch (Throwable t) {
            Log.printStackTrace(TAG, t);
        }
    }

    private static long calcNextBlacklistResetTime(long baseMillis, int days) {
        Calendar next = Calendar.getInstance();
        next.setTimeInMillis(baseMillis);
        next.add(Calendar.DAY_OF_MONTH, days);
        next.set(Calendar.HOUR_OF_DAY, 0);
        next.set(Calendar.MINUTE, 0);
        next.set(Calendar.SECOND, 0);
        next.set(Calendar.MILLISECOND, 0);
        return next.getTimeInMillis();
    }

    public static void updateDay() {
        resetBlacklistsIfDue();
        Calendar nowCalendar = Calendar.getInstance();
        try {
            int nowYear = nowCalendar.get(Calendar.YEAR);
            int nowMonth = nowCalendar.get(Calendar.MONTH);
            int nowDay = nowCalendar.get(Calendar.DAY_OF_MONTH);
            if (dayCalendar.get(Calendar.YEAR) != nowYear || dayCalendar.get(Calendar.MONTH) != nowMonth || dayCalendar.get(Calendar.DAY_OF_MONTH) != nowDay) {
                dayCalendar = (Calendar) nowCalendar.clone();
                dayCalendar.set(Calendar.HOUR_OF_DAY, 0);
                dayCalendar.set(Calendar.MINUTE, 0);
                dayCalendar.set(Calendar.SECOND, 0);
                Log.i("日期更新为：" + nowYear + "-" + (nowMonth + 1) + "-" + nowDay);
                setWakenAtTimeAlarm();
            }
        } catch (Exception e) {
            Log.printStackTrace(e);
        }
        try {
            Statistics.save(nowCalendar);
        } catch (Exception e) {
            Log.printStackTrace(e);
        }
        try {
            Status.save(nowCalendar);
        } catch (Exception e) {
            Log.printStackTrace(e);
        }
        try {
            FriendWatch.updateDay();
        } catch (Exception e) {
            Log.printStackTrace(e);
        }
    }

    @SuppressLint({"ScheduleExactAlarm", "MissingPermission"})
    private static Boolean setAlarmTask(long triggerAtMillis, PendingIntent operation) {
        try {
            AlarmManager alarmManager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, operation);
            } else {
                alarmManager.setExact(AlarmManager.RTC_WAKEUP, triggerAtMillis, operation);
            }
            Log.i("setAlarmTask triggerAtMillis:" + new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(triggerAtMillis) + " operation:" + (operation == null ? "" : operation.toString()));
            return true;
        } catch (Throwable th) {
            Log.error(TAG, "setAlarmTask err:");
            Log.printStackTrace(TAG, th);
        }
        return false;
    }

    private static Boolean unsetAlarmTask(PendingIntent operation) {
        try {
            if (operation != null) {
                AlarmManager alarmManager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
                alarmManager.cancel(operation);
            }
            return true;
        } catch (Throwable th) {
            Log.error(TAG, "unsetAlarmTask err:");
            Log.printStackTrace(TAG, th);
        }
        return false;
    }

    /**
     * 桥未就绪（切号完成重新初始化、宿主前台服务销毁后的几秒）时返回空 JSON 对象而不是 null：
     * 全项目有 600 多处直接 new JSONObject(requestString(...))，返回 null 会在调用方抛空指针；
     * 返回 "{}" 时这些调用方解析成功、再由 MessageUtil.checkSuccess 判定失败并安静跳过本轮。
     */
    private static final String RPC_NOT_READY_RESULT = "{}";

    public static String requestString(RpcEntity rpcEntity) {
        RpcBridge bridge = rpcBridge;
        if (bridge == null || ModelTask.isCurrentThreadStale()) {
            return RPC_NOT_READY_RESULT;
        }
        try {
            return bridge.requestString(rpcEntity, 3, -1);
        } catch (Throwable t) {
            Log.error(TAG, "RPC 请求异常（已降级为空结果）:");
            Log.printStackTrace(TAG, t);
            return RPC_NOT_READY_RESULT;
        }
    }

    public static String requestString(RpcEntity rpcEntity, int tryCount, int retryInterval) {
        RpcBridge bridge = rpcBridge;
        if (bridge == null || ModelTask.isCurrentThreadStale()) {
            return RPC_NOT_READY_RESULT;
        }
        try {
            return bridge.requestString(rpcEntity, tryCount, retryInterval);
        } catch (Throwable t) {
            Log.error(TAG, "RPC 请求异常（已降级为空结果）:");
            Log.printStackTrace(TAG, t);
            return RPC_NOT_READY_RESULT;
        }
    }

    public static String requestString(String method, String data) {
        RpcBridge bridge = rpcBridge;
        if (bridge == null || ModelTask.isCurrentThreadStale()) {
            return RPC_NOT_READY_RESULT;
        }
        try {
            return bridge.requestString(method, data);
        } catch (Throwable t) {
            Log.error(TAG, "RPC 请求异常（已降级为空结果）:");
            Log.printStackTrace(TAG, t);
            return RPC_NOT_READY_RESULT;
        }
    }

    public static String requestString(String method, String data, String relation) {
        RpcBridge bridge = rpcBridge;
        if (bridge == null || ModelTask.isCurrentThreadStale()) {
            return RPC_NOT_READY_RESULT;
        }
        try {
            return bridge.requestString(method, data, relation);
        } catch (Throwable t) {
            Log.error(TAG, "RPC 请求异常（已降级为空结果）:");
            Log.printStackTrace(TAG, t);
            return RPC_NOT_READY_RESULT;
        }
    }


    public static String requestString(String method, String data, int tryCount, int retryInterval) {
        RpcBridge bridge = rpcBridge;
        if (bridge == null || ModelTask.isCurrentThreadStale()) {
            return RPC_NOT_READY_RESULT;
        }
        try {
            return bridge.requestString(method, data, tryCount, retryInterval);
        } catch (Throwable t) {
            Log.error(TAG, "RPC 请求异常（已降级为空结果）:");
            Log.printStackTrace(TAG, t);
            return RPC_NOT_READY_RESULT;
        }
    }

    public static String requestString(String method, String data, String relation, int tryCount, int retryInterval) {
        RpcBridge bridge = rpcBridge;
        if (bridge == null || ModelTask.isCurrentThreadStale()) {
            return RPC_NOT_READY_RESULT;
        }
        try {
            return bridge.requestString(method, data, relation, tryCount, retryInterval);
        } catch (Throwable t) {
            Log.error(TAG, "RPC 请求异常（已降级为空结果）:");
            Log.printStackTrace(TAG, t);
            return RPC_NOT_READY_RESULT;
        }
    }

    /** 原样信封发送（不做字段加工），用于复现手点抓包的真实请求；桥接不支持时返回 null。 */
    public static String requestRawEnvelope(String method, String envelopeJson) {
        RpcBridge bridge = rpcBridge;
        if (bridge == null || ModelTask.isCurrentThreadStale()) {
            return null;
        }
        try {
            return bridge.requestRawEnvelope(method, envelopeJson);
        } catch (Throwable t) {
            Log.error(TAG, "RPC 请求异常（已降级为空结果）:");
            Log.printStackTrace(TAG, t);
            return null;
        }
    }

    /** 返回宿主全局上下文，与源项目 getAlipayContext 等价，减少移植代码改动。 */
    public static Context getAlipayContext() {
        return context;
    }

    public static final String ACTION_CLOSE_MINI_GAME = "com.eg.android.AlipayGphone.sesame.closeMiniGame";
    private static final AtomicBoolean miniGameCloseRegistered = new AtomicBoolean(false);
    private static final CopyOnWriteArrayList<WeakReference<Activity>> LITE_ACTIVITIES = new CopyOnWriteArrayList<>();

    /**
     * 在支付宝小程序/小游戏子进程（如 :lite1/:lite2）注册 Activity 生命周期追踪与关闭广播，
     * 收到主进程发出的 ACTION_CLOSE_MINI_GAME 后立即关闭当前子进程中的小游戏页面。
     */
    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    private static void installMiniGameCloseSupport(Application app, final String procName) {
        if (app == null || !miniGameCloseRegistered.compareAndSet(false, true)) {
            return;
        }
        try {
            app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
                private void track(Activity activity) {
                    if (activity == null) {
                        return;
                    }
                    for (WeakReference<Activity> ref : LITE_ACTIVITIES) {
                        Activity existing = ref.get();
                        if (existing == null) {
                            LITE_ACTIVITIES.remove(ref);
                        } else if (existing == activity) {
                            return;
                        }
                    }
                    LITE_ACTIVITIES.add(new WeakReference<>(activity));
                }

                private void untrack(Activity activity) {
                    for (WeakReference<Activity> ref : LITE_ACTIVITIES) {
                        Activity existing = ref.get();
                        if (existing == null || existing == activity) {
                            LITE_ACTIVITIES.remove(ref);
                        }
                    }
                }

                @Override
                public void onActivityCreated(Activity activity, Bundle savedInstanceState) {
                    track(activity);
                }

                @Override
                public void onActivityStarted(Activity activity) {
                    track(activity);
                }

                @Override
                public void onActivityResumed(Activity activity) {
                    track(activity);
                }

                @Override
                public void onActivityPaused(Activity activity) {
                }

                @Override
                public void onActivityStopped(Activity activity) {
                }

                @Override
                public void onActivitySaveInstanceState(Activity activity, Bundle outState) {
                }

                @Override
                public void onActivityDestroyed(Activity activity) {
                    untrack(activity);
                }
            });

            BroadcastReceiver closeReceiver = new BroadcastReceiver() {
                @Override
                public void onReceive(Context ctx, Intent intent) {
                    new Handler(Looper.getMainLooper()).post(() -> {
                        for (WeakReference<Activity> ref : LITE_ACTIVITIES) {
                            Activity act = ref.get();
                            if (act == null) {
                                LITE_ACTIVITIES.remove(ref);
                                continue;
                            }
                            if (!act.isFinishing() && !act.isDestroyed()) {
                                try {
                                    Log.i(TAG, "小程序子进程[" + procName + "]关闭小游戏页面: " + act.getClass().getName());
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                                        act.finishAndRemoveTask();
                                    } else {
                                        act.finish();
                                    }
                                } catch (Throwable t) {
                                    try {
                                        act.finish();
                                    } catch (Throwable ignored) {
                                    }
                                }
                            }
                        }
                    });
                }
            };
            IntentFilter filter = new IntentFilter(ACTION_CLOSE_MINI_GAME);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                app.registerReceiver(closeReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
            } else {
                app.registerReceiver(closeReceiver, filter);
            }
        } catch (Throwable t) {
            miniGameCloseRegistered.set(false);
            Log.error(TAG, "注册子进程小游戏关闭监听失败[" + procName + "]: " + t.getMessage());
        }
    }

    /**
     * 关闭当前打开的小游戏/小程序页面并回到支付宝主界面：
     * 1. 调用支付宝 MicroApplicationContext.finishApp("", appId, null)；
     * 2. 向所有 :lite* 子进程广播 ACTION_CLOSE_MINI_GAME 结束小游戏 Activity；
     * 3. 若主进程顶部为 XRiver/Nebula/H5 小程序页面则一并 finish；
     * 4. 350ms 后将支付宝主界面拉回前台，确保后续小游戏拉起不被后台限制拦截。
     */
    public static void closeMiniGame(final String appId) {
        try {
            if (mainHandler != null) {
                mainHandler.post(() -> {
                    if (appId != null && !appId.isEmpty()) {
                        try {
                            Object mac = getMicroApplicationContext();
                            if (mac != null) {
                                XposedHelpers.callMethod(mac, "finishApp", "", appId, null);
                            }
                        } catch (Throwable ignored) {
                        }
                    }
                    try {
                        Activity top = SimplePageManager.getTopActivity();
                        if (top != null && !top.isFinishing() && !top.isDestroyed()) {
                            String name = top.getClass().getName().toLowerCase(Locale.ROOT);
                            if (!name.contains("alipaylogin")
                                    && (name.contains("xriver") || name.contains("nebula")
                                    || name.contains("tiny") || name.contains("paladin")
                                    || name.contains("ariver") || name.contains("h5activity")
                                    || name.contains("game"))) {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                                    top.finishAndRemoveTask();
                                } else {
                                    top.finish();
                                }
                            }
                        }
                    } catch (Throwable ignored) {
                    }
                });
            }
            if (context != null) {
                Intent closeIntent = new Intent(ACTION_CLOSE_MINI_GAME);
                closeIntent.setPackage(ClassUtil.PACKAGE_NAME);
                if (appId != null) {
                    closeIntent.putExtra("appId", appId);
                }
                context.sendBroadcast(closeIntent);
            }
            if (mainHandler != null && context != null) {
                mainHandler.postDelayed(() -> {
                    try {
                        Intent launch = context.getPackageManager().getLaunchIntentForPackage(ClassUtil.PACKAGE_NAME);
                        if (launch != null) {
                            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                                    | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
                                    | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                            context.startActivity(launch);
                        }
                    } catch (Throwable ignored) {
                    }
                }, 350L);
            }
        } catch (Throwable t) {
            Log.error(TAG, "closeMiniGame err: " + t.getMessage());
        }
    }


    public static RpcEntity requestObject(RpcEntity rpcEntity) {
        RpcBridge bridge = rpcBridge;
        if (bridge == null || ModelTask.isCurrentThreadStale()) {
            return null;
        }
        try {
            return bridge.requestObject(rpcEntity, 3, -1);
        } catch (io.github.stone.sesame.data.task.TaskCancelledException t) {
            throw t;
        } catch (Throwable t) {
            Log.error(TAG, "RPC 请求异常（已降级为空实体）:");
            Log.printStackTrace(TAG, t);
            return null;
        }
    }

    public static RpcEntity requestObject(RpcEntity rpcEntity, int tryCount, int retryInterval) {
        RpcBridge bridge = rpcBridge;
        if (bridge == null || ModelTask.isCurrentThreadStale()) {
            return null;
        }
        try {
            return bridge.requestObject(rpcEntity, tryCount, retryInterval);
        } catch (io.github.stone.sesame.data.task.TaskCancelledException t) {
            throw t;
        } catch (Throwable t) {
            Log.error(TAG, "RPC 请求异常（已降级为空实体）:");
            Log.printStackTrace(TAG, t);
            return null;
        }
    }

    public static RpcEntity requestObject(String method, String data) {
        RpcBridge bridge = rpcBridge;
        if (bridge == null || ModelTask.isCurrentThreadStale()) {
            return null;
        }
        try {
            return bridge.requestObject(method, data);
        } catch (io.github.stone.sesame.data.task.TaskCancelledException t) {
            throw t;
        } catch (Throwable t) {
            Log.error(TAG, "RPC 请求异常（已降级为空实体）:");
            Log.printStackTrace(TAG, t);
            return null;
        }
    }

    public static RpcEntity requestObject(String method, String data, String relation) {
        RpcBridge bridge = rpcBridge;
        if (bridge == null || ModelTask.isCurrentThreadStale()) {
            return null;
        }
        try {
            return bridge.requestObject(method, data, relation);
        } catch (io.github.stone.sesame.data.task.TaskCancelledException t) {
            throw t;
        } catch (Throwable t) {
            Log.error(TAG, "RPC 请求异常（已降级为空实体）:");
            Log.printStackTrace(TAG, t);
            return null;
        }
    }


    public static RpcEntity requestObject(String method, String data, int tryCount, int retryInterval) {
        RpcBridge bridge = rpcBridge;
        if (bridge == null || ModelTask.isCurrentThreadStale()) {
            return null;
        }
        try {
            return bridge.requestObject(method, data, tryCount, retryInterval);
        } catch (io.github.stone.sesame.data.task.TaskCancelledException t) {
            throw t;
        } catch (Throwable t) {
            Log.error(TAG, "RPC 请求异常（已降级为空实体）:");
            Log.printStackTrace(TAG, t);
            return null;
        }
    }

    public static RpcEntity requestObject(String method, String data, String relation, int tryCount, int retryInterval) {
        RpcBridge bridge = rpcBridge;
        if (bridge == null || ModelTask.isCurrentThreadStale()) {
            return null;
        }
        try {
            return bridge.requestObject(method, data, relation, tryCount, retryInterval);
        } catch (io.github.stone.sesame.data.task.TaskCancelledException t) {
            throw t;
        } catch (Throwable t) {
            Log.error(TAG, "RPC 请求异常（已降级为空实体）:");
            Log.printStackTrace(TAG, t);
            return null;
        }
    }


    public static void reLoginByBroadcast() {
        try {
            context.sendBroadcast(new Intent("com.eg.android.AlipayGphone.sesame.reLogin"));
        } catch (Throwable th) {
            Log.error(TAG, "sesame sendBroadcast reLogin err:");
            Log.printStackTrace(TAG, th);
        }
    }

    public static void restartByBroadcast() {
        try {
            context.sendBroadcast(new Intent("com.eg.android.AlipayGphone.sesame.restart"));
        } catch (Throwable th) {
            Log.error(TAG, "sesame sendBroadcast restart err:");
            Log.printStackTrace(TAG, th);
        }
    }

    private static int getPendingIntentFlag() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            return PendingIntent.FLAG_IMMUTABLE | android.app.PendingIntent.FLAG_UPDATE_CURRENT;
        } else {
            return PendingIntent.FLAG_UPDATE_CURRENT;
        }
    }

    public static Object getMicroApplicationContext() {
        if (microApplicationContextObject == null) {
            return microApplicationContextObject = XposedHelpers.callMethod(XposedHelpers.callStaticMethod(XposedHelpers.findClass("com.alipay.mobile.framework.AlipayApplication", classLoader), "getInstance"), "getMicroApplicationContext");
        }
        return microApplicationContextObject;
    }

    public static Object getServiceObject(String service) {
        try {
            return XposedHelpers.callMethod(getMicroApplicationContext(), "findServiceByInterface", service);
        } catch (Throwable th) {
            Log.error(TAG, "getServiceObject err");
            Log.printStackTrace(TAG, th);
        }
        return null;
    }

    public static Object getUserObject() {
        try {
            return XposedHelpers.callMethod(getServiceObject(XposedHelpers.findClass("com.alipay.mobile.personalbase.service.SocialSdkContactService", classLoader).getName()), "getMyAccountInfoModelByLocal");
        } catch (Throwable th) {
            Log.error(TAG, "getUserObject err");
            Log.printStackTrace(TAG, th);
        }
        return null;
    }

    public static String getUserId() {
        try {
            Object userObject = getUserObject();
            if (userObject != null) {
                return (String) XposedHelpers.getObjectField(userObject, "userId");
            }
        } catch (Throwable th) {
            Log.error(TAG, "getUserId err");
            Log.printStackTrace(TAG, th);
        }
        return null;
    }

    public static void reLogin() {
        mainHandler.post(() -> {
            if (reLoginCount.get() < 5) {
                execDelayedHandler(reLoginCount.getAndIncrement() * 5000L);
            } else {
                execDelayedHandler(Math.max(SettingsStore.getCheckInterval().getValue(), 180_000));
            }
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setClassName(ClassUtil.PACKAGE_NAME, ClassUtil.CURRENT_USING_ACTIVITY);
            intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            offline = true;
            context.startActivity(intent);
        });
    }


    private class AlipayBroadcastReceiver extends BroadcastReceiver {
        @Override
        public void onReceive(Context context, Intent intent) {
            String action = intent.getAction();
            Log.i("sesame broadcast action:" + action + " intent:" + intent);
            if (action != null) {
                switch (action) {
                    case "com.eg.android.AlipayGphone.sesame.restart":
                        String userId = intent.getStringExtra("userId");
                        if (StringUtil.isEmpty(userId) || Objects.equals(UserIdMap.getCurrentUid(), userId)) {
                            BroadcastReceiver.PendingResult r = goAsync();
                            new Thread(() -> {
                                try {
                                    initHandler(true);
                                } catch (Throwable th) {
                                    Log.printStackTrace(TAG, th);
                                }
                                r.finish();
                            }, "Sesame-Restart").start();
                        }
                        break;
                    case "com.eg.android.AlipayGphone.sesame.execute":
                        BroadcastReceiver.PendingResult r2 = goAsync();
                        new Thread(() -> {
                            try {
                                // v21167 P2-1：闹钟唤醒即保 WiFi（闹钟只叫醒 CPU，射频可能还在睡）
                                keepWifiForRound();
                                initHandler(false);
                            } catch (Throwable th) {
                                Log.printStackTrace(TAG, th);
                            }
                            r2.finish();
                        }, "Sesame-Execute").start();
                        break;
                    case "com.eg.android.AlipayGphone.sesame.runModel": {
                        String modelCode = intent.getStringExtra("model");
                        boolean force = intent.getBooleanExtra("force", false);
                        String fieldsCsv = intent.getStringExtra("fields");
                        BroadcastReceiver.PendingResult pr = goAsync();
                        new Thread(() -> {
                            try {
                                String uid = io.github.stone.sesame.util.idMap.UserIdMap.getCurrentUid();
                                if (StringUtil.isEmpty(uid)) {
                                    Log.i("单模块执行跳过：当前无账号");
                                    return;
                                }
                                io.github.stone.sesame.data.ConfigV2.load(uid);
                                boolean started;
                                if (fieldsCsv != null && !fieldsCsv.trim().isEmpty()) {
                                    java.util.Set<String> only = new java.util.HashSet<>();
                                    for (String one : fieldsCsv.split(",")) {
                                        if (!one.trim().isEmpty()) only.add(one.trim());
                                    }
                                    started = io.github.stone.sesame.data.task.ModelTask.startTask(modelCode, force, only);
                                    Log.i("单模块执行：" + modelCode + "（本次 " + only.size() + " 项，配置不改）"
                                            + (started ? " 已开始" : " 未执行（模块未开启或条件不满足）"));
                                } else {
                                    started = io.github.stone.sesame.data.task.ModelTask.startTask(modelCode, force);
                                    Log.i("单模块执行：" + modelCode + (started ? " 已开始" : " 未执行（模块未开启或条件不满足）"));
                                }
                            } catch (Throwable th) {
                                Log.printStackTrace(TAG, th);
                            } finally {
                                pr.finish();
                            }
                        }, "Sesame-RunModel").start();
                        break;
                    }
                    case "com.eg.android.AlipayGphone.sesame.deleteFriend": {
                        // 好友统计列表长按删除: 真正调用支付宝通讯录删除接口, 完成后回包给设置页
                        BroadcastReceiver.PendingResult r4 = goAsync();
                        String deleteUserId = intent.getStringExtra("userId");
                        String deleteAccount = intent.getStringExtra("account");
                        String deleteName = intent.getStringExtra("name");
                        new Thread(() -> {
                            boolean success = false;
                            String message = "";
                            try {
                                if (StringUtil.isEmpty(deleteUserId)) {
                                    message = "缺少好友ID";
                                } else if (FriendCleanup.deleteFriendNow(deleteUserId, deleteAccount, deleteName)) {
                                    success = true;
                                } else {
                                    message = "删除失败，请确认好友关系正常";
                                }
                            } catch (Throwable th) {
                                Log.error(TAG, "sesame deleteFriend err:");
                                Log.printStackTrace(TAG, th);
                                message = "删除失败：" + th.getMessage();
                            }
                            try {
                                Intent reply = new Intent("io.github.stone.sesame.deleteFriend");
                                reply.setPackage(BuildConfig.APPLICATION_ID);
                                reply.putExtra("success", success);
                                reply.putExtra("userId", deleteUserId);
                                reply.putExtra("message", message);
                                context.sendBroadcast(reply);
                            } catch (Throwable th) {
                                Log.error(TAG, "sesame deleteFriend reply err:");
                                Log.printStackTrace(TAG, th);
                            }
                            r4.finish();
                        }, "Sesame-DeleteFriend").start();
                        break;
                    }
                    case "com.eg.android.AlipayGphone.sesame.energyDynamic": {
                        // 设置页手动同步: 拉取森林能量动态写入支付宝日志, 完成后回包
                        BroadcastReceiver.PendingResult er = goAsync();
                        new Thread(() -> {
                            boolean success = false;
                            int lines = 0;
                            String message = "";
                            String uid = "";
                            try {
                                uid = UserIdMap.getCurrentUid();
                                if (StringUtil.isEmpty(uid)) {
                                    message = "支付宝未登录";
                                } else {
                                    lines = io.github.stone.sesame.model.task.antForest.AntForestV2
                                            .syncEnergyDynamicLog(uid);
                                    success = true;
                                }
                            } catch (Throwable th) {
                                Log.error(TAG, "sesame energyDynamic err:");
                                Log.printStackTrace(TAG, th);
                                message = "获取能量动态失败";
                            }
                            try {
                                Intent reply = new Intent("io.github.stone.sesame.energyDynamic");
                                reply.setPackage(BuildConfig.APPLICATION_ID);
                                reply.putExtra("success", success);
                                reply.putExtra("lines", lines);
                                reply.putExtra("message", message);
                                reply.putExtra("uid", uid);
                                context.sendBroadcast(reply);
                            } catch (Throwable th) {
                                Log.error(TAG, "sesame energyDynamic reply err:");
                                Log.printStackTrace(TAG, th);
                            }
                            er.finish();
                        }, "Sesame-EnergyDynamic").start();
                        break;
                    }
                    case "com.eg.android.AlipayGphone.sesame.forestProbe": {
                        BroadcastReceiver.PendingResult fpr = goAsync();
                        new Thread(() -> {
                            try {
                                String uid = io.github.stone.sesame.util.idMap.UserIdMap.getCurrentUid();
                                if (StringUtil.isEmpty(uid)) {
                                    Log.record("森林受限试探跳过：当前无账号");
                                    return;
                                }
                                io.github.stone.sesame.data.ConfigV2.load(uid);
                                Log.switchVerify("森林受限试探♻️[手动]收到试探广播，开始在支付宝进程内试探");
                                io.github.stone.sesame.model.task.antForest.AntForestV2.probeOnceNow();
                            } catch (Throwable th) {
                                Log.switchVerify("森林受限试探♻️[手动]广播执行异常：" + th);
                                Log.printStackTrace(TAG, th);
                            } finally {
                                fpr.finish();
                            }
                        }, "Sesame-ForestProbe").start();
                        break;
                    }
                    case "com.eg.android.AlipayGphone.sesame.manualTask": {
                        String manualTask = intent.getStringExtra("task");
                        BroadcastReceiver.PendingResult mpr = goAsync();
                        new Thread(() -> {
                            try {
                                switch (manualTask == null ? "" : manualTask) {
                                    case "whackMole":
                                        io.github.stone.sesame.model.task.antForest.AntForestV2.manualWhackMole();
                                        break;
                                    case "energyRain":
                                        io.github.stone.sesame.model.task.antForest.AntForestV2.manualEnergyRain();
                                        break;
                                    case "sendBackAnimal":
                                        io.github.stone.sesame.model.task.antFarm.AntFarm.manualSendBackAnimal();
                                        break;
                                    case "farmGame":
                                        io.github.stone.sesame.model.task.antFarm.AntFarm.manualFarmGame();
                                        break;
                                }
                            } catch (Throwable th) {
                                Log.printStackTrace(TAG, th);
                            } finally {
                                mpr.finish();
                            }
                        }, "Sesame-ManualTask").start();
                        break;
                    }
                    case "com.eg.android.AlipayGphone.sesame.reLogin":
                        reLogin();
                        break;
                    case "com.eg.android.AlipayGphone.sesame.status":
                        try {
                            // 定向回包, 避免隐式广播被拦截或延迟
                            Intent statusReply = new Intent("io.github.stone.sesame.status");
                            statusReply.setPackage(BuildConfig.APPLICATION_ID);
                            context.sendBroadcast(statusReply);
                        } catch (Throwable th) {
                            Log.error(TAG, "sesame sendBroadcast status err:");
                            Log.printStackTrace(TAG, th);
                        }
                        break;
                    case "com.eg.android.AlipayGphone.sesame.rpctest":
                        try {
                            String method = intent.getStringExtra("method");
                            String data = intent.getStringExtra("data");
                            String type = intent.getStringExtra("type");
                            TestRpc.start(method, data, type);
                        } catch (Throwable th) {
                            Log.error(TAG, "sesame rpctest err:");
                            Log.printStackTrace(TAG, th);
                        }
                        break;
                    case "com.eg.android.AlipayGphone.sesame.manualSwitch": {
                        final String manualUid = intent.getStringExtra(DdHostEntry.EXTRA_MANUAL_UID);
                        final String manualReqId = intent.getStringExtra(DdHostEntry.EXTRA_MANUAL_REQ_ID);
                        BroadcastReceiver.PendingResult msr = goAsync();
                        new Thread(() -> {
                            try {
                                handleManualSwitchRequest(context, manualUid, manualReqId);
                            } catch (Throwable th) {
                                Log.printStackTrace(TAG, th);
                            } finally {
                                msr.finish();
                            }
                        }, "Sesame-ManualSwitch").start();
                        break;
                    }
                }
            }
        }
    }

    /** v21119 ST 账号列表手动直切：停当前任务 -> 切号 -> 走手动切换初始化 -> 回执 ST */
    private void handleManualSwitchRequest(Context context, String targetUid, String reqId) {
        String keyReq = reqId == null ? "" : reqId;
        String uid = targetUid == null ? "" : targetUid.trim();
        if (uid.isEmpty()) {
            sendManualSwitchResult(context, uid, keyReq, "fail", "缺少目标账号");
            return;
        }
        String replayStatus = null;
        String replayMsg = null;
        synchronized (MANUAL_SWITCH_LOCK) {
            if (!keyReq.isEmpty() && keyReq.equals(manualSwitchActiveReq)) {
                return;
            }
            if (!keyReq.isEmpty() && keyReq.equals(manualSwitchLastReq)) {
                replayStatus = manualSwitchLastStatus;
                replayMsg = manualSwitchLastMsg;
            } else {
                manualSwitchActiveReq = keyReq;
            }
        }
        if (replayStatus != null) {
            sendManualSwitchResult(context, uid, keyReq, replayStatus, replayMsg);
            return;
        }
        sendManualSwitchResult(context, uid, keyReq, "accepted", "");
        String status = "fail";
        String message = "切换失败";
        try {
            String current = AlipayAccountSwitchBridge.currentUid();
            if (!StringUtil.isEmpty(current) && current.equals(uid)) {
                status = "already";
                message = "已是当前登录账号";
            } else {
                // 先直接结束当前账号正在运行的任务，避免串号
                try {
                    if (mainTask != null) {
                        mainTask.stopTask();
                    }
                } catch (Throwable ignored) {
                }
                try {
                    ModelTask.stopAllTask();
                } catch (Throwable ignored) {
                }
                String loginId = null;
                try {
                    for (AlipayAccountSwitchBridge.HostAccount account
                            : AlipayAccountSwitchBridge.accounts()) {
                        if (account != null && uid.equals(account.uid)) {
                            loginId = account.loginId;
                            break;
                        }
                    }
                } catch (Throwable ignored) {
                }
                if (StringUtil.isEmpty(loginId)) {
                    status = "fail";
                    message = "未找到目标账号的登录信息";
                } else {
                    boolean switched = false;
                    try {
                        switched = AlipayAccountSwitchBridge.switchTo(uid, loginId);
                    } catch (Throwable ignored) {
                    }
                    if (!switched) {
                        if (AlipayAccountSwitchBridge.isManualLoginRequired()) {
                            status = "relogin";
                            message = "目标账号需先在支付宝手动登录一次";
                        } else {
                            status = "fail";
                            message = "支付宝未受理切号请求";
                        }
                    } else {
                        boolean confirmed = false;
                        for (int i = 0; i < 25; i++) {
                            try {
                                Thread.sleep(300L);
                            } catch (InterruptedException e) {
                                break;
                            }
                            if (uid.equals(AlipayAccountSwitchBridge.currentUid())) {
                                confirmed = true;
                                break;
                            }
                        }
                        if (!confirmed) {
                            status = "fail";
                            message = "已发起切换但未确认生效，请查看支付宝登录状态";
                        } else if (uid.equals(UserIdMap.getRealCurrentUid())) {
                            status = "ok";
                            message = "已切换到目标账号";
                        } else {
                            AccountSwitchController.markManualSwitch();
                            Boolean okInit = Boolean.FALSE;
                            try {
                                init = false;
                                okInit = initHandler(true);
                            } finally {
                                init = true;
                                AccountSwitchController.clearManualSwitch();
                            }
                            if (Boolean.TRUE.equals(okInit)) {
                                status = "ok";
                                message = "已切换到目标账号";
                                try {
                                    Log.switchVerify("用户手动切换：已切换到账号 " + uid);
                                } catch (Throwable ignored) {
                                }
                            } else {
                                status = "fail";
                                message = "切换后初始化失败";
                            }
                        }
                    }
                }
            }
        } catch (Throwable t) {
            status = "fail";
            message = "切换异常: " + t.getClass().getSimpleName();
            try {
                Log.printStackTrace(TAG, t);
            } catch (Throwable ignored) {
            }
        } finally {
            synchronized (MANUAL_SWITCH_LOCK) {
                if (!keyReq.isEmpty()) {
                    manualSwitchLastReq = keyReq;
                    manualSwitchLastStatus = status;
                    manualSwitchLastMsg = message;
                }
                manualSwitchActiveReq = "";
            }
        }
        sendManualSwitchResult(context, uid, keyReq, status, message);
    }

    private static void sendManualSwitchResult(Context context, String uid, String reqId,
                                               String status, String message) {
        try {
            Intent reply = new Intent(DdHostEntry.ACTION_MANUAL_SWITCH_RESULT);
            reply.setPackage(BuildConfig.APPLICATION_ID);
            reply.putExtra(DdHostEntry.EXTRA_MANUAL_UID, uid);
            reply.putExtra(DdHostEntry.EXTRA_MANUAL_REQ_ID, reqId);
            reply.putExtra(DdHostEntry.EXTRA_MANUAL_RESULT_STATUS, status);
            reply.putExtra(DdHostEntry.EXTRA_MANUAL_RESULT_MESSAGE, message);
            context.sendBroadcast(reply);
        } catch (Throwable ignored) {
        }
    }

    /**
     * 广播接收器注册标记：写在 System 属性里，同一进程内跨类加载器共享。
     * 只靠静态字段无法跨类加载器去重，会出现同一进程两个接收器、指令被执行两遍。
     */
    private static final String PROP_BROADCAST_REGISTERED = "sesame.bc.registered";

    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    private void registerBroadcastReceiver(Context context) {
        synchronized (ApplicationHook.class) {
            try {
                if ("1".equals(System.getProperty(PROP_BROADCAST_REGISTERED))) {
                    // 本进程已经有接收器了（可能是另一个类加载器登记的），不再重复登记。
                    // 只有本类加载器自己没登记过时才提示一句，便于以后查「指令没响应」的问题。
                    if (!broadcastReceiverRegistered) {
                        // 用 system 日志而不是 runtime：runtime 开关默认关闭，写了也看不到
                        Log.system(TAG, "本进程已有广播接收器(其它类加载器)，跳过重复注册");
                    }
                    return;
                }
                Context app = context;
                try {
                    Context c = context.getApplicationContext();
                    if (c != null) {
                        app = c;
                    }
                } catch (Throwable ignored) {
                }
                if (broadcastReceiverRegistered && broadcastReceiver != null) {
                    try {
                        app.unregisterReceiver(broadcastReceiver);
                        broadcastReceiverRegistered = false;
                        broadcastReceiver = null;
                        Log.i(TAG, "hook unregisterBroadcastReceiver successfully");
                    } catch (Throwable t) {
                        // 只有该 Context 上不存在这个接收器时才会抛"not registered"(宿主可能已自行清理)。
                        // 这种情形下跳过注册会让 ST 的广播命令彻底失效，所以继续注册；
                        // 因为该 Context 本来就没有它，重新注册不会出现两个接收器。
                        // 其它未知异常仍按原逻辑跳过注册，避免真的产生重复接收器。
                        boolean notRegistered = t instanceof IllegalArgumentException
                                && String.valueOf(t.getMessage()).contains("not registered");
                        broadcastReceiverRegistered = false;
                        broadcastReceiver = null;
                        Log.error(TAG, "hook unregisterBroadcastReceiver err"
                                + (notRegistered ? ", continue re-register:" : ", skip re-register:"));
                        Log.printStackTrace(TAG, t);
                        if (!notRegistered) {
                            return;
                        }
                    }
                }

                IntentFilter intentFilter = new IntentFilter();
                intentFilter.addAction("com.eg.android.AlipayGphone.sesame.restart");
                intentFilter.addAction("com.eg.android.AlipayGphone.sesame.execute");
                intentFilter.addAction("com.eg.android.AlipayGphone.sesame.runModel");
                intentFilter.addAction("com.eg.android.AlipayGphone.sesame.reLogin");
                intentFilter.addAction("com.eg.android.AlipayGphone.sesame.status");
                intentFilter.addAction("com.eg.android.AlipayGphone.sesame.rpctest");
                intentFilter.addAction("com.eg.android.AlipayGphone.sesame.manualTask");
                intentFilter.addAction("com.eg.android.AlipayGphone.sesame.forestProbe");
                intentFilter.addAction("com.eg.android.AlipayGphone.sesame.deleteFriend");
                intentFilter.addAction("com.eg.android.AlipayGphone.sesame.energyDynamic");
                intentFilter.addAction(ACTION_ALIPAY_MANUAL_SWITCH);

                broadcastReceiver = new AlipayBroadcastReceiver();
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    app.registerReceiver(broadcastReceiver, intentFilter, Context.RECEIVER_EXPORTED);
                } else {
                    app.registerReceiver(broadcastReceiver, intentFilter);
                }
                broadcastReceiverRegistered = true;
                System.setProperty(PROP_BROADCAST_REGISTERED, "1");
                Log.i(TAG, "hook registerBroadcastReceiver successfully");
            } catch (Throwable th) {
                Log.error(TAG, "hook registerBroadcastReceiver err:");
                Log.printStackTrace(TAG, th);
            }
        }
    }

    private static final String LEGACY_SLIDER_MAX_VERSION = "10.6.58.99999";

    private static volatile boolean legacySliderInstalled;

    /**
     * 后台安装验证/账号限制 Hook。
     * 账号包 dex 扫描和类 Hook 都比较重，不能放在宿主主线程；
     * 这里只提交任务，主线程立即返回。执行完后允许再次提交，
     * 以便运行期间新开启的开关也能在下次初始化时生效。
     */
    private void scheduleFeatureHooks() {
        if (!featureHooksScheduled.compareAndSet(false, true)) {
            return;
        }
        runInBackground("Sesame-FeatureHooks", () -> {
            try {
                installFeatureHooks();
            } finally {
                featureHooksScheduled.set(false);
            }
        });
    }

    private static void runInBackground(String name, Runnable task) {
        Thread thread = new Thread(task, name);
        thread.setDaemon(true);
        thread.start();
    }

    /**
     * 按支付宝版本选择验证实现：
     * 旧版本沿用项目原有的 SimplePageManager + MotionEvent，处理回调内阻塞执行滑动；
     * 新版本使用拼图/RDS Hook 链，命中后阻断原流程并直接返回结果。
     */
    private void installFeatureHooks() {
        try {
            if (isLegacySliderVersion()) {
                if (FeatureFlagStore.isSlideCaptchaEnabled()) {
                    initSimplePageManager();
                }
            } else {
                // 新版拼图 Hook 的每个回调都会实时检查开关，这里始终安装，
                // 避免开关在进程启动之后才打开时必须重启支付宝才生效。
                PuzzleCaptchaHook.install(classLoader);
                // 部分验证以 XRiverActivity 页面形式弹出（H5 滑动/拼图），
                // 不经过 RDS Dialog Hook，这里同时注册页面处理器作为补充。
                registerPageCaptchaHandler();
            }
        } catch (Throwable t) {
            Log.printStackTrace(TAG + "#安装滑动/拼图验证 Hook", t);
        }
        try {
            // 自动切号也需要保护本地登录账号记录，否则超过 5 个会被账号管理页清理。
            if (FeatureFlagStore.isAccountListProtected()) {
                AccountLimitHook.install(classLoader);
            }
        } catch (Throwable t) {
            Log.printStackTrace(TAG + "#安装账号限制 Hook", t);
        }
    }

    private void registerPageCaptchaHandler() {
        try {
            final Captcha1Handler legacy = new Captcha1Handler();
            addHandler("com.alipay.mobile.nebulax.xriver.activity.XRiverActivity",
                    (activity, root) -> {
                        if (!FeatureFlagStore.isSlideCaptchaEnabled()) {
                            return false;
                        }
                        // 高版本先用拼图方案（截图+缺口识别+拖动）自动过验证；处理期间先让路，
                        // 避免“滑动到底”把拼图拖坏。拼图失败后会自动回调本地滑动逻辑。
                        if (PuzzleCaptchaSolver.isHandling()) {
                            Log.i(TAG, "XRiver 拼图自动验证进行中，暂缓本地滑动");
                            return true;
                        }
                        return legacy.handleActivity(activity, root);
                    });
        } catch (Throwable t) {
            Log.printStackTrace(TAG + "#注册页面验证处理器失败", t);
        }
    }

    private boolean isLegacySliderVersion() {
        if (alipayVersion == null || alipayVersion.toString().isEmpty()) {
            return false;
        }
        return alipayVersion.compareTo(new AlipayVersion(LEGACY_SLIDER_MAX_VERSION)) <= 0;
    }

    // 项目原有滑动验证实现：只用于旧版本，滑动过程在 Activity 处理回调中同步完成。
    private void initSimplePageManager() {
        if (legacySliderInstalled) {
            return;
        }
        if (shouldEnableSimplePageManager()) {
            enableWindowMonitoring(classLoader);
            addHandler("com.alipay.mobile.nebulax.xriver.activity.XRiverActivity", new Captcha1Handler());
            addHandler("com.eg.android.AlipayGphone.AlipayLogin", new Captcha2Handler());
            legacySliderInstalled = true;
        }
    }

    private boolean shouldEnableSimplePageManager() {
        if (alipayVersion == null || alipayVersion.toString().isEmpty()) {
            return false;
        }
        if (!isLegacySliderVersion()) {
            Log.i("目标应用版本[" + alipayVersion.getVersionString() + "]高于[" + LEGACY_SLIDER_MAX_VERSION + "]，改用拼图/RDS Hook 实现");
            return false;
        }
        return true;
    }

    /**
     * 抓取支付宝小程序（含小游戏）的网络请求与响应，只读不写，不影响原有链路。
     * 请求入口：AsyncRequestHandler.processAsyncRequest(ctx,app,page,RequestModel,ParamsModel,...)
     * 响应出口：HttpRequestResponseTrigger.onHandleResponse(url, body, ext, ...)
     * 两个类位于小程序插件 dex 中延迟加载，故先尝试直接加载，同时监听 ClassLoader.loadClass。
     */
    private void hookMiniProgramNetwork() {
        tryHookMiniNetworkClass(MINI_RESP_CLASS);
        tryHookMiniNetworkClass(ASYNC_REQUEST_HANDLER_CLASS);
        // 增强版全通道抓包：OkHttp(HTTP+WebSocket) / Ariver WebSocket & JSAPI / H5 传输层 / HttpURLConnection / WebView(UC)
        MiniProgramCaptureHook.install(classLoader, processName, this::miniDebugEnabled);
        installDeferredNetworkHook();
        captureHooksInstalled = true;
    }

    /** P20（D57）：抓包 hook 是否已安装（会话关闭时不卸载类 hook，只卸载类加载监听并复位 WebView 调试） */
    private static volatile boolean captureHooksInstalled = false;

    /** P20（D57）：抓包开关即会话——监听 settings.json 变化，关→卸载类加载监听＋复位 WebView 调试；开→重装 */
    private static android.os.FileObserver captureSwitchObserver;

    private void startCaptureSwitchObserver() {
        if (captureSwitchObserver != null) {
            return;
        }
        try {
            final String dirPath = io.github.stone.sesame.util.FileUtil.CONFIG_DIRECTORY_FILE.getAbsolutePath();
            android.os.FileObserver observer = new android.os.FileObserver(dirPath,
                    android.os.FileObserver.CLOSE_WRITE
                            | android.os.FileObserver.MOVED_TO
                            | android.os.FileObserver.CREATE) {
                @Override
                public void onEvent(int event, String path) {
                    if (path != null && !path.endsWith("settings.json")) {
                        return;
                    }
                    try {
                        io.github.stone.sesame.util.CaptureSwitch.invalidate();
                        final boolean on = io.github.stone.sesame.util.CaptureSwitch.isMiniProgramEnabled();
                        runInBackground("Sesame-CaptureSwitch", () -> {
                            try {
                                if (on) {
                                    if (!captureHooksInstalled) {
                                        hookMiniProgramNetwork();
                                        Log.mini("小程序抓包开关已打开，抓包 hook 已重装");
                                    }
                                } else {
                                    MiniProgramCaptureHook.resetWebViewDebugging();
                                    uninstallDeferredNetworkHook();
                                    Log.mini("小程序抓包开关已关闭：已卸载类加载监听并复位 WebView 调试");
                                }
                            } catch (Throwable ignored) {
                            }
                        });
                    } catch (Throwable ignored) {
                    }
                }
            };
            observer.startWatching();
            captureSwitchObserver = observer;
        } catch (Throwable t) {
            try {
                Log.err(TAG, "startCaptureSwitchObserver err:", t);
            } catch (Throwable ignored) {
            }
        }
    }

    /** 子进程 hook 延迟安装是否已调度（每个进程只调度一次） */
    private static volatile boolean miniHookInstallScheduled = false;

    /**
     * 进程 attach / init 后立即尝试安装一次；开关尚未打开时前 60 秒每 5 秒复查，
     * 之后每 15 秒低频复查直到打开并安装完成，支持运行期间热开启「小程序/小游戏抓包」开关无需强杀重启。
     * 未开启该开关时不会安装 hook，避免启动卡死闪退。
     */
    private void scheduleMiniHookInstall() {
        if (miniHookInstallScheduled) {
            return;
        }
        miniHookInstallScheduled = true;
        startCaptureSwitchObserver();
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                // P20（D51）：首屏后再延迟 1.5 秒尝试安装，抓包开关本来就开着时也不把 hook 安装挤在冷启动路径上
                try {
                    Thread.sleep(1500L);
                } catch (InterruptedException e) {
                    return;
                }
                if (tryInstallMiniHook()) {
                    return;
                }
                // 前 60 秒每 5 秒复查，之后每 15 秒低频复查直到热生效
                for (int i = 0; ; i++) {
                    try {
                        Thread.sleep(i < 12 ? 5000L : 15000L);
                    } catch (InterruptedException e) {
                        return;
                    }
                    if (tryInstallMiniHook()) {
                        return;
                    }
                }
            }
        }, "sesame-mini-hook");
        t.setDaemon(true);
        t.start();
    }

    /** 尝试安装小程序网络记录 hook：开关未打开返回 false（继续轮询），安装完成返回 true */
    private boolean tryInstallMiniHook() {
        try {
            if (!miniDebugEnabled()) {
                return false;
            }
            hookMiniProgramNetwork();
            Log.mini("小程序抓包进程启动[" + processName + "]");
            return true;
        } catch (Throwable t) {
            Log.mini("小程序抓包进程[" + processName + "]启动失败: " + t.getMessage());
            return false;
        }
    }

    private void tryHookMiniNetworkClass(String className) {
        if (deferredHookedClasses.contains(className)) {
            return;
        }
        try {
            hookMiniNetworkClass(XposedHelpers.findClass(className, classLoader));
        } catch (Throwable ignored) {
            // 类尚未加载，交给 loadClass 延迟监听
        }
    }

    /** 请求暂存：域名白名单过滤后按精确 URL 保存，等待 onHandleResponse 配对（只读，不修改原请求） */
    private void pendingMiniRequest(String url, String method, String data) {
        if (url == null || url.length() == 0 || !isGameApi(url)) {
            return;
        }
        String body = "";
        if (data != null && data.length() > 0) {
            body = data;
            // rantu 走 application/x-www-form-urlencoded：data=<urlencoded JSON>；
            // gamesapi2 等接口直接是裸 JSON，不能 URLDecoder 解码（'+' 会被误转为空格）
            if (body.startsWith("data=")) {
                body = body.substring(5);
                try {
                    body = URLDecoder.decode(body, "UTF-8");
                } catch (Throwable ignored) {
                }
            }
            body = clip(deepPrettyJson(body));
        }
        // shryou（城主别慌）登录链加密无法自行构造，从游戏自身上报流量里学习 uid
        if (url.contains("shryou.com")) {
            MiniGameVendorReporter.observeTraffic(url, body);
        }
        // timestamp+sign 使每次请求的完整 URL 唯一，天然可作为请求/响应配对键；
        // 但同一 URL 连续请求时仍会撞键，用队列按先后顺序配对，避免参数被后来的请求覆盖
        java.util.Deque<String[]> queue = pendingMiniRequests.computeIfAbsent(url,
                k -> new java.util.concurrent.ConcurrentLinkedDeque<>());
        queue.addLast(new String[]{
                String.valueOf(System.currentTimeMillis()),
                "MINI "
                        + (method == null || method.length() == 0 ? "?" : method) + " " + url,
                body
        });
        while (queue.size() > MAX_PENDING_PER_URL) {
            queue.pollFirst();
        }
    }

    /** 记录小程序响应：与暂存请求按 URL 配对，按 时间/方法/参数/数据 单条输出，只保留游戏业务接口 */
    private void logMiniResponse(Object[] args, Object thisObject) {
        if (!miniDebugEnabled() || args == null || args.length < 2 || args[0] == null) {
            // 诊断：onHandleResponse 被调用但参数不足，记录原始参数结构便于排查签名变化
            if (miniDebugEnabled() && args != null) {
                StringBuilder sb = new StringBuilder("小程序onHandleResponse参数不足: len=").append(args.length);
                for (int i = 0; i < args.length; i++) {
                    sb.append(" arg[").append(i).append("]=")
                            .append(args[i] == null ? "null" : args[i].getClass().getName());
                }
                Log.mini(sb.toString());
            }
            return;
        }
        String url = args[0].toString();
        // 诊断：记录所有到达 onHandleResponse 的 URL，便于判断游戏流量是否走该 hook 以及是否被黑名单过滤
        if (!isGameApi(url)) {
            Log.mini("小程序onHandleResponse过滤URL: " + url + " 进程=" + processName);
            return;
        }
        ensureAsyncRequestHook(thisObject != null ? thisObject.getClass().getClassLoader() : classLoader);
        Object rawBody = args[1];
        String body = rawBody != null ? clip(deepPrettyJson(String.valueOf(rawBody))) : "";
        java.util.Deque<String[]> queue = pendingMiniRequests.get(url);
        String[] record = queue != null ? queue.pollFirst() : null;
        if (queue != null && queue.isEmpty()) {
            pendingMiniRequests.remove(url, queue);
        }
        String time;
        String methodLine;
        String params;
        if (record != null) {
            time = record[0];
            methodLine = record[1];
            params = record[2];
        } else {
            // 请求先于 hook 安装或走未覆盖的通道（如 PaladinX 原生请求）：首次输出一次调用栈帮助定位请求类
            if (deferredHookedClasses.add("DIAG_UNPAIRED_STACK:" + processName)) {
                StringBuilder st = new StringBuilder("未配对响应调用栈[").append(processName).append("] url=").append(url)
                        .append(" argsLen=").append(args.length);
                for (int i = 2; i < args.length; i++) {
                    st.append(" arg[").append(i).append("]=")
                            .append(args[i] == null ? "null" : args[i].getClass().getName() + ":" + args[i]);
                }
                StackTraceElement[] frames = Thread.currentThread().getStackTrace();
                for (int i = 10; i < Math.min(frames.length, 42); i++) {
                    st.append(" <- ").append(frames[i].getClassName()).append(".").append(frames[i].getMethodName());
                }
                Log.mini(st.toString());
            }
            time = String.valueOf(System.currentTimeMillis());
            methodLine = "MINI ? " + url;
            params = "";
        }
        Log.mini("记录\n时间: " + time + "\n方法: " + methodLine + "\n参数: " + params + "\n数据: " + body + "\n");
    }

    /**
     * 响应首包到达时兜底补装 AsyncRequestHandler hook（正常情况下类加载时已在
     * hookMiniNetworkClass 中装好；此处防止 loadClass 监听漏回调）。
     */
    private void ensureAsyncRequestHook(ClassLoader loader) {
        if (deferredHookedClasses.contains(ASYNC_REQUEST_HANDLER_CLASS)) {
            return;
        }
        try {
            Class<?> clazz = Class.forName(ASYNC_REQUEST_HANDLER_CLASS, false, loader);
            if (!deferredHookedClasses.add(ASYNC_REQUEST_HANDLER_CLASS)) {
                return;
            }
            installAsyncRequestHookOnClass(clazz);
        } catch (Throwable ignored) {
            // 类尚未加载：loadClass 监听命中后会安装，这里不打日志避免噪音
        }
    }

    /**
     * 定点 hook 真实请求入口（由响应调用栈与方法清单确认）：
     *   AsyncRequestHandler.processAsyncRequest(ApiContext,App,Page,RequestModel,ParamsModel,...,String,...)
     * paramsJson 在到达此处前已被拆进 RequestModel/ParamsModel 的字段，故递归收集模型中的字符串。
     * 调用方需已持有 deferredHookedClasses 中的去重标记。
     */
    private void installAsyncRequestHookOnClass(Class<?> clazz) {
        XposedBridge.hookAllMethods(clazz, "processAsyncRequest", new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam p) {
                try {
                    logRequestFromModels(p.args);
                } catch (Throwable ignored) {
                }
            }
        });
        if (miniDebugEnabled()) {
            Log.mini("小程序抓包hook已安装: AsyncRequestHandler.processAsyncRequest 进程=" + processName);
        }
    }
    /** 从 processAsyncRequest 的模型参数中提取游戏请求（先找完整 paramsJson，再按 url/body 拼装） */
    private void logRequestFromModels(Object[] args) {
        if (!miniDebugEnabled() || args == null) {
            return;
        }
        java.util.List<String> strings = new java.util.ArrayList<>();
        java.util.Set<Object> visited =
                java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<Object, Boolean>());
        for (Object arg : args) {
            collectStrings(arg, 3, visited, strings);
            if (strings.size() > 256) {
                break;
            }
        }
        // 1) 模型里若仍保留完整 paramsJson
        for (String s : strings) {
            if (s.length() >= 8 && s.indexOf('"') >= 0) {
                try {
                    JSONObject jo = new JSONObject(s);
                    String u = jo.optString("url");
                    if (u.length() > 0 && isGameApi(u)) {
                        pendingMiniRequest(u, jo.optString("method", "GET"), jo.optString("data"));
                        return;
                    }
                } catch (Throwable ignored) {
                }
            }
        }
        // 2) url 与 body 被拆成独立字段：模型里可能有多个 URL（referer/广告配置等），
        //    给所有候选 URL 登记同一份暂存，响应回来时精确 URL 自然命中真实请求
        String method = null;
        for (String s : strings) {
            if ("GET".equals(s) || "POST".equals(s) || "PUT".equals(s) || "DELETE".equals(s)) {
                method = s;
                break;
            }
        }
        String body = null;
        for (String s : strings) {
            if (s.startsWith("data=")) {
                body = s;
                break;
            }
        }
        if (body == null) {
            for (String s : strings) {
                if (s.startsWith("{") && s.length() > 16 && (body == null || s.length() > body.length())) {
                    body = s;
                }
            }
        }
        // 登录/上报参数常见 form-urlencoded（key=value&...）形式，JSON 之外再兜一层
        if (body == null) {
            for (String s : strings) {
                if (s.length() > 8 && s.length() < 8192 && s.indexOf('=') > 0
                        && !s.startsWith("http") && s.indexOf('\n') < 0 && s.indexOf('<') < 0) {
                    body = s;
                    break;
                }
            }
        }
        java.util.Set<String> candidates = new java.util.LinkedHashSet<>();
        for (String s : strings) {
            if (s.startsWith("http") && isGameApi(s)) {
                candidates.add(s.trim());
                if (candidates.size() >= 3) {
                    break;
                }
            }
        }
        for (String url : candidates) {
            pendingMiniRequest(url, method, body);
        }
    }

    /** 各类实例字段缓存（含父类链），避免网络热路径重复反射 */
    private static final java.util.Map<Class<?>, java.util.List<java.lang.reflect.Field>> modelFieldsCache =
            new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * 递归收集对象图中的 String：字段读取含父类链，com.alipay 模型对象继续下钻，
     * Map/Collection 取元素，深度与对象数双重上限，只读。
     */
    private void collectStrings(Object obj, int depth, java.util.Set<Object> visited, java.util.List<String> out) {
        if (obj == null || depth < 0 || visited.size() > 128) {
            return;
        }
        if (obj instanceof String) {
            String s = (String) obj;
            if (s.length() > 0) {
                out.add(s);
            }
            return;
        }
        Class<?> c = obj.getClass();
        if (c.isPrimitive() || obj instanceof Number || obj instanceof Boolean
                || obj instanceof Character || obj instanceof Enum) {
            return;
        }
        // 请求体常以 byte[]（protobuf/加密包）形式存在：可读 UTF-8 时按文本收集
        if (c == byte[].class) {
            String text = printableUtf8((byte[]) obj);
            if (text != null) {
                out.add(text);
            }
            return;
        }
        if (c.isArray()) {
            return;
        }
        if (obj instanceof java.util.Map) {
            if (!visited.add(obj)) {
                return;
            }
            for (Object v : ((java.util.Map<?, ?>) obj).values()) {
                collectStrings(v, depth - 1, visited, out);
            }
            return;
        }
        if (obj instanceof java.util.Collection) {
            if (!visited.add(obj)) {
                return;
            }
            for (Object v : (java.util.Collection<?>) obj) {
                collectStrings(v, depth - 1, visited, out);
            }
            return;
        }
        String className = c.getName();
        if (!className.startsWith("com.alipay")) {
            // 非支付宝请求模型也下钻：登录/上报的 body 常挂在厂商 SDK 的 Request 对象上。
            // 只对疑似请求相关类下钻，避免遍历 UI/系统大对象拖慢小程序
            String lower = className.toLowerCase(java.util.Locale.ROOT);
            if (!(lower.contains("request") || lower.contains("param") || lower.contains("body")
                    || lower.contains("http") || lower.contains("network") || lower.contains("postdata")
                    || lower.contains("msg"))) {
                return;
            }
        }
        if (!visited.add(obj)) {
            return;
        }
        for (java.lang.reflect.Field f : modelFieldsCache.computeIfAbsent(c, this::resolveInstanceFields)) {
            try {
                collectStrings(f.get(obj), depth - 1, visited, out);
            } catch (Throwable ignored) {
            }
        }
    }

    /** byte[] 按 UTF-8 解码；可打印字符占比足够才返回，避免把二进制协议包当文本 */
    private String printableUtf8(byte[] bytes) {
        if (bytes == null || bytes.length == 0 || bytes.length > 65536) {
            return null;
        }
        try {
            String text = new String(bytes, "UTF-8");
            int len = text.length();
            if (len == 0) {
                return null;
            }
            int printable = 0;
            for (int i = 0; i < len; i++) {
                char ch = text.charAt(i);
                if (ch >= 0x20 || ch == '\n' || ch == '\r' || ch == '\t') {
                    printable++;
                }
            }
            return printable * 10L >= len * 9L ? text : null;
        } catch (Throwable ignored) {
        }
        return null;
    }

    private java.util.List<java.lang.reflect.Field> resolveInstanceFields(Class<?> clazz) {
        java.util.List<java.lang.reflect.Field> list = new java.util.ArrayList<>();
        Class<?> cur = clazz;
        int guard = 0;
        while (cur != null && cur != Object.class && guard++ < 6) {
            for (java.lang.reflect.Field fld : cur.getDeclaredFields()) {
                int mods = fld.getModifiers();
                if (java.lang.reflect.Modifier.isStatic(mods)) {
                    continue;
                }
                Class<?> t = fld.getType();
                if (t == String.class || t == byte[].class || t.getName().startsWith("com.alipay")
                        || java.util.Map.class.isAssignableFrom(t) || java.util.Collection.class.isAssignableFrom(t)) {
                    try {
                        fld.setAccessible(true);
                        list.add(fld);
                    } catch (Throwable ignored) {
                    }
                }
            }
            cur = cur.getSuperclass();
        }
        return list;
    }

    /** 非业务域名：日志埋点/监控/小程序包静态资源 CDN，命中即不记录 */
    private static final String[] MINI_HOST_BLACKLIST = {
            "hybrid.alipay-eco.com", "xxl-log", "mmstat", "amdc.", "arms",
            "alicdn.com", "tbcdn.cn", "alipayobjects.com", "gtimg.cn"
    };

    /** 静态资源后缀（按 ? 之前的路径判断）：命中即不记录；不包含 .json，避免误过滤返回 JSON 的业务接口 */
    private static final String[] MINI_STATIC_SUFFIX = {
            ".js", ".css", ".png", ".jpg", ".jpeg", ".gif", ".webp", ".ico",
            ".svg", ".woff", ".woff2", ".ttf", ".html", ".htm", ".mp4", ".mp3"
    };

    /**
     * 是否记录该小程序请求：开关打开期间默认记录全部小程序 API 请求，
     * 仅排除埋点/日志/监控域名和静态资源，避免白名单域名导致其他游戏抓不到。
     */
    private boolean isGameApi(String url) {
        if (url == null || url.length() < 8) {
            return false;
        }
        String lower = url.toLowerCase();
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) {
            return false;
        }
        for (String host : MINI_HOST_BLACKLIST) {
            if (lower.contains(host)) {
                return false;
            }
        }
        int query = lower.indexOf('?');
        String path = query >= 0 ? lower.substring(0, query) : lower;
        int slash = path.indexOf('/', 8);
        if (slash >= 0) {
            path = path.substring(slash);
        }
        for (String suffix : MINI_STATIC_SUFFIX) {
            if (path.endsWith(suffix)) {
                return false;
            }
        }
        return true;
    }

    /** 把 JSON 中嵌套转义的 JSON 字符串逐层展开为单行紧凑形式；非 JSON 原样返回并折掉换行 */
    private String deepPrettyJson(String raw) {
        if (raw == null) {
            return "";
        }
        String s = raw.trim();
        try {
            Object parsed;
            if (s.startsWith("{")) {
                parsed = deepParseJson(new JSONObject(s));
            } else if (s.startsWith("[")) {
                parsed = deepParseJson(new JSONArray(s));
            } else {
                return raw.replaceAll("\\r?\\n", " ");
            }
            // toString() 为单行紧凑输出，保证每条日志只占一行
            String out = (parsed instanceof JSONObject)
                    ? ((JSONObject) parsed).toString()
                    : ((JSONArray) parsed).toString();
            return out.replaceAll("\\r?\\n", " ");
        } catch (Throwable t) {
            return raw.replaceAll("\\r?\\n", " ");
        }
    }

    private Object deepParseJson(Object value) {
        try {
            if (value instanceof JSONObject) {
                JSONObject obj = (JSONObject) value;
                JSONObject out = new JSONObject();
                JSONArray names = obj.names();
                if (names != null) {
                    for (int i = 0; i < names.length(); i++) {
                        String key = names.optString(i);
                        out.put(key, deepParseJson(obj.opt(key)));
                    }
                }
                return out;
            }
            if (value instanceof JSONArray) {
                JSONArray arr = (JSONArray) value;
                JSONArray out = new JSONArray();
                for (int i = 0; i < arr.length(); i++) {
                    out.put(deepParseJson(arr.opt(i)));
                }
                return out;
            }
            if (value instanceof String) {
                String str = ((String) value).trim();
                boolean jsonObj = str.startsWith("{") && str.endsWith("}");
                boolean jsonArr = str.startsWith("[") && str.endsWith("]");
                if (jsonObj || jsonArr) {
                    return jsonObj ? deepParseJson(new JSONObject(str)) : deepParseJson(new JSONArray(str));
                }
            }
        } catch (Throwable ignored) {
        }
        return value;
    }

    private String clip(String s) {
        if (s != null && s.length() > MAX_LOG_LEN) {
            return s.substring(0, MAX_LOG_LEN) + "...(truncated)";
        }
        return s;
    }

    private static final String MINI_RESP_CLASS =
            "com.alipay.android.phone.event.ariver.network.HttpRequestResponseTrigger";
    private static final String ASYNC_REQUEST_HANDLER_CLASS =
            "com.alipay.android.phone.wallet.aompnetwork.request.AsyncRequestHandler";

    /** 单条日志最大长度：过小的上限会把游戏大响应截断（如邮件列表/背包），这里放宽到 20 万字符 */
    private static final int MAX_LOG_LEN = 200000;

    /** 已 hook 过的类名（跨 loadClass 多次回调去重） */
    private static final Set<String> deferredHookedClasses =
            java.util.Collections.synchronizedSet(new java.util.HashSet<String>());

    /** 已暂存未配对请求：精确 URL -> 请求队列（同一 URL 并发/连续请求按先后配对，不互相覆盖） */
    private static final java.util.Map<String, java.util.Deque<String[]>> pendingMiniRequests =
            new java.util.concurrent.ConcurrentHashMap<>();

    /** 单个 URL 最多暂存的请求数，防止长连接/轮询导致队列无限增长 */
    private static final int MAX_PENDING_PER_URL = 8;

    /** 小程序/小游戏抓包独立开关（v21174 P5-2）：所有进程统一直读 settings.json，与抓包日志互不牵连 */
    private boolean miniDebugEnabled() {
        return io.github.stone.sesame.util.CaptureSwitch.isMiniProgramEnabled();
    }

    /** P20（D57）：类加载监听的卸载句柄（抓包关闭时必须卸载，否则宿主每次类加载都要过一遍回调） */
    private static final List<XC_MethodHook.Unhook> deferredLoadClassUnhooks =
            java.util.Collections.synchronizedList(new java.util.ArrayList<XC_MethodHook.Unhook>());

    private void installDeferredNetworkHook() {
        synchronized (deferredLoadClassUnhooks) {
            if (!deferredLoadClassUnhooks.isEmpty()) {
                return;
            }
            XC_MethodHook loadClassHook = new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam p) {
                    try {
                        Object result = p.getResult();
                        if (result instanceof Class) {
                            Class<?> loaded = (Class<?>) result;
                            hookMiniNetworkClass(loaded);
                            MiniProgramCaptureHook.onClassLoaded(loaded);
                        }
                    } catch (Throwable ignored) {
                    }
                }
            };
            try {
                deferredLoadClassUnhooks.addAll(XposedBridge.hookAllMethods(ClassLoader.class, "loadClass", loadClassHook));
            } catch (Throwable ignored) {
            }
            try {
                Class<?> baseDexClassLoader = XposedHelpers.findClass("dalvik.system.BaseDexClassLoader", null);
                deferredLoadClassUnhooks.addAll(XposedBridge.hookAllMethods(baseDexClassLoader, "loadClass", loadClassHook));
            } catch (Throwable ignored) {
            }
        }
    }

    /** P20（D57）：卸载全进程类加载监听（未安装时是空操作） */
    private static void uninstallDeferredNetworkHook() {
        synchronized (deferredLoadClassUnhooks) {
            for (XC_MethodHook.Unhook u : deferredLoadClassUnhooks) {
                try {
                    u.unhook();
                } catch (Throwable ignored) {
                }
            }
            deferredLoadClassUnhooks.clear();
        }
    }

    /** 对小程序网络请求/响应类安装定点 hook（只记录，不修改参数和返回值） */
    private void hookMiniNetworkClass(Class<?> clazz) {
        String name = clazz.getName();
        if (!MINI_RESP_CLASS.equals(name) && !ASYNC_REQUEST_HANDLER_CLASS.equals(name)) {
            return;
        }
        if (!deferredHookedClasses.add(name)) {
            return;
        }
        try {
            if (MINI_RESP_CLASS.equals(name)) {
                int hooked = hookMethodInHierarchy(clazz, "onHandleResponse", new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam p) {
                        try {
                            logMiniResponse(p.args, p.thisObject);
                        } catch (Throwable ignored) {
                        }
                    }
                });
                if (miniDebugEnabled()) {
                    Log.debug("小程序抓包hook已安装: " + name + " onHandleResponse方法=" + hooked + " 进程=" + processName);
                }
            } else {
                installAsyncRequestHookOnClass(clazz);
            }
        } catch (Throwable t) {
            if (miniDebugEnabled()) {
                Log.mini("小程序抓包hook安装失败: " + name + " " + t.getMessage());
            }
        }
    }

    /**
     * 沿继承链逐层 hook 同名方法并返回 hook 到的方法总数。
     * XposedBridge.hookAllMethods 只覆盖目标类自身声明的方法，
     * onHandleResponse 可能定义在父类上，必须向上追溯。
     */
    private int hookMethodInHierarchy(Class<?> clazz, String methodName, XC_MethodHook callback) {
        int count = 0;
        Class<?> current = clazz;
        while (current != null && current != Object.class) {
            try {
                count += XposedBridge.hookAllMethods(current, methodName, callback).size();
            } catch (Throwable ignored) {
            }
            current = current.getSuperclass();
        }
        return count;
    }
}
