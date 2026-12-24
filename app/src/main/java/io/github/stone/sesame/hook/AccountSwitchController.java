package io.github.stone.sesame.hook;

import java.io.File;
import java.util.Calendar;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;

import org.json.JSONObject;

import io.github.stone.sesame.data.AccountSwitchConfig;
import io.github.stone.sesame.data.task.ModelTask;
import io.github.stone.sesame.util.FileUtil;
import io.github.stone.sesame.util.Log;
import io.github.stone.sesame.util.StringUtil;
import io.github.stone.sesame.util.TimeUtil;

/**
 * 自动切换登录账号调度器。
 *
 * 触发条件：开关开启 + 当前账号任务全部结束（不含未来到点的定时子任务）
 *          + 当前账号运行时长达到「切号间隔」。
 * 切号顺序：按 config_common.json 中的账号列表顺序循环，保持账号按列表位置正常参与；
 *          列表走完（回到开头）时，如果当前账号不是保持账号，直接切到保持账号执行一次，作为一轮结束；
 *          轮次等待从切入保持账号时开始计时，期间该账号继续按自己的执行间隔跑任务但不切号，
 *          等待时间到且本轮任务跑完后切到下一轮账号；未到期等待会落盘，重启后按剩余时间恢复；
 *          未配置最终保持账号时，回到列表第一个账号等待轮次间隔。
 * 定时切号：config_common.json 中配置的「切换账号定时执行」到点后，立即终止当前账号任务，
 *          固定等待 20 秒后切换到最终保持账号并执行一轮（设置方式与定时执行相同：HH/HHmm/HHmmss，逗号分隔）。
 * 任务校验：所有切号路径在真正调用支付宝切号前，都会等待同步/异步任务真正结束（最多等
 *          {@link #TASK_FINISH_WAIT_MILLIS} 毫秒），仍在执行（如还在偷能量）时取消本次切号、稍后重试。
 */
public final class AccountSwitchController {

    public interface Host {
        String currentUid();

        boolean isReadyForSwitch();

        /** 初始化指定账号；startMain=false 时只加载配置，不启动任务。 */
        boolean initialize(String uid, boolean startMain);

        void pause();

        void resume();
    }

    private static final String TAG = "AccountSwitch";

    /** 任务刚结束时留一点缓冲，避免任务链切换间隙误判为全部完成。 */
    private static final long IDLE_GRACE_MILLIS = 5_000L;
    private static final long SWITCH_POLL_INTERVAL_MILLIS = 500L;
    private static final int SWITCH_POLL_COUNT = 40;
    private static final long FAILED_RETRY_MILLIS = 60_000L;
    /** 目标账号需要重新登录时，重试没有意义，拉长到 10 分钟再试一次。 */
    private static final long MANUAL_LOGIN_RETRY_MILLIS = 10 * 60_000L;

    /** 账号连续切号失败多少次后临时跳过；需要重新登录说明凭证已失效，给一次机会即可。 */
    private static final int SKIP_AFTER_RELOGIN = 2;
    private static final int SKIP_AFTER_FAIL = 3;
    /** 凭证失效（1014）：暂停 6 小时，给用户留出手动登录的时间。 */
    private static final long SKIP_DURATION_RELOGIN_MILLIS = 6 * 60 * 60_000L;
    /** 其它失败：多为网络抖动等临时原因，暂停 10 分钟即可。 */
    private static final long SKIP_DURATION_FAIL_MILLIS = 10 * 60_000L;
    /** 失败暂停、轮次等待、跑号起点的统一落盘文件。 */
    private static final String STATE_FILE_NAME = "switch_state.json";
    /** 轮次等待期间输出等待状态的间隔。 */
    private static final long ROUND_WAIT_LOG_INTERVAL_MILLIS = 30 * 60_000L;
    /** 账号列表不足时补充读取支付宝账号的最小间隔。 */
    private static final long ACCOUNT_SYNC_INTERVAL_MILLIS = 30_000L;
    /** 启动后延迟读取支付宝账号，等宿主框架就绪，避免和宿主启动流程抢服务。 */
    private static final long STARTUP_SYNC_DELAY_MILLIS = 10_000L;
    /** 进程启动后的冷却时间，期间不切号，避免干扰支付宝自身的启动/登录流程。 */
    private static final long STARTUP_SETTLE_MILLIS = 60_000L;
    /** 两次切号之间的最小间隔，避免任务很快结束时连续调用宿主登录接口。 */
    private static final long MIN_SWITCH_GAP_MILLIS = 60_000L;
    /** 定时切号：终止当前任务后到切换之间的固定间隔（20 秒）。 */
    private static final long SCHEDULE_SWITCH_DELAY_MILLIS = 20_000L;
    /** 切号前等待同步/异步任务真正结束的最长时间；超时说明任务还在跑，取消本次切号。 */
    private static final long TASK_FINISH_WAIT_MILLIS = 60_000L;

    private static final Object LOCK = new Object();

    private static volatile Host host;
    private static volatile boolean paused;
    /** 停止切号命令。 */
    private static volatile boolean stopPending;
    /** 正在切号时收到停止：等这次切完再进入轮次等待。 */
    private static volatile boolean stopAfterSwitch;
    /** 正在切号时收到立即/定时/指定账号：等本次切完后再重置，不能被当成停止。 */
    private static volatile boolean resetAfterSwitch;
    /** 切号期间收到的指定目标；空表示仍按“列表第一个”处理。 */
    private static volatile String resetTargetUid;
    /** 重置流程进行中，忽略重复命令。 */
    private static volatile boolean resetInProgress;
    /** 已处理的命令时间戳，避免重复执行。 */
    private static volatile long lastCommandTime;

    private static volatile boolean switching;
    private static volatile boolean awaitingResume;
    private static volatile long resumeAt;
    /** 轮次等待结束后要切入的账号；为空表示等待结束直接恢复当前账号。 */
    private static volatile String pendingSwitchUid;
    /** 用户手动切换账号的标记：本次「账号开始运行」来自手动切换，轮次等待不应被打断。 */
    private static volatile boolean manualSwitchPending;
    private static volatile long runStartTime;
    private static volatile long tasksStartedAt;
    private static volatile long idleSince;
    private static volatile long nextAttemptAt;
    /** 各账号连续切号失败次数（key=uid）。 */
    private static final Map<String, Integer> switchFailCount = new ConcurrentHashMap<>();
    /** 各账号跳过切号的截止时刻（key=uid）。 */
    private static final Map<String, Long> switchSkipUntil = new ConcurrentHashMap<>();
    /** 暂停原因：relogin=凭证失效，failure=其它连续切号失败。 */
    private static final Map<String, String> switchSkipReason = new ConcurrentHashMap<>();
    private static volatile boolean skipStateLoaded;
    /** 本账号是否已经输出过「等待切号间隔」的提示，避免重复刷日志。 */
    private static volatile boolean intervalWaitLogged;
    /** 上一次输出轮次等待状态的时间。 */
    private static volatile long roundWaitLastLogAt;
    /** 上一次输出免切换时段提示的时间。 */
    private static volatile long pausePeriodLogAt;
    private static volatile long lastAccountSync;
    private static volatile long lastSwitchEndAt;
    /** 一轮结束后切入保持账号的时间点；0 表示当前不处于这种保持状态。 */
    private static volatile long holdEnteredAt;
    /** 定时切号已触发并终止任务，到该时刻后切换到保持账号；0 表示没有待执行的定时切号。 */
    private static volatile long scheduledSwitchAt;
    /** 上一次检查定时切号时间点的时刻，用于判断时间点是否落在两次检查之间。 */
    private static volatile long lastScheduleCheckAt;
    /** 已触发过的定时切号时间点（日期+时间），避免同一个时间点重复触发。 */
    private static final Set<String> firedSchedulePoints = new HashSet<>();
    private static volatile long scheduleDayStart;

    private static volatile long processStartAt;

    private static final java.util.concurrent.atomic.AtomicBoolean syncRequested =
            new java.util.concurrent.atomic.AtomicBoolean();

    private static ScheduledExecutorService scheduler;
    private static ExecutorService switchExecutor;
    private static ExecutorService syncExecutor;

    private AccountSwitchController() {
    }

    public static void configure(Host newHost) {
        synchronized (LOCK) {
            host = newHost;
            if (processStartAt <= 0) {
                processStartAt = System.currentTimeMillis();
                restoreRoundWait();
                restoreHoldEnteredAt();
            }
            if (scheduler == null) {
                scheduler = Executors.newSingleThreadScheduledExecutor(new DaemonThreadFactory());
                scheduler.scheduleWithFixedDelay(AccountSwitchController::tick,
                        0, 1, TimeUnit.SECONDS);
            }
            if (switchExecutor == null) {
                switchExecutor = Executors.newSingleThreadExecutor(new DaemonThreadFactory());
            }
            if (syncExecutor == null) {
                syncExecutor = Executors.newSingleThreadExecutor(new DaemonThreadFactory());
            }
        }
    }

    /** 轮次等待状态落盘，供重启后恢复。 */
    private static synchronized void saveRoundWait(String nextUid) {
        try {
            String currentUidNow = host == null || host.currentUid() == null ? "" : host.currentUid();
            JSONObject root = readState();
            JSONObject wait = new JSONObject();
            wait.put("awaitingResume", awaitingResume);
            wait.put("resumeAt", resumeAt);
            wait.put("nextUid", nextUid == null ? "" : nextUid);
            wait.put("currentUid", currentUidNow);
            root.put("roundWait", wait);
            writeState(root);
            Log.record(TAG + "#轮次等待已落盘 next=" + nextUid + " remain=" + (resumeAt - System.currentTimeMillis()) / 60_000L + "分");
        } catch (Throwable t) {
            Log.printStackTrace(TAG + "#轮次等待状态保存失败", t);
        }
    }

    /** 清除轮次等待落盘状态（只清该节点，不动同文件的其它状态）。 */
    private static synchronized void clearRoundWait() {
        try {
            JSONObject root = readState();
            if (root.has("roundWait")) {
                root.remove("roundWait");
                writeState(root);
            }
        } catch (Throwable t) {
            Log.printStackTrace(TAG + "#轮次等待状态清除失败", t);
        }
    }

    /** 进程启动时恢复轮次等待：未到期、且当前账号没变才恢复。 */
    private static void restoreRoundWait() {
        try {
            JSONObject wait = readState().optJSONObject("roundWait");
            if (wait == null) {
                return;
            }
            long at = wait.optLong("resumeAt", 0);
            String nextUid = wait.optString("nextUid", "");
            String savedCurrent = wait.optString("currentUid", "");
            if (!wait.optBoolean("awaitingResume", false)
                    || at <= System.currentTimeMillis()
                    || StringUtil.isEmpty(nextUid)) {
                // 已到期或状态无效：清掉，按正常流程走
                clearRoundWait();
                return;
            }
            String currentUidNow = host == null || host.currentUid() == null ? "" : host.currentUid();
            if (!StringUtil.isEmpty(savedCurrent) && !savedCurrent.equals(currentUidNow)) {
                // 重启前后当前账号变了（期间被手动切换过），不再按原轮次等待
                clearRoundWait();
                return;
            }
            awaitingResume = true;
            resumeAt = at;
            pendingSwitchUid = nextUid;
            roundWaitLastLogAt = System.currentTimeMillis();
            // 轮次等待期间保持账号继续按执行间隔跑任务，不能暂停
            paused = false;
            Log.switchVerify("自动切号🔄️ 恢复轮次等待，约 "
                    + ((at - System.currentTimeMillis() + 59_999L) / 60_000L) + " 分钟后继续");
        } catch (Throwable t) {
            Log.printStackTrace(TAG + "#轮次等待状态恢复失败", t);
        }
    }


    /**
     * 运行时状态文件：失败暂停、轮次等待、跑号起点三合一。
     * 这些都是程序自己记的运行时状态，不并进 config_common.json——那个文件是整份快照写回，
     * 设置页与支付宝两个进程都在写，混进去容易被旧快照覆盖。
     */
    private static File stateFile() {
        return new File(FileUtil.CONFIG_DIRECTORY_FILE, STATE_FILE_NAME);
    }

    /** 读状态文件；不存在或损坏返回空对象。 */
    private static JSONObject readState() {
        try {
            File file = stateFile();
            if (file.exists()) {
                String text = FileUtil.readFromFile(file);
                if (!StringUtil.isEmpty(text)) {
                    return new JSONObject(text);
                }
            }
        } catch (Throwable t) {
            Log.printStackTrace(TAG + "#读取切号状态失败", t);
        }
        return new JSONObject();
    }

    private static void writeState(JSONObject root) {
        try {
            FileUtil.write2File(root.toString(), stateFile());
        } catch (Throwable t) {
            Log.printStackTrace(TAG + "#保存切号状态失败", t);
        }
    }

    /** 跑号起点落盘：频繁重启不会把切号间隔一直重置，避免切号饿死。 */
    private static synchronized void saveRunStart(String uid, long at) {
        try {
            JSONObject root = readState();
            JSONObject run = new JSONObject();
            run.put("uid", uid == null ? "" : uid);
            run.put("at", at);
            root.put("runStart", run);
            writeState(root);
        } catch (Throwable t) {
            Log.printStackTrace(TAG + "#跑号起点保存失败", t);
        }
    }

    /**
     * 恢复跑号起点：同一账号、且停机时长未超过切号间隔时接着计时；
     * 停机超过间隔（期间根本没跑任务）则重新给一个完整间隔。
     */
    private static void restoreRunStart(String uid) {
        try {
            JSONObject run = readState().optJSONObject("runStart");
            if (run == null) {
                return;
            }
            String savedUid = run.optString("uid", "");
            long at = run.optLong("at", 0);
            if (StringUtil.isEmpty(savedUid) || !savedUid.equals(uid) || at <= 0) {
                return;
            }
            long intervalMillis = effectiveIntervalMinutes(AccountSwitchConfig.readFresh()) * 60_000L;
            long now = System.currentTimeMillis();
            if (intervalMillis > 0 && now - at < intervalMillis) {
                runStartTime = at;
                Log.record(TAG + "#恢复跑号起点，已运行 " + (now - at) / 60_000L + " 分钟");
            }
        } catch (Throwable t) {
            Log.printStackTrace(TAG + "#跑号起点恢复失败", t);
        }
    }

    /**
     * 更新保持账号进入时间并同步落盘（at<=0 时清除），
     * 让进程重启后仍能沿用“一轮结束切入保持账号”的轮次等待计时。
     */
    private static void setHoldEnteredAt(long at, String uid) {
        holdEnteredAt = at;
        saveHoldEnteredAt(at, uid);
    }

    /** 保持账号进入时间落盘到 switch_state.json 的 hold 节点。 */
    private static synchronized void saveHoldEnteredAt(long at, String uid) {
        try {
            JSONObject root = readState();
            if (at <= 0) {
                if (root.has("hold")) {
                    root.remove("hold");
                    writeState(root);
                }
                return;
            }
            JSONObject hold = new JSONObject();
            hold.put("at", at);
            hold.put("uid", uid == null ? "" : uid);
            root.put("hold", hold);
            writeState(root);
        } catch (Throwable t) {
            Log.printStackTrace(TAG + "#保持账号进入时间保存失败", t);
        }
    }

    /** 进程启动时恢复保持账号进入时间：仅当当前账号与落盘一致、且时间有效才恢复，否则作废。 */
    private static void restoreHoldEnteredAt() {
        try {
            JSONObject hold = readState().optJSONObject("hold");
            if (hold == null) {
                return;
            }
            long at = hold.optLong("at", 0);
            String savedUid = hold.optString("uid", "");
            String currentUidNow = host == null || host.currentUid() == null ? "" : host.currentUid();
            long now = System.currentTimeMillis();
            boolean valid = at > 0 && at <= now
                    && (StringUtil.isEmpty(savedUid) || savedUid.equals(currentUidNow));
            if (!valid) {
                // 时间无效或期间已手动切到别的账号：作废旧记录
                JSONObject root = readState();
                root.remove("hold");
                writeState(root);
                return;
            }
            holdEnteredAt = at;
            Log.switchVerify("自动切号🔄️ 恢复保持账号进入时间，已保持 "
                    + (now - at) / 60_000L + " 分钟");
        } catch (Throwable t) {
            Log.printStackTrace(TAG + "#保持账号进入时间恢复失败", t);
        }
    }

    /** 主任务被暂停（切号中/轮次等待中）时，ApplicationHook 不应执行新一轮任务。 */
    public static boolean isPaused() {
        return paused;
    }

    /** 当前是否处于免切换时段（配置格式：HHMM-HHMM，逗号分隔，支持跨天）。 */
    private static boolean isInPausePeriod(AccountSwitchConfig.Snapshot config) {
        try {
            java.util.List<String> list = config.getAccountSwitchPauseTimes();
            if (list == null || list.isEmpty()) {
                return false;
            }
            java.util.Calendar calendar = java.util.Calendar.getInstance();
            int nowMinute = calendar.get(java.util.Calendar.HOUR_OF_DAY) * 60 + calendar.get(java.util.Calendar.MINUTE);
            for (String item : list) {
                if (item == null) {
                    continue;
                }
                String s = item.trim().replace(":", "");
                int dash = s.indexOf('-');
                if (dash <= 0 || dash >= s.length() - 1) {
                    continue;
                }
                int start = parseHhmm(s.substring(0, dash));
                int end = parseHhmm(s.substring(dash + 1));
                if (start < 0 || end < 0) {
                    continue;
                }
                if (start <= end) {
                    if (nowMinute >= start && nowMinute < end) {
                        return true;
                    }
                } else if (nowMinute >= start || nowMinute < end) {
                    return true;
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    /**
     * 解析时刻为当天分钟数。支持：H（0~24 整点）、HH（整点）、HHMM、HMM（如 922）、H:MM / HH:MM。
     * 24 只允许作为整点（用作时段结束点，如 22-24）。
     */
    private static int parseHhmm(String text) {
        try {
            String s = text.trim().replace(":", "");
            if (s.isEmpty() || s.length() > 4) {
                return -1;
            }
            int hour;
            int minute;
            if (s.length() <= 2) {
                hour = Integer.parseInt(s);
                minute = 0;
            } else if (s.length() == 3) {
                hour = Integer.parseInt(s.substring(0, 1));
                minute = Integer.parseInt(s.substring(1, 3));
            } else {
                hour = Integer.parseInt(s.substring(0, 2));
                minute = Integer.parseInt(s.substring(2, 4));
            }
            if (hour < 0 || hour > 24) {
                return -1;
            }
            if (minute < 0 || minute > 59) {
                return -1;
            }
            if (hour == 24 && minute != 0) {
                return -1;
            }
            return hour * 60 + minute;
        } catch (Throwable t) {
            return -1;
        }
    }

    /** 标记：本次「账号开始运行」是用户手动切换账号触发的。 */
    public static void markManualSwitch() {
        manualSwitchPending = true;
    }

    /** 清除手动切换标记（初始化失败等未触发 onAccountRunStarted 时兜底）。 */
    public static void clearManualSwitch() {
        manualSwitchPending = false;
    }

    /** 当前账号开始运行：记录运行时长起点。 */
    public static void onAccountRunStarted(String uid) {
        boolean manualSwitch = manualSwitchPending;
        manualSwitchPending = false;
        // 手动切换不能打断轮次等待：先保存等待态
        boolean savedAwaiting = awaitingResume;
        long savedResumeAt = resumeAt;
        String savedPendingUid = pendingSwitchUid;
        long savedHoldEnteredAt = holdEnteredAt;

        runStartTime = System.currentTimeMillis();
        // 频繁重启时接着上次的起点计时，避免切号被反复重置而饿死；停机超过间隔则重新计时
        restoreRunStart(uid);
        saveRunStart(uid, runStartTime);
        tasksStartedAt = 0;
        idleSince = 0;
        nextAttemptAt = 0;
        awaitingResume = false;
        resumeAt = 0;
        pendingSwitchUid = null;
        intervalWaitLogged = false;
        roundWaitLastLogAt = 0;

        if (savedAwaiting && savedResumeAt > System.currentTimeMillis()) {
            // 正处于轮次等待（用户手动切换或重启后恢复）：保持等待态，计时不变，任务照常跑
            awaitingResume = true;
            resumeAt = savedResumeAt;
            pendingSwitchUid = savedPendingUid;
            holdEnteredAt = savedHoldEnteredAt;
            paused = false;
            saveRoundWait(savedPendingUid);
            Log.switchVerify("自动切号🔄️ 账号开始运行: " + label(uid)
                    + (manualSwitch ? " · 用户手动切换,轮次等待中,计时不变" : " · 轮次等待中,计时不变"));
            return;
        }
        // 真正退出轮次等待：清掉落盘状态
        clearRoundWait();

        if (manualSwitch) {
            // 手动切到最终保持账号，等同于「本轮结束回到保持账号」，同样给一轮轮次等待；
            // 手动切到普通账号则清掉进入时间，避免沿用上次的残留值误判
            String holdUid = AccountSwitchConfig.getAccountSwitchFinalAccountUid();
            setHoldEnteredAt(!StringUtil.isEmpty(holdUid) && holdUid.equals(uid)
                    ? System.currentTimeMillis() : 0L, uid);
            Log.switchVerify("自动切号🔄️ 账号开始运行: " + label(uid) + " · 用户手动切换");
            return;
        }
        Log.switchVerify("自动切号🔄️ 账号开始运行: " + label(uid));
    }

    /** 一轮任务已下发，允许开始判断任务是否全部结束。 */
    public static void onTasksStarted() {
        tasksStartedAt = System.currentTimeMillis();
        idleSince = 0;
    }

    /**
     * 请求在后台线程同步支付宝登录账号。
     * 反射调用支付宝服务比较重，禁止在宿主主线程直接执行（会造成支付宝卡死）。
     */
    public static void requestAccountSync() {
        ExecutorService executor = syncExecutor;
        if (executor == null) {
            return;
        }
        if (!syncRequested.compareAndSet(false, true)) {
            return;
        }
        try {
            executor.execute(() -> {
                try {
                    Thread.sleep(STARTUP_SYNC_DELAY_MILLIS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                } finally {
                    syncRequested.set(false);
                }
                syncAccountsFromHost();
            });
        } catch (Throwable t) {
            syncRequested.set(false);
            Log.printStackTrace(TAG + "#提交账号同步失败", t);
        }
    }

    /** 模块启动时把支付宝登录账号合并到公共配置，已有顺序不变，新账号追加。 */
    public static void syncAccountsFromHost() {
        lastAccountSync = System.currentTimeMillis();
        try {
            List<AccountSwitchConfig.Account> accounts =
                    AlipayAccountSwitchBridge.fetchAccountsForConfig();
            if (accounts.isEmpty()) {
                Log.switchVerify("自动切号🔄️ 未读取到支付宝登录账号");
                return;
            }
            AccountSwitchConfig.mergeHostAccounts(accounts);
            Log.i("自动切号🔄️ 账号列表已同步，共 "
                    + AccountSwitchConfig.getAccountSwitchAccounts().size() + " 个账号");
        } catch (Throwable t) {
            Log.printStackTrace(TAG + "#同步登录账号失败", t);
        }
    }

    private static void tick() {
        try {
            Host currentHost = host;
            if (currentHost == null) {
                return;
            }
            AccountSwitchConfig.Snapshot config = AccountSwitchConfig.read();
            long now = System.currentTimeMillis();
            pollSwitchCommand(currentHost, now);
            if (stopPending) {
                stopPending = false;
                beginStop(currentHost);
                return;
            }

            // 账号列表读取与自动切号开关解耦：首次同步失败且列表仍为空时，关闭切号也允许补试。
            if (config.getAccountSwitchAccounts().isEmpty()
                    && (processStartAt <= 0 || now - processStartAt >= STARTUP_SYNC_DELAY_MILLIS)
                    && now - lastAccountSync >= ACCOUNT_SYNC_INTERVAL_MILLIS) {
                syncAccountsFromHost();
            }
            if (!config.isAccountSwitchEnabled()) {
                scheduledSwitchAt = 0;
                // 开关关闭期间不参与时间点判定，重新开启后也不补触发关闭期间错过的时间点
                lastScheduleCheckAt = 0;
                if (paused || awaitingResume) {
                    paused = false;
                    awaitingResume = false;
                    pendingSwitchUid = null;
                    roundWaitLastLogAt = 0;
                    setHoldEnteredAt(0L, null);
                    clearRoundWait();
                    currentHost.resume();
                }
                return;
            }
            // 免切换时段：到点也不切号，只保持当前账号继续跑
            if (isInPausePeriod(config)) {
                if (now - pausePeriodLogAt >= 60_000L) {
                    pausePeriodLogAt = now;
                    Log.switchVerify("自动切号🔄️ 免切换时段中，暂不切号");
                }
                return;
            }
            // 定时优先：到点暂停任务，20 秒后从列表第一个重新开始
            if (checkScheduleTrigger(config, now)) {
                requestResetToFirst("定时切号", currentHost);
                return;
            }
            if (switching) {
                return;
            }
            if (awaitingResume) {
                if (now >= resumeAt) {
                    String pendingUid = pendingSwitchUid;
                    if (!ModelTask.isAllTaskFinished()) {
                        // 保持账号还在按自己的执行间隔跑任务，等这一轮跑完再切号，避免中途打断
                        resumeAt = now + SWITCH_POLL_INTERVAL_MILLIS;
                        return;
                    }
                    pendingSwitchUid = null;
                    awaitingResume = false;
                    roundWaitLastLogAt = 0;
                    clearRoundWait();
                    if (!StringUtil.isEmpty(pendingUid) && !pendingUid.equals(currentHost.currentUid())) {
                        // 轮次等待结束：从保持账号切入下一轮账号并立即开始执行。
                        // 先暂停再提交切号，避免提交到真正执行之间又拉起新一轮任务
                        final String targetUid = pendingUid;
                        try {
                            paused = true;
                            switching = true;
                            switchExecutor.execute(() -> resumeSwitch(targetUid));
                            return;
                        } catch (Throwable t) {
                            Log.printStackTrace(TAG + "#轮次切号提交失败", t);
                            switching = false;
                            paused = false;
                        }
                    }
                    paused = false;
                    onAccountRunStarted(currentHost.currentUid());
                    currentHost.resume();
                    Log.switchVerify("自动切号🔄️ 轮次等待结束，开始运行");
                } else if (now - roundWaitLastLogAt >= ROUND_WAIT_LOG_INTERVAL_MILLIS) {
                    roundWaitLastLogAt = now;
                    long remainMinutes = (resumeAt - now + 59_999L) / 60_000L;
                    Log.switchVerify("自动切号🔄️ 轮次等待中，当前保持账号: "
                            + label(currentHost.currentUid())
                            + "，预计还需 " + remainMinutes + " 分钟");
                }
                return;
            }
            // 账号列表不足（例如先在设置界面建了配置文件）时定期从支付宝补全，新登录的账号会追加到末尾
            if (config.getAccountSwitchAccounts().size() < 2) {
                if (processStartAt > 0 && now - processStartAt < STARTUP_SYNC_DELAY_MILLIS) {
                    return;
                }
                if (now - lastAccountSync >= ACCOUNT_SYNC_INTERVAL_MILLIS) {
                    syncAccountsFromHost();
                }
                return;
            }
            // 未勾选参与的账号不切换：可用账号不足 2 个时无事可做
            if (activeAccounts(config).size() < 2) {
                return;
            }
            if (!currentHost.isReadyForSwitch()) {
                idleSince = 0;
                return;
            }
            // 进程刚启动时先让支付宝自己的启动/登录流程跑完
            if (processStartAt > 0 && now - processStartAt < STARTUP_SETTLE_MILLIS) {
                return;
            }
            if (runStartTime <= 0) {
                runStartTime = now;
                return;
            }
            if (tasksStartedAt <= 0) {
                return;
            }
            // 设 0：等任务全部完成再切；设非 0：到点即切，不再等任务完成
            if (effectiveIntervalMinutes(config) <= 0 && !ModelTask.isAllTaskFinished()) {
                idleSince = 0;
                intervalWaitLogged = false;
                return;
            }
            if (idleSince <= 0) {
                idleSince = now;
            }
            if (now - idleSince < IDLE_GRACE_MILLIS) {
                return;
            }
            if (nextAttemptAt > now) {
                return;
            }
            if (lastSwitchEndAt > 0 && now - lastSwitchEndAt < MIN_SWITCH_GAP_MILLIS) {
                return;
            }
            long intervalMillis = effectiveIntervalMinutes(config) * 60_000L;
            if (now - runStartTime < intervalMillis) {
                // 距离切号间隔还差 X 分钟，这里只提示一次
                if (!intervalWaitLogged) {
                    intervalWaitLogged = true;
                    long remainMinutes =
                            (intervalMillis - (now - runStartTime) + 59_999L) / 60_000L;
                    Log.switchVerify("自动切号🔄️ 距离切号间隔还需 "
                            + remainMinutes + " 分钟，等待中");
                }
                return;
            }
            intervalWaitLogged = false;
            switching = true;
            try {
                switchExecutor.execute(() -> doSwitch(config, false));
            } catch (Throwable t) {
                // 提交失败必须复位，否则 switching 会一直为 true，后续所有切号检查都会被挡住
                Log.printStackTrace(TAG + "#提交切号失败", t);
                switching = false;
                nextAttemptAt = System.currentTimeMillis() + FAILED_RETRY_MILLIS;
            }
        } catch (Throwable t) {
            Log.printStackTrace(TAG + "#自动切号检查失败", t);
        }
    }

    private static void doSwitch(AccountSwitchConfig.Snapshot config, boolean immediate) {
        Host currentHost = host;
        boolean completed = false;
        boolean stoppedTasks = false;
        try {
            if (currentHost == null) {
                return;
            }
            // 用磁盘上的最新配置，避免切号过程中用户在设置里改了账号/顺序仍按旧快照执行
            config = AccountSwitchConfig.readFresh();
            boolean immediateMode = immediate;
            if (!immediateMode && !config.isAccountSwitchEnabled()) {
                Log.switchVerify("自动切号🔄️ 自动切换登录账号已关闭，取消本次切号");
                return;
            }
            if (!immediateMode && scheduledSwitchAt > 0) {
                // 定时切号已接管，当前任务已终止，直接交给定时流程
                Log.switchVerify("自动切号🔄️ 定时切号已接管，取消本次切号");
                return;
            }
            String currentUid = AlipayAccountSwitchBridge.currentUid();
            if (StringUtil.isEmpty(currentUid)) {
                // 读不到当前账号时不能盲目切号，避免切到错误账号或把登录态切丢
                Log.switchVerify("自动切号🔄️ 读取当前登录账号失败，稍后重试");
                nextAttemptAt = System.currentTimeMillis() + FAILED_RETRY_MILLIS;
                return;
            }
            List<AlipayAccountSwitchBridge.HostAccount> hostAccounts =
                    AlipayAccountSwitchBridge.accounts();
            LinkedHashMap<String, AlipayAccountSwitchBridge.HostAccount> hostMap =
                    new LinkedHashMap<>();
            for (AlipayAccountSwitchBridge.HostAccount account : hostAccounts) {
                hostMap.put(account.uid, account);
            }
            // 只用勾选参与的账号，未勾选的账号保留在配置里但不参与切换
            List<AccountSwitchConfig.Account> ordered = activeAccounts(config);
            if (ordered.size() < 2) {
                nextAttemptAt = System.currentTimeMillis() + FAILED_RETRY_MILLIS;
                return;
            }

            int currentIndex = indexOf(ordered, currentUid);
            int holdIndex = indexOf(ordered, config.getAccountSwitchFinalAccountUid());
            AccountSwitchConfig.Account holdAccount = holdIndex >= 0 ? ordered.get(holdIndex) : null;
            // 最终保持账号必须有登录记录，否则退回“回到列表第一个账号”的逻辑
            boolean holdUsable = holdIndex >= 0 && holdAccount != null
                    && !StringUtil.isEmpty(resolveLoginId(holdAccount, hostMap));

            boolean currentIsHold = holdUsable && currentUid.equals(holdAccount.getUid());
            // 保持账号作为轮次边界的那次访问结束后，从列表第一个账号开始新一轮
            boolean boundaryHold = currentIsHold && holdEnteredAt > 0;

            int start = immediateMode ? 0 : (boundaryHold ? 0 : (currentIndex >= 0 ? currentIndex + 1 : 0));
            AccountSwitchConfig.Account target = null;
            int targetIndex = -1;
            int skippedCount = 0;
            for (int step = 0; step < ordered.size(); step++) {
                int index = (start + step) % ordered.size();
                AccountSwitchConfig.Account candidate = ordered.get(index);
                if (candidate == null || StringUtil.isEmpty(candidate.getUid())) {
                    continue;
                }
                if (candidate.getUid().equals(currentUid)) {
                    continue;
                }
                if (StringUtil.isEmpty(resolveLoginId(candidate, hostMap))) {
                    // 该账号在支付宝本地已无登录记录，跳过
                    continue;
                }
                if (isSwitchSkipped(candidate.getUid())) {
                    // 该账号连续切号失败（如凭证失效），临时跳过，先切其它账号
                    skippedCount++;
                    continue;
                }
                target = candidate;
                targetIndex = index;
                break;
            }

            if (target == null) {
                if (skippedCount > 0) {
                    Log.switchVerify("自动切号🔄️ 可切换账号均在跳过中，稍后重试");
                } else {
                    Log.switchVerify("自动切号🔄️ 没有可切换的账号，稍后重试");
                }
                nextAttemptAt = System.currentTimeMillis() + FAILED_RETRY_MILLIS;
                return;
            }

            // 列表走完（回到开头）：当前账号不是保持账号时，先切到保持账号执行一次，作为一轮结束
            boolean wrapped = !immediateMode && !boundaryHold && (currentIndex < 0 || targetIndex <= currentIndex);
            boolean roundEnd = false;
            boolean arrivingHold = false;
            if (wrapped && holdUsable && !currentIsHold) {
                target = holdAccount;
                targetIndex = holdIndex;
                roundEnd = true;
                arrivingHold = true;
            } else if (wrapped && !holdUsable && currentIndex >= 0) {
                // 未配置/不可用最终保持账号时，目标下标回退即视为一圈结束
                roundEnd = true;
            } else if (!immediateMode && holdUsable && isSameAccount(target, holdAccount)
                    && isHoldLastAvailable(ordered, holdIndex, currentUid, hostMap)) {
                // 按列表顺序正好轮到保持账号，且它后面没有其它可切账号：执行一次后进入轮次等待
                roundEnd = true;
                arrivingHold = true;
            }

            String loginId = resolveLoginId(target, hostMap);
            boolean sameAccount = target.getUid().equals(currentUid);
            if (!sameAccount && StringUtil.isEmpty(loginId)) {
                Log.switchVerify("自动切号🔄️ 没有可切换的账号，稍后重试");
                nextAttemptAt = System.currentTimeMillis() + FAILED_RETRY_MILLIS;
                return;
            }

            // 保持账号本轮任务已执行完：轮次等待从切入该账号时开始计时，期间继续按它自己的执行间隔运行、不切号；
            // 等待时间已过就直接切到下一个账号，没到就等剩余时间，并且等当前这轮任务跑完再切
            long roundIntervalMinutes = config.getAccountSwitchRoundIntervalMinutes();
            // holdEnteredAt>0 表示当前这次是“一轮结束”切入的保持账号；按列表顺序顺路经过的不做等待
            if (!immediateMode && currentIsHold && holdEnteredAt > 0 && roundIntervalMinutes > 0) {
                long waitRemainMillis = holdEnteredAt + roundIntervalMinutes * 60_000L
                        - System.currentTimeMillis();
                if (waitRemainMillis > 0) {
                    awaitingResume = true;
                    pendingSwitchUid = target.getUid();
                    roundWaitLastLogAt = System.currentTimeMillis();
                    resumeAt = System.currentTimeMillis() + waitRemainMillis;
                    completed = true;
                    saveRoundWait(target.getUid());
                    Log.switchVerify("自动切号🔄️ 保持账号 " + label(currentUid) + " 进入轮次等待，期间按执行间隔继续运行，约 "
                            + ((waitRemainMillis + 59_999L) / 60_000L) + " 分钟后"
                            + (sameAccount ? "继续执行" : "切换到 " + label(target)));
                    return;
                }
                Log.switchVerify("自动切号🔄️ 保持账号 " + label(currentUid) + " 的轮次等待时间已到，直接切换");
            }

            Log.switchVerify("自动切号🔄️ 开始切换: " + label(currentUid) + " -> " + label(target)
                    + (roundEnd ? "（本轮结束）" : ""));
            paused = true;
            stoppedTasks = true;
            currentHost.pause();
            if (!waitForTasksFinished()) {
                // 还有同步/异步任务在跑（例如正在偷能量），此时切号会打断任务并把请求带偏，取消本次切号
                Log.switchVerify("自动切号🔄️ 当前账号任务尚未全部结束，取消本次切号，稍后重试");
                return;
            }

            if (!sameAccount) {
                if (!AlipayAccountSwitchBridge.switchTo(target.getUid(), loginId)) {
                    logSwitchRejected(target.getUid());
                    return;
                }
                if (!waitForAccount(target.getUid())) {
                    Log.switchVerify("自动切号🔄️ 等待账号切换超时");
                    return;
                }
                clearSwitchFailure(target.getUid());
            }

            if (arrivingHold) {
                // 到达最终保持账号：记录本次进入时间，先执行一次任务，跑完后再检查轮次等待是否已到
                setHoldEnteredAt(System.currentTimeMillis(), target.getUid());
                if (scheduledSwitchAt <= 0) {
                    paused = false;
                }
                completed = currentHost.initialize(target.getUid(), true);
                if (!completed) {
                    Log.switchVerify("自动切号🔄️ 切换到最终保持账号后加载账号失败");
                } else {
                    Log.switchVerify("自动切号🔄️ 已切换到最终保持账号 " + label(target) + "，开始执行");
                }
            } else if (roundEnd) {
                awaitingResume = true;
                paused = true;
                roundWaitLastLogAt = System.currentTimeMillis();
                resumeAt = System.currentTimeMillis()
                        + config.getAccountSwitchRoundIntervalMinutes() * 60_000L;
                saveRoundWait(target.getUid());
                if (!sameAccount && !currentHost.initialize(target.getUid(), false)) {
                    Log.switchVerify("自动切号🔄️ 切换后加载账号失败");
                    return;
                }
                completed = true;
                Log.switchVerify("自动切号🔄️ 已切换到账号 " + label(target) + "，等待轮次间隔 "
                        + config.getAccountSwitchRoundIntervalMinutes() + " 分钟");
                if (resumeAt <= System.currentTimeMillis() && scheduledSwitchAt <= 0) {
                    awaitingResume = false;
                    paused = false;
                    roundWaitLastLogAt = 0;
                    clearRoundWait();
                    onAccountRunStarted(target.getUid());
                    currentHost.resume();
                }
            } else {
                if (scheduledSwitchAt <= 0) {
                    paused = false;
                }
                completed = currentHost.initialize(target.getUid(), true);
                if (!completed) {
                    Log.switchVerify("自动切号🔄️ 切换后加载账号失败");
                }
                Log.switchVerify("自动切号🔄️ 已切换到账号: " + label(target));
                if (currentIsHold) {
                    // 离开保持账号开始新一轮；原地继续执行时重新开始计时
                    setHoldEnteredAt(sameAccount ? System.currentTimeMillis() : 0L, currentUid);
                }
            }
        } catch (Throwable t) {
            Log.printStackTrace(TAG + "#切换账号失败", t);
        } finally {
            if (!completed && stoppedTasks && host != null) {
                if (scheduledSwitchAt > 0) {
                    // 定时切号已接管，保持任务停止，等定时流程处理
                    paused = true;
                } else {
                    // 切号失败：恢复当前账号运行，避免任务一直停着
                    awaitingResume = false;
                    pendingSwitchUid = null;
                    paused = false;
                    try {
                        host.resume();
                    } catch (Throwable t) {
                        Log.printStackTrace(TAG + "#恢复任务失败", t);
                    }
                    // resume 会重置 nextAttemptAt，这里要放在后面设置才能生效
                    nextAttemptAt = System.currentTimeMillis() + failedRetryMillis();
                }
            }
            if (stoppedTasks) {
                lastSwitchEndAt = System.currentTimeMillis();
            }
            switching = false;
            if (stopAfterSwitch) {
                stopAfterSwitch = false;
                enterRoundWaitForStop();
            } else if (resetAfterSwitch) {
                resetAfterSwitch = false;
                String nextTarget = resetTargetUid;
                resetTargetUid = null;
                requestResetToAccount(StringUtil.isEmpty(nextTarget) ? "立即切号" : "切到指定账号", host, nextTarget);
            }
        }
    }

    /**
     * 轮次等待结束后执行：从保持账号切换到下一轮账号，并立即开始执行任务。
     */
    private static void resumeSwitch(String targetUid) {
        Host currentHost = host;
        boolean completed = false;
        boolean stoppedTasks = false;
        try {
            if (currentHost == null) {
                return;
            }
            // 等待期间配置可能已变，按磁盘最新内容确认开关与登录记录
            AccountSwitchConfig.Snapshot config = AccountSwitchConfig.readFresh();
            if (!config.isAccountSwitchEnabled()) {
                Log.switchVerify("自动切号🔄️ 自动切换登录账号已关闭，取消本次切号");
                return;
            }
            if (scheduledSwitchAt > 0) {
                Log.switchVerify("自动切号🔄️ 定时切号已接管，取消本次轮次切号");
                return;
            }
            String loginId = null;
            for (AlipayAccountSwitchBridge.HostAccount account : AlipayAccountSwitchBridge.accounts()) {
                if (account != null && targetUid.equals(account.uid)) {
                    loginId = account.loginId;
                    break;
                }
            }
            if (StringUtil.isEmpty(loginId)) {
                Log.switchVerify("自动切号🔄️ 目标账号已无登录记录，取消本次切号");
                return;
            }
            Log.switchVerify("自动切号🔄️ 轮次等待结束，开始切换: "
                    + label(currentHost.currentUid()) + " -> " + label(targetUid));
            paused = true;
            stoppedTasks = true;
            currentHost.pause();
            if (!waitForTasksFinished()) {
                Log.switchVerify("自动切号🔄️ 当前账号任务尚未全部结束，取消本次轮次切号，稍后重试");
                return;
            }
            if (!AlipayAccountSwitchBridge.switchTo(targetUid, loginId)) {
                logSwitchRejected(targetUid);
                return;
            }
            if (!waitForAccount(targetUid)) {
                Log.switchVerify("自动切号🔄️ 等待账号切换超时");
                return;
            }
            clearSwitchFailure(targetUid);
            if (scheduledSwitchAt <= 0) {
                paused = false;
            }
            completed = currentHost.initialize(targetUid, true);
            if (completed) {
                setHoldEnteredAt(0L, targetUid);
                Log.switchVerify("自动切号🔄️ 已切换到账号: " + label(targetUid));
            } else {
                Log.switchVerify("自动切号🔄️ 切换后加载账号失败");
            }
        } catch (Throwable t) {
            Log.printStackTrace(TAG + "#轮次切号失败", t);
        } finally {
            if (!completed && host != null) {
                if (scheduledSwitchAt > 0) {
                    // 定时切号已接管，保持任务停止
                    paused = true;
                } else {
                    // 切号失败/取消：恢复当前保持账号运行，避免任务一直停着
                    paused = false;
                    try {
                        host.resume();
                    } catch (Throwable t) {
                        Log.printStackTrace(TAG + "#恢复任务失败", t);
                    }
                    nextAttemptAt = System.currentTimeMillis() + failedRetryMillis();
                }
            }
            if (stoppedTasks) {
                lastSwitchEndAt = System.currentTimeMillis();
            }
            switching = false;
            if (resetAfterSwitch) {
                resetAfterSwitch = false;
                String nextTarget = resetTargetUid;
                resetTargetUid = null;
                requestResetToAccount(StringUtil.isEmpty(nextTarget) ? "立即切号" : "切到指定账号", host, nextTarget);
            }
        }
    }

    /** 读取 App 写入的切号命令（switch_command.json），每条命令只处理一次。 */
    private static void pollSwitchCommand(Host currentHost, long now) {
        try {
            java.io.File file = new java.io.File(io.github.stone.sesame.util.FileUtil.CONFIG_DIRECTORY_FILE, "switch_command.json");
            if (!file.exists()) {
                return;
            }
            String text = io.github.stone.sesame.util.FileUtil.readFromFile(file);
            if (StringUtil.isEmpty(text)) {
                return;
            }
            org.json.JSONObject json = new org.json.JSONObject(text);
            long time = json.optLong("time", 0);
            if (time <= lastCommandTime) {
                return;
            }
            lastCommandTime = time;
            if (now - time > 60_000L) {
                return;
            }
            String action = json.optString("action", "");
            if ("now".equals(action)) {
                requestResetToFirst("立即切号", currentHost);
            } else if ("to".equals(action)) {
                requestSwitchTo(json.optString("uid", ""), currentHost);
            } else if ("stop".equals(action)) {
                stopPending = true;
            }
        } catch (Throwable t) {
            Log.printStackTrace(TAG + "#读取切号命令失败", t);
        }
    }

    /** 立即/定时：暂停任务，20 秒后从列表第一个重新开始。 */
    private static void requestResetToFirst(String reason, Host currentHost) {
        requestResetToAccount(reason, currentHost, null);
    }

    /** 长按账号：20 秒后切到指定账号，后续从它的位置继续按列表顺序切换。 */
    private static void requestSwitchTo(String targetUid, Host currentHost) {
        if (StringUtil.isEmpty(targetUid)) {
            Log.switchVerify("自动切号🔄️ 切到指定账号：目标为空，忽略指令");
            return;
        }
        requestResetToAccount("切到指定账号", currentHost, targetUid);
    }

    private static void requestResetToAccount(String reason, Host currentHost, String targetUid) {
        if (currentHost == null) {
            return;
        }
        if (resetInProgress) {
            Log.switchVerify("自动切号🔄️ " + reason + "：重置已在进行中，忽略重复命令");
            return;
        }
        if (switching) {
            Log.switchVerify("自动切号🔄️ " + reason + "：当前正在切号，等本次切完后重置");
            resetTargetUid = targetUid;
            resetAfterSwitch = true;
            return;
        }
        resetInProgress = true;
        switching = true;
        paused = true;
        try {
            currentHost.pause();
        } catch (Throwable t) {
            Log.printStackTrace(TAG + "#" + reason + "暂停任务失败", t);
        }
        Log.switchVerify("自动切号🔄️ " + reason + "：已暂停任务，20 秒后"
                + (StringUtil.isEmpty(targetUid) ? "从列表第一个开始" : "切到 " + label(targetUid)));
        final Host hostRef = currentHost;
        new Thread(() -> {
            try {
                Thread.sleep(SCHEDULE_SWITCH_DELAY_MILLIS);
            } catch (InterruptedException ignored) {
            }
            resetToAccount(hostRef, targetUid, reason);
        }, "SesameResetToAccount").start();
    }

    /** 停止切号：保持当前账号、任务继续跑，进入轮次等待。 */
    private static void beginStop(Host currentHost) {
        scheduledSwitchAt = 0;
        if (switching) {
            stopAfterSwitch = true;
            Log.switchVerify("自动切号🔄️ 已收到停止指令，等当前切号结束后进入轮次等待");
            return;
        }
        paused = false;
        try {
            currentHost.resume();
        } catch (Throwable ignored) {
        }
        enterRoundWaitForStop();
    }

    /** 停止后：当前账号继续跑，进入轮次等待；等待结束从列表第一个开始。 */
    private static void enterRoundWaitForStop() {
        try {
            AccountSwitchConfig.Snapshot config = AccountSwitchConfig.readFresh();
            List<AccountSwitchConfig.Account> ordered = config.getSwitchEnabledAccounts();
            String firstUid = null;
            for (AccountSwitchConfig.Account account : ordered) {
                if (account != null && !StringUtil.isEmpty(account.getUid())) {
                    firstUid = account.getUid();
                    break;
                }
            }
            if (StringUtil.isEmpty(firstUid)) {
                Log.switchVerify("自动切号🔄️ 停止切号：账号列表为空");
                return;
            }
            awaitingResume = true;
            pendingSwitchUid = firstUid;
            resumeAt = System.currentTimeMillis()
                    + config.getAccountSwitchRoundIntervalMinutes() * 60_000L;
            roundWaitLastLogAt = System.currentTimeMillis();
            saveRoundWait(firstUid);
            Log.switchVerify("自动切号🔄️ 已停止切号，停在当前账号，轮次等待 "
                    + config.getAccountSwitchRoundIntervalMinutes()
                    + " 分钟后从列表第一个开始");
        } catch (Throwable t) {
            Log.printStackTrace(TAG + "#停止切号进入轮次等待失败", t);
        }
    }

    /** 立即/定时/指定账号：真正切换并重新执行（当前就是目标账号也重新初始化）。 */
    private static void resetToAccount(Host currentHost, String requestedUid, String reason) {
        boolean completed = false;
        boolean stoppedTasks = false;
        try {
            AccountSwitchConfig.Snapshot config = AccountSwitchConfig.readFresh();
            if (!config.isAccountSwitchEnabled()) {
                Log.switchVerify("自动切号🔄️ 自动切换登录账号已关闭，取消重置");
                return;
            }
            String currentUid = AlipayAccountSwitchBridge.currentUid();
            if (StringUtil.isEmpty(currentUid)) {
                Log.switchVerify("自动切号🔄️ 读取当前登录账号失败，取消重置");
                return;
            }
            LinkedHashMap<String, AlipayAccountSwitchBridge.HostAccount> hostMap = new LinkedHashMap<>();
            for (AlipayAccountSwitchBridge.HostAccount account : AlipayAccountSwitchBridge.accounts()) {
                if (account != null) {
                    hostMap.put(account.uid, account);
                }
            }
            List<AccountSwitchConfig.Account> ordered = config.getSwitchEnabledAccounts();
            AccountSwitchConfig.Account target = null;
            for (AccountSwitchConfig.Account account : ordered) {
                if (account == null || (!StringUtil.isEmpty(requestedUid)
                        && !requestedUid.equals(account.getUid()))) {
                    continue;
                }
                if (!StringUtil.isEmpty(resolveLoginId(account, hostMap))) {
                    target = account;
                    break;
                }
            }
            if (target == null) {
                Log.switchVerify(StringUtil.isEmpty(requestedUid)
                        ? "自动切号🔄️ 没有可用的第一个账号，取消重置"
                        : "自动切号🔄️ 目标账号未勾选参与切号、已移除或没有登录记录，取消本次切号");
                return;
            }
            String loginId = resolveLoginId(target, hostMap);
            boolean sameAccount = target.getUid().equals(currentUid);
            // 立即/定时/指定账号都是新的运行起点：取消轮次等待和待执行定时。
            // 必须放在切换前清，否则 onAccountRunStarted 会把等待原样恢复（表现为切了一个又回到等待）
            awaitingResume = false;
            pendingSwitchUid = null;
            resumeAt = 0;
            setHoldEnteredAt(0L, currentUid);
            scheduledSwitchAt = 0;
            clearRoundWait();
            Log.switchVerify("自动切号🔄️ " + reason + ": " + label(currentUid) + " -> " + label(target));
            paused = true;
            stoppedTasks = true;
            currentHost.pause();
            // 同一账号重置：直接重新初始化，不再等待任务结束（等太久会取消重置）
            if (!sameAccount && !waitForTasksFinished()) {
                Log.switchVerify("自动切号🔄️ 当前账号任务尚未全部结束，取消重置，稍后重试");
                return;
            }
            if (sameAccount) {
                // 让 onAccountRunStarted 恢复到刚刚写入的新起点，而不是重启前的旧起点
                saveRunStart(target.getUid(), System.currentTimeMillis());
            } else {
                if (!AlipayAccountSwitchBridge.switchTo(target.getUid(), loginId)) {
                    logSwitchRejected(target.getUid());
                    return;
                }
                if (!waitForAccount(target.getUid())) {
                    Log.switchVerify("自动切号🔄️ 等待账号切换超时");
                    return;
                }
                clearSwitchFailure(target.getUid());
            }
            setHoldEnteredAt(0L, target.getUid());
            paused = false;
            completed = currentHost.initialize(target.getUid(), true);
            if (completed) {
                Log.switchVerify("自动切号🔄️ "
                        + (StringUtil.isEmpty(requestedUid) ? "已从第一个账号开始执行: " : "已切到指定账号并开始执行: ")
                        + label(target));
            } else {
                Log.switchVerify("自动切号🔄️ 重置后加载账号失败");
            }
        } catch (Throwable t) {
            Log.printStackTrace(TAG + "#" + reason + "失败", t);
        } finally {
            if (!completed && stoppedTasks) {
                paused = false;
                try {
                    currentHost.resume();
                } catch (Throwable ignored) {
                }
            }
            switching = false;
            resetInProgress = false;
            if (stopAfterSwitch) {
                stopAfterSwitch = false;
                enterRoundWaitForStop();
            } else if (resetAfterSwitch) {
                resetAfterSwitch = false;
                String nextTarget = resetTargetUid;
                resetTargetUid = null;
                requestResetToAccount(StringUtil.isEmpty(nextTarget) ? "立即切号" : "切到指定账号", host, nextTarget);
            }
        }
    }

    /**
     * 判断是否有「切换账号定时执行」时间点落在上一次检查到现在之间。
     * 命中后记录该时间点，避免同一天同一时间重复触发；进程刚启动时只记录起点，不补触发历史时间点。
     */
    private static boolean checkScheduleTrigger(AccountSwitchConfig.Snapshot config, long now) {
        long previous = lastScheduleCheckAt;
        lastScheduleCheckAt = now;
        List<String> times = config.getAccountSwitchScheduleTimes();
        Log.debug("SCHED_DBG entry now=" + now + " prev=" + previous
                + " times=" + times + " enabled=" + config.isAccountSwitchEnabled());
        if (times.isEmpty() || previous <= 0 || now <= previous) {
            Log.debug("SCHED_DBG skip base empty=" + times.isEmpty()
                    + " prev<=0=" + (previous <= 0) + " now<=prev=" + (now <= previous));
            return false;
        }
        long todayStart = TimeUtil.getToday().getTimeInMillis();
        if (todayStart != scheduleDayStart) {
            scheduleDayStart = todayStart;
            firedSchedulePoints.clear();
            Log.debug("SCHED_DBG day reset todayStart=" + todayStart);
        }
        for (String time : times) {
            Calendar calendar = TimeUtil.getCalendarByTimeStr(now, time);
            if (calendar == null) {
                Log.debug("SCHED_DBG calendar null time=" + time);
                continue;
            }
            long scheduledAt = calendar.getTimeInMillis();
            if (scheduledAt <= previous || scheduledAt > now) {
                Log.debug("SCHED_DBG skip time=" + time + " at=" + scheduledAt
                        + " reason=" + (scheduledAt <= previous ? "at<=prev" : "at>now"));
                continue;
            }
            if (firedSchedulePoints.add(todayStart + "|" + time)) {
                int planInterval = config.intervalForScheduleTime(time);
                Log.switchVerify("自动切号🔄️ 定时点 " + time + " 到点"
                        + (planInterval >= 0
                        ? "，本轮切号间隔改用 " + planInterval + " 分钟（该时间点专属）"
                        : "，本轮沿用默认切号间隔"));
                Log.debug("SCHED_DBG HIT time=" + time + " at=" + scheduledAt);
                return true;
            }
            Log.debug("SCHED_DBG already fired time=" + time);
        }
        return false;
    }

    /** 当前生效的切号间隔：按「现在所处定时时段」现算，进程重启也不丢。 */
    public static int effectiveIntervalMinutes(AccountSwitchConfig.Snapshot config) {
        if (config == null) {
            return 0;
        }
        String time = latestFiredScheduleTime(config);
        if (time != null) {
            int planInterval = config.intervalForScheduleTime(time);
            if (planInterval >= 0) {
                return planInterval;
            }
        }
        return config.getAccountSwitchIntervalMinutes();
    }

    /** 供界面显示：重新读配置后取当前生效间隔。 */
    public static int effectiveIntervalMinutesNow() {
        try {
            return effectiveIntervalMinutes(AccountSwitchConfig.readFresh());
        } catch (Throwable t) {
            return AccountSwitchConfig.getAccountSwitchIntervalMinutes();
        }
    }

    /**
     * 找「今天已到点、且最近」的定时点；今天还没到任何定时点时，沿用昨天最后一个，
     * 这样跨零点也能连续使用上一时段的间隔。
     */
    private static String latestFiredScheduleTime(AccountSwitchConfig.Snapshot config) {
        List<AccountSwitchConfig.SchedulePlan> plans = config.getAccountSwitchSchedulePlans();
        if (plans == null || plans.isEmpty()) {
            return null;
        }
        Calendar now = Calendar.getInstance();
        int nowMinutes = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
        String latest = null;
        int latestMinutes = -1;
        String lastOfDay = null;
        int lastOfDayMinutes = -1;
        for (AccountSwitchConfig.SchedulePlan plan : plans) {
            if (plan == null) {
                continue;
            }
            int minutes = minutesOfDay(plan.getTime());
            if (minutes < 0) {
                continue;
            }
            if (minutes <= nowMinutes && minutes > latestMinutes) {
                latest = plan.getTime();
                latestMinutes = minutes;
            }
            if (minutes > lastOfDayMinutes) {
                lastOfDay = plan.getTime();
                lastOfDayMinutes = minutes;
            }
        }
        return latest != null ? latest : lastOfDay;
    }

    /** 把 HH / HHmm / HHmmss 转成当天第几分钟；非法返回 -1。 */
    private static int minutesOfDay(String time) {
        if (time == null) {
            return -1;
        }
        String t = time.trim();
        if (t.length() == 2) {
            t = t + "00";
        } else if (t.length() == 6) {
            t = t.substring(0, 4);
        }
        if (t.length() != 4) {
            return -1;
        }
        try {
            int hour = Integer.parseInt(t.substring(0, 2));
            int minute = Integer.parseInt(t.substring(2, 4));
            if (hour < 0 || hour > 23 || minute < 0 || minute > 59) {
                return -1;
            }
            return hour * 60 + minute;
        } catch (Throwable t2) {
            return -1;
        }
    }

    /**
     * 切号前确认当前账号的同步/异步任务都已真正结束。
     * 任务线程仍在执行（例如还在偷能量）时返回 false，调用方必须放弃本次切号。
     */
    private static boolean waitForTasksFinished() {
        long deadline = System.currentTimeMillis() + TASK_FINISH_WAIT_MILLIS;
        while (!ModelTask.isAllTaskFinished()) {
            if (System.currentTimeMillis() >= deadline) {
                // 间隔大于 0 表示用户要「到点就切」：最多等 60 秒，到点无条件切。
                // 否则任务判定一旦卡住（如蹲点任务执行完仍被算作未结束），会每轮白等 60 秒且永远切不了。
                if (effectiveIntervalMinutes(AccountSwitchConfig.readFresh()) > 0) {
                    Log.switchVerify("自动切号🔄️ 任务未全部结束，已达 60 秒上限，按设置强制切号");
                    return true;
                }
                return false;
            }
            try {
                Thread.sleep(SWITCH_POLL_INTERVAL_MILLIS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
        return true;
    }

    private static boolean waitForAccount(String targetUid) {
        for (int i = 0; i < SWITCH_POLL_COUNT; i++) {
            try {
                Thread.sleep(SWITCH_POLL_INTERVAL_MILLIS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
            String currentUid = AlipayAccountSwitchBridge.currentUid();
            if (targetUid.equals(currentUid)) {
                return true;
            }
        }
        return false;
    }

    private static String resolveLoginId(AccountSwitchConfig.Account account,
                                         Map<String, AlipayAccountSwitchBridge.HostAccount> hostMap) {
        if (account == null) {
            return null;
        }
        AlipayAccountSwitchBridge.HostAccount hostAccount = hostMap.get(account.getUid());
        if (hostAccount != null && !StringUtil.isEmpty(hostAccount.loginId)) {
            return hostAccount.loginId;
        }
        return account.getLoginId();
    }

    /** 参与切号的账号列表（勾选参与的账号）。 */
    private static List<AccountSwitchConfig.Account> activeAccounts(AccountSwitchConfig.Snapshot config) {
        return config.getSwitchEnabledAccounts();
    }

    private static int indexOf(List<AccountSwitchConfig.Account> accounts, String uid) {
        if (StringUtil.isEmpty(uid)) {
            return -1;
        }
        for (int i = 0; i < accounts.size(); i++) {
            AccountSwitchConfig.Account account = accounts.get(i);
            if (account != null && uid.equals(account.getUid())) {
                return i;
            }
        }
        return -1;
    }

    /** 保持账号之后是否还有可切换的账号（有则说明它不是列表里最后一个，按普通账号处理）。 */
    private static boolean isHoldLastAvailable(List<AccountSwitchConfig.Account> ordered, int holdIndex,
                                               String currentUid,
                                               Map<String, AlipayAccountSwitchBridge.HostAccount> hostMap) {
        for (int i = holdIndex + 1; i < ordered.size(); i++) {
            AccountSwitchConfig.Account account = ordered.get(i);
            if (account == null || StringUtil.isEmpty(account.getUid())
                    || account.getUid().equals(currentUid)) {
                continue;
            }
            if (!StringUtil.isEmpty(resolveLoginId(account, hostMap))) {
                return false;
            }
        }
        return true;
    }

    /** 切号被拒时的日志：1014 说明目标账号凭证失效，需要用户手动登录一次。 */
    private static void logSwitchRejected(String targetUid) {
        boolean needRelogin = AlipayAccountSwitchBridge.isManualLoginRequired();
        if (needRelogin) {
            Log.switchVerify("自动切号🔄️ 支付宝要求重新输入账号密码，请手动登录该账号一次: " + label(targetUid));
        } else {
            Log.switchVerify("自动切号🔄️ 支付宝未受理切号请求: " + label(targetUid));
        }
        recordSwitchFailure(targetUid, needRelogin);
    }

    /** 记录一次切号失败；达到阈值后暂停该账号参与切号，避免每轮都卡在同一个坏账号上。 */
    private static void recordSwitchFailure(String targetUid, boolean needRelogin) {
        if (StringUtil.isEmpty(targetUid)) {
            return;
        }
        ensureSkipStateLoaded();
        int count = switchFailCount.merge(targetUid, 1, Integer::sum);
        int threshold = needRelogin ? SKIP_AFTER_RELOGIN : SKIP_AFTER_FAIL;
        if (count < threshold) {
            return;
        }
        long duration = needRelogin ? SKIP_DURATION_RELOGIN_MILLIS : SKIP_DURATION_FAIL_MILLIS;
        switchSkipUntil.put(targetUid, System.currentTimeMillis() + duration);
        switchSkipReason.put(targetUid, needRelogin ? "relogin" : "failure");
        switchFailCount.remove(targetUid);
        saveSkipState();
        if (needRelogin) {
            Log.switchVerify("自动切号🔄️ 账号 " + label(targetUid)
                    + " 已暂停参与切号 6 小时，请手动登录该账号");
        } else {
            Log.switchVerify("自动切号🔄️ 账号 " + label(targetUid) + " 连续失败 " + count
                    + " 次，暂停参与切号 10 分钟");
        }
    }

    /** 切号成功后清零该账号的失败记录。 */
    private static void clearSwitchFailure(String uid) {
        if (StringUtil.isEmpty(uid)) {
            return;
        }
        boolean countRemoved = switchFailCount.remove(uid) != null;
        boolean skipRemoved = switchSkipUntil.remove(uid) != null;
        switchSkipReason.remove(uid);
        if (countRemoved || skipRemoved) {
            saveSkipState();
        }
    }

    /** 该账号是否处于暂停参与状态；暂停到期自动恢复参与切换。 */
    private static boolean isSwitchSkipped(String uid) {
        if (StringUtil.isEmpty(uid)) {
            return false;
        }
        ensureSkipStateLoaded();
        Long until = switchSkipUntil.get(uid);
        if (until == null) {
            return false;
        }
        if (until > System.currentTimeMillis()) {
            return true;
        }
        switchSkipUntil.remove(uid);
        switchSkipReason.remove(uid);
        switchFailCount.remove(uid);
        saveSkipState();
        Log.switchVerify("自动切号🔄️ 账号 " + label(uid) + " 暂停期已到，重新尝试切换");
        return false;
    }

    /** 首次使用时把落盘的暂停状态读入内存，保证重启后仍然生效。 */
    private static void ensureSkipStateLoaded() {
        if (skipStateLoaded) {
            return;
        }
        synchronized (LOCK) {
            if (skipStateLoaded) {
                return;
            }
            loadSkipState();
            skipStateLoaded = true;
        }
    }

    private static void loadSkipState() {
        try {
            JSONObject skip = readState().optJSONObject("skip");
            if (skip == null) {
                return;
            }
            long now = System.currentTimeMillis();
            for (java.util.Iterator<String> it = skip.keys(); it.hasNext(); ) {
                String uid = it.next();
                Object value = skip.opt(uid);
                if (value instanceof JSONObject) {
                    JSONObject detail = (JSONObject) value;
                    long until = detail.optLong("until", 0L);
                    if (until > now) {
                        switchSkipUntil.put(uid, until);
                        switchSkipReason.put(uid, detail.optString("reason", "failure"));
                    }
                } else {
                    // 兼容 v20948/v20949 的纯时间戳格式
                    long until = skip.optLong(uid, 0L);
                    if (until > now) {
                        switchSkipUntil.put(uid, until);
                        switchSkipReason.put(uid, "failure");
                    }
                }
            }
        } catch (Throwable t) {
            Log.printStackTrace(TAG + "#读取切号暂停状态失败", t);
        }
    }

    private static synchronized void saveSkipState() {
        try {
            JSONObject skip = new JSONObject();
            long now = System.currentTimeMillis();
            for (Map.Entry<String, Long> entry : switchSkipUntil.entrySet()) {
                Long until = entry.getValue();
                if (until != null && until > now) {
                    JSONObject detail = new JSONObject();
                    detail.put("until", until.longValue());
                    String reason = switchSkipReason.get(entry.getKey());
                    detail.put("reason", reason == null ? "failure" : reason);
                    skip.put(entry.getKey(), detail);
                }
            }
            JSONObject root = readState();
            root.put("skip", skip);
            writeState(root);
        } catch (Throwable t) {
            Log.printStackTrace(TAG + "#保存切号暂停状态失败", t);
        }
    }

    /** 失败重试间隔：需要重新登录时拉长间隔，避免无意义地反复尝试。 */
    private static long failedRetryMillis() {
        return AlipayAccountSwitchBridge.isManualLoginRequired()
                ? MANUAL_LOGIN_RETRY_MILLIS : FAILED_RETRY_MILLIS;
    }

    private static boolean isSameAccount(AccountSwitchConfig.Account left,
                                         AccountSwitchConfig.Account right) {
        return left != null && right != null
                && !StringUtil.isEmpty(left.getUid())
                && left.getUid().equals(right.getUid());
    }

    /** 日志统一用登录名(loginId)显示账号，查不到再退回 uid。 */
    private static String label(String uid) {
        if (StringUtil.isEmpty(uid)) {
            return "未知";
        }
        for (AccountSwitchConfig.Account account : AccountSwitchConfig.getAccountSwitchAccounts()) {
            if (account != null && uid.equals(account.getUid())) {
                return account.getNickName();
            }
        }
        return uid;
    }

    private static String label(AccountSwitchConfig.Account account) {
        if (account == null) {
            return "未知";
        }
        String nick = account.getNickName();
        if (!StringUtil.isEmpty(nick)) {
            return nick;
        }
        if (!StringUtil.isEmpty(account.getLoginId())) {
            return account.getLoginId();
        }
        if (!StringUtil.isEmpty(account.getName())) {
            return account.getName();
        }
        return StringUtil.isEmpty(account.getUid()) ? "未知" : account.getUid();
    }

    private static final class DaemonThreadFactory implements ThreadFactory {
        private int index;

        @Override
        public Thread newThread(Runnable runnable) {
            Thread thread = new Thread(runnable, "AccountSwitch-" + (++index));
            thread.setDaemon(true);
            return thread;
        }
    }
}
