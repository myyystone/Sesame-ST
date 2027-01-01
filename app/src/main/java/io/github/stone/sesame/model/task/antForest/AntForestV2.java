package io.github.stone.sesame.model.task.antForest;

import static io.github.stone.sesame.data.SettingsStore.taskRpcRequest;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileWriter;
import java.io.InputStreamReader;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TimeZone;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import de.robv.android.xposed.XposedHelpers;
import io.github.stone.sesame.data.ConfigV2;
import io.github.stone.sesame.data.DashboardState;
import io.github.stone.sesame.data.ModelFields;
import io.github.stone.sesame.data.ModelGroup;
import io.github.stone.sesame.data.RuntimeInfo;
import io.github.stone.sesame.data.TokenConfig;
import io.github.stone.sesame.data.modelFieldExt.BooleanModelField;
import io.github.stone.sesame.data.modelFieldExt.ChoiceModelField;
import io.github.stone.sesame.data.modelFieldExt.EmptyModelField;
import io.github.stone.sesame.data.modelFieldExt.IntegerModelField;
import io.github.stone.sesame.data.modelFieldExt.ListModelField;
import io.github.stone.sesame.data.modelFieldExt.SelectAndCountModelField;
import io.github.stone.sesame.data.modelFieldExt.SelectModelField;
import io.github.stone.sesame.data.modelFieldExt.StringModelField;
import io.github.stone.sesame.data.modelFieldExt.TextModelField;
import io.github.stone.sesame.data.task.ModelTask;
import io.github.stone.sesame.entity.AlipayAntForestHuntTaskList;
import io.github.stone.sesame.entity.AlipayAntForestVitalityTaskList;
import io.github.stone.sesame.entity.AlipayMonopolyTaskList;
import io.github.stone.sesame.entity.AlipayUser;
import io.github.stone.sesame.entity.CollectEnergyEntity;
import io.github.stone.sesame.entity.CustomOption;
import io.github.stone.sesame.entity.FriendWatch;
import io.github.stone.sesame.entity.KVNode;
import io.github.stone.sesame.entity.RpcEntity;
import io.github.stone.sesame.entity.VitalityBenefit;
import io.github.stone.sesame.entity.AlipayForestHunt;
import io.github.stone.sesame.hook.ApplicationHook;
import io.github.stone.sesame.hook.Toast;
import io.github.stone.sesame.model.task.antGame.TaskAlternative;
import io.github.stone.sesame.model.base.TaskCommon;
import io.github.stone.sesame.model.extensions.ExtensionsHandle;
import io.github.stone.sesame.data.SettingsStore;
import io.github.stone.sesame.model.task.antFarm.AntFarm.TaskStatus;
import io.github.stone.sesame.model.task.antFarm.AntFarmRpcCall;
import io.github.stone.sesame.model.task.antGame.GameTask;
import io.github.stone.sesame.rpc.intervallimit.FixedOrRangeIntervalLimit;
import io.github.stone.sesame.rpc.intervallimit.RpcIntervalLimit;
import io.github.stone.sesame.ui.ObjReference;
import io.github.stone.sesame.util.AverageMath;
import io.github.stone.sesame.util.FileUtil;
import io.github.stone.sesame.util.JsonUtil;
import io.github.stone.sesame.util.ListUtil;
import io.github.stone.sesame.util.Log;
import io.github.stone.sesame.util.IconRegistry;
import io.github.stone.sesame.util.TaskIconUtil;
import io.github.stone.sesame.util.MessageUtil;
import io.github.stone.sesame.util.NotificationUtil;
import io.github.stone.sesame.util.RandomUtil;
import io.github.stone.sesame.util.Statistics;
import io.github.stone.sesame.util.Status;
import io.github.stone.sesame.util.StringUtil;
import io.github.stone.sesame.util.TimeUtil;
import io.github.stone.sesame.util.idMap.AntForestHuntTaskListMap;
import io.github.stone.sesame.data.SettingsStore;
import io.github.stone.sesame.util.idMap.MiniGameTaskListMap;
import io.github.stone.sesame.util.idMap.AntForestVitalityTaskListMap;
import io.github.stone.sesame.util.idMap.MonopolyTaskListMap;
import io.github.stone.sesame.util.idMap.PathThemeMapListMap;
import io.github.stone.sesame.util.idMap.UserIdMap;
import io.github.stone.sesame.util.idMap.VitalityBenefitIdMap;
import lombok.Getter;

/**
 * 蚂蚁森林V2
 */
public class AntForestV2 extends ModelTask {

    private static final String TAG = AntForestV2.class.getSimpleName();

    private static final int HELP_FRIEND_COLLECT_CANDIDATE_LIMIT = 20;

    /** 直接完成接口结果：0=成功，1=400000040 不支持 rpc，2=其他失败 */
    private static final int FINISH_OK = 0;
    private static final int FINISH_UNSUPPORTED_RPC = 1;
    private static final int FINISH_FAILED = 2;

    /**
     * 新版保护地任务：只有洪山动物园区域下发了任务场景，其余区域没有任务列表。
     */
    private static String MONOPOLY_REGION_HSDWY = "hongshandongwuyuan";
    private static final String MONOPOLY_TASK_SCENE_HSDWY = "ANTFOREST_MONOPOLY_TASK_HSDWY";

    /**
     * 新版保护地任务的浏览时长上限（秒）：服务端下发 timeCount 后要等这么久才能提交完成，
     * 超出上限视为异常数据，不阻塞本轮任务。
     */
    private static final long MONOPOLY_MAX_TASK_SECONDS = 300L;

    private static final AverageMath offsetTimeMath = new AverageMath(5);

    private static final Map<String, Long> usingProps = new ConcurrentHashMap<>();

    private static final Map<String, String> dressMap;

    private static final Set<String> AntForestTaskTypeSet;

    static {
        dressMap = new HashMap<>();
        // position To positionType
        dressMap.put("tree__main", "treeMain");
        dressMap.put("bg__sky_0", "bgSky0");
        dressMap.put("bg__sky_cloud", "bgSkyCloud");
        dressMap.put("bg__ground_a", "bgGroundA");
        dressMap.put("bg__ground_b", "bgGroundB");
        dressMap.put("bg__ground_c", "bgGroundC");
        // positionType To position
        dressMap.put("treeMain", "tree__main");
        dressMap.put("bgSky0", "bg__sky_0");
        dressMap.put("bgSkyCloud", "bg__sky_cloud");
        dressMap.put("bgGroundA", "bg__ground_a");
        dressMap.put("bgGroundB", "bg__ground_b");
        dressMap.put("bgGroundC", "bg__ground_c");

        AntForestTaskTypeSet = new HashSet<>();
        AntForestTaskTypeSet.add("VITALITYQIANDAOPUSH"); //
        AntForestTaskTypeSet.add("ONE_CLICK_WATERING_V1"); // 给随机好友一键浇水
        AntForestTaskTypeSet.add("GYG_YUEDU_2"); // 去森林图书馆逛15s
        AntForestTaskTypeSet.add("GYG_TBRS"); // 逛一逛淘宝人生
        AntForestTaskTypeSet.add("TAOBAO_tab2_2023"); // 去淘宝看科普视频
        AntForestTaskTypeSet.add("GYG_diantao"); // 逛一逛点淘得红包
        AntForestTaskTypeSet.add("GYG-taote"); // 逛一逛淘宝特价版
        AntForestTaskTypeSet.add("NONGCHANG_20230818"); // 逛一逛淘宝芭芭农场
    }

    private final AtomicInteger taskCount = new AtomicInteger(0);

    private String selfId;

    private Integer tryCountInt;

    private Integer retryIntervalInt;

    private Integer advanceTimeInt;

    private Integer checkIntervalInt;

    private FixedOrRangeIntervalLimit collectIntervalEntity;

    private FixedOrRangeIntervalLimit doubleCollectIntervalEntity;

    private final AverageMath delayTimeMath = new AverageMath(5);

    private final ObjReference<Long> collectEnergyLockLimit = new ObjReference<>(0L);

    /** P11-B · 多线路收能量：线路线程独立计时，不与其它线路共用收能量锁（Love 1.6.9） */
    private static final ThreadLocal<Long> LINE_LAST_COLLECT = ThreadLocal.withInitial(() -> 0L);
    private static final java.util.concurrent.atomic.AtomicInteger MULTI_LINE_ERROR_COUNT =
            new java.util.concurrent.atomic.AtomicInteger(0);
    private static volatile double MULTI_LINE_PACE_SCALE = 1.0d;
    /** P11-B · 本轮线路数，仅只收能量时间生效 */
    private int multiThreadCountInt = 2;

    /** 森林受限自动试探：开关与间隔（小时）。账号默认跟随全局。 */
    private BooleanModelField forestProbeEnabled;
    private IntegerModelField forestProbeIntervalHours;

    private BooleanModelField collectEnergy;
    /** 找能量（Love 1.6.6）：正常收完后从森林主页「找能量」入口再探一轮可收好友 */
    private BooleanModelField findEnergy;
    private BooleanModelField expiredEnergy;
    private BooleanModelField energyRain;
    private IntegerModelField advanceTime;
    private IntegerModelField tryCount;
    private IntegerModelField retryInterval;
    private SelectModelField dontCollectList;

    private BooleanModelField drawGameCenterAward;
    private BooleanModelField autoClaimLeyuanGameAward;
    private ChoiceModelField CollectSelfEnergyType;

    private IntegerModelField CollectSelfEnergyThreshold;
    private IntegerModelField collectRobExpandEnergy;
    private BooleanModelField collectWateringBubble;
    private BooleanModelField batchRobEnergy;
    private BooleanModelField balanceNetworkDelay;
    //PK能量
    private BooleanModelField pkEnergy;
    private ChoiceModelField whackModeName;
    private IntegerModelField whackModeGames;
    private IntegerModelField whackModeCount;
    private IntegerModelField earliestwhackMoleTime;

    // 定义运行模式名称数组（需提前声明，与原 Kotlin 中的 whackMoleModeNames 对应）

    private BooleanModelField collectProp;
    private StringModelField queryInterval;
    private StringModelField collectInterval;
    /** P11-B · 多线程收能量开关（仅在「只收能量时间」内生效） */
    private BooleanModelField multiThreadCollect;
    /** P11-B · 同时收取的线路数，1~10，默认 2 */
    private IntegerModelField multiThreadCount;
    private StringModelField doubleCollectInterval;
    private ChoiceModelField doubleClickType;
    private ListModelField.ListJoinCommaToStringModelField doubleCardTime;
    @Getter
    private IntegerModelField doubleCountLimit;
    private IntegerModelField CollectBombEnergyLimit;
    private BooleanModelField useEnergyRainLimit;
    private BooleanModelField doubleCardConstant;
    private ChoiceModelField helpFriendCollectType;
    private SelectModelField helpFriendCollectList;

    private IntegerModelField helpFriendCollectListLimit;
    private IntegerModelField returnWater33;
    private IntegerModelField returnWater18;
    private IntegerModelField returnWater10;
    private BooleanModelField receiveForestTaskAward;

    private BooleanModelField AutoAntForestVitalityTaskList;
    private SelectModelField AntForestVitalityTaskList;
    private ChoiceModelField waterFriendType;
    private BooleanModelField waterFriendEnergySendChat;

    private BooleanModelField waterFriendEnergyFirst;
    private SelectAndCountModelField waterFriendList;

    private SelectAndCountModelField wateredFriendList;

    private BooleanModelField doubleWaterFriendEnergy;
    private StringModelField waterFriendTime;

    private SelectModelField giveEnergyRainList;
    private BooleanModelField vitalityExchangeBenefit;
    private SelectAndCountModelField vitality_ExchangeBenefitList;
    private BooleanModelField vitalitySecKill;
    private SelectModelField vitality_SecKillList;
    private BooleanModelField userPatrol;
    private BooleanModelField monopolyPatrol;
    private BooleanModelField monopolyTasks;
    private BooleanModelField newMonopolyExchangeTree;

    private BooleanModelField preNewMonopolyExchangeTree;

    private BooleanModelField switchNewMonopolyMap;
    private BooleanModelField monopolyAnimalEnergy;
    private BooleanModelField monopolyContinuousDispatch;
    private BooleanModelField monopolyMaxEnergyDispatch;
    private ChoiceModelField monopolyDispatchPriority;
    private BooleanModelField AutoMonopolyTaskList;
    private SelectModelField MonopolyTaskList;
    private BooleanModelField collectGiftBox;
    private BooleanModelField medicalHealth;
    private BooleanModelField greenLife;
    private BooleanModelField marketBrowseTask;

    private BooleanModelField greenRent;
    private BooleanModelField combineAnimalPiece;
    private ChoiceModelField consumeAnimalPropType;
    private SelectModelField whoYouWantToGiveTo;
    private BooleanModelField ecoLife;
    private BooleanModelField youthPrivilege;
    private SelectModelField ecoLifeOptions;
    private BooleanModelField dress;
    private TextModelField dressDetailList;
    private BooleanModelField readForest;
    private BooleanModelField fetchEnergyDynamic;

    private static int totalCollected = 0;
    private static int totalHelpCollected = 0;
    private static boolean hasErrorWait = false;

    /** 找能量接口异常后的冷却 key、时长与单轮最多尝试次数（Love 1.6.6） */
    private static final String TAKE_LOOK_NEXT_TIME_KEY = "Forest::nextTakeLookTime";
    private static final long TAKE_LOOK_COOLDOWN_MS = TimeUnit.MINUTES.toMillis(15);
    private static final int TAKE_LOOK_MAX_ATTEMPTS = 10;

    @Getter
    private Set<String> dontCollectMap = new HashSet<>();

    @Override
    public String getName() {
        return "森林";
    }

    @Override
    public ModelGroup getGroup() {
        return ModelGroup.FOREST;
    }

    private BooleanModelField loveteamWater;
    private IntegerModelField loveteamWaterNum;

    private BooleanModelField partnerteamWater;
    private IntegerModelField partnerteamWaterNum;
    private IntegerModelField partnerteamWaterMax;
    private BooleanModelField ForestHunt;
    private BooleanModelField AutoAntForestHuntTaskList;
    private SelectModelField AntForestHuntTaskList;
    private BooleanModelField ForestHuntDraw;
    private BooleanModelField ForestHuntHelp;
    private SelectModelField ForestHuntHelpList;

    private BooleanModelField continuousUseDoubleClick;
    private BooleanModelField continuousUseStealthCard;

    private IntegerModelField continuousUseShieldHour;

    //翻倍卡智能使用（新规则，规则来源 https://github.com/Notatat/multiplier-card-calculator）
    private BooleanModelField smartUseRobExpandCard;
    private ChoiceModelField robExpandCardPlanMode;
    private IntegerModelField robExpandCardMaxRouteDays;
    private SelectAndCountModelField robExpandCardLimits;
    private BooleanModelField NORMALForestHuntHelp;
    private BooleanModelField ACTIVITYForestHuntHelp;

    private BooleanModelField energyPvp;
    /** P8 · D12 · 1V1 能量补给站竞猜范围（Love 1.6.9 最终形态 + ST 不竞猜）：0 都启动，1 仅回收竞猜，2 仅黄金竞猜，3 不竞猜。 */
    private static final int PVP_QUIZ_BOTH = 0;
    private static final int PVP_QUIZ_RECYCLE_ONLY = 1;
    private static final int PVP_QUIZ_GOLD_ONLY = 2;
    private static final int PVP_QUIZ_NONE = 3;
    private ChoiceModelField pvpQuizMode;

    @Override
    public ModelFields getFields() {
        ModelFields modelFields = new ModelFields();
        // 运行参数组最前：自动试探开关 + 子字段间隔
        modelFields.addField(forestProbeEnabled = new BooleanModelField("forestProbeEnabled", "自动试探 | 开关", false));
        modelFields.addField(forestProbeIntervalHours = new IntegerModelField("forestProbeIntervalHours", "自动试探 | 间隔(小时)", 4, 1, 24));
        forestProbeIntervalHours.setParentCode("forestProbeEnabled");
        modelFields.addField(collectEnergy = new BooleanModelField("collectEnergy", "收集能量", false));
        modelFields.addField(findEnergy = new BooleanModelField("findEnergy", "找能量", false));
        findEnergy.setDescription("正常收完能量后，从森林主页的找能量入口再次探查好友能量，减少漏收");
        modelFields.addField(dontCollectList = new SelectModelField("dontCollectList", "不收取能量列表", new LinkedHashSet<>(), AlipayUser::getList));
        modelFields.addField(batchRobEnergy = new BooleanModelField("batchRobEnergy", "一键收取", false));
        modelFields.addField(CollectSelfEnergyType = new ChoiceModelField("CollectSelfEnergyType", "收单个能量球 | " + "方式", CollectSelfType.ALL, CollectSelfType.nickNames));
        modelFields.addField(CollectSelfEnergyThreshold = new IntegerModelField("CollectSelfEnergyThreshold", "收单个能量球阈值", 0, 0, 10000));
        modelFields.addField(pkEnergy = new BooleanModelField("pkEnergy", "Pk榜收取 | 开关", false));
        modelFields.addField(energyPvp = new BooleanModelField("energyPvp", "1V1能量挑战 | 开关", false));
        // P8 · D12 · 与 Love 1.6.9 一致：一个四选一字段控制回收竞猜、黄金竞猜或不竞猜
        modelFields.addField(pvpQuizMode = new ChoiceModelField("pvpQuizMode", "1V1能量补给站 | 竞猜", PVP_QUIZ_BOTH,
                new String[]{"都启动", "仅回收竞猜", "仅黄金竞猜", "不竞猜"}));
        pvpQuizMode.setParentCode("energyPvp");
        pvpQuizMode.setDescription("点开选择同时启动回收竞猜和黄金竞猜，或只启动其中一个，或不竞猜；黄金竞猜按服务端每轮状态押涨跌并回查领奖，多轮参与、每轮消耗能量");
        modelFields.addField(collectWateringBubble = new BooleanModelField("collectWateringBubble", "收取金球", false));
        modelFields.addField(wateredFriendList = new SelectAndCountModelField("wateredFriendList", "统计 | 应被好友浇水", new LinkedHashMap<>(), AlipayUser::getList, "请填写被浇水次数(用于核对金球)"));
        modelFields.addField(collectRobExpandEnergy = new IntegerModelField("collectRobExpandEnergy", "倍卡额外能量(大于该值收取)", 10000000, 0, 10000000));
        modelFields.addField(expiredEnergy = new BooleanModelField("expiredEnergy", "收取过期能量", false));
        modelFields.addField(queryInterval = new StringModelField("queryInterval", "查询间隔(毫秒或毫秒范围)", "500-1000"));
        modelFields.addField(collectInterval = new StringModelField("collectInterval", "收取间隔" + "(毫秒或毫秒范围)", "1000" + "-1500"));
        modelFields.addField(doubleCollectInterval = new StringModelField("doubleCollectInterval", "双击间隔(毫秒或毫秒范围)", "50-150"));
        modelFields.addField(balanceNetworkDelay = new BooleanModelField("balanceNetworkDelay", "平衡网络延迟", true));
        modelFields.addField(advanceTime = new IntegerModelField("advanceTime", "提前时间(毫秒)", 0, Integer.MIN_VALUE, 500));
        modelFields.addField(tryCount = new IntegerModelField("tryCount", "尝试收取(次数)", 1, 0, 10));
        modelFields.addField(retryInterval = new IntegerModelField("retryInterval", "重试间隔(毫秒)", 1000, 0, 10000));
        // P11-B · 多线程收能量（Love 1.6.9）：默认关闭，仅在「只收能量时间」内生效
        modelFields.addField(multiThreadCollect = new BooleanModelField("multiThreadCollect", "多线程收取能量", false));
        multiThreadCollect.setDescription("仅在基础设置「只收能量时间」内生效：多条线路同时收取好友能量，其余时间仍单人收取；出现异常会自动放慢");
        modelFields.addField(multiThreadCount = new IntegerModelField("multiThreadCount", "多线程线路数", 2, 1, 10));
        multiThreadCount.setParentCode("multiThreadCollect");
        multiThreadCount.setDescription("同时收取的线路数，1~10，默认 2；线路越多，请求总量越大");
        modelFields.addField(drawGameCenterAward = new BooleanModelField("drawGameCenterAward", "森林乐园 | 游戏宝箱", true));
        modelFields.addField(autoClaimLeyuanGameAward = new BooleanModelField("autoClaimLeyuanGameAward", "森林乐园 | 自动领游戏奖励", true));
        modelFields.addField(CollectBombEnergyLimit = new IntegerModelField("CollectBombEnergyLimit", "单个炸弹能量大于该值收取", 0, 0, 100000));
        modelFields.addField(continuousUseDoubleClick = new BooleanModelField("continuousUseDoubleClick", "连续兑换使用 | 双击卡", false));
        modelFields.addField(continuousUseStealthCard = new BooleanModelField("continuousUseStealthCard", "连续兑换使用 | 隐身卡", false));
        modelFields.addField(continuousUseShieldHour = new IntegerModelField("continuousUseShieldHour", "连续兑换使用 | 保护罩剩余小时(0关闭)", 0, 0, 168));
        modelFields.addField(smartUseRobExpandCard = new BooleanModelField("smartUseRobExpandCard", "翻倍卡 | 智能使用(新规则)", false));
        modelFields.addField(robExpandCardPlanMode = new ChoiceModelField("robExpandCardPlanMode", "翻倍卡 | 使用方案", MultiplierCardPlanner.MODE_LONGEST, new String[]{"仅最后一张2倍", "每天2倍收尾", "最长时长"}));
        modelFields.addField(robExpandCardMaxRouteDays = new IntegerModelField("robExpandCardMaxRouteDays", "翻倍卡 | 路线最多天数(0=不限)", 0, 0, 9999));
        modelFields.addField(robExpandCardLimits = new SelectAndCountModelField("robExpandCardLimits", "翻倍卡 | 限制", defaultRobExpandCardLimits(), CustomOption::getRobExpandCardLimitOptions, "请填写每日使用次数(最大10)或天数上限"));
        modelFields.addField(returnWater10 = new IntegerModelField("returnWater10", "返水 | 10克需收能量" + "(关闭:0)", 0));
        modelFields.addField(returnWater18 = new IntegerModelField("returnWater18", "返水 | 18克需收能量" + "(关闭:0)", 0));
        modelFields.addField(returnWater33 = new IntegerModelField("returnWater33", "返水 | 33克需收能量" + "(关闭:0)", 0));
        modelFields.addField(waterFriendType = new ChoiceModelField("waterFriendType", "浇水 | 动作", WaterFriendType.WATER_00, WaterFriendType.nickNames));
        modelFields.addField(waterFriendList = new SelectAndCountModelField("waterFriendList", "浇水 | 好友列表", new LinkedHashMap<>(), AlipayUser::getList, "请填写浇水次数(每日)"));
        modelFields.addField(waterFriendEnergySendChat = new BooleanModelField("waterFriendEnergySendChat", "浇水 | 发送已浇水提醒", false));
        modelFields.addField(waterFriendEnergyFirst = new BooleanModelField("waterFriendEnergyFirst", "浇水 | 每次首先执行", false));
        modelFields.addField(doubleWaterFriendEnergy = new BooleanModelField("doubleWaterFriendEnergy", "浇水 | 强制检查重复一次", false));
        modelFields.addField(waterFriendTime = new StringModelField("waterFriendTime", "浇水 | 执行开始时间", ""));
        modelFields.addField(helpFriendCollectType = new ChoiceModelField("helpFriendCollectType", "复活能量 | 动作", HelpFriendCollectType.NONE, HelpFriendCollectType.nickNames));
        modelFields.addField(helpFriendCollectList = new SelectModelField("helpFriendCollectList", "复活能量 | 好友列表", new LinkedHashSet<>(), AlipayUser::getList));
        modelFields.addField(helpFriendCollectListLimit = new IntegerModelField("helpFriendCollectListLimit", "复活好友能量下限(大于等于该值复活)", 0, 0, 100000));
        modelFields.addField(vitalityExchangeBenefit = new BooleanModelField("vitalityExchangeBenefit", "活力值 | 兑换权益", false));
        modelFields.addField(vitality_ExchangeBenefitList = new SelectAndCountModelField("vitality_ExchangeBenefitList", "活力值 | 权益列表", new LinkedHashMap<>(), VitalityBenefit::getList, "请填写兑换次数(每日)"));
        modelFields.addField(vitalitySecKill = new BooleanModelField("vitalitySecKill", "活力值丨12点秒杀", false));
        vitalitySecKill.setDescription("每天中午 12:00 活力值商店限量秒杀：整点前校时/预热，整点毫秒级连打，过点 5 分钟内补抢");
        modelFields.addField(vitality_SecKillList = new SelectModelField("vitality_SecKillList", "活力值丨秒杀列表", new LinkedHashSet<>(), VitalityBenefit::getUnionList,
                "只勾选带「秒杀」标记的限量商品，勾选顺序即开抢顺序；按各账号自己的商品清单生效，本账号没有的看不到"));
        vitality_SecKillList.setParentCode("vitalitySecKill");
        modelFields.addField(whackModeName = new ChoiceModelField("whackModeName", "6秒拼手速 | 运行模式", whackModeNames.CLOSE, whackModeNames.nickNames));
        modelFields.addField(whackModeGames = new IntegerModelField("whackModeGames", "6秒拼手速 | 激进模式局数", 5));
        modelFields.addField(whackModeCount = new IntegerModelField("whackModeCount", "6秒拼手速 | 兼容模式击打数", 15));
        modelFields.addField(earliestwhackMoleTime = new IntegerModelField("earliestwhackMoleTime", "6秒拼手速 | 最早执行(24小时制)", 8, 0, 23));
        modelFields.addField(collectProp = new BooleanModelField("collectProp", "收集道具", false));
        modelFields.addField(whoYouWantToGiveTo = new SelectModelField("whoYouWantToGiveTo", "赠送道具好友列表", new LinkedHashSet<>(), AlipayUser::getList, "会赠送所有可送道具都给已选择的好友"));
        modelFields.addField(energyRain = new BooleanModelField("energyRain", "收集能量雨", false));
        modelFields.addField(giveEnergyRainList = new SelectModelField("giveEnergyRainList", "赠送能量雨好友列表", new LinkedHashSet<>(), AlipayUser::getList));
        modelFields.addField(useEnergyRainLimit = new BooleanModelField("useEnergyRainLimit", "兑换使用限时能量雨卡", false));
        modelFields.addField(userPatrol = new BooleanModelField("userPatrol", "旧版保护地巡护", false));
        modelFields.addField(combineAnimalPiece = new BooleanModelField("combineAnimalPiece", "合成动物碎片", false));
        modelFields.addField(consumeAnimalPropType = new ChoiceModelField("consumeAnimalPropType", "派遣动物伙伴", ConsumeAnimalPropType.NONE, ConsumeAnimalPropType.nickNames));
        modelFields.addField(monopolyDispatchPriority = new ChoiceModelField("monopolyDispatchPriority", "动物伙伴 | 派遣版本", 0, new String[]{"只派新版", "只派旧版"}));
        modelFields.addField(monopolyContinuousDispatch = new BooleanModelField("monopolyContinuousDispatch", "新版动物伙伴 | 连续派遣", false));
        modelFields.addField(monopolyMaxEnergyDispatch = new BooleanModelField("monopolyMaxEnergyDispatch", "新版动物伙伴 | 最大收能量派遣", false));
        modelFields.addField(monopolyPatrol = new BooleanModelField("monopolyPatrol", "新版保护地 | 自动前进", false));
        modelFields.addField(monopolyAnimalEnergy = new BooleanModelField("monopolyAnimalEnergy", "新版动物伙伴 | 领取能量", false));
        modelFields.addField(monopolyTasks = new BooleanModelField("monopolyTasks", "新版保护地 | 自动任务", false));
        modelFields.addField(newMonopolyExchangeTree = new BooleanModelField("newMonopolyExchangeTree", "新版保护地 | 领取证书", false));
        modelFields.addField(preNewMonopolyExchangeTree = new BooleanModelField("preNewMonopolyExchangeTree", "新版保护地 | 提前兑换未开始保护地证书", false));
        modelFields.addField(switchNewMonopolyMap = new BooleanModelField("switchNewMonopolyMap", "新版保护地 | 切换最新可保护地图", false));
        modelFields.addField(AutoMonopolyTaskList = new BooleanModelField("AutoMonopolyTaskList", "新版保护地 | 推荐黑白名单", true));
        modelFields.addField(MonopolyTaskList = new SelectModelField("MonopolyTaskList", "新版保护地 | 黑白名单列表", new LinkedHashSet<>(), AlipayMonopolyTaskList::getList));
        modelFields.addField(receiveForestTaskAward = new BooleanModelField("receiveForestTaskAward", "森林任务", false));
        modelFields.addField(AutoAntForestVitalityTaskList = new BooleanModelField("AutoAntForestVitalityTaskList", "活力值 | 推荐黑白名单", true));
        modelFields.addField(AntForestVitalityTaskList = new SelectModelField("AntForestVitalityTaskList", "活力值 | 黑名单列表", new LinkedHashSet<>(), AlipayAntForestVitalityTaskList::getList));
        modelFields.addField(collectGiftBox = new BooleanModelField("collectGiftBox", "领取礼盒", false));
        modelFields.addField(medicalHealth = new BooleanModelField("medicalHealth", "医疗健康", false));
        modelFields.addField(greenLife = new BooleanModelField("greenLife", "森林集市", false));
        modelFields.addField(marketBrowseTask = new BooleanModelField("marketBrowseTask", "绿植浏览", false));
        modelFields.addField(greenRent = new BooleanModelField("greenRent", "绿色租赁", false));
        modelFields.addField(readForest = new BooleanModelField("readForest", "无纸阅读", false));
        modelFields.addField(youthPrivilege = new BooleanModelField("youthPrivilege", "青春特权 | 森林道具", false));
        modelFields.addField(ecoLife = new BooleanModelField("ecoLife", "绿色行动 | 开启", false));
        modelFields.addField(ecoLifeOptions = new SelectModelField("ecoLifeOptions", "绿色行动 | 选项", new LinkedHashSet<>(), CustomOption::getEcoLifeOptions, "光盘行动需要先手动完成一次"));
        modelFields.addField(partnerteamWater = new BooleanModelField("partnerteamWater", "组队合种浇水", false));
        modelFields.addField(partnerteamWaterNum = new IntegerModelField("partnerteamWaterNum", "组队合种浇水" + "(g)", 10, 10, 5000));
        modelFields.addField(partnerteamWaterMax = new IntegerModelField("partnerteamWaterMax", "组队合种浇水上限（0不限)", 0, 0, 99999999));
        modelFields.addField(loveteamWater = new BooleanModelField("loveteamWater", "真爱合种浇水", false));
        modelFields.addField(loveteamWaterNum = new IntegerModelField("loveteamWaterNum", "真爱合种浇水" + "(g)", 20, 20, 10000));
        modelFields.addField(ForestHunt = new BooleanModelField("ForestHunt", "森林寻宝", false));
        modelFields.addField(AutoAntForestHuntTaskList = new BooleanModelField("AutoAntForestHuntTaskList", "抽抽乐任务 | 推荐黑白名单", true));
        modelFields.addField(AntForestHuntTaskList = new SelectModelField("AntForestHuntTaskList", "抽抽乐任务 | 黑名单列表", new LinkedHashSet<>(), AlipayAntForestHuntTaskList::getList));
        modelFields.addField(ForestHuntDraw = new BooleanModelField("ForestHuntDraw", "森林寻宝抽奖", false));
        modelFields.addField(dress = new BooleanModelField("dress", "装扮保护 | 开启", false));
        modelFields.addField(dressDetailList = new TextModelField("dressDetailList", "装扮保护 | " + "装扮信息", ""));
        modelFields.addField(new EmptyModelField("dressDetailListClear", "装扮保护 | 装扮信息清除", () -> dressDetailList.reset()));
        modelFields.addField(fetchEnergyDynamic = new BooleanModelField("fetchEnergyDynamic", "获取能量动态", true));
        return modelFields;
    }

    @Override
    public Boolean check() {
        if (RuntimeInfo.getInstance().getLong(RuntimeInfo.RuntimeInfoKey.ForestPauseTime) > System.currentTimeMillis()) {
            Log.forest("异常等待中，暂不执行检测！");
            Log.error("异常等待中，暂不执行检测！");
            return false;
        }
        return true;
    }

    @Override
    public Boolean isSync() {
        return true;
    }

    @Override
    public void boot(ClassLoader classLoader) {
        super.boot(classLoader);
        FixedOrRangeIntervalLimit queryIntervalLimit = new FixedOrRangeIntervalLimit(queryInterval.getValue(), 10, 10000);
        RpcIntervalLimit.addIntervalLimit("alipay.antforest.forest.h5.queryHomePage", queryIntervalLimit);
        RpcIntervalLimit.addIntervalLimit("alipay.antforest.forest.h5.queryFriendHomePage", queryIntervalLimit);
        RpcIntervalLimit.addIntervalLimit("alipay.antmember.forest.h5.collectEnergy", 0);
        RpcIntervalLimit.addIntervalLimit("alipay.antmember.forest.h5.queryEnergyRanking", 100);
        RpcIntervalLimit.addIntervalLimit("alipay.antforest.forest.h5.fillUserRobFlag", 500);
        tryCountInt = tryCount.getValue();
        retryIntervalInt = retryInterval.getValue();
        advanceTimeInt = advanceTime.getValue();
        // P11-B · 线路数读取并夹紧到 1~10，异常回退 2
        try {
            Integer mt = multiThreadCount == null ? null : multiThreadCount.getValue();
            multiThreadCountInt = Math.max(1, Math.min(10, mt == null ? 2 : mt));
        } catch (Throwable ignored) {
            multiThreadCountInt = 2;
        }
        checkIntervalInt = SettingsStore.getCheckInterval().getValue();
        dontCollectMap = dontCollectList.getValue();
        collectIntervalEntity = new FixedOrRangeIntervalLimit(collectInterval.getValue(), 50, 10000);
        doubleCollectIntervalEntity = new FixedOrRangeIntervalLimit(doubleCollectInterval.getValue(), 10, 5000);
        delayTimeMath.clear();
        AntForestRpcCall.init();
    }

    @Override
    public void run() {
        try {
            Log.forest("执行开始-蚂蚁森林");
            ForestVitalitySecKill.scheduleIfNeeded(this);
            NotificationUtil.setStatusTextExec();
            taskCount.set(0);
            selfId = UserIdMap.getCurrentUid();
            hasErrorWait = false;
            // 锁定本轮账号：期间受限状态的读写一律按它，切号也不会记到别人头上
            TaskCommon.beginForestTask(selfId);

            // 自动试探开启且距上次试探达到设定间隔，或手动触发：本轮只做试探动作，出结果即退出
            // 手动触发时（配置页「试探」按钮）跳过试探间隔
            boolean forceProbe = TaskCommon.consumeForceProbe(selfId);
            boolean autoProbe = Boolean.TRUE.equals(forestProbeEnabled.getValue());
            if ((forceProbe || autoProbe) && TaskCommon.beginForestProbe(
                    forceProbe,
                    forestProbeIntervalHours.getValue() == null
                            ? 4
                            : forestProbeIntervalHours.getValue())) {
                try {
                    probeForestRestrict();
                } finally {
                    TaskCommon.endForestProbe();
                }
                Log.forest("执行结束-蚂蚁森林");
                return;
            }

            if (waterFriendEnergyFirst.getValue()) {
                waterFriendEnergy();
            }


            if (useEnergyRainLimit.getValue()) {
                useEnergyRainCard();
            }

            if (energyRain.getValue()) {
                energyRain();
            }

            if (ecoLife.getValue()) {
                ecoLife();
            }

            if (youthPrivilege.getValue()) {
                Privilege.youthPrivilege();
            }
            //连续兑换使用道具卡片
            continuousUseCardOptions();

            if (receiveForestTaskAward.getValue()) {
                vantiepSign();
            }

            JSONObject selfHomeObject = collectSelfEnergy();
            // P11-B · 只在「只收能量时间」且开启多线程时走多线路；其余情况完全保持原单人链路
            if (TaskCommon.IS_ENERGY_TIME && Boolean.TRUE.equals(multiThreadCollect.getValue())
                    && Boolean.TRUE.equals(collectEnergy.getValue()) && !isForestRestricted()) {
                collectFriendsEnergyMultiThread();
            } else {
            List<HelpFriendCollectCandidate> helpFriendCollectCandidates = new ArrayList<>();
            try {
                JSONObject friendsObject = new JSONObject(AntForestRpcCall.queryEnergyRanking());
                if (MessageUtil.checkResultCode(TAG, friendsObject)) {
                    //每天一次: 复用本轮能量榜响应更新好友统计ta的总能量, 不额外发请求; 取不到数据则不打标记下轮重试
                    if (!Status.hasFlagToday("FriendWatch::energySummation")) {
                        int count = FriendWatch.updateEnergySummation(friendsObject);
                        if (count > 0) {
                            Status.flagToday("FriendWatch::energySummation");
                            Log.forest("好友统计🌲好友ta的总能量已更新" + count + "条请移步“好友统计”菜单中查看");
                        }
                    }
                    // P11-A · 不再硬编码从第 20 位开始：按「已处理集合」去重，避免漏人/重复访问
                    java.util.Set<String> processedFriends = new java.util.HashSet<>();
                    collectFriendsEnergy(friendsObject, "ordinary", false, processedFriends, helpFriendCollectCandidates);
                    int pos = 20;
                    List<String> idList = new ArrayList<>();
                    JSONArray totalDatas = friendsObject.getJSONArray("totalDatas");
                    while (pos < totalDatas.length()) {
                        JSONObject friend = totalDatas.getJSONObject(pos);
                        pos++;
                        String uid = friend.optString("userId", "");
                        if (uid.isEmpty() || processedFriends.contains(uid)) {
                            continue;
                        }
                        idList.add(uid);
                        if (idList.size() >= 20) {
                            collectFriendsEnergyBatch(idList, "ordinary", processedFriends, helpFriendCollectCandidates);
                            idList.clear();
                        }
                    }
                    if (!idList.isEmpty()) {
                        collectFriendsEnergyBatch(idList, "ordinary", processedFriends, helpFriendCollectCandidates);
                    }
                }
                selfHomeObject = collectSelfEnergy();
            } catch (Throwable t) {
                Log.error(TAG, "queryEnergyRanking err:");
                Log.printStackTrace(TAG, t);
            }
            protectFriendEnergy(helpFriendCollectCandidates);
            }

            // 找能量：模拟森林主页「找能量」入口，再次探查好友能量，减少榜单状态滞后造成的漏收（Love 1.6.6）
            if (Boolean.TRUE.equals(findEnergy.getValue()) && Boolean.TRUE.equals(collectEnergy.getValue())) {
                collectEnergyByTakeLook();
            }

            if (!TaskCommon.IS_ENERGY_TIME && selfHomeObject != null) {
                String whackMoleStatus = selfHomeObject.optString("whackMoleStatus");
                if (Objects.equals("CAN_PLAY", whackMoleStatus) || Objects.equals("CAN_INITIATIVE_PLAY", whackMoleStatus) || Objects.equals("NEED_MORE_FRIENDS", whackMoleStatus)) {
                    checkAndHandleWhackMole();
                }
                boolean hasMore = false;
                do {
                    if (hasMore) {
                        hasMore = false;
                        selfHomeObject = querySelfHome();
                    }
                    if (collectWateringBubble.getValue()) {
                        JSONArray wateringBubbles = selfHomeObject.has("wateringBubbles") ? selfHomeObject.getJSONArray("wateringBubbles") : new JSONArray();
                        if (wateringBubbles.length() > 0) {
                            int collected = 0;
                            for (int i = 0; i < wateringBubbles.length(); i++) {
                                JSONObject wateringBubble = wateringBubbles.getJSONObject(i);
                                String bizType = wateringBubble.getString("bizType");
                                String friendShowName = UserIdMap.getShowName(wateringBubble.getString("userId"));
                                switch (bizType) {
                                    case "jiaoshui": {
                                        JSONObject joEnergy = new JSONObject(AntForestRpcCall.collectEnergy(bizType, selfId, wateringBubble.getLong("id")));
                                        if (MessageUtil.checkResultCode("收取[我]的浇水金球", joEnergy)) {
                                            JSONArray bubbles = joEnergy.optJSONArray("bubbles");
                                            for (int j = 0; bubbles != null && j < bubbles.length(); j++) {
                                                JSONObject bubbleJo = bubbles.optJSONObject(j);
                                                if (bubbleJo != null) {
                                                    collected = bubbleJo.optInt("collectedEnergy", collected);
                                                }
                                            }

                                            if (collected > 0) {
                                                //记录被浇水次数
                                                Status.wateredFriendToday(wateringBubble.getString("userId"));
                                                FriendWatch.waterFriendWatch(wateringBubble.getString("userId"), true);
                                                Statistics.addData(Statistics.DataType.WATEREDCOUNT, 1);
                                                String msg = "收取金球🍯[" + friendShowName + "]的浇水[" + collected + "g]";
                                                Log.forest(msg + "#[" + UserIdMap.getShowName(UserIdMap.getCurrentUid()) + "]");
                                                Toast.show(msg);
                                                totalCollected += collected;
                                                Statistics.addData(Statistics.DataType.COLLECTED, collected);
                                            } else {
                                                Log.forest("收取[我]的浇水金球失败");
                                                Log.error("收取[我]的浇水金球失败");
                                            }
                                        }
                                        break;
                                    }
                                    case "fuhuo": {
                                        JSONObject joEnergy = new JSONObject(AntForestRpcCall.collectRebornEnergy());
                                        if (MessageUtil.checkResultCode("收取[我]的复活金球", joEnergy)) {
                                            collected = joEnergy.getInt("energy");
                                            String msg = "收取金球🍯复活[" + collected + "g]";
                                            Log.forest(msg + "#[" + UserIdMap.getShowName(UserIdMap.getCurrentUid()) + "]");
                                            Toast.show(msg);
                                            totalCollected += collected;
                                            Statistics.addData(Statistics.DataType.COLLECTED, collected);
                                        }
                                        break;
                                    }
                                    case "baohuhuizeng": {
                                        JSONObject joEnergy = new JSONObject(AntForestRpcCall.collectEnergy(bizType, selfId, wateringBubble.getLong("id")));
                                        if (MessageUtil.checkResultCodeString("收取[" + friendShowName + "]的复活回赠金球", joEnergy)) {
                                            JSONArray bubbles = joEnergy.optJSONArray("bubbles");
                                            for (int j = 0; bubbles != null && j < bubbles.length(); j++) {
                                                JSONObject bubbleJo = bubbles.optJSONObject(j);
                                                if (bubbleJo != null) {
                                                    collected = bubbleJo.optInt("collectedEnergy", collected);
                                                }
                                            }
                                            if (collected > 0) {
                                                String msg = "收取金球🍯[" + friendShowName + "]复活回赠[" + collected + "g]";
                                                Log.forest(msg + "#[" + UserIdMap.getShowName(UserIdMap.getCurrentUid()) + "]");
                                                Toast.show(msg);
                                                totalCollected += collected;
                                                Statistics.addData(Statistics.DataType.COLLECTED, collected);
                                            } else {
                                                Log.forest("收取[" + friendShowName + "]的复活回赠金球失败");
                                                Log.error("收取[" + friendShowName + "]的复活回赠金球失败");
                                            }
                                        }
                                        break;
                                    }
                                }
                                TimeUtil.sleep(1000L);
                            }
                            if (wateringBubbles.length() >= 20) {
                                hasMore = true;
                            }
                        }
                    }
                    if (collectProp.getValue()) {
                        JSONArray givenProps = selfHomeObject.has("givenProps") ? selfHomeObject.getJSONArray("givenProps") : new JSONArray();
                        if (givenProps.length() > 0) {
                            for (int i = 0; i < givenProps.length(); i++) {
                                JSONObject jo = givenProps.getJSONObject(i);
                                String giveConfigId = jo.getString("giveConfigId");
                                String giveId = jo.getString("giveId");
                                String propName = jo.getJSONObject("propConfig").getString("propName");
                                jo = new JSONObject(AntForestRpcCall.collectProp(giveConfigId, giveId));
                                if (MessageUtil.checkSuccess(TAG, jo)) {
                                    Log.forest("领取道具🎭[" + propName + "]");
                                }
                                TimeUtil.sleep(1000L);
                            }
                            if (givenProps.length() >= 20) {
                                hasMore = true;
                            }
                        }
                    }
                } while (hasMore);
                JSONArray usingUserProps;
                if (selfHomeObject.has("usingUserPropsNew")) {
                    usingUserProps = selfHomeObject.getJSONArray("usingUserPropsNew");
                } else {
                    usingUserProps = selfHomeObject.has("usingUserProps") ? selfHomeObject.getJSONArray("usingUserProps") : new JSONArray();
                }
                boolean canConsumeAnimalProp = true;
                if (usingUserProps.length() > 0) {
                    for (int i = 0; i < usingUserProps.length(); i++) {
                        JSONObject jo = usingUserProps.getJSONObject(i);
                        if (!Objects.equals("animal", jo.optString("propGroup"))) {
                            continue;
                        } else {
                            canConsumeAnimalProp = false;
                        }
                        JSONObject extInfo = new JSONObject(jo.getString("extInfo"));
                        int energy = extInfo.optInt("energy", 0);
                        if (energy > 0 && !extInfo.optBoolean("isCollected")) {
                            String propId = jo.getString("propId");
                            String propType = jo.getString("propType");
                            String shortDay = extInfo.getString("shortDay");
                            String animalName = extInfo.getJSONObject("animal").getString("name");
                            jo = new JSONObject(AntForestRpcCall.collectAnimalRobEnergy(propId, propType, shortDay));
                            if (MessageUtil.checkResultCode(TAG, jo)) {
                                Log.forest("动物能量🦩派遣" + animalName + "收取能量[" + energy + "g]");
                                totalCollected += energy;
                                Statistics.addData(Statistics.DataType.COLLECTED, energy);
                            }
                            TimeUtil.sleep(500);
                            break;
                        }
                    }
                }
                //强制重复浇水一次
                if (doubleWaterFriendEnergy.getValue()) {
                    if (!Status.hasFlagToday("Forest::doubleWaterFriendEnergy")) {
                        doubleWaterFriendEnergy();
                    }
                }

                waterFriendEnergy();

                if (pkEnergy.getValue()) {
                    collectPKEnergy();
                }

                // 组队合种浇水

                //初始任务列表
                if (!Status.hasFlagToday("BlackList::initAntForest")) {
                    initAntForestTaskListMap(AutoAntForestVitalityTaskList.getValue(), AutoAntForestHuntTaskList.getValue(), AutoMonopolyTaskList.getValue(), receiveForestTaskAward.getValue(), ForestHunt.getValue(), monopolyTasks.getValue());
                    Status.flagToday("BlackList::initAntForest");
                }

                // 组队合种浇水
                if (partnerteamWater.getValue()) {
                    teamCooperateWater();
                }
                // 真爱合种浇水
                if (loveteamWater.getValue()) {
                    if (loveteamWaterNum.getValue() >= 20 && loveteamWaterNum.getValue() <= 10000) {
                        loveteam(loveteamWaterNum.getValue());
                    }
                }

                // 森林寻宝
                if (ForestHunt.getValue()) {
                    ForestChouChouLe forestChouChouLe = new ForestChouChouLe();
                    //助力相关字段(ForestHuntHelp/NORMALForestHuntHelp/ACTIVITYForestHuntHelp/ForestHuntHelpList)未注册，传默认值防止空指针中断本轮任务
                    forestChouChouLe.chouChouLe(ForestHuntDraw.getValue(), false, new LinkedHashSet<>(), false, false, AntForestHuntTaskList.getValue());
                }

                if (userPatrol.getValue()) {
                    queryUserPatrol();
                }
                if (combineAnimalPiece.getValue()) {
                    queryAnimalAndPiece();
                }
                // 新版保护地主流程：按区域切换，任务/掷骰/证书兑换由各自开关控制，不受“自动前进”限制
                monopolyRegionMain();

                if (monopolyAnimalEnergy.getValue()) {
                    collectMonopolyAnimalEnergy();
                }
                // 动物伙伴派遣：派遣版本为互斥选择，只执行所选版本；canConsumeAnimalProp 仅旧版使用
                Integer monopolyDispatchPriorityValue = monopolyDispatchPriority.getValue();
                boolean newAnimalFirst = monopolyDispatchPriorityValue == null || monopolyDispatchPriorityValue == 0;
                boolean oldAnimalEnabled = consumeAnimalPropType.getValue() != ConsumeAnimalPropType.NONE;
                boolean newAnimalEnabled = monopolyContinuousDispatch.getValue() || monopolyMaxEnergyDispatch.getValue();
                if (newAnimalFirst) {
                    if (newAnimalEnabled) {
                        dispatchMonopolyAnimalNew();
                    }
                } else if (oldAnimalEnabled) {
                    if (!canConsumeAnimalProp) {
                        Log.forest("已经有动物伙伴在巡护森林");
                    } else {
                        queryAnimalPropList();
                    }
                }
                if (expiredEnergy.getValue()) {
                    popupTask();
                }

                if (receiveForestTaskAward.getValue()) {
                    queryCommonSign();
                    queryTaskList();
                }

                giveProp();
                if (vitalityExchangeBenefit.getValue()) {
                    vitalityExchangeBenefit();
                }
                /* 森林集市 */
                if (greenLife.getValue()) {
                    greenLife();
                }

                /* 绿植浏览（浏览精选商品赚水滴/能量/积分，与 Love 1.6.3 一致） */
                if (marketBrowseTask.getValue()) {
                    GreenPlantBrowse.run();
                }

                // 绿色租赁
                if (greenRent.getValue()) {
                    if (!Status.hasFlagToday("Forest::greenRent")) {
                        greenRent();
                        Status.flagToday("Forest::greenRent");
                    }
                }

                if (medicalHealth.getValue()) {
                    // 医疗健康 绿色医疗 16g*6能量
                    queryForestEnergy("FEEDS");
                    // 医疗健康 电子小票 4g*10能量
                    queryForestEnergy("BILL");
                }

                //无纸阅读: 读免费书攒绿色能量
                if (readForest.getValue()) {
                    ReadForestTask.execute();
                }

                if (dress.getValue()) {
                    dress();
                }



                checkAndHandleWhackMole();

                //森林乐园
                if (drawGameCenterAward.getValue()) {
                    doforestgame();
                    queryOptionalPlay();
                }

                //乐园奖励：只领已完成，不依赖「游戏宝箱」开关
                if (autoClaimLeyuanGameAward.getValue()) {
                    claimLeyuanGameAwards();
                    claimOptionalPlayAwards();
                }

                //1V1能量挑战
                if (energyPvp.getValue()) {
                    if (updateUserConfigEnergyPvp()) {
                        queryPvpHomeInfo();
                        receivePvpRewards();
                        matchPvpIfIdle();
                        pvpQuiz();
                    }

                }
                ForestEnergyInfo();

            }

            // 森林流程结束后记录当日能量到账明细(对账用)
            if (fetchEnergyDynamic.getValue()) {
                recordEnergyDynamic();
            }
        } catch (Throwable t) {
            Log.error(TAG, "AntForestV2.run err:");
            Log.printStackTrace(TAG, t);
        } finally {
            try {
                synchronized (AntForestV2.this) {
                    int count = taskCount.get();
                    if (count > 0) {
                        AntForestV2.this.wait(TimeUnit.MINUTES.toMillis(30));
                        count = taskCount.get();
                    }
                    if (count > 0) {
                        Log.forest("执行超时-蚂蚁森林");
                    } else if (count == 0) {
                        Log.forest("执行结束-蚂蚁森林");
                    } else {
                        Log.forest("执行完成-蚂蚁森林");
                    }
                }
            } catch (InterruptedException ie) {
                Log.error(TAG, "执行中断-蚂蚁森林");
            }
            Statistics.save();
            FriendWatch.save();
            NotificationUtil.updateLastExecText("收:" + totalCollected + " 帮:" + totalHelpCollected);
            // 本轮结束：释放账号锁（防串号：任务期间受限读写都以 selfId 为准）
            TaskCommon.endForestTask(selfId);
        }
    }

    /**
     * 按日志保留天数补取能量到账记录, 每条一行追加写入对应日期的 energy.yyyy-MM-dd.log
     * 数据来自 pagingQueryEnergyRecord, 按 bizDate 升序; 判重键含 UID,
     * 多账号共用同一日期文件时只跳过本账号已有的行, 不会因其他账号的相同流水提前停止。
     */
    private void recordEnergyDynamic() {
        syncEnergyDynamicLog(StringUtil.isEmpty(selfId) ? UserIdMap.getCurrentUid() : selfId);
    }

    /**
     * 拉取指定账号的能量到账明细并追加写入 energy 日志。
     * 蚂蚁森林任务流程和设置页手动同步共用, 返回本次新增的记录条数。
     */
    public static int syncEnergyDynamicLog(String accountUid) {
        int written = 0;
        try {
            // 与 FileUtil.clearLog 的保留规则一致: 0=仅当天, N=今天+之前N天
            int keepDays = 0;
            try {
                Integer days = SettingsStore.backupLogDays.getValue();
                if (days != null && days > 0) {
                    keepDays = days;
                }
            } catch (Throwable ignored) {
            }
            long windowStart = getDayStartMillis(-keepDays);
            SimpleDateFormat dateFormat = new SimpleDateFormat("yyyy-MM-dd", Locale.getDefault());
            SimpleDateFormat timeFormat = new SimpleDateFormat("HH:mm:ss.SSS", Locale.getDefault());
            // 这些都是当前账号的能量流水, 统一记录当前账号的昵称和 UID
            String currentUid = StringUtil.isEmpty(accountUid) ? UserIdMap.getCurrentUid() : accountUid;
            String currentName = UserIdMap.getShowName(currentUid);
            // 已写入的记录按日期建索引, 一旦翻到该账号已有的记录即可停止(接口按时间倒序返回)
            Map<String, Set<String>> existingKeysByDate = loadExistingEnergyKeys(keepDays, dateFormat);
            List<JSONObject> windowRecords = new ArrayList<>();
            boolean reachedExisting = false;
            long nextId = 0;
            // 单次最多翻 300 页, 避免长时间未运行时积压记录被页数上限截断
            for (int page = 0; page < 300; page++) {
                JSONObject jo = new JSONObject(AntForestRpcCall.pagingQueryEnergyRecord(nextId));
                if (!MessageUtil.checkResultCode(TAG, jo)) {
                    break;
                }
                JSONArray records = jo.optJSONArray("records");
                if (records == null) {
                    records = jo.optJSONArray("recordVOList");
                }
                if (records == null) {
                    break;
                }
                boolean hasInWindow = false;
                for (int i = 0; i < records.length(); i++) {
                    JSONObject record = records.optJSONObject(i);
                    if (record == null) {
                        continue;
                    }
                    long bizDate = record.optLong("bizDate");
                    String date = dateFormat.format(new Date(bizDate));
                    Set<String> existingKeys = existingKeysByDate.get(date);
                    if (existingKeys != null
                            && existingKeys.contains(energyRecordKey(record, timeFormat, currentUid))) {
                        reachedExisting = true;
                        break;
                    }
                    if (bizDate >= windowStart) {
                        windowRecords.add(record);
                        hasInWindow = true;
                    }
                }
                if (reachedExisting) {
                    break;
                }
                long newNextId = jo.optLong("nextId");
                if (!jo.optBoolean("hasMore") || newNextId <= 0 || newNextId == nextId || !hasInWindow) {
                    break;
                }
                nextId = newNextId;
            }
            if (windowRecords.isEmpty()) {
                return 0;
            }
            Collections.sort(windowRecords, (a, b) -> Long.compare(a.optLong("bizDate"), b.optLong("bizDate")));
            Map<String, List<String>> linesByDate = new LinkedHashMap<>();
            for (JSONObject record : windowRecords) {
                String date = dateFormat.format(new Date(record.optLong("bizDate")));
                if (!linesByDate.containsKey(date)) {
                    linesByDate.put(date, new ArrayList<>());
                }
                linesByDate.get(date).add(buildEnergyRecordLine(record, timeFormat, currentName, currentUid));
            }
            synchronized (AntForestV2.class) {
                for (Map.Entry<String, List<String>> entry : linesByDate.entrySet()) {
                    written += appendEnergyRecordLines(entry.getKey(), entry.getValue());
                }
            }
        } catch (Throwable t) {
            Log.error(TAG, "获取能量动态失败:");
            Log.printStackTrace(TAG, t);
        }
        return written;
    }

    private static String buildEnergyRecordLine(JSONObject record, SimpleDateFormat timeFormat,
                                                String currentName, String currentUid) {
        long bizDate = record.optLong("bizDate");
        double energy = record.optDouble("energy", 0);
        String energyText = energy == Math.floor(energy) ? String.valueOf((long) energy) : String.valueOf(energy);
        String detail = getEnergyRecordDetail(record);
        return (timeFormat.format(new Date(bizDate)) + " | " + energyText + "g | " + record.optString("bizType")
                + (StringUtil.isEmpty(detail) ? "" : " | " + detail)
                + " | " + currentName
                + " | " + currentUid).replace("\r", " ").replace("\n", " ");
    }

    private static String getEnergyRecordDetail(JSONObject record) {
        try {
            JSONObject extendInfo = new JSONObject(record.optString("extendInfo", "{}"));
            String detail = extendInfo.optString("taskTitle");
            if (StringUtil.isEmpty(detail)) {
                detail = extendInfo.optString("subBizType");
            }
            if (StringUtil.isEmpty(detail)) {
                detail = extendInfo.optString("channel");
            }
            return detail;
        } catch (Throwable ignored) {
            return "";
        }
    }

    /**
     * 读取保留窗口内各日期 energy 文件已有的记录键, 用于翻页时提前停止和去重
     */
    private static Map<String, Set<String>> loadExistingEnergyKeys(int keepDays, SimpleDateFormat dateFormat) {
        Map<String, Set<String>> result = new HashMap<>();
        Calendar calendar = Calendar.getInstance();
        for (int i = 0; i <= keepDays; i++) {
            calendar.setTimeInMillis(System.currentTimeMillis());
            calendar.add(Calendar.DAY_OF_YEAR, -i);
            String date = dateFormat.format(calendar.getTime());
            File logFile = getEnergyRecordLogFile(date);
            if (!logFile.exists()) {
                continue;
            }
            Set<String> keys = new HashSet<>();
            BufferedReader reader = null;
            try {
                reader = new BufferedReader(new InputStreamReader(new FileInputStream(logFile), "UTF-8"));
                String line;
                while ((line = reader.readLine()) != null) {
                    if (!line.trim().isEmpty()) {
                        keys.add(energyRecordKey(line));
                    }
                }
            } catch (Throwable t) {
                Log.printStackTrace(TAG, t);
            } finally {
                if (reader != null) {
                    try {
                        reader.close();
                    } catch (Throwable ignored) {
                    }
                }
            }
            result.put(date, keys);
        }
        return result;
    }

    private static String energyRecordKey(JSONObject record, SimpleDateFormat timeFormat, String uid) {
        double energy = record.optDouble("energy", 0);
        String energyText = energy == Math.floor(energy) ? String.valueOf((long) energy) : String.valueOf(energy);
        return timeFormat.format(new Date(record.optLong("bizDate"))) + "|" + energyText + "g|"
                + record.optString("bizType") + "|" + getEnergyRecordDetail(record) + "|" + uid;
    }

    private static long getDayStartMillis(int offsetDays) {
        Calendar calendar = Calendar.getInstance();
        calendar.add(Calendar.DAY_OF_YEAR, offsetDays);
        calendar.set(Calendar.HOUR_OF_DAY, 0);
        calendar.set(Calendar.MINUTE, 0);
        calendar.set(Calendar.SECOND, 0);
        calendar.set(Calendar.MILLISECOND, 0);
        return calendar.getTimeInMillis();
    }

    private static File getEnergyRecordLogFile(String date) {
        return new File(FileUtil.LOG_DIRECTORY_FILE, "energy." + date + ".log");
    }

    private static int appendEnergyRecordLines(String date, List<String> lines) {
        File logFile = getEnergyRecordLogFile(date);
        Set<String> existing = new HashSet<>();
        if (logFile.exists()) {
            BufferedReader reader = null;
            try {
                reader = new BufferedReader(new InputStreamReader(new FileInputStream(logFile), "UTF-8"));
                String line;
                while ((line = reader.readLine()) != null) {
                    if (!line.trim().isEmpty()) {
                        existing.add(energyRecordKey(line));
                    }
                }
            } catch (Throwable t) {
                Log.printStackTrace(TAG, t);
            } finally {
                if (reader != null) {
                    try {
                        reader.close();
                    } catch (Throwable ignored) {
                    }
                }
            }
        }
        FileWriter writer = null;
        int count = 0;
        try {
            writer = new FileWriter(logFile, true);
            for (String line : lines) {
                if (existing.add(energyRecordKey(line))) {
                    writer.write(line);
                    writer.write("\n");
                    count++;
                }
            }
            writer.flush();
        } catch (Throwable t) {
            Log.error(TAG, "写入能量动态日志失败:");
            Log.printStackTrace(TAG, t);
        } finally {
            if (writer != null) {
                try {
                    writer.close();
                } catch (Throwable ignored) {
                }
            }
        }
        return count;
    }

    /**
     * 去重键与行格式解耦: 时间(不含日期) + 能量 + 类型 + 说明 + UID
     * 兼容旧行(带日期、昵称=、UID=)与新行; 带 UID 后不同账号的相同流水不会互相判重
     */
    private static String energyRecordKey(String line) {
        String[] parts = line.split(" \\| ");
        if (parts.length < 4) {
            return line;
        }
        String time = parts[0];
        int space = time.indexOf(' ');
        if (space > 0) {
            time = time.substring(space + 1);
        }
        String uid = parts[parts.length - 1].trim();
        if (uid.startsWith("UID=")) {
            uid = uid.substring(4).trim();
        }
        StringBuilder detail = new StringBuilder();
        for (int i = 3; i < parts.length - 2; i++) {
            if (detail.length() > 0) {
                detail.append(" | ");
            }
            detail.append(parts[i]);
        }
        return time + "|" + parts[1] + "|" + parts[2] + "|" + detail + "|" + uid;
    }

    private void ForestEnergyInfo() {
        //读到的值(含真实0)正常赋值, 读不到保持null, 输出时null用空格代替; 每个RPC独立容错, 最终一定输出一条完整信息
        JSONObject homeJo = null;
        Integer bubblesNumber = null;
        Integer currentEnergy = null;
        Integer totalCertCount = null;
        Integer treeCount = null;
        Integer ancientTreeCount = null;
        Integer reserveCount = null;
        Integer seaPlantCount = null;
        Integer animalCertCount = null;
        Integer totalVitalityAmount = null;
        Integer obtainTotal = null;
        Integer robbedTotal = null;
        String robMost = "";
        Integer dayenergySummation = null;
        Integer dayrank = null;
        Integer weekenergySummation = null;
        Integer weekrank = null;
        Integer totalenergySummation = null;
        Integer totalrank = null;
        String dayenergySummationtop3 = "";
        String weekenergySummationtop3 = "";
        String pkInfo = "";

        //首页: 能量球数量/当前能量/证书明细
        try {
            homeJo = new JSONObject(AntForestRpcCall.queryHomePage());
            if (MessageUtil.checkResultCode(TAG, homeJo)) {
                JSONArray bubbles = homeJo.optJSONArray("bubbles");
                bubblesNumber = bubbles != null ? bubbles.length() : 0;
                JSONObject userBaseInfo = homeJo.optJSONObject("userBaseInfo");
                if (userBaseInfo != null) {
                    currentEnergy = userBaseInfo.optInt("currentEnergy", 0);
                    totalCertCount = userBaseInfo.optInt("totalCertCount", 0);
                    treeCount = userBaseInfo.optInt("treeCount", 0);
                    ancientTreeCount = userBaseInfo.optInt("ancientTreeCount", 0);
                    reserveCount = userBaseInfo.optInt("reserveCount", 0);
                    seaPlantCount = userBaseInfo.optInt("seaPlantCount", 0);
                    animalCertCount = userBaseInfo.optInt("animalCertCount", 0);
                }
            }
        } catch (Throwable th) {
            Log.error(TAG, "ForestEnergyInfo 首页查询失败, 相关数据按空格处理:");
            Log.printStackTrace(TAG, th);
        }

        //活力值: 新版queryHomePage不再返回, 改查queryTaskList; 已确认真实路径为userVitalityInfo.totalVitalityAmount(另有过期值overDueVitalityAmount)
        try {
            JSONObject vitalityJo = new JSONObject(AntForestRpcCall.queryTaskList());
            if (MessageUtil.checkResultCode(TAG, vitalityJo)) {
                JSONObject userVitalityInfo = vitalityJo.optJSONObject("userVitalityInfo");
                if (userVitalityInfo == null) {
                    userVitalityInfo = vitalityJo.optJSONObject("userVitalityInfoVO");
                }
                if (userVitalityInfo != null && userVitalityInfo.has("totalVitalityAmount")) {
                    totalVitalityAmount = userVitalityInfo.optInt("totalVitalityAmount");
                } else if (vitalityJo.has("totalVitalityAmount")) {
                    totalVitalityAmount = vitalityJo.optInt("totalVitalityAmount");
                }
            }
        } catch (Throwable th) {
            Log.error(TAG, "ForestEnergyInfo 活力值查询失败, 按空格处理:");
            Log.printStackTrace(TAG, th);
        }

        //动态首页: 今日收取/被收能量, 今日我收取最多好友
        try {
            JSONObject dynamicsJo = new JSONObject(AntForestRpcCall.queryDynamicsIndex());
            if (MessageUtil.checkSuccess(TAG, dynamicsJo)) {
                JSONObject todayEnergySummary = dynamicsJo.optJSONObject("todayEnergySummary");
                if (todayEnergySummary != null) {
                    obtainTotal = todayEnergySummary.optInt("obtainTotal", 0);
                    robbedTotal = todayEnergySummary.optInt("robbedTotal", 0);
                    Statistics.updateEnergy(obtainTotal, robbedTotal);
                }
                JSONObject dynamicsRobRank = dynamicsJo.optJSONObject("robRank");
                JSONObject robEntry = dynamicsRobRank != null ? dynamicsRobRank.optJSONObject("ROB") : null;
                if (robEntry != null) {
                    String robContent = robEntry.optString("content", "");
                    if (!robContent.isEmpty()) {
                        robMost = "偷取最多[" + robEntry.optString("displayName", "") + "]" + robContent + ";";
                    }
                }
            }
        } catch (Throwable th) {
            Log.error(TAG, "ForestEnergyInfo 动态首页查询失败, 相关数据按空格处理:");
            Log.printStackTrace(TAG, th);
        }

        //能量日榜
        try {
            JSONObject dayRankJo = new JSONObject(AntForestRpcCall.queryTopEnergyRanking("energyRank", "day"));
            if (MessageUtil.checkResultCode(TAG, dayRankJo)) {
                JSONObject myself = dayRankJo.optJSONObject("myself");
                if (myself != null) {
                    dayenergySummation = myself.optInt("energySummation", 0);
                    dayrank = myself.optInt("rank", 0);
                }
            }
        } catch (Throwable th) {
            Log.error(TAG, "ForestEnergyInfo 能量日榜查询失败, 按空格处理:");
            Log.printStackTrace(TAG, th);
        }

        //能量周榜
        try {
            JSONObject weekRankJo = new JSONObject(AntForestRpcCall.queryTopEnergyRanking("energyRank", "week"));
            if (MessageUtil.checkResultCode(TAG, weekRankJo)) {
                JSONObject myself = weekRankJo.optJSONObject("myself");
                if (myself != null) {
                    weekenergySummation = myself.optInt("energySummation", 0);
                    weekrank = myself.optInt("rank", 0);
                }
            }
        } catch (Throwable th) {
            Log.error(TAG, "ForestEnergyInfo 能量周榜查询失败, 按空格处理:");
            Log.printStackTrace(TAG, th);
        }

        //能量总榜
        try {
            JSONObject totalRankJo = new JSONObject(AntForestRpcCall.queryTopEnergyRanking("energyRank", "total"));
            if (MessageUtil.checkResultCode(TAG, totalRankJo)) {
                JSONObject myself = totalRankJo.optJSONObject("myself");
                if (myself != null) {
                    totalenergySummation = myself.optInt("energySummation", 0);
                    totalrank = myself.optInt("rank", 0);
                }
            }
        } catch (Throwable th) {
            Log.error(TAG, "ForestEnergyInfo 能量总榜查询失败, 按空格处理:");
            Log.printStackTrace(TAG, th);
        }

        //偷我日榜top3
        try {
            JSONObject robDayJo = new JSONObject(AntForestRpcCall.queryTopEnergyRanking("robRank", "day"));
            if (MessageUtil.checkResultCode(TAG, robDayJo)) {
                JSONArray friendRankings = robDayJo.optJSONArray("friendRanking");
                if (friendRankings != null) {
                    for (int i = 0; i < Math.min(friendRankings.length(), 3); i++) {
                        JSONObject friendRanking = friendRankings.optJSONObject(i);
                        if (friendRanking == null) {
                            continue;
                        }
                        int energySummation = friendRanking.optInt("energySummation", 0);
                        if (energySummation == 0) {
                            break;
                        }
                        String userId = friendRanking.optString("userId", null);
                        dayenergySummationtop3 = dayenergySummationtop3 + "[" + UserIdMap.getShowName(userId) + "]" + energySummation + "g;";
                    }
                }
            }
        } catch (Throwable th) {
            Log.error(TAG, "ForestEnergyInfo 偷我日榜查询失败, 按空处理:");
            Log.printStackTrace(TAG, th);
        }

        //偷我周榜top3
        try {
            JSONObject robWeekJo = new JSONObject(AntForestRpcCall.queryTopEnergyRanking("robRank", "week"));
            if (MessageUtil.checkResultCode(TAG, robWeekJo)) {
                JSONArray friendRankings = robWeekJo.optJSONArray("friendRanking");
                if (friendRankings != null) {
                    for (int i = 0; i < Math.min(friendRankings.length(), 3); i++) {
                        JSONObject friendRanking = friendRankings.optJSONObject(i);
                        if (friendRanking == null) {
                            continue;
                        }
                        int energySummation = friendRanking.optInt("energySummation", 0);
                        if (energySummation == 0) {
                            break;
                        }
                        String userId = friendRanking.optString("userId", null);
                        weekenergySummationtop3 = weekenergySummationtop3 + "[" + UserIdMap.getShowName(userId) + "]" + energySummation + "g;";
                    }
                }
            }
        } catch (Throwable th) {
            Log.error(TAG, "ForestEnergyInfo 偷我周榜查询失败, 按空处理:");
            Log.printStackTrace(TAG, th);
        }

        //古树PK赛信息(仅展示): 优先queryTopEnergyChallengeRanking(赛季能量/保护进度/保级线), 失败回退首页energyChallengeRank
        try {
            JSONObject pkJo = new JSONObject(AntForestRpcCall.queryTopEnergyChallengeRanking());
            if (MessageUtil.checkResultCode(TAG, pkJo)) {
                String rankMemberStatus = pkJo.optString("rankMemberStatus", "");
                JSONObject pkMyself = pkJo.optJSONObject("myself");
                if (pkMyself != null && (rankMemberStatus.isEmpty() || "JOIN".equals(rankMemberStatus))) {
                    String pkLevelName = pkMyself.optString("challengeRankLevelName", "");
                    String pkLevel = pkMyself.optString("challengeRankLevel", "");
                    String pkProgress = "";
                    JSONObject ancientTreeProgress = pkMyself.optJSONObject("ancientTreeProgress");
                    if (ancientTreeProgress != null) {
                        pkProgress = "保护" + ancientTreeProgress.optInt("protectCount", 0) + "/" + ancientTreeProgress.optInt("totalCount", 0) + ";";
                    }
                    //预计结算结果: promote晋级/maintain保级/drop降级, 晋级时附下赛季段位名
                    String pkExpect = "";
                    String expect = pkMyself.optString("challengeExpectedSettlementResult", "");
                    if (!expect.isEmpty()) {
                        String expectCN;
                        if ("promote".equals(expect)) {
                            expectCN = "晋级";
                        } else if ("maintain".equals(expect) || "keep".equals(expect)) {
                            expectCN = "保级";
                        } else if ("drop".equals(expect) || "degrade".equals(expect) || "demote".equals(expect)) {
                            expectCN = "降级";
                        } else {
                            expectCN = expect;
                        }
                        pkExpect = "预计" + expectCN;
                    }
                    String pkLines = "";
                    String pkQuota = "";
                    String pkSettle = "";
                    JSONObject rankDisplayParamsVO = pkJo.optJSONObject("rankDisplayParamsVO");
                    if (rankDisplayParamsVO != null) {
                        if ("promote".equals(expect) && rankDisplayParamsVO.has("nextRankLevelName")) {
                            pkExpect += "[" + rankDisplayParamsVO.optString("nextRankLevelName", "") + "]";
                        }
                        if (!pkExpect.isEmpty()) {
                            pkExpect += ";";
                        }
                        if (rankDisplayParamsVO.has("promoteLineEnergy")) {
                            pkLines += "晋级线" + rankDisplayParamsVO.optInt("promoteLineEnergy", 0) + ";";
                        }
                        if (rankDisplayParamsVO.has("safeLineEnergy")) {
                            pkLines += "保级线" + rankDisplayParamsVO.optInt("safeLineEnergy", 0) + ";";
                        }
                        if (rankDisplayParamsVO.has("promoteCount") || rankDisplayParamsVO.has("maintainCount") || rankDisplayParamsVO.has("dropCount")) {
                            pkQuota = "名额晋" + rankDisplayParamsVO.optInt("promoteCount", 0) + "/保" + rankDisplayParamsVO.optInt("maintainCount", 0) + "/降" + rankDisplayParamsVO.optInt("dropCount", 0) + ";";
                        }
                        long settlementStartTime = rankDisplayParamsVO.optLong("settlementStartTime", 0);
                        if (settlementStartTime > 0) {
                            pkSettle = "结算" + new java.text.SimpleDateFormat("MM-dd", java.util.Locale.getDefault()).format(new java.util.Date(settlementStartTime)) + ";";
                        }
                    }
                    //榜前3: friendRanking[]按排名降序 displayName+energySummation, 含本人时附加(本人)标记
                    StringBuilder pkTop3 = new StringBuilder();
                    JSONArray friendRanking = pkJo.optJSONArray("friendRanking");
                    if (friendRanking != null) {
                        String currentUid = UserIdMap.getCurrentUid();
                        int n = Math.min(3, friendRanking.length());
                        for (int i = 0; i < n; i++) {
                            JSONObject item = friendRanking.optJSONObject(i);
                            if (item == null) {
                                continue;
                            }
                            String displayName = item.optString("displayName", "");
                            if (!currentUid.isEmpty() && currentUid.equals(item.optString("userId", ""))) {
                                displayName += "(本人)";
                            }
                            pkTop3.append("第").append(i + 1).append("[").append(displayName)
                                    .append("]").append(item.optInt("energySummation", 0)).append("g;");
                        }
                    }
                    pkInfo = pkLevelName + "LV" + pkLevel + "第" + pkMyself.optInt("rank", 0) + "名:" + pkMyself.optInt("energySummation", 0) + "g;" + pkProgress + pkExpect + pkLines + pkQuota + pkSettle + pkTop3;
                }
            }
        } catch (Throwable th) {
            Log.error(TAG, "ForestEnergyInfo PK榜查询失败, 回退首页段位:");
            Log.printStackTrace(TAG, th);
        }
        if (pkInfo.isEmpty() && homeJo != null) {
            //回退: queryHomePage.combineHandlerVOMap.energyChallengeRank(段位名/等级/排名)
            try {
                JSONObject combineHandlerVOMap = homeJo.optJSONObject("combineHandlerVOMap");
                JSONObject energyChallengeRank = combineHandlerVOMap != null ? combineHandlerVOMap.optJSONObject("energyChallengeRank") : null;
                if (energyChallengeRank != null && "SUCCESS".equals(energyChallengeRank.optString("resultCode", ""))) {
                    String pkLevelName = "";
                    JSONArray rankHeadPortraitVOS = energyChallengeRank.optJSONArray("rankHeadPortraitVOS");
                    JSONObject firstRank = rankHeadPortraitVOS != null ? rankHeadPortraitVOS.optJSONObject(0) : null;
                    JSONObject rankExtInfo = firstRank != null ? firstRank.optJSONObject("extInfo") : null;
                    if (rankExtInfo != null) {
                        pkLevelName = rankExtInfo.optString("name", "");
                    }
                    pkInfo = pkLevelName + "LV" + energyChallengeRank.optString("level", "") + "第" + energyChallengeRank.optInt("rank", 0) + "名;";
                }
            } catch (Throwable th) {
                Log.printStackTrace(TAG, th);
            }
        }

        String ForestInfo = "森林榜单🌳[" + UserIdMap.getShowName(UserIdMap.getCurrentUid()) + "](" + UserIdMap.getCurrentUid() + ")收取" + n(obtainTotal) + "g;被收" + n(robbedTotal) + "g;能量球" + n(bubblesNumber) + "个;活力值" + n(totalVitalityAmount) + ";当前能量" + n(currentEnergy) + "g;证书" + n(totalCertCount) + "(种树" + n(treeCount) + "/古树" + n(ancientTreeCount) + "/保护地" + n(reserveCount) + "/海域" + n(seaPlantCount) + "/动物" + n(animalCertCount) + ");" + (dayenergySummationtop3.isEmpty() ? "" : "偷我日榜top3:" + dayenergySummationtop3) + (weekenergySummationtop3.isEmpty() ? "" : "偷我周榜top3:" + weekenergySummationtop3) + robMost + "日榜第" + n(dayrank) + "名:" + n(dayenergySummation) + "g;周榜第" + n(weekrank) + "名:" + n(weekenergySummation) + "g;总榜第" + n(totalrank) + "名:" + n(totalenergySummation) + "g;";
        Log.info(ForestInfo);
        DashboardState.putFields("totalEnergy", currentEnergy, "vitality", totalVitalityAmount, "certs", totalCertCount);
        //PK赛信息单独列条(未查到不输出)
        if (!pkInfo.isEmpty()) {
            Log.info("森林比赛🆚[" + UserIdMap.getShowName(UserIdMap.getCurrentUid()) + "](PK赛)" + pkInfo);
        }
    }

    /**
     * 森林榜单数值展示: 读到null(接口失败/字段缺失)显示空格, 读到真实值(含0)正常显示
     */
    private static String n(Integer value) {
        return value == null ? " " : Integer.toString(value);
    }

    /**
     * 新保护地排行好友前3文本: [昵称]步数步(本人标记), 按服务端返回顺序取前3, 遇无数据条目(步数勋章证书均0)即终止
     */
    private static String monopolyTop3Text(JSONArray ranking) {
        if (ranking == null || ranking.length() == 0) {
            return "";
        }
        String currentUid = UserIdMap.getCurrentUid();
        StringBuilder sb = new StringBuilder();
        int picked = 0;
        for (int i = 0; i < ranking.length() && picked < 3; i++) {
            JSONObject entry = ranking.optJSONObject(i);
            if (entry == null) {
                continue;
            }
            int step = entry.optInt("stepCount", 0);
            int medal = entry.optInt("medalCount", 0);
            int map = entry.optInt("mapCount", 0);
            if (step <= 0 && medal <= 0 && map <= 0) {
                break;
            }
            String uid = entry.optString("userId");
            sb.append("/[").append(UserIdMap.getShowName(uid));
            if (uid.equals(currentUid)) {
                sb.append("(本人)");
            }
            sb.append("]").append(step).append("步");
            picked++;
        }
        return sb.length() == 0 ? "" : sb.substring(1);
    }

    private void collectPKEnergy() {
        collectPKEnergy(false);
    }

    /**
     * @param probeOnce true 时只收第一个「有能量可收」的 PK 好友，收完即返回（试探用）
     */
    private void collectPKEnergy(boolean probeOnce) {
        if (isForestRestricted()) {
            recordRestrictSkip("pk", "收取PK能量");
            return;
        }
        try {
            JSONObject pkObject = new JSONObject(AntForestRpcCall.queryTopEnergyChallengeRanking());
            if (!MessageUtil.checkResultCode(TAG + "获取PK排行榜失败:", pkObject)) {
                Log.error("获取PK排行榜失败: " + pkObject.optString("resultDesc"));
            } else {
                if (!pkObject.getString("rankMemberStatus").equals("JOIN")) {
                    Log.forest("未加入PK排行榜");
                    return;
                }
                // P11-A · PK 榜同样按已处理集合去重，不再硬编码第 20 位
                java.util.Set<String> pkProcessed = new java.util.HashSet<>();
                collectFriendsEnergy(pkObject, "PK", probeOnce, pkProcessed);
                if (probeOnce) {
                    return;
                }
                //继续处理靠后的PK好友
                JSONArray totalData = pkObject.optJSONArray("totalData");
                if (totalData == null || totalData.length() == 0) {
                    Log.forest("PK好友排行榜为空，跳过");
                    return;
                }
                List<String> pkIdList = new ArrayList<>();
                for (int pos = 20; pos < totalData.length(); pos++) {
                    JSONObject pkFriend = totalData.getJSONObject(pos);
                    String userId = pkFriend.optString("userId", "");
                    if (userId.isEmpty() || Objects.equals(userId, selfId) || pkProcessed.contains(userId)) {
                        continue; //自己或本轮已处理则跳过
                    }
                    pkIdList.add(userId);
                    if (pkIdList.size() >= 20) {
                        collectFriendsEnergyBatch(pkIdList, "PK", pkProcessed);
                        pkIdList.clear();
                    }
                }
                if (!pkIdList.isEmpty()) {
                    collectFriendsEnergyBatch(pkIdList, "PK", pkProcessed);
                }
                Log.forest("收取PK能量完成！");
            }
        } catch (Exception e) {
            Log.printStackTrace(TAG, e);
        }
    }

    private void notifyMain() {
        if (taskCount.decrementAndGet() < 1) {
            synchronized (AntForestV2.this) {
                AntForestV2.this.notifyAll();
            }
        }
    }

    /**
     * 本次执行是否已出现账号受限（好友浇水、收取好友/PK能量、合种浇水任一命中）。
     */
    /**
     * 试探流程：正常进入森林环境，按顺序只试 4 个受限动作各一次。
     * 任何一个出结果（成功/仍受限）立即返回；全部没试到也返回。
     */
    private void probeForestRestrict() {
        try {
            Log.switchVerify("森林受限试探♻️探点流程开始");
            if (TaskCommon.isForestOwnerSwitched()) {
                Log.switchVerify("森林受限试探♻️已切号，本轮放弃试探（本点不做任何动作）");
                return;
            }
            // 试探点 1：收好友能量（只收第一个有能量的）
            if (collectEnergy.getValue()) {
                try {
                    JSONObject friendsObject = new JSONObject(AntForestRpcCall.queryEnergyRanking());
                    if (MessageUtil.checkResultCode(TAG, friendsObject)) {
                        collectFriendsEnergy(friendsObject, "ordinary", true);
                    }
                } catch (Throwable t) {
                    Log.printStackTrace(TAG, t);
                }
            }
            if (!TaskCommon.isForestProbeActive()) {
                return;
            }

            // 试探点 2：好友浇水（只浇第一个有次数的）
            try {
                waterFriendEnergy(true);
            } catch (Throwable t) {
                Log.printStackTrace(TAG, t);
            }
            if (!TaskCommon.isForestProbeActive()) {
                return;
            }

            // 试探点 3：PK 能量（收一个）
            if (pkEnergy.getValue()) {
                try {
                    collectPKEnergy(true);
                } catch (Throwable t) {
                    Log.printStackTrace(TAG, t);
                }
            }
            if (!TaskCommon.isForestProbeActive()) {
                return;
            }

            // 试探点 4：合种浇水（浇一次）
            if (partnerteamWater.getValue() || loveteamWater.getValue()) {
                try {
                    io.github.stone.sesame.model.task.protectEcology.ProtectEcology.probeCooperateWater();
                } catch (Throwable t) {
                    Log.printStackTrace(TAG, t);
                }
            }
            if (!TaskCommon.isForestProbeActive()) {
                return;
            }

            // 试探点 5：偷 1 个球（忽略「不收能量名单」，只挑榜上有能量可偷的好友）
            probeStealOne();
            if (!TaskCommon.isForestProbeActive()) {
                return;
            }

            // 试探点 6：给名单外好友送 10g（忽略「浇水名单」，只挑非自己的好友）
            probeWaterOne();
        } catch (Throwable t) {
            Log.error(TAG, "probeForestRestrict err:");
            Log.printStackTrace(TAG, t);
        }
    }

    /**
     * 试探点 5：从好友榜挑第一个「有能量可偷」的好友，只收 1 个球。
     * 不受「不收能量名单」限制；收得到＝已解除，报受限＝仍受限，没球＝本点未试到。
     */
    private void probeStealOne() {
        try {
            JSONObject ranking = new JSONObject(AntForestRpcCall.queryEnergyRanking());
            if (!MessageUtil.checkResultCode(TAG, ranking)) {
                checkForestRestrict(ranking.optString("resultDesc"));
                return;
            }
            JSONArray friendRanking = ranking.optJSONArray("friendRanking");
            if (friendRanking == null || friendRanking.length() == 0) {
                Log.switchVerify("森林受限试探⑤偷能量：好友榜为空，本点未试到");
                return;
            }
            for (int i = 0; i < friendRanking.length(); i++) {
                JSONObject friend = friendRanking.getJSONObject(i);
                String userId = friend.optString("userId");
                if (userId.isEmpty() || Objects.equals(userId, selfId)) {
                    continue;
                }
                if (!friend.optBoolean("canCollectEnergy")) {
                    continue;
                }
                JSONObject home = new JSONObject(AntForestRpcCall.queryFriendHomePage(userId));
                if (!MessageUtil.checkResultCode(TAG, home)) {
                    checkForestRestrict(home.optString("resultDesc"));
                    return;
                }
                JSONArray bubbles = home.optJSONArray("bubbles");
                if (bubbles == null) {
                    continue;
                }
                long bubbleId = 0L;
                for (int j = 0; j < bubbles.length(); j++) {
                    JSONObject bubble = bubbles.getJSONObject(j);
                    if ("AVAILABLE".equals(bubble.optString("collectStatus"))) {
                        bubbleId = bubble.optLong("id", 0L);
                        break;
                    }
                }
                if (bubbleId <= 0L) {
                    continue;
                }
                Log.switchVerify("森林受限试探⑤偷能量[" + UserIdMap.getMaskName(userId) + "]尝试收1个球");
                // 同步执行：等这一球的结果出来再决定要不要继续下一个探点
                collectEnergy(new CollectEnergyEntity(userId, home,
                        AntForestRpcCall.getCollectEnergyRpcEntity(null, userId, bubbleId)),
                        true, UserIdMap.getMaskName(userId));
                if (!TaskCommon.isForestProbeActive()) {
                    // 已出结果：收到能量＝已解除 / 回受限文案＝仍受限
                    return;
                }
                // 没出结果（如被能量罩保护）：换下一个有能量可偷的好友继续试
                Log.switchVerify("森林受限试探⑤偷能量[" + UserIdMap.getMaskName(userId) + "]没出结果，换下一个");
            }
            Log.switchVerify("森林受限试探⑤偷能量：没有可偷的好友，本点未试到");
        } catch (Throwable t) {
            Log.error(TAG, "probeStealOne err:");
            Log.printStackTrace(TAG, t);
        }
    }

    /**
     * 试探点 6：从好友榜挑第一个「不在浇水名单里」的非自己好友，只送 10g。
     * 名单外的号正常流程不会浇，探点送出也不会重复浇同一个人。
     */
    private void probeWaterOne() {
        try {
            if (!TaskCommon.isForestProbeActive()) {
                // 前面的探点已经出结果，本点不再执行
                return;
            }
            JSONObject ranking = new JSONObject(AntForestRpcCall.queryEnergyRanking());
            if (!MessageUtil.checkResultCode(TAG, ranking)) {
                checkForestRestrict(ranking.optString("resultDesc"));
                return;
            }
            JSONArray friendRanking = ranking.optJSONArray("friendRanking");
            if (friendRanking == null || friendRanking.length() == 0) {
                Log.switchVerify("森林受限试探⑥浇水：好友榜为空，本点未试到");
                return;
            }
            Map<String, Integer> waterList = waterFriendList.getValue();
            for (int i = 0; i < friendRanking.length(); i++) {
                JSONObject friend = friendRanking.getJSONObject(i);
                String userId = friend.optString("userId");
                if (userId.isEmpty() || Objects.equals(userId, selfId)) {
                    continue;
                }
                if (waterList != null && waterList.containsKey(userId)) {
                    continue;
                }
                JSONObject home = new JSONObject(AntForestRpcCall.queryFriendHomePage(userId));
                if (!MessageUtil.checkResultCode(TAG, home)) {
                    checkForestRestrict(home.optString("resultDesc"));
                    return;
                }
                String bizNo = home.optString("bizNo", "");
                if (bizNo.isEmpty()) {
                    continue;
                }
                Log.switchVerify("森林受限试探⑥浇水[" + UserIdMap.getMaskName(userId) + "]尝试送10g");
                String response = AntForestRpcCall.transferEnergy(userId, bizNo, getEnergyId(10), "N");
                TimeUtil.sleep(1200);
                JSONObject jo = new JSONObject(response);
                String resultCode = jo.optString("resultCode", "");
                if ("SUCCESS".equals(resultCode)) {
                    Status.wateringFriendToday(userId);
                    FriendWatch.waterFriendWatch(userId, false);
                    Statistics.addData(Statistics.DataType.WATERINGCOUNT, 1);
                    Statistics.addData(Statistics.DataType.WATERED, 10);
                    TaskCommon.clearForestRestrict();
                    Log.switchVerify("森林受限试探⑥浇水成功，已解除受限");
                    return;
                }
                String resultDesc = jo.optString("resultDesc", "");
                if (TaskCommon.isForestRestrictText(resultDesc)) {
                    checkForestRestrict(resultDesc);
                    return;
                }
                Log.switchVerify("森林受限试探⑥浇水：本点未试到（"
                        + (resultCode.isEmpty() ? resultDesc : resultCode) + "）");
                return;
            }
            Log.switchVerify("森林受限试探⑥浇水：没有名单外好友，本点未试到");
        } catch (Throwable t) {
            Log.error(TAG, "probeWaterOne err:");
            Log.printStackTrace(TAG, t);
        }
    }

    /**
     * 手动试探（配置页「森林受限」提示框里的「试探」按钮用）。
     * 不自己造任务实例（缺子任务执行器、配置也没装载，会 NPE / 名单为空），
     * 而是登记一个强制试探请求，交给框架正常启动森林任务去执行。
     */
    public static String probeOnceNow() {
        String uid = UserIdMap.getCurrentUid();
        if (uid == null || uid.isEmpty()) {
            return "未获取到当前账号";
        }
        if (!TaskCommon.isForestRestricted()) {
            return "当前账号未受限，无需试探";
        }
        TaskCommon.requestForceProbe(uid);
        Log.switchVerify("森林受限试探♻️[" + UserIdMap.getMaskName(uid) + "]手动试探请求已登记，准备启动森林任务");
        // 模型代码是类名 AntForestV2，写 antForest 会找不到模型而静默失败
        boolean started = io.github.stone.sesame.data.task.ModelTask.startTask("AntForestV2", true);
        Log.switchVerify("森林受限试探♻️[手动]启动森林任务：" + (started ? "已开始" : "未开始（可能在运行中）"));
        if (!started) {
            TaskCommon.consumeForceProbe(uid);
            return "森林任务正在运行，请稍后再试";
        }
        return "试探已开始，结果见日志/受限状态";
    }

    private boolean isForestRestricted() {
        return TaskCommon.isForestRestricted();
    }


    

    

    /**
     * 好友浇水、收取好友/PK能量、合种浇水任一返回受限文案时调用；
     * 由 TaskCommon 统一记录，本次执行只提示一次。
     */
    private void checkForestRestrict(String resultDesc) {
        TaskCommon.checkForestRestrict(resultDesc);
    }

    /**
     * 账号受限时按模块输出一次跳过日志；同一模块本次执行只输出一次。
     */
    private void recordRestrictSkip(String module, String action) {
        if (TaskCommon.markForestRestrictSkip(module)) {
            Log.switchVerify("蚂蚁森林🚫" + TaskCommon.forestRestrictShortTip() + "，跳过" + action);
        }
    }

    private JSONObject querySelfHome() {
        JSONObject userHomeObject = null;
        try {
            long start = System.currentTimeMillis();
            userHomeObject = new JSONObject(AntForestRpcCall.queryHomePage());
            long end = System.currentTimeMillis();
            long serverTime = userHomeObject.optLong("now", -1);
            if (serverTime <= 0) {
                Log.forest("自己的森林主页无有效时间戳，本轮跳过");
                return null;
            }
            int offsetTime = offsetTimeMath.nextInteger((int) ((start + end) / 2 - serverTime));
            Log.i("服务器时间：" + serverTime + "，本地与服务器时间差：" + offsetTime);
            //兼容组队模式
            if (isTeam(userHomeObject)) {
                JSONObject teamHomeResult = userHomeObject.optJSONObject("teamHomeResult");
                JSONObject mainMember = teamHomeResult != null ? teamHomeResult.optJSONObject("mainMember") : null;
                //取出组队模式下的selfHomeObject
                if (mainMember != null) {
                    Iterator<String> keyIterator = mainMember.keys();
                    while (keyIterator.hasNext()) {
                        String key = keyIterator.next();
                        Object value = mainMember.get(key);
                        //将道具卡详情存为一般森林主页格式，以便统一解析
                        if (key.equals("usingUserProps")) {
                            key = "usingUserPropsNew";
                        }
                        // 核心方法：put()
                        // 效果：存在该 key 则覆盖原值，不存在则新增键值对
                        userHomeObject.put(key, value);
                    }
                }
            }
        } catch (Throwable t) {
            Log.printStackTrace(t);
        }
        return userHomeObject;
    }

    private JSONObject queryFriendHome(String userId) {
        JSONObject userHomeObject = null;
        try {
            long start = System.currentTimeMillis();
            userHomeObject = new JSONObject(AntForestRpcCall.queryFriendHomePage(userId));
            long end = System.currentTimeMillis();
            long serverTime = userHomeObject.optLong("now", -1);
            if (serverTime <= 0) {
                Log.forest("[" + UserIdMap.getMaskName(userId) + "]好友主页无有效时间戳，本轮跳过");
                return null;
            }
            int offsetTime = offsetTimeMath.nextInteger((int) ((start + end) / 2 - serverTime));
            Log.i("服务器时间：" + serverTime + "，本地与服务器时间差：" + offsetTime);
        } catch (Throwable t) {
            Log.printStackTrace(t);
        }
        return userHomeObject;
    }

    private JSONObject collectSelfEnergy() {
        try {
            JSONObject selfHomeObject = querySelfHome();
            if (selfHomeObject != null) {
                if (whackModeName.getValue() == whackModeNames.CLOSE) {
                    JSONObject propertiesObject = selfHomeObject.optJSONObject("properties");
                    if (propertiesObject != null) {
                        if (Objects.equals("Y", propertiesObject.optString("whackMole"))) {
                            if (io.github.stone.sesame.model.task.antForest.WhackMole.closeWhackMole()) {
                                Log.forest("6秒拼手速关闭成功");
                            } else {
                                Log.forest("6秒拼手速关闭失败");
                                Log.error("6秒拼手速关闭失败");
                            }
                        }
                    }
                }
                String nextAction = selfHomeObject.optString("nextAction");
                if ("WhackMole".equalsIgnoreCase(nextAction)) {
                    Log.forest("检测到6秒拼手速强制弹窗，先执行拼手速");
                    checkAndHandleWhackMole();
                }
                return collectUserEnergy(UserIdMap.getCurrentUid(), selfHomeObject, "ordinary");
            }
        } catch (Throwable t) {
            Log.printStackTrace(t);
        }
        return null;
    }

    /**
     * 从森林主页的「找能量」入口对应接口（takeLook）再次探查好友能量（Love 1.6.6）。
     * 正常收完榜单好友后再走这里，服务端按轮询返回可能漏收的好友 id，
     * 逐个复用正常好友收取流程，遇到无目标/重复即结束，异常时冷却 15 分钟。
     * 受限账号不探查、不发 takeLook 请求。
     */
    private void collectEnergyByTakeLook() {
        if (hasErrorWait) {
            return;
        }
        if (isForestRestricted()) {
            recordRestrictSkip("findEnergy", "找能量");
            return;
        }
        try {
            long now = System.currentTimeMillis();
            long nextTakeLookTime = RuntimeInfo.getInstance().getLong(TAKE_LOOK_NEXT_TIME_KEY, 0L);
            if (now < nextTakeLookTime) {
                long remaining = (nextTakeLookTime - now) / 1000;
                Log.record("找能量冷却中，等待 " + (remaining / 60) + "分" + (remaining % 60) + "秒");
                return;
            }
            Log.record("开始找能量：从森林找能量入口再次探查好友能量");
            int foundCount = 0;
            int consecutiveEmpty = 0;
            boolean shouldCooldown = false;
            Set<String> visited = new HashSet<>();
            JSONObject emptyParam = new JSONObject();
            for (int attempt = 1; attempt <= TAKE_LOOK_MAX_ATTEMPTS; attempt++) {
                if (hasErrorWait || isForestRestricted()) {
                    break;
                }
                JSONObject result;
                try {
                    String resultStr = AntForestRpcCall.takeLook(emptyParam);
                    if (StringUtil.isEmpty(resultStr)) {
                        shouldCooldown = true;
                        Log.record("找能量接口返回为空，本次结束");
                        break;
                    }
                    result = new JSONObject(resultStr);
                } catch (Throwable t) {
                    shouldCooldown = true;
                    Log.error(TAG, "找能量接口异常:");
                    Log.printStackTrace(TAG, t);
                    break;
                }
                if ((result.has("resultCode") || result.has("success"))
                        && !MessageUtil.checkResultCode(TAG, result)) {
                    checkForestRestrict(result.optString("resultDesc"));
                    shouldCooldown = true;
                    break;
                }
                String friendId = result.optString("friendId");
                if (StringUtil.isEmpty(friendId)) {
                    consecutiveEmpty++;
                    Log.record("找能量第" + attempt + "次未发现可探查好友");
                    if (consecutiveEmpty >= 2) {
                        Log.record("找能量结束：无可探查好友");
                        break;
                    }
                    TimeUtil.sleep(500L);
                    continue;
                }
                if (Objects.equals(friendId, selfId)) {
                    consecutiveEmpty++;
                    if (consecutiveEmpty >= 3) {
                        Log.record("找能量连续返回无效结果，结束");
                        break;
                    }
                    continue;
                }
                if (!visited.add(friendId)) {
                    consecutiveEmpty++;
                    Log.record("找能量第" + attempt + "次返回已探查好友，跳过");
                    if (consecutiveEmpty >= 3) {
                        Log.record("找能量连续返回已探查好友，结束");
                        break;
                    }
                    continue;
                }
                if (Status.hasFlagToday("forest::notFriend::" + friendId)
                        || Status.getFriendShieldUntil(friendId) > System.currentTimeMillis()) {
                    consecutiveEmpty++;
                    if (consecutiveEmpty >= 3) {
                        break;
                    }
                    continue;
                }
                JSONObject userHomeObject = collectFriendEnergy(friendId, "takeLook");
                if (userHomeObject != null) {
                    foundCount++;
                    consecutiveEmpty = 0;
                    TimeUtil.sleep(1200L);
                } else {
                    consecutiveEmpty++;
                    if (consecutiveEmpty >= 3) {
                        Log.record("找能量连续无可收取好友，结束");
                        break;
                    }
                }
            }
            if (shouldCooldown) {
                RuntimeInfo.getInstance().put(TAKE_LOOK_NEXT_TIME_KEY,
                        System.currentTimeMillis() + TAKE_LOOK_COOLDOWN_MS);
            }
            Log.record("找能量结束：本次探查 " + foundCount + " 位好友");
        } catch (Throwable t) {
            Log.error(TAG, "找能量流程异常:");
            Log.printStackTrace(TAG, t);
        }
    }

    private JSONObject collectFriendEnergy(String userId, String getType) {
        if (hasErrorWait) {
            return null;
        }
        // 302 非好友当日缓存：跳过逐个请求，避免对已删除好友反复发请求拖慢高峰收取
        if (Status.hasFlagToday("forest::notFriend::" + userId)) {
            return null;
        }
        // 能量罩未过期：当日已看过该好友主页，跳过重复请求/扫描，等保护罩到期后再收
        if (Status.getFriendShieldUntil(userId) > System.currentTimeMillis()) {
            return null;
        }
        try {
            JSONObject userHomeObject = queryFriendHome(userId);
            if (userHomeObject != null) {
                return collectUserEnergy(userId, userHomeObject, getType);
            }
        } catch (Throwable t) {
            Log.printStackTrace(t);
        }
        return null;
    }

    private JSONObject collectUserEnergy(String userId, JSONObject userHomeObject, String getType) {
        try {
            if (isForestRestricted() && !Objects.equals(userId, selfId)) {
                // 账号受限：不收取好友/PK能量，也不添加蹲点收取
                return userHomeObject;
            }
            if (!MessageUtil.checkResultCode(TAG, userHomeObject)) {
                checkForestRestrict(userHomeObject.optString("resultDesc"));
                return userHomeObject;
            }
            // 照 GR 2.1.6：好友主页没有 bubbles（无能量球可收）时直接返回，避免后面 getJSONArray("bubbles") 抛 No value for bubbles
            if (userHomeObject.optJSONArray("bubbles") == null) {
                return userHomeObject;
            }

            long serverTime = userHomeObject.optLong("now", -1);
            if (serverTime <= 0) {
                Log.forest("[" + UserIdMap.getMaskName(userId) + "]好友主页无有效时间戳，本轮跳过");
                return userHomeObject;
            }
            boolean isSelf = Objects.equals(userId, selfId);
            String userName;
            boolean isCollectEnergy;
            //默认收炸弹能量
            boolean isBombCollectenergy = true;
            if (getType.equals("PK")) {
                JSONObject userBaseInfo = userHomeObject.getJSONObject("userBaseInfo");
                userName = userBaseInfo.optString("displayName") + "(PK森友)";
                isCollectEnergy = true;
            } else {
                userName = UserIdMap.getMaskName(userId);
                isCollectEnergy = collectEnergy.getValue() && !dontCollectMap.contains(userId);
            }

            if (isSelf) {
                Log.forest("进入[" + userName + "]的蚂蚁森林");
                updateUsingPropsEndTime(userHomeObject);
            } else {
                if (isCollectEnergy) {
                    JSONArray jaProps = userHomeObject.getJSONArray("usingUserPropsNew");
                    for (int i = 0; i < jaProps.length(); i++) {
                        JSONObject joProp = jaProps.getJSONObject(i);
                        if (Objects.equals("shield", joProp.getString("propGroup"))) {
                            if (joProp.getLong("endTime") > serverTime) {
                                long shieldRemain = joProp.getLong("endTime") - serverTime;
                                long localShieldUntil = System.currentTimeMillis() + shieldRemain;
                                Status.setFriendShieldUntil(userId, localShieldUntil);
                                Log.forest("[" + userName + "]能量罩保护到[" + TimeUtil.getCommonDateS(joProp.getLong("endTime"))
                                        + "]#今日不再重复扫描");
                                isCollectEnergy = false;
                                JSONArray jaBubbles = userHomeObject.getJSONArray("bubbles");
                                for (int ii = 0; ii < jaBubbles.length(); ii++) {
                                    JSONObject canbubble = jaBubbles.getJSONObject(ii);
                                    long bubbleId = canbubble.getLong("id");
                                    switch (CollectStatus.valueOf(canbubble.getString("collectStatus"))) {
                                        case AVAILABLE:
                                            break;
                                        case WAITING:
                                            long produceTime = canbubble.getLong("produceTime");
                                            //如果保护罩不能覆盖能量成熟时间
                                            if (produceTime < joProp.getLong("endTime")) {
                                                break;
                                            }
                                            if (checkIntervalInt + checkIntervalInt / 2 > produceTime - serverTime) {
                                                if (hasChildTask(AntForestV2.getBubbleTimerTid(userId, bubbleId))) {
                                                    break;
                                                }
                                                addChildTask(new BubbleTimerTask(userId, bubbleId, produceTime, userName));
                                                Log.forest("[" + userName + "]能量保护罩时间[" + TimeUtil.getCommonDate(joProp.getLong("endTime")) + "]#未覆盖能量球成熟时间[" + TimeUtil.getCommonDate(produceTime) + "]");
                                                Log.forest("添加蹲点收取🪂[" + userName + "]在[" + TimeUtil.getCommonDate(produceTime) + "]执行");
                                            } else {
                                                Log.i("用户[" + userName + "]能量成熟时间: " + TimeUtil.getCommonDate(produceTime));
                                            }
                                            break;
                                    }
                                }
                                break;
                            }
                        }
                        if (Objects.equals("energyBombCard", joProp.getString("propGroup"))) {
                            if (joProp.getLong("endTime") > serverTime) {
                                Log.forest("[" + userName + "]使用了炸弹卡");
                                if (userHomeObject.has("bubbles")) {
                                    JSONArray jaBubbles = userHomeObject.getJSONArray("bubbles");
                                    for (int ii = 0; ii < jaBubbles.length(); ii++) {
                                        JSONObject Bombubble = jaBubbles.getJSONObject(ii);
                                        int remainEnergy = Bombubble.optInt("remainEnergy");
                                        //存在小于预设值
                                        if (remainEnergy < CollectBombEnergyLimit.getValue()) {
                                            isBombCollectenergy = false;
                                        } else {
                                            Log.forest("[" + userName + "]炸弹能量[" + remainEnergy + "g]>设定值[" + CollectBombEnergyLimit.getValue() + "g]");
                                            isBombCollectenergy = true;
                                            break;
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (!isBombCollectenergy) {
                isCollectEnergy = false;
            }

            if (isCollectEnergy) {
                // 试探进行中：同步等这一下收取的结果回来，便于试探判断出没出结果
                boolean probeSync = TaskCommon.isForestProbeActive();
                JSONArray jaBubbles = userHomeObject.getJSONArray("bubbles");
                List<Long> bubbleIdList = new ArrayList<>();
                for (int i = 0; i < jaBubbles.length(); i++) {
                    JSONObject bubble = jaBubbles.getJSONObject(i);
                    int remainEnergy = bubble.optInt("remainEnergy");
                    long bubbleId = bubble.getLong("id");
                    switch (CollectStatus.valueOf(bubble.getString("collectStatus"))) {
                        case AVAILABLE:
                            //用阈值判断单个能量球需收取情况
                            if (CollectSelfEnergyType.getValue() == CollectSelfType.ALL) {
                                bubbleIdList.add(bubbleId);
                            } else if ((CollectSelfEnergyType.getValue() == CollectSelfType.OVER_THRESHOLD) && (remainEnergy >= CollectSelfEnergyThreshold.getValue())) {
                                bubbleIdList.add(bubbleId);
                            } else if (((CollectSelfEnergyType.getValue() == CollectSelfType.BELOW_THRESHOLD) && (remainEnergy <= CollectSelfEnergyThreshold.getValue()))) {
                                bubbleIdList.add(bubbleId);
                            }
                            break;
                        case WAITING:
                            long produceTime = bubble.getLong("produceTime");
                            if (checkIntervalInt + checkIntervalInt / 2 > produceTime - serverTime) {
                                if (hasChildTask(AntForestV2.getBubbleTimerTid(userId, bubbleId))) {
                                    break;
                                }
                                if (CollectSelfEnergyType.getValue() == CollectSelfType.ALL) {
                                    addChildTask(new BubbleTimerTask(userId, bubbleId, produceTime, userName));
                                    Log.forest("添加蹲点收取🪂[" + userName + "]在[" + TimeUtil.getCommonDate(produceTime) + "]执行");
                                } else if ((CollectSelfEnergyType.getValue() == CollectSelfType.OVER_THRESHOLD) && (remainEnergy >= CollectSelfEnergyThreshold.getValue())) {
                                    addChildTask(new BubbleTimerTask(userId, bubbleId, produceTime, userName));
                                    Log.forest("添加蹲点收取🪂[" + userName + "]在[" + TimeUtil.getCommonDate(produceTime) + "]执行");
                                } else if (((CollectSelfEnergyType.getValue() == CollectSelfType.BELOW_THRESHOLD) && (remainEnergy <= CollectSelfEnergyThreshold.getValue()))) {
                                    addChildTask(new BubbleTimerTask(userId, bubbleId, produceTime, userName));
                                    Log.forest("添加蹲点收取🪂[" + userName + "]在[" + TimeUtil.getCommonDate(produceTime) + "]执行");
                                }
                            } else {
                                Log.i("用户[" + userName + "]能量成熟时间: " + TimeUtil.getCommonDate(produceTime));
                            }
                            break;
                    }
                }
                //兼容组队模式
                JSONObject selfHomeObject = new JSONObject(AntForestRpcCall.queryHomePage());
                //不是自己或者是自己不在组队模式全收的情况
                //不在组队模式全收的情况
                if (batchRobEnergy.getValue() && (CollectSelfEnergyType.getValue() == CollectSelfType.ALL) && !isTeam(selfHomeObject)) {
                    Iterator<Long> iterator = bubbleIdList.iterator();
                    List<Long> batchBubbleIdList = new ArrayList<>();
                    while (iterator.hasNext()) {
                        batchBubbleIdList.add(iterator.next());
                        if (batchBubbleIdList.size() >= 6) {
                            collectEnergy(new CollectEnergyEntity(userId, userHomeObject, AntForestRpcCall.getCollectBatchEnergyRpcEntity(userId, batchBubbleIdList)), probeSync, userName);
                            batchBubbleIdList = new ArrayList<>();
                        }
                    }
                    int size = batchBubbleIdList.size();
                    if (size > 0) {
                        if (size == 1) {
                            collectEnergy(new CollectEnergyEntity(userId, userHomeObject, AntForestRpcCall.getCollectEnergyRpcEntity(null, userId, batchBubbleIdList.get(0))), probeSync, userName);
                        } else {
                            collectEnergy(new CollectEnergyEntity(userId, userHomeObject, AntForestRpcCall.getCollectBatchEnergyRpcEntity(userId, batchBubbleIdList)), probeSync, userName);
                        }
                    }
                } else {
                    for (Long bubbleId : bubbleIdList) {
                        collectEnergy(new CollectEnergyEntity(userId, userHomeObject, AntForestRpcCall.getCollectEnergyRpcEntity(null, userId, bubbleId)), probeSync, userName);
                    }
                }
            }

            return userHomeObject;
        } catch (Throwable t) {
            Log.error(TAG, "collectUserEnergy err:");
            Log.printStackTrace(TAG, t);
        }
        return null;
    }

    private void collectFriendsEnergy(List<String> idList, String getType) {
        try {
            if (hasErrorWait) {
                return;
            }
            if (isForestRestricted()) {
                if ("PK".equals(getType)) {
                    recordRestrictSkip("pk", "收取PK能量");
                } else if (collectEnergy.getValue()) {
                    recordRestrictSkip("friendEnergy", "收取好友能量");
                }
                return;
            }
            collectFriendsEnergy(new JSONObject(AntForestRpcCall.fillUserRobFlag(new JSONArray(idList).toString())), getType);
        } catch (Exception e) {
            Log.printStackTrace(e);
        }
    }

    private void collectFriendsEnergy(JSONObject friendsObject, String getType) {
        collectFriendsEnergy(friendsObject, getType, false, null);
    }

    /**
     * @param probeOnce true 时只收第一个「有能量可收」的好友，收完即返回（试探用）
     */
    private void collectFriendsEnergy(JSONObject friendsObject, String getType, boolean probeOnce) {
        collectFriendsEnergy(friendsObject, getType, probeOnce, null);
    }

    /**
     * P11-A · 收好友能量（带已处理集合）
     * <p>修复三处漏收：① 按已处理集合去重，不重复访问同一好友；② 服务端未给明确未来时间时仍进主页确认；
     * ③ 保护罩有效只跳过收能量与帮收，礼盒按榜单标记单独判断。并按「已有能量可收」优先处理，减少被抢。
     */
    private void collectFriendsEnergy(JSONObject friendsObject, String getType, boolean probeOnce,
                                      java.util.Set<String> processed) {
        collectFriendsEnergy(friendsObject, getType, probeOnce, processed, null);
    }

    private void collectFriendsEnergy(JSONObject friendsObject, String getType, boolean probeOnce,
                                      java.util.Set<String> processed,
                                      List<HelpFriendCollectCandidate> helpFriendCollectCandidates) {
        if (hasErrorWait) {
            return;
        }
        if (isForestRestricted()) {
            if ("PK".equals(getType)) {
                recordRestrictSkip("pk", "收取PK能量");
            } else if (collectEnergy.getValue()) {
                recordRestrictSkip("friendEnergy", "收取好友能量");
            }
            return;
        }
        try {
            JSONArray jaFriendRanking = friendsObject.optJSONArray("friendRanking");
            if (jaFriendRanking == null) {
                return;
            }
            // P11-A · 已有成熟能量的好友先收，避免轮到太晚被别人抢走
            java.util.List<JSONObject> rankingList = new java.util.ArrayList<>();
            for (int i = 0, len = jaFriendRanking.length(); i < len; i++) {
                JSONObject item = jaFriendRanking.optJSONObject(i);
                if (item != null) {
                    rankingList.add(item);
                }
            }
            try {
                java.util.Collections.sort(rankingList, (a, b) ->
                        Boolean.compare(b.optBoolean("canCollectEnergy"), a.optBoolean("canCollectEnergy")));
            } catch (Throwable ignored) {
            }
            for (JSONObject friendObject : rankingList) {
                try {
                    String userId = friendObject.optString("userId", "");
                    if (userId.isEmpty() || Objects.equals(userId, selfId)) {
                        continue;
                    }
                    // P11-A · 同一轮每个好友只进一次主页（榜单分页之间可能重复）
                    if (processed != null && !processed.add(userId)) {
                        continue;
                    }
                    // P11-A · 保护罩只护能量球：只跳过「收能量 + 帮收」，礼盒单独判断
                    boolean shielded = Status.getFriendShieldUntil(userId) > System.currentTimeMillis();
                    JSONObject userHomeObject = null;
                    if (getType.equals("PK")) {
                        boolean collectEnergy = true;
                        if (!friendObject.optBoolean("canCollectEnergy")) {
                            long canCollectLaterTime = friendObject.optLong("canCollectLaterTime", 0);
                            // P11-A · 只有明确还没到时间的才跳过；未给时间时仍进主页确认，避免服务端旧标记造成漏收
                            if (canCollectLaterTime > 0 && (canCollectLaterTime - System.currentTimeMillis() > checkIntervalInt)) {
                                collectEnergy = false;
                            }
                        }
                        if (collectEnergy && !shielded) {
                            userHomeObject = collectFriendEnergy(userId, getType);
                            if (probeOnce) {
                                return;
                            }
                        }
                    } else {
                        if (!shielded && collectEnergy.getValue() && !dontCollectMap.contains(userId)) {
                            boolean collectEnergy = true;
                            if (!friendObject.optBoolean("canCollectEnergy")) {
                                long canCollectLaterTime = friendObject.optLong("canCollectLaterTime", 0);
                                // P11-A · 同上：canCollectLaterTime<=0 时不要仅凭服务端旧标记跳过
                                if (canCollectLaterTime > 0 && (canCollectLaterTime - System.currentTimeMillis() > checkIntervalInt)) {
                                    collectEnergy = false;
                                }
                            }
                            if (collectEnergy) {
                                userHomeObject = collectFriendEnergy(userId, getType);
                                if (probeOnce) {
                                    if (!TaskCommon.isForestProbeActive()) {
                                        // 已出结果：收到能量＝已解除 / 回受限文案＝仍受限
                                        return;
                                    }
                                    // 没出结果（如被能量罩保护）：换下一个有能量可收的好友继续试
                                    Log.switchVerify("森林受限试探①收能量[" + UserIdMap.getMaskName(userId) + "]没出结果，换下一个");
                                    continue;
                                }
                            }
                        }

                        if (helpFriendCollectCandidates != null && !shielded
                                && helpFriendCollectType.getValue() != HelpFriendCollectType.NONE
                                && friendObject.optBoolean("canProtectBubble")
                                && !Status.hasFlagToday("forest::protectBubble")) {
                            boolean isHelpCollect = helpFriendCollectList.getValue().contains(userId);
                            if (helpFriendCollectType.getValue() != HelpFriendCollectType.HELP) {
                                isHelpCollect = !isHelpCollect;
                            }
                            if (isHelpCollect) {
                                if (userHomeObject == null) {
                                    userHomeObject = queryFriendHome(userId);
                                }
                                if (userHomeObject != null) {
                                    recordHelpFriendCollectCandidate(userHomeObject, helpFriendCollectCandidates);
                                }
                            }
                        }
                        // P11-A · 礼盒与保护罩无关：保护罩有效时不再整段跳过。
                        // 仅按榜单 canCollectGiftBox 判断——ST 的 collectGiftBox 内部不做状态过滤，
                        // 若再放宽为「进过主页就领」，会对全部礼盒发起无效领取请求。
                        if (collectGiftBox.getValue() && friendObject.optBoolean("canCollectGiftBox")) {
                            if (userHomeObject == null) {
                                userHomeObject = queryFriendHome(userId);
                            }
                            if (userHomeObject != null) {
                                collectGiftBox(userHomeObject);
                            }
                        }
                    }
                } catch (Exception t) {
                    Log.error(TAG, "collectFriendEnergy err:");
                    Log.printStackTrace(TAG, t);
                }
            }
        } catch (Exception e) {
            Log.printStackTrace(e);
        }
    }

    /**
     * P11-A · 分批收取（带已处理集合）：fillUserRobFlag 后走统一 JSON 处理，避免跨分页重复访问同一好友
     */
    private void collectFriendsEnergyBatch(List<String> idList, String getType, java.util.Set<String> processed) {
        collectFriendsEnergyBatch(idList, getType, processed, null);
    }

    private void collectFriendsEnergyBatch(List<String> idList, String getType, java.util.Set<String> processed,
                                           List<HelpFriendCollectCandidate> helpFriendCollectCandidates) {
        try {
            if (hasErrorWait) {
                return;
            }
            if (isForestRestricted()) {
                if ("PK".equals(getType)) {
                    recordRestrictSkip("pk", "收取PK能量");
                } else if (collectEnergy.getValue()) {
                    recordRestrictSkip("friendEnergy", "收取好友能量");
                }
                return;
            }
            collectFriendsEnergy(new JSONObject(AntForestRpcCall.fillUserRobFlag(new JSONArray(idList).toString())),
                    getType, false, processed, helpFriendCollectCandidates);
        } catch (Exception e) {
            Log.printStackTrace(e);
        }
    }

    /**
     * P11-B · 多线路收好友能量（Love 1.6.9）：仅在「只收能量时间」由 run() 调用。
     * <p>每条线路各自计时、互不排队；异常时放大间隔倍率（最多 4 倍），不减少线路，
     * 避免靠后的好友永远轮不到。通过 ModelTask.wrapWithCurrentToken 传递本轮身份，
     * 停止/切号后旧线路立即退出，不再发请求。
     */
    private void collectFriendsEnergyMultiThread() {
        java.util.concurrent.ExecutorService pool = null;
        try {
            JSONObject friendsObject = new JSONObject(AntForestRpcCall.queryEnergyRanking());
            if (!MessageUtil.checkResultCode(TAG, friendsObject)) {
                return;
            }
            if (!Status.hasFlagToday("FriendWatch::energySummation")) {
                int count = FriendWatch.updateEnergySummation(friendsObject);
                if (count > 0) {
                    Status.flagToday("FriendWatch::energySummation");
                    Log.forest("好友统计🌲好友ta的总能量已更新" + count + "条请移步“好友统计”菜单中查看");
                }
            }
            // 能量榜 + 总量列表按好友编号去重；有能量可收的排前面
            java.util.LinkedHashSet<String> ids = new java.util.LinkedHashSet<>();
            JSONArray jaFriendRanking = friendsObject.optJSONArray("friendRanking");
            if (jaFriendRanking != null) {
                List<JSONObject> rankingList = new ArrayList<>();
                for (int i = 0; i < jaFriendRanking.length(); i++) {
                    JSONObject friend = jaFriendRanking.optJSONObject(i);
                    if (friend != null) {
                        rankingList.add(friend);
                    }
                }
                try {
                    java.util.Collections.sort(rankingList, (a, b) ->
                            Boolean.compare(b.optBoolean("canCollectEnergy"), a.optBoolean("canCollectEnergy")));
                } catch (Throwable ignored) {
                }
                for (JSONObject friend : rankingList) {
                    String uid = friend.optString("userId", "");
                    if (!uid.isEmpty() && !Objects.equals(uid, selfId)) {
                        ids.add(uid);
                    }
                }
            }
            JSONArray totalDatas = friendsObject.optJSONArray("totalDatas");
            if (totalDatas != null) {
                for (int i = 0; i < totalDatas.length(); i++) {
                    JSONObject friend = totalDatas.optJSONObject(i);
                    if (friend == null) {
                        continue;
                    }
                    String uid = friend.optString("userId", "");
                    if (!uid.isEmpty() && !Objects.equals(uid, selfId)) {
                        ids.add(uid);
                    }
                }
            }
            if (ids.isEmpty()) {
                return;
            }
            final List<String> idList = new ArrayList<>(ids);
            int lines = Math.max(1, Math.min(10, multiThreadCountInt));
            MULTI_LINE_ERROR_COUNT.set(0);
            MULTI_LINE_PACE_SCALE = 1.0d;
            Log.forest("多线程收取好友能量启动：线路" + lines + "条，好友" + idList.size() + "位");
            final java.util.concurrent.atomic.AtomicInteger cursor = new java.util.concurrent.atomic.AtomicInteger(0);
            pool = java.util.concurrent.Executors.newFixedThreadPool(lines, r -> {
                Thread thread = new Thread(r, "Sesame-ForestLine");
                thread.setDaemon(true);
                return thread;
            });
            for (int line = 1; line <= lines; line++) {
                final int lineNo = line;
                pool.submit(io.github.stone.sesame.data.task.ModelTask.wrapWithCurrentToken(() -> {
                    io.github.stone.sesame.rpc.intervallimit.RpcIntervalLimit.setLineWorker(true);
                    try {
                        while (!hasErrorWait && !io.github.stone.sesame.data.task.ModelTask.isCurrentThreadStale()) {
                            int index = cursor.getAndIncrement();
                            if (index >= idList.size()) {
                                break;
                            }
                            String uid = idList.get(index);
                            try {
                                collectFriendEnergy(uid, "ordinary");
                            } catch (Throwable t) {
                                onMultiLineError("线路" + lineNo);
                                Log.i(TAG, "多线路收能量线路" + lineNo + " err: " + t);
                            }
                        }
                    } finally {
                        io.github.stone.sesame.rpc.intervallimit.RpcIntervalLimit.setLineWorker(false);
                    }
                }));
            }
            pool.shutdown();
            boolean finished = pool.awaitTermination(20, TimeUnit.MINUTES);
            Log.forest("多线程收取好友能量结束：线路" + lines + "条，好友" + idList.size() + "位"
                    + (finished ? "" : "(超时)") + "，降速倍率x"
                    + String.format(java.util.Locale.US, "%.2f", MULTI_LINE_PACE_SCALE));
        } catch (Throwable t) {
            Log.error(TAG, "collectFriendsEnergyMultiThread err:");
            Log.printStackTrace(TAG, t);
        } finally {
            // 停止/切号/超时都要真正中断线路线程；不能用 !isShutdown() 判断（shutdown 后它恒为 true，会导致永不中断）
            if (pool != null && !pool.isTerminated()) {
                pool.shutdownNow();
            }
        }
    }

    /** P11-B · 线路异常时放大间隔倍率（最多 4 倍），不减少线路 */
    private static void onMultiLineError(String reason) {
        int errors = MULTI_LINE_ERROR_COUNT.incrementAndGet();
        double scale = Math.min(4.0d, 1.0d + errors * 0.25d);
        MULTI_LINE_PACE_SCALE = scale;
        if (errors == 1 || errors % 5 == 0) {
            Log.forest("多线程收能量异常[" + reason + "]#自动放慢，间隔倍率x"
                    + String.format(java.util.Locale.US, "%.2f", scale));
        }
    }

    private void collectGiftBox(JSONObject userHomeObject) {
        try {
            JSONObject giftBoxInfo = userHomeObject.optJSONObject("giftBoxInfo");
            JSONObject userEnergy = userHomeObject.optJSONObject("userEnergy");
            String userId = userEnergy == null ? UserIdMap.getCurrentUid() : userEnergy.optString("userId");
            if (giftBoxInfo != null) {
                JSONArray giftBoxList = giftBoxInfo.optJSONArray("giftBoxList");
                if (giftBoxList != null && giftBoxList.length() > 0) {
                    for (int ii = 0; ii < giftBoxList.length(); ii++) {
                        try {
                            JSONObject giftBox = giftBoxList.getJSONObject(ii);
                            String giftBoxId = giftBox.getString("giftBoxId");
                            String title = giftBox.getString("title");
                            JSONObject giftBoxResult = new JSONObject(AntForestRpcCall.collectFriendGiftBox(giftBoxId, userId));
                            if (!MessageUtil.checkResultCode(TAG, giftBoxResult)) {
                                continue;
                            }
                            int energy = giftBoxResult.optInt("energy", 0);
                            Log.forest("礼盒能量🎁[" + UserIdMap.getMaskName(userId) + "-" + title + "]#" + energy + "g");
                            Statistics.addData(Statistics.DataType.COLLECTED, energy);
                        } catch (Throwable t) {
                            Log.printStackTrace(t);
                            break;
                        } finally {
                            TimeUtil.sleep(500);
                        }
                    }
                }
            }
        } catch (Exception e) {
            Log.printStackTrace(e);
        }
    }

    private void recordHelpFriendCollectCandidate(JSONObject userHomeObject,
                                                  List<HelpFriendCollectCandidate> candidates) {
        try {
            JSONObject wateringBubble = findHelpFriendCollectBubble(userHomeObject);
            if (wateringBubble == null) {
                return;
            }
            JSONObject userEnergy = userHomeObject.optJSONObject("userEnergy");
            String userId = userEnergy == null ? UserIdMap.getCurrentUid() : userEnergy.optString("userId");
            int fullEnergy = wateringBubble.optInt("fullEnergy", 0);
            if (candidates.size() >= HELP_FRIEND_COLLECT_CANDIDATE_LIMIT
                    && fullEnergy <= candidates.get(candidates.size() - 1).fullEnergy) {
                return;
            }
            candidates.add(new HelpFriendCollectCandidate(userId, fullEnergy));
            Collections.sort(candidates, (a, b) -> Integer.compare(b.fullEnergy, a.fullEnergy));
            if (candidates.size() > HELP_FRIEND_COLLECT_CANDIDATE_LIMIT) {
                candidates.remove(candidates.size() - 1);
            }
        } catch (Exception e) {
            Log.printStackTrace(e);
        }
    }

    private JSONObject findHelpFriendCollectBubble(JSONObject userHomeObject) {
        try {
            JSONArray wateringBubbles = userHomeObject.optJSONArray("wateringBubbles");
            if (wateringBubbles == null) {
                return null;
            }
            for (int j = 0; j < wateringBubbles.length(); j++) {
                JSONObject wateringBubble = wateringBubbles.getJSONObject(j);
                if (!Objects.equals("fuhuo", wateringBubble.getString("bizType"))) {
                    continue;
                }
                JSONObject extInfo = wateringBubble.optJSONObject("extInfo");
                int restTimes = extInfo == null ? 0 : extInfo.optInt("restTimes", 0);
                if (restTimes == 0) {
                    Status.flagToday("forest::protectBubble");
                    return null;
                }
                if (!wateringBubble.getBoolean("canProtect")) {
                    continue;
                }
                if (wateringBubble.optInt("fullEnergy", 0) < helpFriendCollectListLimit.getValue()) {
                    continue;
                }
                return wateringBubble;
            }
        } catch (Throwable t) {
            Log.printStackTrace(t);
        }
        return null;
    }

    private void protectFriendEnergy(List<HelpFriendCollectCandidate> candidates) {
        if (candidates == null || candidates.isEmpty() || Status.hasFlagToday("forest::protectBubble")) {
            return;
        }
        for (HelpFriendCollectCandidate candidate : candidates) {
            if (Status.hasFlagToday("forest::protectBubble")) {
                break;
            }
            try {
                JSONObject latestHomeObject = queryFriendHome(candidate.userId);
                if (latestHomeObject == null) {
                    continue;
                }
                JSONObject latestBubble = findHelpFriendCollectBubble(latestHomeObject);
                if (latestBubble == null) {
                    continue;
                }
                JSONObject joProtect = new JSONObject(AntForestRpcCall.protectBubble(candidate.userId));
                if (!MessageUtil.checkResultCode(TAG, joProtect)) {
                    continue;
                }
                int vitalityAmount = joProtect.optInt("vitalityAmount", 0);
                int fullEnergy = latestBubble.optInt("fullEnergy", 0);
                String str = "复活能量🚑[" + UserIdMap.getMaskName(candidate.userId) + "-" + fullEnergy + "g]" + (vitalityAmount > 0 ? "#活力值+" + vitalityAmount : "");
                Log.forest(str);
                totalHelpCollected += fullEnergy;
                Statistics.addData(Statistics.DataType.HELPED, fullEnergy);
            } catch (Throwable t) {
                Log.printStackTrace(t);
            } finally {
                TimeUtil.sleep(500);
            }
        }
    }

    private static class HelpFriendCollectCandidate {
        final String userId;
        final int fullEnergy;

        HelpFriendCollectCandidate(String userId, int fullEnergy) {
            this.userId = userId;
            this.fullEnergy = fullEnergy;
        }
    }

    private void collectEnergy(CollectEnergyEntity collectEnergyEntity, String username) {
        collectEnergy(collectEnergyEntity, false, username);
    }

    private void collectEnergy(CollectEnergyEntity collectEnergyEntity, Boolean joinThread, String username) {
        if (hasErrorWait) {
            return;
        }
        if (isForestRestricted() && !Objects.equals(collectEnergyEntity.getUserId(), selfId)) {
            // 账号受限：不收取好友/PK（含蹲点）能量
            return;
        }
        Runnable runnable = () -> {
            try {
                String userId = collectEnergyEntity.getUserId();
                RpcEntity rpcEntity = collectEnergyEntity.getRpcEntity();
                boolean needDouble = collectEnergyEntity.getNeedDouble();
                boolean needRetry = collectEnergyEntity.getNeedRetry();
                int tryCount = collectEnergyEntity.addTryCount();
                int collected = 0;
                long startTime;
                // P11-B · 线路线程：独立计时并乘降速倍率；非线路线程仍走原全局锁，行为不变
                if (io.github.stone.sesame.rpc.intervallimit.RpcIntervalLimit.isLineWorker()) {
                    if (needDouble) {
                        collectEnergyEntity.unsetNeedDouble();
                    } else if (needRetry) {
                        collectEnergyEntity.unsetNeedRetry();
                    }
                    long interval = (long) (collectIntervalEntity.getInterval() * MULTI_LINE_PACE_SCALE);
                    long last = LINE_LAST_COLLECT.get();
                    if (last > 0) {
                        long wait = last + interval - System.currentTimeMillis();
                        if (wait > 0) {
                            TimeUtil.sleep(wait);
                        }
                    }
                    startTime = System.currentTimeMillis();
                    LINE_LAST_COLLECT.set(startTime);
                } else {
                synchronized (collectEnergyLockLimit) {
                    long sleep;
                    if (needDouble) {
                        collectEnergyEntity.unsetNeedDouble();
                        sleep = doubleCollectIntervalEntity.getInterval() - System.currentTimeMillis() + collectEnergyLockLimit.get();
                    } else if (needRetry) {
                        collectEnergyEntity.unsetNeedRetry();
                        sleep = retryIntervalInt - System.currentTimeMillis() + collectEnergyLockLimit.get();
                    } else {
                        sleep = collectIntervalEntity.getInterval() - System.currentTimeMillis() + collectEnergyLockLimit.get();
                    }
                    if (sleep > 0) {
                        TimeUtil.sleep(sleep);
                    }
                    startTime = System.currentTimeMillis();
                    collectEnergyLockLimit.setForce(startTime);
                }
                }
                ApplicationHook.requestObject(rpcEntity, 0, 0);
                long spendTime = System.currentTimeMillis() - startTime;
                if (balanceNetworkDelay.getValue()) {
                    delayTimeMath.nextInteger((int) (spendTime / 3));
                }
                if (rpcEntity.getHasError()) {
                    String errorCode = (String) XposedHelpers.callMethod(rpcEntity.getResponseObject(), "getString", "error");
                    if (Objects.equals("1004", errorCode)) {
                        if (SettingsStore.getWaitWhenException().getValue() > 0) {
                            long waitTime = System.currentTimeMillis() + SettingsStore.getWaitWhenException().getValue();
                            RuntimeInfo.getInstance().put(RuntimeInfo.RuntimeInfoKey.ForestPauseTime, waitTime);
                            NotificationUtil.updateStatusText("异常");
                            Log.forest("触发异常,等待至" + TimeUtil.getCommonDate(waitTime));
                            Log.error("触发异常,等待至" + TimeUtil.getCommonDate(waitTime));
                            hasErrorWait = true;
                            return;
                        }
                        TimeUtil.sleep(600 + RandomUtil.delay());
                    }
                    if (tryCount < tryCountInt) {
                        collectEnergyEntity.setNeedRetry();
                        collectEnergy(collectEnergyEntity, username);
                    }
                    return;
                }
                JSONObject jo = new JSONObject(rpcEntity.getResponseString());
                String resultCode = jo.optString("resultCode", "");
                if (!"SUCCESS".equalsIgnoreCase(resultCode)) {
                    if ("PARAM_ILLEGAL2".equals(resultCode)) {
                        Log.forest("[" + username + "]" + "能量已被收取,取消重试 错误:" + jo.optString("resultDesc", ""));
                        Log.error("[" + username + "]" + "能量已被收取,取消重试 错误:" + jo.optString("resultDesc", ""));
                        return;
                    }
                    String resultDesc = jo.optString("resultDesc", "");
                    if (TaskCommon.isForestRestrictText(resultDesc)) {
                        String selfName = UserIdMap.getShowName(UserIdMap.getCurrentUid());
                        if (selfName == null || selfName.isEmpty()) {
                            selfName = UserIdMap.getCurrentUid();
                        }
                        String shown = resultDesc.replace("同时遵守《蚂蚁森林用户使用须知》", "同时... ...");
                        Log.forest("[" + selfName + "]" + shown);
                    } else {
                        Log.forest("[" + username + "]" + resultDesc);
                    }
                    checkForestRestrict(jo.optString("resultDesc"));
                    if (isForestRestricted()) {
                        // 账号被限制（请X天后再试）：不再重试收取
                        return;
                    }
                    // 302 非好友：对方已删除好友，收集请求必然失败且浪费限流配额，当天不再尝试
                    if ("302".equals(resultCode) || "NOT_FRIEND".equals(resultCode)
                            || (resultDesc != null && resultDesc.contains("非好友"))) {
                        Status.flagToday("forest::notFriend::" + userId);
                        Log.forest("[" + UserIdMap.getMaskName(userId) + "]已不是好友，今日不再尝试收取");
                        return;
                    }
                    // 「手速太快/操作太频繁」类限流：立即重试只会再被拒绝，等待冷却后再重试
                    if (resultDesc != null && (resultDesc.contains("手速") || resultDesc.contains("太频繁")
                            || resultDesc.contains("稍后再试"))) {
                        boolean peak = TimeUtil.isEnergyPeakTime();
                        long coolDown = peak ? 4500L + RandomUtil.nextInt(0, 3000) : 2500L + RandomUtil.nextInt(0, 2000);
                        Log.forest("[" + username + "]限流提示[" + resultDesc + "]#冷却" + (coolDown / 1000) + "秒后重试");
                        TimeUtil.sleep(coolDown);
                    }
                    if (tryCount < tryCountInt) {
                        collectEnergyEntity.setNeedRetry();
                        collectEnergy(collectEnergyEntity, username);
                    }
                    return;
                }

                JSONArray jaBubbles = jo.getJSONArray("bubbles");

                int jaBubbleLength = jaBubbles.length();
                if (jaBubbleLength > 1) {
                    List<Long> newBubbleIdList = new ArrayList<>();
                    for (int i = 0; i < jaBubbleLength; i++) {
                        JSONObject bubble = jaBubbles.getJSONObject(i);
                        if (bubble.getBoolean("canBeRobbedAgain")) {
                            newBubbleIdList.add(bubble.getLong("id"));
                        }
                        collected += bubble.getInt("collectedEnergy");
                    }
                    if (collected > 0) {
                        //PK森友(名字带(PK森友)后缀)不参与好友统计
                        if (username == null || !username.endsWith("(PK森友)")) {
                            FriendWatch.friendWatch(userId, collected, username);
                        }
                        String str;
                        if (jo.has("bombCardEffect")) {
                            JSONObject bombCardEffect = jo.getJSONObject("bombCardEffect");
                            int explodeEnergy = bombCardEffect.optInt("explodeEnergy", 0);
                            str = "一键收取🪂[" + username + "]#" + collected + "g被炸" + explodeEnergy + "g";
                        } else {
                            str = "一键收取🪂[" + username + "]#" + collected + "g";
                        }
                        if (needDouble) {
                            Log.forest(str + "耗时[" + spendTime + "]ms[双击]");
                            Toast.show(str + "[双击]");
                        } else {
                            Log.forest(str + "耗时[" + spendTime + "]ms");
                            Toast.show(str);
                        }
                        totalCollected += collected;
                        Statistics.addData(Statistics.DataType.COLLECTED, collected);
                        // 收到好友能量 = 受限已解除（试探成功）；收自己的能量不受限，不算解除
                        if (!Objects.equals(collectEnergyEntity.getUserId(), selfId)) {
                            TaskCommon.clearForestRestrict();
                        }
                    } else {
                        Log.forest("一键收取[" + username + "]的能量失败" + " " + "，UserID：" + userId + "，BubbleId：" + newBubbleIdList);
                        Log.error("一键收取[" + username + "]的能量失败" + " " + "，UserID：" + userId + "，BubbleId：" + newBubbleIdList);
                    }
                    if (!newBubbleIdList.isEmpty()) {
                        collectEnergyEntity.setRpcEntity(AntForestRpcCall.getCollectBatchEnergyRpcEntity(userId, newBubbleIdList));
                        collectEnergyEntity.setNeedDouble();
                        collectEnergyEntity.resetTryCount();
                        collectEnergy(collectEnergyEntity, username);
                    }
                } else if (jaBubbleLength == 1) {
                    JSONObject bubble = jaBubbles.getJSONObject(0);
                    collected += bubble.getInt("collectedEnergy");
                    //PK森友(名字带(PK森友)后缀)不参与好友统计
                    if (username == null || !username.endsWith("(PK森友)")) {
                        FriendWatch.friendWatch(userId, collected, username);
                    }
                    if (collected > 0) {
                        String str;
                        if (jo.has("bombCardEffect")) {
                            JSONObject bombCardEffect = jo.getJSONObject("bombCardEffect");
                            int explodeEnergy = bombCardEffect.optInt("explodeEnergy", 0);
                            str = "收取能量🪂[" + username + "]#" + collected + "g被炸" + explodeEnergy + "g";
                        } else {
                            str = "收取能量🪂[" + username + "]#" + collected + "g";
                        }

                        if (needDouble) {
                            Log.forest(str + "耗时[" + spendTime + "]ms[双击]");
                            Toast.show(str + "[双击]");
                        } else {
                            Log.forest(str + "耗时[" + spendTime + "]ms");
                            Toast.show(str);
                        }
                        totalCollected += collected;
                        Statistics.addData(Statistics.DataType.COLLECTED, collected);
                        // 收到好友能量 = 受限已解除（试探成功）；收自己的能量不受限，不算解除
                        if (!Objects.equals(collectEnergyEntity.getUserId(), selfId)) {
                            TaskCommon.clearForestRestrict();
                        }
                    } else {
                        Log.forest("收取[" + username + "]的能量失败");
                        Log.error("收取[" + username + "]的能量失败");
                        Log.i("，UserID：" + userId + "，BubbleId：" + bubble.getLong("id"));
                    }
                    if (bubble.getBoolean("canBeRobbedAgain")) {
                        collectEnergyEntity.setNeedDouble();
                        collectEnergyEntity.resetTryCount();
                        collectEnergy(collectEnergyEntity, username);
                        return;
                    }
                    JSONObject userHome = collectEnergyEntity.getUserHome();
                    if (userHome == null) {
                        return;
                    }
                    String bizNo = userHome.optString("bizNo");
                    if (bizNo.isEmpty()) {
                        return;
                    }
                    int returnCount = 0;
                    if (returnWater33.getValue() > 0 && collected >= returnWater33.getValue()) {
                        returnCount = 33;
                    } else if (returnWater18.getValue() > 0 && collected >= returnWater18.getValue()) {
                        returnCount = 18;
                    } else if (returnWater10.getValue() > 0 && collected >= returnWater10.getValue()) {
                        returnCount = 10;
                    }
                    if (returnCount > 0) {
                        returnFriendWater(userId, bizNo, 1, returnCount);
                    }
                }
            } catch (Exception e) {
                Log.error("collectEnergy err:");
                Log.printStackTrace(e);
            } finally {
                Statistics.save();
                NotificationUtil.updateLastExecText("收:" + totalCollected + " 帮:" + totalHelpCollected);
                notifyMain();
            }
        };
        taskCount.incrementAndGet();
        if (joinThread) {
            runnable.run();
        } else {
            addChildTask(new ChildModelTask("CE|" + collectEnergyEntity.getUserId() + "|" + runnable.hashCode(), "CE", runnable));
        }
    }

    private void updateUsingPropsEndTime() throws JSONException {
        JSONObject joHomePage = new JSONObject(AntForestRpcCall.queryHomePage());
        TimeUtil.sleep(100);
        updateUsingPropsEndTime(joHomePage);
    }

    private void updateUsingPropsEndTime(JSONObject joHomePage) {
        try {
            JSONArray ja = joHomePage.getJSONArray("loginUserUsingPropNew");
            if (ja.length() == 0) {
                ja = joHomePage.getJSONArray("usingUserPropsNew");
            }
            for (int i = 0; i < ja.length(); i++) {
                JSONObject jo = ja.getJSONObject(i);
                String propGroup = jo.getString("propGroup");
                Long endTime = jo.getLong("endTime");
                String propId = jo.getString("propId");
                String propType = jo.getString("propType");
                usingProps.put(propGroup, endTime);
                if (PropGroup.robExpandCard.name().equals(propGroup)) {
                    collectRobExpandEnergy(jo.optString("extInfo"), propId, propType);
                }
            }
            forestExtensions();
        } catch (Throwable th) {
            Log.error(TAG, "updateUsingPropsEndTime err:");
            Log.printStackTrace(TAG, th);
        }
    }

    private void collectRobExpandEnergy(String extInfo, String propId, String propType) {
        if (extInfo.isEmpty()) {
            return;
        }
        try {
            JSONObject jo = new JSONObject(extInfo);
            double leftEnergy = Double.parseDouble(jo.optString("leftEnergy", "0"));
            Log.i(TAG, "倍卡额外能量决策: 阈值=" + collectRobExpandEnergy.getValue() + " leftEnergy=" + leftEnergy);
            //沿用 1.33 逻辑: 仅当剩余能量大于阈值才收取
            if (leftEnergy > collectRobExpandEnergy.getValue()) {
                collectRobExpandEnergy(propId, propType);
            }
        } catch (Throwable th) {
            Log.error(TAG, "collectRobExpandEnergy err:");
            Log.printStackTrace(TAG, th);
        }
    }

    private void collectRobExpandEnergy(String propId, String propType) {
        try {
            JSONObject jo = new JSONObject(AntForestRpcCall.collectRobExpandEnergy(propId, propType));
            if (MessageUtil.checkResultCode(TAG, jo)) {
                int collectEnergy = jo.optInt("collectEnergy");
                Log.forest("额外能量🎄收取[" + collectEnergy + "g]#[" + UserIdMap.getShowName(UserIdMap.getCurrentUid()) + "]");
                totalCollected += collectEnergy;
                Statistics.addData(Statistics.DataType.COLLECTED, collectEnergy);
            }
        } catch (Throwable th) {
            Log.error(TAG, "collectRobExpandEnergy err:");
            Log.printStackTrace(TAG, th);
        }
    }

    private void queryForestEnergy(String scene) {
        try {
            JSONObject jo = new JSONObject(AntForestRpcCall.queryForestEnergy(scene));
            if (!MessageUtil.checkResultCode(TAG, jo)) {
                return;
            }
            jo = jo.getJSONObject("data").getJSONObject("response");
            JSONArray ja = jo.getJSONArray("energyGeneratedList");
            if (ja.length() > 0) {
                harvestForestEnergy(scene, ja);
            }
            int remainBubble = jo.optInt("remainBubble");
            for (int i = 0; i < remainBubble; i++) {
                ja = produceForestEnergy(scene);
                if (ja.length() == 0 || !harvestForestEnergy(scene, ja)) {
                    String sceneName = "FEEDS".equals(scene) ? "绿色医疗" : "电子小票";
                    io.github.stone.sesame.util.ModuleStats.addLeft(
                            "森林：" + sceneName + "还有 " + (remainBubble - i) + " 个能量气泡没生成");
                    return;
                }
                TimeUtil.sleep(1000);
            }
        } catch (Throwable th) {
            Log.error(TAG, "queryForestEnergy err:");
            Log.printStackTrace(TAG, th);
        }
    }

    private JSONArray produceForestEnergy(String scene) {
        JSONArray energyGeneratedList = new JSONArray();
        try {
            JSONObject jo = new JSONObject(AntForestRpcCall.produceForestEnergy(scene));
            if (MessageUtil.checkResultCode(TAG, jo)) {
                jo = jo.getJSONObject("data").getJSONObject("response");
                energyGeneratedList = jo.getJSONArray("energyGeneratedList");
                if (energyGeneratedList.length() > 0) {
                    String title = scene.equals("FEEDS") ? "绿色医疗" : "电子小票";
                    int cumulativeEnergy = jo.getInt("cumulativeEnergy");
                    Log.forest("医疗健康🚑完成[" + title + "]#产生[" + cumulativeEnergy + "g能量]");
                }
            }
        } catch (Throwable th) {
            Log.error(TAG, "produceForestEnergy err:");
            Log.printStackTrace(TAG, th);
        }
        return energyGeneratedList;
    }

    private Boolean harvestForestEnergy(String scene, JSONArray bubbles) {
        try {
            JSONObject jo = new JSONObject(AntForestRpcCall.harvestForestEnergy(scene, bubbles));
            if (!MessageUtil.checkResultCode(TAG, jo)) {
                return false;
            }
            jo = jo.getJSONObject("data").getJSONObject("response");
            int collectedEnergy = jo.getInt("collectedEnergy");
            if (collectedEnergy > 0) {
                String title = scene.equals("FEEDS") ? "绿色医疗" : "电子小票";
                Log.forest("医疗健康🚑收取[" + title + "]#获得[" + collectedEnergy + "g能量]");
                totalCollected += collectedEnergy;
                Statistics.addData(Statistics.DataType.COLLECTED, collectedEnergy);
                return true;
            }
        } catch (Throwable th) {
            Log.error(TAG, "harvestForestEnergy err:");
            Log.printStackTrace(TAG, th);
        }
        return false;
    }

    /**
     * 检查并处理6秒拼手速逻辑（每天主动执行一次）
     */
    /** 手动执行：6秒拼手速（2026-12-11，配置页「其他任务」按钮触发） */
    public static void manualWhackMole() {
        try {
            AntForestV2 m = io.github.stone.sesame.data.Model.getModel(AntForestV2.class);
            if (m != null) {
                m.checkAndHandleWhackMole();
            }
        } catch (Throwable t) {
            Log.error(TAG, "manualWhackMole err:");
            Log.printStackTrace(TAG, t);
        }
    }

    /** 手动执行：能量雨（2026-12-11，配置页「其他任务」按钮触发） */
    public static void manualEnergyRain() {
        try {
            AntForestV2 m = io.github.stone.sesame.data.Model.getModel(AntForestV2.class);
            if (m != null) {
                m.energyRain();
            }
        } catch (Throwable t) {
            Log.error(TAG, "manualEnergyRain err:");
            Log.printStackTrace(TAG, t);
        }
    }

    private void whackMole() {
        try {
            if (whackModeName.getValue() == whackModeNames.CLOSE) {
                // 检查今天是否已执行过打地鼠
                if (Status.hasFlagToday("forest::whackMole::executed")) {
                    Log.forest("⏭️ 今天已完成过6秒拼手速，跳过执行");
                } else {
                    // 主动执行打地鼠（今日首次）
                    Log.forest("🎮 开始执行6秒拼手速（今日首次）");
                    checkAndHandleWhackMole();
                    Status.flagToday("forest::whackMole::executed");
                    Log.forest("✅ 6秒拼手速已完成，今天不再执行");
                }
            }
        } catch (Throwable t) {
            Log.error(TAG, "whackMole err:");
            Log.printStackTrace(TAG, t);
        }
    }

    private void checkAndHandleWhackMole() {
        try {
            // 获取当前选择的索引 (0, 1, 或 2)
            int modeIndex = (whackModeName != null) ? whackModeName.getValue() : 0;

            // 如果索引为 0 (关闭)，直接返回
            if (modeIndex == 0) {
                return;
            }

            // 检查执行时间
            int hour = Integer.parseInt(Log.getFormatTime().split(":")[0]);
            if (hour >= earliestwhackMoleTime.getValue()) {
                String whackMoleFlag = "forest::whackMole::executed";
                if (Status.hasFlagToday(whackMoleFlag)) {
                    return;
                }

                // 根据索引匹配模式
                switch (modeIndex) {
                    case 1: // 兼容模式
                        Log.forest("触发任务🎮拼手速:兼容模式");
                        WhackMole.setTotalGames(1);
                        int defaultMoleCount = (whackModeCount != null) ? whackModeCount.getValue() : 15;
                        WhackMole.setMoleCount(defaultMoleCount);
                        WhackMole.start(WhackMole.Mode.COMPATIBLE);
                        break;

                    case 2: // 激进模式
                        Log.forest("触发任务🎮拼手速:激进模式");
                        int configGames = (whackModeGames != null) ? whackModeGames.getValue() : 5;
                        WhackMole.setTotalGames(configGames);
                        WhackMole.start(WhackMole.Mode.AGGRESSIVE);
                        break;
                }
            }
        } catch (Throwable t) {
            Log.printStackTrace(TAG, t);
        }
    }


    public void initAntForestTaskListMap(boolean AutoAntForestVitalityTaskList, boolean AutoAntForestHuntTaskList, boolean AutoMonopolyTaskList, boolean receiveForestTaskAward, boolean ForestHunt, boolean monopolyTasks) {
        try {

            //初始化AntForestVitalityTaskListMap
            AntForestVitalityTaskListMap.load();
            // 1. 定义黑名单（需要添加的任务）和白名单（需要移除的任务）
            Set<String> blackList = new HashSet<>();
            blackList.add("去蚂蚁阿福健康问答");
            blackList.add("邀请1位好友助力");
            blackList.add("三国大冒险过1关征战");
            blackList.add("添加组件及时收能量");
            blackList.add("到店支付得50g能量");
            blackList.add("践行绿色行为");
            blackList.add("连续7天收自己能量");

            // 可继续添加更多黑名单任务

            Set<String> whiteList = new HashSet<>();// 从黑名单中移除该任务
            whiteList.add("逛农场得落叶肥料");
            // 释放旧默认黑名单里的浏览/浇水类任务（可自动完成或按看一眼上报）
            whiteList.add("每日浇水免费拿绿植");
            whiteList.add("去淘宝签到领红包");
            whiteList.add("逛一逛今日头条");
            whiteList.add("去淘宝花花乐领红包");
            whiteList.add("领专属福利红包");
            whiteList.add("逛余额宝领红包");
            whiteList.add("逛一逛趣头条");
            // 可继续添加更多白名单任务
            for (String task : blackList) {
                AntForestVitalityTaskListMap.add(task, "");
            }

            if (receiveForestTaskAward) {
                JSONObject jo = new JSONObject(AntForestRpcCall.queryTaskList());
                if (MessageUtil.checkResultCode(TAG, jo)) {
                    JSONArray forestTasksNew = jo.optJSONArray("forestTasksNew");
                    if (forestTasksNew != null && forestTasksNew.length() != 0) {
                        for (int i = 0; i < forestTasksNew.length(); i++) {
                            JSONObject forestTask = forestTasksNew.getJSONObject(i);
                            JSONArray taskInfoList = forestTask.optJSONArray("taskInfoList");
                            if (taskInfoList != null && taskInfoList.length() != 0) {
                                for (int j = 0; j < taskInfoList.length(); j++) {
                                    JSONObject taskInfo = taskInfoList.getJSONObject(j);
                                    JSONObject taskBaseInfo = taskInfo.getJSONObject("taskBaseInfo");
                                    JSONObject bizInfo = new JSONObject(taskBaseInfo.getString("bizInfo"));
                                    String taskType = taskBaseInfo.getString("taskType");
                                    String taskTitle = bizInfo.optString("taskTitle", taskType);
                                    AntForestVitalityTaskListMap.add(taskTitle, TaskIconUtil.extractIcon(bizInfo));
                                }
                            }
                        }
                    }
                }

                jo = new JSONObject(AntForestRpcCall.listTaskopengreen());
                if (MessageUtil.checkResultCode(TAG, jo)) {
                    // 添加安全的空值判断
                    if (jo.has("taskInfoList")) {
                        JSONArray taskInfoList = jo.optJSONArray("taskInfoList");
                        if (taskInfoList != null && taskInfoList.length() != 0) {
                            for (int j = 0; j < taskInfoList.length(); j++) {
                                JSONObject taskInfo = taskInfoList.getJSONObject(j);
                                JSONObject taskBaseInfo = taskInfo.getJSONObject("taskBaseInfo");
                                JSONObject bizInfo = new JSONObject(taskBaseInfo.getString("bizInfo"));
                                String taskType = taskBaseInfo.getString("taskType");
                                String taskTitle = bizInfo.optString("taskTitle", taskType);
                                AntForestVitalityTaskListMap.add(taskTitle, TaskIconUtil.extractIcon(bizInfo));
                            }
                        }
                    }
                }


                //保存任务到配置文件
                AntForestVitalityTaskListMap.save();
                Log.forest("同步任务🉑森林活力值任务列表");

                //自动按模块初始化设定调整黑名单和白名单
                if (AutoAntForestVitalityTaskList) {
                    // 初始化黑白名单（使用集合统一操作）
                    ConfigV2 config = ConfigV2.INSTANCE;
                    ModelFields AntForestV2 = config.getModelFieldsMap().get("AntForestV2");
                    SelectModelField AntForestVitalityTaskList = (SelectModelField) AntForestV2.get("AntForestVitalityTaskList");
                    if (AntForestVitalityTaskList == null) {
                        return;
                    }

                    // 2. 批量添加黑名单任务（确保存在）
                    Set<String> currentValues = AntForestVitalityTaskList.getValue();//该处直接返回列表地址
                    if (currentValues != null) {
                        for (String task : blackList) {
                            if (!currentValues.contains(task)) {
                                AntForestVitalityTaskList.add(task, 0);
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
                        Log.forest("黑白名单🈲森林活力值任务自动设置: " + AntForestVitalityTaskList.getValue());
                    } else {
                        Log.forest("森林活力值任务黑白名单设置失败");
                        Log.error("森林活力值任务黑白名单设置失败");
                    }
                }
            }

            //初始化AntForestHuntTaskListMap
            AntForestHuntTaskListMap.load();
            // 1. 定义黑名单（需要添加的任务）和白名单（需要移除的任务）
            blackList = new HashSet<>();
            blackList.add("【限时】玩游戏得2次机会");
            blackList.add("去乐园开宝箱得机会");
            // 可继续添加更多黑名单任务

            whiteList = new HashSet<>();// 从黑名单中移除该任务
            whiteList.add("消耗活力值得机会");
            // 可继续添加更多白名单任务
            for (String task : blackList) {
                AntForestHuntTaskListMap.add(task, "");
            }

            if (ForestHunt) {
                JSONObject resData = new JSONObject(AntForestRpcCall.enterDrawActivityopengreen("", "ANTFOREST_NORMAL_DRAW", "task_entry"));
                if (MessageUtil.checkSuccess(TAG, resData)) {
                    JSONArray drawSceneGroups = resData.getJSONArray("drawSceneGroups");
                    for (int i = 0; i < drawSceneGroups.length(); i++) {
                        JSONObject drawScene = drawSceneGroups.getJSONObject(i);
                        JSONObject drawActivity = drawScene.getJSONObject("drawActivity");
                        String sceneCode = drawActivity.getString("sceneCode");
                        JSONObject listTaskopengreen = new JSONObject(AntForestRpcCall.listTaskopengreen(sceneCode + "_TASK", "task_entry"));
                        if (MessageUtil.checkSuccess(TAG, listTaskopengreen)) {
                            JSONArray taskList = listTaskopengreen.getJSONArray("taskInfoList");
                            for (int j = 0; j < taskList.length(); j++) {
                                JSONObject taskInfo = taskList.getJSONObject(j);
                                JSONObject taskBaseInfo = taskInfo.getJSONObject("taskBaseInfo");
                                JSONObject bizInfo = new JSONObject(taskBaseInfo.getString("bizInfo"));
                                String taskName = bizInfo.getString("title");
                                AntForestHuntTaskListMap.add(taskName, TaskIconUtil.extractIcon(bizInfo));
                            }
                        }
                    }
                }
                AntForestHuntTaskListMap.save();
                Log.forest("同步任务🉑森林抽抽乐任务列表");
                //自动按模块初始化设定调整黑名单和白名单
                if (AutoAntForestHuntTaskList) {
                    // 初始化黑白名单（使用集合统一操作）
                    ConfigV2 config = ConfigV2.INSTANCE;
                    ModelFields AntForestV2 = config.getModelFieldsMap().get("AntForestV2");
                    SelectModelField AntForestHuntTaskList = (SelectModelField) AntForestV2.get("AntForestHuntTaskList");
                    if (AntForestHuntTaskList == null) {
                        return;
                    }

                    // 2. 批量添加黑名单任务（确保存在）
                    Set<String> currentValues = AntForestHuntTaskList.getValue();//该处直接返回列表地址
                    if (currentValues != null) {
                        for (String task : blackList) {
                            if (!currentValues.contains(task)) {
                                AntForestHuntTaskList.add(task, 0);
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
                        Log.forest("黑白名单🈲森林抽抽乐任务自动设置: " + AntForestHuntTaskList.getValue());
                    } else {
                        Log.forest("森林抽抽乐任务黑白名单设置失败");
                        Log.error("森林抽抽乐任务黑白名单设置失败");
                    }
                }


                //初始化MonopolyTaskListMap
                MonopolyTaskListMap.load();
                // 1. 定义黑名单（需要添加的任务）和白名单（需要移除的任务）
                blackList = new HashSet<>();
                blackList.add("添加森林桌面组件");
                // 可继续添加更多黑名单任务

                whiteList = new HashSet<>();// 从黑名单中移除该任务
                // 可继续添加更多白名单任务
                for (String task : blackList) {
                    MonopolyTaskListMap.add(task, "");
                }

                if (monopolyTasks) {
                    JSONObject jo = monopolyResponse(AntForestRpcCall.listMonopolyTasks(MONOPOLY_REGION_HSDWY, MONOPOLY_TASK_SCENE_HSDWY));
                    if (MessageUtil.checkSuccess(TAG, jo)) {
                        JSONArray taskInfoList = jo.optJSONArray("taskInfoList");
                        if (taskInfoList != null) {
                            for (int i = 0; i < taskInfoList.length(); i++) {
                                JSONObject task = taskInfoList.optJSONObject(i);
                                JSONObject taskBaseInfo = task.getJSONObject("taskBaseInfo");
                                JSONObject bizInfo = new JSONObject(taskBaseInfo.getString("bizInfo"));
                                String taskTitle = bizInfo.getString("taskTitle");
                                MonopolyTaskListMap.add(taskTitle, TaskIconUtil.extractIcon(bizInfo));
                            }
                        }
                    }
                    MonopolyTaskListMap.save();
                    Log.forest("同步任务🉑森林保护地任务列表");
                    //自动按模块初始化设定调整黑名单和白名单
                    if (AutoMonopolyTaskList) {
                        // 初始化黑白名单（使用集合统一操作）
                        ConfigV2 config = ConfigV2.INSTANCE;
                        ModelFields AntForestV2 = config.getModelFieldsMap().get("AntForestV2");
                        SelectModelField MonopolyTaskList = (SelectModelField) AntForestV2.get("MonopolyTaskList");
                        if (MonopolyTaskList == null) {
                            return;
                        }

                        // 2. 批量添加黑名单任务（确保存在）
                        Set<String> currentValues = MonopolyTaskList.getValue();//该处直接返回列表地址
                        if (currentValues != null) {
                            for (String task : blackList) {
                                if (!currentValues.contains(task)) {
                                    MonopolyTaskList.add(task, 0);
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
                            Log.forest("黑白名单🈲森林保护地任务自动设置: " + MonopolyTaskList.getValue());
                        } else {
                            Log.forest("森林保护地任务黑白名单设置失败");
                            Log.error("森林保护地任务黑白名单设置失败");
                        }
                    }
                }
            }
        } catch (Throwable t) {
            Log.error(TAG, "initAntForestTaskListMap err:");
            Log.printStackTrace(TAG, t);
        }
    }

    /* 森林集市 */
    private static void greenLife() {
        sendEnergyByAction("GREEN_LIFE");
        retrieveCurrentActivity();
    }

    // 绿色租赁
    private static void greenRent() {
        try {
            JSONObject jo = new JSONObject(AntForestRpcCall.checkUserSecondSceneChance());
            if (!MessageUtil.checkSuccess(TAG, jo)) {
                return;
            }
            TimeUtil.sleep(200);
            jo = new JSONObject(AntForestRpcCall.generateEnergy());
            // 服务端偶发SYSTEM_ERROR(系统异常)属临时性失败，跳过本轮，不打错误日志
            if (!jo.optBoolean("success") && "SYSTEM_ERROR".equals(jo.optString("errorCode"))) {
                return;
            }
            if (!MessageUtil.checkSuccess(TAG, jo)) {
                return;
            }

            JSONObject resultObject = jo.getJSONObject("resultObject");
            JSONObject energyGenerated = resultObject.getJSONObject("energyGenerated");
            int zulinshangpinliulan = energyGenerated.getInt("zulinshangpinliulan");
            Log.forest("绿色租赁🛍️完成[线上逛街]#产生[" + zulinshangpinliulan + "g能量]");
            Toast.show("绿色租赁🛍️完成[线上逛街]#产生[" + zulinshangpinliulan + "g能量]");
        } catch (Throwable t) {
            Log.error(TAG, "greenRent err:");
            Log.printStackTrace(TAG, t);
        }
    }

    private static void retrieveCurrentActivity() {
        try {
            JSONObject jo = new JSONObject(GreenLifeRpcCall.retrieveCurrentActivity());
            if (!MessageUtil.checkSuccess(TAG, jo)) {
                return;
            }

            jo = jo.getJSONObject("data");
            if (!jo.has("currentActivity")) {
                return;
            }
            JSONObject currentActivity = jo.getJSONObject("currentActivity");
            int numberOfDaysCompleted = currentActivity.getInt("numberOfDaysCompleted") + 1;
            JSONObject currentTask = jo.getJSONObject("currentTask");
            if (currentTask.getBoolean("checkInCompleted")) {
                return;
            }
            String taskTemplateId = currentTask.getString("taskTemplateId");
            jo = new JSONObject(GreenLifeRpcCall.finishCurrentTask(taskTemplateId));
            if (!MessageUtil.checkSuccess(TAG, jo)) {
                return;
            }
            jo = jo.getJSONObject("data");
            JSONArray ja = jo.getJSONArray("prizes");
            StringBuilder award = new StringBuilder();
            for (int i = 0; i < ja.length(); i++) {
                jo = ja.getJSONObject(i);
                if (i > 0) {
                    award.append(";");
                }
                award.append(jo.getString("name"));
            }
            if (award.length() > 0) {
                award = new StringBuilder("#获得[" + award + "]");
            }
            Log.forest("森林集市🛍️打卡[坚持" + numberOfDaysCompleted + "天]" + award);
        } catch (Throwable t) {
            Log.error(TAG, "retrieveCurrentActivity err:");
            Log.printStackTrace(TAG, t);
        }
    }

    private static void sendEnergyByAction(String sourceType) {
        try {
            JSONObject jo = new JSONObject(GreenLifeRpcCall.consultForSendEnergyByAction(sourceType));
            if (!MessageUtil.checkSuccess(TAG, jo)) {
                return;
            }
            JSONObject data = jo.getJSONObject("data");
            if (data.optBoolean("canSendEnergy", false)) {
                jo = new JSONObject(GreenLifeRpcCall.sendEnergyByAction(sourceType));
                if (MessageUtil.checkSuccess(TAG, jo)) {
                    data = jo.getJSONObject("data");
                    if (data.optBoolean("canSendEnergy", false)) {
                        int receivedEnergyAmount = data.getInt("receivedEnergyAmount");
                        Log.forest("森林集市🛍️完成[线上逛街]#产生[" + receivedEnergyAmount + "g能量]");
                        Toast.show("森林集市🛍️完成[线上逛街]#产生[" + receivedEnergyAmount + "g能量]");
                    }
                }
            }
        } catch (Throwable t) {
            Log.error(TAG, "sendEnergyByAction err:");
            Log.printStackTrace(TAG, t);
        }
    }

    private void popupTask() {
        try {
            JSONObject resData = new JSONObject(AntForestRpcCall.popupTask());
            if (!MessageUtil.checkResultCode(TAG, resData)) {
                return;
            }
            JSONArray forestSignVOList = resData.optJSONArray("forestSignVOList");
            if (forestSignVOList != null) {
                for (int i = 0; i < forestSignVOList.length(); i++) {
                    JSONObject forestSignVO = forestSignVOList.getJSONObject(i);
                    String signId = forestSignVO.getString("signId");
                    String currentSignKey = forestSignVO.getString("currentSignKey");
                    JSONArray signRecords = forestSignVO.getJSONArray("signRecords");
                    for (int j = 0; j < signRecords.length(); j++) {
                        JSONObject signRecord = signRecords.getJSONObject(j);
                        String signKey = signRecord.getString("signKey");
                        if (signKey.equals(currentSignKey)) {
                            if (!signRecord.getBoolean("signed")) {
                                JSONObject resData2 = new JSONObject(AntForestRpcCall.antiepSign(signId, "ANTFOREST_ENERGY_SIGN", UserIdMap.getCurrentUid()));
                                if (MessageUtil.checkSuccess(TAG, resData2)) {
                                    int awardCount = signRecord.getInt("awardCount");
                                    Log.forest("过期能量💊[" + awardCount + "g]");
                                    Statistics.addData(Statistics.DataType.COLLECTED, awardCount);
                                }
                            }
                            break;
                        }
                    }
                }
            }
        } catch (Throwable t) {
            Log.error(TAG, "popupTask err:");
            Log.printStackTrace(TAG, t);
        }
    }

    private void waterFriendEnergy() {
        waterFriendEnergy(false);
    }

    /**
     * 浇水执行开始时间判断（v21199）：
     * 留空=全天可浇；填一个时间如 8:30=过了该点才开始浇（之后全天放行）。
     * 中文冒号 8：30、只写小时 8、前后空格都兼容；填得看不懂=按全天可浇处理，不崩。
     */
    private boolean isWaterTimeAllowed() {
        String raw = waterFriendTime.getValue();
        if (raw == null) {
            return true;
        }
        String text = raw.trim();
        if (text.isEmpty()) {
            return true;
        }
        Integer startMinute = parseClockMinutes(text);
        if (startMinute == null) {
            Log.forest("好友浇水🚿执行开始时间看不懂[" + text + "]，按全天可浇处理");
            return true;
        }
        Calendar c = Calendar.getInstance();
        int nowMinute = c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE);
        return nowMinute >= startMinute;
    }

    /** 解析 8:30 / 8（按 8:00）/ 8：30 / 0800(=8:00) / 2330(=23:30) 为当天分钟数；非法返回 null。 */
    private Integer parseClockMinutes(String text) {
        try {
            String cleaned = text.replace('：', ':').replace('∶', ':').trim();
            // 4位纯数字：前两位小时、后两位分钟（0800=8:00，2330=23:30）
            if (cleaned.matches("\\d{4}")) {
                int hour = Integer.parseInt(cleaned.substring(0, 2));
                int minute = Integer.parseInt(cleaned.substring(2, 4));
                if (hour > 23 || minute > 59) {
                    return null;
                }
                return hour * 60 + minute;
            }
            String[] parts = cleaned.split(":");
            if (parts.length == 1) {
                int hour = Integer.parseInt(parts[0].trim());
                if (hour < 0 || hour > 23) {
                    return null;
                }
                return hour * 60;
            }
            if (parts.length != 2) {
                return null;
            }
            int hour = Integer.parseInt(parts[0].trim());
            int minute = Integer.parseInt(parts[1].trim());
            if (hour < 0 || hour > 23 || minute < 0 || minute > 59) {
                return null;
            }
            return hour * 60 + minute;
        } catch (Throwable t) {
            return null;
        }
    }

    /**
     * @param probeOnce true 时只给第一个「有次数可浇」的好友浇水，浇完即返回（试探用）
     */
    private void waterFriendEnergy(boolean probeOnce) {
        String taskUid = UserIdMap.getCurrentUid();
        int waterEnergy = WaterFriendType.waterEnergy[waterFriendType.getValue()];
        if (waterEnergy == 0) {
            return;
        }
        if (isForestRestricted()) {
            recordRestrictSkip("water", "好友浇水");
            return;
        }
        // v21199：执行开始时间限制只拦正常浇水，受限试探(probeOnce=true)不受时间限制
        if (!probeOnce && !isWaterTimeAllowed()) {
            Log.forest("好友浇水🚿未到执行开始时间[" + waterFriendTime.getValue() + "]，本轮跳过浇水");
            return;
        }
        Map<String, Integer> friendMap = waterFriendList.getValue();
        for (Map.Entry<String, Integer> friendEntry : friendMap.entrySet()) {
            String uid = friendEntry.getKey();
            if (selfId.equals(uid)) {
                continue;
            }
            Integer waterCount = friendEntry.getValue();
            if (waterCount == null || waterCount <= 0) {
                continue;
            }
            if (waterCount > 3) {
                waterCount = 3;
            }
            if (Status.canWaterFriendToday(uid, waterCount)) {
                try {
                    JSONObject jo = new JSONObject(AntForestRpcCall.queryFriendHomePage(uid));
                    TimeUtil.sleep(100);
                    if (MessageUtil.checkResultCode(TAG, jo)) {
                        String bizNo = jo.getString("bizNo");
                        KVNode<Integer, Boolean> waterCountKVNode = returnFriendWater(uid, bizNo, waterCount, waterEnergy, probeOnce);
                        waterCount = waterCountKVNode.getKey();
                        if (waterCount > 0) {
                            Status.waterFriendToday(uid, waterCount, taskUid);
                        }
                        if (probeOnce) {
                            return;
                        }
                        if (!waterCountKVNode.getValue()) {
                            break;
                        }
                    } else {
                        // 查询好友森林页失败也识别账号限制，受限后不再继续浇水
                        checkForestRestrict(jo.optString("resultDesc"));
                        if (isForestRestricted()) {
                            break;
                        }
                    }
                } catch (Throwable t) {
                    Log.error(TAG, "waterFriendEnergy err:");
                    Log.printStackTrace(TAG, t);
                }
            }
        }
    }

    private KVNode<Integer, Boolean> returnFriendWater(String userId, String bizNo, int count, int waterEnergy) {
        return returnFriendWater(userId, bizNo, count, waterEnergy, false);
    }

    /**
     * @param probeOnce true 时只浇 1 次（试探只做一次动作、出结果即停）
     */
    private KVNode<Integer, Boolean> returnFriendWater(String userId, String bizNo, int count, int waterEnergy, boolean probeOnce) {
        if (bizNo == null || bizNo.isEmpty()) {
            return new KVNode<>(0, true);
        }
        if (isForestRestricted()) {
            // 账号受限：停止继续浇水，避免连续无效请求
            return new KVNode<>(0, false);
        }
        int wateredTimes = 0;
        boolean isContinue = true;
        try {
            String s;
            JSONObject jo;
            int energyId = getEnergyId(waterEnergy);
            int waterLimit = probeOnce ? 1 : count;
            label:
            for (int waterCount = 1; waterCount <= waterLimit; waterCount++) {
                s = AntForestRpcCall.transferEnergy(userId, bizNo, energyId, waterFriendEnergySendChat.getValue() ? "Y" : "N");
                TimeUtil.sleep(1500);
                jo = new JSONObject(s);

                // 服务端异常响应可能没有 resultCode（如 {"error":1004}），用 opt 读取避免崩溃
                String resultCode = jo.optString("resultCode", "");
                if (resultCode.isEmpty()) {
                    Log.forest("好友浇水🚿响应异常: " + (jo.optString("error", "无错误码")) + " " + jo.optString("resultDesc", ""));
                    Log.i(TAG, "好友浇水响应: " + jo);
                    break label;
                }
                switch (resultCode) {
                    case "SUCCESS":
                        //记录浇水次数
                        Status.wateringFriendToday(userId);
                        FriendWatch.waterFriendWatch(userId, false);
                        // 先把统计记全（次数+克数），再读用于显示的「剩余能量」：
                        // 服务器回应缺 userBaseInfo 时读取会抛异常，不能让它把统计吞掉
                        Statistics.addData(Statistics.DataType.WATERINGCOUNT, 1);
                        wateredTimes++;
                        Statistics.addData(Statistics.DataType.WATERED, waterEnergy);
                        // 浇水成功立刻落盘，避免中途重启/强切丢失当天统计
                        try {
                            Statistics.save();
                        } catch (Throwable t) {
                            Log.printStackTrace(t);
                        }
                        // 浇水成功 = 受限已解除（试探成功）
                        TaskCommon.clearForestRestrict();
                        JSONObject baseInfo = jo.optJSONObject("userBaseInfo");
                        int currentEnergy = baseInfo == null ? -1 : baseInfo.optInt("currentEnergy", -1);
                        String energyText = currentEnergy < 0 ? "未知" : currentEnergy + "g";
                        Log.forest("好友浇水🚿给[" + UserIdMap.getShowName(userId) + "]浇" + waterEnergy + "g#剩余能量[" + energyText + "]#[" + UserIdMap.getShowName(UserIdMap.getCurrentUid()) + "]");
                        Toast.show("好友浇水🚿给[" + UserIdMap.getShowName(userId) + "]浇" + waterEnergy + "g");
                        break;
                    case "WATERING_TIMES_LIMIT":
                        Log.forest("好友浇水🚿今日给[" + UserIdMap.getMaskName(userId) + "]浇水已达上限");
                        // 2026-12-11：学 love，不再补统计。补记会随着反复执行不断虚增（实测一天只真浇 3 次，统计能到 9 次）
                        wateredTimes = 3;
                        break label;
                    case "WATERING_USER_LIMIT":
                        Log.forest("好友浇水🚿给[" + UserIdMap.getMaskName(userId) + "]浇水，" + jo.optString("resultDesc", ""));
                        wateredTimes = 3;
                        break label;
                    default:
                        Log.forest("好友浇水🚿" + jo.optString("resultDesc", ""));
                        Log.i(jo.toString());
                        checkForestRestrict(jo.optString("resultDesc"));
                        if (isForestRestricted()) {
                            // 账号被限制（请X天后再试）：本次以及后续好友都不再尝试浇水
                            isContinue = false;
                            break label;
                        }
                        break;
                }
            }
        } catch (Throwable t) {
            Log.error(TAG, "returnFriendWater err:");
            Log.printStackTrace(TAG, t);
        }
        return new KVNode<>(wateredTimes, isContinue);
    }

    private int getEnergyId(int waterEnergy) {
        if (waterEnergy <= 0) {
            return 0;
        }
        if (waterEnergy >= 66) {
            return 42;
        }
        if (waterEnergy >= 33) {
            return 41;
        }
        if (waterEnergy >= 18) {
            return 40;
        }
        return 39;
    }

    private void doubleWaterFriendEnergy() {
        String taskUid = UserIdMap.getCurrentUid();
        int waterEnergy = WaterFriendType.waterEnergy[waterFriendType.getValue()];
        if (waterEnergy == 0) {
            return;
        }
        boolean reSet = true;
        Map<String, Integer> friendMap = waterFriendList.getValue();
        for (Map.Entry<String, Integer> friendEntry : friendMap.entrySet()) {
            String uid = friendEntry.getKey();
            if (selfId.equals(uid)) {
                continue;
            }
            Integer waterCount = friendEntry.getValue();
            if (waterCount == null || waterCount <= 0) {
                continue;
            }
            if (Status.canWaterFriendToday(uid, 3)) {
                reSet = false;
            }
        }
        if (reSet) {
            for (Map.Entry<String, Integer> friendEntry : friendMap.entrySet()) {
                String uid = friendEntry.getKey();
                if (selfId.equals(uid)) {
                    continue;
                }
                Integer waterCount = friendEntry.getValue();
                if (waterCount == null || waterCount <= 0) {
                    continue;
                }
                //重置浇水次数
                Status.waterFriendToday(uid, 0, taskUid);
            }
            Log.forest("好友浇水🚿今日给好友浇水状态已重置！");
            Status.flagToday("Forest::doubleWaterFriendEnergy");
        }
    }

    private void forestExtensions() {
        try {
            ExtensionsHandle.handleAlphaRequest("antForest", "extensions", usingProps);
        } catch (Throwable t) {
            Log.error(TAG, "forestExtensions err:");
            Log.printStackTrace(TAG, t);
        }
    }

    // skuId, sku（秒杀预热会在子任务线程里刷新，与主流程读写并发，用并发映射）
    Map<String, JSONObject> skuInfo = new ConcurrentHashMap<>();

    /** 活力值商店分类：官方按这 5 个 labelType 分别拉取，少查一个列表就不全 */
    private static final String[] VITALITY_LABEL_TYPES = {"", "SC_ASSETS", "SKIN", "JEWELRY", "OTHER"};

    // ===== 活力值 12 点秒杀：包内访问器（ForestVitalitySecKill 用） =====
    BooleanModelField getVitalitySecKill() {
        return vitalitySecKill;
    }

    SelectModelField getVitality_SecKillList() {
        return vitality_SecKillList;
    }

    Map<String, JSONObject> getSkuInfoMap() {
        return skuInfo;
    }

    /** 秒杀预热：强制把 5 类商品清单刷新进 skuInfo（保留旧条目，失败不影响旧缓存）。 */
    boolean refreshSkuInfoForSecKill() {
        try {
            int before = skuInfo.size();
            getAllSkuInfo();
            return skuInfo.size() > before || !skuInfo.isEmpty();
        } catch (Throwable th) {
            Log.error(TAG, "refreshSkuInfoForSecKill err:");
            Log.printStackTrace(TAG, th);
            return false;
        }
    }

    private void vitalityExchangeBenefit() {
        try {
            getAllSkuInfo();
            Map<String, Integer> exchangeList = vitality_ExchangeBenefitList.getValue();
            for (Map.Entry<String, Integer> entry : exchangeList.entrySet()) {
                String skuId = entry.getKey();
                Integer count = entry.getValue();
                if (count == null || count < 0) {
                    continue;
                }
                while (Status.canVitalityExchangeBenefitToday(skuId, count) && exchangeBenefit(skuId)) {
                    TimeUtil.sleep(3000);
                }
            }
        } catch (Throwable t) {
            Log.error(TAG, "vitalityExchangeBenefit err:");
            Log.printStackTrace(TAG, t);
        }
    }

    private void vantiepSign() {
        try {
            JSONObject jo = new JSONObject(AntForestRpcCall.queryTaskList());
            if (!MessageUtil.checkResultCode(TAG, jo)) {
                return;
            }
            JSONArray forestSignVOList = jo.getJSONArray("forestSignVOList");
            JSONObject forestSignVO = forestSignVOList.getJSONObject(0);
            String currentSignKey = forestSignVO.getString("currentSignKey"); // 当前签到的 key
            String signId = forestSignVO.getString("signId"); // 签到ID
            String sceneCode = forestSignVO.getString("sceneCode"); // 场景代码
            JSONArray signRecords = forestSignVO.getJSONArray("signRecords"); // 签到记录
            for (int i = 0; i < signRecords.length(); i++) { // 遍历签到记录
                JSONObject signRecord = signRecords.getJSONObject(i);
                String signKey = signRecord.getString("signKey");
                int awardCount = signRecord.getInt("awardCount");
                if (signKey.equals(currentSignKey) && !signRecord.getBoolean("signed")) {
                    JSONObject joSign = new JSONObject(AntForestRpcCall.antiepSign(signId, UserIdMap.getCurrentUid(), sceneCode));
                    TimeUtil.sleep(300); // 等待300毫秒
                    if (MessageUtil.checkSuccess(TAG + "森林签到失败:", joSign)) {
                        int continuousCount = joSign.getInt("continuousCount");
                        Log.forest("森林签到📆拯救第" + continuousCount + "天#复活[" + awardCount + "g能量]#[" + UserIdMap.getShowName(UserIdMap.getCurrentUid()) + "]");
                        Statistics.addData(Statistics.DataType.COLLECTED, awardCount);
                    }
                    break;
                }
            }
        } catch (Throwable t) {
            Log.error(TAG, "vitalitySign err:");
            Log.printStackTrace(TAG, t);
        }
    }

    private void queryCommonSign() {
        try {
            JSONObject jo = new JSONObject(AntForestRpcCall.queryCommonSign("ANTFOREST_GIFT7TH_SIGN_202506"));
            if (!MessageUtil.checkResultCode(TAG, jo)) {
                return;
            }
            if (!jo.has("forestSignVO")) {
                if (!Status.hasFlagToday("forest::CommonSign")) {
                    Status.flagToday("forest::CommonSign");
                    Log.forest("森林签到📆尚未检测到[森林7日签到数据]若出现数据立马为大人领取");
                }
                return;
            }
            JSONObject forestSignVO = jo.getJSONObject("forestSignVO");
            String currentSignKey = forestSignVO.getString("currentSignKey"); // 当前签到的 key
            String signId = forestSignVO.getString("signId"); // 签到ID
            String sceneCode = forestSignVO.getString("sceneCode"); // 场景代码
            JSONArray signRecords = forestSignVO.getJSONArray("signRecords"); // 签到记录
            for (int i = 0; i < signRecords.length(); i++) { // 遍历签到记录
                JSONObject signRecord = signRecords.getJSONObject(i);
                String signKey = signRecord.getString("signKey");
                int awardCount = signRecord.getInt("awardCount");
                String awardType = signRecord.getString("awardType");
                JSONObject extInfo = signRecord.getJSONObject("extInfo");
                String awardName = extInfo.getString("awardName");
                if (signKey.equals(currentSignKey) && !signRecord.getBoolean("signed")) {
                    JSONObject joSign = new JSONObject(AntForestRpcCall.antiepSign(signId, UserIdMap.getCurrentUid(), sceneCode));
                    TimeUtil.sleep(300); // 等待300毫秒
                    if (MessageUtil.checkSuccess(TAG + "森林7日签到:", joSign)) {
                        int continuousCount = joSign.getInt("continuousCount");
                        Log.forest("森林签到📆第" + continuousCount + "天#7日签到[" + awardName + "*" + awardCount + "]#[" + UserIdMap.getShowName(UserIdMap.getCurrentUid()) + "]");
                        if (awardType.equals("ENERGY")) {
                            Statistics.addData(Statistics.DataType.COLLECTED, awardCount);
                        }
                    }
                    break;
                }
            }
        } catch (Throwable t) {
            Log.error(TAG, "vitalitySign err:");
            Log.printStackTrace(TAG, t);
        }
    }

    private void vitalitySign() {
        try {
            JSONObject jo = new JSONObject(AntForestRpcCall.vitalitySign());
            TimeUtil.sleep(300);
            if (MessageUtil.checkResultCode(TAG, jo)) {
                int continuousCount = jo.getInt("continuousCount");
                int signAwardCount = jo.getInt("signAwardCount");
                Log.forest("森林任务📆签到[" + continuousCount + "天]奖励[" + signAwardCount + "活力值]");
            }
        } catch (Throwable t) {
            Log.error(TAG, "vitalitySign err:");
            Log.printStackTrace(TAG, t);
        }
    }

    private void queryTaskList() {
        queryTaskList("DNHZ_SL_college", "DAXUESHENG_SJK");
        queryTaskList("DXS_BHZ", "NENGLIANGZHAO_20230807");
        queryTaskList("DXS_JSQ", "JIASUQI_20230808");
        try {
            Set<String> forestDelegatedKeys = new LinkedHashSet<>();
            JSONObject jo = new JSONObject(AntForestRpcCall.queryTaskList());
            if (MessageUtil.checkResultCode(TAG, jo)) {
                JSONArray forestTasksNew = jo.optJSONArray("forestTasksNew");
                if (forestTasksNew != null) {
                    for (int i = 0; i < forestTasksNew.length(); i++) {
                        JSONObject forestTask = forestTasksNew.optJSONObject(i);
                        if (forestTask == null) {
                            continue;
                        }
                        JSONArray taskInfoList = forestTask.optJSONArray("taskInfoList");
                        if (taskInfoList == null) {
                            continue;
                        }
                        doForsetTaskList(taskInfoList, forestDelegatedKeys);
                    }
                }
            }
            //游戏/第三方跳转任务服务端异步落账，重拉列表给本轮执行过的任务补领奖
            if (!forestDelegatedKeys.isEmpty()) {
                TaskAlternative.pollDelegatedRewards(this::fetchForestTaskInfosForPoll, this::forestTaskKeyOf,
                        this::claimForestTaskForPoll, forestDelegatedKeys, 3, 1500);
            }
            Set<String> vitalityDelegatedKeys = new LinkedHashSet<>();
            jo = new JSONObject(AntForestRpcCall.listTaskopengreen());
            if (!MessageUtil.checkResultCode(TAG, jo)) {
                return;
            }
            // 添加安全的空值判断
            if (!jo.has("taskInfoList")) {
                return;
            }
            JSONArray taskInfoList = jo.optJSONArray("taskInfoList");
            if (taskInfoList == null || taskInfoList.length() == 0) {
                return;
            }
            doForsetTaskList(taskInfoList, vitalityDelegatedKeys);
            if (!vitalityDelegatedKeys.isEmpty()) {
                TaskAlternative.pollDelegatedRewards(this::fetchVitalityTaskInfosForPoll, this::forestTaskKeyOf,
                        this::claimForestTaskForPoll, vitalityDelegatedKeys, 3, 1500);
            }
        } catch (Throwable t) {
            Log.error(TAG, "queryTaskList err:");
            Log.printStackTrace(TAG, t);
        }
    }

    /**
     * 单轮处理任务列表：先领奖、再处理游戏任务、跳过黑名单、完成剩余任务并领奖。
     * 不再通过返回值触发整表重拉，本轮未完成的任务留到下一轮。
     */
    private void doForsetTaskList(JSONArray taskInfoList, Set<String> delegatedKeys) {
        try {
            if (taskInfoList == null || taskInfoList.length() == 0) {
                return;
            }
            for (int j = 0; j < taskInfoList.length(); j++) {
                JSONObject taskInfo = taskInfoList.getJSONObject(j);
                JSONObject taskBaseInfo = taskInfo.getJSONObject("taskBaseInfo");
                JSONObject bizInfo = new JSONObject(taskBaseInfo.getString("bizInfo"));
                String taskType = taskBaseInfo.getString("taskType");
                String taskTitle = bizInfo.optString("taskTitle", taskType);
                String sceneCode = taskBaseInfo.getString("sceneCode");
                String taskStatus = taskBaseInfo.getString("taskStatus");
                int rightsTimes = taskInfo.optInt("rightsTimes", 0);
                int rightsTimesLimit = taskInfo.optInt("rightsTimesLimit", 0);
                //第1步：可领奖任务优先领奖
                if (TaskStatus.FINISHED.name().equals(taskStatus)) {
                    receiveTaskAward(sceneCode, taskType, taskTitle);
                    //还有剩余档位时继续往下推进，做到一次进入推满
                    if (rightsTimesLimit <= rightsTimes) {
                        continue;
                    }
                } else if (!TaskStatus.TODO.name().equals(taskStatus)) {
                    continue;
                }
                {
                    //第2步：黑名单任务跳过（游戏/跳转第三方任务由 TaskAlternative 执行一次后跳过）
                    if (AntForestVitalityTaskList.getValue().contains(taskTitle)) {
                        if (TaskAlternative.handleGameTask(new TaskAlternative.GameTask("AntForestVitalityTaskList",
                                taskTitle, bizInfo.optString("desc", bizInfo.optString("taskDesc")),
                                bizInfo.optString("targetUrl"), taskStatus)
                                .bizKey(taskType)
                                .rights(rightsTimes, rightsTimesLimit)
                                .taskRemain(Math.max(0, taskBaseInfo.optInt("taskRequire", 0) - taskBaseInfo.optInt("taskProgress", 0)))
                                .taskPlayType(taskBaseInfo.optString("taskPlayType", taskBaseInfo.optString("taskProdPlayType")))
                                .taskMode(taskBaseInfo.optString("taskMode"))
                                .taskSceneCode(sceneCode)
                                .scene(sceneCode, "ANTFOREST")
                                .version(AntForestRpcCall.VERSION))) {
                            delegatedKeys.add(taskType);
                        }
                        continue;
                    }

                    if ("TEST_LEAF_TASK".equals(taskType)) {
                        JSONArray childTaskTypeList = taskInfo.optJSONArray("childTaskTypeList");
                        if (childTaskTypeList != null && childTaskTypeList.length() > 0) {
                            doChildTask(childTaskTypeList, taskTitle);
                            continue;
                        }
                    }

                    if ("DAKA_GROUP".equals(taskType)) {
                        JSONArray childTaskTypeList = taskInfo.optJSONArray("childTaskTypeList");
                        if (childTaskTypeList != null && childTaskTypeList.length() > 0) {
                            doChildTask(childTaskTypeList, taskTitle);
                            continue;
                        }
                    }

                    //有剩余档位时循环推满
                    int timesToDo = TaskAlternative.rightsTimesToDo(rightsTimes, rightsTimesLimit);
                    for (int cnt = 0; cnt < timesToDo; cnt++) {
                        if (!finishTask(sceneCode, taskType, taskTitle, bizInfo.optString("taskDesc", ""),
                                TaskAlternative.rightsProgressText(rightsTimes, rightsTimesLimit, cnt))) {
                            break;
                        }
                        //本轮完成成功后立即领奖
                        receiveTaskAward(sceneCode, taskType, taskTitle);
                    }
                }
            }
            //可能是触发限时挑战奖励的
            AntForestRpcCall.batchQueryAndTouchopengreen();
        } catch (Throwable t) {
            Log.error(TAG, "doForsetTaskList err:");
            Log.printStackTrace(TAG, t);
        }
    }

    /** 行为发出后等列表确认：行为类任务的完成要以任务列表为准，行为生效有延迟 */
    private boolean probeVitalityDone(String sceneCode, String taskType) {
        return probeVitalityDone(sceneCode, taskType, true);
    }

    private boolean probeVitalityDone(String sceneCode, String taskType, boolean logRetry) {
        for (int round = 0; round < 3; round++) {
            TimeUtil.sleep(3000L);
            try {
                JSONObject jo = new JSONObject(AntForestRpcCall.listTaskopengreen());
                if (!MessageUtil.checkResultCode(TAG, jo)) {
                    continue;
                }
                JSONArray list = jo.optJSONArray("taskInfoList");
                if (list == null) {
                    continue;
                }
                for (int i = 0; i < list.length(); i++) {
                    JSONObject taskInfo = list.optJSONObject(i);
                    JSONObject taskBaseInfo = taskInfo == null ? null : taskInfo.optJSONObject("taskBaseInfo");
                    if (taskBaseInfo == null
                            || !sceneCode.equals(taskBaseInfo.optString("sceneCode"))
                            || !taskType.equals(taskBaseInfo.optString("taskType"))) {
                        continue;
                    }
                    String status = taskBaseInfo.optString("taskStatus");
                    if (TaskStatus.FINISHED.name().equals(status) || TaskStatus.RECEIVED.name().equals(status)) {
                        return true;
                    }
                }
            } catch (Throwable t) {
                Log.printStackTrace(TAG, t);
            }
        }
        if (logRetry) {
            Log.forest("森林任务⏳[" + taskType + "]#行为已发但列表未确认，下次运行重试");
        }
        return false;
    }

    /* 回查用：重拉森林活力值任务（queryTaskList 各分组拍平为 taskInfo 数组） */
    private JSONArray fetchForestTaskInfosForPoll() {
        try {
            JSONObject jo = new JSONObject(AntForestRpcCall.queryTaskList());
            if (!MessageUtil.checkResultCode(TAG, jo)) {
                return null;
            }
            JSONArray result = new JSONArray();
            JSONArray forestTasksNew = jo.optJSONArray("forestTasksNew");
            if (forestTasksNew == null) {
                return result;
            }
            for (int i = 0; i < forestTasksNew.length(); i++) {
                JSONObject forestTask = forestTasksNew.optJSONObject(i);
                JSONArray taskInfoList = forestTask == null ? null : forestTask.optJSONArray("taskInfoList");
                if (taskInfoList == null) {
                    continue;
                }
                for (int j = 0; j < taskInfoList.length(); j++) {
                    JSONObject taskInfo = taskInfoList.optJSONObject(j);
                    if (taskInfo != null) {
                        result.put(taskInfo);
                    }
                }
            }
            return result;
        } catch (Throwable t) {
            Log.error(TAG, "fetchForestTaskInfosForPoll err:");
            Log.printStackTrace(TAG, t);
            return null;
        }
    }

    /* 回查用：重拉森林活力值任务（listTaskopengreen 接口） */
    private JSONArray fetchVitalityTaskInfosForPoll() {
        try {
            JSONObject jo = new JSONObject(AntForestRpcCall.listTaskopengreen());
            if (!MessageUtil.checkResultCode(TAG, jo)) {
                return null;
            }
            return jo.optJSONArray("taskInfoList");
        } catch (Throwable t) {
            Log.error(TAG, "fetchVitalityTaskInfosForPoll err:");
            Log.printStackTrace(TAG, t);
            return null;
        }
    }

    /* 回查用：任务唯一键，须与执行时收集的 taskType 一致 */
    private String forestTaskKeyOf(JSONObject taskInfo) {
        JSONObject taskBaseInfo = taskInfo == null ? null : taskInfo.optJSONObject("taskBaseInfo");
        return taskBaseInfo == null ? "" : taskBaseInfo.optString("taskType");
    }

    /* 回查用：已结算则按活力值任务原领奖接口领取 */
    private boolean claimForestTaskForPoll(JSONObject taskInfo) {
        try {
            JSONObject taskBaseInfo = taskInfo == null ? null : taskInfo.optJSONObject("taskBaseInfo");
            if (taskBaseInfo == null) {
                return false;
            }
            String taskStatus = taskBaseInfo.optString("taskStatus");
            if (TaskStatus.RECEIVED.name().equals(taskStatus) || "COMPLETED".equals(taskStatus)) {
                return true;
            }
            int rightsTimes = taskInfo.optInt("rightsTimes", 0);
            int rightsTimesLimit = taskInfo.optInt("rightsTimesLimit", 0);
            boolean ready = TaskStatus.FINISHED.name().equals(taskStatus)
                    || "TO_RECEIVE".equals(taskStatus)
                    || (rightsTimesLimit > 0 && rightsTimes >= rightsTimesLimit);
            if (!ready) {
                return false;
            }
            String taskType = taskBaseInfo.optString("taskType");
            String sceneCode = taskBaseInfo.optString("sceneCode");
            String taskTitle = taskType;
            try {
                JSONObject bizInfo = new JSONObject(taskBaseInfo.optString("bizInfo"));
                taskTitle = bizInfo.optString("taskTitle", taskType);
            } catch (Throwable ignored) {
            }
            return receiveTaskAward(sceneCode, taskType, taskTitle);
        } catch (Throwable t) {
            Log.error(TAG, "claimForestTaskForPoll err:");
            Log.printStackTrace(TAG, t);
            return false;
        }
    }


    private void queryTaskList(String firstTaskType, String taskType) {
        if (Status.hasFlagToday("vitalityTask::" + firstTaskType)) {
            return;
        }
        try {
            JSONObject jo = new JSONObject(AntForestRpcCall.queryTaskList(new JSONObject().put("firstTaskType", firstTaskType)));
            if (!MessageUtil.checkResultCode(TAG, jo)) {
                return;
            }
            // 添加安全的空值判断
            if (!jo.has("forestTasksNew")) {
                return;
            }
            JSONArray forestTasksNew = jo.optJSONArray("forestTasksNew");
            if (forestTasksNew == null || forestTasksNew.length() == 0) {
                return;
            }
            JSONObject firstTask = forestTasksNew.optJSONObject(0);
            if (firstTask == null || !firstTask.has("taskInfoList")) {
                return;
            }
            JSONArray taskInfoList = firstTask.optJSONArray("taskInfoList");
            if (taskInfoList == null || taskInfoList.length() == 0) {
                return;
            }
            for (int i = 0; i < taskInfoList.length(); i++) {
                jo = taskInfoList.getJSONObject(i).getJSONObject("taskBaseInfo");
                if (!Objects.equals(taskType, jo.getString("taskType"))) {
                    continue;
                }
                boolean isReceived = TaskStatus.RECEIVED.name().equals(jo.getString("taskStatus"));
                if (!isReceived && TaskStatus.FINISHED.name().equals(jo.getString("taskStatus"))) {
                    String sceneCode = jo.getString("sceneCode");
                    String taskTitle = new JSONObject(jo.getString("bizInfo")).getString("taskTitle");
                    isReceived = receiveTaskAward(sceneCode, taskType, taskTitle);
                    TimeUtil.sleep(1000);
                }
                if (isReceived) {
                    Status.flagToday("vitalityTask::" + firstTaskType);
                }
                return;
            }
        } catch (Throwable t) {
            Log.error(TAG, "queryTaskList err:");
            Log.printStackTrace(TAG, t);
        }
    }

    private Boolean receiveTaskAward(String sceneCode, String taskType, String taskTitle) {
        try {
            JSONObject jo = new JSONObject(AntForestRpcCall.receiveTaskAward(sceneCode, taskType));
            TimeUtil.sleep(500);
            if (MessageUtil.checkSuccess(TAG, jo)) {
                int incAwardCount = jo.optInt("incAwardCount", 1);
                if (jo.has("returnData")) {
                    String returnData = jo.optString("returnData");
                    if (returnData.contains("Energy")) {
                        Log.forest("森林任务🎖️领取[" + taskTitle + "]奖励#获得[" + incAwardCount + "g能量]");
                        Statistics.addData(Statistics.DataType.COLLECTED, incAwardCount);
                    } else {
                        Log.forest("森林任务🎖️领取[" + taskTitle + "]奖励#获得[" + incAwardCount + "活力值]");
                    }
                }
                return true;
            }
        } catch (Throwable t) {
            Log.error(TAG, "receiveTaskAward err:");
            Log.printStackTrace(TAG, t);
        }
        return false;
    }

    private Boolean finishTask(String sceneCode, String taskType, String taskTitle, String taskDesc,
            String progress) {
        return tryFinishTask(sceneCode, taskType, taskTitle, taskDesc, progress) == FINISH_OK;
    }

    private int tryFinishTask(String sceneCode, String taskType, String taskTitle, String taskDesc,
            String progress) {
        try {
            JSONObject jo = new JSONObject(AntForestRpcCall.finishTask(sceneCode, taskType));
            //检查并标记黑名单任务
            MessageUtil.checkResultCodeAndMarkTaskBlackList("AntForestVitalityTaskList", taskTitle, jo);
            TimeUtil.sleep(500);
            // 400000040 不支持rpc调用：该任务需在游戏内完成，已自动拉黑，静默跳过
            if ("400000040".equals(jo.optString("code"))) {
                return FINISH_UNSUPPORTED_RPC;
            }
            if (MessageUtil.checkSuccess(TAG, jo)) {
                Log.forest("森林任务🧾️完成[" + taskTitle + "]" + progress);
                return FINISH_OK;
            }
            Log.forest("完成任务[" + taskTitle + "]失败");
            Log.error("完成任务[" + taskTitle + "]失败");
        } catch (Throwable t) {
            Log.error(TAG, "finishTask err:");
            Log.printStackTrace(TAG, t);
        }
        return FINISH_FAILED;
    }

    private void doChildTask(JSONArray childTaskTypeList, String title) {
        try {
            for (int i = 0; i < childTaskTypeList.length(); i++) {
                JSONObject taskInfo = childTaskTypeList.getJSONObject(i);
                JSONObject taskBaseInfo = taskInfo.getJSONObject("taskBaseInfo");
                JSONObject bizInfo = new JSONObject(taskBaseInfo.getString("bizInfo"));
                String taskType = taskBaseInfo.getString("taskType");
                String taskTitle = bizInfo.optString("taskTitle", title);
                String sceneCode = taskBaseInfo.getString("sceneCode");
                String taskStatus = taskBaseInfo.getString("taskStatus");
                if (TaskStatus.TODO.name().equals(taskStatus)) {
                    if (bizInfo.optBoolean("autoCompleteTask")) {
                        finishTask(sceneCode, taskType, taskTitle, bizInfo.optString("taskDesc", ""), "");
                    }
                }
            }
        } catch (Throwable th) {
            Log.error(TAG, "doChildTask err:");
            Log.printStackTrace(TAG, th);
        }
    }

    private void startEnergyRain() {
        try {
            JSONObject jo = new JSONObject(AntForestRpcCall.startEnergyRain());
            TimeUtil.sleep(500);
            if (!MessageUtil.checkResultCode(TAG, jo)) {
                return;
            }
            String token = jo.getString("token");
            JSONArray bubbleEnergyList = jo.getJSONObject("difficultyInfo").getJSONArray("bubbleEnergyList");
            int sum = 0;
            for (int i = 0; i < bubbleEnergyList.length(); i++) {
                sum += bubbleEnergyList.getInt(i);
            }
            TimeUtil.sleep(5000L);
            if (sum == 50) {
                Status.flagToday("EnergyRain::PlayGame");
            }
            jo = new JSONObject(AntForestRpcCall.energyRainSettlement(sum, token));
            if (MessageUtil.checkResultCode(TAG, jo)) {
                Toast.show("获得了[" + sum + "g]能量[能量雨]");
                Log.forest("收能量雨🌧️[" + sum + "g]#[" + UserIdMap.getShowName(UserIdMap.getCurrentUid()) + "]");
                totalCollected += sum;
                Statistics.addData(Statistics.DataType.COLLECTED, sum);
            }
            TimeUtil.sleep(500);
        } catch (Throwable th) {
            Log.error(TAG, "startEnergyRain err:");
            Log.printStackTrace(TAG, th);
        }
    }

    // LIMIT_TIME_ENERGY_DOUBLE_CLICK,CR20230516000363
    // LIMIT_TIME_ENERGY_RAIN_CHANCE,SK20250117005985,VITALITY_ENERGYRAIN_3DAYS，限时3天内使用能量雨次卡
    private void useEnergyRainCard() {
        try {
            // 商店兑换 限时能量雨卡
            exchangeBenefit("SK20250117005985");
            TimeUtil.sleep(2000);
            JSONObject jo;
            do {
                TimeUtil.sleep(1000);
                // 背包查找 能量雨卡
                jo = null;
                List<JSONObject> list = getPropGroup(getForestPropVOList(), PropGroup.energyRain.name());
                if (!list.isEmpty()) {
                    jo = list.get(0);
                }
                if (jo == null) {
                    break;
                }
                // 使用能量雨卡
            } while (consumeProp(jo));
        } catch (Throwable th) {
            Log.error(TAG, "useEnergyRainCard err:");
            Log.printStackTrace(TAG, th);
        }
    }

    private void energyRain() {
        try {
            JSONObject joEnergyRainHome = new JSONObject(AntForestRpcCall.queryEnergyRainHome());
            TimeUtil.sleep(500);
            if (MessageUtil.checkResultCode(TAG, joEnergyRainHome)) {
                if (joEnergyRainHome.getBoolean("canPlayToday")) {
                    startEnergyRain();
                }
                if (joEnergyRainHome.getBoolean("canGrantStatus")) {
                    Log.forest("有送能量雨的机会");
                    JSONObject joEnergyRainCanGrantList = new JSONObject(AntForestRpcCall.queryEnergyRainCanGrantList());
                    TimeUtil.sleep(500);
                    JSONArray grantInfos = joEnergyRainCanGrantList.getJSONArray("grantInfos");
                    Set<String> set = giveEnergyRainList.getValue();
                    String userId;
                    boolean granted = false;
                    for (int j = 0; j < grantInfos.length(); j++) {
                        JSONObject grantInfo = grantInfos.getJSONObject(j);
                        if (grantInfo.getBoolean("canGrantedStatus")) {
                            userId = grantInfo.getString("userId");
                            if (set.contains(userId)) {
                                JSONObject joEnergyRainChance = new JSONObject(AntForestRpcCall.grantEnergyRainChance(userId));
                                TimeUtil.sleep(500);
                                Log.forest("尝试送能量雨给【" + UserIdMap.getMaskName(userId) + "】");
                                granted = true;
                                // 20230724能量雨调整为列表中没有可赠送的好友则不赠送
                                if (MessageUtil.checkResultCode(TAG, joEnergyRainChance)) {
                                    Log.forest("送能量雨🌧️[" + UserIdMap.getMaskName(userId) + "]#[" + UserIdMap.getShowName(UserIdMap.getCurrentUid()) + "]");
                                    startEnergyRain();
                                }
                                break;
                            }
                        }
                    }
                    if (!granted) {
                        Log.forest("没有可以送的用户");
                    }
                }
                boolean canPlayGame = joEnergyRainHome.getBoolean("canPlayGame");

                if (canPlayGame) {
                    // 检查今日是否需要执行（每日最多3次）
                    if (!Status.hasFlagToday("EnergyRain::PlayGame") && Status.getCountToday("EnergyRain::PlayGame") < 3) {
                        Log.forest("是否可以能量雨游戏: " + canPlayGame);
                        // 检查并处理游戏任务
                        boolean hasTaskToProcess = checkAndDoEndGameTask();
                        Status.incrCountToday("EnergyRain::PlayGame");
                        TimeUtil.sleep(4000);
                    }
                }
            }
            joEnergyRainHome = new JSONObject(AntForestRpcCall.queryEnergyRainHome());
            TimeUtil.sleep(500);
            if (MessageUtil.checkResultCode(TAG, joEnergyRainHome) && joEnergyRainHome.getBoolean("canPlayToday")) {
                startEnergyRain();
            }
        } catch (Throwable th) {
            Log.error(TAG, "energyRain err:");
            Log.printStackTrace(TAG, th);
        }
    }

    public static boolean checkAndDoEndGameTask() {
        try {
            // 1. 查询游戏任务列表
            String response = AntForestRpcCall.queryEnergyRainEndGameList();
            JSONObject jo = new JSONObject(response);
            if (!MessageUtil.checkResultCode(TAG, jo)) {
                return false;
            }
            if (!jo.has("energyRainEndGameGroupTask")) {
                Status.flagToday("EnergyRain::PlayGame");
                return false;
            }

            // 2. 初始化新任务（需要接入森林救援队）
            if (jo.optBoolean("needInitTask", false)) {
                Log.forest("检测到新任务，准备接入[森林救援队]...");
                String initResStr = AntForestRpcCall.initTask("GAME_DONE_SLJYD");
                JSONObject initRes = new JSONObject(initResStr);
                if (!MessageUtil.checkResultCode(TAG, initRes)) {
                    return false;
                }
            }
            GameTask.Forest_sljyd.report("森林", 1);
            return true;

        } catch (Throwable th) {
            Log.printStackTrace("执行能量雨后续任务出错:", th);
            return false;
        }
    }

    /** 按游戏中心开箱额度批量开宝箱（doforestgame 与游戏任务完成后的补开共用） */
    private void openGameCenterChestsFromRights(JSONObject drawRights) {
        try {
            int perTime = drawRights.optInt("quotaPerTime", 100);
            int canUseCount = drawRights.optInt("quotaCanUse") / perTime;
            if (canUseCount <= 0) {
                return;
            }
            Log.record("森林乐园正在一次性开启 " + canUseCount + " 个宝箱...");
            JSONObject drawJo = new JSONObject(AntForestRpcCall.drawGameCenterAward(canUseCount));
            if (!MessageUtil.checkResultCode(drawJo)) {
                return;
            }
            JSONArray awardList = drawJo.optJSONArray("gameCenterDrawAwardList");
            int totalEnergy = 0;
            List<String> otherAwards = new ArrayList<>();
            if (awardList != null) {
                for (int i = 0; i < awardList.length(); i++) {
                    JSONObject award = awardList.getJSONObject(i);
                    String type = award.optString("awardType");
                    String name = award.optString("awardName");
                    int count = award.optInt("awardCount");
                    Log.forest("森林乐园🎁开宝箱得[" + name + "*" + count + "]#[" + UserIdMap.getShowName(UserIdMap.getCurrentUid()) + "]");
                    if ("ENERGY".equals(type)) {
                        totalEnergy += count;
                    } else {
                        otherAwards.add(name + "x" + count);
                    }
                }
            }
            Statistics.addData(Statistics.DataType.COLLECTED, totalEnergy);
            StringBuilder logMsg = new StringBuilder("森林乐园🎁[开宝箱]共计");
            if (totalEnergy > 0) {
                logMsg.append("获得能量").append(totalEnergy).append("g");
            }
            if (!otherAwards.isEmpty()) {
                if (totalEnergy > 0) {
                    logMsg.append(", ");
                }
                logMsg.append("其他: ").append(String.join("/", otherAwards));
            }
            Log.forest(logMsg.toString());
            Toast.show(logMsg.toString());
        } catch (Throwable t) {
            Log.printStackTrace("openGameCenterChestsFromRights err:", t);
        }
    }

    public void doforestgame() {
        try {
            String response = AntForestRpcCall.queryGameList();
            JSONObject jo = new JSONObject(response);

            // 验证请求是否成功
            if (!MessageUtil.checkResultCode(TAG, jo)) {
                Log.error("queryGameList 失败: " + jo.optString("desc"));
                return;
            }

            JSONObject drawRights = jo.optJSONObject("gameCenterDrawRights");
            if (drawRights != null) {
                int perTime = drawRights.optInt("quotaPerTime", 100);

                // 换算实际宝箱次数
                int limitCount = drawRights.optInt("quotaLimit") / perTime;
                int usedCount = drawRights.optInt("usedQuota") / perTime;

                // 1. 处理待开启奖励 (批量开启)
                openGameCenterChestsFromRights(drawRights);

                // 2. 判断是否需要刷任务
                int remainToTask = limitCount - usedCount;
                if (remainToTask > 0) {
                    // 异步上报结束后立刻回查开箱：否则厂商侧进度不回流到支付宝，
                    // 宝箱额度永远为 0，表现为「森林乐园宝箱不进行任务」
                    GameTask.Forest_slxcc.report("森林", remainToTask, () -> {
                        if (!Boolean.TRUE.equals(drawGameCenterAward.getValue())) {
                            return;
                        }
                        try {
                            TimeUtil.sleep(2000L);
                            JSONObject fresh = new JSONObject(AntForestRpcCall.queryGameList());
                            if (!MessageUtil.checkResultCode(TAG, fresh)) {
                                return;
                            }
                            JSONObject rights = fresh.optJSONObject("gameCenterDrawRights");
                            if (rights != null) {
                                openGameCenterChestsFromRights(rights);
                            }
                        } catch (Throwable t) {
                            Log.i(TAG, "森林乐园游戏任务完成后补开宝箱异常: " + t.getMessage());
                        }
                    });
                } else {
                    Log.forest("今日森林乐园游戏任务已满额");
                }
            }

        } catch (CancellationException e) {
            throw e;
        } catch (Throwable t) {
            Log.printStackTrace("doforestgame 流程异常", t);
        }
    }

    //乐园限定活动
    private void queryOptionalPlay() {
        try {
            Set<String> delegatedKeys = new LinkedHashSet<>();
            Set<String> attempted = new HashSet<>();
            Set<String> awardKeys = new HashSet<>();
            // 连续几轮没有任何推进才收工：服务端领奖后阶段号可能延迟 1-2 秒才递增
            int idleRounds = 0;
            for (int pass = 0; pass < 24 && idleRounds < 3; pass++) {
                JSONObject jo = new JSONObject(AntForestRpcCall.queryOptionalPlay());
                if (!MessageUtil.checkSuccess(TAG, jo)) {
                    return;
                }
                if (!jo.has("taskTriggerPlayInfo")) {
                    return;
                }
                JSONObject taskTriggerPlayInfo = jo.optJSONObject("taskTriggerPlayInfo");
                if (taskTriggerPlayInfo == null || !taskTriggerPlayInfo.has("taskList")) {
                    return;
                }
                JSONArray taskList = taskTriggerPlayInfo.getJSONArray("taskList");
                boolean progressed = false;
                for (int j = 0; j < taskList.length(); j++) {
                    JSONObject task = taskList.getJSONObject(j);
                    String taskStatus = task.getString("taskStatus");
                    int alreadyReceiveAwardCount = task.optInt("alreadyReceiveAwardCount");
                    int awardCount = task.optInt("awardCount");
                    int awardCountForReceive = awardCount - alreadyReceiveAwardCount;
                    int rightsTimesLimit = task.optInt("rightsTimesLimit");
                    int rightsTimes = task.optInt("rightsTimes");
                    String awardType = task.optString("awardType", "能量");
                    JSONObject bizInfo = task.getJSONObject("bizInfo");
                    String title = bizInfo.getString("title");
                    // source 常是空串：optString(key, fallback) 只对缺键生效，空串不会回落
                    String source = TaskAlternative.firstNonEmpty(
                            task.optString("source"), "ch_appcenter__chsub_9patch");
                    String sceneCode = task.optString("sceneCode", "");
                    String taskType = task.optString("taskType", "");
                    //第1步：已完成任务优先领奖
                    if (taskStatus.equals("FINISHED") && awardCountForReceive > 0
                            && awardKeys.add(sceneCode + "/" + taskType + "#" + rightsTimes)) {
                        JSONObject joReceived = new JSONObject(AntForestRpcCall.receiveTaskAwardopengreen(source, sceneCode, taskType));
                        if (MessageUtil.checkSuccess(TAG, joReceived)) {
                            progressed = true;
                            int incAwardCount = joReceived.optInt("incAwardCount");
                            JSONObject taskConfigResultVO = joReceived.optJSONObject("taskConfigResultVO");
                            if (taskConfigResultVO != null) {
                                awardType = taskConfigResultVO.optString("awardType", awardType);
                            }
                            // 能量统计
                            if ("能量".equals(awardType) || "ENERGY".equalsIgnoreCase(awardType)) {
                                Log.forest("森林乐园🎖️领取[" + title + "]奖励[" + incAwardCount + "g能量]");
                                Statistics.addData(Statistics.DataType.COLLECTED, incAwardCount);
                            } else {
                                Log.forest("森林乐园🎖️领取[" + title + "]奖励[" + awardType + "*" + incAwardCount + "]");
                            }
                        }
                    }
                    if (TaskStatus.TODO.name().equals(taskStatus) || rightsTimes < rightsTimesLimit) {
                        String targetUrl = TaskAlternative.firstNonEmpty(
                                bizInfo.optString("targetUrl"), bizInfo.optString("taskJumpUrl"),
                                bizInfo.optString("link"));
                        //第2步：黑名单里的乐园游戏任务改走无 UI 游戏链接模拟 + 厂商行为上报，执行后回查领奖
                        if (AntForestVitalityTaskList.getValue().contains(title)) {
                            boolean leyuanGameTask = title.contains("玩") || title.contains("游戏")
                                    || targetUrl.contains("lianyun_senlin_leyuan");
                            if (leyuanGameTask && !delegatedKeys.contains(taskType) && attempted.add("game#" + taskType)) {
                                if (TaskAlternative.handleGameTask(new TaskAlternative.GameTask("AntForestVitalityTaskList",
                                        title, bizInfo.optString("taskDesc", bizInfo.optString("desc")),
                                        targetUrl, taskStatus)
                                        .bizKey(taskType)
                                        .rights(rightsTimes, rightsTimesLimit)
                                        .taskRemain(task.optInt("taskRemain", 0))
                                        .taskPlayType(task.optString("taskPlayType", task.optString("taskProdPlayType")))
                                        .taskMode(task.optString("taskMode"))
                                        .taskSceneCode(sceneCode)
                                        .scene("ANTFOREST", "H5")
                                        .version(AntForestRpcCall.VERSION))) {
                                    delegatedKeys.add(taskType);
                                    progressed = true;
                                    Log.forest("森林乐园🎮转交游戏模拟[" + title + "]#待回查领奖");
                                    continue;
                                }
                                // 无厂商协议或上报失败：不拉起前台，继续走下方静默 finishTask 兜底
                            } else if (!leyuanGameTask || delegatedKeys.contains(taskType)) {
                                continue;
                            }
                        }
                        if (delegatedKeys.contains(taskType)) {
                            continue;
                        }
                        String attemptKey = sceneCode + "/" + taskType + "#" + rightsTimes;
                        if (!attempted.add(attemptKey)) {
                            continue;
                        }
                        if (finishTask(sceneCode, taskType, title, bizInfo.optString("taskDesc", ""),
                                TaskAlternative.rightsProgressText(rightsTimes, rightsTimesLimit, 0))) {
                            progressed = true;
                            //本轮完成成功后立即领奖
                            receiveTaskAward(sceneCode, taskType, title);
                        }
                    }
                }
                if (progressed) {
                    idleRounds = 0;
                } else {
                    idleRounds++;
                }
            }
            //游戏/第三方跳转任务服务端异步落账，重拉列表给本轮执行过的任务补领奖
            if (!delegatedKeys.isEmpty()) {
                TaskAlternative.pollDelegatedRewards(this::fetchOptionalPlayTaskInfosForPoll,
                        task -> task.optString("taskType"), this::claimOptionalPlayTaskForPoll,
                        delegatedKeys, 3, 1500);
            }
        } catch (Throwable th) {
            Log.error(TAG, "queryOptionalPlay err:");
            Log.printStackTrace(TAG, th);
        }
    }

    /**
     * 乐园限定任务独立领奖（C0009，移植自 Love 1.6.4）：
     * 只读 queryOptionalPlay，领取已完成（FINISHED 且还有未领次数）的奖励，不执行任务、不依赖「游戏宝箱」开关。
     */
    private void claimOptionalPlayAwards() {
        try {
            JSONObject jo = new JSONObject(AntForestRpcCall.queryOptionalPlay());
            if (!MessageUtil.checkSuccess(TAG, jo)) {
                return;
            }
            JSONObject playInfo = jo.optJSONObject("taskTriggerPlayInfo");
            JSONArray taskList = playInfo == null ? null : playInfo.optJSONArray("taskList");
            if (taskList == null) {
                return;
            }
            for (int i = 0; i < taskList.length(); i++) {
                JSONObject task = taskList.optJSONObject(i);
                if (task == null || !TaskStatus.FINISHED.name().equals(task.optString("taskStatus"))) {
                    continue;
                }
                if (task.optInt("awardCount") - task.optInt("alreadyReceiveAwardCount") <= 0) {
                    continue;
                }
                String sceneCode = TaskAlternative.firstNonEmpty(
                        task.optString("sceneCode"), "ANTFOREST_LEYUAN_DAILY_TASK");
                String taskType = task.optString("taskType");
                int rightsTimes = task.optInt("rightsTimes");
                String awardKey = "forest::optionalplay::award::" + sceneCode + "/" + taskType
                        + "#" + rightsTimes;
                if (Status.hasFlagToday(awardKey)) {
                    continue;
                }
                String source = TaskAlternative.firstNonEmpty(
                        task.optString("source"), "ch_appcenter__chsub_9patch");
                JSONObject biz = task.optJSONObject("bizInfo");
                String title = biz == null ? taskType : biz.optString("title", taskType);
                JSONObject r;
                try {
                    r = new JSONObject(AntForestRpcCall.receiveTaskAwardopengreen(source, sceneCode, taskType));
                } catch (Throwable t) {
                    Log.error(TAG, "claimOptionalPlayAwards err:");
                    Log.printStackTrace(TAG, t);
                    continue;
                }
                if (!MessageUtil.checkSuccess(TAG, r)) {
                    continue;
                }
                Status.flagToday(awardKey);
                int inc = r.optInt("incAwardCount");
                String awardType = task.optString("awardType", "能量");
                JSONObject cfg = r.optJSONObject("taskConfigResultVO");
                if (cfg != null) {
                    awardType = cfg.optString("awardType", awardType);
                }
                if ("能量".equals(awardType) || "ENERGY".equalsIgnoreCase(awardType)) {
                    Log.forest("森林乐园🎖️领取[" + title + "]奖励[" + inc + "g能量]");
                    Statistics.addData(Statistics.DataType.COLLECTED, inc);
                } else {
                    Log.forest("森林乐园🎖️领取[" + title + "]奖励[" + awardType + "*" + inc + "]");
                }
            }
        } catch (Throwable t) {
            Log.error(TAG, "claimOptionalPlayAwards query err:");
            Log.printStackTrace(TAG, t);
        }
    }

    /**
     * 乐园日常游戏任务自动领奖（C0010，移植自 Love 1.6.4）：
     * 扫 queryGameList 的 deliveryBenefitList，只领取 FINISHED 的游戏奖励。
     */
    private void claimLeyuanGameAwards() {
        try {
            JSONObject jo = new JSONObject(AntForestRpcCall.queryGameList());
            if (!MessageUtil.checkSuccess(TAG, jo)) {
                return;
            }
            int[] claimed = {0};
            scanGameBenefits(jo, claimed);
            if (claimed[0] > 0) {
                Log.record("森林乐园🎮本轮领取游戏奖励 " + claimed[0] + " 个");
            }
        } catch (Throwable t) {
            Log.error(TAG, "claimLeyuanGameAwards err:");
            Log.printStackTrace(TAG, t);
        }
    }

    private void scanGameBenefits(Object node, int[] claimed) {
        if (node instanceof JSONObject) {
            JSONObject obj = (JSONObject) node;
            JSONArray benefits = obj.optJSONArray("deliveryBenefitList");
            if (benefits != null) {
                for (int i = 0; i < benefits.length(); i++) {
                    JSONObject benefit = benefits.optJSONObject(i);
                    if (benefit != null) {
                        tryClaimGameBenefit(benefit, obj.optString("title"), claimed);
                    }
                }
            }
            java.util.Iterator<String> it = obj.keys();
            while (it.hasNext()) {
                Object child = obj.opt(it.next());
                if (child instanceof JSONObject || child instanceof JSONArray) {
                    scanGameBenefits(child, claimed);
                }
            }
        } else if (node instanceof JSONArray) {
            JSONArray arr = (JSONArray) node;
            for (int i = 0; i < arr.length(); i++) {
                Object child = arr.opt(i);
                if (child instanceof JSONObject || child instanceof JSONArray) {
                    scanGameBenefits(child, claimed);
                }
            }
        }
    }

    private void tryClaimGameBenefit(JSONObject benefit, String gameTitle, int[] claimed) {
        String tracer = benefit.optString("iepTaskTracer");
        if (!tracer.contains("sceneCode:ANTFOREST_LEYUAN_DAILY_TASK")
                || !tracer.contains("taskStatus:FINISHED")) {
            return;
        }
        String taskType = fieldFromTracer(tracer, "taskType");
        if (taskType.isEmpty()) {
            return;
        }
        String rights = fieldFromTracer(tracer, "rightsTimes");
        String key = "forest::leyuan::award::" + taskType + "#" + rights;
        if (Status.hasFlagToday(key)) {
            return;
        }
        String source = TaskAlternative.firstNonEmpty(
                benefit.optString("source"), "ch_appcenter__chsub_9patch");
        JSONObject r;
        try {
            r = new JSONObject(AntForestRpcCall.receiveTaskAwardopengreen(
                    source, "ANTFOREST_LEYUAN_DAILY_TASK", taskType));
        } catch (Throwable t) {
            Log.error(TAG, "claim leyuan benefit err:");
            Log.printStackTrace(TAG, t);
            return;
        }
        if (MessageUtil.checkSuccess(TAG, r)) {
            Status.flagToday(key);
            int inc = r.optInt("incAwardCount");
            Log.forest("森林乐园🎮领取[" + gameTitle + "][" + taskType + "]游戏奖励["
                    + (inc > 0 ? inc + "g能量" : "成功") + "]");
            if (inc > 0) {
                Statistics.addData(Statistics.DataType.COLLECTED, inc);
            }
            claimed[0]++;
        }
    }

    private String fieldFromTracer(String tracer, String name) {
        String key = name + ":";
        int i = tracer.indexOf(key);
        if (i < 0) {
            return "";
        }
        int start = i + key.length();
        int end = tracer.indexOf('~', start);
        if (end < 0) {
            end = tracer.length();
        }
        return tracer.substring(start, end).trim();
    }

    /* 回查用：重拉森林乐园限定活动任务列表 */
    private JSONArray fetchOptionalPlayTaskInfosForPoll() {
        try {
            JSONObject jo = new JSONObject(AntForestRpcCall.queryOptionalPlay());
            if (!MessageUtil.checkSuccess(TAG, jo)) {
                return null;
            }
            JSONObject taskTriggerPlayInfo = jo.optJSONObject("taskTriggerPlayInfo");
            return taskTriggerPlayInfo == null ? null : taskTriggerPlayInfo.optJSONArray("taskList");
        } catch (Throwable t) {
            Log.error(TAG, "fetchOptionalPlayTaskInfosForPoll err:");
            Log.printStackTrace(TAG, t);
            return null;
        }
    }

    /* 回查用：已结算则按乐园任务原领奖接口领取 */
    private boolean claimOptionalPlayTaskForPoll(JSONObject task) {
        try {
            if (task == null) {
                return false;
            }
            String taskStatus = task.optString("taskStatus");
            if (TaskStatus.RECEIVED.name().equals(taskStatus) || "COMPLETED".equals(taskStatus)) {
                return true;
            }
            int rightsTimes = task.optInt("rightsTimes", 0);
            int rightsTimesLimit = task.optInt("rightsTimesLimit", 0);
            boolean ready = TaskStatus.FINISHED.name().equals(taskStatus)
                    || "TO_RECEIVE".equals(taskStatus)
                    || (rightsTimesLimit > 0 && rightsTimes >= rightsTimesLimit);
            if (!ready) {
                return false;
            }
            String source = TaskAlternative.firstNonEmpty(
                    task.optString("source"), "ch_appcenter__chsub_9patch");
            String sceneCode = task.optString("sceneCode", "");
            String taskType = task.optString("taskType", "");
            String awardType = task.optString("awardType", "能量");
            String title = taskType;
            try {
                JSONObject bizInfo = task.optJSONObject("bizInfo");
                if (bizInfo != null) {
                    title = bizInfo.optString("title", taskType);
                }
            } catch (Throwable ignored) {
            }
            JSONObject joReceived = new JSONObject(AntForestRpcCall.receiveTaskAwardopengreen(source, sceneCode, taskType));
            if (!MessageUtil.checkSuccess(TAG, joReceived)) {
                return false;
            }
            int incAwardCount = joReceived.optInt("incAwardCount");
            JSONObject taskConfigResultVO = joReceived.optJSONObject("taskConfigResultVO");
            if (taskConfigResultVO != null) {
                awardType = taskConfigResultVO.optString("awardType", awardType);
            }
            if ("能量".equals(awardType) || "ENERGY".equals(awardType)) {
                Log.forest("森林乐园🎖️领取[" + title + "]奖励[" + incAwardCount + "g能量]");
                Statistics.addData(Statistics.DataType.COLLECTED, incAwardCount);
            } else {
                Log.forest("森林乐园🎖️领取[" + title + "]奖励[" + awardType + "*" + incAwardCount + "]");
            }
            return true;
        } catch (Throwable t) {
            Log.error(TAG, "claimOptionalPlayTaskForPoll err:");
            Log.printStackTrace(TAG, t);
            return false;
        }
    }

    private void continuousUseCardOptions() {
        //双击卡
        continuousUseAndExchangeCard("doubleClick", "SK20240805004754");
        //收能量倍卡：新规则智能使用（旧的连续替换逻辑已取消）
        if (smartUseRobExpandCard.getValue()) {
            int maxRouteDays = robExpandCardMaxRouteDays.getValue();
            Map<String, Integer> limits = robExpandCardLimits.getValue();
            MultiplierCardPlanner.planAndUse(MultiplierCardPlanner.defaultConfig(
                    robExpandCardPlanMode.getValue(), maxRouteDays,
                    robExpandCardLimit(limits, "dailyLimit", 10),
                    robExpandCardLimit(limits, "rate11", 770),
                    robExpandCardLimit(limits, "rate12", 390),
                    robExpandCardLimit(limits, "rate13", 263),
                    robExpandCardLimit(limits, "rate15", 162),
                    robExpandCardLimit(limits, "doubleBefore", 45),
                    robExpandCardLimit(limits, "doubleEnd", 88)));
        }
        //保护罩（剩余小时数为0时关闭）
        continuousUseAndExchangeCard("shield", "CR20230516000370");
        //隐身卡
        continuousUseAndExchangeCard("stealthCard", "SK20230521000206");
        //炸弹卡
    }

    private boolean isContinuousUseCardEnabled(String propGroupType) {
        switch (propGroupType) {
            case "doubleClick":
                return continuousUseDoubleClick.getValue();
            case "shield":
                return continuousUseShieldHour.getValue() > 0;
            case "stealthCard":
                return continuousUseStealthCard.getValue();
            default:
                return false;
        }
    }

    /** 翻倍卡限制默认值：每日次数、各倍率接替前上限、2倍终点。 */
    private static Map<String, Integer> defaultRobExpandCardLimits() {
        Map<String, Integer> limits = new LinkedHashMap<>();
        limits.put("dailyLimit", 10);
        limits.put("rate11", 770);
        limits.put("rate12", 390);
        limits.put("rate13", 263);
        limits.put("rate15", 162);
        limits.put("doubleBefore", 45);
        limits.put("doubleEnd", 88);
        return limits;
    }

    /** 未填写或填0时回退默认值；每日次数由规划器按“超过10取10”处理。 */
    private static int robExpandCardLimit(Map<String, Integer> limits, String key, int defaultValue) {
        Integer value = limits == null ? null : limits.get(key);
        return value == null || value <= 0 ? defaultValue : value;
    }

    private void continuousUseAndExchangeCard(String propGroupType, String exchangeProp) {
        try {
            if (isContinuousUseCardEnabled(propGroupType)) {
                long continuousUseCardSecond = continuousUseCardCheak(propGroupType);
                if (continuousUseCardSecond >= 0) {
                    TimeUtil.sleep(500);
                    JSONObject rightCard = chooseContinuousLIMITTIMECard(propGroupType);
                    if (rightCard == null) {
                        if (exchangeProp != null) {
                            exchangeBenefit(exchangeProp);
                            TimeUtil.sleep(500);
                        }
                        rightCard = chooseContinuousLIMITTIMECard(propGroupType);
                        if (rightCard == null) {
                            return;
                        }
                    }
                    int holdsNum = rightCard.optInt("holdsNum");
                    if (holdsNum == 0) {
                        return;
                    }
                    int loopCount = 0; // 循环次数计数
                    final int MAX_LOOP = 10; // 最大循环次数，避免死循环
                    do {
                        rightCard = chooseContinuousLIMITTIMECard(propGroupType);
                        if (rightCard == null) {
                            return;
                        }
                        holdsNum = rightCard.optInt("holdsNum");
                        if (holdsNum == 0) {
                            return;
                        }
                        if (!rightCard.has("propIdList")) {
                            return;
                        }
                        JSONArray propIdList = rightCard.optJSONArray("propIdList");
                        if (propIdList.length() == 0) {
                            return;
                        }
                        String propId = propIdList.optString(0);
                        String propType = rightCard.optString("propType");
                        String propName = rightCard.getJSONObject("propConfigVO").getString("propName");
                        JSONObject joResult;
                        switch (propGroupType) {
                            case "doubleClick":
                            case "shield":
                            case "robExpandCard":
                                if (continuousUseCardSecond > 0) {
                                    joResult = new JSONObject(AntForestRpcCall.consumeProp(propGroupType, propId, propType, true));
                                } else {
                                    joResult = new JSONObject(AntForestRpcCall.consumeProp(propGroupType, propId, propType, false));
                                }
                                holdsNum--;
                                TimeUtil.sleep(500);
                                if (MessageUtil.checkResultCode(TAG, joResult)) {
                                    Log.forest("使用道具🎭[" + propName + "]#[" + UserIdMap.getShowName(UserIdMap.getCurrentUid()) + "]");
                                }
                                break;

                            case "stealthCard":
                                joResult = new JSONObject(AntForestRpcCall.consumeProp(propGroupType, propId, propType));
                                holdsNum--;
                                TimeUtil.sleep(1000);
                                if (MessageUtil.checkResultCode(TAG, joResult)) {
                                    Log.forest("使用道具🎭[" + propName + "]#[" + UserIdMap.getShowName(UserIdMap.getCurrentUid()) + "]");
                                }
                                break;
                        }
                        continuousUseCardSecond = continuousUseCardCheak(propGroupType);
                        if (continuousUseCardSecond < 0) {
                            return;
                        }
                        TimeUtil.sleep(500);
                    } while (holdsNum > 0 && ++loopCount < MAX_LOOP);
                }
            }
        } catch (Throwable th) {
            Log.error(TAG, "continuousUseAndExchangeCard err:");
            Log.printStackTrace(TAG, th);
        }
    }

    //判断是否可以使用道具卡片
    //返回值-1为不可用，0为可用，大于0为剩余时间
    private long continuousUseCardCheak(String propGroupType) {
        try {
            JSONObject joMiscHomes = new JSONObject(AntForestRpcCall.queryMiscInfo());
            System.out.println(joMiscHomes);
            if (!MessageUtil.checkResultCode(TAG, joMiscHomes)) {
                return -1;
            }
            if (!joMiscHomes.has("combineHandlerVOMap")) {
                return -1;
            }
            long now = System.currentTimeMillis();
            JSONObject combineHandlerVOMap = joMiscHomes.optJSONObject("combineHandlerVOMap");
            if (!combineHandlerVOMap.has("usingProp")) {
                return -1;
            }
            JSONObject usingProp = combineHandlerVOMap.optJSONObject("usingProp");
            if (!usingProp.has("userPropVOS")) {
                return -1;
            }
            JSONArray userPropVOS = usingProp.getJSONArray("userPropVOS");
            for (int i = 0; i < userPropVOS.length(); i++) {
                JSONObject userPropVO = userPropVOS.getJSONObject(i);
                String propGroup = userPropVO.optString("propGroup");
                if (propGroup.equals(propGroupType)) {
                    long endTime = userPropVO.optLong("endTime");
                    long duringTime = endTime - now;
                    if (duringTime < 0) {
                        return -1;
                    }
                    switch (propGroupType) {
                        case "doubleClick":
                            if (duringTime / (1000 * 60) < 60 * 24 * 31) {
                                return duringTime;
                            } else {
                                return -1;
                            }
                        case "robExpandCard":
                            if (duringTime / (1000 * 60) < 60 * 24 * 30) {
                                return duringTime;
                            } else {
                                return -1;
                            }
                        case "stealthCard":
                            return -1;
                        case "shield":
                            if (duringTime / (1000 * 60) < 60 * continuousUseShieldHour.getValue()) {
                                return duringTime;
                            } else {
                                return -1;
                            }

                    }
                }
            }
            return 0;
        } catch (Throwable th) {
            Log.error(TAG, "useDoubleCard err:");
            Log.printStackTrace(TAG, th);
        }
        return -1;
    }

    private String useRobExpandCardFactor() {
        try {
            JSONObject joMiscHomes = new JSONObject(AntForestRpcCall.queryMiscInfo());
            System.out.println(joMiscHomes);
            if (!MessageUtil.checkResultCode(TAG, joMiscHomes)) {
                return null;
            }
            if (!joMiscHomes.has("combineHandlerVOMap")) {
                return null;
            }
            long now = System.currentTimeMillis();
            JSONObject combineHandlerVOMap = joMiscHomes.optJSONObject("combineHandlerVOMap");
            if (!combineHandlerVOMap.has("usingProp")) {
                return null;
            }
            JSONObject usingProp = combineHandlerVOMap.optJSONObject("usingProp");
            if (!usingProp.has("userPropVOS")) {
                return null;
            }
            JSONArray userPropVOS = usingProp.getJSONArray("userPropVOS");
            for (int i = 0; i < userPropVOS.length(); i++) {
                JSONObject userPropVO = userPropVOS.getJSONObject(i);
                String propGroup = userPropVO.optString("propGroup");
                if (propGroup.equals("robExpandCard")) {
                    if (!userPropVO.has("detail")) {
                        return null;
                    }
                    return userPropVO.optJSONObject("detail").optString("factor");
                }
            }
            return null;
        } catch (Throwable th) {
            Log.error(TAG, "UserobExpandCardFactor err:");
            Log.printStackTrace(TAG, th);
        }
        return null;
    }


    //选出可以使用的限时道具卡片
    private JSONObject chooseContinuousLIMITTIMECard(String propGroupType) {
        try {
            JSONArray forestPropVOList = getForestPropVOList();
            JSONObject rightCard = null;
            String useFactor = useRobExpandCardFactor();
            for (int i = 0; i < forestPropVOList.length(); i++) {
                JSONObject forestBagProp = forestPropVOList.getJSONObject(i);
                String propGroup = forestBagProp.optString("propGroup");
                if (forestBagProp.has("recentExpireTime") && propGroup.equals(propGroupType)) {
                    switch (propGroup) {
                        case "stealthCard":
                        case "shield":
                        case "doubleClick":
                            if (rightCard != null) {
                                long recentExpireTimerightCard = rightCard.optLong("recentExpireTime");
                                long recentExpireTimeforestBagProp = forestBagProp.optLong("recentExpireTime");
                                if (recentExpireTimerightCard > recentExpireTimeforestBagProp) {
                                    rightCard = forestBagProp;
                                }
                            } else {
                                rightCard = forestBagProp;
                            }
                            break;
                        case "robExpandCard":
                            //有在用倍卡，选择同倍率快到期卡
                            if (useFactor != null) {
                                String factorforestBagProp = forestBagProp.optJSONObject("propConfigVO").optJSONObject("detail").optString("factor");
                                if (factorforestBagProp.equals(useFactor)) {
                                    if (rightCard != null) {
                                        String factorrightCard = rightCard.optJSONObject("propConfigVO").optJSONObject("detail").optString("factor");
                                        long recentExpireTimerightCard = rightCard.optLong("recentExpireTime");
                                        long recentExpireTimeforestBagProp = forestBagProp.optLong("recentExpireTime");
                                        if (Float.parseFloat(factorrightCard) == Float.parseFloat(factorforestBagProp)) {
                                            if (recentExpireTimerightCard > recentExpireTimeforestBagProp) {
                                                rightCard = forestBagProp;
                                            }
                                        }
                                    } else {
                                        rightCard = forestBagProp;
                                    }
                                }
                            }
                            //没有在用倍卡，选择最高倍率卡
                            else {
                                if (rightCard != null) {
                                    String factorrightCard = rightCard.optJSONObject("propConfigVO").optJSONObject("detail").optString("factor");
                                    String factorforestBagProp = forestBagProp.optJSONObject("propConfigVO").optJSONObject("detail").optString("factor");
                                    if (Float.parseFloat(factorrightCard) < Float.parseFloat(factorforestBagProp)) {
                                        rightCard = forestBagProp;
                                    }
                                } else {
                                    rightCard = forestBagProp;
                                }
                            }
                    }
                }
            }
            return rightCard;
        } catch (Throwable th) {
            Log.error(TAG, "useDoubleCard err:");
            Log.printStackTrace(TAG, th);
        }
        return null;
    }



    private void useDoubleCard(JSONArray forestPropVOList) {
        try {
            if (hasDoubleCardTime() && Status.canDoubleToday()) {
                // 背包查找 能量双击卡
                JSONObject jo = null;
                List<JSONObject> list = getPropGroup(forestPropVOList, PropGroup.doubleClick.name());
                if (!list.isEmpty()) {
                    jo = list.get(0);
                }
                if (jo == null || !jo.has("recentExpireTime")) {
                    if (doubleCardConstant.getValue()) {
                        // 商店兑换 限时能量双击卡
                        if (exchangeBenefit("SK20240805004754")) {
                            jo = getForestPropVO(getForestPropVOList(), "ENERGY_DOUBLE_CLICK_31DAYS");
                        } else if (exchangeBenefit("CR20230516000363")) {
                            jo = getForestPropVO(getForestPropVOList(), "LIMIT_TIME_ENERGY_DOUBLE_CLICK");
                        }
                    }
                }
                if (jo == null) {
                    return;
                }
                if (!jo.has("recentExpireTime") && doubleClickType.getValue() == UsePropType.ONLY_LIMIT_TIME) {
                    return;
                }
                // 使用能量双击卡
                if (consumeProp(jo)) {
                    Long endTime = System.currentTimeMillis() + TimeUnit.SECONDS.toMillis(jo.getJSONObject("propConfigVO").getLong("durationTime"));
                    usingProps.put(PropGroup.doubleClick.name(), endTime);
                    Status.DoubleToday();
                } else {
                    updateUsingPropsEndTime();
                }
            }
        } catch (Throwable th) {
            Log.error(TAG, "useDoubleCard err:");
            Log.printStackTrace(TAG, th);
        }
    }

    private boolean hasDoubleCardTime() {
        long currentTimeMillis = System.currentTimeMillis();
        return TimeUtil.checkInTimeRange(currentTimeMillis, doubleCardTime.getValue());
    }

    /* 赠送道具 */
    private void giveProp() {
        Set<String> set = whoYouWantToGiveTo.getValue();
        if (set.isEmpty()) {
            return;
        }
        for (String userId : set) {
            if (UserIdMap.getCurrentUid() == null || Objects.equals(UserIdMap.getCurrentUid(), userId)) {
                continue;
            }
            giveProp(userId);
            break;
        }
    }

    private void giveProp(String targetUserId) {
        try {
            do {
                try {
                    JSONArray forestPropVOList = getForestPropVOList(true);
                    if (forestPropVOList.length() > 0) {
                        JSONObject jo = forestPropVOList.getJSONObject(0);
                        String giveConfigId = jo.getJSONObject("giveConfigVO").getString("giveConfigId");
                        int holdsNum = jo.optInt("holdsNum", 0);
                        String propName = jo.getJSONObject("propConfigVO").getString("propName");
                        String propId = jo.getJSONArray("propIdList").getString(0);
                        jo = new JSONObject(AntForestRpcCall.giveProp(giveConfigId, propId, targetUserId));
                        if (MessageUtil.checkResultCode(TAG, jo)) {
                            Log.forest("赠送道具🎭[" + UserIdMap.getMaskName(targetUserId) + "]#" + propName);
                            if (holdsNum > 1 || forestPropVOList.length() > 1) {
                                continue;
                            }
                        }
                    }
                } finally {
                    TimeUtil.sleep(1500);
                }
                break;
            } while (true);
        } catch (Throwable th) {
            Log.error(TAG, "giveProp err:");
            Log.printStackTrace(TAG, th);
        }
    }

    /**
     * 绿色行动
     */
    private void ecoLife() {
        try {
            JSONObject jo = new JSONObject(EcoLifeRpcCall.queryHomePage());
            if (!MessageUtil.checkResultCode(TAG, jo)) {
                return;
            }
            JSONObject data = jo.getJSONObject("data");
            if (!data.getBoolean("openStatus")) {
                Log.forest("绿色任务☘未开通");
                jo = new JSONObject(EcoLifeRpcCall.openEcolife());
                if (!MessageUtil.checkResultCode(TAG, jo)) {
                    return;
                }
                if (!String.valueOf(true).equals(JsonUtil.getValueByPath(jo, "data.opResult"))) {
                    return;
                }
                Log.forest("绿色任务🍀报告大人，开通成功(～￣▽￣)～可以愉快的玩耍了");
                jo = new JSONObject(EcoLifeRpcCall.queryHomePage());
                if (!MessageUtil.checkResultCode(TAG, jo)) {
                    return;
                }
                data = jo.getJSONObject("data");
            }
            String dayPoint = data.getString("dayPoint");
            JSONArray actionListVO = data.getJSONArray("actionListVO");
            if (ecoLifeOptions.getValue().contains("dish")) {
                photoGuangPan(dayPoint);
            }
            if (ecoLifeOptions.getValue().contains("tick")) {
                ecoLifeTick(actionListVO, dayPoint);
            }
        } catch (Throwable th) {
            Log.error(TAG, "ecoLife err:");
            Log.printStackTrace(TAG, th);
        }
    }

    /* 绿色行动打卡 */

    private void ecoLifeTick(JSONArray actionListVO, String dayPoint) {
        try {
            String source = "source";
            for (int i = 0; i < actionListVO.length(); i++) {
                JSONObject actionVO = actionListVO.getJSONObject(i);
                JSONArray actionItemList = actionVO.getJSONArray("actionItemList");
                for (int j = 0; j < actionItemList.length(); j++) {
                    JSONObject actionItem = actionItemList.getJSONObject(j);
                    if (!actionItem.has("actionId")) {
                        continue;
                    }
                    if (actionItem.getBoolean("actionStatus")) {
                        continue;
                    }
                    String actionId = actionItem.getString("actionId");
                    String actionName = actionItem.getString("actionName");
                    if ("photoguangpan".equals(actionId)) {
                        continue;
                    }
                    JSONObject jo = new JSONObject(EcoLifeRpcCall.tick(actionId, dayPoint, source));
                    if (MessageUtil.checkResultCode(TAG, jo)) {
                        Log.forest("绿色打卡🍀[" + actionName + "]");
                    }
                    TimeUtil.sleep(500);
                }
            }
        } catch (Throwable th) {
            Log.error(TAG, "ecoLifeTick err:");
            Log.printStackTrace(TAG, th);
        }
    }

    /**
     * 光盘行动
     */
    private void photoGuangPan(String dayPoint) {
        try {
            String source = "renwuGD";
            // 检查今日任务状态
            JSONObject jo = new JSONObject(EcoLifeRpcCall.queryDish(source, dayPoint));
            if (!MessageUtil.checkResultCode(TAG, jo)) {
                return;
            }
            // 更新光盘照片
            Map<String, String> dishImage = new HashMap<>();
            JSONObject data = jo.optJSONObject("data");
            if (data != null) {
                String beforeMealsImageUrl = data.optString("beforeMealsImageUrl");
                String afterMealsImageUrl = data.optString("afterMealsImageUrl");
                if (!StringUtil.isEmpty(beforeMealsImageUrl) && !StringUtil.isEmpty(afterMealsImageUrl)) {
                    Pattern pattern = Pattern.compile("img/(.*)/original");
                    Matcher beforeMatcher = pattern.matcher(beforeMealsImageUrl);
                    if (beforeMatcher.find()) {
                        dishImage.put("BEFORE_MEALS", beforeMatcher.group(1));
                    }
                    Matcher afterMatcher = pattern.matcher(afterMealsImageUrl);
                    if (afterMatcher.find()) {
                        dishImage.put("AFTER_MEALS", afterMatcher.group(1));
                    }
                    TokenConfig.saveDishImage(dishImage);
                }
            }
            if (Objects.equals("SUCCESS", jo.getJSONObject("data").getString("status"))) {
                return;
            }

            dishImage = TokenConfig.getRandomDishImage();
            if (dishImage == null) {
                Log.forest("光盘行动💿请先完成一次光盘打卡");
                return;
            }
            // 上传餐前照片
            jo = new JSONObject(EcoLifeRpcCall.uploadBeforeMealsDishImage(dishImage.get("BEFORE_MEALS"), dayPoint));
            if (!MessageUtil.checkResultCode(TAG, jo)) {
                return;
            }
            // 上传餐后照片
            jo = new JSONObject(EcoLifeRpcCall.uploadAfterMealsDishImage(dishImage.get("AFTER_MEALS"), dayPoint));
            if (!MessageUtil.checkResultCode(TAG, jo)) {
                return;
            }
            // 提交
            jo = new JSONObject(EcoLifeRpcCall.tick("photoguangpan", dayPoint, source));
            if (!MessageUtil.checkResultCode(TAG, jo)) {
                return;
            }
            String toastMsg = jo.getJSONObject("data").getString("toastMsg");
            Toast.show("光盘行动💿打卡完成#" + toastMsg);
            Log.forest("光盘行动💿打卡完成#" + toastMsg + "[" + UserIdMap.getShowName(UserIdMap.getCurrentUid()) + "]");
        } catch (Throwable t) {
            Log.error(TAG, "photoGuangPan err:");
            Log.printStackTrace(TAG, t);
        }
    }

    private void queryUserPatrol() {
        try {
            th:
            do {
                JSONObject jo = new JSONObject(AntForestRpcCall.queryUserPatrol());
                TimeUtil.sleep(500);
                if (!MessageUtil.checkResultCode(TAG, jo)) {
                    return;
                }
                JSONObject resData = new JSONObject(AntForestRpcCall.queryMyPatrolRecord());
                TimeUtil.sleep(500);
                if (resData.optBoolean("canSwitch")) {
                    JSONArray records = resData.getJSONArray("records");
                    for (int i = 0; i < records.length(); i++) {
                        JSONObject record = records.getJSONObject(i);
                        JSONObject userPatrol = record.getJSONObject("userPatrol");
                        if (userPatrol.getInt("unreachedNodeCount") > 0) {
                            if ("silent".equals(userPatrol.getString("mode"))) {
                                JSONObject patrolConfig = record.getJSONObject("patrolConfig");
                                String patrolId = patrolConfig.getString("patrolId");
                                resData = new JSONObject(AntForestRpcCall.switchUserPatrol(patrolId));
                                TimeUtil.sleep(500);
                                if (MessageUtil.checkResultCode(TAG, resData)) {
                                    Log.i("巡护⚖️-切换地图至" + patrolId);
                                }
                                continue th;
                            }
                            break;
                        }
                    }
                }

                JSONObject userPatrol = jo.getJSONObject("userPatrol");
                int currentNode = userPatrol.getInt("currentNode");
                String currentStatus = userPatrol.getString("currentStatus");
                int patrolId = userPatrol.getInt("patrolId");
                JSONObject chance = userPatrol.getJSONObject("chance");
                int leftChance = chance.getInt("leftChance");
                int leftStep = chance.getInt("leftStep");
                int usedStep = chance.getInt("usedStep");
                if ("STANDING".equals(currentStatus)) {
                    if (leftChance > 0) {
                        jo = new JSONObject(AntForestRpcCall.patrolGo(currentNode, patrolId));
                        TimeUtil.sleep(500);
                        patrolKeepGoing(jo.toString(), currentNode, patrolId);
                        continue;
                    } else if (leftStep >= 2000 && usedStep < 10000) {
                        jo = new JSONObject(AntForestRpcCall.exchangePatrolChance(leftStep));
                        TimeUtil.sleep(300);
                        if (MessageUtil.checkResultCode(TAG, jo)) {
                            int addedChance = jo.optInt("addedChance", 0);
                            Log.forest("步数兑换⚖️[巡护次数*" + addedChance + "]");
                            continue;
                        }
                    }
                } else if ("GOING".equals(currentStatus)) {
                    patrolKeepGoing(null, currentNode, patrolId);
                }
                break;
            } while (true);
        } catch (Throwable t) {
            Log.error(TAG, "queryUserPatrol err:");
            Log.printStackTrace(TAG, t);
        }
    }

    private void patrolKeepGoing(String s, int nodeIndex, int patrolId) {
        try {
            do {
                if (s == null) {
                    s = AntForestRpcCall.patrolKeepGoing(nodeIndex, patrolId, "image");
                }
                JSONObject jo = new JSONObject(s);
                if (!MessageUtil.checkResultCode(TAG, jo)) {
                    return;
                }
                JSONArray jaEvents = jo.optJSONArray("events");
                if (jaEvents == null || jaEvents.length() == 0) {
                    return;
                }
                JSONObject userPatrol = jo.getJSONObject("userPatrol");
                int currentNode = userPatrol.getInt("currentNode");
                JSONObject events = jo.getJSONArray("events").getJSONObject(0);
                JSONObject rewardInfo = events.optJSONObject("rewardInfo");
                if (rewardInfo != null) {
                    JSONObject animalProp = rewardInfo.optJSONObject("animalProp");
                    if (animalProp != null) {
                        JSONObject animal = animalProp.optJSONObject("animal");
                        if (animal != null) {
                            Log.forest("巡护森林🏇🏻[" + animal.getString("name") + "碎片]");
                        }
                    }
                }
                if (!"GOING".equals(jo.getString("currentStatus"))) {
                    return;
                }
                JSONObject materialInfo = events.getJSONObject("materialInfo");
                String materialType = materialInfo.optString("materialType", "image");
                s = AntForestRpcCall.patrolKeepGoing(currentNode, patrolId, materialType);
                TimeUtil.sleep(100);
            } while (true);
        } catch (Throwable t) {
            Log.error(TAG, "patrolKeepGoing err:");
            Log.printStackTrace(TAG, t);
        }
    }

    /* 新版保护地主流程：按区域切换，依次执行任务列表(monopolyTasks)、掷骰推进(monopolyPatrol)、
       证书兑换(newMonopolyExchangeTree/preNewMonopolyExchangeTree)，并执行切换地图(switchNewMonopolyMap)；
       全部区域处理完后切回起始区域，不受“自动前进”开关限制 */
    private void monopolyRegionMain() {
        boolean patrolEnabled = monopolyPatrol.getValue();
        boolean tasksEnabled = monopolyTasks.getValue();
        boolean exchangeEnabled = newMonopolyExchangeTree.getValue();
        boolean preExchangeEnabled = preNewMonopolyExchangeTree.getValue();
        boolean switchMapEnabled = switchNewMonopolyMap.getValue();
        if (!patrolEnabled && !tasksEnabled && !exchangeEnabled && !switchMapEnabled) {
            return;
        }
        try {
            JSONObject jo = new JSONObject(AntForestRpcCall.queryMonopolyMapPage());
            if (!MessageUtil.checkResultCode(TAG, jo)) {
                return;
            }
            String currentRegionCode = jo.optString("currentRegionCode", "hongshandongwuyuan");
            String currentMapCode = jo.optString("currentMapCode");
            String regionName = "";
            String regionCode = "";
            String mapNameText = "";
            String mapCode = "";

            JSONArray regionList = jo.optJSONArray("regionList");
            if (regionList != null) {
                for (int i = 0; i < regionList.length(); i++) {
                    JSONObject region = regionList.optJSONObject(i);
                    String regionAvailability = region.optString("regionAvailability");
                    boolean currentRegion = region.optBoolean("currentRegion");
                    if (regionAvailability.equals("AVAILABLE") && currentRegion) {
                        regionName = region.optString("regionName");
                        regionCode = region.optString("regionCode");
                        currentRegionCode = regionCode;
                    }
                }
            }

            JSONArray currentRegionMapList = jo.optJSONArray("currentRegionMapList");
            if (currentRegionMapList != null) {
                for (int i = 0; i < currentRegionMapList.length(); i++) {
                    JSONObject currentRegionMap = currentRegionMapList.optJSONObject(i);
                    boolean currentMap = currentRegionMap.optBoolean("currentMap");
                    String mapAvailability = currentRegionMap.optString("mapAvailability");
                    if (mapAvailability.equals("AVAILABLE") && currentMap) {
                        mapCode = currentRegionMap.optString("mapCode");
                        JSONObject displayInfo = currentRegionMap.optJSONObject("displayInfo");
                        JSONObject mapDisplay = displayInfo != null ? displayInfo.optJSONObject("mapDisplay") : null;
                        mapNameText = mapDisplay != null ? mapDisplay.optString("mapNameText") : mapCode;
                    }
                }
            }
            MONOPOLY_REGION_HSDWY = currentRegionCode;
            currentMapCode = mapCode;

            JSONObject state = new JSONObject(AntForestRpcCall.queryMonopolyEntryInfo());
            if (!MessageUtil.checkResultCode(TAG, state)) {
                return;
            }
            JSONObject regionInfo = state.optJSONObject("regionInfo");
            JSONObject mapInfo = state.optJSONObject("mapInfo");
            JSONObject userInfo = state.optJSONObject("userInfo");
            int totalDiceCount = state.optInt("totalDiceCount");
            if (regionInfo == null || mapInfo == null || userInfo == null) {
                Log.forest("新保护地🌲入口缺少区域、地图或用户状态，跳过本轮");
                return;
            }
            if (isMonopolyClosed(regionInfo) || isMonopolyClosed(mapInfo)) {
                Log.forest("新保护地🌲当前区域或地图不在开放期，跳过当前区域巡护");
            }
            int energyCount = userInfo.optInt("energyCount");
            int stepCount = userInfo.optInt("stepCount");

            // 排行信息(全容错,已按queryMonopolyRanking确认): 累计排名/证书/勋章取TOTAL榜myself,
            // 今日巡护名次/步数/勋章/证书取DAY榜myself, friendRanking各取前3(跳过无数据条目); 任一失败仅略过对应段不中断主流程
            Integer rank = null;
            Integer mapCount = null;
            Integer medalCount = null;
            String totalTop3 = "";
            try {
                JSONObject joRank = new JSONObject(AntForestRpcCall.queryMonopolyRanking("TOTAL"));
                if (MessageUtil.checkResultCode(TAG, joRank)) {
                    JSONObject myself = joRank.optJSONObject("myself");
                    if (myself != null) {
                        if (myself.has("rank")) {
                            rank = myself.optInt("rank");
                        }
                        if (myself.has("mapCount")) {
                            mapCount = myself.optInt("mapCount");
                        }
                        if (myself.has("medalCount")) {
                            medalCount = myself.optInt("medalCount");
                        }
                    }
                    totalTop3 = monopolyTop3Text(joRank.optJSONArray("friendRanking"));
                }
            } catch (Throwable t) {
                Log.printStackTrace(TAG, t);
            }
            Integer dayRank = null;
            Integer dayStepCount = null;
            Integer dayMedalCount = null;
            Integer dayMapCount = null;
            String dayTop3 = "";
            try {
                JSONObject joDayRank = new JSONObject(AntForestRpcCall.queryMonopolyRanking("DAY"));
                if (MessageUtil.checkResultCode(TAG, joDayRank)) {
                    JSONObject dayMyself = joDayRank.optJSONObject("myself");
                    if (dayMyself != null) {
                        if (dayMyself.has("rank")) {
                            dayRank = dayMyself.optInt("rank");
                        }
                        if (dayMyself.has("stepCount")) {
                            dayStepCount = dayMyself.optInt("stepCount");
                        }
                        if (dayMyself.has("medalCount")) {
                            dayMedalCount = dayMyself.optInt("medalCount");
                        }
                        if (dayMyself.has("mapCount")) {
                            dayMapCount = dayMyself.optInt("mapCount");
                        }
                    }
                    dayTop3 = monopolyTop3Text(joDayRank.optJSONArray("friendRanking"));
                }
            } catch (Throwable t) {
                Log.printStackTrace(TAG, t);
            }

            StringBuilder monopolyInfo = new StringBuilder("新保护地🌲[" + UserIdMap.getShowName(UserIdMap.getCurrentUid()) + "]巡护[" + regionName + "]地图[" + mapNameText + "(" + currentMapCode + ")]累计排名" + n(rank) + "证书" + n(mapCount) + "勋章" + n(medalCount) + "总能量" + energyCount + "g总步数" + stepCount + "掷骰子剩余" + totalDiceCount);
            if (dayRank != null || dayStepCount != null || dayMedalCount != null || dayMapCount != null) {
                monopolyInfo.append(";今日巡护第").append(n(dayRank)).append("名").append(n(dayStepCount)).append("步/勋章").append(n(dayMedalCount)).append("/证书").append(n(dayMapCount));
            }
            if (!dayTop3.isEmpty()) {
                monopolyInfo.append(";今日前三").append(dayTop3);
            }
            if (!totalTop3.isEmpty()) {
                monopolyInfo.append(";累计前三").append(totalTop3);
            }
            Log.info(monopolyInfo.toString());
            DashboardState.putFields("protectCerts", mapCount, "protectMedals", medalCount, "protectRank", rank);

            if (switchMapEnabled) {
                // 从第一张地图起依次检测: ownedCreatureCount达到totalCreatureCount且creatureList全部达到maxLevel视为已满级, 找第一张未达成的AVAILABLE地图
                String targetRegionCode = currentRegionCode;
                String targetMapCode = null;
                String targetMapName = "";
                String targetRegionName = "";
                String targetReason = "";
                boolean crossRegion = false;
                StringBuilder detectDetail = new StringBuilder();
                if (currentRegionMapList != null) {
                    for (int i = 0; i < currentRegionMapList.length(); i++) {
                        JSONObject mapItem = currentRegionMapList.optJSONObject(i);
                        // 仅检测可保护(AVAILABLE)的地图, PREPARING等状态直接跳过
                        if (mapItem == null || !"AVAILABLE".equals(mapItem.optString("mapAvailability"))) {
                            continue;
                        }
                        int ownedCreatureCount = mapItem.optInt("ownedCreatureCount");
                        int totalCreatureCount = mapItem.optInt("totalCreatureCount");
                        boolean allCollected = totalCreatureCount > 0 && ownedCreatureCount >= totalCreatureCount;
                        JSONArray creatureList = mapItem.optJSONArray("creatureList");
                        // 必须逐只核对到level达到maxLevel, 动物列表为空/缺失时不能视为满级
                        boolean allMaxLevel = creatureList != null && creatureList.length() > 0;
                        StringBuilder notMaxNames = new StringBuilder();
                        if (creatureList != null) {
                            for (int j = 0; j < creatureList.length(); j++) {
                                JSONObject creature = creatureList.optJSONObject(j);
                                if (creature == null) {
                                    continue;
                                }
                                if (creature.optInt("level") < creature.optInt("maxLevel")) {
                                    allMaxLevel = false;
                                    if (notMaxNames.length() > 0) {
                                        notMaxNames.append(",");
                                    }
                                    notMaxNames.append(creature.optString("creatureName"));
                                }
                            }
                        }
                        detectDetail.append(mapItem.optString("mapCode")).append(":")
                                .append(ownedCreatureCount).append("/").append(totalCreatureCount)
                                .append(allMaxLevel ? "满级" : "未满级[" + notMaxNames + "]");
                        // 收集数达到总数 且 每只动物等级都达到maxLevel, 两个条件同时满足才跳过该图检测下一张
                        if (allCollected && allMaxLevel) {
                            continue;
                        }
                        targetMapCode = mapItem.optString("mapCode");
                        JSONObject targetDisplay = mapItem.optJSONObject("displayInfo");
                        JSONObject targetMapDisplay = targetDisplay == null ? null : targetDisplay.optJSONObject("mapDisplay");
                        targetMapName = targetMapDisplay == null ? targetMapCode : targetMapDisplay.optString("mapNameText", targetMapCode);
                        targetReason = "动物" + ownedCreatureCount + "/" + totalCreatureCount
                                + (allMaxLevel ? "已满级" : "未满级[" + notMaxNames + "]");
                        break;
                    }
                }
                // 调试日志: 输出各图完成度与选中目标, 需要排查时再放开
                //Log.forest("新保护地🌲切换检测" + (detectDetail.length() == 0 ? "无地图数据" : detectDetail.toString()
                // 当前地区所有AVAILABLE地图均已收集满级: 若仍有未开放(PREPARING等)地图则等待, 只有lv1至最后一张地图全部完成才切换到下一个保护区
                boolean hasUnavailableMap = false;
                int lastMapLevel = 0;
                if (targetMapCode == null && currentRegionMapList != null) {
                    for (int i = 0; i < currentRegionMapList.length(); i++) {
                        JSONObject mapItem = currentRegionMapList.optJSONObject(i);
                        if (mapItem == null) {
                            continue;
                        }
                        int mapLevel = mapItem.optInt("level", 0);
                        if (mapLevel > lastMapLevel) {
                            lastMapLevel = mapLevel;
                        }
                        if (!"AVAILABLE".equals(mapItem.optString("mapAvailability"))) {
                            hasUnavailableMap = true;
                        }
                    }
                }
                boolean nextRegionAvailable = false;
                boolean hasOtherRegion = false;
                String nextRegionName = "";
                String nextRegionStatus = "";
                if (targetMapCode == null && !hasUnavailableMap && lastMapLevel > 0 && regionList != null) {
                    // 当前地区lv1至最后一张地图全部收集满级且均已开放, 切换到下一个保护区(按区域切换, 不再推算首张地图)
                    for (int i = 0; i < regionList.length(); i++) {
                        JSONObject region = regionList.optJSONObject(i);
                        if (region == null) {
                            continue;
                        }
                        String nextRegionCode = region.optString("regionCode");
                        if (currentRegionCode.equals(nextRegionCode)) {
                            continue;
                        }
                        // 记录第一个其他保护区的名称和状态(无论是否开放)
                        hasOtherRegion = true;
                        nextRegionName = region.optString("regionName", "");
                        nextRegionStatus = region.optString("regionAvailability");
                        // 仅切换到已开放(AVAILABLE)的保护区, PREPARING等状态跳过
                        if (!"AVAILABLE".equals(nextRegionStatus)) {
                            continue;
                        }
                        nextRegionAvailable = true;
                        targetRegionCode = nextRegionCode;
                        crossRegion = true;
                        targetRegionName = nextRegionName;
                        targetReason = "当前地区lv1至lv" + lastMapLevel + "均已收集满级";
                        break;
                    }
                }
                if (targetMapCode == null && !crossRegion) {
                    if (lastMapLevel == 0) {
                        Log.forest("新保护地🌲当前地区无地图数据，跳过切换检测");
                    } else if (hasUnavailableMap) {
                        Log.forest("新保护地🌲当前地区已开放地图均已收集满级，后续地图未开放，等待不切换");
                    } else if (!hasOtherRegion) {
                        Log.forest("新保护地🌲当前地区lv1至lv" + lastMapLevel + "均已收集满级，暂无后续保护区");
                    } else if (!nextRegionAvailable) {
                        Log.forest("新保护地🌲当前地区lv1至lv" + lastMapLevel + "均已收集满级，下一保护区["
                                + nextRegionName + "]状态" + nextRegionStatus + "尚未开放，等待不切换");
                    } else {
                        Log.forest("新保护地🌲所有保护区地图动物均已收集且满级，无需切换");
                    }
                } else if (!crossRegion && targetRegionCode.equals(currentRegionCode) && targetMapCode.equals(currentMapCode)) {
                } else {
                    JSONObject switchJo;
                    if (crossRegion) {
                        Log.forest("新保护地🌲" + targetReason + "，切换到保护区[" + targetRegionName + "]("
                                + targetRegionCode + ")，开始切换");
                        switchJo = new JSONObject(AntForestRpcCall.switchMonopolyRegion(targetRegionCode));
                    } else {
                        Log.forest("新保护地🌲目标地图[" + targetMapName + "(" + targetMapCode + ")]" + targetReason + "开始切换");
                        switchJo = new JSONObject(AntForestRpcCall.switchMonopolyMap(targetMapCode, targetRegionCode));
                    }
                    if (MessageUtil.checkResultCode(TAG, switchJo)) {
                        if (crossRegion) {
                            Log.forest("新保护地🌲已切换保护区[" + targetRegionName + "](" + targetRegionCode + ")继续巡护");
                            // 区域切换成功后查询地图页, 取新区域当前的默认地图
                            JSONObject regionMapJo = new JSONObject(AntForestRpcCall.queryMonopolyMapPage());
                            if (MessageUtil.checkResultCode(TAG, regionMapJo)) {
                                String nowRegionCode = regionMapJo.optString("currentRegionCode");
                                String nowMapCode = regionMapJo.optString("currentMapCode");
                                if (targetRegionCode.equals(nowRegionCode)) {
                                    Log.forest("新保护地🌲切换后当前保护区[" + targetRegionName + "](" + nowRegionCode + ")，当前地图控制码" + nowMapCode);
                                } else {
                                    Log.forest("新保护地🌲切换后当前保护区变为[" + nowRegionCode + "]，与目标[" + targetRegionCode + "]不一致");
                                }
                            } else {
                                Log.forest("新保护地🌲切换保护区后查询地图页失败");
                            }
                        } else {
                            Log.forest("新保护地🌲已切换到地图[" + targetMapName + "(" + targetMapCode + ")]继续巡护");
                        }
                        // 切换成功后重新查询入口信息, 新state的regionInfo.regionCode即为新区域, 本轮继续按新地图巡护
                        state = new JSONObject(AntForestRpcCall.queryMonopolyEntryInfo());
                        if (!MessageUtil.checkResultCode(TAG, state)) {
                            return;
                        }
                        regionInfo = state.optJSONObject("regionInfo");
                        mapInfo = state.optJSONObject("mapInfo");
                        userInfo = state.optJSONObject("userInfo");
                        if (regionInfo == null || mapInfo == null || userInfo == null) {
                            Log.forest("新保护地🌲切换后入口缺少区域、地图或用户状态，跳过本轮");
                            return;
                        }
                        if (isMonopolyClosed(regionInfo) || isMonopolyClosed(mapInfo)) {
                            Log.forest("新保护地🌲切换后的区域或地图不在开放期，跳过当前区域巡护");
                        }
                    }
                }
            }

            regionCode = regionInfo.optString("regionCode");

            // 记录本轮起始区域与地图：所有区域处理完后切回这里
            String originalRegionCode = regionCode;
            String originalMapCode = currentMapCode;
            try {
                JSONObject loopMapJo = new JSONObject(AntForestRpcCall.queryMonopolyMapPage());
                if (MessageUtil.checkResultCode(TAG, loopMapJo)) {
                    String nowRegionCode = loopMapJo.optString("currentRegionCode");
                    if (!nowRegionCode.isEmpty()) {
                        originalRegionCode = nowRegionCode;
                    }
                    String nowMapCode = loopMapJo.optString("currentMapCode");
                    if (!nowMapCode.isEmpty()) {
                        originalMapCode = nowMapCode;
                    }
                    regionList = loopMapJo.optJSONArray("regionList");
                }
            } catch (Throwable t) {
                Log.printStackTrace(TAG, t);
            }

            // 只开启了切换地图时不必再按区域处理
            if (!patrolEnabled && !tasksEnabled && !exchangeEnabled) {
                return;
            }
            // 按区域依次完成：任务列表领奖 → 掷骰 → 证书兑换(含提前兑换)，全部区域结束后切回起始区域
            if (!Thread.currentThread().isInterrupted()) {
                monopolyRunRegions(regionList, originalRegionCode, originalMapCode, tasksEnabled, patrolEnabled, exchangeEnabled, preExchangeEnabled);
            }
        } catch (Throwable t) {
            Log.error(TAG, "monopolyRegionMain err:");
            Log.printStackTrace(TAG, t);
        }
    }

    /* 新版保护地：在当前区域领取首页机会并用完骰子（含事件确认与任务补跑）；返回即本区域结束 */
    private void monopolyDiceLoop(JSONObject state, boolean guideRoll, String regionCode, boolean tasksEnabled, String mapName) {
        try {
            JSONObject pendingEvent = state.optJSONObject("eventInfo");

            // 首页道具：领取当日巡护机会（骰子）
            JSONObject props = new JSONObject(AntForestRpcCall.triggerMonopolyHomeProps());
            if (!MessageUtil.checkResultCode(TAG, props)) {
                return;
            }
            state = new JSONObject(AntForestRpcCall.queryMonopolyEntryInfo());
            if (!MessageUtil.checkResultCode(TAG, state)) {
                return;
            }
            if (pendingEvent == null) {
                pendingEvent = state.optJSONObject("eventInfo");
            }

            // 掷骰会解锁新任务，所以骰子用完后需要再补跑一次任务
            boolean tasksMayHaveChanged = false;
            Set<String> confirmedEvents = new HashSet<>();
            while (!Thread.currentThread().isInterrupted()) {
                JSONObject event = pendingEvent;
                if (event != null && event.optBoolean("needConfirm")) {
                    String eventId = event.optString("eventId");
                    String eventType = event.optString("eventType");
                    String actionKey = "CHARITY".equals(eventType) ? "confirm" : ("SPECIAL".equals(eventType) ? "skip" : null);
                    JSONObject displayInfo = event.optJSONObject("displayInfo");
                    if (eventId.isEmpty() || actionKey == null || displayInfo == null || !"SINGLE_ACTION_CONFIRM".equals(displayInfo.optString("flowType"))) {
                        Log.forest("新保护地🌲事件缺少可执行决策，保留当前事件[" + eventId + "]");
                        return;
                    }
                    if (confirmedEvents.contains(eventId)) {
                        Log.forest("新保护地🌲事件[" + eventId + "]已提交确认，等待后续调度刷新");
                        return;
                    }
                    JSONObject confirmation = new JSONObject(AntForestRpcCall.confirmMonopolyEvent(eventId, actionKey));
                    if (!MessageUtil.checkResultCode(TAG, confirmation)) {
                        return;
                    }
                    confirmedEvents.add(eventId);
                    Log.forest("新保护地🌲事件[" + eventId + "]已确认");
                    if (confirmation.has("eventResult")) {
                        JSONArray eventResult = confirmation.optJSONArray("eventResult");
                        if (eventResult != null) {
                            for (int i = 0; i < eventResult.length(); i++) {
                                JSONObject Result = eventResult.optJSONObject(i);
                                if (Result == null) {
                                    continue;
                                }
                                String rewardCode = Result.optString("rewardCode");
                                String resultType = Result.optString("resultType");
                                JSONObject rewardDisplay = Result.optJSONObject("displayInfo");
                                JSONObject triggerData = Result.optJSONObject("triggerData");
                                int energy = triggerData != null ? triggerData.optInt("energy") : 0;
                                if (rewardCode.contains("energy")) {
                                    Log.forest("新保护地🌲掷骰事件领取[" + rewardCode + "]" + energy + "g能量");
                                    Toast.show("新保护地🌲掷骰事件领取" + energy + "g能量");
                                    Statistics.addData(Statistics.DataType.COLLECTED, energy);
                                } else if ("CREATURE".equals(resultType)) {
                                    // 动物伙伴：displayInfo.titleText 如"获得新动物伙伴"，creatureCode 形如 区域#物种
                                    String creature = monopolyCreatureName(state, Result.optString("creatureCode"));
                                    String text = rewardDisplay != null ? rewardDisplay.optString("titleText") : "";
                                    String levelText = " Lv" + Result.optInt("creatureLevel")
                                            + (Result.optBoolean("creatureLevelUp") ? "(升级)" : "");
                                    Log.forest("新保护地🌲掷骰事件领取[动物伙伴]" + text + " " + creature + levelText);
                                    Toast.show("新保护地🌲掷骰事件" + text + " " + creature + levelText);
                                } else if ("MEDAL".equals(resultType)) {
                                    // 勋章：displayInfo.titleText 如"恭喜获得勋章"，contentText 如"你已成为「巡护先锋」"
                                    String text = rewardDisplay != null ? rewardDisplay.optString("titleText") : "";
                                    String content = rewardDisplay != null ? rewardDisplay.optString("contentText") : "";
                                    Log.forest("新保护地🌲掷骰事件领取[勋章]" + text + (content.isEmpty() ? "" : " " + content));
                                    Toast.show("新保护地🌲掷骰事件" + text);
                                } else {
                                    String tag = rewardCode.isEmpty() ? resultType : rewardCode;
                                    Log.forest("新保护地🌲掷骰事件领取[" + tag + "]");
                                }
                            }
                        }
                    }
                    state = new JSONObject(AntForestRpcCall.queryMonopolyEntryInfo());
                    if (!MessageUtil.checkResultCode(TAG, state)) {
                        return;
                    }
                    pendingEvent = state.optJSONObject("eventInfo");
                    continue;
                }

                int diceCount = state.optInt("totalDiceCount", -1);
                if (diceCount < 0) {
                    Log.forest("新保护地🌲响应缺少可用骰子数量，跳过本轮");
                    return;
                }
                if (diceCount == 0) {
                    if (tasksEnabled && tasksMayHaveChanged) {
                        monopolyTaskByRegion(regionCode, MONOPOLY_TASK_SCENE_HSDWY);
                        tasksMayHaveChanged = false;
                        state = new JSONObject(AntForestRpcCall.queryMonopolyEntryInfo());
                        if (!MessageUtil.checkResultCode(TAG, state)) {
                            return;
                        }
                        pendingEvent = state.optJSONObject("eventInfo");
                        continue;
                    }
                    return;
                }

                JSONObject currentUserInfo = state.optJSONObject("userInfo");
                int previousSteps = currentUserInfo == null ? -1 : currentUserInfo.optInt("stepCount", -1);
                JSONObject roll = new JSONObject(AntForestRpcCall.rollMonopolyDice(guideRoll));
                if (!MessageUtil.checkResultCode(TAG, roll)) {
                    return;
                }
                guideRoll = false;
                pendingEvent = roll.optJSONObject("eventInfo");
                JSONObject rollUserInfo = roll.optJSONObject("userInfo");
                int steps = rollUserInfo == null ? -1 : rollUserInfo.optInt("stepCount", -1);
                // 骰子数、步数、事件三者都没变化，说明服务端没受理，留到下次调度重试
                if (roll.optInt("totalDiceCount", -1) == diceCount && steps == previousSteps && pendingEvent == null) {
                    Log.forest("新保护地🌲掷骰后未确认状态变化，保留后续调度");
                    return;
                }
                tasksMayHaveChanged = true;
                Log.forest("新保护地🌲在地图[" + mapName + "]掷骰[" + roll.optInt("diceNumber") + "]剩余" + roll.optInt("totalDiceCount") + "次");
                TimeUtil.sleep(500);
                state = new JSONObject(AntForestRpcCall.queryMonopolyEntryInfo());
                if (!MessageUtil.checkResultCode(TAG, state)) {
                    return;
                }
                if (pendingEvent == null) {
                    pendingEvent = state.optJSONObject("eventInfo");
                }
            }
        } catch (Throwable t) {
            Log.error(TAG, "monopolyDiceLoop err:");
            Log.printStackTrace(TAG, t);
        }
    }

    /* 新版保护地：从入口响应取当前地图名称（顶层 displayInfo.mapDisplay.mapNameText，
       兼容 mapInfo.displayInfo 内的旧结构），取不到时退回地图编码 */
    private static String monopolyMapName(JSONObject state) {
        JSONObject userInfo = state.optJSONObject("userInfo");
        String mapCode = userInfo == null ? "" : userInfo.optString("currentMapCode");
        String mapName = monopolyMapNameText(state.optJSONObject("displayInfo"));
        if (mapName.isEmpty()) {
            JSONObject mapInfo = state.optJSONObject("mapInfo");
            mapName = monopolyMapNameText(mapInfo == null ? null : mapInfo.optJSONObject("displayInfo"));
        }
        return mapName.isEmpty() ? mapCode : mapName;
    }

    private static String monopolyMapNameText(JSONObject displayInfo) {
        JSONObject mapDisplay = displayInfo == null ? null : displayInfo.optJSONObject("mapDisplay");
        return mapDisplay == null ? "" : mapDisplay.optString("mapNameText");
    }

    /* 新版保护地：按 creatureCode 从入口响应动物列表取中文名，取不到时退回编码中 # 后的物种段 */
    private static String monopolyCreatureName(JSONObject state, String creatureCode) {
        String code = creatureCode == null ? "" : creatureCode;
        if (state != null && !code.isEmpty()) {
            JSONObject mapInfo = state.optJSONObject("mapInfo");
            String name = monopolyCreatureNameInList(mapInfo == null ? null : mapInfo.optJSONArray("creatureList"), code);
            if (name.isEmpty()) {
                name = monopolyCreatureNameInList(state.optJSONArray("creatureList"), code);
            }
            if (!name.isEmpty()) {
                return name;
            }
        }
        return code.contains("#") ? code.substring(code.indexOf('#') + 1) : code;
    }

    private static String monopolyCreatureNameInList(JSONArray creatureList, String creatureCode) {
        if (creatureList != null) {
            for (int i = 0; i < creatureList.length(); i++) {
                JSONObject creature = creatureList.optJSONObject(i);
                if (creature != null && creatureCode.equals(creature.optString("creatureCode"))) {
                    return creature.optString("creatureName", "");
                }
            }
        }
        return "";
    }

    /* 新版保护地：按区域依次完成 任务列表领奖 → 掷骰 → 证书兑换(含提前兑换)，全部结束后切回起始区域 */
    private void monopolyRunRegions(JSONArray regionList, String originalRegionCode, String originalMapCode,
                                    boolean tasksEnabled, boolean patrolEnabled, boolean exchangeEnabled, boolean preExchangeEnabled) {
        LinkedHashSet<String> availableRegions = monopolyAvailableRegions(regionList, originalRegionCode);
        LinkedHashSet<String> regions = new LinkedHashSet<>(availableRegions);
        // 提前兑换未开始保护地证书时，未开放区域也要进入兑换
        if (exchangeEnabled && preExchangeEnabled && regionList != null) {
            for (int i = 0; i < regionList.length(); i++) {
                JSONObject region = regionList.optJSONObject(i);
                if (region == null) {
                    continue;
                }
                String code = region.optString("regionCode");
                if (!code.isEmpty()) {
                    regions.add(code);
                }
            }
        }
        boolean switched = false;
        try {
            for (String region : regions) {
                if (Thread.currentThread().isInterrupted()) {
                    break;
                }
                boolean available = availableRegions.contains(region);
                JSONObject state;
                String regionName;
                if (region.equals(originalRegionCode)) {
                    state = new JSONObject(AntForestRpcCall.queryMonopolyEntryInfo());
                    if (!MessageUtil.checkResultCode(TAG, state)) {
                        continue;
                    }
                    regionName = monopolyRegionName(regionList, region);
                } else {
                    JSONObject switchJo = new JSONObject(AntForestRpcCall.switchMonopolyRegion(region));
                    if (!MessageUtil.checkResultCode(TAG, switchJo)) {
                        Log.error("新保护地🌲区域处理：切换到[" + region + "]失败，跳过");
                        continue;
                    }
                    switched = true;
                    JSONObject mapJo = new JSONObject(AntForestRpcCall.queryMonopolyMapPage());
                    if (!MessageUtil.checkResultCode(TAG, mapJo)) {
                        continue;
                    }
                    if (!region.equals(mapJo.optString("currentRegionCode"))) {
                        Log.i("新保护地🌲区域处理：切换到[" + region + "]未生效，跳过");
                        continue;
                    }
                    state = new JSONObject(AntForestRpcCall.queryMonopolyEntryInfo());
                    if (!MessageUtil.checkResultCode(TAG, state)) {
                        continue;
                    }
                    JSONObject userInfo = state.optJSONObject("userInfo");
                    if (userInfo == null || !region.equals(userInfo.optString("currentRegionCode"))) {
                        Log.i("新保护地🌲区域处理：切换到[" + region + "]未生效，跳过");
                        continue;
                    }
                    regionName = monopolyRegionName(mapJo.optJSONArray("regionList"), region);
                    Log.i("新保护地🌲区域处理：已切换到[" + region + "](" + regionName + ")");
                }

                JSONObject regionInfo = state.optJSONObject("regionInfo");
                JSONObject mapInfo = state.optJSONObject("mapInfo");
                boolean open = regionInfo != null && mapInfo != null
                        && !isMonopolyClosed(regionInfo) && !isMonopolyClosed(mapInfo);

                // 第1步：本区域任务列表领奖/完成任务
                if (available && open && tasksEnabled) {
                    monopolyTaskByRegion(region, MONOPOLY_TASK_SCENE_HSDWY);
                }

                // 第2步：本区域掷骰（含事件确认与任务补跑），受“自动前进”开关控制
                if (available && open && patrolEnabled) {
                    JSONObject userInfo = state.optJSONObject("userInfo");
                    boolean guideRoll = userInfo != null && userInfo.optBoolean("firstEnterMonopoly");
                    monopolyDiceLoop(state, guideRoll, region, tasksEnabled, monopolyMapName(state));
                }

                // 第3步：本区域证书兑换（提前兑换未开放地图由 exchangeMonopolyRegionCertificates 内部判定）
                if (exchangeEnabled) {
                    JSONObject mapJo = new JSONObject(AntForestRpcCall.queryMonopolyMapPage());
                    if (!MessageUtil.checkResultCode(TAG, mapJo)) {
                        continue;
                    }
                    exchangeMonopolyRegionCertificates(mapJo.optJSONArray("currentRegionMapList"), regionName);
                }
            }
        } catch (Throwable t) {
            Log.error(TAG, "monopolyRunRegions err:");
            Log.printStackTrace(TAG, t);
        } finally {
            if (switched) {
                restoreMonopolyRegion(originalRegionCode, originalMapCode);
            }
        }
    }

    /* 新版保护地：从 regionList 取区域名称，取不到时退回区域编码 */
    private static String monopolyRegionName(JSONArray regionList, String regionCode) {
        if (regionList != null) {
            for (int i = 0; i < regionList.length(); i++) {
                JSONObject region = regionList.optJSONObject(i);
                if (region == null) {
                    continue;
                }
                if (regionCode.equals(region.optString("regionCode"))) {
                    return region.optString("regionName", regionCode);
                }
            }
        }
        return regionCode;
    }

    /* 新版保护地：恢复原区域与原地图（分区域前进结束后调用） */
    private void restoreMonopolyRegion(String regionCode, String mapCode) {
        try {
            JSONObject restoreRegionJo = new JSONObject(AntForestRpcCall.switchMonopolyRegion(regionCode));
            if (!MessageUtil.checkResultCode(TAG, restoreRegionJo)) {
                Log.error("新保护地🌲分区域前进完成，但恢复原区域[" + regionCode + "]失败");
                return;
            }
            JSONObject restoreMapJo = new JSONObject(AntForestRpcCall.queryMonopolyMapPage());
            if (!MessageUtil.checkResultCode(TAG, restoreMapJo)) {
                Log.error("新保护地🌲分区域前进完成，已恢复原区域[" + regionCode + "]，但查询地图页失败");
                return;
            }
            String nowRegionCode = restoreMapJo.optString("currentRegionCode");
            String nowMapCode = restoreMapJo.optString("currentMapCode");
            if (!regionCode.equals(nowRegionCode)) {
                Log.i("新保护地🌲分区域前进完成，但恢复原区域[" + regionCode + "]未生效，当前区域[" + nowRegionCode + "]");
            } else if (!mapCode.isEmpty() && !mapCode.equals(nowMapCode)) {
                JSONObject restoreJo = new JSONObject(AntForestRpcCall.switchMonopolyMap(mapCode, regionCode));
                if (MessageUtil.checkResultCode(TAG, restoreJo)) {
                    Log.i("新保护地🌲分区域前进完成，已恢复原区域[" + regionCode + "]与原地图" + mapCode);
                } else {
                    Log.error("新保护地🌲分区域前进完成，已恢复原区域，但恢复原地图[" + mapCode + "]失败，当前地图" + nowMapCode);
                }
            } else {
                Log.i("新保护地🌲分区域前进完成，已恢复原区域[" + regionCode + "]");
            }
        } catch (Throwable t) {
            Log.forest("新保护地🌲分区域前进完成，但恢复原区域[" + regionCode + "]异常");
            Log.printStackTrace(TAG, t);
        }
    }


    /* 兑换指定区域地图列表中未兑换(PENDING)的证书；preNewMonopolyExchangeTree开启时不受地图开放状态限制 */
    private void exchangeMonopolyRegionCertificates(JSONArray currentRegionMapList, String regionName) {
        try {
            if (currentRegionMapList == null) {
                return;
            }
            boolean allowUnavailable = preNewMonopolyExchangeTree.getValue();
            for (int i = 0; i < currentRegionMapList.length(); i++) {
                JSONObject currentRegionMap = currentRegionMapList.optJSONObject(i);
                if (currentRegionMap == null) {
                    continue;
                }
                // certificateStatus: PENDING=证书未兑换(未保护) OBTAINED=已兑换(已保护)
                if (!"PENDING".equals(currentRegionMap.optString("certificateStatus"))) {
                    continue;
                }
                if (!"AVAILABLE".equals(currentRegionMap.optString("mapAvailability")) && !allowUnavailable) {
                    continue;
                }
                String mapCode = currentRegionMap.optString("mapCode");
                int projectId = extractMonopolyProjectId(currentRegionMap.optJSONObject("displayInfo"));
                if (projectId <= 0) {
                    continue;
                }
                JSONObject exchangeRes = new JSONObject(AntForestRpcCall.newMonopolyExchangeTree(projectId));
                // exchangeTree响应为header/resData网关包装，resultCode与userCertificate都在resData内
                if (!MessageUtil.checkResultCode(TAG, exchangeRes)) {
                    return;
                }
                JSONObject cert = exchangeRes.optJSONObject("userCertificate");
                String levelName = "";
                String subName = "";
                int level = 0;
                if (cert != null) {
                    JSONObject extendInfo = cert.optJSONObject("extendInfo");
                    if (extendInfo != null) {
                        level = extendInfo.optInt("level");
                        levelName = extendInfo.optString("levelName");
                        subName = extendInfo.optString("subName");
                    }
                }
                if ("SUCCESS".equalsIgnoreCase(exchangeRes.optString("resultCode"))) {
                    Log.forest("新保护地🌲[" + regionName + "-" + mapCode + "]证书兑换[" + levelName + "]LV" + level + "(" + subName + ")");
                } else {
                    Log.forest("新保护地🌲[" + regionName + "-" + mapCode + "]证书兑换失败 projectId=" + projectId + " " + exchangeRes.optString("resultDesc"));
                }
                TimeUtil.sleep(500);
            }
        } catch (Throwable t) {
            Log.error(TAG, "exchangeMonopolyRegionCertificates err:");
            Log.printStackTrace(TAG, t);
        }
    }

    /* 从新版保护地地图 displayInfo 的跳转链接中提取projectId（数字，兼容URL编码 %3D 形式），取不到返回0 */
    private int extractMonopolyProjectId(JSONObject displayInfo) {
        if (displayInfo == null) {
            return 0;
        }
        JSONObject mapDisplay = displayInfo.optJSONObject("mapDisplay");
        if (mapDisplay == null) {
            return 0;
        }
        String url = mapDisplay.optString("lockedRedirectUrl");
        Matcher matcher = Pattern.compile("projectId(?:%3D|=)(\\d+)").matcher(url);
        if (matcher.find()) {
            return Integer.parseInt(matcher.group(1));
        }
        return 0;
    }


    /* 新版保护地：区域/地图是否未开放或已结束（缺少日期字段视为一直开放） */
    private boolean isMonopolyClosed(JSONObject activity) {
        long now = System.currentTimeMillis();
        long start = parseMonopolyDate(activity.optString("startDate"));
        long end = parseMonopolyDate(activity.optString("endDate"));
        return (start > 0 && now < start) || (end > 0 && now >= end);
    }

    /* 解析新版保护地的 "yyyy-MM-dd HH:mm:ss" 时间串（东八区），解析失败返回 0 */
    private long parseMonopolyDate(String date) {
        if (StringUtil.isEmpty(date)) {
            return 0L;
        }
        try {
            SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA);
            format.setTimeZone(TimeZone.getTimeZone("Asia/Shanghai"));
            format.setLenient(false);
            Date parsed = format.parse(date);
            return parsed == null ? 0L : parsed.getTime();
        } catch (ParseException e) {
            return 0L;
        }
    }

    /* 新版保护地部分接口的响应会被包在 resData 里 */
    private JSONObject monopolyResponse(String raw) throws JSONException {
        JSONObject jo = new JSONObject(raw);
        JSONObject resData = jo.optJSONObject("resData");
        return resData == null ? jo : resData;
    }

    /* 新版保护地：从地图页 regionList 提取开放区域（当前区域排最前） */
    private static LinkedHashSet<String> monopolyAvailableRegions(JSONArray regionList, String currentRegionCode) {
        LinkedHashSet<String> regions = new LinkedHashSet<>();
        if (!currentRegionCode.isEmpty()) {
            regions.add(currentRegionCode);
        }
        if (regionList != null) {
            for (int i = 0; i < regionList.length(); i++) {
                JSONObject region = regionList.optJSONObject(i);
                if (region == null) {
                    continue;
                }
                if ("AVAILABLE".equals(region.optString("regionAvailability"))) {
                    String code = region.optString("regionCode");
                    if (!code.isEmpty()) {
                        regions.add(code);
                    }
                }
            }
        }
        return regions;
    }

    /* 新版保护地：处理单个区域的任务列表，失败不中断其他区域 */
    private boolean monopolyTaskByRegion(String regionCode, String sceneCode) {
        try {
            JSONObject jo = monopolyResponse(AntForestRpcCall.listMonopolyTasks(regionCode, sceneCode));
            if (!MessageUtil.checkSuccess(TAG, jo)) {
                return false;
            }
            JSONArray taskInfoList = jo.optJSONArray("taskInfoList");
            if (taskInfoList == null) {
                Log.forest("新保护地🌲区域[" + regionCode + "]任务列表为空，跳过");
                return false;
            }
            Set<String> delegatedKeys = new LinkedHashSet<>();
            for (int i = 0; i < taskInfoList.length(); i++) {
                JSONObject task = taskInfoList.optJSONObject(i);
                JSONObject taskBaseInfo = task.getJSONObject("taskBaseInfo");
                JSONObject bizInfo = new JSONObject(taskBaseInfo.getString("bizInfo"));
                String taskTitle = bizInfo.getString("taskTitle");
                String taskStatus = taskBaseInfo.optString("taskStatus");
                String taskType = taskBaseInfo.optString("taskType");
                JSONObject taskRights = task.optJSONObject("taskRights");
                int rightsTimes = taskRights != null ? taskRights.optInt("rightsTimes", 0) : 0;
                int rightsTimesLimit = taskRights != null ? taskRights.optInt("rightsTimesLimit", 0) : 0;

                //第1步：可领奖任务优先领奖
                if (taskStatus.equals("FINISHED")) {
                    monopolyReceiveTaskAward(taskType, sceneCode, taskTitle);
                    continue;
                }
                //第2步：黑名单任务跳过（游戏/跳转第三方任务由 TaskAlternative 执行一次后跳过）
                if (MonopolyTaskList.getValue().contains(taskTitle)) {
                    if (TaskAlternative.handleGameTask(new TaskAlternative.GameTask("MonopolyTaskList",
                            taskTitle, bizInfo.optString("desc", bizInfo.optString("taskDesc")),
                            //保护地任务链接字段是 taskJumpUrl，兼容旧结构回落 targetUrl
                            TaskAlternative.firstNonEmpty(bizInfo.optString("taskJumpUrl"),
                                    bizInfo.optString("targetUrl")), taskStatus)
                            .bizKey(taskType)
                            .taskRemain(Math.max(0, taskBaseInfo.optInt("taskRequire", 0) - taskBaseInfo.optInt("taskProgress", 0)))
                            .taskPlayType(taskBaseInfo.optString("taskPlayType", taskBaseInfo.optString("taskProdPlayType")))
                            .taskMode(taskBaseInfo.optString("taskMode"))
                            .taskSceneCode(sceneCode)
                            .scene(sceneCode, "ANTFOREST")
                            .version(AntForestRpcCall.VERSION))) {
                        delegatedKeys.add(taskType);
                    }
                    continue;
                }
                if (taskStatus.equals("RECEIVED")) {
                    continue;
                }
                if (taskStatus.equals("TODO")) {
                    //第4步：「去保护/了解保护地」类任务先按跳转链接模拟打开保护地兑换页，再走兜底完成
                    monopolyVisitProtectExchange(bizInfo, taskTitle);
                    if (monopolyFinishTask(taskBaseInfo, taskType, sceneCode, taskTitle,
                            TaskAlternative.rightsProgressText(rightsTimes, rightsTimesLimit, 0))) {
                        monopolyReceiveTaskAward(taskType, sceneCode, taskTitle);
                        continue;
                    }
                }

                TimeUtil.sleep(1000);
            }
            //游戏/第三方跳转任务服务端异步落账，重拉列表给本轮执行过的任务补领奖
            if (!delegatedKeys.isEmpty()) {
                TaskAlternative.pollDelegatedRewards(
                        () -> fetchMonopolyTaskInfosForPoll(regionCode, sceneCode),
                        this::monopolyTaskKeyOf, this::claimMonopolyTaskForPoll,
                        delegatedKeys, 3, 1500);
            }
        } catch (Throwable t) {
            Log.error(TAG, "monopolyTask err:");
            Log.printStackTrace(TAG, t);
        }
        return false;
    }

    /* 回查用：重拉新版保护地任务列表 */
    private JSONArray fetchMonopolyTaskInfosForPoll(String regionCode, String sceneCode) {
        try {
            JSONObject jo = monopolyResponse(AntForestRpcCall.listMonopolyTasks(regionCode, sceneCode));
            if (!MessageUtil.checkSuccess(TAG, jo)) {
                return null;
            }
            return jo.optJSONArray("taskInfoList");
        } catch (Throwable t) {
            Log.error(TAG, "fetchMonopolyTaskInfosForPoll err:");
            Log.printStackTrace(TAG, t);
            return null;
        }
    }

    /* 回查用：任务唯一键，须与执行时收集的 taskType 一致 */
    private String monopolyTaskKeyOf(JSONObject task) {
        JSONObject taskBaseInfo = task == null ? null : task.optJSONObject("taskBaseInfo");
        return taskBaseInfo == null ? "" : taskBaseInfo.optString("taskType");
    }

    /* 回查用：已结算则按保护地任务原领奖接口领取 */
    private boolean claimMonopolyTaskForPoll(JSONObject task) {
        try {
            JSONObject taskBaseInfo = task == null ? null : task.optJSONObject("taskBaseInfo");
            if (taskBaseInfo == null) {
                return false;
            }
            String taskStatus = taskBaseInfo.optString("taskStatus");
            if ("RECEIVED".equals(taskStatus) || "COMPLETED".equals(taskStatus)) {
                return true;
            }
            int rightsTimes = task.optInt("rightsTimes", 0);
            int rightsTimesLimit = task.optInt("rightsTimesLimit", 0);
            boolean ready = "FINISHED".equals(taskStatus)
                    || "TO_RECEIVE".equals(taskStatus)
                    || (rightsTimesLimit > 0 && rightsTimes >= rightsTimesLimit);
            if (!ready) {
                return false;
            }
            String taskType = taskBaseInfo.optString("taskType");
            String sceneCode = taskBaseInfo.optString("sceneCode");
            String taskTitle = taskType;
            try {
                JSONObject bizInfo = new JSONObject(taskBaseInfo.optString("bizInfo"));
                taskTitle = bizInfo.optString("taskTitle", taskType);
            } catch (Throwable ignored) {
            }
            return monopolyReceiveTaskAward(taskType, sceneCode, taskTitle);
        } catch (Throwable t) {
            Log.error(TAG, "claimMonopolyTaskForPoll err:");
            Log.printStackTrace(TAG, t);
            return false;
        }
    }

    /**
     * 新版保护地：「去保护/了解XX保护地」类任务的前置页面访问。
     * 判定特征：taskJumpUrl 指向保护地兑换页 180020010001247580/exchange.html 且带 projectId，
     * 手动操作时页面加载会调 queryTreeForExchange（source/projectId 取自跳转链接），此处复刻该时序。
     * 覆盖实例：「去保护玉树东仲保护地」(source=monopoly_exchange_mappage)、
     * 「去了解无斑雨蛙保护」(source=gongminkexuejia)。非这类任务或解析失败时静默跳过，不影响后续兜底。
     */
    private void monopolyVisitProtectExchange(JSONObject bizInfo, String title) {
        try {
            String jumpUrl = bizInfo.optString("taskJumpUrl");
            if (!jumpUrl.contains("180020010001247580")) {
                return;
            }
            String decoded;
            try {
                decoded = java.net.URLDecoder.decode(jumpUrl, "UTF-8");
            } catch (Throwable t) {
                decoded = jumpUrl;
            }
            Matcher m = Pattern.compile("[?&]projectId=(\\d+)").matcher(decoded);
            if (!m.find()) {
                return;
            }
            String projectId = m.group(1);
            String source = "monopoly_exchange_mappage";
            Matcher sm = Pattern.compile("[?&]source=([^&]+)").matcher(decoded);
            if (sm.find()) {
                source = sm.group(1);
            }
            JSONObject jo = new JSONObject(AntForestRpcCall.queryMonopolyTreeForExchange(projectId, source));
            if (MessageUtil.checkResultCode(TAG, jo)) {
                Log.forest("新保护地🌲访问保护地页面[" + title + "]#projectId=" + projectId);
            }
            TimeUtil.sleep(500);
        } catch (Throwable t) {
            Log.error(TAG, "monopolyVisitProtectExchange err:");
            Log.printStackTrace(TAG, t);
        }
    }

    /* 新版保护地：按服务端下发的时长等待后提交任务完成 */
    private boolean monopolyFinishTask(JSONObject base, String taskType, String sceneCode, String title,
            String progress) {
        try {
            long seconds = 0L;
            String prodPlayParam = base.optString("prodPlayParam");
            if (!prodPlayParam.isEmpty()) {
                seconds = new JSONObject(prodPlayParam).optLong("timeCount", 0L);
            }
            TimeUtil.sleep(TimeUnit.SECONDS.toMillis(seconds));
            JSONObject jo = monopolyResponse(AntForestRpcCall.finishMonopolyTask(taskType, sceneCode));
            MessageUtil.checkResultCodeAndMarkTaskBlackList("MonopolyTaskList", title, jo);
            if (MessageUtil.checkSuccess(TAG, jo)) {
                Log.forest("新保护地🧾任务完成[" + title + "]" + progress);
                return true;
            }
        } catch (Throwable t) {
            Log.error(TAG, "monopolyFinishTask err:");
            Log.printStackTrace(TAG, t);
        }
        return false;
    }

    /* 新版保护地：领取任务奖励 */
    private boolean monopolyReceiveTaskAward(String taskType, String sceneCode, String title) {
        try {
            JSONObject jo = monopolyResponse(AntForestRpcCall.receiveMonopolyTask(taskType, sceneCode));
            MessageUtil.checkResultCodeAndMarkTaskBlackList("MonopolyTaskList", title, jo);
            if (MessageUtil.checkSuccess(TAG, jo)) {
                int incAwardCount = jo.optInt("incAwardCount");
                Log.forest("新保护地🎖️任务奖励[" + title + "][巡护次数*" + incAwardCount + "]");
                return true;
            }
        } catch (Throwable t) {
            Log.error(TAG, "monopolyReceiveTaskAward err:");
            Log.printStackTrace(TAG, t);
        }
        return false;
    }

    /* 新版动物伙伴：领取已产生的派遣能量 */
    private void collectMonopolyAnimalEnergy() {
        try {
            String uid = UserIdMap.getCurrentUid();
            if (StringUtil.isEmpty(uid)) {
                return;
            }
            JSONObject jo = monopolyResponse(AntForestRpcCall.queryUsingCreatureInfo(uid));
            if (!MessageUtil.checkResultCode(TAG, jo)) {
                return;
            }
            JSONObject creature = jo.optJSONObject("userCreatureVO");
            if (creature == null) {
                return;
            }
            JSONObject energy = creature.optJSONObject("robEnergyVO");
            if (energy == null) {
                Log.i("新版伙伴🦩缺少能量状态，跳过");
                return;
            }
            if (energy.optBoolean("energyIsCollect")) {
                return;
            }
            if (energy.optInt("yesterdayRobEnergy", 0) <= 0) {
                // 昨日没有产出能量，属于正常情况，不打扰用户
                return;
            }
            String creatureCode = creature.optString("creatureCode");
            String shortDay = energy.optString("yesterdayShortDay");
            if (!energy.has("energyIsCollect") || creatureCode.isEmpty() || shortDay.isEmpty()) {
                Log.i("新版伙伴🦩能量缺少领取标识，跳过");
                return;
            }
            JSONObject collect = monopolyResponse(AntForestRpcCall.collectMonopolyCreatureEnergy(creatureCode, shortDay));
            if (!MessageUtil.checkResultCode(TAG, collect)) {
                return;
            }
            int collected = collect.optInt("collectedEnergy", -1);
            if (collected < 0) {
                Log.forest("新版伙伴🦩领取成功但缺少实际到账量，不计入统计");
                return;
            }
            if (collected > 0) {
                Statistics.addData(Statistics.DataType.COLLECTED, collected);
            }
            Log.forest("新版伙伴🦩[" + creature.optString("creatureName", creatureCode) + "]派遣能量[" + collected + "g]");
        } catch (Throwable t) {
            Log.error(TAG, "collectMonopolyAnimalEnergy err:");
            Log.printStackTrace(TAG, t);
        }
    }

    /* 新版动物伙伴：连续派遣 + 最大收能量派遣 */
    private void dispatchMonopolyAnimalNew() {
        boolean switched = false;
        String originalRegion = "";
        String originalMap = "";
        try {
            // 重新派遣/续派前先领取当前动物已产出的能量，避免被覆盖后丢失
            collectMonopolyAnimalEnergy();

            JSONObject mapPage = new JSONObject(AntForestRpcCall.queryMonopolyMapPage());
            if (!MessageUtil.checkResultCode(TAG, mapPage)) {
                return;
            }
            originalRegion = mapPage.optString("currentRegionCode");
            originalMap = mapPage.optString("currentMapCode");
            JSONArray regionList = mapPage.optJSONArray("regionList");

            JSONObject entry = new JSONObject(AntForestRpcCall.queryMonopolyEntryInfo());
            if (!MessageUtil.checkResultCode(TAG, entry)) {
                return;
            }
            JSONObject usingCreature = entry.optJSONObject("usingCreature");
            boolean using = entry.optBoolean("usingMonopolyCreature") || usingCreature != null;
            JSONObject usingRob = usingCreature == null ? null : usingCreature.optJSONObject("robEnergyVO");
            int remainDays = usingRob == null ? 0 : usingRob.optInt("robRemainDays", 0);
            int usingEnergy = monopolyCreatureEnergy(usingCreature, usingRob);

            boolean continuous = monopolyContinuousDispatch.getValue();
            boolean maxEnabled = monopolyMaxEnergyDispatch.getValue();
            boolean needBest = maxEnabled || (continuous && !using);
            String contextRegion = originalRegion;

            // 遍历所有开放区域/地图，取第一个可派遣动物作为基准，仅替换为预计产出更高的
            MonopolyCreatureCandidate best = null;
            if (needBest) {
                for (String region : monopolyAvailableRegions(regionList, originalRegion)) {
                    if (Thread.currentThread().isInterrupted()) {
                        break;
                    }
                    JSONObject page;
                    if (region.equals(originalRegion)) {
                        page = mapPage;
                    } else {
                        if (!switchMonopolyRegionTo(region)) {
                            continue;
                        }
                        switched = true;
                        page = new JSONObject(AntForestRpcCall.queryMonopolyMapPage());
                        if (!MessageUtil.checkResultCode(TAG, page) || !region.equals(page.optString("currentRegionCode"))) {
                            contextRegion = "";
                            continue;
                        }
                        contextRegion = region;
                    }
                    JSONArray maps = page.optJSONArray("currentRegionMapList");
                    if (maps == null) {
                        continue;
                    }
                    for (int i = 0; i < maps.length(); i++) {
                        JSONObject map = maps.optJSONObject(i);
                        if (map == null || !"AVAILABLE".equals(map.optString("mapAvailability"))) {
                            continue;
                        }
                        best = pickMonopolyCreature(map, region, best);
                    }
                }

                if (!using) {
                    if (best == null) {
                        Log.i("新版伙伴🦩没有可派遣的动物");
                        return;
                    }
                    switched = dispatchMonopolyCreature(best, contextRegion, switched);
                    return;
                }
                if (best == null) {
                    Log.i("新版伙伴🦩未取到可替换动物，保留当前伙伴");
                } else if (best.energy > usingEnergy) {
                    Log.forest("新版伙伴🦩发现更高收益动物[" + best.creatureName + "][" + best.energy + "g/天]");
                    switched = dispatchMonopolyCreature(best, contextRegion, switched);
                    return;
                }
            }

            // 连续派遣：在岗且剩余巡护天数小于6 时续派同一只，保证不断档
            if (continuous && using && remainDays > 0 && remainDays < 7) {
                String creatureCode = usingCreature.optString("creatureCode");
                if (StringUtil.isEmpty(creatureCode)) {
                    return;
                }
                String creatureRegion = creatureCode.contains("#") ? creatureCode.substring(0, creatureCode.indexOf('#')) : "";
                if (!creatureRegion.isEmpty() && !creatureRegion.equals(contextRegion)) {
                    if (!switchMonopolyRegionTo(creatureRegion)) {
                        return;
                    }
                    switched = true;
                }
                JSONObject assigned = assignMonopolyCreatureWithConfirm(creatureCode);
                if (assigned != null) {
                    JSONObject newCreature = assigned.optJSONObject("userCreatureVO");
                    JSONObject newRob = newCreature == null ? null : newCreature.optJSONObject("robEnergyVO");
                    int newRemainDays = newRob == null ? 0 : newRob.optInt("robRemainDays", 0);
                    String name = usingCreature.optString("creatureName", creatureCode);
                    Log.forest("新版伙伴🦩连续派遣[" + name + "]" + remainDays + "天→续至"
                            + (newRemainDays > 0 ? newRemainDays + "天" : "满期"));
                }
            }
        } catch (Throwable t) {
            Log.error(TAG, "dispatchMonopolyAnimalNew err:");
            Log.printStackTrace(TAG, t);
        } finally {
            if (switched && !originalRegion.isEmpty()) {
                restoreMonopolyRegion(originalRegion, originalMap);
            }
        }
    }

    /* 切换到目标区域与地图后派遣，返回是否发生过区域/地图切换 */
    private boolean dispatchMonopolyCreature(MonopolyCreatureCandidate candidate, String contextRegion, boolean switched) {
        try {
            if (!candidate.regionCode.equals(contextRegion)) {
                if (!switchMonopolyRegionTo(candidate.regionCode)) {
                    Log.forest("新版伙伴🦩切换到区域[" + candidate.regionCode + "]失败，跳过派遣");
                    return switched;
                }
                switched = true;
            }
            JSONObject page = new JSONObject(AntForestRpcCall.queryMonopolyMapPage());
            if (MessageUtil.checkResultCode(TAG, page)) {
                String nowMapCode = page.optString("currentMapCode");
                if (!candidate.mapCode.isEmpty() && !candidate.mapCode.equals(nowMapCode)) {
                    if (switchMonopolyMapTo(candidate.mapCode, candidate.regionCode)) {
                        switched = true;
                    }
                }
            }
            if (assignMonopolyCreatureWithConfirm(candidate.creatureCode) != null) {
                Log.forest("新版伙伴🦩派遣[" + candidate.creatureName + "][" + candidate.energy + "g/天]");
            }
        } catch (Throwable t) {
            Log.error(TAG, "dispatchMonopolyCreature err:");
            Log.printStackTrace(TAG, t);
        }
        return switched;
    }

    /* 派遣 RPC：已有动物在巡护时服务端返回二次确认码，带 secondConfirm=true 重发；成功返回响应，失败返回 null */
    private JSONObject assignMonopolyCreatureWithConfirm(String creatureCode) {
        try {
            JSONObject jo = new JSONObject(AntForestRpcCall.assignMonopolyCreature(creatureCode, false));
            if (isMonopolyCreatureSuccess(jo)) {
                return jo;
            }
            if ("MONOPOLY_CREATURE_USE_CONFIRM".equals(jo.optString("resultCode"))) {
                jo = new JSONObject(AntForestRpcCall.assignMonopolyCreature(creatureCode, true));
                if (isMonopolyCreatureSuccess(jo)) {
                    return jo;
                }
            }
            MessageUtil.checkResultCode(TAG, jo);
        } catch (Throwable t) {
            Log.error(TAG, "assignMonopolyCreatureWithConfirm err:");
            Log.printStackTrace(TAG, t);
        }
        return null;
    }

    private static boolean isMonopolyCreatureSuccess(JSONObject jo) {
        if (jo == null) {
            return false;
        }
        if (jo.optBoolean("success")) {
            return true;
        }
        String resultCode = jo.optString("resultCode");
        return "SUCCESS".equalsIgnoreCase(resultCode) || "100".equals(resultCode) || "100000000".equals(resultCode);
    }

    /* 动物满额收能量上限：优先读等级固定值 displayInfo.lv{level}.levelRobEnergy（不受巡护天数衰减影响），
       缺失时退回 initialRobEnergy，再退回每日上限 dailyMaxRobEnergy */
    private static int monopolyCreatureEnergy(JSONObject creature, JSONObject robEnergyVO) {
        if (creature == null) {
            return robEnergyVO == null ? 0 : robEnergyVO.optInt("dailyMaxRobEnergy", 0);
        }
        int level = creature.optInt("level", 0);
        JSONObject displayInfo = creature.optJSONObject("displayInfo");
        JSONObject levelInfo = level > 0 && displayInfo != null ? displayInfo.optJSONObject("lv" + level) : null;
        int energy = levelInfo == null ? 0 : levelInfo.optInt("levelRobEnergy", 0);
        if (energy > 0) {
            return energy;
        }
        energy = creature.optInt("initialRobEnergy", 0);
        if (energy > 0) {
            return energy;
        }
        return robEnergyVO == null ? 0 : robEnergyVO.optInt("dailyMaxRobEnergy", 0);
    }

    /* 从单个地图的动物列表取预计产出最高的可派遣动物；首个为基准，仅严格更大才替换 */
    private MonopolyCreatureCandidate pickMonopolyCreature(JSONObject map, String regionCode, MonopolyCreatureCandidate best) {
        JSONArray creatures = map.optJSONArray("creatureList");
        if (creatures == null) {
            return best;
        }
        String mapCode = map.optString("mapCode");
        for (int i = 0; i < creatures.length(); i++) {
            JSONObject creature = creatures.optJSONObject(i);
            if (creature == null) {
                continue;
            }
            String creatureCode = creature.optString("creatureCode");
            int level = creature.optInt("level", 0);
            if (StringUtil.isEmpty(creatureCode) || level <= 0 || "using".equals(creature.optString("status"))) {
                continue;
            }
            int energy = monopolyCreatureEnergy(creature, null);
            if (energy <= 0) {
                continue;
            }
            if (best == null || energy > best.energy) {
                best = new MonopolyCreatureCandidate(regionCode, mapCode, creatureCode,
                        creature.optString("creatureName", creatureCode), energy);
            }
        }
        return best;
    }

    private boolean switchMonopolyRegionTo(String regionCode) {
        try {
            JSONObject jo = new JSONObject(AntForestRpcCall.switchMonopolyRegion(regionCode));
            return MessageUtil.checkResultCode(TAG, jo);
        } catch (Throwable t) {
            Log.error(TAG, "switchMonopolyRegionTo err:");
            Log.printStackTrace(TAG, t);
        }
        return false;
    }

    private boolean switchMonopolyMapTo(String mapCode, String regionCode) {
        try {
            JSONObject jo = new JSONObject(AntForestRpcCall.switchMonopolyMap(mapCode, regionCode));
            return MessageUtil.checkResultCode(TAG, jo);
        } catch (Throwable t) {
            Log.error(TAG, "switchMonopolyMapTo err:");
            Log.printStackTrace(TAG, t);
        }
        return false;
    }

    private static class MonopolyCreatureCandidate {
        final String regionCode;
        final String mapCode;
        final String creatureCode;
        final String creatureName;
        final int energy;

        MonopolyCreatureCandidate(String regionCode, String mapCode, String creatureCode, String creatureName, int energy) {
            this.regionCode = regionCode;
            this.mapCode = mapCode;
            this.creatureCode = creatureCode;
            this.creatureName = creatureName;
            this.energy = energy;
        }
    }

    // 查询可派遣伙伴，返回是否派遣成功
    private boolean queryAnimalPropList() {
        try {
            JSONObject jo = new JSONObject(AntForestRpcCall.queryAnimalPropList());
            if (!MessageUtil.checkResultCode(TAG, jo)) {
                return false;
            }
            JSONArray animalProps = jo.getJSONArray("animalProps");
            JSONObject animalProp = null;
            for (int i = 0; i < animalProps.length(); i++) {
                jo = animalProps.getJSONObject(i);
                if (animalProp == null) {
                    animalProp = jo;
                    if (consumeAnimalPropType.getValue() == ConsumeAnimalPropType.SEQUENCE) {
                        break;
                    }
                } else if (jo.getJSONObject("main").getInt("holdsNum") > animalProp.getJSONObject("main").getInt("holdsNum")) {
                    animalProp = jo;
                }
            }
            return consumeAnimalProp(animalProp);
        } catch (Throwable t) {
            Log.error(TAG, "queryAnimalPropList err:");
            Log.printStackTrace(TAG, t);
        }
        return false;
    }

    // 派遣伙伴，返回是否派遣成功
    private boolean consumeAnimalProp(JSONObject animalProp) {
        if (animalProp == null) {
            return false;
        }
        try {
            String propGroup = animalProp.getJSONObject("main").getString("propGroup");
            String propType = animalProp.getJSONObject("main").getString("propType");
            String name = animalProp.getJSONObject("partner").getString("name");
            JSONObject jo = new JSONObject(AntForestRpcCall.consumeProp(propGroup, propType, false));
            if (MessageUtil.checkResultCode(TAG, jo)) {
                Log.forest("巡护派遣🐆[" + name + "]");
                return true;
            }
        } catch (Throwable t) {
            Log.error(TAG, "consumeAnimalProp err:");
            Log.printStackTrace(TAG, t);
        }
        return false;
    }

    private void queryAnimalAndPiece() {
        try {
            JSONObject jo = new JSONObject(AntForestRpcCall.queryAnimalAndPiece(0));
            if (!MessageUtil.checkResultCode(TAG, jo)) {
                return;
            }
            JSONArray animalProps = jo.getJSONArray("animalProps");
            for (int i = 0; i < animalProps.length(); i++) {
                boolean canCombineAnimalPiece = true;
                jo = animalProps.getJSONObject(i);
                JSONArray pieces = jo.getJSONArray("pieces");
                int id = jo.getJSONObject("animal").getInt("id");
                for (int j = 0; j < pieces.length(); j++) {
                    jo = pieces.optJSONObject(j);
                    if (jo == null || jo.optInt("holdsNum", 0) <= 0) {
                        canCombineAnimalPiece = false;
                        break;
                    }
                }
                if (canCombineAnimalPiece) {
                    combineAnimalPiece(id);
                }
            }
        } catch (Throwable t) {
            Log.error(TAG, "queryAnimalAndPiece err:");
            Log.printStackTrace(TAG, t);
        }
    }

    private void combineAnimalPiece(int animalId) {
        try {
            do {
                JSONObject jo = new JSONObject(AntForestRpcCall.queryAnimalAndPiece(animalId));
                if (!MessageUtil.checkResultCode(TAG, jo)) {
                    return;
                }
                JSONArray animalProps = jo.getJSONArray("animalProps");
                jo = animalProps.getJSONObject(0);
                JSONObject animal = jo.getJSONObject("animal");
                int id = animal.getInt("id");
                String name = animal.getString("name");
                JSONArray pieces = jo.getJSONArray("pieces");
                boolean canCombineAnimalPiece = true;
                JSONArray piecePropIds = new JSONArray();
                for (int j = 0; j < pieces.length(); j++) {
                    jo = pieces.optJSONObject(j);
                    if (jo == null || jo.optInt("holdsNum", 0) <= 0) {
                        canCombineAnimalPiece = false;
                        break;
                    } else {
                        piecePropIds.put(jo.getJSONArray("propIdList").getString(0));
                    }
                }
                if (canCombineAnimalPiece) {
                    jo = new JSONObject(AntForestRpcCall.combineAnimalPiece(id, piecePropIds.toString()));
                    if (MessageUtil.checkResultCode(TAG, jo)) {
                        Log.forest("合成动物💡[" + name + "]");
                        animalId = id;
                        TimeUtil.sleep(100);
                        continue;
                    }
                }
                break;
            } while (true);
        } catch (Throwable t) {
            Log.error(TAG, "combineAnimalPiece err:");
            Log.printStackTrace(TAG, t);
        }
    }

    private int forFriendCollectEnergy(String targetUserId, long bubbleId) {
        int helped = 0;
        try {
            String s = AntForestRpcCall.forFriendCollectEnergy(targetUserId, bubbleId);
            JSONObject jo = new JSONObject(s);
            if ("SUCCESS".equals(jo.optString("resultCode", ""))) {
                JSONArray jaBubbles = jo.optJSONArray("bubbles");
                for (int i = 0; i < jaBubbles.length(); i++) {
                    jo = jaBubbles.getJSONObject(i);
                    helped += jo.getInt("collectedEnergy");
                }
                if (helped > 0) {
                    Log.forest("帮收能量🧺[" + UserIdMap.getMaskName(targetUserId) + "]#" + helped + "g");
                    totalHelpCollected += helped;
                    Statistics.addData(Statistics.DataType.HELPED, helped);
                } else {
                    Log.forest("帮[" + UserIdMap.getMaskName(targetUserId) + "]收取失败");
                    Log.i("，UserID：" + targetUserId + "，BubbleId" + bubbleId);
                }
            } else {
                Log.forest("[" + UserIdMap.getMaskName(targetUserId) + "]" + jo.getString("resultDesc"));
                Log.i(s);
            }
        } catch (Throwable t) {
            Log.error(TAG, "forFriendCollectEnergy err:");
            Log.printStackTrace(TAG, t);
        }
        return helped;
    }

    public static JSONArray getForestPropVOList() {
        return getForestPropVOList(false);
    }

    // 道具背包分页拉取: 首页仅12个, 按nextCursor翻完所有页后合并
    public static JSONArray getForestPropVOList(boolean onlyGive) {
        JSONArray forestPropVOList = new JSONArray();
        try {
            String nextCursor = "";
            for (int page = 0; page < 10; page++) {
                JSONObject jo = new JSONObject(AntForestRpcCall.queryPropList(onlyGive, nextCursor));
                if (!MessageUtil.checkResultCode(TAG, jo)) {
                    break;
                }
                JSONArray list = jo.optJSONArray("forestPropVOList");
                if (list == null || list.length() == 0) {
                    break;
                }
                for (int i = 0; i < list.length(); i++) {
                    forestPropVOList.put(list.get(i));
                }
                if (!jo.optBoolean("hasMore")) {
                    break;
                }
                String cursor = jo.optString("nextCursor", "");
                if (cursor.isEmpty() || cursor.equals(nextCursor)) {
                    break;
                }
                nextCursor = cursor;
                TimeUtil.sleep(300);
            }
        } catch (Throwable th) {
            Log.error(TAG, "getForestPropVOList err:");
            Log.printStackTrace(TAG, th);
        }
        return forestPropVOList;
    }

    // 获取道具组全部道具
    public static List<JSONObject> getPropGroup(JSONArray forestPropVOList, String propGroup) {
        List<JSONObject> list = new ArrayList<>();
        try {
            for (int i = 0; i < forestPropVOList.length(); i++) {
                JSONObject forestPropVO = forestPropVOList.getJSONObject(i);
                if (forestPropVO.getString("propGroup").equals(propGroup)) {
                    list.add(forestPropVO);
                }
            }
            Collections.sort(list, new Comparator<JSONObject>() {
                @Override
                public int compare(JSONObject jsonObject1, JSONObject jsonObject2) {
                    try {
                        int durationTime1 = jsonObject1.getJSONObject("propConfigVO").getInt("durationTime");
                        int durationTime2 = jsonObject2.getJSONObject("propConfigVO").getInt("durationTime");
                        boolean hasExpireTime1 = jsonObject1.has("recentExpireTime");
                        boolean hasExpireTime2 = jsonObject2.has("recentExpireTime");
                        if (hasExpireTime1 && hasExpireTime2) {
                            long endTime = System.currentTimeMillis() + TimeUnit.SECONDS.toMillis(durationTime1);
                            long recentExpireTime = jsonObject2.getLong("recentExpireTime");
                            if (endTime < recentExpireTime) {
                                return -1;
                            } else {
                                return durationTime2 - durationTime1;
                            }
                        } else if (!hasExpireTime1 && !hasExpireTime2) {
                            return durationTime1 - durationTime2;
                        } else {
                            return hasExpireTime1 ? -1 : 1;
                        }
                    } catch (JSONException e) {
                        throw new RuntimeException(e);
                    }
                }
            });
        } catch (Throwable th) {
            Log.error(TAG, "getPropGroup err:");
            Log.printStackTrace(TAG, th);
        }
        return list;
    }

    /*
     * 查找背包道具
     * prop
     * propGroup, propType, holdsNum, propIdList[], propConfigVO[propName]
     */
    private JSONObject getForestPropVO(JSONArray forestPropVOList, String propType) {
        try {
            for (int i = 0; i < forestPropVOList.length(); i++) {
                JSONObject forestPropVO = forestPropVOList.getJSONObject(i);
                if (forestPropVO.getString("propType").equals(propType)) {
                    return forestPropVO;
                }
            }
        } catch (Throwable th) {
            Log.error(TAG, "getForestPropVO err:");
            Log.printStackTrace(TAG, th);
        }
        return null;
    }

    /*
     * 使用背包道具
     * prop
     * propGroup, propType, holdsNum, propIdList[], propConfigVO[propName]
     */
    public static Boolean consumeProp(JSONObject prop) {
        try {
            // 使用道具
            String propId = prop.getJSONArray("propIdList").getString(0);
            String propType = prop.getString("propType");
            String propGroup = prop.getString("propGroup");
            String propName = prop.getJSONObject("propConfigVO").getString("propName");
            return consumeProp(propGroup, propId, propType, propName);
        } catch (Throwable th) {
            Log.error(TAG, "consumeProp err:");
            Log.printStackTrace(TAG, th);
        }
        return false;
    }

    private static Boolean consumeProp(String propGroup, String propId, String propType, String propName) {
        try {
            JSONObject jo = new JSONObject(AntForestRpcCall.consumeProp(propGroup, propId, propType));
            if (MessageUtil.checkResultCode(TAG, jo)) {
                Log.forest("使用道具🎭[" + propName + "]#[" + UserIdMap.getShowName(UserIdMap.getCurrentUid()) + "]");
                return true;
            }
        } catch (Throwable th) {
            Log.error(TAG, "consumeProp err:");
            Log.printStackTrace(TAG, th);
        }
        return false;
    }

    // 获取活力值商店列表
    // 服务端按startIndex分页(hasMore/nextStartIndex), 需翻完所有页
    private JSONArray getVitalityItemList(String labelType) {
        JSONArray itemInfoVOList = new JSONArray();
        try {
            int startIndex = 0;
            for (int page = 0; page < 10; page++) {
                String itemListResp = AntForestRpcCall.itemList(labelType, startIndex);
                if (itemListResp == null || itemListResp.trim().isEmpty()) {
                    // 接口偶发返回空：不再把 null 当 JSON 解析（v21003 日志 00:32 的空指针）
                    break;
                }
                JSONObject jo = new JSONObject(itemListResp);
                if (!MessageUtil.checkSuccess(TAG, jo)) {
                    break;
                }
                JSONArray list = jo.optJSONArray("itemInfoVOList");
                if (list == null || list.length() == 0) {
                    break;
                }
                for (int i = 0; i < list.length(); i++) {
                    itemInfoVOList.put(list.get(i));
                }
                if (!jo.optBoolean("hasMore")) {
                    break;
                }
                int nextStartIndex = jo.optInt("nextStartIndex", -1);
                if (nextStartIndex <= startIndex) {
                    nextStartIndex = startIndex + list.length();
                }
                startIndex = nextStartIndex;
                TimeUtil.sleep(300);
            }
        } catch (Throwable th) {
            Log.error(TAG, "getVitalityItemList err:");
            Log.printStackTrace(TAG, th);
        }
        return itemInfoVOList;
    }

    // 获取活力值商店所有商品信息（按 5 个分类拉全，官方按这 5 类分别下发）
    private void getAllSkuInfo() {
        try {
            //先加载历史商品, 逐个spu保存时会整体写盘, 不加载会只剩最后一个spu的sku
            VitalityBenefitIdMap.load(UserIdMap.getCurrentUid());
            boolean any = false;
            for (String labelType : VITALITY_LABEL_TYPES) {
                JSONArray itemInfoVOList = getVitalityItemList(labelType);
                if (itemInfoVOList == null) {
                    continue;
                }
                for (int i = 0; i < itemInfoVOList.length(); i++) {
                    JSONObject itemInfoVO = itemInfoVOList.getJSONObject(i);
                    if (getSkuInfoByItemInfoVO(itemInfoVO, false)) {
                        any = true;
                    }
                }
            }
            if (any) {
                VitalityBenefitIdMap.save(UserIdMap.getCurrentUid());
                IconRegistry.saveAndPrefetch();
            }
        } catch (Throwable th) {
            Log.error(TAG, "getAllSkuInfo err:");
            Log.printStackTrace(TAG, th);
        }
    }

    private void getSkuInfoBySpuId(String spuId) {
        try {
            JSONObject jo = new JSONObject(AntForestRpcCall.itemDetail(spuId));
            if (!MessageUtil.checkSuccess(TAG, jo)) {
                return;
            }
            //独立入口也要先加载历史商品, 避免保存时覆盖
            VitalityBenefitIdMap.load(UserIdMap.getCurrentUid());
            JSONObject spuItemInfoVo = jo.getJSONObject("spuItemInfoVO");
            getSkuInfoByItemInfoVO(spuItemInfoVo, true);
        } catch (Throwable th) {
            Log.error(TAG, "getSkuInfoBySpuId err:");
            Log.printStackTrace(TAG, th);
        }
    }

    private boolean getSkuInfoByItemInfoVO(JSONObject spuItem, boolean save) {
        try {
            String spuId = spuItem.getString("spuId");
            JSONArray skuModelList = spuItem.getJSONArray("skuModelList");
            for (int i = 0; i < skuModelList.length(); i++) {
                JSONObject skuModel = skuModelList.getJSONObject(i);
                String skuId = skuModel.getString("skuId");
                String skuName = skuModel.getString("skuName");
                if (!skuModel.has("spuId")) {
                    skuModel.put("spuId", spuId);
                }
                skuInfo.put(skuId, skuModel);
                VitalityBenefitIdMap.add(skuId, skuName);
                IconRegistry.put(IconRegistry.SCOPE_VITALITY_BENEFIT, skuId, TaskIconUtil.extractIcon(skuModel, spuItem));
            }
            if (save) {
                VitalityBenefitIdMap.save(UserIdMap.getCurrentUid());
                IconRegistry.saveAndPrefetch();
            }
            return true;
        } catch (Throwable th) {
            Log.error(TAG, "getSkuInfoByItemInfoVO err:");
            Log.printStackTrace(TAG, th);
            return false;
        }
    }

    /*
     * 兑换活力值商品
     * sku
     * spuId, skuId, skuName, exchangedCount, price[amount]
     * exchangedCount == 0......
     */
    private Boolean exchangeBenefit(String skuId) {
        if (skuInfo.isEmpty()) {
            getAllSkuInfo();
        }
        JSONObject sku = skuInfo.get(skuId);
        if (sku == null) {
            Log.forest("活力兑换🎐找不到要兑换的权益！");
            return false;
        }
        try {
            String skuName = sku.getString("skuName");
            JSONArray itemStatusList = sku.getJSONArray("itemStatusList");
            for (int i = 0; i < itemStatusList.length(); i++) {
                String itemStatus = itemStatusList.getString(i);
                if (ItemStatus.REACH_LIMIT.name().equals(itemStatus) || ItemStatus.NO_ENOUGH_POINT.name().equals(itemStatus) || ItemStatus.NO_ENOUGH_STOCK.name().equals(itemStatus)) {
                    Log.forest("活力兑换🎐[" + skuName + "]停止:" + ItemStatus.valueOf(itemStatus).nickName());
                    if (ItemStatus.REACH_LIMIT.name().equals(itemStatus)) {
                        Status.flagToday("forest::exchangeLimit::" + skuId);
                    }
                    return false;
                }
            }
            String spuId = sku.getString("spuId");
            if (exchangeBenefit(spuId, skuId, skuName)) {
                return true;
            }
            getSkuInfoBySpuId(spuId);
        } catch (Throwable th) {
            Log.error(TAG, "exchangeBenefit err:");
            Log.printStackTrace(TAG, th);
        }
        return false;
    }

    public static Boolean exchangeBenefit(String spuId, String skuId, String skuName) {
        try {
            if (exchangeBenefit(spuId, skuId)) {
                Status.vitalityExchangeBenefitToday(skuId);
                int exchangedCount = Status.getVitalityExchangeBenefitCountToday(skuId);
                Log.forest("活力兑换🎐[" + skuName + "]#第" + exchangedCount + "次");
                return true;
            }
        } catch (Throwable th) {
            Log.error(TAG, "exchangeBenefit err:");
            Log.printStackTrace(TAG, th);
        }
        return false;
    }

    private static Boolean exchangeBenefit(String spuId, String skuId) {
        try {
            JSONObject jo = new JSONObject(AntForestRpcCall.exchangeBenefit(spuId, skuId));
            if (jo.has("errorMessage")) {
                String errorMessage = jo.optString("errorMessage");
                //如果出错今天停止兑换
                if (errorMessage.equals("系统繁忙，请稍后再试。")) {
                    Status.flagToday("forest::exchangeLimit::" + skuId);
                }
            }
            return MessageUtil.checkResultCode(TAG, jo);
        } catch (Throwable th) {
            Log.error(TAG, "exchangeBenefit err:");
            Log.printStackTrace(TAG, th);
        }
        return false;
    }

    private void teamCooperateWater() {
        try {

            int userDailyTarget = Math.min(Math.max(partnerteamWaterNum.getValue(), 10), 5000);
            int userWaterMax = partnerteamWaterMax.getValue();
            int todayUsed = 0;
            int usertotalEnergy = 0;


            // 获取组队合种基础信息
            String homeStr = AntForestRpcCall.queryHomePage();
            JSONObject homeJo = new JSONObject(homeStr);
            if (!MessageUtil.checkResultCode(TAG, homeJo)) {
                Log.forest("queryHomePage 返回异常");
                return;
            }

            String teamId = "";
            Integer treeCountForFlag = null;
            Integer targetPlantNums = null;
            String rankRewardStatus = "";
            JSONObject teamHomeResult = homeJo.optJSONObject("teamHomeResult");
            JSONObject teamBaseInfo = teamHomeResult != null ? teamHomeResult.optJSONObject("teamBaseInfo") : null;
            if (teamBaseInfo != null) {
                teamId = teamBaseInfo.optString("teamId", "");
                if (teamBaseInfo.has("treeCountForFlag")) {
                    treeCountForFlag = teamBaseInfo.optInt("treeCountForFlag");
                }
            }
            if (teamId.isEmpty()) {
                Log.forest("未获取到组队合种 TeamID");
                Log.info("组队浇水👥[" + UserIdMap.getShowName(UserIdMap.getCurrentUid()) + "]未获取到组队合种TeamID, 我的队伍种树" + n(treeCountForFlag) + "颗/前6万名种树" + n(targetPlantNums) + "颗(" + rankRewardStatus + ");");
                return;
            }

            JSONObject userBaseInfo = homeJo.optJSONObject("userBaseInfo");
            int currentEnergy = userBaseInfo != null ? userBaseInfo.optInt("currentEnergy", 0) : 0;
            if (currentEnergy < 10) {
                Log.forest("当前能量不足10g(" + currentEnergy + "g)无法浇水");
                Log.info("组队浇水👥[" + UserIdMap.getShowName(UserIdMap.getCurrentUid()) + "]当前能量" + currentEnergy + "g不足10g无法浇水, 我的队伍种树" + n(treeCountForFlag) + "颗/前6万名种树" + n(targetPlantNums) + "颗(" + rankRewardStatus + ");");
                return;
            }

            JSONObject joTeamMemberList = new JSONObject(AntForestRpcCall.queryTeamMemberList(teamId));
            if (!MessageUtil.checkResultCode(TAG, joTeamMemberList)) {
                Log.info("组队浇水👥[" + UserIdMap.getShowName(UserIdMap.getCurrentUid()) + "]查询队伍成员失败, 我的队伍种树" + n(treeCountForFlag) + "颗/前6万名种树" + n(targetPlantNums) + "颗(" + rankRewardStatus + ");");
                Log.error("组队浇水👥[" + UserIdMap.getShowName(UserIdMap.getCurrentUid()) + "]查询队伍成员失败, 我的队伍种树" + n(treeCountForFlag) + "颗/前6万名种树" + n(targetPlantNums) + "颗(" + rankRewardStatus + ");");
                return;
            }
            JSONObject teamDetail = joTeamMemberList.optJSONObject("teamDetail");
            int teamCurrentEnergy = teamDetail != null ? teamDetail.optInt("currentEnergy") : 0;

            // 组队种树进度: H5主页响应路径为teamHomeResult.teamBaseInfo.treeCountForFlag(我的队伍已种)与
            // teamHomeResult.combineHandlerVOMap.teamPlantRank.targetPlantNums(前6万名门槛), 程序自身queryHomePage响应
            // 实测不下发这两个字段, 缺失时回退queryDessertBattleRankInfo(dessertBattleRankInfoVO.plantedNums/targetPlantNums同值)
            JSONObject combineHandlerVOMap = teamHomeResult != null ? teamHomeResult.optJSONObject("combineHandlerVOMap") : null;
            JSONObject teamPlantRank = combineHandlerVOMap != null ? combineHandlerVOMap.optJSONObject("teamPlantRank") : null;
            if (teamPlantRank != null) {
                if (teamPlantRank.has("targetPlantNums")) {
                    targetPlantNums = teamPlantRank.optInt("targetPlantNums");
                }
                rankRewardStatus = teamPlantRank.optString("rankRewardStatus", "");
            }
            if (treeCountForFlag == null || targetPlantNums == null) {
                try {
                    JSONObject battleJo = new JSONObject(AntForestRpcCall.queryDessertBattleRankInfo());
                    if (MessageUtil.checkResultCode(TAG, battleJo)) {
                        JSONObject battleInfo = battleJo.optJSONObject("dessertBattleRankInfoVO");
                        if (battleInfo != null) {
                            if (treeCountForFlag == null && battleInfo.has("plantedNums")) {
                                treeCountForFlag = battleInfo.optInt("plantedNums");
                            }
                            if (targetPlantNums == null && battleInfo.has("targetPlantNums")) {
                                targetPlantNums = battleInfo.optInt("targetPlantNums");
                            }
                            if (rankRewardStatus.isEmpty() && battleInfo.has("rankRewardStatus")) {
                                rankRewardStatus = battleInfo.optString("rankRewardStatus", "");
                            }
                        }
                    }
                } catch (Throwable t) {
                    Log.printStackTrace(TAG, t);
                }
            }

            // 解析队伍成员：self=true(或userId为当前用户)标记为本人，单行输出
            JSONArray teamMemberList = joTeamMemberList.optJSONArray("memberList");
            if (teamMemberList == null || teamMemberList.length() == 0) {
                Log.info("组队浇水👥[" + UserIdMap.getShowName(UserIdMap.getCurrentUid()) + "]成员列表为空, 我的队伍种树" + n(treeCountForFlag) + "颗/前6万名种树" + n(targetPlantNums) + "颗(" + rankRewardStatus + ")小队能量" + teamCurrentEnergy + "g;");
                return;
            }
            String currentUid = UserIdMap.getCurrentUid();
            StringBuilder memberInfo = new StringBuilder("组队浇水👥[" + UserIdMap.getShowName(UserIdMap.getCurrentUid()) + "]我的队伍种树")
                    .append(n(treeCountForFlag)).append("颗/前6万名种树").append(n(targetPlantNums)).append("颗");
            // 距前6万名排名差值由 targetPlantNums - treeCountForFlag 推算(响应无直接字段)，达标或字段缺失时不输出
            if (targetPlantNums != null && treeCountForFlag != null && targetPlantNums - treeCountForFlag > 0) {
                memberInfo.append(",距前6万名还差").append(targetPlantNums - treeCountForFlag).append("颗");
            }
            if (!rankRewardStatus.isEmpty()) {
                memberInfo.append("(").append(rankRewardStatus).append(")");
            }
            memberInfo.append(",小队能量").append(teamCurrentEnergy).append("g;");
            for (int i = 0; i < teamMemberList.length(); i++) {
                JSONObject member = teamMemberList.optJSONObject(i);
                if (member == null) {
                    continue;
                }
                String userId = member.optString("userId");
                String displayName = member.optString("displayName");
                if (displayName.isEmpty()) {
                    displayName = UserIdMap.getShowName(userId);
                }
                int totalEnergy = member.optInt("totalEnergy");
                int todayEnergy = member.optInt("todayEnergy");
                int yesterdayEnergy = member.optInt("yesterdayEnergy");
                boolean isSelf = member.optBoolean("self") || userId.equals(currentUid);
                memberInfo.append("[").append(displayName).append("]");
                if (isSelf) {
                    memberInfo.append("(当前账户)");
                    todayUsed = member.optInt("todayEnergy");
                    usertotalEnergy = member.optInt("totalEnergy");
                }
                memberInfo.append("累计浇水").append(totalEnergy).append("g昨").append(yesterdayEnergy).append("g今").append(todayEnergy).append("g;");
            }
            int userRemainingQuota = userDailyTarget - todayUsed;

            // 今日已达标时将达标说明合并进组队浇水👥信息条目，不再单独输出record
            if (userRemainingQuota < 10) {
                memberInfo.append("今日已达标(已浇").append(todayUsed).append("g目标").append(userDailyTarget)
                        .append("g组队合种浇水上限").append(userWaterMax).append("g);");
                Log.info(memberInfo.toString());
                return;
            }
            Log.info(memberInfo.toString());

            // 切换团队模式
            boolean needReturn = false;
            if (!isTeam(homeJo)) {
                Log.forest("不在队伍模式,已为您切换至组队浇水");
                updateUserConfiginTeam(!needReturn);
                needReturn = true;
            }

            // 获取服务端限制
            String miscStr = AntForestRpcCall.queryMiscInfo("teamCanWaterCount", teamId);
            JSONObject miscJo = new JSONObject(miscStr);
            if (!MessageUtil.checkResultCode(TAG, miscJo)) {
                Log.forest("queryMiscInfo 查询失败");
                if (needReturn) {
                    updateUserConfiginTeam(!needReturn);
                }
                return;
            }

            JSONObject combineVOMap = miscJo.optJSONObject("combineHandlerVOMap");
            JSONObject canWaterCount = combineVOMap != null ? combineVOMap.optJSONObject("teamCanWaterCount") : null;
            if (canWaterCount == null) {
                Log.forest("queryMiscInfo 响应缺少官方剩余额度字段(combineHandlerVOMap.teamCanWaterCount)，跳过本轮");
                if (needReturn) {
                    updateUserConfiginTeam(!needReturn);
                }
                return;
            }
            int serverRemaining = canWaterCount.optInt("waterCount", 0);
            Log.forest("组队状态检查:目标剩余" + userRemainingQuota + "g;官方剩余" + serverRemaining + "g;背包能量" + currentEnergy + "g;组队合种浇水上限" + userWaterMax + "g");

            if (serverRemaining < 10) {
                Log.forest("官方限制今日无可浇水额度，跳过");
                if (needReturn) {
                    updateUserConfiginTeam(!needReturn);
                }
                return;
            }

            // 计算最终浇水量
            int finalWaterAmount = 0;
            if (userWaterMax > 0) {
                finalWaterAmount = Math.min(Math.min(userRemainingQuota, userWaterMax - usertotalEnergy), Math.min(serverRemaining, currentEnergy));
            } else {
                finalWaterAmount = Math.min(userRemainingQuota, Math.min(serverRemaining, currentEnergy));
            }
            if (finalWaterAmount < 10) {
                Log.forest("计算后浇水量(" + finalWaterAmount + "g)低于最小限制10g，不执行");
                if (needReturn) {
                    updateUserConfiginTeam(!needReturn);
                }
                return;
            }

            // 执行浇水
            String waterStr = AntForestRpcCall.teamWater(teamId, finalWaterAmount);
            JSONObject waterJo = new JSONObject(waterStr);
            if (MessageUtil.checkResultCode(TAG, waterJo)) {
                Log.forest("组队合种🚿给合种浇水" + finalWaterAmount + "g#[" + UserIdMap.getShowName(UserIdMap.getCurrentUid()) + "]");
                Toast.show("组队合种🚿给合种浇水" + finalWaterAmount + "g");
                Log.forest("组队合种今日浇水累计: " + (todayUsed + finalWaterAmount) + "g / " + userDailyTarget + "g");
            }

            // 切换回个人模式
            if (needReturn) {
                updateUserConfiginTeam(!needReturn);
                Log.forest("已返回个人模式");
            }
        } catch (Throwable t) {
            Log.printStackTrace("teamCooperateWater 异常:", t);
        }
    }

    //needReturn:false切回个人模式，true切到组队模式
    private static boolean updateUserConfiginTeam(Boolean needReturn) {
        try {
            String updateStr = AntForestRpcCall.updateUserConfiginTeam(needReturn);
            JSONObject updateJo = new JSONObject(updateStr);
            if (!MessageUtil.checkResultCode(TAG, updateJo)) {
                Log.forest("updateUserConfig 返回异常");
                return false;
            } else {
                Log.forest("合种浇水切换成功：" + (needReturn ? "切到组队模式" : "切到个人模式"));
                return true;
            }
        } catch (Throwable th) {
            Log.error(TAG, "updateUserConfig err:");
            Log.printStackTrace(TAG, th);
        }
        return false;
    }

    private static boolean isTeam(JSONObject homeObj) {
        return "Team".equals(homeObj.optString("nextAction", ""));
    }

    private void loveteam(int loveteamWater) {
        if (loveteamWaterNum.getValue() >= 20) {
            try {
                JSONObject jo = new JSONObject(AntForestRpcCall.loveteamHome());
                if (!MessageUtil.checkResultCode(TAG, jo)) {
                    return;
                }

                // 解析真爱合种今日浇水：teamInfo.waterInfo.todayWaterMap={userId:浇水数}，名称从memberInfoList按userId查
                JSONObject teamInfo = jo.optJSONObject("teamInfo");
                int currentEnergy = 0;
                if (teamInfo != null) {
                    JSONObject energyInfo = teamInfo.optJSONObject("energyInfo");
                    if (energyInfo != null) {
                        currentEnergy = energyInfo.optInt("currentEnergy");
                    }
                }
                String loveTeamId = "";
                int usertotalEnergy = 0;
                JSONObject userInfo = jo.optJSONObject("userInfo");
                if (userInfo != null) {
                    loveTeamId = userInfo.optString("teamId");
                }
                if (teamInfo != null) {
                    JSONObject todayWaterMap = null;
                    JSONObject waterInfo = teamInfo.optJSONObject("waterInfo");
                    if (waterInfo != null) {
                        todayWaterMap = waterInfo.optJSONObject("todayWaterMap");
                    }
                    if (todayWaterMap != null && todayWaterMap.length() > 0) {
                        String currentUid = UserIdMap.getCurrentUid();
                        // userId -> displayName
                        Map<String, String> nameMap = new HashMap<>();
                        JSONArray memberInfoList = teamInfo.optJSONArray("memberInfoList");
                        if (memberInfoList != null) {
                            for (int i = 0; i < memberInfoList.length(); i++) {
                                JSONObject member = memberInfoList.optJSONObject(i);
                                if (member == null) {
                                    continue;
                                }
                                String uid = member.optString("userId");
                                String displayName = member.optString("displayName");
                                if (displayName.isEmpty()) {
                                    displayName = UserIdMap.getShowName(uid);
                                }
                                nameMap.put(uid, displayName);
                            }
                        }

                        StringBuilder waterLog = new StringBuilder("真爱合种💧[" + UserIdMap.getShowName(UserIdMap.getCurrentUid()) + "][" + loveTeamId + "]累计攒能量" + currentEnergy + "g;");
                        Iterator<String> it = todayWaterMap.keys();
                        while (it.hasNext()) {
                            String uid = it.next();
                            int waterNum = todayWaterMap.optInt(uid);
                            String name = nameMap.get(uid);
                            if (name == null) {
                                name = UserIdMap.getShowName(uid);
                            }
                            waterLog.append("[").append(name).append("]");
                            if (uid.equals(currentUid)) {
                                waterLog.append("(当前账户)");
                                usertotalEnergy = waterNum;
                            }
                            waterLog.append("当天浇水").append(waterNum).append("g;");
                        }
                        Log.info(waterLog.toString());
                    }
                }

                // 仅真爱合种已激活(teamStatus=ACTIVATED)时才浇水
                String teamStatus = teamInfo == null ? "" : teamInfo.optString("teamStatus");
                if (!"ACTIVATED".equals(teamStatus)) {
                    Log.forest("真爱合种💧当前状态[" + teamStatus + "]未激活, 跳过浇水");
                    return;
                }

                // 若配置修改，计算再浇水数
                int waterAgainNum;
                if (loveteamWater <= usertotalEnergy) {
                    waterAgainNum=0;
                }else{
                    //差着一点，多浇一些，凑足保底20
                    waterAgainNum = Math.max((loveteamWater - usertotalEnergy), 20);
                }
                // 计算最终浇水量
                int finalWaterAmount = Math.min(loveteamWater, waterAgainNum);
                if (!loveTeamId.isEmpty() && finalWaterAmount >= 20) {
                    loveteamWater(loveTeamId, finalWaterAmount);
                }
            } catch (Throwable th) {
                Log.error(TAG, "loveteam err:");
                Log.printStackTrace(TAG, th);
            }
        }
    }

    private static void loveteamWater(String loveteamWater, int loveteamWaterNum) {
        try {
            JSONObject jo = new JSONObject(AntForestRpcCall.loveteamWater(loveteamWater, loveteamWaterNum));
            if (MessageUtil.checkSuccess(TAG, jo)) {
                Log.forest("真爱浇水🚿给[" + loveteamWater + "]合种浇水" + loveteamWaterNum + "g#[" + UserIdMap.getShowName(UserIdMap.getCurrentUid()) + "]");
                Toast.show("真爱浇水🚿给[" + loveteamWater + "]合种浇水" + loveteamWaterNum + "g");
            }
        } catch (Throwable th) {
            Log.error(TAG, "loveteamWater err:");
            Log.printStackTrace(TAG, th);
        }
    }

    private static boolean updateUserConfigEnergyPvp() {
        try {
            String Str = AntForestRpcCall.queryUserTag();
            JSONObject Jo = new JSONObject(Str);
            if (!MessageUtil.checkResultCode(TAG, Jo)) {
                Log.forest("queryUserTag 查询1V1状态返回异常");
                return false;
            }
            if (Jo.has("tagMap")) {
                JSONObject tagMap = Jo.getJSONObject("tagMap");
                if (!tagMap.has("energyPvp")) {
                    Log.forest("查询1V1无状态返回[无法参加]若出现标识立马为大人开启");
                    return false;
                }
                String energyPvp = tagMap.getString("energyPvp");
                if (energyPvp.equals("Y")) {
                    return true;
                }
            }
            //自动开启挑战
            String updateStr = AntForestRpcCall.updateUserConfigEnergyPvp(true);
            JSONObject updateJo = new JSONObject(updateStr);
            if (!MessageUtil.checkResultCode(TAG, updateJo)) {
                Log.forest("updateUserConfigEnergyPvp 返回异常");
            } else {
                Log.forest("森林比赛🆚1V1能量挑战成功开启");
                return true;
            }
            return false;
        } catch (Throwable th) {
            Log.error(TAG, "updateUserConfigEnergyPvp err:");
            Log.printStackTrace(TAG, th);
        }
        return false;
    }

    private static void queryPvpHomeInfo() {
        try {
            JSONObject jo = new JSONObject(AntForestRpcCall.queryPvpHomeInfo());
            if (!MessageUtil.checkResultCode(TAG, jo)) {
                return;
            }
            if (jo.has("currentEnergyPvpBattleRecord")) {
                JSONObject currentEnergyPvpBattleRecord = jo.getJSONObject("currentEnergyPvpBattleRecord");
                //获取1v1比赛情况
                String attackerDisplayName = currentEnergyPvpBattleRecord.optString("attackerDisplayName");
                int attackerEnergy = currentEnergyPvpBattleRecord.optInt("attackerEnergy");
                int attackerWinCount = currentEnergyPvpBattleRecord.optInt("attackerWinCount");
                String battleType = currentEnergyPvpBattleRecord.optString("battleType");
                String defenderDisplayName = currentEnergyPvpBattleRecord.optString("defenderDisplayName");
                int defenderEnergy = currentEnergyPvpBattleRecord.optInt("defenderEnergy");
                int defenderWinCount = currentEnergyPvpBattleRecord.optInt("defenderWinCount");
                String battleStatus = currentEnergyPvpBattleRecord.optString("battleStatus");
                Log.info("森林比赛🆚[" + UserIdMap.getShowName(UserIdMap.getCurrentUid()) + "](" + battleType + "赛)" + battleStatus + "[" + attackerDisplayName + "]" + attackerWinCount + "胜(" + attackerEnergy + "g)VS[" + defenderDisplayName + "]" + defenderWinCount + "胜(" + defenderEnergy + "g)");
                if ("1v1".equalsIgnoreCase(battleType)) {
                    DashboardState.putDuel(battleStatus, attackerDisplayName, attackerWinCount, attackerEnergy,
                            defenderDisplayName, defenderWinCount, defenderEnergy);
                }
                //领取奖励
                if (currentEnergyPvpBattleRecord.optBoolean("hasReward")) {
                    jo = new JSONObject(AntForestRpcCall.receivePvpRewards());
                    if (!MessageUtil.checkResultCode(TAG, jo)) {
                        return;
                    }
                    if (jo.has("receivedRewards")) {
                        JSONArray receivedRewards = jo.getJSONArray("receivedRewards");
                        for (int i = 0; i < receivedRewards.length(); i++) {
                            JSONObject reward = receivedRewards.getJSONObject(i);
                            String rewardName = reward.getString("rewardName");
                            String rewardType = reward.getString("rewardType");
                            if ("energy".equals(rewardType)) {
                                int energy = reward.getInt("energy");
                                Log.forest("领取奖励🎖️1V1[" + rewardName + "]#[" + UserIdMap.getShowName(UserIdMap.getCurrentUid()) + "]");
                                Statistics.addData(Statistics.DataType.COLLECTED, energy);
                            } else {
                                Log.forest("领取奖励🎖️1V1[" + rewardName + "]#[" + UserIdMap.getShowName(UserIdMap.getCurrentUid()) + "]");
                            }
                        }
                    }

                }
            }
        } catch (Throwable th) {
            Log.error(TAG, "queryPvpHomeInfo err:");
            Log.printStackTrace(TAG, th);
        }

    }

    private static void receivePvpRewards() {
        try {
            JSONObject jo = new JSONObject(AntForestRpcCall.checkRewardqueryMiscInfo());
            if (!MessageUtil.checkResultCode(TAG, jo)) {
                return;
            }
            if (jo.has("combineHandlerVOMap")) {
                JSONObject combineHandlerVOMap = jo.getJSONObject("combineHandlerVOMap");
                if (combineHandlerVOMap.has("energyPvpInfo")) {
                    JSONObject energyPvpInfo = combineHandlerVOMap.getJSONObject("energyPvpInfo");
                    //领取奖励
                    if (energyPvpInfo.optBoolean("hasReward")) {
                        jo = new JSONObject(AntForestRpcCall.receivePvpRewards());
                        if (!MessageUtil.checkResultCode(TAG, jo)) {
                            return;
                        }
                        if (jo.has("receivedRewards")) {
                            JSONArray receivedRewards = jo.getJSONArray("receivedRewards");
                            for (int i = 0; i < receivedRewards.length(); i++) {
                                JSONObject reward = receivedRewards.getJSONObject(i);
                                String rewardName = reward.getString("rewardName");
                                String rewardType = reward.getString("rewardType");
                                if ("energy".equals(rewardType)) {
                                    int energy = reward.getInt("energy");
                                    Log.forest("领取奖励🎖️1V1[" + rewardName + "]#[" + UserIdMap.getShowName(UserIdMap.getCurrentUid()) + "]");
                                    Statistics.addData(Statistics.DataType.COLLECTED, energy);
                                } else {
                                    Log.forest("领取奖励🎖️1V1[" + rewardName + "]#[" + UserIdMap.getShowName(UserIdMap.getCurrentUid()) + "]");
                                }
                            }
                        }
                    }
                }
            }
        } catch (Throwable th) {
            Log.error(TAG, "receivePvpRewards err:");
            Log.printStackTrace(TAG, th);
        }
    }

    /**
     * 没有进行中的对战时发起匹配。每天最多一次，避免连续请战。
     */
    private static void matchPvpIfIdle() {
        try {
            if (Status.hasFlagToday("forest::pvpMatch")) {
                return;
            }
            JSONObject jo = new JSONObject(AntForestRpcCall.queryPvpHomeInfo());
            if (!MessageUtil.checkResultCode(TAG, jo)) {
                return;
            }
            JSONObject current = jo.optJSONObject("currentEnergyPvpBattleRecord");
            String status = current == null ? "" : current.optString("battleStatus");
            if (current != null && status.length() > 0 && !"FINISHED".equals(status)) {
                return;
            }
            JSONObject matchJo = new JSONObject(AntForestRpcCall.matchEnergyChallenge());
            Status.flagToday("forest::pvpMatch");
            if (!MessageUtil.checkResultCode(TAG, matchJo)) {
                Log.record("森林比赛🆚匹配未成功，明日再试");
                return;
            }
            Log.forest("森林比赛🆚已发起1V1匹配");
            queryPvpBattleRecords();
        } catch (Throwable th) {
            Log.err(TAG, "matchPvpIfIdle err:", th);
        }
    }

    /** 打印最近 3 场战绩 */
    private static void queryPvpBattleRecords() {
        try {
            JSONObject jo = new JSONObject(AntForestRpcCall.queryPvpBattleRecords(3));
            if (!MessageUtil.checkResultCode(TAG, jo)) {
                return;
            }
            JSONArray records = jo.optJSONArray("battleRecords");
            if (records == null || records.length() == 0) {
                return;
            }
            int win = 0;
            for (int i = 0; i < records.length(); i++) {
                JSONObject record = records.optJSONObject(i);
                if (record != null && record.optBoolean("attackerWin", false)) {
                    win++;
                }
            }
            Log.record("森林比赛🆚最近" + records.length() + "场" + win + "胜");
        } catch (Throwable th) {
            Log.err(TAG, "queryPvpBattleRecords err:", th);
        }
    }

    /**
     * 1V1 能量补给站·竞猜（回收竞猜 + 黄金竞猜，P8 · 与 Love 1.6.9 一致）：
     * 由「竞猜」三选一字段控制，回收与黄金共用一次 pvp 首页查询；
     * 回收竞猜保持「一天一次」，黄金竞猜按服务端每轮状态参与。
     */
    private void pvpQuiz() {
        int quizMode = pvpQuizMode.getValue() == null ? PVP_QUIZ_BOTH : pvpQuizMode.getValue();
        if (quizMode == PVP_QUIZ_NONE) {
            return;
        }
        boolean wantRecycle = (quizMode == PVP_QUIZ_BOTH || quizMode == PVP_QUIZ_RECYCLE_ONLY)
                && !Status.hasFlagToday("forest::pvpQuiz");
        boolean goldMode = quizMode == PVP_QUIZ_BOTH || quizMode == PVP_QUIZ_GOLD_ONLY;
        boolean wantGold = goldMode && !isForestRestricted();
        if (goldMode && !wantGold) {
            recordRestrictSkip("pvpGold", "黄金竞猜");
        }
        if (!wantRecycle && !wantGold) {
            return;
        }
        try {
            JSONObject homeResp = MessageUtil.newJSONObject(AntForestRpcCall.queryPvpHomeInfo());
            if (MessageUtil.isSecurityVerify(homeResp)) {
                Log.record("森林比赛🆚竞猜查询首页命中安全验证，本轮停止");
                return;
            }
            if (!MessageUtil.checkResultCode(TAG, homeResp)) {
                return;
            }
            JSONObject home = pvpUnwrap(homeResp);
            JSONObject slot = home.optJSONObject("quizAdSlotInfo");
            if (slot == null) {
                Log.i(TAG, "1V1竞猜入口未下发");
                return;
            }
            String adSlotId = slot.optString("adSlotId", "");
            if (adSlotId.isEmpty()) {
                Log.record("森林比赛🆚竞猜入口不完整#adSlotId=" + adSlotId);
                return;
            }
            JSONArray adIdList = slot.optJSONArray("adIdList");
            JSONObject displayConfig = slot.optJSONObject("displayConfig");
            String defaultAdId = slot.optString("defaultAdId", "");
            if (wantRecycle) {
                String recycleAdId = findPvpQuizAdId(adIdList, displayConfig, defaultAdId, false);
                if (recycleAdId.isEmpty()) {
                    Log.i(TAG, "1V1回收竞猜入口未下发");
                } else {
                    runPvpRecycleQuiz(home, adSlotId, recycleAdId);
                }
            }
            if (wantGold) {
                String goldAdId = findPvpQuizAdId(adIdList, displayConfig, "", true);
                if (goldAdId.isEmpty() && (home.optBoolean("hitGoldGuess", false)
                        || slot.optBoolean("hitGoldGuess", false))) {
                    goldAdId = "BANNER#PVP_GOLD_GUESS";
                }
                if (goldAdId.isEmpty()) {
                    Log.i(TAG, "1V1黄金竞猜入口未下发");
                } else {
                    runPvpGoldQuiz(home, adSlotId, goldAdId);
                }
            }
        } catch (Throwable th) {
            Log.err(TAG, "pvpQuiz err:", th);
        }
    }

    /**
     * 从服务端下发的广告位入口里找回收/黄金竞猜：
     * 黄金按编号含 GOLD 或标题含「黄金」；回收按编号含 RECYCLE 或标题含「回收」。
     */
    private static String findPvpQuizAdId(JSONArray adIdList, JSONObject displayConfig, String fallbackAdId, boolean gold) {
        if (adIdList != null) {
            for (int i = 0; i < adIdList.length(); i++) {
                String id = adIdList.optString(i, "");
                if (id.isEmpty()) {
                    continue;
                }
                String title = "";
                JSONObject config = displayConfig == null ? null : displayConfig.optJSONObject(id);
                if (config != null) {
                    title = config.optString("title", "");
                }
                String upper = id.toUpperCase(Locale.ROOT);
                if (gold) {
                    if (upper.contains("GOLD") || title.contains("黄金")) {
                        return id;
                    }
                } else if (upper.contains("RECYCLE") || title.contains("回收")) {
                    return id;
                }
            }
        }
        if (!gold && fallbackAdId != null && !fallbackAdId.isEmpty()
                && !fallbackAdId.toUpperCase(Locale.ROOT).contains("GOLD")) {
            return fallbackAdId;
        }
        if (!gold && adIdList != null) {
            // 兼容 ST 旧行为：入口没带关键词时，取第一个不是黄金的入口
            for (int i = 0; i < adIdList.length(); i++) {
                String id = adIdList.optString(i, "");
                if (!id.isEmpty() && !id.toUpperCase(Locale.ROOT).contains("GOLD")) {
                    return id;
                }
            }
        }
        return "";
    }

    /**
     * 1V1 能量补给站·每日竞猜（回收答题）：取题 → AI答/百度搜索选答案 →
     * 提交 answerId → 触发奖品后按业务号回查结果。
     */
    private static void runPvpRecycleQuiz(JSONObject home, String adSlotId, String adId) {
        try {
            JSONObject quizResp = MessageUtil.newJSONObject(AntForestRpcCall.queryPvpQuizContent(adId, adSlotId));
            if (MessageUtil.isSecurityVerify(quizResp)) {
                Log.record("森林比赛🆚竞猜查询命中安全验证，本轮停止");
                return;
            }
            if (quizResp == null || (!quizResp.has("contentType") && !quizResp.has("content")
                    && !MessageUtil.checkResultCode(TAG, quizResp))) {
                return;
            }
            JSONObject resp = pvpUnwrap(quizResp);
            if (!"PVP_RECYCLE_QUIZ".equals(resp.optString("contentType", ""))) {
                Log.i(TAG, "1V1竞猜题目类型异常：" + resp.optString("contentType"));
                return;
            }
            JSONObject content = resp.optJSONObject("content");
            if (content == null) {
                Log.record("森林比赛🆚竞猜题目缺失");
                return;
            }
            if (content.optBoolean("answered")) {
                Status.flagToday("forest::pvpQuiz");
                Log.other("森林比赛🆚今日竞猜已答过");
                return;
            }
            String question = content.optString("questionText", "");
            String questionId = content.optString("questionId", "");
            long waterEnergy = content.optLong("waterEnergy", -1L);
            JSONArray answerArr = content.optJSONArray("answers");
            if (question.isEmpty() || questionId.isEmpty() || waterEnergy < 0 || answerArr == null || answerArr.length() == 0) {
                Log.record("森林比赛🆚竞猜题目不完整");
                return;
            }
            List<JSONObject> options = new ArrayList<>();
            List<String> texts = new ArrayList<>();
            for (int i = 0; i < answerArr.length(); i++) {
                JSONObject option = answerArr.optJSONObject(i);
                if (option == null || option.optString("answerId", "").isEmpty() || option.optString("text", "").isEmpty()) {
                    continue;
                }
                options.add(option);
                texts.add(option.optString("text"));
            }
            if (options.isEmpty()) {
                Log.record("森林比赛🆚竞猜选项缺失");
                return;
            }
            long userEnergy = home.optLong("userEnergy", -1L);
            if (userEnergy >= 0 && userEnergy < waterEnergy) {
                Log.record("森林比赛🆚竞猜需浇水" + waterEnergy + "g，当前" + userEnergy + "g 不足，跳过");
                return;
            }
            JSONObject selected = null;
            JSONObject supplied = content.optJSONObject("correctAnswer");
            String suppliedId = supplied == null ? "" : supplied.optString("answerId", "");
            for (JSONObject option : options) {
                if (!suppliedId.isEmpty() && suppliedId.equals(option.optString("answerId"))) {
                    selected = option;
                    break;
                }
            }
            if (selected == null) {
                String answer = io.github.stone.sesame.model.normal.answerAI.AnswerAI.getAnswer(question, texts);
                for (JSONObject option : options) {
                    if (!answer.isEmpty() && answer.equals(option.optString("text"))) {
                        selected = option;
                        break;
                    }
                }
            }
            if (selected == null) {
                selected = options.get(0);
            }
            TimeUtil.sleep(RandomUtil.nextInt(1500, 4000));
            JSONObject submitResp = MessageUtil.newJSONObject(
                    AntForestRpcCall.submitPvpQuizAnswer(adId, questionId, selected.optString("answerId")));
            if (submitResp == null || (!submitResp.has("triggered") && !submitResp.has("correct")
                    && !MessageUtil.checkResultCode(TAG, submitResp))) {
                return;
            }
            JSONObject submitted = pvpUnwrap(submitResp);
            Status.flagToday("forest::pvpQuiz");
            Log.other("森林比赛🆚竞猜" + (submitted.optBoolean("correct") ? "答对" : "已提交")
                    + "#浇水" + waterEnergy + "g");
            if (!submitted.optBoolean("triggered")) {
                return;
            }
            String outBizNo = submitted.optString("outBizNo", "");
            if (outBizNo.isEmpty()) {
                Log.record("森林比赛🆚竞猜已触发奖品但无业务号");
                return;
            }
            TimeUtil.sleep(RandomUtil.nextInt(2000, 5000));
            JSONObject rewardRaw = MessageUtil.newJSONObject(AntForestRpcCall.queryPvpQuizReward(outBizNo));
            if (rewardRaw == null) {
                return;
            }
            String prize = pvpQuizPrize(pvpUnwrap(rewardRaw), outBizNo);
            if (!prize.isEmpty()) {
                Log.other("森林比赛🆚竞猜奖品[" + prize + "]");
            } else {
                Log.record("森林比赛🆚竞猜奖品回查无结果#业务号" + outBizNo);
            }
        } catch (Throwable th) {
            Log.err(TAG, "runPvpRecycleQuiz err:", th);
        }
    }

    /** 黄金竞猜最近一次提交/领奖时间：用于短时防重，避免服务端状态延迟时重复操作（P8 · Love 1.6.7） */
    private static final String GOLD_LAST_SUBMIT_KEY = "forest::pvpGoldLastSubmitAt";
    private static final String GOLD_LAST_CLAIM_KEY = "forest::pvpGoldLastClaimAt";
    private static final long GOLD_ACTION_GUARD_MS = TimeUnit.SECONDS.toMillis(90);

    /**
     * 黄金竞猜：猜黄金涨跌，浇能量押看涨(UP)或看跌(DOWN)。
     * pageStatus：GUESSABLE 可押注 / PENDING 已押待公布 / CLAIMABLE 可领奖 / ROUND_ENDED 本轮已截止。
     * <p>每天有多轮：不写当日已参与标记，每轮由服务端 pageStatus 决定能否参与；
     * 同一轮刚提交/领奖后仅做 90 秒短时防重，避免状态延迟时重复请求（Love 1.6.7 多轮机制）。
     */
    private static void runPvpGoldQuiz(JSONObject home, String adSlotId, String adId) {
        try {
            JSONObject content = queryPvpGoldContent(adSlotId, adId);
            if (content != null) {
                handlePvpGoldContent(home, adSlotId, adId, content, true);
            }
        } catch (Throwable th) {
            Log.err(TAG, "runPvpGoldQuiz err:", th);
        }
    }

    private static JSONObject queryPvpGoldContent(String adSlotId, String adId) {
        JSONObject quizResp = MessageUtil.newJSONObject(AntForestRpcCall.queryPvpQuizContent(adId, adSlotId));
        if (MessageUtil.isSecurityVerify(quizResp)) {
            Log.record("森林比赛🆚黄金竞猜查询命中安全验证，本轮停止");
            return null;
        }
        if (quizResp == null) {
            return null;
        }
        if (!quizResp.has("contentType") && !quizResp.has("content")) {
            if (!MessageUtil.checkResultCode(TAG, quizResp)) {
                TaskCommon.checkForestRestrict(quizResp.optString("resultDesc"));
                return null;
            }
        }
        JSONObject resp = pvpUnwrap(quizResp);
        String contentType = resp.optString("contentType", "");
        Log.i(TAG, "1V1黄金竞猜 contentType=" + contentType + "#adId=" + adId);
        if (!contentType.isEmpty() && !"PVP_GOLD_GUESS".equals(contentType)) {
            Log.i(TAG, "1V1黄金竞猜类型异常：" + contentType);
            return null;
        }
        JSONObject content = resp.optJSONObject("content");
        if (content == null) {
            Log.record("森林比赛🆚黄金竞猜题目缺失");
            return null;
        }
        return content;
    }

    private static void handlePvpGoldContent(JSONObject home, String adSlotId, String adId,
                                             JSONObject content, boolean allowFollowUpAfterClaim) {
        String status = content.optString("pageStatus", "");
        String predictDirection = content.optString("predictDirection", "");
        long waterEnergy = content.optLong("waterEnergy", 10L);
        if ("GUESSABLE".equals(status)) {
            long now = System.currentTimeMillis();
            long lastSubmit = RuntimeInfo.getInstance().getLong(GOLD_LAST_SUBMIT_KEY, 0L);
            if (lastSubmit > 0 && now - lastSubmit < GOLD_ACTION_GUARD_MS) {
                Log.i(TAG, "1V1黄金竞猜刚提交过，等待服务端状态更新");
                return;
            }
            long userEnergy = home.optLong("userEnergy", -1L);
            if (userEnergy >= 0 && userEnergy < waterEnergy) {
                Log.record("森林比赛🆚黄金竞猜需浇水" + waterEnergy + "g，当前" + userEnergy + "g 不足，跳过");
                return;
            }
            String direction = RandomUtil.nextInt(0, 2) == 0 ? "UP" : "DOWN";
            TimeUtil.sleep(RandomUtil.nextInt(1500, 4000));
            JSONObject submitResp = MessageUtil.newJSONObject(
                    AntForestRpcCall.submitPvpGoldQuizAnswer(adId, adSlotId, direction));
            if (MessageUtil.isSecurityVerify(submitResp)) {
                Log.record("森林比赛🆚黄金竞猜提交命中安全验证，本轮停止");
                return;
            }
            if (submitResp == null || (!submitResp.has("resData") && !MessageUtil.checkResultCode(TAG, submitResp))) {
                return;
            }
            JSONObject submitted = pvpUnwrap(submitResp);
            if (MessageUtil.isSecurityVerify(submitted)) {
                Log.record("森林比赛🆚黄金竞猜提交命中安全验证，本轮停止");
                return;
            }
            if (!"SUCCESS".equals(submitted.optString("resultCode", ""))
                    && !submitted.optBoolean("success", false)) {
                Log.record("森林比赛🆚黄金竞猜提交失败#" + submitted.optString("resultDesc", ""));
                return;
            }
            RuntimeInfo.getInstance().put(GOLD_LAST_SUBMIT_KEY, now);
            Log.other("森林比赛🆚黄金竞猜已提交#" + ("UP".equals(direction) ? "看涨" : "看跌")
                    + "#浇水" + waterEnergy + "g");
            String prize = pvpGoldPrize(submitted);
            if (prize.isEmpty() && submitted.optBoolean("triggered")) {
                String outBizNo = submitted.optString("outBizNo", "");
                if (!outBizNo.isEmpty()) {
                    TimeUtil.sleep(RandomUtil.nextInt(2000, 5000));
                    JSONObject rewardRaw = MessageUtil.newJSONObject(AntForestRpcCall.queryPvpQuizReward(outBizNo));
                    if (rewardRaw != null) {
                        prize = pvpQuizPrize(pvpUnwrap(rewardRaw), outBizNo);
                    }
                }
            }
            if (!prize.isEmpty()) {
                Log.other("森林比赛🆚黄金竞猜奖品[" + prize + "]");
            }
        } else if ("CLAIMABLE".equals(status)) {
            long now = System.currentTimeMillis();
            long lastClaim = RuntimeInfo.getInstance().getLong(GOLD_LAST_CLAIM_KEY, 0L);
            if (lastClaim > 0 && now - lastClaim < GOLD_ACTION_GUARD_MS) {
                Log.i(TAG, "1V1黄金竞猜刚领过奖，等待服务端状态更新");
                return;
            }
            TimeUtil.sleep(RandomUtil.nextInt(1500, 4000));
            JSONObject claimResp = MessageUtil.newJSONObject(
                    AntForestRpcCall.claimPvpGoldQuizReward(adId, adSlotId, predictDirection));
            if (claimResp == null) {
                return;
            }
            if (MessageUtil.isSecurityVerify(claimResp)) {
                Log.record("森林比赛🆚黄金竞猜领奖命中安全验证，本轮停止");
                return;
            }
            JSONObject claimed = pvpUnwrap(claimResp);
            if (MessageUtil.isSecurityVerify(claimed)) {
                Log.record("森林比赛🆚黄金竞猜领奖命中安全验证，本轮停止");
                return;
            }
            if ("SUCCESS".equals(claimed.optString("resultCode", "")) || claimed.optBoolean("success", false)) {
                RuntimeInfo.getInstance().put(GOLD_LAST_CLAIM_KEY, now);
                String prize = pvpGoldPrize(claimed);
                Log.other("森林比赛🆚黄金竞猜领奖成功" + (prize.isEmpty() ? "" : "[" + prize + "]"));
                if (allowFollowUpAfterClaim) {
                    // 领奖后同一天可能马上开启下一轮：再取一次题，GUESSABLE 则顺手参与
                    TimeUtil.sleep(RandomUtil.nextInt(1000, 2500));
                    JSONObject nextContent = queryPvpGoldContent(adSlotId, adId);
                    if (nextContent != null) {
                        handlePvpGoldContent(home, adSlotId, adId, nextContent, false);
                    }
                }
            } else {
                Log.record("森林比赛🆚黄金竞猜领奖未成功#" + claimed.optString("resultDesc",
                        claimed.optString("errorMessage", "")));
            }
        } else if ("PENDING".equals(status)) {
            if (!Status.hasFlagToday("forest::pvpGoldPendingLogged")) {
                Status.flagToday("forest::pvpGoldPendingLogged");
                String dirText = "UP".equals(predictDirection) ? "看涨"
                        : ("DOWN".equals(predictDirection) ? "看跌" : "待公布");
                Log.other("森林比赛🆚黄金竞猜已参与#" + dirText + "，等待公布结果");
            }
        } else if ("ROUND_ENDED".equals(status)) {
            if (!Status.hasFlagToday("forest::pvpGoldRoundEnded")) {
                Status.flagToday("forest::pvpGoldRoundEnded");
                Log.other("森林比赛🆚黄金竞猜本轮已截止，等待新一轮");
            }
        } else {
            Log.i(TAG, "1V1黄金竞猜状态未处理：" + status);
        }
    }

    private static String pvpGoldPrize(JSONObject submitted) {
        if (submitted == null) {
            return "";
        }
        JSONObject prizeInfo = submitted.optJSONObject("prizeInfo");
        if (prizeInfo == null) {
            return "";
        }
        JSONObject showCfg = prizeInfo.optJSONObject("rightsShowDataConfig");
        JSONObject showData = showCfg == null ? null : showCfg.optJSONObject("rightsShowData");
        String name = showData == null ? "" : showData.optString("name", "");
        int num = showData == null ? 0 : showData.optInt("num", 0);
        if (name.isEmpty()) {
            name = prizeInfo.optString("prizeDesc", "").trim();
        }
        return num > 1 ? name + "×" + num : name;
    }

    private static JSONObject pvpUnwrap(JSONObject jo) {
        if (jo == null) {
            return null;
        }
        JSONObject data = jo.optJSONObject("resData");
        return data == null ? jo : data;
    }

    private static String pvpQuizPrize(JSONObject rewardResp, String outBizNo) {
        if (rewardResp == null) {
            return "";
        }
        JSONObject result = rewardResp.optJSONObject("combineHandlerVOMap");
        result = result == null ? null : result.optJSONObject("queryWelfareLotteryResult");
        JSONArray draws = result == null ? null : result.optJSONArray("drawInfoList");
        if (draws == null) {
            return "";
        }
        for (int i = 0; i < draws.length(); i++) {
            JSONObject draw = draws.optJSONObject(i);
            if (draw == null || !outBizNo.equals(draw.optString("bizId", ""))) {
                continue;
            }
            String name = draw.optString("prizeName", draw.optString("prizeId", ""));
            int num = draw.optInt("prizeNum", 0);
            JSONObject extInfo = draw.optJSONObject("extInfo");
            String extEnergy = extInfo == null ? "" : extInfo.optString("energyNum", "");
            return name + (num > 0 ? "×" + num : "") + (extEnergy.isEmpty() ? "" : "(" + extEnergy + ")");
        }
        return "";
    }

    private void dress() {
        String dressDetail = dressDetailList.getValue();
        if (dressDetail.isEmpty()) {
            setDressDetail(getDressDetail().toString());
        } else {
            checkDressDetail(dressDetail);
        }
    }

    private JSONObject getDressDetail() {
        JSONObject dressDetail = new JSONObject();
        try {
            JSONObject jo = new JSONObject(AntForestRpcCall.queryHomePage());
            JSONArray ja = jo.getJSONObject("indexDressVO").getJSONArray("dressDetailList");
            for (int i = 0; i < ja.length(); i++) {
                jo = ja.getJSONObject(i);
                String position = jo.getString("position");
                String batchType = jo.getString("batchType");
                dressDetail.put(position, batchType);
            }
        } catch (Throwable th) {
            Log.error(TAG, "getDressDetail err:");
            Log.printStackTrace(TAG, th);
        }
        return dressDetail;
    }

    private void setDressDetail(String dressDetail) {
        dressDetailList.setValue(dressDetail);
        if (ConfigV2.save(UserIdMap.getCurrentUid(), false)) {
            Log.forest("装扮保护🔐皮肤保存,芝麻粒将为你持续保护!");
        }
    }

    private void removeDressDetail(String position) {
        JSONObject jo = getDressDetail();
        jo.remove(position);
        setDressDetail(jo.toString());
    }

    private void checkDressDetail(String dressDetail) {
        String[] positions = {"tree__main", "bg__sky_0", "bg__sky_cloud", "bg__ground_a", "bg__ground_b", "bg__ground_c"};
        try {
            boolean isDressExchanged = false;
            JSONObject jo = new JSONObject(dressDetail);
            for (String position : positions) {
                String batchType = "";
                if (jo.has(position)) {
                    batchType = jo.getString(position);
                }
                if (queryUserDressForBackpack(dressMap.get(position), batchType)) {
                    isDressExchanged = true;
                }
            }
            if (isDressExchanged) {
                Log.forest("装扮保护🔐皮肤修改,芝麻粒已为你自动恢复!");
            }
        } catch (Throwable th) {
            Log.error(TAG, "checkDressDetail err:");
            Log.printStackTrace(TAG, th);
        }
    }

    private Boolean queryUserDressForBackpack(String positionType, String batchType) {
        try {
            JSONObject jo = new JSONObject(AntForestRpcCall.listUserDressForBackpack(positionType));
            if (!MessageUtil.checkResultCode(TAG, jo)) {
                return false;
            }
            JSONArray userHoldDressVOList = jo.getJSONArray("userHoldDressVOList");
            boolean isTakeOff = false;
            for (int i = 0; i < userHoldDressVOList.length(); i++) {
                jo = userHoldDressVOList.getJSONObject(i);
                if (jo.optInt("remainNum", 1) == 0) {
                    if (batchType.equals(jo.getString("batchType"))) {
                        return false;
                    }
                    String position = jo.getJSONArray("posList").getString(0);
                    isTakeOff = takeOffDress(jo.getString("dressType"), position);
                } else if (batchType.equals(jo.getString("batchType"))) {
                    return wearDress(jo.getString("dressType"));
                }
            }

            if (!batchType.isEmpty()) {
                removeDressDetail(dressMap.get(positionType));
                Log.forest("装扮保护🔐皮肤过期,芝麻粒已为你恢复默认!");
            }
            return isTakeOff;
        } catch (Throwable th) {
            Log.error(TAG, "queryUserDressForBackpack err:");
            Log.printStackTrace(TAG, th);
        }
        return false;
    }

    private Boolean wearDress(String dressType) {
        try {
            JSONObject jo = new JSONObject(AntForestRpcCall.wearDress(dressType));
            return MessageUtil.checkResultCode(TAG, jo);
        } catch (Throwable th) {
            Log.error(TAG, "wearDress err:");
            Log.printStackTrace(TAG, th);
        }
        return false;
    }

    private Boolean takeOffDress(String dressType, String position) {
        try {
            JSONObject jo = new JSONObject(AntForestRpcCall.takeOffDress(dressType, position));
            return MessageUtil.checkResultCode(TAG, jo);
        } catch (Throwable th) {
            Log.error(TAG, "takeOffDress err:");
            Log.printStackTrace(TAG, th);
        }
        return false;
    }

    /**
     * The enum Collect status.
     */
    public enum CollectStatus {
        /**
         * Available collect status.
         */
        AVAILABLE,
        /**
         * Waiting collect status.
         */
        WAITING,
        /**
         * Insufficient collect status.
         */
        INSUFFICIENT,
        /**
         * Robbed collect status.
         */
        ROBBED
    }

    /**
     * The type Bubble timer task.
     */
    private class BubbleTimerTask extends ChildModelTask {

        /**
         * The User id.
         */
        private final String userId;

        /**
         * The Bubble id.
         */
        private final long bubbleId;

        /**
         * The ProduceTime.
         */
        private final long produceTime;
        private final String userName;

        /**
         * Instantiates a new Bubble timer task.
         */
        BubbleTimerTask(String ui, long bi, long pt, String un) {
            super(AntForestV2.getBubbleTimerTid(ui, bi), pt - advanceTimeInt);
            userId = ui;
            bubbleId = bi;
            produceTime = pt;
            userName = un;
        }

        @Override
        public Runnable setRunnable() {
            return () -> {
                if (isForestRestricted() && !Objects.equals(userId, selfId)) {
                    recordRestrictSkip("bubble", "蹲点收取");
                    return;
                }
                // 302 非好友当日缓存：对方已删好友，蹲点也不再尝试
                if (Status.hasFlagToday("forest::notFriend::" + userId)) {
                    return;
                }
                int averageInteger = offsetTimeMath.getAverageInteger();
                long readyTime = produceTime - advanceTimeInt + averageInteger - delayTimeMath.getAverageInteger() - System.currentTimeMillis() + 70;
                if (readyTime > 0) {
                    try {
                        Thread.sleep(readyTime);
                    } catch (InterruptedException e) {
                        Log.error("终止[" + userName + "]蹲点收取任务, 任务ID[" + getId() + "]");
                        return;
                    }
                }
                Log.forest("执行蹲点收取[" + userName + "]" + "时差[" + averageInteger + "]ms" + "提前[" + advanceTimeInt + "]ms");
                collectEnergy(new CollectEnergyEntity(userId, null, AntForestRpcCall.getCollectEnergyRpcEntity(null, userId, bubbleId)), userName);
            };
        }
    }

    public static String getBubbleTimerTid(String ui, long bi) {
        return "BT|" + ui + "|" + bi;
    }

    public enum ItemStatus {
        NO_ENOUGH_POINT, NO_ENOUGH_STOCK, REACH_LIMIT, SECKILL_NOT_BEGIN, SECKILL_HAS_END, HAS_NEVER_EXPIRE_DRESS;

        public static final String[] nickNames = {"活力值不足", "库存量不足", "兑换达上限", "秒杀未开始", "秒杀已结束", "不限时皮肤"};

        public String nickName() {
            return nickNames[ordinal()];
        }
    }

    public enum PropGroup {
        shield, boost, doubleClick, energyRain, vitalitySignDouble, stealthCard, robExpandCard;

        public static final String[] nickNames = {"能量保护罩", "时光加速器", "能量双击卡", "能量雨卡", "活力翻倍卡", "隐身卡", "能量翻倍卡"};

        public String nickName() {
            return nickNames[ordinal()];
        }
    }

    public interface WaterFriendType {

        int WATER_00 = 0;
        int WATER_10 = 1;
        int WATER_18 = 2;
        int WATER_33 = 3;
        int WATER_66 = 4;

        String[] nickNames = {"不浇水", "浇水10克", "浇水18克", "浇水33克", "浇水66克"};
        int[] waterEnergy = {0, 10, 18, 33, 66};
    }

    public interface HelpFriendCollectType {

        int NONE = 0;
        int HELP = 1;
        int NOT_HELP = 2;

        String[] nickNames = {"不复活能量", "复活已选好友", "复活未选好友"};
    }

    public interface ConsumeAnimalPropType {

        int NONE = 0;
        int SEQUENCE = 1;
        int QUANTITY = 2;

        String[] nickNames = {"不派遣动物", "按默认顺序派遣", "按最大数量派遣"};
    }

    public interface UsePropType {

        int CLOSE = 0;
        int ALL = 1;
        int ONLY_LIMIT_TIME = 2;

        String[] nickNames = {"关闭", "所有道具", "限时道具"};
    }

    public interface CollectSelfType {
        int ALL = 0;
        int OVER_THRESHOLD = 1;
        int BELOW_THRESHOLD = 2;

        String[] nickNames = {"所有", "大于阈值", "小于阈值"};
    }

    public interface whackModeNames {
        int CLOSE = 0;
        int WHACK_MODE_COMPATIBLE = 1;
        int WHACK_MODE_AGGRESSIVE = 2;
        String[] nickNames = {"关闭", "兼容模式", "激进模式"};
    }
}
