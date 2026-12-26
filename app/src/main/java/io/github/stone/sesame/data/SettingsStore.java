package io.github.stone.sesame.data;

import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

import io.github.stone.sesame.data.modelFieldExt.AccountSwitchBooleanModelField;
import io.github.stone.sesame.data.modelFieldExt.AccountSwitchIntervalModelField;
import io.github.stone.sesame.data.modelFieldExt.AccountSwitchListModelField;
import io.github.stone.sesame.data.modelFieldExt.AccountSwitchTimesModelField;
import io.github.stone.sesame.data.modelFieldExt.SelectAndCountModelField;
import io.github.stone.sesame.data.modelFieldExt.SelectModelField;
import io.github.stone.sesame.data.modelFieldExt.StringModelField;
import io.github.stone.sesame.data.modelFieldExt.BooleanModelField;
import io.github.stone.sesame.data.modelFieldExt.ChoiceModelField;
import io.github.stone.sesame.data.modelFieldExt.IntegerModelField;
import io.github.stone.sesame.data.modelFieldExt.ListModelField;
import io.github.stone.sesame.entity.AlipayrpcRequest;
import io.github.stone.sesame.hook.ApplicationHook;
import io.github.stone.sesame.model.task.antForest.AntForestRpcCall;
import io.github.stone.sesame.model.task.protectEcology.ProtectEcology;
import io.github.stone.sesame.util.FileUtil;
import io.github.stone.sesame.util.ListUtil;
import io.github.stone.sesame.util.Log;
import io.github.stone.sesame.util.Status;
import io.github.stone.sesame.util.TimeUtil;
import io.github.stone.sesame.util.*;
import io.github.stone.sesame.util.idMap.*;
import lombok.Getter;

import org.json.JSONException;

/**
 * ST 全局设置（替代原 BaseModel）。
 * 字段值存 settings.json，独立于游戏模块配置。
 */
public final class SettingsStore {

    public static final String FILE_NAME = "settings.json";
    private static final Map<String, String> values = new java.util.concurrent.ConcurrentHashMap<>();

    // ========== 全部 30 个字段（从 BaseModel 搬，含继承的 enable 总开关） ==========
    @Getter public static BooleanModelField enable;
    @Getter public static BooleanModelField stayAwake;
    @Getter public static IntegerModelField.MultiplyIntegerModelField checkInterval;
    @Getter public static ListModelField.ListJoinCommaToStringModelField execAtTimeList;
    @Getter public static ListModelField.ListJoinCommaToStringModelField wakenAtTimeList;
    @Getter public static ListModelField.ListJoinCommaToStringModelField energyTime;
    @Getter public static ChoiceModelField timedTaskModel;
    @Getter public static BooleanModelField timeoutRestart;
    @Getter public static IntegerModelField.MultiplyIntegerModelField waitWhenException;
    @Getter public static IntegerModelField backupConfigDays;
    @Getter public static IntegerModelField backupLogDays;
    @Getter public static BooleanModelField newRpc;
    // v21174 P5-2 抓包拆四个独立开关（原 debugMode 总开关已删除，不再迁移旧值）
    @Getter public static BooleanModelField captureDebugLogEnabled;
    @Getter public static BooleanModelField captureMiniProgramEnabled;
    @Getter public static BooleanModelField captureTraceEnabled;
    @Getter public static BooleanModelField capturePcDebugEnabled;
    @Getter public static AccountSwitchBooleanModelField autoSlideCaptchaEnabled;
    @Getter public static AccountSwitchBooleanModelField unlockAccountLimitEnabled;
    @Getter public static AccountSwitchBooleanModelField accountSwitchEnabled;
    @Getter public static AccountSwitchIntervalModelField accountSwitchIntervalMinutes;
    public static io.github.stone.sesame.data.modelFieldExt.AccountSwitchPauseTimesModelField accountSwitchPauseTimes;
    @Getter public static AccountSwitchIntervalModelField accountSwitchRoundIntervalMinutes;
    @Getter public static AccountSwitchBooleanModelField keepAliveRimetEnabled;
    @Getter public static AccountSwitchIntervalModelField keepAliveIntervalMinutes;
    @Getter public static AccountSwitchListModelField accountSwitchAccounts;
    @Getter public static AccountSwitchTimesModelField accountSwitchScheduleTimes;
    @Getter public static IntegerModelField maxGameTaskSubmitPerDay;
    @Getter public static SelectModelField miniGameTaskDisallowList;
    @Getter public static SelectAndCountModelField rpcRequestList;
    @Getter public static SelectModelField rpcRequestTaskList;
    @Getter public static BooleanModelField batteryPerm;
    @Getter public static BooleanModelField showToast;
    @Getter public static IntegerModelField toastOffsetY;
    @Getter public static BooleanModelField enableOnGoing;
    @Getter public static IntegerModelField logAutoScrollSeconds;
    // v21155 AI 答题（原账号配置模块 AnswerAI 迁到设置页，全应用一份）
    @Getter public static BooleanModelField aiAnswerEnabled;
    @Getter public static ChoiceModelField aiAnswerType;
    @Getter public static StringModelField aiTongyiToken;
    @Getter public static StringModelField aiGeminiToken;
    @Getter public static StringModelField aiTongyiModel;
    @Getter public static StringModelField aiGeminiModel;
    // v21167 P2 网络健壮性（均默认关，观察无副作用后再议默认值）
    @Getter public static BooleanModelField netKeepWifiOnWake;
    @Getter public static BooleanModelField netWakeScreenOnNetworkFail;
    @Getter public static BooleanModelField updateAutoCheck;
    // v21170 P4-3 云端备份（非敏感项；服务器/账号/密码在 config/webdav_auth.json）
    @Getter public static StringModelField webdavDir;
    @Getter public static StringModelField webdavDevice;
    @Getter public static IntegerModelField webdavKeepCount;
    @Getter public static BooleanModelField webdavAutoEnabled;
    @Getter public static StringModelField webdavAutoTime;
    // v21173 P5-1 功能治理：黑名单周期重置（默认关；调度时间存 config/governance_state.json）
    @Getter public static BooleanModelField governanceBlacklistResetEnabled;
    @Getter public static IntegerModelField governanceBlacklistResetDays;

    // ========== TimedTaskModel 常量 ==========
    public interface TimedTaskModel {
        int SYSTEM = 0;
        int PROGRAM = 1;
        String[] nickNames = {"系统计时", "程序计时"};
    }

    private static final Map<String, ModelField<?>> fields = new java.util.LinkedHashMap<>();

    public static Map<String, ModelField<?>> getFields() {
        return fields;
    }

    // ========== 初始化 ==========
    static {
        // BaseModel 继承自 Model 的 enable 字段：20970 名称是“启用模块”，当时由
        // ApplicationHook 在启动时检查。分家时漏掉了它；无旧值时默认 true，避免
        // 升级后行为从“没有总开关”突然变成“总开关关闭”。
        enable = new BooleanModelField("enable", "启用模块", true);
        stayAwake = new BooleanModelField("stayAwake", "保持唤醒", true);
        checkInterval = new IntegerModelField.MultiplyIntegerModelField("checkInterval", "执行间隔(分钟)", 50, 1, 12 * 60, 60_000);
        execAtTimeList = new ListModelField.ListJoinCommaToStringModelField("execAtTimeList", "定时执行(关闭:-1)", ListUtil.newArrayList("065530", "2359", "24"));
        wakenAtTimeList = new ListModelField.ListJoinCommaToStringModelField("wakenAtTimeList", "定时唤醒(关闭:-1)", ListUtil.newArrayList("0650", "2350"));
        energyTime = new ListModelField.ListJoinCommaToStringModelField("energyTime", "只收能量时间(范围)", ListUtil.newArrayList("0700-0731"));
        timedTaskModel = new ChoiceModelField("timedTaskModel", "定时任务模式", TimedTaskModel.SYSTEM, TimedTaskModel.nickNames);
        timeoutRestart = new BooleanModelField("timeoutRestart", "超时重启", true);
        waitWhenException = new IntegerModelField.MultiplyIntegerModelField("waitWhenException", "异常等待时间(分钟)", 60, 0, 24 * 60, 60_000);
        backupConfigDays = new IntegerModelField("backupConfigDays", "按天和修改备份配置保存数(滚动覆盖)", 5);
        backupLogDays = new IntegerModelField("backupLogDays", "保留之前日志天数", 1);
        newRpc = new BooleanModelField("newRpc", "使用新接口(最低支持v10.3.96.8100)", true);
        autoSlideCaptchaEnabled = new AccountSwitchBooleanModelField("autoSlideCaptchaEnabled", "自动验证(滑动和拼图)", true, AccountSwitchBooleanModelField.KIND_SLIDE_CAPTCHA);
        unlockAccountLimitEnabled = new AccountSwitchBooleanModelField("unlockAccountLimitEnabled", "解除登录账号数限制", true, AccountSwitchBooleanModelField.KIND_UNLOCK_ACCOUNT_LIMIT);
        accountSwitchEnabled = new AccountSwitchBooleanModelField("accountSwitchEnabled", "自动切换登录账号", false, AccountSwitchBooleanModelField.KIND_AUTO_SWITCH);
        accountSwitchIntervalMinutes = new AccountSwitchIntervalModelField("accountSwitchIntervalMinutes", "切号间隔(分钟,0任务完成立即切)", AccountSwitchIntervalModelField.KIND_SWITCH);
        accountSwitchRoundIntervalMinutes = new AccountSwitchIntervalModelField("accountSwitchRoundIntervalMinutes", "切号轮次间隔(分钟,0不等待)", AccountSwitchIntervalModelField.KIND_ROUND);
        accountSwitchPauseTimes = new io.github.stone.sesame.data.modelFieldExt.AccountSwitchPauseTimesModelField("accountSwitchPauseTimes", "免切换时段(如 0922-1100 或 12-13，逗号分隔)", new ArrayList<>());
        accountSwitchAccounts = new AccountSwitchListModelField("accountSwitchAccounts", "账号配置列表", new ArrayList<>());
        accountSwitchScheduleTimes = new AccountSwitchTimesModelField("accountSwitchScheduleTimes", "切换账号定时执行(如 0800,2000；也支持 12 这种整点)", new ArrayList<>());
        keepAliveRimetEnabled = new AccountSwitchBooleanModelField("keepAliveRimetEnabled", "保活Rimet", true, AccountSwitchBooleanModelField.KIND_KEEP_ALIVE_RIMET);
        keepAliveIntervalMinutes = new AccountSwitchIntervalModelField("keepAliveIntervalMinutes", "保活检测间隔(分钟)", AccountSwitchIntervalModelField.KIND_KEEP_ALIVE);
        keepAliveIntervalMinutes.setParentCode("keepAliveRimetEnabled");
        captureDebugLogEnabled = new BooleanModelField("capture_debugLogEnabled", "抓包日志", false);
        captureMiniProgramEnabled = new BooleanModelField("capture_miniProgramEnabled", "小程序/小游戏抓包", false);
        captureTraceEnabled = new BooleanModelField("capture_traceEnabled", "原始报文 trace", false);
        capturePcDebugEnabled = new BooleanModelField("capture_pcDebugEnabled", "PC 调试接口", false);
        maxGameTaskSubmitPerDay = new IntegerModelField("maxGameTaskSubmitPerDay", "链接任务单个每日最大执行次数(0仅收集不执行)", 1, 0, 10);
        miniGameTaskDisallowList = new SelectModelField("miniGameTaskDisallowList", "跳转任务 | 不允许执行列表(游戏、第三方)", new LinkedHashSet<>(), MiniGameTaskListMap::getOptions);
        rpcRequestList = new SelectAndCountModelField("rpcRequestList", "RPC请求列表及每日执行数(慎用)", new LinkedHashMap<>(), AlipayrpcRequest::getList, "请填写每日执行次数");
        rpcRequestTaskList = new SelectModelField("rpcRequestTaskList", "RPC可选任务列表(长按列表中的项仅移除用，内容需打开rpcResquest.json文件配置)", new LinkedHashSet<>(), AlipayrpcRequest::getList, "长按删除RPC列表项用");
        batteryPerm = new BooleanModelField("batteryPerm", "为支付宝申请后台运行权限", true);
        logAutoScrollSeconds = new IntegerModelField("logAutoScrollSeconds", "记录刷新滚动间隔(秒,0不滚动)", 5, 0, 86400);
        showToast = new BooleanModelField("showToast", "气泡提示", true);
        toastOffsetY = new IntegerModelField("toastOffsetY", "气泡纵向偏移", 0);
        enableOnGoing = new BooleanModelField("enableOnGoing", "开启状态栏禁删", false);
        aiAnswerEnabled = new BooleanModelField("aiAnswerEnabled", "开启 AI 答题", true);
        aiAnswerType = new ChoiceModelField("aiAnswerType", "AI 类型",
                io.github.stone.sesame.model.normal.answerAI.AnswerAI.AIType.TONGYI,
                io.github.stone.sesame.model.normal.answerAI.AnswerAI.AIType.nickNames);
        aiTongyiToken = new StringModelField("aiTongyiToken", "通义千问 | 设置令牌", "");
        aiGeminiToken = new StringModelField("aiGeminiToken", "GeminiAI | 设置令牌", "");
        aiTongyiModel = new StringModelField("aiTongyiModel", "通义千问 | 模型", "qwen-flash");
        aiGeminiModel = new StringModelField("aiGeminiModel", "GeminiAI | 模型", "gemini-1.5-flash");
        netKeepWifiOnWake = new BooleanModelField("net_keepWifiOnWake", "定时唤醒时保持 WiFi", false);
        netWakeScreenOnNetworkFail = new BooleanModelField("net_wakeScreenOnNetworkFail", "网络失败时点亮屏幕", false);
        updateAutoCheck = new BooleanModelField("update_autoCheck", "自动检查更新", false);
        webdavDir = new StringModelField("webdav_dir", "云端目录", "SesameST");
        webdavDevice = new StringModelField("webdav_device", "设备名", android.os.Build.MODEL == null ? "device" : android.os.Build.MODEL);
        webdavKeepCount = new IntegerModelField("webdav_keepCount", "云端保留份数", 10, 1, 99);
        webdavAutoEnabled = new BooleanModelField("webdav_autoEnabled", "每日自动上传", false);
        webdavAutoTime = new StringModelField("webdav_autoTime", "每日上传时间点", "2330");
        governanceBlacklistResetEnabled = new BooleanModelField("governance_blacklistResetEnabled", "黑名单周期重置", false);
        governanceBlacklistResetDays = new IntegerModelField("governance_blacklistResetDays", "清理周期(天)", 7, 1, 30);

        // 从 settings.json 加载值
        load();

        // 填 fields Map（SettingsPage 渲染用）
        fields.put("enable", enable);
        fields.put("stayAwake", stayAwake);
        fields.put("checkInterval", checkInterval);
        fields.put("execAtTimeList", execAtTimeList);
        fields.put("wakenAtTimeList", wakenAtTimeList);
        fields.put("energyTime", energyTime);
        fields.put("timedTaskModel", timedTaskModel);
        fields.put("timeoutRestart", timeoutRestart);
        fields.put("waitWhenException", waitWhenException);
        fields.put("backupConfigDays", backupConfigDays);
        fields.put("backupLogDays", backupLogDays);
        fields.put("newRpc", newRpc);
        fields.put("autoSlideCaptchaEnabled", autoSlideCaptchaEnabled);
        fields.put("unlockAccountLimitEnabled", unlockAccountLimitEnabled);
        fields.put("accountSwitchEnabled", accountSwitchEnabled);
        fields.put("accountSwitchIntervalMinutes", accountSwitchIntervalMinutes);
        fields.put("accountSwitchPauseTimes", accountSwitchPauseTimes);
        fields.put("accountSwitchRoundIntervalMinutes", accountSwitchRoundIntervalMinutes);
        fields.put("accountSwitchAccounts", accountSwitchAccounts);
        fields.put("accountSwitchScheduleTimes", accountSwitchScheduleTimes);
        fields.put("keepAliveRimetEnabled", keepAliveRimetEnabled);
        fields.put("keepAliveIntervalMinutes", keepAliveIntervalMinutes);
        fields.put("capture_debugLogEnabled", captureDebugLogEnabled);
        fields.put("capture_miniProgramEnabled", captureMiniProgramEnabled);
        fields.put("capture_traceEnabled", captureTraceEnabled);
        fields.put("capture_pcDebugEnabled", capturePcDebugEnabled);
        fields.put("maxGameTaskSubmitPerDay", maxGameTaskSubmitPerDay);
        fields.put("miniGameTaskDisallowList", miniGameTaskDisallowList);
        fields.put("rpcRequestList", rpcRequestList);
        fields.put("rpcRequestTaskList", rpcRequestTaskList);
        fields.put("batteryPerm", batteryPerm);
        fields.put("logAutoScrollSeconds", logAutoScrollSeconds);
        fields.put("showToast", showToast);
        fields.put("toastOffsetY", toastOffsetY);
        fields.put("enableOnGoing", enableOnGoing);
        fields.put("aiAnswerEnabled", aiAnswerEnabled);
        fields.put("aiAnswerType", aiAnswerType);
        fields.put("aiTongyiToken", aiTongyiToken);
        fields.put("aiGeminiToken", aiGeminiToken);
        fields.put("aiTongyiModel", aiTongyiModel);
        fields.put("aiGeminiModel", aiGeminiModel);
        fields.put("net_keepWifiOnWake", netKeepWifiOnWake);
        fields.put("net_wakeScreenOnNetworkFail", netWakeScreenOnNetworkFail);
        fields.put("update_autoCheck", updateAutoCheck);
        fields.put("webdav_dir", webdavDir);
        fields.put("webdav_device", webdavDevice);
        fields.put("webdav_keepCount", webdavKeepCount);
        fields.put("webdav_autoEnabled", webdavAutoEnabled);
        fields.put("webdav_autoTime", webdavAutoTime);
        fields.put("governance_blacklistResetEnabled", governanceBlacklistResetEnabled);
        fields.put("governance_blacklistResetDays", governanceBlacklistResetDays);
    }

    // ========== settings.json 读写 ==========
    public static File getFile() {
        return new File(FileUtil.CONFIG_DIRECTORY_FILE, FILE_NAME);
    }

    public static synchronized void load() {
        values.clear();
        File file = getFile();
        boolean loadedFromSettings = false;
        if (file.exists()) {
            loadedFromSettings = true;
            try (InputStreamReader reader = new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8)) {
                StringBuilder sb = new StringBuilder();
                char[] buf = new char[8192];
                int n;
                while ((n = reader.read(buf)) > 0) {
                    sb.append(buf, 0, n);
                }
                JSONObject root = new JSONObject(sb.toString());
                JSONObject map = root.optJSONObject("values");
                if (map != null) {
                    for (java.util.Iterator<String> it = map.keys(); it.hasNext(); ) {
                        String k = it.next();
                        // 切号/登录保护公共字段以 config_common.json 为准；
                        // 旧版误存到 settings.json 的副本不再采信。
                        if (!isAccountSwitchForwarder(k)) {
                            values.put(k, String.valueOf(map.opt(k)));
                        }
                    }
                }
            } catch (Exception ignored) {
            }
        }
        // 老用户迁移：settings.json 不存在，或存在但缺键时，从 global_config.json 读
        // BaseModel|xxx 补缺，不覆盖 settings.json 已有值（手机可能早已生成 settings.json，
        // 不能只在文件不存在时才迁移）。
        try {
            Map<String, String> global = GlobalConfig.read();
            if (global != null && !global.isEmpty()) {
                for (Map.Entry<String, String> e : global.entrySet()) {
                    String fullKey = e.getKey();
                    if (fullKey.startsWith("BaseModel|")) {
                        String code = fullKey.substring("BaseModel|".length());
                        if (!isAccountSwitchForwarder(code) && !values.containsKey(code)) {
                            values.put(code, e.getValue());
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        // AI 答题设置缺键时补默认值（v21158：去掉旧 AnswerAI 迁移与残键清理，v21155 已完成）
        if (ensureAiDefaults()) {
            try {
                write();
            } catch (Throwable ignored) {
            }
        }
        // 把磁盘值应用到各字段
        if (enable != null && values.containsKey("enable")) enable.setConfigValue(values.get("enable"));
        if (stayAwake != null && values.containsKey("stayAwake")) stayAwake.setConfigValue(values.get("stayAwake"));
        if (checkInterval != null && values.containsKey("checkInterval")) checkInterval.setConfigValue(values.get("checkInterval"));
        if (execAtTimeList != null && values.containsKey("execAtTimeList")) execAtTimeList.setConfigValue(values.get("execAtTimeList"));
        if (wakenAtTimeList != null && values.containsKey("wakenAtTimeList")) wakenAtTimeList.setConfigValue(values.get("wakenAtTimeList"));
        if (energyTime != null && values.containsKey("energyTime")) energyTime.setConfigValue(values.get("energyTime"));
        if (timedTaskModel != null && values.containsKey("timedTaskModel")) timedTaskModel.setConfigValue(values.get("timedTaskModel"));
        if (timeoutRestart != null && values.containsKey("timeoutRestart")) timeoutRestart.setConfigValue(values.get("timeoutRestart"));
        if (waitWhenException != null && values.containsKey("waitWhenException")) waitWhenException.setConfigValue(values.get("waitWhenException"));
        if (backupConfigDays != null && values.containsKey("backupConfigDays")) backupConfigDays.setConfigValue(values.get("backupConfigDays"));
        if (backupLogDays != null && values.containsKey("backupLogDays")) backupLogDays.setConfigValue(values.get("backupLogDays"));
        if (newRpc != null && values.containsKey("newRpc")) newRpc.setConfigValue(values.get("newRpc"));
        if (captureDebugLogEnabled != null && values.containsKey("capture_debugLogEnabled")) captureDebugLogEnabled.setConfigValue(values.get("capture_debugLogEnabled"));
        if (captureMiniProgramEnabled != null && values.containsKey("capture_miniProgramEnabled")) captureMiniProgramEnabled.setConfigValue(values.get("capture_miniProgramEnabled"));
        if (captureTraceEnabled != null && values.containsKey("capture_traceEnabled")) captureTraceEnabled.setConfigValue(values.get("capture_traceEnabled"));
        if (capturePcDebugEnabled != null && values.containsKey("capture_pcDebugEnabled")) capturePcDebugEnabled.setConfigValue(values.get("capture_pcDebugEnabled"));
        if (maxGameTaskSubmitPerDay != null && values.containsKey("maxGameTaskSubmitPerDay")) maxGameTaskSubmitPerDay.setConfigValue(values.get("maxGameTaskSubmitPerDay"));
        if (miniGameTaskDisallowList != null && values.containsKey("miniGameTaskDisallowList")) miniGameTaskDisallowList.setConfigValue(values.get("miniGameTaskDisallowList"));
        if (rpcRequestList != null && values.containsKey("rpcRequestList")) rpcRequestList.setConfigValue(values.get("rpcRequestList"));
        if (rpcRequestTaskList != null && values.containsKey("rpcRequestTaskList")) rpcRequestTaskList.setConfigValue(values.get("rpcRequestTaskList"));
        if (batteryPerm != null && values.containsKey("batteryPerm")) batteryPerm.setConfigValue(values.get("batteryPerm"));
        if (logAutoScrollSeconds != null && values.containsKey("logAutoScrollSeconds")) logAutoScrollSeconds.setConfigValue(values.get("logAutoScrollSeconds"));
        if (showToast != null && values.containsKey("showToast")) showToast.setConfigValue(values.get("showToast"));
        if (toastOffsetY != null && values.containsKey("toastOffsetY")) toastOffsetY.setConfigValue(values.get("toastOffsetY"));
        if (enableOnGoing != null && values.containsKey("enableOnGoing")) enableOnGoing.setConfigValue(values.get("enableOnGoing"));
        if (aiAnswerEnabled != null && values.containsKey("aiAnswerEnabled")) aiAnswerEnabled.setConfigValue(values.get("aiAnswerEnabled"));
        if (aiAnswerType != null && values.containsKey("aiAnswerType")) aiAnswerType.setConfigValue(values.get("aiAnswerType"));
        if (aiTongyiToken != null && values.containsKey("aiTongyiToken")) aiTongyiToken.setConfigValue(values.get("aiTongyiToken"));
        if (aiGeminiToken != null && values.containsKey("aiGeminiToken")) aiGeminiToken.setConfigValue(values.get("aiGeminiToken"));
        if (aiTongyiModel != null && values.containsKey("aiTongyiModel")) aiTongyiModel.setConfigValue(values.get("aiTongyiModel"));
        if (aiGeminiModel != null && values.containsKey("aiGeminiModel")) aiGeminiModel.setConfigValue(values.get("aiGeminiModel"));
        if (netKeepWifiOnWake != null && values.containsKey("net_keepWifiOnWake")) netKeepWifiOnWake.setConfigValue(values.get("net_keepWifiOnWake"));
        if (netWakeScreenOnNetworkFail != null && values.containsKey("net_wakeScreenOnNetworkFail")) netWakeScreenOnNetworkFail.setConfigValue(values.get("net_wakeScreenOnNetworkFail"));
        if (updateAutoCheck != null && values.containsKey("update_autoCheck")) updateAutoCheck.setConfigValue(values.get("update_autoCheck"));
        if (webdavDir != null && values.containsKey("webdav_dir")) webdavDir.setConfigValue(values.get("webdav_dir"));
        if (webdavDevice != null && values.containsKey("webdav_device")) webdavDevice.setConfigValue(values.get("webdav_device"));
        if (webdavKeepCount != null && values.containsKey("webdav_keepCount")) webdavKeepCount.setConfigValue(values.get("webdav_keepCount"));
        if (webdavAutoEnabled != null && values.containsKey("webdav_autoEnabled")) webdavAutoEnabled.setConfigValue(values.get("webdav_autoEnabled"));
        if (webdavAutoTime != null && values.containsKey("webdav_autoTime")) webdavAutoTime.setConfigValue(values.get("webdav_autoTime"));
        if (governanceBlacklistResetEnabled != null && values.containsKey("governance_blacklistResetEnabled")) governanceBlacklistResetEnabled.setConfigValue(values.get("governance_blacklistResetEnabled"));
        if (governanceBlacklistResetDays != null && values.containsKey("governance_blacklistResetDays")) governanceBlacklistResetDays.setConfigValue(values.get("governance_blacklistResetDays"));
    }

    /** AI 答题设置缺键时补默认值；返回是否需要写盘（v21158） */
    private static boolean ensureAiDefaults() {
        boolean changed = false;
        if (!values.containsKey("aiAnswerEnabled")) {
            values.put("aiAnswerEnabled", "true");
            changed = true;
        }
        if (!values.containsKey("aiAnswerType")) {
            values.put("aiAnswerType", "0");
            changed = true;
        }
        if (!values.containsKey("aiTongyiToken")) {
            values.put("aiTongyiToken", "");
            changed = true;
        }
        if (!values.containsKey("aiGeminiToken")) {
            values.put("aiGeminiToken", "");
            changed = true;
        }
        if (!values.containsKey("aiTongyiModel")) {
            values.put("aiTongyiModel", "qwen-flash");
            changed = true;
        }
        if (!values.containsKey("aiGeminiModel")) {
            values.put("aiGeminiModel", "gemini-1.5-flash");
            changed = true;
        }
        return changed;
    }

    public static synchronized void put(String fieldCode, String value) {
        // 这些字段的正式存储是 config_common.json（AccountSwitchConfig），
        // 绝不能把副本写入 settings.json，否则下次启动会把旧副本写回公共配置。
        if (isAccountSwitchForwarder(fieldCode)) {
            return;
        }
        String old = values.get(fieldCode);
        values.put(fieldCode, value);
        write();
        // 基础配置的每次真实改动都留痕
        if (!java.util.Objects.equals(old, value) && !isAccountSwitchForwarder(fieldCode)) {
            Log.system("基础配置|" + baseFieldName(fieldCode) + ":" + old + "→" + value);
        }
    }

    public static synchronized String get(String fieldCode) {
        if (values.isEmpty()) load();
        return values.get(fieldCode);
    }

    // ========== v21173 P5-1 黑名单周期重置：宿主直读 + 调度状态 ==========

    /**
     * 直接读磁盘 settings.json 里的布尔设置（宿主进程静态字段可能是启动时的旧值，不能信）。
     * 不调用 put/write，避免宿主用旧内存覆盖设置页刚写入的其他设置。
     */
    public static boolean readGovernanceBlacklistResetEnabledFresh() {
        try {
            File file = getFile();
            if (!file.exists()) {
                return false;
            }
            String text = FileUtil.readFromFile(file);
            if (StringUtil.isEmpty(text)) {
                return false;
            }
            JSONObject map = new JSONObject(text).optJSONObject("values");
            if (map == null) {
                return false;
            }
            Object v = map.opt("governance_blacklistResetEnabled");
            if (v instanceof Boolean) {
                return (Boolean) v;
            }
            return v != null && "true".equalsIgnoreCase(String.valueOf(v).trim());
        } catch (Throwable t) {
            return false;
        }
    }

    /** 直接读磁盘 settings.json 里的清理周期天数，限制 1~30，异常/缺省返回 7。 */
    public static int readGovernanceBlacklistResetDaysFresh() {
        try {
            File file = getFile();
            if (!file.exists()) {
                return 7;
            }
            String text = FileUtil.readFromFile(file);
            if (StringUtil.isEmpty(text)) {
                return 7;
            }
            JSONObject map = new JSONObject(text).optJSONObject("values");
            if (map == null || !map.has("governance_blacklistResetDays")) {
                return 7;
            }
            int days = Integer.parseInt(String.valueOf(map.opt("governance_blacklistResetDays")).trim());
            return Math.max(1, Math.min(30, days));
        } catch (Throwable t) {
            return 7;
        }
    }

    private static final String GOVERNANCE_STATE_FILE = "governance_state.json";

    private static File getGovernanceStateFile() {
        return new File(FileUtil.CONFIG_DIRECTORY_FILE, GOVERNANCE_STATE_FILE);
    }

    /** 读取下次到期清理时间戳（毫秒）；0=尚未排期 */
    public static synchronized long readBlacklistResetNextAt() {
        try {
            File file = getGovernanceStateFile();
            if (!file.exists()) {
                return 0L;
            }
            String text = FileUtil.readFromFile(file);
            if (StringUtil.isEmpty(text)) {
                return 0L;
            }
            return new JSONObject(text).optLong("blacklistResetNextAt", 0L);
        } catch (Throwable t) {
            return 0L;
        }
    }

    /** 读取排期时的周期天数快照；0=未记录 */
    public static synchronized int readBlacklistResetDaysState() {
        try {
            File file = getGovernanceStateFile();
            if (!file.exists()) {
                return 0;
            }
            String text = FileUtil.readFromFile(file);
            if (StringUtil.isEmpty(text)) {
                return 0;
            }
            return new JSONObject(text).optInt("blacklistResetDays", 0);
        } catch (Throwable t) {
            return 0;
        }
    }

    public static synchronized void writeBlacklistResetState(long nextAt, int days) {
        try {
            JSONObject root = new JSONObject();
            root.put("blacklistResetNextAt", nextAt);
            root.put("blacklistResetDays", days);
            FileUtil.write2File(root.toString(2), getGovernanceStateFile());
        } catch (Throwable t) {
            Log.printStackTrace(t);
        }
    }

    /** 清掉排期（开关关闭时调用）：写 0/0，避免重新打开后沿用旧到期时间立即清空 */
    public static synchronized void clearBlacklistResetState() {
        writeBlacklistResetState(0L, 0);
    }

    public static synchronized void write() {
        try {
            JSONObject root = new JSONObject();
            JSONObject map = new JSONObject();
            for (Map.Entry<String, String> e : values.entrySet()) {
                map.put(e.getKey(), e.getValue());
            }
            root.put("version", 1);
            root.put("values", map);
            File file = getFile();
            file.getParentFile().mkdirs();
            try (OutputStreamWriter writer = new OutputStreamWriter(new FileOutputStream(file), StandardCharsets.UTF_8)) {
                writer.write(root.toString(2));
            }
        } catch (Exception e) {
            Log.printStackTrace(e);
        }
    }

    // ========== 日志辅助 ==========

    /** 切号类字段的真身在 config_common.json，写入留痕由 AccountSwitchConfig 负责，这里不重复记。 */
    private static boolean isAccountSwitchForwarder(String fieldCode) {
        return fieldCode != null && (fieldCode.startsWith("accountSwitch")
                || "autoSlideCaptchaEnabled".equals(fieldCode)
                || "unlockAccountLimitEnabled".equals(fieldCode)
                || "keepAliveRimetEnabled".equals(fieldCode)
                || "keepAliveIntervalMinutes".equals(fieldCode));
    }

    private static String baseFieldName(String fieldCode) {
        try {
            ModelField<?> f = fields.get(fieldCode);
            if (f != null && f.getName() != null && !f.getName().isEmpty()) {
                return f.getName();
            }
        } catch (Throwable ignored) {
        }
        return fieldCode;
    }

    // ========== 静态方法（从 BaseModel 搬） ==========
    public static boolean isMiniGameTaskDisallowed(String taskTitle, String listTitle) {
        return isMiniGameTaskDisallowed(taskTitle, "", listTitle);
    }

    public static boolean isMiniGameTaskDisallowed(String taskTitle, String desc, String listTitle) {
        Set<String> value = miniGameTaskDisallowList.getValue();
        if (value == null) {
            return false;
        }
        return value.contains(MiniGameTaskListMap.key(MiniGameTaskListMap.name(taskTitle, desc), listTitle)) || value.contains(MiniGameTaskListMap.key(taskTitle, listTitle));
    }

    public static void initData() {
        new Thread(() -> {
            try {
                TimeUtil.sleep(5000);
                ProtectEcology.initForest();
                ProtectEcology.initOcean();
            } catch (Exception e) {
                Log.printStackTrace(e);
            }
        }).start();
    }

    public static void destroyData() {
        try {
            TreeIdMap.clear();
            ReserveIdMap.clear();
            AnimalIdMap.clear();
            MarathonIdMap.clear();
            NewAncientTreeIdMap.clear();
            BeachIdMap.clear();
            PlantSceneIdMap.clear();
            ForestHuntIdMap.clear();
            MemberCreditSesameTaskListMap.clear();
            AntForestVitalityTaskListMap.clear();
            AntForestHuntTaskListMap.clear();
            AntFarmDoFarmTaskListMap.clear();
            AntFarmDrawMachineTaskListMap.clear();
            AntFarmChickenChefTaskListMap.clear();
            AntDodoTaskListMap.clear();
            AntOceanAntiepTaskListMap.clear();
            AntOceanFishBlackListMap.clear();
            AntOrchardTaskListMap.clear();
            AntOrchardDrawTaskListMap.clear();
            GoldenBeansTaskListMap.clear();
            GoldenBeansMallItemMap.clear();
            WelfareFundTaskListMap.clear();
            GoldTicketTaskListMap.clear();
            MonopolyTaskListMap.clear();
            AntStallTaskListMap.clear();
            AntSportsTaskListMap.clear();
            AntMemberTaskListMap.clear();
        } catch (Exception e) {
            Log.printStackTrace(e);
        }
    }

    public static void initRpcRequest() {
        rpcRequestMap.load();
        rpcRequestMap.add("{\"methodName\":\"alipay.antforest.forest.h5.queryMiscInfo\",\"requestData\":[{\"queryBizType\":\"usingProp\",\"source\":\"SELF_HOME\",\"version\":\"20240201\"}]}", "查询森林使用道具(示例)");
        rpcRequestMap.add("{\"methodName\":\"alipay.antforest.forest.h5.updateUserConfig\",\"requestData\":[{\"configMap\":{\"inTeam\":\"Y\"},\"source\":\"chInfo_ch_appcenter__chsub_9patch\"}]}", "切换到组队浇水(示例)");
        rpcRequestMap.add("{\"methodName\":\"alipay.antforest.forest.h5.updateUserConfig\",\"requestData\":[{\"configMap\":{\"inTeam\":\"N\"},\"source\":\"chInfo_ch_appcenter__chsub_9patch\"}]}", "切换到个人主页(示例)");
        rpcRequestMap.save();
    }

    public static void taskRpcRequest() {
        Map<String, Integer> taskRpcList = rpcRequestList.getValue();
        if (taskRpcList == null || taskRpcList.isEmpty()) {
            return;
        }
        rpcRequestMap.load();
        for (Map.Entry<String, Integer> taskRpc : taskRpcList.entrySet()) {
            String taskRpcRequestMethodAndData = taskRpc.getKey();
            Integer taskRpcCount = taskRpc.getValue();
            String taskRpcName = rpcRequestMap.get(taskRpcRequestMethodAndData);
            int taskRpcNameTodayCount = Status.getrpcRequestListToday(taskRpcName);
            if (taskRpcNameTodayCount >= taskRpcCount) {
                continue;
            }
            try {
                Status.rpcRequestListToday(taskRpcName, taskRpcNameTodayCount + 1);
                if (taskRpcRequestMethodAndData == null || taskRpcRequestMethodAndData.isEmpty()) {
                    continue;
                }
                JSONObject taskRpcJo = new JSONObject(taskRpcRequestMethodAndData);
                String methodName = taskRpcJo.getString("methodName");
                String requestData = taskRpcJo.getString("requestData");
                Log.debug("自主调用RPC[" + taskRpcName + "]第" + (taskRpcNameTodayCount + 1) + "[" + taskRpcCount + "]次\n方法：" + methodName + "\n参数：" + requestData);
                String taskRpcResult = ApplicationHook.requestString(methodName, requestData);
                Log.debug("自主调用RPC[" + taskRpcName + "]返回\n数据：" + taskRpcResult);
            } catch (JSONException e) {
                e.printStackTrace();
                Log.debug("JSON解析失败，字符串内容：" + taskRpcRequestMethodAndData);
            }
        }
    }
}
