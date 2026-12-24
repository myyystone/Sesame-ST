package io.github.stone.sesame.data;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import io.github.stone.sesame.util.FileUtil;
import io.github.stone.sesame.util.Log;
import io.github.stone.sesame.util.StringUtil;

/**
 * 所有账号共用的全局配置，统一保存在 config/config_common.json。
 *
 * 该文件不区分账号，模块 App 与支付宝注入进程共用同一份：
 * accountSwitchEnabled                    是否开启自动切换登录账号
 * accountSwitchIntervalMinutes            切号间隔(分钟，0=任务完成立即切)
 * accountSwitchRoundIntervalMinutes       切号轮次间隔(分钟)
 * accountSwitchAccounts                   账号列表，顺序即切号顺序；未勾选(switchEnabled=false)的账号不参与切换
 * accountSwitchFinalAccountUid            切号最终保持账号（一轮结束后切换到该账号等待轮次间隔）
 * accountSwitchScheduleTimes              切换账号定时执行时间点，如 ["0800","2000"]
 * autoSlideCaptchaEnabled                 自动验证(滑动和拼图)
 * unlockAccountLimitEnabled               解除登录账号数限制
 *
 * 任意一项保存时都会把全部配置一起写回，避免多个字段分别落盘互相覆盖。
 */
public final class AccountSwitchConfig {

    public static final String FILE_NAME = "config_common.json";

    /**
     * 单个定时点的切号间隔配置：到 time 时间点触发的那一轮，用 intervalMinutes 代替全局切号间隔。
     * intervalMinutes = 0 沿用既有含义（任务全部完成即切），-1 表示不配置、用默认间隔。
     */
    public static final class SchedulePlan {
        private String time;
        private int intervalMinutes;

        public SchedulePlan(String time, int intervalMinutes) {
            this.time = time == null ? "" : time.trim();
            this.intervalMinutes = intervalMinutes;
        }

        public String getTime() {
            return time;
        }

        public int getIntervalMinutes() {
            return intervalMinutes;
        }

        public SchedulePlan copy() {
            return new SchedulePlan(time, intervalMinutes);
        }
    }

    private static final String TAG = "AccountSwitchConfig";
    private static final int MAX_INTERVAL_MINUTES = 24 * 60;
    /** 后台检查配置文件修改时间的最小间隔，用于跨进程同步配置。 */
    private static final long FILE_POLL_INTERVAL_MILLIS = 1000L;

    private static final Object LOCK = new Object();

    private static volatile Snapshot cache;
    private static volatile long cacheModified = Long.MIN_VALUE;
    private static Thread fileWatcher;

    private AccountSwitchConfig() {
    }

    public static File getFile() {
        return new File(FileUtil.CONFIG_DIRECTORY_FILE, FILE_NAME);
    }

    /** 读取配置：纯内存快照，不做磁盘 IO；文件变化由后台线程刷新。 */
    public static Snapshot read() {
        return ensureLoaded().copy();
    }

    /** 开关类高频读取：直接返回内存快照，不复制账号列表。 */
    private static Snapshot peek() {
        return ensureLoaded();
    }

    /** 绕过缓存读取磁盘最新内容，用于跨进程写入前的读取。 */
    public static Snapshot readFresh() {
        synchronized (LOCK) {
            File file = getFile();
            Snapshot loaded = load(file);
            cache = loaded;
            cacheModified = file.exists() ? file.lastModified() : -1;
            startFileWatcherLocked();
            return loaded.copy();
        }
    }

    /** 首次读取时加载一次配置，之后全部走内存快照。 */
    private static Snapshot ensureLoaded() {
        Snapshot value = cache;
        if (value != null) {
            return value;
        }
        synchronized (LOCK) {
            if (cache == null) {
                File file = getFile();
                cache = load(file);
                cacheModified = file.exists() ? file.lastModified() : -1;
                startFileWatcherLocked();
            }
            return cache;
        }
    }

    /**
     * 启动后台文件监视：配置文件可能被模块 App 进程改写，
     * 这里按修改时间异步刷新内存快照，避免每次读取都在调用线程 stat 文件。
     */
    private static void startFileWatcherLocked() {
        if (fileWatcher != null) {
            return;
        }
        Thread watcher = new Thread(() -> {
            while (!Thread.currentThread().isInterrupted()) {
                try {
                    Thread.sleep(FILE_POLL_INTERVAL_MILLIS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
                try {
                    refreshFromDiskIfChanged();
                } catch (Throwable ignored) {
                    // 单次刷新失败不影响后续轮询
                }
            }
        }, "AccountSwitchConfig-FileWatcher");
        watcher.setDaemon(true);
        fileWatcher = watcher;
        watcher.start();
    }

    private static void refreshFromDiskIfChanged() {
        File file = getFile();
        if (!file.exists()) {
            return;
        }
        // 不用 lastModified 判断：部分机型/媒体卷上 rename 后 mtime 可能是旧值，
        // 导致模块进程永远读到旧快照。这里每次轮询直接按内容重载（文件很小）。
        synchronized (LOCK) {
            long modified = file.lastModified();
            Snapshot loaded = load(file);
            if (modified == cacheModified && loaded.equals(cache)) {
                return;
            }
            cache = loaded;
            cacheModified = modified;
        }
    }

    public static boolean isAccountSwitchEnabled() {
        try {
            return peek().isAccountSwitchEnabled();
        } catch (Throwable t) {
            return false;
        }
    }

    public static int getAccountSwitchIntervalMinutes() {
        return read().getAccountSwitchIntervalMinutes();
    }

    public static int getAccountSwitchRoundIntervalMinutes() {
        return read().getAccountSwitchRoundIntervalMinutes();
    }

    public static boolean isAutoSlideCaptchaEnabled() {
        try {
            return peek().isAutoSlideCaptchaEnabled();
        } catch (Throwable t) {
            return true;
        }
    }

    public static boolean isUnlockAccountLimitEnabled() {
        try {
            return peek().isUnlockAccountLimitEnabled();
        } catch (Throwable t) {
            return true;
        }
    }

    public static List<Account> getAccountSwitchAccounts() {
        return read().getAccountSwitchAccounts();
    }

    /** 参与自动切换的账号（列表中勾选的），顺序即切换顺序。 */
    public static List<Account> getSwitchEnabledAccounts() {
        return read().getSwitchEnabledAccounts();
    }

    public static List<String> getAccountSwitchAccountUids() {
        List<String> uids = new ArrayList<>();
        for (Account account : read().getAccountSwitchAccounts()) {
            uids.add(account.getUid());
        }
        return uids;
    }

    public static synchronized boolean setAccountSwitchEnabled(boolean enabled) {
        Snapshot snapshot = readFresh();
        snapshot.setAccountSwitchEnabled(enabled);
        return write(snapshot);
    }

    public static synchronized boolean setAccountSwitchIntervalMinutes(int minutes) {
        Snapshot snapshot = readFresh();
        snapshot.setAccountSwitchIntervalMinutes(clampMinutes(minutes));
        return write(snapshot);
    }

    public static synchronized boolean setAccountSwitchRoundIntervalMinutes(int minutes) {
        Snapshot snapshot = readFresh();
        snapshot.setAccountSwitchRoundIntervalMinutes(clampMinutes(minutes));
        return write(snapshot);
    }

    public static synchronized boolean setAutoSlideCaptchaEnabled(boolean enabled) {
        Snapshot snapshot = readFresh();
        snapshot.setAutoSlideCaptchaEnabled(enabled);
        return write(snapshot);
    }

    public static synchronized boolean setUnlockAccountLimitEnabled(boolean enabled) {
        Snapshot snapshot = readFresh();
        snapshot.setUnlockAccountLimitEnabled(enabled);
        return write(snapshot);
    }

    public static boolean isKeepAliveRimetEnabled() {
        try {
            return peek().isKeepAliveRimetEnabled();
        } catch (Throwable t) {
            return true;
        }
    }

    public static int getKeepAliveIntervalMinutes() {
        try {
            return peek().getKeepAliveIntervalMinutes();
        } catch (Throwable t) {
            return 15;
        }
    }

    public static synchronized boolean setKeepAliveRimetEnabled(boolean enabled) {
        Snapshot snapshot = readFresh();
        snapshot.setKeepAliveRimetEnabled(enabled);
        boolean ok = write(snapshot);
        // 两侧保活开关统一：支付宝侧开关变化时同步写入钉钉侧配置
        try {
            io.github.stone.sesame.dingtalk.DdAccountSwitchConfig.syncKeepAliveAlipayEnabled(enabled);
        } catch (Throwable ignored) {
        }
        return ok;
    }

    /** 仅同步保活开关到配置文件（供钉钉侧开关联动，避免与 setKeepAliveRimetEnabled 递归）。 */
    public static synchronized boolean syncKeepAliveRimetEnabled(boolean enabled) {
        Snapshot snapshot = readFresh();
        if (snapshot.isKeepAliveRimetEnabled() == enabled) {
            return true;
        }
        snapshot.setKeepAliveRimetEnabled(enabled);
        return write(snapshot);
    }

    public static synchronized boolean setKeepAliveIntervalMinutes(int minutes) {
        Snapshot snapshot = readFresh();
        snapshot.setKeepAliveIntervalMinutes(minutes);
        return write(snapshot);
    }

    public static String getAccountSwitchFinalAccountUid() {
        try {
            return read().getAccountSwitchFinalAccountUid();
        } catch (Throwable t) {
            return "";
        }
    }

    public static synchronized boolean setAccountSwitchFinalAccountUid(String uid) {
        Snapshot snapshot = readFresh();
        snapshot.setAccountSwitchFinalAccountUid(uid);
        return write(snapshot);
    }

    public static List<String> getAccountSwitchScheduleTimes() {
        return read().getAccountSwitchScheduleTimes();
    }

    /** 定时点 + 专属切号间隔表（按时间升序）。 */
    public static List<SchedulePlan> getAccountSwitchSchedulePlans() {
        try {
            return readFresh().getAccountSwitchSchedulePlans();
        } catch (Throwable t) {
            return new ArrayList<>();
        }
    }

    public static synchronized boolean setAccountSwitchSchedulePlans(List<SchedulePlan> plans) {
        Snapshot snapshot = readFresh();
        snapshot.setAccountSwitchSchedulePlans(plans);
        return write(snapshot);
    }

    public static synchronized boolean setAccountSwitchScheduleTimes(List<String> times) {
        Snapshot snapshot = readFresh();
        snapshot.setAccountSwitchScheduleTimes(normalizeScheduleTimes(times));
        return write(snapshot);
    }

    public static List<String> getAccountSwitchPauseTimes() {
        return read().getAccountSwitchPauseTimes();
    }

    public static synchronized boolean setAccountSwitchPauseTimes(List<String> times) {
        // 与其它 set* 一致：绕过内存缓存读磁盘最新内容，避免旧快照覆盖刚改的其它字段
        Snapshot snapshot = readFresh();
        snapshot.setAccountSwitchPauseTimes(times);
        return write(snapshot);
    }

    /** 按传入顺序整体替换账号列表（界面上下移动后保存）。 */
    public static synchronized boolean setAccountSwitchAccounts(List<Account> accounts) {
        Snapshot snapshot = readFresh();
        snapshot.setAccountSwitchAccounts(normalize(accounts));
        return write(snapshot);
    }

    public static List<Account> getAccountSwitchRemovedAccounts() {
        return read().getAccountSwitchRemovedAccounts();
    }

    public static synchronized boolean setAccountSwitchRemovedAccounts(List<Account> accounts) {
        Snapshot snapshot = readFresh();
        snapshot.setAccountSwitchRemovedAccounts(normalize(accounts));
        return write(snapshot);
    }

    /**
     * 把支付宝当前有登录状态的账号合并进配置：
     * 已有账号保持原位置和勾选状态，新账号追加到末尾；
     * 支付宝里已删除（无登录状态）的账号同步从配置中移除。
     */
    public static synchronized boolean mergeHostAccounts(List<Account> hostAccounts) {
        if (hostAccounts == null || hostAccounts.isEmpty()) {
            return false;
        }
        Set<String> hostUids = new LinkedHashSet<>();
        LinkedHashMap<String, Account> hostByUid = new LinkedHashMap<>();
        for (Account host : hostAccounts) {
            if (host != null && isValidUid(host.getUid())) {
                hostUids.add(host.getUid());
                hostByUid.put(host.getUid(), host);
            }
        }
        if (hostUids.isEmpty()) {
            // 读取结果异常时不做清理，避免把配置误删
            return false;
        }
        Snapshot snapshot = readFresh();
        LinkedHashMap<String, Account> merged = new LinkedHashMap<>();
        List<Account> removed = new ArrayList<>();
        for (Account old : snapshot.getAccountSwitchRemovedAccounts()) {
            if (old != null && isValidUid(old.getUid())) {
                removed.add(old);
            }
        }
        boolean changed = false;

        // 1. 主列表：支付宝账号列表里没有的，移入“已移除”，不直接删除
        for (Account account : snapshot.getAccountSwitchAccounts()) {
            if (account == null || !isValidUid(account.getUid())) {
                continue;
            }
            if (!hostUids.contains(account.getUid())) {
                Account removedAccount = account.copy();
                removedAccount.setMissing(true);
                upsertRemoved(removed, removedAccount);
                changed = true;
            } else {
                merged.put(account.getUid(), account);
            }
        }

        // 1.5 已存在账号：用支付宝侧最新信息补登录ID、名称、昵称
        for (Account host : hostAccounts) {
            if (host == null || !isValidUid(host.getUid())) {
                continue;
            }
            Account existing = merged.get(host.getUid());
            if (existing == null) {
                continue;
            }
            if (!StringUtil.isEmpty(host.getLoginId())
                    && !host.getLoginId().equals(existing.getLoginId())) {
                existing.setLoginId(host.getLoginId());
                changed = true;
            }
            if (!StringUtil.isEmpty(host.getName())
                    && !host.getName().equals(existing.getName())) {
                existing.setName(host.getName());
                changed = true;
            }
            if (!StringUtil.isEmpty(host.getNickNameRaw())
                    && !host.getNickNameRaw().equals(existing.getNickNameRaw())) {
                existing.setNickName(host.getNickNameRaw());
                changed = true;
            }
        }

        // 2. 已移除列表：重新出现在支付宝账号列表里的，自动恢复到主列表末尾；
        //    一直不出现的，保留在已移除并标记 missing，不自动清除
        List<Account> keepRemoved = new ArrayList<>();
        for (Account removedAccount : removed) {
            String uid = removedAccount.getUid();
            if (hostUids.contains(uid)) {
                if (removedAccount.isMissing()) {
                    Account restored = merged.get(uid);
                    if (restored == null) {
                        restored = removedAccount.copy();
                        restored.setMissing(false);
                        Account host = hostByUid.get(uid);
                        if (host != null) {
                            restored.setLoginId(host.getLoginId());
                            restored.setName(host.getName());
                            restored.setNickName(host.getNickNameRaw());
                        }
                        merged.put(uid, restored);
                    }
                    changed = true;
                } else {
                    keepRemoved.add(removedAccount);
                }
            } else {
                if (!removedAccount.isMissing()) {
                    removedAccount.setMissing(true);
                    changed = true;
                }
                keepRemoved.add(removedAccount);
            }
        }

        // 3. 支付宝账号列表里新出现、主列表和已移除都没有的，追加到末尾
        for (Account host : hostAccounts) {
            if (host == null || !isValidUid(host.getUid())) {
                continue;
            }
            String uid = host.getUid();
            if (merged.containsKey(uid) || containsRemoved(keepRemoved, uid)) {
                continue;
            }
            Account added = host.copy();
            added.setSwitchEnabled(true);
            added.setMissing(false);
            merged.put(uid, added);
            changed = true;
        }

        // 常态保持账号被删除时清空，避免配置指向不存在的账号
        if (!StringUtil.isEmpty(snapshot.getAccountSwitchFinalAccountUid())
                && !merged.containsKey(snapshot.getAccountSwitchFinalAccountUid())) {
            snapshot.setAccountSwitchFinalAccountUid("");
            changed = true;
        }
        if (!changed) {
            return true;
        }
        snapshot.setAccountSwitchAccounts(new ArrayList<>(merged.values()));
        snapshot.setAccountSwitchRemovedAccounts(keepRemoved);
        return write(snapshot);
    }

    private static void upsertRemoved(List<Account> removed, Account account) {
        for (int i = 0; i < removed.size(); i++) {
            if (removed.get(i).getUid() != null && removed.get(i).getUid().equals(account.getUid())) {
                removed.set(i, account);
                return;
            }
        }
        removed.add(account);
    }

    private static boolean containsRemoved(List<Account> removed, String uid) {
        for (Account account : removed) {
            if (account.getUid() != null && account.getUid().equals(uid)) {
                return true;
            }
        }
        return false;
    }

    private static Snapshot load(File file) {
        Snapshot snapshot = new Snapshot();
        if (file == null || !file.exists() || !file.isFile()) {
            // 文件不存在：先按空列表处理，支付宝登录账号由调度器在后台线程补全，
            // 避免在主线程/持锁状态下反射调用支付宝服务导致宿主卡死。
            return snapshot;
        }
        String text = FileUtil.readFromFile(file);
        if (StringUtil.isEmpty(text)) {
            return snapshot;
        }
        try {
            JSONObject json = new JSONObject(text);
            snapshot.setAccountSwitchEnabled(json.optBoolean("accountSwitchEnabled", false));
            snapshot.setAccountSwitchIntervalMinutes(
                    clampMinutes(json.optInt("accountSwitchIntervalMinutes", 0)));
            snapshot.setAccountSwitchRoundIntervalMinutes(
                    clampMinutes(json.optInt("accountSwitchRoundIntervalMinutes", 0)));
            snapshot.setAutoSlideCaptchaEnabled(json.optBoolean("autoSlideCaptchaEnabled", true));
            snapshot.setUnlockAccountLimitEnabled(json.optBoolean("unlockAccountLimitEnabled", true));
            snapshot.setKeepAliveRimetEnabled(json.optBoolean("keepAliveRimetEnabled",
                    json.optBoolean("keepAliveDingTalkEnabled", true)));
            snapshot.setKeepAliveIntervalMinutes(json.optInt("keepAliveIntervalMinutes", 15));
            snapshot.setAccountSwitchFinalAccountUid(
                    json.optString("accountSwitchFinalAccountUid", ""));
            List<String> scheduleTimes = new ArrayList<>();
            JSONArray scheduleArray = json.optJSONArray("accountSwitchScheduleTimes");
            if (scheduleArray != null) {
                for (int i = 0; i < scheduleArray.length(); i++) {
                    Object item = scheduleArray.opt(i);
                    if (item != null) {
                        scheduleTimes.add(String.valueOf(item));
                    }
                }
            }
            snapshot.setAccountSwitchScheduleTimes(scheduleTimes);
            List<SchedulePlan> schedulePlans = new ArrayList<>();
            JSONArray planArray = json.optJSONArray("accountSwitchSchedulePlans");
            if (planArray != null) {
                for (int i = 0; i < planArray.length(); i++) {
                    JSONObject object = planArray.optJSONObject(i);
                    if (object == null) {
                        continue;
                    }
                    String planTime = object.optString("time", "");
                    if (planTime == null || planTime.trim().isEmpty()) {
                        continue;
                    }
                    schedulePlans.add(new SchedulePlan(planTime,
                            object.optInt("interval", -1)));
                }
            }
            snapshot.setAccountSwitchSchedulePlans(schedulePlans);
            JSONArray array = json.optJSONArray("accountSwitchAccounts");
            List<Account> accounts = new ArrayList<>();
            if (array != null) {
                for (int i = 0; i < array.length(); i++) {
                    Object item = array.opt(i);
                    if (item instanceof JSONObject) {
                        JSONObject object = (JSONObject) item;
                        Account account = new Account(
                                object.optString("uid", null),
                                object.optString("loginId", null),
                                object.optString("name", null),
                                object.optString("nickName", null));
                        // 旧配置没有该字段时默认勾选，保持原有行为
                        account.setSwitchEnabled(object.optBoolean("switchEnabled", true));
                        accounts.add(account);
                    } else if (item != null) {
                        accounts.add(new Account(String.valueOf(item), null, null));
                    }
                }
            }
            snapshot.setAccountSwitchAccounts(normalize(accounts));
            List<String> pauseTimes = new ArrayList<>();
            JSONArray pauseArray = json.optJSONArray("accountSwitchPauseTimes");
            if (pauseArray != null) {
                for (int i = 0; i < pauseArray.length(); i++) {
                    Object item = pauseArray.opt(i);
                    if (item != null) {
                        pauseTimes.add(String.valueOf(item));
                    }
                }
            }
            snapshot.setAccountSwitchPauseTimes(pauseTimes);
            JSONArray removedArray = json.optJSONArray("accountSwitchRemovedAccounts");
            List<Account> removed = new ArrayList<>();
            if (removedArray != null) {
                for (int i = 0; i < removedArray.length(); i++) {
                    Object item = removedArray.opt(i);
                    if (item instanceof JSONObject) {
                        JSONObject object = (JSONObject) item;
                        Account account = new Account(
                                object.optString("uid", null),
                                object.optString("loginId", null),
                                object.optString("name", null),
                                object.optString("nickName", null));
                        account.setSwitchEnabled(object.optBoolean("switchEnabled", false));
                        account.setMissing(object.optBoolean("missing", true));
                        removed.add(account);
                    }
                }
            }
            snapshot.setAccountSwitchRemovedAccounts(normalize(removed));
        } catch (Throwable t) {
            Log.printStackTrace(TAG + "#解析 config_common.json 失败", t);
            snapshot.setAccountSwitchAccounts(new ArrayList<>());
        }
        return snapshot;
    }

    private static boolean write(Snapshot snapshot) {
        try {
            JSONObject json = new JSONObject();
            json.put("accountSwitchEnabled", snapshot.isAccountSwitchEnabled());
            json.put("accountSwitchIntervalMinutes",
                    clampMinutes(snapshot.getAccountSwitchIntervalMinutes()));
            json.put("accountSwitchRoundIntervalMinutes",
                    clampMinutes(snapshot.getAccountSwitchRoundIntervalMinutes()));
            json.put("autoSlideCaptchaEnabled", snapshot.isAutoSlideCaptchaEnabled());
            json.put("unlockAccountLimitEnabled", snapshot.isUnlockAccountLimitEnabled());
            json.put("keepAliveRimetEnabled", snapshot.isKeepAliveRimetEnabled());
            json.put("keepAliveIntervalMinutes", snapshot.getKeepAliveIntervalMinutes());
            json.put("accountSwitchFinalAccountUid",
                    snapshot.getAccountSwitchFinalAccountUid());
            JSONArray scheduleArray = new JSONArray();
            for (String time : snapshot.getAccountSwitchScheduleTimes()) {
                scheduleArray.put(time);
            }
            json.put("accountSwitchScheduleTimes", scheduleArray);
            JSONArray planArrayOut = new JSONArray();
            for (SchedulePlan plan : snapshot.getAccountSwitchSchedulePlans()) {
                if (plan == null || StringUtil.isEmpty(plan.getTime())) {
                    continue;
                }
                JSONObject object = new JSONObject();
                object.put("time", plan.getTime());
                object.put("interval", plan.getIntervalMinutes());
                planArrayOut.put(object);
            }
            json.put("accountSwitchSchedulePlans", planArrayOut);
            JSONArray pauseArrayOut = new JSONArray();
            for (String s : snapshot.getAccountSwitchPauseTimes()) {
                pauseArrayOut.put(s);
            }
            json.put("accountSwitchPauseTimes", pauseArrayOut);
            JSONArray array = new JSONArray();
            for (Account account : snapshot.getAccountSwitchAccounts()) {
                JSONObject object = new JSONObject();
                object.put("uid", account.getUid());
                object.put("switchEnabled", account.isSwitchEnabled());
                if (!StringUtil.isEmpty(account.getLoginId())) {
                    object.put("loginId", account.getLoginId());
                }
                if (!StringUtil.isEmpty(account.getName())) {
                    object.put("name", account.getName());
                }
                if (!StringUtil.isEmpty(account.getNickNameRaw())) {
                    object.put("nickName", account.getNickNameRaw());
                }
                array.put(object);
            }
            json.put("accountSwitchAccounts", array);
            JSONArray removedArrayOut = new JSONArray();
            for (Account account : snapshot.getAccountSwitchRemovedAccounts()) {
                JSONObject object = new JSONObject();
                object.put("uid", account.getUid());
                object.put("missing", account.isMissing());
                if (!StringUtil.isEmpty(account.getLoginId())) {
                    object.put("loginId", account.getLoginId());
                }
                if (!StringUtil.isEmpty(account.getName())) {
                    object.put("name", account.getName());
                }
                if (!StringUtil.isEmpty(account.getNickNameRaw())) {
                    object.put("nickName", account.getNickNameRaw());
                }
                removedArrayOut.put(object);
            }
            json.put("accountSwitchRemovedAccounts", removedArrayOut);
            File file = getFile();
            boolean success = FileUtil.write2File(json.toString(2), file);
            if (success) {
                // 写入后立即更新内存快照，读侧不再需要任何磁盘检查；
                // 与后台文件监视共用 LOCK，避免旧内容覆盖刚写入的快照
                synchronized (LOCK) {
                    logChangesLocked(cache, snapshot);
                    cache = snapshot.copy();
                    cacheModified = file.exists() ? file.lastModified() : -1;
                }
            }
            return success;
        } catch (Throwable t) {
            Log.printStackTrace(TAG + "#保存 config_common.json 失败", t);
            return false;
        }
    }

    /**
     * 切号配置是全局唯一的一份，写入时留痕：
     * 出问题时能直接看出哪个值在什么时候被改成了什么，不用再靠猜。
     */
    private static void logChangesLocked(Snapshot before, Snapshot after) {
        if (after == null) {
            return;
        }
        StringBuilder sb = new StringBuilder();
        if (before == null || before.isAccountSwitchEnabled() != after.isAccountSwitchEnabled()) {
            appendChange(sb, "开关",
                    before == null ? "?" : (before.isAccountSwitchEnabled() ? "开" : "关"),
                    after.isAccountSwitchEnabled() ? "开" : "关");
        }
        if (before == null || before.getAccountSwitchIntervalMinutes() != after.getAccountSwitchIntervalMinutes()) {
            appendChange(sb, "切号间隔",
                    before == null ? "?" : String.valueOf(before.getAccountSwitchIntervalMinutes()),
                    String.valueOf(after.getAccountSwitchIntervalMinutes()));
        }
        if (before == null || before.getAccountSwitchRoundIntervalMinutes() != after.getAccountSwitchRoundIntervalMinutes()) {
            appendChange(sb, "轮次间隔",
                    before == null ? "?" : String.valueOf(before.getAccountSwitchRoundIntervalMinutes()),
                    String.valueOf(after.getAccountSwitchRoundIntervalMinutes()));
        }
        if (before == null || !String.valueOf(before.getAccountSwitchFinalAccountUid())
                .equals(String.valueOf(after.getAccountSwitchFinalAccountUid()))) {
            appendChange(sb, "最终账号",
                    before == null ? "?" : String.valueOf(before.getAccountSwitchFinalAccountUid()),
                    String.valueOf(after.getAccountSwitchFinalAccountUid()));
        }
        if (before == null || before.getAccountSwitchAccounts().size() != after.getAccountSwitchAccounts().size()) {
            appendChange(sb, "账号数",
                    before == null ? "?" : String.valueOf(before.getAccountSwitchAccounts().size()),
                    String.valueOf(after.getAccountSwitchAccounts().size()));
        }
        if (before == null || !String.valueOf(before.getAccountSwitchScheduleTimes())
                .equals(String.valueOf(after.getAccountSwitchScheduleTimes()))) {
            appendChange(sb, "定时执行",
                    before == null ? "?" : String.valueOf(before.getAccountSwitchScheduleTimes()),
                    String.valueOf(after.getAccountSwitchScheduleTimes()));
        }
        if (before == null || !String.valueOf(before.getAccountSwitchPauseTimes())
                .equals(String.valueOf(after.getAccountSwitchPauseTimes()))) {
            appendChange(sb, "免切换",
                    before == null ? "?" : String.valueOf(before.getAccountSwitchPauseTimes()),
                    String.valueOf(after.getAccountSwitchPauseTimes()));
        }
        if (before == null || before.isAutoSlideCaptchaEnabled() != after.isAutoSlideCaptchaEnabled()) {
            appendChange(sb, "自动验证",
                    before == null ? "?" : (before.isAutoSlideCaptchaEnabled() ? "开" : "关"),
                    after.isAutoSlideCaptchaEnabled() ? "开" : "关");
        }
        if (before == null || before.isUnlockAccountLimitEnabled() != after.isUnlockAccountLimitEnabled()) {
            appendChange(sb, "解除限制",
                    before == null ? "?" : (before.isUnlockAccountLimitEnabled() ? "开" : "关"),
                    after.isUnlockAccountLimitEnabled() ? "开" : "关");
        }
        if (sb.length() > 0) {
            Log.system("切号配置|" + sb);
        } else {
            // 值没变也写盘，说明有地方在整份回写；留给记录日志，不刷系统日志
            Log.record(TAG + ", 切号配置写入: 无变化");
        }
    }

    private static void appendChange(StringBuilder sb, String name, String from, String to) {
        if (sb.length() > 0) {
            sb.append(',');
        }
        sb.append(name).append(':').append(from).append('→').append(to);
    }

    /** 过滤非法时间点并去重，保留用户输入顺序。支持 2/4/6 位：HH、HHmm、HHmmss。 */
    private static List<String> normalizeScheduleTimes(List<String> source) {        List<String> result = new ArrayList<>();
        if (source == null) {
            return result;
        }
        for (String item : source) {
            if (item == null) {
                continue;
            }
            String time = item.trim();
            if (!isValidTimeStr(time) || result.contains(time)) {
                continue;
            }
            result.add(time);
        }
        return result;
    }

    /** 单个时间点规范化：合法时统一成 4 位 HHmm，非法返回空串。 */
    static String normalizeScheduleTime(String time) {
        if (time == null) {
            return "";
        }
        String t = time.trim();
        if (!isValidTimeStr(t)) {
            return "";
        }
        if (t.length() == 2) {
            return t + "00";
        }
        if (t.length() == 6) {
            return t.substring(0, 4);
        }
        return t;
    }

    private static boolean isValidTimeStr(String time) {
        int length = time.length();
        if (length != 2 && length != 4 && length != 6) {
            return false;
        }
        for (int i = 0; i < length; i++) {
            if (!Character.isDigit(time.charAt(i))) {
                return false;
            }
        }
        try {
            int hour = Integer.parseInt(time.substring(0, 2));
            int minute = length >= 4 ? Integer.parseInt(time.substring(2, 4)) : 0;
            int second = length == 6 ? Integer.parseInt(time.substring(4, 6)) : 0;
            return hour >= 0 && hour <= 23
                    && minute >= 0 && minute <= 59
                    && second >= 0 && second <= 59;
        } catch (Exception e) {
            return false;
        }
    }

    private static List<Account> normalize(List<Account> source) {
        LinkedHashMap<String, Account> unique = new LinkedHashMap<>();
        if (source != null) {
            for (Account account : source) {
                if (account == null) {
                    continue;
                }
                String uid = account.getUid() == null ? null : account.getUid().trim();
                if (!isValidUid(uid) || unique.containsKey(uid)) {
                    continue;
                }
                String loginId = StringUtil.isEmpty(account.getLoginId())
                        ? null : account.getLoginId().trim();
                String name = StringUtil.isEmpty(account.getName())
                        ? null : account.getName().trim();
                String nickName = StringUtil.isEmpty(account.getNickNameRaw())
                        ? null : account.getNickNameRaw().trim();
                Account normalized = new Account(uid, loginId, name, nickName);
                normalized.setSwitchEnabled(account.isSwitchEnabled());
                normalized.setMissing(account.isMissing());
                unique.put(uid, normalized);
            }
        }
        return new ArrayList<>(unique.values());
    }

    private static boolean isValidUid(String uid) {
        if (StringUtil.isEmpty(uid) || uid.length() > 128) {
            return false;
        }
        for (int i = 0; i < uid.length(); i++) {
            char c = uid.charAt(i);
            boolean valid = (c >= '0' && c <= '9')
                    || (c >= 'a' && c <= 'z')
                    || (c >= 'A' && c <= 'Z')
                    || c == '_' || c == '@' || c == '.' || c == '+' || c == ':' || c == '-';
            if (!valid) {
                return false;
            }
        }
        return true;
    }

    private static int clampMinutes(int minutes) {
        if (minutes < 0) {
            return 0;
        }
        return Math.min(minutes, MAX_INTERVAL_MINUTES);
    }

    /** 保活检测间隔最小 1 分钟。 */
    private static int clampKeepAliveMinutes(int minutes) {
        if (minutes < 1) {
            return 1;
        }
        return Math.min(minutes, MAX_INTERVAL_MINUTES);
    }

    public static final class Account {
        private String uid;
        private String loginId;
        private String name;
        private String nickName;
        /** 是否已从支付宝账号列表消失：仅用于“已移除账号”。 */
        private boolean missing;
        /** 是否参与自动切换：列表里勾选的账号才会按顺序切换，未勾选的账号保留但不切换。 */
        private boolean switchEnabled = true;

        public Account() {
        }

        public Account(String uid, String loginId, String name) {
            this(uid, loginId, name, null);
        }

        public Account(String uid, String loginId, String name, String nickName) {
            this.uid = uid;
            this.loginId = loginId;
            this.name = name;
            this.nickName = nickName;
        }

        public String getUid() {
            return uid;
        }

        public void setUid(String uid) {
            this.uid = uid;
        }

        public String getLoginId() {
            return loginId;
        }

        public void setLoginId(String loginId) {
            this.loginId = loginId;
        }

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }

        public boolean isSwitchEnabled() {
            return switchEnabled;
        }

        public void setSwitchEnabled(boolean switchEnabled) {
            this.switchEnabled = switchEnabled;
        }

        public boolean isMissing() {
            return missing;
        }

        public void setMissing(boolean missing) {
            this.missing = missing;
        }

        public String getNickNameRaw() {
            return nickName;
        }

        public void setNickName(String nickName) {
            this.nickName = nickName;
        }

        /** 显示用昵称：优先昵称，退回完整登录ID。 */
        public String getNickName() {
            if (!StringUtil.isEmpty(nickName)) {
                return nickName;
            }
            String n = name;
            if (!StringUtil.isEmpty(n)) {
                int idx = n.indexOf('(');
                if (idx > 0) {
                    n = n.substring(0, idx).trim();
                }
                if (!StringUtil.isEmpty(n) && !n.contains("***")) {
                    return n;
                }
            }
            return StringUtil.isEmpty(loginId) ? StringUtil.isEmpty(name) ? "未知" : name : loginId;
        }

        public Account copy() {
            Account copy = new Account(uid, loginId, name, nickName);
            copy.switchEnabled = switchEnabled;
            copy.missing = missing;
            return copy;
        }
    }

    public static final class Snapshot {
        private boolean accountSwitchEnabled;
        private int accountSwitchIntervalMinutes;
        private int accountSwitchRoundIntervalMinutes;
        private boolean autoSlideCaptchaEnabled = true;
        private boolean unlockAccountLimitEnabled = true;
        private boolean keepAliveRimetEnabled = true;
        private int keepAliveIntervalMinutes = 15;
        private String accountSwitchFinalAccountUid = "";
        private List<String> accountSwitchScheduleTimes = new ArrayList<>();
        private List<SchedulePlan> accountSwitchSchedulePlans = new ArrayList<>();
        private List<String> accountSwitchPauseTimes = new ArrayList<>();
        private List<Account> accountSwitchAccounts = new ArrayList<>();
        private List<Account> accountSwitchRemovedAccounts = new ArrayList<>();

        public boolean isAccountSwitchEnabled() {
            return accountSwitchEnabled;
        }

        public void setAccountSwitchEnabled(boolean accountSwitchEnabled) {
            this.accountSwitchEnabled = accountSwitchEnabled;
        }

        public int getAccountSwitchIntervalMinutes() {
            return accountSwitchIntervalMinutes;
        }

        public void setAccountSwitchIntervalMinutes(int accountSwitchIntervalMinutes) {
            this.accountSwitchIntervalMinutes = clampMinutes(accountSwitchIntervalMinutes);
        }

        public int getAccountSwitchRoundIntervalMinutes() {
            return accountSwitchRoundIntervalMinutes;
        }

        public void setAccountSwitchRoundIntervalMinutes(int accountSwitchRoundIntervalMinutes) {
            this.accountSwitchRoundIntervalMinutes =
                    clampMinutes(accountSwitchRoundIntervalMinutes);
        }

        public boolean isAutoSlideCaptchaEnabled() {
            return autoSlideCaptchaEnabled;
        }

        public void setAutoSlideCaptchaEnabled(boolean autoSlideCaptchaEnabled) {
            this.autoSlideCaptchaEnabled = autoSlideCaptchaEnabled;
        }

        public boolean isUnlockAccountLimitEnabled() {
            return unlockAccountLimitEnabled;
        }

        public void setUnlockAccountLimitEnabled(boolean unlockAccountLimitEnabled) {
            this.unlockAccountLimitEnabled = unlockAccountLimitEnabled;
        }

        public boolean isKeepAliveRimetEnabled() {
            return keepAliveRimetEnabled;
        }

        public void setKeepAliveRimetEnabled(boolean keepAliveRimetEnabled) {
            this.keepAliveRimetEnabled = keepAliveRimetEnabled;
        }

        public int getKeepAliveIntervalMinutes() {
            return keepAliveIntervalMinutes;
        }

        public void setKeepAliveIntervalMinutes(int keepAliveIntervalMinutes) {
            this.keepAliveIntervalMinutes = clampKeepAliveMinutes(keepAliveIntervalMinutes);
        }

        public String getAccountSwitchFinalAccountUid() {
            return accountSwitchFinalAccountUid;
        }

        public void setAccountSwitchFinalAccountUid(String accountSwitchFinalAccountUid) {
            this.accountSwitchFinalAccountUid =
                    accountSwitchFinalAccountUid == null ? "" : accountSwitchFinalAccountUid;
        }

        public List<String> getAccountSwitchScheduleTimes() {
            return accountSwitchScheduleTimes;
        }

        public void setAccountSwitchScheduleTimes(List<String> accountSwitchScheduleTimes) {
            this.accountSwitchScheduleTimes = accountSwitchScheduleTimes == null
                    ? new ArrayList<>() : accountSwitchScheduleTimes;
        }

        public List<SchedulePlan> getAccountSwitchSchedulePlans() {
            return accountSwitchSchedulePlans;
        }

        /** 保存时顺带把时间点列表同步成表里的时间，保证两处永远一致。 */
        public void setAccountSwitchSchedulePlans(List<SchedulePlan> plans) {
            List<SchedulePlan> normalized = new ArrayList<>();
            List<String> times = new ArrayList<>();
            if (plans != null) {
                for (SchedulePlan plan : plans) {
                    if (plan == null || StringUtil.isEmpty(plan.getTime())) {
                        continue;
                    }
                    String time = normalizeScheduleTime(plan.getTime());
                    if (time.isEmpty() || times.contains(time)) {
                        continue;
                    }
                    normalized.add(new SchedulePlan(time, plan.getIntervalMinutes()));
                    times.add(time);
                }
            }
            java.util.Collections.sort(normalized, (a, b) -> a.getTime().compareTo(b.getTime()));
            java.util.Collections.sort(times);
            this.accountSwitchSchedulePlans = normalized;
            this.accountSwitchScheduleTimes = times;
        }

        /** 指定时间点的专属间隔；没配置返回 -1（表示用全局切号间隔）。 */
        public int intervalForScheduleTime(String time) {
            if (time == null || time.trim().isEmpty()) {
                return -1;
            }
            String target = normalizeScheduleTime(time);
            for (SchedulePlan plan : accountSwitchSchedulePlans) {
                if (plan != null && target.equals(plan.getTime())) {
                    return plan.getIntervalMinutes();
                }
            }
            return -1;
        }

        public List<String> getAccountSwitchPauseTimes() {
            return accountSwitchPauseTimes;
        }

        public void setAccountSwitchPauseTimes(List<String> accountSwitchPauseTimes) {
            this.accountSwitchPauseTimes = accountSwitchPauseTimes == null
                    ? new ArrayList<>() : accountSwitchPauseTimes;
        }

        public List<Account> getAccountSwitchAccounts() {
            return accountSwitchAccounts;
        }

        /** 参与自动切换的账号（勾选的），保持列表中的先后顺序。 */
        public List<Account> getSwitchEnabledAccounts() {
            List<Account> result = new ArrayList<>();
            for (Account account : accountSwitchAccounts) {
                if (account != null && account.isSwitchEnabled()) {
                    result.add(account);
                }
            }
            return result;
        }

        public void setAccountSwitchAccounts(List<Account> accountSwitchAccounts) {
            this.accountSwitchAccounts =
                    accountSwitchAccounts == null ? new ArrayList<>() : accountSwitchAccounts;
        }

        public List<Account> getAccountSwitchRemovedAccounts() {
            return accountSwitchRemovedAccounts;
        }

        public void setAccountSwitchRemovedAccounts(List<Account> accountSwitchRemovedAccounts) {
            this.accountSwitchRemovedAccounts = accountSwitchRemovedAccounts == null
                    ? new ArrayList<>() : accountSwitchRemovedAccounts;
        }

        public Snapshot copy() {
            Snapshot copy = new Snapshot();
            copy.accountSwitchEnabled = accountSwitchEnabled;
            copy.accountSwitchIntervalMinutes = accountSwitchIntervalMinutes;
            copy.accountSwitchRoundIntervalMinutes = accountSwitchRoundIntervalMinutes;
            copy.autoSlideCaptchaEnabled = autoSlideCaptchaEnabled;
            copy.unlockAccountLimitEnabled = unlockAccountLimitEnabled;
            copy.keepAliveRimetEnabled = keepAliveRimetEnabled;
            copy.keepAliveIntervalMinutes = keepAliveIntervalMinutes;
            copy.accountSwitchFinalAccountUid = accountSwitchFinalAccountUid;
            copy.accountSwitchScheduleTimes = new ArrayList<>(accountSwitchScheduleTimes);
            copy.accountSwitchSchedulePlans = new ArrayList<>();
            for (SchedulePlan plan : accountSwitchSchedulePlans) {
                if (plan != null) {
                    copy.accountSwitchSchedulePlans.add(plan.copy());
                }
            }
            copy.accountSwitchPauseTimes = new ArrayList<>(accountSwitchPauseTimes);
            List<Account> list = new ArrayList<>();
            for (Account account : accountSwitchAccounts) {
                if (account != null) {
                    list.add(account.copy());
                }
            }
            copy.accountSwitchAccounts = list;
            List<Account> removedList = new ArrayList<>();
            for (Account account : accountSwitchRemovedAccounts) {
                if (account != null) {
                    removedList.add(account.copy());
                }
            }
            copy.accountSwitchRemovedAccounts = removedList;
            return copy;
        }
    }
}
