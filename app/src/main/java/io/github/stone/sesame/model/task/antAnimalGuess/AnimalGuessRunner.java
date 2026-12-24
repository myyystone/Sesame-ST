package io.github.stone.sesame.model.task.antAnimalGuess;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashSet;
import java.util.Locale;
import java.util.Random;
import java.util.Set;

import io.github.stone.sesame.hook.AnimalSportsRpc;
import io.github.stone.sesame.hook.AuthCodeHelper;
import io.github.stone.sesame.util.Log;
import io.github.stone.sesame.util.TimeUtil;
import io.github.stone.sesame.util.idMap.UserIdMap;

/**
 * 动物竞猜（2026-12-17 按 love 1.6.1 {@code AntAnimalGuess} 整体重写）。
 *
 * <p>旧版走第三方私服（dongwuyouxi.com），服务端已下线，换 token 也不会成功。
 * 现在改接支付宝官方「动物运动会」接口（zoo-game-alipay），走宿主登录态：
 * 取活动配置 → 换授权码 → 查积分与当前期号 → 领任务奖励，可选按上限自动下注。
 *
 * <p>下注是花积分赌冠军，默认关闭；开启后每期只下一次，注数由「单期最多注数」决定（0 表示不下注）。
 */
public class AnimalGuessRunner {

    private static final String TAG = "AnimalGuess";
    private static final String DISPLAY_NAME = "动物竞猜";

    /** 选项字母顺序与页面一致：A=饿小宝 … F=欢猩 */
    private static final String[] ITEMS = {"A", "B", "C", "D", "E", "F"};
    private static final String[] ITEM_NAMES = {"饿小宝", "盒马", "虾仔", "支小宝", "票票", "欢猩"};

    /** 押注对象策略：下标与设置项选项数组一一对应 */
    private static final String[] PICK_NAMES = {"榜首", "固定饿小宝", "随机", "押冷门"};

    /** 本次进程内已经下过注的期号，避免同一期重复请求 */
    private static final Set<String> BET_ISSUES = new HashSet<>();

    private static final Random RANDOM = new Random();

    private AnimalGuessRunner() {
    }

    private static String who() {
        try {
            return UserIdMap.getShowName(UserIdMap.getCurrentUid());
        } catch (Throwable t) {
            return "";
        }
    }

    private static void log(String msg) {
        Log.sports("动物竞猜🐾" + msg + "#[" + who() + "]");
    }

    /**
     * 执行一次。
     *
     * @param checkIn  「自动签到」开关
     * @param autoBet  「自动下注」开关
     * @param betLimit 「单期最多注数(0-100)」
     * @param pickMode 「押注对象」下标（0 榜首 / 1 固定饿小宝 / 2 随机 / 3 押冷门）
     */
    public static void runOnce(boolean checkIn, boolean autoBet, int betLimit, int pickMode) {
        try {
            if (!checkIn) {
                log("「自动签到」开关未开启");
                return;
            }
            String accessCode = loadAccessCode();
            if (accessCode == null || accessCode.isEmpty()) {
                return;
            }
            String authCode = AuthCodeHelper.getAuthCode(AnimalSportsRpc.APP_ID);
            String authNote = authCode == null || authCode.isEmpty()
                    ? "授权码获取失败"
                    : "授权码 " + authCode.substring(0, Math.min(8, authCode.length())) + "***";
            Log.record(DISPLAY_NAME + "：" + authNote);

            AccountInfo account = showAccount(accessCode, authCode);
            receiveTasks();
            if (account.point >= 0) {
                maybeBet(accessCode, authCode, account, autoBet, betLimit, pickMode);
            }
        } catch (Throwable t) {
            Log.error(TAG, DISPLAY_NAME + " start.run err:");
            Log.printStackTrace(TAG, t);
        }
    }

    /** 活动配置里的 accessCode，后续所有接口都要带 */
    private static String loadAccessCode() {
        JSONObject cfg = AnimalSportsRpc.config();
        if (!AnimalSportsRpc.isOk(cfg)) {
            log("取活动配置失败（" + AnimalSportsRpc.retText(cfg) + "），本轮跳过");
            return null;
        }
        JSONObject data = AnimalSportsRpc.data(cfg);
        String accessCode = data == null ? "" : data.optString("accessCode", "");
        if (accessCode.isEmpty()) {
            log("活动配置里没有 accessCode，本轮跳过");
            return null;
        }
        return accessCode;
    }

    /** 积分余额 + 当前期号 */
    private static final class AccountInfo {
        int point = -1;
        JSONObject info;
    }

    private static AccountInfo showAccount(String accessCode, String authCode) {
        AccountInfo account = new AccountInfo();
        int point = -1;
        JSONObject amount = AnimalSportsRpc.userAmount(accessCode, authCode);
        if (AnimalSportsRpc.isOk(amount)) {
            JSONObject data = AnimalSportsRpc.data(amount);
            if (data != null) {
                point = data.optInt("result", -1);
            }
        } else {
            log("查积分失败（" + AnimalSportsRpc.retText(amount) + "）");
        }

        JSONObject info = AnimalSportsRpc.info(accessCode, authCode);
        if (AnimalSportsRpc.isOk(info)) {
            JSONObject data = AnimalSportsRpc.data(info);
            if (data != null) {
                String issue = data.optString("issue", "");
                long orderEnd = data.optLong("orderEndTime", 0L);
                String endText = orderEnd > 0
                        ? new SimpleDateFormat("HH:mm", Locale.CHINA).format(new Date(orderEnd))
                        : "";
                StringBuilder sb = new StringBuilder();
                if (point >= 0) {
                    sb.append("积分 ").append(point);
                }
                if (!issue.isEmpty()) {
                    sb.append(point >= 0 ? "，" : "").append("第 ").append(issue).append(" 期");
                    if (!endText.isEmpty()) {
                        sb.append("（").append(endText).append(" 截止）");
                    }
                }
                if (sb.length() > 0) {
                    log(sb.toString());
                }
                account.point = point;
                account.info = data;
                return account;
            }
        } else {
            log("查期号失败（" + AnimalSportsRpc.retText(info) + "）");
        }
        if (point >= 0) {
            log("积分 " + point);
        }
        account.point = point;
        account.info = null;
        return account;
    }

    /** 可选：按上限下注当期冠军 */
    private static void maybeBet(String accessCode, String authCode, AccountInfo account,
                                 boolean autoBet, int limit, int pickMode) {
        if (!autoBet) {
            return;
        }
        if (limit <= 0) {
            log("单期注数上限为 0，不下注");
            return;
        }
        JSONObject data = account.info;
        if (data == null) {
            log("没有期号信息，跳过下注");
            return;
        }
        if (data.optInt("issueStatus", 0) == 3) {
            log("本期已停售，跳过下注");
            return;
        }
        // 每期只有几分钟，卡在截止点上下单会被服务端拒（ISSUE_CANT_BET），
        // 留 3 秒余量提前放弃，避免刷出无意义的失败日志。
        long orderEnd = data.optLong("orderEndTime", 0L);
        if (orderEnd > 0 && System.currentTimeMillis() >= orderEnd - 3000) {
            log("本期已到截止时间，等下期再下注");
            return;
        }
        long issueId = data.optLong("issueId", 0L);
        String issue = data.optString("issue", String.valueOf(issueId));
        if (issueId <= 0L) {
            log("没有有效期号，跳过下注");
            return;
        }
        synchronized (BET_ISSUES) {
            if (BET_ISSUES.contains(issue)) {
                log("第 " + issue + " 期已下注，跳过");
                return;
            }
        }

        int chip = 20;
        JSONArray chipArray = data.optJSONArray("betNumber");
        if (chipArray != null && chipArray.length() > 0) {
            int v = chipArray.optInt(0, 0);
            if (v > 0) {
                chip = v;
            }
        }
        int cost = chip * limit;
        int point = account.point;
        if (point < cost) {
            log("积分不足（下注需要 " + cost + "，当前 " + point + "），跳过");
            return;
        }

        int mode = pickMode < 0 || pickMode >= PICK_NAMES.length ? 0 : pickMode;
        int pick = pickItem(data, mode);
        String betNumber = limit + ":" + ITEMS[pick] + ":" + chip;
        JSONObject order = AnimalSportsRpc.createOrder(issueId, betNumber, accessCode, authCode);
        if (AnimalSportsRpc.isOk(order)) {
            synchronized (BET_ISSUES) {
                BET_ISSUES.add(issue);
            }
            JSONObject d = AnimalSportsRpc.data(order);
            String left = d == null ? "" : "，剩余积分 " + d.optInt("amount", point - cost);
            log("第 " + issue + " 期下注 " + ITEMS[pick] + "（" + ITEM_NAMES[pick] + "）"
                    + limit + " 注（" + PICK_NAMES[mode] + "），消耗 " + cost + " 积分" + left);
            return;
        }
        String ret = AnimalSportsRpc.retText(order);
        if (ret.contains("UPFEENUM_OF_ISSUE")) {
            log("第 " + issue + " 期已经猜过，等下期");
            synchronized (BET_ISSUES) {
                BET_ISSUES.add(issue);
            }
        } else if (ret.contains("RISK_AMOUNT_NOT_ENOUGH")) {
            log("当日参与额度已达上限");
        } else if (ret.contains("YUENOTENOUGH")) {
            log("积分不足，下注失败");
        } else {
            log("下注失败（" + ret + "）");
        }
    }

    /**
     * 按「押注对象」设置决定押谁。
     *
     * <p>leaderboard 是近 100 期的冠军次数统计，形如 {@code ["A_21", "C_17", …]}，按次数从多到少排列。
     * <ul>
     *   <li>榜首：取统计第一名的动物；</li>
     *   <li>固定饿小宝：无条件押 A；</li>
     *   <li>随机：六个动物里随机一个（不看统计）；</li>
     *   <li>押冷门：取统计末尾，也就是近 100 期夺冠最少的那个。</li>
     * </ul>
     * 没有统计数据时，除「随机」外都退回 A（饿小宝）。
     */
    private static int pickItem(JSONObject data, int mode) {
        if (mode == 2) {
            return RANDOM.nextInt(ITEMS.length);
        }
        if (mode == 1) {
            return 0;
        }
        JSONArray board = data.optJSONArray("leaderboard");
        if (board != null && board.length() > 0) {
            String raw = board.optString(mode == 3 ? board.length() - 1 : 0, "");
            int idx = raw.indexOf('_');
            String letter = idx > 0 ? raw.substring(0, idx) : raw;
            for (int i = 0; i < ITEMS.length; i++) {
                if (ITEMS[i].equalsIgnoreCase(letter)) {
                    return i;
                }
            }
        }
        return 0;
    }

    /** 把已完成待领取的任务奖励领掉 */
    private static void receiveTasks() {
        JSONObject res = AnimalSportsRpc.taskList();
        if (!AnimalSportsRpc.isOk(res)) {
            log("取任务列表失败（" + AnimalSportsRpc.retText(res) + "）");
            return;
        }
        JSONObject data = AnimalSportsRpc.data(res);
        JSONArray list = data == null ? null : data.optJSONArray("userGroupTaskList");
        if (list == null || list.length() == 0) {
            log("没有任务");
            return;
        }
        int claimed = 0;
        for (int i = 0; i < list.length(); i++) {
            JSONObject task = list.optJSONObject(i);
            if (task == null) {
                continue;
            }
            if (task.optInt("status", 0) != 1 || task.optInt("rewardStatus", 0) == 1) {
                continue;
            }
            String name = task.optString("name", "任务");
            String userTaskId = task.optString("userTaskId", task.optString("taskId", ""));
            if (userTaskId.isEmpty()) {
                continue;
            }
            JSONObject reward = AnimalSportsRpc.reward(userTaskId, task.optString("source", "1"));
            if (AnimalSportsRpc.isOk(reward)) {
                claimed++;
                log("领取「" + name + "」成功");
            } else {
                log("领取「" + name + "」失败（" + AnimalSportsRpc.retText(reward) + "）");
            }
            TimeUtil.sleep(400);
        }
        if (claimed == 0) {
            Log.record(DISPLAY_NAME + "：暂无可领取的任务奖励");
        }
    }
}
