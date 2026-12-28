package io.github.stone.sesame.model.task.antSports;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedHelpers;
import io.github.stone.sesame.data.ConfigV2;
import io.github.stone.sesame.data.ModelFields;
import io.github.stone.sesame.data.ModelGroup;
import io.github.stone.sesame.data.TokenConfig;
import io.github.stone.sesame.data.modelFieldExt.BooleanModelField;
import io.github.stone.sesame.data.modelFieldExt.ChoiceModelField;
import io.github.stone.sesame.data.modelFieldExt.IntegerModelField;
import io.github.stone.sesame.data.modelFieldExt.SelectModelField;
import io.github.stone.sesame.data.modelFieldExt.SelectListModelField;
import io.github.stone.sesame.data.modelFieldExt.StringModelField;
import io.github.stone.sesame.data.task.ModelTask;
import io.github.stone.sesame.entity.AlipayAntSportsTaskList;
import io.github.stone.sesame.entity.WalkPathThemeMapList;
import io.github.stone.sesame.entity.AlipayUser;
import io.github.stone.sesame.entity.WalkPath;
import io.github.stone.sesame.hook.ApplicationHook;
import io.github.stone.sesame.hook.Toast;
import io.github.stone.sesame.model.task.antGame.TaskAlternative;
import io.github.stone.sesame.model.base.TaskCommon;
import io.github.stone.sesame.model.extensions.ExtensionsHandle;
import io.github.stone.sesame.model.task.antStall.AntStall;
import io.github.stone.sesame.model.task.antStall.AntStallRpcCall;
import io.github.stone.sesame.util.Log;
import io.github.stone.sesame.util.TaskIconUtil;
import io.github.stone.sesame.util.MessageUtil;
import io.github.stone.sesame.util.RandomUtil;
import io.github.stone.sesame.util.Status;
import io.github.stone.sesame.util.StringUtil;
import io.github.stone.sesame.util.TimeUtil;
import io.github.stone.sesame.util.idMap.AntSportsTaskListMap;
import io.github.stone.sesame.util.idMap.AntStallTaskListMap;
import io.github.stone.sesame.util.idMap.PathThemeMapListMap;
import io.github.stone.sesame.util.idMap.UserIdMap;

public class AntSports extends ModelTask {

    private static final String TAG = AntSports.class.getSimpleName();

    private int tmpStepCount = -1;
    // 可加入的候选路线(按完成次数升序), 供"选中的路线无授权"时依次尝试
    private final java.util.List<String> pathCandidates = new java.util.ArrayList<>();
    // 最近一次加入路线的错误码, 用于识别"路线未授权"
    private static String lastJoinErrorCode = "";
    private BooleanModelField walk;
    private SelectListModelField walkThemeList;
    private ChoiceModelField walkFallbackTheme;
    private BooleanModelField walkReviveStep;
    private BooleanModelField receiveCoinAsset;
    private ChoiceModelField donateCharityCoinType;
    private IntegerModelField donateCharityCoinAmount;
    private BooleanModelField coinExchangeDoubleCard;
    private IntegerModelField minExchangeCount;
    private IntegerModelField earliestSyncStepTime;
    private IntegerModelField latestExchangeTime;
    private IntegerModelField syncStepCount;
    private IntegerModelField walkPaceMs;
    private BooleanModelField tiyubiz;
    private BooleanModelField club;
    private ChoiceModelField clubTrainItemType;
    private ChoiceModelField clubTradeMemberType;
    private SelectModelField clubTradeMemberList;
    private BooleanModelField sportsTasks;
    private BooleanModelField AutoAntSportsTaskList;
    private SelectModelField AntSportsTaskList;
    private BooleanModelField neverLand;

    // 处理签到
    private BooleanModelField QUERY_SIGN;
    // 处理任务中心

    private BooleanModelField QUERY_TASK_CENTER;

    // 处理气泡任务
    private BooleanModelField QUERY_BUBBLE_TASK;

    // 兑换权益
    private BooleanModelField QUERY_ITEM_LIST;

    //能量泵
    private BooleanModelField WALK_GRID;

    private IntegerModelField WALK_GRID_LIMIT;
    // 体育游乐记（love 移植，v20804 并入本模块）
    private BooleanModelField sportsPlayEnable;
    private BooleanModelField sportsPlaySupply;
    private BooleanModelField sportsPlayTasks;
    private BooleanModelField sportsPlayClaim;
    private BooleanModelField sportsPlaySwitchCity;
    private IntegerModelField sportsPlayMaxForward;
    private IntegerModelField sportsPlayMaxTask;

    // 芝麻粒游乐记（love 移植，v20804 并入本模块）
    private BooleanModelField dogEnable;
    private BooleanModelField dogDoTask;
    private BooleanModelField dogSwitchCity;
    private IntegerModelField dogMaxForward;
    private BooleanModelField exchangePiecesEnable;
    private ChoiceModelField exchangePiecesScope;
    private StringModelField exchangePiecesPrizeId;
    private BooleanModelField exchangePiecesAutoPick;
    private IntegerModelField exchangePiecesMax;

    private IntegerModelField WALK_GRID_MAX;

    private BooleanModelField MapListSwitch;

    private BooleanModelField awardspecialActivityReceive;

    private SelectModelField neverLandBenefitList;
    private ChoiceModelField energyStrategy;

    @Override
    public String getName() {
        return "运动";
    }

    @Override
    public ModelGroup getGroup() {
        return ModelGroup.SPORTS;
    }

    @Override
    public ModelFields getFields() {
        ModelFields modelFields = new ModelFields();
        modelFields.addField(walk = new BooleanModelField("walk", "行走路线 | 开启", false));
        // 确保 nickNames 和 values 已初始化
        WalkPathThemeMapList.getList();
        // 新：多选主题（勾选顺序即执行顺序）；兜底主题在主题多选弹窗里行内单选，不再单独占字段
        modelFields.addField(walkThemeList = new SelectListModelField("walkThemeList", "行走路线 | 路线主题(可多选)", new ArrayList<>(), "按勾选顺序依次完成未完成路线（可 ↑↓ 调整）；弹窗内圆圈=兜底主题（全部完成后走）"));
        walkThemeList.setParentCode("walk");
        // 兜底主题：隐藏字段，值由「路线主题(可多选)」弹窗内圆圈单选写入（值=主题下标）
        modelFields.addField(walkFallbackTheme = new ChoiceModelField("walkFallbackTheme", "行走路线 | 兜底主题", 0, WalkPathThemeMapList.nickNames));
        walkFallbackTheme.setHidden(true);
        modelFields.addField(walkPaceMs = new IntegerModelField("walkPaceMs", "行走路线 | 每步间隔(毫秒)", 20, 0, 2000));
        walkPaceMs.setParentCode("walk");
        modelFields.addField(walkReviveStep = new BooleanModelField("walkReviveStep", "行走路线 | 步数复活", false));
        walkReviveStep.setParentCode("walk");
        modelFields.addField(sportsTasks = new BooleanModelField("sportsTasks", "运动任务", false));
        modelFields.addField(AutoAntSportsTaskList = new BooleanModelField("AutoAntSportsTaskList", "运动任务 | 推荐黑白名单", true));
        modelFields.addField(AntSportsTaskList = new SelectModelField("AntSportsTaskList", "运动任务 | 黑名单列表", new LinkedHashSet<>(), AlipayAntSportsTaskList::getList));
        modelFields.addField(receiveCoinAsset = new BooleanModelField("receiveCoinAsset", "收运动币", false));
        modelFields.addField(club = new BooleanModelField("club", "抢好友 | 开启", false));
        modelFields.addField(clubTrainItemType = new ChoiceModelField("clubTrainItemType", "抢好友 | 训练动作", TrainItemType.NONE, TrainItemType.nickNames));
        modelFields.addField(clubTradeMemberType = new ChoiceModelField("clubTradeMemberType", "抢好友 | 抢购动作", TradeMemberType.NONE, TradeMemberType.nickNames));
        modelFields.addField(clubTradeMemberList = new SelectModelField("clubTradeMemberList", "抢好友 | 好友列表", new LinkedHashSet<>(), AlipayUser::getList));
        modelFields.addField(tiyubiz = new BooleanModelField("tiyubiz", "文体中心", false));
        modelFields.addField(syncStepCount = new IntegerModelField("syncStepCount", "同步步数 | 自定义", 22000));
        modelFields.addField(earliestSyncStepTime = new IntegerModelField("earliestSyncStepTime", "同步步数 | 最早同步时间(24小时制)", 7, 0, 23));
        modelFields.addField(latestExchangeTime = new IntegerModelField("latestExchangeTime", "行走捐 | 最晚捐步时间(24小时制)", 22));
        modelFields.addField(minExchangeCount = new IntegerModelField("minExchangeCount", "行走捐 | 最小捐步步数", 10));
        modelFields.addField(neverLand = new BooleanModelField("neverLand", "健康岛 | 开启", false));
        modelFields.addField(QUERY_SIGN = new BooleanModelField("QUERY_SIGN", "健康岛 | 每日签到", false));
        modelFields.addField(QUERY_TASK_CENTER = new BooleanModelField("QUERY_TASK_CENTER", "健康岛 | 做任务 加能量", false));
        modelFields.addField(QUERY_BUBBLE_TASK = new BooleanModelField("QUERY_BUBBLE_TASK", "健康岛 | 领取能量球奖励", false));
        modelFields.addField(QUERY_ITEM_LIST = new BooleanModelField("QUERY_ITEM_LIST", "健康岛 | 健康能量兑好礼", false));
        modelFields.addField(WALK_GRID = new BooleanModelField("WALK_GRID", "健康岛 | 能量泵", false));
        modelFields.addField(WALK_GRID_MAX = new IntegerModelField("WALK_GRID_MAX", "健康岛 | 单次执行能量泵最大次数(不限:0)", 5));
        modelFields.addField(WALK_GRID_LIMIT = new IntegerModelField("WALK_GRID_LIMIT", "健康岛 | 使用能量泵剩余能量值(低于该值停止使用)", 10000));
        modelFields.addField(exchangePiecesEnable = new BooleanModelField("exchangePiecesEnable", "健康岛 | 红包碎片兑换", false));
        modelFields.addField(exchangePiecesScope = new ChoiceModelField("exchangePiecesScope", "健康岛 | 兑换碎片范围", 1,
                new String[]{"全部可用碎片", "仅即将到期碎片"}));
        exchangePiecesScope.setParentCode("exchangePiecesEnable");
        exchangePiecesScope.setDescription("全部可用碎片：账户里能兑的碎片都用（含未到期）；仅即将到期碎片：只在有快过期碎片时兑换");
        modelFields.addField(exchangePiecesPrizeId = new StringModelField("exchangePiecesPrizeId", "健康岛 | 指定兑换礼品ID", ""));
        exchangePiecesPrizeId.setParentCode("exchangePiecesEnable");
        modelFields.addField(exchangePiecesAutoPick = new BooleanModelField("exchangePiecesAutoPick", "健康岛 | 自动选择礼品(抓取ID和名字)", true));
        exchangePiecesAutoPick.setParentCode("exchangePiecesEnable");
        modelFields.addField(exchangePiecesMax = new IntegerModelField("exchangePiecesMax", "健康岛 | 单次兑换最多消耗碎片", 500, 1, 100000));
        exchangePiecesMax.setParentCode("exchangePiecesEnable");
        modelFields.addField(MapListSwitch = new BooleanModelField("MapListSwitch", "健康岛 | 自动切岛", false));
        modelFields.addField(awardspecialActivityReceive = new BooleanModelField("awardspecialActivityReceive", "健康岛 | 领取活动岛奖励", false));
        // ---------- 体育游乐记 ----------
        modelFields.addField(sportsPlayEnable = new BooleanModelField("sportsPlayEnable", "开启体育游乐记", false));
        modelFields.addField(sportsPlaySupply = new BooleanModelField("sportsPlaySupply", "体育游乐记 | 跑前刷新体力", true));
        sportsPlaySupply.setParentCode("sportsPlayEnable");
        modelFields.addField(sportsPlayTasks = new BooleanModelField("sportsPlayTasks", "体育游乐记 | 自动做任务(浏览/点击)", true));
        sportsPlayTasks.setParentCode("sportsPlayEnable");
        modelFields.addField(sportsPlayClaim = new BooleanModelField("sportsPlayClaim", "体育游乐记 | 自动领任务奖励", true));
        sportsPlayClaim.setParentCode("sportsPlayEnable");
        modelFields.addField(sportsPlaySwitchCity = new BooleanModelField("sportsPlaySwitchCity", "体育游乐记 | 到终点后自动换城市记录", true));
        sportsPlaySwitchCity.setParentCode("sportsPlayEnable");
        modelFields.addField(sportsPlayMaxForward = new IntegerModelField("sportsPlayMaxForward", "体育游乐记 | 单轮前进上限(次)", 200, 1, 2000));
        sportsPlayMaxForward.setParentCode("sportsPlayEnable");
        modelFields.addField(sportsPlayMaxTask = new IntegerModelField("sportsPlayMaxTask", "体育游乐记 | 单轮做任务上限(个)", 30, 1, 40));
        sportsPlayMaxTask.setParentCode("sportsPlayEnable");

        // ---------- 芝麻粒游乐记 ----------
        modelFields.addField(dogEnable = new BooleanModelField("dogEnable", "开启芝麻粒游乐记", false));
        modelFields.addField(dogDoTask = new BooleanModelField("dogDoTask", "芝麻粒游乐记 | 自动完成游乐记任务弹窗", true));
        dogDoTask.setParentCode("dogEnable");
        modelFields.addField(dogSwitchCity = new BooleanModelField("dogSwitchCity", "芝麻粒游乐记 | 到终点后自动换城市", false));
        dogSwitchCity.setParentCode("dogEnable");
        modelFields.addField(dogMaxForward = new IntegerModelField("dogMaxForward", "芝麻粒游乐记 | 单城市前进上限(次)", 10, 0, 200));
        dogMaxForward.setParentCode("dogEnable");
        return modelFields;
    }

    public static final String DISPLAY_NAME = "悦动健康岛";
    public static final ModelGroup MODULE_GROUP = ModelGroup.SPORTS;

    @Override
    public void boot(ClassLoader classLoader) {
        try {
            XposedHelpers.findAndHookMethod("com.alibaba.health.pedometer.core.datasource.PedometerAgent", classLoader, "readDailyStep", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    int hour = Integer.parseInt(Log.getFormatTime().split(":")[0]);
                    int originStep = (Integer) param.getResult();
                    int step = tmpStepCount();
                    if (!Status.hasFlagToday("sport::syncStep") && hour >= earliestSyncStepTime.getValue() && originStep < step) {
                        param.setResult(step);
                    }
                }
            });
            Log.i(TAG, "hook readDailyStep successfully");
        } catch (Throwable t) {
            Log.error(TAG, "hook readDailyStep err:");
            Log.printStackTrace(TAG, t);
        }
    }

    @Override
    public Boolean check() {
        if (TaskCommon.IS_ENERGY_TIME) {
            Log.sports("任务暂停⏸️支付宝运动:当前为仅收能量时间");
            return false;
        }
        return true;
    }

    @Override
    public void run() {
        try {
            int hour = Integer.parseInt(Log.getFormatTime().split(":")[0]);
            if (!Status.hasFlagToday("sport::syncStep") && hour >= earliestSyncStepTime.getValue()) {
                JSONObject jo = new JSONObject(AntSportsRpcCall.queryWalkStep());
                if (!MessageUtil.checkResultCode(TAG, jo)) {
                    return;
                }
                int stepCount = jo.optInt("stepCount");
                addChildTask(new ChildModelTask("syncStep", () -> {
                    int step = tmpStepCount();
                    if (stepCount < step) {
                        try {
                            if (syncStep(step)) {
                                Toast.show("同步步数🏃🏻‍♂️[" + step + "步]");
                                Log.sports("同步步数🏃🏻‍♂️[" + step + "步]#[" + UserIdMap.getShowName(UserIdMap.getCurrentUid()) + "]");
                                Status.flagToday("sport::syncStep");
                            } else {
                                Log.sports("同步运动步数失败:" + step);
                                Log.error("同步运动步数失败:" + step);
                            }
                        } catch (Throwable t) {
                            Log.printStackTrace(TAG, t);
                        }
                    }
                }));
            }

            if (walk.getValue()) {
                // 步数复活（v21143）：每天自动跑一遍，先复活再行走；强制执行会清 sport:: 标记重查
                if (Boolean.TRUE.equals(walkReviveStep.getValue())
                        && !Status.hasFlagToday("sport::reviveStep")) {
                    reviveStepsIfPossible();
                    Status.flagToday("sport::reviveStep");
                }
                walk(syncStepCount.getValue());
            }

            //初始任务列表
            if (!Status.hasFlagToday("BlackList::initAntSports")) {
                initAntSportsTaskListMap(AutoAntSportsTaskList.getValue(), sportsTasks.getValue());
                Status.flagToday("BlackList::initAntSports");
            }

            //初始化行走主题列表
            if (!Status.hasFlagToday("WalkPathTheme::init")) {
                initWalkPathThemeMap();
                Status.flagToday("WalkPathTheme::init");
            }



            if (minExchangeCount.getValue() > 0) {
                queryWalkStep();
            }

            if (tiyubiz.getValue()) {
                userTaskGroupQuery("SPORTS_DAILY_SIGN_GROUP");
                userTaskGroupQuery("SPORTS_DAILY_GROUP");
                userTaskRightsReceive();
                pathFeatureQuery();
                //{"error":3000,"errorMessage":"系统出错，正在排查","errorNo":3,"errorTip":"3000"}
            }

            if (club.getValue()) {
                queryClubHome();
            }

            if (sportsTasks.getValue()) {
                sportsTasks();
            }

            if (receiveCoinAsset.getValue()) {
                receiveCoinAsset();
                AntSportsRpcCall.pickAllEnergyBall();
            }

            //执行悦动健康岛
            if (neverLand.getValue()) {
                neverlandrun();
                // 悦动健康岛信息记录
                healthIslandInfo();
            }

            // 体育游乐记（love 1.6.1 全量移植）
            if (Boolean.TRUE.equals(sportsPlayEnable.getValue())) {
                int maxTask = safeInt(sportsPlayMaxTask.getValue(), 30);
                int maxForward = safeInt(sportsPlayMaxForward.getValue(), 200);
                if (maxTask <= 0) {
                    maxTask = 30;
                }
                if (maxForward <= 0) {
                    maxForward = 200;
                }
                io.github.stone.sesame.model.task.sesameSports.SesameSportsRunner.runOnce(
                        Boolean.TRUE.equals(sportsPlaySupply.getValue()),
                        Boolean.TRUE.equals(sportsPlayClaim.getValue()),
                        Boolean.TRUE.equals(sportsPlayTasks.getValue()),
                        Boolean.TRUE.equals(sportsPlaySwitchCity.getValue()),
                        maxTask,
                        maxForward);
            }
            // 芝麻粒游乐记（love 移植，v20874 按 love 重写）
            if (Boolean.TRUE.equals(dogEnable.getValue())) {
                io.github.stone.sesame.model.task.sesameDog.SesameDogRunner.runOnce(
                        Boolean.TRUE.equals(dogDoTask.getValue()),
                        Boolean.TRUE.equals(dogSwitchCity.getValue()),
                        safeInt(dogMaxForward.getValue(), 100));
            }

            // 运动信息记录
            sportsInfo();

            // 行走路线信息记录(仅开启"行走路线"时查询)
            if (walk.getValue()) {
                routeInfo();
            }

        } catch (Throwable t) {
            Log.error(TAG, "start.run err:");
            Log.printStackTrace(TAG, t);
        }
    }

    /**
     * 同步运动步数到服务端。
     * 10.6.x(旧版): RpcManager 通过静态工厂 a() 获取单例, 再调用实例方法 a(int, boolean, String)。
     * 10.8.x/12.x(中/新版): 静态工厂已被移除, 单例迁移到
     * com.alipay.mobile.healthcommon.obfuscated.c.a 的静态字段(10.8.66 反编译字段名 a/f198771a, 12.12.50 为 a),
     * 实例方法名与签名保持不变。因此这里先按旧版取单例, 失败再走新版单例字段。
     */
    private boolean syncStep(int step) {
        try {
            ClassLoader classLoader = ApplicationHook.getClassLoader();
            Class<?> rpcManagerClass = classLoader.loadClass("com.alibaba.health.pedometer.intergation.rpc.RpcManager");
            Object rpcManager;
            try {
                rpcManager = XposedHelpers.callStaticMethod(rpcManagerClass, "a");
            } catch (Throwable oldVersionError) {
                Class<?> holderClass = classLoader.loadClass("com.alipay.mobile.healthcommon.obfuscated.c.a");
                Object holder;
                try {
                    holder = XposedHelpers.getStaticObjectField(holderClass, "a");
                } catch (Throwable fieldError) {
                    holder = XposedHelpers.getStaticObjectField(holderClass, "f198771a");
                }
                rpcManager = holder;
            }
            return (Boolean) XposedHelpers.callMethod(rpcManager, "a", step, Boolean.FALSE, "system");
        } catch (Throwable t) {
            Log.error(TAG, "syncStep err:");
            Log.printStackTrace(TAG, t);
            return false;
        }
    }

    /**
     * 行走路线信息记录(信息记录): 当前路线/城市/累计走路数据, 读不到的字段以空格占位, 仅walk开关开启时执行
     */
    private void routeInfo() {
        String joinedPathId = "";
        Integer todayStepCount = null;
        Integer totalEnergyNum = null;
        String totalGoDistanceKm = "";
        String totalGoStepCount = "";
        String pathName = "";
        String cityName = "";
        String themeName = "";             // 当前路线所属主题名(queryPath.path.themeId与queryThemeList条目匹配)
        String pathThemeId = "";
        String pathLength = "";
        String pathStepCount = "";
        Integer themeCount = null;         // 主题数(queryThemeList.themeList)
        Integer cityCount = null;          // 城市数(所有主题queryWorldMap的cityList去重)
        Integer receiveKnowledgeSum = null; // 已收见闻总数(所有城市receiveKnowledgeCount之和)
        Integer pathCount = null;          // 线路总数(所有城市的cityPathList条数累计)
        Integer pathCompleteTimes = null;  // 完成所有线路次数(所有城市每条线路completeCount之和)
        Integer completedPathCount = null; // 服务端累计完成线路次数
        try {
            JSONObject jo = new JSONObject(AntSportsRpcCall.queryUser());
            if (MessageUtil.checkSuccess(TAG, jo)) {
                JSONObject data = jo.optJSONObject("data");
                if (data != null) {
                    joinedPathId = data.optString("joinedPathId", "");
                    JSONObject myPositionModel = data.optJSONObject("myPositionModel");
                    if (myPositionModel != null && myPositionModel.has("stepCount")) {
                        todayStepCount = myPositionModel.optInt("stepCount");
                    }
                    if (data.has("totalEnergyNum")) {
                        totalEnergyNum = data.optInt("totalEnergyNum");
                    }
                    totalGoDistanceKm = data.optString("totalGoDistanceKm", "");
                    totalGoStepCount = data.optString("totalGoStepCount", "");
                }
            }
        } catch (Throwable t) {
            Log.error(TAG, "routeInfo queryUser err:");
            Log.printStackTrace(TAG, t);
        }
        if (!StringUtil.isEmpty(joinedPathId)) {
            try {
                JSONObject data = queryPath(joinedPathId);
                if (data != null) {
                    JSONObject path = data.optJSONObject("path");
                    if (path != null) {
                        pathName = path.optString("name", "");
                        pathLength = path.optString("pathLength", "");
                        pathStepCount = path.optString("pathStepCount", "");
                        pathThemeId = path.optString("themeId", "");
                    }
                    JSONObject cityDetailVO = data.optJSONObject("cityDetailVO");
                    if (cityDetailVO != null) {
                        cityName = cityDetailVO.optString("name", "");
                    }
                    if (data.has("completedPathCount")) {
                        completedPathCount = data.optInt("completedPathCount");
                    }
                }
            } catch (Throwable t) {
                Log.error(TAG, "routeInfo queryPath err:");
                Log.printStackTrace(TAG, t);
            }
        }
        // 主题/城市/线路三级统计(独立容错,失败不影响主输出; 单主题或单城市失败跳过)
        try {
            JSONObject joTheme = new JSONObject(AntSportsRpcCall.queryThemeList());
            if (MessageUtil.checkSuccess(TAG, joTheme)) {
                JSONObject dataTheme = joTheme.optJSONObject("data");
                if (dataTheme != null) {
                    JSONArray themeList = dataTheme.optJSONArray("themeList");
                    if (themeList != null) {
                        themeCount = themeList.length();
                        // 遍历所有主题的世界地图: 收集城市(按cityId去重)与已收见闻总数
                        Set<String> cityIdSet = new LinkedHashSet<>();
                        int knowledgeSum = 0;
                        for (int i = 0; i < themeList.length(); i++) {
                            JSONObject themeItem = themeList.optJSONObject(i);
                            if (themeItem == null) {
                                continue;
                            }
                            String themeId = themeItem.optString("themeId", "");
                            if (StringUtil.isEmpty(themeId)) {
                                continue;
                            }
                            // 匹配当前路线所属主题名
                            if (!StringUtil.isEmpty(pathThemeId) && pathThemeId.equals(themeId)) {
                                themeName = themeItem.optString("themeName", "");
                            }
                            JSONObject worldMapData = queryWorldMap(themeId);
                            if (worldMapData == null) {
                                continue;
                            }
                            JSONArray cityList = worldMapData.optJSONArray("cityList");
                            if (cityList == null) {
                                continue;
                            }
                            for (int j = 0; j < cityList.length(); j++) {
                                JSONObject cityItem = cityList.optJSONObject(j);
                                if (cityItem == null) {
                                    continue;
                                }
                                JSONObject knowledge = cityItem.optJSONObject("knowledge");
                                if (knowledge == null) {
                                    // 无knowledge数据的条目(如"全国")不计入城市与见闻
                                    continue;
                                }
                                String cityId = cityItem.optString("cityId", "");
                                if (!cityIdSet.contains(cityId)) {
                                    cityIdSet.add(cityId);
                                }
                                knowledgeSum += knowledge.optInt("receiveKnowledgeCount", 0);
                            }
                        }
                        if (!cityIdSet.isEmpty()) {
                            cityCount = cityIdSet.size();
                            receiveKnowledgeSum = knowledgeSum;
                            // 线路总数与完成次数: 逐城市统计该城市线路条数并累加每条线路完成次数
                            int totalPathCount = 0;
                            int totalCompleteTimes = 0;
                            for (String cityId : cityIdSet) {
                                if (StringUtil.isEmpty(cityId)) {
                                    continue;
                                }
                                JSONObject cityData = queryCityPath(cityId);
                                if (cityData == null) {
                                    continue;
                                }
                                JSONArray cityPathList = cityData.optJSONArray("cityPathList");
                                if (cityPathList == null) {
                                    continue;
                                }
                                totalPathCount += cityPathList.length();
                                for (int k = 0; k < cityPathList.length(); k++) {
                                    JSONObject cityPath = cityPathList.optJSONObject(k);
                                    if (cityPath != null) {
                                        totalCompleteTimes += cityPath.optInt("completeCount", 0);
                                    }
                                }
                            }
                            pathCount = totalPathCount;
                            pathCompleteTimes = totalCompleteTimes;
                        }
                    }
                }
            }
        } catch (Throwable t) {
            Log.error(TAG, "routeInfo queryThemeList err:");
            Log.printStackTrace(TAG, t);
        }
        // 当前[主题-城市-路线], 缺失的层级自动省略
        StringBuilder routeDesc = new StringBuilder();
        if (!StringUtil.isEmpty(themeName)) {
            routeDesc.append(themeName).append("-");
        }
        if (!StringUtil.isEmpty(cityName)) {
            routeDesc.append(cityName).append("-");
        }
        routeDesc.append(pathName);
        Log.info("行走路线🚶[" + UserIdMap.getShowName(UserIdMap.getCurrentUid()) + "]今日步数" + Log.n(todayStepCount) + ";当前[" + routeDesc + "](" + pathLength + "km/" + pathStepCount + "步);累计走路" + totalGoStepCount + "步/" + totalGoDistanceKm + "km;路线能量" + Log.n(totalEnergyNum) + ";主题" + Log.n(themeCount) + "个;城市" + Log.n(cityCount) + "个见闻" + Log.n(receiveKnowledgeSum) + ";线路" + Log.n(pathCount) + "条完成" + Log.n(pathCompleteTimes) + "次" + (completedPathCount != null ? ";累计完成" + completedPathCount + "次" : "") + ";");
        io.github.stone.sesame.data.DashboardState.putFields(
                "walkSteps", todayStepCount,
                "walkKm", totalGoDistanceKm == null || totalGoDistanceKm.isEmpty() ? null : totalGoDistanceKm,
                "walkEnergy", totalEnergyNum,
                "walkLines", pathCount,
                "walkLineDone", pathCompleteTimes);
    }

    public int tmpStepCount() {
        if (tmpStepCount >= 0) {
            return tmpStepCount;
        }
        tmpStepCount = syncStepCount.getValue();
        if (tmpStepCount > 0) {
            tmpStepCount = RandomUtil.nextInt(tmpStepCount, tmpStepCount + 2000);
            if (tmpStepCount > 100000) {
                tmpStepCount = 100000;
            }
        }
        return tmpStepCount;
    }

    public static void initAntSportsTaskListMap(boolean AutoAntSportsTaskList, boolean sportsTasks) {
        try {
            //初始化AntSportsTaskListMap
            AntSportsTaskListMap.load();
            Set<String> blackList = new HashSet<>();
            blackList.add("下载登录AI健康管家");

            Set<String> whiteList = new HashSet<>();// 从黑名单中移除该任务
            for (String task : blackList) {
                AntSportsTaskListMap.add(task, "");
            }

            if (sportsTasks) {
                JSONObject jo = new JSONObject(AntSportsRpcCall.queryCoinTaskPanel());
                if (MessageUtil.checkSuccess(TAG, jo)) {
                    jo = jo.getJSONObject("data");
                    if (jo.has("taskList")) {
                        JSONArray taskLists = jo.getJSONArray("taskList");
                        for (int i = 0; i < taskLists.length(); i++) {
                            JSONObject taskList = taskLists.getJSONObject(i);
                            String taskName = taskList.getString("taskName");
                            AntSportsTaskListMap.add(taskName, TaskIconUtil.extractIcon(taskList));
                        }
                    }
                }

                //保存任务到配置文件
                AntSportsTaskListMap.save();
                Log.sports("同步任务🉑运动任务列表");

                //自动按模块初始化设定调整黑名单和白名单
                if (AutoAntSportsTaskList) {
                    // 初始化黑白名单（使用集合统一操作）
                    ConfigV2 config = ConfigV2.INSTANCE;
                    ModelFields AntSports = config.getModelFieldsMap().get("AntSports");
                    SelectModelField AntSportsTaskList = (SelectModelField) AntSports.get("AntSportsTaskList");
                    if (AntSportsTaskList == null) {
                        return;
                    }
                    // 2. 批量添加黑名单任务（确保存在）
                    Set<String> currentValues = AntSportsTaskList.getValue();//该处直接返回列表地址
                    if (currentValues != null) {
                        for (String task : blackList) {
                            if (!currentValues.contains(task)) {
                                AntSportsTaskList.add(task, 0);
                            }
                        }
                    }
                    currentValues = AntSportsTaskList.getValue();//该处直接返回列表地址
                    if (currentValues != null) {

                        // 3. 批量移除白名单任务（从现有列表中删除）
                        for (String task : whiteList) {
                            if (currentValues.contains(task)) {
                                currentValues.remove(task);
                            }
                        }
                    }
                    // 4. 保存配置
                    if (ConfigV2.save(UserIdMap.getCurrentUid(), false)) {
                        Log.sports("黑白名单🈲运动任务自动设置: " + AntSportsTaskList.getValue());
                    } else {
                        Log.sports("运动任务黑白名单设置失败");
                        Log.error("运动任务黑白名单设置失败");
                    }
                }
            }
        } catch (Throwable t) {
            Log.error(TAG, "initSportsTaskListMap err:");
            Log.printStackTrace(TAG, t);
        }
    }

    private void initWalkPathThemeMap() {
        //初始化PathThemeMapListMap
        PathThemeMapListMap.load();
        try {
            String result = AntSportsRpcCall.queryThemeList();
            JSONObject jo = new JSONObject(result);
            JSONObject data = jo.optJSONObject("data");
            if (data != null) {
                JSONArray themeList = data.optJSONArray("themeList");
                if (themeList != null) {
                    for (int i = 0; i < themeList.length(); i++) {
                        JSONObject theme = themeList.optJSONObject(i);
                        String themeId = theme.optString("themeId");
                        String themeName = theme.optString("themeName");
                        if (themeId != null && !themeId.isEmpty() && themeName != null && !themeName.isEmpty()) {
                            PathThemeMapListMap.add(themeId, themeName);
                        }
                    }
                }
            }
            PathThemeMapListMap.save();
            Log.sports("同步路线主题" + PathThemeMapListMap.getMap());

        } catch (Throwable t) {
            Log.error(TAG, "initWalkPathThemeMap err:");
            Log.printStackTrace(TAG, t);
        }

    }

    // 运动
    private void sportsTasks() {
        try {
            // 今天命中安全验证过的金币任务整体停止，避免反复调接口
            if (Status.hasFlagToday("sport::coinTaskRejected")) {
                return;
            }
            java.util.Set<String> delegatedKeys = new java.util.LinkedHashSet<>();
            signInCoinTask();
            JSONObject jo = new JSONObject(AntSportsRpcCall.queryCoinTaskPanel());
            // 命中安全验证：记住今天金币任务被拒，切号回来不再跑
            if (MessageUtil.isSecurityVerify(jo)) {
                Status.flagToday("sport::coinTaskRejected");
                Log.sports("悦动健康🪙金币任务命中安全验证，今天停止不再跑");
                return;
            }
            if (!MessageUtil.checkSuccess(TAG, jo)) {
                return;
            }
            jo = jo.getJSONObject("data");
            if (!jo.has("taskList")) {
                return;
            }
            JSONArray taskList = jo.getJSONArray("taskList");
            for (int i = 0; i < taskList.length(); i++) {
                jo = taskList.getJSONObject(i);
                String taskName = jo.getString("taskName");
                String taskStatus = jo.getString("taskStatus");
                if (TaskStatus.HAS_RECEIVED.name().equals(taskStatus)) {
                    break;
                }

                if (TaskStatus.WAIT_RECEIVE.name().equals(taskStatus)) {
                    String assetId = jo.getString("assetId");
                    int prizeAmount = jo.getInt("prizeAmount");
                    if (receiveCoinAsset(assetId, prizeAmount, taskName)) {
                        TimeUtil.sleep(1000);
                    }
                    continue;
                }
                //黑名单任务跳过（游戏/跳转第三方任务由 TaskAlternative 执行一次后跳过）
                if (AntSportsTaskList.getValue().contains(taskName)) {
                    if (TaskAlternative.handleGameTask(new TaskAlternative.GameTask("AntSportsTaskList",
                            taskName, "", "",
                            TaskStatus.WAIT_COMPLETE.name().equals(taskStatus) ? "TODO" : taskStatus)
                            .bizKey(jo.optString("taskId"))
                            .taskPlayType(jo.optString("taskPlayType", jo.optString("taskProdPlayType")))
                            .taskMode(jo.optString("taskMode"))
                            .taskSceneCode("ANTSPORTS")
                            .scene("ANTSPORTS", "medical_health")
                            .version(AntSportsRpcCall.VERSION))) {
                        delegatedKeys.add(jo.optString("taskId"));
                    }
                    continue;
                }
                if (!jo.has("taskAction")) {
                    continue;
                }
                if (TaskStatus.WAIT_COMPLETE.name().equals(taskStatus)) {
                    String taskAction = jo.getString("taskAction");
                    String taskId = jo.getString("taskId");
                    if (jo.optBoolean("multiTask")) {
                        int currentNum = jo.getInt("currentNum") + 1;
                        int limitConfigNum = jo.getInt("limitConfigNum");
                        taskName = taskName.replaceAll("（.*/.*）", "(" + currentNum + "/" + limitConfigNum + ")");
                    }
                    if (jo.optBoolean("needSignUp") && !signUpTask(taskId)) {
                        continue;
                    }
                    if (completeTask(taskAction, taskId, taskName)) {
                        TimeUtil.sleep(2000);
                    }
                    continue;
                }

                //兜底操作
                String taskAction = jo.getString("taskAction");
                String taskId = jo.getString("taskId");
                completeTask(taskAction, taskId, taskName);
            }
            //执行结束后按轮次回查：游戏/第三方跳转任务落账是异步的，已结算的立即补领
            TaskAlternative.pollDelegatedRewards(this::querySportsTaskList,
                    item -> item.optString("taskId"),
                    item -> {
                        String status = item.optString("taskStatus");
                        if ("HAS_RECEIVED".equals(status) || "RECEIVED".equals(status)
                                || "COMPLETED".equals(status)) {
                            return true;
                        }
                        if ("WAIT_RECEIVE".equals(status) || "FINISHED".equals(status)
                                || "TO_RECEIVE".equals(status)) {
                            return receiveCoinAsset(item.optString("assetId"), item.optInt("prizeAmount"),
                                    item.optString("taskName"));
                        }
                        return false;
                    },
                    delegatedKeys, 3, 1500);
        } catch (Throwable t) {
            Log.error(TAG, "sportsTasks err:");
            Log.printStackTrace(TAG, t);
        }
    }

    private JSONArray querySportsTaskList() {
        try {
            JSONObject jo = new JSONObject(AntSportsRpcCall.queryCoinTaskPanel());
            if (!MessageUtil.checkSuccess(TAG, jo)) {
                return null;
            }
            JSONObject data = jo.optJSONObject("data");
            return data == null ? null : data.optJSONArray("taskList");
        } catch (Throwable t) {
            Log.error(TAG, "querySportsTaskList err:");
            Log.printStackTrace(TAG, t);
        }
        return null;
    }

    private Boolean signUpTask(String taskId) {
        try {
            JSONObject jo = new JSONObject(AntSportsRpcCall.signUpTask(taskId));
            if (MessageUtil.checkSuccess(TAG, jo)) {
                return true;
            }
        } catch (Throwable t) {
            Log.error(TAG, "signUpTask err:");
            Log.printStackTrace(TAG, t);
        }
        return false;
    }

    private Boolean completeTask(String taskAction, String taskId, String taskName) {
        try {
            JSONObject jo = new JSONObject(AntSportsRpcCall.completeTask(taskAction, taskId));
            //检查并标记黑名单任务
            MessageUtil.checkResultCodeAndMarkTaskBlackList("AntSportsTaskList", taskName, jo);
            if (MessageUtil.checkSuccess(TAG, jo)) {
                Log.sports("运动任务🧾完成[得运动币:" + taskName + "]");
                TimeUtil.sleep(1000);
                return true;
            }
        } catch (Throwable t) {
            Log.error(TAG, "completeTask err:");
            Log.printStackTrace(TAG, t);
        }
        return false;
    }

    private void signInCoinTask() {
        try {
            JSONObject jo = new JSONObject(AntSportsRpcCall.signInCoinTask());

            if (!MessageUtil.checkSuccess(TAG, jo)) {
                return;
            }
            JSONObject data = jo.getJSONObject("data");
            if (!data.getBoolean("signed")) {
                JSONObject subscribeConfig;
                if (data.has("subscribeConfig")) {
                    subscribeConfig = data.getJSONObject("subscribeConfig");
                    Log.sports("运动任务🧾[做任务得运动币:签到" + subscribeConfig.getString("subscribeExpireDays") + "天]奖励" + data.getString("toast") + "运动币");
                } else {
                }
            } else {
            }
        } catch (Throwable t) {
            Log.error(TAG, "signInCoinTask err:");
            Log.printStackTrace(TAG, t);
        }
    }

    private void receiveCoinAsset() {
        try {
            JSONObject jo = new JSONObject(AntSportsRpcCall.queryCoinBubbleModule());
            if (!MessageUtil.checkSuccess(TAG, jo)) {
                return;
            }
            JSONObject data = jo.getJSONObject("data");
            if (!data.has("recBubbleList")) {
                return;
            }
            JSONArray ja = data.getJSONArray("recBubbleList");
            for (int i = 0; i < ja.length(); i++) {
                jo = ja.getJSONObject(i);
                if (!data.has("assetId")) {
                    return;
                }
                String assetId = jo.getString("assetId");
                int coinAmount = jo.getInt("coinAmount");
                String simpleSourceName = jo.optString("simpleSourceName");
                if (receiveCoinAsset(assetId, coinAmount, simpleSourceName)) {
                    TimeUtil.sleep(500);
                }
            }
        } catch (Throwable t) {
            Log.error(TAG, "receiveCoinAsset err:");
            Log.printStackTrace(TAG, t);
        }
    }

    private Boolean receiveCoinAsset(String assetId, int coinAmount, String title) {
        try {
            JSONObject jo = new JSONObject(AntSportsRpcCall.receiveCoinAsset(assetId));
            if (MessageUtil.checkSuccess(TAG, jo)) {
                Log.sports("运动中心🧊领取[" + title + "]奖励[" + coinAmount + "运动能量]");
                return true;
            }
        } catch (Throwable t) {
            Log.error(TAG, "receiveCoinAsset err:");
            Log.printStackTrace(TAG, t);
        }
        return false;
    }

    /** 勾选的主题（按勾选顺序） */
    private List<String> selectedThemeIds() {
        List<String> result = new ArrayList<>();
        List<String> saved = walkThemeList == null ? null : walkThemeList.getValue();
        if (saved != null) {
            for (String id : saved) {
                if (id != null && !id.isEmpty() && !result.contains(id)) {
                    result.add(id);
                }
            }
        }
        return result;
    }

    /** 兜底主题（全部勾选的主题都完成后行走的主题） */
    private String fallbackThemeId() {
        try {
            int index = walkFallbackTheme == null ? 0 : walkFallbackTheme.getValue();
            if (index >= 0 && index < WalkPathThemeMapList.values.length) {
                return WalkPathThemeMapList.values[index];
            }
        } catch (Throwable ignored) {
        }
        return WalkPathThemeMapList.values.length > 0 ? WalkPathThemeMapList.values[0] : null;
    }

    private String themeDisplayName(String themeId) {
        String name = PathThemeMapListMap.get(themeId);
        return name == null || name.isEmpty() ? themeId : name;
    }

    private static class WalkPathPick {
        String themeId;
        String themeName;
        String cityName;
        String pathName;
        String pathId;
    }

    // 当日「主题已全部完成」内存缓存：避免每轮 needJoin 都把已完成的主题再扫一遍
    private static final java.util.Map<String, java.util.Set<String>> themeAllDoneCache =
            new java.util.concurrent.ConcurrentHashMap<>();

    private boolean isThemeAllDoneCached(String uid, String themeId) {
        java.util.Set<String> set = themeAllDoneCache.get(uid + "|" + Log.getFormatDate());
        return set != null && set.contains(themeId);
    }

    private void markThemeAllDoneCached(String uid, String themeId) {
        String key = uid + "|" + Log.getFormatDate();
        java.util.Set<String> set = themeAllDoneCache.get(key);
        if (set == null) {
            set = java.util.Collections.newSetFromMap(new java.util.concurrent.ConcurrentHashMap<String, Boolean>());
            themeAllDoneCache.put(key, set);
        }
        set.add(themeId);
    }

    /**
     * 在一个主题里找路线：
     * preferUndone=true  → 第一条「未完成且未锁定」路线（按城市/路线顺序，与原单选一致）；
     * preferUndone=false → 「未锁定且 completeCount 最少」的路线（允许已完成，供兜底主题重复走）。
     * 同时把见到的未锁定路线收集到 pathCandidates，用于 join 失败(PATH_NOT_AUTH)时依次重试。
     */
    private WalkPathPick findPathInTheme(String themeId, boolean preferUndone) {
        WalkPathPick best = null;
        int bestComplete = Integer.MAX_VALUE;
        try {
            JSONObject theme = queryWorldMap(themeId);
            if (theme == null) {
                return null;
            }
            String themeName = themeDisplayName(themeId);
            JSONArray cityList = theme.optJSONArray("cityList");
            if (cityList == null) {
                return null;
            }
            for (int i = 0; i < cityList.length(); i++) {
                JSONObject city = cityList.optJSONObject(i);
                if (city == null) {
                    continue;
                }
                String cityId = city.optString("cityId", "");
                if (cityId.isEmpty()) {
                    continue;
                }
                String cityName = city.has("name") ? city.optString("name") : cityId;
                JSONObject cityData = queryCityPath(cityId);
                if (cityData == null) {
                    continue;
                }
                JSONArray cityPathList = cityData.optJSONArray("cityPathList");
                if (cityPathList == null) {
                    continue;
                }
                for (int j = 0; j < cityPathList.length(); j++) {
                    JSONObject cityPath = cityPathList.optJSONObject(j);
                    if (cityPath == null) {
                        continue;
                    }
                    if (cityPath.optBoolean("locked", false)) {
                        continue;
                    }
                    String pathId = cityPath.optString("pathId", "");
                    if (pathId.isEmpty()) {
                        continue;
                    }
                    if (!pathCandidates.contains(pathId)) {
                        pathCandidates.add(pathId);
                    }
                    String pathName = cityPath.optString("name", pathId);
                    boolean completed = PathCompleteStatus.COMPLETED.name()
                            .equals(cityPath.optString("pathCompleteStatus", ""));
                    if (preferUndone && !completed) {
                        WalkPathPick pick = new WalkPathPick();
                        pick.themeId = themeId;
                        pick.themeName = themeName;
                        pick.cityName = cityName;
                        pick.pathName = pathName;
                        pick.pathId = pathId;
                        return pick;
                    }
                    int completeCount = cityPath.optInt("completeCount", 0);
                    if (!preferUndone && completeCount < bestComplete) {
                        bestComplete = completeCount;
                        WalkPathPick pick = new WalkPathPick();
                        pick.themeId = themeId;
                        pick.themeName = themeName;
                        pick.cityName = cityName;
                        pick.pathName = pathName;
                        pick.pathId = pathId;
                        best = pick;
                    }
                }
            }
        } catch (Throwable t) {
            Log.error(TAG, "findPathInTheme err:");
            Log.printStackTrace(TAG, t);
        }
        return best;
    }

    /**
     * 选下一条要 join 的路线：
     * 1) 按勾选顺序逐个主题找未完成未锁定的路线，找到即返回；
     * 2) 勾选主题全部完成 → 兜底主题里找未完成的；
     * 3) 兜底主题也全部完成 → 重复走兜底主题里完成次数最少的路线（不再报错卡住）。
     */
    private WalkPathPick pickWalkPath() {
        String uid = UserIdMap.getCurrentUid();
        pathCandidates.clear();
        List<String> selected = selectedThemeIds();
        for (String themeId : selected) {
            if (themeId == null || themeId.isEmpty()) {
                continue;
            }
            if (isThemeAllDoneCached(uid, themeId)) {
                continue;
            }
            WalkPathPick pick = findPathInTheme(themeId, true);
            if (pick != null) {
                Log.sports("切换路线🚶🏻‍♂️选择主题[" + pick.themeName + "]城市[" + pick.cityName + "]线路[" + pick.pathName + "](" + pick.pathId + ")未完成");
                return pick;
            }
            markThemeAllDoneCached(uid, themeId);
        }
        String fallback = fallbackThemeId();
        if (fallback != null && !fallback.isEmpty()) {
            WalkPathPick pick = findPathInTheme(fallback, true);
            if (pick != null) {
                Log.sports("切换路线🚶🏻‍♂️主题均已完成，走兜底主题[" + pick.themeName + "]城市[" + pick.cityName + "]线路[" + pick.pathName + "](" + pick.pathId + ")");
                return pick;
            }
            pick = findPathInTheme(fallback, false);
            if (pick != null) {
                Log.sports("切换路线🚶🏻‍♂️兜底主题[" + pick.themeName + "]已全部完成，重复走[" + pick.pathName + "](" + pick.pathId + ")");
                return pick;
            }
        }
        Log.sports("切换路线🚶🏻‍♂️未找到可用路线(主题均已完成或无权限)");
        return null;
    }

    private void walk(int syncStepCount) {
        String uid = UserIdMap.getCurrentUid();
        if (Status.hasFlagToday("sport::noPathAuth::" + uid)) {
            // 当天已确认无运动路线权限, 不再重复请求, 避免每轮报错与触发限流
            return;
        }
        String goingPathId = queryGoingPathId();
        while (true) {
            TimeUtil.sleep(1000);
            boolean needJoin = isNeedJoinNewPath(goingPathId);
            if (needJoin) {
                WalkPathPick pick = pickWalkPath();
                String joinPathId = pick == null ? null : pick.pathId;
                // 选中的路线可能还没加入(NOT_JOIN)，未加入时 remainStepCount 恒为 0，必须先进路线
                if (joinPathId != null && checkJoinPathId(joinPathId)) {
                    if (!joinPath(joinPathId)) {
                        // 选出的路线可能无授权(PATH_NOT_AUTH)，按候选路线依次尝试
                        String fallbackPathId = joinFirstAvailableCandidate(joinPathId);
                        if (fallbackPathId == null) {
                            if ("PATH_NOT_AUTH".equals(lastJoinErrorCode)) {
                                Status.flagToday("sport::noPathAuth::" + UserIdMap.getCurrentUid());
                                Log.sports("运动🚫[" + UserIdMap.getShowName(UserIdMap.getCurrentUid())
                                        + "]无运动路线权限(路线未授权)，今日不再尝试");
                            }
                            return;
                        }
                        joinPathId = fallbackPathId;
                    }
                    goingPathId = joinPathId;
                }
            }
            if (!walkGo(queryPath(goingPathId), syncStepCount)) {
                return;
            }
        }
    }

    /**
     * 依次尝试候选路线, 返回第一条成功加入的路线; 全部失败返回 null
     */
    private String joinFirstAvailableCandidate(String triedPathId) {
        if (pathCandidates.size() <= 1) {
            // 选路短路返回时候选只收了扫过的路线；join 失败是低频情况，这里补全全部主题的未锁路线
            for (String themeId : WalkPathThemeMapList.values) {
                findPathInTheme(themeId, false);
            }
        }
        for (String pathId : new java.util.ArrayList<>(pathCandidates)) {
            if (pathId == null || pathId.isEmpty() || pathId.equals(triedPathId)) {
                continue;
            }
            try {
                TimeUtil.sleep(1500);
                if (!checkJoinPathId(pathId)) {
                    continue;
                }
                if (joinPath(pathId)) {
                    return pathId;
                }
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    /*
     * 步数复活（v21150 规则修正，接口来自 2026-12-23 抓包 com.alipay.sportsplay.biz.rpc.walk.steprevive.*）
     * 规则：
     *   1) 有可复活日期且手里有次数 → 逐个复活，每复活 1 个日期消耗 1 次（1 次只能复活 1 个日期）；
     *   2) 有日期但次数用完 → 做当天任务拿次数，拿到就继续复活下一个；无任务可做则停下（日期留着）；
     *   3) 日期全部清空 → 开始存次数：不足 REVIVE_STORE_LIMIT(10) 做当天任务慢慢攒，到 10 停手。
     */
    private static final int REVIVE_STORE_LIMIT = 10;

    private void reviveStepsIfPossible() {
        try {
            JSONObject data = queryReviveStepData();
            if (data == null) {
                return;
            }
            int remainTimes = data.optInt("remainReviveTimes", 0);
            JSONArray stepRevives = data.optJSONArray("stepRevives");
            Log.sports("步数复活📋剩余次数=" + remainTimes + "，可复活日期=" + countReviveDates(stepRevives) + "个");

            // 一、有日期就逐个复活（1 个日期 = 1 次）
            java.util.Set<String> revivedDates = new java.util.HashSet<>();
            int guard = 0;
            while (guard++ < 60) {
                String[] pick = pickReviveDate(stepRevives, revivedDates);
                if (pick == null) {
                    break;
                }
                if (remainTimes <= 0) {
                    // 次数用完、日期还在 → 做当天任务拿次数
                    int done = doReviveTasks();
                    if (done <= 0) {
                        Log.sports("步数复活⏸️[还剩" + countReviveDates(stepRevives) + "个日期，无次数且今日无任务可做]");
                        return;
                    }
                    data = queryReviveStepData();
                    if (data == null) {
                        return;
                    }
                    int newTimes = data.optInt("remainReviveTimes", 0);
                    stepRevives = data.optJSONArray("stepRevives");
                    Log.sports("步数复活💰做任务拿次数 " + remainTimes + "→" + newTimes);
                    remainTimes = newTimes;
                    if (remainTimes <= 0) {
                        return;
                    }
                    continue;
                }
                JSONObject rj = new JSONObject(AntSportsRpcCall.reviveSteps(pick[0]));
                if (!MessageUtil.checkSuccess(TAG, rj)) {
                    Log.sports("步数复活❌[" + pick[0] + "]#" + rj.optString("errorMessage"));
                    return;
                }
                revivedDates.add(pick[0]);
                Log.sports("步数复活🔄️[" + pick[0] + "]#+" + pick[1] + "步（剩" + Math.max(0, remainTimes - 1) + "次）");
                TimeUtil.sleep(1500);
                data = queryReviveStepData();
                if (data == null) {
                    return;
                }
                remainTimes = data.optInt("remainReviveTimes", 0);
                stepRevives = data.optJSONArray("stepRevives");
            }

            // 二、日期清空 → 存次数，不足上限就做任务攒
            if (remainTimes >= REVIVE_STORE_LIMIT) {
                Log.sports("步数复活⏭️[已存够" + REVIVE_STORE_LIMIT + "次]");
                return;
            }
            int guard2 = 0;
            while (remainTimes < REVIVE_STORE_LIMIT && guard2++ < 20) {
                int before = remainTimes;
                int done = doReviveTasks();
                if (done <= 0) {
                    Log.sports("步数复活⏭️[无任务可做，当前存" + remainTimes + "次/上限" + REVIVE_STORE_LIMIT + "]");
                    return;
                }
                data = queryReviveStepData();
                if (data == null) {
                    return;
                }
                remainTimes = data.optInt("remainReviveTimes", 0);
                Log.sports("步数复活💰攒次数 " + before + "→" + remainTimes + "（上限" + REVIVE_STORE_LIMIT + "）");
                if (remainTimes <= before) {
                    // 做了任务但次数没涨，别反复做
                    Log.sports("步数复活❌[任务已完成但次数未增加]");
                    return;
                }
            }
            if (remainTimes >= REVIVE_STORE_LIMIT) {
                Log.sports("步数复活⏭️[已存够" + REVIVE_STORE_LIMIT + "次]");
            }
        } catch (io.github.stone.sesame.data.task.TaskCancelledException e) {
            throw e;
        } catch (Throwable t) {
            Log.error(TAG, "reviveStepsIfPossible err:");
            Log.printStackTrace(TAG, t);
        }
    }

    private JSONObject queryReviveStepData() {
        try {
            JSONObject jo = new JSONObject(AntSportsRpcCall.queryUserReviveStepT2());
            if (!MessageUtil.checkSuccess(TAG, jo)) {
                Log.sports("步数复活查询失败: " + jo.optString("errorMessage"));
                return null;
            }
            JSONObject data = jo.optJSONObject("data");
            if (data == null) {
                Log.sports("步数复活查询失败: 无数据");
            }
            return data;
        } catch (io.github.stone.sesame.data.task.TaskCancelledException e) {
            throw e;
        } catch (Throwable t) {
            Log.error(TAG, "queryReviveStepData err:");
            Log.printStackTrace(TAG, t);
            return null;
        }
    }

    private int countReviveDates(JSONArray stepRevives) {
        int n = 0;
        if (stepRevives != null) {
            for (int i = 0; i < stepRevives.length(); i++) {
                JSONObject item = stepRevives.optJSONObject(i);
                if (item != null && !item.optString("date", "").isEmpty()) {
                    n++;
                }
            }
        }
        return n;
    }

    /** 选一个待复活日期：优先 max=true（最早到期），否则第一条；已复活过的跳过；返回 [日期, 步数] */
    private String[] pickReviveDate(JSONArray stepRevives, java.util.Set<String> revivedDates) {
        if (stepRevives == null) {
            return null;
        }
        String[] first = null;
        for (int i = 0; i < stepRevives.length(); i++) {
            JSONObject item = stepRevives.optJSONObject(i);
            if (item == null) {
                continue;
            }
            String d = item.optString("date", "");
            if (d.isEmpty() || revivedDates.contains(d)) {
                continue;
            }
            String[] cand = {d, item.optString("count", "")};
            if (first == null) {
                first = cand;
            }
            if (item.optBoolean("max", false)) {
                return cand;
            }
        }
        return first;
    }

    /** 做当天复活任务（WAIT_COMPLETE 的 trigger+complete），返回成功完成的任务数 */
    private int doReviveTasks() {
        int done = 0;
        try {
            JSONObject tj = new JSONObject(AntSportsRpcCall.queryUserReviveTaskList());
            if (!MessageUtil.checkSuccess(TAG, tj)) {
                Log.sports("步数复活任务查询失败: " + tj.optString("errorMessage"));
                return 0;
            }
            JSONObject taskData = tj.optJSONObject("data");
            JSONArray tasks = taskData == null ? null : taskData.optJSONArray("reviveTaskLists");
            if (tasks == null) {
                return 0;
            }
            for (int i = 0; i < tasks.length(); i++) {
                JSONObject task = tasks.optJSONObject(i);
                if (task == null || !"WAIT_COMPLETE".equals(task.optString("taskStatus", ""))) {
                    continue;
                }
                String taskId = task.optString("taskId", "");
                String taskName = task.optString("taskName", taskId);
                if (taskId.isEmpty()) {
                    continue;
                }
                triggerReviveTask(taskId);
                TimeUtil.sleep(1000);
                if (completeReviveTask(taskId)) {
                    done++;
                    Log.sports("步数复活任务✅完成[" + taskName + "](" + taskId + ")");
                } else {
                    Log.sports("步数复活任务❌失败[" + taskName + "](" + taskId + ")");
                }
                TimeUtil.sleep(500);
            }
        } catch (io.github.stone.sesame.data.task.TaskCancelledException e) {
            throw e;
        } catch (Throwable t) {
            Log.error(TAG, "doReviveTasks err:");
            Log.printStackTrace(TAG, t);
        }
        return done;
    }

    private void triggerReviveTask(String taskId) {
        try {
            JSONObject jo = new JSONObject(AntSportsRpcCall.triggerReviveTask(taskId));
            if (!MessageUtil.checkSuccess(TAG, jo)) {
                Log.sports("步数复活任务触发失败(" + taskId + "): " + jo.optString("errorMessage"));
            }
        } catch (Throwable t) {
            Log.printStackTrace(TAG, t);
        }
    }

    private boolean completeReviveTask(String taskId) {
        try {
            JSONObject jo = new JSONObject(AntSportsRpcCall.completeReviveTask(taskId));
            return MessageUtil.checkSuccess(TAG, jo);
        } catch (Throwable t) {
            Log.printStackTrace(TAG, t);
        }
        return false;
    }

    private Boolean isNeedJoinNewPath(String goingPathId) {
        if (goingPathId.isEmpty()) {
            return true;
        }
        try {
            JSONObject jo = queryPath(goingPathId);
            jo = jo.getJSONObject("userPathStep");
            if (jo.optBoolean("dayLimit")) {
                return true;
            }
            String pathCompleteStatus = jo.getString("pathCompleteStatus");
            if (PathCompleteStatus.COMPLETED.name().equals(pathCompleteStatus)) {
                return true;
            }
        } catch (Throwable t) {
            Log.error(TAG, "isNeedJoinNewPath err:");
            Log.printStackTrace(TAG, t);
        }
        return false;
    }

    private Boolean hasTreasureBox() {
        if (Status.hasFlagToday("sport::treasureBoxLimit")) {
            return false;
        }
        try {
            JSONObject jo = new JSONObject(AntSportsRpcCall.queryMailList());
            if (!MessageUtil.checkResultCode(TAG, jo)) {
                return false;
            }
            JSONArray ja = jo.getJSONArray("userMailList");
            int count = 0;
            for (int i = 0; i < ja.length(); i++) {
                jo = ja.getJSONObject(i);
                if (!"SPORTSPROD_GOPATH_AWARD_BOX".equals(jo.getString("templateId"))) {
                    continue;
                }
                if (!TimeUtil.isToday(jo.getLong("receiveTime"))) {
                    break;
                }
                count++;
            }
            if (count < 20) {
                return true;
            }
            Status.flagToday("sport::treasureBoxLimit");
        } catch (Throwable t) {
            Log.error(TAG, "hasTreasureBox err:");
            Log.printStackTrace(TAG, t);
        }
        return false;
    }

    private Boolean walkGo(JSONObject pathData, int syncStepCount) {
        //按照每天走路20次收获宝箱奖励得健康能量
        int MIN_STEP_FOR_TREASURE = 500;
        int MAX_STEP_FOR_TREASURE = 1000;
        if (syncStepCount > 20000) {
            int walkcountmax = syncStepCount / 20;
            int walkcountmin = (syncStepCount - 10000) / 20;
            MAX_STEP_FOR_TREASURE = walkcountmax;
            MIN_STEP_FOR_TREASURE = walkcountmin;
        }
        try {
            if (pathData == null || !pathData.has("path")) {
                return false;
            }
            JSONObject path = pathData.getJSONObject("path");
            JSONObject userPathStep = pathData.getJSONObject("userPathStep");
            int minGoStepCount = path.getInt("minGoStepCount");
            int pathStepCount = path.getInt("pathStepCount");
            if (path.has("dailyMaxGoStepCount")) {
                pathStepCount = path.getInt("dailyMaxGoStepCount");
            }
            int forwardStepCount = userPathStep.getInt("forwardStepCount");
            int remainStepCount = userPathStep.getInt("remainStepCount");
            boolean dayLimit = userPathStep.getBoolean("dayLimit");
            int useStepCount = Math.min(Math.min(remainStepCount, hasTreasureBox() ? RandomUtil.nextInt(MIN_STEP_FOR_TREASURE, MAX_STEP_FOR_TREASURE) : remainStepCount), Math.max(pathStepCount - forwardStepCount % pathStepCount, minGoStepCount));
            if (useStepCount < minGoStepCount || dayLimit) {
                return false;
            }
            String pathId = path.getString("pathId");
            String pathName = path.getString("name");
            return walkGo(pathName, pathId, useStepCount);
        } catch (Throwable t) {
            Log.error(TAG, "walkGo err:");
            Log.printStackTrace(TAG, t);
        }
        return false;
    }

    /**
     * 行走限速：每上报 1 步等待 {@code walkPaceMs} 毫秒，把步频摊到接近真人/跑步的量级。
     * 分片等待（每片最长 5 秒）以便任务取消时能及时退出（TimeUtil.sleep 会抛出 TaskCancelledException）。
     */
    private void paceWalk(int useStepCount) {
        Integer pace = walkPaceMs.getValue();
        if (pace == null || pace <= 0 || useStepCount <= 0) {
            return;
        }
        long wait = (long) pace * useStepCount;
        while (wait > 0) {
            long slice = Math.min(wait, 5000L);
            TimeUtil.sleep(slice);
            wait -= slice;
        }
    }

    private Boolean walkGo(String pathName, String pathId, int useStepCount) {
        boolean result = false;
        try {
            String date = Log.getFormatDate();
            JSONObject jo = new JSONObject(AntSportsRpcCall.walkGo(date, pathId, useStepCount));
            if (MessageUtil.checkSuccess(TAG, jo)) {
                result = true;
                Log.sports("行走路线🚶🏻‍♂️行走[" + pathName + "]#前进了" + useStepCount + "步");
                paceWalk(useStepCount);
                jo = jo.getJSONObject("data");
                if (jo.has("completeInfo")) {
                    Log.sports("行走路线🚶🏻‍♂️完成[" + pathName + "]");
                }
                parseRewardsByJSONObjectData(jo);
            }
        } catch (io.github.stone.sesame.data.task.TaskCancelledException e) {
            throw e;
        } catch (Throwable t) {
            Log.error(TAG, "walkGo err:");
            Log.printStackTrace(TAG, t);
        }
        return result;
    }

    private JSONObject queryWorldMap(String themeId) {
        JSONObject theme = null;
        try {
            JSONObject jo = new JSONObject(AntSportsRpcCall.queryWorldMap(themeId));
            if (MessageUtil.checkSuccess(TAG, jo)) {
                theme = jo.getJSONObject("data");
            }
        } catch (Throwable t) {
            Log.error(TAG, "queryWorldMap err:");
            Log.printStackTrace(TAG, t);
        }
        return theme;
    }

    private JSONObject queryCityPath(String cityId) {
        JSONObject city = null;
        try {
            String json = AntSportsRpcCall.queryCityPath(cityId);
            if (json == null) {
                // 被RPC层过滤的占位城市(000000等)不发请求直接跳过
                return null;
            }
            JSONObject jo = new JSONObject(json);
            if (MessageUtil.checkSuccess(TAG, jo)) {
                city = jo.getJSONObject("data");
            }
        } catch (Throwable t) {
            Log.error(TAG, "queryCityPath err:");
            Log.printStackTrace(TAG, t);
        }
        return city;
    }

    private static JSONObject queryPath(String pathId) {
        JSONObject path = null;
        try {
            String date = Log.getFormatDate();
            JSONObject jo = new JSONObject(AntSportsRpcCall.queryPath(date, pathId));
            if (MessageUtil.checkSuccess(TAG, jo)) {
                path = jo.getJSONObject("data");
                parseRewardsByJSONObjectData(path);
            }
        } catch (Throwable t) {
            Log.error(TAG, "queryPath err:");
            Log.printStackTrace(TAG, t);
        }
        return path;
    }

    private static void openTreasureBox(JSONArray treasureBoxList) {
        try {
            for (int i = 0; i < treasureBoxList.length(); i++) {
                JSONObject treasureBox = treasureBoxList.getJSONObject(i);
                String boxNo = treasureBox.getString("boxNo");
                // 今天被支付宝拒过的宝箱直接跳过，避免反复开
                if (Status.hasFlagToday("sport::treasureBoxRejected::" + boxNo)) {
                    continue;
                }
                receiveEvent(boxNo);
                TimeUtil.sleep(1000);
            }
        } catch (Throwable t) {
            Log.error(TAG, "openTreasureBox err:");
            Log.printStackTrace(TAG, t);
        }
    }

    private static void receiveEvent(String eventBillNo) {
        try {
            JSONObject jo = new JSONObject(AntSportsRpcCall.receiveEvent(eventBillNo));
            // 命中安全验证(请进行验证)：记住这个宝箱今天被拒，切号回来不再反复开
            if (MessageUtil.isSecurityVerify(jo)) {
                Status.flagToday("sport::treasureBoxRejected::" + eventBillNo);
                Log.sports("运动宝箱🧰命中安全验证，已记住今天不再开#boxNo=" + eventBillNo);
                return;
            }
            if (MessageUtil.checkSuccess(TAG, jo)) {
                jo = jo.getJSONObject("data");
                parseRewardsByJSONArrayRewards(jo.getJSONArray("rewards"), 0);
            }
        } catch (Throwable t) {
            Log.error(TAG, "receiveEvent err:");
            Log.printStackTrace(TAG, t);
        }
    }

    private static void parseRewardsByJSONArrayRewards(JSONArray rewards, int rewardsType) {
        String rewardsTypeName;
        switch (rewardsType) {
            case 0:
                rewardsTypeName = "宝箱奖励";
                break;
            case 1:
                rewardsTypeName = "中奖奖励";
                break;
            case 2:
                rewardsTypeName = "终点奖励";
                break;
            default:
                rewardsTypeName = "未知奖励";
                break;
        }
        try {
            for (int i = 0; i < rewards.length(); i++) {
                JSONObject jo = rewards.getJSONObject(i);
                if (jo.has("rewardStatus") && !"SUCCESS".equals(jo.getString("rewardStatus"))) {
                    // rewardStatus : SUCCESS NOT_HIT
                    continue;
                }
                Log.sports("行走路线🚶🏻‍♂️收获" + rewardsTypeName + "[" + jo.getString("rewardName") + "*" + jo.getInt("count") + "]");
            }
        } catch (Throwable t) {
            Log.error(TAG, "parseRewardsByJSONArrayRewards err:");
            Log.printStackTrace(TAG, t);
        }
    }

    private static void parseRewardsByJSONObjectData(JSONObject data) {
        try {
            // 宝箱列表只在本次走路产出宝箱时下发，缺失属正常情况；
            // 缺失时不能整段跳过，后面的品牌奖励与完成奖励仍要解析
            JSONArray treasureBoxList = data.optJSONArray("treasureBoxList");
            if (treasureBoxList != null && treasureBoxList.length() > 0) {
                openTreasureBox(treasureBoxList);
            }
            if (data.has("brandRewardVOs")) {
                JSONArray brandRewardVOs = data.getJSONArray("brandRewardVOs");
                parseRewardsByJSONArrayRewards(brandRewardVOs, 1);
            }
            if (data.has("completeInfo")) {
                data = data.getJSONObject("completeInfo");
                JSONArray completeRewards = data.getJSONArray("completeRewards");
                parseRewardsByJSONArrayRewards(completeRewards, 2);
            }
        } catch (Throwable t) {
            Log.error(TAG, "parseRewardsByJSONObjectData err:");
            Log.printStackTrace(TAG, t);
        }
    }

    private String queryGoingPathId() {
        String goingPathId = "";
        try {
            String date = Log.getFormatDate();
            JSONObject jo = new JSONObject(AntSportsRpcCall.queryPath(date, ""));
            if (MessageUtil.checkSuccess(TAG, jo)) {
                jo = jo.getJSONObject("data");
                goingPathId = jo.optString("goingPathId");
            }
        } catch (Throwable t) {
            Log.error(TAG, "queryGoingPathId err:");
            Log.printStackTrace(TAG, t);
        }
        return goingPathId;
    }

    public static Boolean checkJoinPathId(String joinPathId) {
        try {
            JSONObject jo = queryPath(joinPathId);
            String goingPathId = jo.optString("goingPathId");
            if (Objects.equals(goingPathId, joinPathId)) {
                return false;
            }
            jo = jo.getJSONObject("userPathStep");
            return !jo.optBoolean("dayLimit");
        } catch (Throwable t) {
            Log.error(TAG, "checkJoinPathId err:");
            Log.printStackTrace(TAG, t);
        }
        return false;
    }

    public static Boolean joinPath(String pathId) {
        if (pathId == null) {
            // 守护体育梦
            pathId = "p000202408231708";
        }
        try {
            JSONObject jo = new JSONObject(AntSportsRpcCall.joinPath(pathId));
            if (MessageUtil.checkSuccess(TAG, jo)) {
                lastJoinErrorCode = "";
                JSONObject pathData = queryPath(pathId);
                String pathName = pathData.getJSONObject("path").getString("name");
                Log.sports("行走路线🚶🏻‍♂️加入[" + pathName + "]#[" + UserIdMap.getShowName(UserIdMap.getCurrentUid()) + "]");
                return true;
            }
            lastJoinErrorCode = jo.optString("errorCode", "");
        } catch (Throwable t) {
            lastJoinErrorCode = "";
            Log.error(TAG, "joinPath err:");
            Log.printStackTrace(TAG, t);
        }
        return false;
    }

    /*
     * 新版行走路线 -- end
     */
    private Boolean canDonateCharityCoinToday() {
        if (Status.hasFlagToday("sport::donateCharityCoin")) {
            return false;
        }
        try {
            JSONObject jo = new JSONObject(AntSportsRpcCall.queryDonateRecord());
            if (!MessageUtil.checkResultCode(TAG, jo)) {
                return false;
            }
            JSONArray footballFieldLongModel = jo.getJSONArray("footballFieldLongModel");
            if (footballFieldLongModel.length() == 0) {
                return true;
            }
            jo = footballFieldLongModel.getJSONObject(0);
            jo = jo.getJSONObject("personStatModel");
            long lastDonationTime = jo.getLong("lastDonationTime");
            if (TimeUtil.isLessThanNowOfDays(lastDonationTime)) {
                return true;
            }
            Status.flagToday("sport::donateCharityCoin");
        } catch (Throwable t) {
            Log.error(TAG, "canDonateCharityCoinToday err:");
            Log.printStackTrace(TAG, t);
        }
        return false;
    }

    private void queryProjectList() {
        if (!canDonateCharityCoinToday()) {
            return;
        }
        try {
            JSONObject jo = new JSONObject(AntSportsRpcCall.queryProjectList(0));
            if (!MessageUtil.checkResultCode(TAG, jo)) {
                return;
            }
            int charityCoinCount = jo.getInt("charityCoinCount");
            int donateCharityCoin = donateCharityCoinAmount.getValue();
            if (charityCoinCount < donateCharityCoin) {
                return;
            }
            JSONArray ja = jo.getJSONObject("projectPage").getJSONArray("data");
            for (int i = 0; i < ja.length(); i++) {
                jo = ja.getJSONObject(i).getJSONObject("basicModel");
                if (jo.optInt("acwProjectStatus") == 0) {
                    // acwProjectStatus: 0 1
                    continue;
                }
                // footballFieldStatus: OPENING_DONATE DONATE_COMPLETED
                if ("DONATE_COMPLETED".equals(jo.getString("footballFieldStatus"))) {
                    break;
                }
                if (donate(donateCharityCoin, jo.getString("projectId"), jo.getString("title"))) {
                    charityCoinCount -= donateCharityCoin;
                    if (donateCharityCoinType.getValue() != DonateCharityCoinType.ALL) {
                        break;
                    }
                    if (charityCoinCount < donateCharityCoin) {
                        break;
                    }
                }
            }
        } catch (Throwable t) {
            Log.error(TAG, "queryProjectList err:");
            Log.printStackTrace(TAG, t);
        }
    }

    private Boolean donate(int donateCharityCoin, String projectId, String title) {
        try {
            JSONObject jo = new JSONObject(AntSportsRpcCall.donate(donateCharityCoin, projectId));
            if (MessageUtil.checkResultCode(TAG, jo)) {
                Log.sports("公益捐赠❤️[捐赠运动币:" + title + "]捐赠" + donateCharityCoin + "运动币");

                return true;
            }
        } catch (Throwable t) {
            Log.error(TAG, "donate err:");
            Log.printStackTrace(TAG, t);
        }
        return false;
    }

    private Boolean canDonateWalkExchangeToday() {
        if (Status.hasFlagToday("sport::donateWalk")) {
            return false;
        }
        try {
            JSONObject jo = new JSONObject(AntSportsRpcCall.donateExchangeRecord());
            if (!MessageUtil.checkResultCode(TAG, jo)) {
                return false;
            }
            JSONArray userExchangeRecords = jo.getJSONArray("userExchangeRecords");
            if (userExchangeRecords.length() == 0) {
                return true;
            }
            jo = userExchangeRecords.getJSONObject(0);
            long gmtCreate = jo.getLong("gmtCreate");
            if (TimeUtil.isLessThanNowOfDays(gmtCreate)) {
                return true;
            }
            Status.flagToday("sport::donateWalk");
        } catch (Throwable t) {
            Log.error(TAG, "canDonateWalkExchangeToday err:");
            Log.printStackTrace(TAG, t);
        }
        return false;
    }

    private void queryWalkStep() {
        if (!canDonateWalkExchangeToday()) {
            return;
        }
        if (Status.hasFlagToday("sport::donateWalk")) {
            return;
        }
        try {
            JSONObject jo = new JSONObject(AntSportsRpcCall.queryWalkStep());
            if (!MessageUtil.checkResultCode(TAG, jo)) {
                return;
            }
            int hour = Integer.parseInt(Log.getFormatTime().split(":")[0]);

            int stepCount = jo.optInt("stepCount");
            if (stepCount < minExchangeCount.getValue() && hour < latestExchangeTime.getValue()) {
                return;
            }
            AntSportsRpcCall.walkDonateSignInfo(stepCount);
            jo = new JSONObject(AntSportsRpcCall.donateWalkHome(stepCount));
            if (!MessageUtil.checkResultCode(TAG, jo)) {
                return;
            }
            JSONObject walkDonateHomeModel = jo.getJSONObject("walkDonateHomeModel");
            JSONObject walkUserInfoModel = walkDonateHomeModel.getJSONObject("walkUserInfoModel");
            if (!walkUserInfoModel.has("exchangeFlag")) {
                return;
            }

            String donateToken = walkDonateHomeModel.getString("donateToken");
            JSONObject walkCharityActivityModel = walkDonateHomeModel.getJSONObject("walkCharityActivityModel");
            String activityId = walkCharityActivityModel.getString("activityId");

            jo = new JSONObject(AntSportsRpcCall.donateWalkExchange(activityId, stepCount, donateToken));
            if (!MessageUtil.checkResultCode(TAG, jo)) {
                return;
            }
            JSONObject donateExchangeResultModel = jo.getJSONObject("donateExchangeResultModel");
            int userCount = donateExchangeResultModel.getInt("userCount");
            double amount = donateExchangeResultModel.getJSONObject("userAmount").getDouble("amount");
            String donateTitle = donateExchangeResultModel.getString("donateTitle");
            Log.sports("公益捐赠❤️[捐步做公益:" + donateTitle + "]捐赠" + userCount + "步,兑换" + amount + "元公益金");
            Status.flagToday("sport::donateWalk");

        } catch (Throwable t) {
            Log.error(TAG, "queryWalkStep err:");
            Log.printStackTrace(TAG, t);
        }
    }

    /* 文体中心 */
    // SPORTS_DAILY_SIGN_GROUP SPORTS_DAILY_GROUP
    private void userTaskGroupQuery(String groupId) {
        try {
            String s = AntSportsRpcCall.userTaskGroupQuery(groupId);
            JSONObject jo = new JSONObject(s);
            if (jo.optBoolean("success")) {
                jo = jo.getJSONObject("group");
                JSONArray userTaskList = jo.getJSONArray("userTaskList");
                for (int i = 0; i < userTaskList.length(); i++) {
                    jo = userTaskList.getJSONObject(i);
                    if (!"TODO".equals(jo.getString("status"))) {
                        continue;
                    }
                    JSONObject taskInfo = jo.getJSONObject("taskInfo");
                    String bizType = taskInfo.getString("bizType");
                    String taskId = taskInfo.getString("taskId");
                    jo = new JSONObject(AntSportsRpcCall.userTaskComplete(bizType, taskId));
                    if (jo.optBoolean("success")) {
                        String taskName = taskInfo.optString("taskName", taskId);
                        Log.sports("文体中心🧾完成任务[" + taskName + "]");
                    } else {
                        Log.sports("文体每日任务" + " " + jo);
                    }
                }
            } else {
                Log.sports("文体每日任务" + " " + s);
            }
        } catch (Throwable t) {
            Log.error(TAG, "userTaskGroupQuery err:");
            Log.printStackTrace(TAG, t);
        }
    }

    private void participate() {
        try {
            String s = AntSportsRpcCall.queryAccount();
            JSONObject jo = new JSONObject(s);
            if (jo.optBoolean("success")) {
                double balance = jo.getDouble("balance");
                if (balance < 100) {
                    return;
                }
                jo = new JSONObject(AntSportsRpcCall.queryRoundList());
                if (jo.optBoolean("success")) {
                    JSONArray dataList = jo.getJSONArray("dataList");
                    for (int i = 0; i < dataList.length(); i++) {
                        jo = dataList.getJSONObject(i);
                        if (!"P".equals(jo.getString("status"))) {
                            continue;
                        }
                        if (jo.has("userRecord")) {
                            continue;
                        }
                        JSONArray instanceList = jo.getJSONArray("instanceList");
                        int pointOptions = 0;
                        String roundId = jo.getString("id");
                        String InstanceId = null;
                        String ResultId = null;
                        for (int j = instanceList.length() - 1; j >= 0; j--) {
                            jo = instanceList.getJSONObject(j);
                            if (jo.getInt("pointOptions") < pointOptions) {
                                continue;
                            }
                            pointOptions = jo.getInt("pointOptions");
                            InstanceId = jo.getString("id");
                            ResultId = jo.getString("instanceResultId");
                        }
                        jo = new JSONObject(AntSportsRpcCall.participate(pointOptions, InstanceId, ResultId, roundId));
                        if (jo.optBoolean("success")) {
                            jo = jo.getJSONObject("data");
                            String roundDescription = jo.getString("roundDescription");
                            int targetStepCount = jo.getInt("targetStepCount");
                            Log.sports("走路挑战🚶🏻‍♂️[" + roundDescription + "]#" + targetStepCount);
                        } else {
                            Log.sports("走路挑战赛" + " " + jo);
                        }
                    }
                } else {
                    Log.sports("queryRoundList" + " " + jo);
                }
            }
        } catch (Throwable t) {
            Log.error(TAG, "participate err:");
            Log.printStackTrace(TAG, t);
        }
    }

    private void userTaskRightsReceive() {
        try {
            String s = AntSportsRpcCall.userTaskGroupQuery("SPORTS_DAILY_GROUP");
            JSONObject jo = new JSONObject(s);
            if (jo.optBoolean("success")) {
                jo = jo.getJSONObject("group");
                JSONArray userTaskList = jo.getJSONArray("userTaskList");
                for (int i = 0; i < userTaskList.length(); i++) {
                    jo = userTaskList.getJSONObject(i);
                    if (!"COMPLETED".equals(jo.getString("status"))) {
                        continue;
                    }
                    String userTaskId = jo.getString("userTaskId");
                    JSONObject taskInfo = jo.getJSONObject("taskInfo");
                    String taskId = taskInfo.getString("taskId");
                    jo = new JSONObject(AntSportsRpcCall.userTaskRightsReceive(taskId, userTaskId));
                    if (jo.optBoolean("success")) {
                        String taskName = taskInfo.optString("taskName", taskId);
                        JSONArray rightsRuleList = taskInfo.getJSONArray("rightsRuleList");
                        StringBuilder award = new StringBuilder();
                        for (int j = 0; j < rightsRuleList.length(); j++) {
                            jo = rightsRuleList.getJSONObject(j);
                            award.append(jo.getString("rightsName")).append("*").append(jo.getInt("baseAwardCount"));
                        }
                        Log.sports("领取奖励🎖️[" + taskName + "]#" + award);
                    } else {
                        Log.sports("文体中心领取奖励");
                        Log.i(jo.toString());
                    }
                }
            } else {
                Log.sports("文体中心领取奖励");
                Log.i(s);
            }
        } catch (Throwable t) {
            Log.error(TAG, "userTaskRightsReceive err:");
            Log.printStackTrace(TAG, t);
        }
    }

    private void pathFeatureQuery() {
        try {
            String s = AntSportsRpcCall.pathFeatureQuery();
            JSONObject jo = new JSONObject(s);
            if (jo.optBoolean("success")) {
                JSONObject path = jo.getJSONObject("path");
                String pathId = path.getString("pathId");
                String title = path.getString("title");
                int minGoStepCount = path.getInt("minGoStepCount");
                if (jo.has("userPath")) {
                    JSONObject userPath = jo.getJSONObject("userPath");
                    String userPathRecordStatus = userPath.getString("userPathRecordStatus");
                    if ("COMPLETED".equals(userPathRecordStatus)) {
                        pathMapHomepage(pathId);
                        pathMapJoin(title, pathId);
                    } else if ("GOING".equals(userPathRecordStatus)) {
                        pathMapHomepage(pathId);
                        String countDate = Log.getFormatDate();
                        jo = new JSONObject(AntSportsRpcCall.stepQuery(countDate, pathId));
                        if (jo.optBoolean("success")) {
                            int canGoStepCount = jo.getInt("canGoStepCount");
                            if (canGoStepCount >= minGoStepCount) {
                                String userPathRecordId = userPath.getString("userPathRecordId");
                                tiyubizGo(countDate, title, canGoStepCount, pathId, userPathRecordId);
                            }
                        }
                    }
                } else {
                    pathMapJoin(title, pathId);
                }
            } else {
                Log.i(TAG, jo.getString("resultDesc"));
            }
        } catch (Throwable t) {
            Log.error(TAG, "pathFeatureQuery err:");
            Log.printStackTrace(TAG, t);
        }
    }

    private void pathMapHomepage(String pathId) {
        try {
            String s = AntSportsRpcCall.pathMapHomepage(pathId);
            JSONObject jo = new JSONObject(s);
            if (jo.optBoolean("success")) {
                if (!jo.has("userPathGoRewardList")) {
                    return;
                }
                JSONArray userPathGoRewardList = jo.getJSONArray("userPathGoRewardList");
                for (int i = 0; i < userPathGoRewardList.length(); i++) {
                    jo = userPathGoRewardList.getJSONObject(i);
                    if (!"UNRECEIVED".equals(jo.getString("status"))) {
                        continue;
                    }
                    String userPathRewardId = jo.getString("userPathRewardId");
                    jo = new JSONObject(AntSportsRpcCall.rewardReceive(pathId, userPathRewardId));
                    if (jo.optBoolean("success")) {
                        jo = jo.getJSONObject("userPathRewardDetail");
                        JSONArray rightsRuleList = jo.getJSONArray("userPathRewardRightsList");
                        StringBuilder award = new StringBuilder();
                        for (int j = 0; j < rightsRuleList.length(); j++) {
                            jo = rightsRuleList.getJSONObject(j).getJSONObject("rightsContent");
                            award.append(jo.getString("name")).append("*").append(jo.getInt("count"));
                        }
                        Log.sports("文体宝箱🎁[" + award + "]#[" + UserIdMap.getShowName(UserIdMap.getCurrentUid()) + "]");
                    } else {
                        Log.sports("文体中心开宝箱");
                        Log.i(jo.toString());
                    }
                }
            } else {
                Log.sports("文体中心开宝箱");
                Log.i(s);
            }
        } catch (Throwable t) {
            Log.error(TAG, "pathMapHomepage err:");
            Log.printStackTrace(TAG, t);
        }
    }

    private void pathMapJoin(String title, String pathId) {
        try {
            JSONObject jo = new JSONObject(AntSportsRpcCall.pathMapJoin(pathId));
            if (jo.optBoolean("success")) {
                Log.sports("加入线路🚶🏻‍♂️[" + title + "]");
                pathFeatureQuery();
            } else {
                Log.i(TAG, jo.toString());
            }
        } catch (Throwable t) {
            Log.error(TAG, "pathMapJoin err:");
            Log.printStackTrace(TAG, t);
        }
    }

    private void tiyubizGo(String countDate, String title, int goStepCount, String pathId, String userPathRecordId) {
        try {
            String s = AntSportsRpcCall.tiyubizGo(countDate, goStepCount, pathId, userPathRecordId);
            JSONObject jo = new JSONObject(s);
            if (jo.optBoolean("success")) {
                jo = jo.getJSONObject("userPath");
                Log.sports("行走线路🚶🏻‍♂️[" + title + "]#前进了" + jo.getInt("userPathRecordForwardStepCount") + "步");
                pathMapHomepage(pathId);
                boolean completed = "COMPLETED".equals(jo.getString("userPathRecordStatus"));
                if (completed) {
                    Log.sports("完成线路🚶🏻‍♂️[" + title + "]");
                    pathFeatureQuery();
                }
            } else {
                Log.i(TAG, s);
            }
        } catch (Throwable t) {
            Log.error(TAG, "tiyubizGo err:");
            Log.printStackTrace(TAG, t);
        }
    }

    /**
     * 运动信息记录(信息记录): 查询今日步数, 读不到以空格占位
     */
    private void sportsInfo() {
        Integer stepCount = null;
        try {
            JSONObject jo = new JSONObject(AntSportsRpcCall.queryWalkStep());
            if (MessageUtil.checkResultCode(TAG, jo) && jo.has("stepCount")) {
                stepCount = jo.optInt("stepCount");
            }
        } catch (Throwable th) {
            Log.error(TAG, "sportsInfo 查询失败:");
            Log.printStackTrace(TAG, th);
        }
        // 好友步数榜前3: walk.ranking.dailySteps rank.data[]按步数降序 {steps,userId}
        StringBuilder top3 = new StringBuilder();
        try {
            JSONObject jo = new JSONObject(AntSportsRpcCall.walkRankingDailySteps());
            if (MessageUtil.checkResultCode(TAG, jo)) {
                JSONObject rank = jo.optJSONObject("rank");
                JSONArray data = rank == null ? null : rank.optJSONArray("data");
                if (data != null) {
                    int n = Math.min(3, data.length());
                    for (int i = 0; i < n; i++) {
                        JSONObject item = data.optJSONObject(i);
                        if (item == null) {
                            continue;
                        }
                        top3.append("第").append(i + 1).append("[").append(UserIdMap.getShowName(item.optString("userId", "")))
                                .append("]").append(item.optInt("steps")).append("步;");
                    }
                }
            }
        } catch (Throwable th) {
            Log.error(TAG, "sportsInfo 榜单查询失败:");
            Log.printStackTrace(TAG, th);
        }
        Log.info("运动步数🏃[" + UserIdMap.getShowName(UserIdMap.getCurrentUid()) + "]今日步数" + Log.n(stepCount) + ";" + top3);
    }

    /**
     * 抢好友信息记录(信息记录): 复用queryClubHome响应, 解析能量/卡币/健康分/步数/我家好友, 读不到以空格占位
     */
    private void clubInfo(JSONObject jo) {
        Integer energyBalance = null;
        Integer coinBalance = null;
        Integer healthScore = null;
        String healthMessage = "";
        Integer stepCount = null;
        Integer roomCount = null;
        StringBuilder members = new StringBuilder();
        try {
            JSONObject assetsInfo = jo.optJSONObject("assetsInfo");
            if (assetsInfo != null) {
                if (assetsInfo.has("energyBalance")) {
                    energyBalance = assetsInfo.optInt("energyBalance");
                }
                if (assetsInfo.has("coinBalance")) {
                    coinBalance = assetsInfo.optInt("coinBalance");
                }
            }
            JSONObject healthInfoModel = jo.optJSONObject("healthInfoModel");
            if (healthInfoModel != null) {
                if (healthInfoModel.has("healthScore")) {
                    healthScore = healthInfoModel.optInt("healthScore");
                }
                healthMessage = healthInfoModel.optString("message", "");
            }
            JSONObject todayStepInfo = jo.optJSONObject("todayStepInfo");
            if (todayStepInfo != null && todayStepInfo.has("stepCount")) {
                stepCount = todayStepInfo.optInt("stepCount");
            }
            JSONArray roomList = jo.optJSONArray("roomList");
            if (roomList != null) {
                roomCount = roomList.length();
            }
            // 我的主人(我被谁买): mainRoom.memberList[0].currentBossId, priceInfo.price为我的售价
            JSONObject mainRoom = jo.optJSONObject("mainRoom");
            JSONArray myMemberList = mainRoom != null ? mainRoom.optJSONArray("memberList") : null;
            JSONObject me = myMemberList != null ? myMemberList.optJSONObject(0) : null;
            if (me != null) {
                String bossId = me.optString("currentBossId", "");
                if (!bossId.isEmpty()) {
                    Integer myPrice = null;
                    JSONObject myPriceInfo = me.optJSONObject("priceInfo");
                    if (myPriceInfo != null && myPriceInfo.has("price")) {
                        myPrice = myPriceInfo.optInt("price");
                    }
                    members.append("我的主人[").append(UserIdMap.getShowName(bossId)).append("]我的售价").append(Log.n(myPrice)).append(";");
                }
            }
            // 我的训练房间: roomId为字符串"cr"+6位房号+用户uid(如cr0000012088312567096623), 先按房号收集成员再按1~N号房列出, 空房显示空格
            StringBuilder roomSlots = new StringBuilder();
            if (roomList != null) {
                java.util.HashMap<Integer, JSONObject> roomMemberMap = new java.util.HashMap<>();
                for (int i = 0; i < roomList.length(); i++) {
                    JSONObject room = roomList.optJSONObject(i);
                    if (room == null) {
                        continue;
                    }
                    String roomIdStr = room.optString("roomId", "");
                    int roomNum = -1;
                    if (roomIdStr.length() >= 8 && roomIdStr.startsWith("cr")) {
                        try {
                            roomNum = Integer.parseInt(roomIdStr.substring(2, 8));
                        } catch (NumberFormatException ignored) {
                        }
                    }
                    if (roomNum < 0 || roomMemberMap.containsKey(roomNum)) {
                        continue;
                    }
                    JSONArray memberList = room.optJSONArray("memberList");
                    if (memberList != null) {
                        for (int k = 0; k < memberList.length(); k++) {
                            JSONObject m = memberList.optJSONObject(k);
                            if (m != null && !m.optString("originBossId", "").isEmpty()) {
                                roomMemberMap.put(roomNum, m);
                                break;
                            }
                        }
                    }
                }
                int count = roomCount != null ? roomCount : roomList.length();
                for (int roomNum = 1; roomNum <= count; roomNum++) {
                    JSONObject member = roomMemberMap.get(roomNum);
                    if (member == null) {
                        roomSlots.append(" ;");
                        continue;
                    }
                    Integer price = null;
                    JSONObject priceInfo = member.optJSONObject("priceInfo");
                    if (priceInfo != null && priceInfo.has("price")) {
                        price = priceInfo.optInt("price");
                    }
                    boolean training = false;
                    JSONObject trainInfo = member.optJSONObject("trainInfo");
                    if (trainInfo != null) {
                        training = trainInfo.optBoolean("training", false);
                    }
                    roomSlots.append("[").append(UserIdMap.getShowName(member.optString("originBossId", ""))).append("]")
                            .append(training ? "训练中" : "").append("售价").append(Log.n(price)).append(";");
                }
            }
            members.append("我的训练房间").append(Log.n(roomCount)).append("[").append(roomSlots).append("]");
        } catch (Throwable th) {
            Log.error(TAG, "clubInfo 解析失败:");
            Log.printStackTrace(TAG, th);
        }
        // 身价前3: queryMemberPriceRanking rank.data[]按身价降序, originBossId为成员uid, price为身价
        StringBuilder priceTop3 = new StringBuilder();
        try {
            JSONObject rankJo = new JSONObject(AntSportsRpcCall.queryMemberPriceRanking());
            if (MessageUtil.checkResultCode(TAG, rankJo)) {
                JSONObject rank = rankJo.optJSONObject("rank");
                JSONArray data = rank == null ? null : rank.optJSONArray("data");
                if (data != null) {
                    int n = Math.min(3, data.length());
                    for (int i = 0; i < n; i++) {
                        JSONObject item = data.optJSONObject(i);
                        if (item == null) {
                            continue;
                        }
                        priceTop3.append("第").append(i + 1).append("[")
                                .append(UserIdMap.getShowName(item.optString("originBossId", "")))
                                .append("]").append(item.optInt("price", 0)).append(";");
                    }
                    if (priceTop3.length() > 0) {
                        priceTop3.insert(0, "身价榜");
                    }
                }
            }
        } catch (Throwable th) {
            Log.error(TAG, "clubInfo 身价榜查询失败:");
            Log.printStackTrace(TAG, th);
        }
        Log.info("抢夺好友⚡[" + UserIdMap.getShowName(UserIdMap.getCurrentUid()) + "]运动能量" + Log.n(energyBalance) + ";卡币" + Log.n(coinBalance) + ";健康分" + Log.n(healthScore) + "(" + healthMessage + ");步数" + Log.n(stepCount) + ";" + members + priceTop3);
    }

    // 抢好友大战
    // 俱乐部首页，执行抢好友、训练动作、抢购等操作（具体逻辑依赖配置的clubTrainItemType、clubTradeMemberType 等）
    private void queryClubHome() {
        try {
            // 收运动能量
            JSONObject joBubble = new JSONObject(AntSportsRpcCall.queryClubHome());
            if (!MessageUtil.checkResultCode(TAG, joBubble)) {
                return;
            }
            // 抢好友信息记录(复用首次clubHome响应, 不额外请求)
            clubInfo(joBubble);
            JSONObject mainRoom = joBubble.getJSONObject("mainRoom");
            if (mainRoom.has("bubbleList")) {
                JSONArray bubbleList = mainRoom.getJSONArray("bubbleList");
                for (int k = 0; k < bubbleList.length(); k++) {
                    String bubbleId = bubbleList.getJSONObject(k).getString("bubbleId");
                    collectBubble(bubbleId, "[买卖]");
                    TimeUtil.sleep(200);
                }
            }

            JSONObject jo = new JSONObject(AntSportsRpcCall.queryClubHome());
            if (!MessageUtil.checkResultCode(TAG, jo)) {
                return;
            }
            JSONArray roomList = jo.getJSONArray("roomList");
            for (int i = 0; i < roomList.length(); i++) {
                // 检查可以购买好友的房号i
                JSONObject room = roomList.getJSONObject(i);
                String roomId = room.getString("roomId");

                // 收取训练好友能量
                if (room.has("bubbleList")) {
                    JSONArray roombubbleList = room.getJSONArray("bubbleList");
                    for (int l = 0; l < roombubbleList.length(); l++) {
                        String bubbleId = roombubbleList.getJSONObject(l).getString("bubbleId");
                        // 收取第i号房间需要收取训练好友的第l个能量球
                        collectBubble(bubbleId, "[训练]");
                        TimeUtil.sleep(200);
                    }
                }

                if (room.getJSONArray("memberList").length() != 0) {
                    continue;
                }

                // 购买好友
                if (clubTradeMemberType.getValue() != TradeMemberType.NONE) {
                    queryMemberPriceRanking(roomId);
                    TimeUtil.sleep(200);
                }
            }
            TimeUtil.sleep(200);

            // 训练好友
            JSONObject joTrain = new JSONObject(AntSportsRpcCall.queryClubHome());
            if (!MessageUtil.checkResultCode(TAG, joTrain)) {
                return;
            }
            JSONArray roomListTrain = joTrain.getJSONArray("roomList");
            for (int j = 0; j < roomListTrain.length(); j++) {
                JSONObject roomTrain = roomListTrain.getJSONObject(j);
                if (roomTrain.getJSONArray("memberList").length() != 0) {
                    JSONObject member = roomTrain.getJSONArray("memberList").getJSONObject(0);
                    trainMember(member);
                    TimeUtil.sleep(1000);
                }
            }

            //蹲点训练好友
            JSONObject autoTrain = new JSONObject(AntSportsRpcCall.queryClubHome());
            if (!MessageUtil.checkResultCode(TAG, autoTrain)) {
                return;
            }
            roomListTrain = autoTrain.getJSONArray("roomList");
            for (int j = 0; j < roomListTrain.length(); j++) {
                JSONObject roomTrain = roomListTrain.getJSONObject(j);
                String roomId = roomTrain.getString("roomId");
                if (roomTrain.getJSONArray("memberList").length() != 0) {
                    JSONObject member = roomTrain.getJSONArray("memberList").getJSONObject(0);
                    JSONObject trainInfo = member.getJSONObject("trainInfo");
                    if (trainInfo.has("gmtEnd")) {
                        Long gmtEnd = trainInfo.getLong("gmtEnd");
                        long updateTime = System.currentTimeMillis() + TimeUnit.SECONDS.toMillis(10);
                        addChildTask(new ChildModelTask(roomId, "", () -> {
                            autoTrainMember(roomId, gmtEnd);
                        }, updateTime));
                    }
                    TimeUtil.sleep(200);
                }
            }
        } catch (Throwable t) {
            Log.error(TAG, "queryClubHome err:");
            Log.printStackTrace(TAG, t);
        }
    }

    // 抢好友大战-收集运动能量
    private void collectBubble(String bubbleId, String bubbleType) {
        try {
            JSONObject jo = new JSONObject(AntSportsRpcCall.collectBubble(bubbleId));
            if (jo.optBoolean("success")) {
                JSONObject ja = jo.getJSONObject("data");
                String collectCoin = ja.getString("changeAmount");
                Log.sports("好友大战🧊收取" + bubbleType + "获得[" + collectCoin + "运动能量]" + "#[" + UserIdMap.getShowName(UserIdMap.getCurrentUid()) + "]");
            }
        } catch (Throwable t) {
            Log.error(TAG, "collectBubble err:");
            Log.printStackTrace(TAG, t);
        }
    }

    // 抢好友大战-训练好友
    private void trainMember(JSONObject member) {
        try {
            String memberId = member.getString("memberId");
            String originBossId = member.getString("originBossId");
            JSONObject trainInfo = member.getJSONObject("trainInfo");

            String userName = UserIdMap.getShowName(originBossId);
            if (!trainInfo.getBoolean("training")) {
                String itemType = TrainItemType.itemTypes[clubTrainItemType.getValue()];
                if (StringUtil.isEmpty(itemType)) {
                    return;
                }

                String name = TrainItemType.nickNames[clubTrainItemType.getValue()];
                JSONObject queryTrainItemjo = new JSONObject(AntSportsRpcCall.queryTrainItem());
                if (!MessageUtil.checkResultCode(TAG, queryTrainItemjo)) {
                    return;
                }

                // 可以翻倍训练
                if (queryTrainItemjo.has("bizId")) {
                    String bizId = queryTrainItemjo.getString("bizId");
                    String taskAction = "SHOW_AD";
                    queryTrainItemjo = queryTrainItemjo.getJSONObject("taskDetail");
                    String taskId = queryTrainItemjo.getString("taskId");
                    JSONObject jo = new JSONObject(AntSportsRpcCall.DoubletrainMember(itemType, bizId, memberId, originBossId));
                    Log.sports("好友大战💪训练[" + userName + "]" + name + "[" + UserIdMap.getShowName(UserIdMap.getCurrentUid()) + "]");
                    if (!MessageUtil.checkResultCode(TAG, jo)) {
                        return;
                    }
                    TimeUtil.sleep(7000);
                    //"errorMsg":"海豚活动触发可重试错误"
                    jo = new JSONObject(AntSportsRpcCall.duublecompleteTask(bizId, taskAction, taskId));
                    if (!MessageUtil.checkSuccess(TAG, jo)) {
                        return;
                    }
                    Log.sports("好友大战💪翻倍训练[" + userName + "]" + name + "[" + UserIdMap.getShowName(UserIdMap.getCurrentUid()) + "]");
                } else {
                    JSONObject jo = new JSONObject(AntSportsRpcCall.trainMember(itemType, memberId, originBossId));
                    if (!MessageUtil.checkResultCode(TAG, jo)) {
                        return;
                    }
                    Log.sports("好友大战💪训练[" + userName + "]" + name + "[" + UserIdMap.getShowName(UserIdMap.getCurrentUid()) + "]");
                }
            }

        } catch (Throwable t) {
            Log.error(TAG, "trainMember err:");
            Log.printStackTrace(TAG, t);
        }
    }

    // 抢好友大战-蹲点训练
    private void autoTrainMember(String roomId, Long gmtEnd) {
        String taskId = "TRAIN|" + roomId;
        if (!hasChildTask(taskId)) {
            addChildTask(new ChildModelTask(taskId, "TRAIN", () -> {
                AntSportsRpcCall.queryClubRoom(roomId);
            }, gmtEnd));
            int roomIdInt = Integer.parseInt(roomId.substring(2, 8));
            Log.sports("蹲点训练💪添加[" + roomIdInt + "号房]在[" + TimeUtil.getCommonDate(gmtEnd) + "]执行");
        }
    }

    // 抢好友大战-抢购好友
    private void queryMemberPriceRanking(String roomId) {
        int energyBalance;
        try {
            JSONObject jo1 = new JSONObject(AntSportsRpcCall.queryClubHome());
            if (!MessageUtil.checkResultCode(TAG, jo1)) {
                return;
            }
            JSONObject assetsInfo = jo1.getJSONObject("assetsInfo");
            energyBalance = assetsInfo.getInt("energyBalance");
            TimeUtil.sleep(200);
            JSONObject jo = new JSONObject(AntSportsRpcCall.queryMemberPriceRankingEnergy(energyBalance));
            if (!MessageUtil.checkResultCode(TAG, jo)) {
                return;
            }
            energyBalance = jo.getInt("energyBalance");
            jo = jo.getJSONObject("rank");
            JSONArray ja = jo.getJSONArray("data");
            for (int i = 0; i < ja.length(); i++) {
                jo = ja.getJSONObject(i);
                int price = jo.getInt("price");
                if (price > energyBalance) {
                    continue;
                }
                String originBossId = jo.getString("originBossId");
                String currentBossId = jo.getString("currentBossId");

                // 判断如果老板是当前账号则查找下一个
                if (currentBossId.equals(UserIdMap.getCurrentUid())) {
                    continue;
                }

                // 判断是否为购买列表中的好友
                boolean isTradeMember = clubTradeMemberList.getValue().contains(originBossId);
                // 判断是选中购买还是未选中购买
                if (clubTradeMemberType.getValue() != TradeMemberType.TRADE) {
                    isTradeMember = !isTradeMember;
                }
                if (!isTradeMember) {
                    continue;
                }

                // 标识为可购买的好友，如果在当前账户的训练房间中则标识为false
                boolean canbuyMember = true;
                JSONObject joTrain = new JSONObject(AntSportsRpcCall.queryClubHome());
                if (!MessageUtil.checkResultCode(TAG, joTrain)) {
                    return;
                }
                JSONArray roomListTrain = joTrain.getJSONArray("roomList");
                for (int j = 0; j < roomListTrain.length(); j++) {
                    JSONObject roomTrain = roomListTrain.getJSONObject(j);
                    if (roomTrain.getJSONArray("memberList").length() != 0) {
                        JSONObject member = roomTrain.getJSONArray("memberList").getJSONObject(0);
                        if (originBossId.equals(member.getString("originBossId"))) {
                            canbuyMember = false;
                        }
                    }
                }
                // 不管是否购买好友成功，都返回继续检测下一个房间
                if (canbuyMember) {
                    buyMember(roomId, queryClubMember(jo));
                    return;
                }
            }
        } catch (Throwable t) {
            Log.error(TAG, "queryMemberPriceRanking err:");
            Log.printStackTrace(TAG, t);
        }
        return;
    }

    private JSONObject queryClubMember(JSONObject member) {
        try {
            String memberId = member.getString("memberId");
            String originBossId = member.getString("originBossId");
            JSONObject jo = new JSONObject(AntSportsRpcCall.queryClubMember(memberId, originBossId));
            if (MessageUtil.checkResultCode(TAG, jo)) {
                JSONObject priceInfo = jo.getJSONObject("member").getJSONObject("priceInfo");
                member.put("priceInfo", priceInfo);

                return member;
            }
        } catch (Throwable t) {
            Log.error(TAG, "queryClubMember err:");
            Log.printStackTrace(TAG, t);
        }
        return null;
    }

    private Boolean buyMember(String roomId, JSONObject member) {
        if (member == null) {
            return false;
        }
        try {
            String currentBossId = member.getString("currentBossId");
            String currentBossShowName = UserIdMap.getShowName(currentBossId) != null ? UserIdMap.getShowName(currentBossId) : currentBossId;
            String memberId = member.getString("memberId");
            String originBossId = member.getString("originBossId");
            JSONObject priceInfo = member.getJSONObject("priceInfo");
            JSONObject jo = new JSONObject(AntSportsRpcCall.buyMember(currentBossId, memberId, originBossId, priceInfo, roomId));
            if (MessageUtil.checkResultCode(TAG, jo)) {
                String userName = UserIdMap.getShowName(originBossId);
                int price = member.getInt("price");
                Log.sports("好友大战🉐抢购[" + userName + "]来自[" + currentBossShowName + "]花费[" + price + "健康能量]" + "#[" + UserIdMap.getShowName(UserIdMap.getCurrentUid()) + "]");
                Toast.show("好友大战🉐抢购[" + userName + "]来自[" + currentBossShowName + "]花费[" + price + "健康能量]");
                return true;
            } else {
                return false;
            }
        } catch (Throwable t) {
            Log.error(TAG, "buyMember err:");
            Log.printStackTrace(TAG, t);
        }
        return false;
    }


    /**
     * 领取特殊奖励
     *
     * @param sceneType  场景类型
     * @param rewardName 奖励名称
     */
    public static void receiveSpecialPrize(String sceneType, String rewardName) {
        try {
            JSONObject jsonResult = new JSONObject(AntSportsRpcCall.receiveSpecialPrize(sceneType));
            if (MessageUtil.checkSuccess(TAG, jsonResult)) {
                JSONObject data = jsonResult.getJSONObject("data");
                int energy = data.getInt("modifyCount");
                if (energy > 0) {
                    Log.sports("悦动健康🚑️领取奖励[" + rewardName + "]#获得[" + energy + "g健康能量]");
                }
            }
        } catch (Exception e) {
            Log.error(TAG, "receiveSpecialPrize err:");
            Log.printStackTrace(TAG, e);
        }
    }

    /**
     * 签到
     *
     * @return 是否签到成功
     */
    public static boolean signIn() {
        try {
            JSONObject jsonResult = new JSONObject(AntSportsRpcCall.takeSign());
            if (MessageUtil.checkSuccess(TAG, jsonResult)) {
                JSONObject data = jsonResult.getJSONObject("data");
                int continuousDay = data.getJSONObject("continuousSignInfo").getInt("continuitySignedDayCount");
                int reward = data.getJSONObject("continuousDoSignInVO").getInt("rewardAmount");
                Log.sports("悦动健康🚑️连续签到[第" + continuousDay + "天]#获得[" + reward + "g健康能量]#[" + UserIdMap.getShowName(UserIdMap.getCurrentUid()) + "]");
                return true;
            }
        } catch (Exception e) {
            Log.error(TAG, "takeSign err:");
            Log.printStackTrace(TAG, e);
        }
        return false;
    }

    /**
     * 领取任务奖励
     *
     * @param task 任务JSON对象
     * @return 是否领取成功
     */
    public static boolean receiveTaskReward(JSONObject task) {
        try {
            task.put("scene", "MED_TASK_HALL").put("source", "jkdprizesign");
            String arg = "[" + task.toString() + "]";
            JSONObject jsonResult = new JSONObject(AntSportsRpcCall.neverlandtaskReceive(arg));

            if (MessageUtil.checkSuccess(TAG, jsonResult)) {
                String taskName = task.getString("title");
                JSONObject data = jsonResult.getJSONObject("data");
                JSONArray rewards = data.getJSONArray("userItems");
                ArrayList<String> rewardList = parseRewards(rewards);
                Log.sports("悦动健康🚑️领取奖励[" + taskName + "]#获得" + rewardList);
                return true;
            }
        } catch (Exception e) {
            Log.error(TAG, "taskReceive err:");
            Log.printStackTrace(TAG, e);
        }
        return false;
    }

    /**
     * 完成任务
     *
     * @param task 任务JSON对象
     * @return 是否完成成功
     */
    public static boolean completeTask(JSONObject task) {
        try {
            task.put("scene", "MED_TASK_HALL");
            String arg = "[" + task.toString() + "]";
            JSONObject jsonResult = new JSONObject(AntSportsRpcCall.neverlandtaskSend(arg));
            if (MessageUtil.checkSuccess(TAG, jsonResult)) {
                String taskName = task.getString("title");
                Log.sports("悦动健康🚑️完成任务[" + taskName + "]");
                TimeUtil.sleep(1000);
                return true;
            }
        } catch (Exception e) {
            Log.error(TAG, "taskSend err:");
            Log.printStackTrace(TAG, e);
        }
        return false;
    }

    /**
     * 能量泵前进
     *
     * @param branchId 分支ID
     * @param mapId    地图ID
     * @param mapName  地图名称
     * @return 是否继续前进
     */
    public static boolean walkGrid(String branchId, String mapId, String mapName) {
        try {
            JSONObject jsonResult = new JSONObject(AntSportsRpcCall.neverlandwalkGrid(branchId, mapId));
            if (MessageUtil.checkSuccess(TAG, jsonResult)) {
                JSONObject data = jsonResult.getJSONObject("data");
                int step = data.getJSONArray("mapAwards").getJSONObject(0).getInt("step");
                int leftCount = data.getInt("leftCount");
                Log.sports("悦动健康🚑️能量泵[" + mapName + "]#前进[" + step + "步]");

                JSONArray rewards = data.getJSONArray("userItems");
                ArrayList<String> rewardList = parseRewards(rewards);
                if (!rewardList.isEmpty()) {
                    Log.sports("悦动健康🚑️能量泵[" + mapName + "]#获得" + rewardList);
                }

                int currentStar = data.getJSONObject("starData").getInt("curr");
                int totalStar = data.getJSONObject("starData").getInt("count");
                return leftCount >= 5 && currentStar < totalStar;
            }
        } catch (Exception e) {
            Log.error(TAG, "walkGrid err:");
            Log.printStackTrace(TAG, e);
        }
        return false;
    }

    public static int build(String branchId, String mapId, String mapName, int multiNum) {
        try {
            JSONObject jsonResult = new JSONObject(AntSportsRpcCall.build(branchId, mapId, multiNum));
            if (MessageUtil.checkSuccess(TAG, jsonResult)) {
                JSONObject data = jsonResult.getJSONObject("data");
                JSONObject endStageInfo = data.getJSONObject("endStageInfo");
                int buildingEnergyFinal = endStageInfo.optInt("buildingEnergyFinal");
                String buildingId = endStageInfo.optString("buildingId");
                int endbuildingEnergyProcess = endStageInfo.optInt("buildingEnergyProcess");
                Log.sports("悦动健康🚑️能量泵[" + mapName + "]建造[" + buildingId + "]进度(" + endbuildingEnergyProcess + "/" + buildingEnergyFinal + ")#消耗" + multiNum * 5 + "g能量");
                JSONArray rewards = data.getJSONArray("rewards");
                ArrayList<String> rewardList = parseRewards(rewards);
                if (!rewardList.isEmpty()) {
                    Log.sports("悦动健康🚑️能量泵[" + mapName + "]#获得" + rewardList);
                }
                return buildingEnergyFinal - endbuildingEnergyProcess;
            }
        } catch (Exception e) {
            Log.error(TAG, "build err:");
            Log.printStackTrace(TAG, e);
        }
        return 0;
    }

    /**
     * 领取浏览任务奖励
     *
     * @param task 任务JSON对象
     * @return 是否领取成功
     */
    public static boolean receiveBrowseReward(JSONObject task) {
        if (!task.has("encryptValue") || !task.has("energyNum")) {
            return false;
        }

        try {
            task.put("type", "LIGHT_FEEDS_TASK");
            String arg = "[" + task.toString() + "]";
            JSONObject jsonResult = new JSONObject(AntSportsRpcCall.neverlandenergyReceive(arg));

            if (MessageUtil.checkSuccess(TAG, jsonResult)) {
                JSONObject data = jsonResult.getJSONObject("data");
                JSONArray prizes = data.getJSONArray("prizes");
                int totalEnergy = 0;
                for (int i = 0; i < prizes.length(); i++) {
                    totalEnergy += prizes.getJSONObject(i).getInt("prizeCount");
                }

                String taskName = task.optString("title", "浏览商品15s得健康能量");
                Log.sports("悦动健康🚑️完成任务[" + taskName + "]#获得[" + totalEnergy + "g健康能量]");
                return true;
            }
        } catch (Exception e) {
            Log.error(TAG, "energyReceive err:");
            Log.printStackTrace(TAG, e);
        }
        return false;
    }

    /**
     * 领取离线奖励
     */
    public static void receiveOfflineReward() {
        try {
            JSONObject jsonResult = new JSONObject(AntSportsRpcCall.offlineAward());
            if (MessageUtil.checkSuccess(TAG, jsonResult)) {
                JSONObject data = jsonResult.getJSONObject("data");
                JSONArray rewards = data.getJSONArray("userItems");
                ArrayList<String> rewardList = parseRewards(rewards);

                if (!rewardList.isEmpty()) {
                    Log.sports("悦动健康🚑️领取奖励[离线奖励]#获得" + rewardList);
                }
            }
        } catch (Exception e) {
            Log.error(TAG, "offlineAward err:");
            Log.printStackTrace(TAG, e);
        }
    }

    /**
     * 解析奖励列表
     *
     * @param rewards 奖励JSON数组
     * @return 格式化后的奖励列表
     */
    public static ArrayList<String> parseRewards(JSONArray rewards) {
        ArrayList<String> rewardList = new ArrayList<>();
        try {
            for (int i = 0; i < rewards.length(); i++) {
                JSONObject reward = rewards.getJSONObject(i);
                int count = reward.optInt("modifyCount");
                if (count <= 0) {
                    continue;
                }

                String unit = "H1".equals(reward.optString("itemId")) ? "g" : "";
                String name = reward.optString("name", "");
                if (name.isEmpty()) continue;
                rewardList.add(count + unit + name);
            }
        } catch (Exception e) {
            Log.error(TAG, "parseRewards err:");
            Log.printStackTrace(TAG, e);
        }
        return rewardList;
    }

    /**
     * 领取气泡任务奖励
     *
     * @param recordId   记录ID
     * @param rewardName 奖励名称
     */
    public static void receiveBubbleReward(String recordId, String rewardName) {
        try {
            JSONObject jsonResult = new JSONObject(AntSportsRpcCall.neverlandpickBubbleTaskEnergy(recordId));
            if (MessageUtil.checkSuccess(TAG, jsonResult)) {
                JSONObject data = jsonResult.getJSONObject("data");
                String energy = data.getString("changeAmount");
                Log.sports("悦动健康🚑️领取奖励[" + rewardName + "]#获得[" + energy + "g健康能量]");
            }
        } catch (Exception e) {
            Log.error(TAG, "pickBubbleTaskEnergy err:");
            Log.printStackTrace(TAG, e);
        }
    }

    /**
     * 查询基础信息并处理相关任务
     */
    public void queryBaseInfoAndProcess() {
        try {
            JSONObject jsonResult = new JSONObject(AntSportsRpcCall.queryBaseinfo());
            if (!MessageUtil.checkSuccess(TAG, jsonResult)) {
                return;
            }
            JSONObject data = jsonResult.getJSONObject("data");
            // 处理离线奖励
            if (data.getJSONArray("offlineAwards").length() > 0) {
                receiveOfflineReward();
            }

            // 处理普通岛能量泵任务
            if (!data.optBoolean("newGame") && WALK_GRID.getValue()) {
                String branchId = data.getString("branchId");
                String mapId = data.getString("mapId");
                String mapName = data.getString("mapName");
                int walkGridcount = 0;
                if (canWalkGrid(branchId, mapId) && queryUserEnergy() >= 5 && queryUserEnergy() >= WALK_GRID_LIMIT.getValue()) {
                    while (walkGrid(branchId, mapId, mapName)) {
                        TimeUtil.sleep(2000);
                        if (WALK_GRID_MAX.getValue() == 0) {
                            continue;
                        }
                        walkGridcount++;
                        if (walkGridcount >= WALK_GRID_MAX.getValue() || queryUserEnergy() < 5 || queryUserEnergy() <= WALK_GRID_LIMIT.getValue()) {
                            break;
                        }
                    }
                }
            }
            // 处理活动岛能量泵任务
            if (data.optBoolean("newGame") && WALK_GRID.getValue()) {
                String branchId = data.getString("branchId");
                String mapId = data.getString("mapId");
                String mapName = data.getString("mapName");
                int buildcount = 0;
                if (canBuild(mapId) && queryUserEnergy() >= 5 && queryUserEnergy() >= WALK_GRID_LIMIT.getValue()) {
                    int remainBuildingEnergyProcess = build(branchId, mapId, mapName, 1);
                    buildcount++;
                    if (buildcount >= WALK_GRID_MAX.getValue() && WALK_GRID_MAX.getValue() != 0) {
                        return;
                    }
                    while (remainBuildingEnergyProcess > 0 && canBuild(mapId)) {
                        TimeUtil.sleep(2000);
                        if (remainBuildingEnergyProcess >= 50 && ((WALK_GRID_MAX.getValue() - buildcount) >= 10 || WALK_GRID_MAX.getValue() == 0) && queryUserEnergy() >= 50) {
                            remainBuildingEnergyProcess = build(branchId, mapId, mapName, 10);
                            buildcount = buildcount + 10;
                        } else if (remainBuildingEnergyProcess >= 25 && ((WALK_GRID_MAX.getValue() - buildcount) >= 5 || WALK_GRID_MAX.getValue() == 0) && queryUserEnergy() >= 25) {
                            remainBuildingEnergyProcess = build(branchId, mapId, mapName, 5);
                            buildcount = buildcount + 5;
                        } else {
                            remainBuildingEnergyProcess = build(branchId, mapId, mapName, 1);
                            buildcount++;
                        }
                        if (WALK_GRID_MAX.getValue() == 0) {
                            continue;
                        }
                        if (buildcount >= WALK_GRID_MAX.getValue() || queryUserEnergy() < 5 || queryUserEnergy() <= WALK_GRID_LIMIT.getValue()) {
                            break;
                        }
                    }
                }
            }
            if (awardspecialActivityReceive.getValue()) {
                //领取活动岛奖励
                if (data.optBoolean("newGame")) {
                    String branchId = data.getString("branchId");
                    String mapId = data.getString("mapId");
                    String mapName = data.getString("mapName");
                    jsonResult = new JSONObject(AntSportsRpcCall.queryMapDetail(mapId));
                    if (MessageUtil.checkSuccess(TAG, jsonResult)) {
                        JSONObject dataMapDetail = jsonResult.getJSONObject("data");
                        JSONObject baseMapInfo = dataMapDetail.getJSONObject("baseMapInfo");
                        if (baseMapInfo.getInt("currentPercent") == 100 && baseMapInfo.optString("status").equals("FINISH_NOT_REWARD")) {
                            JSONArray rewards = baseMapInfo.getJSONArray("rewards");
                            for (int i = 0; i < rewards.length(); i++) {
                                JSONObject reward = rewards.getJSONObject(i);
                                if (reward.optString("prizeStatus").equals("待领取")) {
                                    String itemId = reward.optString("itemId");
                                    JSONObject mapChooseRewardjo = new JSONObject(AntSportsRpcCall.mapChooseReward(branchId, mapId, itemId));
                                    if (MessageUtil.checkSuccess(TAG, mapChooseRewardjo)) {
                                        data = mapChooseRewardjo.getJSONObject("data");
                                        JSONObject specialActivityReceiveResult = data.getJSONObject("specialActivityReceiveResult");
                                        JSONArray prizes = specialActivityReceiveResult.getJSONArray("prizes");
                                        JSONObject prize = prizes.getJSONObject(0);
                                        String subTitle = prize.optString("subTitle");
                                        String title = prize.optString("title");
                                        Log.sports("悦动健康🚑️领取奖励[" + subTitle + "]#获得[" + title + "]#[" + UserIdMap.getShowName(UserIdMap.getCurrentUid()) + "]");
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } catch (Exception e) {
            Log.error(TAG, "queryBaseInfo err:");
            Log.printStackTrace(TAG, e);
        }
    }

    /**
     * 查询气泡任务并处理
     */
    public static void queryAndProcessBubbleTasks() {
        try {
            JSONObject jsonResult = new JSONObject(AntSportsRpcCall.queryBubbleTask());
            if (!MessageUtil.checkSuccess(TAG, jsonResult)) {
                return;
            }
            JSONObject data = jsonResult.getJSONObject("data");
            JSONArray tasks = data.getJSONArray("bubbleTaskVOS");
            boolean needRetry = false;

            for (int i = 0; i < tasks.length(); i++) {
                JSONObject task = tasks.getJSONObject(i);
                if (!task.has("bubbleTaskStatus")) {
                    continue;
                }
                String title = task.getString("title");
                String bubbleTaskStatus = task.getString("bubbleTaskStatus");

                if (bubbleTaskStatus.equals("INIT")) {
                    if ("AD_BALL".equals(task.getString("taskId"))) {
                        task.put("lightTaskId", "adBubble");
                        if (receiveBrowseReward(task)) {
                            TimeUtil.sleep(1000);
                            needRetry = true;
                        }
                    } else if ("STRATEGY_BALL".equals(task.getString("taskId"))) {
                        receiveSpecialPrize(task.getString("taskId") + "_ACTIVITY", title);
                    } else if ("SIGN_BALL".equals(task.getString("taskId"))) {
                        signIn();
                    }
                    break;
                }
                if (bubbleTaskStatus.equals("TO_RECEIVE")) {
                    // 已完成任务，领取奖励
                    receiveBubbleReward(task.getString("medEnergyBallInfoRecordId"), title);
                    break;
                }
            }
            // 如果有任务触发了状态变更，重试一次
            if (needRetry) {
                queryAndProcessBubbleTasks();
            }
        } catch (Exception e) {
            Log.error(TAG, "queryBubbleTask err:");
            Log.printStackTrace(TAG, e);
        }
    }

    /**
     * 兑换权益
     */
    public void exchangeBenefits() {
        int currentEnergy = queryUserEnergy();
        int page = 1;
        boolean hasMore = true;

        try {
            while (hasMore) {
                if (Status.hasFlagToday("sport::exchangeBenefits_ERROR")) {
                    return;
                }
                JSONObject jsonResult = new JSONObject(AntSportsRpcCall.queryItemList(page));
                String errorMessage = jsonResult.optString("errorMessage");
                if (errorMessage.equals("系统繁忙，请稍后再试。")) {
                    Status.flagToday("sport::exchangeBenefits_ERROR");
                    return;
                }
                if (!MessageUtil.checkSuccess(TAG, jsonResult)) {
                    break;
                }

                JSONObject data = jsonResult.getJSONObject("data");
                hasMore = data.optBoolean("hasMore");
                if (!data.has("itemVOList")) {
                    break;
                }

                JSONArray items = data.getJSONArray("itemVOList");
                for (int i = 0; i < items.length(); i++) {
                    JSONObject item = items.getJSONObject(i);
                    if (!"benefitItem".equals(item.getString("materialType"))) {
                        continue;
                    }

                    String benefitId = item.getString("benefitId");
                    String itemId = item.getString("itemId");
                    String itemName = item.getString("itemName");
                    int remainCount = item.getInt("remainCount");
                    int cost = Integer.parseInt(item.getString("salePoint"));

                    // 检查是否可兑换
                    if (remainCount >= 1 && neverLandBenefitList.contains(itemId) && currentEnergy >= cost) {
                        if (item.getString("status").equals("ITEM_SALE")) {
                            String exchangeResult = AntSportsRpcCall.createOrder(benefitId, itemId);
                            if (MessageUtil.checkSuccess(TAG, new JSONObject(exchangeResult))) {
                                Log.sports("悦动健康🚑️兑换权益[" + itemName + "]#消耗[" + cost + "g健康能量]");
                                currentEnergy -= cost;
                            }
                        }
                    }
                }
                page++;
            }
        } catch (Exception e) {
            Log.error(TAG, "exchangeBenefits err:");
            Log.printStackTrace(TAG, e);
        }
    }

    /**
     * 检查是否可进行能量泵前进
     *
     * @param branchId 分支ID
     * @param mapId    地图ID
     * @return 是否可前进
     */
    public static boolean canWalkGrid(String branchId, String mapId) {
        try {
            JSONObject jsonResult = new JSONObject(AntSportsRpcCall.queryMapInfo(branchId, mapId));
            if (MessageUtil.checkSuccess(TAG, jsonResult)) {
                JSONObject data = jsonResult.getJSONObject("data");
                JSONObject starData = data.getJSONObject("starData");
                return data.getBoolean("canWalk") && starData.getInt("curr") < starData.getInt("count");
            }
        } catch (Exception e) {
            Log.error(TAG, "canWalkGrid err:");
            Log.printStackTrace(TAG, e);
        }
        return false;
    }

    public static boolean canBuild(String mapId) {
        try {
            JSONObject jsonResult = new JSONObject(AntSportsRpcCall.queryMapDetail(mapId));
            if (MessageUtil.checkSuccess(TAG, jsonResult)) {
                JSONObject data = jsonResult.getJSONObject("data");
                JSONObject baseMapInfo = data.getJSONObject("baseMapInfo");
                return baseMapInfo.getBoolean("newIsLandFlg") && baseMapInfo.getInt("currentPercent") < 100;
            }
        } catch (Exception e) {
            Log.error(TAG, "canBuild err:");
            Log.printStackTrace(TAG, e);
        }
        return false;
    }

    /**
     * 处理签到逻辑
     */
    public static void processSignIn() {
        if (Status.hasFlagToday("NeverLand::SIGN")) {
            return;
        }

        try {
            JSONObject jsonResult = new JSONObject(AntSportsRpcCall.querySign());
            if (!MessageUtil.checkSuccess(TAG, jsonResult)) {
                return;
            }

            JSONObject data = jsonResult.getJSONObject("data");
            if (!data.has("days")) {
                return;
            }

            JSONArray days = data.getJSONArray("days");
            for (int i = 0; i < days.length(); i++) {
                JSONObject day = days.getJSONObject(i);
                if (day.optBoolean("current") && !day.optBoolean("signIn")) {
                    if (signIn()) {
                        Status.flagToday("NeverLand::SIGN");
                        return;
                    }
                }
            }

            // 检查连续签到状态
            if (data.has("continuousSignInfo")) {
                JSONObject continuousInfo = data.getJSONObject("continuousSignInfo");
                if (continuousInfo.optBoolean("signedToday") || signIn()) {
                    Status.flagToday("NeverLand::SIGN");
                }
            }
        } catch (Exception e) {
            Log.error(TAG, "processSignIn err:");
            Log.printStackTrace(TAG, e);
        }
    }

    /**
     * 处理任务中心任务
     */
    public static void processTaskCenter() {
        try {
            JSONObject jsonResult = new JSONObject(AntSportsRpcCall.queryTaskCenter());
            if (!MessageUtil.checkSuccess(TAG, jsonResult)) {
                return;
            }

            JSONObject data = jsonResult.getJSONObject("data");
            JSONArray tasks = data.getJSONArray("taskCenterTaskVOS");
            boolean needRetry = false;

            for (int i = 0; i < tasks.length(); i++) {
                JSONObject task = tasks.getJSONObject(i);
                String status = task.getString("taskStatus");

                if ("SIGNUP_COMPLETE".equals(status)) {
                    String taskType = task.getString("taskType");
                    if ("LIGHT_TASK".equals(taskType)) {
                        if (task.has("logExtMap")) {
                            JSONObject logExtMap = task.getJSONObject("logExtMap");
                            //
                        }
                    } else if ("PROMOKERNEL_TASK".equals(taskType)) {
                        if (completeTask(task)) {
                            task.put("taskStatus", "TO_RECEIVE");
                            TimeUtil.sleep(2000);
                            needRetry = true;
                        }
                    }
                } else if ("TO_RECEIVE".equals(status)) {
                    if (receiveTaskReward(task)) {
                        TimeUtil.sleep(1000);
                        needRetry = true;
                    }
                }
            }

            if (needRetry) {
                processTaskCenter();
            }
        } catch (Exception e) {
            Log.error(TAG, "processTaskCenter err:");
            Log.printStackTrace(TAG, e);
        }
    }

    /**
     * 处理浏览任务
     */
    public static void processBrowseTasks() {
        try {
            JSONObject jsonResult = new JSONObject(AntSportsRpcCall.queryTaskInfo());
            if (!MessageUtil.checkSuccess(TAG, jsonResult)) {
                return;
            }

            JSONObject data = jsonResult.getJSONObject("data");
            if (!data.has("taskInfos")) {
                return;
            }

            JSONArray tasks = data.getJSONArray("taskInfos");
            boolean hasNewTask = false;

            for (int i = 0; i < tasks.length(); i++) {
                JSONObject task = tasks.getJSONObject(i);
                TimeUtil.sleep(TimeUnit.SECONDS.toMillis(task.getInt("viewSec")));
                if (receiveBrowseReward(task)) {
                    hasNewTask = true;
                }
            }

            if (hasNewTask) {
                processBrowseTasks();
            }
        } catch (Exception e) {
            Log.error(TAG, "processBrowseTasks err:");
            Log.printStackTrace(TAG, e);
        }
    }

    /**
     * 查询用户能量值
     *
     * @return 能量值
     */
    public static int queryUserEnergy() {
        try {
            JSONObject jsonResult = new JSONObject(AntSportsRpcCall.queryUserAccount());
            if (MessageUtil.checkSuccess(TAG, jsonResult)) {
                JSONObject data = jsonResult.getJSONObject("data");
                return Integer.parseInt(data.getString("balance"));
            }
        } catch (Exception e) {
            Log.error(TAG, "queryUserEnergy err:");
            Log.printStackTrace(TAG, e);
        }
        return 0;
    }

    private int safeInt(Integer value, int fallback) {
        return value == null ? fallback : value;
    }

        public void neverlandrun() {
        try {
            Log.sports("悦动健康🚑️开始执行#[" + UserIdMap.getShowName(UserIdMap.getCurrentUid()) + "]");
            // 处理签到
            if (QUERY_SIGN.getValue()) {
                processSignIn();
            }
            // 处理任务中心
            if (QUERY_TASK_CENTER.getValue()) {
                processTaskCenter();
            }
            // 处理浏览任务
            processBrowseTasks();
            // 处理气泡任务
            if (QUERY_BUBBLE_TASK.getValue()) {
                queryAndProcessBubbleTasks();
            }
            // 处理基础信息相关任务
            queryBaseInfoAndProcess();
            // 兑换权益
            if (QUERY_ITEM_LIST.getValue()) {
                exchangeBenefits();
            }            // 红包碎片兑换（love 功能）
            if (exchangePiecesEnable.getValue()) {
                exchangeRedPacketPieces();
            }
            if (MapListSwitch.getValue()) {
                queryMapListSwitch();
            }

            Log.sports("悦动健康🚑️执行完成#[" + UserIdMap.getShowName(UserIdMap.getCurrentUid()) + "]");
        } catch (Exception e) {
            Log.error(TAG, "run err:");
            Log.printStackTrace(TAG, e);
        }
    }

    /**
     * 红包碎片兑换（2026-12-11 按 love 1.5.39 {@code HealthIslandRewards} 重写）：
     * 查询 com.alipay.neverland.biz.rpc.queryExchangeModule（assetType=RED_PACKAGE_PIECE, source=jkddicon）
     * 兑换 com.alipay.neverland.biz.rpc.doMediumExchangePrize（assetType/prizeId/campId/source）
     * 自动选择：消耗最多且不超过到期碎片与「单次最多消耗碎片」；每日一次。
     */
    private void exchangeRedPacketPieces() {
        String who = UserIdMap.getShowName(UserIdMap.getCurrentUid());
        try {
            JSONObject jo = new JSONObject(AntSportsRpcCall.queryExchangeModule());
            if (!MessageUtil.checkSuccess(TAG, jo)) {
                Log.sports("悦动健康🎁红包碎片兑换：查询失败#[" + who + "]");
                return;
            }
            JSONObject data = jo.optJSONObject("data");
            JSONObject mediumModule = data == null ? null : data.optJSONObject("mediumModule");
            JSONObject exchangePrizeModule = data == null ? null : data.optJSONObject("exchangePrizeModule");
            if (mediumModule == null || exchangePrizeModule == null) {
                Log.sports("悦动健康🎁红包碎片兑换：未返回完整兑换信息#[" + who + "]");
                return;
            }
            String expiringText = mediumModule.optString("expiringAmount", "");
            if (!expiringText.matches("[0-9]{1,9}")) {
                Log.sports("悦动健康🎁红包碎片兑换：到期碎片数量格式不明确#[" + who + "]");
                return;
            }
            long expiring = Long.parseLong(expiringText);
            String availableText = mediumModule.optString("availableAmount", "");
            long available = availableText.matches("[0-9]{1,9}") ? Long.parseLong(availableText) : expiring;
            int scope = exchangePiecesScope.getValue() == null ? 1 : exchangePiecesScope.getValue();
            long pool = scope == 1 ? expiring : Math.max(available, expiring);
            Log.sports("悦动健康🎁红包碎片兑换：可用=" + available + "#即将到期=" + expiring
                    + "#本次可兑=" + pool + "#范围=" + (scope == 1 ? "仅即将到期" : "全部可用") + "#[" + who + "]");
            JSONArray prizes = exchangePrizeModule.optJSONArray("exchangePrizes");
            if (prizes == null || prizes.length() > 100) {
                Log.sports("悦动健康🎁红包碎片兑换：兑换目录格式不明确#[" + who + "]");
                return;
            }
            if (pool <= 0) {
                Log.sports("悦动健康🎁红包碎片兑换：没有可兑换的红包碎片(可用=" + available + "#即将到期=" + expiring + ")#[" + who + "]");
                return;
            }
            int maxPieces = exchangePiecesMax.getValue() == null ? 500 : exchangePiecesMax.getValue();
            String selectedId = exchangePiecesPrizeId.getValue();
            if (Boolean.TRUE.equals(exchangePiecesAutoPick.getValue())
                    && (selectedId == null || selectedId.isEmpty() || "auto".equalsIgnoreCase(selectedId))) {
                long bestAmount = -1;
                JSONObject best = null;
                for (int i = 0; i < prizes.length(); i++) {
                    JSONObject prize = prizes.optJSONObject(i);
                    if (prize == null) {
                        continue;
                    }
                    String status = prize.optString("statusCode", "");
                    String amountText = prize.optString("consumeMediumAmount", "");
                    if (status.isEmpty() || "POINT_NOT_ENOUGH".equals(status)
                            || !amountText.matches("[0-9]{1,9}")) {
                        continue;
                    }
                    long amount = Long.parseLong(amountText);
                    if (amount <= 0 || amount > pool || amount > maxPieces) {
                        continue;
                    }
                    if (amount > bestAmount) {
                        bestAmount = amount;
                        best = prize;
                    }
                }
                if (best != null) {
                    selectedId = best.optString("prizeId", "");
                    String name = best.optString("prizeName",
                            best.optString("name", best.optString("title", selectedId)));
                    exchangePiecesPrizeId.setValue(selectedId);
                    Log.sports("悦动健康🎁自动选择礼品[" + name + "]#id=" + selectedId
                            + "#消耗" + bestAmount + "碎片#[" + who + "]");
                }
            }
            if (selectedId == null || selectedId.isEmpty()) {
                Log.sports("悦动健康🎁红包碎片兑换：有到期碎片，但未选择到可兑换礼品#[" + who + "]");
                return;
            }
            JSONObject target = null;
            for (int i = 0; i < prizes.length(); i++) {
                JSONObject prize = prizes.optJSONObject(i);
                if (prize != null && selectedId.equals(prize.optString("prizeId"))) {
                    if (target != null) {
                        Log.sports("悦动健康🎁红包碎片兑换：礼品ID重复，停止本轮#[" + who + "]");
                        return;
                    }
                    target = prize;
                }
            }
            if (target == null) {
                Log.sports("悦动健康🎁红包碎片兑换：指定礼品不在当前目录#[" + who + "]");
                return;
            }
            String status = target.optString("statusCode", "");
            String amountText = target.optString("consumeMediumAmount", "");
            if (status.isEmpty() || "POINT_NOT_ENOUGH".equals(status)
                    || !amountText.matches("[0-9]{1,9}")) {
                Log.sports("悦动健康🎁红包碎片兑换：礼品数量或状态不满足兑换条件#[" + who + "]");
                return;
            }
            long cost = Long.parseLong(amountText);
            if (cost <= 0 || cost > pool || cost > maxPieces) {
                Log.sports("悦动健康🎁红包碎片兑换：兑换消耗超出可兑碎片或配置上限#[" + who + "]");
                return;
            }
            String campId = exchangePrizeModule.optString("campId", "");
            if (campId.isEmpty() || campId.length() > 128) {
                Log.sports("悦动健康🎁红包碎片兑换：缺少兑换活动ID#[" + who + "]");
                return;
            }
            if (!io.github.stone.sesame.util.LoveRewardSupport.onceToday("健康岛兑换", "exchangePieces")) {
                return;
            }
            JSONObject req = new JSONObject();
            req.put("assetType", "RED_PACKAGE_PIECE");
            req.put("prizeId", selectedId);
            req.put("campId", campId);
            req.put("source", "jkddicon");
            JSONArray args = new JSONArray();
            args.put(req);
            JSONObject resp = new JSONObject(AntSportsRpcCall.doMediumExchangePrize(args.toString()));
            if (MessageUtil.checkSuccess(TAG, resp)) {
                Log.sports("悦动健康🎁红包碎片兑换：兑换接口返回成功，请核对官方奖励记录#[" + who + "]");
            } else {
                Log.sports("悦动健康🎁红包碎片兑换：兑换未成功("
                        + resp.optString("statusCode", resp.optString("error", "")) + ")#[" + who + "]");
            }
        } catch (Throwable th) {
            Log.error(TAG, "exchangeRedPacketPieces err:");
            Log.printStackTrace(TAG, th);
        }
    }

    /**
     * 悦动健康岛信息记录(信息记录): 能量余额/当前岛进度/建筑进度/全岛完成情况, 读不到的字段以空格占位, 仅neverLand开关开启时执行
     */
    private void healthIslandInfo() {
        Integer balance = null;
        String mapName = "";
        String branchId = "";
        String mapId = "";
        boolean newGame = false;
        String mapStatus = "";
        Integer mapEnergyProcess = null;
        Integer mapEnergyFinal = null;
        Integer buildingIndex = null;
        Integer buildingCount = null;
        Integer buildingEnergyProcess = null;
        Integer buildingEnergyFinal = null;
        Integer mapTotal = null;
        Integer mapFinishCount = null;
        Integer mapRewardCount = null;
        // 能量余额: queryUserAccount data.balance
        try {
            JSONObject jo = new JSONObject(AntSportsRpcCall.queryUserAccount());
            if (MessageUtil.checkSuccess(TAG, jo)) {
                JSONObject data = jo.optJSONObject("data");
                if (data != null && data.has("balance")) {
                    balance = Integer.parseInt(data.getString("balance"));
                }
            }
        } catch (Throwable th) {
            Log.error(TAG, "healthIslandInfo 能量查询失败:");
            Log.printStackTrace(TAG, th);
        }
        // 当前岛: queryBaseinfo data.mapName/mapId/branchId/newGame
        try {
            JSONObject jo = new JSONObject(AntSportsRpcCall.queryBaseinfo());
            if (MessageUtil.checkSuccess(TAG, jo)) {
                JSONObject data = jo.optJSONObject("data");
                if (data != null) {
                    mapName = data.optString("mapName", "");
                    branchId = data.optString("branchId", "");
                    mapId = data.optString("mapId", "");
                    newGame = data.optBoolean("newGame", false);
                }
            }
        } catch (Throwable th) {
            Log.error(TAG, "healthIslandInfo 基础信息查询失败:");
            Log.printStackTrace(TAG, th);
        }
        // 当前岛详情: queryMapInfoNew data.mapStatus/mapEnergyProcess/Final/stageInfo/buildingConfigInfos
        if (!branchId.isEmpty() && !mapId.isEmpty()) {
            try {
                JSONObject jo = new JSONObject(AntSportsRpcCall.queryMapInfoNew(branchId, mapId));
                if (MessageUtil.checkSuccess(TAG, jo)) {
                    JSONObject data = jo.optJSONObject("data");
                    if (data != null) {
                        mapStatus = data.optString("mapStatus", "");
                        if (data.has("mapEnergyProcess")) {
                            mapEnergyProcess = data.optInt("mapEnergyProcess");
                        }
                        if (data.has("mapEnergyFinal")) {
                            mapEnergyFinal = data.optInt("mapEnergyFinal");
                        }
                        JSONArray configs = data.optJSONArray("buildingConfigInfos");
                        if (configs != null) {
                            buildingCount = configs.length();
                        }
                        JSONObject stageInfo = data.optJSONObject("stageInfo");
                        if (stageInfo != null) {
                            if (stageInfo.has("buildingIndex")) {
                                buildingIndex = stageInfo.optInt("buildingIndex") + 1;
                            }
                            if (stageInfo.has("buildingEnergyProcess")) {
                                buildingEnergyProcess = stageInfo.optInt("buildingEnergyProcess");
                            }
                            if (stageInfo.has("buildingEnergyFinal")) {
                                buildingEnergyFinal = stageInfo.optInt("buildingEnergyFinal");
                            }
                        }
                    }
                }
            } catch (Throwable th) {
                Log.error(TAG, "healthIslandInfo 岛屿详情查询失败:");
                Log.printStackTrace(TAG, th);
            }
        }
        // 全岛总览: queryMapList data.mapList[], 统计完成数与待领奖数
        try {
            JSONObject jo = new JSONObject(AntSportsRpcCall.queryMapList());
            if (MessageUtil.checkSuccess(TAG, jo)) {
                JSONObject data = jo.optJSONObject("data");
                JSONArray mapList = data == null ? null : data.optJSONArray("mapList");
                if (mapList != null) {
                    mapTotal = mapList.length();
                    int finish = 0;
                    int reward = 0;
                    for (int i = 0; i < mapList.length(); i++) {
                        JSONObject map = mapList.optJSONObject(i);
                        if (map == null) {
                            continue;
                        }
                        String status = map.optString("status", "");
                        if (status.contains("FINISH")) {
                            finish++;
                        }
                        if ("FINISH_NOT_REWARD".equals(status)) {
                            reward++;
                        }
                    }
                    mapFinishCount = finish;
                    mapRewardCount = reward;
                }
            }
        } catch (Throwable th) {
            Log.error(TAG, "healthIslandInfo 地图列表查询失败:");
            Log.printStackTrace(TAG, th);
        }
        String statusText = mapStatus;
        if ("FINISH".equals(mapStatus)) {
            statusText = "已完成";
        } else if ("FINISH_NOT_REWARD".equals(mapStatus)) {
            statusText = "待领奖";
        }
        Log.info("悦动健康🚑️[" + UserIdMap.getShowName(UserIdMap.getCurrentUid()) + "]能量" + Log.n(balance)
                + ";岛屿[" + mapName + "]" + (newGame ? "活动岛" : "") + statusText + "进度" + Log.n(mapEnergyProcess) + "/" + Log.n(mapEnergyFinal)
                + ";建筑第" + Log.n(buildingIndex) + "/" + Log.n(buildingCount) + "栋进度" + Log.n(buildingEnergyProcess) + "/" + Log.n(buildingEnergyFinal)
                + ";全部岛屿" + Log.n(mapTotal) + "完成" + Log.n(mapFinishCount) + "待领奖" + Log.n(mapRewardCount) + ";");
        io.github.stone.sesame.data.DashboardState.putFields("healthEnergy", balance);
    }

    private void queryMapListSwitch() {
        try {
            //获取当前岛名字
            JSONObject jsonResult = new JSONObject(AntSportsRpcCall.queryBaseinfo());
            if (!MessageUtil.checkSuccess(TAG, jsonResult)) {
                return;
            }
            JSONObject thisdata = jsonResult.getJSONObject("data");
            String thismapName = thisdata.optString("mapName");

            //获取岛地图
            JSONObject jsonLandMap = new JSONObject(AntSportsRpcCall.queryMapList());
            if (MessageUtil.checkSuccess("queryMapList", jsonLandMap)) {
                JSONObject data = jsonLandMap.getJSONObject("data");

                JSONArray mapList = data.getJSONArray("mapList");
                boolean needSwitch = false;

                for (int i = 0; i < mapList.length(); i++) {
                    JSONObject map = mapList.getJSONObject(i);
                    String mapName = map.getString("mapName");
                    String status = map.getString("status");

                    if (mapName.equals(thismapName) && status.contains("FINISH")) {
                        needSwitch = true;
                    }
                }
                if (needSwitch) {
                    for (int i = 0; i < mapList.length(); i++) {
                        JSONObject map = mapList.getJSONObject(i);
                        String mapName = map.getString("mapName");
                        String mapId = map.getString("mapId");
                        String status = map.getString("status");
                        String branchId = map.getString("branchId");

                        if (mapName.equals(thismapName)) {
                            continue;
                        }
                        // OFFLINE 岛不可进入,选中会报 MAP_BRANCH_STATUS_WRONG(地图分支状态不对)
                        if (status.contains("FINISH") || "OFFLINE".equals(status)) {
                            continue;
                        }
                        JSONObject jo = new JSONObject(AntSportsRpcCall.mapChooseFree(branchId, mapId));
                        if (MessageUtil.checkSuccess("mapChooseFree", jo)) {
                            Log.sports("悦动健康🚑️切换到[" + mapName + "](" + mapId + ")#[" + UserIdMap.getShowName(UserIdMap.getCurrentUid()) + "]");
                            break;
                        }
                    }
                    queryBaseInfoAndProcess();
                }

            }
        } catch (Exception e) {
            Log.error(TAG, "queryMapListSwitch err:");
            Log.printStackTrace(TAG, e);
        }
    }

    /**
     * 检查权限
     *
     * @return 是否有权限
     */
    private boolean checkAuth() {
        try {
            JSONObject jsonResult = new JSONObject(AntSportsRpcCall.checkAuth());
            if (MessageUtil.checkSuccess("NeverLandAuth", jsonResult)) {
                return jsonResult.getJSONObject("resultObj").optBoolean("authStatus");
            }
        } catch (Exception e) {
            Log.error(TAG, "checkAuth err:");
            Log.printStackTrace(TAG, e);
        }
        return false;
    }

    // 任务状态枚举
    public enum neverlandTaskStatus {
        TODO, FINISHED, EXPIRED, DISABLED
    }

    // 能量策略枚举
    public interface EnergyStrategy {
        int NONE = 0;
        int CONSERVE = 1;
        int MAXIMIZE = 2;
        String[] nickNames = {"不操作", "保守策略", "最大化收益"};
    }

    // 任务选项接口
    public interface NeverLandOption {
    }

    public enum PathCompleteStatus {
        NOT_JOIN, JOIN, NOT_COMPLETED, COMPLETED, INTERRUPT;
    }

    public enum TaskStatus {
        WAIT_COMPLETE, WAIT_RECEIVE, HAS_RECEIVED;
    }


    public interface WalkPathTheme {
        int DA_MEI_ZHONG_GUO = 0;
        int GONG_YI_YI_XIAO_BU = 1;
        int DENG_DING_ZHI_MA_SHAN = 2;
        int WEI_C_DA_TIAO_ZHAN = 3;
        int LONG_NIAN_QI_FU = 4;
        int SHOU_HU_TI_YU_MENG = 5;

        String[] nickNames = {"大美中国", "公益一小步", "登顶芝麻山", "维C大挑战", "龙年祈福", "守护体育梦"};
        String[] walkPathThemeIds = {"M202308082226", "M202401042147", "V202405271625", "202404221422", "WF202312050200", "V202409061650"};
    }

    public interface DonateCharityCoinType {

        int ZERO = 0;
        int ONE = 1;
        int ALL = 2;

        String[] nickNames = {"不捐赠", "捐赠一个项目", "捐赠所有项目"};
    }

    public interface TradeMemberType {

        int NONE = 0;
        int TRADE = 1;
        int NOT_TRADE = 2;

        String[] nickNames = {"不抢购", "抢购已选好友", "抢购未选好友"};
    }

    public interface TrainItemType {

        int NONE = 0;
        int BALLET = 1;
        int SANDBAG = 2;
        int BARBELL = 3;
        int YANGKO = 4;
        int SKATE = 5;
        int MUD = 6;

        String[] nickNames = {"不训练", "跳芭蕾", "打沙包", "举杠铃", "扭秧歌", "玩滑板", "踩泥坑"};
        String[] itemTypes = {"", "ballet", "sandbag", "barbell", "yangko", "skate", "mud"};
    }
}
