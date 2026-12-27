package io.github.stone.sesame.model.task.antMember;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import io.github.stone.sesame.data.ConfigV2;
import io.github.stone.sesame.data.ModelFields;
import io.github.stone.sesame.data.RuntimeInfo;

import io.github.stone.sesame.data.ModelGroup;
import io.github.stone.sesame.data.modelFieldExt.BooleanModelField;
import io.github.stone.sesame.data.modelFieldExt.ChoiceModelField;
import io.github.stone.sesame.data.modelFieldExt.IntegerModelField;
import io.github.stone.sesame.data.modelFieldExt.SelectAndCountModelField;
import io.github.stone.sesame.data.modelFieldExt.SelectModelField;
import io.github.stone.sesame.data.modelFieldExt.StringModelField;
import io.github.stone.sesame.data.task.ModelTask;
import io.github.stone.sesame.data.task.TaskCancelledException;
import io.github.stone.sesame.hook.Toast;
import io.github.stone.sesame.entity.AlipayAntMemberTaskList;
import io.github.stone.sesame.entity.AlipayGoldTicketTaskList;
import io.github.stone.sesame.entity.AlipayWelfareFundTaskList;
import io.github.stone.sesame.entity.AlipayMemberCreditSesameTaskList;
import io.github.stone.sesame.entity.MemberBenefit;
import io.github.stone.sesame.entity.PromiseSimpleTemplate;
import io.github.stone.sesame.model.task.antGame.TaskAlternative;
import io.github.stone.sesame.model.base.TaskCommon;
import io.github.stone.sesame.model.extensions.ExtensionsHandle;
import io.github.stone.sesame.model.task.antOrchard.AntOrchardRpcCall;
import io.github.stone.sesame.util.*;
import io.github.stone.sesame.util.idMap.AntFarmDoFarmTaskListMap;
import io.github.stone.sesame.util.idMap.AntMemberTaskListMap;
import io.github.stone.sesame.util.idMap.GoldTicketTaskListMap;
import io.github.stone.sesame.util.idMap.MemberBenefitIdMap;
import io.github.stone.sesame.util.idMap.MemberCreditSesameTaskListMap;
import io.github.stone.sesame.util.idMap.PromiseSimpleTemplateIdMap;
import io.github.stone.sesame.util.idMap.UserIdMap;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class AntMember extends ModelTask {
    private static final String TAG = AntMember.class.getSimpleName();

    // 芝麻树（D13，Love 1.6.6 + 1.6.9）
    private static final long SESAME_TREE_TASK_WAIT_MS = 16_000L;
    private static final long SESAME_TREE_CLEAN_INTERVAL_MS = 1_500L;
    private static final int SESAME_TREE_MAX_CLEAN_CLICKS = 100;
    private static final String SESAME_TREE_MATURE_DAY_KEY = "SesameTreeMatureDay";
    private static final String SESAME_TREE_MATURE_REMINDER_FLAG = "AntMember::sesameTreeMatureReminder";
    private static final String SESAME_TREE_RISK_STOP_FLAG = "AntMember::sesameTreeRiskStop";
    
    @Override
    public String getName() {
        return "会员";
    }
    
    @Override
    public ModelGroup getGroup() {
        return ModelGroup.MEMBER;
    }
    
    private BooleanModelField AntMemberTask;
    private BooleanModelField AutoAntMemberTaskList;
    private SelectModelField AntMemberTaskList;
    // 会员广告任务（C0020，Love 1.6.4）
    private BooleanModelField AntMemberAdTask;
    private BooleanModelField AutoAntMemberAdTaskList;
    private SelectModelField AntMemberAdTaskList;
    private BooleanModelField memberSign;
    private BooleanModelField memberPointExchangeBenefit;
    private SelectModelField memberPointExchangeBenefitList;
    // 会员积分增强（C0021，Love 1.6.4）
    private BooleanModelField memberPointExchangeSecKill;
    private StringModelField memberPointExchangeSecKillTimes;
    private StringModelField memberPointExchangeCustom;
    // 网商银行福利金（C0019，Love 1.6.4）
    private BooleanModelField welfareFund;
    private BooleanModelField welfareFundSign;
    private BooleanModelField welfareFundTask;
    private BooleanModelField AutoWelfareFundTaskList;
    private SelectModelField WelfareFundTaskList;
    
    private BooleanModelField collectSesame;
    private BooleanModelField AutoMemberCreditSesameTaskList;
    private BooleanModelField sesameAlchemyGrainTask;
    private SelectModelField MemberCreditSesameTaskList;
    private BooleanModelField SesameGrowthBehavior;
    private BooleanModelField promise;
    private SelectModelField promiseList;
    private BooleanModelField KuaiDiFuLiJia;
    private BooleanModelField antInsurance;
    private SelectModelField antInsuranceOptions;
    // 黄金票（C0022，Love 1.6.4）
    private BooleanModelField enableGoldTicketTask;
    private BooleanModelField enableGoldTicketSign;
    private BooleanModelField enableGoldTicketConsume;
    private BooleanModelField enableGoldTicketBrowse;
    private BooleanModelField AutoGoldTicketTaskList;
    private SelectModelField GoldTicketTaskList;
    private BooleanModelField enableGameCenter;
    private BooleanModelField merchantSignIn;
    private BooleanModelField merchantKMDK;
    // love 玩法已于 2026-12-11 迁到 OtherTask（其他任务），字段 code 不变
    private BooleanModelField sesameAlchemy;
    private BooleanModelField sesameAlchemySign;
    private BooleanModelField sesameAlchemyGoldenBean;
    private BooleanModelField sesameAlchemyGoldBeanGame;
    private BooleanModelField sesameAlchemyBeanExchange;
    private IntegerModelField sesameAlchemyBeanLimit;
    private IntegerModelField sesameAlchemyReserveZml;
    private BooleanModelField pointTreasureBox;
    // 芝麻树（D13，Love 1.6.6 + 1.6.9）
    private BooleanModelField sesameTreeTask;
    private BooleanModelField sesameTreeAutoClean;
    /** 芝麻树本轮是否因风控/验证提示中止 */
    private boolean sesameTreeStoppedByRisk;
    /** 赚工分（D01，GR 2.1.5） */
    private final ZhuanGongFen zhuanGongFen = new ZhuanGongFen();
    
    @Override
    public ModelFields getFields() {
        ModelFields modelFields = new ModelFields();
        modelFields.addField(AntMemberTask = new BooleanModelField("AntMemberTask", "会员任务", false));
        modelFields.addField(AutoAntMemberTaskList = new BooleanModelField("AutoAntMemberTaskList", "会员任务 | 推荐黑白名单", true));
        modelFields.addField(AntMemberTaskList = new SelectModelField("AntMemberTaskList", "会员任务 | 黑名单列表", new LinkedHashSet<>(), AlipayAntMemberTaskList::getList));
        modelFields.addField(AntMemberAdTask = new BooleanModelField("AntMemberAdTask", "会员广告任务", false));
        modelFields.addField(AutoAntMemberAdTaskList = new BooleanModelField("AutoAntMemberAdTaskList", "会员广告任务 | 自动黑名单", true));
        AutoAntMemberAdTaskList.setParentCode("AntMemberAdTask");
        modelFields.addField(AntMemberAdTaskList = new SelectModelField("AntMemberAdTaskList", "会员广告任务 | 黑名单列表", new LinkedHashSet<>(), AlipayAntMemberTaskList::getList));
        AntMemberAdTaskList.setParentCode("AutoAntMemberAdTaskList");
        modelFields.addField(memberSign = new BooleanModelField("memberSign", "会员签到", false));
        modelFields.addField(memberPointExchangeBenefit = new BooleanModelField("memberPointExchangeBenefit", "会员积分 | 兑换权益", false));
        modelFields.addField(memberPointExchangeBenefitList = new SelectModelField("memberPointExchangeBenefitList", "会员积分 | 权益列表", new LinkedHashSet<>(), MemberBenefit::getList));
        modelFields.addField(memberPointExchangeSecKill = new BooleanModelField("memberPointExchangeSecKill", "会员积分 | 整点秒杀", false));
        modelFields.addField(memberPointExchangeSecKillTimes = new StringModelField("memberPointExchangeSecKillTimes", "会员积分 | 秒杀时间点", "10:00,20:00"));
        memberPointExchangeSecKillTimes.setParentCode("memberPointExchangeSecKill");
        modelFields.addField(memberPointExchangeCustom = new StringModelField("memberPointExchangeCustom", "会员积分 | 额外兑换(名称)", ""));
        modelFields.addField(welfareFund = new BooleanModelField("welfareFund", "福利金 | 开启", false));
        modelFields.addField(welfareFundSign = new BooleanModelField("welfareFundSign", "福利金 | 签到", true));
        welfareFundSign.setParentCode("welfareFund");
        modelFields.addField(welfareFundTask = new BooleanModelField("welfareFundTask", "福利金 | 任务", true));
        welfareFundTask.setParentCode("welfareFund");
        modelFields.addField(AutoWelfareFundTaskList = new BooleanModelField("AutoWelfareFundTaskList", "福利金任务 | 自动黑名单", true));
        AutoWelfareFundTaskList.setParentCode("welfareFundTask");
        modelFields.addField(WelfareFundTaskList = new SelectModelField("WelfareFundTaskList", "福利金任务 | 黑名单列表", new LinkedHashSet<>(), AlipayWelfareFundTaskList::getList));
        WelfareFundTaskList.setParentCode("AutoWelfareFundTaskList");
        modelFields.addField(collectSesame = new BooleanModelField("collectSesame", "芝麻粒 | 芝麻粒任务", false));
        modelFields.addField(sesameAlchemyGoldBeanGame = new BooleanModelField("sesameAlchemyGoldBeanGame", "芝麻信用 | 金豆夺宝小游戏", false));
        modelFields.addField(sesameAlchemyGrainTask = new BooleanModelField("sesameAlchemyGrainTask", "芝麻粒 | 芝麻炼金任务", false));
        modelFields.addField(AutoMemberCreditSesameTaskList = new BooleanModelField("AutoMemberCreditSesameTaskList", "芝麻粒任务 | 推荐黑白名单", true));
        modelFields.addField(MemberCreditSesameTaskList = new SelectModelField("MemberCreditSesameTaskList", "芝麻粒任务 | 黑名单列表", new LinkedHashSet<>(), AlipayMemberCreditSesameTaskList::getList));
        modelFields.addField(SesameGrowthBehavior = new BooleanModelField("SesameGrowthBehavior", "攒芝麻分进度", false));
        modelFields.addField(sesameAlchemy = new BooleanModelField("sesameAlchemy", "芝麻炼金 | 消耗芝麻粒炼金", false));
        modelFields.addField(sesameAlchemySign = new BooleanModelField("sesameAlchemySign", "芝麻炼金 | 签到", false));
        modelFields.addField(sesameAlchemyGoldenBean = new BooleanModelField("sesameAlchemyGoldenBean", "炼金金豆 | 任务签到领奖", false));
        modelFields.addField(sesameAlchemyBeanExchange = new BooleanModelField("sesameAlchemyBeanExchange", "炼金金豆 | 芝麻粒换金豆", false));
        modelFields.addField(sesameAlchemyBeanLimit = new IntegerModelField("sesameAlchemyBeanLimit", "炼金金豆 | 当日兑换芝麻粒上限(0不限制)", 0, 0, null));
        modelFields.addField(sesameAlchemyReserveZml = new IntegerModelField("sesameAlchemyReserveZml", "炼金金豆 | 剩余芝麻粒下限(0不限制)", 0, 0, null));
        modelFields.addField(pointTreasureBox = new BooleanModelField("pointTreasureBox", "芝麻积分 | 宝箱", false));
        modelFields.addField(sesameTreeTask = new BooleanModelField("sesameTreeTask", "芝麻树 | 做任务领净化值", false));
        sesameTreeTask.setDescription("自动完成芝麻树浏览/复访任务：发送后等待16秒再领取；邀请、下单、开通类任务跳过");
        modelFields.addField(sesameTreeAutoClean = new BooleanModelField("sesameTreeAutoClean", "芝麻树 | 自动净化", false));
        sesameTreeAutoClean.setDescription("每100净化值点击一次净化，每次间隔1.5秒，单轮最多100次；树成熟只提醒兑换，不自动兑换");
        // 赚工分（D01，GR 2.1.5）
        zhuanGongFen.addFields(modelFields);
        modelFields.addField(promise = new BooleanModelField("promise", "生活记录 | 坚持做", false));
        modelFields.addField(promiseList = new SelectModelField("promiseList", "生活记录 | 坚持做列表", new LinkedHashSet<>(), PromiseSimpleTemplate::getList));
        modelFields.addField(enableGameCenter = new BooleanModelField("enableGameCenter", "游戏中心 | 得游戏金币", false));
        modelFields.addField(KuaiDiFuLiJia = new BooleanModelField("KuaiDiFuLiJia", "我的快递 | 福利加", false));
        modelFields.addField(enableGoldTicketTask = new BooleanModelField("enableGoldTicketTask", "黄金票 | 开启", false));
        modelFields.addField(enableGoldTicketSign = new BooleanModelField("enableGoldTicketSign", "黄金票 | 签到", false));
        enableGoldTicketSign.setParentCode("enableGoldTicketTask");
        modelFields.addField(enableGoldTicketConsume = new BooleanModelField("enableGoldTicketConsume", "黄金票 | 提取", false));
        enableGoldTicketConsume.setParentCode("enableGoldTicketTask");
        modelFields.addField(enableGoldTicketBrowse = new BooleanModelField("enableGoldTicketBrowse", "黄金票 | 任务", false));
        enableGoldTicketBrowse.setParentCode("enableGoldTicketTask");
        modelFields.addField(AutoGoldTicketTaskList = new BooleanModelField("AutoGoldTicketTaskList", "黄金票任务 | 自动黑名单", true));
        AutoGoldTicketTaskList.setParentCode("enableGoldTicketBrowse");
        modelFields.addField(GoldTicketTaskList = new SelectModelField("GoldTicketTaskList", "黄金票任务 | 黑名单列表", new LinkedHashSet<>(), AlipayGoldTicketTaskList::getList));
        GoldTicketTaskList.setParentCode("AutoGoldTicketTaskList");
        modelFields.addField(merchantSignIn = new BooleanModelField("merchantSignIn", "商家服务 | 签到", false));
        modelFields.addField(merchantKMDK = new BooleanModelField("merchantKMDK", "商家服务 | 开门打卡", false));
        // love 6 项玩法 + 消费金已于 2026-12-11 迁到 OtherTask（其他任务）
        return modelFields;
    }
    
    @Override
    public Boolean check() {
        if (TaskCommon.IS_ENERGY_TIME) {
            Log.member("任务暂停⏸️蚂蚁会员:当前为仅收能量时间");
            return false;
        }
        return true;
    }
    
    @Override
    public void run() {
        try {
            //initial任务列表
            if (!Status.hasFlagToday("BlackList::initMember")) {
                initMemberTaskListMap(AutoAntMemberTaskList.getValue(), AutoMemberCreditSesameTaskList.getValue(), AntMemberTask.getValue(), sesameAlchemyGrainTask.getValue());
                Status.flagToday("BlackList::initMember");
            }
            
            if (memberSign.getValue()) {
                memberSign();
            }
            
            if (AntMemberTask.getValue()) {
                queryPointCert(1, 8);
                queryAllStatusTaskList();
            }

            // 会员广告任务（C0020）：只处理 adTask=true 且无 targetBusiness 的任务
            if (AntMemberAdTask.getValue()) {
                signPageTaskList(true, AntMemberAdTaskList.getValue());
                queryAllStatusTaskList(true, AntMemberAdTaskList.getValue());
            }
            
            if (memberPointExchangeBenefit.getValue() && !Status.hasFlagToday("MemberTask::memberPointExchangeBenefitDone")) {
                if (memberPointExchangeBenefit()) {
                    Status.flagToday("MemberTask::memberPointExchangeBenefitDone");
                }
            }
            // 整点秒杀调度（C0021）：按「秒杀时间点」排子任务，到点自动批量兑换
            AntMemberExchange.scheduleSecKill(this, memberPointExchangeSecKillTimes.getValue(), memberPointExchangeSecKill.getValue());
            if (collectSesame.getValue()) {
                CheckInTaskRpcManager();
                collectSesame();
            }
            // 芝麻信用信息记录(芝麻粒数据受"芝麻粒|领取"开关控制, 芝麻炼金数据随炼金相关开关)
            if (collectSesame.getValue() || sesameAlchemy.getValue() || sesameAlchemySign.getValue()
                    || sesameAlchemyGoldenBean.getValue() || sesameAlchemyGoldBeanGame.getValue()
                    || sesameAlchemyBeanExchange.getValue() || pointTreasureBox.getValue()) {
                sesameInfo();
            }
            // 攒粒任务（炼金页queryListV3 version=alchemy，独立开关）
            if (sesameAlchemyGrainTask.getValue()) {
                alchemySesameTasks();
            }
            
            //芝麻积攒进度
            if (SesameGrowthBehavior.getValue()) {
                //完成攒进度任务
                handleGrowthGuideTasks();
                //领取进度球
                queryAndCollect();
                //一键领取未领取的行为反馈
                collectCreditFeedback();

            }
            // 生活记录
            if (promise.getValue()) {
                promise();
            }
            // 我的快递任务
            if (KuaiDiFuLiJia.getValue()) {
                RecommendTask();
                OrdinaryTask();
            }
            if (enableGoldTicketTask.getValue()) {
                goldTicket();
            }
            if (enableGameCenter.getValue()) {
                GameCenter.run();
            }
            if (merchantSignIn.getValue() || merchantKMDK.getValue()) {
                if (MerchantService.transcodeCheck()) {
                    if (merchantSignIn.getValue()) {
                        MerchantService.taskListQueryV2();
                    }
                    if (merchantKMDK.getValue()) {
                        MerchantService.merchantKMDK();
                    }
                }
            }
            //芝麻炼金 + 炼金金豆夺宝(任务黑名单与农场金豆夺宝共用GoldenBeansTaskList)
            SesameAlchemy.setZhimaGameEnabled(sesameAlchemyGoldBeanGame.getValue());
            if (sesameAlchemy.getValue() || sesameAlchemySign.getValue()
                    || sesameAlchemyGoldenBean.getValue() || sesameAlchemyGoldBeanGame.getValue()
                    || sesameAlchemyBeanExchange.getValue() || pointTreasureBox.getValue()) {
                Set<String> goldenBeanList = null;
                ModelFields orchardFields = ConfigV2.INSTANCE.getModelFieldsMap().get("AntOrchard");
                SelectModelField goldenBeansTaskList = orchardFields == null ? null : (SelectModelField) orchardFields.get("GoldenBeansTaskList");
                if (goldenBeansTaskList != null) {
                    goldenBeanList = goldenBeansTaskList.getValue();
                }
                SesameAlchemy.run(sesameAlchemy.getValue(), sesameAlchemySign.getValue(),
                        sesameAlchemyGoldenBean.getValue(), goldenBeanList,
                        sesameAlchemyBeanExchange.getValue(), sesameAlchemyBeanLimit.getValue(), sesameAlchemyReserveZml.getValue(),
                        pointTreasureBox.getValue());
            }
            // 网商银行福利金（签到/任务，C0019）
            if (welfareFund.getValue()) {
                WelfareFund.run(welfareFundSign.getValue(), welfareFundTask.getValue(),
                        AutoWelfareFundTaskList.getValue(), WelfareFundTaskList.getValue());
            }
            // 赚工分（D01，GR 2.1.5）：职业权益中心签到 + 任务
            if (Boolean.TRUE.equals(zhuanGongFen.getEnabledField().getValue())) {
                zhuanGongFen.run();
            }
            // 芝麻树（D13，Love 1.6.6 + 1.6.9）：做任务领净化值 + 自动净化 + 成熟提醒
            if (Boolean.TRUE.equals(sesameTreeTask.getValue()) || Boolean.TRUE.equals(sesameTreeAutoClean.getValue())) {
                runSesameTree();
            }
        }
        catch (TaskCancelledException t) {
            throw t;
        }
        catch (Throwable t) {
            Log.printStackTrace(TAG, t);
        }
    }

    /** 芝麻树入口：做任务领净化值 → 自动净化（任一开关开启才执行）。 */
    private void runSesameTree() {
        try {
            if (Status.hasFlagToday(SESAME_TREE_RISK_STOP_FLAG)) {
                return;
            }
            sesameTreeStoppedByRisk = false;
            if (Boolean.TRUE.equals(sesameTreeTask.getValue())) {
                runSesameTreeTasks();
            }
            if (!sesameTreeStoppedByRisk && Boolean.TRUE.equals(sesameTreeAutoClean.getValue())) {
                runSesameTreeAutoClean();
            }
        } catch (TaskCancelledException ignored) {
            // 停止任务/切号时正常退出，不当作错误
        } catch (Throwable t) {
            Log.member("芝麻树🌳执行异常: " + t.getMessage());
            Log.printStackTrace(TAG, t);
        }
    }

    /** 做任务领净化值：首页任务（浏览/复访）+ 赚净化值任务列表 */
    private void runSesameTreeTasks() {
        Log.member("芝麻树🌳开始做任务领净化值");
        Set<String> handled = new HashSet<>();

        JSONObject homeJson = sesameTreeParse(AntMemberRpcCall.getSesameTreeHomePage());
        if (homeJson == null) {
            Log.member("芝麻树🌳首页查询无响应");
            return;
        }
        if (sesameTreeCheckRisk(homeJson)) {
            return;
        }
        if (!sesameTreeIsOk(homeJson)) {
            sesameTreeLogFailure("首页查询", homeJson);
            return;
        }
        JSONObject result = sesameTreeOptPath(homeJson, "extInfo", "zhimaTreeHomePageQueryResult");
        if (result != null) {
            sesameTreeCheckMature(result);
            handleSesameTreeTasks(result.optJSONArray("browseTaskList"), handled);
            handleSesameTreeTasks(result.optJSONArray("taskStatusList"), handled);
        }
        if (sesameTreeStoppedByRisk) {
            return;
        }

        JSONObject listJson = sesameTreeParse(AntMemberRpcCall.getSesameTreeTaskList());
        if (listJson == null) {
            Log.member("芝麻树🌳净化值任务列表无响应");
            return;
        }
        if (sesameTreeCheckRisk(listJson)) {
            return;
        }
        if (!sesameTreeIsOk(listJson)) {
            sesameTreeLogFailure("任务列表查询", listJson);
            return;
        }
        JSONObject ext = listJson.optJSONObject("extInfo");
        JSONArray tasks = null;
        if (ext != null) {
            JSONObject detail = ext.optJSONObject("taskDetailList");
            if (detail != null) {
                tasks = detail.optJSONArray("taskDetailList");
            }
            if (tasks == null) {
                tasks = ext.optJSONArray("taskDetailList");
            }
        }
        handleSesameTreeTasks(tasks, handled);

        Log.member("芝麻树🌳本轮任务处理完成，共处理 " + handled.size() + " 个任务");
    }

    private void handleSesameTreeTasks(JSONArray tasks, Set<String> handled) {
        if (tasks == null || tasks.length() == 0) {
            return;
        }
        for (int i = 0; i < tasks.length(); i++) {
            if (sesameTreeStoppedByRisk) {
                return;
            }
            JSONObject task = tasks.optJSONObject(i);
            if (task == null) {
                continue;
            }
            handleSesameTreeTask(task, handled);
        }
    }

    private void handleSesameTreeTask(JSONObject task, Set<String> handled) {
        String trigger = task.optString("sendCampTriggerType", "");
        if ("EVENT_TRIGGER".equals(trigger)) {
            return;
        }

        JSONObject base = task.optJSONObject("taskBaseInfo");
        String taskId = base == null ? "" : base.optString("appletId", "");
        if (StringUtil.isEmpty(taskId) && base != null) {
            taskId = base.optString("taskId", "");
        }
        if (StringUtil.isEmpty(taskId)) {
            taskId = task.optString("taskId", "");
        }
        if (StringUtil.isEmpty(taskId)) {
            return;
        }
        if (!handled.add(taskId)) {
            return;
        }

        String title = base == null ? "" : base.optString("appletName", "");
        if (StringUtil.isEmpty(title) && base != null) {
            title = base.optString("title", "");
        }
        if (StringUtil.isEmpty(title)) {
            title = task.optString("title", taskId);
        }
        // 需要邀请/下单/开通的任务无法自动完成，直接跳过
        if (title.contains("邀请") || title.contains("下单") || title.contains("开通")) {
            return;
        }

        String status = task.optString("taskProcessStatus", "");
        String prize = sesameTreePrizeName(task);

        if ("NOT_DONE".equals(status) || "SIGNUP_COMPLETE".equals(status)) {
            Log.member("芝麻树🌳[开始任务] " + title + (prize.isEmpty() ? "" : " (" + prize + ")"));
            if (!doSesameTreeTaskAction(taskId, "send", title)) {
                return;
            }
            TimeUtil.sleep(SESAME_TREE_TASK_WAIT_MS);
            if (sesameTreeStoppedByRisk) {
                return;
            }
            if (doSesameTreeTaskAction(taskId, "receive", title)) {
                Log.member("芝麻树🌳[完成任务] " + title + " #" + (prize.isEmpty() ? "奖励已领取" : prize));
            }
        } else if ("TO_RECEIVE".equals(status)) {
            if (doSesameTreeTaskAction(taskId, "receive", title)) {
                Log.member("芝麻树🌳[领取奖励] " + title + " #" + (prize.isEmpty() ? "奖励已领取" : prize));
            }
        }
    }

    private boolean doSesameTreeTaskAction(String taskId, String stageCode, String title) {
        String raw = "send".equals(stageCode)
                ? AntMemberRpcCall.finishSesameTreeTask(taskId)
                : AntMemberRpcCall.receiveSesameTreeTaskReward(taskId);
        JSONObject json = sesameTreeParse(raw);
        if (json == null) {
            Log.member("芝麻树🌳[" + title + "] " + stageCode + " 无响应");
            return false;
        }
        if (sesameTreeCheckRisk(json)) {
            return false;
        }
        if (sesameTreeIsOk(json)) {
            return true;
        }
        String code = json.optString("resultCode", json.optString("errorCode", ""));
        String msg = json.optString("resultDesc", json.optString("errorMsg", json.optString("desc", "")));
        Log.member("芝麻树🌳[" + title + "] " + stageCode + "失败 " + code + (msg.isEmpty() ? "" : " " + msg));
        return false;
    }

    /** 自动净化：使用净化值点击净化芝麻树 */
    private void runSesameTreeAutoClean() {
        JSONObject homeJson = sesameTreeParse(AntMemberRpcCall.getSesameTreeHomePage());
        if (homeJson == null || !sesameTreeIsOk(homeJson) || sesameTreeCheckRisk(homeJson)) {
            return;
        }
        JSONObject result = sesameTreeOptPath(homeJson, "extInfo", "zhimaTreeHomePageQueryResult");
        if (result == null) {
            return;
        }
        if (sesameTreeCheckMature(result)) {
            return;
        }
        int score = result.optInt("purificationScore", result.optInt("currentCleanNum", 0));
        String treeCode = "ZHIMA_TREE";
        int clicks = score / 100;
        JSONArray trees = result.optJSONArray("trees");
        if (trees != null && trees.length() > 0) {
            JSONObject tree = trees.optJSONObject(0);
            if (tree != null) {
                treeCode = tree.optString("treeCode", treeCode);
                if (tree.has("remainPurificationClickNum")) {
                    clicks = Math.max(0, tree.optInt("remainPurificationClickNum", clicks));
                }
            }
        }
        if (clicks <= 0) {
            Log.member("芝麻树🌳无需净化（当前净化值 " + score + "，可点击 " + clicks + " 次）");
            return;
        }
        if (clicks > SESAME_TREE_MAX_CLEAN_CLICKS) {
            clicks = SESAME_TREE_MAX_CLEAN_CLICKS;
        }
        Log.member("芝麻树🌳开始自动净化，可点击 " + clicks + " 次");
        for (int i = 0; i < clicks; i++) {
            JSONObject cleanJson = sesameTreeParse(AntMemberRpcCall.cleanSesameTreeByClick(treeCode));
            if (cleanJson == null) {
                Log.member("芝麻树🌳净化无响应，停止");
                return;
            }
            if (sesameTreeCheckRisk(cleanJson)) {
                return;
            }
            if (!sesameTreeIsOk(cleanJson)) {
                sesameTreeLogFailure("净化", cleanJson);
                if (sesameTreeIsMatureResponse(cleanJson)) {
                    // Love 1.6.9 这里传 null 导致首次发现成熟不提醒，ST 统一走提醒方法
                    remindSesameTreeMature();
                }
                return;
            }
            JSONObject ext = cleanJson.optJSONObject("extInfo");
            JSONObject cleanResult = ext == null ? null : ext.optJSONObject("zhimaTreeCleanAndPushResult");
            int newScore = cleanResult == null ? -1 : cleanResult.optInt("purificationScore", -1);
            if (newScore == -1 && ext != null) {
                newScore = ext.optInt("purificationScore", score - (i + 1) * 100);
            }
            int growth = -1;
            if (cleanResult != null) {
                JSONObject treeInfo = cleanResult.optJSONObject("currentTreeInfo");
                if (treeInfo != null) {
                    growth = treeInfo.optInt("scoreSummary", -1);
                }
            }
            String msg = "芝麻树🌳[净化]第" + (i + 1) + "次 | 剩:" + newScore + "g";
            if (growth != -1) {
                msg += " | 成长:" + growth;
            }
            Log.member(msg + " ✅");
            TimeUtil.sleep(SESAME_TREE_CLEAN_INTERVAL_MS);
        }
    }

    /** 净化返回「已满级/已成熟」等提示说明芝麻树已成熟，可去兑换礼品。 */
    private static boolean sesameTreeIsMatureResponse(JSONObject json) {
        if (json == null) {
            return false;
        }
        String code = json.optString("resultCode", json.optString("errorCode", ""));
        if ("20030422".equals(code)) {
            return true;
        }
        String text = json.optString("resultDesc", "")
                + " " + json.optString("errorMsg", "")
                + " " + json.optString("memo", "")
                + " " + json.optString("desc", "");
        return text.contains("满级") || text.contains("成熟") || text.contains("兑换礼品");
    }

    /**
     * 检查芝麻树是否已成熟：优先根据首页返回树状态判断；返回 true 表示已成熟。
     * 成熟后每日提醒一次用户去芝麻树兑换礼品，并记录当天成熟日期供账号列表显示标签。
     */
    private static boolean sesameTreeCheckMature(JSONObject result) {
        if (result == null) {
            return Status.hasFlagToday(SESAME_TREE_MATURE_REMINDER_FLAG);
        }
        boolean mature = sesameTreeIsMatureNode(result);
        JSONArray trees = result.optJSONArray("trees");
        if (!mature && trees != null && trees.length() > 0) {
            mature = sesameTreeIsMatureNode(trees.optJSONObject(0));
        }
        if (!mature) {
            mature = sesameTreeIsMatureNode(result.optJSONObject("currentTreeInfo"));
        }
        if (mature) {
            remindSesameTreeMature();
        } else {
            clearSesameTreeMatureDay();
        }
        return mature;
    }

    /** 记录当天成熟并每日提醒一次（日志 + 强制 Toast）。 */
    private static void remindSesameTreeMature() {
        String today = new SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(new Date());
        RuntimeInfo runtimeInfo = RuntimeInfo.getInstance();
        if (!today.equals(runtimeInfo.getString(SESAME_TREE_MATURE_DAY_KEY))) {
            runtimeInfo.put(SESAME_TREE_MATURE_DAY_KEY, today);
        }
        if (!Status.hasFlagToday(SESAME_TREE_MATURE_REMINDER_FLAG)) {
            Status.flagToday(SESAME_TREE_MATURE_REMINDER_FLAG);
            String msg = "芝麻树🌳已成熟，请去芝麻树兑换礼品";
            Log.member(msg);
            Toast.show(msg, true);
        }
    }

    /** 首页确认未成熟时清除账号列表的「芝麻树成熟」标签数据。 */
    private static void clearSesameTreeMatureDay() {
        RuntimeInfo runtimeInfo = RuntimeInfo.getInstance();
        if (!StringUtil.isEmpty(runtimeInfo.getString(SESAME_TREE_MATURE_DAY_KEY))) {
            runtimeInfo.put(SESAME_TREE_MATURE_DAY_KEY, "");
        }
    }

    private static boolean sesameTreeIsMatureNode(JSONObject node) {
        if (node == null) {
            return false;
        }
        for (String key : new String[]{"isMature", "mature", "isFullLevel", "fullLevel",
                "canExchange", "canExchangeGift", "canReceiveGift", "canGetGift", "canClaimGift"}) {
            if (node.optBoolean(key, false)) {
                return true;
            }
        }
        for (String key : new String[]{"treeStatus", "status", "treeState", "state", "stage"}) {
            String value = node.optString(key, "").toUpperCase();
            if (value.contains("MATURE") || value.contains("FULL") || value.contains("EXCHANGE")) {
                return true;
            }
        }
        return false;
    }

    private static JSONObject sesameTreeOptPath(JSONObject json, String first, String second) {
        if (json == null) {
            return null;
        }
        JSONObject parent = json.optJSONObject(first);
        return parent == null ? null : parent.optJSONObject(second);
    }

    /** 解析任务奖励名称，便于日志区分净化值/能量 */
    private static String sesameTreePrizeName(JSONObject task) {
        String result = "";
        try {
            JSONArray prizes = task.optJSONArray("validPrizeDetailDTO");
            if (prizes == null || prizes.length() == 0) {
                prizes = task.optJSONArray("prizeDetailDTOList");
            }
            if (prizes != null && prizes.length() > 0) {
                JSONObject prize = prizes.optJSONObject(0);
                JSONObject base = prize == null ? null : prize.optJSONObject("prizeBaseInfoDTO");
                if (base != null) {
                    String raw = base.optString("prizeName", "");
                    if (raw.contains("能量")) {
                        Matcher m = Pattern.compile("(森林)?能量(\\d+g?)").matcher(raw);
                        result = m.find() ? m.group(0) : raw;
                    } else if (raw.contains("净化值")) {
                        Matcher m = Pattern.compile("(\\d+净化值|净化值\\d+)").matcher(raw);
                        result = m.find() ? m.group(1) : raw;
                    } else {
                        result = raw;
                    }
                }
            }
            if (result.isEmpty()) {
                JSONObject ext = task.optJSONObject("taskExtProps");
                if (ext != null && ext.has("TASK_MORPHO_DETAIL")) {
                    JSONObject detail = new JSONObject(ext.getString("TASK_MORPHO_DETAIL"));
                    String value = detail.optString("finishOneTaskGetPurificationValue", "");
                    if (!value.isEmpty() && !"0".equals(value)) {
                        result = value + "净化值";
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return result;
    }

    private static JSONObject sesameTreeParse(String raw) {
        if (StringUtil.isEmpty(raw)) {
            return null;
        }
        try {
            return new JSONObject(raw);
        } catch (Throwable t) {
            return null;
        }
    }

    private static boolean sesameTreeIsOk(JSONObject json) {
        if (json == null) {
            return false;
        }
        if (json.optBoolean("success") || json.optBoolean("isSuccess")) {
            return true;
        }
        Object resultCode = json.opt("resultCode");
        if (resultCode == null) {
            return false;
        }
        String code = String.valueOf(resultCode).trim();
        return "SUCCESS".equalsIgnoreCase(code) || "100".equals(code) || "200".equals(code);
    }

    /** 命中安全验证：停止本轮芝麻树，记今日不再重试，并提示用户手动关闭。 */
    private boolean sesameTreeCheckRisk(JSONObject json) {
        if (json == null) {
            return false;
        }
        if (MessageUtil.isSecurityVerify(json)) {
            sesameTreeStoppedByRisk = true;
            Status.flagToday(SESAME_TREE_RISK_STOP_FLAG);
            String msg = "芝麻树🌳触发安全验证，已停止本轮，请到配置页手动关闭芝麻树相关开关";
            Log.member(msg);
            Toast.show("芝麻树触发安全验证，已停止，请手动关闭", true);
            return true;
        }
        return false;
    }

    private static void sesameTreeLogFailure(String action, JSONObject json) {
        String code = json.optString("resultCode", json.optString("errorCode", ""));
        String msg = json.optString("resultDesc", json.optString("errorMsg", json.optString("desc", "")));
        Log.member("芝麻树🌳" + action + "失败 " + code + (msg.isEmpty() ? "" : " " + msg));
    }


    public static void initMemberTaskListMap(boolean AutoAntMemberTaskList, boolean AutoMemberCreditSesameTaskList, boolean AntMemberTask, boolean sesameAlchemyGrainTask) {
        try {
            //初始化AntMemberTaskListMap
            AntMemberTaskListMap.load();
            Set<String> blackList = new HashSet<>();
            // 可继续添加更多黑名单任务
            
            Set<String> whiteList = new HashSet<>();// 从黑名单中移除该任务
            // 可继续添加更多白名单任务
            for (String task : blackList) {
                AntMemberTaskListMap.add(task, "");
            }
            
            JSONObject jo;
            if (AntMemberTask) {
                boolean hasNextPage = true;
                int page = 1;
                do {
                    jo = new JSONObject(AntMemberRpcCall.queryPointCert(page, 8));
                    TimeUtil.sleep(500);
                    if (!MessageUtil.checkResultCode(TAG, jo)) {
                        break;
                    }
                    hasNextPage = jo.optBoolean("hasNextPage");
                    page++;
                    JSONArray jaCertList = jo.optJSONArray("certList");
                    if (jaCertList == null) {
                        break;
                    }
                    for (int i = 0; i < jaCertList.length(); i++) {
                        JSONObject cert = jaCertList.optJSONObject(i);
                        if (cert == null) {
                            continue;
                        }
                        String bizTitle = cert.optString("bizTitle");
                        if (!bizTitle.isEmpty()) {
                            AntMemberTaskListMap.add(bizTitle, TaskIconUtil.extractIcon(cert));
                        }
                    }
                }
                while (hasNextPage);
                
                jo = new JSONObject(AntMemberRpcCall.queryAllStatusTaskList());
                if (MessageUtil.checkResultCode(TAG, jo)) {
                    JSONArray availableTaskList = jo.optJSONArray("availableTaskList");
                    if (availableTaskList != null) {
                        for (int i = 0; i < availableTaskList.length(); i++) {
                            JSONObject task = availableTaskList.optJSONObject(i);
                            JSONObject taskConfigInfo = task == null ? null : task.optJSONObject("taskConfigInfo");
                            String name = taskConfigInfo == null ? "" : taskConfigInfo.optString("name");
                            if (!name.isEmpty()) {
                                AntMemberTaskListMap.add(name, TaskIconUtil.extractIcon(taskConfigInfo));
                            }
                        }
                    }
                    JSONArray taskHistoryList = jo.optJSONArray("taskHistoryList");
                    if (taskHistoryList != null) {
                        for (int i = 0; i < taskHistoryList.length(); i++) {
                            JSONObject task = taskHistoryList.optJSONObject(i);
                            JSONObject taskConfigInfo = task == null ? null : task.optJSONObject("taskConfigInfo");
                            String name = taskConfigInfo == null ? "" : taskConfigInfo.optString("name");
                            if (!name.isEmpty()) {
                                AntMemberTaskListMap.add(name, TaskIconUtil.extractIcon(taskConfigInfo));
                            }
                        }
                    }
                }
                
                //保存任务到配置文件
                AntMemberTaskListMap.save();
                Log.member("同步任务🉑会员任务列表");
                
                //自动按模块初始化设定调整黑名单和白名单
                if (AutoAntMemberTaskList) {
                    // 初始化黑白名单（使用集合统一操作）
                    ConfigV2 config = ConfigV2.INSTANCE;
                    ModelFields antMember = config.getModelFieldsMap().get("AntMember");
                    SelectModelField AntMemberTaskList = (SelectModelField) antMember.get("AntMemberTaskList");
                    if (AntMemberTaskList == null) {
                        return;
                    }
                    
                    Set<String> currentValues = AntMemberTaskList.getValue();//该处直接返回列表地址
                    if (currentValues != null) {
                        for (String task : blackList) {
                            if (!currentValues.contains(task)) {
                                AntMemberTaskList.add(task, 0);
                            }
                        }
                        
                        // 3. 批量移除白名单任务（从现有列表中删除）
                        for (String task : whiteList) {
                            if (currentValues.contains(task)) {
                                currentValues.remove(task);
                            }
                        }
                    }
                    // 4. 保存配置
                    if (ConfigV2.save(UserIdMap.getCurrentUid(), false)) {
                        Log.member("黑白名单🈲会员任务自动设置: " + AntMemberTaskList.getValue());
                    }
                    else {
                        Log.member("会员任务黑白名单设置失败");
                        Log.error("会员任务黑白名单设置失败");
                    }
                }
            }
            //初始化MemberCreditSesameTaskListMap
            MemberCreditSesameTaskListMap.load();
            blackList = new HashSet<>();
            blackList.add("去淘金币逛一逛");
            blackList.add("坚持逛裹酱领福利");
            blackList.add("坚持签到领奖励");
            blackList.add("坚持看直播领福利");
            blackList.add("去雇佣芝麻大表鸽");
            blackList.add("完成旧衣回收得现金");
            blackList.add("0.1元起租会员攒粒");
            blackList.add("每日施肥领水果");
            blackList.add("去玩小游戏");
            // 可继续添加更多黑名单任务
            
            whiteList = new HashSet<>();// 从黑名单中移除该任务
            whiteList.add("逛一逛芝麻树");
            whiteList.add("浏览15秒视频广告");
            whiteList.add("逛15秒商品橱窗");
            whiteList.add("逛一逛集汗滴找现金");
            whiteList.add("去体验先用后付");
            whiteList.add("去抛竿钓鱼");
            whiteList.add("去参与花呗活动");
            whiteList.add("坚持攒保障金");
            whiteList.add("去领支付宝积分");
            whiteList.add("去浏览租赁大促会场");
            // 可继续添加更多白名单任务
            for (String task : blackList) {
                MemberCreditSesameTaskListMap.add(task, "");
            }
            
            // 芝麻粒任务列表（会员页）标题同步，受「芝麻粒任务|推荐黑白名单」开关控制
            if (AutoMemberCreditSesameTaskList) {
                jo = new JSONObject(AntMemberRpcCall.queryHome());
                if (MessageUtil.checkResultCode(TAG, jo)) {
                    JSONObject entrance = jo.getJSONObject("entrance");
                    if (entrance.optBoolean("openApp")) {
                        jo = new JSONObject(AntMemberRpcCall.CreditAccumulateStrategyRpcManager());
                        TimeUtil.sleep(300);
                        if (MessageUtil.checkResultCode(TAG, jo)) {
                            if (jo.has("data")) {
                                JSONObject data = jo.getJSONObject("data");
                                if (data.has("completeVOS")) {
                                    JSONArray completeVOS = data.getJSONArray("completeVOS");
                                    for (int i = 0; i < completeVOS.length(); i++) {
                                        JSONObject toCompleteVO = completeVOS.getJSONObject(i);
                                        String title = toCompleteVO.optString("title");
                                        if (title.isEmpty()) {
                                            continue;
                                        }
                                        MemberCreditSesameTaskListMap.add(title, TaskIconUtil.extractIcon(toCompleteVO));
                                    }
                                }
                                if (data.has("toCompleteVOS")) {
                                    JSONArray toCompleteVOS = data.getJSONArray("toCompleteVOS");
                                    for (int i = 0; i < toCompleteVOS.length(); i++) {
                                        JSONObject toCompleteVO = toCompleteVOS.getJSONObject(i);
                                        String title = toCompleteVO.optString("title");
                                        if (title.isEmpty()) {
                                            continue;
                                        }
                                        MemberCreditSesameTaskListMap.add(title, TaskIconUtil.extractIcon(toCompleteVO));
                                    }
                                }
                            }
                        }
                    }
                }
            }
            // 攒粒任务（炼金页）标题同步，受「芝麻粒|攒粒任务(炼金页)」功能开关控制
            if (sesameAlchemyGrainTask) {
                JSONObject alchemyJo = new JSONObject(AntMemberRpcCall.alchemyQueryTasks());
                TimeUtil.sleep(300);
                if (MessageUtil.checkResultCode(TAG, alchemyJo) && alchemyJo.has("data")) {
                    JSONObject alchemyData = alchemyJo.getJSONObject("data");
                    if (alchemyData.has("toCompleteVOS")) {
                        JSONArray alchemyTasks = alchemyData.getJSONArray("toCompleteVOS");
                        for (int i = 0; i < alchemyTasks.length(); i++) {
                            String grainTitle = alchemyTasks.getJSONObject(i).optString("title");
                            if (!grainTitle.isEmpty()) {
                                MemberCreditSesameTaskListMap.add(grainTitle, TaskIconUtil.extractIcon(alchemyTasks.getJSONObject(i)));
                            }
                        }
                    }
                }
            }
            //保存任务到配置文件
            MemberCreditSesameTaskListMap.save();
            Log.member("同步任务🉑会员芝麻信用任务芝麻粒列表");

            //自动按推荐黑白名单调整（会员页与炼金页共用同一个黑名单）
            if (AutoMemberCreditSesameTaskList) {
                // 初始化黑白名单（使用集合统一操作）
                ConfigV2 config = ConfigV2.INSTANCE;
                ModelFields antMember = config.getModelFieldsMap().get("AntMember");
                SelectModelField MemberCreditSesameTaskList = (SelectModelField) antMember.get("MemberCreditSesameTaskList");
                if (MemberCreditSesameTaskList == null) {
                    return;
                }

                Set<String> currentValues = MemberCreditSesameTaskList.getValue();//该处直接返回列表地址
                if (currentValues != null) {
                    for (String task : blackList) {
                        if (!currentValues.contains(task)) {
                            MemberCreditSesameTaskList.add(task, 0);
                        }
                    }

                    // 3. 批量移除白名单任务（从现有列表中删除）
                    for (String task : whiteList) {
                        if (currentValues.contains(task)) {
                            currentValues.remove(task);
                        }
                    }
                }
                // 4. 保存配置
                if (ConfigV2.save(UserIdMap.getCurrentUid(), false)) {
                    Log.member("黑白名单🈲会员芝麻信用任务芝麻粒自动设置: " + MemberCreditSesameTaskList.getValue());
                }
                else {
                    Log.member("会员芝麻信用任务芝麻粒黑白名单设置失败");
                    Log.error("会员芝麻信用任务芝麻粒黑白名单设置失败");
                }
            }
        }
        catch (Throwable t) {
            Log.error(TAG, "initMemberTaskListMap err:");
            Log.printStackTrace(TAG, t);
        }
    }
    
    private void memberSign() {
        try {
            if (!Status.hasFlagToday("member::sign")) {
                JSONObject jo = new JSONObject(AntMemberRpcCall.queryMemberSigninCalendar());
                TimeUtil.sleep(500);
                if (MessageUtil.checkResultCode(TAG, jo)) {
                    if (jo.getBoolean("autoSignInSuccess")) {
                        Log.member("会员任务📅签到[坚持" + jo.getString("signinSumDay") + "天]#获得[" + jo.getString("signinPoint") + "积分]");
                    }
                    Status.flagToday("member::sign");
                }
            }
        }
        catch (Throwable t) {
            Log.error(TAG, "memberSign err:");
            Log.printStackTrace(TAG, t);
        }
    }
    
    private void queryPointCert(int page, int pageSize) {
        try {
            JSONObject jo = new JSONObject(AntMemberRpcCall.queryPointCert(page, pageSize));
            TimeUtil.sleep(500);
            if (!MessageUtil.checkResultCode(TAG, jo)) {
                return;
            }
            boolean hasNextPage = jo.getBoolean("hasNextPage");
            JSONArray jaCertList = jo.getJSONArray("certList");
            for (int i = 0; i < jaCertList.length(); i++) {
                jo = jaCertList.getJSONObject(i);
                String bizTitle = jo.getString("bizTitle");
                //黑名单任务跳过
                if (AntMemberTaskList.getValue().contains(bizTitle)) {
                    continue;
                }
                String id = jo.getString("id");
                int pointAmount = jo.getInt("pointAmount");
                jo = new JSONObject(AntMemberRpcCall.receivePointByUser(id));
                if (MessageUtil.checkResultCode(TAG, jo)) {
                    Log.member("会员任务🎖️领取[" + bizTitle + "]奖励#获得[" + pointAmount + "积分]");
                }
            }
            if (hasNextPage) {
                queryPointCert(page + 1, pageSize);
            }
        }
        catch (Throwable t) {
            Log.error(TAG, "queryPointCert err:");
            Log.printStackTrace(TAG, t);
        }
    }
    
    /**
     * 做任务赚积分
     */
    private void signPageTaskList() {
        signPageTaskList(false, AntMemberTaskList.getValue());
    }

    /**
     * @param adOnly    true=只处理广告任务（C0020）；false=普通会员任务（广告任务交给广告路径）
     * @param blacklist 该路径的黑名单
     */
    private void signPageTaskList(boolean adOnly, Set<String> blacklist) {
        try {
            do {
                JSONObject jo = new JSONObject(AntMemberRpcCall.signPageTaskList());
                TimeUtil.sleep(500);
                boolean doubleCheck = false;
                if (!MessageUtil.checkResultCode(TAG + " signPageTaskList", jo)) {
                    return;
                }
                if (!jo.has("categoryTaskList")) {
                    return;
                }
                JSONArray categoryTaskList = jo.getJSONArray("categoryTaskList");
                for (int i = 0; i < categoryTaskList.length(); i++) {
                    jo = categoryTaskList.getJSONObject(i);
                    JSONArray taskList = jo.getJSONArray("taskList");
                    String type = jo.getString("type");
                    if (Objects.equals("BROWSE", type)) {
                        registerTaskListCandidates(taskList);
                        doubleCheck = doBrowseTask(taskList, adOnly, blacklist);
                    }
                    else if (!adOnly) {
                        ExtensionsHandle.handleAlphaRequest("antMember", "doMoreTask", jo);
                    }
                }
                if (doubleCheck) {
                    continue;
                }
                break;
            }
            while (true);
        }
        catch (Throwable t) {
            Log.error(TAG, "signPageTaskList err:");
            Log.printStackTrace(TAG, t);
        }
    }

    /** 登记任务名到会员任务黑名单候选（广告任务不在其它列表里，否则设置页选不到） */
    private void registerTaskListCandidates(JSONArray taskList) {
        try {
            boolean changed = false;
            for (int j = 0; j < taskList.length(); j++) {
                JSONObject task = taskList.optJSONObject(j);
                JSONObject cfg = task == null ? null : task.optJSONObject("taskConfigInfo");
                if (cfg == null && task != null) {
                    cfg = task.optJSONObject("simpleTaskConfig");
                }
                if (cfg == null) {
                    continue;
                }
                String taskName = cfg.optString("name", "");
                if (taskName.isEmpty()) {
                    taskName = cfg.optString("title", "");
                }
                if (!taskName.isEmpty() && AntMemberTaskListMap.get(taskName) == null) {
                    AntMemberTaskListMap.add(taskName, taskName);
                    changed = true;
                }
            }
            if (changed) {
                AntMemberTaskListMap.save();
            }
        } catch (Throwable t) {
            Log.error(TAG, "registerTaskListCandidates err:");
            Log.printStackTrace(TAG, t);
        }
    }
    
    /**
     * 查询所有状态任务列表
     */
    private void queryAllStatusTaskList() {
        queryAllStatusTaskList(false, AntMemberTaskList.getValue());
    }

    private void queryAllStatusTaskList(boolean adOnly, Set<String> blacklist) {
        try {
            JSONObject jo = new JSONObject(adOnly
                    ? AntMemberRpcCall.queryAllStatusTaskListAd()
                    : AntMemberRpcCall.queryAllStatusTaskList());
            TimeUtil.sleep(500);
            if (!MessageUtil.checkResultCode(TAG, jo)) {
                return;
            }
            JSONArray availableTaskList = jo.getJSONArray("availableTaskList");
            if (doBrowseTask(availableTaskList, adOnly, blacklist)) {
                queryAllStatusTaskList(adOnly, blacklist);
            }
        }
        catch (Throwable t) {
            Log.error(TAG, "queryAllStatusTaskList err:");
            Log.printStackTrace(TAG, t);
        }
    }
    
    // 生活记录
    private void promise() {
        try {
            JSONObject jo = new JSONObject(AntMemberRpcCall.promiseQueryHome());
            if (!MessageUtil.checkResultCode(TAG, jo)) {
                return;
            }
            jo = jo.getJSONObject("data");
            JSONArray promiseSimpleTemplates = jo.getJSONArray("promiseSimpleTemplates");
            //先加载历史模板, 避免保存时覆盖已收集条目
            PromiseSimpleTemplateIdMap.load(UserIdMap.getCurrentUid());
            for (int i = 0; i < promiseSimpleTemplates.length(); i++) {
                jo = promiseSimpleTemplates.getJSONObject(i);
                String templateId = jo.getString("templateId");
                String promiseName = jo.getString("promiseName");
                String status = jo.getString("status");
                if ("un_join".equals(status) && promiseList.getValue().contains(templateId)) {
                    promiseJoin(querySingleTemplate(templateId));
                }
                PromiseSimpleTemplateIdMap.add(templateId, promiseName);
            }
            PromiseSimpleTemplateIdMap.save(UserIdMap.getCurrentUid());
        }
        catch (Throwable t) {
            Log.error(TAG, "promise err:");
            Log.printStackTrace(TAG, t);
        }
    }
    
    private JSONObject querySingleTemplate(String templateId) {
        try {
            JSONObject jo = new JSONObject(AntMemberRpcCall.querySingleTemplate(templateId));
            if (!MessageUtil.checkResultCode(TAG, jo)) {
                return null;
            }
            jo = jo.getJSONObject("data");
            JSONObject result = new JSONObject();
            
            result.put("joinFromOuter", false);
            result.put("templateId", jo.getString("templateId"));
            result.put("autoRenewStatus", Boolean.valueOf(jo.getString("autoRenewStatus")));
            
            JSONObject joinGuarantyRule = jo.getJSONObject("joinGuarantyRule");
            joinGuarantyRule.put("selectValue", joinGuarantyRule.getJSONArray("canSelectValues").getString(0));
            joinGuarantyRule.remove("canSelectValues");
            result.put("joinGuarantyRule", joinGuarantyRule);
            
            JSONObject joinRule = jo.getJSONObject("joinRule");
            joinRule.put("selectValue", joinRule.getJSONArray("canSelectValues").getString(0));
            joinRule.remove("joinRule");
            result.put("joinRule", joinRule);
            
            JSONObject periodTargetRule = jo.getJSONObject("periodTargetRule");
            periodTargetRule.put("selectValue", periodTargetRule.getJSONArray("canSelectValues").getString(0));
            periodTargetRule.remove("canSelectValues");
            result.put("periodTargetRule", periodTargetRule);
            
            JSONObject dataSourceRule = jo.getJSONObject("dataSourceRule");
            dataSourceRule.put("selectValue", dataSourceRule.getJSONArray("canSelectValues").getJSONObject(0).getString("merchantId"));
            dataSourceRule.remove("canSelectValues");
            result.put("dataSourceRule", dataSourceRule);
            return result;
        }
        catch (Throwable t) {
            Log.error(TAG, "querySingleTemplate err:");
            Log.printStackTrace(TAG, t);
        }
        return null;
    }
    
    private void promiseJoin(JSONObject data) {
        if (data == null) {
            return;
        }
        try {
            JSONObject jo = new JSONObject(AntMemberRpcCall.promiseJoin(data));
            if (!MessageUtil.checkResultCode(TAG, jo)) {
                return;
            }
            jo = jo.getJSONObject("data");
            String promiseName = jo.getString("promiseName");
            Log.member("生活记录📝加入[" + promiseName + "]");
            // 加入成功后推送打卡（joinActivity→pushActivity 即完成任务）
            String recordId = jo.optString("recordId");
            if (!recordId.isEmpty()) {
                JSONObject pushJo = new JSONObject(AntMemberRpcCall.promisePushActivity(recordId));
                if (MessageUtil.checkResultCode(TAG, pushJo)) {
                    Log.member("生活记录✅打卡[" + promiseName + "]");
                }
            }
        }
        catch (Throwable t) {
            Log.error(TAG, "promiseJoin err:");
            Log.printStackTrace(TAG, t);
        }
    }
    
    // 查询持续做明细任务
    private JSONObject promiseQueryDetail(String recordId) throws JSONException {
        JSONObject jo = new JSONObject(AntMemberRpcCall.promiseQueryDetail(recordId));
        if (!jo.optBoolean("success")) {
            return null;
        }
        return jo;
    }
    
    // 蚂蚁积分-做浏览任务（会员任务与会员广告任务共用，按 adOnly 分流）
    private Boolean doBrowseTask(JSONArray taskList, boolean adOnly, Set<String> blacklist) {
        boolean doubleCheck = false;
        try {
            for (int i = 0; i < taskList.length(); i++) {
                try {
                    JSONObject task = taskList.getJSONObject(i);
                    if (task.getBoolean("hybrid")) {
                        int periodCurrentCount = Integer.parseInt(task.getJSONObject("extInfo").getString("PERIOD_CURRENT_COUNT"));
                        int periodTargetCount = Integer.parseInt(task.getJSONObject("extInfo").getString("PERIOD_TARGET_COUNT"));
                        int count = periodTargetCount > periodCurrentCount ? periodTargetCount - periodCurrentCount : 0;
                        if (count > 0) {
                            doubleCheck = doubleCheck || doBrowseTask(task, periodTargetCount, periodTargetCount, adOnly, blacklist);
                        }
                    }
                    else {
                        doubleCheck = doubleCheck || doBrowseTask(task, 1, 1, adOnly, blacklist);
                    }
                }
                catch (Throwable itemErr) {
                    // 单个任务字段异常(extInfo非数字等)不中断整批任务
                    Log.error(TAG, "doBrowseTask item err:");
                    Log.printStackTrace(TAG, itemErr);
                }
            }
        }
        catch (Throwable t) {
            Log.error(TAG, "doBrowseTask err:");
            Log.printStackTrace(TAG, t);
        }
        return doubleCheck;
    }
    
    private Boolean doBrowseTask(JSONObject task, int left, int right, boolean adOnly, Set<String> blacklist) {
        boolean doubleCheck = false;
        try {
            // 旧结构 taskConfigInfo(name/id/awardParam/targetBusiness)；新结构 simpleTaskConfig(title/configId/stageVOList) 且 targetBusiness 提到 task 顶层
            JSONObject taskConfigInfo = task.optJSONObject("taskConfigInfo");
            JSONObject simpleTaskConfig = task.optJSONObject("simpleTaskConfig");
            JSONObject config = taskConfigInfo != null ? taskConfigInfo : simpleTaskConfig;
            if (config == null) {
                Log.member("会员任务⏭️跳过#缺少任务配置");
                return false;
            }
            String name = config.optString("name", "");
            if (name.isEmpty()) {
                name = config.optString("title", "");
            }
            //黑名单任务跳过
            if (blacklist != null && blacklist.contains(name)) {
                return false;
            }
            Long id = config.has("id") ? config.optLong("id") : config.optLong("configId");
            String awardParamPoint = taskAwardPoint(config);
            JSONArray targetBusinessArr = config.optJSONArray("targetBusiness");
            if (targetBusinessArr == null || targetBusinessArr.length() == 0) {
                targetBusinessArr = task.optJSONArray("targetBusiness");
            }
            if (targetBusinessArr == null || targetBusinessArr.length() == 0) {
                String tb = task.optString("targetBusiness", "");
                if (!tb.isEmpty()) {
                    targetBusinessArr = new JSONArray().put(tb);
                }
            }
            // 广告任务判定：adTask=true 且无 targetBusiness
            boolean isAd = task.optBoolean("adTask") && (targetBusinessArr == null || targetBusinessArr.length() == 0);
            if (adOnly) {
                if (!isAd) {
                    return false;
                }
            } else {
                if (isAd) {
                    return false;
                }
            }
            if (targetBusinessArr == null || targetBusinessArr.length() == 0) {
                if (isAd) {
                    return doAdTask(task, config, name, awardParamPoint);
                }
                Log.member("会员任务⏭️跳过[" + name + "]#无 targetBusiness 配置");
                return false;
            }
            String targetBusiness = targetBusinessArr.getString(0);
            String[] targetBusinessArray = targetBusiness.split("#");
            // 与 executeTask 的 bizType=BROWSE 对应，仅处理浏览类任务
            if (targetBusinessArray.length < 2 || !"BROWSE".equals(targetBusinessArray[0])) {
                String bizType = targetBusinessArray.length > 0 ? targetBusinessArray[0] : "";
                if (!Status.hasFlagToday("antmember::skipBizType::" + name)) {
                    Log.member("会员任务⏭️跳过[" + name + "]#非浏览类任务(" + bizType + ")");
                    Status.flagToday("antmember::skipBizType::" + name);
                }
                return false;
            }
            for (int i = left; i <= right; i++) {
                JSONObject jo = new JSONObject(AntMemberRpcCall.applyTask(name, id));
                TimeUtil.sleep(300);
                if (!MessageUtil.checkResultCode(TAG, jo)) {
                    MessageUtil.checkResultCodeAndMarkTaskBlackList("AntMemberTaskList", name, jo);
                    continue;
                }
                String bizParam;
                String bizSubType;
                if (targetBusinessArray.length > 2) {
                    bizParam = targetBusinessArray[2];
                    bizSubType = targetBusinessArray[1];
                }
                else {
                    bizParam = targetBusinessArray[1];
                    bizSubType = targetBusinessArray[0];
                }
                jo = new JSONObject(AntMemberRpcCall.executeTask(bizParam, bizSubType));
                TimeUtil.sleep(300);
                if (!MessageUtil.checkResultCode(TAG, jo)) {
                    MessageUtil.checkResultCodeAndMarkTaskBlackList("AntMemberTaskList", name, jo);
                    continue;
                }
                String ex = left == right && left == 1 ? "" : "(" + (i + 1) + "/" + right + ")";
                Log.member("会员任务🎖️完成[" + name + ex + "]#获得[" + awardParamPoint + "积分]");
                doubleCheck = true;
            }
        }
        catch (Throwable t) {
            Log.error(TAG, "doBrowseTask err:");
            Log.printStackTrace(TAG, t);
        }
        return doubleCheck;
    }

    /** 广告任务(C0020)：申请(applyAdTask) -> 等待浏览时长 -> 完成(finishAdTask) */
    private Boolean doAdTask(JSONObject task, JSONObject config, String name, String awardParamPoint) {
        try {
            JSONObject extMap = task.optJSONObject("lightsAdExtMap");
            if (extMap == null) {
                Log.record("会员广告任务⏭️跳过[" + name + "]#广告任务缺少扩展参数");
                return false;
            }
            String bizId = extMap.optString("bizId", "");
            String adId = extMap.optString("adId", "");
            if (bizId.isEmpty() || adId.isEmpty()) {
                Log.record("会员广告任务⏭️跳过[" + name + "]#广告任务缺少bizId/adId");
                return false;
            }
            int awardNum = 0;
            try {
                awardNum = Integer.parseInt(awardParamPoint);
            } catch (Throwable ignored) {
            }
            JSONObject applyJo = new JSONObject(AntMemberRpcCall.applyAdTask(bizId, adId, awardNum, extMap));
            if (!isAdTaskOk(applyJo)) {
                Log.record("会员广告任务⏭️跳过[" + name + "]#广告任务申请失败");
                return false;
            }
            // 广告任务需浏览一段时间(约15秒)后才能完成
            int browseSeconds = config.optInt("browseSeconds", 15);
            TimeUtil.sleep(Math.max(browseSeconds, 15) * 1000L);
            JSONObject finishJo = new JSONObject(AntMemberRpcCall.finishAdTask(bizId));
            if (!isAdTaskOk(finishJo)) {
                Log.record("会员广告任务⏭️跳过[" + name + "]#广告任务完成失败");
                return false;
            }
            Log.other("会员广告任务🎖️完成[" + name + "]#获得[" + awardNum + "积分]");
            return true;
        } catch (Throwable t) {
            Log.err(TAG, "doAdTask err:", t);
        }
        return false;
    }

    private boolean isAdTaskOk(JSONObject jo) {
        return jo != null && (jo.optBoolean("success") || "SUCCESS".equals(jo.optString("resultCode")));
    }

    /** 任务积分：旧结构 awardParam.awardParamPoint，新结构 stageVOList[0].awardParam.awardParamPoint */
    private String taskAwardPoint(JSONObject config) {
        JSONObject awardParam = config.optJSONObject("awardParam");
        if (awardParam != null) {
            return awardParam.optString("awardParamPoint", "");
        }
        JSONArray stageVOList = config.optJSONArray("stageVOList");
        if (stageVOList != null && stageVOList.length() > 0) {
            JSONObject stage = stageVOList.optJSONObject(0);
            if (stage != null) {
                JSONObject stageAwardParam = stage.optJSONObject("awardParam");
                if (stageAwardParam != null) {
                    return stageAwardParam.optString("awardParamPoint", "");
                }
            }
        }
        return "";
    }
    
    private void goldTicket() {
        try {
            boolean doSignIn = enableGoldTicketSign.getValue();
            boolean doTask = enableGoldTicketBrowse.getValue();
            boolean doConsume = enableGoldTicketConsume.getValue();
            if (!doSignIn && !doTask && !doConsume) {
                return;
            }
            // 收取随签到：待收的票是签到等行为攒下的，归在「签到」这一路
            boolean needCollect = doSignIn && !Status.hasFlagToday("goldTicket::collect");
            boolean needSignIn = doSignIn && !Status.hasFlagToday("goldTicket::sign");
            boolean needHomeCheck = doTask && !Status.hasFlagToday("goldTicket::home");
            boolean needWelfare = doTask && !Status.hasFlagToday("goldTicket::welfare");
            boolean needConsume = doConsume && !Status.hasFlagToday("goldTicket::consume");
            if (!needCollect && !needSignIn && !needHomeCheck && !needWelfare && !needConsume) {
                Log.i("黄金票🎫[今日已处理，跳过]");
                return;
            }
            Log.i("黄金票🎫[开始执行]");
            // 先把预置黑名单落进字段值：任务处理是在循环里读该字段的，晚一步就会先发请求再拉黑
            syncGoldTicketCandidates(null);
            JSONObject home = null;
            if (needCollect || needSignIn || needHomeCheck) {
                home = queryGoldTicketHome();
            }
            if (needCollect || needSignIn) {
                if (home == null) {
                    Log.error("黄金票🎫[首页查询失败]跳过签到与收取");
                } else {
                    if (needCollect) {
                        doGoldTicketCollect(home);
                        Status.flagToday("goldTicket::collect");
                    }
                    if (needSignIn && doGoldTicketSignIn(home)) {
                        Status.flagToday("goldTicket::sign");
                    }
                }
            }
            // 首页与福利中心的任务列表有重叠，本轮已提交过的任务名记在这里，避免重复提交
            Set<String> handledTitles = new HashSet<>();
            if (needHomeCheck) {
                if (home == null) {
                    Log.error("黄金票🎫[首页查询失败]跳过任务扫描");
                } else if (handleGoldTicketHomeTasks(home, handledTitles)) {
                    Status.flagToday("goldTicket::home");
                }
            }
            if (needWelfare) {
                if (handleGoldTicketWelfareTasks(handledTitles)) {
                    Status.flagToday("goldTicket::welfare");
                }
            }
            if (needConsume) {
                doGoldTicketConsume();
            }
        } catch (Throwable t) {
            Log.printStackTrace(TAG, t);
        }
    }

    /**
     * 黄金票系接口只返回 success:true（无 desc / resultCode），而 checkResultCode 要求 desc="处理成功"，
     * 会把这些响应全部误判为失败；故这里以 success/isSuccess 为准，再回退通用判定。
     */
    private static boolean goldTicketOk(String tag, JSONObject jo) {
        if (jo == null) {
            return false;
        }
        if (jo.optBoolean("success") || jo.optBoolean("isSuccess")) {
            return true;
        }
        return MessageUtil.checkResultCode(tag, jo);
    }

    private JSONObject queryGoldTicketHome() {
        try {
            String res = AntMemberRpcCall.queryGoldTicketHome();
            if (res == null || res.isEmpty()) {
                return null;
            }
            JSONObject jo = new JSONObject(res);
            if (!goldTicketOk(TAG, jo)) {
                return null;
            }
            return jo;
        } catch (Throwable t) {
            Log.printStackTrace(TAG, t);
            return null;
        }
    }

    private JSONObject getGoldTicketAssetInfo(JSONObject home) {
        if (home == null) {
            return null;
        }
        // 首页响应在 result.upsertData.assetInfo 下，旧的 result.assetInfo 作兜底
        JSONObject asset = home.optJSONObject("assetInfo");
        if (asset == null) {
            JSONObject result = home.optJSONObject("result");
            if (result != null) {
                JSONObject upsertData = result.optJSONObject("upsertData");
                if (upsertData != null) {
                    asset = upsertData.optJSONObject("assetInfo");
                }
                if (asset == null) {
                    asset = result.optJSONObject("assetInfo");
                }
            }
        }
        return asset;
    }

    private boolean doGoldTicketSignIn(JSONObject home) {
        try {
            JSONObject assetInfo = getGoldTicketAssetInfo(home);
            boolean canSign = assetInfo != null && assetInfo.optBoolean("canSign", false);
            if (!canSign) {
                Log.i("黄金票🎫[今日已签到]");
                return true;
            }
            Log.i("黄金票🎫[准备签到]");
            boolean signSuccess = false;
            int collectCount = doGoldTicketIndexCollect("签到尝试");
            JSONObject refreshed = queryGoldTicketHome();
            if (refreshed != null) {
                JSONObject ra = getGoldTicketAssetInfo(refreshed);
                boolean stillCanSign = ra != null && ra.optBoolean("canSign", false);
                if (!stillCanSign) {
                    refreshGoldTicketWelfareCenter("首页收取签到");
                    Log.other(collectCount > 0 ? "黄金票🎫[签到成功]#通过首页收取完成签到" : "黄金票🎫[签到成功]");
                    signSuccess = true;
                }
            }
            if (!signSuccess) {
                String signRes = AntMemberRpcCall.welfareCenterTrigger("SIGN");
                if (signRes != null && !signRes.isEmpty()) {
                    JSONObject signJson = new JSONObject(signRes);
                    if (goldTicketOk(TAG, signJson)) {
                        JSONObject signResult = signJson.optJSONObject("result");
                        String amount = "";
                        if (signResult != null) {
                            JSONObject prize = signResult.optJSONObject("prize");
                            if (prize != null) {
                                amount = prize.optString("amount");
                            }
                        }
                        refreshGoldTicketWelfareCenter("签到");
                        JSONObject refreshed2 = queryGoldTicketHome();
                        JSONObject ra2 = refreshed2 != null ? getGoldTicketAssetInfo(refreshed2) : null;
                        signSuccess = refreshed2 != null && (ra2 == null || !ra2.optBoolean("canSign", false));
                        if (signSuccess || (amount != null && !amount.isEmpty())) {
                            Log.other(amount != null && !amount.isEmpty()
                                    ? "黄金票🎫[签到成功]#获得[" + amount + "]" : "黄金票🎫[签到成功]");
                            signSuccess = true;
                        }
                    }
                }
            }
            if (!signSuccess) {
                Log.error("黄金票🎫[签到失败]未找到可用签到返回");
            }
            return signSuccess;
        } catch (Throwable t) {
            Log.printStackTrace(TAG, t);
            return false;
        }
    }

    private int doGoldTicketIndexCollect(String source) {
        String needleResponse = AntMemberRpcCall.goldTicketIndexCollect();
        if (needleResponse != null && !needleResponse.isEmpty()) {
            return logGoldTicketCollectResponse(needleResponse, source);
        }
        return logGoldTicketCollectResponse(AntMemberRpcCall.goldBillCollect(), source + "-旧版兼容");
    }

    private boolean refreshGoldTicketWelfareCenter(String source) {
        try {
            String updateResponse = AntMemberRpcCall.welfareCenterUpdate(9);
            if (updateResponse == null || updateResponse.isEmpty()) {
                Log.error("黄金票🎫[" + source + "]福利中心刷新无返回");
                return false;
            }
            JSONObject updateJson = new JSONObject(updateResponse);
            if (!goldTicketOk(TAG, updateJson)) {
                Log.error("黄金票🎫[" + source + "]福利中心刷新失败："
                        + updateJson.optString("resultDesc", updateJson.optString("memo")));
                return false;
            }
            return true;
        } catch (Throwable t) {
            Log.printStackTrace(TAG, t);
            return false;
        }
    }

    private int logGoldTicketCollectResponse(String response, String source) {
        if (response == null || response.isEmpty()) {
            return 0;
        }
        try {
            JSONObject collectJson = new JSONObject(response);
            if (!goldTicketOk(TAG, collectJson)) {
                String message = collectJson.optString("resultDesc", collectJson.optString("memo"));
                if (message != null && !message.isEmpty()) {
                    Log.other("黄金票🎫[" + source + "]" + message);
                }
                return 0;
            }
            JSONObject result = collectJson.optJSONObject("result");
            if (result == null) {
                return 0;
            }
            JSONArray collectedList = result.optJSONArray("collectedList");
            if (collectedList == null) {
                return 0;
            }
            int count = 0;
            for (int i = 0; i < collectedList.length(); i++) {
                String item = collectedList.optString(i);
                if (item == null || item.isEmpty()) {
                    continue;
                }
                count++;
                Log.other("黄金票🎫[" + source + "]#" + item);
            }
            if (count > 0) {
                JSONObject collectedCamp = result.optJSONObject("collectedCamp");
                String totalAmount = collectedCamp != null ? collectedCamp.optString("amount") : "";
                if (totalAmount != null && !totalAmount.isEmpty()) {
                    Log.other("黄金票🎫[" + source + "]#本次共得[" + totalAmount + "]份");
                }
            }
            return count;
        } catch (Throwable t) {
            Log.printStackTrace(TAG, t);
            return 0;
        }
    }

    private void doGoldTicketCollect(JSONObject home) {
        try {
            JSONObject assetInfo = getGoldTicketAssetInfo(home);
            JSONObject toBeCollectInfo = assetInfo != null ? assetInfo.optJSONObject("toBeCollectInfo") : null;
            int totalProfitValue = toBeCollectInfo != null ? toBeCollectInfo.optInt("totalProfitValue", 0) : 0;
            if (totalProfitValue <= 0) {
                return;
            }
            int collectCount = doGoldTicketIndexCollect("场景收取");
            if (collectCount == 0) {
                Log.i("黄金票🎫[场景收取]暂无可领取奖励");
            }
        } catch (Throwable t) {
            Log.printStackTrace(TAG, t);
        }
    }

    private String goldTicketPushLastResponse;

    /**
     * 汇总黄金票任务黑名单：字段值集合（+ 空预置），写回字段值并返回。
     * 供 goldTicket() 开头调用（null 表示仅同步不新增），以及任务处理中按真实标题动态拉黑。
     */
    private Set<String> syncGoldTicketCandidates(Set<String> blackList) {
        Set<String> merged = new HashSet<>();
        if (blackList != null) {
            merged.addAll(blackList);
        }
        if (!AutoGoldTicketTaskList.getValue()) {
            return merged;
        }
        merged.addAll(GoldTicketTaskList.getValue());
        GoldTicketTaskList.setValue(new LinkedHashSet<>(merged));
        return merged;
    }

    private boolean isGoldTicketRewardReady(String status) {
        return "TO_RECEIVE".equals(status) || "WAIT_RECEIVE".equals(status)
                || "FINISHED".equals(status) || "COMPLETE".equals(status);
    }

    private boolean isGoldTicketSignupRequired(String status) {
        return "NONE_SIGNUP".equals(status) || "SIGNUP_EXPIRED".equals(status);
    }

    private JSONArray extractGoldTicketHomeTodoTasks(JSONObject home) {
        // 首页响应在 result.upsertData.task 下，旧的 result.task 作兜底
        JSONObject task = home.optJSONObject("task");
        if (task == null) {
            JSONObject result = home.optJSONObject("result");
            if (result != null) {
                JSONObject upsertData = result.optJSONObject("upsertData");
                if (upsertData != null) {
                    task = upsertData.optJSONObject("task");
                }
                if (task == null) {
                    task = result.optJSONObject("task");
                }
            }
        }
        if (task == null) {
            return new JSONArray();
        }
        JSONObject tasks = task.optJSONObject("tasks");
        if (tasks == null) {
            return new JSONArray();
        }
        JSONArray todo = tasks.optJSONArray("todo");
        return todo != null ? todo : new JSONArray();
    }

    private JSONArray queryGoldTicketWelfareTodoTasks() {
        try {
            String welfareResponse = AntMemberRpcCall.queryWelfareHome();
            if (welfareResponse == null || welfareResponse.isEmpty()) {
                return null;
            }
            JSONObject welfareJson = new JSONObject(welfareResponse);
            if (!goldTicketOk(TAG, welfareJson)) {
                return null;
            }
            JSONObject result = welfareJson.optJSONObject("result");
            if (result == null) {
                return null;
            }
            JSONObject goldbillTasks = result.optJSONObject("goldbillTasks");
            if (goldbillTasks == null) {
                return new JSONArray();
            }
            JSONArray todo = goldbillTasks.optJSONArray("todo");
            return todo != null ? todo : new JSONArray();
        } catch (Throwable t) {
            Log.printStackTrace(TAG, t);
            return null;
        }
    }

    private boolean pushGoldTicketTask(String taskId, String action) {
        try {
            String response = AntMemberRpcCall.taskQueryPush(taskId);
            goldTicketPushLastResponse = response;
            if (response == null || response.isEmpty()) {
                return false;
            }
            JSONObject result = new JSONObject(response);
            if (!goldTicketOk(TAG, result)) {
                return false;
            }
            JSONObject r = result.optJSONObject("result");
            JSONObject pushResult = r != null ? r.optJSONObject("pushResult") : null;
            boolean done = pushResult != null ? pushResult.optBoolean("done", true) : true;
            return done;
        } catch (Throwable t) {
            Log.printStackTrace(TAG, t);
            return false;
        }
    }

    /**
     * 从 push 响应的原始文本里抠任务标题：push 接口不回传标题，标题在响应中多以
     * {@code "taskName":"xxx"} 形式出现；抠不到就用 taskId 兜底。
     */
    private String parseGoldTicket(String taskId) {
        String res = goldTicketPushLastResponse;
        if (res != null && !res.isEmpty()) {
            String key = "\"taskName\":\"";
            int idx = res.indexOf(key);
            if (idx >= 0) {
                int start = idx + key.length();
                int end = res.indexOf('"', start);
                if (end > start) {
                    return res.substring(start, end);
                }
            }
        }
        return taskId;
    }

    /**
     * 把任务标题并入黄金票黑名单（字段值），并落盘。
     */
    private void markGoldTicketBlackList(String taskId) {
        if (!AutoGoldTicketTaskList.getValue()) {
            return;
        }
        String title = parseGoldTicket(taskId);
        Set<String> blackList = GoldTicketTaskList.getValue();
        blackList.add(title);
        syncGoldTicketCandidates(blackList);
        ConfigV2.save(UserIdMap.getCurrentUid(), false);
        Log.other("黄金票🙈[自动拉黑]#" + title);
    }

    /**
     * 未完成项计数；列表自身可能含同名重复项，按任务名去重后再数。
     * 本轮已提交过的与黑名单内的都不计入：前者推送后不会立即置 RECEIVE_SUCCESS，
     * 后者是主动不做；两者若计入会永远残留、当日完成标记永不置位，导致每轮重扫重发。
     */
    private int countGoldTicketPendingAutoTasks(JSONArray todo, Set<String> handledTitles, Set<String> blackList) {
        if (todo == null || todo.length() == 0) {
            return 0;
        }
        Set<String> titles = new LinkedHashSet<>();
        for (int i = 0; i < todo.length(); i++) {
            JSONObject task = todo.optJSONObject(i);
            if (task == null) {
                continue;
            }
            if (!"RECEIVE_SUCCESS".equalsIgnoreCase(task.optString("taskProcessStatus"))) {
                String title = task.optString("title", task.optString("taskId"));
                if (handledTitles != null && handledTitles.contains(title)) {
                    continue;
                }
                if (blackList != null && blackList.contains(title)) {
                    continue;
                }
                titles.add(title);
            }
        }
        return titles.size();
    }

    /** 登记黄金票任务标题到黑名单候选（Love 未填候选，这里补上，配置页能选） */
    private void registerGoldTicketCandidates(JSONArray todo) {
        try {
            if (todo == null || todo.length() == 0) {
                return;
            }
            GoldTicketTaskListMap.load();
            boolean changed = false;
            for (int i = 0; i < todo.length(); i++) {
                JSONObject task = todo.optJSONObject(i);
                if (task == null) {
                    continue;
                }
                String title = task.optString("title", task.optString("taskId"));
                if (!title.isEmpty() && GoldTicketTaskListMap.get(title) == null) {
                    GoldTicketTaskListMap.add(title, title);
                    changed = true;
                }
            }
            if (changed) {
                GoldTicketTaskListMap.save();
                AlipayGoldTicketTaskList.clear();
            }
        } catch (Throwable t) {
            Log.printStackTrace(TAG, t);
        }
    }

    /**
     * 处理黄金票任务列表（首页 / 福利中心共用）。
     * 任务按需做：可自动闭环的直接做；已知需真实付款/浏览的做不了，按标题拉黑并跳过。
     * 首页与福利中心任务有重叠，title 已做过的本轮不再重复提交。
     */
    private int processGoldTicketTasks(JSONArray todo, String source, Set<String> handledTitles) {
        if (todo == null || todo.length() == 0) {
            return 0;
        }
        int pending = 0;
        for (int i = 0; i < todo.length(); i++) {
            JSONObject task = todo.optJSONObject(i);
            if (task == null) {
                continue;
            }
            String taskId = task.optString("taskId");
            String title = task.optString("title", taskId);
            String status = task.optString("taskProcessStatus");
            if (GoldTicketTaskList.getValue().contains(title)) {
                continue;
            }
            if (handledTitles.contains(title)) {
                continue;
            }
            if (isGoldTicketRewardReady(status)) {
                if (pushGoldTicketTask(taskId, "receive")) {
                    Log.other("黄金票🙈[" + source + "任务领取成功]#" + title);
                    handledTitles.add(title);
                } else {
                    pending++;
                }
            } else if (isGoldTicketSignupRequired(status)) {
                String triggerRes = AntMemberRpcCall.goldBillTaskTrigger(taskId);
                if (triggerRes != null && !triggerRes.isEmpty()) {
                    try {
                        if (goldTicketOk(TAG, new JSONObject(triggerRes))) {
                            Log.other("黄金票🙈[" + source + "任务报名成功]#" + title);
                            if (pushGoldTicketTask(taskId, "send")) {
                                Log.other("黄金票🙈[" + source + "任务完成]#" + title);
                                handledTitles.add(title);
                            } else {
                                pending++;
                            }
                        } else {
                            pending++;
                        }
                    } catch (JSONException e) {
                        Log.printStackTrace(TAG, e);
                        pending++;
                    }
                } else {
                    pending++;
                }
            } else {
                // 不可自动闭环：回报失败或 status 未知（多为需真实付款/浏览），拉黑跳过
                if (!pushGoldTicketTask(taskId, "send")) {
                    markGoldTicketBlackList(taskId);
                } else {
                    handledTitles.add(title);
                }
            }
        }
        return pending;
    }

    private boolean handleGoldTicketHomeTasks(JSONObject home, Set<String> handledTitles) {
        try {
            JSONArray todo = extractGoldTicketHomeTodoTasks(home);
            registerGoldTicketCandidates(todo);
            processGoldTicketTasks(todo, "首页", handledTitles);
            JSONObject refreshed = queryGoldTicketHome();
            if (refreshed == null) {
                Log.other("黄金票🎫[首页任务复查失败]暂不写入今日完成");
                return false;
            }
            int pending = countGoldTicketPendingAutoTasks(extractGoldTicketHomeTodoTasks(refreshed), handledTitles, GoldTicketTaskList.getValue());
            if (pending > 0) {
                Log.i("黄金票🎫[首页任务]#保留" + pending + "项待重试");
            }
            return pending == 0;
        } catch (Throwable t) {
            Log.printStackTrace(TAG, t);
            return false;
        }
    }

    private boolean handleGoldTicketWelfareTasks(Set<String> handledTitles) {
        try {
            JSONArray todo = queryGoldTicketWelfareTodoTasks();
            if (todo == null) {
                Log.error("黄金票🙈[福利中心任务查询失败]");
                return false;
            }
            registerGoldTicketCandidates(todo);
            processGoldTicketTasks(todo, "福利中心", handledTitles);
            JSONArray refreshed = queryGoldTicketWelfareTodoTasks();
            if (refreshed == null) {
                Log.other("黄金票🙈[福利中心任务复查失败]暂不写入今日完成");
                return false;
            }
            int pendingRetry = countGoldTicketPendingAutoTasks(refreshed, handledTitles, GoldTicketTaskList.getValue());
            if (pendingRetry > 0) {
                Log.i("黄金票🙈[福利中心任务]#保留" + pendingRetry + "项待重试");
            }
            return pendingRetry == 0;
        } catch (Throwable t) {
            Log.printStackTrace(TAG, t);
            return false;
        }
    }

    private void doGoldTicketConsume() {
        boolean consumeDone = false;
        try {
            Log.i("黄金票🎫[准备检查余额及提取]");
            String queryRes = AntMemberRpcCall.queryConsumeHome();
            if (queryRes == null || queryRes.isEmpty()) {
                return;
            }
            JSONObject queryJson = new JSONObject(queryRes);
            if (!goldTicketOk(TAG, queryJson)) {
                return;
            }
            JSONObject result = queryJson.optJSONObject("result");
            if (result == null) {
                return;
            }
            JSONObject assetInfo = result.optJSONObject("assetInfo");
            if (assetInfo == null) {
                return;
            }
            int availableAmount = assetInfo.optInt("availableAmount", 0);
            int minExchangeAmount = assetInfo.optInt("minExchangeAmount", 100);
            int exchangeAmountUnit = assetInfo.optInt("exchangeAmountUnit", minExchangeAmount);
            if (exchangeAmountUnit < 1) {
                exchangeAmountUnit = 1;
            }
            int extractAmount = (availableAmount / exchangeAmountUnit) * exchangeAmountUnit;
            if (extractAmount < minExchangeAmount) {
                Log.other("黄金票🎫[余额不足]#当前[" + availableAmount + "]最低需[" + minExchangeAmount + "]");
                consumeDone = true;
                return;
            }
            String productId = "";
            JSONObject product = result.optJSONObject("product");
            if (product != null) {
                productId = product.optString("productId");
            } else if (result.has("productList")) {
                JSONArray productList = result.optJSONArray("productList");
                if (productList != null && productList.length() > 0) {
                    productId = productList.optJSONObject(0).optString("productId");
                }
            } else if (assetInfo.has("mainExchangePrizeList")) {
                JSONArray list = assetInfo.optJSONArray("mainExchangePrizeList");
                if (list != null && list.length() > 0) {
                    productId = list.optJSONObject(0).optString("bizNo");
                }
            } else if (assetInfo.has("footerExchangePrizeList")) {
                JSONArray list = assetInfo.optJSONArray("footerExchangePrizeList");
                if (list != null && list.length() > 0) {
                    productId = list.optJSONObject(0).optString("bizNo");
                }
            } else {
                JSONObject backupPrize = assetInfo.optJSONObject("backupPrize");
                if (backupPrize != null && "GOLD".equalsIgnoreCase(backupPrize.optString("prizeType"))) {
                    productId = backupPrize.optString("bizNo");
                }
            }
            if (productId == null || productId.isEmpty()) {
                Log.error("黄金票🎫[提取异常]未找到有效的基金ID");
                return;
            }
            int bonusAmount = 0;
            JSONObject bonusInfo = result.optJSONObject("bonusInfo");
            if (bonusInfo != null) {
                bonusAmount = bonusInfo.optInt("bonusAmount", 0);
            }
            String exchangeMoney = null;
            JSONObject calcInfo = result.optJSONObject("calcInfo");
            if (calcInfo != null) {
                exchangeMoney = calcInfo.optString("exchangeMoney");
            }
            if (exchangeMoney == null || exchangeMoney.isEmpty()) {
                exchangeMoney = String.format("%.2f", (double) extractAmount / 1000.0);
            }
            Log.i("黄金票🎫[开始提取]#计划[" + extractAmount + "份]预计[" + exchangeMoney
                    + "元]持有[" + availableAmount + "]");
            String submitRes = AntMemberRpcCall.submitConsume(extractAmount, productId, bonusAmount);
            if (submitRes == null || submitRes.isEmpty()) {
                Log.error("黄金票🎫[提取失败]接口无返回");
                return;
            }
            JSONObject submitJson = new JSONObject(submitRes);
            if (!goldTicketOk(TAG, submitJson)) {
                String desc = submitJson.optString("resultDesc", submitJson.optString("memo"));
                if (desc != null && !desc.isEmpty()) {
                    Log.error("黄金票🎫[提取失败]" + desc);
                }
                return;
            }
            JSONObject submitResult = submitJson.optJSONObject("result");
            String writeOffNo = submitResult != null ? submitResult.optString("writeOffNo") : "";
            String successTitle = submitResult != null ? submitResult.optString("successTitle") : "";
            if ((writeOffNo != null && !writeOffNo.isEmpty())
                    || (successTitle != null && successTitle.contains("成功"))) {
                Log.other("黄金票🎫[提取成功]#" + exchangeMoney + "元#" + extractAmount + "份");
                consumeDone = true;
            } else {
                Log.error("黄金票🎫[提取失败]未返回核销码");
            }
        } catch (Throwable t) {
            Log.printStackTrace(TAG, t);
        } finally {
            if (consumeDone) {
                Status.flagToday("goldTicket::consume");
            }
        }
    }
    
    /**
     * 芝麻分任务处理（每日问答、公益任务、芭芭农场施肥等）
     */
    private void handleGrowthGuideTasks() {
        try {
            JSONObject jo = new JSONObject(AntMemberRpcCall.queryHome());
            if (!MessageUtil.checkResultCode(TAG, jo)) {
                return;
            }
            JSONObject root = new JSONObject(AntMemberRpcCall.queryGrowthBehaviorToDoList());
            if (!MessageUtil.checkResultCode(TAG, root)) {
                return;
            }
            
            // 待处理任务列表
            JSONArray toDoList = root.optJSONArray("toDoList");
            int toDoCount = toDoList == null ? 0 : toDoList.length();
            if (toDoList == null || toDoCount == 0) {
                return;
            }
            
            for (int i = 0; i < toDoList.length(); i++) {
                JSONObject task = toDoList.optJSONObject(i);
                if (task == null) {
                    continue;
                }
                
                String behaviorId = task.optString("behaviorId", "");
                String title = task.optString("title", "");
                String status = task.optString("status", "");
                String subTitle = task.optString("subTitle", "");
                
                // 公益类任务（待领取）
                if ("wait_receive".equals(status)) {
                    String openResp = AntMemberRpcCall.openBehaviorCollect(behaviorId);
                    JSONObject openJo = new JSONObject(openResp);
                    if (MessageUtil.checkResultCode(TAG, openJo)) {
                        Log.member("攒芝麻分🧾任务领取：" + title);
                    }
                    continue;
                }
                
                // 每日问答
                if ("meiriwenda".equals(behaviorId) && "wait_doing".equals(status)) {
                    if (subTitle.contains("今日已参与")) {
                        Log.member("攒芝麻分🧾[每日问答] " + subTitle + "（跳过答题）");
                        continue;
                    }
                    
                    // 查询题目
                    JSONObject quizJo = new JSONObject(AntMemberRpcCall.queryDailyQuiz(behaviorId));
                    if (!MessageUtil.checkSuccess(TAG, quizJo)) {
                        continue;
                    }
                    JSONObject data = quizJo.optJSONObject("data");
                    if (data == null) {
                        continue;
                    }
                    
                    JSONObject qVo = data.optJSONObject("questionVo");
                    if (qVo == null) {
                        continue;
                    }
                    
                    JSONObject rightAnswer = qVo.optJSONObject("rightAnswer");
                    if (rightAnswer == null) {
                        continue;
                    }
                    
                    long bizDate = data.optLong("bizDate", 0L);
                    String questionId = qVo.optString("questionId", "");
                    String questionContent = qVo.optString("questionContent", "");
                    String answerId = rightAnswer.optString("answerId", "");
                    String answerContent = rightAnswer.optString("answerContent", "");
                    
                    if (bizDate <= 0 || questionId.isEmpty() || answerId.isEmpty()) {
                        continue;
                    }
                    
                    // 提交答案
                    JSONObject pushJo = new JSONObject(AntMemberRpcCall.pushDailyQuizAnswer(behaviorId, bizDate, answerId, questionId, "RIGHT"));
                    if (MessageUtil.checkResultCode(TAG, pushJo)) {
                        Log.member("攒芝麻分🎖️[每日答题成功] " + questionContent + " | 答案=" + answerContent + "(" + answerId + ")" + (subTitle.isEmpty() ? "" : " | " + subTitle));
                    }
                }
                
                // 视频问答
                if ("shipingwenda".equals(behaviorId) && "wait_doing".equals(status)) {
                    long bizDate = System.currentTimeMillis();
                    String questionId = "question3";
                    String answerId = "A";
                    String answerType = "RIGHT";
                    
                    jo = new JSONObject(AntMemberRpcCall.pushDailyQuizAnswer(behaviorId, bizDate, answerId, questionId, answerType));
                    
                    if (MessageUtil.checkResultCode(TAG, jo)) {
                        Log.member("攒芝麻分🎖️[视频问答提交成功]");
                    }
                }
                
                // 芭芭农场施肥
                if ("babanongchang_7d".equals(behaviorId) && "wait_doing".equals(status)) {
                    // 农场施肥总开关关闭（或主场景未启用）时不做任何施肥，避免总开关关闭后仍偷偷施肥
                    if (!isOrchardSpreadManureEnabled() || !isOrchardMainSceneEnabled()) {
                        if (!Status.hasFlagToday("memberOrchardSpread::skipOff")) {
                            Status.flagToday("memberOrchardSpread::skipOff");
                            Log.record("攒芝麻分🌱芭芭农场施肥[农场施肥未开启][跳过]");
                        }
                        continue;
                    }
                    // 当日进度不涨已触发停止施肥时不再额外施肥
                    if (Status.hasFlagToday("spreadManureLimit:main")) {
                        if (!Status.hasFlagToday("memberOrchardSpread::skipLimit")) {
                            Status.flagToday("memberOrchardSpread::skipLimit");
                            Log.record("攒芝麻分🌱芭芭农场施肥[今日已停止施肥][跳过]");
                        }
                        continue;
                    }
                    
                    // 获取WUA
                    String wua = getWuaByReflection();
                    String source = "DNHZ_NC_zhimajingnangSF";
                    
                    JSONObject spreadManureData = new JSONObject(AntOrchardRpcCall.orchardSpreadManure("main", false, wua));
                    
                    if (!"100".equals(spreadManureData.optString("resultCode"))) {
                        continue;
                    }
                    
                    String taobaoDataStr = spreadManureData.optString("taobaoData", "");
                    if (taobaoDataStr.isEmpty()) {
                        continue;
                    }
                    
                    JSONObject spreadTaobaoData = new JSONObject(taobaoDataStr);
                    
                    JSONObject currentStage = spreadTaobaoData.optJSONObject("currentStage");
                    if (currentStage == null) {
                        Log.error(TAG + "GrowthGuideTasks" + "芭芭农场[缺少currentStage]");
                        continue;
                    }
                    
                    String stageText = currentStage.optString("stageText", "");
                    JSONObject statistics = spreadTaobaoData.optJSONObject("statistics");
                    int dailyAppWateringCount = statistics == null ? 0 : statistics.optInt("dailyAppWateringCount", 0);
                    
                    Log.orchard("芭芭农场🌳施肥" + dailyAppWateringCount + "次[" + stageText + "]");
                    Log.member("攒芝麻分🎖️芭芭农场施肥[" + title + "]已施肥" + dailyAppWateringCount + "次");
                    
                }
            }
        }
        catch (Throwable e) {
            Log.printStackTrace(TAG + ".handleGrowthGuideTasks", e);
        }
    }
    
    /**
     * 农场施肥总开关是否开启（读取 AntOrchard 配置）
     */
    private boolean isOrchardSpreadManureEnabled() {
        try {
            ModelFields orchardFields = ConfigV2.INSTANCE.getModelFieldsMap().get("AntOrchard");
            if (orchardFields == null) {
                return false;
            }
            BooleanModelField field = (BooleanModelField) orchardFields.get("orchardSpreadManure");
            return field != null && Boolean.TRUE.equals(field.getValue());
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * 农场施肥是否允许主场景：勾选了主场景，或常规施肥方式选择了固定档位（自动纳入主场景）
     */
    private boolean isOrchardMainSceneEnabled() {
        try {
            ModelFields orchardFields = ConfigV2.INSTANCE.getModelFieldsMap().get("AntOrchard");
            if (orchardFields == null) {
                return false;
            }
            ChoiceModelField spreadModeField = (ChoiceModelField) orchardFields.get("spreadMode");
            if (spreadModeField != null && spreadModeField.getValue() != null && spreadModeField.getValue() != 0) {
                return true;
            }
            SelectAndCountModelField sceneList = (SelectAndCountModelField) orchardFields.get("orchardSpreadManureSceneList");
            return sceneList != null && sceneList.contains("main");
        } catch (Throwable t) {
            return false;
        }
    }

    // 在antMember任意类中添加反射调用方法
    private String getWuaByReflection() {
        try {
            // 1. 获取AntOrchard类
            Class<?> antOrchardClass = Class.forName("io.github.stone.sesame.model.task.antOrchard.AntOrchard");
            // 2. 实例化类（若方法是静态的，无需实例化）
            Object antOrchardInstance = antOrchardClass.getDeclaredConstructor().newInstance();
            // 3. 获取私有方法getWua()
            java.lang.reflect.Method getWuaMethod = antOrchardClass.getDeclaredMethod("getWua");
            // 4. 取消访问检查
            getWuaMethod.setAccessible(true);
            // 5. 调用方法并返回结果
            return (String) getWuaMethod.invoke(antOrchardInstance);
        }
        catch (ClassNotFoundException e) {
            Log.error("未找到AntOrchard类" + e);
        }
        catch (NoSuchMethodException e) {
            Log.error("未找到getWua方法" + e);
        }
        catch (IllegalAccessException | InstantiationException | java.lang.reflect.InvocationTargetException e) {
            Log.error("调用getWua方法失败" + e);
        }
        return "";
    }
    
    /**
     * 芝麻信用信息记录(信息记录): 查询芝麻分及行为/经济维度进度 + 芝麻粒余额(受"芝麻粒|领取"开关控制) + 芝麻炼金数据, 读不到以空格占位
     */
    private void sesameInfo() {
        Integer score = null;
        String socialName = "";
        Integer socialCurrent = null;
        Integer socialTarget = null;
        String economicName = "";
        Integer economicCurrent = null;
        Integer economicTarget = null;
        Integer collectProcess = null;
        Integer sesamePoint = null;
        Integer alchemyLevel = null;
        Integer alchemyDone = null;
        Integer alchemyCap = null;
        Integer alchemyRemain = null;
        Integer alchemyCost = null;
        Integer goldBalance = null;
        try {
            JSONObject jo = new JSONObject(AntMemberRpcCall.queryScoreProgress());
            if (MessageUtil.checkSuccess(TAG, jo)) {
                if (jo.has("score")) {
                    score = jo.optInt("score");
                }
                JSONObject social = jo.optJSONObject("socialDimension");
                if (social != null) {
                    socialName = social.optString("dimensionName", "");
                    if (social.has("currentProgress")) {
                        socialCurrent = social.optInt("currentProgress");
                    }
                    if (social.has("targetProgress")) {
                        socialTarget = social.optInt("targetProgress");
                    }
                }
                JSONObject economic = jo.optJSONObject("economicDimension");
                if (economic != null) {
                    economicName = economic.optString("dimensionName", "");
                    if (economic.has("currentProgress")) {
                        economicCurrent = economic.optInt("currentProgress");
                    }
                    if (economic.has("targetProgress")) {
                        economicTarget = economic.optInt("targetProgress");
                    }
                }
                JSONObject guide = jo.optJSONObject("newZmScoreGuideInfo");
                if (guide != null && guide.has("totalCollectProcess")) {
                    collectProcess = guide.optInt("totalCollectProcess");
                }
            }
            // 芝麻粒余额: 芝麻信用首页 pointEntryVO.pointAmount(仅开启"芝麻粒|领取"时查询)
            if (collectSesame.getValue()) {
                JSONObject homeJo = new JSONObject(AntMemberRpcCall.queryHome());
                TimeUtil.sleep(300);
                if (MessageUtil.checkResultCode(TAG, homeJo)) {
                    JSONObject pointEntry = homeJo.optJSONObject("pointEntryVO");
                    if (pointEntry != null && pointEntry.has("pointAmount")) {
                        sesamePoint = pointEntry.optInt("pointAmount");
                    }
                }
            }
            // 芝麻炼金: queryHome(data.alchemyNum=今日剩余次数, finishAlchemyCount=今日累计已炼次数)
            JSONObject alchemyJo = new JSONObject(AlchemyRpcCall.queryHome());
            TimeUtil.sleep(300);
            if (MessageUtil.checkResultCode(TAG, alchemyJo)) {
                JSONObject data = alchemyJo.optJSONObject("data");
                if (data != null) {
                    if (data.has("currentLevel")) {
                        alchemyLevel = data.optInt("currentLevel");
                    }
                    if (data.has("finishAlchemyCount")) {
                        alchemyDone = data.optInt("finishAlchemyCount");
                    }
                    if (data.has("alchemyDailyCap")) {
                        alchemyCap = data.optInt("alchemyDailyCap");
                    }
                    if (data.has("alchemyNum")) {
                        alchemyRemain = data.optInt("alchemyNum");
                    }
                    if (data.has("alchemyCostZml")) {
                        alchemyCost = data.optInt("alchemyCostZml");
                    }
                    if (data.has("goldBalance")) {
                        goldBalance = data.optInt("goldBalance");
                    }
                }
            }
        } catch (Throwable th) {
            Log.error(TAG, "sesameInfo 查询失败:");
            Log.printStackTrace(TAG, th);
        }
        StringBuilder info = new StringBuilder();
        info.append("芝麻信用💯[").append(UserIdMap.getShowName(UserIdMap.getCurrentUid())).append("]")
                .append("芝麻分").append(Log.n(score)).append(";")
                .append(socialName).append(Log.n(socialCurrent)).append("/").append(Log.n(socialTarget)).append(";")
                .append(economicName).append(Log.n(economicCurrent)).append("/").append(Log.n(economicTarget)).append(";")
                .append("待攒进度").append(Log.n(collectProcess)).append(";");
        // 芝麻粒相关数据受开关控制
        if (collectSesame.getValue()) {
            info.append("芝麻粒余额").append(Log.n(sesamePoint)).append(";");
        }
        // 芝麻炼金数据(字段缺失时对应段不输出, 兼容旧响应)
        StringBuilder alchemyPart = new StringBuilder();
        if (alchemyLevel != null) {
            alchemyPart.append("等级").append(alchemyLevel);
        }
        if (alchemyDone != null) {
            alchemyPart.append("今日累计").append(alchemyDone)
                    .append(alchemyCap != null ? "/" + alchemyCap : "").append("次");
        }
        StringBuilder extra = new StringBuilder();
        if (alchemyRemain != null) {
            extra.append("剩").append(alchemyRemain).append("次");
        }
        if (alchemyCost != null) {
            extra.append(extra.length() > 0 ? "," : "").append("每次").append(alchemyCost).append("粒");
        }
        if (extra.length() > 0) {
            alchemyPart.append("(").append(extra).append(")");
        }
        if (goldBalance != null) {
            alchemyPart.append("金币").append(goldBalance);
        }
        if (alchemyPart.length() > 0) {
            info.append("芝麻炼金").append(alchemyPart).append(";");
        }
        Log.info(info.toString());
    }

    /**
     * 攒芝麻分：一键领取未领取的行为反馈（collectAll=true, status=UNCLAIMED）
     */
    private void collectCreditFeedback() {
        try {
            JSONObject jo = new JSONObject(AlchemyRpcCall.collectCreditFeedback());
            if (MessageUtil.checkResultCode(TAG, jo)) {
            }
        } catch (Throwable t) {
            Log.error(TAG, "collectCreditFeedback err:");
            Log.printStackTrace(TAG, t);
        }
    }

    public static void queryAndCollect() {
        try {
            // 1. 查询进度球状态
            String queryResp = AntMemberRpcCall.queryScoreProgress();
            if (queryResp == null || queryResp.isEmpty()) {
                return;
            }
            
            JSONObject json = new JSONObject(queryResp);
            
            // 检查 success
            if (!MessageUtil.checkSuccess(TAG, json)) {
                return;
            }
            
            JSONObject totalWait = json.optJSONObject("totalWaitProcessVO");
            if (totalWait == null) {
                return;
            }
            
            JSONArray idList = totalWait.optJSONArray("totalProgressIdList");
            if (idList == null || idList.length() == 0) {
                return;
            }
            
            // 直接传 JSONArray
            String collectResp = AntMemberRpcCall.collectProgressBall(idList);
            if (collectResp == null) {
                return;
            }
            
            JSONObject collectJson = new JSONObject(collectResp);
            int collectedAccelerateProgress = collectJson.optInt("collectedAccelerateProgress", -1);
            int currentAccelerateValue = collectJson.optInt("currentAccelerateValue", 0);
            int totalAccelerateProgress = collectJson.optInt("totalAccelerateProgress", 0);
            Log.member("攒芝麻分🎁领取#本次加速进度:" + collectedAccelerateProgress + "(总" + totalAccelerateProgress + "%)加速倍率:" + currentAccelerateValue);
        }
        catch (JSONException e) {
            Log.printStackTrace(TAG + "queryAndCollect JSON err", e);
        }
        catch (Exception e) {
            Log.printStackTrace(TAG + "queryAndCollect err", e);
        }
    }
    
    /**
     * 收取黄金票
     */
    private void goldBillCollect(String signInfo) {
        try {
            String str = AntMemberRpcCall.goldBillCollect(signInfo);
            JSONObject jsonObject = new JSONObject(str);
            if (!jsonObject.optBoolean("success")) {
                Log.i(TAG + ".goldBillCollect.goldBillCollect", jsonObject.optString("resultDesc"));
                return;
            }
            JSONObject object = jsonObject.getJSONObject("result");
            JSONArray jsonArray = object.getJSONArray("collectedList");
            int length = jsonArray.length();
            if (length == 0) {
                return;
            }
            for (int i = 0; i < length; i++) {
                Log.member("黄金票🙈[" + jsonArray.getString(i) + "]");
            }
            Log.member("黄金票🏦本次总共获得[" + JsonUtil.getValueByPath(object, "collectedCamp.amount") + "]");
        }
        catch (Throwable th) {
            Log.error(TAG, "signIn err:");
            Log.printStackTrace(TAG, th);
        }
    }
    //游戏中心任务
    
    /**
     * 处理单个任务
     *
     * @param taskObj 任务JSON对象
     */
    public static void processTask(JSONObject taskObj) {
        try {
            if (!"VIEW".equals(taskObj.getString("actionType"))) {
                return;
            }
            
            String taskId = taskObj.getString("taskId");
            String subTitle = taskObj.getString("subTitle");
            String taskStatus = taskObj.getString("taskStatus");
            int prizeAmount = taskObj.getInt("prizeAmount");
            
            // 任务未完成且需要报名
            if ("NOT_DONE".equals(taskStatus) && taskObj.getBoolean("needSignUp")) {
                JSONObject jsonObject = new JSONObject(GameCenterRpcCall.doTaskSignup(taskId));
                if (!MessageUtil.checkSuccess(TAG, jsonObject)) {
                    return;
                }
            }
            
            // 执行任务
            JSONObject doTaskjo = new JSONObject(GameCenterRpcCall.doTaskSend(taskId));
            if (MessageUtil.checkSuccess(TAG, doTaskjo)) {
                Log.member("游戏中心🎮完成任务[" + subTitle + "]#待领[" + prizeAmount + "玩乐豆]");
            }
        }
        catch (Throwable t) {
            Log.error(TAG, "doTask err:");
            Log.printStackTrace(TAG, t);
        }
    }
    
    /**
     * 查询并处理任务列表
     */
    public static void queryAndProcessTaskList() {
        try {
            JSONObject jsonObject = new JSONObject(AntMemberRpcCall.queryModularTaskList());
            if (!MessageUtil.checkSuccess(TAG, jsonObject)) {
                return;
            }
            JSONObject data = jsonObject.optJSONObject("data");
            JSONArray taskModuleList = data == null ? null : data.optJSONArray("taskModuleList");
            if (taskModuleList == null) {
                // 接口本次没有下发任务模块列表（该账号无会员任务/接口字段变化），跳过本轮即可
                Log.info("会员🎫 任务模块列表为空，本轮跳过");
                return;
            }
            for (int i = 0; i < taskModuleList.length(); i++) {
                JSONObject moduleObj = taskModuleList.getJSONObject(i);
                JSONArray taskList = moduleObj.optJSONArray("taskList");
                if (taskList == null) {
                    continue;
                }
                for (int j = 0; j < taskList.length(); j++) {
                    processTask(taskList.getJSONObject(j));
                }
            }
        }
        catch (Throwable t) {
            Log.error(TAG, "queryModularTaskList err:");
            Log.printStackTrace(TAG, t);
        }
    }
    
    // 会员积分兑换（C0021：动态权益库 + 勾选兑换 + 额外兑换）
    private boolean memberPointExchangeBenefit() {
        try {
            AntMemberExchange.fetchDynamicBenefits();
            if (!memberPointExchangeBenefit.getValue()) {
                return false;
            }
            java.util.Set<String> selectedIds = memberPointExchangeBenefitList.getValue();
            AntMemberExchange.exchangeSelected(selectedIds, 300);
            AntMemberExchange.exchangeCustom(memberPointExchangeCustom.getValue(), 300);
            return true;
        } catch (Throwable t) {
            Log.err(TAG, "memberPointExchangeBenefit err:", t);
            return false;
        }
    }

    public BooleanModelField getMemberPointExchangeSecKill() {
        return memberPointExchangeSecKill;
    }

    public StringModelField getMemberPointExchangeSecKillTimes() {
        return memberPointExchangeSecKillTimes;
    }

    public StringModelField getMemberPointExchangeCustom() {
        return memberPointExchangeCustom;
    }

    private Boolean exchangeBenefit(String benefitId, String itemId) {
        try {
            JSONObject jo = new JSONObject(AntMemberRpcCall.exchangeBenefit(benefitId, itemId));
            if (MessageUtil.checkResultCode(TAG, jo)) {
                Status.memberPointExchangeBenefitToday(benefitId);
                return true;
            }
        }
        catch (Throwable t) {
            Log.error(TAG, "exchangeBenefit err:");
            Log.printStackTrace(TAG, t);
        }
        return false;
    }
    
    private void collectSesame() {
        try {
            java.util.Set<String> delegatedKeys = new java.util.LinkedHashSet<>();
            JSONObject jo = new JSONObject(AntMemberRpcCall.queryHome());
            if (!MessageUtil.checkResultCode(TAG, jo)) {
                return;
            }
            JSONObject entrance = jo.getJSONObject("entrance");
            if (!entrance.optBoolean("openApp")) {
                Log.member("芝麻信用💌未开通");
                return;
            }
            
            jo = new JSONObject(AntMemberRpcCall.CreditAccumulateStrategyRpcManager());
            TimeUtil.sleep(300);
            if (!MessageUtil.checkResultCode(TAG, jo)) {
                return;
            }
            if (!jo.has("data")) {
                return;
            }
            JSONObject data = jo.getJSONObject("data");
            if (!data.has("toCompleteVOS")) {
                return;
            }
            JSONArray toCompleteVOS = data.getJSONArray("toCompleteVOS");
            for (int i = 0; i < toCompleteVOS.length(); i++) {
                JSONObject toCompleteVO = toCompleteVOS.getJSONObject(i);
                String taskTitle = toCompleteVO.has("title") ? toCompleteVO.getString("title") : "未知任务";
                //黑名单任务跳过（游戏/跳转第三方任务由 TaskAlternative 执行一次后跳过）
                if (MemberCreditSesameTaskList.getValue().contains(taskTitle)) {
                    if (TaskAlternative.handleGameTask(new TaskAlternative.GameTask("MemberCreditSesameTaskList",
                            taskTitle, toCompleteVO.optString("desc", ""),
                            toCompleteVO.optString("targetUrl", ""),
                            toCompleteVO.optBoolean("finishFlag", false) ? "FINISHED" : "TODO")
                            .bizKey(toCompleteVO.optString("templateId"))
                            .taskPlayType(toCompleteVO.optString("taskPlayType", toCompleteVO.optString("taskProdPlayType")))
                            .taskMode(toCompleteVO.optString("taskMode"))
                            .taskSceneCode("zml")
                            .scene("zml", "seasameList")
                            .version("new"))) {
                        delegatedKeys.add(sesameTaskKey(toCompleteVO));
                    }
                    continue;
                }
                
                boolean finishFlag = toCompleteVO.optBoolean("finishFlag", false);
                String actionText = toCompleteVO.optString("actionText", "");
                
                // 检查任务是否已完成
                if (finishFlag || "已完成".equals(actionText)) {
                    continue;
                }
                
                if (!toCompleteVO.has("templateId")) {
                    continue;
                }
                
                String taskTemplateId = toCompleteVO.getString("templateId");
                int needCompleteNum = toCompleteVO.has("needCompleteNum") ? toCompleteVO.getInt("needCompleteNum") : 1;
                int completedNum = toCompleteVO.optInt("completedNum", 0);
                String s = null;
                String recordId = null;
                JSONObject responseObj = null;
                
                if (!toCompleteVO.has("todayFinish")) {
                    // 领取任务
                    s = AntMemberRpcCall.joinSesameTask(taskTemplateId);
                    responseObj = new JSONObject(s);
                    //检查并标记黑名单任务
                    MessageUtil.checkResultCodeAndMarkTaskBlackList("MemberCreditSesameTaskList", taskTitle, responseObj);
                    TimeUtil.sleep(200);
                    if (!MessageUtil.checkResultCode(TAG, responseObj)) {
                        Log.error(TAG + "芝麻信用💳领取任务[" + taskTitle + "]失败#" + s);
                        continue;
                    }
                    recordId = responseObj.getJSONObject("data").getString("recordId");
                }
                else {
                    if (!toCompleteVO.has("recordId")) {
                        Log.error(TAG + "芝麻信用💳任务[" + taskTitle + "未获取到]recordId#" + toCompleteVO);
                        continue;
                    }
                    recordId = toCompleteVO.getString("recordId");
                }
                // 完成任务
                for (int j = completedNum; j < needCompleteNum; j++) {
                    s = AntMemberRpcCall.finishSesameTask(recordId);
                    TimeUtil.sleep(2000);
                    responseObj = new JSONObject(s);
                    //检查并标记黑名单任务
                    MessageUtil.checkResultCodeAndMarkTaskBlackList("MemberCreditSesameTaskList", taskTitle, responseObj);
                    
                    if (MessageUtil.checkResultCode(TAG, responseObj)) {
                        Log.member("芝麻信用💳完成任务[" + taskTitle + "]" + (needCompleteNum > 1 ? "（" + (j + 1) + "/" + needCompleteNum + "）" : ""));
                    }
                    else {
                        Log.error("芝麻信用💳完成任务[" + taskTitle + "]失败#" + s);
                    }
                }
                
                jo = new JSONObject(AntMemberRpcCall.queryCreditFeedback());
                TimeUtil.sleep(300);
                if (!MessageUtil.checkResultCode(TAG, jo)) {
                    return;
                }
                JSONArray ja = jo.getJSONArray("creditFeedbackVOS");
                for (int j = 0; j < ja.length(); j++) {
                    jo = ja.getJSONObject(j);
                    if (!"UNCLAIMED".equals(jo.getString("status"))) {
                        continue;
                    }
                    String creditFeedbackId = jo.getString("creditFeedbackId");
                    String potentialSize = jo.getString("potentialSize");
                    jo = new JSONObject(AntMemberRpcCall.collectCreditFeedback(creditFeedbackId));
                    TimeUtil.sleep(300);
                    if (MessageUtil.checkResultCode(TAG, jo)) {
                        Log.member("收芝麻粒🙇🏻‍♂️领取[" + taskTitle + "]奖励[芝麻粒*" + potentialSize + "]");
                    }
                }
            }
            //执行结束后按轮次回查：游戏/第三方跳转任务落账是异步的，已结算的立即补领
            TaskAlternative.pollDelegatedRewards(AntMember::querySesameTasks,
                    AntMember::sesameTaskKey,
                    item -> {
                        String status = item.optString("taskStatus", "");
                        if ("RECEIVED".equals(status) || "COMPLETED".equals(status)) {
                            return true;
                        }
                        boolean finishFlag = item.optBoolean("finishFlag", false);
                        String actionText = item.optString("actionText", "");
                        if (finishFlag || "已完成".equals(actionText)
                                || "FINISHED".equals(status) || "TO_RECEIVE".equals(status)) {
                            return collectSesameCreditFeedback();
                        }
                        return false;
                    },
                    delegatedKeys, 3, 1500);
            jo = new JSONObject(AntMemberRpcCall.queryCreditFeedback());
            TimeUtil.sleep(300);
            if (!MessageUtil.checkResultCode(TAG, jo)) {
                return;
            }
            JSONArray creditFeedbackVOS = jo.getJSONArray("creditFeedbackVOS");
            if (creditFeedbackVOS.length() != 0) {
                jo = new JSONObject(AntMemberRpcCall.collectAllCreditFeedback());
                if (MessageUtil.checkResultCode(TAG, jo)) {
                    String resultCode = jo.optString("resultCode");
                    Log.member("收芝麻粒🙇🏻‍♂️[一键收取]" + ("SUCCESS".equalsIgnoreCase(resultCode) ? "成功" : ""));
                }
            }

        }
        catch (Throwable t) {
            Log.printStackTrace(TAG, t);
        }
    }

    private static String sesameTaskKey(JSONObject task) {
        String templateId = task.optString("templateId", "");
        return templateId.isEmpty() ? "title:" + task.optString("title", "") : templateId;
    }

    private static JSONArray querySesameTasks() {
        try {
            JSONObject jo = new JSONObject(AntMemberRpcCall.CreditAccumulateStrategyRpcManager());
            if (!MessageUtil.checkResultCode(TAG, jo) || !jo.has("data")) {
                return null;
            }
            JSONObject data = jo.getJSONObject("data");
            return data.optJSONArray("toCompleteVOS");
        }
        catch (Throwable t) {
            Log.error(TAG, "querySesameTasks err:");
            Log.printStackTrace(TAG, t);
        }
        return null;
    }

    private boolean collectSesameCreditFeedback() {
        try {
            JSONObject jo = new JSONObject(AntMemberRpcCall.queryCreditFeedback());
            TimeUtil.sleep(300);
            if (!MessageUtil.checkResultCode(TAG, jo)) {
                return false;
            }
            JSONArray ja = jo.optJSONArray("creditFeedbackVOS");
            if (ja != null) {
                for (int i = 0; i < ja.length(); i++) {
                    JSONObject feedback = ja.getJSONObject(i);
                    if (!"UNCLAIMED".equals(feedback.optString("status"))) {
                        continue;
                    }
                    String creditFeedbackId = feedback.optString("creditFeedbackId");
                    String potentialSize = feedback.optString("potentialSize");
                    JSONObject res = new JSONObject(AntMemberRpcCall.collectCreditFeedback(creditFeedbackId));
                    TimeUtil.sleep(300);
                    if (MessageUtil.checkResultCode(TAG, res)) {
                        Log.member("收芝麻粒🙇🏻‍♂️领取[芝麻粒*" + potentialSize + "]");
                    }
                }
            }
            return true;
        }
        catch (Throwable t) {
            Log.error(TAG, "collectSesameCreditFeedback err:");
            Log.printStackTrace(TAG, t);
        }
        return false;
    }

    /**
     * 攒粒任务（炼金页 queryListV3 version=alchemy）：
     * 复用会员页任务链路 joinActivity→pushActivity→collectCreditFeedback；
     * 订阅类/下单转化类需真实操作或授权，直接跳过；失败任务自动写入黑名单
     */
    private void alchemySesameTasks() {
        try {
            JSONObject jo = new JSONObject(AntMemberRpcCall.alchemyQueryTasks());
            TimeUtil.sleep(300);
            if (!MessageUtil.checkResultCode(TAG, jo) || !jo.has("data")) {
                return;
            }
            JSONObject data = jo.getJSONObject("data");
            if (!data.has("toCompleteVOS")) {
                return;
            }
            JSONArray toCompleteVOS = data.getJSONArray("toCompleteVOS");
            for (int i = 0; i < toCompleteVOS.length(); i++) {
                JSONObject toCompleteVO = toCompleteVOS.getJSONObject(i);
                String taskTitle = toCompleteVO.has("title") ? toCompleteVO.getString("title") : "";
                if (taskTitle.isEmpty() || !toCompleteVO.has("templateId")) {
                    continue;
                }
                // 黑名单任务跳过
                if (MemberCreditSesameTaskList.getValue().contains(taskTitle)) {
                    continue;
                }
                // 已完成任务跳过
                if (toCompleteVO.optBoolean("finishFlag", false) || "已完成".equals(toCompleteVO.optString("actionText", ""))) {
                    continue;
                }
                // 订阅类需订阅授权、下单转化类需真实购买行为，直接跳过
                if ("SUBSCRIBE_TASK".equals(toCompleteVO.optString("bizType"))
                        || "zhuanhua".equals(toCompleteVO.optString("gameTaskType"))) {
                    Log.member("芝麻炼金跳过攒粒任务[" + taskTitle + "]需真实操作或授权");
                    continue;
                }
                String taskTemplateId = toCompleteVO.getString("templateId");
                int needCompleteNum = toCompleteVO.optInt("needCompleteNum", 1);
                int completedNum = toCompleteVO.optInt("completedNum", 0);
                String recordId;
                JSONObject responseObj;
                if (!toCompleteVO.has("todayFinish")) {
                    // 领取任务
                    String s = AntMemberRpcCall.joinSesameGrainTask(taskTemplateId);
                    responseObj = new JSONObject(s);
                    //检查并标记黑名单任务
                    MessageUtil.checkResultCodeAndMarkTaskBlackList("MemberCreditSesameTaskList", taskTitle, responseObj);
                    TimeUtil.sleep(200);
                    if (!MessageUtil.checkResultCode(TAG, responseObj)) {
                        Log.error(TAG + "芝麻炼金💳领取攒粒任务[" + taskTitle + "]失败#" + s);
                        continue;
                    }
                    recordId = responseObj.getJSONObject("data").getString("recordId");
                    // 任务回调上报（TO_COMPLETE，时序：join→taskFeedback→push）
                    AntMemberRpcCall.feedBackSesameGrainTask(taskTemplateId);
                    TimeUtil.sleep(200);
                }
                else {
                    if (!toCompleteVO.has("recordId")) {
                        Log.error(TAG + "芝麻炼金💳攒粒任务[" + taskTitle + "]未获取到recordId#" + toCompleteVO);
                        continue;
                    }
                    recordId = toCompleteVO.getString("recordId");
                }
                // 完成任务
                boolean finishAll = true;
                for (int j = completedNum; j < needCompleteNum; j++) {
                    String s = AntMemberRpcCall.finishSesameTask(recordId);
                    TimeUtil.sleep(2000);
                    responseObj = new JSONObject(s);
                    //检查并标记黑名单任务
                    MessageUtil.checkResultCodeAndMarkTaskBlackList("MemberCreditSesameTaskList", taskTitle, responseObj);
                    if (MessageUtil.checkResultCode(TAG, responseObj)) {
                        Log.member("芝麻炼金💳完成攒粒任务[" + taskTitle + "]" + (needCompleteNum > 1 ? "（" + (j + 1) + "/" + needCompleteNum + "）" : ""));
                    }
                    else {
                        Log.error("芝麻炼金💳完成攒粒任务[" + taskTitle + "]失败#" + s);
                        finishAll = false;
                        break;
                    }
                }
                // 收取已完成任务的芝麻粒
                if (finishAll) {
                    jo = new JSONObject(AntMemberRpcCall.queryCreditFeedback());
                    TimeUtil.sleep(300);
                    if (MessageUtil.checkResultCode(TAG, jo) && jo.has("creditFeedbackVOS")) {
                        JSONArray feedbackVOS = jo.getJSONArray("creditFeedbackVOS");
                        for (int j = 0; j < feedbackVOS.length(); j++) {
                            JSONObject feedback = feedbackVOS.getJSONObject(j);
                            if (!"UNCLAIMED".equals(feedback.getString("status"))) {
                                continue;
                            }
                            String creditFeedbackId = feedback.getString("creditFeedbackId");
                            String potentialSize = feedback.optString("potentialSize");
                            JSONObject collectRes = new JSONObject(AntMemberRpcCall.collectCreditFeedback(creditFeedbackId));
                            TimeUtil.sleep(300);
                            if (MessageUtil.checkResultCode(TAG, collectRes)) {
                                Log.member("收芝麻粒🙇🏻‍♂️领取[" + taskTitle + "]奖励[芝麻粒*" + potentialSize + "]");
                            }
                        }
                    }
                }
            }
        }
        catch (Throwable t) {
            Log.printStackTrace(TAG, t);
        }
    }

    private void CheckInTaskRpcManager() {
        if (Status.hasFlagToday("AntMember::zmlCheckIn")) {
            return;
        }
        try {
            
            String checkInRes = AntMemberRpcCall.alchemyQueryCheckIn("zml");
            JSONObject checkInJo = new JSONObject(checkInRes);
            if (MessageUtil.checkResultCode(TAG, checkInJo)) {
                JSONObject data = checkInJo.optJSONObject("data");
                if (data != null) {
                    JSONObject currentDay = data.optJSONObject("currentDateCheckInTaskVO");
                    if (currentDay != null) {
                        String status = currentDay.optString("status");
                        String checkInDate = currentDay.optString("checkInDate");
                        if ("CAN_COMPLETE".equals(status) && !checkInDate.isEmpty()) {
                            String completeRes = AntMemberRpcCall.zmCheckInCompleteTask(checkInDate, "zml");
                            try {
                                JSONObject completeJo = new JSONObject(completeRes);
                                if (MessageUtil.checkResultCode(TAG, completeJo)) {
                                    JSONObject prize = completeJo.optJSONObject("data");
                                    int num = 0;
                                    if (prize != null) {
                                        num = prize.optInt("zmlNum", prize.optJSONObject("prize") != null ? prize.optJSONObject("prize").optInt("num", 0) : 0);
                                    }
                                    Log.member("收芝麻粒🙇🏻‍♂️领取[每日签到成功]#获得" + num + "粒");
                                }
                                else {
                                    Log.error(".doSesameAlchemy#" + "签到失败:" + completeRes);
                                }
                            }
                            catch (Throwable e) {
                                Log.printStackTrace(TAG + ".doSesameAlchemy.alchemyCheckInComplete", e);
                            }
                        }
                    }
                }
            }
            Status.flagToday("AntMember::zmlCheckIn");
        }
        catch (Throwable t) {
            Log.printStackTrace(TAG + ".doSesameZmlCheckIn", t);
        }
    }
    
    // 我的快递任务
    private void RecommendTask() {
        try {
            // 调用 AntMemberRpcCall.queryRecommendTask() 获取 JSON 数据
            String response = AntMemberRpcCall.queryRecommendTask();
            JSONObject jsonResponse = new JSONObject(response);
            // 获取 taskDetailList 数组
            JSONArray taskDetailList = jsonResponse.getJSONArray("taskDetailList");
            // 遍历 taskDetailList
            for (int i = 0; i < taskDetailList.length(); i++) {
                JSONObject taskDetail = taskDetailList.getJSONObject(i);
                // 检查 "canAccess" 的值是否为 true
                boolean canAccess = taskDetail.optBoolean("canAccess", false);
                if (!canAccess) {
                    // 如果 "canAccess" 不为 true，跳过
                    continue;
                }
                // 获取 taskMaterial 对象
                JSONObject taskMaterial = taskDetail.optJSONObject("taskMaterial");
                // 获取 taskBaseInfo 对象
                JSONObject taskBaseInfo = taskDetail.optJSONObject("taskBaseInfo");
                // 获取 taskCode
                String taskCode = taskMaterial.optString("taskCode", "");
                // 根据 taskCode 执行不同的操作
                if ("WELFARE_PLUS_ANT_FOREST".equals(taskCode) || "WELFARE_PLUS_ANT_OCEAN".equals(taskCode)) {
                    if ("WELFARE_PLUS_ANT_FOREST".equals(taskCode)) {
                        String forestTaskResponse = AntMemberRpcCall.forestTask();
                        TimeUtil.sleep(500);
                        String forestreceiveTaskAward = AntMemberRpcCall.forestreceiveTaskAward();
                    }
                    else if ("WELFARE_PLUS_ANT_OCEAN".equals(taskCode)) {
                        String oceanTaskResponse = AntMemberRpcCall.oceanTask();
                        TimeUtil.sleep(500);
                        String oceanreceiveTaskAward = AntMemberRpcCall.oceanreceiveTaskAward();
                    }
                    if (taskBaseInfo != null) {
                        String appletName = taskBaseInfo.optString("appletName", "Unknown Applet");
                        Log.member("我的快递💌完成[" + appletName + "]");
                    }
                }
                if (taskMaterial == null || !taskMaterial.has("taskId")) {
                    // 如果 taskMaterial 为 null 或者不包含 taskId，跳过
                    continue;
                }
                // 获取 taskId
                String taskId = taskMaterial.getString("taskId");
                // 调用 trigger 方法
                String triggerResponse = AntMemberRpcCall.trigger(taskId);
                JSONObject triggerResult = new JSONObject(triggerResponse);
                // 检查 success 字段
                boolean success = triggerResult.getBoolean("success");
                if (success) {
                    // 从 triggerResponse 中获取 prizeSendInfo 数组
                    JSONArray prizeSendInfo = triggerResult.getJSONArray("prizeSendInfo");
                    if (prizeSendInfo.length() > 0) {
                        JSONObject prizeInfo = prizeSendInfo.getJSONObject(0);
                        JSONObject extInfo = prizeInfo.getJSONObject("extInfo");
                        // 获取 promoCampName
                        String promoCampName = extInfo.optString("promoCampName", "Unknown Promo Campaign");
                        // 输出日志信息
                        Log.member("我的快递💌完成[" + promoCampName + "]");
                    }
                }
            }
        }
        catch (Throwable th) {
            Log.error(TAG, "RecommendTask err:");
            Log.printStackTrace(TAG, th);
        }
    }
    
    private void OrdinaryTask() {
        try {
            // 调用 AntMemberRpcCall.queryOrdinaryTask() 获取 JSON 数据
            String response = AntMemberRpcCall.queryOrdinaryTask();
            JSONObject jsonResponse = new JSONObject(response);
            // 检查是否请求成功
            if (jsonResponse.getBoolean("success")) {
                // 获取任务详细列表
                JSONArray taskDetailList = jsonResponse.getJSONArray("taskDetailList");
                // 遍历任务详细列表
                for (int i = 0; i < taskDetailList.length(); i++) {
                    // 获取当前任务对象
                    JSONObject task = taskDetailList.getJSONObject(i);
                    // 提取任务 ID、处理状态和触发类型
                    String taskId = task.optString("taskId");
                    String taskProcessStatus = task.optString("taskProcessStatus");
                    String sendCampTriggerType = task.optString("sendCampTriggerType");
                    // 检查任务状态和触发类型，执行触发操作
                    if (!"RECEIVE_SUCCESS".equals(taskProcessStatus) && !"EVENT_TRIGGER".equals(sendCampTriggerType)) {
                        // 调用 signuptrigger 方法
                        String signuptriggerResponse = AntMemberRpcCall.signuptrigger(taskId);
                        // 调用 sendtrigger 方法
                        String sendtriggerResponse = AntMemberRpcCall.sendtrigger(taskId);
                        // 解析 sendtriggerResponse
                        JSONObject sendTriggerJson = new JSONObject(sendtriggerResponse);
                        // 判断任务是否成功
                        if (sendTriggerJson.getBoolean("success")) {
                            // 从 sendtriggerResponse 中获取 prizeSendInfo 数组
                            JSONArray prizeSendInfo = sendTriggerJson.getJSONArray("prizeSendInfo");
                            // 获取 prizeName
                            String prizeName = prizeSendInfo.getJSONObject(0).getString("prizeName");
                            Log.member("我的快递💌完成[" + prizeName + "]");
                        }
                        else {
                            Log.error(TAG, "sendtrigger failed for taskId: " + taskId);
                        }
                        TimeUtil.sleep(1000);
                    }
                }
            }
        }
        catch (Throwable th) {
            Log.error(TAG, "OrdinaryTask err:");
            Log.printStackTrace(TAG, th);
        }
    }
    
}
