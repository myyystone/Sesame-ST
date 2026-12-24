package io.github.stone.sesame.model.task.friend;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import io.github.stone.sesame.data.ConfigV2;
import io.github.stone.sesame.data.ModelFields;
import io.github.stone.sesame.data.ModelGroup;
import io.github.stone.sesame.data.modelFieldExt.BooleanModelField;
import io.github.stone.sesame.data.modelFieldExt.EmptyModelField;
import io.github.stone.sesame.data.modelFieldExt.IntegerModelField;
import io.github.stone.sesame.data.modelFieldExt.SelectModelField;
import io.github.stone.sesame.data.modelFieldExt.SelectOneModelField;
import io.github.stone.sesame.data.modelFieldExt.StringModelField;
import io.github.stone.sesame.data.modelFieldExt.TextModelField;
import io.github.stone.sesame.data.task.ModelTask;
import io.github.stone.sesame.entity.AlipayUser;
import io.github.stone.sesame.entity.UserEntity;
import io.github.stone.sesame.hook.ApplicationHook;
import io.github.stone.sesame.util.FileUtil;
import io.github.stone.sesame.util.Log;
import io.github.stone.sesame.util.Status;
import io.github.stone.sesame.util.StringUtil;
import io.github.stone.sesame.util.TimeUtil;
import io.github.stone.sesame.util.idMap.UserIdMap;

/**
 * 好友（自芝麻粒-Lovesky 1.5.38 移植，2026-12-07 由三个模型合并为一个）。
 *
 * <p>一个模型、三块功能（配置页按分组显示）：
 * <ol>
 *   <li>森林好友清理：扫描候选 → 写待删除名单 → 删除勾选的人</li>
 *   <li>单向好友管理：勾选"对方已删你"的好友 → 删除（每日一次，删前复核）</li>
 *   <li>自动加好友：PK榜/1v1/AI摸鱼 抓候选 → 发好友申请（默认仅预演）</li>
 * </ol>
 *
 * <p>合并的好处：整个好友页只有一个模型，分组用字段分组实现，
 * 开关/独立跟随即点即生效，与森林、庄园一致。
 */
public class FriendModel extends ModelTask {

    private static final String TAG = FriendModel.class.getSimpleName();

    /** 单向好友管理每日只跑一次的标记 */
    private static final String FLAG_DAILY = "FriendManage::dailyDone";
    /** 两次删除之间的随机等待区间（毫秒） */
    private static final int SLEEP_MIN = 800;
    private static final int SLEEP_MAX = 1500;
    private static final String CANDIDATES_FILE = "friendAddCandidates.json";

    // 森林好友清理
    private BooleanModelField cleanEnable;
    private BooleanModelField shieldEnable;
    private IntegerModelField shieldHours;
    private BooleanModelField weekEnable;
    private IntegerModelField weekEnergy;
    private BooleanModelField avgEnable;
    private IntegerModelField avgEnergy;
    private BooleanModelField totalEnable;
    private IntegerModelField totalEnergy;
    private SelectModelField whiteList;
    private IntegerModelField maxPerDay;
    private IntegerModelField keepMin;
    private IntegerModelField retryIntervalMin;
    private IntegerModelField retryCount;
    private SelectModelField pendingList;
    // 单向好友管理
    private BooleanModelField manageEnable;
    private SelectModelField singleDeletedList;
    private BooleanModelField deleteSingle;
    // 自动加好友（v20881 按 love 1.5.39 对齐）
    private BooleanModelField addEnable;
    private BooleanModelField addPreview;
    private BooleanModelField addSourceGroup;
    private SelectModelField addGroupList;
    private BooleanModelField addSourceFish;
    private BooleanModelField addSourcePvp;
    private BooleanModelField addSourcePk;
    private BooleanModelField addSourceOther;
    private StringModelField addGreeting;
    private IntegerModelField addStartHour;
    private IntegerModelField addIntervalMax;
    private IntegerModelField addDailyLimit;
    private IntegerModelField addFailPauseMin;
    private IntegerModelField addMaxFailPerDay;
    private BooleanModelField addFilterNoAvatar;
    private BooleanModelField addFilterNotRealName;
    private BooleanModelField addFilterProtected;
    private BooleanModelField addFilterNoGender;
    private SelectOneModelField addTargetGender;
    private IntegerModelField addMinForestEnergy;
    private BooleanModelField addSourcePhoneSearch;
    private BooleanModelField addSourceContacts;
    private BooleanModelField addContactsSearchOnly;
    private BooleanModelField addContactsCommonOnly;
    private BooleanModelField addContactPrefixEnabled;
    private StringModelField addContactPrefix;

    @Override
    public String getName() {
        return "好友";
    }

    @Override
    public ModelGroup getGroup() {
        return ModelGroup.FRIEND;
    }

    @Override
    public ModelFields getFields() {
        ModelFields modelFields = new ModelFields();

        // ---------- 森林好友清理 ----------
        cleanEnable = new BooleanModelField("cleanEnable", "开启森林好友清理", false);
        modelFields.addField(cleanEnable);
        shieldEnable = new BooleanModelField("shieldEnable", "保护罩剩余超时", false);
        modelFields.addField(shieldEnable);
        shieldHours = new IntegerModelField("shieldHours", "保护罩剩余超过(小时)", 24, 1, 168);
        shieldHours.setParentCode("shieldEnable");
        modelFields.addField(shieldHours);

        weekEnable = new BooleanModelField("weekEnable", "周偷取过低", false);
        modelFields.addField(weekEnable);
        weekEnergy = new IntegerModelField("weekEnergy", "周偷取少于(g)", 10, 0, 100000);
        weekEnergy.setParentCode("weekEnable");
        modelFields.addField(weekEnergy);

        avgEnable = new BooleanModelField("avgEnable", "日均收取过低", false);
        modelFields.addField(avgEnable);
        avgEnergy = new IntegerModelField("avgEnergy", "日均收取少于(g)", 5, 0, 10000);
        avgEnergy.setParentCode("avgEnable");
        modelFields.addField(avgEnergy);

        totalEnable = new BooleanModelField("totalEnable", "好友总能量过低", false);
        modelFields.addField(totalEnable);
        totalEnergy = new IntegerModelField("totalEnergy", "好友总能量少于(g)", 1000, 0, 10000000);
        totalEnergy.setParentCode("totalEnable");
        modelFields.addField(totalEnergy);

        whiteList = new SelectModelField("whiteList", "白名单", new LinkedHashSet<>(),
                () -> AlipayUser.getList());
        modelFields.addField(whiteList);

        maxPerDay = new IntegerModelField("maxPerDay", "每日最多删除(0不限)", 100, 0, 1000);
        modelFields.addField(maxPerDay);
        keepMin = new IntegerModelField("keepMin", "至少保留好友数", 20, 0, 10000);
        modelFields.addField(keepMin);
        retryIntervalMin = new IntegerModelField("retryIntervalMin", "删除失败重试间隔(分钟)", 2, 1, 30);
        modelFields.addField(retryIntervalMin);
        retryCount = new IntegerModelField("retryCount", "删除失败最多重试(次)", 3, 1, 10);
        modelFields.addField(retryCount);

        pendingList = new SelectModelField("pendingList", "待删除名单（勾选后才会删）", new LinkedHashSet<>(),
                () -> FriendCleanup.getPendingList(UserIdMap.getCurrentUid()));
        modelFields.addField(pendingList);

        // ---------- 单向好友管理 ----------
        manageEnable = new BooleanModelField("manageEnable", "开启单向好友管理", false);
        modelFields.addField(manageEnable);
        singleDeletedList = new SelectModelField("singleDeletedList", "单向好友（对方已删你）", new LinkedHashSet<>(),
                () -> AlipayUser.getList(user -> {
                    Integer friendStatus = user.getFriendStatus();
                    return friendStatus != null && friendStatus != 1;
                }));
        modelFields.addField(singleDeletedList);
        deleteSingle = new BooleanModelField("deleteSingle", "删除选中的单向好友", false);
        modelFields.addField(deleteSingle);

        // ---------- 自动加好友（v20881 按 love 1.5.39 对齐） ----------
        addEnable = new BooleanModelField("addEnable", "开启自动加好友", false);
        modelFields.addField(addEnable);
        addPreview = new BooleanModelField("addPreview", "仅预演(不发送申请)", true);
        modelFields.addField(addPreview);

        // —— 来源 ——
        addSourceGroup = new BooleanModelField("addSourceGroup", "来源：群好友(需先刷新群列表)", false);
        modelFields.addField(addSourceGroup);
        addGroupList = new SelectModelField("addGroupList", "群好友 | 选择允许加人的群",
                new LinkedHashSet<>(), () -> {
            java.util.List<io.github.stone.sesame.entity.IdAndName> list = new ArrayList<>();
            for (FriendGroupRpcCall.Group g : FriendGroupRpcCall.listGroups()) {
                list.add(new io.github.stone.sesame.entity.SimpleOption(g.groupId,
                        g.groupName + "(" + g.memberCount + ")"));
            }
            return list;
        });
        modelFields.addField(addGroupList);
        addSourceFish = new BooleanModelField("addSourceFish", "来源：AI摸鱼", true);
        modelFields.addField(addSourceFish);
        addSourcePvp = new BooleanModelField("addSourcePvp", "来源：1v1", true);
        modelFields.addField(addSourcePvp);
        addSourcePk = new BooleanModelField("addSourcePk", "来源：PK榜", true);
        modelFields.addField(addSourcePk);
        addSourceOther = new BooleanModelField("addSourceOther", "来源：其他功能好友", true);
        modelFields.addField(addSourceOther);

        // —— 打招呼 ——
        addGreeting = new StringModelField("addGreeting", "加好友打招呼文案", "你好呀，一起加油种树吧");
        modelFields.addField(addGreeting);

        // —— 频率控制 ——
        addStartHour = new IntegerModelField("addStartHour", "每天从几点开始加(0=不限制)", 0, 0, 23);
        modelFields.addField(addStartHour);
        addIntervalMax = new IntegerModelField("addIntervalMax", "加好友固定间隔(分钟，0=连续加)", 10, 0, 1440);
        modelFields.addField(addIntervalMax);
        addDailyLimit = new IntegerModelField("addDailyLimit", "每天最多尝试(人)", 40, 1, 200);
        modelFields.addField(addDailyLimit);
        addFailPauseMin = new IntegerModelField("addFailPauseMin", "失败后暂停(分钟)", 2, 1, 10);
        modelFields.addField(addFailPauseMin);
        addMaxFailPerDay = new IntegerModelField("addMaxFailPerDay", "当日失败达到(次)停止", 5, 1, 10);
        modelFields.addField(addMaxFailPerDay);

        // —— 发送前条件 ——
        addFilterNoAvatar = new BooleanModelField("addFilterNoAvatar", "不加无头像的好友", true);
        modelFields.addField(addFilterNoAvatar);
        addFilterNotRealName = new BooleanModelField("addFilterNotRealName", "不加未实名认证的好友(群好友不判定)", false);
        modelFields.addField(addFilterNotRealName);
        addFilterProtected = new BooleanModelField("addFilterProtected", "不加森林有保护罩的好友", false);
        modelFields.addField(addFilterProtected);
        addFilterNoGender = new BooleanModelField("addFilterNoGender", "不加性别未公开的好友", false);
        modelFields.addField(addFilterNoGender);
        addTargetGender = new SelectOneModelField("addTargetGender", "只加指定性别", "0", () -> {
            java.util.List<io.github.stone.sesame.entity.IdAndName> list = new ArrayList<>();
            list.add(new io.github.stone.sesame.entity.SimpleOption("0", "不限"));
            list.add(new io.github.stone.sesame.entity.SimpleOption("1", "男"));
            list.add(new io.github.stone.sesame.entity.SimpleOption("2", "女"));
            return list;
        });
        modelFields.addField(addTargetGender);
        addMinForestEnergy = new IntegerModelField("addMinForestEnergy", "对方森林总能量低于(克)不加(0=不限)", 0, 0, 200000);
        modelFields.addField(addMinForestEnergy);

        // —— 手机号 / 通讯录补充 ——
        modelFields.addField(new TextModelField.ReadOnlyTextModelField(
                "addContactsTitle", "———— 手机号 / 通讯录补充 ————", "只用手机号去搜人，补前面好友池的缺口"));
        addSourcePhoneSearch = new BooleanModelField("addSourcePhoneSearch", "手机号搜索 | 指定号码", false);
        modelFields.addField(addSourcePhoneSearch);
        modelFields.addField(new TextModelField.ReadOnlyTextModelField(
                "addContactsStats", "通讯录当前状态", FriendAddRunner.contactsSummary()));
        addSourceContacts = new BooleanModelField("addSourceContacts", "通讯录好友（手机号搜人）", false);
        modelFields.addField(addSourceContacts);
        addContactsSearchOnly = new BooleanModelField("addContactsSearchOnly", "只搜索不加好友", false);
        modelFields.addField(addContactsSearchOnly);
        addContactsCommonOnly = new BooleanModelField("addContactsCommonOnly", "只加常用账号", false);
        modelFields.addField(addContactsCommonOnly);
        addContactPrefixEnabled = new BooleanModelField("addContactPrefixEnabled", "使用手机号码前缀生成的号码", false);
        modelFields.addField(addContactPrefixEnabled);
        addContactPrefix = new StringModelField("addContactPrefix", "手机号码前缀(前 8 位)", "13980853");
        modelFields.addField(addContactPrefix);
        modelFields.addField(new EmptyModelField("addContactsImport", "导入通讯录（TXT，一行一个手机号）",
                () -> Log.friend(FriendAddRunner.importContacts()), true));
        modelFields.addField(new EmptyModelField("addContactsGenerate", "开始生成通讯录（前缀 + 000~999）",
                () -> Log.friend(FriendAddRunner.generateContacts(addContactPrefix.getValue())), true));
        modelFields.addField(new EmptyModelField("addContactsClear", "清空通讯录（备用池保留）",
                () -> Log.friend(FriendAddRunner.clearContacts())));
        return modelFields;
    }

    @Override
    public Boolean check() {
        return !StringUtil.isEmpty(UserIdMap.getCurrentUid());
    }

    @Override
    public void run() {
        String userId = UserIdMap.getCurrentUid();
        try {
            if (StringUtil.isEmpty(userId)) {
                Log.friend("好友⏭当前账号未识别，跳过");
                return;
            }
            // 1) 森林好友清理（总开关打开就执行，与单向好友管理/自动加好友一致）
            if (Boolean.TRUE.equals(cleanEnable.getValue())) {
                runCleanup(userId);
            }
            // 2) 单向好友管理
            if (Boolean.TRUE.equals(manageEnable.getValue())) {
                runManage(userId);
            }
            // 3) 自动加好友
            if (Boolean.TRUE.equals(addEnable.getValue())) {
                runAdd(userId);
            }
        } catch (Throwable t) {
            Log.error(TAG, "friend run err:");
            Log.printStackTrace(TAG, t);
        }
    }

    // ==================== 森林好友清理 ====================

    private void runCleanup(String userId) {
        String who = "[" + FriendCleanup.accountName(userId) + "]";
        FriendCleanup.Options options = buildOptions(false);
        boolean force = io.github.stone.sesame.data.task.ModelTask.isCurrentRunForced();

        deleteSelected(userId, options);

        if (pendingList.getValue() != null) {
            FriendCleanup.saveSelected(userId, new LinkedHashSet<>(pendingList.getValue()));
        }
        if (force || !FriendCleanup.scannedToday(userId, false)) {
            FriendCleanup.scan(userId, options);
        } else {
            Log.friend(who + "好友清理⏭今日已扫描，本次不重复扫描；要立即重扫请点「强制执行」");
        }

        pendingList.setValue(new LinkedHashSet<>(FriendCleanup.readSelected(userId)));
        ConfigV2.save(userId, true);
    }

    /** 删除名单里勾选的人；受"至少保留好友数/每日最多删除"兜底 */
    private void deleteSelected(String userId, FriendCleanup.Options options) {
        String who = "[" + FriendCleanup.accountName(userId) + "]";
        Set<String> selected = new LinkedHashSet<>(pendingList.getValue() == null
                ? new LinkedHashSet<>() : pendingList.getValue());
        if (selected.isEmpty()) {
            Log.friend(who + "好友清理⏭名单里没有勾选任何人，跳过删除");
            return;
        }
        UserIdMap.load(userId);
        Map<String, UserEntity> userMap = UserIdMap.getUserMap();
        List<String> targets = new ArrayList<>();
        int friendCount = 0;
        if (userMap != null) {
            for (Map.Entry<String, UserEntity> entry : userMap.entrySet()) {
                UserEntity user = entry.getValue();
                if (user == null || user.getFriendStatus() == null || user.getFriendStatus() != 1) {
                    continue;
                }
                friendCount++;
                if (selected.contains(entry.getKey())) {
                    targets.add(entry.getKey());
                }
            }
        }
        if (targets.isEmpty()) {
            Log.friend(who + "好友清理⏭勾选的人已不是好友，跳过删除");
            syncSelected(userId, selected);
            return;
        }
        if (options.keepMin > 0 && friendCount - targets.size() < options.keepMin) {
            int allow = Math.max(0, friendCount - options.keepMin);
            if (allow < targets.size()) {
                Log.friend(who + "好友清理⏹删除后会少于「至少保留" + options.keepMin + "人」，本次只删"
                        + allow + "人");
                targets = new ArrayList<>(targets.subList(0, allow));
            }
        }
        if (options.maxPerDay > 0 && targets.size() > options.maxPerDay) {
            Log.friend(who + "好友清理⏹超过「每日最多删除" + options.maxPerDay + "人」，本次只删"
                    + options.maxPerDay + "人");
            targets = new ArrayList<>(targets.subList(0, options.maxPerDay));
        }
        if (targets.isEmpty()) {
            return;
        }
        Log.friend(who + "好友清理👋开始删除：本轮" + targets.size() + "人");
        int success = 0;
        int fail = 0;
        for (String uid : targets) {
            UserEntity user = userMap == null ? null : userMap.get(uid);
            String name = displayName(user, uid);
            String account = user == null || user.getAccount() == null ? "" : user.getAccount();
            String error = FriendDelete.delete(uid, account);
            if (error == null) {
                success++;
                selected.remove(uid);
                FriendCleanup.removeFromState(userId, uid);
                Log.friend(who + "好友清理🗑已删除[" + name + "]");
            } else {
                fail++;
                Log.friend(who + "好友清理⚠️删除失败[" + name + "]#" + error);
            }
            TimeUtil.sleep(800 + (int) (Math.random() * 700));
        }
        Log.friend(who + "好友清理🧹删除结束：成功" + success + "，失败" + fail
                + (fail > 0 ? "（失败的人仍留在名单里，下次继续）" : ""));
        syncSelected(userId, selected);
    }

    private void syncSelected(String userId, Set<String> selected) {
        pendingList.setValue(new LinkedHashSet<>(selected));
        FriendCleanup.saveSelected(userId, selected);
        ConfigV2.save(userId, true);
    }

    private FriendCleanup.Options buildOptions(boolean dry) {
        FriendCleanup.Options options = new FriendCleanup.Options();
        options.dryRun = dry;
        options.shieldEnable = Boolean.TRUE.equals(shieldEnable.getValue());
        options.shieldHours = safeInt(shieldHours.getValue(), 24);
        options.weekEnable = Boolean.TRUE.equals(weekEnable.getValue());
        options.weekEnergy = safeInt(weekEnergy.getValue(), 10);
        options.avgEnable = Boolean.TRUE.equals(avgEnable.getValue());
        options.avgEnergy = safeInt(avgEnergy.getValue(), 5);
        options.totalEnable = Boolean.TRUE.equals(totalEnable.getValue());
        options.totalEnergy = safeInt(totalEnergy.getValue(), 1000);
        options.maxPerDay = safeInt(maxPerDay.getValue(), 100);
        options.keepMin = safeInt(keepMin.getValue(), 20);
        if (whiteList.getValue() != null) {
            options.whiteList = new LinkedHashSet<>(whiteList.getValue());
        }
        return options;
    }

    // ==================== 单向好友管理 ====================

    private void runManage(String userId) {
        String who = "[" + FriendCleanup.accountName(userId) + "]";
        if (Status.hasFlagToday(FLAG_DAILY)) {
            return;
        }
        UserIdMap.load(userId);
        List<String> ids = new ArrayList<>(singleDeletedList.getValue());
        if (ids.isEmpty()) {
            Log.friend(who + "单向好友管理⏭未选择好友，跳过（先去列表勾选）");
            closeSwitch(userId);
            return;
        }
        Log.friend(who + "单向好友管理👋开始删除：" + ids.size() + "人");
        Status.flagToday(FLAG_DAILY);
        int success = 0;
        int fail = 0;
        int skip = 0;
        Set<String> removed = new LinkedHashSet<>();
        for (String id : ids) {
            UserEntity userEntity = UserIdMap.get(id);
            String name = displayName(userEntity, id);
            Integer friendStatus = userEntity == null ? null : userEntity.getFriendStatus();
            if (friendStatus == null || friendStatus == 1) {
                skip++;
                // 当前账号里已是好友（或查不到该用户）：不可能是单向好友，从待删列表清掉，
                // 避免配置残留导致「单向好友数字 N、点进去看不到」
                removed.add(id);
                Log.friend(who + "单向好友管理⏭[" + name + "]在当前账号仍是好友，跳过并从列表移除");
                continue;
            }
            String account = userEntity == null || userEntity.getAccount() == null
                    ? "" : userEntity.getAccount();
            String body = "[{\"alipayAccount\":\"" + account
                    + "\",\"bizType\":\"2\",\"targetUserId\":\"" + id + "\"}]";
            JSONObject result;
            try {
                result = new JSONObject(ApplicationHook.requestString(
                        "alipay.mobile.relation.handleFriendship", body));
            } catch (Throwable th) {
                fail++;
                Log.friend(who + "单向好友管理⚠️删除失败[" + name + "]#网络或解析异常");
                Log.printStackTrace(TAG, th);
                continue;
            }
            boolean ok = result.optBoolean("success", false)
                    || result.optInt("resultCode", result.optInt("code", 0)) == 100;
            if (ok) {
                success++;
                removed.add(id);
                Log.friend(who + "单向好友管理🗑已删除[" + name + "]");
            } else {
                fail++;
                Log.friend(who + "单向好友管理⚠️删除失败[" + name + "]#"
                        + result.optString("memo", result.optString("resultDesc", "未知")));
            }
            TimeUtil.sleep(SLEEP_MIN + (int) (Math.random() * (SLEEP_MAX - SLEEP_MIN)));
        }
        // 删除成功的人从「单向好友」勾选列表移除，避免页面继续显示已删除的人（对齐 love）
                if (!removed.isEmpty() && singleDeletedList.getStoredValue() != null) {
                    singleDeletedList.getStoredValue().removeAll(removed);
            Log.friend(who + "单向好友管理：已从待删列表移除" + removed.size() + "人");
        }
        Log.friend(who + "单向好友管理🧹结束：成功" + success + "，失败" + fail
                + (skip > 0 ? "，跳过" + skip : ""));
        closeSwitch(userId);
    }

    /** 任务结束（或没有可删的人）后自动关闭删除开关，避免下一轮重复跑 */
    private void closeSwitch(String userId) {
        String who = "[" + FriendCleanup.accountName(userId) + "]";
        try {
            deleteSingle.setValue(false);
            ConfigV2.save(userId, true);
            Log.friend(who + "单向好友管理：删除开关已自动关闭");
        } catch (Throwable t) {
            Log.printStackTrace(TAG, t);
        }
    }

    // ==================== 自动加好友 ====================

    private void runAdd(String userId) {
        String who = "[" + FriendCleanup.accountName(userId) + "]";
        int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        int start = safeInt(addStartHour.getValue(), 0);
        if (start > 0 && hour < start) {
            Log.friend(who + "自动加好友⏰未到开始时间(" + start + "点)，当前" + hour + "点，本轮跳过");
            return;
        }
        FriendAddRunner.Options o = new FriendAddRunner.Options();
        o.selfId = userId;
        o.sourceRecommend = true;
        o.sourceGroup = Boolean.TRUE.equals(addSourceGroup.getValue());
        o.sourceFish = Boolean.TRUE.equals(addSourceFish.getValue());
        o.sourcePvp = Boolean.TRUE.equals(addSourcePvp.getValue());
        o.sourcePk = Boolean.TRUE.equals(addSourcePk.getValue());
        boolean other = Boolean.TRUE.equals(addSourceOther.getValue());
        o.sourceFarm = other;
        o.sourceOceanRank = other;
        o.sourceStall = other;
        o.sourceDessert = other;
        if (addGroupList.getValue() != null) {
            o.groupIds = new LinkedHashSet<>(addGroupList.getValue());
        }
        o.greetingTemplates = addGreeting.getValue();
        o.intervalMaxMin = safeInt(addIntervalMax.getValue(), 10);
        o.dailyLimit = safeInt(addDailyLimit.getValue(), 40);
        o.failPauseMin = safeInt(addFailPauseMin.getValue(), 2);
        o.maxFailPerDay = safeInt(addMaxFailPerDay.getValue(), 5);
        o.filterNoAvatar = Boolean.TRUE.equals(addFilterNoAvatar.getValue());
        o.filterNotRealName = Boolean.TRUE.equals(addFilterNotRealName.getValue());
        o.filterProtected = Boolean.TRUE.equals(addFilterProtected.getValue());
        o.filterNoGender = Boolean.TRUE.equals(addFilterNoGender.getValue());
        try {
            o.targetGender = Integer.parseInt(addTargetGender.getValue() == null ? "0" : addTargetGender.getValue());
        } catch (Throwable ignored) {
            o.targetGender = 0;
        }
        o.minForestEnergy = safeInt(addMinForestEnergy.getValue(), 0);
        o.sourcePhoneSearch = Boolean.TRUE.equals(addSourcePhoneSearch.getValue());
        o.sourceContacts = Boolean.TRUE.equals(addSourceContacts.getValue());
        o.contactsSearchOnly = Boolean.TRUE.equals(addContactsSearchOnly.getValue());
        o.contactsCommonOnly = Boolean.TRUE.equals(addContactsCommonOnly.getValue());
        o.contactPrefixEnabled = Boolean.TRUE.equals(addContactPrefixEnabled.getValue());
        o.contactPrefix = addContactPrefix.getValue();

        if (io.github.stone.sesame.data.task.ModelTask.isCurrentRunForced()) {
            FriendAddRunner.clearIntervalGate();
        }
        if (Boolean.TRUE.equals(addPreview.getValue())) {
            FriendAddRunner.dryRun(o);
            return;
        }
        FriendAddRunner.run(o);
    }

    // ==================== 公共 ====================

    private int safeInt(Integer value, int fallback) {
        return value == null ? fallback : value;
    }

    private String displayName(UserEntity user, String uid) {
        if (user == null) {
            return uid;
        }
        String show = user.getShowName();
        if (StringUtil.isEmpty(show)) {
            show = user.getNickName();
        }
        if (StringUtil.isEmpty(show)) {
            show = uid;
        }
        String real = user.getRealName();
        if (!StringUtil.isEmpty(real)) {
            return show + "|" + real;
        }
        return show;
    }
}
