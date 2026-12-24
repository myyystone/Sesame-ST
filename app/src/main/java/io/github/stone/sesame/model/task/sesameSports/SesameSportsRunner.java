package io.github.stone.sesame.model.task.sesameSports;

import android.content.Context;
import android.content.Intent;

import io.github.stone.sesame.hook.ApplicationHook;
import io.github.stone.sesame.hook.MtopSender;
import io.github.stone.sesame.hook.SesameDogAuth;
import io.github.stone.sesame.hook.WebViewBridge;
import io.github.stone.sesame.model.base.TaskCommon;
import io.github.stone.sesame.util.FileUtil;
import io.github.stone.sesame.util.Log;
import io.github.stone.sesame.util.StringUtil;
import io.github.stone.sesame.util.TimeUtil;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStreamWriter;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 体育游乐记(alisports「dog」活动)自动任务。
 *
 * <p>与上一轮芝麻粒游乐记(芝麻狗)的关键差异:
 * <ol>
 *   <li>接口前缀从 {@code mtop.alisports.play.sesamedog.*} 换成 {@code mtop.alisports.play.dog.common.*};</li>
 *   <li>前进消耗的是**体力**(抓包: singleConsumePoints=2000, 每次前进 forwardPoints=2000),
 *       体力由活动任务中心的任务发放(benefitHSFAddress=1.0.0-DOG_POINT);</li>
 *   <li>因此本任务按用户要求先「领体力」再跑: 跑前调 {@code dog.common.refreshPoints} 做一次
 *       刷新/结算(抓包里活动页点体力条就是这个接口), 再只读盘点任务中心的任务与可领体力;</li>
 *   <li>新增前置判断 {@code dog.common.obtainPlayState}, 只有 PLAYING 才前进。</li>
 * </ol>
 *
 * <p>线程约定: 由 ModelTask 的任务线程调用, 内部全是阻塞式 MTOP 调用。
 */
public class SesameSportsRunner {

    private static final String TAG = SesameSportsRunner.class.getSimpleName();

    private static final String FLAG_DEBUG_FILE = "sesame_sports_debug.log";
    /** 保护上限的硬顶, 避免误填导致长时间连续请求 */
    private static final int HARD_FORWARD_LIMIT = 2000;
    private static final int MAX_RECORDS_PER_ROUND = 20;
    private static final int MAX_DEBUG_CHARS = 20000;
    /** 每前进 N 次拉一次 index, 校准体力余额并判断该城市是否走完(省请求) */
    private static final int CALIBRATE_EVERY = 5;
    private static final long SWITCH_INTERVAL_MS = 800L;
    /** 前进之间的随机间隔, 放慢避免风控 */
    private static final long FORWARD_INTERVAL_MIN_MS = 1200L;
    private static final long FORWARD_INTERVAL_MAX_MS = 2600L;

    /** 跑前 refreshPoints 刷新结算（对应 ST 的「跑前刷新体力」） */
    private boolean autoGainPoints;
    /** 任务中心已完成任务一键领取（对应 ST 的「自动领任务奖励」） */
    private boolean claimTaskReward;
    /**
     * 自动完成任务: 纯接口类(BROWSE_PAGE/LINK_CLICK)走 preDone，外部页类(BROWSE_EXTERNAL_PAGE)
     * 走「真 Nebula 容器 + 窗口隐形」（服务端只认 H5 自己发起的打开，后台不可见 WebView 不计数），
     * 顺带做天天开蚌/天天挖矿/刮刮乐这类纯接口小玩法。全程不切前台。
     */
    private boolean autoDoTasks;
    /** 单轮最多自动完成几个任务, 避免一次跑太久 */
    private int maxTaskPerRun;
    /** 体力还有时自动切换到其他城市记录继续跑 */
    private boolean autoSwitchRecord;
    /** 单轮前进次数上限保护 */
    private int maxForwardPerRun;

    private StringBuilder debugDump;
    private int debugWarnCount;

    private SesameSportsRunner(boolean autoGainPoints, boolean claimTaskReward, boolean autoDoTasks,
                               boolean autoSwitchRecord, int maxTaskPerRun, int maxForwardPerRun) {
        this.autoGainPoints = autoGainPoints;
        this.claimTaskReward = claimTaskReward;
        this.autoDoTasks = autoDoTasks;
        this.autoSwitchRecord = autoSwitchRecord;
        this.maxTaskPerRun = Math.max(1, Math.min(40, maxTaskPerRun));
        this.maxForwardPerRun = Math.max(1, Math.min(HARD_FORWARD_LIMIT, maxForwardPerRun));
    }

    /** ST 侧入口：由 AntSports 传入 ST 现有配置字段的值。 */
    public static void runOnce(boolean autoGainPoints, boolean claimTaskReward, boolean autoDoTasks,
                               boolean autoSwitchRecord, int maxTaskPerRun, int maxForwardPerRun) {
        if (TaskCommon.IS_ENERGY_TIME) {
            Log.other("任务暂停⏸️体育游乐记:当前为仅收能量时间");
            return;
        }
        new SesameSportsRunner(autoGainPoints, claimTaskReward, autoDoTasks,
                autoSwitchRecord, maxTaskPerRun, maxForwardPerRun).run();
    }

    private void run() {
        try {
            // 任务对象跨轮复用, 排障缓冲区必须每轮重置, 否则第二轮起会被 MAX_DEBUG_CHARS 掐掉
            debugDump = null;
            debugWarnCount = 0;
            Log.sports("体育游乐记: 开始 | " + MtopSender.stateText() + " " + SesameDogAuth.stateText());
            debug("base", MtopSender.stateText() + " " + SesameDogAuth.stateText());

            // 0) 路由探测: 活动改版/下线就别跑了
            MtopSender.Result pageroute = SesameSportsRpcCall.pageroute();
            debug("pageroute", describeRaw(pageroute));
            if (pageroute == null) {
                Log.sports("体育游乐记⏸️ 活动探测失败: 无可用的授权 token");
                flushDebug(0, 0, -1);
                return;
            }
            if (!pageroute.ok) {
                warn("pageroute", pageroute);
                Log.sports("体育游乐记⏸️ 活动探测失败: " + pageroute.brief() + " | " + pageroute.note);
                flushDebug(0, 0, -1);
                return;
            }
            JSONObject routeBody = pageroute.body();
            String route = routeBody == null ? "" : routeBody.optString("routeRedirectType");
            if (!StringUtil.isEmpty(route) && !"DOG_HOME".equals(route) && !"APPLET_HOME".equals(route)) {
                Log.sports("体育游乐记⏸️ 活动路由=" + route + "(非 DOG_HOME/APPLET_HOME), 本次不执行");
                flushDebug(0, 0, -1);
                return;
            }

            // 1) 活动状态: 体育游乐记特有前置, 非 PLAYING 不前进
            MtopSender.Result stateResult = SesameSportsRpcCall.playState();
            debug("playState", describeRaw(stateResult));
            String playState = playStateOf(stateResult);
            if (StringUtil.isEmpty(playState)) {
                warn("playState", stateResult);
                Log.sports("体育游乐记⏸️ 活动状态读取失败: "
                        + (stateResult == null ? "无响应" : stateResult.brief() + " | " + stateResult.note));
                flushDebug(0, 0, -1);
                return;
            }
            if (!"PLAYING".equals(playState)) {
                if ("INITIALIZE".equals(playState)) {
                    Log.sports("体育游乐记⏸️ 活动状态=" + playState + "：该账号还没有开始玩，"
                            + "请先在支付宝打开体育游乐记玩一次(走到第一站)再执行本任务");
                } else {
                    Log.sports("体育游乐记⏸️ 活动状态=" + playState + "(非 PLAYING), 本次不前进");
                }
                flushDebug(0, 0, -1);
                return;
            }

            // 2) 首页: 当前城市/记录/节点状态/体力
            MtopSender.Result index = SesameSportsRpcCall.index();
            debug("index", describeRaw(index));
            if (index == null) {
                Log.sports("体育游乐记⏸️ 未取到 alisports 授权 token, 本轮无法前进");
                flushDebug(0, 0, -1);
                return;
            }
            if (!index.ok) {
                warn("index", index);
                Log.sports("体育游乐记⏸️ 首页返回失败: " + index.brief() + " | " + index.note);
                flushDebug(0, 0, -1);
                return;
            }
            JSONObject indexBody = index.body();
            JSONObject playing = indexBody == null ? null : indexBody.optJSONObject("playingIndexResult");
            String nodeState = indexBody == null ? "" : indexBody.optString("nodeState");
            String playingId = playing == null ? "" : playing.optString("playingId");
            String cityName = "";
            JSONObject city = playing == null ? null : playing.optJSONObject("playingCity");
            if (city != null) {
                cityName = city.optString("cityName");
            }
            double currentProgress = playing == null ? -1 : playing.optDouble("progress", -1);
            int points = pointsOf(indexBody);
            int unit = singleConsumeOf(indexBody);
            int pointsBefore = points;
            Log.sports("体育游乐记: 当前城市=" + (StringUtil.isEmpty(cityName) ? "?" : cityName)
                    + " 记录=" + playingId + " 状态=" + nodeState
                    + " 体力=" + (points < 0 ? "?" : String.valueOf(points))
                    + " 单次消耗=" + unit
                    + (currentProgress < 0 ? "" : " 城市进度=" + percent(currentProgress)));
            if (!"PLAYING".equals(nodeState)) {
                Log.sports("体育游乐记⏸️ 当前节点状态=" + nodeState + ", 本次不前进");
                flushDebug(0, 0, points);
                return;
            }

            // 2.5) 天天开蚌 / 天天挖矿: 纯服务端接口玩法, 请求体只有 chn / 空对象, 不依赖页面曝光,
            //      每天各做一次即可, 不影响前台。
            if (autoDoTasks) {
                playClam();
                playMining();
                probeScratch();
            }

            // 3) 先领体力: 刷新结算 + 任务中心盘点(可选领取)
            if (autoGainPoints || claimTaskReward) {
                int supplied = supplyPoints(points, unit);
                if (supplied >= 0) {
                    points = supplied;
                }
            }
            if (points >= 0 && points < unit) {
                Log.sports("体育游乐记⏸️ 体力不足(" + points + " < " + unit + "), 请先在活动页完成任务并在"
                        + "任务中心领取体力, 领取后重跑本任务");
                flushDebug(0, 0, points);
                return;
            }

            // 4) 参与记录: 一个记录=一个城市
            List<Record> records = listRecords(playingId, cityName);
            if (records.isEmpty()) {
                Log.sports("体育游乐记⏸️ 没有可用的游玩记录");
                flushDebug(0, 0, points);
                return;
            }
            logRecords(records);

            int ceiling = maxForwardPerRun;
            int currentIndex = indexOf(records, playingId);
            List<Record> order;
            if (autoSwitchRecord) {
                order = rotateFrom(records, currentIndex);
            } else {
                order = new ArrayList<>();
                if (currentIndex >= 0) {
                    order.add(records.get(currentIndex));
                } else {
                    order.add(records.get(0));
                }
                Log.sports("体育游乐记: 自动换城市已关闭, 只跑当前城市记录");
            }

            String currentId = playingId;
            int totalForward = 0;
            int switched = 0;
            int consecutiveFail = 0;
            for (Record rec : order) {
                if (totalForward >= ceiling) {
                    Log.sports("体育游乐记: 已达单轮前进保护上限(" + ceiling + " 次), 本轮结束");
                    break;
                }
                if (rec.finished) {
                    Log.sports("体育游乐记: 跳过 " + rec.label() + "(该城市已走完)");
                    continue;
                }
                if (!rec.playingId.equals(currentId)) {
                    MtopSender.Result change = SesameSportsRpcCall.changeRecord(rec.playingId);
                    debug("change:" + rec.playingId, describeRaw(change));
                    if (change == null || !change.ok) {
                        warn("change", change);
                        Log.sports("体育游乐记⚠️ 切换到 " + rec.label() + " 失败: "
                                + (change == null ? "无响应" : change.brief()));
                        continue;
                    }
                    currentId = rec.playingId;
                    switched++;
                    Log.sports("体育游乐记: 已切换城市 → " + rec.label());
                    TimeUtil.sleep(SWITCH_INTERVAL_MS);
                }
                DrainResult dr = drain(rec, ceiling - totalForward, unit, points);
                points = dr.balance;
                totalForward += dr.done;
                if (dr.stopByPoints) {
                    Log.sports("体育游乐记: 体力耗尽, 本轮结束");
                    break;
                }
                if (dr.hardFail) {
                    if (++consecutiveFail >= 2) {
                        Log.sports("体育游乐记⏸️ 接口连续失败, 本轮提前结束");
                        break;
                    }
                } else {
                    consecutiveFail = 0;
                }
            }

            // 5) 跑完切回用户原来的当前城市, 免得活动页停在最后一个被刷的城市
            if (autoSwitchRecord && !StringUtil.isEmpty(playingId) && !playingId.equals(currentId)) {
                MtopSender.Result back = SesameSportsRpcCall.changeRecord(playingId);
                debug("restore:" + playingId, describeRaw(back));
                if (back != null && back.ok) {
                    Log.sports("体育游乐记: 已切回原当前城市记录 " + playingId);
                }
            }

            // 6) 汇总
            if (totalForward == 0 && switched == 0) {
                Log.sports("体育游乐记: 没有可前进的城市记录(体力不足或城市均已走完)");
            } else {
                Log.sports("体育游乐记: 本轮完成 | 切换城市 " + switched + " 个 | 前进 " + totalForward
                        + " 次 | 体力 " + (pointsBefore < 0 ? "?" : String.valueOf(pointsBefore))
                        + " → " + (points < 0 ? "?" : String.valueOf(points)));
                Log.sports("体育游乐记: 记录情况 " + remainText(records));
            }
            flushDebug(totalForward, switched, points);
        } catch (Throwable t) {
            Log.err(TAG, "run err:", t);
            debug("exception", String.valueOf(t));
            flushDebug(-1, -1, -1);
        }
    }

    // ═══════════════════════════ 领体力 ═══════════════════════════

    /**
     * 跑前补给: ①调 refreshPoints 刷新/结算体力; ②只读盘点任务中心, 有已完成未领取的任务时
     * 视开关尝试领取, 领完再结算一次。返回结算后的体力(取不到返回 -1)。
     */
    private int supplyPoints(int points, int unit) {
        Log.sports("体育游乐记: 跑前补给体力(签到+刷新结算) | 当前体力=" + (points < 0 ? "?" : String.valueOf(points)));
        int result = -1;
        // ① 每日签到领体力: 2026-12-13 抓包实测, 活动页「签到领体力」= play.dog.common.sign,
        //    一次 +10000(次日还有前进加成)。一天只能一次, 已签过服务端会直接返回当前体力/忽略。
        MtopSender.Result s = SesameSportsRpcCall.sign();
        debug("sign", describeRaw(s));
        if (s == null) {
            Log.sports("体育游乐记: 签到无响应(继续用现有体力)");
        } else if (!s.ok) {
            debug("sign:notok", s.brief() + " | " + s.note);
            Log.sports("体育游乐记: 今日签到已完成或不可用(" + s.brief() + ")");
        } else {
            JSONObject sb = s.body();
            // 注意: sign 返回的 points 是「今日签到累计获得」(basePoints + 前进加成), 不是当前余额,
            // 拿它当余额会虚高(signStatus=SIGNED 时余额根本没变)。余额一律以 refreshPoints 为准。
            int base = sb == null ? -1 : toInt(sb.optString("basePoints"), -1);
            String signStatus = sb == null ? "" : sb.optString("signStatus");
            if (base >= 0) {
                Log.sports("体育游乐记: 每日签到 " + ("SIGNED".equals(signStatus) ? "已签到" : "完成")
                        + " | 签到体力 +" + base + (base > 0 ? "(今日已签过则不重复加)" : ""));
            } else {
                Log.sports("体育游乐记: 每日签到已处理");
            }
        }
        // ② 连签组件(每日领体力, 类似蚂蚁庄园领饲料): 一天一次, 连签 7 天档位递增。
        claimDailySignPit();
        MtopSender.Result r = SesameSportsRpcCall.refreshPoints();
        debug("refreshPoints", describeRaw(r));
        if (r == null) {
            Log.sports("体育游乐记⚠️ 刷新体力无响应(授权 token 不可用)");
        } else if (!r.ok) {
            warn("refreshPoints", r);
            Log.sports("体育游乐记⚠️ 刷新体力失败: " + r.brief() + " | " + r.note);
        } else {
            JSONObject body = r.body();
            int p = pointsOf(body);
            int u = body == null ? unit : toInt(body.optString("singleConsumePoints"), unit);
            if (p >= 0) {
                result = p;
            }
            Log.sports("体育游乐记: 刷新结算后 体力=" + (p < 0 ? "?" : String.valueOf(p))
                    + " 单次消耗=" + u
                    + (points >= 0 && p >= 0 ? "(本次结算 " + (p - points) + ")" : ""));
        }
        int afterTask = supplyByTaskCenter(result >= 0 ? result : points);
        if (afterTask >= 0) {
            result = afterTask;
        }
        return result;
    }

    /**
     * 连签组件每日签到(2026-12-13 02:27 抓包实录)。
     *
     * <p>这是活动里独立于 {@code dog.common.sign} 的第二个签到: 「连签 7 天」组件, 每天奖励递增
     * (第 1 天 +300)。宿主步骤: 先 {@code messi.sign.getUserSignPits{activityId}} 拿 periodId 和
     * 今日签位状态, 再 {@code messi.sign.sign{activityId, periodId}} 落签。今天没签才签, 已签直接跳过。
     */
    private void claimDailySignPit() {
        final int activityId = toInt(SesameSportsRpcCall.SIGN_ACTIVITY_DOG, -1);
        if (activityId <= 0) {
            return;
        }
        MtopSender.Result r = SesameSportsRpcCall.signPits(SesameSportsRpcCall.SIGN_ACTIVITY_DOG);
        debug("signPits", describeRaw(r));
        if (r == null || !r.ok) {
            Log.sports("体育游乐记: 连签状态读取失败(" + (r == null ? "无响应" : r.brief()) + "), 跳过");
            return;
        }
        JSONObject d = r.body();
        if (d == null) {
            return;
        }
        int periodId = d.optInt("periodId", -1);
        if (periodId <= 0) {
            Log.sports("体育游乐记: 连签未取到 periodId, 跳过");
            return;
        }
        boolean todaySigned = false;
        String todayTitle = "";
        JSONArray pits = d.optJSONArray("signPits");
        if (pits != null) {
            for (int i = 0; i < pits.length(); i++) {
                JSONObject p = pits.optJSONObject(i);
                if (p != null && p.optBoolean("isTodayPit", false)) {
                    todaySigned = p.optBoolean("signed", false);
                    todayTitle = p.optString("title", "");
                    break;
                }
            }
        }
        if (todaySigned) {
            Log.sports("体育游乐记: 连签今日已签 | " + d.optString("periodName", "")
                    + " 已签 " + d.optString("signCount", "?") + " 天");
            return;
        }
        MtopSender.Result s = SesameSportsRpcCall.doSign(activityId, periodId);
        debug("signDo", describeRaw(s));
        if (s != null && s.ok) {
            JSONObject sd = s.body();
            String got = "";
            if (sd != null) {
                JSONObject benefit = sd.optJSONObject("signBenefit");
                if (benefit != null) {
                    got = benefit.optString("title", "");
                }
            }
            Log.sports("体育游乐记: 连签成功 " + (got.isEmpty() ? (todayTitle.isEmpty() ? "" : todayTitle) : got)
                    + " | " + d.optString("periodName", "") + " 第 " + (d.optInt("signCount", 0) + 1) + " 天");
        } else {
            Log.sports("体育游乐记: 连签失败(" + (s == null ? "无响应" : s.brief() + " | " + s.note) + ")");
        }
    }

    /** 任务中心盘点 + 自动完成浏览类任务 + 可选领取; 返回领取后的体力, 取不到 -1。 */    private int supplyByTaskCenter(int beforePoints) {
        MtopSender.Result r = SesameSportsRpcCall.taskModuleInfo();
        debug("taskModuleInfo", describeRaw(r));
        if (r == null || !r.ok) {
            warn("taskModuleInfo", r);
            Log.sports("体育游乐记: 任务中心读取失败("
                    + (r == null ? "无响应" : r.brief() + " | " + r.note) + "), 跳过任务体力盘点");
            return -1;
        }
        List<SesameSportsRpcCall.TaskItem> tasks = SesameSportsRpcCall.parseTasks(r);
        if (tasks.isEmpty()) {
            Log.sports("体育游乐记: 任务中心暂无任务");
            return -1;
        }
        logTaskInventory(r, tasks, "任务中心");
        // 行动前快照: 只用于跑完后核对「服务端到底认没认」, 不参与决策
        List<SesameSportsRpcCall.TaskItem> beforeTasks = new ArrayList<>(tasks);

        // 3.1) 未完成的任务, 两条路分开做:
        //   a) 纯接口类(BROWSE_PAGE/LINK_CLICK): preDone 即可, 不跳页;
        //   b) 外部页类(BROWSE_EXTERNAL_PAGE): 2026-12-13 01:46 实证 —— 用户点「去完成」后宿主只发
        //      preDone(带 extendParams: chn + dis-point), 然后真的把目标小程序打开让页面加载,
        //      服务端据此判完成; 纯接口补不上。所以要真打开 + 停够秒数 + 自动返回。
        int completedByApi = 0;
        int completedByJump = 0;
        if (autoDoTasks) {
            completedByApi = completeBrowsableTasks(tasks);
        }
        // 外部页类任务统一走「真 Nebula 容器 + 窗口隐形」。
        // 2026-12-13 实测结论: 这是目前唯一能被服务端计数的打开方式, 同时因为窗口全屏透明 +
        // 不挡触摸, 用户看不到也不用切前台。旧的 startActivity 抢前台、后台不可见 WebView
        // 两条路都已证伪(后者 8 个版本 20+ 任务服务端计数 0), 相关开关已从配置页移除。
        if (autoDoTasks) {
            completedByJump = completeExternalByCombo(tasks, maxTaskPerRun);
        }
        if (completedByApi + completedByJump > 0) {
            // 服务端落库有延迟: 刚做完立刻刷新经常还是"未完成", 导致当轮领不到体力。
            // 这里等一会儿再拉, 让完成状态先落库, 再进领奖流程。
            TimeUtil.sleep(15000L);
            MtopSender.Result refreshed = SesameSportsRpcCall.taskModuleInfo();
            debug("taskModuleInfo:afterDone", describeRaw(refreshed));
            if (refreshed != null && refreshed.ok) {
                r = refreshed;
                tasks = SesameSportsRpcCall.parseTasks(r);
                logTaskInventory(r, tasks, "完成任务后刷新");
                logServerVerdict(beforeTasks, tasks);
            }
        }

        List<SesameSportsRpcCall.TaskItem> claimable = new ArrayList<>();
        int pending = 0;
        int pendingPoints = 0;
        for (SesameSportsRpcCall.TaskItem task : tasks) {
            if (!task.claimed() && task.done()) {
                pending++;
                pendingPoints += task.reward;
                claimable.add(task);
            }
        }
        if (claimable.isEmpty()) {
            return -1;
        }
        if (!claimTaskReward) {
            Log.sports("体育游乐记: 有 " + pending + " 个任务已完成但未领取(约" + pendingPoints
                    + "体力), 请在活动页/任务中心点「领取」, 领取后重跑本任务即可用掉这些体力");
            return -1;
        }
        int gotPoints = 0;
        int gotKabi = 0;
        int failed = 0;
        for (SesameSportsRpcCall.TaskItem task : claimable) {
            MtopSender.Result claim = SesameSportsRpcCall.claimTaskReward(task.taskId);
            debug("claim:" + task.taskId, describeRaw(claim));
            if (claim != null && claim.ok) {
                int p = SesameSportsRpcCall.claimedPoints(claim);
                int k = SesameSportsRpcCall.claimedKabi(claim);
                if (p > 0) {
                    gotPoints += p;
                }
                if (k > 0) {
                    gotKabi += k;
                }
                Log.sports("体育游乐记: 已领取任务奖励 " + (p >= 0 ? p + "体力" : "?")
                        + (k > 0 ? " + " + k + "卡币" : "") + "(" + task.title + ", 任务卡面额 "
                        + task.reward + "体力; 连续任务按档发放)");
                TimeUtil.sleep(1500L);
            } else if (SesameSportsRpcCall.isAlreadyClaimed(claim)) {
                Log.sports("体育游乐记: 任务已领取过, 跳过(" + task.title + ")");
            } else {
                failed++;
                warn("claim", claim);
                Log.sports("体育游乐记⚠️ 领取任务奖励失败(" + task.title + "): "
                        + (claim == null ? "无响应" : claim.brief() + " | " + claim.note));
            }
        }
        if (claimable.size() > 1) {
            Log.sports("体育游乐记: 本轮领奖合计 " + gotPoints + "体力"
                    + (gotKabi > 0 ? " + " + gotKabi + "卡币" : "")
                    + (failed > 0 ? ", 失败 " + failed + " 个(详见模块日志)" : ""));
        }
        MtopSender.Result again = SesameSportsRpcCall.refreshPoints();
        debug("refreshPoints2", describeRaw(again));
        if (again != null && again.ok) {
            int p = pointsOf(again.body());
            if (p >= 0) {
                Log.sports("体育游乐记: 领取后再结算 体力=" + p);
                return p;
            }
        }
        if (beforePoints >= 0 && gotPoints > 0) {
            int estimated = beforePoints + gotPoints;
            Log.sports("体育游乐记: 领取后再结算接口未返回体力, 按 领前" + beforePoints + "+领取"
                    + gotPoints + " 估算为 " + estimated);
            return estimated;
        }
        return -1;
    }

    /**
     * 服务端裁决: 对比跑之前/跑之后的 finishCount, 只把服务端真的记了数的算完成。
     *
     * <p>为什么必须有这一步: 浏览类任务的 done 接口会返回 SUCCESS, 但外部跳转/后台访问这类
     * 「动作做了、服务端没认」的情况也常见, 日志里一味打「✅ 完成」会让人以为做了实际没做。
     * 这里如实区分「接口报告成功」和「服务端已计数」。
     */
    private void logServerVerdict(List<SesameSportsRpcCall.TaskItem> before,
                                  List<SesameSportsRpcCall.TaskItem> after) {
        if (before == null || after == null || before.isEmpty()) {
            return;
        }
        java.util.Map<String, SesameSportsRpcCall.TaskItem> now = new java.util.HashMap<>();
        for (SesameSportsRpcCall.TaskItem t : after) {
            now.put(t.taskId, t);
        }
        int counted = 0;
        StringBuilder list = new StringBuilder();
        for (SesameSportsRpcCall.TaskItem old : before) {
            if (old.done() || old.claimed()) {
                continue;
            }
            SesameSportsRpcCall.TaskItem cur = now.get(old.taskId);
            if (cur == null) {
                continue;
            }
            boolean gained = cur.finishCount > old.finishCount || cur.done();
            if (gained) {
                counted++;
                if (list.length() < 300) {
                    list.append(list.length() > 0 ? "、" : "").append(old.title);
                }
            }
        }
        if (counted > 0) {
            Log.sports("体育游乐记: 服务端已计数 " + counted + " 个任务(" + list + ")");
        } else {
            Log.sports("体育游乐记: 本次没有任务被服务端计数(接口成功≠已计数, 任务中心仍全部未完成)");
        }
    }

    /** 打印任务中心盘点, 便于真机核对 29 个任务的类型与待领取数量。 */
    private void logTaskInventory(MtopSender.Result r, List<SesameSportsRpcCall.TaskItem> tasks, String prefix) {
        int pending = 0;
        int pendingPoints = 0;
        int claimed = 0;
        int todo = 0;
        int todoPoints = 0;
        for (SesameSportsRpcCall.TaskItem task : tasks) {
            if (task.claimed()) {
                claimed++;
            } else if (task.done()) {
                pending++;
                pendingPoints += task.reward;
            } else {
                todo++;
                todoPoints += task.reward;
            }
        }
        Log.sports("体育游乐记: " + prefix + " " + tasks.size() + " 个任务(今日已完成 "
                + SesameSportsRpcCall.finishedToday(r) + " 个) | 已完成待领取 " + pending + " 个(约"
                + pendingPoints + "体力) | 已领取 " + claimed + " 个 | 未完成 " + todo + " 个(约"
                + todoPoints + "体力)");
        for (SesameSportsRpcCall.TaskItem task : tasks) {
            Log.debug("[" + TAG + "] task " + task + " url=" + task.jumpUrl());
            Log.debug("[" + TAG + "] taskData " + task.taskId + " => " + truncate(task.rawData, 600));
            Log.debug("[" + TAG + "] taskRaw " + task.taskId + " => " + truncate(task.rawTask, 1200));
        }
    }

    /**
     * 自动完成浏览/点击/回首页类任务。
     *
     * <p>真机任务中心的任务类型: BROWSE_PAGE(浏览商品 5/15s)、BROWSE_EXTERNAL_PAGE(外部页面 3s)、
     * LINK_CLICK(点击 3s)、MINI_APP_INDEX_VISIT(从支付宝首页回来)。这些任务都是
     * 「preDone → 停留 → done」模型; 下单类和多日游玩类不碰。
     */
    /**
     * 自动完成外部页类任务(BROWSE_EXTERNAL_PAGE)。
     *
     * <p>2026-12-13 01:46 真机实证: 用户在任务面板点「去完成」时, 宿主只做两件事 ——
     * 发 {@code preDone}(带 extendParams: chn + dis-point), 然后真的把 notFinishLink 拉起让页面加载。
     * 之后服务端就认了(37227/38956 当场变已完成, 模块随后 grant 领奖成功)。宿主全程不调 done。
     *
     * <p>所以这里照抄宿主: preDone → 拉起链接 → 停够秒数 → 自动返回。
     * 注意会短暂切前台, 是这类任务唯一被服务端认可的方式。
     */
    private int completeExternalByCombo(List<SesameSportsRpcCall.TaskItem> tasks, int maxCount) {
        // 整个流程期间打开的所有 H5 容器都隐形(全屏透明 + 不挡触摸), 流程结束立即恢复,
        // 用户之后自己开页面不受影响。
        SesameSportsWindow.setRunning(true);
        try {
            return completeExternalByComboInner(tasks, maxCount);
        } finally {
            SesameSportsWindow.setRunning(false);
        }
    }

    private int completeExternalByComboInner(List<SesameSportsRpcCall.TaskItem> tasks, int maxCount) {
        int attempted = 0;
        int reported = 0;
        for (SesameSportsRpcCall.TaskItem task : tasks) {
            if (attempted >= maxCount) {
                break;
            }
            if (!task.online || task.done() || task.claimed()) {
                continue;
            }
            if (!canJumpComplete(task)) {
                continue;
            }
            List<String> urls = jumpTargets(task);
            if (urls.isEmpty()) {
                continue;
            }
            attempted++;
            Log.sports("体育游乐记🎯 打开任务页: " + task.title + "(任务 " + task.taskId + ")"
                    + (urls.size() > 1 ? " 共 " + urls.size() + " 个链接" : ""));
            MtopSender.Result pre = SesameSportsRpcCall.preDoneTask(task.taskId);
            debug("preDone:jump:" + task.taskId, describeRaw(pre));
            if (pre == null || !pre.ok) {
                Log.sports("体育游乐记⚠️ 任务开始上报失败(" + task.title + "), 跳过打开");
                continue;
            }
            // 关键第二步: 带 backwardTaskId 拉一次任务中心, 给服务端打上「正在做这条任务」的归因标记。
            // 抓包实录里宿主 preDone 之后紧跟着就发这一条, 少了它页面打开了也不算。
            MtopSender.Result mark = SesameSportsRpcCall.taskModuleInfoBackward(task.taskId);
            debug("backward:" + task.taskId, describeRaw(mark));
            // 关键第三步(2026-12-13 抓包实证): done 只对 BROWSE_PAGE 类型放行
            // (34080/37059 SUCCESS, 其余类型一律 NOT_SUPPORT_CURRENT_REQUEST)。
            // BROWSE_PAGE 不需要打开页面、不需要曝光埋点, 直接静默 done 就计数。
            // 之前按 jumpUrl 判断 browseRewards 是错的, 会漏掉 light.m.taobao.com 等同类任务。
            if ("BROWSE_PAGE".equals(task.type)) {
                int apiWait = (task.browseTime > 0 ? task.browseTime : 3) * 1000 + 600;
                TimeUtil.sleep(apiWait);
                MtopSender.Result done = SesameSportsRpcCall.doneTaskWithSpm(task.taskId);
                debug("done:" + task.taskId, describeRaw(done));
                if (done != null && done.ok) {
                    reported++;
                    Log.sports("体育游乐记✅ 静默完成(未跳页): " + task.title + "(任务 " + task.taskId + ")");
                    TimeUtil.sleep(700L);
                    continue;
                }
                Log.sports("体育游乐记: 静默完成未通过(" + (done == null ? "无响应" : done.brief())
                        + "), 回退打开页面: " + task.title);
            }
            // 「从支付宝首页回来」(MINI_APP_INDEX_VISIT): 有专门的静默接口,
            // 服务端直接据此计数, 不需要真做「活动页→首页→活动页」三段往返。
            if ("MINI_APP_INDEX_VISIT".equals(task.type)) {
                MtopSender.Result visit = SesameSportsRpcCall.miniAppIndexVisit();
                debug("visit:" + task.taskId, describeRaw(visit));
                if (visit != null && visit.ok) {
                    reported++;
                    Log.sports("体育游乐记✅ 静默完成(首页返回): " + task.title + "(任务 " + task.taskId + ")");
                } else {
                    Log.sports("体育游乐记⚠️ 首页返回静默失败: " + task.title);
                }
                TimeUtil.sleep(800L);
                continue;
            }
            // 点商品类(ITEM_CLICK_TASK): 靠 itemclick 逐件上报累计 hasClickItemNum,
            // 不需要真打开商品页。2026-12-14 抓包: goodsad.getAds(moduleId=505) 拿商品,
            // 再逐件 itemclick(strItemId), 直到 needClickItemNum 或商品耗尽。
            if ("ITEM_CLICK_TASK".equals(task.type)) {
                reported += completeItemClickTask(task);
                continue;
            }
            // 其余浏览/点击类任务(2026-12-13 用户指定): 放弃真实跳转,
            // 纯后台模拟「点击→等待→返回」的 mtop 时序, 不再启动任何页面。
            // preDone 和第一次 backward 已在上方发过, 这里等够 browseTime 后补一次 backward(返回),
            // 再拉任务中心确认服务端是否计数。
            int silentWait = (task.browseTime > 0 ? task.browseTime : 3) * 1000 + 2500;
            TimeUtil.sleep(silentWait);
            SesameSportsRpcCall.taskModuleInfoBackward(task.taskId);
            TimeUtil.sleep(900L);
            if (isTaskCounted(task.taskId)) {
                reported++;
                Log.sports("体育游乐记✅ 静默完成(模拟点击等待返回): " + task.title + "(任务 " + task.taskId + ")");
            } else {
                Log.sports("体育游乐记⚠️ 静默模拟未计数: " + task.title + "(任务 " + task.taskId + ")");
            }
        }
        if (attempted > 0) {
            Log.sports("体育游乐记: 本轮打开任务页 " + attempted + " 个 | 成功打开 " + reported + " 个");
        }
        return reported;
    }

    /**
     * 点商品类任务(ITEM_CLICK_TASK)的静默完成: 拉购物车商品列表 → 逐件
     * report.click(埋点) + itemclick(任务上报), 服务端按 hasClickItemNum 累计。
     * 全程不打开任何页面。
     */
    private int completeItemClickTask(SesameSportsRpcCall.TaskItem task) {
        int need = 5;
        try {
            JSONObject data = StringUtil.isEmpty(task.rawData) ? null : new JSONObject(task.rawData);
            int n = data == null ? 0 : data.optInt("onceDoneTaskNeedClickItemNum", 0);
            if (n > 0) {
                need = n;
            }
        } catch (Throwable ignore) {
        }
        JSONObject body = SesameSportsRpcCall.goodsAdBody();
        JSONArray items = body == null ? null : body.optJSONArray("goodsAdItems");
        if (items == null || items.length() == 0) {
            Log.sports("体育游乐记⚠️ 点商品拿不到商品列表: " + task.title + "(任务 " + task.taskId + ")");
            return 0;
        }
        String tabId = "";
        JSONObject tabList = body.optJSONObject("tabList");
        if (tabList != null) {
            tabId = tabList.optString("tabId", "");
        }
        // 抓包: 每次点击都是 report.click → itemclick 配对, 间隔约 2 秒。
        int clicked = 0;
        for (int i = 0; i < items.length() && clicked < need; i++) {
            JSONObject item = items.optJSONObject(i);
            String itemId = item == null ? "" : item.optString("strItemId", "");
            if (StringUtil.isEmpty(itemId)) {
                continue;
            }
            MtopSender.Result rc = SesameSportsRpcCall.goodsAdReportClick(
                    task.taskId, item, "505", tabId, "a21i0.47045326", i + 3);
            debug("report.click:" + task.taskId, describeRaw(rc));
            MtopSender.Result r = SesameSportsRpcCall.itemClickTask(task.taskId, itemId, "CPS");
            debug("itemclick:" + task.taskId, describeRaw(r));
            if (r != null && r.ok) {
                clicked++;
                Log.sports("体育游乐记🎯 点商品 " + clicked + "/" + need + ": " + task.title
                        + "(任务 " + task.taskId + ")");
                TimeUtil.sleep(2200L);
            } else {
                Log.sports("体育游乐记⚠️ 点商品失败(" + (r == null ? "无响应" : r.brief())
                        + "): " + task.title);
            }
        }
        TimeUtil.sleep(900L);
        if (isTaskCounted(task.taskId)) {
            Log.sports("体育游乐记✅ 静默完成(点商品): " + task.title + "(任务 " + task.taskId + ")");
            return 1;
        }
        Log.sports("体育游乐记⚠️ 点商品未计数: " + task.title + "(任务 " + task.taskId
                + ", 点 " + clicked + "/" + need + ")");
        return 0;
    }

    /** 静默打开详情后, 重新拉任务中心看该任务 finishCount 是否已达标。 */
    private boolean isTaskCounted(String taskId) {
        MtopSender.Result r = SesameSportsRpcCall.taskModuleInfo();
        for (SesameSportsRpcCall.TaskItem t : SesameSportsRpcCall.parseTasks(r)) {
            if (taskId.equals(t.taskId)) {
                return t.done();
            }
        }
        return false;
    }

    /** 哪些任务必须真打开页面才会被服务端计数: 外部页 / 站内浏览页 / 点商品类 / 往返首页类。 */
    private boolean canJumpComplete(SesameSportsRpcCall.TaskItem task) {
        if (!task.online || task.done() || task.claimed()) {
            return false;
        }
        switch (task.type) {
            case "BROWSE_EXTERNAL_PAGE":
            case "BROWSE_PAGE":
            case "ITEM_CLICK_TASK":
            case "MINI_APP_INDEX_VISIT":
                return true;
            default:
                return false;
        }
    }

    /**
     * 这条任务要打开的链接。
     *
     * <p>点商品类(ITEM_CLICK_TASK)没有单一落地页, 要依次打开 taskData.cartClickShops 里的 5 个商品页,
     * 服务端按 hasClickItemNum 记进度; 其余类型直接用 notFinishLink。
     */
    private List<String> jumpTargets(SesameSportsRpcCall.TaskItem task) {
        List<String> out = new ArrayList<>();
        if ("ITEM_CLICK_TASK".equals(task.type)) {
            try {
                JSONObject data = StringUtil.isEmpty(task.rawData) ? null : new JSONObject(task.rawData);
                JSONArray shops = data == null ? null : data.optJSONArray("cartClickShops");
                if (shops != null) {
                    for (int i = 0; i < shops.length(); i++) {
                        JSONObject shop = shops.optJSONObject(i);
                        String u = shop == null ? "" : shop.optString("shopUrl", "");
                        if (!StringUtil.isEmpty(u)) {
                            out.add(u);
                        }
                    }
                }
            } catch (Throwable t) {
                Log.err(TAG, "jumpTargets err", t);
            }
            return out;
        }
        String url = task.jumpUrl();
        if (!StringUtil.isEmpty(url)) {
            out.add(decorateTaskUrl(url, task));
        }
        return out;
    }

    /**
     * 给任务链接补齐归因参数。
     *
     * <p>2026-12-13 05:47 抓包对照(关键):
     * <ul>
     *   <li>能计数的 37059, 链接自带 {@code &asTaskId=37059&asTaskType=BROWSE_PAGE
     *       &spm=a21i0.28763914.tasklist.37059&chn=alipay.zfbsy.gg}, 页面发出 595 条
     *       {@code wgo.mmstat.com/alisports.game.browse-play} 曝光;</li>
     *   <li>不计数的 34080, 链接只有 {@code ?wh_ttid=phone&activityCode=...}, 上面四个参数全缺,
     *       页面发出的埋点里根本没有任务号, 服务端无从归因(该任务埋点抓到 0 条)。</li>
     * </ul>
     * 所以打开前按宿主同样的格式补上, 让页面自己把任务号带进埋点。
     */
    private String decorateTaskUrl(String url, SesameSportsRpcCall.TaskItem task) {
        if (StringUtil.isEmpty(url) || !url.startsWith("http")) {
            return url;
        }
        if (url.contains("asTaskId=")) {
            return url;
        }
        String sep = url.contains("?") ? "&" : "?";
        return url + sep
                + "asTaskId=" + task.taskId
                + "&asTaskType=" + task.type
                + "&spm=a21i0.28763914.tasklist." + task.taskId
                + "&chn=" + SesameSportsRpcCall.CHN;
    }

    private int completeBrowsableTasks(List<SesameSportsRpcCall.TaskItem> tasks) {
        int max = maxTaskPerRun;
        int attempted = 0;
        int reported = 0;
        int hardFailed = 0;
        int skipped = 0;
        for (SesameSportsRpcCall.TaskItem task : tasks) {
            if (!task.autoCompletable()) {
                if (task.online && !task.done() && !task.claimed()) {
                    skipped++;
                }
                continue;
            }
            if (attempted >= max) {
                Log.sports("体育游乐记: 已达单轮任务保护上限(" + max + " 个), 剩余任务下次继续");
                break;
            }
            attempted++;
            Log.sports("体育游乐记🎯 上报任务: " + task.title + "(" + task.type + ", 浏览"
                    + (task.browseTime > 0 ? task.browseTime : 3) + "秒, 任务 " + task.taskId + ")");
            // 2026-12-13 01:26 抓包定论: 宿主点「去完成」时只发 preDone(带 extendParams: chn + dis-point),
            // **不发 done**; 之后靠 dis-point 埋点计时由服务端判定完成。done 无论哪个前缀都必失败, 属噪音, 去掉。
            MtopSender.Result pre = SesameSportsRpcCall.preDoneTask(task.taskId);
            debug("preDone:" + task.taskId, describeRaw(pre));
            if (pre != null && pre.ok) {
                reported++;
                Log.sports("体育游乐记: 已上报 " + task.title + "(" + task.taskId + "), 已开始计时");
            } else {
                hardFailed++;
                Log.sports("体育游乐记⚠️ 任务开始上报失败(" + task.title + "): "
                        + (pre == null ? "无响应" : pre.brief() + " | " + pre.note));
            }
            TimeUtil.sleep(task.browseWaitMs());
            TimeUtil.sleep(700L);
        }
        if (attempted > 0) {
            Log.sports("体育游乐记: 本轮上报 " + attempted + " 个任务 | 开始计时 " + reported
                    + " 个" + (hardFailed > 0 ? " | 上报失败 " + hardFailed + " 个" : "")
                    + " | 服务端判定结果见下");
        }
        if (skipped > 0) {
            Log.sports("体育游乐记: 跳过 " + skipped + " 个需真实下单/连续多日游玩的任务");
        }
        return reported;
    }

    // ═══════════════════════ 天天开蚌 / 天天挖矿 ═══════════════════════

    /**
     * 天天开蚌: signInfo 只是看今天还有没有蚌可开, 真正的动作是 sign(签到) + autoopen(开蚌)。
     *
     * <p>这两个接口 2026-12-13 抓包确认: 请求体只有 {@code {"chn":"alipay.zfbsy.gg"}},
     * 不带任何页面曝光参数, 纯服务端会话, 因此可以完全不碰前台。
     */
    private void playClam() {
        try {
            MtopSender.Result info = SesameSportsRpcCall.clamSignInfo();
            debug("clamSignInfo", describeRaw(info));
            MtopSender.Result sign = SesameSportsRpcCall.clamSign();
            debug("clamSign", describeRaw(sign));
            TimeUtil.sleep(900L);
            MtopSender.Result open = SesameSportsRpcCall.clamAutoOpen();
            debug("clamAutoOpen", describeRaw(open));
            Log.sports("体育游乐记🦪 天天开蚌: 签到=" + signNote(sign) + " | 开蚌=" + resultNote(open));
            TimeUtil.sleep(900L);
        } catch (Throwable t) {
            Log.err(TAG, "playClam err", t);
        }
    }

    /**
     * 天天挖矿: index 取矿场状态 → sign 签到 → realtimeinfo 收矿。
     *
     * <p>三个接口请求体都是 {@code {}}, 同样不依赖页面曝光。
     */
    private void playMining() {
        try {
            MtopSender.Result idx = SesameSportsRpcCall.miningIndex();
            debug("miningIndex", describeRaw(idx));
            MtopSender.Result sign = SesameSportsRpcCall.miningSign();
            debug("miningSign", describeRaw(sign));
            TimeUtil.sleep(900L);
            MtopSender.Result real = SesameSportsRpcCall.miningRealtime();
            debug("miningRealtime", describeRaw(real));
            Log.sports("体育游乐记⛏️ 天天挖矿: 签到=" + signNote(sign) + " | 收矿=" + resultNote(real));
            TimeUtil.sleep(900L);
        } catch (Throwable t) {
            Log.err(TAG, "playMining err", t);
        }
    }

    /**
     * 周周刮刮乐: 先只做状态探测。
     *
     * <p>这个活动在乐游记左侧入口, 任务不挂在主任务中心的 groups 里, 所以之前一直没被遍历到。
     * 接口名已从抓包确认存在, 但返回结构还没拿到, 先把原始返回打到模块日志, 下一步再接领取逻辑。
     */
    private void probeScratch() {
        try {
            MtopSender.Result idx = SesameSportsRpcCall.scratchIndex();
            debug("scratchIndex", describeRaw(idx));
            if (idx == null) {
                Log.sports("体育游乐记🎰 周周刮刮乐: 无响应");
                return;
            }
            if (!idx.ok) {
                Log.sports("体育游乐记🎰 周周刮刮乐: " + idx.brief() + " | " + idx.note);
                return;
            }
            JSONObject body = idx.body();
            String text = body == null ? "{}" : body.toString();
            Log.sports("体育游乐记🎰 周周刮刮乐状态: "
                    + (text.length() > 600 ? text.substring(0, 600) + "…" : text));
        } catch (Throwable t) {
            Log.err(TAG, "probeScratch err", t);
        }
    }

    private static String resultNote(MtopSender.Result r) {
        if (r == null) {
            return "无响应";
        }
        return r.ok ? "成功" : r.brief();
    }

    /**
     * 签到类接口的结果说明。
     *
     * <p>2026-12-13 实测: 当天已签过时服务端返回 {@code ret=["SIGNED::明日再来"]},
     * 这不是失败, 是"今天已经签过了", 不能记成失败误导排查。
     */
    private static String signNote(MtopSender.Result r) {
        if (r == null) {
            return "无响应";
        }
        if (r.ok) {
            return "成功";
        }
        String brief = r.brief();
        if (brief != null && (brief.contains("SIGNED") || brief.contains("明日再来")
                || brief.contains("已签"))) {
            return "今日已签";
        }
        return brief;
    }

    /** 自己把主文档拉下来, 用于注入 bridge; 失败返回 null 交给 WebView 原生加载。 */
    private static String fetchHtml(String url, String ua) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(10000);
            c.setReadTimeout(15000);
            c.setInstanceFollowRedirects(true);
            if (ua != null) {
                c.setRequestProperty("User-Agent", ua);
            }
            c.setRequestProperty("Accept",
                    "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8");
            c.setRequestProperty("Accept-Language", "zh-CN,zh;q=0.9");
            try {
                String ck = android.webkit.CookieManager.getInstance().getCookie(url);
                if (ck != null && ck.length() > 0) {
                    c.setRequestProperty("Cookie", ck);
                }
            } catch (Throwable ignored) {
            }
            int code = c.getResponseCode();
            if (code < 200 || code >= 400) {
                return null;
            }
            InputStream in = c.getInputStream();
            ByteArrayOutputStream bo = new ByteArrayOutputStream(16384);
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                bo.write(buf, 0, n);
                if (bo.size() > 4 * 1024 * 1024) {
                    break;
                }
            }
            in.close();
            return new String(bo.toByteArray(), "UTF-8");
        } catch (Throwable t) {
            Log.debug("[Sports] fetchHtml err: " + t);
            return null;
        } finally {
            if (c != null) {
                try {
                    c.disconnect();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    /**
     * 用 alipays:// 或 https:// 链接拉起目标页。
     *
     * <p>2026-12-13 05:37 实测: 直接把 https 链接丢给 {@code ACTION_VIEW}, 会被系统浏览器接管,
     * 页面没有支付宝登录态, aplus 埋点算不出有效曝光, 服务端不计数(34080 / 40188 都栽在这)。
     * 宿主自己的写法是包一层 {@code alipays://platformapi/startapp?appId=20000067&url=<encoded>},
     * 走支付宝内置 H5 容器, 这样 cookie / cna / aliuid 都是当前账号的。
     */
    private boolean openUrl(String url, String what) {
        if (StringUtil.isEmpty(url)) {
            return false;
        }
        try {
            Context ctx = ApplicationHook.getContext();
            if (ctx == null) {
                return false;
            }
            String target = url;
            if (url.startsWith("http://") || url.startsWith("https://")) {
                target = "alipays://platformapi/startapp?appId=20000067&url="
                        + android.net.Uri.encode(url);
            }
            Intent intent = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(target));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            // 声明「接下来这个容器请隐形」: 容器 onResume 之前会把窗口改成全屏透明 + 不挡触摸
            SesameSportsWindow.arm();
            ctx.startActivity(intent);
            Log.debug("[" + TAG + "] open " + what + " => " + target);
            return true;
        } catch (Throwable t) {
            Log.err(TAG, "openUrl err:" + url, t);
            return false;
        }
    }

    // ═══════════════════════════ 前进 ═══════════════════════════

    /** 把一条城市记录跑到体力不足 / 城市走完 / 打满安全上限。 */
    private DrainResult drain(Record rec, int budget, int unit, int startBalance) {
        DrainResult out = new DrainResult();
        int balance = startBalance;
        for (int i = 0; i < budget; i++) {
            if (balance >= 0 && balance < unit) {
                out.stopByPoints = true;
                Log.sports("体育游乐记: 体力不足(" + balance + " < " + unit + "), 停止前进");
                break;
            }
            MtopSender.Result r = SesameSportsRpcCall.forward(rec.playingId);
            if (r == null) {
                out.hardFail = true;
                Log.sports("体育游乐记⚠️ " + rec.label() + " 前进失败: 无响应(授权 token 不可用)");
                break;
            }
            if (r.ok) {
                out.done++;
                rec.drained++;
                JSONObject body = r.body();
                JSONObject info = body == null ? null : body.optJSONObject("userPointsInfo");
                if (info != null) {
                    // 抓包实测: forward 返回的 points 是「本次消耗前」的余额, 所以要再扣一次 unit
                    int before = toInt(info.optString("points"), -1);
                    if (before >= 0) {
                        balance = before - unit;
                    } else if (balance >= 0) {
                        balance -= unit;
                    }
                    String forwardPoints = info.optString("forwardPoints");
                    if (!StringUtil.isEmpty(forwardPoints)) {
                        out.lastState = "站点进度+" + forwardPoints;
                    }
                } else if (balance >= 0) {
                    balance -= unit;
                }
                debug("forward:" + rec.playingId, describeRaw(r));
                if (out.done % CALIBRATE_EVERY == 0) {
                    // 周期性校准: 体力余额以服务端为准, 顺带看该城市是否走完
                    MtopSender.Result cal = SesameSportsRpcCall.index();
                    debug("calibrate", describeRaw(cal));
                    if (cal != null && cal.ok) {
                        int p = pointsOf(cal.body());
                        if (p >= 0) {
                            balance = p;
                            out.calibrated = true;
                        }
                        JSONObject calPlaying = cal.body() == null ? null
                                : cal.body().optJSONObject("playingIndexResult");
                        double progress = calPlaying == null ? -1 : calPlaying.optDouble("progress", -1);
                        String site = calPlaying == null ? "" : calPlaying.optString("currentSiteName");
                        out.lastState = "体力=" + (p < 0 ? "?" : String.valueOf(p))
                                + (StringUtil.isEmpty(site) ? "" : " 站点=" + site)
                                + (progress < 0 ? "" : " 进度=" + percent(progress));
                        if (progress >= 1.0d) {
                            rec.finished = true;
                            out.recordFinished = true;
                            Log.sports("体育游乐记: " + rec.label() + " 已走完全程");
                            break;
                        }
                    }
                }
            } else if (r.isDailyLimit()) {
                out.reachedLimit = true;
                rec.finished = true;
                Log.sports("体育游乐记: " + rec.label() + " 已达服务端上限(本次前进 " + out.done + " 次)");
                debug("forward:limit:" + rec.playingId, describeRaw(r));
                break;
            } else if (r.isPointsNotEnough()) {
                out.stopByPoints = true;
                Log.sports("体育游乐记: " + rec.label() + " 前进被拒(体力不足): " + r.brief());
                debug("forward:points:" + rec.playingId, describeRaw(r));
                break;
            } else {
                out.hardFail = true;
                warn("forward", r);
                Log.sports("体育游乐记⚠️ " + rec.label() + " 前进失败: " + r.brief() + " | " + r.note);
                debug("forward:fail:" + rec.playingId, describeRaw(r));
                break;
            }
            if (i + 1 < budget) {
                TimeUtil.sleep(randomDelay());
            }
        }
        out.balance = balance;
        if (out.done > 0) {
            Log.sports("体育游乐记: " + rec.label() + " 前进 " + out.done + " 次(消耗体力 " + out.done * unit
                    + ", 剩余体力约 " + (balance < 0 ? "?" : String.valueOf(balance)) + ")"
                    + (StringUtil.isEmpty(out.lastState) ? "" : " | " + out.lastState));
        }
        if (!out.reachedLimit && !out.stopByPoints && !out.hardFail && !out.recordFinished
                && out.done >= budget && budget > 0) {
            Log.sports("体育游乐记⚠️ " + rec.label() + " 已达单轮保护上限(" + budget
                    + " 次)但未报上限; 需要继续请调大「单轮前进次数上限」");
        }
        return out;
    }

    // ═══════════════════════════ 记录 ═══════════════════════════

    private List<Record> listRecords(String fallbackId, String fallbackCity) {
        List<Record> list = new ArrayList<>();
        MtopSender.Result r = SesameSportsRpcCall.listRecords();
        debug("listRecords", describeRaw(r));
        if (r == null || !r.ok) {
            warn("listRecords", r);
            Log.sports("体育游乐记⚠️ 城市记录拉取失败: "
                    + (r == null ? "无响应" : r.brief() + " | " + r.note));
        } else {
            JSONObject body = r.body();
            JSONArray array = body == null ? null : body.optJSONArray("result");
            if (array != null) {
                for (int i = 0; i < array.length() && list.size() < MAX_RECORDS_PER_ROUND; i++) {
                    JSONObject o = array.optJSONObject(i);
                    if (o == null) {
                        continue;
                    }
                    String id = o.optString("playingId");
                    if (StringUtil.isEmpty(id)) {
                        continue;
                    }
                    String siteName = o.optString("currentSiteName");
                    if (StringUtil.isEmpty(siteName)) {
                        siteName = lastSiteName(o.optJSONArray("siteConfig"));
                    }
                    Record rec = new Record(id, o.optString("cityName"), siteName,
                            o.optDouble("progress", -1), toLong(o.optString("usedPoints"), -1),
                            toLong(o.optString("unlockPoints"), -1), o.optBoolean("selectFlag", false));
                    list.add(rec);
                }
            }
        }
        if (list.isEmpty() && !StringUtil.isEmpty(fallbackId)) {
            // 列表拿不到时用首页的当前城市兜底, 至少还能跑当前记录
            list.add(new Record(fallbackId, fallbackCity, "", -1, -1, -1, true));
        }
        return list;
    }

    private void logRecords(List<Record> records) {
        Log.sports("体育游乐记: 城市记录 " + records.size() + " 条 | " + remainText(records));
        for (Record rec : records) {
            Log.debug("[" + TAG + "] record " + rec.playingId + " " + rec.cityName + "/" + rec.siteName
                    + " progress=" + rec.progress + " used=" + rec.usedPoints + " unlock=" + rec.unlockPoints
                    + " current=" + rec.selectFlag + " finished=" + rec.finished);
        }
    }

    private static String remainText(List<Record> records) {
        StringBuilder sb = new StringBuilder();
        for (Record rec : records) {
            if (sb.length() > 0) {
                sb.append(", ");
            }
            sb.append(rec.label());
            if (rec.finished) {
                sb.append("(已走完)");
            } else if (rec.progress >= 0) {
                sb.append("(").append(percent(rec.progress)).append(")");
            }
        }
        return sb.length() == 0 ? "-" : sb.toString();
    }

    private static String lastSiteName(JSONArray siteConfig) {
        if (siteConfig == null) {
            return "";
        }
        for (int i = siteConfig.length() - 1; i >= 0; i--) {
            JSONObject site = siteConfig.optJSONObject(i);
            if (site == null) {
                continue;
            }
            if (site.optBoolean("reachEndpoint", false)) {
                continue;
            }
            String name = site.optString("siteName");
            if (!StringUtil.isEmpty(name)) {
                return name;
            }
        }
        JSONObject first = siteConfig.optJSONObject(0);
        return first == null ? "" : first.optString("siteName");
    }

    private static int indexOf(List<Record> records, String playingId) {
        if (StringUtil.isEmpty(playingId)) {
            for (int i = 0; i < records.size(); i++) {
                if (records.get(i).selectFlag) {
                    return i;
                }
            }
            return records.isEmpty() ? -1 : 0;
        }
        for (int i = 0; i < records.size(); i++) {
            if (playingId.equals(records.get(i).playingId)) {
                return i;
            }
        }
        return records.isEmpty() ? -1 : 0;
    }

    private static List<Record> rotateFrom(List<Record> records, int start) {
        List<Record> out = new ArrayList<>();
        if (records.isEmpty()) {
            return out;
        }
        int size = records.size();
        int index = start < 0 ? 0 : start;
        for (int i = 0; i < size; i++) {
            out.add(records.get((index + i) % size));
        }
        return out;
    }

    // ═══════════════════════════ 取值工具 ═══════════════════════════

    /** 活动状态: 抓包 data 直接是字符串 "PLAYING"。 */
    private static String playStateOf(MtopSender.Result result) {
        if (result == null || !result.ok) {
            return "";
        }
        JSONObject body = result.body();
        if (body == null) {
            return "";
        }
        Object data = body.opt("data");
        if (data instanceof String) {
            return (String) data;
        }
        String text = body.optString("data");
        if (StringUtil.isEmpty(text)) {
            text = body.optString("playState");
        }
        if (StringUtil.isEmpty(text)) {
            text = body.optString("state");
        }
        return text;
    }

    /**
     * 体力: 优先 data.userPointsInfo.points, 其次 data.points。
     *
     * <p>2026-12-13 抓包修正: refreshPoints / sign 返回的是顶层 {@code {"points":"10800","singleConsumePoints":"2000"}},
     * 没有 userPointsInfo, 旧实现只认 userPointsInfo 才导致日志里一直是「体力=?」。
     */
    private static int pointsOf(JSONObject body) {
        if (body == null) {
            return -1;
        }
        JSONObject info = body.optJSONObject("userPointsInfo");
        if (info != null) {
            int p = toInt(info.optString("points"), -1);
            if (p >= 0) {
                return p;
            }
        }
        return toInt(body.optString("points"), -1);
    }

    /** 单次前进消耗的体力: data.userPointsInfo.singleConsumePoints, 缺省 2000(抓包实测)。 */
    private static int singleConsumeOf(JSONObject body) {
        if (body == null) {
            return 2000;
        }
        JSONObject info = body.optJSONObject("userPointsInfo");
        if (info == null) {
            return 2000;
        }
        int unit = toInt(info.optString("singleConsumePoints"), 2000);
        return unit <= 0 ? 2000 : unit;
    }

    private static int toInt(String text, int def) {
        if (StringUtil.isEmpty(text)) {
            return def;
        }
        try {
            return Integer.parseInt(text.trim());
        } catch (Throwable ignore) {
            return def;
        }
    }

    private static long toLong(String text, long def) {
        if (StringUtil.isEmpty(text)) {
            return def;
        }
        try {
            return Long.parseLong(text.trim());
        } catch (Throwable ignore) {
            return def;
        }
    }

    private static String percent(double ratio) {
        if (ratio < 0) {
            return "?";
        }
        return String.format(java.util.Locale.CHINA, "%.0f%%", ratio * 100);
    }

    /** 0~1 的随机比例, 用于把前进间隔打散 */
    private static double random() {
        return Math.random();
    }

    private static long randomDelay() {
        return FORWARD_INTERVAL_MIN_MS
                + (long) (random() * (FORWARD_INTERVAL_MAX_MS - FORWARD_INTERVAL_MIN_MS));
    }

    // ═══════════════════════════ 调试落盘 ═══════════════════════════

    private void debug(String label, String text) {
        if (debugDump == null) {
            debugDump = new StringBuilder();
        }
        if (debugDump.length() >= MAX_DEBUG_CHARS) {
            return;
        }
        debugDump.append("\n[").append(label).append("] ").append(truncate(text, 900));
    }

    private void warn(String label, MtopSender.Result result) {
        debugWarnCount++;
        debug("warn:" + label, describeRaw(result));
    }

    private static String describeRaw(MtopSender.Result r) {
        if (r == null) {
            return "null";
        }
        return "ok=" + r.ok + " ret=" + r.retText + " code=" + r.retCode
                + " reason=" + r.failReason + " note=" + r.note
                + " data=" + truncate(String.valueOf(r.data), 700);
    }

    /**
     * 把本轮请求参数/响应/反射落点转储到文件, 便于真机定位(尤其是 wua/asac 是否被宿主自动注入、
     * 以及任务体力领取接口是否可用)。有异常时才在模块日志里提示文件位置, 正常轮次静默落盘。
     */
    private void flushDebug(int totalForward, int switched, int points) {
        if (debugDump == null || debugDump.length() == 0) {
            return;
        }
        try {
            File dir = logDir();
            if (dir == null) {
                return;
            }
            if (!dir.exists() && !dir.mkdirs()) {
                return;
            }
            File file = new File(dir, FLAG_DEBUG_FILE);
            StringBuilder sb = new StringBuilder();
            sb.append("\n===== ")
                    .append(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date()))
                    .append(" 体育游乐记 | 前进=").append(totalForward).append(" 切换城市=").append(switched)
                    .append(" 剩余体力=").append(points)
                    .append(" 开关[自动领体力=").append(autoGainPoints)
                    .append(", 自动做任务=").append(autoDoTasks)
                    .append(", 自动换城市=").append(autoSwitchRecord)
                    .append(", 单轮上限=").append(maxForwardPerRun).append("] =====");
            sb.append(debugDump);
            FileOutputStream fos = new FileOutputStream(file, true);
            try {
                OutputStreamWriter writer = new OutputStreamWriter(fos, "UTF-8");
                writer.write(sb.toString());
                writer.flush();
            } finally {
                fos.close();
            }
            if (debugWarnCount > 0) {
                Log.sports("体育游乐记: 本轮有 " + debugWarnCount + " 处异常, 排障转储 → " + file.getAbsolutePath());
            }
        } catch (Throwable t) {
            Log.err(TAG, "flushDebug err:", t);
        }
    }

    /** 优先写到模块日志目录, 拿不到时退化到应用私有目录。 */
    private static File logDir() {
        try {
            File dir = FileUtil.LOG_DIRECTORY_FILE;
            if (dir != null) {
                return dir;
            }
        } catch (Throwable ignore) {
        }
        Context ctx = ApplicationHook.getContext();
        if (ctx == null) {
            return null;
        }
        File dir = ctx.getExternalFilesDir(null);
        if (dir == null) {
            dir = ctx.getFilesDir();
        }
        return dir;
    }

    private static String truncate(String text, int max) {
        if (text == null) {
            return "";
        }
        return text.length() > max ? text.substring(0, max) + "..." : text;
    }

    // ═══════════════════════════ 内部模型 ═══════════════════════════

    /** 一条城市游玩记录。 */
    private static final class Record {

        final String playingId;
        final String cityName;
        final String siteName;
        /** 0~1, 抓包字段 progress; <0 表示未知 */
        final double progress;
        final long usedPoints;
        final long unlockPoints;
        final boolean selectFlag;

        int drained;
        /** 已走完 / 已达服务端上限 */
        boolean finished;

        Record(String playingId, String cityName, String siteName, double progress, long usedPoints,
               long unlockPoints, boolean selectFlag) {
            this.playingId = playingId;
            this.cityName = cityName;
            this.siteName = siteName;
            this.progress = progress;
            this.usedPoints = usedPoints;
            this.unlockPoints = unlockPoints;
            this.selectFlag = selectFlag;
            this.finished = progress >= 1.0d || (unlockPoints > 0 && usedPoints >= unlockPoints);
        }

        String label() {
            String city = StringUtil.isEmpty(cityName) ? "未知城市" : cityName;
            return StringUtil.isEmpty(siteName) ? city + "(" + playingId + ")"
                    : city + "·" + siteName + "(" + playingId + ")";
        }
    }

    /** 一次 drain 的结果。 */
    private static final class DrainResult {
        int done;
        int balance = -1;
        boolean reachedLimit;
        boolean stopByPoints;
        boolean hardFail;
        boolean recordFinished;
        boolean calibrated;
        String lastState = "";
    }
}
