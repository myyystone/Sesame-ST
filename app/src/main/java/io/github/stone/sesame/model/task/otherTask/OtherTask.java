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
import io.github.stone.sesame.model.task.antMember.AntMemberRpcCall;
import io.github.stone.sesame.model.task.antMember.ParcelJourney;
import io.github.stone.sesame.model.task.antMember.YouthPrivilege;
import io.github.stone.sesame.util.Log;
import io.github.stone.sesame.util.MessageUtil;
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
    private BooleanModelField luckCardEnable;
    private BooleanModelField luckCardInspect;
    private IntegerModelField luckCardIntervalHours;
    private BooleanModelField videoEnable;
    private IntegerModelField videoMinSeconds;
    private IntegerModelField videoIntervalHours;
    private BooleanModelField videoReserve;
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
    private BooleanModelField signinCalendar;
    private BooleanModelField localThemeEnable;
    private StringModelField localThemeName;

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
        modelFields.addField(signinCalendar = new BooleanModelField("signinCalendar", "消费金 | 签到", false));

        // ===== love 玩法（2026-12-11 从会员迁入） =====
        modelFields.addField(dailyCashEnable = new BooleanModelField("dailyCashEnable", "开启天天赚现金", false));
        modelFields.addField(dailyCashCheckIn = new BooleanModelField("dailyCashCheckIn", "天天赚现金 | 每日签到", false));
        modelFields.addField(dailyCashReceive = new BooleanModelField("dailyCashReceive", "天天赚现金 | 累计满5元领取(每日最多一次)", false));
        modelFields.addField(dailyCashIntervalHours = new IntegerModelField("dailyCashIntervalHours", "天天赚现金 | 查询间隔(小时)", 6, 1, 24));
        modelFields.addField(dayDaySaveEnable = new BooleanModelField("dayDaySaveEnable", "开启稳当当签到", false));
        modelFields.addField(dayDaySaveCheckIn = new BooleanModelField("dayDaySaveCheckIn", "稳当当 | 每日签到", false));
        modelFields.addField(dayDaySaveIntervalHours = new IntegerModelField("dayDaySaveIntervalHours", "稳当当 | 查询间隔(小时)", 6, 1, 24));
        modelFields.addField(luckCardEnable = new BooleanModelField("luckCardEnable", "开启好运卡任务状态查询", false));
        modelFields.addField(luckCardInspect = new BooleanModelField("luckCardInspect", "好运卡 | 查询任务状态", false));
        modelFields.addField(luckCardIntervalHours = new IntegerModelField("luckCardIntervalHours", "好运卡 | 查询间隔(小时)", 6, 1, 24));
        modelFields.addField(videoEnable = new BooleanModelField("videoEnable", "开启视频红包(实验)", false));
        modelFields.addField(videoMinSeconds = new IntegerModelField("videoMinSeconds", "视频红包 | 最短播放秒数", 30, 1, 600));
        modelFields.addField(videoIntervalHours = new IntegerModelField("videoIntervalHours", "视频红包 | 两轮间隔(小时)", 6, 1, 24));
        modelFields.addField(videoReserve = new BooleanModelField("videoReserve", "视频红包 | 预约可用视频任务", false));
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
            if (Boolean.TRUE.equals(signinCalendar.getValue())) {
                signinCalendar();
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

    /** 好家无忧卡：签到 + 逐个完成任务（含风险任务过滤、任务间隔）。自 love 1.5.39 移植。 */
    private void runHaoJia() {
        Log.other("好家无忧卡开始执行");
        try {
            JSONObject jo = new JSONObject(HaoJiaRpcCall.querySignIn());
            if (ok(jo)) {
                JSONObject signIn = component(jo, "independent_component_sign_in_00966139_independent_component_sign_in_recall");
                JSONObject signInContent = signIn == null ? null : signIn.optJSONObject("content");
                JSONArray signInList = signInContent == null ? null : signInContent.optJSONArray("signInList");
                if (signInList != null && signInList.length() > 0) {
                    JSONObject first = signInList.optJSONObject(0);
                    JSONObject config = first == null ? null : first.optJSONObject("signInConfig");
                    String code = config == null ? "" : config.optString("code");
                    JSONArray records = first == null ? null : first.optJSONArray("signInRecordList");
                    if (!code.isEmpty() && !hasSignedToday(records)
                            && ok(new JSONObject(HaoJiaRpcCall.doSignIn(code)))) {
                        Log.other("好家无忧卡签到完成");
                    }
                }
            }
            JSONObject taskJo = new JSONObject(HaoJiaRpcCall.queryTaskList());
            if (ok(taskJo)) {
                JSONObject taskComp = component(taskJo, "independent_component_task_reward_00793835_independent_component_task_reward_query");
                JSONObject taskContent = taskComp == null ? null : taskComp.optJSONObject("content");
                JSONArray tasks = taskContent == null ? null : taskContent.optJSONArray("playTaskOrderInfoList");
                if (tasks != null) {
                    for (int i = 0; i < tasks.length(); i++) {
                        // 服务端对任务提交有频率限制（1 秒 1 个会触发"操作太频繁"），逐个之间留 1.5~2.5 秒随机间隔
                        if (i > 0) {
                            TimeUtil.sleep(1500L + (long) (Math.random() * 1000));
                        }
                        JSONObject task = tasks.optJSONObject(i);
                        if (task == null || !"init".equals(task.optString("taskStatus"))
                                || "e".equals(task.optString("taskStatus"))) {
                            continue;
                        }
                        JSONObject display = task.optJSONObject("displayInfo");
                        String title = display == null ? "" : display.optString("activityTitle", display.optString("title", ""));
                        if (containsRisk(title)) {
                            continue;
                        }
                        String code = task.optString("code");
                        int browseTime = display == null ? 0 : display.optInt("browseTime", 0);
                        if (browseTime > 0) {
                            TimeUtil.sleep(browseTime * 1000L);
                        }
                        if (!code.isEmpty() && ok(new JSONObject(HaoJiaRpcCall.applyTask(code)))) {
                            Log.other("好家无忧卡完成任务 " + title);
                        }
                    }
                }
            }
        } catch (Throwable t) {
            Log.other("好家无忧卡执行异常");
            Log.printStackTrace(TAG, t);
        }
    }

    private static JSONObject component(JSONObject jo, String str) {
        JSONObject components = jo == null ? null : jo.optJSONObject("components");
        if (components == null) {
            return null;
        }
        return components.optJSONObject(str);
    }

    /** 风险任务过滤：含这些字样的任务跳过，避免用户被引导办理业务。 */
    private static boolean containsRisk(String str) {
        return str != null && (str.contains("流量") || str.contains("话费") || str.contains("理财")
                || str.contains("保险") || str.contains("购车") || str.contains("贷款") || str.contains("借款"));
    }

    private static boolean hasSignedToday(JSONArray records) {
        String today = new SimpleDateFormat("yyyyMMdd", Locale.getDefault()).format(new Date());
        for (int i = 0; records != null && i < records.length(); i++) {
            JSONObject record = records.optJSONObject(i);
            if (record != null && today.equals(record.optString("date").replaceAll("[^0-9]", ""))) {
                return true;
            }
        }
        return false;
    }

    private static boolean ok(JSONObject jo) {
        return jo != null && (jo.optBoolean("success") || jo.optBoolean("isSuccess")
                || "SUCCESS".equalsIgnoreCase(jo.optString("resultCode")));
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
        if (Boolean.TRUE.equals(luckCardEnable.getValue())) {
            try {
                io.github.stone.sesame.model.task.luckCard.LuckCardRunner.runOnce(
                        Boolean.TRUE.equals(luckCardInspect.getValue()),
                        luckCardIntervalHours.getValue() == null ? 6 : luckCardIntervalHours.getValue());
            } catch (Throwable t) {
                Log.error(TAG, "好运卡异常:");
                Log.printStackTrace(TAG, t);
            }
        }
        if (Boolean.TRUE.equals(videoEnable.getValue())) {
            try {
                io.github.stone.sesame.model.task.videoRewards.VideoRewardsRunner.runOnce(
                        videoIntervalHours.getValue() == null ? 6 : videoIntervalHours.getValue(),
                        Boolean.TRUE.equals(videoReserve.getValue()));
            } catch (Throwable t) {
                Log.error(TAG, "视频红包异常:");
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

    /** 消费金签到（2026-12-11 从会员迁入）。 */
    private void signinCalendar() {
        try {
            JSONObject jo = new JSONObject(AntMemberRpcCall.signinCalendar());
            if (!MessageUtil.checkSuccess(TAG, jo)) {
                return;
            }
            boolean signed = jo.optBoolean("isSignInToday");
            if (!signed) {
                jo = new JSONObject(AntMemberRpcCall.openBoxAward());
                if (MessageUtil.checkSuccess(TAG, jo)) {
                    int amount = jo.getInt("amount");
                    int consecutiveSignInDays = jo.getInt("consecutiveSignInDays");
                    Log.other("攒消费金💰签到[坚持" + consecutiveSignInDays + "天]#获得[" + amount + "消费金]");
                }
            }
        } catch (Throwable t) {
            Log.error(TAG, "signinCalendar err:");
            Log.printStackTrace(TAG, t);
        }
    }
}
