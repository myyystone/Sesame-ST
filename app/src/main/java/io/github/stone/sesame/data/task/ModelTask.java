package io.github.stone.sesame.data.task;

import static io.github.stone.sesame.data.SettingsStore.taskRpcRequest;

import android.os.Build;

import io.github.stone.sesame.util.FileUtil;
import io.github.stone.sesame.util.FriendFieldFilter;
import io.github.stone.sesame.util.Status;
import io.github.stone.sesame.util.idMap.UserIdMap;
import lombok.Getter;
import io.github.stone.sesame.data.Model;
import io.github.stone.sesame.data.ModelConfig;
import io.github.stone.sesame.data.ModelField;
import io.github.stone.sesame.data.ModelFields;
import io.github.stone.sesame.data.modelFieldExt.BooleanModelField;
import java.util.LinkedHashMap;
import java.util.Set;
import io.github.stone.sesame.data.ModelType;
import io.github.stone.sesame.model.base.TaskCommon;
import io.github.stone.sesame.data.SettingsStore;
import io.github.stone.sesame.util.Log;
import io.github.stone.sesame.util.StringUtil;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

public abstract class ModelTask extends Model {

    private static final Map<ModelTask, Thread> MAIN_TASK_MAP = new ConcurrentHashMap<>();

    /** 本轮任务代次：每次停止全部任务（切号/停止）递增，旧代次线程的请求一律拒绝。 */
    private static final AtomicLong RUN_EPOCH = new AtomicLong(1L);
    private static final ThreadLocal<Long> THREAD_EPOCH = new ThreadLocal<>();
    private static final ThreadLocal<String> THREAD_UID = new ThreadLocal<>();
    private static final Set<Thread> CANCELLED_THREADS = ConcurrentHashMap.newKeySet();

    /** 最近一次“强制执行清标记”的时间，连续多个模块启动时只清一次。 */
    private static volatile long lastForceClearAt = 0L;

    /** v20818：本次执行是否强制（只对当前模块这一次执行有效，跑完即清）。 */
    private static final ThreadLocal<Boolean> CURRENT_RUN_FORCED = new ThreadLocal<>();

    private static final ThreadPoolExecutor MAIN_THREAD_POOL = new ThreadPoolExecutor(getModelArray().length, Integer.MAX_VALUE, 30L, TimeUnit.SECONDS, new SynchronousQueue<>(), new ThreadPoolExecutor.CallerRunsPolicy());

    private final Map<String, ChildModelTask> childTaskMap = new ConcurrentHashMap<>();

    /** v20814：本次执行专用的内存覆盖（字段 → 原值），不写任何配置。 */
    private final Map<ModelField<?>, String> runOverlayOriginals = new LinkedHashMap<>();

    /** v20818：待执行时是否为强制执行（由 startTask 设置，mainRunnable 读取后清除）。 */
    private volatile boolean pendingForceRunFlag = false;

    /** v20821：本次执行发起时的账号 uid；执行前发现已切号则放弃执行，避免写错账号。 */
    private volatile String pendingRunUid = null;

    private ChildTaskExecutor childTaskExecutor;

    @Getter
    private final Runnable mainRunnable = new Runnable() {

        private final ModelTask task = ModelTask.this;

        @Override
        public void run() {
            if (MAIN_TASK_MAP.get(task) != null) {
                return;
            }
            MAIN_TASK_MAP.put(task, Thread.currentThread());
            boolean forced = task.pendingForceRunFlag;
            task.pendingForceRunFlag = false;
            String runUid = task.pendingRunUid;
            task.pendingRunUid = null;
            final long runEpoch = RUN_EPOCH.get();
            THREAD_EPOCH.set(runEpoch);
            THREAD_UID.set(runUid);
            CURRENT_RUN_FORCED.set(forced);
            boolean friendFilterEntered = false;
            // 今日概览（P18-A）：本轮统计上下文
            String statUid = (runUid == null || runUid.isEmpty())
                    ? io.github.stone.sesame.util.idMap.UserIdMap.getCurrentUid() : runUid;
            if (statUid == null) {
                statUid = "";
            }
            final String statModule = task.getName();
            io.github.stone.sesame.util.ModuleStats.Round statRound = null;
            long statStartNs = 0L;
            io.github.stone.sesame.util.TimeUtil.WaitScope statWaitScope = null;
            String statState = io.github.stone.sesame.util.ModuleStats.DONE;
            String statReason = "";
            boolean statStarted = false;
            try {
                // v20821：执行前若账号已切换，放弃本次执行，避免把数据写到别的账号
                String nowUid = io.github.stone.sesame.util.idMap.UserIdMap.getCurrentUid();
                if (runUid != null && nowUid != null && !runUid.equals(nowUid)) {
                    Log.switchVerify("任务放弃执行：账号已切换 [" + task.getName() + "]");
                    return;
                }
                statRound = io.github.stone.sesame.util.ModuleStats.beginRound(statUid, statModule);
                statStarted = true;
                statStartNs = System.nanoTime();
                statWaitScope = io.github.stone.sesame.util.TimeUtil.beginWaitScope();
                Log.resetUnresolved();
                Log.startActionCount();
                FriendFieldFilter.beginTask();
                friendFilterEntered = true;
                task.run();
            } catch (TaskCancelledException e) {
                // 切号/停止时旧任务线程正常退出，不打印错误
                if (statStarted) {
                    statState = io.github.stone.sesame.util.ModuleStats.CANCELLED;
                    statReason = e.getMessage() == null ? "本轮中断" : e.getMessage();
                }
            } catch (Exception e) {
                if (statStarted) {
                    statState = io.github.stone.sesame.util.ModuleStats.FAILED;
                    statReason = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
                }
                Log.printStackTrace(e);
            } finally {
                if (statStarted && statRound != null) {
                    try {
                        long elapsedMs = Math.max(0L, (System.nanoTime() - statStartNs) / 1_000_000L);
                        long waitedMs = io.github.stone.sesame.util.TimeUtil.endWaitScope(statWaitScope);
                        long netMs = Math.max(0L, elapsedMs - waitedMs);
                        int actions = Log.stopActionCount();
                        boolean unresolved = Log.isUnresolved();
                        io.github.stone.sesame.util.ModuleStats.finishRound(statRound,
                                statState, netMs, actions, unresolved, statReason);
                        boolean hasLeft = unresolved
                                || io.github.stone.sesame.util.ModuleStats.hasLeft(statUid, statModule);
                        String costText = io.github.stone.sesame.util.ModuleStats.formatCost(netMs);
                        if (io.github.stone.sesame.util.ModuleStats.CANCELLED.equals(statState)) {
                            Log.record(statModule + "⏹" + statReason + "，本轮提前结束");
                        } else if (io.github.stone.sesame.util.ModuleStats.FAILED.equals(statState)) {
                            Log.record(statModule + "❌本轮失败：" + statReason);
                        } else if (hasLeft) {
                            Log.record(statModule + "⏳还有没处理完的（耗时" + costText + "）");
                        } else if (actions == 0) {
                            Log.record(statModule + "✅本轮无操作（耗时" + costText + "）");
                        } else {
                            Log.record(statModule + "✅本轮完成，耗时" + costText
                                    + (waitedMs >= 1000L
                                    ? "#其中等待" + io.github.stone.sesame.util.ModuleStats.formatCost(waitedMs) + "未计入"
                                    : ""));
                        }
                    } catch (Throwable ignored) {
                    }
                }
                if (friendFilterEntered) {
                    FriendFieldFilter.endTask();
                }
                MAIN_TASK_MAP.remove(task);
                CANCELLED_THREADS.remove(Thread.currentThread());
                THREAD_EPOCH.remove();
                THREAD_UID.remove();
                CURRENT_RUN_FORCED.remove();
                try {
                    task.restoreRunOverlay();
                } catch (Throwable ignored) {
                }
                // 本轮最后一个模块收尾：写一行今日耗时 TOP（翻日志复盘用）
                try {
                    if (statStarted && MAIN_TASK_MAP.isEmpty()) {
                        String line = io.github.stone.sesame.util.ModuleStats.roundSummaryLine(statUid);
                        if (line != null && !line.isEmpty()) {
                            Log.record(line);
                        }
                    }
                } catch (Throwable ignored) {
                }
            }
        }

    };

    public ModelTask() {
    }

    @Override
    public final void prepare() {
        childTaskExecutor = newTimedTaskExecutor();
    }

    public String getId() {
        return toString();
    }

    public ModelType getType() {
        return ModelType.TASK;
    }

    public abstract String getName();

    public abstract ModelFields getFields();

    public abstract Boolean check();

    public Boolean isSync() {
        return false;
    }

    public abstract void run();

    public Boolean hasChildTask(String childId) {
        return childTaskMap.containsKey(childId);
    }

    public ChildModelTask getChildTask(String childId) {
        return childTaskMap.get(childId);
    }

    public Boolean addChildTask(ChildModelTask childTask) {
        String childId = childTask.getId();
        childTask.captureThreadToken();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            return childTask == childTaskMap.compute(childId, (key, value) -> {
                if (value != null) {
                    value.cancel();
                }
                childTask.modelTask = this;
                if (childTaskExecutor.addChildTask(childTask)) {
                    return childTask;
                }
                return null;
            });
        } else {
            synchronized (childTaskMap) {
                ChildModelTask oldTask = childTaskMap.get(childId);
                if (oldTask != null) {
                    oldTask.cancel();
                }
                childTask.modelTask = this;
                if (childTaskExecutor.addChildTask(childTask)) {
                    childTaskMap.put(childId, childTask);
                    return true;
                }
                return false;
            }
        }
    }

    public void removeChildTask(String childId) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            childTaskMap.compute(childId, (key, value) -> {
                if (value != null) {
                    childTaskExecutor.removeChildTask(value);
                }
                return null;
            });
        } else {
            synchronized (childTaskMap) {
                ChildModelTask childTask = childTaskMap.get(childId);
                if (childTask != null) {
                    childTaskExecutor.removeChildTask(childTask);
                }
                childTaskMap.remove(childId);
            }
        }
    }

    public Integer countChildTask() {
        return childTaskMap.size();
    }

    public Boolean startTask() {
        return startTask(false);
    }

    public synchronized Boolean startTask(Boolean force) {
        return startTask(force, null);
    }

    /** v20814：带"本次仅执行项"的执行；onlyCodes 为 null/空 = 走原逻辑。 */
    public synchronized Boolean startTask(Boolean force, Set<String> onlyCodes) {
        if (onlyCodes == null || onlyCodes.isEmpty()) {
            return startTaskInternal(force, null);
        }
        return startTaskInternal(force, onlyCodes);
    }

    /** v20818：本次执行是否强制（只对当前模块本次运行有效，不跨模块/账号）。 */
    public static boolean isCurrentRunForced() {
        Boolean v = CURRENT_RUN_FORCED.get();
        return v != null && v;
    }

    public static long currentEpoch() {
        return RUN_EPOCH.get();
    }

    /**
     * 当前线程是否属于已取消/已切号的旧任务。
     * 没有任务 token 的线程（切号控制器、宿主内部线程等）一律返回 false，不受影响。
     */
    public static boolean isCurrentThreadStale() {
        Thread current = Thread.currentThread();
        if (CANCELLED_THREADS.contains(current)) {
            return true;
        }
        Long epoch = THREAD_EPOCH.get();
        if (epoch == null) {
            return false;
        }
        if (epoch.longValue() != RUN_EPOCH.get()) {
            return true;
        }
        String uid = THREAD_UID.get();
        if (uid != null && !uid.isEmpty()) {
            String nowUid = UserIdMap.getCurrentUid();
            if (nowUid != null && !nowUid.isEmpty() && !uid.equals(nowUid)) {
                return true;
            }
        }
        return false;
    }

    /** 任务线程里的检查点：已取消/已切号时立刻退出。 */
    public static void checkCancelled() {
        if (isCurrentThreadStale()) {
            throw new TaskCancelledException();
        }
    }

    /**
     * P11-B · 把当前轮次与账号身份包进任务：子线程执行时恢复身份，过期/切号则直接跳过。
     * 新建的线程默认没有 THREAD_EPOCH/THREAD_UID，直接发请求会脱离本轮任务管理，
     * 因此多线路收能量等场景必须通过本方法包装后再提交到线程池。
     */
    public static Runnable wrapWithCurrentToken(Runnable runnable) {
        final Long epoch = THREAD_EPOCH.get();
        final String uid = THREAD_UID.get();
        return () -> {
            Long prevEpoch = THREAD_EPOCH.get();
            String prevUid = THREAD_UID.get();
            if (epoch != null) {
                if (epoch.longValue() != RUN_EPOCH.get()) {
                    return;
                }
                THREAD_EPOCH.set(epoch);
                THREAD_UID.set(uid);
            }
            try {
                runnable.run();
            } finally {
                if (prevEpoch != null) {
                    THREAD_EPOCH.set(prevEpoch);
                } else {
                    THREAD_EPOCH.remove();
                }
                if (prevUid != null) {
                    THREAD_UID.set(prevUid);
                } else {
                    THREAD_UID.remove();
                }
            }
        };
    }

    /** v20819：模块配置指纹（排除纯文本展示字段），用于判断"设置有没有改过"。 */
    private static String computeConfigHash(String modelCode) {
        try {
            io.github.stone.sesame.data.ModelConfig mc = getModelConfigMap().get(modelCode);
            if (mc == null) {
                return "";
            }
            java.util.TreeMap<String, String> values = new java.util.TreeMap<>();
            for (ModelField<?> f : mc.getFields().values()) {
                if (f == null || f.getCode() == null) continue;
                String type = f.getType();
                if ("TEXT".equals(type) || "READ_TEXT".equals(type) || "URL_TEXT".equals(type)) continue;
                values.put(f.getCode(), String.valueOf(f.getConfigValue()));
            }
            StringBuilder sb = new StringBuilder();
            for (Map.Entry<String, String> e : values.entrySet()) {
                sb.append(e.getKey()).append('=').append(e.getValue()).append('\n');
            }
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(sb.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte b : digest) {
                hex.append(String.format("%02x", b));
            }
            return hex.toString();
        } catch (Throwable t) {
            return "";
        }
    }

    private synchronized Boolean startTaskInternal(Boolean force, Set<String> onlyCodes) {
        if (Boolean.TRUE.equals(force)) {
            // 强制执行：只清当前模块自己的“今日已执行”标记，其他模块不受影响
            Status.clearFlagsForForceRun(getClass().getSimpleName());
        }
        if (MAIN_TASK_MAP.containsKey(this)) {
            if (!force) {
                return false;
            }
            stopTask();
            if (MAIN_TASK_MAP.containsKey(this)) {
                // 上一个任务线程还没真正退出，不能重复启动同一个任务
                return false;
            }
        }
        try {
            if (isEnable() && check()) {
                if (onlyCodes != null && !onlyCodes.isEmpty()) {
                    applyRunOverlay(onlyCodes);
                    try {
                        Log.i("v20814 本次仅执行 " + onlyCodes.size() + " 项（配置不改）");
                    } catch (Throwable ignored) {
                    }
                }
                // v20819：配置指纹变化 → 本次自动按强制处理一次（清本模块今日标记，不写配置）
                try {
                    String model = getClass().getSimpleName();
                    String hash = computeConfigHash(model);
                    String lastHash = io.github.stone.sesame.util.Status.getModuleConfigHash(model);
                    if (!hash.isEmpty() && lastHash != null && !lastHash.isEmpty() && !lastHash.equals(hash)) {
                        io.github.stone.sesame.util.Status.clearFlagsForForceRun(model);
                        pendingForceRunFlag = true;
                        Log.record("配置已变更[" + getName() + "]→本次按新配置强制执行一次");
                    }
                    if (!hash.isEmpty()) {
                        io.github.stone.sesame.util.Status.setModuleConfigHash(model, hash);
                    }
                } catch (Throwable ignored) {
                }
                if (Boolean.TRUE.equals(force)) {
                    pendingForceRunFlag = true;
                }
                pendingRunUid = io.github.stone.sesame.util.idMap.UserIdMap.getCurrentUid();
                if (isSync()) {
                    mainRunnable.run();
                } else {
                    MAIN_THREAD_POOL.execute(mainRunnable);
                }
                return true;
            }
        } catch (Exception e) {
            Log.printStackTrace(e);
        }
        restoreRunOverlay();
        return false;
    }

    /** 把"没勾选的顶层开关"在内存里临时关掉（只对本次执行生效）。 */
    private synchronized void applyRunOverlay(Set<String> onlyCodes) {
        restoreRunOverlay();
        try {
            ModelConfig mc = getModelConfigMap().get(getClass().getSimpleName());
            if (mc == null) {
                return;
            }
            // S5：本次只勾选了某些字段的子字段时，不把它的父字段临时关掉（避免从属项被总闸门控挡死）
            Set<String> selectedParentCodes = java.util.Collections.newSetFromMap(new ConcurrentHashMap<String, Boolean>());
            for (ModelField<?> f : mc.getFields().values()) {
                if (f == null) {
                    continue;
                }
                String c = f.getCode();
                String p = f.getParentCode();
                if (c != null && p != null && !p.isEmpty() && onlyCodes.contains(c)) {
                    selectedParentCodes.add(p);
                }
            }
            for (ModelField<?> field : mc.getFields().values()) {
                if (field == null) {
                    continue;
                }
                String code = field.getCode();
                if (code == null || code.isEmpty() || "enable".equals(code)) {
                    continue;
                }
                String parent = field.getParentCode();
                if (parent != null && !parent.isEmpty()) {
                    continue;
                }
                if (io.github.stone.sesame.data.FieldActions.isSetting(getClass().getSimpleName(), code)) {
                    continue;
                }
                if (onlyCodes.contains(code)) {
                    continue;
                }
                if (selectedParentCodes.contains(code)) {
                    continue;
                }
                if (field instanceof BooleanModelField) {
                    Boolean v = ((BooleanModelField) field).getValue();
                    if (!Boolean.TRUE.equals(v)) {
                        continue;
                    }
                    runOverlayOriginals.put(field, field.getConfigValue());
                    field.setConfigValue("false");
                } else if (field instanceof io.github.stone.sesame.data.modelFieldExt.ChoiceModelField) {
                    int disabled = io.github.stone.sesame.data.FieldActions.disabledValue(getClass().getSimpleName(), code);
                    if (disabled < 0) {
                        continue;
                    }
                    Integer v = ((io.github.stone.sesame.data.modelFieldExt.ChoiceModelField) field).getValue();
                    if (v != null && v == disabled) {
                        continue;
                    }
                    runOverlayOriginals.put(field, field.getConfigValue());
                    field.setConfigValue(String.valueOf(disabled));
                }
            }
        } catch (Throwable t) {
            Log.printStackTrace(t);
        }
    }

    private synchronized void restoreRunOverlay() {
        if (runOverlayOriginals.isEmpty()) {
            return;
        }
        for (Map.Entry<ModelField<?>, String> e : runOverlayOriginals.entrySet()) {
            try {
                e.getKey().setConfigValue(e.getValue());
            } catch (Throwable ignored) {
            }
        }
        runOverlayOriginals.clear();
    }

    public synchronized void stopTask() {
        for (ChildModelTask childModelTask : childTaskMap.values()) {
            try {
                childModelTask.cancel();
            } catch (Exception e) {
                Log.printStackTrace(e);
            }
        }
        if (childTaskExecutor != null) {
            childTaskExecutor.clearAllChildTask();
        }
        childTaskMap.clear();
        MAIN_THREAD_POOL.remove(mainRunnable);
        // 主任务线程可能无法立即中断（例如同步任务正在偷能量），此时不能把它从登记表摘除，
        // 否则 isAllTaskFinished() 会误判任务已结束，导致切号在任务执行中途发生。
        // 线程真正退出时会在 mainRunnable 的 finally 中自行移除。
        Thread runningThread = MAIN_TASK_MAP.get(this);
        if (runningThread != null && runningThread.isAlive()) {
            if (runningThread != Thread.currentThread()) {
                // 标记并中断旧任务线程，让它从 sleep/循环里尽快退出
                CANCELLED_THREADS.add(runningThread);
                runningThread.interrupt();
            }
        } else {
            MAIN_TASK_MAP.remove(this);
        }
    }

    public static void startAllTask() {
        startAllTask(false);
    }

    public static void startAllTask(Boolean force) {
        TaskCommon.resetForestRestrict();
        //自动触发备份配置文件
        if (!Status.hasFlagToday("Config::backup")) {
            FileUtil.backupConfigV2WithRolling(UserIdMap.getCurrentUid());
            Status.flagToday("Config::backup");
        }
        //执行BaseModel中自定义执行请求
        taskRpcRequest();
        for (Model model : getModelArray()) {
            if (model != null) {
                if (ModelType.TASK == model.getType()) {
                    if (((ModelTask) model).startTask(force)) {
                        try {
                            Thread.sleep(750);
                        } catch (InterruptedException e) {
                            Log.printStackTrace(e);
                        }
                    }
                }
            }
        }
    }

    /** 只执行指定模块（ST 移植：设置页“执行”按钮用）。 */
    public static boolean startTask(String modelCode, Boolean force) {
        try {
            for (Model model : getModelArray()) {
                if (model == null || ModelType.TASK != model.getType()) {
                    continue;
                }
                if (modelCode.equals(model.getClass().getSimpleName())) {
                    return ((ModelTask) model).startTask(force);
                }
            }
        } catch (Throwable t) {
            Log.printStackTrace(t);
        }
        return false;
    }

    /** v20814：只执行 onlyCodes 里的项（其它顶层开关本次临时关闭，不落盘）。 */
    public static boolean startTask(String modelCode, Boolean force, Set<String> onlyCodes) {
        try {
            for (Model model : getModelArray()) {
                if (model == null || ModelType.TASK != model.getType()) {
                    continue;
                }
                if (modelCode.equals(model.getClass().getSimpleName())) {
                    return ((ModelTask) model).startTask(force, onlyCodes);
                }
            }
        } catch (Throwable t) {
            Log.printStackTrace(t);
        }
        return false;
    }

    public static void stopAllTask() {
        // 先递增代次，旧任务线程之后的 RPC/sleep 一律被拦下，再逐个通知退出
        RUN_EPOCH.incrementAndGet();
        for (Model model : getModelArray()) {
            if (model != null) {
                try {
                    if (ModelType.TASK == model.getType()) {
                        ((ModelTask) model).stopTask();
                    }
                } catch (Exception e) {
                    Log.printStackTrace(e);
                }
            }
        }
    }

    /**
     * 当前账号的普通任务是否全部结束。
     * 未来到点的定时子任务不计入（还没开始执行），
     * 已到点或正在运行的子任务计入。
     */
    public static boolean isAllTaskFinished() {
        if (!MAIN_TASK_MAP.isEmpty()) {
            return false;
        }
        long now = System.currentTimeMillis();
        for (Model model : getModelArray()) {
            if (model == null || ModelType.TASK != model.getType()) {
                continue;
            }
            ModelTask task = (ModelTask) model;
            for (ChildModelTask childTask : task.childTaskMap.values()) {
                if (childTask == null || Boolean.TRUE.equals(childTask.getIsCancel())) {
                    continue;
                }
                Long execTime = childTask.getExecTime();
                if (execTime == null || execTime <= 0 || execTime <= now) {
                    return false;
                }
            }
        }
        return true;
    }

    private ChildTaskExecutor newTimedTaskExecutor() {
        ChildTaskExecutor childTaskExecutor;
        Integer timedTaskModel = SettingsStore.getTimedTaskModel().getValue();
        if (timedTaskModel == SettingsStore.TimedTaskModel.SYSTEM) {
            childTaskExecutor = new SystemChildTaskExecutor();
        } else if (timedTaskModel == SettingsStore.TimedTaskModel.PROGRAM) {
            childTaskExecutor = new ProgramChildTaskExecutor();
        } else {
            throw new RuntimeException("not found childTaskExecutor");
        }
        return childTaskExecutor;
    }

    public static class ChildModelTask implements Runnable {

        @Getter
        private ModelTask modelTask;

        @Getter
        private final String id;

        @Getter
        private final String group;

        private final Runnable runnable;

        @Getter
        private final Long execTime;

        private CancelTask cancelTask;

        @Getter
        private Boolean isCancel = false;

        private Long tokenEpoch;
        private String tokenUid;

        void captureThreadToken() {
            if (tokenEpoch == null) {
                tokenEpoch = THREAD_EPOCH.get();
                tokenUid = THREAD_UID.get();
            }
        }

        public ChildModelTask() {
            this(null, null, () -> {
            }, 0L);
        }

        public ChildModelTask(String id) {
            this(id, null, () -> {
            }, 0L);
        }

        public ChildModelTask(String id, String group) {
            this(id, group, () -> {
            }, 0L);
        }

        protected ChildModelTask(String id, long execTime) {
            this(id, null, null, execTime);
        }


        public ChildModelTask(String id, Runnable runnable) {
            this(id, null, runnable, 0L);
        }

        public ChildModelTask(String id, String group, Runnable runnable) {
            this(id, group, runnable, 0L);
        }

        public ChildModelTask(String id, String group, Runnable runnable, Long execTime) {
            if (StringUtil.isEmpty(id)) {
                id = toString();
            }
            if (StringUtil.isEmpty(group)) {
                group = "DEFAULT";
            }
            if (runnable == null) {
                runnable = setRunnable();
            }
            this.id = id;
            this.group = group;
            this.runnable = runnable;
            this.execTime = execTime;
        }

        public Runnable setRunnable() {
            return null;
        }

        public final void run() {
            Long prevEpoch = THREAD_EPOCH.get();
            String prevUid = THREAD_UID.get();
            if (tokenEpoch != null) {
                if (tokenEpoch.longValue() != RUN_EPOCH.get()) {
                    return;
                }
                THREAD_EPOCH.set(tokenEpoch);
                THREAD_UID.set(tokenUid);
            }
            FriendFieldFilter.beginTask();
            try {
                runnable.run();
            } catch (TaskCancelledException ignored) {
            } finally {
                FriendFieldFilter.endTask();
                if (prevEpoch != null) {
                    THREAD_EPOCH.set(prevEpoch);
                } else {
                    THREAD_EPOCH.remove();
                }
                if (prevUid != null) {
                    THREAD_UID.set(prevUid);
                } else {
                    THREAD_UID.remove();
                }
            }
        }

        protected void setCancelTask(CancelTask cancelTask) {
            this.cancelTask = cancelTask;
        }

        public final void cancel() {
            if (cancelTask != null) {
                try {
                    cancelTask.cancel();
                    isCancel = true;
                } catch (Exception e) {
                    Log.printStackTrace(e);
                }
            }
        }

    }

    public interface CancelTask {

        void cancel();

    }

}
