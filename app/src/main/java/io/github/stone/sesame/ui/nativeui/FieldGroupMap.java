package io.github.stone.sesame.ui.nativeui;

import java.util.HashMap;
import java.util.Map;

/**
 * 字段分组映射（与旧 web 版 index.html 的 GROUP_MAP / GROUP_ORDER 完全一致）。
 * 值格式为 "一级分组" 或 "一级分组|二级分组"。
 * 原生化时这套映射只存在于网页里，未搬到原生，导致字段页分组与折叠全部丢失，本类补齐。
 */
public final class FieldGroupMap {

    private static final Map<String, String> GROUP = new HashMap<>();
    private static final Map<String, String[]> ORDER = new HashMap<>();

    static {
        GROUP.put("FriendModel|cleanEnable", "森林好友清理");
        GROUP.put("FriendModel|shieldEnable", "森林好友清理");
        GROUP.put("FriendModel|shieldHours", "森林好友清理");
        GROUP.put("FriendModel|weekEnable", "森林好友清理");
        GROUP.put("FriendModel|weekEnergy", "森林好友清理");
        GROUP.put("FriendModel|avgEnable", "森林好友清理");
        GROUP.put("FriendModel|avgEnergy", "森林好友清理");
        GROUP.put("FriendModel|totalEnable", "森林好友清理");
        GROUP.put("FriendModel|totalEnergy", "森林好友清理");
        GROUP.put("FriendModel|whiteList", "森林好友清理");
        GROUP.put("FriendModel|maxPerDay", "森林好友清理");
        GROUP.put("FriendModel|keepMin", "森林好友清理");
        GROUP.put("FriendModel|retryIntervalMin", "森林好友清理");
        GROUP.put("FriendModel|retryCount", "森林好友清理");
        GROUP.put("FriendModel|pendingList", "森林好友清理");
        GROUP.put("FriendModel|manageEnable", "单向好友管理");
        GROUP.put("FriendModel|singleDeletedList", "单向好友管理");
        GROUP.put("FriendModel|deleteSingle", "单向好友管理");
        GROUP.put("FriendModel|addEnable", "自动加好友");
        GROUP.put("FriendModel|addPreview", "自动加好友");
        GROUP.put("FriendModel|addSourceGroup", "自动加好友|加好友来源");
        GROUP.put("FriendModel|addGroupList", "自动加好友|加好友来源");
        GROUP.put("FriendModel|addSourceFish", "自动加好友|加好友来源");
        GROUP.put("FriendModel|addSourcePvp", "自动加好友|加好友来源");
        GROUP.put("FriendModel|addSourcePk", "自动加好友|加好友来源");
        GROUP.put("FriendModel|addSourceOther", "自动加好友|加好友来源");
        GROUP.put("FriendModel|addGreeting", "自动加好友|发送节奏");
        GROUP.put("FriendModel|addStartHour", "自动加好友|发送节奏");
        GROUP.put("FriendModel|addIntervalMax", "自动加好友|发送节奏");
        GROUP.put("FriendModel|addDailyLimit", "自动加好友|发送节奏");
        GROUP.put("FriendModel|addFailPauseMin", "自动加好友|发送节奏");
        GROUP.put("FriendModel|addMaxFailPerDay", "自动加好友|发送节奏");
        GROUP.put("FriendModel|addFilterNoAvatar", "自动加好友|发送节奏");
        GROUP.put("FriendModel|addFilterNotRealName", "自动加好友|发送节奏");
        GROUP.put("FriendModel|addFilterProtected", "自动加好友|发送节奏");
        GROUP.put("FriendModel|addFilterNoGender", "自动加好友|发送节奏");
        GROUP.put("FriendModel|addTargetGender", "自动加好友|发送节奏");
        GROUP.put("FriendModel|addMinForestEnergy", "自动加好友|发送节奏");
        GROUP.put("FriendModel|addContactsTitle", "自动加好友|手机号与通讯录");
        GROUP.put("FriendModel|addSourcePhoneSearch", "自动加好友|手机号与通讯录");
        GROUP.put("FriendModel|addContactsStats", "自动加好友|手机号与通讯录");
        GROUP.put("FriendModel|addSourceContacts", "自动加好友|手机号与通讯录");
        GROUP.put("FriendModel|addContactsSearchOnly", "自动加好友|手机号与通讯录");
        GROUP.put("FriendModel|addContactsCommonOnly", "自动加好友|手机号与通讯录");
        GROUP.put("FriendModel|addContactPrefixEnabled", "自动加好友|手机号与通讯录");
        GROUP.put("FriendModel|addContactPrefix", "自动加好友|手机号与通讯录");
        GROUP.put("FriendModel|addContactsImport", "自动加好友|手机号与通讯录");
        GROUP.put("FriendModel|addContactsGenerate", "自动加好友|手机号与通讯录");
        GROUP.put("FriendModel|addContactsClear", "自动加好友|手机号与通讯录");
        GROUP.put("AntSports|sportsPlayEnable", "体育游乐记");
        GROUP.put("AntSports|sportsPlaySupply", "体育游乐记");
        GROUP.put("AntSports|sportsPlayTasks", "体育游乐记");
        GROUP.put("AntSports|sportsPlayClaim", "体育游乐记");
        GROUP.put("AntSports|sportsPlaySwitchCity", "体育游乐记");
        GROUP.put("AntSports|sportsPlayMaxForward", "体育游乐记");
        GROUP.put("AntSports|sportsPlayMaxTask", "体育游乐记");
        GROUP.put("AntSports|dogEnable", "芝麻粒游乐记");
        GROUP.put("AntSports|dogDoTask", "芝麻粒游乐记");
        GROUP.put("AntSports|dogSwitchCity", "芝麻粒游乐记");
        GROUP.put("AntSports|dogMaxForward", "芝麻粒游乐记");
        GROUP.put("OtherTask|youthPrivilege", "青春特权");
        GROUP.put("OtherTask|youthPrivilegeSignIn", "青春特权");
        GROUP.put("OtherTask|youthPrivilegeTask", "青春特权");
        GROUP.put("OtherTask|youthPrivilegeDraw", "青春特权");
        GROUP.put("OtherTask|dailyCashEnable", "天天赚现金");
        GROUP.put("OtherTask|dailyCashCheckIn", "天天赚现金");
        GROUP.put("OtherTask|dailyCashReceive", "天天赚现金");
        GROUP.put("OtherTask|dailyCashIntervalHours", "天天赚现金");
        GROUP.put("OtherTask|dayDaySaveEnable", "稳当当");
        GROUP.put("OtherTask|dayDaySaveCheckIn", "稳当当");
        GROUP.put("OtherTask|dayDaySaveIntervalHours", "稳当当");
        GROUP.put("OtherTask|animalEnable", "动物竞猜");
        GROUP.put("OtherTask|animalGuess", "动物竞猜");
        GROUP.put("OtherTask|animalGuessBet", "动物竞猜");
        GROUP.put("OtherTask|animalGuessBetLimit", "动物竞猜");
        GROUP.put("OtherTask|animalGuessPick", "动物竞猜");
        GROUP.put("OtherTask|flowerEnable", "种花大作战");
        GROUP.put("OtherTask|flowerAutoTask", "种花大作战");
        GROUP.put("OtherTask|flowerShareEnable", "种花大作战");
        GROUP.put("OtherTask|flowerManualToken", "种花大作战");
        GROUP.put("OtherTask|flowerManualSecret", "种花大作战");
        GROUP.put("OtherTask|flowerAssistListUrl", "种花大作战");
        GROUP.put("OtherTask|flowerAssistPushUrl", "种花大作战");
        GROUP.put("OtherTask|flowerRecordPushUrl", "种花大作战");
        GROUP.put("OtherTask|parcelJourney", "其它任务");
        GROUP.put("OtherTask|haojiaWuyou", "其它任务");
        // 实体红包（P13，love 1.6.9 独立模块并入）
        GROUP.put("OtherTask|intervalHours", "实体红包");
        GROUP.put("OtherTask|inspect", "实体红包");
        GROUP.put("OtherTask|claimCompleted", "实体红包");
        GROUP.put("OtherTask|dailyLottery", "实体红包");
        GROUP.put("OtherTask|coinGame", "实体红包");
        GROUP.put("OtherTask|payAwardTasks", "实体红包");
        GROUP.put("OtherTask|cookGame", "实体红包");
        GROUP.put("OtherTask|manualWhackMole", "手动任务");
        GROUP.put("OtherTask|manualEnergyRain", "手动任务");
        GROUP.put("OtherTask|manualSendBackAnimal", "手动任务");
        GROUP.put("OtherTask|manualFarmGame", "手动任务");
        GROUP.put("OtherTask|localThemeEnable", "本地主题");
        GROUP.put("OtherTask|localThemeName", "本地主题");
        GROUP.put("AntMember|memberSign", "会员任务与积分");
        GROUP.put("AntMember|AntMemberTask", "会员任务与积分");
        GROUP.put("AntMember|AutoAntMemberTaskList", "会员任务与积分");
        GROUP.put("AntMember|AntMemberTaskList", "会员任务与积分");
        // 会员广告任务（C0020）
        GROUP.put("AntMember|AntMemberAdTask", "会员任务与积分");
        GROUP.put("AntMember|AutoAntMemberAdTaskList", "会员任务与积分");
        GROUP.put("AntMember|AntMemberAdTaskList", "会员任务与积分");
        GROUP.put("AntMember|memberPointExchangeBenefit", "会员任务与积分");
        GROUP.put("AntMember|memberPointExchangeBenefitList", "会员任务与积分");
        GROUP.put("AntMember|memberPointExchangeSecKill", "会员任务与积分");
        GROUP.put("AntMember|memberPointExchangeSecKillTimes", "会员任务与积分");
        GROUP.put("AntMember|memberPointExchangeCustom", "会员任务与积分");
        GROUP.put("AntMember|collectSesame", "芝麻粒与进度");
        GROUP.put("AntMember|sesameAlchemyGrainTask", "芝麻粒与进度");
        GROUP.put("AntMember|AutoMemberCreditSesameTaskList", "芝麻粒与进度");
        GROUP.put("AntMember|MemberCreditSesameTaskList", "芝麻粒与进度");
        GROUP.put("AntMember|SesameGrowthBehavior", "芝麻粒与进度");
        GROUP.put("AntMember|sesameAlchemyGoldBeanGame", "炼金与金豆");
        GROUP.put("AntMember|sesameAlchemy", "炼金与金豆");
        GROUP.put("AntMember|sesameAlchemySign", "炼金与金豆");
        GROUP.put("AntMember|sesameAlchemyGoldenBean", "炼金与金豆");
        GROUP.put("AntMember|sesameAlchemyBeanExchange", "炼金与金豆");
        GROUP.put("AntMember|sesameAlchemyBeanLimit", "炼金与金豆");
        GROUP.put("AntMember|sesameAlchemyReserveZml", "炼金与金豆");
        GROUP.put("AntMember|pointTreasureBox", "炼金与金豆");
        // 芝麻树（D13，Love 1.6.6 + 1.6.9）
        GROUP.put("AntMember|sesameTreeTask", "芝麻树");
        GROUP.put("AntMember|sesameTreeAutoClean", "芝麻树");
        // 赚工分（D01，GR 2.1.5）
        GROUP.put("AntMember|zhuanGongFen", "赚工分");
        GROUP.put("AntMember|zhuanGongFenSignIn", "赚工分");
        GROUP.put("AntMember|zhuanGongFenInterval", "赚工分");
        GROUP.put("AntMember|promise", "日常签到");
        GROUP.put("AntMember|promiseList", "日常签到");
        GROUP.put("AntMember|signinCalendar", "日常签到");
        GROUP.put("AntMember|enableGoldTicketTask", "黄金票");
        GROUP.put("AntMember|enableGoldTicketSign", "黄金票");
        GROUP.put("AntMember|enableGoldTicketConsume", "黄金票");
        GROUP.put("AntMember|enableGoldTicketBrowse", "黄金票");
        GROUP.put("AntMember|AutoGoldTicketTaskList", "黄金票");
        GROUP.put("AntMember|GoldTicketTaskList", "黄金票");
        GROUP.put("AntMember|merchantSignIn", "日常签到");
        GROUP.put("AntMember|merchantKMDK", "日常签到");
        GROUP.put("AntMember|KuaiDiFuLiJia", "日常签到");
        GROUP.put("AntMember|enableGameCenter", "日常签到");
        // 网商银行福利金（C0019）
        GROUP.put("AntMember|welfareFund", "网商福利金");
        GROUP.put("AntMember|welfareFundSign", "网商福利金");
        GROUP.put("AntMember|welfareFundTask", "网商福利金");
        GROUP.put("AntMember|AutoWelfareFundTaskList", "网商福利金");
        GROUP.put("AntMember|WelfareFundTaskList", "网商福利金");
        GROUP.put("AntSports|syncStepCount", "步数与行走");
        GROUP.put("AntSports|earliestSyncStepTime", "步数与行走");
        GROUP.put("AntSports|walk", "步数与行走");
        GROUP.put("AntSports|walkThemeList", "步数与行走");
        GROUP.put("AntSports|walkFallbackTheme", "步数与行走");
        GROUP.put("AntSports|walkReviveStep", "步数与行走");
        GROUP.put("AntSports|walkPaceMs", "步数与行走");
        GROUP.put("AntSports|minExchangeCount", "步数与行走");
        GROUP.put("AntSports|latestExchangeTime", "步数与行走");
        GROUP.put("AntSports|sportsTasks", "日常任务与互动");
        GROUP.put("AntSports|AutoAntSportsTaskList", "日常任务与互动");
        GROUP.put("AntSports|AntSportsTaskList", "日常任务与互动");
        GROUP.put("AntSports|receiveCoinAsset", "日常任务与互动");
        GROUP.put("AntSports|tiyubiz", "日常任务与互动");
        GROUP.put("AntSports|club", "日常任务与互动");
        GROUP.put("AntSports|clubTrainItemType", "日常任务与互动");
        GROUP.put("AntSports|clubTradeMemberType", "日常任务与互动");
        GROUP.put("AntSports|clubTradeMemberList", "日常任务与互动");
        GROUP.put("AntSports|neverLand", "健康岛");
        GROUP.put("AntSports|QUERY_SIGN", "健康岛");
        GROUP.put("AntSports|QUERY_TASK_CENTER", "健康岛");
        GROUP.put("AntSports|QUERY_BUBBLE_TASK", "健康岛");
        GROUP.put("AntSports|QUERY_ITEM_LIST", "健康岛");
        GROUP.put("AntSports|WALK_GRID", "健康岛");
        GROUP.put("AntSports|WALK_GRID_MAX", "健康岛");
        GROUP.put("AntSports|WALK_GRID_LIMIT", "健康岛");
        GROUP.put("AntSports|exchangePiecesEnable", "健康岛兑换");
        GROUP.put("AntSports|exchangePiecesScope", "健康岛兑换");
        GROUP.put("AntSports|exchangePiecesPrizeId", "健康岛兑换");
        GROUP.put("AntSports|exchangePiecesAutoPick", "健康岛兑换");
        GROUP.put("AntSports|exchangePiecesMax", "健康岛兑换");
        GROUP.put("AntSports|MapListSwitch", "健康岛");
        GROUP.put("AntSports|awardspecialActivityReceive", "健康岛");
        GROUP.put("AntDodo|dodoTaskList", "物种任务");
        GROUP.put("AntDodo|AutoAntDodoTaskList", "物种任务");
        GROUP.put("AntDodo|AntDodoTaskList", "物种任务");
        GROUP.put("AntDodo|scratchCard", "卡片与道具");
        GROUP.put("AntDodo|useProp", "卡片与道具");
        GROUP.put("AntDodo|usePropList", "卡片与道具");
        GROUP.put("AntDodo|useCollectTimingType", "卡片与道具");
        GROUP.put("AntDodo|useUniversalCardBookStatusType", "卡片与道具");
        GROUP.put("AntDodo|useUniversalCardBookCollectedStatusType", "卡片与道具");
        GROUP.put("AntDodo|useUniversalCardBookCollectedhasCollected", "卡片与道具");
        GROUP.put("AntDodo|useUniversalCardMedalGenerationStatusType", "卡片与道具");
        GROUP.put("AntDodo|useUniversalCardFantasticLevelType", "卡片与道具");
        GROUP.put("AntDodo|bookMedal", "卡片与道具");
        GROUP.put("AntDodo|bookMedalOptions", "卡片与道具");
        GROUP.put("AntDodo|collectToFriendType", "好友互助");
        GROUP.put("AntDodo|collectToFriendList", "好友互助");
        GROUP.put("AntDodo|useMaxExchangeFriendCard", "好友互助");
        GROUP.put("AntDodo|giftToFriend", "好友互助");
        GROUP.put("AntDodo|giftToFriendBookStatusType", "好友互助");
        GROUP.put("AntDodo|giftToFriendBookCollectedStatusType", "好友互助");
        GROUP.put("AntDodo|giftToFriendMedalGenerationStatusType", "好友互助");
        GROUP.put("AntDodo|giftToFriendFantasticLevelType", "好友互助");
        GROUP.put("AntDodo|giftToFriendList", "好友互助");
        // v21180：原「任务与种植」22 项拆为 农场任务(7) / 农场施肥(5) / 种植与活动(10，执行间隔排末尾)
        GROUP.put("AntOrchard|orchardListTask", "农场任务");
        GROUP.put("AntOrchard|AutoAntOrchardTaskList", "农场任务");
        GROUP.put("AntOrchard|AntOrchardTaskList", "农场任务");
        GROUP.put("AntOrchard|orchardExtraTask", "农场任务");
        GROUP.put("AntOrchard|orchardExtraAd", "农场任务");
        GROUP.put("AntOrchard|orchardFertilizerPackAd", "农场任务");
        GROUP.put("AntOrchard|orchardManureTask", "农场任务");
        GROUP.put("AntOrchard|orchardSpreadManure", "农场施肥");
        GROUP.put("AntOrchard|manureStopThreshold", "农场施肥");
        GROUP.put("AntOrchard|useBatchSpread", "农场施肥");
        GROUP.put("AntOrchard|spreadMode", "农场施肥");
        GROUP.put("AntOrchard|orchardSpreadManureSceneList", "农场施肥");
        GROUP.put("AntOrchard|orchardChangeSeed", "种植与活动");
        GROUP.put("AntOrchard|orchardAutoHarvest", "种植与活动");
        GROUP.put("AntOrchard|orchardAutoPlant", "种植与活动");
        // P9/P10：种子来源、支付宝种子勾选、助农行动
        GROUP.put("AntOrchard|orchardAutoPlantSeedSource", "种植与活动");
        GROUP.put("AntOrchard|orchardAutoPlantSeedList", "种植与活动");
        GROUP.put("AntOrchard|orchardAgriSupport", "种植与活动");
        GROUP.put("AntOrchard|orchardRabbitGain", "种植与活动");
        GROUP.put("AntOrchard|orchardTeamIntimacy", "种植与活动");
        GROUP.put("AntOrchard|orchardVisitAward", "种植与活动");
        GROUP.put("AntOrchard|orchardLinkCuisine", "种植与活动");
        GROUP.put("AntOrchard|orchardLimitedTimeChallenge", "种植与活动");
        GROUP.put("AntOrchard|orchardSubplotsTask", "种植与活动");
        GROUP.put("AntOrchard|executeInterval", "种植与活动");
        GROUP.put("AntOrchard|orchardDrawListTask", "抽抽乐与乐园");
        GROUP.put("AntOrchard|AutoAntOrchardDrawTaskList", "抽抽乐与乐园");
        GROUP.put("AntOrchard|AntOrchardDrawTaskList", "抽抽乐与乐园");
        GROUP.put("AntOrchard|assistFriend", "抽抽乐与乐园");
        GROUP.put("AntOrchard|assistFriendList", "抽抽乐与乐园");
        GROUP.put("AntOrchard|drawGameCenterAward", "抽抽乐与乐园");
        GROUP.put("AntOrchard|receiveOrchardGameStay", "抽抽乐与乐园");
        GROUP.put("AntOrchard|goldenBeans", "金豆夺宝");
        GROUP.put("AntOrchard|goldenBeansTask", "金豆夺宝");
        GROUP.put("AntOrchard|AutoGoldenBeansTaskList", "金豆夺宝");
        GROUP.put("AntOrchard|GoldenBeansTaskList", "金豆夺宝");
        GROUP.put("AntOrchard|GoldenBeansGameCenter", "金豆夺宝");
        GROUP.put("AntOrchard|goldenBeansMallExchange", "金豆夺宝");
        GROUP.put("AntOrchard|GoldenBeansMallItemList", "金豆夺宝");
        GROUP.put("AntOrchard|goldenBeanExchangeManure", "金豆夺宝");
        GROUP.put("AntOrchard|goldenBeanDailyManureLimit", "金豆夺宝");
        GROUP.put("AntOrchard|goldenBeanReserveManure", "金豆夺宝");
        GROUP.put("AntStall|openShopType", "摆摊与清理");
        GROUP.put("AntStall|openShopList", "摆摊与清理");
        GROUP.put("AntStall|closeShop", "摆摊与清理");
        GROUP.put("AntStall|closeShopTime", "摆摊与清理");
        GROUP.put("AntStall|pasteTicketType", "摆摊与清理");
        GROUP.put("AntStall|pasteTicketList", "摆摊与清理");
        GROUP.put("AntStall|throwManureType", "摆摊与清理");
        GROUP.put("AntStall|throwManureList", "摆摊与清理");
        GROUP.put("AntStall|manualCollectManure", "摆摊与清理");
        GROUP.put("AntStall|sendBackShop", "互助与邀请");
        GROUP.put("AntStall|sendBackShopTime", "互助与邀请");
        GROUP.put("AntStall|sendBackShopWhiteList", "互助与邀请");
        GROUP.put("AntStall|sendBackShopBlackList", "互助与邀请");
        GROUP.put("AntStall|inviteOpenShopType", "互助与邀请");
        GROUP.put("AntStall|inviteOpenShopList", "互助与邀请");
        GROUP.put("AntStall|inviteRegister", "互助与邀请");
        GROUP.put("AntStall|inviteRegisterList", "互助与邀请");
        GROUP.put("AntStall|assistFriend", "互助与邀请");
        GROUP.put("AntStall|assistFriendList", "互助与邀请");
        GROUP.put("AntStall|taskList", "任务与建设");
        GROUP.put("AntStall|AutoAntStallTaskList", "任务与建设");
        GROUP.put("AntStall|AntStallTaskList", "任务与建设");
        GROUP.put("AntStall|doTaskOnce", "任务与建设");
        GROUP.put("AntStall|donate", "任务与建设");
        GROUP.put("AntStall|nextVillage", "任务与建设");
        GROUP.put("AntFarm|earliestMakeSnackTime", "厨房做菜");
        GROUP.put("AntForestV2|collectEnergy", "能量收取|收能量");
        // P11-B：多线程收能量
        GROUP.put("AntForestV2|multiThreadCollect", "能量收取|收能量");
        GROUP.put("AntForestV2|multiThreadCount", "能量收取|收能量");
        GROUP.put("AntForestV2|findEnergy", "能量收取|收能量");
        GROUP.put("AntForestV2|dontCollectList", "能量收取|收能量");
        GROUP.put("AntForestV2|batchRobEnergy", "能量收取|收能量");
        GROUP.put("AntForestV2|collectWateringBubble", "能量收取|收能量");
        GROUP.put("AntForestV2|expiredEnergy", "能量收取|收能量");
        GROUP.put("AntForestV2|collectRobExpandEnergy", "能量收取|收能量");
        GROUP.put("AntForestV2|CollectBombEnergyLimit", "能量收取|收能量");
        GROUP.put("AntForestV2|CollectSelfEnergyType", "能量收取|收能量");
        GROUP.put("AntForestV2|CollectSelfEnergyThreshold", "能量收取|收能量");
        GROUP.put("AntForestV2|energyRain", "能量收取|收能量");
        GROUP.put("AntForestV2|giveEnergyRainList", "能量收取|收能量");
        GROUP.put("AntForestV2|useEnergyRainLimit", "能量收取|收能量");
        GROUP.put("AntForestV2|drawGameCenterAward", "能量收取|额外玩法");
        GROUP.put("AntForestV2|autoClaimLeyuanGameAward", "能量收取|额外玩法");
        GROUP.put("AntForestV2|ecoLife", "能量收取|额外玩法");
        GROUP.put("AntForestV2|ecoLifeOptions", "能量收取|额外玩法");
        GROUP.put("AntForestV2|ForestHunt", "能量收取|额外玩法");
        GROUP.put("AntForestV2|AutoAntForestHuntTaskList", "能量收取|额外玩法");
        GROUP.put("AntForestV2|AntForestHuntTaskList", "能量收取|额外玩法");
        GROUP.put("AntForestV2|ForestHuntDraw", "能量收取|额外玩法");
        GROUP.put("AntForestV2|pkEnergy", "能量收取|额外玩法");
        GROUP.put("AntForestV2|energyPvp", "能量收取|额外玩法");
        GROUP.put("AntForestV2|pvpQuizMode", "能量收取|额外玩法");
        GROUP.put("AntForestV2|waterFriendType", "好友互动|好友浇水");
        GROUP.put("AntForestV2|waterFriendList", "好友互动|好友浇水");
        GROUP.put("AntForestV2|waterFriendEnergySendChat", "好友互动|好友浇水");
        GROUP.put("AntForestV2|waterFriendEnergyFirst", "好友互动|好友浇水");
        GROUP.put("AntForestV2|doubleWaterFriendEnergy", "好友互动|好友浇水");
        GROUP.put("AntForestV2|wateredFriendList", "好友互动|好友浇水");
        GROUP.put("AntForestV2|partnerteamWater", "好友互动|合种浇水");
        GROUP.put("AntForestV2|partnerteamWaterNum", "好友互动|合种浇水");
        GROUP.put("AntForestV2|partnerteamWaterMax", "好友互动|合种浇水");
        GROUP.put("AntForestV2|loveteamWater", "好友互动|合种浇水");
        GROUP.put("AntForestV2|loveteamWaterNum", "好友互动|合种浇水");
        GROUP.put("AntForestV2|whoYouWantToGiveTo", "好友互动|其他互动");
        GROUP.put("AntForestV2|returnWater", "好友互动|其他互动");
        GROUP.put("AntForestV2|returnWater10", "好友互动|其他互动");
        GROUP.put("AntForestV2|returnWater18", "好友互动|其他互动");
        GROUP.put("AntForestV2|returnWater33", "好友互动|其他互动");
        GROUP.put("AntForestV2|helpFriendCollectType", "好友互动|其他互动");
        GROUP.put("AntForestV2|helpFriendCollectList", "好友互动|其他互动");
        GROUP.put("AntForestV2|helpFriendCollectListLimit", "好友互动|其他互动");
        GROUP.put("AntForestV2|whackModeName", "好友互动|其他互动");
        GROUP.put("AntForestV2|whackModeGames", "好友互动|其他互动");
        GROUP.put("AntForestV2|whackModeCount", "好友互动|其他互动");
        GROUP.put("AntForestV2|earliestwhackMoleTime", "好友互动|其他互动");
        GROUP.put("AntForestV2|userPatrol", "保护地巡护");
        GROUP.put("AntForestV2|combineAnimalPiece", "保护地巡护");
        GROUP.put("AntForestV2|consumeAnimalPropType", "保护地巡护");
        GROUP.put("AntForestV2|monopolyDispatchPriority", "保护地巡护");
        GROUP.put("AntForestV2|monopolyContinuousDispatch", "保护地巡护");
        GROUP.put("AntForestV2|monopolyMaxEnergyDispatch", "保护地巡护");
        GROUP.put("AntForestV2|monopolyPatrol", "保护地巡护");
        GROUP.put("AntForestV2|monopolyAnimalEnergy", "保护地巡护");
        GROUP.put("AntForestV2|monopolyTasks", "保护地巡护");
        GROUP.put("AntForestV2|newMonopolyExchangeTree", "保护地巡护");
        GROUP.put("AntForestV2|preNewMonopolyExchangeTree", "保护地巡护");
        GROUP.put("AntForestV2|switchNewMonopolyMap", "保护地巡护");
        GROUP.put("AntForestV2|AutoMonopolyTaskList", "保护地巡护");
        GROUP.put("AntForestV2|MonopolyTaskList", "保护地巡护");
        GROUP.put("AntForestV2|continuousUseDoubleClick", "卡券使用");
        GROUP.put("AntForestV2|continuousUseStealthCard", "卡券使用");
        GROUP.put("AntForestV2|continuousUseShieldHour", "卡券使用");
        GROUP.put("AntForestV2|smartUseRobExpandCard", "卡券使用");
        GROUP.put("AntForestV2|robExpandCardPlanMode", "卡券使用");
        GROUP.put("AntForestV2|robExpandCardMaxRouteDays", "卡券使用");
        GROUP.put("AntForestV2|robExpandCardLimits", "卡券使用");
        GROUP.put("AntForestV2|vitalityExchangeBenefit", "活力兑换");
        GROUP.put("AntForestV2|vitality_ExchangeBenefitList", "活力兑换");
        GROUP.put("AntForestV2|vitalitySecKill", "活力兑换");
        GROUP.put("AntForestV2|vitality_SecKillList", "活力兑换");
        GROUP.put("AntForestV2|AutoAntForestVitalityTaskList", "活力兑换");
        GROUP.put("AntForestV2|AntForestVitalityTaskList", "活力兑换");
        GROUP.put("AntForestV2|collectProp", "其它功能");
        GROUP.put("AntForestV2|receiveForestTaskAward", "其它功能");
        GROUP.put("AntForestV2|collectGiftBox", "其它功能");
        GROUP.put("AntForestV2|medicalHealth", "其它功能");
        GROUP.put("AntForestV2|greenLife", "其它功能");
        GROUP.put("AntForestV2|greenRent", "其它功能");
        GROUP.put("AntForestV2|readForest", "其它功能");
        GROUP.put("AntForestV2|marketBrowseTask", "其它功能");
        GROUP.put("AntForestV2|youthPrivilege", "其它功能");
        GROUP.put("AntForestV2|fetchEnergyDynamic", "其它功能");
        GROUP.put("AntForestV2|dress", "其它功能");
        GROUP.put("AntForestV2|dressDetailList", "其它功能");
        GROUP.put("AntForestV2|dressDetailListClear", "其它功能");
        GROUP.put("AntForestV2|forestProbeEnabled", "运行参数");
        GROUP.put("AntForestV2|forestProbeIntervalHours", "运行参数");
        GROUP.put("AntForestV2|queryInterval", "运行参数");
        GROUP.put("AntForestV2|collectInterval", "运行参数");
        GROUP.put("AntForestV2|doubleCollectInterval", "运行参数");
        GROUP.put("AntForestV2|balanceNetworkDelay", "运行参数");
        GROUP.put("AntForestV2|advanceTime", "运行参数");
        GROUP.put("AntForestV2|tryCount", "运行参数");
        GROUP.put("AntForestV2|retryInterval", "运行参数");
        GROUP.put("AntFarm|receiveFarmTaskAward", "常用分组");
        GROUP.put("AntFarm|farmFoodFullCustomEnabled", "常用分组");
        GROUP.put("AntFarm|farmFoodFullMargin", "常用分组");
        GROUP.put("AntFarm|AutoAntFarmDoFarmTaskList", "常用分组");
        GROUP.put("AntFarm|AntFarmDoFarmTaskList", "常用分组");
        GROUP.put("AntFarm|donationType", "常用分组");
        GROUP.put("AntFarm|donationAmount", "常用分组");
        GROUP.put("AntFarm|competition", "常用分组");
        GROUP.put("AntFarm|competitionStarNum", "常用分组");
        GROUP.put("AntFarm|competitionDailyLimit", "常用分组");
        GROUP.put("AntFarm|competitionLeadEggs", "常用分组");
        GROUP.put("AntFarm|competitionStealMinutes", "常用分组");
        GROUP.put("AntFarm|stealRankMinutes", "常用分组");
        GROUP.put("AntFarm|family", "常用分组");
        GROUP.put("AntFarm|familyOptions", "常用分组");
        GROUP.put("AntFarm|notInviteList", "常用分组");
        GROUP.put("AntFarm|enableSleep", "常用分组");
        GROUP.put("AntFarm|sleepTime", "常用分组");
        GROUP.put("AntFarm|sleepMinutes", "常用分组");
        GROUP.put("AntFarm|useBigEaterTool", "道具相关");
        GROUP.put("AntFarm|useAccelerateTool", "道具相关");
        GROUP.put("AntFarm|useAccelerateToolOptions", "道具相关");
        GROUP.put("AntFarm|useSpecialFood", "道具相关");
        GROUP.put("AntFarm|useSpecialFoodCountLimit", "道具相关");
        GROUP.put("AntFarm|useNewEggTool", "道具相关");
        GROUP.put("AntFarm|harvestProduce", "道具相关");
        GROUP.put("AntFarm|receiveFarmToolReward", "道具相关");
        GROUP.put("AntFarm|recallAnimalType", "小鸡动作");
        GROUP.put("AntFarm|feedAnimal", "小鸡动作");
        GROUP.put("AntFarm|feedFriendAnimal", "小鸡动作");
        GROUP.put("AntFarm|feedFriendAnimalList", "小鸡动作");
        GROUP.put("AntFarm|hireAnimalType", "小鸡动作");
        GROUP.put("AntFarm|hireAnimalList", "小鸡动作");
        GROUP.put("AntFarm|hireNpcList", "小鸡动作");
        GROUP.put("AntFarm|sendBackAnimalType", "小鸡动作");
        GROUP.put("AntFarm|sendBackAnimalWay", "小鸡动作");
        GROUP.put("AntFarm|sendFriendList", "小鸡动作");
        GROUP.put("AntFarm|notifyFriendType", "小鸡动作");
        GROUP.put("AntFarm|notifyFriendList", "小鸡动作");
        GROUP.put("AntFarm|kitchen", "厨房做菜");
        GROUP.put("AntFarm|autoChickenChefCook", "厨房做菜");
        GROUP.put("AntFarm|chickenChefCookStrategy", "厨房做菜");
        GROUP.put("AntFarm|chickenChef", "厨房做菜");
        GROUP.put("AntFarm|AntFarmChickenChefTaskList", "厨房做菜");
        GROUP.put("AntFarm|AutoAntFarmChickenChefTaskList", "厨房做菜");
        GROUP.put("AntFarm|giftAiKitchenIngredientFriendList", "厨房做菜");
        GROUP.put("AntFarm|giftAiKitchenIngredientOrder", "厨房做菜");
        GROUP.put("AntFarm|makeSnackReserveFood", "厨房做菜");
        GROUP.put("AntFarm|rewardFriend", "小鸡互动");
        GROUP.put("AntFarm|acceptGift", "小鸡互动");
        GROUP.put("AntFarm|visitFriendList", "小鸡互动");
        GROUP.put("AntFarm|gameCenterBuyMallItem", "抽抽乐园");
        GROUP.put("AntFarm|gameCenterBuyMallItemList", "抽抽乐园");
        GROUP.put("AntFarm|drawGameCenterAward", "抽抽乐园");
        GROUP.put("AntFarm|recordFarmGame", "抽抽乐园");
        GROUP.put("AntFarm|farmGameTime", "抽抽乐园");
        GROUP.put("AntFarm|drawMachine", "抽抽乐园");
        GROUP.put("AntFarm|AutoAntFarmDrawMachineTaskList", "抽抽乐园");
        GROUP.put("AntFarm|AntFarmDrawMachineTaskList", "抽抽乐园");
        GROUP.put("AntFarm|IPexchangeBenefit", "抽抽乐园");
        GROUP.put("AntFarm|ornamentsDressUp", "抽抽乐园");
        GROUP.put("AntFarm|ornamentsDressUpDays", "抽抽乐园");
        GROUP.put("AntFarm|ornamentsDressUpList", "抽抽乐园");
        GROUP.put("AntFarm|chickenDiary", "抽抽乐园");

        ORDER.put("AntMember", new String[]{"会员任务与积分", "芝麻粒与进度", "芝麻树", "赚工分", "炼金与金豆", "日常签到", "网商福利金", "黄金票"});
        ORDER.put("AntSports", new String[]{"步数与行走", "日常任务与互动", "健康岛", "健康岛兑换", "体育游乐记", "芝麻粒游乐记"});
        ORDER.put("OtherTask", new String[]{"青春特权", "手动任务", "天天赚现金", "稳当当", "动物竞猜", "种花大作战", "其它任务", "实体红包", "本地主题"});
        ORDER.put("AntDodo", new String[]{"物种任务", "卡片与道具", "好友互助"});
        ORDER.put("AntOrchard", new String[]{"农场任务", "农场施肥", "种植与活动", "抽抽乐与乐园", "金豆夺宝"});
        ORDER.put("AntStall", new String[]{"摆摊与清理", "互助与邀请", "任务与建设"});
        ORDER.put("FriendModel", new String[]{"森林好友清理", "单向好友管理", "自动加好友"});
        ORDER.put("AntForestV2", new String[]{"能量收取", "好友互动", "保护地巡护", "卡券使用", "活力兑换", "其它功能", "运行参数"});
        ORDER.put("AntFarm", new String[]{"常用分组", "道具相关", "小鸡动作", "厨房做菜", "小鸡互动", "抽抽乐园"});
    }

    /**
     * 组内相对位置规则（覆盖模型字段的声明顺序）：
     * key = 模块|字段，value = {锚点字段, "before" / "after"}。
     * 仅用于调整组内显示顺序，不改字段定义顺序；未登记的字段维持原顺序。
     */
    private static final Map<String, String[]> POSITION = new HashMap<>();

    static {
        // 森林 → 其它功能：绿植浏览放「无纸阅读」后面；获取能量动态放「装扮保护|开启」前面
        POSITION.put("AntForestV2|marketBrowseTask", new String[]{"readForest", "after"});
        POSITION.put("AntForestV2|fetchEnergyDynamic", new String[]{"dress", "before"});
        // 农场 → 种植与活动：执行间隔(毫秒)声明在最前，显示时挪到该组末尾（v21180）
        POSITION.put("AntOrchard|executeInterval", new String[]{"orchardSubplotsTask", "after"});
    }

    /** 查询字段的组内位置规则：{锚点字段, before/after}；无则 null。 */
    public static String[] positionOf(String modelCode, String fieldCode) {
        if (modelCode == null || fieldCode == null) {
            return null;
        }
        return POSITION.get(modelCode + "|" + fieldCode);
    }

    private FieldGroupMap() {
    }

    /** 返回 "一级" 或 "一级|二级"，没有分组时返回 null。 */
    public static String groupOf(String modelCode, String fieldCode) {
        if (modelCode == null || fieldCode == null) {
            return null;
        }
        return GROUP.get(modelCode + "|" + fieldCode);
    }

    /** 该模块的分组展示顺序（未列出的分组排在最后）。 */
    public static String[] orderOf(String modelCode) {
        if (modelCode == null) {
            return new String[0];
        }
        String[] seq = ORDER.get(modelCode);
        return seq == null ? new String[0] : seq;
    }

    public static int rank(String[] seq, String groupName) {
        for (int i = 0; i < seq.length; i++) {
            if (seq[i].equals(groupName)) {
                return i;
            }
        }
        return 900;
    }
}
