package io.github.stone.sesame.dingtalk;

import android.app.AlarmManager;
import android.app.AndroidAppHelper;
import android.app.Application;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageInfo;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import org.json.JSONObject;

import java.util.Calendar;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;
import io.github.stone.sesame.util.Log;

/**
 * 钉钉进程入口: 版本识别、配置加载、广播指令与定时调度。
 */
public class DdHostEntry {

    public static final String PACKAGE_NAME = "com.alibaba.android.rimet";

    public static final String ACTION_RELOAD = PACKAGE_NAME + ".sesame.dd.reload";

    public static final String ACTION_RUN = PACKAGE_NAME + ".sesame.dd.run";

    /** 设置页请求只执行浇水（可指定单个 cid；不重置下一轮自动执行时间） */
    public static final String ACTION_RUN_WATER = PACKAGE_NAME + ".sesame.dd.run.water";

    public static final String ACTION_ALARM = PACKAGE_NAME + ".sesame.dd.alarm";

    /** 设置页请求刷新群列表 */
    public static final String ACTION_QUERY_GROUPS = PACKAGE_NAME + ".sesame.dd.query.groups";

    public static final String ACTION_GROUPS_UPDATED = PACKAGE_NAME + ".sesame.dd.groups.updated";

    /** 设置页请求刷新群成员 */
    public static final String ACTION_QUERY_MEMBERS = PACKAGE_NAME + ".sesame.dd.query.members";

    /** 群成员缓存已写入, 通知设置页立即刷新(不再依赖固定延时) */
    public static final String ACTION_MEMBERS_UPDATED = PACKAGE_NAME + ".sesame.dd.members.updated";

    /** 设置页请求查询某群当日浇水榜 */
    public static final String ACTION_QUERY_WATER_RANK = PACKAGE_NAME + ".sesame.dd.query.water.rank";

    public static final String ACTION_WATER_RANK_UPDATED = PACKAGE_NAME + ".sesame.dd.water.rank.updated";

    /** 设置页请求同步钉钉切号账号列表 */
    public static final String ACTION_QUERY_SWITCH_ACCOUNTS = PACKAGE_NAME + ".sesame.dd.query.switch.accounts";

    /** 钉钉切号账号列表已更新 */
    public static final String ACTION_SWITCH_ACCOUNTS_UPDATED = PACKAGE_NAME + ".sesame.dd.switch.accounts.updated";

    /** 设置页请求对指定群立即发送一次应贴提醒 */
    public static final String ACTION_BE_REMIND_NOW = PACKAGE_NAME + ".sesame.dd.be.remind.now";

    /** 设置页请求批量退群 */
    public static final String ACTION_QUIT_GROUPS = PACKAGE_NAME + ".sesame.dd.quit.groups";

    /** 设置页请求仅对指定群手动设置消息免打扰（不随浇水自动执行） */
    public static final String ACTION_MUTE_GROUPS = PACKAGE_NAME + ".sesame.dd.mute.groups";

    /** 设置页请求失效群检测：逐个校验当前登录账号的群，已退出/被踢的交给钉钉从本地移除 */
    public static final String ACTION_CLEAN_STALE_GROUPS = PACKAGE_NAME + ".sesame.dd.clean.stale.groups";

    /** 批量退群结束, 通知设置页刷新 */
    public static final String ACTION_QUIT_GROUPS_DONE = PACKAGE_NAME + ".sesame.dd.quit.groups.done";

    /** 失效群检测结束, 通知设置页（带检测/移除/跳过/失败计数） */
    public static final String ACTION_CLEAN_STALE_GROUPS_DONE =
            PACKAGE_NAME + ".sesame.dd.clean.stale.groups.done";

    /** v21116 诊断: 只读探测(不删任何群), 结果写 runtime 日志(标签 失效群诊断) */
    public static final String ACTION_PROBE_STALE_GROUPS = PACKAGE_NAME + ".sesame.dd.probe.stale.groups";

    /** 诊断结束, 通知设置页 */
    public static final String ACTION_PROBE_STALE_GROUPS_DONE =
            PACKAGE_NAME + ".sesame.dd.probe.stale.groups.done";

    /** v21119 手动直切: ST 账号列表点切号(仅当前登录账号生效) */
    public static final String ACTION_MANUAL_SWITCH = PACKAGE_NAME + ".sesame.dd.manual.switch";

    /** v21119 手动直切结果, 广播回模块 App */
    public static final String ACTION_MANUAL_SWITCH_RESULT =
            "io.github.stone.sesame.action.MANUAL_SWITCH_RESULT";

    public static final String EXTRA_MANUAL_UID = "manual_uid";
    public static final String EXTRA_MANUAL_REQ_ID = "manual_req_id";
    public static final String EXTRA_MANUAL_RESULT_STATUS = "manual_status";
    public static final String EXTRA_MANUAL_RESULT_MESSAGE = "manual_message";

    private static final String MODULE_PACKAGE = io.github.stone.sesame.BuildConfig.APPLICATION_ID;

    public static final String EXTRA_CID = "cid";

    /** 待退群的会话 ID 列表 */
    public static final String EXTRA_CIDS = "cids";

    /** 批量退群结果: 成功数 / 跳过数 */
    public static final String EXTRA_QUIT_OK = "quit_ok";

    public static final String EXTRA_QUIT_FAIL = "quit_fail";

    /** 失效群检测结果: 检测总数 / 已移除 / 跳过(含正常) / 失败 */
    public static final String EXTRA_CLEAN_TOTAL = "clean_total";

    public static final String EXTRA_CLEAN_REMOVED = "clean_removed";

    public static final String EXTRA_CLEAN_SKIPPED = "clean_skipped";

    public static final String EXTRA_CLEAN_FAILED = "clean_failed";

    /** 排行查询类型: true=累计总榜, false=日榜 */
    public static final String EXTRA_RANK_TOTAL = "rank_total";

    private static boolean installed;

    private static Context appContext;

    private static ClassLoader hostClassLoader;

    private static DdVersionProfile profile;

    private static DdHostAdapter adapter;

    private static DdLwpClient lwpClient;

    private static DdTaskRunner runner;

    /** 失效群检测是否在跑(防重复点击并发跑两轮) */
    private static volatile boolean cleaningStaleGroups;

    /** 失效群只读诊断是否在跑 */
    private static volatile boolean probingStaleGroups;

    /** v21119 手动直切去重(界面每秒重发同一 reqId, 同一请求只切一次) */
    private static final Object MANUAL_SWITCH_LOCK = new Object();
    private static String manualSwitchActiveReq = "";
    private static String manualSwitchLastReq = "";
    private static String manualSwitchLastStatus = "";
    private static String manualSwitchLastMessage = "";

    private static BroadcastReceiver receiver;

    private static PendingIntent alarmIntent;

    /** 上一轮执行开始时间; 0 表示本次进程还没执行过, 以当前时间为基准排定 */
    private static long lastRunAt;

    /**
     * 宿主 ClassLoader, 供运行时反射访问钉钉类(授权续绑等)。
     */
    static ClassLoader hostClassLoader() {
        return hostClassLoader;
    }

    /**
     * 在钉钉进程弹一个短提示, 用于长时间批量贴贴时保持前台活跃。
     */
    static void showToast(String text) {
        try {
            Context context = AndroidAppHelper.currentApplication();
            if (context == null) {
                context = appContext;
            }
            if (context == null) {
                return;
            }
            final Context toastContext = context;
            new Handler(Looper.getMainLooper()).post(() -> {
                try {
                    Toast.makeText(toastContext, text, Toast.LENGTH_SHORT).show();
                } catch (Throwable ignored) {
                }
            });
        } catch (Throwable ignored) {
        }
    }

    public static void install(XC_LoadPackage.LoadPackageParam lpparam) {
        if (installed) {
            return;
        }
        installed = true;
        hostClassLoader = lpparam.classLoader;
        try {
            XposedHelpers.findAndHookMethod(Application.class, "attach", Context.class, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    try {
                        init((Context) param.args[0]);
                    } catch (Throwable t) {
                        Log.printStackTrace(t);
                        DdRuntime.logThrowable("启动", t);
                    }
                }
            });
            DdRuntime.log("启动", "已 hook Application.attach, 等待钉钉初始化");
        } catch (Throwable t) {
            Log.printStackTrace(t);
            DdRuntime.logThrowable("启动", t);
        }
    }

    /** 保活 Alipay（com.eg.android.AlipayGphone）：按 config_common.json 的开关与间隔定时唤醒。 */
    private static void startKeepAlive() {
        try {
            java.io.File ownHeartbeat =
                    new java.io.File(DdConfig.getBaseDirectory(), "keepalive_heartbeat");
            java.io.File otherHeartbeat =
                    io.github.stone.sesame.util.KeepAliveHelper.getAlipayHeartbeatFile();
            // 支付宝主进程里稳定存在的导出接收器（10.6.20 / 10.8.66 / 12.12.50 均核对过）
            java.util.List<io.github.stone.sesame.util.KeepAliveHelper.WakeTarget> targets =
                    new java.util.ArrayList<>();
            targets.add(new io.github.stone.sesame.util.KeepAliveHelper.WakeTarget(
                    "com.eg.android.AlipayGphone",
                    "com.alipay.mobile.security.widget.receiver.WidgetJSAddReceiver",
                    "com.alipay.widget.js.add"));
            targets.add(new io.github.stone.sesame.util.KeepAliveHelper.WakeTarget(
                    "com.eg.android.AlipayGphone",
                    "com.alipay.android.msp.core.component.CertPayReceiver",
                    "com.alipay.android.app.pay.certpay"));
            io.github.stone.sesame.util.KeepAliveHelper.start(
                    appContext, "com.eg.android.AlipayGphone",
                    ownHeartbeat, otherHeartbeat, targets,
                    new io.github.stone.sesame.util.KeepAliveHelper.Source() {
                        @Override
                        public boolean enabled() {
                            return DdAccountSwitchConfig.isKeepAliveAlipayEnabled();
                        }

                        @Override
                        public int intervalMinutes() {
                            return DdAccountSwitchConfig.getKeepAliveIntervalMinutes();
                        }
                    },
                    message -> DdRecord.record("KeepAlive Alipay", message));
        } catch (Throwable t) {
            DdRecord.record("KeepAlive Alipay", "启动失败: " + t);
        }
    }

    private static synchronized void init(Context context) {
        if (appContext != null || context == null) {
            return;
        }
        // Application.attach 回调时 LoadedApk.mApplication 还未赋值, getApplicationContext()
        // 会返回 null, 必须回退到传入的 Application 本身, 否则版本号/广播/闹钟全部失效。
        Context application = context.getApplicationContext();
        appContext = application != null ? application : context;
        String versionName = "";
        int versionCode = 0;
        try {
            PackageInfo info = appContext.getPackageManager().getPackageInfo(PACKAGE_NAME, 0);
            versionName = info.versionName == null ? "" : info.versionName;
            versionCode = info.versionCode;
        } catch (Throwable t) {
            DdRuntime.log("启动", "读取钉钉版本失败: " + t);
        }
        profile = DdVersionProfile.of(versionName);
        // 先做一次轻量探测, 已知候选命中时后续 hook 就直接用真实发送类
        profile.resolveSender(hostClassLoader);
        adapter = new DdHostAdapter(hostClassLoader, profile);
        lwpClient = new DdLwpClient(hostClassLoader);
        // 任一 LWP 响应提示支付宝授权过期/未绑定时, 先校验「基础」关联配置再自动续绑
        lwpClient.setAuthExpiredListener((path, body, response) -> {
            try {
                DdConfigV2 config = loadConfigForCurrentAccount();
                return DdAlipayAuth.renew(lwpClient, config.toRuntimeConfig(),
                        "LWP 响应提示授权失效: " + path);
            } catch (Throwable t) {
                DdRuntime.logThrowable("授权续绑", t);
                return false;
            }
        });
        runner = new DdTaskRunner(adapter, lwpClient);
        DdCapture.install(hostClassLoader);
        if (profile.emotionSupported) {
            DdCapture.hookSender(profile.senderClass);
        }
        DdEmotionObserver.install(hostClassLoader, adapter, appContext);
        if (profile.emotionSupported) {
            DdEmotionTiers.install(hostClassLoader, profile.senderClass);
        }
        DdAvatarCache.init(hostClassLoader);
        DdAccountLimitHook.install(hostClassLoader);
        // 保活第三道防线: 宿主内伪装前台状态, 类不存在的版本只跳过对应项
        DdKeepAliveHook.install(hostClassLoader);
        DdAccountSwitchBridge.install(hostClassLoader, appContext, adapter);
        DdAccountSwitchController.configure(new DdAccountSwitchController.Host() {
            @Override
            public String currentUid() {
                return DdAccountSwitchBridge.currentUid();
            }

            @Override
            public boolean isTaskRunning() {
                return runner != null && runner.isRunning();
            }

            @Override
            public void triggerRun() {
                runQueryAsync(() -> {
                    refreshAccount();
                    runWithAccountCheck();
                });
            }
        });
        registerReceiver();
        startKeepAlive();
        // 版本适配自检: 一条记录汇总贴贴/发消息/LWP/保活的命中情况, 换版本时先看这条
        DdSelfCheck.report(hostClassLoader, profile, lwpClient, versionName, versionCode);
        if (!profile.supported) {
            DdRuntime.log("启动", "钉钉版本=" + versionName + "(" + versionCode
                    + ") 低于支持下限 7.6.20, 已停用");
            return;
        }
        refreshAccount();
        DdAccountSwitchBridge.syncKnownAccountsSilently();
        // 模块启动时只做后台无界面同步, 不拉起切换账号页(单账号时会弹出无意义的切号界面)
        runQueryAsync(() -> DdAccountSwitchBridge.requestHeadlessSync());
        refreshLogSwitches();
        scheduleAlarm();
        runQueryAsync(() -> {
            // v21139: 进程刚起来时钉钉会话库可能还没同步完，延后 8 秒再查；
            // 查询结果异常骤降时判为不完整，不覆盖旧快照、不触发清理
            java.util.Map<String, String> groups = queryGroupsGuarded("启动", 8000L);
            if (groups != null) {
                DdGroupCache.saveGroups(groups);
                DdGroupConfigPruner.pruneCurrent(groups.keySet());
            } else if (!adapter.wasLastQueryGroupsComplete()) {
                DdRuntime.log("群列表", "启动查询不完整, 保留旧缓存");
            }
        });
        // 进程刚启动时企业会话可能尚未恢复, 延迟取昵称并像支付宝侧一样启动一轮任务
        runQueryAsync(() -> {
            try {
                Thread.sleep(10000L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
            refreshAccount();
            DdRuntime.log("启动", "钉钉进程已就绪, 启动一轮贴贴浇水任务");
            lastRunAt = System.currentTimeMillis();
            scheduleAlarm();
            runWithAccountCheck();
        });
        DdRuntime.log("启动", "钉钉版本=" + versionName + "(" + versionCode + ") 发送类="
                + profile.senderClass + " LWP=" + lwpClient.isHooked());
    }

    /**
     * 把钉钉当前登录账号写入共享目录, 模块主界面据此显示钉钉昵称/uid。
     */
    private static void refreshAccount() {
        try {
            long uid = adapter.getSelfUid();
            String nick = adapter.getSelfNick(appContext);
            String userId = adapter.getSessionUserId(appContext);
            String corpId = adapter.getCorpId(appContext);
            if (nick.isEmpty()) {
                nick = adapter.getNickByUid(uid);
            }
            if (nick.isEmpty()) {
                nick = adapter.getCurrentProfileNick();
            }
            if (uid > 0L || !nick.isEmpty()) {
                JSONObject old = DdAccount.load();
                long oldUid = old.optLong("uid", 0L);
                String oldUserId = old.optString("userId", "");
                if ((oldUid > 0L && uid > 0L && oldUid != uid)
                        || (!oldUserId.isEmpty() && !userId.isEmpty() && !oldUserId.equals(userId))) {
                    DdRuntime.log("账号", "检测到钉钉已切换账号: " + oldUid + "/" + oldUserId
                            + " -> " + uid + "/" + userId);
                }
                // 同一账号下本次没取到的字段沿用旧值, 避免会话未就绪时把已有昵称覆盖成空
                boolean sameAccount = oldUid == 0L || uid == 0L || oldUid == uid;
                if (sameAccount) {
                    if (nick.isEmpty()) {
                        nick = old.optString("nick", "");
                    }
                    if (userId.isEmpty()) {
                        userId = old.optString("userId", "");
                    }
                    if (corpId.isEmpty()) {
                        corpId = old.optString("corpId", "");
                    }
                }
                DdAccount.save(uid, nick, userId, corpId);
                DdRecord.bindAccount(uid, userId);
                DdRuntime.log("账号", "钉钉=" + nick + "(" + uid + ")"
                        + " userId=" + userId + " corpId=" + corpId);
                boolean first = oldUid <= 0L && oldUserId.isEmpty();
                // 只有首次获取或账号信息变化时才写 record, 避免每次刷新都输出一行
                boolean changed = first || oldUid != uid
                        || !nick.equals(old.optString("nick", ""))
                        || !userId.equals(oldUserId)
                        || !corpId.equals(old.optString("corpId", ""));
                if (changed) {
                    DdRecord.record("账号信息",
                            "账号[" + nick + "]" + (first ? "，首次获取并初始化" : ""),
                            "当前钉钉账号=" + nick + "(" + uid + ")"
                                    + " userId=" + userId + " corpId=" + corpId
                                    + (first ? " (首次获取并初始化)" : ""));
                }
            }
        } catch (Throwable t) {
            Log.printStackTrace(t);
            DdRuntime.logThrowable("账号", t);
        }
    }

    private static void registerReceiver() {
        if (receiver != null) {
            return;
        }
        receiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                String action = intent == null ? null : intent.getAction();
                if (action == null) {
                    return;
                }
                switch (action) {
                    case ACTION_RELOAD:
                        DdRuntime.log("配置", "收到重新加载指令, 重新排定定时");
                        refreshLogSwitches();
                        scheduleAlarm();
                        break;
                    case ACTION_RUN:
                        if (!profile.supported) {
                            DdRuntime.log("跳过", "钉钉版本低于支持下限 7.6.20");
                            break;
                        }
                        DdRuntime.log("指令", "收到立即执行指令");
                        lastRunAt = System.currentTimeMillis();
                        scheduleAlarm();
                        // 账号校验与群列表刷新可能阻塞数秒, 必须放后台, 否则会卡住广播主线程
                        runQueryAsync(() -> {
                            refreshAccount();
                            runWithAccountCheck();
                        });
                        break;
                    case ACTION_RUN_WATER:
                        if (!profile.supported) {
                            DdRuntime.log("跳过", "钉钉版本低于支持下限 7.6.20");
                            break;
                        }
                        String waterCid = intent.getStringExtra(EXTRA_CID);
                        DdRuntime.log("指令", "收到只执行浇水指令"
                                + (waterCid == null || waterCid.trim().isEmpty()
                                ? "（全部浇水目标群）" : " 单群 cid=" + waterCid.trim()));
                        runQueryAsync(() -> {
                            refreshAccount();
                            runWithAccountCheck(DdTaskRunner.SCOPE_WATER, waterCid);
                        });
                        break;
                    case ACTION_ALARM:
                        if (!profile.supported) {
                            DdRuntime.log("跳过", "钉钉版本低于支持下限 7.6.20");
                            break;
                        }
                        DdRuntime.log("定时", "闹钟触发");
                        lastRunAt = System.currentTimeMillis();
                        scheduleAlarm();
                        runQueryAsync(() -> {
                            refreshAccount();
                            runWithAccountCheck();
                        });
                        break;
                    case ACTION_QUERY_GROUPS:
                        if (!profile.supported) {
                            break;
                        }
                        runQueryAsync(() -> {
                            DdRuntime.log("群列表", "收到主动查询指令");
                            java.util.Map<String, String> groups = queryGroupsGuarded("手动刷新", 0L);
                            if (groups != null) {
                                DdGroupCache.saveGroups(groups);
                                DdGroupConfigPruner.pruneCurrent(groups.keySet());
                                sendGroupsUpdated();
                            }
                        });
                        break;
                    case ACTION_QUERY_MEMBERS:
                        if (!profile.supported) {
                            break;
                        }
                        String cid = intent.getStringExtra(EXTRA_CID);
                        if (cid != null && !cid.isEmpty()) {
                            runQueryAsync(() -> {
                                DdRuntime.log("群成员", "收到查询指令 cid=" + cid);
                                DdGroupCache.mergeMembers(cid, adapter.queryMembers(cid));
                                // 昵称 RPC 可能耗时数秒, 写缓存后主动通知设置页刷新
                                Intent updated = new Intent(ACTION_MEMBERS_UPDATED);
                                updated.setPackage(MODULE_PACKAGE);
                                updated.putExtra(EXTRA_CID, cid);
                                appContext.sendBroadcast(updated);
                            });
                        }
                        break;
                    case ACTION_QUIT_GROUPS:
                        if (!profile.supported) {
                            break;
                        }
                        java.util.ArrayList<String> quitCids =
                                intent.getStringArrayListExtra(EXTRA_CIDS);
                        if (quitCids != null && !quitCids.isEmpty()) {
                            runQueryAsync(() -> quitGroups(quitCids));
                        }
                        break;
                    case ACTION_MUTE_GROUPS:
                        if (!profile.supported) {
                            break;
                        }
                        java.util.ArrayList<String> muteCids =
                                intent.getStringArrayListExtra(EXTRA_CIDS);
                        if (muteCids != null && !muteCids.isEmpty()) {
                            DdRuntime.log("群免打扰", "收到手动设置免打扰请求 群=" + muteCids.size());
                            runQueryAsync(() -> muteGroups(muteCids));
                        }
                        break;
                    case ACTION_CLEAN_STALE_GROUPS:
                        if (!profile.supported) {
                            break;
                        }
                        DdRuntime.log("指令", "收到失效群检测指令(仅当前登录账号)");
                        runQueryAsync(() -> cleanStaleGroups());
                        break;
                    case ACTION_PROBE_STALE_GROUPS:
                        if (!profile.supported) {
                            break;
                        }
                        DdRuntime.log("指令", "收到失效群诊断指令(只读, 不删除群)");
                        runQueryAsync(() -> probeStaleGroups());
                        break;
                    case ACTION_MANUAL_SWITCH: {
                        final String manualUid = intent.getStringExtra(EXTRA_MANUAL_UID);
                        final String manualReqId = intent.getStringExtra(EXTRA_MANUAL_REQ_ID);
                        runQueryAsync(() -> handleManualSwitchRequest(manualUid, manualReqId));
                        break;
                    }
                    case ACTION_QUERY_WATER_RANK:
                        if (!profile.supported) {
                            break;
                        }
                        String rankCid = intent.getStringExtra(EXTRA_CID);
                        boolean totalRank = intent.getBooleanExtra(EXTRA_RANK_TOTAL, false);
                        if (rankCid != null && !rankCid.isEmpty()) {
                            runQueryAsync(() -> {
                                DdRuntime.log("浇水榜", "收到查询指令 cid=" + rankCid
                                        + " 类型=" + (totalRank ? "总榜" : "日榜"));
                                org.json.JSONObject detail = lwpClient.getCooperateDetail(rankCid);
                                long cooperateId = lwpClient.getCooperateId(detail);
                                String bizType = lwpClient.getCooperateBizType(detail);
                                DdRuntime.log("浇水榜", rankCid + " 详情="
                                        + (detail == null ? "null" : shorten(detail.toString()))
                                        + " cooperateId=" + cooperateId + " bizType=" + bizType);
                                org.json.JSONArray rank = new org.json.JSONArray();
                                if (cooperateId > 0L) {
                                    java.util.Set<Long> seen = new java.util.HashSet<>();
                                    for (int page = 1; page <= 50; page++) {
                                        org.json.JSONObject pageResult = totalRank
                                                ? lwpClient.queryTotalRankPage(rankCid, cooperateId, page, bizType)
                                                : lwpClient.queryDailyRankPage(rankCid, cooperateId, page, bizType);
                                        org.json.JSONArray list = pageResult.optJSONArray("list");
                                        int added = 0;
                                        if (list != null) {
                                            for (int i = 0; i < list.length(); i++) {
                                                org.json.JSONObject item = list.optJSONObject(i);
                                                if (item == null) {
                                                    continue;
                                                }
                                                long uid = item.optLong("userId",
                                                        item.optLong("uid", 0L));
                                                if (uid > 0L && !seen.add(uid)) {
                                                    continue;
                                                }
                                                rank.put(item);
                                                added++;
                                            }
                                        }
                                        if (!pageResult.optBoolean("hasMore", false)
                                                || list == null || list.length() == 0) {
                                            break;
                                        }
                                    }
                                }
                                long remainEnergy = lwpClient.getRemainEnergy(detail);
                                if (totalRank) {
                                    DdGroupCache.saveWaterTotalRank(rankCid, System.currentTimeMillis(), rank, remainEnergy);
                                } else {
                                    DdGroupCache.saveWaterRank(rankCid, System.currentTimeMillis(), rank, remainEnergy);
                                }
                                DdEmotionJournal.archiveWaterRank(rankCid, totalRank, rank);
                                // 榜单里的 headerPicUrl 就是成员头像直链, 顺手补进成员头像缓存
                                Map<Long, String> rankAvatars = new LinkedHashMap<>();
                                for (int i = 0; i < rank.length(); i++) {
                                    org.json.JSONObject item = rank.optJSONObject(i);
                                    if (item == null) {
                                        continue;
                                    }
                                    long uid = item.optLong("userId", item.optLong("uid", 0L));
                                    String avatar = item.optString("headerPicUrl", "");
                                    if (uid > 0L && avatar.startsWith("http")) {
                                        rankAvatars.put(uid, avatar);
                                    }
                                }
                                if (!rankAvatars.isEmpty()) {
                                    DdGroupCache.mergeAvatars(rankCid, rankAvatars);
                                    DdAvatarCache.archive(rankAvatars.values());
                                }
                                DdRuntime.log("浇水榜", rankCid + " cooperateId=" + cooperateId
                                        + " 类型=" + (totalRank ? "总榜" : "日榜")
                                        + " 人数=" + rank.length()
                                        + " 头像=" + rankAvatars.size());
                                Intent updated = new Intent(ACTION_WATER_RANK_UPDATED);
                                updated.setPackage(MODULE_PACKAGE);
                                updated.putExtra(EXTRA_CID, rankCid);
                                updated.putExtra(EXTRA_RANK_TOTAL, totalRank);
                                appContext.sendBroadcast(updated);
                            });
                        }
                        break;
                    case ACTION_QUERY_SWITCH_ACCOUNTS:
                        if (!profile.supported) {
                            break;
                        }
                        runQueryAsync(() -> {
                            DdRuntime.log("自动切号", "收到同步钉钉账号列表指令");
                            DdAccountSwitchBridge.syncKnownAccountsSilently();
                            DdAccountSwitchBridge.requestSyncFromSwitchPage();
                        });
                        break;
                    case ACTION_BE_REMIND_NOW:
                        if (!profile.supported) {
                            break;
                        }
                        String remindCid = intent.getStringExtra(EXTRA_CID);
                        if (remindCid != null && !remindCid.isEmpty()) {
                            runQueryAsync(() -> {
                                DdRuntime.log("应贴提醒", "收到立即提醒指令 cid=" + remindCid);
                                refreshAccount();
                                DdConfigV2 remindConfig = loadConfigForCurrentAccount();
                                if (!matchesCurrentAccount(remindConfig)) {
                                    DdRuntime.log("应贴提醒", "当前钉钉账号与配置不匹配, 跳过立即提醒");
                                    return;
                                }
                                runner.runBeRemindNowAsync(remindConfig.toRuntimeConfig(), remindCid);
                            });
                        }
                        break;
                    default:
                        break;
                }
            }
        };
        try {
            IntentFilter filter = new IntentFilter();
            filter.addAction(ACTION_RELOAD);
            filter.addAction(ACTION_RUN);
            filter.addAction(ACTION_RUN_WATER);
            filter.addAction(ACTION_ALARM);
            filter.addAction(ACTION_QUERY_GROUPS);
            filter.addAction(ACTION_QUERY_MEMBERS);
            filter.addAction(ACTION_QUERY_WATER_RANK);
            filter.addAction(ACTION_QUERY_SWITCH_ACCOUNTS);
            filter.addAction(ACTION_BE_REMIND_NOW);
            filter.addAction(ACTION_QUIT_GROUPS);
            filter.addAction(ACTION_MUTE_GROUPS);
            filter.addAction(ACTION_CLEAN_STALE_GROUPS);
            filter.addAction(ACTION_PROBE_STALE_GROUPS);
            filter.addAction(ACTION_MANUAL_SWITCH);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                appContext.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED);
            } else {
                appContext.registerReceiver(receiver, filter);
            }
            DdRuntime.log("启动", "广播已注册");
        } catch (Throwable t) {
            Log.printStackTrace(t);
            DdRuntime.log("启动", "广播注册失败: " + t);
        }
    }

    private static String shorten(String text) {
        if (text == null) {
            return "null";
        }
        return text.length() > 600 ? text.substring(0, 600) + "..." : text;
    }

    /**
     * 群/成员查询可能阻塞, 放到后台线程, 避免阻塞广播主线程。
     */
    private static void runQueryAsync(Runnable task) {
        new Thread(() -> {
            try {
                task.run();
            } catch (Throwable t) {
                Log.printStackTrace(t);
                DdRuntime.log("查询异常", String.valueOf(t.getMessage()));
            }
        }, "dd-query").start();
    }

    private static void sendGroupsUpdated() {
        try {
            Intent updated = new Intent(ACTION_GROUPS_UPDATED);
            updated.setPackage(MODULE_PACKAGE);
            appContext.sendBroadcast(updated);
        } catch (Throwable ignored) {
        }
    }

    /**
     * 批量退群: 串行执行, 每群间隔 0.5 秒; 群主或已不在群里的会被拒绝, 记录后跳过。
     */
    private static void quitGroups(java.util.ArrayList<String> cids) {
        refreshAccount();
        DdConfigV2 toolConfig = loadConfigForCurrentAccount();
        if (!isToolEnabled(toolConfig, DdConfigV2.F_QUIT_TOOL_ENABLED)) {
            DdRuntime.log("退群", "后台校验: 批量退群开关未启用, 拒绝执行");
            return;
        }
        java.util.Set<String> selected = selectedGroups(toolConfig, DdConfigV2.F_QUIT_GROUPS);
        java.util.ArrayList<String> allowed = new java.util.ArrayList<>();
        for (String cid : cids) {
            if (cid != null && !cid.isEmpty() && selected.contains(cid)) {
                allowed.add(cid);
            }
        }
        if (allowed.isEmpty()) {
            DdRuntime.log("退群", "后台校验: 请求群不在已选退群列表, 拒绝执行");
            return;
        }
        cids = allowed;
        Map<String, String> groups = DdGroupCache.loadGroups();
        java.util.Set<String> removedCids = new java.util.LinkedHashSet<>();
        int successCount = 0;
        int skipCount = 0;
        for (String cid : cids) {
            if (cid == null || cid.isEmpty()) {
                continue;
            }
            String name = groups.get(cid);
            String label = name == null || name.isEmpty() ? cid : name;
            if (name == null) {
                skipCount++;
                DdWater.log("退群跳过", "群[" + label + "]：不在当前账号群列表", "退群失败 cid=" + cid);
                continue;
            }
            if (adapter.quitGroup(cid)) {
                successCount++;
                DdWater.log("退群", "已退出群[" + label + "]", "退群成功 cid=" + cid);
                groups.remove(cid);
                removedCids.add(cid);
                DdGroupCache.saveGroups(groups);
            } else {
                skipCount++;
                DdWater.log("退群跳过", "群[" + label + "]未能退出(群主或无权限), 已跳过",
                        "退群失败 cid=" + cid);
            }
            try {
                Thread.sleep(500L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        DdRuntime.log("退群", "批量退群结束 成功=" + successCount + " 跳过=" + skipCount);
        if (!removedCids.isEmpty()) {
            // 明确退出的群：先按 cid 清（含手工浇水列表里该群），再做一次普通对账
            DdGroupConfigPruner.pruneRemoved(removedCids);
            if (!groups.isEmpty()) {
                DdGroupConfigPruner.pruneCurrent(groups.keySet());
            }
        }
        Intent done = new Intent(ACTION_QUIT_GROUPS_DONE);
        done.setPackage(MODULE_PACKAGE);
        done.putExtra(EXTRA_QUIT_OK, successCount);
        done.putExtra(EXTRA_QUIT_FAIL, skipCount);
        appContext.sendBroadcast(done);
    }

    /** 仅由设置页按钮触发的手动免打扰；不接入浇水、轮次或任何自动流程。 */
    private static void muteGroups(java.util.ArrayList<String> cids) {
        refreshAccount();
        DdConfigV2 toolConfig = loadConfigForCurrentAccount();
        if (!isToolEnabled(toolConfig, DdConfigV2.F_MUTE_TOOL_ENABLED)) {
            DdRuntime.log("群免打扰", "后台校验: 群消息免打扰开关未启用, 拒绝执行");
            return;
        }
        java.util.Set<String> selected = selectedGroups(toolConfig, DdConfigV2.F_MUTE_GROUPS);
        java.util.ArrayList<String> allowed = new java.util.ArrayList<>();
        for (String cid : cids) {
            if (cid != null && !cid.isEmpty() && selected.contains(cid)) {
                allowed.add(cid);
            }
        }
        if (allowed.isEmpty()) {
            DdRuntime.log("群免打扰", "后台校验: 请求群不在已选免打扰列表, 拒绝执行");
            return;
        }
        cids = allowed;
        java.util.Map<String, String> groups = DdGroupCache.loadGroups();
        int successCount = 0;
        int skipCount = 0;
        for (String cid : cids) {
            if (cid == null || cid.isEmpty()) {
                continue;
            }
            String name = groups.get(cid);
            String label = name == null || name.isEmpty() ? cid : name;
            if (name == null) {
                skipCount++;
                DdWater.log("群免打扰", "跳过群[" + label + "]：不在当前账号群列表");
                continue;
            }
            boolean muted = adapter.setConversationNotificationOff(cid, true);
            if (muted) {
                successCount++;
                DdWater.log("群免打扰", "群[" + label + "]已设置消息免打扰");
            } else {
                skipCount++;
                DdWater.log("群免打扰", "群[" + label + "]设置消息免打扰失败");
            }
            try {
                Thread.sleep(200L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        DdRuntime.log("群免打扰", "手动批量设免打扰结束 成功=" + successCount + " 跳过=" + skipCount);
    }

    /**
     * 失效群检测(仅当前登录钉钉账号): 全部群会话逐个校验(不区分“我创建的/我加入的”)。
     *
     * <p>判定保守: MemberService.getCount&gt;0 为正常跳过; =0 时再查 query 确认成员列表为空,
     * 才调 conversation.a.remove(cid, true) 从钉钉本地移除该群会话; 查询超时/异常/成员非空
     * 一律跳过不删。与手动点开失效群后钉钉自己的清理一致, 不退群、不改群配置、不碰正常群。</p>
     */
    /** v21119 手动直切：先停当前任务，再按手动切号方式切到目标账号，并回执 ST */
    private static void handleManualSwitchRequest(String targetUid, String reqId) {
        String keyReq = reqId == null ? "" : reqId;
        if (targetUid == null || targetUid.trim().isEmpty()
                || !DdAccountSwitchConfig.isValidUid(targetUid.trim())) {
            sendManualSwitchResult(String.valueOf(targetUid), keyReq, "fail", "目标账号无效");
            return;
        }
        final String uid = targetUid.trim();
        String replayStatus = null;
        String replayMsg = null;
        synchronized (MANUAL_SWITCH_LOCK) {
            if (!keyReq.isEmpty() && keyReq.equals(manualSwitchActiveReq)) {
                return;
            }
            if (!keyReq.isEmpty() && keyReq.equals(manualSwitchLastReq)) {
                replayStatus = manualSwitchLastStatus;
                replayMsg = manualSwitchLastMessage;
            } else {
                manualSwitchActiveReq = keyReq;
            }
        }
        if (replayStatus != null) {
            sendManualSwitchResult(uid, keyReq, replayStatus, replayMsg);
            return;
        }
        sendManualSwitchResult(uid, keyReq, "accepted", "");
        String status = "fail";
        String message = "切换失败";
        try {
            String current = DdAccountSwitchBridge.currentUid();
            if (!current.isEmpty() && current.equals(uid)) {
                status = "already";
                message = "已是当前登录账号";
            } else {
                // 先直接结束当前账号正在运行的任务，避免串号
                try {
                    if (runner != null) {
                        runner.requestStop();
                    }
                } catch (Throwable ignored) {
                }
                long deadline = System.currentTimeMillis() + 3000L;
                while (runner != null && runner.isRunning()
                        && System.currentTimeMillis() < deadline) {
                    try {
                        Thread.sleep(100L);
                    } catch (InterruptedException e) {
                        break;
                    }
                }
                boolean invoked = DdAccountSwitchBridge.switchTo(uid, true);
                if (invoked) {
                    status = "ok";
                    message = "已提交切换，钉钉正在切换到目标账号";
                    DdRuntime.log("用户手动切换", "账号列表直切 -> uid=" + uid);
                } else {
                    status = "fail";
                    message = "钉钉未能发起切号";
                    DdRuntime.log("用户手动切换", "账号列表直切发起失败 uid=" + uid);
                }
            }
        } catch (Throwable t) {
            status = "fail";
            message = "切换异常: " + t.getClass().getSimpleName();
            DdRuntime.log("用户手动切换", "账号列表直切异常: " + t);
        } finally {
            synchronized (MANUAL_SWITCH_LOCK) {
                if (!keyReq.isEmpty()) {
                    manualSwitchLastReq = keyReq;
                    manualSwitchLastStatus = status;
                    manualSwitchLastMessage = message;
                }
                manualSwitchActiveReq = "";
            }
        }
        sendManualSwitchResult(uid, keyReq, status, message);
    }

    private static void sendManualSwitchResult(String uid, String reqId,
                                               String status, String message) {
        try {
            Intent reply = new Intent(ACTION_MANUAL_SWITCH_RESULT);
            reply.setPackage(MODULE_PACKAGE);
            reply.putExtra(EXTRA_MANUAL_UID, uid);
            reply.putExtra(EXTRA_MANUAL_REQ_ID, reqId);
            reply.putExtra(EXTRA_MANUAL_RESULT_STATUS, status);
            reply.putExtra(EXTRA_MANUAL_RESULT_MESSAGE, message);
            appContext.sendBroadcast(reply);
        } catch (Throwable ignored) {
        }
    }

    /** 失效群检测: 服务端 listMembers 串行请求间隔(毫秒) */
    private static final long STALE_GROUP_PROBE_INTERVAL_MS = 1200L;

    /** 失效群复核: 对 130003 候选隔时再测一次的间隔(毫秒) */
    private static final long STALE_GROUP_RECHECK_INTERVAL_MS = 1500L;

    /** 连续非 130003 失败达到该次数即熔断中止(防接口/网络异常空转) */
    private static final int STALE_GROUP_MAX_CONSECUTIVE_FAILURES = 5;

    /** 服务端 listMembers 返回 err:130003(The operator is not in this group chat) 视为已不在群 */
    private static boolean isNotInGroupResult(String r) {
        return r != null && r.startsWith("err") && r.contains("130003");
    }

    /**
     * v21118 失效群检测(只读校验 + 清理失效群本地会话):
     * 判据唯一来源 = 服务端 ConversationService.listMembers(cb, cid, 0, 1):
     *   ok:N      -> 仍在群, 正常跳过
     *   130003    -> 失效候选; 隔 1.5s 复核仍是 130003 才移除本地会话
     *   其他错误/超时/异常 -> 一律跳过不删
     */
    private static void cleanStaleGroups() {
        if (cleaningStaleGroups) {
            DdRuntime.log("失效群检测", "已有检测在运行, 忽略重复请求");
            return;
        }
        cleaningStaleGroups = true;
        int total = 0;
        int removed = 0;
        int skipped = 0;
        int failed = 0;
        Map<String, String> remaining = new LinkedHashMap<>();
        java.util.Set<String> removedCids = new java.util.LinkedHashSet<>();
        try {
            refreshAccount();
            Map<String, String> groups = DdGroupCache.loadGroups();
            total = groups.size();
            remaining.putAll(groups);
            DdRuntime.log("失效群检测", "开始检测 当前登录账号群数=" + total
                    + " (全部群, 不区分创建/加入; 判据=服务端 listMembers, 间隔"
                    + STALE_GROUP_PROBE_INTERVAL_MS + "ms)");
            DdRecord.record("失效群检测", "开始：当前账号群列表 " + total + " 个，逐个校验中…");

            // 阶段 1: 全群服务端校验, 收集 130003 失效候选
            java.util.List<String> candidates = new java.util.ArrayList<>();
            Map<String, String> names = new LinkedHashMap<>();
            int consecutiveBad = 0;
            boolean aborted = false;
            for (Map.Entry<String, String> entry : groups.entrySet()) {
                String cid = entry.getKey();
                if (cid == null || cid.isEmpty()) {
                    continue;
                }
                String name = entry.getValue() == null || entry.getValue().isEmpty()
                        ? cid : entry.getValue();
                names.put(cid, name);
                long start = System.currentTimeMillis();
                String r = adapter.probeListMembers(cid);
                long ms = System.currentTimeMillis() - start;
                if (r.startsWith("ok")) {
                    skipped++;
                    consecutiveBad = 0;
                    DdRuntime.log("失效群检测", "正常[" + name + "] cid=" + cid
                            + " D=" + r + "(" + ms + "ms)");
                } else if (isNotInGroupResult(r)) {
                    candidates.add(cid);
                    consecutiveBad = 0;
                    DdRuntime.log("失效群检测", "候选失效[" + name + "] cid=" + cid
                            + " D=" + r + "(" + ms + "ms), 待复核");
                } else {
                    skipped++;
                    consecutiveBad++;
                    DdRuntime.log("失效群检测", "跳过[" + name + "] 校验异常/超时 cid=" + cid
                            + " D=" + r + "(" + ms + "ms)");
                    if (consecutiveBad >= STALE_GROUP_MAX_CONSECUTIVE_FAILURES) {
                        aborted = true;
                        DdRuntime.log("失效群检测", "连续 " + consecutiveBad
                                + " 次校验异常, 熔断中止(已处理 " + (removed + skipped + failed)
                                + "/" + total + ")");
                        break;
                    }
                }
                if (!sleepQuietly(STALE_GROUP_PROBE_INTERVAL_MS)) {
                    aborted = true;
                    DdRuntime.log("失效群检测", "检测被中断, 已处理 " + (removed + skipped + failed)
                            + "/" + total);
                    break;
                }
            }

            // 阶段 2: 失效候选隔 1.5s 复核, 仍 130003 才移除本地会话
            if (!aborted) {
                for (String cid : candidates) {
                    if (!sleepQuietly(STALE_GROUP_RECHECK_INTERVAL_MS)) {
                        DdRuntime.log("失效群检测", "检测被中断, 已处理 " + (removed + skipped + failed)
                                + "/" + total);
                        break;
                    }
                    String name = names.get(cid);
                    if (name == null) {
                        name = cid;
                    }
                    long start = System.currentTimeMillis();
                    String r = adapter.probeListMembers(cid);
                    long ms = System.currentTimeMillis() - start;
                    if (isNotInGroupResult(r)) {
                        boolean ok = adapter.removeLocalConversation(cid);
                        if (ok) {
                            removed++;
                            removedCids.add(cid);
                            remaining.remove(cid);
                            DdRuntime.log("失效群检测", "已清理失效群[" + name + "] cid=" + cid
                                    + " 复核=" + r + "(" + ms + "ms)");
                        } else {
                            failed++;
                            DdRuntime.log("失效群检测", "失效群[" + name + "] 移除失败 cid=" + cid);
                        }
                    } else if (r.startsWith("ok")) {
                        skipped++;
                        DdRuntime.log("失效群检测", "复核转正常[" + name + "] cid=" + cid
                                + " D=" + r + "(" + ms + "ms), 不移除");
                    } else {
                        skipped++;
                        DdRuntime.log("失效群检测", "复核异常跳过[" + name + "] cid=" + cid
                                + " D=" + r + "(" + ms + "ms)");
                    }
                }
            }
        } catch (Throwable t) {
            Log.printStackTrace(t);
            DdRuntime.log("失效群检测", "检测异常: " + t);
        } finally {
            cleaningStaleGroups = false;
            if (removed > 0) {
                try {
                    DdGroupCache.saveGroups(remaining);
                    if (!removedCids.isEmpty()) {
                        DdGroupConfigPruner.pruneRemoved(removedCids);
                    }
                    sendGroupsUpdated();
                } catch (Throwable t) {
                    DdRuntime.log("失效群检测", "保存群缓存/通知界面失败: " + t);
                }
            }
            DdRuntime.log("失效群检测", "检测结束 总=" + total + " 已移除=" + removed
                    + " 正常/跳过=" + skipped + " 失败=" + failed);
            DdRecord.record("失效群检测", "完成：检测 " + total + " 群，失效并移除 " + removed
                    + "，正常/跳过 " + skipped + "，失败 " + failed);
            // 同时写一份到要情(执行结果)通道, 带 🧹 图标(经 DdRecord.actionIcon)
            DdWater.log("失效群检测", "完成：检测 " + total + " 群，清理 " + removed
                    + "，正常/跳过 " + skipped + "，失败 " + failed);
            try {
                Intent done = new Intent(ACTION_CLEAN_STALE_GROUPS_DONE);
                done.setPackage(MODULE_PACKAGE);
                done.putExtra(EXTRA_CLEAN_TOTAL, total);
                done.putExtra(EXTRA_CLEAN_REMOVED, removed);
                done.putExtra(EXTRA_CLEAN_SKIPPED, skipped);
                done.putExtra(EXTRA_CLEAN_FAILED, failed);
                appContext.sendBroadcast(done);
            } catch (Throwable ignored) {
            }
        }
    }

    /**
     * 通用只读诊断(不删任何群): 对当前登录账号全部群逐个调服务端 listMembers(0,1),
     * 间隔 1.5s, 仅写日志(标签 失效群诊断)。钉钉升级后可先用它确认判据是否仍可用。
     */
    private static void probeStaleGroups() {
        if (probingStaleGroups) {
            DdRuntime.log("失效群诊断", "已有诊断在运行, 忽略重复请求");
            return;
        }
        probingStaleGroups = true;
        int total = 0;
        try {
            refreshAccount();
            Map<String, String> groups = DdGroupCache.loadGroups();
            total = groups.size();
            DdRuntime.log("失效群诊断", "开始只读诊断 群数=" + total
                    + " 判据=服务端 listMembers(0,1) 间隔1.5s 不删除任何群");
            int okCount = 0;
            int errCount = 0;
            int otherCount = 0;
            StringBuilder errSummary = new StringBuilder();
            for (Map.Entry<String, String> entry : groups.entrySet()) {
                String cid = entry.getKey();
                if (cid == null || cid.isEmpty()) {
                    continue;
                }
                String name = entry.getValue() == null || entry.getValue().isEmpty()
                        ? cid : entry.getValue();
                long t0 = System.currentTimeMillis();
                String r = adapter.probeListMembers(cid);
                long ms = System.currentTimeMillis() - t0;
                if (r.startsWith("ok")) {
                    okCount++;
                } else if (isNotInGroupResult(r)) {
                    errCount++;
                    if (errSummary.length() < 4000) {
                        errSummary.append(errSummary.length() == 0 ? "" : "; ")
                                .append(name).append("(").append(cid).append(")");
                    }
                } else {
                    otherCount++;
                }
                DdRuntime.log("失效群诊断", "慢测 [" + name + "] cid=" + cid
                        + " D=" + r + "(" + ms + "ms)");
                if (!sleepQuietly(1500L)) {
                    DdRuntime.log("失效群诊断", "诊断被中断, 已测 " + (okCount + errCount + otherCount)
                            + "/" + total);
                    break;
                }
            }
            DdRuntime.log("失效群诊断", "诊断结束 群数=" + total + " ok=" + okCount
                    + " err130003=" + errCount + " 其他=" + otherCount + "（未删除任何群）"
                    + (errSummary.length() == 0 ? "" : " err群=" + errSummary));
        } catch (Throwable t) {
            Log.printStackTrace(t);
            DdRuntime.log("失效群诊断", "诊断异常: " + t);
        } finally {
            probingStaleGroups = false;
            try {
                Intent done = new Intent(ACTION_PROBE_STALE_GROUPS_DONE);
                done.setPackage(MODULE_PACKAGE);
                appContext.sendBroadcast(done);
            } catch (Throwable ignored) {
            }
        }
    }

    /** 可中断休眠; 被中断返回 false */
    private static boolean sleepQuietly(long ms) {
        try {
            Thread.sleep(ms);
            return true;
        } catch (InterruptedException e) {
            return false;
        }
    }

    /**
     * 读取与当前钉钉账号匹配的配置。
     */
    private static DdConfigV2 loadConfigForCurrentAccount() {
        try {
            JSONObject account = DdAccount.load();
            long uid = account.optLong("uid", 0L);
            String userId = account.optString("userId", "");
            String corpId = account.optString("corpId", "");
            String configId = userId.isEmpty() ? (uid > 0L ? String.valueOf(uid) : "") : userId;
            // 当前账号还没有配置文件时先初始化一份, 保证模块加载后即有配置可用
            if (!configId.isEmpty() && !DdConfigV2.getUserConfigFile(configId).exists()) {
                DdConfigV2 created = DdConfigV2.load(configId);
                created.setAccountUid(uid);
                created.setAccountUserId(userId);
                created.setAccountCorpId(corpId);
                created.save(configId);
                DdRuntime.log("配置", "首次初始化当前账号配置 userId=" + configId + " uid=" + uid);
                DdRecord.record("初始配置", "配置[首次初始化]",
                        "首次初始化钉钉配置 userId=" + configId + " uid=" + uid);
                return created;
            }
            return DdConfigV2.loadActive(uid, userId, corpId);
        } catch (Throwable t) {
            return DdConfigV2.loadActive(0L, "", "");
        }
    }

    private static boolean isToolEnabled(DdConfigV2 config, String code) {
        if (config == null || code == null) {
            return false;
        }
        io.github.stone.sesame.data.ModelField<?> field = config.get(code);
        return field != null && Boolean.TRUE.equals(field.getValue());
    }

    private static java.util.Set<String> selectedGroups(DdConfigV2 config, String code) {
        java.util.Set<String> out = new java.util.LinkedHashSet<>();
        if (config == null || code == null) {
            return out;
        }
        io.github.stone.sesame.data.ModelField<?> field = config.get(code);
        Object value = field == null ? null : field.getValue();
        if (value instanceof java.util.List) {
            for (Object item : (java.util.List<?>) value) {
                if (item != null && !String.valueOf(item).trim().isEmpty()) {
                    out.add(String.valueOf(item));
                }
            }
        } else if (value != null) {
            for (String part : String.valueOf(value).split(",")) {
                if (!part.trim().isEmpty()) {
                    out.add(part.trim());
                }
            }
        }
        // v21139: 免打扰/退群 名单吃全局时可能是别的账号的群（并集），
        // 只保留当前账号群快照里真实存在的群（对齐支付宝 FriendFieldFilter 的交集思路）
        if (DdGroupFieldFilter.isGroupField(code)) {
            java.util.Map<String, String> own = DdGroupCache.loadGroups();
            if (!own.isEmpty()) {
                out.retainAll(own.keySet());
            }
        }
        return out;
    }

    /**
     * v21174 P5-2：钉钉日志开关全局一份（global_config.json values 段），
     * 日志中心切换后发 ACTION_RELOAD 即时生效。缺省：抓包关，其余开。
     */
    private static void refreshLogSwitches() {
        try {
            DdCapture.setEnabled(ddGlobalSwitch("captureEnabled", false));
            DdRuntime.setEnabled(ddGlobalSwitch("runtimeLogEnabled", true));
            DdWater.setEnabled(ddGlobalSwitch("waterLogEnabled", true));
            DdRecord.setEnabled(ddGlobalSwitch("recordLogEnabled", true));
        } catch (Throwable t) {
            DdRuntime.log("抓包", "读取日志开关失败: " + t);
        }
    }

    private static boolean ddGlobalSwitch(String key, boolean def) {
        try {
            String value = DdGlobalConfig.get(key);
            if (value == null) {
                return def;
            }
            return Boolean.parseBoolean(value);
        } catch (Throwable t) {
            return def;
        }
    }

    /**
     * 执行前校验配置账号与当前钉钉账号, 不一致则跳过。
     */
    private static void runWithAccountCheck() {
        runWithAccountCheck(DdTaskRunner.SCOPE_FULL, null);
    }

    private static void runWithAccountCheck(String scope, String onlyCid) {
        DdRuntime.log("执行前检查", "开始: 校验配置账号与当前钉钉账号");
        // 执行前再读一次钉钉当前登录账号, 与配置账号比对
        refreshAccount();
        DdConfigV2 config = loadConfigForCurrentAccount();
        if (!matchesCurrentAccount(config)) {
            JSONObject account = DdAccount.load();
            DdRuntime.log("跳过", "钉钉已登录其他账号, 不执行本配置: 当前 uid="
                    + account.optLong("uid", 0L) + " userId=" + account.optString("userId", "")
                    + "; 配置 uid=" + config.getAccountUid()
                    + " userId=" + config.getAccountUserId());
            return;
        }
        DdRuntime.log("执行前检查", "账号匹配: 配置uid=" + config.getAccountUid()
                + " 当前uid=" + DdAccount.load().optLong("uid", 0L));
        if (DdAccountSwitchController.isPaused()) {
            DdRuntime.log("跳过", "自动切号暂停中，跳过本轮执行");
            return;
        }
        if (!config.enabledValue()) {
            DdRuntime.log("跳过", "总开关未启用");
            long curUid = DdAccount.load().optLong("uid", 0L);
            if (curUid > 0L && !DdTaskRunner.SCOPE_WATER.equals(scope)) {
                DdAccountSwitchController.onTaskRunFinished(String.valueOf(curUid));
            }
            return;
        }
        // 执行前动态刷新群列表, 检测群是否新增/移除
        refreshGroupsBeforeRun();
        runner.runAsync(config.toRuntimeConfig(), scope, onlyCid);
    }

    /**
     * 查群列表的完整性保护（v21139）：
     * 完成态只看“返回是不是 List”不够——刚启动/刚切号时可能拿到残缺列表。
     * 这里统一做：可选延时（等会话同步）→ 查询 → 与旧快照比“条数骤降”→ 疑似不完整时隔 3 秒复核一次；
     * 通过才返回结果（调用方再保存快照与对账清理），不通过返回 null（保留旧快照、不做任何清理）。
     */
    private static java.util.Map<String, String> queryGroupsGuarded(String source, long settleDelayMs) {
        if (settleDelayMs > 0L) {
            sleepQuietly(settleDelayMs);
        }
        java.util.Map<String, String> groups = adapter.queryGroups(5000);
        if (!adapter.wasLastQueryGroupsComplete()) {
            DdRuntime.log("群列表", source + " 查询不完整, 保留旧快照且不清理");
            return null;
        }
        if (groups.isEmpty()) {
            DdRuntime.log("群列表", source + " 查询结果为空, 保留旧快照且不清理");
            return null;
        }
        if (!groupSetLooksDropped(groups, source)) {
            return groups;
        }
        if (sleepQuietly(3000L)) {
            java.util.Map<String, String> again = adapter.queryGroups(5000);
            if (adapter.wasLastQueryGroupsComplete() && !again.isEmpty()
                    && !groupSetLooksDropped(again, source + "-复核")) {
                DdRuntime.log("群列表", source + " 复核通过: " + again.size() + " 群");
                return again;
            }
        }
        DdRuntime.log("群列表", source + " 复核后仍疑似不完整, 本次不采用（不存快照、不清理）");
        return null;
    }

    /** 新结果比现有快照少太多（旧 ≥20 且新 < 旧的 70%）视为“没查全”。 */
    private static boolean groupSetLooksDropped(java.util.Map<String, String> groups, String source) {
        java.util.Map<String, String> before = DdGroupCache.loadGroups();
        if (before.size() >= 20 && groups.size() * 10 < before.size() * 7) {
            DdRuntime.log("群列表", source + " 结果骤降(上次 " + before.size()
                    + " → 本次 " + groups.size() + "), 疑似不完整");
            return true;
        }
        return false;
    }

    /**
     * 执行前重新查询一次群列表, 用于发现群已解散/退出或被新建。
     */
    private static void refreshGroupsBeforeRun() {
        try {
            java.util.Map<String, String> before = DdGroupCache.loadGroups();
            java.util.Map<String, String> after = queryGroupsGuarded("执行前检查", 0L);
            if (after == null) {
                return;
            }
            int added = 0;
            int removed = 0;
            for (String cid : after.keySet()) {
                if (!before.containsKey(cid)) {
                    added++;
                }
            }
            for (String cid : before.keySet()) {
                if (!after.containsKey(cid)) {
                    removed++;
                }
            }
                DdGroupCache.saveGroups(after);
                if (!after.isEmpty()) {
                    DdGroupConfigPruner.pruneCurrent(after.keySet());
                }
                DdRuntime.log("执行前检查", "群列表=" + after.size()
                    + " 新增=" + added + " 移除=" + removed);
        } catch (Throwable t) {
            Log.printStackTrace(t);
            DdRuntime.log("执行前检查", "群列表刷新失败: " + t.getMessage());
        }
    }

    private static boolean matchesCurrentAccount(DdConfigV2 config) {
        if (config == null || !config.hasAccount()) {
            return true;
        }
        try {
            JSONObject account = DdAccount.load();
            long uid = account.optLong("uid", 0L);
            String userId = account.optString("userId", "");
            if (uid <= 0L && userId.isEmpty()) {
                return true;
            }
            return config.matchesAccount(uid, userId, account.optString("corpId", ""));
        } catch (Throwable t) {
            return true;
        }
    }

    /**
     * 按“执行间隔 + 定时执行 + 每日执行时间”注册下一次闹钟。
     */
    private static void scheduleAlarm() {
        try {
            DdConfigV2 config = loadConfigForCurrentAccount();
            // 闹钟交给模块静态接收器，钉钉进程死亡后仍能由接收器拉起并转发执行。
            Intent intent = new Intent(DdAutoRecoveryReceiver.ACTION_RECOVER);
            intent.setClassName(MODULE_PACKAGE, DdAutoRecoveryReceiver.class.getName());
            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                flags |= PendingIntent.FLAG_IMMUTABLE;
            }
            alarmIntent = PendingIntent.getBroadcast(appContext, 0, intent, flags);
            AlarmManager alarmManager = (AlarmManager) appContext.getSystemService(Context.ALARM_SERVICE);
            if (alarmManager == null) {
                return;
            }
            if (!config.enabledValue()) {
                alarmManager.cancel(alarmIntent);
                DdRuntime.log("定时", "总开关未启用, 已取消定时");
                return;
            }
            long triggerAt = nextTrigger(config);
            try {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, alarmIntent);
            } catch (Throwable t) {
                // 宿主未授予精确闹钟权限时退化为非精确闹钟
                DdRuntime.log("定时", "精确闹钟不可用，已退化为非精确闹钟: "
                        + t.getClass().getSimpleName() + " " + t.getMessage());
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, alarmIntent);
            }
            DdRuntime.log("定时", "下次执行=" + new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
                    .format(new java.util.Date(triggerAt)));
        } catch (Throwable t) {
            Log.printStackTrace(t);
            DdRuntime.log("定时", "排定失败: " + t);
        }
    }

    /**
     * 与支付宝侧“执行间隔/定时执行”一致的排定原理:
     * 以上一轮执行时间为基准, 最多等待“执行间隔(分钟)”; 若“定时执行”的时间点
     * 落在该窗口内, 则提前到该时间点执行。
     */
    private static long nextTrigger(DdConfigV2 config) {
        long now = System.currentTimeMillis();
        long base = lastRunAt > 0L ? lastRunAt : now;
        long intervalMillis = Math.max(1, config.intervalMinutesValue()) * 60000L;
        long next = base + intervalMillis;

        for (String time : config.execAtTimesValue()) {
            long at = occurrenceOf(time, base);
            if (at > base && at < next) {
                next = at;
            }
        }
        return Math.max(next, now + 1000L);
    }

    /**
     * 把 HH:mm / HH / HHmm / HHmmss 解析为 base 之后最近的一次时间点;
     * “-1”或无法解析的项返回 -1, 表示该时间点不参与排定。
     */
    private static long occurrenceOf(String time, long base) {
        if (time == null) {
            return -1L;
        }
        String text = time.trim();
        if (text.isEmpty() || "-1".equals(text)) {
            return -1L;
        }
        Calendar calendar = Calendar.getInstance();
        calendar.setTimeInMillis(base);
        try {
            if (text.contains(":")) {
                String[] parts = text.split(":");
                if (parts.length < 2) {
                    return -1L;
                }
                calendar.set(Calendar.HOUR_OF_DAY, Integer.parseInt(parts[0].trim()));
                calendar.set(Calendar.MINUTE, Integer.parseInt(parts[1].trim()));
                calendar.set(Calendar.SECOND, parts.length > 2
                        ? Integer.parseInt(parts[2].trim()) : 0);
            } else {
                switch (text.length()) {
                    case 6:
                        calendar.set(Calendar.HOUR_OF_DAY, Integer.parseInt(text.substring(0, 2)));
                        calendar.set(Calendar.MINUTE, Integer.parseInt(text.substring(2, 4)));
                        calendar.set(Calendar.SECOND, Integer.parseInt(text.substring(4)));
                        break;
                    case 4:
                        calendar.set(Calendar.HOUR_OF_DAY, Integer.parseInt(text.substring(0, 2)));
                        calendar.set(Calendar.MINUTE, Integer.parseInt(text.substring(2, 4)));
                        calendar.set(Calendar.SECOND, 0);
                        break;
                    case 2:
                        calendar.set(Calendar.HOUR_OF_DAY, Integer.parseInt(text));
                        calendar.set(Calendar.MINUTE, 0);
                        calendar.set(Calendar.SECOND, 0);
                        break;
                    default:
                        return -1L;
                }
            }
        } catch (Throwable t) {
            return -1L;
        }
        calendar.set(Calendar.MILLISECOND, 0);
        long at = calendar.getTimeInMillis();
        if (at <= base) {
            calendar.add(Calendar.DAY_OF_MONTH, 1);
            at = calendar.getTimeInMillis();
        }
        return at;
    }
}
