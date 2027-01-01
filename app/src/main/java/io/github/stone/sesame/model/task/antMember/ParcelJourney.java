package io.github.stone.sesame.model.task.antMember;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import io.github.stone.sesame.data.ModelFields;
import io.github.stone.sesame.data.ModelGroup;
import io.github.stone.sesame.data.RuntimeInfo;
import io.github.stone.sesame.data.task.ModelTask;
import io.github.stone.sesame.hook.ApplicationHook;
import io.github.stone.sesame.util.Log;
import io.github.stone.sesame.util.Status;
import io.github.stone.sesame.util.TimeUtil;
import io.github.stone.sesame.util.idMap.UserIdMap;

/**
 * 包裹游历（我的快递 → 包裹游历）自动化。
 * <p>
 * 2026-11-17 真机抓包得到的三类动作，这里实现了其中两个：
 * 1) {@code alipay.mobile.logisticsinteraction.game.parcelMap.receiveAllRewards}
 *    —— 一键领完全部包裹奖励，body 为空对象；
 * 2) {@code alipay.promoprod.task.listQuery} + {@code alipay.promoprod.applet.trigger}
 *    —— 「攒芝麻粒」任务：报名(signup) + 发奖(send) 两段式，奖励当场到账
 *    （抓到的即时发奖标志：{@code TASK_MORPHO_DETAIL.immediateClaim=true}），
 *    实测完全不需要真的去逛。
 * <p>
 * 未实现：棋局（board.signup + 走格/抽奖）。棋局要靠包裹碎片推进，
 * 碎片来自包裹与任务，抓包时碎片为 0，先不写死这块逻辑。
 */
public class ParcelJourney extends ModelTask {

    private static final String TAG = "ParcelJourney";

    /** 抓包得到的任务中心串（listQuery / trigger 都要求带），按用户维度固定 */
    private static final String TASK_CEN_INFO = "MZVPQ0DScvD6NjaPJzk8iE31OtnKddQY";

    private static final String RPC_RECEIVE_ALL = "alipay.mobile.logisticsinteraction.game.parcelMap.receiveAllRewards";
    private static final String RPC_QUERY_TASK_REWARDS = "alipay.mobile.logisticsinteraction.game.parcelMap.queryTaskRewards";
    private static final String RPC_QUERY_POINT_ACCOUNT = "alipay.mobile.logisticsinteraction.account.queryPointAccount";
    private static final String RPC_LIST = "alipay.promoprod.task.listQuery";
    private static final String RPC_TRIGGER = "alipay.promoprod.applet.trigger";
    /** 应用级触发接口（GUIDE 类任务用，与 RPC_TRIGGER 同一方法名，2026-12-27 P14 按 love 1.6.9 补） */
    private static final String RPC_APPLET_TRIGGER = "alipay.promoprod.applet.trigger";
    /** 「裹力橙领取提醒」消息订阅的 ownerId 与三个权益实体（love 1.6.9 抓包值） */
    private static final String LIFEMSG_OWNER_ID = "2021001102660294";
    private static final String[] WELFARE_ENTITY_IDS = new String[]{
            "3f27deb7b8dc4fbb8542a39e619df9ff",
            "656566863ad547d6b4d76f54ffb560dc",
            "57bd4254b91344fbb10e40518bf509bb"
    };

    private static final String FLAG_DONE = "ParcelJourney::done";

    /** 单个任务两段式之间的等待，抓包里真实点击间隔 0.3~11 秒 */
    private static final long STAGE_INTERVAL = 900L;

    /** 做完任务后等待服务端将「非直塞」裹力橙异步落入 parcelMap 待领池的间隔 */
    private static final long REWARD_SETTLE_WAIT = 1500L;

    /** 信息记录（info 日志）快照：每轮只输出一行，实例字段避免并发串写。 */
    private static final String INFO_KEY = "ParcelJourney::info";
    private int infoScanned;
    private int infoFinished;
    private int infoCanAccess;
    private int infoNeedSignUp;
    private int infoDirect;
    private int infoAttempted;
    private int infoDone;
    private int infoBeans;
    private boolean listQueryOk;
    /** 包裹游历里尚未完成的任务标题/taskCode，用于跨任务中心对照补全（P14） */
    private final java.util.Set<String> unfinishedTitles = new java.util.HashSet<>();
    private final java.util.Set<String> unfinishedCodes = new java.util.HashSet<>();


    @Override
    public String getName() {
        return "包裹游历";
    }

    @Override
    public ModelGroup getGroup() {
        return ModelGroup.OTHER;
    }

    @Override
    public ModelFields getFields() {
        // 字段已全部搬到「扩展任务」里，这里不再显示任何开关
        return new ModelFields();
    }

    @Override
    public Boolean check() {
        return true;
    }

    @Override
    public void run() {
        runFromExtension();
    }

    /** 由「其他任务」调用 */
    public static void runFromExtension() {
        new ParcelJourney().runInternal();
    }

    private void runInternal() {
        try {
            if (Status.hasFlagToday(FLAG_DONE)) {
                Log.i("包裹游历📦[今日已处理，跳过]");
                String info = RuntimeInfo.getInstance().getString(INFO_KEY);
                Log.info(info.isEmpty()
                        ? "包裹游历📦[" + UserIdMap.getShowName(UserIdMap.getCurrentUid()) + "]今日已处理;"
                        : info);
                return;
            }
            Log.i("包裹游历📦执行开始");
            infoScanned = 0;
            infoFinished = 0;
            infoCanAccess = 0;
            infoNeedSignUp = 0;
            infoDirect = 0;
            infoAttempted = 0;
            infoDone = 0;
            infoBeans = 0;
            listQueryOk = false;
            unfinishedTitles.clear();
            unfinishedCodes.clear();
            int balanceBefore = queryPointBalance();
            // 先完成任务（奖品为「非直塞-裹力橙，needClaim=是」，完成后进入 parcelMap 待领池），
            // 再统一调 receiveAllRewards 一次性把包裹奖励与本次新产出的裹力橙全部领走。
            boolean promo = doPromoTasks();
            // 对照同类任务中心（我的快递推荐/普通任务）补全同一任务
            promo |= doCrossCenterTasks();
            boolean receive = claimAllRewardsAfterTasks(promo);
            int remainingPending = queryPendingTaskRewardAmount();
            if (remainingPending > 0) {
                io.github.stone.sesame.util.ModuleStats.addLeft("包裹游历：还有 " + remainingPending + " 个裹力橙待领");
            }
            int balanceAfter = queryPointBalance();
            int actualGain = (balanceBefore >= 0 && balanceAfter >= balanceBefore)
                    ? (balanceAfter - balanceBefore) : -1;
            if (actualGain > 0) {
                Log.member("包裹游历📦[裹力橙到账]#实得[" + actualGain + "裹力橙] 当前余额[" + balanceAfter + "]");
            }
            // 仅当任务查询成功、一键领取成功且无残余待领裹力橙时打当日标记；否则允许下轮自动补领
            if (listQueryOk && receive && remainingPending <= 0) {
                Status.flagToday(FLAG_DONE);
            }
            Log.i("包裹游历📦执行结束" + (receive || promo ? "" : "（本轮无可领取）")
                    + (actualGain > 0 ? " 实收裹力橙+" + actualGain : "")
                    + (balanceAfter >= 0 ? " 余额=" + balanceAfter : "")
                    + (remainingPending > 0 ? " 仍有待领=" + remainingPending : ""));
            // 信息记录跟随「包裹游历」开关：本方法只在开关开启时由 AntMember 调用
            String info = "包裹游历📦[" + UserIdMap.getShowName(UserIdMap.getCurrentUid()) + "]一键领取:"
                    + (receive ? "成功" : "未成功")
                    + (actualGain > 0 ? "(+" + actualGain + ")" : "")
                    + (balanceAfter >= 0 ? ";余额:" + balanceAfter + "裹力橙" : "")
                    + ";任务:共" + Log.n(infoScanned) + "个/已完成" + Log.n(infoFinished)
                    + "个/可报名" + Log.n(infoCanAccess) + "个/需报名" + Log.n(infoNeedSignUp)
                    + "个/直塞" + Log.n(infoDirect) + "个/可做" + Log.n(infoAttempted) + "个"
                    + ";攒芝麻粒:成功" + Log.n(infoDone) + "个/预计" + Log.n(infoBeans) + "个裹力橙;";
            RuntimeInfo.getInstance().put(INFO_KEY, info);
            Log.info(info);
        } catch (Throwable t) {
            Log.error(TAG + " 包裹游历执行异常:" + t);
        }
    }

    // ------------------------------------------------------------ 一键领包裹奖励

    /**
     * 任务完成后等待异步落账并一键领取包裹与任务裹力橙；
     * 若首轮领取后 queryTaskRewards 仍有待领余额（偶发异步延迟），最多再补领 2 次。
     */
    private boolean claimAllRewardsAfterTasks(boolean completedTasks) {
        if (completedTasks) {
            TimeUtil.sleep(REWARD_SETTLE_WAIT);
            int pending = queryPendingTaskRewardAmount();
            // 刚做完任务但待领池还没落账时，多等一次再领，避免抢在异步事件前空领
            if (pending == 0 && infoBeans > 0) {
                TimeUtil.sleep(REWARD_SETTLE_WAIT);
                pending = queryPendingTaskRewardAmount();
            }
            if (pending > 0) {
                Log.i("包裹游历📦[待领任务裹力橙]#" + pending + "个，开始一键领取");
            }
        }
        boolean ok = doReceiveAll(1);
        for (int retry = 2; retry <= 3; retry++) {
            TimeUtil.sleep(completedTasks ? 1000L : 500L);
            int pendingAfter = queryPendingTaskRewardAmount();
            if (pendingAfter <= 0) {
                break;
            }
            Log.i("包裹游历📦[待领任务裹力橙]仍有" + pendingAfter + "个未领，执行第" + retry + "次补领");
            ok |= doReceiveAll(retry);
        }
        return ok;
    }

    private boolean doReceiveAll(int round) {
        JSONObject response = rpc(RPC_RECEIVE_ALL, json());
        if (response == null) {
            return false;
        }
        boolean success = response.optBoolean("success");
        String errorCode = response.optString("errorCode");
        if (success || "S200".equals(errorCode)) {
            Log.member("包裹游历📦[一键领包裹奖励]" + (round > 1 ? "(第" + round + "次补领)" : "") + "#成功");
            return true;
        }
        Log.error("包裹游历📦[一键领包裹奖励]#未成功:" + response.optString("errorCode") + response.optString("msg"));
        return false;
    }

    /** 查询 parcelMap 待领取的任务裹力橙数量，查询失败返回 -1。 */
    private int queryPendingTaskRewardAmount() {
        try {
            JSONObject response = rpc(RPC_QUERY_TASK_REWARDS, json());
            if (response == null || (!response.optBoolean("success") && !"S200".equals(response.optString("errorCode")))) {
                return -1;
            }
            JSONObject data = response.optJSONObject("data");
            return data == null ? 0 : data.optInt("rewardAmount", 0);
        } catch (Throwable ignored) {
            return -1;
        }
    }

    /** 查询裹力橙账户当前余额，查询失败返回 -1。 */
    private int queryPointBalance() {
        try {
            JSONObject response = rpc(RPC_QUERY_POINT_ACCOUNT, json());
            if (response == null || (!response.optBoolean("success") && !"S200".equals(response.optString("errorCode")))) {
                return -1;
            }
            JSONObject data = response.optJSONObject("data");
            if (data == null) {
                return -1;
            }
            String bal = data.optString("balance", "");
            return bal.isEmpty() ? -1 : Integer.parseInt(bal.trim());
        } catch (Throwable ignored) {
            return -1;
        }
    }

    // ------------------------------------------------------------ 攒芝麻粒任务

    private boolean doPromoTasks() {
        JSONObject response = rpc(RPC_LIST, json("consultAccessFlag", true, "taskCenInfo", TASK_CEN_INFO));
        if (response == null || !response.optBoolean("success")) {
            Log.error("包裹游历📦[攒芝麻粒]任务列表查询失败");
            return false;
        }
        listQueryOk = true;
        JSONArray list = response.optJSONArray("taskDetailList");
        if (list == null || list.length() == 0) {
            Log.i("包裹游历📦[攒芝麻粒]没有任务");
            return false;
        }
        // 先处理「裹力橙领取提醒」：需要先订阅我的快递消息，再报名/发奖
        boolean needWelfareSubscribe = false;
        for (int i = 0; i < list.length(); i++) {
            JSONObject t = list.optJSONObject(i);
            if (t == null) {
                continue;
            }
            int cur = t.optInt("periodCurrentCompleteNum");
            int tot = t.optInt("periodTotalCompleteNum");
            if (tot > 0 && cur >= tot) {
                continue;
            }
            JSONObject d = taskDetail(t);
            String tc = d == null ? "" : d.optString("taskCode", "");
            if ("SUBSCRIBE_WELFARE_MSG_PUSH".equals(tc)) {
                needWelfareSubscribe = true;
                break;
            }
        }
        if (needWelfareSubscribe) {
            ensureWelfareSubscribed();
        }
        int scanned = 0;
        int attempted = 0;
        int done = 0;
        for (int i = 0; i < list.length(); i++) {
            JSONObject task = list.optJSONObject(i);
            if (task == null) {
                continue;
            }
            scanned++;
            String appletId = task.optString("taskId");
            if (appletId.isEmpty()) {
                appletId = task.optString("appletId");
            }
            String title = taskTitle(task);
            boolean canAccess = task.optBoolean("canAccess");
            int current = task.optInt("periodCurrentCompleteNum");
            int total = task.optInt("periodTotalCompleteNum");
            if (canAccess) {
                infoCanAccess++;
            }
            if (task.optBoolean("needSignUp")) {
                infoNeedSignUp++;
            }
            if (total > 0 && current >= total) {
                infoFinished++;
                Log.i("包裹游历📦[攒芝麻粒]跳过[" + title + "] 已完成 " + current + "/" + total);
                continue;
            }
            if (appletId.isEmpty()) {
                continue;
            }
            // 记录未完成任务标题/taskCode，供跨任务中心对照补全
            JSONObject detail = taskDetail(task);
            String taskCode = detail == null ? "" : detail.optString("taskCode", "");
            if (!title.isEmpty()) {
                unfinishedTitles.add(title);
            }
            if (!taskCode.isEmpty()) {
                unfinishedCodes.add(taskCode);
            }
            // 参考同类任务完成方式：所有未完成任务统一走 报名(signup) + 发奖(send)，
            // 浏览类任务等待 browseSeconds，事件类任务也尝试提交并记录服务端返回
            infoDirect++;
            attempted++;
            boolean triggerTypeEvent = "EVENT_TRIGGER".equals(task.optString("sendCampTriggerType"));
            String processStatus = task.optString("taskProcessStatus", "");
            JSONObject tBase = task.optJSONObject("taskBaseInfo");
            String taskAppletId = tBase == null ? "" : tBase.optString("appletId", "");
            boolean success = false;
            if (!canAccess || !processStatus.isEmpty() && !"NONE_SIGNUP".equals(processStatus)) {
                // 已有报名记录/可直接补发时先尝试直接发奖
                if (trigger(appletId, "send")) {
                    success = true;
                    Log.member("包裹游历📦[攒芝麻粒][" + title + "]#成功(补发)");
                }
            }
            if (!success && canAccess) {
                boolean signed = trigger(appletId, "signup");
                if (signed) {
                    int browseSeconds = detail == null ? 0 : detail.optInt("browseSeconds", 0);
                    boolean browseTask = detail != null && "BROWSE_TASK".equals(detail.optString("taskType", ""));
                    long wait = STAGE_INTERVAL;
                    if (browseTask || browseSeconds > 0) {
                        wait += Math.max(browseSeconds, 1) * 1000L;
                    } else if (triggerTypeEvent) {
                        wait += 600L;
                    }
                    TimeUtil.sleep(wait);
                    if (trigger(appletId, "send")) {
                        success = true;
                        Log.member("包裹游历📦[攒芝麻粒][" + title + "]#成功"
                                + (triggerTypeEvent ? "(事件任务)" : browseTask ? "(浏览任务)" : ""));
                    }
                } else {
                    Log.i("包裹游历📦[攒芝麻粒][" + title + "]#报名未成功(可能今日报名次数已用完)");
                }
            }
            // 页面「裹力橙领取提醒」「去鲸探祈福喂鱼攒好运」走 applet.trigger 通道补一次
            if (!success && !taskAppletId.isEmpty()
                    && ("SUBSCRIBE_WELFARE_MSG_PUSH".equals(taskCode)
                    || "qujingtanqifuweiyuzanhaoyun".equals(taskCode))) {
                if (appletTrigger(taskAppletId, "signup")) {
                    TimeUtil.sleep(700L);
                }
                if (appletTrigger(taskAppletId, "send")) {
                    success = true;
                    Log.member("包裹游历📦[攒芝麻粒][" + title + "]#成功(应用触发)");
                } else {
                    Log.i("包裹游历📦[攒芝麻粒][" + title + "]#事件触发未完成"
                            + ("SUBSCRIBE_WELFARE_MSG_PUSH".equals(taskCode) ? "（需订阅消息提醒）" : "（需在目标小程序内完成对应行为）"));
                }
            }
            if (success) {
                done++;
                infoBeans += rewardOf(task);
            } else {
                // 已报名但 send 暂未成功：下轮仍会作为未完成任务继续补发
                Log.i("包裹游历📦[攒芝麻粒][" + title + "]#未成功"
                        + (triggerTypeEvent ? "（事件规则任务，需真实完成对应行为）" : ""));
            }
        }
        infoScanned = scanned;
        infoAttempted = attempted;
        infoDone = done;
        Log.i("包裹游历📦[攒芝麻粒]本轮扫描 " + scanned + " 个任务，可做 " + attempted + " 个，成功 " + done + " 个");
        return done > 0;
    }

    /** 解析任务 TASK_MORPHO_DETAIL（没有则返回 taskMaterial） */
    private static JSONObject taskDetail(JSONObject task) {
        if (task == null) {
            return null;
        }
        JSONObject ext = task.optJSONObject("taskExtProps");
        String detail = ext == null ? "" : ext.optString("TASK_MORPHO_DETAIL", "");
        if (!detail.isEmpty()) {
            try {
                return new JSONObject(detail);
            } catch (JSONException ignored) {
            }
        }
        return task.optJSONObject("taskMaterial");
    }

    /**
     * 对照「我的快递」推荐/普通任务中心：若其中存在与包裹游历未完成任务相同的任务，
     * 参考同类任务完成方式（signup + send）尝试补全。
     */
    private boolean doCrossCenterTasks() {
        boolean any = false;
        any |= tryCrossCenter("推荐任务", AntMemberRpcCall.queryRecommendTask(),
                "MZVPQ0DScvD6NjaPJzk8iCCWtq%2FRt4kh");
        any |= tryCrossCenter("普通任务", AntMemberRpcCall.queryOrdinaryTask(),
                "MZVPQ0DScvD6NjaPJzk8iNRgSSvWpCuA");
        return any;
    }

    private boolean tryCrossCenter(String centerName, String listRaw, String taskCenInfo) {
        if (unfinishedTitles.isEmpty() && unfinishedCodes.isEmpty()) {
            return false;
        }
        JSONObject response = rawToJson(listRaw);
        JSONArray list = response == null ? null : response.optJSONArray("taskDetailList");
        if (list == null || list.length() == 0) {
            return false;
        }
        boolean any = false;
        for (int i = 0; i < list.length(); i++) {
            JSONObject task = list.optJSONObject(i);
            if (task == null) {
                continue;
            }
            String title = taskTitle(task);
            JSONObject material = task.optJSONObject("taskMaterial");
            String code = material == null ? "" : material.optString("taskCode", "");
            if (code.isEmpty()) {
                JSONObject detail = taskDetail(task);
                code = detail == null ? "" : detail.optString("taskCode", "");
            }
            boolean matched = unfinishedTitles.contains(title)
                    || !code.isEmpty() && unfinishedCodes.contains(code);
            if (!matched) {
                continue;
            }
            String status = task.optString("taskProcessStatus", "");
            if ("RECEIVE_SUCCESS".equals(status)) {
                continue;
            }
            if ("EVENT_TRIGGER".equals(task.optString("sendCampTriggerType"))) {
                Log.i("包裹游历📦[" + centerName + "对照][" + title + "]为事件规则任务，暂不可自动补全");
                continue;
            }
            JSONObject base = task.optJSONObject("taskBaseInfo");
            String appletId = base == null ? "" : base.optString("appletId", "");
            if (appletId.isEmpty()) {
                appletId = task.optString("taskId", "");
            }
            if (appletId.isEmpty()) {
                continue;
            }
            boolean ok;
            if (!task.optBoolean("canAccess", true) && !"NONE_SIGNUP".equals(status)) {
                ok = triggerWithCen(appletId, "send", taskCenInfo);
            } else {
                boolean signed = triggerWithCen(appletId, "signup", taskCenInfo);
                ok = false;
                if (signed) {
                    TimeUtil.sleep(STAGE_INTERVAL);
                    ok = triggerWithCen(appletId, "send", taskCenInfo);
                }
            }
            if (ok) {
                any = true;
                Log.member("包裹游历📦[" + centerName + "对照][" + title + "]#补全成功");
            } else {
                Log.i("包裹游历📦[" + centerName + "对照][" + title + "]#未成功");
            }
        }
        return any;
    }

    private static JSONObject rawToJson(String raw) {
        if (raw == null || raw.isEmpty()) {
            return null;
        }
        try {
            return new JSONObject(raw);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private boolean triggerWithCen(String appletId, String stageCode, String taskCenInfo) {
        JSONObject payload = json("appletId", appletId, "retryFlag", "true", "stageCode", stageCode, "taskCenInfo", taskCenInfo);
        JSONObject response = rpc(RPC_TRIGGER, payload);
        if (response == null) {
            return false;
        }
        JSONObject campTriggerInfo = response.optJSONObject("campTriggerInfo");
        String status = campTriggerInfo == null ? "" : campTriggerInfo.optString("status");
        return response.optBoolean("success") && "SUCCESS".equals(status);
    }

    /** 通过应用级触发接口（alipay.promoprod.applet.trigger）报名/发奖，用于 GUIDE 类等任务 */
    private boolean appletTrigger(String appletId, String stageCode) {
        if (appletId == null || appletId.isEmpty()) {
            return false;
        }
        JSONObject payload = json("appletId", appletId, "retryFlag", "true",
                "stageCode", stageCode, "taskCenInfo", TASK_CEN_INFO);
        JSONObject response = rpc(RPC_APPLET_TRIGGER, payload);
        if (response == null) {
            return false;
        }
        JSONObject campTriggerInfo = response.optJSONObject("campTriggerInfo");
        String status = campTriggerInfo == null ? "" : campTriggerInfo.optString("status");
        boolean ok = response.optBoolean("success") && "SUCCESS".equals(status);
        if (!ok) {
            String subMsg = response.optString("subMsg", response.optString("msg", ""));
            Log.i("包裹游历📦[应用触发] " + appletId + " " + stageCode + " 未成功 status=" + status + " " + subMsg);
        }
        return ok;
    }

    private boolean welfareRelationsPresent() {
        try {
            JSONArray ids = new JSONArray();
            for (String id : WELFARE_ENTITY_IDS) {
                ids.put(id);
            }
            JSONObject req = new JSONObject();
            req.put("entityIds", ids);
            req.put("ownerId", LIFEMSG_OWNER_ID);
            JSONObject resp = rpc("alipay.lifemsgprod.message.querySubscribeRelation", req);
            JSONArray relations = resp.optJSONArray("relationList");
            return resp.optBoolean("success", true) && relations != null && relations.length() > 0;
        } catch (Throwable t) {
            return false;
        }
    }

    /** 「裹力橙领取提醒」：自动订阅我的快递权益/过期/领取提醒消息 */
    private void ensureWelfareSubscribed() {
        try {
            if (welfareRelationsPresent()) {
                Log.i("包裹游历📦[裹力橙领取提醒]消息订阅关系已存在");
                return;
            }
            JSONArray ids = new JSONArray();
            for (String id : WELFARE_ENTITY_IDS) {
                ids.put(id);
            }
            boolean ok = false;
            JSONObject p1 = new JSONObject();
            p1.put("ownerId", LIFEMSG_OWNER_ID);
            p1.put("entityIds", ids);
            p1.put("subscribeState", "0");
            p1.put("entitySubscribeType", "longterm");
            p1.put("always", true);
            p1.put("keepState", "0");
            ok = tryWelfareSubscribe("modifySubscribeState", p1);
            if (!ok) {
                JSONArray relationList = new JSONArray();
                for (String id : WELFARE_ENTITY_IDS) {
                    JSONObject item = new JSONObject();
                    item.put("entityId", id);
                    item.put("ownerId", LIFEMSG_OWNER_ID);
                    item.put("subscribeState", "0");
                    item.put("entitySubscribeType", "longterm");
                    item.put("always", true);
                    item.put("keepState", "0");
                    item.put("show", false);
                    relationList.put(item);
                }
                JSONObject p2 = new JSONObject();
                p2.put("ownerId", LIFEMSG_OWNER_ID);
                p2.put("relationList", relationList);
                ok = tryWelfareSubscribe("modifySubscribeState", p2);
            }
            if (!ok) {
                JSONObject p3 = new JSONObject();
                p3.put("ownerId", LIFEMSG_OWNER_ID);
                p3.put("entityIds", ids);
                p3.put("entitySubscribeType", "longterm");
                p3.put("always", true);
                ok = tryWelfareSubscribe("subscribe", p3);
            }
            if (!ok) {
                for (String id : WELFARE_ENTITY_IDS) {
                    JSONObject p4 = new JSONObject();
                    p4.put("entityId", id);
                    p4.put("ownerId", LIFEMSG_OWNER_ID);
                    p4.put("subscribeState", "0");
                    p4.put("entitySubscribeType", "longterm");
                    p4.put("always", true);
                    if (tryWelfareSubscribe("modifySubscribeState", p4)) {
                        ok = true;
                        break;
                    }
                }
            }
            Log.i("包裹游历📦[裹力橙领取提醒]" + (ok ? "消息订阅成功" : "自动订阅未成功，将直接尝试发奖"));
        } catch (Throwable t) {
            Log.i("包裹游历📦[裹力橙领取提醒]订阅异常：" + t);
        }
    }

    private boolean tryWelfareSubscribe(String action, JSONObject payload) {
        try {
            JSONObject resp = rpc("alipay.lifemsgprod.message." + action, payload);
            String raw = resp.toString();
            if (raw.length() > 260) {
                raw = raw.substring(0, 260);
            }
            Log.i("包裹游历📦[裹力橙领取提醒]订阅尝试 " + action + " => " + raw);
            TimeUtil.sleep(600L);
            return welfareRelationsPresent();
        } catch (Throwable t) {
            return false;
        }
    }

    private boolean trigger(String appletId, String stageCode) {
        JSONObject payload = json("appletId", appletId, "retryFlag", "true", "stageCode", stageCode, "taskCenInfo", TASK_CEN_INFO);
        JSONObject response = rpc(RPC_TRIGGER, payload);
        if (response == null) {
            return false;
        }
        JSONObject campTriggerInfo = response.optJSONObject("campTriggerInfo");
        String status = campTriggerInfo == null ? "" : campTriggerInfo.optString("status");
        if (response.optBoolean("success") && "SUCCESS".equals(status)) {
            return true;
        }
        String subMsg = response.optString("sub_msg");
        if (subMsg.isEmpty()) {
            subMsg = response.optString("msg");
        }
        String raw = response.toString();
        if (raw.length() > 400) {
            raw = raw.substring(0, 400);
        }
        Log.error("包裹游历📦[攒芝麻粒]" + appletId + " " + stageCode + " 失败:" + status + subMsg + " 响应=" + raw);
        return false;
    }

    /** 任务奖励数量（裹力橙），用于 info 日志统计。 */
    private static int rewardOf(JSONObject task) {
        JSONObject material = task.optJSONObject("taskMaterial");
        String rewards = material == null ? "" : material.optString("rewards", "");
        try {
            return rewards.isEmpty() ? 0 : Integer.parseInt(rewards.trim());
        } catch (Throwable ignored) {
            return 0;
        }
    }

    private String taskTitle(JSONObject task) {
        String name = task.optString("taskName");
        if (!name.isEmpty()) {
            return name;
        }
        JSONObject material = task.optJSONObject("taskMaterial");
        if (material != null) {
            String mainTitle = material.optString("taskMainTitle");
            if (!mainTitle.isEmpty()) {
                return mainTitle;
            }
            String subTitle = material.optString("subTitle");
            if (!subTitle.isEmpty()) {
                return subTitle;
            }
        }
        JSONArray prizes = task.optJSONArray("prizeDetailDTOList");
        if (prizes != null && prizes.length() > 0) {
            JSONObject prize = prizes.optJSONObject(0);
            if (prize != null) {
                JSONObject base = prize.optJSONObject("prizeBaseInfoDTO");
                if (base != null) {
                    String prizeName = base.optString("prizeName");
                    if (!prizeName.isEmpty()) {
                        return prizeName;
                    }
                }
            }
        }
        return task.optString("taskId");
    }

    // ------------------------------------------------------------ 工具

    private JSONObject json(Object... pairs) {
        JSONObject object = new JSONObject();
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            try {
                object.put(String.valueOf(pairs[i]), pairs[i + 1]);
            } catch (JSONException ignored) {
            }
        }
        return object;
    }

    private JSONObject rpc(String method, JSONObject requestData) {
        try {
            return new JSONObject(ApplicationHook.requestString(method, new JSONArray().put(requestData).toString()));
        } catch (Throwable t) {
            Log.error(TAG + " RPC异常 " + method + ":" + t);
            try {
                return new JSONObject("{\"success\":false}");
            } catch (JSONException ignored) {
                return new JSONObject();
            }
        }
    }
}
