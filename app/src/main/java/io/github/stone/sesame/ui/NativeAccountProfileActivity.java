package io.github.stone.sesame.ui;

import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.fasterxml.jackson.core.type.TypeReference;

import java.io.File;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.github.stone.sesame.R;
import io.github.stone.sesame.entity.UserEntity;
import io.github.stone.sesame.ui.nativeui.UiKit;
import io.github.stone.sesame.util.AccountOrder;
import io.github.stone.sesame.util.FileUtil;
import io.github.stone.sesame.util.JsonUtil;
import io.github.stone.sesame.util.NicknameStore;
import io.github.stone.sesame.util.idMap.UserIdMap;

/**
 * 原生账号概况页：33 项最终字段（统计 5 项的日/月/年合并为一格、捐蛋三项合并为一格）。
 * 数据优先读 Dashboard::state 快照（任务进程写入）+ statistics.json（收/被与帮/浇/被水统计）+ status.json；
 * 升级过渡期快照缺值用当天 info 日志旧解析只读补显（不回写）。
 * 统计项面板按 6 组分类、每组可折叠，自适应一行 4/3/2 列，支持全选 / 取消全部 / 展开收起；
 * 表格首列「账号」固定不随横向滚动；账号行顺序与配置页排序一致。
 */
public class NativeAccountProfileActivity extends BaseActivity {

    private static final String PREF_NAME = "st_native_account_profile";
    private static final String KEY_COLS = "profile_cols_v2";
    private static final String KEY_PANEL_OPEN = "profile_panel_open";
    private static final String KEY_GROUP_OPEN = "profile_group_open";

    /** 表头底色（网页 #f7f9fc） */
    private static final int HEAD_BG = 0xFFF7F9FC;
    private static final int NAME_WIDTH = 130;
    private static final int NUM_WIDTH = 72;
    /** 表头高 / 数据行高（左右两块统一，保证固定列与滚动区逐行对齐） */
    private static final int HEAD_H = 40;
    private static final int ROW_H = 44;

    private static final String[] DEFAULT_COLS = {
            "totalEnergy", "friend", "statsReceived", "statsRobbed",
            "statsHelp", "statsWater", "statsWatered"
    };
    private static final String[] GROUP_ORDER = {"能量·计数", "森林·保护地", "庄园·小鸡", "农场·金豆", "物种·行走", "新村·健康"};

    /** 紧凑列：统计 5 项合并格、捐蛋合并格，表头与值都用 11sp，避免列过宽 */
    private static boolean isCompactCol(String key) {
        return "egg".equals(key) || (key != null && key.startsWith("stats"));
    }

    /** 列定义：key / 表头名 / 分组 / 列宽(dp) */
    private static final class Col {
        final String key;
        final String name;
        final String group;
        final int width;

        Col(String key, String name, String group, int width) {
            this.key = key;
            this.name = name;
            this.group = group;
            this.width = width;
        }
    }

    private static final Col[] COLS = {
            // 能量·计数
            new Col("totalEnergy", "总能量", "能量·计数", 104),
            new Col("friend", "好友数", "能量·计数", 72),
            new Col("statsReceived", "收(日/月/年)", "能量·计数", 160),
            new Col("statsRobbed", "被(日/月/年)", "能量·计数", 160),
            new Col("statsHelp", "帮(日/月/年)", "能量·计数", 146),
            new Col("statsWater", "浇水(日/月/年)", "能量·计数", 146),
            new Col("statsWatered", "被水(日/月/年)", "能量·计数", 146),
            // 森林·保护地
            new Col("vitality", "活力值", "森林·保护地", 84),
            new Col("certs", "证书总数", "森林·保护地", 88),
            new Col("protectCerts", "新保护地证书", "森林·保护地", 104),
            new Col("protectMedals", "新保护地勋章", "森林·保护地", 104),
            new Col("protectRank", "保护地累计排名", "森林·保护地", 116),
            // 庄园·小鸡
            new Col("egg", "捐蛋(今/史/存)", "庄园·小鸡", 112),
            new Col("chickenWeight", "小鸡体重", "庄园·小鸡", 88),
            new Col("chickenWeightDelta", "体重较昨日", "庄园·小鸡", 96),
            // 农场·金豆
            new Col("farmEggGold", "金蛋", "农场·金豆", 76),
            new Col("farmCrop", "当前作物", "农场·金豆", 104),
            new Col("farmStage", "作物阶段/等级", "农场·金豆", 180),
            new Col("farmProgress", "作物进度", "农场·金豆", 112),
            new Col("goldenBeans", "剩余金豆", "农场·金豆", 88),
            // 物种·行走
            new Col("dodoCards", "持卡共", "物种·行走", 80),
            new Col("dodoMedal", "物种勋章", "物种·行走", 88),
            new Col("dodoCollected", "累计收集", "物种·行走", 88),
            new Col("dodoBookMedal", "图鉴勋章", "物种·行走", 88),
            new Col("dodoBookProgress", "当前图鉴进度", "物种·行走", 104),
            new Col("walkKm", "累计走路km", "物种·行走", 118),
            new Col("walkEnergy", "路线能量", "物种·行走", 88),
            new Col("walkLines", "线路条数/完成次数", "物种·行走", 136),
            // 新村·健康
            new Col("healthEnergy", "健康岛能量", "新村·健康", 100),
            new Col("villageCoin", "乡村振兴币", "新村·健康", 96),
            new Col("villageName", "村名", "新村·健康", 150),
            new Col("villageDonateCount", "累计捐助次数", "新村·健康", 104),
            new Col("villageBuilt", "已建村庄", "新村·健康", 88)
    };

    private final List<String> colOrder = new ArrayList<>();
    private final Map<String, CheckBox> colChecks = new LinkedHashMap<>();
    private boolean updatingChecks = false;
    private TextView countView;
    private List<Map<String, Object>> all = new ArrayList<>();
    private Map<String, Object> donationByUid = new LinkedHashMap<>();

    private LinearLayout content;
    private LinearLayout panelCard;
    private LinearLayout tableLeft;
    private LinearLayout tableRight;
    private TextView emptyView;
    private TextView panelToggleValue;
    private TextView loadingView;
    private boolean panelOpen;
    private final Set<String> openGroups = new LinkedHashSet<>();
    private final Map<String, LinearLayout> groupBodies = new LinkedHashMap<>();
    private final Map<String, TextView> groupArrows = new LinkedHashMap<>();
    private TextView expandAllView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        loadCols();
        panelOpen = prefs().getBoolean(KEY_PANEL_OPEN, false);
        loadOpenGroups();

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(UiKit.BG_PAGE);
        root.addView(getLayoutInflater().inflate(R.layout.base_title, root, false),
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        int pad = UiKit.dp(this, 12);
        content.setPadding(pad, pad, pad, UiKit.dp(this, 24));
        scroll.addView(content, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);
        // 底部导航常驻（设置 → 查询工具进入，归属「设置」页签）
        io.github.stone.sesame.ui.nativeui.BottomNav.attach(this, root, 4);
        addGlobalWatermark();
        setBaseTitle("账号概况");
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        }

        content.addView(buildToggleCard());
        content.addView(buildPanelCard());
        content.addView(buildTableCard());
        emptyView = new TextView(this);
        emptyView.setText("暂无数据（先启动一次模块）");
        emptyView.setTextSize(13);
        emptyView.setTextColor(UiKit.TEXT_SECONDARY);
        emptyView.setGravity(Gravity.CENTER);
        emptyView.setPadding(0, UiKit.dp(this, 40), 0, UiKit.dp(this, 40));
        emptyView.setVisibility(View.GONE);
        content.addView(emptyView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        loadingView = new TextView(this);
        loadingView.setText("加载中…");
        loadingView.setTextSize(13);
        loadingView.setTextColor(UiKit.TEXT_SECONDARY);
        loadingView.setGravity(Gravity.CENTER);
        loadingView.setPadding(0, UiKit.dp(this, 30), 0, UiKit.dp(this, 30));
        content.addView(loadingView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        new Thread(this::loadData, "native-account-profile").start();
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            finish();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    /** 与 BaseActivity#setContentView(int) 一样补上全局水印（本页用代码建根布局，走不到那条路径） */
    private void addGlobalWatermark() {
        try {
            ViewGroup rootView = findViewById(android.R.id.content);
            if (rootView != null) {
                rootView.addView(new WatermarkView(this), new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            }
        } catch (Throwable ignored) {
        }
    }

    // ==================== 列选择 / 折叠面板 ====================

    private SharedPreferences prefs() {
        return getSharedPreferences(PREF_NAME, MODE_PRIVATE);
    }

    private void addCol(String key) {
        if (colOf(key) != null && !colOrder.contains(key)) {
            colOrder.add(key);
        }
    }

    /** 读取勾选：从未保存过用默认（第一组 7 项）；保存过空列表保持为空（取消全部后不再回落默认）；旧 key 自动迁移 */
    private void loadCols() {
        colOrder.clear();
        SharedPreferences p = prefs();
        if (!p.contains(KEY_COLS)) {
            for (String k : DEFAULT_COLS) {
                addCol(k);
            }
            return;
        }
        String saved = p.getString(KEY_COLS, "");
        if (saved == null || saved.trim().isEmpty()) {
            return;
        }
        boolean legacy = false;
        for (String raw : saved.split(",")) {
            String k = raw.trim();
            if (k.isEmpty()) {
                continue;
            }
            if (colOf(k) != null) {
                addCol(k);
                continue;
            }
            // v21126 及更早的 key 迁移
            switch (k) {
                case "col":
                    addCol("statsReceived");
                    addCol("statsRobbed");
                    legacy = true;
                    break;
                case "todayReceived":
                    addCol("statsReceived");
                    legacy = true;
                    break;
                case "todayRobbed":
                    addCol("statsRobbed");
                    legacy = true;
                    break;
                case "help":
                    addCol("statsHelp");
                    legacy = true;
                    break;
                case "water":
                    addCol("statsWater");
                    legacy = true;
                    break;
                case "waterDay":
                case "waterMonth":
                case "waterCount":
                    addCol("statsWatered");
                    legacy = true;
                    break;
                case "todayEgg":
                case "eggDonated":
                case "eggCurrent":
                    addCol("egg");
                    legacy = true;
                    break;
                case "energy":
                    addCol("totalEnergy");
                    legacy = true;
                    break;
                case "bean":
                    addCol("goldenBeans");
                    legacy = true;
                    break;
                case "eggGold":
                    addCol("farmEggGold");
                    legacy = true;
                    break;
                default:
                    // 已删除旧项（chickenName/chickenStatus/farmEggWait/walkSteps/eggWait 等）忽略
                    legacy = true;
                    break;
            }
        }
        if (legacy) {
            // 旧选择按新分组顺序重排，避免旧勾选顺序里统计项被拆散
            List<String> sorted = new ArrayList<>();
            for (Col c : COLS) {
                if (colOrder.contains(c.key)) {
                    sorted.add(c.key);
                }
            }
            colOrder.clear();
            colOrder.addAll(sorted);
        }
    }

    private void saveCols() {
        StringBuilder sb = new StringBuilder();
        for (String key : colOrder) {
            if (sb.length() > 0) {
                sb.append(',');
            }
            sb.append(key);
        }
        prefs().edit().putString(KEY_COLS, sb.toString()).apply();
    }

    private static Col colOf(String key) {
        for (Col c : COLS) {
            if (c.key.equals(key)) {
                return c;
            }
        }
        return null;
    }

    private void onColChanged(String key, boolean checked) {
        if (updatingChecks) {
            return;
        }
        if (checked) {
            if (!colOrder.contains(key)) {
                colOrder.add(key);
            }
        } else {
            colOrder.remove(key);
        }
        saveCols();
        updateSelCount();
        renderTable();
    }

    private void setAllCols(boolean checked) {
        updatingChecks = true;
        for (CheckBox cb : colChecks.values()) {
            cb.setChecked(checked);
        }
        updatingChecks = false;
        colOrder.clear();
        if (checked) {
            for (Col c : COLS) {
                colOrder.add(c.key);
            }
        }
        saveCols();
        updateSelCount();
        renderTable();
    }

    private void updateSelCount() {
        if (countView != null) {
            countView.setText("已选 " + colOrder.size() + " / " + COLS.length);
        }
    }

    private View buildToggleCard() {
        LinearLayout card = UiKit.card(this);
        LinearLayout row = UiKit.row(this);
        row.addView(UiKit.titleBlock(this, "统计项", "勾选要显示的列，勾选顺序即列顺序"),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        panelToggleValue = new TextView(this);
        panelToggleValue.setText(panelOpen ? "收起" : "展开");
        panelToggleValue.setTextSize(14);
        panelToggleValue.setTextColor(UiKit.BLUE);
        panelToggleValue.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        row.addView(panelToggleValue);
        row.setOnClickListener(v -> togglePanel());
        card.addView(row);
        return card;
    }

    private void togglePanel() {
        panelOpen = !panelOpen;
        panelCard.setVisibility(panelOpen ? View.VISIBLE : View.GONE);
        panelToggleValue.setText(panelOpen ? "收起" : "展开");
        prefs().edit().putBoolean(KEY_PANEL_OPEN, panelOpen).apply();
    }

    private TextView buildMiniButton(String text, boolean primary) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(12f);
        tv.setGravity(Gravity.CENTER);
        tv.setTextColor(primary ? Color.parseColor("#216EEE") : Color.parseColor("#5B667A"));
        tv.getPaint().setFakeBoldText(true);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(UiKit.dp(this, 12));
        bg.setColor(primary ? Color.parseColor("#F2F7FF") : Color.WHITE);
        bg.setStroke(UiKit.dp(this, 1),
                primary ? Color.parseColor("#BBD3FF") : Color.parseColor("#D5DCE8"));
        tv.setBackground(bg);
        tv.setPadding(UiKit.dp(this, 9), UiKit.dp(this, 6), UiKit.dp(this, 9), UiKit.dp(this, 7));
        return tv;
    }

    private void loadOpenGroups() {
        openGroups.clear();
        String saved = prefs().getString(KEY_GROUP_OPEN, "");
        if (saved == null) {
            return;
        }
        for (String g : saved.split(",")) {
            String k = g.trim();
            if (!k.isEmpty()) {
                openGroups.add(k);
            }
        }
    }

    private void saveOpenGroups() {
        StringBuilder sb = new StringBuilder();
        for (String g : openGroups) {
            if (sb.length() > 0) {
                sb.append(',');
            }
            sb.append(g);
        }
        prefs().edit().putString(KEY_GROUP_OPEN, sb.toString()).apply();
    }

    private View buildPanelCard() {
        panelCard = UiKit.card(this);
        int h = UiKit.dp(this, 14);
        int v = UiKit.dp(this, 12);
        panelCard.setPadding(h, v, h, v);
        panelCard.setVisibility(panelOpen ? View.VISIBLE : View.GONE);
        colChecks.clear();
        groupBodies.clear();
        groupArrows.clear();

        // 顶栏：已选 N / 41　全选　取消全部　展开全部/收起全部
        LinearLayout toolbar = new LinearLayout(this);
        toolbar.setOrientation(LinearLayout.HORIZONTAL);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        countView = new TextView(this);
        countView.setTextSize(12f);
        countView.setTextColor(UiKit.TEXT_SECONDARY);
        toolbar.addView(countView);
        View spacer = new View(this);
        toolbar.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));
        TextView selectAll = buildMiniButton("全选", true);
        selectAll.setOnClickListener(v1 -> setAllCols(true));
        toolbar.addView(selectAll);
        TextView clearAll = buildMiniButton("取消全部", false);
        clearAll.setOnClickListener(v1 -> setAllCols(false));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.leftMargin = UiKit.dp(this, 6);
        toolbar.addView(clearAll, clp);
        expandAllView = buildMiniButton("展开全部", false);
        expandAllView.setOnClickListener(v1 -> toggleAllGroups());
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        elp.leftMargin = UiKit.dp(this, 6);
        toolbar.addView(expandAllView, elp);
        panelCard.addView(toolbar);
        updateSelCount();

        for (String group : GROUP_ORDER) {
            List<Col> gc = new ArrayList<>();
            for (Col c : COLS) {
                if (group.equals(c.group)) {
                    gc.add(c);
                }
            }
            if (gc.isEmpty()) {
                continue;
            }
            // 分组标题条（点击折叠/展开本组）
            LinearLayout gh = new LinearLayout(this);
            gh.setOrientation(LinearLayout.HORIZONTAL);
            gh.setGravity(Gravity.CENTER_VERTICAL);
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(UiKit.dp(this, 6));
            bg.setColor(Color.parseColor("#F5F8FE"));
            gh.setBackground(bg);
            gh.setPadding(UiKit.dp(this, 8), UiKit.dp(this, 6), UiKit.dp(this, 8), UiKit.dp(this, 6));
            TextView arrow = new TextView(this);
            arrow.setTextSize(10f);
            arrow.setTextColor(Color.parseColor("#1F4E79"));
            arrow.setPadding(0, 0, UiKit.dp(this, 4), 0);
            gh.addView(arrow);
            groupArrows.put(group, arrow);
            TextView gt = new TextView(this);
            gt.setText(group);
            gt.setTextSize(12f);
            gt.setTextColor(Color.parseColor("#1F4E79"));
            gt.getPaint().setFakeBoldText(true);
            gh.addView(gt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView gcount = new TextView(this);
            gcount.setText(gc.size() + " 项");
            gcount.setTextSize(11f);
            gcount.setTextColor(Color.parseColor("#8A98AE"));
            gh.addView(gcount);
            gh.setOnClickListener(v1 -> toggleGroup(group));
            LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            glp.topMargin = UiKit.dp(this, 8);
            panelCard.addView(gh, glp);

            // 组内项：自适应一行 4 / 3 / 2 个
            LinearLayout body = new LinearLayout(this);
            body.setOrientation(LinearLayout.VERTICAL);
            groupBodies.put(group, body);
            for (List<Col> rowCols : packCols(gc)) {
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setBaselineAligned(false);
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rlp.topMargin = UiKit.dp(this, 2);
                body.addView(row, rlp);
                for (Col col : rowCols) {
                    CheckBox cb = new CheckBox(this);
                    cb.setText(col.name);
                    cb.setTextSize(12f);
                    cb.setTextColor(UiKit.TEXT_PRIMARY);
                    cb.setButtonTintList(ColorStateList.valueOf(UiKit.BLUE));
                    cb.setChecked(colOrder.contains(col.key));
                    cb.setPadding(0, UiKit.dp(this, 2), UiKit.dp(this, 2), UiKit.dp(this, 2));
                    cb.setMaxLines(2);
                    cb.setOnCheckedChangeListener((buttonView, isChecked) -> {
                        if (updatingChecks) {
                            return;
                        }
                        onColChanged(col.key, isChecked);
                    });
                    colChecks.put(col.key, cb);
                    row.addView(cb, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                }
            }
            panelCard.addView(body, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            applyGroupState(group);
        }
        updateExpandAllButton();

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = UiKit.dp(this, 8);
        params.bottomMargin = UiKit.dp(this, 8);
        panelCard.setLayoutParams(params);
        return panelCard;
    }

    /** 字段名估算宽度：中文等全角 2 单位，字母/符号 1 单位 */
    private static int nameUnits(String s) {
        int u = 0;
        if (s != null) {
            for (int i = 0; i < s.length(); i++) {
                u += s.charAt(i) < 128 ? 1 : 2;
            }
        }
        return u;
    }

    /** 自适应排版：本行最长名字 ≤8 单位放 4 个；9~13 放 3 个；>13 放 2 个 */
    private static List<List<Col>> packCols(List<Col> cols) {
        List<List<Col>> rows = new ArrayList<>();
        int i = 0;
        while (i < cols.size()) {
            List<Col> row = new ArrayList<>();
            int maxUnits = 0;
            while (i < cols.size()) {
                Col c = cols.get(i);
                int newMax = Math.max(maxUnits, nameUnits(c.name));
                int cap = newMax <= 8 ? 4 : (newMax <= 13 ? 3 : 2);
                if (!row.isEmpty() && row.size() + 1 > cap) {
                    break;
                }
                row.add(c);
                maxUnits = newMax;
                i++;
                if (row.size() >= cap) {
                    break;
                }
            }
            if (row.isEmpty()) {
                row.add(cols.get(i));
                i++;
            }
            rows.add(row);
        }
        return rows;
    }

    private void toggleGroup(String group) {
        if (openGroups.contains(group)) {
            openGroups.remove(group);
        } else {
            openGroups.add(group);
        }
        saveOpenGroups();
        applyGroupState(group);
        updateExpandAllButton();
    }

    private void applyGroupState(String group) {
        boolean open = openGroups.contains(group);
        LinearLayout body = groupBodies.get(group);
        if (body != null) {
            body.setVisibility(open ? View.VISIBLE : View.GONE);
        }
        TextView arrow = groupArrows.get(group);
        if (arrow != null) {
            arrow.setText(open ? "▾" : "▸");
        }
    }

    private void toggleAllGroups() {
        boolean allOpen = !groupBodies.isEmpty();
        for (String g : groupBodies.keySet()) {
            if (!openGroups.contains(g)) {
                allOpen = false;
                break;
            }
        }
        if (allOpen) {
            openGroups.clear();
        } else {
            openGroups.addAll(groupBodies.keySet());
        }
        saveOpenGroups();
        for (String g : groupBodies.keySet()) {
            applyGroupState(g);
        }
        updateExpandAllButton();
    }

    private void updateExpandAllButton() {
        if (expandAllView == null) {
            return;
        }
        boolean allOpen = !groupBodies.isEmpty();
        for (String g : groupBodies.keySet()) {
            if (!openGroups.contains(g)) {
                allOpen = false;
                break;
            }
        }
        expandAllView.setText(allOpen ? "收起全部" : "展开全部");
    }

    private View buildTableCard() {
        LinearLayout card = UiKit.card(this);
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.HORIZONTAL);
        tableLeft = new LinearLayout(this);
        tableLeft.setOrientation(LinearLayout.VERTICAL);
        wrap.addView(tableLeft, new LinearLayout.LayoutParams(
                UiKit.dp(this, NAME_WIDTH), ViewGroup.LayoutParams.WRAP_CONTENT));
        HorizontalScrollView hScroll = new HorizontalScrollView(this);
        hScroll.setHorizontalScrollBarEnabled(false);
        tableRight = new LinearLayout(this);
        tableRight.setOrientation(LinearLayout.VERTICAL);
        hScroll.addView(tableRight, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        wrap.addView(hScroll, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        card.addView(wrap, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = UiKit.dp(this, 4);
        card.setLayoutParams(params);
        return card;
    }

    // ==================== 取数 ====================

    private void loadData() {
        donationByUid = loadDonationCountByAccount();
        all = loadAccountProfile();
        runOnUiThread(() -> {
            if (isFinishing() || isDestroyed()) {
                return;
            }
            content.removeView(loadingView);
            renderTable();
        });
    }

    /** 今日捐蛋：仅取今天保存过的 status.json（跨天旧数据不返回） */
    private Map<String, Object> loadDonationCountByAccount() {
        Map<String, Object> out = new LinkedHashMap<>();
        try {
            File dir = FileUtil.CONFIG_DIRECTORY_FILE;
            File[] subs = dir == null ? null : dir.listFiles();
            Calendar cal = Calendar.getInstance();
            cal.set(Calendar.HOUR_OF_DAY, 0);
            cal.set(Calendar.MINUTE, 0);
            cal.set(Calendar.SECOND, 0);
            cal.set(Calendar.MILLISECOND, 0);
            long dayStart = cal.getTimeInMillis();
            if (subs != null) {
                for (File sub : subs) {
                    if (sub == null || !sub.isDirectory()) {
                        continue;
                    }
                    String uid = sub.getName();
                    if (!uid.matches("\\d{10,20}")) {
                        continue;
                    }
                    File st = new File(sub, "status.json");
                    if (!st.exists()) {
                        continue;
                    }
                    try {
                        String text = FileUtil.readFromFile(st);
                        if (text == null) {
                            continue;
                        }
                        Matcher mTime = Pattern.compile("\"saveTime\"\\s*:\\s*(\\d+)").matcher(text);
                        long saveTime = mTime.find() ? Long.parseLong(mTime.group(1)) : 0L;
                        if (saveTime > 0 && saveTime < dayStart) {
                            continue;
                        }
                        Matcher m = Pattern.compile("\"farm::donationCount\"\\s*:\\s*(\\d+)").matcher(text);
                        if (m.find()) {
                            out.put(uid, Integer.parseInt(m.group(1)));
                        }
                    } catch (Throwable ignored) {
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    private List<Map<String, Object>> loadAccountProfile() {
        List<Map<String, Object>> list = new ArrayList<>();
        try {
            for (String uid : AccountOrder.orderedUids()) {
                File dir = new File(FileUtil.CONFIG_DIRECTORY_FILE, uid);
                if (!dir.isDirectory()) {
                    continue;
                }
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("uid", uid);
                UserIdMap.loadSelf(uid);
                String name = NicknameStore.get(uid);
                if (name == null || name.isEmpty() || name.equals(uid)) {
                    UserEntity ue = UserIdMap.get(uid);
                    name = ue == null ? uid : ue.getShowName();
                }
                m.put("name", name);
                int friendCount = 0;
                try {
                    File friendFile = new File(dir, "friend.json");
                    if (friendFile.exists()) {
                        Map<String, Object> friends = JsonUtil.parseObject(
                                FileUtil.readFromFile(friendFile),
                                new TypeReference<Map<String, Object>>() {
                                });
                        friendCount = friends == null ? 0 : friends.size();
                    }
                } catch (Throwable ignored) {
                }
                m.put("friendCount", friendCount);
                Map<String, Object> stat = readAccountStat(uid);
                if (stat != null) {
                    m.put("day", stat.get("day"));
                    m.put("month", stat.get("month"));
                    m.put("year", stat.get("year"));
                }
                org.json.JSONObject snap = io.github.stone.sesame.data.DashboardState.read(uid);
                m.put("snap", snap);
                list.add(m);
            }
        } catch (Throwable ignored) {
        }
        return list;
    }

    /** 读单个账号 statistics.json 的今日/本月/今年 帮/浇水/被浇次数（与原统计一致） */
    private Map<String, Object> readAccountStat(String uid) {
        try {
            File f = new File(FileUtil.getUserConfigDirectoryFile(uid), "statistics.json");
            if (!f.exists()) {
                return null;
            }
            String json = FileUtil.readFromFile(f);
            Map<String, Object> root = JsonUtil.parseObject(json,
                    new TypeReference<Map<String, Object>>() {
                    });
            if (root == null) {
                return null;
            }
            Map<String, Object> item = new LinkedHashMap<>();
            for (String tt : new String[]{"day", "month", "year"}) {
                Map<String, Object> stat = new LinkedHashMap<>();
                Object sub = root.get(tt);
                if (sub instanceof Map) {
                    Map<?, ?> m = (Map<?, ?>) sub;
                    stat.put("collected", toInt(m.get("collected"), 0));
                    stat.put("robbed", toInt(m.get("robbed"), 0));
                    stat.put("helped", toInt(m.get("helped"), 0));
                    stat.put("watered", toInt(m.get("watered"), 0));
                    stat.put("wateredCount", toInt(m.get("wateredcount"), 0));
                    stat.put("time", toInt(m.get("time"), 0));
                } else {
                    stat.put("collected", 0);
                    stat.put("robbed", 0);
                    stat.put("helped", 0);
                    stat.put("watered", 0);
                    stat.put("wateredCount", 0);
                    stat.put("time", 0);
                }
                item.put(tt, stat);
            }
            return item;
        } catch (Throwable t) {
            return null;
        }
    }

    // ==================== 单元格取值 ====================

    private String cell(Map<String, Object> it, String key) {
        String uid = str(it.get("uid"));
        Object snapObj = it.get("snap");
        org.json.JSONObject snap = snapObj instanceof org.json.JSONObject ? (org.json.JSONObject) snapObj : null;
        switch (key) {
            case "friend":
                return String.valueOf(toInt(it.get("friendCount"), 0));
            case "statsReceived":
                return statSeries(it, "collected", "g");
            case "statsRobbed":
                return statSeries(it, "robbed", "g");
            case "statsHelp":
                return statSeries(it, "helped", null);
            case "statsWater":
                return statSeries(it, "watered", null);
            case "statsWatered":
                return statSeries(it, "wateredCount", null);
            case "egg": {
                Object today = donationByUid.containsKey(uid) ? donationByUid.get(uid) : null;
                int hist = io.github.stone.sesame.data.DashboardState.getInt(snap, "eggDonated");
                int cur = io.github.stone.sesame.data.DashboardState.getInt(snap, "eggCurrent");
                if (today == null && hist < 0 && cur < 0) {
                    return "—";
                }
                return (today == null ? "—" : String.valueOf(today)) + " / "
                        + (hist < 0 ? "—" : String.valueOf(hist)) + " / "
                        + (cur < 0 ? "—" : String.valueOf(cur));
            }
            case "totalEnergy": {
                int v = io.github.stone.sesame.data.DashboardState.getInt(snap, "totalEnergy");
                return v < 0 ? "—" : String.format(Locale.US, "%,d g", v);
            }
            case "vitality":
            case "certs":
            case "protectCerts":
            case "protectMedals":
            case "protectRank":
            case "walkEnergy":
            case "healthEnergy":
            case "villageDonateCount":
            case "villageBuilt": {
                int v = io.github.stone.sesame.data.DashboardState.getInt(snap, key);
                return v < 0 ? "—" : String.valueOf(v);
            }
            case "goldenBeans": {
                int v = io.github.stone.sesame.data.DashboardState.getInt(snap, "goldenBeans");
                return v < 0 ? "—" : (v + " 罐");
            }
            case "dodoCards": {
                int v = io.github.stone.sesame.data.DashboardState.getInt(snap, "dodoCards");
                return v < 0 ? "—" : (v + " 张");
            }
            case "dodoMedal":
            case "dodoCollected":
            case "dodoBookMedal": {
                int v = io.github.stone.sesame.data.DashboardState.getInt(snap, key);
                return v < 0 ? "—" : String.valueOf(v);
            }
            case "dodoBookProgress": {
                String s = io.github.stone.sesame.data.DashboardState.getString(snap, "dodoBookProgress");
                return s == null ? "—" : s;
            }
            case "farmEggGold": {
                String s = io.github.stone.sesame.data.DashboardState.getString(snap, "farmEggGold");
                return s == null ? "—" : s;
            }
            case "farmCrop":
            case "farmStage":
            case "farmProgress": {
                String s = io.github.stone.sesame.data.DashboardState.getString(snap, key);
                return s == null ? "—" : s;
            }
            case "chickenWeight": {
                double d = io.github.stone.sesame.data.DashboardState.getDouble(snap, "chickenWeight", Double.NaN);
                return Double.isNaN(d) ? "—" : String.format(Locale.US, "%.1f kg", d);
            }
            case "chickenWeightDelta": {
                double d = io.github.stone.sesame.data.DashboardState.getDouble(snap, "chickenWeightDelta", Double.NaN);
                return Double.isNaN(d) ? "—" : String.format(Locale.US, "%+.1f g", d);
            }
            case "walkKm": {
                String s = io.github.stone.sesame.data.DashboardState.getString(snap, "walkKm");
                if (s == null) {
                    return "—";
                }
                try {
                    return String.format(Locale.US, "%,.2f km", Double.parseDouble(s.trim()));
                } catch (Throwable t) {
                    return s + " km";
                }
            }
            case "walkLines": {
                int lines = io.github.stone.sesame.data.DashboardState.getInt(snap, "walkLines");
                int done = io.github.stone.sesame.data.DashboardState.getInt(snap, "walkLineDone");
                if (lines < 0 && done < 0) {
                    return "—";
                }
                if (lines >= 0 && done >= 0) {
                    return String.format(Locale.US, "%,d 条 / %,d 次", lines, done);
                }
                return lines >= 0 ? String.format(Locale.US, "%,d 条", lines) : String.format(Locale.US, "%,d 次", done);
            }
            case "villageCoin": {
                String s = io.github.stone.sesame.data.DashboardState.getString(snap, "villageCoin");
                return s == null ? "—" : s;
            }
            case "villageName": {
                String name = io.github.stone.sesame.data.DashboardState.getString(snap, "villageName");
                int idx = io.github.stone.sesame.data.DashboardState.getInt(snap, "villageIndex");
                if (name == null) {
                    return "—";
                }
                return idx > 0 ? (name + "（第" + idx + "村）") : name;
            }
            default:
                return "—";
        }
    }

    /** 合并格：日/月/年 各按 time 校验是否当期（对不上该位显示 —）；有有效值时末尾带单位（收/被 = g） */
    private static String statSeries(Map<String, Object> it, String field, String unit) {
        String[] parts = {"—", "—", "—"};
        boolean any = false;
        try {
            java.util.Calendar cal = java.util.Calendar.getInstance();
            int cy = cal.get(java.util.Calendar.YEAR);
            int cm = cal.get(java.util.Calendar.MONTH) + 1;
            int cd = cal.get(java.util.Calendar.DAY_OF_MONTH);
            Object yo = it.get("year");
            Object mo = it.get("month");
            Object dyo = it.get("day");
            int yt = yo instanceof Map ? toInt(((Map<?, ?>) yo).get("time"), -1) : -1;
            int mt = mo instanceof Map ? toInt(((Map<?, ?>) mo).get("time"), -1) : -1;
            int dt = dyo instanceof Map ? toInt(((Map<?, ?>) dyo).get("time"), -1) : -1;
            boolean yearOk = (yt == cy);
            boolean monthOk = yearOk && (mt == cm);
            boolean dayOk = monthOk && (dt == cd);
            boolean[] valid = {dayOk, monthOk, yearOk};
            Object[] src = {dyo, mo, yo};
            for (int i = 0; i < 3; i++) {
                if (valid[i] && src[i] instanceof Map) {
                    parts[i] = String.valueOf(toInt(((Map<?, ?>) src[i]).get(field), 0));
                    any = true;
                }
            }
        } catch (Throwable ignored) {
        }
        String joined = parts[0] + "/" + parts[1] + "/" + parts[2];
        if (any && unit != null && !unit.isEmpty()) {
            joined += unit;
        }
        return joined;
    }

    // ==================== 渲染表格 ====================

    /**
     * 左侧「账号/昵称」列固定不随横向滚动，右侧其余列放在 HorizontalScrollView；
     * 左右按同一行高（表头 HEAD_H / 数据行 ROW_H / 分隔线 1px）逐行对齐，表头两侧均为 HEAD_BG。
     */
    private void renderTable() {
        if (tableLeft == null || tableRight == null) {
            return;
        }
        tableLeft.removeAllViews();
        tableRight.removeAllViews();

        // 表头
        TextView nameHead = buildCell("账号", 12, UiKit.TEXT_SECONDARY, true, true);
        nameHead.setBackgroundColor(HEAD_BG);
        tableLeft.addView(nameHead, new LinearLayout.LayoutParams(
                UiKit.dp(this, NAME_WIDTH), UiKit.dp(this, HEAD_H)));
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setBackgroundColor(HEAD_BG);
        int rightWidth = 0;
        for (String key : colOrder) {
            Col col = colOf(key);
            if (col == null) {
                continue;
            }
            int w = colWidth(key);
            rightWidth += w;
            head.addView(buildCell(col.name, isCompactCol(key) ? 11 : 12, UiKit.TEXT_SECONDARY, false, false),
                    new LinearLayout.LayoutParams(w, UiKit.dp(this, HEAD_H)));
        }
        tableRight.addView(head, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, UiKit.dp(this, HEAD_H)));

        if (!all.isEmpty()) {
            tableLeft.addView(buildDivider(UiKit.dp(this, NAME_WIDTH)));
            if (rightWidth > 0) {
                tableRight.addView(buildDivider(rightWidth));
            }
        }

        for (int idx = 0; idx < all.size(); idx++) {
            Map<String, Object> it = all.get(idx);
            String name = str(it.get("name"));
            if (name.isEmpty()) {
                name = str(it.get("uid"));
            }
            TextView nameCell = buildCell(name, 14, UiKit.TEXT_PRIMARY, true, true);
            nameCell.setBackgroundColor(Color.WHITE);
            tableLeft.addView(nameCell, new LinearLayout.LayoutParams(
                    UiKit.dp(this, NAME_WIDTH), UiKit.dp(this, ROW_H)));
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            for (String key : colOrder) {
                if (colOf(key) == null) {
                    continue;
                }
                row.addView(buildCell(cell(it, key), isCompactCol(key) ? 11 : 14,
                        UiKit.TEXT_PRIMARY, false, false), new LinearLayout.LayoutParams(
                        colWidth(key), UiKit.dp(this, ROW_H)));
            }
            tableRight.addView(row, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, UiKit.dp(this, ROW_H)));
            if (idx < all.size() - 1) {
                tableLeft.addView(buildDivider(UiKit.dp(this, NAME_WIDTH)));
                if (rightWidth > 0) {
                    tableRight.addView(buildDivider(rightWidth));
                }
            }
        }

        if (emptyView != null) {
            emptyView.setVisibility(all.isEmpty() ? View.VISIBLE : View.GONE);
        }
    }

    /** 单个单元格：账号列左侧 16dp，其它列 8dp，数字右对齐并单行省略 */
    private TextView buildCell(String text, float size, int color,
                               boolean ellipsize, boolean nameCol) {
        TextView tv = new TextView(this);
        tv.setText(text == null ? "" : text);
        tv.setTextSize(size);
        tv.setTextColor(color);
        tv.setSingleLine(true);
        if (ellipsize) {
            tv.setEllipsize(android.text.TextUtils.TruncateAt.END);
        }
        int left = UiKit.dp(this, nameCol ? 16 : 8);
        tv.setPadding(left, UiKit.dp(this, 11), UiKit.dp(this, 8), UiKit.dp(this, 11));
        tv.setGravity(nameCol ? (Gravity.START | Gravity.CENTER_VERTICAL)
                : (Gravity.END | Gravity.CENTER_VERTICAL));
        return tv;
    }

    private View buildDivider(int widthPx) {
        View line = new View(this);
        line.setBackgroundColor(UiKit.LINE);
        line.setLayoutParams(new LinearLayout.LayoutParams(
                Math.max(1, widthPx), Math.max(1, UiKit.dp(this, 0.6f))));
        return line;
    }

    private int colWidth(String key) {
        Col col = colOf(key);
        return UiKit.dp(this, col == null ? NUM_WIDTH : col.width);
    }

    // ==================== 小工具 ====================

    private static int toInt(Object o, int def) {
        if (o instanceof Number) {
            return ((Number) o).intValue();
        }
        if (o == null) {
            return def;
        }
        try {
            return Integer.parseInt(String.valueOf(o).trim());
        } catch (Throwable t) {
            return def;
        }
    }

    private static String str(Object o) {
        if (o == null) {
            return "";
        }
        if (o instanceof Double || o instanceof Float) {
            double d = ((Number) o).doubleValue();
            if (!Double.isNaN(d) && !Double.isInfinite(d) && d == Math.rint(d)) {
                return String.valueOf((long) d);
            }
            return String.valueOf(d);
        }
        return String.valueOf(o);
    }
}
