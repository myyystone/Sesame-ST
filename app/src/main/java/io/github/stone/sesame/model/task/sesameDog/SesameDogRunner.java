package io.github.stone.sesame.model.task.sesameDog;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import io.github.stone.sesame.hook.MtopSender;
import io.github.stone.sesame.hook.SesameDogAuth;
import io.github.stone.sesame.util.Log;
import io.github.stone.sesame.util.StringUtil;
import io.github.stone.sesame.util.TimeUtil;
import io.github.stone.sesame.util.idMap.UserIdMap;

/**
 * 芝麻粒游乐记（2026-12-11 按 love 1.5.39 {@code SesameDog} 重写）。
 *
 * <p>对齐点：
 * <ul>
 *   <li>先 pageroute 探测（非 DOG_HOME/APPLET_HOME 不执行）</li>
 *   <li>index 读当前记录/城市/节点状态/活动积分/单次消耗</li>
 *   <li>参与记录独立计数，按「单城市前进次数上限」逐条刷；积分不足即停</li>
 *   <li>forward 返回的任务弹窗/关卡事件：preDone → 停留 → done 自动完成</li>
 *   <li>刷完切回原当前记录；前进间隔 1.2~2.6 秒</li>
 * </ul>
 *
 * <p>token 用 {@link SesameDogAuth}（宿主会话换 alisports SSO token，缓存 7 天）；
 * 所有请求走 {@link MtopSender#send}（带 alty_ext=version=2 + alty_sso_token 头，
 * forward 开 WUA；preDone/done 开 WUA；token 失效作废后重试一次），对齐 Love 1.6.3
 * {@code SesameDogRpcCall}/{@code LeiYouJiRpc}（2026-12-18 v21102 修正）。
 */
public final class SesameDogRunner {

    private static final String TAG = "SesameDog";

    private static final String API_PAGEROUTE = "mtop.alisports.play.common.pageroute";
    private static final String API_INDEX = "mtop.alisports.play.sesamedog.index";
    private static final String API_FORWARD = "mtop.alisports.play.sesamedog.forward";
    private static final String API_LIST = "mtop.alisports.play.sesamedog.listparticipateplayingrecord";
    private static final String API_CHANGE = "mtop.alisports.play.sesamedog.changecurplayingrecord";
    private static final String API_PRE_DONE = "mtop.alisports.messi.taskcenter.preDone";
    private static final String API_DONE = "mtop.alisports.activity.taskcenter.done";

    private static final int MAX_RECORDS_PER_ROUND = 40;
    private static final long SWITCH_INTERVAL_MS = 600L;
    private static final long FORWARD_INTERVAL_MIN_MS = 1200L;
    private static final long FORWARD_INTERVAL_MAX_MS = 2600L;

    private SesameDogRunner() {
    }

    private static String who() {
        try {
            return UserIdMap.getShowName(UserIdMap.getCurrentUid());
        } catch (Throwable t) {
            return "";
        }
    }

    private static final String VERSION = "1.0";

    private interface TokenCall {
        MtopSender.Result run(String token);
    }

    /** 取 token 调接口；若 token 失效类失败，作废缓存后强刷一次再试（对齐 Love SesameDogRpcCall.withToken）。 */
    private static MtopSender.Result withToken(TokenCall call) {
        MtopSender.Result last = null;
        for (int attempt = 0; attempt < 2; attempt++) {
            String token = SesameDogAuth.ensureToken(attempt > 0);
            if (StringUtil.isEmpty(token)) {
                return last;
            }
            last = call.run(token);
            if (last == null || last.ok || !last.isAuthExpired()) {
                return last;
            }
            Log.sports("芝麻粒游乐记: 接口返回 " + last.brief() + ", 作废 token 后重试一次");
            SesameDogAuth.invalidate();
        }
        return last;
    }

    // ═══════════════════ 接口 ═══════════════════

    /** 进入活动页（判定 routeRedirectType，兼作可用性探测）。 */
    static MtopSender.Result pageroute() {
        try {
            JSONObject extra = new JSONObject();
            extra.put("chn", "");
            extra.put("version", "1.0");
            JSONObject d = new JSONObject();
            d.put("extraData", extra.toString());
            d.put("visitSource", "");
            String token = SesameDogAuth.peekToken();
            Map<String, String> headers = StringUtil.isEmpty(token) ? null : SesameDogAuth.ssoHeaders(token);
            return MtopSender.send(API_PAGEROUTE, VERSION, d.toString(), false, headers);
        } catch (Throwable t) {
            return null;
        }
    }

    static MtopSender.Result index() {
        return withToken(new TokenCall() {
            @Override
            public MtopSender.Result run(String token) {
                try {
                    JSONObject extend = new JSONObject();
                    extend.put("exposureNum", 0);
                    extend.put("dogVersion", "3.0");
                    JSONObject d = new JSONObject();
                    d.put("accessToken", token);
                    d.put("extendData", extend.toString());
                    return MtopSender.send(API_INDEX, VERSION, d.toString(), false, SesameDogAuth.ssoHeaders(token));
                } catch (Throwable t) {
                    return null;
                }
            }
        });
    }

    static MtopSender.Result forward(final String playingKey) {
        return withToken(new TokenCall() {
            @Override
            public MtopSender.Result run(String token) {
                try {
                    JSONObject extend = new JSONObject();
                    extend.put("chn", "");
                    JSONObject d = new JSONObject();
                    d.put("accessToken", token);
                    d.put("extendData", extend.toString());
                    d.put("playingKey", playingKey == null ? "" : playingKey);
                    return MtopSender.send(API_FORWARD, VERSION, d.toString(), true, SesameDogAuth.ssoHeaders(token));
                } catch (Throwable t) {
                    return null;
                }
            }
        });
    }

    static MtopSender.Result listRecordsRaw() {
        return withToken(new TokenCall() {
            @Override
            public MtopSender.Result run(String token) {
                try {
                    return MtopSender.send(API_LIST, VERSION, "{}", false, SesameDogAuth.ssoHeaders(token));
                } catch (Throwable t) {
                    return null;
                }
            }
        });
    }

    static MtopSender.Result changeRecord(final String playingRecordId) {
        return withToken(new TokenCall() {
            @Override
            public MtopSender.Result run(String token) {
                try {
                    JSONObject d = new JSONObject();
                    d.put("playingRecordId", playingRecordId == null ? "" : playingRecordId);
                    return MtopSender.send(API_CHANGE, VERSION, d.toString(), false, SesameDogAuth.ssoHeaders(token));
                } catch (Throwable t) {
                    return null;
                }
            }
        });
    }

    /** 完成任务弹窗：preDone → 停留 → done（对齐 Love LeiYouJiRpc：POST + WUA，无 token 头）。 */
    static boolean completeTask(String taskId, long waitMs) {
        if (taskId == null || taskId.isEmpty()) {
            return false;
        }
        try {
            String body = "{\"taskId\":\"" + taskId + "\"}";
            MtopSender.Result pre = MtopSender.send(API_PRE_DONE, VERSION, body, true, null);
            Log.sports("芝麻粒游乐记🧾 preDone " + taskId + " -> " + (pre == null ? "无响应" : pre.brief()));
            long sleep = Math.max(0L, Math.min(waitMs, 20000L));
            if (sleep > 0) {
                TimeUtil.sleep(sleep);
            }
            MtopSender.Result done = MtopSender.send(API_DONE, VERSION, body, true, null);
            Log.sports("芝麻粒游乐记🧾 done " + taskId + " -> " + (done == null ? "无响应" : done.brief()));
            return done != null && done.ok;
        } catch (Throwable t) {
            Log.error(TAG, "completeTask err:");
            Log.printStackTrace(TAG, t);
            return false;
        }
    }

    // ═══════════════════ 主流程 ═══════════════════

    public static void runOnce(boolean autoDoTask, boolean autoSwitchCity, int maxForwardPerCity) {
        String who = who();
        try {
            Log.sports("芝麻粒游乐记🐕开始执行#[" + who + "]");
            String token = SesameDogAuth.ensureToken(false);
            if (StringUtil.isEmpty(token)) {
                Log.sports("芝麻粒游乐记🐕未取到 alisports 授权 token，本轮跳过（先在支付宝里打开一次游乐记完成授权）#[" + who + "]");
                return;
            }
            // 0) 路由探测
            MtopSender.Result routeResp = pageroute();
            if (routeResp == null || routeResp.data == null) {
                Log.sports("芝麻粒游乐记🐕活动探测失败：" + (routeResp == null ? "无响应" : routeResp.brief()) + "#[" + who + "]");
                return;
            }
            JSONObject routeBody = routeResp.data;
            String route = routeBody.optString("routeRedirectType");
            if (!route.isEmpty() && !"DOG_HOME".equals(route) && !"APPLET_HOME".equals(route)) {
                Log.sports("芝麻粒游乐记🐕活动路由=" + route + "（非 DOG_HOME），本次不执行#[" + who + "]");
                return;
            }

            // 1) 首页
            MtopSender.Result indexResp = index();
            if (indexResp == null || !indexResp.ok) {
                Log.sports("芝麻粒游乐记🐕首页返回失败：" + (indexResp == null ? "无响应" : indexResp.brief()) + "#[" + who + "]");
                return;
            }
            JSONObject indexBody = indexResp.data;
            JSONObject playing = indexBody == null ? null : indexBody.optJSONObject("playingIndexResult");
            String nodeState = indexBody == null ? "" : indexBody.optString("nodeState");
            String playingId = playing == null ? "" : playing.optString("playingId");
            String cityName = "";
            JSONObject city = playing == null ? null : playing.optJSONObject("playingCity");
            if (city != null) {
                cityName = city.optString("cityName");
            }
            int points = pointsOf(indexBody);
            int unit = singleConsumeOf(indexBody);
            Log.sports("芝麻粒游乐记🐕当前城市=" + (cityName.isEmpty() ? "?" : cityName)
                    + " 记录=" + playingId + " 状态=" + nodeState
                    + " 活动积分=" + (points < 0 ? "?" : String.valueOf(points))
                    + " 单次消耗=" + unit + "#[" + who + "]");
            if (!"PLAYING".equals(nodeState)) {
                if ("INITIALIZE".equals(nodeState)) {
                    Log.sports("芝麻粒游乐记🐕该账号还没开始玩，请先在支付宝打开一次游乐记走到第一站#[" + who + "]");
                } else {
                    Log.sports("芝麻粒游乐记🐕当前节点状态=" + nodeState + "，本次不前进#[" + who + "]");
                }
                return;
            }
            if (points >= 0 && points < unit) {
                Log.sports("芝麻粒游乐记🐕活动积分不足(" + points + " < " + unit + ")，无法前进#[" + who + "]");
                return;
            }

            // 2) 参与记录
            List<Record> records = listRecords();
            if (records.isEmpty()) {
                if (playingId.isEmpty()) {
                    Log.sports("芝麻粒游乐记🐕没有可用的游玩记录#[" + who + "]");
                    return;
                }
                records.add(new Record(playingId, cityName, "", -1, ""));
            }
            int ceiling = maxForwardPerCity <= 0 ? 100 : maxForwardPerCity;
            int currentIndex = indexOf(records, playingId);
            List<Record> order = rotateFrom(records, currentIndex);
            if (!autoSwitchCity) {
                order = new ArrayList<>();
                if (currentIndex >= 0) {
                    order.add(records.get(currentIndex));
                } else if (!records.isEmpty()) {
                    order.add(records.get(0));
                }
                Log.sports("芝麻粒游乐记🐕自动切换城市已关闭，只刷当前记录#[" + who + "]");
            }

            String currentId = playingId;
            int totalForward = 0;
            int switched = 0;
            int consecutiveFail = 0;
            for (Record rec : order) {
                int remain = rec.remain(ceiling);
                if (remain <= 0) {
                    Log.sports("芝麻粒游乐记🐕跳过 " + rec.label() + "（今日已前进 "
                            + Math.max(0, rec.todayCount) + " 次，已达上限）#[" + who + "]");
                    continue;
                }
                if (!rec.playingId.equals(currentId)) {
                    MtopSender.Result change = changeRecord(rec.playingId);
                    if (change == null || !change.ok) {
                        Log.sports("芝麻粒游乐记⚠️ 切换到 " + rec.label() + " 失败："
                                + (change == null ? "无响应" : change.brief()) + "#[" + who + "]");
                        continue;
                    }
                    currentId = rec.playingId;
                    switched++;
                    Log.sports("芝麻粒游乐记🐕已切换城市记录 → " + rec.label() + "（待刷 " + remain + " 次）#[" + who + "]");
                    TimeUtil.sleep(SWITCH_INTERVAL_MS);
                }
                DrainResult drain = drain(rec, remain, unit, autoDoTask, who);
                totalForward += drain.done;
                if (drain.stopByPoints) {
                    Log.sports("芝麻粒游乐记🐕活动积分耗尽，本轮结束#[" + who + "]");
                    break;
                }
                if (drain.hardFail) {
                    if (++consecutiveFail >= 2) {
                        Log.sports("芝麻粒游乐记🐕接口连续失败，本轮提前结束#[" + who + "]");
                        break;
                    }
                } else {
                    consecutiveFail = 0;
                }
            }

            // 3) 切回原记录
            if (autoSwitchCity && !playingId.isEmpty() && !playingId.equals(currentId)) {
                MtopSender.Result back = changeRecord(playingId);
                if (back != null && back.ok) {
                    Log.sports("芝麻粒游乐记🐕已切回原当前记录 " + playingId + "#[" + who + "]");
                }
            }

            // 4) 汇总
            if (totalForward == 0 && switched == 0) {
                Log.sports("芝麻粒游乐记🐕所有城市记录均已达上限（或积分不足），无需要前进的城市#[" + who + "]");
            } else {
                Log.sports("芝麻粒游乐记🐕本轮完成 | 切换城市 " + switched + " 个 | 前进 " + totalForward
                        + " 次 | 消耗活动积分约 " + totalForward * unit + "#[" + who + "]");
            }
        } catch (Throwable t) {
            Log.error(TAG, "芝麻粒游乐记执行异常:");
            Log.printStackTrace(TAG, t);
        }
    }

    /** 把一条记录刷到上限或保护上限。 */
    private static DrainResult drain(Record rec, int remain, int unit,
                                     boolean autoDoTask, String who) {
        DrainResult out = new DrainResult();
        Set<String> handled = new HashSet<>();
        for (int i = 0; i < remain; i++) {
            MtopSender.Result resp = forward(rec.playingId);
            if (resp == null) {
                out.hardFail = true;
                Log.sports("芝麻粒游乐记⚠️ " + rec.label() + " 前进失败：无响应#[" + who + "]");
                break;
            }
            if (resp.ok) {
                out.done++;
                rec.drained++;
                if (autoDoTask) {
                    handleForwardPopups(resp.data, handled, out, who);
                }
                if (i + 1 < remain) {
                    TimeUtil.sleep(randomDelay());
                }
            } else if (resp.isDailyLimit()) {
                out.reachedLimit = true;
                rec.full = true;
                Log.sports("芝麻粒游乐记🐕" + rec.label() + " 已刷到今日上限（本次前进 " + out.done + " 次）#[" + who + "]");
                break;
            } else if (resp.isPointsNotEnough()) {
                out.stopByPoints = true;
                Log.sports("芝麻粒游乐记🐕" + rec.label() + " 前进被拒（活动积分不足）#[" + who + "]");
                break;
            } else {
                out.hardFail = true;
                Log.sports("芝麻粒游乐记⚠️ " + rec.label() + " 前进失败：" + resp.brief() + "#[" + who + "]");
                break;
            }
        }
        if (out.done > 0) {
            Log.sports("芝麻粒游乐记🐕" + rec.label() + " 前进 " + out.done + " 次（站点进度 +"
                    + out.done * 5 + "，活动积分 -" + out.done * unit + "）"
                    + (out.tasksDone > 0 ? "，自动完成任务 " + out.tasksDone + " 个" : "") + "#[" + who + "]");
        }
        return out;
    }

    /** 处理 forward 返回的任务弹窗/关卡事件。 */
    private static void handleForwardPopups(JSONObject body, Set<String> handled, DrainResult out, String who) {
        if (body == null) {
            return;
        }
        JSONObject event = body.optJSONObject("eventInfo");
        String eventId = event == null ? "" : event.optString("eventId");
        if (!eventId.isEmpty()) {
            Log.sports("芝麻粒游乐记🎴关卡事件 " + eventId
                    + (event == null ? "" : " " + event.optString("eventType")) + "#[" + who + "]");
        }
        JSONObject popup = body.optJSONObject("taskPopupInfo");
        if (popup == null) {
            return;
        }
        String taskId = popup.optString("taskId");
        if (taskId.isEmpty() || !handled.add("task:" + taskId)) {
            return;
        }
        String type = popup.optString("taskType");
        String title = popup.optString("taskTitle");
        long waitMs = waitMsOf(title);
        Log.sports("芝麻粒游乐记🎯发现任务弹窗: " + title + "（" + type + "，任务 " + taskId + "），自动完成#[" + who + "]");
        if (completeTask(taskId, waitMs)) {
            out.tasksDone++;
            Log.sports("芝麻粒游乐记✅任务已完成: " + title + "（" + taskId + "）#[" + who + "]");
        } else {
            Log.sports("芝麻粒游乐记⚠️任务未完成: " + title + "（" + taskId + "），下次前进会重试#[" + who + "]");
        }
    }

    /** 从「浏览商品5秒」这类标题里取停留时长；解析不到按 5 秒处理。 */
    private static long waitMsOf(String title) {
        int seconds = 5;
        if (title != null && !title.isEmpty()) {
            StringBuilder digits = new StringBuilder();
            for (int i = 0; i < title.length(); i++) {
                char c = title.charAt(i);
                if (c >= '0' && c <= '9') {
                    digits.append(c);
                } else if (digits.length() > 0) {
                    break;
                }
            }
            if (digits.length() > 0) {
                try {
                    seconds = Integer.parseInt(digits.toString());
                } catch (Throwable ignored) {
                }
            }
        }
        if (seconds <= 0) {
            seconds = 5;
        }
        return seconds * 1000L + 800L;
    }

    private static List<Record> listRecords() {
        List<Record> list = new ArrayList<>();
        MtopSender.Result resp = listRecordsRaw();
        if (resp == null || !resp.ok) {
            Log.sports("芝麻粒游乐记⚠️ 参与记录拉取失败：" + (resp == null ? "无响应" : resp.brief()));
            return list;
        }
        JSONArray array = resp.data == null ? null : resp.data.optJSONArray("result");
        if (array == null) {
            return list;
        }
        String today = today();
        for (int i = 0; i < array.length(); i++) {
            JSONObject o = array.optJSONObject(i);
            if (o == null) {
                continue;
            }
            String id = o.optString("playingId");
            if (id.isEmpty()) {
                continue;
            }
            JSONObject extend = o.optJSONObject("extend");
            int count = 0;
            String lastDate = "";
            if (extend != null) {
                count = toInt(extend.optString("todayForwardCount"), 0);
                lastDate = extend.optString("lastPlayingForwardDate");
            }
            if (!today.equals(lastDate)) {
                count = 0;
            }
            list.add(new Record(id, o.optString("cityName"), o.optString("currentSiteName"), count, lastDate));
        }
        return list;
    }

    // ═══════════════════ 工具 ═══════════════════

    private static int pointsOf(JSONObject indexBody) {
        if (indexBody == null) {
            return -1;
        }
        JSONObject info = indexBody.optJSONObject("userPointsInfo");
        if (info == null) {
            return -1;
        }
        return toInt(info.optString("points"), -1);
    }

    private static int singleConsumeOf(JSONObject indexBody) {
        if (indexBody == null) {
            return 5;
        }
        JSONObject info = indexBody.optJSONObject("userPointsInfo");
        if (info == null) {
            return 5;
        }
        int unit = toInt(info.optString("singleConsumePoints"), 5);
        return unit <= 0 ? 5 : unit;
    }

    private static int indexOf(List<Record> records, String playingId) {
        if (playingId == null || playingId.isEmpty()) {
            return -1;
        }
        for (int i = 0; i < records.size(); i++) {
            if (playingId.equals(records.get(i).playingId)) {
                return i;
            }
        }
        return -1;
    }

    private static List<Record> rotateFrom(List<Record> records, int index) {
        List<Record> out = new ArrayList<>();
        if (records.isEmpty()) {
            return out;
        }
        int start = index >= 0 ? index : 0;
        for (int i = 0; i < records.size(); i++) {
            out.add(records.get((start + i) % records.size()));
        }
        if (out.size() > MAX_RECORDS_PER_ROUND) {
            return new ArrayList<>(out.subList(0, MAX_RECORDS_PER_ROUND));
        }
        return out;
    }

    private static long randomDelay() {
        long span = FORWARD_INTERVAL_MAX_MS - FORWARD_INTERVAL_MIN_MS;
        return FORWARD_INTERVAL_MIN_MS + (long) (Math.random() * span);
    }

    private static String today() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
    }

    private static int toInt(String text, int def) {
        if (text == null || text.isEmpty()) {
            return def;
        }
        try {
            return Integer.parseInt(text.trim());
        } catch (Throwable ignore) {
            return def;
        }
    }

    /** 一条「我参与过」的城市游玩记录。 */
    private static final class Record {
        final String playingId;
        final String cityName;
        final String siteName;
        final int todayCount;
        final String lastDate;
        int drained;
        boolean full;

        Record(String playingId, String cityName, String siteName, int todayCount, String lastDate) {
            this.playingId = playingId;
            this.cityName = cityName == null || cityName.isEmpty() ? "?" : cityName;
            this.siteName = siteName == null || siteName.isEmpty() ? "?" : siteName;
            this.todayCount = todayCount;
            this.lastDate = lastDate == null ? "" : lastDate;
        }

        int remain(int ceiling) {
            int used = Math.max(0, todayCount);
            return Math.max(0, ceiling - used);
        }

        String label() {
            return cityName + "·" + siteName + "(" + playingId + ")";
        }
    }

    /** 单条记录的前进结果。 */
    private static final class DrainResult {
        int done;
        int tasksDone;
        boolean reachedLimit;
        boolean stopByPoints;
        boolean hardFail;
    }
}
