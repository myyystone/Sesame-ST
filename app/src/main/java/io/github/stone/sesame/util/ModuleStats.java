package io.github.stone.sesame.util;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

import io.github.stone.sesame.data.RunTodayStore;

/**
 * 今日概览的记账核心（P18-A）：按「账号 + 模块」累计当天每一轮的耗时、结果、动作条数、
 * 风控/受限次数、失败记录与“还剩什么”清单。
 *
 * <p>数据来源都是既有事件，不新增任何请求或线程：
 * <ul>
 *   <li>{@link #beginRound}/{@link #finishRound} 由 {@code ModelTask} 在模块开跑/收尾时调用；</li>
 *   <li>{@link #addLeft} 由各模块在自己确认“还有没处理完/待领”的地方调用；</li>
 *   <li>{@link #noteRisk} 由 {@code MessageUtil.isSecurityVerify} 命中风控时调用；</li>
 *   <li>{@link #noteRestricted} 由 {@code TaskCommon} 登记森林受限时调用。</li>
 * </ul>
 *
 * <p>当天数据落盘到 {@code config/<账号>/runToday.json}（见 {@link RunTodayStore}），
 * 进程重启后读回接着累加；跨天自动清零（按北京时间日切）。
 */
public final class ModuleStats {

    public static final String DONE = "done";
    public static final String FAILED = "failed";
    public static final String CANCELLED = "cancelled";

    /** 每个模块当天最多留几条失败/中断记录 */
    private static final int MAX_FAILS = 5;
    /** 每个模块当天最多留几条风控事件（按 类型+功能 合并） */
    private static final int MAX_RISK_EVENTS = 12;
    /** 整轮汇总行最多列几个模块 */
    private static final int TOP_LIMIT = 3;

    /** 风控类型：安全验证（1009 编号） */
    public static final String RISK_1009 = "1009";
    /** 风控类型：验证文案（无 1009 编号，但文案要求验证） */
    public static final String RISK_TEXT = "text";

    private ModuleStats() {
    }

    /** 一条风控事件（v21233）：按「类型 + 功能名」合并计数，记今天第几次、首次/最近时间 */
    public static final class RiskEvent {
        public String type = "";
        public String scene = "";
        public int count;
        public long firstAt;
        public long lastAt;
    }

    /** 单个账号下单个模块的当日累计 */
    public static final class Stat {
        public String module = "";
        public int runs;
        public int done;
        public int failed;
        public int cancelled;
        /** 今天累计的动作条数（本轮业务日志条数之和） */
        public int actions;
        public int risk;
        public int restricted;
        /** 仅完成轮计入的净耗时累计 */
        public long totalMs;
        public long maxMs;
        public long maxAt;
        public long lastAt;
        public String lastState = "";
        public long lastCostMs;
        public int lastActions;
        public final List<String> fails = new ArrayList<>();
        public final List<String> left = new ArrayList<>();
        /** 风控事件（类型/功能/次数/首次/最近）；旧数据没有该字段时为空 */
        public final List<RiskEvent> risks = new ArrayList<>();

        /** 平均每轮净耗时（v21235：totalMs 只累加完成轮，按 done 平均，避免失败/中断把平均值拉低） */
        public long avgMs() {
            return done <= 0 ? 0L : totalMs / done;
        }

        public boolean hasLeft() {
            return !left.isEmpty();
        }
    }

    /** 一轮执行的上下文：线程内“当前账号/模块/剩余清单/风控受限计数” */
    public static final class Round {
        final Ctx ctx;

        Round(Ctx ctx) {
            this.ctx = ctx;
        }
    }

    private static final class Ctx {
        final String uid;
        final String module;
        final Ctx prev;
        final List<String> left = new ArrayList<>();
        final List<RiskEvent> risks = new ArrayList<>();
        int risk;
        int restricted;

        Ctx(Ctx prev, String uid, String module) {
            this.prev = prev;
            this.uid = uid;
            this.module = module;
        }
    }

    private static final Object LOCK = new Object();
    private static final Map<String, LinkedHashMap<String, Stat>> DATA = new HashMap<>();
    /** v21238：改成 InheritableThreadLocal，模块线程里新开的子线程自动继承同一轮上下文，风控/受限/还剩归属更准 */
    private static final ThreadLocal<Ctx> CTX = new InheritableThreadLocal<>();
    /**
     * 最近一次开跑的模块名（P19 复核修补）：RPC 若发生在子线程/线程池里、线程上下文为空时，
     * 用它兜底做“模块级降速”，避免只能按接口降速。
     */
    private static volatile String lastModule = "";
    /**
     * v21233：最近一次开跑的轮次上下文。RPC 桥回调、子线程等拿不到线程上下文时，
     * 风控/受限/还剩兜底记到它名下（近似归属到最近开跑的模块），避免静默丢失。
     */
    private static volatile Ctx lastCtx;
    private static volatile String dayKey = "";

    /** 当天日期键（北京时间，yyyyMMdd） */
    public static String todayKey() {
        SimpleDateFormat format = new SimpleDateFormat("yyyyMMdd", Locale.ROOT);
        format.setTimeZone(TimeZone.getTimeZone("Asia/Shanghai"));
        return format.format(new Date());
    }

    private static void rollIfNewDayLocked() {
        String today = todayKey();
        if (!today.equals(dayKey)) {
            DATA.clear();
            dayKey = today;
        }
    }

    private static Stat statOfLocked(String uid, String module) {
        LinkedHashMap<String, Stat> map = DATA.get(uid);
        if (map == null) {
            map = new LinkedHashMap<>();
            DATA.put(uid, map);
        }
        Stat stat = map.get(module);
        if (stat == null) {
            stat = new Stat();
            stat.module = module;
            map.put(module, stat);
        }
        return stat;
    }

    /** 某账号今天是否已从文件读回 */
    public static void loadIfNeeded(String uid) {
        if (uid == null || uid.isEmpty()) {
            return;
        }
        synchronized (LOCK) {
            rollIfNewDayLocked();
            if (DATA.containsKey(uid)) {
                return;
            }
            LinkedHashMap<String, Stat> map = new LinkedHashMap<>();
            try {
                JSONObject modules = RunTodayStore.readTodayModules(uid);
                if (modules != null) {
                    java.util.Iterator<String> it = modules.keys();
                    while (it.hasNext()) {
                        String name = it.next();
                        JSONObject o = modules.optJSONObject(name);
                        if (o == null) {
                            continue;
                        }
                        Stat s = new Stat();
                        s.module = name;
                        s.runs = o.optInt("runs");
                        s.done = o.optInt("done");
                        s.failed = o.optInt("failed");
                        s.cancelled = o.optInt("cancelled");
                        s.actions = o.optInt("actions");
                        s.risk = o.optInt("risk");
                        s.restricted = o.optInt("restricted");
                        s.totalMs = o.optLong("totalMs");
                        s.maxMs = o.optLong("maxMs");
                        s.maxAt = o.optLong("maxAt");
                        s.lastAt = o.optLong("lastAt");
                        s.lastState = o.optString("lastState");
                        s.lastCostMs = o.optLong("lastCostMs");
                        s.lastActions = o.optInt("lastActions");
                        JSONArray fails = o.optJSONArray("fails");
                        if (fails != null) {
                            for (int i = 0; i < fails.length(); i++) {
                                s.fails.add(fails.optString(i, ""));
                            }
                        }
                        JSONArray left = o.optJSONArray("left");
                        if (left != null) {
                            for (int i = 0; i < left.length(); i++) {
                                s.left.add(left.optString(i, ""));
                            }
                        }
                        JSONArray risks = o.optJSONArray("risks");
                        if (risks != null) {
                            for (int i = 0; i < risks.length(); i++) {
                                JSONObject r = risks.optJSONObject(i);
                                if (r == null) {
                                    continue;
                                }
                                RiskEvent ev = new RiskEvent();
                                ev.type = r.optString("type", "");
                                ev.scene = r.optString("scene", "");
                                ev.count = r.optInt("count", 0);
                                ev.firstAt = r.optLong("firstAt", 0L);
                                ev.lastAt = r.optLong("lastAt", 0L);
                                s.risks.add(ev);
                            }
                        }
                        map.put(name, s);
                    }
                }
            } catch (Throwable ignored) {
            }
            DATA.put(uid, map);
        }
    }

    /** 模块开跑：进入本轮上下文（支持同线程嵌套，内层结束后恢复外层） */
    public static Round beginRound(String uid, String module) {
        if (uid == null) {
            uid = "";
        }
        if (module == null || module.isEmpty()) {
            module = "未知模块";
        }
        lastModule = module;
        loadIfNeeded(uid);
        Ctx ctx = new Ctx(CTX.get(), uid, module);
        CTX.set(ctx);
        lastCtx = ctx;
        return new Round(ctx);
    }

    /** 当前线程的轮次上下文；线程上下文为空（子线程/桥回调线程）时用最近开跑的轮次兜底 */
    private static Ctx activeCtx() {
        Ctx ctx = CTX.get();
        return ctx != null ? ctx : lastCtx;
    }

    /** 模块记一句“还剩什么”（本轮收尾时汇总到该模块名下） */
    public static void addLeft(String text) {
        if (text == null || text.trim().isEmpty()) {
            return;
        }
        Ctx ctx = activeCtx();
        if (ctx == null) {
            return;
        }
        synchronized (LOCK) {
            ctx.left.add(text.trim());
        }
    }

    /**
     * 记一次风控命中（v21233：由 RPC 桥对每条响应统一调用）。
     *
     * @param type  风控类型：{@link #RISK_1009} 安全验证（1009）/ {@link #RISK_TEXT} 验证文案
     * @param scene 功能名（如「医疗健康查询」「赚工分」），可为空
     */
    public static void noteRisk(String type, String scene) {
        Ctx ctx = activeCtx();
        if (ctx == null) {
            return;
        }
        String t = (type == null || type.isEmpty()) ? RISK_1009 : type;
        String s = scene == null ? "" : scene.trim();
        long now = System.currentTimeMillis();
        synchronized (LOCK) {
            ctx.risk++;
            RiskEvent ev = findRiskLocked(ctx.risks, t, s);
            if (ev == null) {
                ev = new RiskEvent();
                ev.type = t;
                ev.scene = s;
                ctx.risks.add(ev);
            }
            ev.count++;
            if (ev.firstAt == 0L) {
                ev.firstAt = now;
            }
            ev.lastAt = now;
        }
    }

    private static RiskEvent findRiskLocked(List<RiskEvent> list, String type, String scene) {
        for (RiskEvent ev : list) {
            if (ev != null && type.equals(ev.type) && scene.equals(ev.scene == null ? "" : ev.scene)) {
                return ev;
            }
        }
        return null;
    }

    /** 当前模块名（P19 · D55：命中风控后按模块降速用）；线程上下文为空时用“最近模块”兜底 */
    public static String currentModule() {
        Ctx ctx = CTX.get();
        if (ctx != null && ctx.module != null && !ctx.module.isEmpty()) {
            return ctx.module;
        }
        String last = lastModule;
        return last == null ? "" : last;
    }

    /** 记一次模块受限（森林受限） */
    public static void noteRestricted() {
        Ctx ctx = activeCtx();
        if (ctx == null) {
            return;
        }
        synchronized (LOCK) {
            ctx.restricted++;
        }
    }

    /** 模块收尾：记一轮结果并落盘；state 取 DONE/FAILED/CANCELLED */
    public static void finishRound(Round round, String state, long costMs, int actions,
                                   boolean unresolved, String reason) {
        if (round == null || round.ctx == null) {
            return;
        }
        Ctx ctx = round.ctx;
        String st = state == null ? DONE : state;
        long cost = Math.max(0L, costMs);
        int act = Math.max(0, actions);
        JSONObject snapshot = null;
        try {
            synchronized (LOCK) {
                rollIfNewDayLocked();
                Stat stat = statOfLocked(ctx.uid, ctx.module);
                stat.runs++;
                if (CANCELLED.equals(st)) {
                    stat.cancelled++;
                    addFailLocked(stat, "中断", reason);
                } else if (FAILED.equals(st)) {
                    stat.failed++;
                    addFailLocked(stat, "失败", reason);
                } else {
                    stat.done++;
                    stat.totalMs += cost;
                    if (cost > stat.maxMs) {
                        stat.maxMs = cost;
                        stat.maxAt = System.currentTimeMillis();
                    }
                }
                stat.actions += act;
                stat.risk += ctx.risk;
                stat.restricted += ctx.restricted;
                stat.lastAt = System.currentTimeMillis();
                stat.lastState = st;
                stat.lastCostMs = cost;
                stat.lastActions = act;
                // v21233：风控事件并入模块累计（按「类型 + 功能名」合并）
                for (RiskEvent ev : ctx.risks) {
                    if (ev == null) {
                        continue;
                    }
                    RiskEvent exist = findRiskLocked(stat.risks, ev.type, ev.scene);
                    if (exist == null) {
                        while (stat.risks.size() >= MAX_RISK_EVENTS) {
                            // 满了：丢掉最近一次命中最早的那条，留最近的
                            RiskEvent oldest = null;
                            for (RiskEvent r : stat.risks) {
                                if (oldest == null || r.lastAt < oldest.lastAt) {
                                    oldest = r;
                                }
                            }
                            if (oldest == null) {
                                break;
                            }
                            stat.risks.remove(oldest);
                        }
                        RiskEvent copy = new RiskEvent();
                        copy.type = ev.type;
                        copy.scene = ev.scene;
                        copy.count = ev.count;
                        copy.firstAt = ev.firstAt;
                        copy.lastAt = ev.lastAt;
                        stat.risks.add(copy);
                    } else {
                        exist.count += ev.count;
                        if (ev.firstAt > 0 && (exist.firstAt == 0 || ev.firstAt < exist.firstAt)) {
                            exist.firstAt = ev.firstAt;
                        }
                        if (ev.lastAt > exist.lastAt) {
                            exist.lastAt = ev.lastAt;
                        }
                    }
                }
                // v21233：「还剩」只在正常跑完（DONE）的轮次用本轮结果覆盖；
                // 被切号/停止打断（CANCELLED）或异常（FAILED）的轮次保留上一轮报的，避免把“还剩”误清空
                if (DONE.equals(st)) {
                    stat.left.clear();
                    stat.left.addAll(ctx.left);
                    // v21235：模块只调了 Log.markUnresolved() 没细说时，补一条通用“还剩”，不再丢
                    if (unresolved && stat.left.isEmpty()) {
                        stat.left.add(ctx.module + "：还有没处理完的");
                    }
                }
                // v21238：锁内只做内存快照；落盘（磁盘 IO）移到锁外，避免桥层计数等这把锁
                snapshot = toModulesJsonLocked(ctx.uid);
            }
        } finally {
            if (lastCtx == ctx) {
                lastCtx = ctx.prev;
            }
            if (ctx.prev != null) {
                CTX.set(ctx.prev);
            } else {
                CTX.remove();
            }
        }
        if (snapshot != null) {
            try {
                RunTodayStore.save(ctx.uid, snapshot);
            } catch (Throwable ignored) {
            }
        }
    }

    private static void addFailLocked(Stat stat, String label, String reason) {
        String time = new SimpleDateFormat("HH:mm", Locale.ROOT).format(new Date());
        String r = reason == null ? "" : reason.trim();
        if (r.length() > 80) {
            r = r.substring(0, 80) + "…";
        }
        stat.fails.add(0, time + " " + label + (r.isEmpty() ? "" : "：" + r));
        while (stat.fails.size() > MAX_FAILS) {
            stat.fails.remove(stat.fails.size() - 1);
        }
    }

    /** 该账号某模块最新一轮是否还有“还剩什么” */
    public static boolean hasLeft(String uid, String module) {
        synchronized (LOCK) {
            rollIfNewDayLocked();
            LinkedHashMap<String, Stat> map = DATA.get(uid);
            if (map == null) {
                return false;
            }
            Stat s = map.get(module);
            return s != null && s.hasLeft();
        }
    }

    /** 某账号今天全部模块的快照（深拷贝） */
    public static List<Stat> snapshot(String uid) {
        synchronized (LOCK) {
            rollIfNewDayLocked();
            List<Stat> list = new ArrayList<>();
            LinkedHashMap<String, Stat> map = DATA.get(uid);
            if (map != null) {
                for (Stat s : map.values()) {
                    Stat copy = new Stat();
                    copy.module = s.module;
                    copy.runs = s.runs;
                    copy.done = s.done;
                    copy.failed = s.failed;
                    copy.cancelled = s.cancelled;
                    copy.actions = s.actions;
                    copy.risk = s.risk;
                    copy.restricted = s.restricted;
                    copy.totalMs = s.totalMs;
                    copy.maxMs = s.maxMs;
                    copy.maxAt = s.maxAt;
                    copy.lastAt = s.lastAt;
                    copy.lastState = s.lastState;
                    copy.lastCostMs = s.lastCostMs;
                    copy.lastActions = s.lastActions;
                    copy.fails.addAll(s.fails);
                    copy.left.addAll(s.left);
                    for (RiskEvent r : s.risks) {
                        if (r == null) {
                            continue;
                        }
                        RiskEvent rc = new RiskEvent();
                        rc.type = r.type;
                        rc.scene = r.scene;
                        rc.count = r.count;
                        rc.firstAt = r.firstAt;
                        rc.lastAt = r.lastAt;
                        copy.risks.add(rc);
                    }
                    list.add(copy);
                }
            }
            return list;
        }
    }

    private static JSONObject toModulesJsonLocked(String uid) {
        JSONObject modules = new JSONObject();
        LinkedHashMap<String, Stat> map = DATA.get(uid);
        if (map == null) {
            return modules;
        }
        try {
            for (Map.Entry<String, Stat> e : map.entrySet()) {
                Stat s = e.getValue();
                JSONObject o = new JSONObject();
                o.put("runs", s.runs);
                o.put("done", s.done);
                o.put("failed", s.failed);
                o.put("cancelled", s.cancelled);
                o.put("actions", s.actions);
                o.put("risk", s.risk);
                o.put("restricted", s.restricted);
                o.put("totalMs", s.totalMs);
                o.put("maxMs", s.maxMs);
                o.put("maxAt", s.maxAt);
                o.put("lastAt", s.lastAt);
                o.put("lastState", s.lastState);
                o.put("lastCostMs", s.lastCostMs);
                o.put("lastActions", s.lastActions);
                JSONArray fails = new JSONArray();
                for (String f : s.fails) {
                    fails.put(f);
                }
                o.put("fails", fails);
                JSONArray left = new JSONArray();
                for (String l : s.left) {
                    left.put(l);
                }
                o.put("left", left);
                JSONArray risks = new JSONArray();
                for (RiskEvent r : s.risks) {
                    if (r == null) {
                        continue;
                    }
                    JSONObject ro = new JSONObject();
                    ro.put("type", r.type);
                    ro.put("scene", r.scene);
                    ro.put("count", r.count);
                    ro.put("firstAt", r.firstAt);
                    ro.put("lastAt", r.lastAt);
                    risks.put(ro);
                }
                o.put("risks", risks);
                modules.put(s.module, o);
            }
        } catch (Throwable ignored) {
        }
        return modules;
    }

    /** 整轮收尾写一行：今日耗时 TOP + 失败/风控/还剩合计；没跑过任何模块时返回空串 */
    public static String roundSummaryLine(String uid) {
        List<Stat> list = snapshot(uid);
        if (list.isEmpty()) {
            return "";
        }
        List<Stat> sorted = new ArrayList<>();
        for (Stat s : list) {
            if (s.runs > 0) {
                sorted.add(s);
            }
        }
        if (sorted.isEmpty()) {
            return "";
        }
        sorted.sort((a, b) -> {
            int c = Long.compare(b.totalMs, a.totalMs);
            return c != 0 ? c : a.module.compareTo(b.module);
        });
        StringBuilder line = new StringBuilder("⏱️今日耗时TOP：");
        int shown = 0;
        for (Stat s : sorted) {
            if (shown > 0) {
                line.append("｜");
            }
            line.append(s.module).append(' ').append(s.runs).append("轮").append(formatCost(s.totalMs));
            if (++shown >= TOP_LIMIT) {
                break;
            }
        }
        int fails = 0;
        int cancels = 0;
        int risk = 0;
        int left = 0;
        for (Stat s : list) {
            fails += s.failed;
            cancels += s.cancelled;
            risk += s.risk;
            if (s.hasLeft()) {
                left++;
            }
        }
        // v21233：失败不再含中断（和首页细账、概览页口径一致）；有中断时才写“中断”
        line.append("；失败").append(fails);
        if (cancels > 0) {
            line.append(" 中断").append(cancels);
        }
        line.append(" 风控").append(risk).append(" 还剩").append(left);
        return line.toString();
    }

    /** 与日志同一格式：不足 1 分钟按 0.1 秒，满 1 分钟按「X分Y秒」 */
    public static String formatCost(long millis) {
        long tenths = Math.max(0L, millis) / 100L;
        long seconds = tenths / 10L;
        long decimal = tenths % 10L;
        if (seconds < 60L) {
            return decimal == 0L ? seconds + "秒" : seconds + "." + decimal + "秒";
        }
        return (seconds / 60L) + "分" + (seconds % 60L) + "秒";
    }
}
