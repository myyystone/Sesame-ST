package io.github.stone.sesame.model.task.otherTask;

import io.github.stone.sesame.data.ModelFields;
import io.github.stone.sesame.data.ModelGroup;
import io.github.stone.sesame.data.modelFieldExt.BooleanModelField;
import io.github.stone.sesame.data.modelFieldExt.ChoiceModelField;
import io.github.stone.sesame.data.modelFieldExt.EmptyModelField;
import io.github.stone.sesame.data.modelFieldExt.IntegerModelField;
import io.github.stone.sesame.data.modelFieldExt.StringModelField;
import io.github.stone.sesame.data.task.ModelTask;
import io.github.stone.sesame.model.base.TaskCommon;
import io.github.stone.sesame.model.task.antMember.ParcelJourney;
import io.github.stone.sesame.model.task.antMember.YouthPrivilege;
import io.github.stone.sesame.util.Log;
import io.github.stone.sesame.util.TimeUtil;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * 其他任务模块（独立页签，受「开启其他任务」总开关控制）
 */
public class OtherTask extends ModelTask {

    private static final String TAG = OtherTask.class.getSimpleName();

    private BooleanModelField youthPrivilege;
    private BooleanModelField youthPrivilegeSignIn;
    private BooleanModelField youthPrivilegeTask;
    private BooleanModelField youthPrivilegeDraw;
    private BooleanModelField parcelJourney;
    private BooleanModelField haojiaWuyou;

    // ===== love 玩法（2026-12-11 从会员迁入，字段 code 不变以兼容旧配置） =====
    private BooleanModelField dailyCashEnable;
    private BooleanModelField dailyCashCheckIn;
    private BooleanModelField dailyCashReceive;
    private IntegerModelField dailyCashIntervalHours;
    private BooleanModelField dayDaySaveEnable;
    private BooleanModelField dayDaySaveCheckIn;
    private IntegerModelField dayDaySaveIntervalHours;
    private BooleanModelField animalEnable;
    private BooleanModelField animalGuess;
    private BooleanModelField animalGuessBet;
    private IntegerModelField animalGuessBetLimit;
    private ChoiceModelField animalGuessPick;
    private BooleanModelField flowerEnable;
    private BooleanModelField flowerAutoTask;
    private BooleanModelField flowerShareEnable;
    private StringModelField flowerManualToken;
    private StringModelField flowerManualSecret;
    private StringModelField flowerAssistListUrl;
    private StringModelField flowerAssistPushUrl;
    private StringModelField flowerRecordPushUrl;
    private BooleanModelField localThemeEnable;
    private StringModelField localThemeName;

    // ===== 实体红包（2026-12-27 P13，自 love 1.6.9 PromoprodRewards 移植，字段 code 与上游一致） =====
    private IntegerModelField intervalHours;
    private BooleanModelField inspect;
    private BooleanModelField claimCompleted;
    private BooleanModelField dailyLottery;
    private BooleanModelField coinGame;
    private BooleanModelField payAwardTasks;
    private BooleanModelField cookGame;

    @Override
    public String getName() {
        return "其他任务";
    }

    @Override
    public ModelGroup getGroup() {
        return ModelGroup.OTHER;
    }

    @Override
    public ModelFields getFields() {
        ModelFields modelFields = new ModelFields();
        modelFields.addField(youthPrivilege = new BooleanModelField("youthPrivilege", "青春特权", false));
        modelFields.addField(youthPrivilegeSignIn = new BooleanModelField("youthPrivilegeSignIn", "签到青春豆", false, "youthPrivilege"));
        modelFields.addField(youthPrivilegeTask = new BooleanModelField("youthPrivilegeTask", "青春任务", false, "youthPrivilege"));
        modelFields.addField(youthPrivilegeDraw = new BooleanModelField("youthPrivilegeDraw", "青春豆十连抽", false, "youthPrivilege"));
        modelFields.addField(parcelJourney = new BooleanModelField("parcelJourney", "我的快递 | 包裹游历裹粒橙", false));
        modelFields.addField(haojiaWuyou = new BooleanModelField("haojiaWuyou", "好家无忧卡(签到+任务)", false));

        // ===== love 玩法（2026-12-11 从会员迁入） =====
        modelFields.addField(dailyCashEnable = new BooleanModelField("dailyCashEnable", "开启天天赚现金", false));
        modelFields.addField(dailyCashCheckIn = new BooleanModelField("dailyCashCheckIn", "天天赚现金 | 每日签到", false));
        modelFields.addField(dailyCashReceive = new BooleanModelField("dailyCashReceive", "天天赚现金 | 累计满5元领取(每日最多一次)", false));
        modelFields.addField(dailyCashIntervalHours = new IntegerModelField("dailyCashIntervalHours", "天天赚现金 | 查询间隔(小时)", 6, 1, 24));
        modelFields.addField(dayDaySaveEnable = new BooleanModelField("dayDaySaveEnable", "开启稳当当签到", false));
        modelFields.addField(dayDaySaveCheckIn = new BooleanModelField("dayDaySaveCheckIn", "稳当当 | 每日签到", false));
        modelFields.addField(dayDaySaveIntervalHours = new IntegerModelField("dayDaySaveIntervalHours", "稳当当 | 查询间隔(小时)", 6, 1, 24));
        modelFields.addField(animalEnable = new BooleanModelField("animalEnable", "开启动物竞猜(实验)", false));
        modelFields.addField(animalGuess = new BooleanModelField("animalGuess", "动物竞猜 | 自动签到", false));
        modelFields.addField(animalGuessBet = new BooleanModelField("animalGuessBet", "动物竞猜 | 自动下注", false));
        modelFields.addField(animalGuessBetLimit = new IntegerModelField(
                "animalGuessBetLimit", "动物竞猜 | 单期最多注数(0-100)", 1, 0, 100));
        modelFields.addField(animalGuessPick = new ChoiceModelField(
                "animalGuessPick", "动物竞猜 | 押注对象", 0,
                new String[]{"榜首", "固定饿小宝", "随机", "押冷门"}));
        modelFields.addField(flowerEnable = new BooleanModelField("flowerEnable", "开启种花大作战(实验)", false));
        modelFields.addField(flowerAutoTask = new BooleanModelField("flowerAutoTask", "种花大作战 | 自动任务", false));
        modelFields.addField(flowerShareEnable = new BooleanModelField("flowerShareEnable", "种花大作战 | 口令助力", false));
        modelFields.addField(flowerManualToken = new StringModelField("flowerManualToken", "种花大作战 | 手动Token(可选)", ""));
        modelFields.addField(flowerManualSecret = new StringModelField("flowerManualSecret", "种花大作战 | 手动助力口令(可选)", ""));
        modelFields.addField(flowerAssistListUrl = new StringModelField("flowerAssistListUrl", "种花大作战 | 口令池-取列表URL", ""));
        modelFields.addField(flowerAssistPushUrl = new StringModelField("flowerAssistPushUrl", "种花大作战 | 口令池-上传URL", ""));
        modelFields.addField(flowerRecordPushUrl = new StringModelField("flowerRecordPushUrl", "种花大作战 | 口令池-记录URL", ""));

        // ===== 手动任务（2026-12-11 自 love 1.5.39 移植）：点按钮立即执行一次，不弹确认框 =====
        modelFields.addField(new EmptyModelField("manualWhackMole", "手动执行 | 森林打地鼠",
                (ctx) -> sendManual(ctx, "whackMole", "森林打地鼠"), true));
        modelFields.addField(new EmptyModelField("manualEnergyRain", "手动执行 | 能量雨",
                (ctx) -> sendManual(ctx, "energyRain", "能量雨"), true));
        modelFields.addField(new EmptyModelField("manualSendBackAnimal", "手动执行 | 庄园遣返小鸡",
                (ctx) -> sendManual(ctx, "sendBackAnimal", "庄园遣返小鸡"), true));
        modelFields.addField(new EmptyModelField("manualFarmGame", "手动执行 | 庄园游戏改分",
                (ctx) -> sendManual(ctx, "farmGame", "庄园游戏改分"), true));

        modelFields.addField(localThemeEnable = new BooleanModelField("localThemeEnable", "启用本地主题(自定义CSS)", false));
        modelFields.addField(localThemeName = new StringModelField("localThemeName", "本地主题 | 主题目录名(themes/下)", ""));
        localThemeName.setParentCode("localThemeEnable");

        // ===== 实体红包（2026-12-27 P13，自 love 1.6.9 PromoprodRewards 移植） =====
        modelFields.addField(intervalHours = new IntegerModelField("intervalHours", "实体红包 | 查询间隔(小时)", 6, 1, 24));
        modelFields.addField(inspect = new BooleanModelField("inspect", "实体红包 | 查询任务状态", false));
        modelFields.addField(claimCompleted = new BooleanModelField("claimCompleted", "实体红包 | 自动完成可直接发奖任务", false));
        modelFields.addField(dailyLottery = new BooleanModelField("dailyLottery", "实体红包 | 每日抽好礼", false));
        modelFields.addField(coinGame = new BooleanModelField("coinGame", "实体红包 | 每日金币夺宝", false));
        modelFields.addField(payAwardTasks = new BooleanModelField("payAwardTasks", "实体红包 | 做任务得红包", false));
        modelFields.addField(cookGame = new BooleanModelField("cookGame", "实体红包 | 合成美食得红包", false));
        return modelFields;
    }

    @Override
    public Boolean check() {
        if (TaskCommon.IS_ENERGY_TIME) {
            Log.other("任务暂停⏸️其他任务:当前为仅收能量时间");
            return false;
        }
        return true;
    }

    @Override
    public void run() {
        try {
            if (!Boolean.TRUE.equals(isEnable())) {
                return;
            }
            if (Boolean.TRUE.equals(youthPrivilege.getValue())) {
                YouthPrivilege.runTasks(
                        Boolean.TRUE.equals(youthPrivilegeSignIn.getValue()),
                        Boolean.TRUE.equals(youthPrivilegeTask.getValue()),
                        Boolean.TRUE.equals(youthPrivilegeDraw.getValue())
                );
            }
            if (Boolean.TRUE.equals(parcelJourney.getValue())) {
                ParcelJourney.runFromExtension();
            }
            if (Boolean.TRUE.equals(haojiaWuyou.getValue())) {
                runHaoJia();
            }
            // 实体红包（P13，love 1.6.9）：7 个开关任一开启即进入，内部按开关逐项执行
            if (Boolean.TRUE.equals(inspect.getValue()) || Boolean.TRUE.equals(claimCompleted.getValue())
                    || Boolean.TRUE.equals(dailyLottery.getValue()) || Boolean.TRUE.equals(coinGame.getValue())
                    || Boolean.TRUE.equals(payAwardTasks.getValue()) || Boolean.TRUE.equals(cookGame.getValue())) {
                io.github.stone.sesame.model.task.promoprodRewards.PromoprodRewards.runOnce(
                        intervalHours.getValue() == null ? 6 : intervalHours.getValue(),
                        Boolean.TRUE.equals(inspect.getValue()),
                        Boolean.TRUE.equals(claimCompleted.getValue()),
                        Boolean.TRUE.equals(dailyLottery.getValue()),
                        Boolean.TRUE.equals(coinGame.getValue()),
                        Boolean.TRUE.equals(payAwardTasks.getValue()),
                        Boolean.TRUE.equals(cookGame.getValue()));
            }
            runLoveTasks();
            // 本地主题（love 移植，v20804 并入）：只在开启时调用，关闭不再打日志
            if (Boolean.TRUE.equals(localThemeEnable.getValue())) {
                io.github.stone.sesame.model.task.localTheme.LocalThemeRunner.runOnce(
                        true,
                        localThemeName.getValue());
            }
        } catch (Throwable t) {
            Log.printStackTrace(TAG, t);
        }
    }

    /**
     * 好家无忧卡：签到 + 逐个完成任务（自 love 1.6.9 两段式流程移植，2026-12-27 P14）。
     * 签到与任务两段互不影响，各自 try-catch。
     */
    private void runHaoJia() {
        Log.other("好家无忧卡开始执行");
        try {
            runHaoJiaSignIn();
            runHaoJiaTasks();
        } catch (Throwable t) {
            Log.i(TAG, "好家无忧卡执行异常");
            Log.printStackTrace(TAG, t);
        }
    }

    /** 好家缴费金活动页签到（页面当前组件 independent_component_sign_in_03386004） */
    private void runHaoJiaSignIn() {
        try {
            String signRaw = HaoJiaRpcCall.querySignIn();
            if (signRaw == null || signRaw.isEmpty()) {
                Log.other("好家无忧卡：签到查询无响应");
                return;
            }
            JSONObject signResp = new JSONObject(signRaw);
            if (!ok(signResp)) {
                Log.other("好家无忧卡：签到查询未成功" + messageOf(signResp));
                return;
            }
            JSONObject signComponent = findComponent(signResp, "sign_in");
            JSONObject signContent = signComponent == null ? null : signComponent.optJSONObject("content");
            JSONArray signList = findSignList(signContent);
            if (signList == null || signList.length() == 0) {
                Log.other("好家无忧卡：当前无可签到项"
                        + (signComponent == null ? "" : "（isDisplay=" + signComponent.opt("isDisplay") + "）"));
                return;
            }
            int signed = 0;
            int already = 0;
            for (int i = 0; i < signList.length(); i++) {
                JSONObject signItem = signList.optJSONObject(i);
                if (signItem == null) {
                    continue;
                }
                JSONObject templateInfo = signItem.optJSONObject("playSignInTemplateInfo");
                String signCode = templateInfo == null ? "" : templateInfo.optString("code", "");
                if (signCode.isEmpty()) {
                    signCode = signItem.optString("code", "");
                }
                if (signCode.isEmpty()) {
                    signCode = signItem.optString("templateCode", "");
                }
                if (signCode.isEmpty()) {
                    Log.other("好家无忧卡：签到任务缺少 code，跳过");
                    continue;
                }
                if (hasSignedToday(signItem)) {
                    already++;
                    continue;
                }
                JSONObject signResult = parseObject(HaoJiaRpcCall.doSignIn(signCode));
                JSONObject resultComp = findComponent(signResult, "sign_in");
                boolean success = ok(signResult) && (resultComp == null || resultComp.optBoolean("isSuccess", true));
                if (success) {
                    signed++;
                    Log.other("好家无忧卡签到完成");
                } else {
                    Log.other("好家无忧卡签到未成功" + messageOf(resultComp == null ? signResult : resultComp));
                }
                TimeUtil.sleep(800L + (long) (Math.random() * 600));
            }
            if (signed == 0 && already > 0) {
                Log.other("好家无忧卡：今日已签到");
            }
        } catch (Throwable t) {
            Log.other("好家无忧卡签到执行异常: " + t.getClass().getSimpleName());
        }
    }

    /**
     * 扫描好家缴费金活动页任务并自动完成：
     * 每个未完成任务先 apply 领取（拿到 recordNo），再 process 提交完成；
     * 页面上的 userPush/clickJump 逛一逛类任务与 eventPush 任务都会尝试。
     */
    private void runHaoJiaTasks() {
        try {
            JSONObject taskResp = parseObject(HaoJiaRpcCall.queryTaskList());
            if (taskResp == null) {
                Log.other("好家无忧卡：任务列表查询无响应");
                return;
            }
            if (!ok(taskResp)) {
                Log.other("好家无忧卡：任务列表查询未成功" + messageOf(taskResp));
                return;
            }
            JSONObject taskComponent = findComponent(taskResp, "task_reward");
            JSONObject taskContent = taskComponent == null ? null : taskComponent.optJSONObject("content");
            JSONArray tasks = taskContent == null ? null : taskContent.optJSONArray("playTaskOrderInfoList");
            if (tasks == null) {
                Log.other("好家无忧卡：未返回任务列表");
                return;
            }
            int total = 0;
            int userPush = 0;
            int eventPush = 0;
            int actionable = 0;
            int done = 0;
            int escaped = 0;
            int finished = 0;
            for (int i = 0; i < tasks.length(); i++) {
                JSONObject task = tasks.optJSONObject(i);
                if (task == null) {
                    continue;
                }
                total++;
                String name = haoJiaTaskName(task);
                String status = task.optString("taskStatus");
                String code = task.optString("code");
                boolean isEventPush = "eventPush".equals(task.optString("advanceType"));
                String recordNo = task.optString("recordNo", "");
                if ("finish".equals(status) || "rewarded".equals(status)) {
                    finished++;
                    continue;
                }
                if (!"init".equals(status) && !"claim".equals(status) && !"receive".equals(status)) {
                    finished++;
                    continue;
                }
                if (isEventPush) {
                    eventPush++;
                } else {
                    userPush++;
                }
                if (code.isEmpty()) {
                    continue;
                }
                // 服务端对任务提交有频率限制（1 秒 1 个会触发"操作太频繁"），逐个之间留随机间隔
                if (actionable > 0) {
                    TimeUtil.sleep(1500L + (long) (Math.random() * 1000));
                }
                actionable++;
                boolean success = false;
                try {
                    if (recordNo.isEmpty()) {
                        JSONObject applyResp = parseObject(HaoJiaRpcCall.applyTask(code));
                        JSONObject applyComp = findComponent(applyResp, "task_reward");
                        JSONObject applyContent = applyComp == null ? null : applyComp.optJSONObject("content");
                        JSONObject claimed = applyContent == null ? null : applyContent.optJSONObject("claimedTask");
                        recordNo = claimed == null ? "" : claimed.optString("recordNo", "");
                        if (recordNo.isEmpty() && applyContent != null) {
                            recordNo = applyContent.optString("recordNo", "");
                        }
                        if (!recordNo.isEmpty()) {
                            Log.i(TAG, "好家无忧卡任务已领取[" + name + "]#" + recordNo
                                    + (isEventPush ? "（事件任务）" : ""));
                        } else {
                            String error = messageOf(applyContent == null ? (applyComp == null ? applyResp : applyComp) : applyContent);
                            if (error.isEmpty()) {
                                error = messageOf(applyComp == null ? applyResp : applyComp);
                            }
                            Log.i(TAG, "好家无忧卡任务领取未成功[" + name + "]" + error
                                    + (isEventPush ? "（事件任务）" : ""));
                        }
                    }
                    if (!recordNo.isEmpty()) {
                        TimeUtil.sleep(700L + (long) (Math.random() * 400));
                        JSONObject processResp = parseObject(HaoJiaRpcCall.processTask(code, recordNo));
                        JSONObject processComp = findComponent(processResp, "task_reward");
                        JSONObject processContent = processComp == null ? null : processComp.optJSONObject("content");
                        JSONObject processed = processContent == null ? null : processContent.optJSONObject("processedTask");
                        String afterStatus = processed == null ? "" : processed.optString("taskStatus", "");
                        String rewardStatus = processed == null ? "" : processed.optString("rewardStatus", "");
                        boolean processOk = ok(processResp)
                                && (processComp == null || processComp.optBoolean("isSuccess", true))
                                && ("finish".equals(afterStatus) || "rewarded".equals(afterStatus)
                                || "success".equalsIgnoreCase(rewardStatus));
                        if (processOk) {
                            success = true;
                            done++;
                            Log.other("好家无忧卡完成任务 " + name
                                    + (isEventPush ? "（事件任务）" : "")
                                    + ("success".equalsIgnoreCase(rewardStatus) ? "#奖励已发" : ""));
                        } else {
                            String error = messageOf(processContent == null ? (processComp == null ? processResp : processComp) : processContent);
                            if (error.isEmpty()) {
                                error = messageOf(processComp == null ? processResp : processComp);
                            }
                            Log.i(TAG, "好家无忧卡任务提交未完成[" + name + "] status=" + afterStatus
                                    + " reward=" + rewardStatus + error
                                    + (isEventPush ? "（事件规则任务）" : ""));
                        }
                    }
                } catch (Throwable t) {
                    Log.other("好家无忧卡任务提交异常[" + name + "]: " + t.getClass().getSimpleName());
                }
                if (!success) {
                    escaped++;
                }
            }
            Log.other("好家无忧卡：任务共" + total + "个，逛一逛/推送任务" + userPush + "个，事件任务" + eventPush
                    + "个，非待完成" + finished + "个，本轮完成" + done + "个，未完成" + escaped + "个");
        } catch (Throwable t) {
            Log.i(TAG, "好家无忧卡任务执行异常");
            Log.printStackTrace(TAG, t);
        }
    }

    private static String haoJiaTaskName(JSONObject task) {
        String name = "";
        JSONObject templateExt = task.optJSONObject("templateExtInfo");
        if (templateExt != null) {
            name = templateExt.optString("activityName", "");
        }
        if (name.isEmpty()) {
            JSONObject ext = task.optJSONObject("extInfo");
            name = ext == null ? "" : ext.optString("activityName", "");
        }
        if (name.isEmpty()) {
            JSONObject displayInfo = task.optJSONObject("displayInfo");
            name = displayInfo == null ? "" : displayInfo.optString("activityName", "");
        }
        if (name.isEmpty()) {
            name = task.optString("code", "未知任务");
        }
        return name;
    }

    private static JSONObject parseObject(String raw) {
        if (raw == null || raw.isEmpty()) {
            return null;
        }
        try {
            return new JSONObject(raw);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static String messageOf(JSONObject obj) {
        if (obj == null) {
            return "";
        }
        String msg = obj.optString("desc", "");
        if (msg.isEmpty()) {
            msg = obj.optString("msg", "");
        }
        if (msg.isEmpty()) {
            msg = obj.optString("resultMsg", "");
        }
        if (msg.isEmpty()) {
            msg = obj.optString("errorMessage", "");
        }
        return msg.isEmpty() ? "" : "[" + msg + "]";
    }

    /** 按关键字模糊查找组件（组件 code 版本变化时兜底） */
    private static JSONObject findComponent(JSONObject json, String keyword) {
        JSONObject components = json == null ? null : json.optJSONObject("components");
        if (components == null) {
            return null;
        }
        java.util.Iterator<String> keys = components.keys();
        while (keys.hasNext()) {
            String key = keys.next();
            if (key != null && key.contains(keyword)) {
                JSONObject value = components.optJSONObject(key);
                if (value != null) {
                    return value;
                }
            }
        }
        return null;
    }

    /** 兼容多种签到列表字段名 */
    private static JSONArray findSignList(JSONObject content) {
        if (content == null) {
            return null;
        }
        for (String key : new String[]{"playSignInOrderInfoList", "signInOrderInfoList",
                "playSignInOrderList", "signInList", "taskList"}) {
            JSONArray array = content.optJSONArray(key);
            if (array != null) {
                return array;
            }
        }
        return null;
    }

    private static boolean hasSignedToday(JSONObject signItem) {
        if (signItem == null) {
            return false;
        }
        SimpleDateFormat format = new SimpleDateFormat("yyyyMMdd", Locale.ROOT);
        format.setTimeZone(java.util.TimeZone.getTimeZone("Asia/Shanghai"));
        String today = format.format(new Date());
        if (today.equals(signItem.optString("latestSignInDate", ""))) {
            return true;
        }
        if (hasSignedToday(signItem.optJSONArray("signInRecordInfoList"))) {
            return true;
        }
        JSONArray cycles = signItem.optJSONArray("playSignInCycleInstanceInfoList");
        for (int i = 0; cycles != null && i < cycles.length(); i++) {
            JSONObject cycle = cycles.optJSONObject(i);
            if (cycle == null) {
                continue;
            }
            if (today.equals(cycle.optString("latestSignInDate", ""))) {
                return true;
            }
            if (hasSignedToday(cycle.optJSONArray("signInRecordInfoList"))) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasSignedToday(JSONArray records) {
        SimpleDateFormat format = new SimpleDateFormat("yyyyMMdd", Locale.ROOT);
        format.setTimeZone(java.util.TimeZone.getTimeZone("Asia/Shanghai"));
        String today = format.format(new Date());
        for (int i = 0; records != null && i < records.length(); i++) {
            JSONObject record = records.optJSONObject(i);
            if (record == null) {
                continue;
            }
            for (String key : new String[]{"date", "signDate", "signInDate", "createTime", "gmtCreate", "signTime"}) {
                Object value = record.opt(key);
                if (value == null || value == JSONObject.NULL) {
                    continue;
                }
                if (value instanceof Number) {
                    long millis = ((Number) value).longValue();
                    if (millis > 100000000000L && today.equals(format.format(new Date(millis)))) {
                        return true;
                    }
                }
                String digits = String.valueOf(value).replaceAll("[^0-9]", "");
                if (digits.startsWith(today)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean ok(JSONObject jo) {
        return jo != null && (jo.optBoolean("success") || jo.optBoolean("isSuccess")
                || "SUCCESS".equalsIgnoreCase(jo.optString("resultCode"))
                || "200".equals(jo.optString("resultCode"))
                || "处理成功".equals(jo.optString("desc")));
    }

    /** 手动任务：向注入进程发送广播（2026-12-11）。 */
    private static void sendManual(android.content.Context ctx, String task, String label) {
        try {
            android.content.Intent intent = new android.content.Intent("com.eg.android.AlipayGphone.sesame.manualTask");
            intent.setPackage("com.eg.android.AlipayGphone");
            intent.putExtra("task", task);
            ctx.sendBroadcast(intent);
            Log.other("手动任务已提交: " + task);
            try {
                io.github.stone.sesame.util.ToastUtil.show(ctx, "已提交：" + label);
            } catch (Throwable ignored) {
            }
        } catch (Throwable t) {
            Log.error(TAG, "sendManual err:");
            Log.printStackTrace(TAG, t);
        }
    }

    /** love 6 项玩法（2026-12-11 从会员迁入）：每项独立 try-catch，互不影响。 */
    private void runLoveTasks() {
        if (Boolean.TRUE.equals(dailyCashEnable.getValue())) {
            try {
                io.github.stone.sesame.model.task.dailyCash.DailyCashRunner.runOnce(
                        Boolean.TRUE.equals(dailyCashCheckIn.getValue()),
                        Boolean.TRUE.equals(dailyCashReceive.getValue()),
                        dailyCashIntervalHours.getValue() == null ? 6 : dailyCashIntervalHours.getValue());
            } catch (Throwable t) {
                Log.error(TAG, "天天赚现金异常:");
                Log.printStackTrace(TAG, t);
            }
        }
        if (Boolean.TRUE.equals(dayDaySaveEnable.getValue())) {
            try {
                io.github.stone.sesame.model.task.dayDaySave.DayDaySaveRunner.runOnce(
                        Boolean.TRUE.equals(dayDaySaveCheckIn.getValue()),
                        dayDaySaveIntervalHours.getValue() == null ? 6 : dayDaySaveIntervalHours.getValue());
            } catch (Throwable t) {
                Log.error(TAG, "稳当当异常:");
                Log.printStackTrace(TAG, t);
            }
        }
        if (Boolean.TRUE.equals(animalEnable.getValue())) {
            try {
                io.github.stone.sesame.model.task.antAnimalGuess.AnimalGuessRunner.runOnce(
                        Boolean.TRUE.equals(animalGuess.getValue()),
                        Boolean.TRUE.equals(animalGuessBet.getValue()),
                        animalGuessBetLimit.getValue() == null ? 1 : animalGuessBetLimit.getValue(),
                        animalGuessPick.getValue() == null ? 0 : animalGuessPick.getValue());
            } catch (Throwable t) {
                Log.error(TAG, "动物竞猜异常:");
                Log.printStackTrace(TAG, t);
            }
        }
        if (Boolean.TRUE.equals(flowerEnable.getValue())) {
            try {
                io.github.stone.sesame.model.task.plantingFlowers.PlantingFlowersRunner.runOnce(
                        Boolean.TRUE.equals(flowerAutoTask.getValue()),
                        flowerManualToken.getValue());
            } catch (Throwable t) {
                Log.error(TAG, "种花大作战异常:");
                Log.printStackTrace(TAG, t);
            }
        }
    }

}
