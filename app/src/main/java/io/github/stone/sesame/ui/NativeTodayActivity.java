package io.github.stone.sesame.ui;

import android.app.Activity;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.SpannableString;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;

import io.github.stone.sesame.R;
import io.github.stone.sesame.data.RunTodayStore;
import io.github.stone.sesame.util.AccountOrder;
import io.github.stone.sesame.util.FileUtil;
import io.github.stone.sesame.util.ModuleStats;
import io.github.stone.sesame.util.NicknameStore;
import io.github.stone.sesame.ui.nativeui.UiKit;
import io.github.stone.sesame.util.idMap.UserIdMap;

/**
 * 今日概览（P18）：只列“具体的没弄完的事”和“出过问题的事”，模块只作小标签，不给模块下完成结论。
 *
 * <p>数据来自宿主每轮收尾写下的 {@code config/<账号>/runToday.json}（{@link RunTodayStore}），
 * 本页只读、不改任何状态。全部账号合计在最上面，账号筛选顺序：全部 → 当前账号 → 配置页排序；
 * 默认折叠一行 4 个（全部 + 2 个账号 + 展开），展开只是临时看一眼，不记忆。
 * 每模块的轮数/耗时/失败折叠在底部「今天各模块跑了多少」里，点开才看。
 */
public class NativeTodayActivity extends Activity {

    private static final int C_PAGE = 0xFFF2F3F5;
    private static final int C_CARD = 0xFFFFFFFF;
    private static final int C_PRIMARY = 0xFF1F2329;
    private static final int C_GRAY = 0xFF7B828D;
    private static final int C_LIGHT = 0xFF9AA1AB;
    private static final int C_VALUE = 0xFF5B6270;
    private static final int C_GREEN = 0xFF0E9F6E;
    private static final int C_RED = 0xFFC0392B;
    private static final int C_RED_BG = 0xFFFDECEA;
    private static final int C_ORANGE = 0xFFB26A00;
    private static final int C_ORANGE_BG = 0xFFFFF3DA;
    private static final int C_OK_FG = 0xFF0B7A55;
    private static final int C_BORDER = 0xFFE4E7EB;
    private static final int C_TAG_BG = 0xFFF1F3F5;
    private static final int C_LINE_ROW = 0xFFF1F3F5;
    private static final int C_DETAIL_BG = 0xFFF7F9FA;

    private static final String[] MODULE_ORDER = {
            "森林", "好友", "庄园", "新村", "农场", "金豆", "保护", "物种", "海洋", "运动", "会员", "经营", "其他任务"
    };

    private static final int COLLAPSED_SLOTS = 4;

    /** 一条风控事件（v21233）：类型（1009/验证文案）+ 功能名 + 次数 + 首次/最近时间 */
    private static final class RiskItem {
        String type = "";
        String scene = "";
        int count;
        long firstAt;
        long lastAt;
    }

    private static final class ModData {
        String name = "";
        int runs, done, failed, cancelled, actions, risk, restricted;
        long totalMs, maxMs, maxAt, lastAt, lastCostMs;
        int lastActions;
        String lastState = "";
        final List<String> fails = new ArrayList<>();
        final List<String> left = new ArrayList<>();
        final List<RiskItem> risks = new ArrayList<>();

        int troubleCount() {
            int riskItems = risks.isEmpty() ? (risk > 0 ? 1 : 0) : risks.size();
            return fails.size() + riskItems + (restricted > 0 ? 1 : 0);
        }
    }

    private static final class AccountData {
        String uid = "";
        String name = "";
        final List<ModData> mods = new ArrayList<>();
        int leftCount, troubleCount;
        long runs, totalMs;
    }

    private LinearLayout content;
    private TextView subView;
    private final List<AccountData> accounts = new ArrayList<>();
    private String currentUid = "";
    private String selAccount = "all";
    private boolean expanded = false;
    private boolean restOpen = false;
    private long latestUpdatedAt = 0L;
    /** 上次渲染时的数据指纹：数据没变就不重建整页（减少切回来的闪动） */
    private String lastSignature = "";
    /** 空态：所有账号的“空壳”（只用来画账号条与按账号读已开启模块） */
    private final List<AccountData> emptyAccounts = new ArrayList<>();
    /** 全部账号（有记录的用真数据，没记录的空壳）：账号条永远列全部账号 */
    private final List<AccountData> allAccounts = new ArrayList<>();
    private final List<String> enabledCache = new ArrayList<>();
    private String enabledStamp = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(C_PAGE);

        // 顶部栏：‹ 今日概览 ↻
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setBackgroundColor(C_CARD);
        header.setPadding(dp(14), dp(10), dp(14), dp(8));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        TextView back = tv("‹", 17, 0xFF333333, false);
        back.setGravity(Gravity.CENTER);
        back.setBackground(rounded(0xFFF4F6F8, 8));
        back.setLayoutParams(square(dp(30)));
        back.setOnClickListener(v -> finish());
        row.addView(back);

        TextView title = tv("今日概览", 17, C_PRIMARY, true);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        titleLp.leftMargin = dp(8);
        title.setLayoutParams(titleLp);
        row.addView(title);

        TextView refresh = tv("↻", 15, 0xFF333333, false);
        refresh.setGravity(Gravity.CENTER);
        refresh.setBackground(rounded(0xFFF4F6F8, 8));
        refresh.setLayoutParams(square(dp(30)));
        refresh.setOnClickListener(v -> refresh(true));
        row.addView(refresh);
        header.addView(row);

        subView = tv("", 11, C_LIGHT, false);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = dp(6);
        subView.setLayoutParams(subLp);
        header.addView(subView);
        root.addView(header);

        ScrollView scroll = new ScrollView(this);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        scroll.setFillViewport(true);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(12), dp(10), dp(12), dp(16));
        scroll.addView(content);
        root.addView(scroll);

        // 底部导航常驻（与其他二级页一致，二级页不丢导航）
        View nav = getLayoutInflater().inflate(R.layout.st_view_nav, root, false);
        root.addView(nav);
        bindBottomNav(nav);

        setContentView(root);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    private void refresh() {
        refresh(false);
    }

    /** force=false（进页面/切回来）时先比数据指纹，没变就不重建整页；force=true（点刷新）一定重载。 */
    private void refresh(boolean force) {
        currentUid = readCurrentUid();
        List<String> uids = AccountOrder.orderedUids();
        List<String> ordered = new ArrayList<>();
        if (!currentUid.isEmpty() && uids.contains(currentUid)) {
            ordered.add(currentUid);
        }
        for (String u : uids) {
            if (!ordered.contains(u)) {
                ordered.add(u);
            }
        }
        String sig = buildSignature(ordered);
        if (!force && sig.equals(lastSignature)) {
            return;
        }
        accounts.clear();
        allAccounts.clear();
        emptyAccounts.clear();
        latestUpdatedAt = 0L;
        for (String u : ordered) {
            AccountData a = loadAccount(u);
            if (a != null) {
                accounts.add(a);
                allAccounts.add(a);
            } else {
                AccountData sk = new AccountData();
                sk.uid = u;
                sk.name = displayNameFor(u);
                if (sk.name.isEmpty()) {
                    sk.name = u;
                }
                emptyAccounts.add(sk);
                allAccounts.add(sk);
            }
        }
        if (!"all".equals(selAccount) && findAnyAccount(selAccount) == null) {
            selAccount = "all";
        }
        lastSignature = sig;
        render();
    }

    /** 数据指纹：当前账号 + 各账号当天快照文件的修改时间/大小。 */
    private String buildSignature(List<String> ordered) {
        StringBuilder sb = new StringBuilder();
        sb.append(currentUid);
        for (String u : ordered) {
            sb.append('|').append(u).append(':');
            try {
                File f = RunTodayStore.fileOf(u);
                if (f != null && f.exists()) {
                    sb.append(f.lastModified()).append(':').append(f.length());
                } else {
                    sb.append('-');
                }
            } catch (Throwable ignored) {
                sb.append('-');
            }
        }
        try {
            sb.append("|cfg:").append(configStamp(currentUid)).append(':')
                    .append(configStamp("all".equals(selAccount) ? "" : selAccount));
        } catch (Throwable ignored) {
        }
        return sb.toString();
    }

    private String configStamp(String uid) {
        if (uid == null || uid.isEmpty()) {
            return "-";
        }
        try {
            File cfg = FileUtil.getConfigV2File(uid);
            return cfg != null && cfg.exists() ? (cfg.lastModified() + ":" + cfg.length()) : "-";
        } catch (Throwable ignored) {
            return "-";
        }
    }

    private AccountData loadAccount(String uid) {
        JSONObject raw = RunTodayStore.readRaw(uid);
        JSONObject modules = RunTodayStore.modulesForToday(raw);
        if (modules == null) {
            return null;
        }
        if (raw != null) {
            long at = raw.optLong("updatedAt", 0L);
            if (at > latestUpdatedAt) {
                latestUpdatedAt = at;
            }
        }
        LinkedHashMap<String, ModData> map = new LinkedHashMap<>();
        try {
            Iterator<String> it = modules.keys();
            while (it.hasNext()) {
                String name = it.next();
                JSONObject o = modules.optJSONObject(name);
                if (o == null) {
                    continue;
                }
                ModData m = new ModData();
                m.name = name;
                m.runs = o.optInt("runs");
                m.done = o.optInt("done");
                m.failed = o.optInt("failed");
                m.cancelled = o.optInt("cancelled");
                m.actions = o.optInt("actions");
                m.risk = o.optInt("risk");
                m.restricted = o.optInt("restricted");
                m.totalMs = o.optLong("totalMs");
                m.maxMs = o.optLong("maxMs");
                m.maxAt = o.optLong("maxAt");
                m.lastAt = o.optLong("lastAt");
                m.lastCostMs = o.optLong("lastCostMs");
                m.lastActions = o.optInt("lastActions");
                m.lastState = o.optString("lastState", "");
                JSONArray fails = o.optJSONArray("fails");
                if (fails != null) {
                    for (int i = 0; i < fails.length(); i++) {
                        m.fails.add(fails.optString(i, ""));
                    }
                }
                JSONArray left = o.optJSONArray("left");
                if (left != null) {
                    for (int i = 0; i < left.length(); i++) {
                        m.left.add(left.optString(i, ""));
                    }
                }
                JSONArray risks = o.optJSONArray("risks");
                if (risks != null) {
                    for (int i = 0; i < risks.length(); i++) {
                        JSONObject r = risks.optJSONObject(i);
                        if (r == null) {
                            continue;
                        }
                        RiskItem ri = new RiskItem();
                        ri.type = r.optString("type", "");
                        ri.scene = r.optString("scene", "");
                        ri.count = r.optInt("count", 0);
                        ri.firstAt = r.optLong("firstAt", 0L);
                        ri.lastAt = r.optLong("lastAt", 0L);
                        m.risks.add(ri);
                    }
                }
                map.put(name, m);
            }
        } catch (Throwable ignored) {
        }
        if (map.isEmpty()) {
            return null;
        }
        AccountData a = new AccountData();
        a.uid = uid;
        a.name = displayNameFor(uid);
        if (a.name.isEmpty()) {
            a.name = uid;
        }
        List<String> added = new ArrayList<>();
        for (String name : MODULE_ORDER) {
            ModData m = map.get(name);
            if (m != null) {
                a.mods.add(m);
                added.add(name);
            }
        }
        for (String name : map.keySet()) {
            if (!added.contains(name)) {
                a.mods.add(map.get(name));
            }
        }
        for (ModData m : a.mods) {
            a.runs += m.runs;
            a.totalMs += m.totalMs;
            a.leftCount += m.left.size();
            a.troubleCount += m.troubleCount();
        }
        return a;
    }

    private AccountData findAccount(String uid) {
        for (AccountData a : accounts) {
            if (a.uid.equals(uid)) {
                return a;
            }
        }
        return null;
    }

    // ==================== 渲染 ====================

    private void render() {
        content.removeAllViews();

        if (latestUpdatedAt > 0L) {
            subView.setText(new SimpleDateFormat("M月d日 HH:mm", Locale.ROOT)
                    .format(new Date(latestUpdatedAt)) + " 更新 · 跨重启保留");
        } else {
            subView.setText("跨重启保留");
        }

        if (accounts.isEmpty()) {
            renderEmpty("all".equals(selAccount) ? null : selAccount);
            return;
        }
        if (!"all".equals(selAccount) && findAccount(selAccount) == null) {
            // 选中的账号今天还没记录：显示它自己的空态（不显示别人的数据）
            renderEmpty(selAccount);
            return;
        }

        List<AccountData> sel = new ArrayList<>();
        if ("all".equals(selAccount)) {
            sel.addAll(accounts);
        } else {
            AccountData a = findAccount(selAccount);
            if (a != null) {
                sel.add(a);
            }
        }

        int leftTotal = 0, troubleTotal = 0, modTotal = 0;
        long selRuns = 0L, selMs = 0L;
        for (AccountData a : sel) {
            leftTotal += a.leftCount;
            troubleTotal += a.troubleCount;
            selRuns += a.runs;
            selMs += a.totalMs;
            modTotal += a.mods.size();
        }

        addCard(buildSummary(sel, leftTotal, troubleTotal, selRuns, selMs), 0);
        content.addView(buildAccountBar());

        if (leftTotal == 0 && troubleTotal == 0) {
            addCard(buildCalmCard(sel), 12);
        } else {
            if (leftTotal > 0) {
                addCard(buildLeftCard(sel, leftTotal), 12);
            }
            if (troubleTotal > 0) {
                addCard(buildTroubleCard(sel, troubleTotal), 10);
            }
        }

        addCard(buildModulesFoldCard(sel, modTotal, selMs), 12);
        addFooter();
    }

    private void addCard(View v, int topDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(topDp);
        content.addView(v, lp);
    }

    private void addFooter() {
        TextView foot = tv("「没弄完」只列模块自己报出来的；没列出来只说明今天跑过、没报异常，不代表每件小事都确认做完。\n"
                + "账号顺序：全部账号 → 当前账号 → 其余按配置页排序。数据存本机，今天指 0:00 起，跨天清零、进程重启保留。",
                11, C_LIGHT, false);
        foot.setLineSpacing(0, 1.5f);
        LinearLayout.LayoutParams footLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        footLp.topMargin = dp(14);
        footLp.leftMargin = dp(4);
        footLp.rightMargin = dp(4);
        content.addView(foot, footLp);
    }

    /** 空态也照常用页面：汇总占位 + 账号条 + 已开启模块清单 + 底部折叠栏占位，不摆空白 */
    private void renderEmpty(String emptyUid) {
        addCard(buildEmptySummary(emptyUid), 0);
        content.addView(buildAccountBar());
        addCard(buildEmptyModulesCard(), 12);
        addCard(buildEmptyFoldCard(), 12);
        addFooter();
    }

    private View buildEmptySummary(String emptyUid) {
        LinearLayout card = UiKit.card(this);
        card.setPadding(dp(14), dp(14), dp(14), dp(14));
        String headText = "今天还没有记录";
        if (emptyUid != null && !emptyUid.isEmpty()) {
            String n = displayNameFor(emptyUid);
            if (n == null || n.isEmpty()) {
                n = emptyUid;
            }
            headText = n + "：今天还没有记录";
        }
        card.addView(tv(headText, 14.5f, C_PRIMARY, true));
        TextView hint = tv("支付宝里的模块跑完一轮后，这里会出现没弄完的事和出过问题的事。", 12, C_GRAY, false);
        hint.setLineSpacing(0, 1.4f);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.topMargin = dp(6);
        card.addView(hint, hlp);
        LinearLayout tiles = new LinearLayout(this);
        tiles.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = dp(11);
        card.addView(tiles, tlp);
        addTile(tiles, "—", "账号数", C_PRIMARY);
        addTile(tiles, "—", "没弄完", C_PRIMARY);
        addTile(tiles, "—", "出过问题", C_PRIMARY);
        return card;
    }

    private View buildEmptyModulesCard() {
        LinearLayout card = UiKit.card(this);
        card.setPadding(dp(13), dp(12), dp(13), dp(12));
        String targetUid = "all".equals(selAccount) ? currentUid : selAccount;
        String who = displayNameFor(targetUid);
        if (who == null || who.isEmpty()) {
            who = "当前账号";
        }
        boolean isCurrent = targetUid != null && targetUid.equals(currentUid);
        String title = isCurrent ? who + "（当前账号）已开启的模块（今天还没跑）" : who + " 已开启的模块（今天还没跑）";
        card.addView(tv(title, 12.5f, C_PRIMARY, true));
        List<String> names = loadEnabledModulesCached(targetUid);
        TextView list = tv(names.isEmpty() ? "还没开启任何模块" : joinNames(names), 13,
                names.isEmpty() ? C_LIGHT : C_PRIMARY, false);
        list.setLineSpacing(0, 1.5f);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        llp.topMargin = dp(6);
        card.addView(list, llp);
        TextView hint = tv(names.isEmpty()
                        ? "在「配置」里打开要跑的模块，跑完一轮后这里会出现今天没弄完的事和出过问题的事。"
                        : "跑完一轮后，这里会出现今天没弄完的事和今天出过问题的事。",
                11.5f, C_GRAY, false);
        hint.setLineSpacing(0, 1.5f);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.topMargin = dp(6);
        card.addView(hint, hlp);
        return card;
    }

    private String joinNames(List<String> names) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < names.size(); i++) {
            if (i > 0) {
                sb.append(" · ");
            }
            sb.append(names.get(i));
        }
        return sb.toString();
    }

    private View buildEmptyFoldCard() {
        LinearLayout card = UiKit.card(this);
        card.setPadding(0, 0, 0, restOpen ? dp(10) : 0);
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(dp(13), dp(12), dp(13), dp(12));
        TextView title = tv("今天各模块跑了多少", 13.5f, C_PRIMARY, true);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        head.addView(title, tlp);
        head.addView(tv("0 个模块 · " + ModuleStats.formatCost(0L), 11.5f, C_GRAY, false));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.leftMargin = dp(6);
        head.addView(tv(restOpen ? "▴" : "▾", 11, C_LIGHT, false), clp);
        head.setClickable(true);
        head.setOnClickListener(v -> {
            restOpen = !restOpen;
            render();
        });
        card.addView(head);
        TextView body = tv("今天还没有模块记录", 12, C_GRAY, false);
        body.setPadding(dp(13), 0, dp(13), dp(4));
        body.setVisibility(restOpen ? View.VISIBLE : View.GONE);
        card.addView(body);
        return card;
    }

    private AccountData findAnyAccount(String uid) {
        AccountData a = findAccount(uid);
        if (a != null) {
            return a;
        }
        for (AccountData x : emptyAccounts) {
            if (x.uid.equals(uid)) {
                return x;
            }
        }
        return null;
    }

    /** 空态模块清单按“账号+配置文件指纹”缓存，避免每次切回来都重新加载模块配置。 */
    private List<String> loadEnabledModulesCached(String uid) {
        if (uid == null || uid.isEmpty()) {
            return new ArrayList<>();
        }
        String stamp = uid + ":" + configStamp(uid);
        if (stamp.equals(enabledStamp) && !enabledCache.isEmpty()) {
            return new ArrayList<>(enabledCache);
        }
        List<String> names = loadEnabledModules(uid);
        enabledCache.clear();
        enabledCache.addAll(names);
        enabledStamp = stamp;
        return new ArrayList<>(names);
    }

    /** 读某账号已开启的模块名（只读配置，不改任何状态）；读不到返回空表 */
    private List<String> loadEnabledModules(String uid) {
        List<String> names = new ArrayList<>();
        if (uid == null || uid.isEmpty()) {
            return names;
        }
        try {
            io.github.stone.sesame.data.Model.initAllModel();
            UserIdMap.setViewingUserId(uid);
            UserIdMap.load(uid);
            io.github.stone.sesame.data.ConfigV2.load(uid);
            for (io.github.stone.sesame.data.ModelConfig mc
                    : io.github.stone.sesame.data.task.ModelTask.getModelConfigMap().values()) {
                io.github.stone.sesame.data.ModelField<?> en = mc.getFields().get("enable");
                if (en != null && Boolean.TRUE.equals(en.getValue())) {
                    names.add(mc.getName());
                }
            }
        } catch (Throwable ignored) {
        }
        return names;
    }

    private String whoOf(List<AccountData> sel) {
        if ("all".equals(selAccount)) {
            return accounts.size() + " 个账号有记录（共 " + allAccounts.size() + " 个）";
        }
        return sel.isEmpty() ? "" : sel.get(0).name;
    }

    private View buildSummary(List<AccountData> sel, int leftTotal, int troubleTotal,
                              long runs, long totalMs) {
        LinearLayout card = UiKit.card(this);
        card.setPadding(dp(14), dp(14), dp(14), dp(14));

        SpannableStringBuilder sb = new SpannableStringBuilder();
        sb.append(whoOf(sel)).append("：");
        if (leftTotal > 0) {
            int s = sb.length();
            sb.append("没弄完 ").append(String.valueOf(leftTotal)).append(" 件");
            sb.setSpan(new ForegroundColorSpan(C_ORANGE), s, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            sb.setSpan(new StyleSpan(Typeface.BOLD), s, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        } else {
            int s = sb.length();
            sb.append("没有报没弄完的事");
            sb.setSpan(new ForegroundColorSpan(C_OK_FG), s, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        sb.append("；");
        if (troubleTotal > 0) {
            int s = sb.length();
            sb.append("出过问题 ").append(String.valueOf(troubleTotal)).append(" 件");
            sb.setSpan(new ForegroundColorSpan(C_RED), s, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            sb.setSpan(new StyleSpan(Typeface.BOLD), s, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        } else {
            int s = sb.length();
            sb.append("没有失败或被拦");
            sb.setSpan(new ForegroundColorSpan(C_OK_FG), s, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        sb.append("。");

        TextView big = tv("", 14.5f, C_PRIMARY, false);
        big.setText(sb);
        big.setLineSpacing(0, 1.35f);
        card.addView(big);

        TextView small = tv("今天共跑 " + runs + " 轮，合计 " + ModuleStats.formatCost(totalMs), 12, C_GRAY, false);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = dp(6);
        card.addView(small, slp);

        LinearLayout tiles = new LinearLayout(this);
        tiles.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = dp(11);
        card.addView(tiles, tlp);
        addTile(tiles, "all".equals(selAccount)
                ? accounts.size() + " / " + allAccounts.size()
                : "1", "账号数", C_PRIMARY);
        addTile(tiles, String.valueOf(leftTotal), "没弄完", leftTotal > 0 ? C_ORANGE : C_PRIMARY);
        addTile(tiles, String.valueOf(troubleTotal), "出过问题", troubleTotal > 0 ? C_RED : C_PRIMARY);
        return card;
    }

    private void addTile(LinearLayout parent, String value, String label, int valueColor) {
        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER);
        tile.setBackground(rounded(0xFFF7F9FA, 10));
        tile.setPadding(dp(4), dp(8), dp(4), dp(8));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.leftMargin = dp(3);
        lp.rightMargin = dp(3);
        TextView v = tv(value, 18, valueColor, true);
        v.setGravity(Gravity.CENTER);
        tile.addView(v);
        TextView l = tv(label, 11, C_LIGHT, false);
        l.setGravity(Gravity.CENTER);
        tile.addView(l);
        parent.addView(tile, lp);
    }

    private View buildCalmCard(List<AccountData> sel) {
        LinearLayout card = UiKit.card(this);
        card.setPadding(dp(13), dp(12), dp(13), dp(12));
        TextView line1 = tv(whoOf(sel) + " 今天没有报没弄完的事，也没有失败或被拦。", 12.5f, C_OK_FG, true);
        line1.setLineSpacing(0, 1.5f);
        card.addView(line1);
        TextView line2 = tv("没列出来只说明这些模块今天正常跑过、没报异常，不代表每件小事都确认做完。", 11.5f, C_GRAY, false);
        line2.setLineSpacing(0, 1.6f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(5);
        card.addView(line2, lp);
        return card;
    }

    // ==================== 没弄完的事 ====================

    private View buildLeftCard(List<AccountData> sel, int total) {
        LinearLayout card = listCard("今天没弄完的", String.valueOf(total), false);
        boolean showWho = "all".equals(selAccount);
        boolean first = true;
        for (AccountData a : sel) {
            for (ModData m : a.mods) {
                for (String raw : m.left) {
                    if (!first) {
                        card.addView(rowDivider());
                    }
                    first = false;
                    card.addView(buildLeftItem(a, m, raw, showWho));
                }
            }
        }
        return card;
    }

    private View buildLeftItem(final AccountData a, final ModData m, String raw, boolean showWho) {
        String modPart = m.name;
        String desc = raw;
        int idx = raw.indexOf('：');
        if (idx <= 0) {
            idx = raw.indexOf(':');
        }
        if (idx > 0) {
            modPart = raw.substring(0, idx).trim();
            desc = raw.substring(idx + 1).trim();
        }

        final LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setClickable(true);

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        if (showWho) {
            head.addView(tagView(a.name));
        }
        final TextView title = tv("", 13, C_PRIMARY, false);
        SpannableString ss = new SpannableString(modPart + " · " + desc);
        ss.setSpan(new StyleSpan(Typeface.BOLD), 0, modPart.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        title.setText(ss);
        title.setLineSpacing(0, 1.3f);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        head.addView(title, tlp);
        final TextView chev = tv("▾", 11, C_LIGHT, false);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.leftMargin = dp(6);
        head.addView(chev, clp);
        box.addView(head);

        final TextView detail = tv("账号：" + a.name + " · 模块：" + m.name
                + (m.lastAt > 0 ? " · 最近一轮 " + fmtTime(m.lastAt) + " 报的" : "") + "\n"
                + "下一轮里模块会再试；反复报同一件事，多半是被拦或没到领取条件。", 11.5f, C_VALUE, false);
        detail.setLineSpacing(0, 1.55f);
        detail.setPadding(dp(8), dp(7), dp(8), dp(7));
        detail.setBackground(rounded(C_DETAIL_BG, 9));
        detail.setVisibility(View.GONE);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.topMargin = dp(7);
        box.addView(detail, dlp);

        box.setOnClickListener(v -> {
            boolean open = detail.getVisibility() != View.VISIBLE;
            detail.setVisibility(open ? View.VISIBLE : View.GONE);
            chev.setText(open ? "▴" : "▾");
        });
        return box;
    }

    // ==================== 出过问题的事 ====================

    private View buildTroubleCard(List<AccountData> sel, int total) {
        LinearLayout card = listCard("今天出过问题的", String.valueOf(total), true);
        boolean showWho = "all".equals(selAccount);
        boolean first = true;
        for (AccountData a : sel) {
            for (ModData m : a.mods) {
                for (String fail : m.fails) {
                    if (!first) {
                        card.addView(rowDivider());
                    }
                    first = false;
                    String detail = "账号：" + a.name + " · 模块：" + m.name + "\n" + explainFail(fail);
                    // v21238：中断条目挂“中断”橙标签，不再一律写“失败”
                    boolean interrupted = fail.contains("中断");
                    card.addView(buildTroubleItem(a, m, fail, detail, showWho,
                            interrupted ? "中断" : "失败",
                            interrupted ? C_ORANGE : C_RED,
                            interrupted ? C_ORANGE_BG : C_RED_BG));
                }
                if (!m.risks.isEmpty()) {
                    for (RiskItem r : m.risks) {
                        if (!first) {
                            card.addView(rowDivider());
                        }
                        first = false;
                        boolean isText = ModuleStats.RISK_TEXT.equals(r.type);
                        card.addView(buildTroubleItem(a, m, riskHead(r), riskDetail(a, m, r), showWho,
                                isText ? "验证文案" : "安全验证（1009）",
                                isText ? C_ORANGE : C_RED, isText ? C_ORANGE_BG : C_RED_BG));
                    }
                } else if (m.risk > 0) {
                    // 旧数据（升级当天已落盘的 runToday.json 没有 risks 字段）：沿用原显示
                    if (!first) {
                        card.addView(rowDivider());
                    }
                    first = false;
                    String head = "命中 " + m.risk + " 次" + (m.lastAt > 0 ? "（最近一轮 " + fmtTime(m.lastAt) + "）" : "");
                    String detail = "账号：" + a.name + " · 模块：" + m.name
                            + "\n今天这个模块被支付宝风控（1009 验证）拦下 " + m.risk
                            + " 次；这里只记次数，不细分每次时间。";
                    card.addView(buildTroubleItem(a, m, head, detail, showWho, "风控", C_RED, C_RED_BG));
                }
                if (m.restricted > 0) {
                    if (!first) {
                        card.addView(rowDivider());
                    }
                    first = false;
                    String head = "今天 " + m.restricted + " 次" + (m.lastAt > 0 ? "（" + fmtTime(m.lastAt) + "）" : "");
                    String detail = "账号：" + a.name + " · 模块：" + m.name
                            + "\n不是 1009，是账号/功能被暂时限制（例如“暂时无法使用…天后再试”）。只能等，到期后自动恢复；今天记了 " + m.restricted + " 次。";
                    card.addView(buildTroubleItem(a, m, head, detail, showWho, "受限", C_ORANGE, C_ORANGE_BG));
                }
            }
        }
        return card;
    }

    /** 风控条目标题：功能 · 今天第 N 次（首次 HH:mm）；类型由前面的彩色标签显示，标题里不再重复（v21238） */
    private String riskHead(RiskItem r) {
        String scene = (r.scene == null || r.scene.isEmpty()) ? "其他" : r.scene;
        long first = r.firstAt > 0 ? r.firstAt : r.lastAt;
        String when;
        if (r.count > 1) {
            when = "今天第 " + r.count + " 次（首次 " + fmtTime(first) + "）";
        } else {
            when = "今天第 1 次（" + fmtTime(first) + "）";
        }
        return scene + " · " + when;
    }

    /** 风控条目展开说明：这是什么、怎么办、今天共几次 */
    private String riskDetail(AccountData a, ModData m, RiskItem r) {
        String scene = (r.scene == null || r.scene.isEmpty()) ? "其他" : r.scene;
        String what;
        if (ModuleStats.RISK_TEXT.equals(r.type)) {
            what = "返回里没有 1009 编号，但文案提示要验证（如“请进行验证”“验证后继续”“人气太旺”）。处理方式和 1009 一样。";
        } else {
            what = "支付宝要求做安全验证（返回里带 1009 编号）。通常是临时的：过一阵或自动验证后能恢复；脚本会自动给这个模块降速、本轮停手。";
        }
        long first = r.firstAt > 0 ? r.firstAt : r.lastAt;
        long last = r.lastAt > 0 ? r.lastAt : first;
        return "账号：" + a.name + " · 模块：" + m.name + " · 功能：" + scene
                + "\n" + what
                + "\n今天 " + r.count + " 次，首次 " + fmtTime(first) + "，最近 " + fmtTime(last) + "。";
    }

    private View buildTroubleItem(final AccountData a, final ModData m, String headText,
                                  String detailText, boolean showWho,
                                  String tagText, int tagFg, int tagBg) {
        final LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setClickable(true);

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        if (showWho) {
            head.addView(tagView(a.name));
        }
        if (tagText != null && !tagText.isEmpty()) {
            head.addView(typeChip(tagText, tagFg, tagBg));
        }
        final TextView title = tv("", 13, C_PRIMARY, false);
        SpannableString ss = new SpannableString(m.name + " · " + headText);
        ss.setSpan(new StyleSpan(Typeface.BOLD), 0, m.name.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        title.setText(ss);
        title.setLineSpacing(0, 1.3f);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        head.addView(title, tlp);
        final TextView chev = tv("▾", 11, C_LIGHT, false);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.leftMargin = dp(6);
        head.addView(chev, clp);
        box.addView(head);

        final TextView detail = tv(detailText, 11.5f, C_VALUE, false);
        detail.setLineSpacing(0, 1.55f);
        detail.setPadding(dp(8), dp(7), dp(8), dp(7));
        detail.setBackground(rounded(C_DETAIL_BG, 9));
        detail.setVisibility(View.GONE);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.topMargin = dp(7);
        box.addView(detail, dlp);

        box.setOnClickListener(v -> {
            boolean open = detail.getVisibility() != View.VISIBLE;
            detail.setVisibility(open ? View.VISIBLE : View.GONE);
            chev.setText(open ? "▴" : "▾");
        });
        return box;
    }

    private String explainFail(String fail) {
        if (fail.contains("中断")) {
            return "不是失败：切账号或停止把这一轮打断了，下一轮会重新跑。";
        }
        if (fail.contains("风控") || fail.contains("1009")) {
            return "这一轮被支付宝风控（1009 验证）拦下停了，下一轮会再试；风控频繁时可能一段时间过不去。";
        }
        if (fail.contains("受限") || fail.contains("被限制")) {
            return "模块判定当前被限制，这一轮跳过这项。";
        }
        return "这一轮执行出错结束了，下一轮会继续试。";
    }

    private LinearLayout listCard(String title, String count, boolean red) {
        LinearLayout card = UiKit.card(this);
        card.setPadding(dp(13), dp(12), dp(13), dp(12));
        LinearLayout h = new LinearLayout(this);
        h.setOrientation(LinearLayout.HORIZONTAL);
        h.setGravity(Gravity.CENTER_VERTICAL);
        h.addView(tv(title, 14, C_PRIMARY, true));
        TextView n = tv(count, 11, red ? C_RED : C_ORANGE, true);
        n.setBackground(rounded(red ? C_RED_BG : C_ORANGE_BG, 6));
        n.setPadding(dp(7), dp(1), dp(7), dp(1));
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nlp.leftMargin = dp(7);
        h.addView(n, nlp);
        card.addView(h);
        return card;
    }

    private View rowDivider() {
        View line = new View(this);
        line.setBackgroundColor(C_LINE_ROW);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
        lp.topMargin = dp(9);
        line.setLayoutParams(lp);
        return line;
    }

    private TextView tagView(String name) {
        TextView t = tv(name, 10.5f, C_GRAY, false);
        t.setBackground(rounded(C_TAG_BG, 5));
        t.setPadding(dp(5), dp(1), dp(5), dp(1));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = dp(5);
        t.setLayoutParams(lp);
        return t;
    }

    /** 类型小标签（v21234）：和预览一致——安全验证/失败红底红字，验证文案/受限橙底橙字 */
    private TextView typeChip(String text, int fg, int bg) {
        TextView t = tv(text, 10.5f, fg, true);
        t.setBackground(rounded(bg, 5));
        t.setPadding(dp(5), dp(1), dp(5), dp(1));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = dp(5);
        t.setLayoutParams(lp);
        return t;
    }

    // ==================== 底部折叠：各模块跑了多少（纯事实） ====================

    private View buildModulesFoldCard(List<AccountData> sel, int modTotal, long selMs) {
        LinearLayout card = UiKit.card(this);
        card.setPadding(0, 0, 0, restOpen ? dp(10) : 0);

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(dp(13), dp(12), dp(13), dp(12));
        TextView title = tv("今天各模块跑了多少", 13.5f, C_PRIMARY, true);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        head.addView(title, tlp);
        head.addView(tv(modTotal + " 个模块 · " + ModuleStats.formatCost(selMs), 11.5f, C_GRAY, false));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.leftMargin = dp(6);
        final TextView chev = tv(restOpen ? "▴" : "▾", 11, C_LIGHT, false);
        head.addView(chev, clp);
        head.setClickable(true);
        head.setOnClickListener(v -> {
            restOpen = !restOpen;
            render();
        });
        card.addView(head);

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(13), 0, dp(13), 0);
        body.setVisibility(restOpen ? View.VISIBLE : View.GONE);
        boolean showWho = "all".equals(selAccount);
        boolean first = true;
        for (AccountData a : sel) {
            for (ModData m : a.mods) {
                if (!first) {
                    body.addView(rowDivider());
                }
                first = false;
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(0, dp(7), 0, dp(7));
                if (showWho) {
                    row.addView(tagView(a.name));
                }
                row.addView(tv(m.name, 12.5f, C_PRIMARY, true));
                StringBuilder rm = new StringBuilder();
                rm.append("今天 ").append(m.runs).append(" 轮 · ").append(ModuleStats.formatCost(m.totalMs));
                if (m.failed > 0) {
                    rm.append(" · 失败 ").append(m.failed).append(" 次");
                }
                if (m.cancelled > 0) {
                    rm.append(" · 中断 ").append(m.cancelled).append(" 次");
                }
                if (m.actions == 0) {
                    rm.append(" · 没做事");
                }
                TextView meta = tv(rm.toString(), 11.5f, C_GRAY, false);
                meta.setGravity(Gravity.END);
                LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                mlp.leftMargin = dp(8);
                meta.setLayoutParams(mlp);
                row.addView(meta);
                body.addView(row);
            }
        }
        card.addView(body);
        return card;
    }

    // ==================== 账号筛选条 ====================

    private List<AccountData> orderedForChips() {
        if (!allAccounts.isEmpty()) {
            return new ArrayList<>(allAccounts);
        }
        return new ArrayList<>(emptyAccounts);
    }

    private View buildAccountBar() {
        List<AccountData> ordered = orderedForChips();
        boolean needFold = (ordered.size() + 1) > COLLAPSED_SLOTS;

        // v21240：外层 = 左侧账号区 + 右侧固定按钮位（折叠/展开按钮都在第一行最右，同一位置）
        LinearLayout outer = new LinearLayout(this);
        outer.setOrientation(LinearLayout.HORIZONTAL);
        outer.setGravity(Gravity.TOP);
        LinearLayout.LayoutParams outerLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        outerLp.topMargin = dp(12);
        outer.setLayoutParams(outerLp);

        // v21240：折叠和展开用同一个 FlowLayout，只是折叠限 1 行（maxRows=1）——
        // 第一排的账号、顺序、位置完全一样，不会出现“收起后第一排比展开少”的情况
        int maxRows = (needFold && !expanded) ? 1 : 0;
        FlowLayout flow = new FlowLayout(this, dp(6), dp(6), maxRows);
        flow.addView(buildAllChip());
        for (AccountData a : ordered) {
            flow.addView(buildAccountChip(a));
        }
        outer.addView(flow, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (needFold) {
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(dp(64), dp(32));
            tlp.leftMargin = dp(8);
            outer.addView(buildToggleButton(), tlp);
        }
        return outer;
    }

    /** v21236：固定在账号条右侧的「展开 ▾ / 收起 ▴」按钮（折叠/展开都在同一个屏幕位置） */
    private TextView buildToggleButton() {
        boolean open = expanded;
        TextView btn = tv(open ? "收起 ▴" : "展开 ▾", 12, open ? 0xFF2F3540 : 0xFF5B6270, false);
        btn.setGravity(Gravity.CENTER);
        btn.setBackground(rounded(open ? 0xFFEEF1F4 : 0xFFF4F6F8, 99));
        btn.setOnClickListener(v -> {
            expanded = !expanded;
            render();
        });
        return btn;
    }

    private View buildAllChip() {
        boolean selected = "all".equals(selAccount);
        LinearLayout chip = chipShell(selected);
        chip.addView(tv("全部账号", 12.5f, selected ? C_CARD : 0xFF3B4149, false));
        TextView cnt = tv(String.valueOf(accounts.isEmpty() ? emptyAccounts.size() : accounts.size()), 11,
                selected ? 0xCCFFFFFF : C_GRAY, false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = dp(4);
        chip.addView(cnt, lp);
        chip.setOnClickListener(v -> {
            selAccount = "all";
            render();
        });
        return chip;
    }

    private View buildAccountChip(AccountData a) {
        boolean selected = a.uid.equals(selAccount);
        LinearLayout chip = chipShell(selected);
        if (a.troubleCount > 0) {
            chip.addView(dot(C_RED));
        } else if (a.leftCount > 0) {
            chip.addView(dot(0xFFE8A12A));
        }
        chip.addView(tv(a.name, 12.5f, selected ? C_CARD : 0xFF3B4149, false));
        if (a.uid.equals(currentUid)) {
            TextView cur = tv("当前", 10, selected ? 0xFFFFFFFF : 0xFF6B7280, false);
            cur.setBackground(rounded(selected ? 0x38FFFFFF : C_TAG_BG, 4));
            cur.setPadding(dp(4), dp(1), dp(4), dp(1));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.leftMargin = dp(4);
            chip.addView(cur, lp);
        }
        if (a.leftCount > 0) {
            TextView cnt = tv("没完 " + a.leftCount, 11, selected ? 0xCCFFFFFF : C_GRAY, false);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.leftMargin = dp(4);
            chip.addView(cnt, lp);
        }
        if (a.mods.isEmpty() && !accounts.isEmpty()) {
            TextView off = tv("还没跑", 10, selected ? 0xCCFFFFFF : C_LIGHT, false);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.leftMargin = dp(4);
            chip.addView(off, lp);
        }
        chip.setOnClickListener(v -> {
            selAccount = a.uid;
            render();
        });
        return chip;
    }

    private LinearLayout chipShell(boolean selected) {
        LinearLayout chip = new LinearLayout(this);
        chip.setOrientation(LinearLayout.HORIZONTAL);
        chip.setGravity(Gravity.CENTER_VERTICAL);
        // v21239：账号 chip 左右内边距 11dp→9dp、间距 8dp→6dp（展开换行间距同步 6dp），一行能多放一个账号
        chip.setPadding(dp(9), dp(7), dp(9), dp(7));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(99));
        bg.setColor(selected ? C_GREEN : C_CARD);
        bg.setStroke(dp(1), selected ? C_GREEN : C_BORDER);
        chip.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = dp(6);
        chip.setLayoutParams(lp);
        return chip;
    }

    private View dot(int color) {
        View v = new View(this);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(color);
        v.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(6), dp(6));
        lp.rightMargin = dp(5);
        v.setLayoutParams(lp);
        return v;
    }

    // ==================== 导航 & 工具 ====================

    /** 底部导航：首页 tab 直接退回主界面；其余 tab 带 page 参数回主壳。 */
    private void bindBottomNav(View nav) {
        int[] ids = {R.id.st_nav_home, R.id.st_nav_log, R.id.st_nav_config,
                R.id.st_nav_dd, R.id.st_nav_settings};
        for (int i = 0; i < ids.length; i++) {
            final int page = i;
            View v = nav.findViewById(ids[i]);
            if (v == null) {
                continue;
            }
            v.setOnClickListener(x -> {
                if (page == 0) {
                    finish();
                    return;
                }
                android.content.Intent intent = new android.content.Intent(this, NativeShellActivity.class);
                intent.putExtra("page", page);
                intent.addFlags(android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP
                        | android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP);
                startActivity(intent);
                finish();
            });
        }
        int selected = androidx.core.content.ContextCompat.getColor(this, R.color.st_nav_selected);
        android.widget.ImageView icon = nav.findViewById(R.id.st_nav_home_icon);
        if (icon != null) {
            icon.setColorFilter(selected, android.graphics.PorterDuff.Mode.SRC_IN);
        }
        TextView label = nav.findViewById(R.id.st_nav_home_text);
        if (label != null) {
            label.setTextColor(selected);
        }
    }

    private String readCurrentUid() {
        try {
            File f = new File(FileUtil.CONFIG_DIRECTORY_FILE, "current_uid.txt");
            if (f.exists()) {
                String s = FileUtil.readFromFile(f);
                if (s != null && !s.trim().isEmpty()) {
                    return s.trim();
                }
            }
        } catch (Throwable ignored) {
        }
        try {
            String u = UserIdMap.getCurrentUid();
            if (u != null && !u.isEmpty()) {
                return u;
            }
        } catch (Throwable ignored) {
        }
        return "";
    }

    private String displayNameFor(String uid) {
        if (uid == null || uid.isEmpty()) {
            return "";
        }
        String nick = "";
        try {
            nick = UserIdMap.getShowName(uid);
        } catch (Throwable ignored) {
        }
        if (nick == null || nick.trim().isEmpty() || nick.contains("*")
                || nick.equals(uid) || "未知用户".equals(nick) || nick.matches("\\d+")) {
            String n2 = NicknameStore.get(uid);
            nick = (n2 != null && !n2.trim().isEmpty() && !n2.contains("*")) ? n2 : "";
        }
        return nick == null ? "" : nick.trim();
    }

    private String fmtTime(long ts) {
        return new SimpleDateFormat("HH:mm", Locale.ROOT).format(new Date(ts));
    }

    private TextView tv(String text, float sp, int color, boolean bold) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(sp);
        tv.setTextColor(color);
        if (bold) {
            tv.setTypeface(tv.getTypeface(), android.graphics.Typeface.BOLD);
        }
        return tv;
    }

    private GradientDrawable rounded(int color, int radiusDp) {
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(radiusDp));
        bg.setColor(color);
        return bg;
    }

    private LinearLayout.LayoutParams square(int size) {
        return new LinearLayout.LayoutParams(size, size);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    /** 自动换行的流式布局（账号条用）；maxRows>0 时只排前 maxRows 行，其余子项不显示（折叠态） */
    private static final class FlowLayout extends ViewGroup {
        private final int hGap;
        private final int vGap;
        private final int maxRows;
        private final List<View> hidden = new ArrayList<>();

        FlowLayout(Context context, int hGap, int vGap, int maxRows) {
            super(context);
            this.hGap = hGap;
            this.vGap = vGap;
            this.maxRows = maxRows;
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int widthSize = MeasureSpec.getSize(widthMeasureSpec);
            int widthMode = MeasureSpec.getMode(widthMeasureSpec);
            int maxWidth = widthMode == MeasureSpec.UNSPECIFIED ? Integer.MAX_VALUE : widthSize;
            int y = 0;
            int x = 0;
            int row = 0;
            int rowHeight = 0;
            int maxUsed = 0;
            hidden.clear();
            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                child.measure(MeasureSpec.makeMeasureSpec(maxWidth, MeasureSpec.AT_MOST),
                        MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
                int cw = child.getMeasuredWidth();
                int ch = child.getMeasuredHeight();
                int lp = x == 0 ? 0 : hGap;
                if (x > 0 && x + lp + cw > maxWidth) {
                    if (maxRows > 0 && row + 1 >= maxRows) {
                        // 折叠态：超过行数上限的子项不显示
                        hidden.add(child);
                        child.measure(MeasureSpec.makeMeasureSpec(0, MeasureSpec.EXACTLY),
                                MeasureSpec.makeMeasureSpec(0, MeasureSpec.EXACTLY));
                        continue;
                    }
                    maxUsed = Math.max(maxUsed, x);
                    y += rowHeight + vGap;
                    x = 0;
                    row++;
                    rowHeight = 0;
                    lp = 0;
                }
                x += lp + cw;
                rowHeight = Math.max(rowHeight, ch);
            }
            maxUsed = Math.max(maxUsed, x);
            int height = y + rowHeight;
            setMeasuredDimension(widthMode == MeasureSpec.UNSPECIFIED ? maxUsed : widthSize,
                    resolveSize(height, heightMeasureSpec));
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int maxWidth = r - l;
            int x = 0;
            int y = 0;
            int row = 0;
            int rowHeight = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                if (hidden.contains(child)) {
                    child.layout(0, 0, 0, 0);
                    continue;
                }
                int cw = child.getMeasuredWidth();
                int ch = child.getMeasuredHeight();
                int lp = x == 0 ? 0 : hGap;
                if (x > 0 && x + lp + cw > maxWidth) {
                    if (maxRows > 0 && row + 1 >= maxRows) {
                        child.layout(0, 0, 0, 0);
                        continue;
                    }
                    y += rowHeight + vGap;
                    x = 0;
                    row++;
                    rowHeight = 0;
                    lp = 0;
                }
                x += lp;
                child.layout(x, y, x + cw, y + ch);
                x += cw;
                rowHeight = Math.max(rowHeight, ch);
            }
        }
    }
}
