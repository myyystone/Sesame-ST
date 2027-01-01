package io.github.stone.sesame.ui;

import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import io.github.stone.sesame.R;
import io.github.stone.sesame.data.ConfigV2;
import io.github.stone.sesame.data.FieldActions;
import io.github.stone.sesame.data.GlobalConfig;
import io.github.stone.sesame.data.Model;
import io.github.stone.sesame.data.ModelConfig;
import io.github.stone.sesame.data.ModelField;
import io.github.stone.sesame.data.task.ModelTask;
import io.github.stone.sesame.entity.AlipayGoldenBeansMallItem;
import io.github.stone.sesame.entity.AlipayWelfareFundTaskList;
import io.github.stone.sesame.entity.AlipayGoldTicketTaskList;
import io.github.stone.sesame.entity.AlipayUser;
import io.github.stone.sesame.entity.IdAndName;
import io.github.stone.sesame.ui.nativeui.FieldDepend;
import io.github.stone.sesame.ui.nativeui.FieldGroupMap;
import io.github.stone.sesame.ui.nativeui.UiKit;
import io.github.stone.sesame.util.FileUtil;
import io.github.stone.sesame.util.ForestRestrictStore;
import io.github.stone.sesame.util.FriendFieldFilter;
import io.github.stone.sesame.util.IconRegistry;
import io.github.stone.sesame.util.Log;
import io.github.stone.sesame.util.NicknameStore;
import io.github.stone.sesame.util.ToastUtil;
import io.github.stone.sesame.util.idMap.*;

/**
 * 原生配置页：对应 web_st/index.html 的六屏，全部在同一个 Activity 里切换。
 * 0 模型列表 / 1 字段列表 / 2 执行选择 / 3 选人 / 4 文本编辑 / 5 账号顺序。
 * 返回键逐级后退。
 */
public class NativeModelConfigActivity extends BaseActivity {

    public static final String EXTRA_USER_ID = "userId";
    public static final String EXTRA_USER_NAME = "userName";
    public static final String EXTRA_GLOBAL = "global";
    public static final String EXTRA_MODEL = "modelCode";
    /** v21169 P4：备份与恢复页入口复用——"export"/"import" 时配置加载完成后自动弹出对应文件窗；不带此参数走原逻辑 */
    public static final String EXTRA_AUTO_ACTION = "sesame.autoAction";

    private static final int LEVEL_MODELS = 0;
    private static final int LEVEL_FIELDS = 1;
    private static final int LEVEL_RUNPICK = 2;
    private static final int LEVEL_SELECT = 3;
    private static final int LEVEL_TEXT = 4;
    private static final int LEVEL_ACCOUNTS = 5;

    private static final int MENU_EXPORT_CONFIG = 1;
    private static final int MENU_IMPORT_CONFIG = 2;
    private static final int MENU_DELETE_CONFIG = 3;
    private static final int MENU_RESTORE_LATEST_CONFIG = 4;
    private static final int REQUEST_EXPORT_CONFIG = 2001;
    private static final int REQUEST_IMPORT_CONFIG = 2002;

    private String userId;
    private String userName;
    private boolean globalEdit;
    private boolean ready;
    private boolean dirty;
    /** v21166 P1-4：导出时是否剔除黑名单类字段（在导出确认框里选定，落盘前生效） */
    private boolean exportStripBlacklist;
    private final Object friendScopeOwner = new Object();
    private Set<String> accountFriendIds;
    private String accountFriendIdsUid;

    private LinearLayout content;
    private ScrollView scroll;
    /** 主内容层（模块列表 / 字段详情），子页覆盖层打开期间保持原视图不动。 */
    private LinearLayout mainContent;
    private ScrollView mainScroll;
    /** 子页覆盖层（选择项 / 选人 / 文本 / 账号顺序）：盖在主内容上方，返回只撤掉这层，详情页和滚动位置天然不变。 */
    private LinearLayout overlayContent;
    private ScrollView overlayScroll;
    private boolean overlayOpen;
    /** 同级重绘（展开/折叠、改开关等）后恢复滚动位置用的序号，防止旧监听误恢复。 */
    private int scrollRestoreGen;
    private LinearLayout searchBar;
    private EditText searchEdit;
    private TextView searchClear;
    /** 模块列表搜索的结果容器（模块列表或字段命中列表）。 */
    private LinearLayout modelResultsBox;
    /** 模块列表搜索为空时才显示的“森林受限/独立配置”等尾部块。 */
    private LinearLayout modelFooterBox;
    /** 模块字段页搜索的结果容器。 */
    private LinearLayout fieldResultsBox;
    /** 选人页的列表区域（普通单列或庄园套装两列都放在这里，搜索只过滤这里）。 */
    private LinearLayout selListArea;
    private TextView selAllButton;
    private TextView selInvertButton;
    private TextView selCountText;
    private String selKeyword = "";
    private boolean selDirty;
    private boolean selOrnamentsSplit;
    private int selOrnamentsAccountCount;
    private List<String> selSplitLeft;
    private List<String> selSplitRight;
    private View highlightedRow;
    private Drawable highlightedOriginalBg;

    private int level = LEVEL_MODELS;
    /** 各屏各自的滚动位置：换屏时保存旧屏、恢复目标屏，避免三屏共用一个滚动条导致位置串台。 */
    private final java.util.Map<Integer, Integer> levelScrollY = new java.util.HashMap<>();
    private ModelConfig curModel;
    private final Map<String, View> fieldViews = new LinkedHashMap<>();
    /** 字段页一级分组的展开状态缓存（key = 模块|分组）。 */
    private final Map<String, Boolean> fieldGroupOpen = new LinkedHashMap<>();
    /** 字段页搜索关键词（对齐 web 的「搜索本模块配置项」）。 */
    private String fieldQuery = "";

    /** 全局模式下待写盘的字段：modelCode|fieldCode */
    private final Set<String> dirtyGlobalKeys = new LinkedHashSet<>();

    /** 选人页状态 */
    private ModelField<?> selField;
    private final List<SelRow> selRows = new ArrayList<>();
    /** 选人页每个 id 对应的原始 IdAndName；用于判断是否好友以及保留长按入口的上下文。 */
    private final Map<String, Object> selSources = new LinkedHashMap<>();
    private boolean selOrdered;
    private boolean selCountable;
    /** 路线主题多选弹窗内的「兜底主题」(行内单选)：选中行的 themeId，提交时写入 AntSports|walkFallbackTheme */
    private String selFallbackThemeId;
    private EditText selSearch;

    /** 文本编辑页 */
    private ModelField<?> textField;
    private EditText textInput;

    /** 账号顺序页 */
    private ModelField<?> accField;
    private final List<String> accUids = new ArrayList<>();
    private final List<String> accNames = new ArrayList<>();

    /** 执行选择页 */
    private final Set<String> pickedModels = new LinkedHashSet<>();

    private static class SelRow {
        final String id;
        final String name;
        final Object source;
        boolean checked;
        int count;
        /** 候选列表原始顺序：取消勾选后按该顺序回到未选区，与重新进入列表时的顺序一致。 */
        int candidateOrder = Integer.MAX_VALUE;

        SelRow(String id, String name, boolean checked, int count) {
            this(id, name, checked, count, null);
        }

        SelRow(String id, String name, boolean checked, int count, Object source) {
            this.id = id;
            this.name = name;
            this.checked = checked;
            this.count = count;
            this.source = source;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Intent intent = getIntent();
        userId = intent.getStringExtra(EXTRA_USER_ID);
        userName = intent.getStringExtra(EXTRA_USER_NAME);
        globalEdit = intent.getBooleanExtra(EXTRA_GLOBAL, false);
        if (globalEdit) {
            userId = null;
        }
        // ST 没有“默认账号配置”：单账号配置必须带合法账号；全局页才允许无账号。
        if (!globalEdit && TextUtils.isEmpty(userId)) {
            ToastUtil.show(this, "请先选择账号");
            finish();
            return;
        }
        // 配置页选择器的作用域：全局页好友=所有账号并集，单账号页=该账号自己的好友。
        // 作用域按页面归属持有，切页/返回时重新应用，旧页面销毁不清掉新页面的作用域。
        applyFriendScope();
        AccountOrnamentsOverride.setEditingAccount(userId);
        if (globalEdit) {
            AccountOrnamentsOverride.enable();
        } else {
            AccountOrnamentsOverride.enableForAccount(userId);
        }

        setContentView(R.layout.activity_native_config);
        mainContent = findViewById(R.id.st_cfg_content);
        mainScroll = findViewById(R.id.st_cfg_scroll);
        overlayContent = findViewById(R.id.st_cfg_overlay_content);
        overlayScroll = findViewById(R.id.st_cfg_overlay_scroll);
        content = mainContent;
        scroll = mainScroll;
        searchBar = findViewById(R.id.st_cfg_searchbar);
        searchEdit = findViewById(R.id.st_cfg_search);
        searchClear = findViewById(R.id.st_cfg_search_clear);

        setBaseTitle("配置");
        showAccountContext();
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        }
        bindBottomNav();

        searchClear.setOnClickListener(v -> searchEdit.setText(""));
        searchEdit.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                String text = s == null ? "" : s.toString().trim();
                searchClear.setVisibility(text.isEmpty() ? View.GONE : View.VISIBLE);
                if (ready && level == LEVEL_MODELS) {
                    updateModelSearchResults();
                }
            }
        });

        showLoading();
        new Thread(this::doInit, "native-config-init").start();
    }

    private String accountLabel() {
        if (globalEdit) {
            return "全局配置";
        }
        String label = userName == null ? "" : userName.trim();
        if (!isUsableAccountName(label)) {
            String resolved = null;
            try {
                resolved = userId == null ? null : UserIdMap.getShowName(userId);
            } catch (Throwable ignored) {
            }
            if (isUsableAccountName(resolved)) {
                label = resolved;
            } else {
                String nick = userId == null ? null : NicknameStore.get(userId);
                if (isUsableAccountName(nick)) {
                    label = nick;
                }
            }
        }
        return isUsableAccountName(label) ? label : "当前账号";
    }

    private boolean isUsableAccountName(String name) {
        if (name == null) {
            return false;
        }
        String s = name.trim();
        return !s.isEmpty() && !s.matches("\\d{10,20}") && !"未知用户".equals(s)
                && !"配置".equals(s) && !"当前账号".equals(s);
    }

    /** 顶部小号账号/全局标签：页面主标题保持简短，账号信息统一放副标题。 */
    private void showAccountContext() {
        setBaseSubtitle(accountLabel());
        setBaseSubtitleTextColor(UiKit.TEXT_SECONDARY);
    }

    private void doInit() {
        try {
            Model.initAllModel();
            // 只设查看态内存 uid，不写 current_uid.txt，避免查看其它账号配置后首页/设置页显示错账号
            UserIdMap.setViewingUserId(userId);
            UserIdMap.load(userId);
            if (globalEdit) {
                ConfigV2.loadGlobal();
            } else {
                ConfigV2.load(userId);
            }
            // 旧版 NewSettingsActivity.doInit 的列表数据源初始化：
            // 原生配置页之前只加载了 UserIdMap/ConfigV2，导致好友、套装等选择列表空或来源错误。
            CooperationIdMap.load(userId);
            VitalityBenefitIdMap.load(userId);
            GameCenterMallItemMap.load(userId);
            FarmOrnamentsIdMap.load(userId);
            MemberBenefitIdMap.load(userId);
            PromiseSimpleTemplateIdMap.load(userId);
            TreeIdMap.load();
            ReserveIdMap.load();
            AnimalIdMap.load();
            MarathonIdMap.load();
            NewAncientTreeIdMap.load();
            BeachIdMap.load();
            PlantSceneIdMap.load();
            IconRegistry.load();
            rpcRequestMap.load();
            ForestHuntIdMap.load();
            MemberCreditSesameTaskListMap.load();
            AntForestVitalityTaskListMap.load();
            AntForestHuntTaskListMap.load();
            AntFarmDoFarmTaskListMap.load();
            AntFarmDrawMachineTaskListMap.load();
            AntFarmChickenChefTaskListMap.load();
            AntDodoTaskListMap.load();
            AntOceanAntiepTaskListMap.load();
            AntOceanFishBlackListMap.load();
            AntOrchardTaskListMap.load();
            AntOrchardDrawTaskListMap.load();
            GoldenBeansTaskListMap.load();
            GoldenBeansMallItemMap.load();
            AlipayGoldenBeansMallItem.clear();
            MonopolyTaskListMap.load();
            AntStallTaskListMap.load();
            AntSportsTaskListMap.load();
            AntMemberTaskListMap.load();
            WelfareFundTaskListMap.load();
            AlipayWelfareFundTaskList.clear();
            GoldTicketTaskListMap.load();
            AlipayGoldTicketTaskList.clear();
            PathThemeMapListMap.load();
        } catch (Throwable t) {
            Log.printStackTrace(t);
        }
        runOnUiThread(() -> {
            ready = true;
            String modelCode = getIntent().getStringExtra(EXTRA_MODEL);
            if (!TextUtils.isEmpty(modelCode)) {
                openModel(modelCode);
            } else {
                renderModels();
                // v21169 P4：备份页「导出配置/导入配置」入口，复用本页已闭环的 SAF 文件窗
                String autoAction = getIntent().getStringExtra(EXTRA_AUTO_ACTION);
                if ("export".equals(autoAction)) {
                    startExportConfig();
                } else if ("import".equals(autoAction)) {
                    startImportConfig();
                }
            }
        });
    }

    private void showLoading() {
        content.removeAllViews();
        TextView tv = new TextView(this);
        tv.setText("加载中…");
        tv.setTextSize(14);
        tv.setTextColor(UiKit.TEXT_SECONDARY);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(0, UiKit.dp(this, 40), 0, 0);
        content.addView(tv);
    }

    // ==================== 第 1 屏：模型列表 ====================

    private void renderModels() {
        switchLevel(LEVEL_MODELS);
        curModel = null;
        fieldQuery = "";
        setBaseTitle("配置");
        showAccountContext();
        detachFromParent(searchBar);
        content.removeAllViews();
        fieldViews.clear();

        if (globalEdit) {
            content.addView(globalHint());
            content.addView(executeBar());
        } else {
            content.addView(accountToolbar());
        }

        // 搜索框放进内容区、紧挨模块列表（旧 web 的位置），不再是屏幕最上面那条
        searchBar.setVisibility(View.VISIBLE);
        content.addView(searchBar);

        modelResultsBox = new LinearLayout(this);
        modelResultsBox.setOrientation(LinearLayout.VERTICAL);
        content.addView(modelResultsBox);

        modelFooterBox = new LinearLayout(this);
        modelFooterBox.setOrientation(LinearLayout.VERTICAL);
        content.addView(modelFooterBox);

        // web 位置：模块列表之后才是「森林受限中」红框 / 独立配置
        if (!globalEdit) {
            long until = readForestUntil();
            if (until > System.currentTimeMillis()) {
                modelFooterBox.addView(restrictBox(until));
            }
            if (GlobalConfig.isUseGlobal(userId)) {
                modelFooterBox.addView(independentBox());
            }
        }
        updateModelSearchResults();
    }

    private void detachFromParent(View view) {
        if (view == null) {
            return;
        }
        ViewParent parent = view.getParent();
        if (parent instanceof ViewGroup) {
            ((ViewGroup) parent).removeView(view);
        }
    }

    private void updateModelSearchResults() {
        if (modelResultsBox == null) {
            return;
        }
        modelResultsBox.removeAllViews();
        String keyword = searchEdit.getText() == null ? "" : searchEdit.getText().toString().trim();
        boolean hasQuery = !keyword.isEmpty();
        if (modelFooterBox != null) {
            modelFooterBox.setVisibility(hasQuery ? View.GONE : View.VISIBLE);
        }
        if (hasQuery) {
            renderSearchHits(keyword);
        } else {
            renderModuleList();
        }
    }

    private void renderModuleList() {
        if (modelResultsBox == null) {
            return;
        }
        LinearLayout card = UiKit.card(this);
        int index = 0;
        for (ModelConfig modelConfig : ModelTask.getModelConfigMap().values()) {
            if (modelConfig == null) {
                continue;
            }
            if (index > 0) {
                card.addView(UiKit.divider(this));
            }
            card.addView(modelRow(modelConfig));
            index++;
        }
        if (index == 0) {
            modelResultsBox.addView(emptyText("暂无配置项"));
            return;
        }
        modelResultsBox.addView(card);
    }

    /** 全局配置页：补回 ▶ 立即执行 / ▶ 强制执行 / 执行（选择模块）三个入口。
     *  此前只在账号页的 accountToolbar 里画了，全局页漏掉，属遗漏。 */
    private View executeBar() {
        LinearLayout row = UiKit.row(this);
        TextView spacer = new TextView(this);
        row.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));

        TextView run = smallButton("▶ 立即执行", UiKit.BLUE);
        run.setOnClickListener(v -> runAll(false));
        LinearLayout.LayoutParams runParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        runParams.rightMargin = UiKit.dp(this, 6);
        row.addView(run, runParams);

        TextView force = smallButton("▶ 强制执行", UiKit.FORCE_RED);
        force.setOnClickListener(v -> runAll(true));
        LinearLayout.LayoutParams forceParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        forceParams.rightMargin = UiKit.dp(this, 6);
        row.addView(force, forceParams);

        TextView pick = smallButton("执行", UiKit.BLUE);
        pick.setOnClickListener(v -> openRunPick());
        row.addView(pick);
        return row;
    }

    /** 顶部：全局开关 + 执行 / 强制 / 执行选择 */
    private View accountToolbar() {
        LinearLayout row = UiKit.row(this);

        TextView label = new TextView(this);
        label.setText("全局");
        label.setTextSize(13);
        label.setTextColor(UiKit.TEXT_SECONDARY);
        row.addView(label);

        final Switch sw = new Switch(this);
        sw.setChecked(GlobalConfig.isUseGlobal(userId));
        final boolean[] ignoreSwitch = {false};
        UiKit.bindSwitch(sw, isChecked -> {
            if (ignoreSwitch[0]) {
                return;
            }
            boolean old = GlobalConfig.isUseGlobal(userId);
            if (old == isChecked) {
                return;
            }
            // 先拨回原状态，确认后才真正切换，取消则保持原样
            ignoreSwitch[0] = true;
            sw.setChecked(old);
            ignoreSwitch[0] = false;
            confirmAction(isChecked ? "确定开启跟随全局？" : "确定改为本账号独立配置？", () -> {
                if (GlobalConfig.setUseGlobal(userId, isChecked)) {
                    ConfigV2.applyGlobalConfig(userId);
                    ToastUtil.show(this, isChecked ? "已使用全局配置" : "已改为本账号独立配置");
                    renderModels();
                } else {
                    ToastUtil.show(this, "切换失败，请重试");
                    renderModels();
                }
            });
        }, 22, 36);
        LinearLayout.LayoutParams swParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        swParams.rightMargin = UiKit.dp(this, 8);
        row.addView(sw, swParams);

        View spacer = new View(this);
        row.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));

        TextView run = smallButton("▶ 立即执行", UiKit.BLUE);
        run.setOnClickListener(v -> runAll(false));
        LinearLayout.LayoutParams runParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        runParams.rightMargin = UiKit.dp(this, 6);
        row.addView(run, runParams);

        TextView force = smallButton("▶ 强制执行", 0xFFE54545);
        force.setOnClickListener(v -> runAll(true));
        LinearLayout.LayoutParams forceParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        forceParams.rightMargin = UiKit.dp(this, 6);
        row.addView(force, forceParams);

        TextView pick = smallButton("执行", UiKit.BLUE);
        pick.setOnClickListener(v -> openRunPick());
        row.addView(pick);
        return row;
    }

    private View globalHint() {
        final String full = "这是全局配置：这里改动的项会应用到所有账号；某个账号需要单独设置时，"
                + "在该账号的配置里点「独立」即可。";
        android.text.SpannableString ss = new android.text.SpannableString(full);
        // 与 web 一致：重点词加粗、放大、换蓝色（web 用 <b>全局配置</b>）
        emphasize(ss, full, "全局配置", 1.12f, UiKit.BLUE);
        emphasize(ss, full, "独立", 1.12f, UiKit.BLUE);
        TextView tv = new TextView(this);
        tv.setText(ss);
        tv.setTextSize(12);
        tv.setTextColor(0xFF1F4E79);
        tv.setLineSpacing(0, 1.25f);
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setColor(0xFFEEF6FF);
        bg.setStroke(UiKit.dp(this, 1), 0xFFCFE4FF);
        bg.setCornerRadius(UiKit.dp(this, 8));
        tv.setBackground(bg);
        tv.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 8), UiKit.dp(this, 12), UiKit.dp(this, 8));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.leftMargin = UiKit.dp(this, 10);
        params.rightMargin = UiKit.dp(this, 10);
        params.topMargin = UiKit.dp(this, 8);
        params.bottomMargin = UiKit.dp(this, 4);
        tv.setLayoutParams(params);
        return tv;
    }

    /** 给 ss 中所有出现的关键词加样式（粗体 + 相对字号 + 颜色）。 */
    private void emphasize(android.text.SpannableString ss, String full, String word,
                           float scale, int color) {
        int from = 0;
        while (true) {
            int i = full.indexOf(word, from);
            if (i < 0) {
                break;
            }
            int end = i + word.length();
            ss.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD),
                    i, end, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            ss.setSpan(new android.text.style.RelativeSizeSpan(scale),
                    i, end, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            ss.setSpan(new android.text.style.ForegroundColorSpan(color),
                    i, end, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            from = end;
        }
    }

    private long readForestUntil() {
        try {
            return ForestRestrictStore.readUntil(userId);
        } catch (Throwable t) {
            return 0L;
        }
    }

    /** 森林受限框：到期时间 + 试探 + 解除 */
    private View restrictBox(final long until) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        // web .restrict-box：红底红框红字 #fff2f0/#ffccc7/#a8071a，按钮蓝 #1677ff
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setColor(0xFFFFF2F0);
        bg.setStroke(UiKit.dp(this, 1), 0xFFFFCCC7);
        bg.setCornerRadius(UiKit.dp(this, 8));
        box.setBackground(bg);
        box.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 6), UiKit.dp(this, 10), UiKit.dp(this, 6));

        TextView text = new TextView(this);
        String time = new SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.CHINA).format(new Date(until));
        text.setText("森林受限中 · 到期 " + time);
        text.setTextSize(12);
        text.setTextColor(0xFFA8071A);
        box.addView(text, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView probe = smallButton("试探", 0xFF1677FF, 0x00000000);
        probe.setTextSize(12f);
        probe.setPadding(UiKit.dp(this, 6), UiKit.dp(this, 3), UiKit.dp(this, 6), UiKit.dp(this, 3));
        probe.setOnClickListener(v -> {
            try {
                Intent intent = new Intent("com.eg.android.AlipayGphone.sesame.forestProbe");
                intent.setPackage("com.eg.android.AlipayGphone");
                sendBroadcast(intent);
                ToastUtil.show(this, "试探命令已发送，结果见日志");
            } catch (Throwable t) {
                ToastUtil.show(this, "发送失败：" + t.getMessage());
            }
        });
        LinearLayout.LayoutParams probeParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        probeParams.leftMargin = UiKit.dp(this, 8);
        box.addView(probe, probeParams);

        TextView clear = smallButton("解除", 0xFF1677FF, 0x00000000);
        clear.setTextSize(12f);
        clear.setPadding(UiKit.dp(this, 6), UiKit.dp(this, 3), UiKit.dp(this, 6), UiKit.dp(this, 3));
        clear.setOnClickListener(v -> {
            try {
                ForestRestrictStore.clear();
                ToastUtil.show(this, "已解除，现在可以正常收能量/浇水");
            } catch (Throwable t) {
                ToastUtil.show(this, "解除失败");
            }
            renderModels();
        });
        LinearLayout.LayoutParams clearParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clearParams.leftMargin = UiKit.dp(this, 6);
        box.addView(clear, clearParams);

        LinearLayout.LayoutParams boxParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        boxParams.leftMargin = UiKit.dp(this, 12);
        boxParams.rightMargin = UiKit.dp(this, 12);
        boxParams.topMargin = UiKit.dp(this, 6);
        boxParams.bottomMargin = UiKit.dp(this, 6);
        box.setLayoutParams(boxParams);
        return box;
    }

    /** 本账号独立配置清单：可逐项恢复跟随全局 */
    private View independentBox() {
        LinearLayout card = UiKit.card(this);
        Set<String> keys = GlobalConfig.getInheritFields(userId);

        TextView title = new TextView(this);
        title.setText("本账号独立配置（" + keys.size() + " 项）");
        title.setTextSize(14);
        title.setTextColor(UiKit.TEXT_PRIMARY);
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        title.setPadding(UiKit.dp(this, 16), UiKit.dp(this, 12), UiKit.dp(this, 16), UiKit.dp(this, 12));
        card.addView(title);

        if (keys.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("全部跟随全局");
            empty.setTextSize(13);
            empty.setTextColor(UiKit.TEXT_SECONDARY);
            empty.setPadding(UiKit.dp(this, 16), 0, UiKit.dp(this, 16), UiKit.dp(this, 14));
            card.addView(empty);
        } else {
            for (String key : keys) {
                if (TextUtils.isEmpty(key)) {
                    continue;
                }
                int idx = key.indexOf('|');
                if (idx <= 0 || idx >= key.length() - 1) {
                    continue;
                }
                final String modelCode = key.substring(0, idx);
                final String fieldCode = key.substring(idx + 1);
                card.addView(UiKit.divider(this));

                LinearLayout row = UiKit.row(this);
                TextView name = new TextView(this);
                name.setText(modelFieldLabel(modelCode, fieldCode));
                name.setTextSize(13.5f);
                name.setTextColor(UiKit.TEXT_PRIMARY);
                row.addView(name, new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                TextView back = smallButton("恢复跟随", UiKit.BLUE);
                back.setOnClickListener(v -> {
                    if (GlobalConfig.setInherit(userId, modelCode, fieldCode, true)) {
                        ConfigV2.applyGlobalConfig(userId);
                        ToastUtil.show(this, "已恢复跟随全局");
                        renderModels();
                    } else {
                        ToastUtil.show(this, "操作失败");
                    }
                });
                row.addView(back);
                card.addView(row);
            }
        }

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = UiKit.dp(this, 10);
        card.setLayoutParams(params);
        return card;
    }

    private String modelFieldLabel(String modelCode, String fieldCode) {
        String modelName = modelCode;
        String fieldName = fieldCode;
        ModelConfig mc = ModelTask.getModelConfigMap().get(modelCode);
        if (mc != null) {
            if (!TextUtils.isEmpty(mc.getName())) {
                modelName = mc.getName();
            }
            ModelField<?> field = mc.getFields().get(fieldCode);
            if (field != null && !TextUtils.isEmpty(field.getName())) {
                fieldName = field.getName();
            }
        }
        return modelName + " · " + fieldName;
    }

    private View modelRow(final ModelConfig modelConfig) {
        LinearLayout row = UiKit.row(this);

        TextView name = new TextView(this);
        name.setText(modelConfig.getName());
        name.setTextSize(17);
        name.setTextColor(UiKit.TEXT_PRIMARY);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        row.addView(name, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView meta = new TextView(this);
        meta.setText(modelConfig.getFields().size() + " 项");
        meta.setTextSize(13);
        meta.setTextColor(UiKit.TEXT_SECONDARY);
        LinearLayout.LayoutParams metaParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        metaParams.leftMargin = UiKit.dp(this, 8);
        row.addView(meta, metaParams);

        boolean enabled = false;
        ModelField<?> enableField = modelConfig.getFields().get("enable");
        if (enableField != null) {
            enabled = Boolean.TRUE.equals(enableField.getValue());
        }
        TextView state = stateTag(enabled);
        LinearLayout.LayoutParams stateParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        stateParams.leftMargin = UiKit.dp(this, 8);
        row.addView(state, stateParams);

        TextView arrow = new TextView(this);
        arrow.setText("›");
        arrow.setTextSize(16);
        arrow.setTextColor(Color.parseColor("#C8C9CC"));
        LinearLayout.LayoutParams arrowParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        arrowParams.leftMargin = UiKit.dp(this, 8);
        row.addView(arrow, arrowParams);

        row.setOnClickListener(v -> openModel(modelConfig.getCode()));
        return row;
    }

    /** 已开启/未开启 状态徽标（web .state / .state.on）：开启绿描边浅绿底，关闭灰描边透明底。 */
    private TextView stateTag(boolean enabled) {
        TextView tv = new TextView(this);
        tv.setText(enabled ? "已开启" : "未开启");
        tv.setTextSize(11);
        tv.setTextColor(enabled ? 0xFF1A9E5C : 0xFF969799);
        android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
        d.setColor(enabled ? 0xFFF2FBF6 : 0x00000000);
        d.setStroke(UiKit.dp(this, 1), enabled ? 0xFFB7E3C9 : 0xFFE5E5E5);
        d.setCornerRadius(UiKit.dp(this, 9));
        tv.setBackground(d);
        tv.setPadding(UiKit.dp(this, 7), UiKit.dp(this, 1), UiKit.dp(this, 7), UiKit.dp(this, 1));
        return tv;
    }

    /** 搜索结果：命中字段名或编码，点了跳到该模型并定位到那一行。 */
    private void renderSearchHits(String keyword) {
        String kw = keyword.toLowerCase(Locale.US);
        LinearLayout card = UiKit.card(this);
        int count = 0;
        for (ModelConfig modelConfig : ModelTask.getModelConfigMap().values()) {
            if (modelConfig == null) {
                continue;
            }
            for (ModelField<?> field : modelConfig.getFields().values()) {
                if (field == null) {
                    continue;
                }
                String name = field.getName() == null ? "" : field.getName().toLowerCase(Locale.US);
                String code = field.getCode() == null ? "" : field.getCode().toLowerCase(Locale.US);
                if (!name.contains(kw) && !code.contains(kw)) {
                    continue;
                }
                if (count > 0) {
                    card.addView(UiKit.divider(this));
                }
                card.addView(searchHitRow(modelConfig, field));
                count++;
            }
        }
        if (count == 0) {
            modelResultsBox.addView(emptyText("没有匹配的配置项"));
            return;
        }
        modelResultsBox.addView(card);
    }

    private View searchHitRow(final ModelConfig modelConfig, final ModelField<?> field) {
        LinearLayout row = UiKit.row(this);

        LinearLayout block = new LinearLayout(this);
        block.setOrientation(LinearLayout.VERTICAL);

        TextView name = new TextView(this);
        name.setText(field.getName());
        name.setTextSize(15);
        name.setTextColor(UiKit.TEXT_PRIMARY);
        block.addView(name);

        TextView sub = new TextView(this);
        sub.setText(modelConfig.getName());
        sub.setTextSize(12);
        sub.setTextColor(UiKit.TEXT_SECONDARY);
        block.addView(sub);

        row.addView(block, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView arrow = new TextView(this);
        arrow.setText("定位 ›");
        arrow.setTextSize(12);
        arrow.setTextColor(UiKit.BLUE);
        row.addView(arrow);

        row.setOnClickListener(v -> {
            openModel(modelConfig.getCode());
            // 旧版 openHit：清掉模块搜索，再定位字段，返回时不会回到命中列表
            if (searchEdit != null) {
                searchEdit.setText("");
            }
            locateField(field.getCode());
        });
        return row;
    }

    /**
     * 定位到当前模块里的某个字段：
     * - 清掉字段搜索；
     * - 展开所在分组/二级分组；
     * - 目标被上级开关收起时，改为定位上级并提示（不改配置）；
     * - 滚动到目标并做约 1.8 秒的浅蓝高亮（旧版 flashHighlight 的等价实现）。
     */
    private void locateField(String fieldCode) {
        if (curModel == null || TextUtils.isEmpty(fieldCode)) {
            return;
        }
        ModelField<?> target = curModel.getFields().get(fieldCode);
        if (target == null || target.isHidden()) {
            return;
        }
        if (!isVisible(target)) {
            String parentCode = target.getParentCode();
            ModelField<?> parent = TextUtils.isEmpty(parentCode) ? null : curModel.getFields().get(parentCode);
            if (parent == null) {
                ToastUtil.show(this, "当前项不可见，请先开启上级开关");
                return;
            }
            ToastUtil.show(this, "该项被「"
                    + (TextUtils.isEmpty(parent.getName()) ? parent.getCode() : parent.getName())
                    + "」收起，请先开启它");
            target = parent;
        }
        final String code = target.getCode();
        fieldQuery = "";
        String g = FieldGroupMap.groupOf(curModel.getCode(), code);
        if (g != null && !g.isEmpty()) {
            int bar = g.indexOf('|');
            String top = bar >= 0 ? g.substring(0, bar) : g;
            setFieldGroupOpen(curModel.getCode() + "|" + top, true);
            if (bar >= 0) {
                String sub = g.substring(bar + 1);
                if (!sub.isEmpty()) {
                    setFieldSubOpen(curModel.getCode() + "|" + top + "|" + sub, true);
                }
            }
        }
        if (level == LEVEL_FIELDS) {
            renderFields();
        }
        scroll.postDelayed(() -> {
            View row = fieldViews.get(code);
            if (row == null) {
                return;
            }
            int[] targetLoc = new int[2];
            int[] scrollLoc = new int[2];
            row.getLocationInWindow(targetLoc);
            scroll.getLocationInWindow(scrollLoc);
            int targetTop = targetLoc[1] - scrollLoc[1] + scroll.getScrollY();
            // 先立即滚到目标（长列表 smoothScroll 可能超过 1.8s，高亮会在到达前就消失），
            // 再开始高亮，保证用户真正看到目标行变色。
            scroll.scrollTo(0, Math.max(0, targetTop - scroll.getHeight() / 3));
            flashHighlight(row);
        }, 90);
    }

    private void flashHighlight(View row) {
        restoreHighlight();
        highlightedRow = row;
        highlightedOriginalBg = row.getBackground();
        // 搜索定位高亮：琥珀橙底 + 橙色描边，比浅蓝醒目，文字仍保持原色。
        GradientDrawable highlight = new GradientDrawable();
        highlight.setColor(0xFFFFE58F);
        highlight.setStroke(UiKit.dp(this, 2), 0xFFFA8C16);
        highlight.setCornerRadius(UiKit.dp(this, 6));
        row.setBackground(highlight);
        saveHandler.postDelayed(() -> {
            if (highlightedRow == row) {
                restoreHighlight();
            }
        }, 2000);
    }

    private void restoreHighlight() {
        if (highlightedRow != null) {
            try {
                highlightedRow.setBackground(highlightedOriginalBg);
            } catch (Throwable ignored) {
            }
        }
        highlightedRow = null;
        highlightedOriginalBg = null;
    }

    // ==================== 第 2 屏：字段列表 ====================

    private void openModel(String modelCode) {
        ModelConfig modelConfig = ModelTask.getModelConfigMap().get(modelCode);
        if (modelConfig == null) {
            ToastUtil.show(this, "配置不存在");
            return;
        }
        curModel = modelConfig;
        switchLevel(LEVEL_FIELDS);
        fieldQuery = "";
        searchBar.setVisibility(View.GONE);
        setBaseTitle(modelConfig.getName());
        showAccountContext();
        renderFields();
    }

    /** 底部导航常驻：与主 Shell / 日志详情页一致（原生化时二级页把导航丢了，20261214 补回）。 */
    private void bindBottomNav() {
        int[] ids = {R.id.st_nav_home, R.id.st_nav_log, R.id.st_nav_config,
                R.id.st_nav_dd, R.id.st_nav_settings};
        for (int i = 0; i < ids.length; i++) {
            final int page = i;
            View v = findViewById(ids[i]);
            if (v == null) {
                continue;
            }
            v.setOnClickListener(x -> {
                // 配置页（index 2）就是当前页，点了直接回主界面
                if (page == 2) {
                    finish();
                    return;
                }
                Intent intent = new Intent(this, NativeShellActivity.class);
                intent.putExtra("page", page);
                intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP
                        | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                startActivity(intent);
                finish();
            });
        }
        int selected = androidx.core.content.ContextCompat.getColor(this, R.color.st_nav_selected);
        android.widget.ImageView icon = findViewById(R.id.st_nav_config_icon);
        if (icon != null) {
            icon.setColorFilter(selected, android.graphics.PorterDuff.Mode.SRC_IN);
        }
        TextView label = findViewById(R.id.st_nav_config_text);
        if (label != null) {
            label.setTextColor(selected);
        }
    }

    // ==================== 子页覆盖层 / 字段页滚动保持 ====================

    /** 进入子页覆盖层：盖在主内容上方，不改动主内容（字段详情页）任何视图或滚动位置。 */
    private void openOverlay(int overlayLevel) {
        if (overlayContent == null || overlayScroll == null) {
            return;
        }
        scrollRestoreGen++;
        overlayContent.removeAllViews();
        overlayScroll.scrollTo(0, 0);
        overlayScroll.setVisibility(View.VISIBLE);
        // 主层仅隐藏不销毁：保留视图与滚动位置，也避免读到/点到覆盖层下面的内容
        if (mainScroll != null) {
            mainScroll.setVisibility(View.INVISIBLE);
        }
        overlayOpen = true;
        level = overlayLevel;
        content = overlayContent;
        scroll = overlayScroll;
    }

    /** 撤掉子页覆盖层并回到字段详情页；主详情页视图没重建过，滚动位置一像素不变。 */
    private void closeOverlayToFields(ModelField<?> changedField) {
        if (!overlayOpen) {
            restoreFieldTitle();
            if (changedField != null) {
                refreshFieldRow(changedField);
            }
            return;
        }
        overlayContent.removeAllViews();
        overlayScroll.scrollTo(0, 0);
        overlayScroll.setVisibility(View.GONE);
        if (mainScroll != null) {
            mainScroll.setVisibility(View.VISIBLE);
        }
        overlayOpen = false;
        content = mainContent;
        scroll = mainScroll;
        level = LEVEL_FIELDS;
        restoreFieldTitle();
        if (changedField != null) {
            refreshFieldRow(changedField);
        }
    }

    private void restoreFieldTitle() {
        if (curModel == null) {
            return;
        }
        setBaseTitle(TextUtils.isEmpty(curModel.getName()) ? "配置" : curModel.getName());
        showAccountContext();
    }

    /** 只更新被改动的那一行（值/选中数量/独立标记），不重建整页。 */
    private void refreshFieldRow(ModelField<?> field) {
        if (field == null || curModel == null || overlayOpen) {
            return;
        }
        View old = fieldViews.get(field.getCode());
        if (old == null) {
            return;
        }
        ViewParent parent = old.getParent();
        if (!(parent instanceof ViewGroup)) {
            return;
        }
        ViewGroup vg = (ViewGroup) parent;
        int index = vg.indexOfChild(old);
        if (index < 0) {
            return;
        }
        try {
            View row = buildFieldRow(field);
            vg.removeViewAt(index);
            vg.addView(row, index);
            fieldViews.put(field.getCode(), row);
        } catch (Throwable t) {
            Log.printStackTrace(t);
        }
    }

    /** 字段页内重绘（展开/折叠、改开关等）保持当前滚动位置，避免跳回顶部。 */
    private void renderFieldsKeepingPosition() {
        if (overlayOpen) {
            return;
        }
        final int y = mainScroll == null ? 0 : mainScroll.getScrollY();
        renderFields();
        restoreMainScrollY(y);
    }

    /** 等内容重新布局完成后再恢复滚动位置（内容高度没测出来前滚会被夹成 0）。 */
    private void restoreMainScrollY(final int y) {
        if (y <= 0 || mainScroll == null || mainContent == null) {
            return;
        }
        final int gen = ++scrollRestoreGen;
        mainScroll.getViewTreeObserver().addOnGlobalLayoutListener(
                new android.view.ViewTreeObserver.OnGlobalLayoutListener() {
                    @Override
                    public void onGlobalLayout() {
                        if (mainScroll == null || mainContent == null) {
                            return;
                        }
                        if (gen != scrollRestoreGen) {
                            mainScroll.getViewTreeObserver().removeOnGlobalLayoutListener(this);
                            return;
                        }
                        if (mainContent.getHeight() <= 0) {
                            return;
                        }
                        mainScroll.getViewTreeObserver().removeOnGlobalLayoutListener(this);
                        int max = Math.max(0, mainContent.getHeight() - mainScroll.getHeight());
                        mainScroll.scrollTo(0, Math.min(y, max));
                    }
                });
    }

    /** 按 FieldGroupMap 的组内相对位置规则排字段（锚点前/后），未登记的保持原顺序。 */
    private List<ModelField<?>> applyGroupPosition(String modelCode, List<ModelField<?>> fields) {
        if (fields == null || fields.size() <= 1) {
            return fields;
        }
        List<ModelField<?>> out = new ArrayList<>(fields);
        for (ModelField<?> f : fields) {
            if (f == null) {
                continue;
            }
            String[] rule = FieldGroupMap.positionOf(modelCode, f.getCode());
            if (rule == null || rule.length < 2 || rule[0] == null) {
                continue;
            }
            ModelField<?> anchor = null;
            for (ModelField<?> x : out) {
                if (x != null && rule[0].equals(x.getCode())) {
                    anchor = x;
                    break;
                }
            }
            if (anchor == null || anchor == f) {
                continue;
            }
            out.remove(f);
            int anchorIndex = out.indexOf(anchor);
            if (anchorIndex < 0) {
                out.add(f);
                continue;
            }
            int target = "before".equals(rule[1]) ? anchorIndex : anchorIndex + 1;
            out.add(Math.max(0, Math.min(target, out.size())), f);
        }
        return out;
    }

    private void renderFields() {
        if (curModel == null) {
            return;
        }
        switchLevel(LEVEL_FIELDS);
        setBaseTitle(TextUtils.isEmpty(curModel.getName()) ? "配置" : curModel.getName());
        showAccountContext();
        searchBar.setVisibility(View.GONE);
        content.removeAllViews();
        fieldViews.clear();

        if (globalEdit) {
            content.addView(fieldsRunBar());
            content.addView(globalFieldHint());
        } else {
            content.addView(fieldsRunBar());
            if (hasGlobalItems()) {
                content.addView(batchInheritBar());
            }
        }
        content.addView(fieldSearchBar());

        fieldResultsBox = new LinearLayout(this);
        fieldResultsBox.setOrientation(LinearLayout.VERTICAL);
        content.addView(fieldResultsBox);
        updateFieldSearchResults();
    }

    private void updateFieldSearchResults() {
        if (fieldResultsBox == null) {
            return;
        }
        fieldResultsBox.removeAllViews();
        fieldViews.clear();
        if (curModel == null) {
            return;
        }
        String query = fieldQuery == null ? "" : fieldQuery.trim().toLowerCase(Locale.US);
        if (!query.isEmpty()) {
            renderFieldSearchHits(query);
            return;
        }
        renderFieldList();
    }

    private void renderFieldList() {
        if (curModel == null || fieldResultsBox == null) {
            return;
        }
        List<ModelField<?>> visible = new ArrayList<>();
        for (ModelField<?> field : curModel.getFields().values()) {
            if (field == null || !isVisible(field)) {
                continue;
            }
            visible.add(field);
        }
        if (visible.isEmpty()) {
            fieldResultsBox.addView(emptyText("暂无配置项"));
            return;
        }

        String modelCode = curModel.getCode();
        // 按 web 版 GROUP_MAP 归类：未分组字段保持原位，分组收成一张可折叠卡（位置取组内第一个字段）
        Map<String, List<ModelField<?>>> groups = new LinkedHashMap<>();
        List<Object> seq = new ArrayList<>();
        for (ModelField<?> field : visible) {
            String group = FieldGroupMap.groupOf(modelCode, field.getCode());
            if (group == null || group.isEmpty()) {
                seq.add(field);
                continue;
            }
            int bar = group.indexOf('|');
            String top = bar >= 0 ? group.substring(0, bar) : group;
            if (!groups.containsKey(top)) {
                seq.add(top);
                groups.put(top, new ArrayList<>());
            }
            groups.get(top).add(field);
        }

        // 分组顺序与 web 的 GROUP_ORDER 一致；未列出的排最后，同 rank 保持首次出现顺序
        String[] order = FieldGroupMap.orderOf(modelCode);
        List<Object> ordered = new ArrayList<>(seq);
        ordered.sort((a, b) -> Integer.compare(rankOfGroup(order, a), rankOfGroup(order, b)));

        LinearLayout card = UiKit.card(this);
        int index = 0;
        for (Object item : ordered) {
            if (item instanceof ModelField) {
                ModelField<?> field = (ModelField<?>) item;
                if (index > 0) {
                    card.addView(UiKit.divider(this));
                }
                View row = buildFieldRow(field);
                fieldViews.put(field.getCode(), row);
                card.addView(row);
                index++;
            } else {
                if (index > 0) {
                    fieldResultsBox.addView(card);
                    card = UiKit.card(this);
                    index = 0;
                }
                fieldResultsBox.addView(buildFieldGroup(modelCode, (String) item, groups.get(item)));
            }
        }
        if (index > 0) {
            fieldResultsBox.addView(card);
        }
    }

    private void renderFieldSearchHits(String query) {
        LinearLayout card = UiKit.card(this);
        int count = 0;
        for (ModelField<?> field : curModel.getFields().values()) {
            if (field == null || field.isHidden() || !matchField(field, query)) {
                continue;
            }
            if (count > 0) {
                card.addView(UiKit.divider(this));
            }
            card.addView(fieldSearchHitRow(field));
            count++;
        }
        if (count == 0) {
            fieldResultsBox.addView(emptyText("没有匹配的配置项"));
            return;
        }
        fieldResultsBox.addView(card);
    }

    private View fieldSearchHitRow(final ModelField<?> field) {
        LinearLayout row = UiKit.row(this);
        TextView name = new TextView(this);
        name.setText(field.getName());
        name.setTextSize(15);
        name.setTextColor(UiKit.TEXT_PRIMARY);
        row.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView arrow = new TextView(this);
        arrow.setText("定位 ›");
        arrow.setTextSize(12);
        arrow.setTextColor(UiKit.BLUE);
        row.addView(arrow);
        row.setOnClickListener(v -> locateField(field.getCode()));
        return row;
    }

    private static int rankOfGroup(String[] order, Object item) {
        if (!(item instanceof String)) {
            return -1;
        }
        return FieldGroupMap.rank(order, (String) item);
    }

    /** 字段页顶部：搜索框 + 展开/折叠（对齐 web「搜索本模块配置项」+「展开/折叠」）。 */
    private View fieldSearchBar() {
        LinearLayout row = UiKit.row(this);
        row.setBackgroundColor(0xFFFFFFFF);

        final EditText edit = new EditText(this);
        edit.setSingleLine(true);
        edit.setHint("搜索本模块配置项（名称/编码）");
        edit.setTextSize(13);
        edit.setTextColor(UiKit.TEXT_PRIMARY);
        edit.setHintTextColor(0xFFB8BEC9);
        edit.setBackgroundResource(R.drawable.st_bg_search);
        edit.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 6), UiKit.dp(this, 12), UiKit.dp(this, 6));
        edit.setText(fieldQuery == null ? "" : fieldQuery);
        edit.setSelection(edit.getText() == null ? 0 : edit.getText().length());
        edit.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                String q = s == null ? "" : s.toString();
                if (!q.equals(fieldQuery)) {
                    fieldQuery = q;
                    updateFieldSearchResults();
                }
            }
        });
        row.addView(edit, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView expand = smallButton("展开", 0xFFFFFFFF, UiKit.BLUE);
        expand.setOnClickListener(v -> setAllFieldGroups(true));
        LinearLayout.LayoutParams ep = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ep.leftMargin = UiKit.dp(this, 6);
        row.addView(expand, ep);

        TextView collapse = smallButton("折叠", 0xFFFFFFFF, UiKit.BLUE);
        collapse.setOnClickListener(v -> setAllFieldGroups(false));
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cp.leftMargin = UiKit.dp(this, 6);
        row.addView(collapse, cp);
        return row;
    }

    private boolean matchField(ModelField<?> field, String query) {
        String name = field.getName() == null ? "" : field.getName().toLowerCase(Locale.US);
        String code = field.getCode() == null ? "" : field.getCode().toLowerCase(Locale.US);
        return name.contains(query) || code.contains(query);
    }

    /** 展开 / 折叠本模块的全部分组；顺带清空搜索词，否则看起来"点了没反应"。 */
    private void setAllFieldGroups(boolean open) {
        if (curModel == null) {
            return;
        }
        String modelCode = curModel.getCode();
        for (ModelField<?> field : curModel.getFields().values()) {
            if (field == null) {
                continue;
            }
            String g = FieldGroupMap.groupOf(modelCode, field.getCode());
            if (g == null || g.isEmpty()) {
                continue;
            }
            int bar = g.indexOf('|');
            String top = bar >= 0 ? g.substring(0, bar) : g;
            setFieldGroupOpen(modelCode + "|" + top, open);
        }
        fieldQuery = "";
        renderFieldsKeepingPosition();
    }

    /** 一屏内某个一级分组的可折叠卡片（内部再按二级分组分小节）。 */
    private View buildFieldGroup(String modelCode, String groupName, List<ModelField<?>> fields) {
        final String key = modelCode + "|" + groupName;
        boolean open = isFieldGroupOpen(key);
        fields = applyGroupPosition(modelCode, fields);
        LinearLayout card = UiKit.card(this);
        card.addView(UiKit.groupHeader(this, groupName, fields.size(), " 项", open, () -> {
            setFieldGroupOpen(key, !open);
            renderFieldsKeepingPosition();
        }));
        if (!open) {
            return card;
        }

        // 二级分组：无二级的字段排最前，其余按首次出现顺序输出小节
        Map<String, List<ModelField<?>>> subs = new LinkedHashMap<>();
        List<ModelField<?>> plain = new ArrayList<>();
        for (ModelField<?> field : fields) {
            String g = FieldGroupMap.groupOf(modelCode, field.getCode());
            int bar = g == null ? -1 : g.indexOf('|');
            String sub = bar >= 0 ? g.substring(bar + 1) : "";
            if (sub.isEmpty()) {
                plain.add(field);
            } else {
                List<ModelField<?>> bucket = subs.get(sub);
                if (bucket == null) {
                    bucket = new ArrayList<>();
                    subs.put(sub, bucket);
                }
                bucket.add(field);
            }
        }

        int index = 0;
        for (ModelField<?> field : plain) {
            if (index > 0) {
                card.addView(UiKit.divider(this));
            }
            View row = buildFieldRow(field);
            fieldViews.put(field.getCode(), row);
            card.addView(row);
            index++;
        }
        for (Map.Entry<String, List<ModelField<?>>> entry : subs.entrySet()) {
            final String subKey = key + "|" + entry.getKey();
            final boolean subOpen = isFieldSubOpen(subKey);
            card.addView(UiKit.subHead(this, entry.getKey(), subOpen, () -> {
                setFieldSubOpen(subKey, !subOpen);
                renderFieldsKeepingPosition();
            }));
            if (!subOpen) {
                continue;
            }
            index = 0;
            for (ModelField<?> field : entry.getValue()) {
                if (index > 0) {
                    card.addView(UiKit.divider(this));
                }
                View row = buildFieldRow(field);
                fieldViews.put(field.getCode(), row);
                card.addView(row);
                index++;
            }
        }
        return card;
    }

    private boolean isFieldGroupOpen(String key) {
        Boolean cached = fieldGroupOpen.get(key);
        if (cached == null) {
            cached = getSharedPreferences("st_field_group", MODE_PRIVATE).getBoolean(key, true);
            fieldGroupOpen.put(key, cached);
        }
        return cached;
    }

    private void setFieldGroupOpen(String key, boolean open) {
        fieldGroupOpen.put(key, open);
        getSharedPreferences("st_field_group", MODE_PRIVATE).edit().putBoolean(key, open).apply();
    }

    /** 二级分组的折叠状态（key = 模块|一级分组|二级分组），与一级分组分开存。 */
    private final Map<String, Boolean> fieldSubOpen = new LinkedHashMap<>();

    private boolean isFieldSubOpen(String key) {
        Boolean cached = fieldSubOpen.get(key);
        if (cached == null) {
            cached = getSharedPreferences("st_field_sub_group", MODE_PRIVATE).getBoolean(key, true);
            fieldSubOpen.put(key, cached);
        }
        return cached;
    }

    private void setFieldSubOpen(String key, boolean open) {
        fieldSubOpen.put(key, open);
        getSharedPreferences("st_field_sub_group", MODE_PRIVATE).edit().putBoolean(key, open).apply();
    }

    /** 全局字段页的短提示条（web 字段页 .gtip：「全局配置 · 改动会立即写入全局文件…」） */
    private View globalFieldHint() {
        TextView tv = new TextView(this);
        tv.setText("全局配置 · 改动会立即写入全局文件，并应用到所有跟随的账号");
        tv.setTextSize(12);
        tv.setTextColor(0xFF1F4E79);
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setColor(0xFFEEF6FF);
        bg.setStroke(UiKit.dp(this, 1), 0xFFCFE4FF);
        bg.setCornerRadius(UiKit.dp(this, 8));
        tv.setBackground(bg);
        tv.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 8), UiKit.dp(this, 12), UiKit.dp(this, 8));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.leftMargin = UiKit.dp(this, 10);
        params.rightMargin = UiKit.dp(this, 10);
        params.topMargin = UiKit.dp(this, 6);
        params.bottomMargin = UiKit.dp(this, 4);
        tv.setLayoutParams(params);
        return tv;
    }

    /** 字段页顶部：执行 / 强制执行 / 执行（选字段） —— 与 web 字段页头部三个入口一致。 */
    private View fieldsRunBar() {
        LinearLayout row = UiKit.row(this);
        TextView title = new TextView(this);
        title.setText("执行本模块");
        title.setTextSize(14);
        title.setTextColor(UiKit.TEXT_PRIMARY);
        row.addView(title, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView run = smallButton("▶ 立即执行", UiKit.BLUE);
        run.setOnClickListener(v -> {
            if (curModel != null && sendRun(curModel.getCode(), false, null, "字段页-立即执行")) {
                ToastUtil.show(this, "已发送执行指令（对当前账号）");
            }
        });
        row.addView(run);

        TextView force = smallButton("▶ 强制执行", 0xFFE54545);
        force.setOnClickListener(v -> {
            if (curModel != null && sendRun(curModel.getCode(), true, null, "字段页-强制执行")) {
                ToastUtil.show(this, "已发送强制执行指令（对当前账号）");
            }
        });
        LinearLayout.LayoutParams forceParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        forceParams.leftMargin = UiKit.dp(this, 8);
        row.addView(force, forceParams);

        TextView pick = smallButton("执行", UiKit.BLUE);
        pick.setOnClickListener(v -> openFieldPick());
        LinearLayout.LayoutParams pickParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pickParams.leftMargin = UiKit.dp(this, 8);
        row.addView(pick, pickParams);
        return row;
    }

    private boolean hasGlobalItems() {
        if (curModel == null || globalEdit) {
            return false;
        }
        for (ModelField<?> field : curModel.getFields().values()) {
            if (field != null && isGloballySet(field)) {
                return true;
            }
        }
        return false;
    }

    private View batchInheritBar() {
        LinearLayout row = UiKit.row(this);
        TextView hint = new TextView(this);
        hint.setText("本模块全局项");
        hint.setTextSize(12.5f);
        hint.setTextColor(UiKit.TEXT_SECONDARY);
        row.addView(hint, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView allFollow = smallButton("全部跟随", UiKit.BLUE);
        allFollow.setOnClickListener(v -> confirmAction("确定把本模块所有项改为跟随全局？", () -> batchInherit(false)));
        row.addView(allFollow);

        TextView sep = new TextView(this);
        sep.setText("|");
        sep.setTextSize(12);
        sep.setTextColor(UiKit.TEXT_SECONDARY);
        sep.setPadding(UiKit.dp(this, 8), 0, UiKit.dp(this, 8), 0);
        row.addView(sep);

        TextView allIndependent = smallButton("全部独立", UiKit.BLUE);
        allIndependent.setOnClickListener(v -> confirmAction("确定把本模块所有项改为独立配置？", () -> batchInherit(true)));
        row.addView(allIndependent);
        return row;
    }

    private void confirmAction(String message, Runnable onOk) {
        if (isFinishing()) {
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("确认操作")
                .setMessage(message)
                .setNegativeButton("取消", null)
                .setPositiveButton("确定", (dialog, which) -> {
                    if (onOk != null) {
                        onOk.run();
                    }
                })
                .show();
    }

    private void batchInherit(boolean independent) {
        if (curModel == null) {
            return;
        }
        int count = 0;
        for (ModelField<?> field : curModel.getFields().values()) {
            if (field == null) {
                continue;
            }
            if (GlobalConfig.setInherit(userId, curModel.getCode(), field.getCode(), !independent)) {
                count++;
            }
        }
        ConfigV2.applyGlobalConfig(userId);
        ToastUtil.show(this, independent ? ("已全部设为独立，" + count + " 项") : "已全部跟随全局");
        renderFieldsKeepingPosition();
    }

    /** 子字段跟随父开关显隐，与网页 dependsOn 一致 */
    private boolean isVisible(ModelField<?> field) {
        if (field == null || field.isHidden()) {
            return false;
        }
        // 值依赖：如「支付宝种子列表」只在种子来源=支付宝种子时显示
        if (FieldDepend.hiddenByValue(field.getCode(),
                code -> curModel == null ? null : curModel.getFields().get(code))) {
            return false;
        }
        String parentCode = field.getParentCode();
        if (TextUtils.isEmpty(parentCode) || curModel == null) {
            return true;
        }
        ModelField<?> parent = curModel.getFields().get(parentCode);
        return parent == null || Boolean.TRUE.equals(parent.getValue());
    }

    private boolean isGloballySet(ModelField<?> field) {
        if (curModel == null || field == null) {
            return false;
        }
        return GlobalConfig.get(curModel.getCode(), field.getCode()) != null;
    }

    private boolean isForceIndependent(ModelField<?> field) {
        if (curModel == null || field == null) {
            return false;
        }
        return GlobalConfig.isForceIndependent(
                GlobalConfig.key(curModel.getCode(), field.getCode()));
    }

    /** 网页 isLocked：账号页、该项已设全局、且当前是「跟随」→ 只能看不能改 */
    private boolean isLocked(ModelField<?> field) {
        if (globalEdit || !isGloballySet(field)) {
            return false;
        }
        return GlobalConfig.isInherit(userId, curModel.getCode(), field.getCode());
    }

    /** 显示名：本地主题 组内自带的「组名 | 」前缀在组标题下重复，显示时省略 */
    private String displayFieldTitle(String raw) {
        if (raw == null) {
            return "";
        }
        if (raw.startsWith("本地主题 | ")) {
            return raw.substring("本地主题 | ".length());
        }
        return raw;
    }

    /** 长内容文本字段（Token/URL/目录名/手机号前缀）→ 宽框行：左侧只显示字段名，右侧输入框占满剩余宽度 */
    private boolean isWideInputField(ModelField<?> field) {
        if (field == null) {
            return false;
        }
        String code = field.getCode();
        return "localThemeName".equals(code)
                || "addContactPrefix".equals(code);
    }

    private View buildFieldRow(final ModelField<?> field) {
        String type = field.getType() == null ? "" : field.getType();
        String title = displayFieldTitle(field.getName());
        String desc = field.getDescription();
        boolean locked = isLocked(field);
        View row;

        switch (type) {
            case "BOOLEAN":
                row = UiKit.switchRow(this, title, desc, Boolean.TRUE.equals(field.getValue()),
                        !locked, checked -> {
                            field.setConfigValue(String.valueOf(checked));
                            markFieldDirty(field);
                            renderFieldsKeepingPosition();
                        });
                if (curModel != null && row instanceof LinearLayout) {
                    if ("AntSports".equals(curModel.getCode()) && "dogEnable".equals(field.getCode())) {
                        addEnterButton((LinearLayout) row,
                                "alipays://platformapi/startapp?appId=2018073060792690&page=pages/sesame-dog-play-page/index");
                    } else if ("OtherTask".equals(curModel.getCode()) && "dailyCashEnable".equals(field.getCode())) {
                        addEnterButton((LinearLayout) row,
                                "alipays://platformapi/startapp?appId=2060090000407009&url="
                                        + Uri.encode("https://render.alipay.com/p/yuyan/180020010001297409/index.html?caprMode=sync"));
                    }
                }
                break;

            case "INTEGER":
                row = UiKit.inputRow(this, title, desc, field.getConfigValue(), "请输入", true, !locked,
                        text -> {
                            field.setConfigValue(text);
                            markFieldDirty(field);
                        });
                break;

            case "MULTIPLY_INTEGER":
            case "LIST":
                row = UiKit.inputRow(this, title, desc, field.getConfigValue(), "请输入", false, !locked,
                        text -> {
                            field.setConfigValue(text);
                            markFieldDirty(field);
                        });
                break;

            case "STRING":
                if ("addGreeting".equals(field.getCode())) {
                    // 唯一保留整页文本编辑的输入字段
                    row = UiKit.valueRow(this, title, desc, textPreview(field.getConfigValue()) + " ›",
                            locked ? null : () -> openTextEditor(field));
                } else if (isWideInputField(field)) {
                    String hint = "addContactPrefix".equals(field.getCode())
                            ? "如 13980853"
                            : (TextUtils.isEmpty(desc) ? "请输入" : desc);
                    row = UiKit.wideInputRow(this, title, hint, field.getConfigValue(),
                            false, !locked, text -> {
                                field.setConfigValue(text);
                                markFieldDirty(field);
                            });
                } else {
                    // 其余文本（查询/收取/双击间隔、小鸡睡觉时间、健康岛礼品ID 等）行内输入
                    row = UiKit.inputRow(this, title, desc, field.getConfigValue(), "请输入",
                            false, !locked, text -> {
                                field.setConfigValue(text);
                                markFieldDirty(field);
                            });
                }
                break;

            case "EMPTY":
                row = UiKit.valueRow(this, title, desc, "执行", locked ? null : () -> {
                    View view = field.getView(this);
                    if (view != null) {
                        view.performClick();
                    }
                });
                break;

            case "TEXT":
            case "READ_TEXT":
            case "URL_TEXT": {
                String value = field.getDescription();
                if (TextUtils.isEmpty(value)) {
                    value = field.getConfigValue();
                }
                row = UiKit.valueRow(this, title, value, "清除", locked ? null : () -> {
                    field.setConfigValue(null);
                    markFieldDirty(field);
                    renderFieldsKeepingPosition();
                });
                break;
            }

            case "CHOICE":
                row = choiceRow(field, locked);
                break;

            case "SELECT":
            case "SELECT_ONE":
            case "SELECT_AND_COUNT":
            case "SELECT_AND_COUNT_ONE":
                row = UiKit.valueRow(this, title, desc, "已设置：" + displayedCount(field) + " ›",
                        locked ? null : () -> openSelect(field));
                break;

            case "ACCOUNT_LIST":
                row = UiKit.valueRow(this, title, desc, "账号数：" + countSelected(field) + " ›",
                        locked ? null : () -> openAccounts(field));
                break;

            default:
                row = UiKit.valueRow(this, title, desc, field.getConfigValue(), null);
                break;
        }

        if (row instanceof LinearLayout) {
            LinearLayout line = (LinearLayout) row;
            // 模块字段页行距再收紧一点（web 字段行更紧凑）
            line.setPadding(line.getPaddingLeft(), UiKit.dp(this, 7),
                    line.getPaddingRight(), UiKit.dp(this, 7));
            TextView tag = null;
            if (isForceIndependent(field)) {
                tag = inlineTag(globalEdit ? "🈳" : "强独",
                        globalEdit ? UiKit.TEXT_SECONDARY : 0xFFC2610B,
                        globalEdit ? 0xFFF2F3F5 : 0xFFFFF3E6);
            } else if (!globalEdit && isGloballySet(field)) {
                boolean independent = !GlobalConfig.isInherit(userId, curModel.getCode(), field.getCode());
                // web .itag：跟随=绿，独立=黄（.itag.ind）；都在行尾
                tag = inlineTag(independent ? "独立" : "跟随",
                        independent ? 0xFFA86400 : 0xFF1A9E5C,
                        independent ? 0xFFFFF8E6 : 0xFFEEF9F2);
                tag.setOnClickListener(v -> toggleInherit(field));
            }
            if (locked) {
                applyLockedAppearance(line);
            }
            if (tag != null) {
                row = attachTagAtRowEnd(line, tag);
            }
        }
        return row;
    }

    /** 在开关行开关左侧插入「进入」蓝色胶囊按钮（芝麻粒游乐记直达活动页）。 */
    private void addEnterButton(LinearLayout row, final String url) {
        if (row == null || row.getChildCount() == 0) {
            return;
        }
        TextView btn = smallButton("进入", 0xFFFFFFFF, UiKit.BLUE);
        btn.setTextSize(11.5f);
        btn.setPadding(UiKit.dp(this, 9), UiKit.dp(this, 3), UiKit.dp(this, 9), UiKit.dp(this, 3));
        btn.setOnClickListener(v -> {
            try {
                Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(intent);
            } catch (Throwable t) {
                ToastUtil.show(this, "打开失败，请确认已安装支付宝");
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = UiKit.dp(this, 8);
        lp.gravity = Gravity.CENTER_VERTICAL;
        row.addView(btn, Math.max(0, row.getChildCount() - 1), lp);
    }

    /** 跟随全局的字段：标题变灰，开关/单选/输入框压暗，和 970 的 .frow.locked 一致。 */
    private void applyLockedAppearance(View row) {
        UiKit.applyLockedRowAppearance(row);
    }

    private void tintTitleText(View view) {
        if (view instanceof TextView) {
            ((TextView) view).setTextColor(0xFF8A8F99);
            return;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                tintTitleText(group.getChildAt(i));
            }
        }
    }

    private void tintLockedControls(View view) {
        if (view instanceof RadioGroup) {
            view.setAlpha(0.55f);
            return;
        }
        if (view instanceof Switch || view instanceof RadioButton || view instanceof EditText) {
            view.setAlpha(0.55f);
            return;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                tintLockedControls(group.getChildAt(i));
            }
        }
    }

    /** 徽标放到整行最右（开关/值之后）；选择行是竖排布局时用外层横排承载。 */
    private View attachTagAtRowEnd(LinearLayout row, TextView tag) {
        LinearLayout.LayoutParams tagParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tagParams.leftMargin = UiKit.dp(this, 6);
        tagParams.gravity = Gravity.CENTER_VERTICAL;
        if (row.getOrientation() == LinearLayout.HORIZONTAL) {
            row.addView(tag, tagParams);
            return row;
        }
        LinearLayout outer = new LinearLayout(this);
        outer.setOrientation(LinearLayout.HORIZONTAL);
        outer.setGravity(Gravity.CENTER_VERTICAL);
        outer.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        int left = row.getPaddingLeft();
        int top = row.getPaddingTop();
        int right = row.getPaddingRight();
        int bottom = row.getPaddingBottom();
        row.setPadding(0, 0, 0, 0);
        outer.setPadding(left, top, right, bottom);
        outer.addView(row, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        outer.addView(tag, tagParams);
        return outer;
    }

    private String textPreview(String configValue) {
        if (TextUtils.isEmpty(configValue) || "null".equals(configValue)) {
            return "未设置";
        }
        String text = configValue;
        if (text.length() > 24) {
            text = text.substring(0, 24) + "…";
        }
        return text;
    }

    /** 跟随 / 独立 切换：true=独立（本账号单独存值），false=跟随全局 */
    private void toggleInherit(final ModelField<?> field) {
        boolean independent = !GlobalConfig.isInherit(userId, curModel.getCode(), field.getCode());
        boolean next = !independent;
        if (!GlobalConfig.setInherit(userId, curModel.getCode(), field.getCode(), !next)) {
            ToastUtil.show(this, "切换失败，请重试");
            return;
        }
        ConfigV2.applyGlobalConfig(userId);
        ToastUtil.show(this, next ? "已设为独立，可以单独修改" : "已恢复跟随全局");
        renderFieldsKeepingPosition();
    }

    private View choiceRow(final ModelField<?> field, boolean locked) {
        List<String> options = choiceOptions(field);
        int selected = parseInt(field.getConfigValue(), 0);
        // 选项 ≥4 个（v21180）：改成一行「当前值 ›」点开弹窗单选，避免 2~3 排圆点占屏；
        // ≤3 档仍平铺网格，一眼可见、少点一次。
        if (options.size() >= 4) {
            return choiceDialogRow(field, locked, options, selected);
        }
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(UiKit.dp(this, 16), UiKit.dp(this, 10), UiKit.dp(this, 16), UiKit.dp(this, 10));

        LinearLayout line = new LinearLayout(this);
        line.setOrientation(LinearLayout.HORIZONTAL);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.addView(UiKit.titleBlock(this, field.getName(), field.getDescription()),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        col.addView(line);

        String valueText = field.getConfigValue() == null ? "0" : field.getConfigValue().trim();

        // 网格排布：原先横向 RadioGroup 单行会把超出屏幕宽度的选项直接裁掉（如 9 个路线主题只看到 5 个），
        // 改为每行最多 3 个的网格，全部选项可见可点（v21143）。
        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        LinearLayout gridRow = null;
        int gridCol = 0;
        for (int i = 0; i < options.size(); i++) {
            // choiceAsSwitch 时第 0 项就是「关闭」，用上面的开关表达，不重复列
            if (field.isChoiceAsSwitch() && i == 0) {
                continue;
            }
            if (gridCol == 0) {
                gridRow = new LinearLayout(this);
                gridRow.setOrientation(LinearLayout.HORIZONTAL);
                grid.addView(gridRow, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            }
            RadioButton button = new RadioButton(this);
            button.setText(options.get(i));
            button.setTextSize(12.5f);
            button.setPadding(0, 0, 0, 0);
            button.setId(View.generateViewId());
            button.setChecked(i == selected);
            button.setEnabled(!locked);
            final int value = i;
            button.setOnClickListener(v -> {
                field.setConfigValue(String.valueOf(value));
                markFieldDirty(field);
                // 普通单选改值后立即重画字段页并保留滚动：以后有联动子项/父项显隐可即时生效
                renderFieldsKeepingPosition();
            });
            gridRow.addView(button, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            gridCol++;
            if (gridCol >= 3) {
                gridCol = 0;
            }
        }
        if (field.isChoiceAsSwitch()) {
            final Switch sw = new Switch(this);
            sw.setChecked(!"0".equals(valueText));
            sw.setEnabled(!locked);
            UiKit.styleSwitch(sw, 24, 40);
            sw.setOnCheckedChangeListener((b, checked) -> {
                UiKit.styleSwitch(sw, 24, 40);
                field.setConfigValue(checked ? "1" : "0");
                markFieldDirty(field);
                renderFieldsKeepingPosition();
            });
            line.addView(sw);
            // 关（0）时不显示选项，与网页一致
            if (!sw.isChecked()) {
                return col;
            }
        }
        col.addView(grid);
        return col;
    }

    /**
     * 单选项弹窗行（v21180）：选项 ≥4 个时整行只显示「当前值 ›」，点整行弹窗单选。
     * choiceAsSwitch 字段（第 0 项=关闭）保留开关：关=0，开=当前动作（点开弹窗选第 1 项起）。
     */
    private View choiceDialogRow(final ModelField<?> field, boolean locked, final List<String> options, int selected) {
        if (selected < 0 || selected >= options.size()) {
            selected = 0;
        }
        final String title = displayFieldTitle(field.getName());
        final String desc = field.getDescription();
        if (field.isChoiceAsSwitch()) {
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setPadding(UiKit.dp(this, 16), UiKit.dp(this, 10), UiKit.dp(this, 16), UiKit.dp(this, 10));
            LinearLayout line = new LinearLayout(this);
            line.setOrientation(LinearLayout.HORIZONTAL);
            line.setGravity(Gravity.CENTER_VERTICAL);
            line.addView(UiKit.titleBlock(this, title, desc),
                    new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            final Switch sw = new Switch(this);
            sw.setChecked(selected != 0);
            sw.setEnabled(!locked);
            UiKit.styleSwitch(sw, 24, 40);
            sw.setOnCheckedChangeListener((b, checked) -> {
                UiKit.styleSwitch(sw, 24, 40);
                field.setConfigValue(checked ? "1" : "0");
                markFieldDirty(field);
                renderFieldsKeepingPosition();
            });
            line.addView(sw);
            col.addView(line);
            if (selected == 0) {
                return col;
            }
            final int actionSelected = selected;
            col.addView(UiKit.valueRow(this, "当前动作", "", options.get(selected) + " ›",
                    locked ? null : () -> showChoicePicker(field, title, options, actionSelected, 1)));
            return col;
        }
        final int current = selected;
        return UiKit.valueRow(this, title, desc, options.get(selected) + " ›",
                locked ? null : () -> showChoicePicker(field, title, options, current, 0));
    }

    /**
     * 弹窗单选：startIndex=0 列出全部选项；startIndex=1 跳过第 0 项「关闭」（choiceAsSwitch 用开关表达）。
     * 点选后立即关闭弹窗并刷新字段页。
     */
    private void showChoicePicker(final ModelField<?> field, String title, List<String> options,
                                  int selected, int startIndex) {
        List<String> labels = new ArrayList<>();
        for (int i = startIndex; i < options.size(); i++) {
            labels.add(options.get(i));
        }
        if (labels.isEmpty()) {
            return;
        }
        int checked = Math.max(0, Math.min(selected - startIndex, labels.size() - 1));
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setSingleChoiceItems(labels.toArray(new String[0]), checked, (dialog, which) -> {
                    field.setConfigValue(String.valueOf(which + startIndex));
                    markFieldDirty(field);
                    dialog.dismiss();
                    renderFieldsKeepingPosition();
                })
                .show();
    }

    /** ChoiceModelField 的 getExpandKey() 是 String[]，旧实现只认 List 导致所有单选项丢失。 */
    private List<String> choiceOptions(ModelField<?> field) {
        List<String> result = new ArrayList<>();
        Object expandKey = field == null ? null : field.getExpandKey();
        if (expandKey instanceof String[]) {
            for (String option : (String[]) expandKey) {
                result.add(String.valueOf(option));
            }
        } else if (expandKey instanceof Object[]) {
            for (Object option : (Object[]) expandKey) {
                result.add(String.valueOf(option));
            }
        } else if (expandKey instanceof List) {
            for (Object option : (List<?>) expandKey) {
                result.add(String.valueOf(option));
            }
        }
        return result;
    }

    private TextView inlineTag(String text, int color, int bg) {
        TextView tag = new TextView(this);
        tag.setText(text);
        tag.setTextSize(9.5f);
        tag.setTextColor(color);
        // 小号下标式徽标（web .frow.global-set .title::after 10px 小胶囊）
        android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
        d.setColor(bg);
        d.setStroke(UiKit.dp(this, 1), color);
        d.setCornerRadius(UiKit.dp(this, 4));
        tag.setBackground(d);
        tag.setPadding(UiKit.dp(this, 4), 0, UiKit.dp(this, 4), 0);
        tag.setIncludeFontPadding(false);
        tag.setSingleLine(true);
        tag.setMaxLines(1);
        return tag;
    }

    private TextView smallButton(String text, int color) {
        return smallButton(text, color, 0xFFF0F5FF);
    }

    /** 小按钮：圆角胶囊底（web .msearch-btn / .runpick 的浅蓝 #f0f5ff + 蓝字）。 */
    private TextView smallButton(String text, int color, int bgColor) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(12.5f);
        tv.setTextColor(color);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 3), UiKit.dp(this, 10), UiKit.dp(this, 3));
        android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
        d.setColor(bgColor);
        d.setCornerRadius(UiKit.dp(this, 999));
        tv.setBackground(d);
        return tv;
    }

    private TextView emptyText(String text) {
        TextView empty = new TextView(this);
        empty.setText(text);
        empty.setTextSize(13);
        empty.setTextColor(UiKit.TEXT_SECONDARY);
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(0, UiKit.dp(this, 30), 0, 0);
        return empty;
    }

    private int countSelected(ModelField<?> field) {
        Object value = field.getValue();
        if (value instanceof Set) {
            return ((Set<?>) value).size();
        }
        if (value instanceof Map) {
            return ((Map<?, ?>) value).size();
        }
        if (value instanceof List) {
            return ((List<?>) value).size();
        }
        return 0;
    }

    private int parseInt(String text, int defaultValue) {
        try {
            return Integer.parseInt(text == null ? "" : text.trim());
        } catch (Throwable t) {
            return defaultValue;
        }
    }

    // ==================== 第 2 屏 b：执行选择 ====================

    /** 打开「执行选择」（模块级）：照 web 规则恢复上次勾选，没有记录则默认勾选已开启模块。 */
    private void openRunPick() {
        pickedModels.clear();
        String saved = getSharedPreferences("sesame.runPick", MODE_PRIVATE).getString("codes", "");
        int hit = 0;
        for (String c : saved.split(",")) {
            if (!c.isEmpty() && ModelTask.getModelConfigMap().containsKey(c)) {
                pickedModels.add(c);
                hit++;
            }
        }
        if (hit == 0) {
            for (ModelConfig mc : ModelTask.getModelConfigMap().values()) {
                if (mc == null) {
                    continue;
                }
                ModelField<?> ef = mc.getFields().get("enable");
                if (ef != null && Boolean.TRUE.equals(ef.getValue())) {
                    pickedModels.add(mc.getCode());
                }
            }
        }
        renderRunPick();
    }

    private void renderRunPick() {
        switchLevel(LEVEL_RUNPICK);
        searchBar.setVisibility(View.GONE);
        content.removeAllViews();
        setBaseTitle("选择要执行的模块");
        showAccountContext();

        boolean allOn = !pickedModels.isEmpty();
        for (ModelConfig mc : ModelTask.getModelConfigMap().values()) {
            if (mc != null && !pickedModels.contains(mc.getCode())) {
                allOn = false;
                break;
            }
        }
        final boolean allNow = allOn;
        LinearLayout bar = UiKit.row(this);
        TextView all = smallButton(allNow ? "取消全选" : "全选", UiKit.BLUE);
        all.setOnClickListener(v -> {
            pickedModels.clear();
            if (!allNow) {
                for (ModelConfig mc : ModelTask.getModelConfigMap().values()) {
                    if (mc != null) {
                        pickedModels.add(mc.getCode());
                    }
                }
            }
            renderRunPick();
        });
        bar.addView(all);
        TextView count = new TextView(this);
        count.setText("  已选 " + pickedModels.size() + " 个");
        count.setTextSize(12.5f);
        count.setTextColor(UiKit.TEXT_SECONDARY);
        bar.addView(count, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView cancel = smallButton("返回", UiKit.BLUE);
        cancel.setOnClickListener(v -> renderModels());
        bar.addView(cancel);
        content.addView(bar);

        LinearLayout card = UiKit.card(this);
        int index = 0;
        for (ModelConfig modelConfig : ModelTask.getModelConfigMap().values()) {
            if (modelConfig == null) {
                continue;
            }
            if (index > 0) {
                card.addView(UiKit.divider(this));
            }
            card.addView(runPickRow(modelConfig));
            index++;
        }
        content.addView(card);

        if (!pickedModels.isEmpty()) {
            LinearLayout runBar = UiKit.row(this);
            TextView run = smallButton("▶ 立即执行", UiKit.BLUE);
            run.setOnClickListener(v -> runPicked(false));
            runBar.addView(run);
            TextView force = smallButton("▶ 强制执行", 0xFFE54545);
            force.setOnClickListener(v -> runPicked(true));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            p.leftMargin = UiKit.dp(this, 8);
            runBar.addView(force, p);
            LinearLayout.LayoutParams barParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            barParams.topMargin = UiKit.dp(this, 10);
            runBar.setLayoutParams(barParams);
            content.addView(runBar);
        }
    }

    private View runPickRow(final ModelConfig modelConfig) {
        final String code = modelConfig.getCode();
        LinearLayout row = UiKit.row(this);

        TextView check = new TextView(this);
        boolean picked = pickedModels.contains(code);
        check.setText(picked ? "☑" : "☐");
        check.setTextSize(16);
        check.setTextColor(picked ? UiKit.BLUE : 0xFFC8C9CC);
        row.addView(check);

        TextView name = new TextView(this);
        name.setText(modelConfig.getName());
        name.setTextSize(17);
        name.setTextColor(UiKit.TEXT_PRIMARY);
        LinearLayout.LayoutParams nameParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        nameParams.leftMargin = UiKit.dp(this, 9);
        row.addView(name, nameParams);

        boolean enabled = false;
        ModelField<?> enableField = modelConfig.getFields().get("enable");
        if (enableField != null) {
            enabled = Boolean.TRUE.equals(enableField.getValue());
        }
        TextView state = stateTag(enabled);
        LinearLayout.LayoutParams stateParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        stateParams.leftMargin = UiKit.dp(this, 8);
        row.addView(state, stateParams);

        row.setOnClickListener(v -> {
            if (pickedModels.contains(code)) {
                pickedModels.remove(code);
            } else {
                pickedModels.add(code);
            }
            renderRunPick();
        });
        return row;
    }

    private void runPicked(boolean force) {
        if (pickedModels.isEmpty()) {
            return;
        }
        getSharedPreferences("sesame.runPick", MODE_PRIVATE).edit()
                .putString("codes", TextUtils.join(",", pickedModels)).apply();
        for (String code : pickedModels) {
            sendRun(code, force, null, force ? "选择模块-强制执行" : "选择模块-立即执行");
        }
        ToastUtil.show(this, (force ? "已发送强制执行：" : "已发送执行：") + pickedModels.size() + " 个模块");
    }

    private void runAll(boolean force) {
        int count = 0;
        for (ModelConfig modelConfig : ModelTask.getModelConfigMap().values()) {
            if (modelConfig == null) {
                continue;
            }
            ModelField<?> enableField = modelConfig.getFields().get("enable");
            if (enableField == null || !Boolean.TRUE.equals(enableField.getValue())) {
                continue;
            }
            sendRun(modelConfig.getCode(), force, null,
                    force ? "模块列表-强制执行" : "模块列表-立即执行");
            count++;
        }
        ToastUtil.show(this, count == 0 ? "没有已启用的模块"
                : (force ? "已发送强制执行：" + count + " 个模块" : "已发送执行：" + count + " 个模块"));
    }

    /** 执行指令发给支付宝进程，与网页 runModel 完全一致 */
    private boolean sendRun(String modelCode, boolean force) {
        return sendRun(modelCode, force, null, "配置页");
    }

    private boolean sendRun(String modelCode, boolean force, String fieldsCsv) {
        return sendRun(modelCode, force, fieldsCsv, "配置页");
    }

    /** fieldsCsv 非空时只执行勾选的字段（模块端 ApplicationHook 已支持 fields extra）。 */
    private boolean sendRun(String modelCode, boolean force, String fieldsCsv, String source) {
        try {
            Log.record("配置页发送执行指令[" + source + "]: model=" + modelCode
                    + " force=" + force
                    + " fields=" + (fieldsCsv == null ? "" : fieldsCsv));
            Intent intent = new Intent("com.eg.android.AlipayGphone.sesame.runModel");
            intent.setPackage("com.eg.android.AlipayGphone");
            intent.putExtra("model", modelCode);
            intent.putExtra("force", force);
            if (fieldsCsv != null && !fieldsCsv.isEmpty()) {
                intent.putExtra("fields", fieldsCsv);
            }
            sendBroadcast(intent);
            return true;
        } catch (Throwable t) {
            ToastUtil.show(this, "执行命令发送失败：" + t.getMessage());
            return false;
        }
    }

    /**
     * 字段级「执行」选择框，规则照搬 web openFieldPick：
     *  - 候选：父级 BOOLEAN（排除 enable、子项、设置项）+ 动作型 CHOICE（FieldActions.isActionChoice）
     *  - 勾选记忆按模块存；搜索按名称/编码；按一级分组展示；按钮为 立即执行 / 强制执行 / 取消
     */
    private void openFieldPick() {
        if (curModel == null) {
            return;
        }
        final String modelCode = curModel.getCode();
        final List<ModelField<?>> cands = new ArrayList<>();
        for (ModelField<?> f : curModel.getFields().values()) {
            if (f == null) {
                continue;
            }
            String code = f.getCode();
            if (code == null || "enable".equals(code) || !TextUtils.isEmpty(f.getParentCode())) {
                continue;
            }
            String type = f.getType() == null ? "" : f.getType().toUpperCase(Locale.US);
            boolean isBool = type.contains("BOOL");
            boolean isAct = "CHOICE".equals(type) && FieldActions.isActionChoice(modelCode, code);
            if ((isBool && !FieldActions.isSetting(modelCode, code)) || isAct) {
                cands.add(f);
            }
        }

        final SharedPreferences prefs = getSharedPreferences("st_field_pick", MODE_PRIVATE);
        final Set<String> sel = new LinkedHashSet<>();
        String saved = prefs.getString(modelCode, "");
        if (!saved.isEmpty()) {
            for (String c : saved.split(",")) {
                if (!c.isEmpty()) {
                    sel.add(c);
                }
            }
        }
        // 过滤失效的已选项
        Set<String> valid = new LinkedHashSet<>();
        for (ModelField<?> f : cands) {
            valid.add(f.getCode());
        }
        sel.retainAll(valid);

        final android.app.Dialog dialog = new android.app.Dialog(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFFFFFFFF);
        root.setPadding(UiKit.dp(this, 14), UiKit.dp(this, 12), UiKit.dp(this, 14), UiKit.dp(this, 12));

        final List<TextView> selViews = new ArrayList<>();

        final TextView title = new TextView(this);
        title.setTextSize(15);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(UiKit.TEXT_PRIMARY);
        root.addView(title);

        final LinearLayout row1 = new LinearLayout(this);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        row1.setGravity(Gravity.CENTER_VERTICAL);
        final TextView searchHint = new TextView(this);
        final android.widget.EditText search = new android.widget.EditText(this);
        search.setSingleLine(true);
        search.setHint("搜索任务名 / 编码");
        search.setTextSize(13);
        search.setBackgroundResource(R.drawable.st_bg_search);
        search.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 7), UiKit.dp(this, 10), UiKit.dp(this, 7));
        row1.addView(search, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final android.widget.ScrollView sv = new android.widget.ScrollView(this);
        final LinearLayout listBox = new LinearLayout(this);
        listBox.setOrientation(LinearLayout.VERTICAL);
        sv.addView(listBox, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final Runnable[] rebuild = new Runnable[1];
        final Set<String> collapsed = new LinkedHashSet<>();
        rebuild[0] = () -> {
            listBox.removeAllViews();
            int shown = 0;
            String q = search.getText() == null ? "" : search.getText().toString().trim().toLowerCase(Locale.US);
            Map<String, List<ModelField<?>>> groups = new LinkedHashMap<>();
            List<ModelField<?>> ungrouped = new ArrayList<>();
            for (ModelField<?> f : cands) {
                String g = FieldGroupMap.groupOf(modelCode, f.getCode());
                String top = g == null ? "" : (g.indexOf('|') >= 0 ? g.substring(0, g.indexOf('|')) : g);
                if (q.isEmpty() || (f.getName() != null && f.getName().toLowerCase(Locale.US).contains(q))
                        || f.getCode().toLowerCase(Locale.US).contains(q)) {
                    if (top.isEmpty()) {
                        ungrouped.add(f);
                    } else {
                        groups.computeIfAbsent(top, k -> new ArrayList<>()).add(f);
                    }
                    shown++;
                }
            }
            for (ModelField<?> f : ungrouped) {
                listBox.addView(pickRow(f, sel, selViews, title, cands));
            }
            String[] order = FieldGroupMap.orderOf(modelCode);
            List<String> names = new ArrayList<>(groups.keySet());
            names.sort((a, b) -> Integer.compare(FieldGroupMap.rank(order, a), FieldGroupMap.rank(order, b)));
            for (String gname : names) {
                List<ModelField<?>> gf = groups.get(gname);
                final String gn = gname;
                TextView gh = new TextView(this);
                gh.setText(gname + "  (" + gf.size() + ")  " + (collapsed.contains(gn) ? "▸" : "▾"));
                gh.setTextSize(14);
                gh.setTypeface(Typeface.DEFAULT_BOLD);
                gh.setTextColor(UiKit.GROUP_TITLE);
                gh.setBackgroundColor(UiKit.BG_GROUP_HEAD);
                gh.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 8), UiKit.dp(this, 10), UiKit.dp(this, 8));
                gh.setOnClickListener(v -> {
                    if (!collapsed.remove(gn)) {
                        collapsed.add(gn);
                    }
                    rebuild[0].run();
                });
                listBox.addView(gh);
                if (!collapsed.contains(gn)) {
                    for (ModelField<?> f : gf) {
                        listBox.addView(pickRow(f, sel, selViews, title, cands));
                    }
                }
            }
            if (shown == 0) {
                TextView empty = new TextView(this);
                empty.setText("没有匹配的任务");
                empty.setTextColor(UiKit.TEXT_SECONDARY);
                empty.setTextSize(13);
                empty.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 16), 0, 0);
                listBox.addView(empty);
            }
            // 顶部再放一行按钮（搜索 + 按钮同排不好挤，按钮单独一行放搜索下面）
        };
        root.addView(row1, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setGravity(Gravity.CENTER_VERTICAL);
        final TextView runBtn = smallButton("立即执行", UiKit.BLUE, 0xFF1677FF);
        runBtn.setTextColor(0xFFFFFFFF);
        final TextView forceBtn = smallButton("强制执行", UiKit.FORCE_RED, UiKit.FORCE_RED);
        forceBtn.setTextColor(0xFFFFFFFF);
        final TextView cancelBtn = smallButton("取消", 0xFF444444, 0xFFF2F3F5);
        btnRow.addView(runBtn);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bp.leftMargin = UiKit.dp(this, 6);
        btnRow.addView(forceBtn, bp);
        LinearLayout.LayoutParams cp2 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cp2.leftMargin = UiKit.dp(this, 6);
        btnRow.addView(cancelBtn, cp2);
        root.addView(btnRow);
        root.addView(sv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, UiKit.dp(this, 420)));

        search.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                rebuild[0].run();
            }
        });

        title.setText("本次仅执行 " + sel.size() + " 项（可选 " + cands.size() + " 项）");
        root.addView(searchHint, new LinearLayout.LayoutParams(0, 0));

        runBtn.setOnClickListener(v -> {
            if (sel.isEmpty()) {
                ToastUtil.show(this, "请先勾选要执行的项");
                return;
            }
            prefs.edit().putString(modelCode, TextUtils.join(",", sel)).apply();
            sendRun(modelCode, false, TextUtils.join(",", sel), "字段选择-立即执行");
            ToastUtil.show(this, "已发送执行指令（本次 " + sel.size() + " 项）");
            dialog.dismiss();
        });
        forceBtn.setOnClickListener(v -> {
            if (sel.isEmpty()) {
                ToastUtil.show(this, "请先勾选要执行的项");
                return;
            }
            prefs.edit().putString(modelCode, TextUtils.join(",", sel)).apply();
            sendRun(modelCode, true, TextUtils.join(",", sel), "字段选择-强制执行");
            ToastUtil.show(this, "已发送强制执行指令（本次 " + sel.size() + " 项）");
            dialog.dismiss();
        });
        cancelBtn.setOnClickListener(v -> dialog.dismiss());

        dialog.setContentView(root);
        dialog.setOnShowListener(d -> {
            android.view.Window w = dialog.getWindow();
            if (w != null) {
                w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
            }
        });
        dialog.show();
        android.view.Window w = dialog.getWindow();
        if (w != null) {
            w.setLayout((int) (getResources().getDisplayMetrics().widthPixels * 0.94f),
                    ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        rebuild[0].run();
        title.setText("本次仅执行 " + sel.size() + " 项（可选 " + cands.size() + " 项）");
    }

    private View pickRow(final ModelField<?> f, final Set<String> sel, final List<TextView> selViews,
                         final TextView title, final List<ModelField<?>> cands) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 9), UiKit.dp(this, 10), UiKit.dp(this, 9));
        final TextView cb = new TextView(this);
        final boolean checked = sel.contains(f.getCode());
        cb.setText(checked ? "☑" : "☐");
        cb.setTextSize(18);
        cb.setTextColor(checked ? UiKit.BLUE : 0xFFC8C9CC);
        row.addView(cb);
        TextView name = new TextView(this);
        name.setText(f.getName() == null ? f.getCode() : f.getName());
        name.setTextSize(14);
        name.setTextColor(UiKit.TEXT_PRIMARY);
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        np.leftMargin = UiKit.dp(this, 8);
        row.addView(name, np);
        row.setOnClickListener(v -> {
            if (sel.contains(f.getCode())) {
                sel.remove(f.getCode());
                cb.setText("☐");
                cb.setTextColor(0xFFC8C9CC);
            } else {
                sel.add(f.getCode());
                cb.setText("☑");
                cb.setTextColor(UiKit.BLUE);
            }
            title.setText("本次仅执行 " + sel.size() + " 项（可选 " + cands.size() + " 项）");
        });
        return row;
    }

    // ==================== 第 3 屏：选人 / 计数选择 ====================

    private void openSelect(ModelField<?> field) {
        selField = field;
        selRows.clear();
        selSources.clear();
        selKeyword = "";
        selDirty = false;
        selOrnamentsSplit = false;
        selOrnamentsAccountCount = 0;
        selSplitLeft = null;
        selSplitRight = null;
        Object value = field.getValue();
        selOrdered = value instanceof List;
        selCountable = value instanceof Map;
        selFallbackThemeId = null;
        if (isWalkThemeSelect()) {
            try {
                ModelField<?> fb = curModel.getFields().get("walkFallbackTheme");
                int idx = fb == null ? 0 : parseInt(fb.getConfigValue(), 0);
                String[] themeValues = io.github.stone.sesame.entity.WalkPathThemeMapList.values;
                if (themeValues != null && themeValues.length > 0) {
                    if (idx < 0 || idx >= themeValues.length) {
                        idx = 0;
                    }
                    selFallbackThemeId = themeValues[idx];
                }
            } catch (Throwable ignored) {
            }
        }

        List<String> checkedIds = new ArrayList<>();
        Map<String, Integer> counts = new LinkedHashMap<>();
        if (value instanceof Set) {
            for (Object id : (Set<?>) value) {
                if (id != null) {
                    checkedIds.add(String.valueOf(id));
                }
            }
        } else if (value instanceof List) {
            for (Object id : (List<?>) value) {
                if (id != null) {
                    checkedIds.add(String.valueOf(id));
                }
            }
        } else if (value instanceof Map) {
            for (Map.Entry<?, ?> e : ((Map<?, ?>) value).entrySet()) {
                if (e.getKey() == null) {
                    continue;
                }
                String id = String.valueOf(e.getKey());
                checkedIds.add(id);
                counts.put(id, e.getValue() instanceof Number
                        ? ((Number) e.getValue()).intValue() : 1);
            }
        } else if (value instanceof String) {
            String one = ((String) value).trim();
            if (!one.isEmpty()) {
                checkedIds.add(one);
            }
        }

        Map<String, String> nameById = new LinkedHashMap<>();
        // 全局“装扮焕新 | 套装列表”：按旧版 20970 的两栏规则取数
        // 左=所有账号严格交集；右=所有账号并集（去重）；勾选共用一份。
        try {
            if (globalEdit && field != null && "ornamentsDressUpList".equals(field.getCode())) {
                Map<String, String> strict = AccountOrnamentsMerge.loadStrictIntersection();
                Map<String, String> union = AccountOrnamentsMerge.loadUnion();
                selOrnamentsAccountCount = AccountOrnamentsMerge.accountStats().size();
                nameById.putAll(union);
                for (Map.Entry<String, String> e : strict.entrySet()) {
                    if (!nameById.containsKey(e.getKey())) {
                        nameById.put(e.getKey(), e.getValue());
                    }
                }
                selSplitLeft = new ArrayList<>(strict.keySet());
                selSplitRight = new ArrayList<>(union.keySet());
                selOrnamentsSplit = true;
            }
        } catch (Throwable t) {
            Log.printStackTrace(t);
            selOrnamentsSplit = false;
            selSplitLeft = null;
            selSplitRight = null;
            nameById.clear();
        }
        if (!selOrnamentsSplit) {
            Object expand = field.getExpandValue();
            if (expand instanceof List) {
                for (Object item : (List<?>) expand) {
                    if (item instanceof IdAndName) {
                        IdAndName idAndName = (IdAndName) item;
                        nameById.put(idAndName.getId(), idAndName.getName());
                        selSources.put(idAndName.getId(), item);
                    }
                }
            }
        }

        // 单账号页的好友类字段只保留当前账号实际好友：
        // 全局选中的 70 个 ID 中，属于该账号的才显示/可编辑。
        if (!globalEdit && field != null && FriendFieldFilter.isFriendField(field.getCode())) {
            Set<String> valid = accountFriendIds();
            nameById.keySet().retainAll(valid);
            selSources.keySet().retainAll(valid);
            checkedIds.retainAll(valid);
            counts.keySet().retainAll(valid);
        }
        // 账号页的「活力值丨秒杀列表」只保留本账号商品清单里有的商品：
        // 全局选中的编号里，属于本账号清单的才显示/可编辑（账号不该知道自己没有的项）。
        if (!globalEdit && field != null && "vitality_SecKillList".equals(field.getCode())) {
            Set<String> valid = ownSecKillSkuIds();
            nameById.keySet().retainAll(valid);
            selSources.keySet().retainAll(valid);
            checkedIds.retainAll(valid);
            counts.keySet().retainAll(valid);
        }

        Set<String> added = new LinkedHashSet<>();
        if (selOrnamentsSplit) {
            for (String id : selSplitLeft) {
                addSelectRowIfAbsent(id, nameById, checkedIds, counts, added);
            }
            for (String id : selSplitRight) {
                addSelectRowIfAbsent(id, nameById, checkedIds, counts, added);
            }
            // 历史配置里已选、但当前没有任何账号拥有的套装：放到右侧并保留，避免自动保存丢数据
            for (String id : checkedIds) {
                if (!added.contains(id)) {
                    selSplitRight.add(id);
                    addSelectRowIfAbsent(id, nameById, checkedIds, counts, added);
                }
            }
        } else {
            for (String id : checkedIds) {
                addSelectRowIfAbsent(id, nameById, checkedIds, counts, added);
            }
            for (Map.Entry<String, String> entry : nameById.entrySet()) {
                if (!added.contains(entry.getKey())) {
                    selRows.add(new SelRow(entry.getKey(),
                            TextUtils.isEmpty(entry.getValue()) ? entry.getKey() : entry.getValue(),
                            false, defaultSelectCount(), selSources.get(entry.getKey())));
                    added.add(entry.getKey());
                }
            }
            // 记录候选列表原始顺序：普通/带次数名单取消勾选后按原候选顺序回到未选区
            Map<String, Integer> candidateOrder = new LinkedHashMap<>();
            int order = 0;
            for (String id : nameById.keySet()) {
                candidateOrder.put(id, order++);
            }
            for (int i = 0; i < selRows.size(); i++) {
                SelRow row = selRows.get(i);
                Integer idx = candidateOrder.get(row.id);
                row.candidateOrder = idx != null ? idx : (1000000 + i);
            }
        }

        // 主题弹窗：初始没有任何勾选时，默认把兜底主题（当前配置）显示为已勾选，
        // 与切号「常态必须已勾选」一致（不改存储值，等用户真的改动后点返回才保存）
        if (isWalkThemeSelect() && selFallbackThemeId != null) {
            boolean anyChecked = false;
            for (SelRow row : selRows) {
                if (row.checked) {
                    anyChecked = true;
                    break;
                }
            }
            if (!anyChecked) {
                for (SelRow row : selRows) {
                    if (selFallbackThemeId.equals(row.id)) {
                        row.checked = true;
                        break;
                    }
                }
            }
        }

        openOverlay(LEVEL_SELECT);
        renderSelect();
    }

    private void addSelectRowIfAbsent(String id, Map<String, String> nameById, List<String> checkedIds,
                                      Map<String, Integer> counts, Set<String> added) {
        if (id == null || added.contains(id)) {
            return;
        }
        added.add(id);
        String name = nameById.get(id);
        selRows.add(new SelRow(id, TextUtils.isEmpty(name) ? id : name, checkedIds.contains(id),
                counts.containsKey(id) ? counts.get(id) : defaultSelectCount(), selSources.get(id)));
    }

    /** 带次数名单未设置过数量时的默认次数：只有“浇水|好友列表”默认3，其他名单保持默认1。 */
    private int defaultSelectCount() {
        return selField != null && "waterFriendList".equals(selField.getCode()) ? 3 : 1;
    }

    private void renderSelect() {
        content.removeAllViews();
        setBaseTitle(selField == null ? "选择" : selField.getName());
        showAccountContext();

        LinearLayout bar = UiKit.row(this);
        selAllButton = smallButton(allVisibleChecked() ? "取消全选" : "全选", UiKit.BLUE);
        selAllButton.setOnClickListener(v -> toggleAllVisibleSelection());
        bar.addView(selAllButton);

        selInvertButton = null;
        // 反选只对多选类开放：装扮焕新两栏（确认不改）与单选名单（确认不改）不提供
        if (!selOrnamentsSplit && selField != null && !"SELECT_ONE".equals(selField.getType())) {
            selInvertButton = smallButton("反选", UiKit.BLUE);
            selInvertButton.setOnClickListener(v -> toggleInvertVisibleSelection());
            LinearLayout.LayoutParams invertParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            invertParams.leftMargin = UiKit.dp(this, 8);
            bar.addView(selInvertButton, invertParams);
        }

        selSearch = new EditText(this);
        selSearch.setHint("搜索…");
        selSearch.setTextSize(13);
        selSearch.setSingleLine(true);
        selSearch.setBackgroundResource(R.drawable.st_bg_input);
        selSearch.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 4), UiKit.dp(this, 10), UiKit.dp(this, 4));
        selSearch.setText(selKeyword == null ? "" : selKeyword);
        if (selSearch.getText() != null) {
            selSearch.setSelection(selSearch.getText().length());
        }
        LinearLayout.LayoutParams searchParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        searchParams.leftMargin = UiKit.dp(this, 10);
        bar.addView(selSearch, searchParams);

        TextView ok = smallButton(isToggleSelectField() ? "返回" : "完成", UiKit.BLUE);
        ok.setOnClickListener(v -> applySelect());
        LinearLayout.LayoutParams okParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        okParams.leftMargin = UiKit.dp(this, 10);
        bar.addView(ok, okParams);
        content.addView(bar);

        selCountText = new TextView(this);
        selCountText.setTextSize(12);
        selCountText.setTextColor(UiKit.TEXT_SECONDARY);
        selCountText.setPadding(UiKit.dp(this, 16), UiKit.dp(this, 4), UiKit.dp(this, 16), UiKit.dp(this, 6));
        content.addView(selCountText);

        selListArea = new LinearLayout(this);
        selListArea.setOrientation(LinearLayout.VERTICAL);
        content.addView(selListArea);

        selSearch.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                selKeyword = s == null ? "" : s.toString();
                filterSelRows();
            }
        });

        if (selOrnamentsSplit) {
            buildOrnamentsColumns();
        } else {
            buildPlainSelectRows();
        }
        updateSelCount();
        filterSelRows();
    }

    private void buildPlainSelectRows() {
        if (selListArea == null) {
            return;
        }
        if (selRows.isEmpty()) {
            selListArea.addView(emptyText("没有数据（请先启动模块以读取列表）"));
            return;
        }
        LinearLayout card = UiKit.card(this);
        int index = 0;
        for (SelRow row : selRows) {
            if (index > 0) {
                card.addView(UiKit.divider(this));
            }
            card.addView(selectRow(row, !selCountable));
            index++;
        }
        selListArea.addView(card);
    }

    private void buildOrnamentsColumns() {
        if (selListArea == null) {
            return;
        }
        LinearLayout columns = new LinearLayout(this);
        columns.setOrientation(LinearLayout.HORIZONTAL);
        columns.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        int leftCount = selSplitLeft == null ? 0 : selSplitLeft.size();
        int rightCount = selSplitRight == null ? 0 : selSplitRight.size();
        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        left.addView(ornamentsHeader("交集 · " + leftCount + " 套",
                "所有账号都有（共 " + selOrnamentsAccountCount + " 个账号）"));
        addOrnamentRows(left, selSplitLeft, "无共有套装");
        columns.addView(left, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        View sep = new View(this);
        sep.setBackgroundColor(0xFFEBEDF0);
        LinearLayout.LayoutParams sepParams = new LinearLayout.LayoutParams(UiKit.dp(this, 1),
                ViewGroup.LayoutParams.MATCH_PARENT);
        sepParams.leftMargin = UiKit.dp(this, 6);
        sepParams.rightMargin = UiKit.dp(this, 6);
        columns.addView(sep, sepParams);

        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        right.addView(ornamentsHeader("并集 · " + rightCount + " 套", "所有账号的套装（去重）"));
        addOrnamentRows(right, selSplitRight, "无");
        columns.addView(right, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        selListArea.addView(columns);
    }

    private View ornamentsHeader(String title, String subTitle) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(UiKit.dp(this, 6), UiKit.dp(this, 4), UiKit.dp(this, 6), UiKit.dp(this, 8));
        TextView titleView = new TextView(this);
        titleView.setText(title);
        titleView.setTextSize(13);
        titleView.setTypeface(Typeface.DEFAULT_BOLD);
        titleView.setTextColor(UiKit.GROUP_TITLE);
        box.addView(titleView);
        TextView subView = new TextView(this);
        subView.setText(subTitle);
        subView.setTextSize(11);
        subView.setTextColor(UiKit.TEXT_SECONDARY);
        box.addView(subView);
        return box;
    }

    private void addOrnamentRows(LinearLayout column, List<String> ids, String emptyText) {
        int shown = 0;
        if (ids != null) {
            for (SelRow row : selRows) {
                if (!ids.contains(row.id)) {
                    continue;
                }
                if (shown > 0) {
                    column.addView(UiKit.divider(this));
                }
                column.addView(selectRow(row, true));
                shown++;
            }
        }
        if (shown == 0) {
            TextView empty = new TextView(this);
            empty.setText(emptyText);
            empty.setTextSize(12);
            empty.setTextColor(UiKit.TEXT_SECONDARY);
            empty.setPadding(UiKit.dp(this, 6), UiKit.dp(this, 8), UiKit.dp(this, 6), UiKit.dp(this, 8));
            column.addView(empty);
        }
    }

    private boolean isToggleSelectField() {
        String type = selField == null ? "" : selField.getType();
        return "SELECT".equals(type) || "SELECT_ONE".equals(type);
    }

    private boolean rowMatches(SelRow item) {
        String kw = selKeyword == null ? "" : selKeyword.trim().toLowerCase(Locale.US);
        return kw.isEmpty() || item.name.toLowerCase(Locale.US).contains(kw);
    }

    private boolean allVisibleChecked() {
        boolean any = false;
        for (SelRow row : selRows) {
            if (!rowMatches(row)) {
                continue;
            }
            any = true;
            if (!row.checked) {
                return false;
            }
        }
        return any;
    }

    private void toggleAllVisibleSelection() {
        boolean next = !allVisibleChecked();
        boolean changed = false;
        for (SelRow row : selRows) {
            if (rowMatches(row)) {
                boolean target = next;
                // 主题弹窗：兜底主题不可取消勾选（照切号账号列表「常态不可取消勾选」）
                if (!next && isWalkThemeSelect() && row.id != null && row.id.equals(selFallbackThemeId)) {
                    target = true;
                }
                if (row.checked != target) {
                    changed = true;
                }
                row.checked = target;
            }
        }
        if (changed) {
            selDirty = true;
            if (canReorderPlainRows()) {
                reorderPlainSelRows();
                refreshSelectRowsKeepingScroll();
            } else {
                updateAllSelRowViews();
                updateSelCount();
                updateSelAllButtonLabel();
            }
        } else {
            updateSelAllButtonLabel();
        }
        if (isToggleSelectField()) {
            commitSelectValues();
        }
    }

    /** 反选：只作用于当前搜索筛选出的可见行；路线主题的兜底主题保持勾选。 */
    private void toggleInvertVisibleSelection() {
        if (selField == null || selOrnamentsSplit || "SELECT_ONE".equals(selField.getType())) {
            return;
        }
        boolean changed = false;
        for (SelRow row : selRows) {
            if (!rowMatches(row)) {
                continue;
            }
            boolean target;
            if (isWalkThemeSelect() && row.id != null && row.id.equals(selFallbackThemeId)) {
                target = true;
            } else {
                target = !row.checked;
            }
            if (row.checked != target) {
                changed = true;
            }
            row.checked = target;
        }
        if (!changed) {
            updateSelAllButtonLabel();
            return;
        }
        selDirty = true;
        if (selOrdered) {
            stablePartitionCheckedFirst();
            renderSelect();
        } else {
            reorderPlainSelRows();
            refreshSelectRowsKeepingScroll();
        }
        if (isToggleSelectField()) {
            commitSelectValues();
        }
    }

    private void updateSelAllButtonLabel() {
        if (selAllButton != null) {
            selAllButton.setText(allVisibleChecked() ? "取消全选" : "全选");
        }
    }

    /** 普通多选/带次数名单可即时重排；有序名单走原逻辑，装扮两栏与单选名单确认不改。 */
    private boolean canReorderPlainRows() {
        if (selField == null || selOrnamentsSplit || selOrdered) {
            return false;
        }
        return !"SELECT_ONE".equals(selField.getType());
    }

    /**
     * 稳定重排：已选保持原有相对顺序排前面；未选按候选列表原始顺序排后面。
     * 与重新进入选择页时的顺序一致，不改变已选项目之间的先后语义。
     */
    private void reorderPlainSelRows() {
        List<SelRow> checked = new ArrayList<>();
        List<SelRow> unchecked = new ArrayList<>();
        for (SelRow row : selRows) {
            if (row.checked) {
                checked.add(row);
            } else {
                unchecked.add(row);
            }
        }
        Collections.sort(unchecked, (a, b) -> Integer.compare(a.candidateOrder, b.candidateOrder));
        selRows.clear();
        selRows.addAll(checked);
        selRows.addAll(unchecked);
    }

    /** 有序名单反选后保持“已选连续在前、未选在后”，已选内部相对顺序不变。 */
    private void stablePartitionCheckedFirst() {
        List<SelRow> checked = new ArrayList<>();
        List<SelRow> unchecked = new ArrayList<>();
        for (SelRow row : selRows) {
            if (row.checked) {
                checked.add(row);
            } else {
                unchecked.add(row);
            }
        }
        selRows.clear();
        selRows.addAll(checked);
        selRows.addAll(unchecked);
    }

    /** 仅重建名单列表区并保持当前滚动位置，不重建顶部工具栏与搜索框。 */
    private void refreshSelectRowsKeepingScroll() {
        if (selListArea == null) {
            return;
        }
        final int y = overlayScroll == null ? 0 : overlayScroll.getScrollY();
        selListArea.removeAllViews();
        if (selOrnamentsSplit) {
            buildOrnamentsColumns();
        } else {
            buildPlainSelectRows();
        }
        filterSelRows(selListArea);
        updateSelCount();
        updateSelAllButtonLabel();
        if (overlayScroll != null) {
            overlayScroll.post(() -> {
                View child = overlayScroll.getChildCount() > 0 ? overlayScroll.getChildAt(0) : null;
                int max = child == null ? 0 : Math.max(0, child.getHeight() - overlayScroll.getHeight());
                overlayScroll.scrollTo(0, Math.min(y, max));
            });
        }
    }

    private void filterSelRows() {
        filterSelRows(selListArea);
        if (selAllButton != null) {
            selAllButton.setText(allVisibleChecked() ? "取消全选" : "全选");
        }
    }

    private void filterSelRows(View view) {
        if (view == null) {
            return;
        }
        Object tag = view.getTag();
        if (tag instanceof SelRow) {
            view.setVisibility(rowMatches((SelRow) tag) ? View.VISIBLE : View.GONE);
            return;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                filterSelRows(group.getChildAt(i));
            }
        }
    }

    private void updateAllSelRowViews() {
        updateAllSelRowViews(selListArea);
    }

    private void updateAllSelRowViews(View view) {
        if (view == null) {
            return;
        }
        Object tag = view.getTag();
        if (tag instanceof SelRow) {
            applySelRowVisual(view, (SelRow) tag);
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                updateAllSelRowViews(group.getChildAt(i));
            }
        }
    }

    private void applySelRowVisual(View view, SelRow item) {
        if (!(view instanceof LinearLayout)) {
            return;
        }
        LinearLayout row = (LinearLayout) view;
        if (row.getChildCount() < 2) {
            return;
        }
        View check = row.getChildAt(0);
        if (check instanceof TextView) {
            TextView tv = (TextView) check;
            tv.setText(item.checked ? "☑" : "☐");
            tv.setTextColor(item.checked ? UiKit.BLUE : 0xFFC8C9CC);
        }
        View name = row.getChildAt(1);
        if (name instanceof TextView) {
            ((TextView) name).setTextColor(item.checked ? UiKit.BLUE : UiKit.TEXT_PRIMARY);
        }
    }

    private void updateSelCount() {
        if (selCountText == null) {
            return;
        }
        int checked = 0;
        for (SelRow row : selRows) {
            if (row.checked) {
                checked++;
            }
        }
        selCountText.setText(selCountable
                ? ("已选 " + checked + " 项 · 可填数量")
                : ("已选 " + checked + " 项" + (isWalkThemeSelect()
                        ? (" · 勾选=行走顺序 · 圆圈=兜底主题（" + walkThemeFallbackName(selFallbackThemeId) + "）")
                        : "")));
    }

    private String walkThemeFallbackName(String themeId) {
        if (themeId == null) {
            return "未选";
        }
        try {
            String name = io.github.stone.sesame.util.idMap.PathThemeMapListMap.get(themeId);
            if (name != null && !name.isEmpty()) {
                return name;
            }
        } catch (Throwable ignored) {
        }
        return themeId;
    }

    /** 运动·路线主题多选弹窗（勾选顺序=执行顺序，行内圆圈单选=兜底主题） */
    private boolean isWalkThemeSelect() {
        return selField != null && curModel != null
                && "AntSports".equals(curModel.getCode())
                && "walkThemeList".equals(selField.getCode());
    }

    private int walkThemeIndexById(String themeId) {
        if (themeId == null) {
            return -1;
        }
        String[] themeValues = io.github.stone.sesame.entity.WalkPathThemeMapList.values;
        if (themeValues == null) {
            return -1;
        }
        for (int i = 0; i < themeValues.length; i++) {
            if (themeId.equals(themeValues[i])) {
                return i;
            }
        }
        return -1;
    }

    private View selectRow(final SelRow item, boolean hideCount) {
        LinearLayout row = UiKit.row(this);
        row.setTag(item);

        TextView check = new TextView(this);
        check.setText(item.checked ? "☑" : "☐");
        check.setTextSize(16);
        check.setTextColor(item.checked ? UiKit.BLUE : 0xFFC8C9CC);
        row.addView(check);

        TextView name = new TextView(this);
        name.setText(item.name);
        name.setTextSize(14);
        name.setTextColor(item.checked ? UiKit.BLUE : UiKit.TEXT_PRIMARY);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams nameParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        nameParams.leftMargin = UiKit.dp(this, 8);
        row.addView(name, nameParams);

        if (isWalkThemeSelect()) {
            final RadioButton fb = new RadioButton(this);
            fb.setChecked(item.id != null && item.id.equals(selFallbackThemeId));
            // 照切号账号列表：未勾选的行不能当兜底（圆圈置灰）
            fb.setEnabled(item.checked);
            fb.setPadding(0, 0, 0, 0);
            fb.setContentDescription("兜底主题");
            fb.setOnClickListener(v -> {
                if (!item.checked) {
                    ToastUtil.show(this, "请先勾选该主题，再设为兜底主题");
                    return;
                }
                selFallbackThemeId = item.id;
                selDirty = true;
                renderSelect();
            });
            LinearLayout.LayoutParams fbParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            fbParams.leftMargin = UiKit.dp(this, 6);
            row.addView(fb, fbParams);
        }

        if (selOrdered && item.checked) {
            // 已勾选行里：第一个不能上移、最后一个不能下移（蓝色=可点，浅灰=不可点）
            int checkedCount = 0;
            int checkedPos = -1;
            for (SelRow r : selRows) {
                if (r.checked) {
                    if (r == item) {
                        checkedPos = checkedCount;
                    }
                    checkedCount++;
                }
            }
            final boolean canUp = checkedPos > 0;
            final boolean canDown = checkedPos >= 0 && checkedPos < checkedCount - 1;
            TextView up = smallButton("↑", canUp ? UiKit.BLUE : 0xFFC8C9CC,
                    canUp ? 0xFFEAF2FF : 0xFFF2F3F5);
            if (!canUp) {
                up.setAlpha(0.55f);
            }
            up.setOnClickListener(v -> {
                if (canUp) {
                    moveSel(item, -1);
                }
            });
            row.addView(up);
            TextView down = smallButton("↓", canDown ? UiKit.BLUE : 0xFFC8C9CC,
                    canDown ? 0xFFEAF2FF : 0xFFF2F3F5);
            if (!canDown) {
                down.setAlpha(0.55f);
            }
            down.setOnClickListener(v -> {
                if (canDown) {
                    moveSel(item, 1);
                }
            });
            LinearLayout.LayoutParams downParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            downParams.leftMargin = UiKit.dp(this, 6);
            row.addView(down, downParams);
        }

        if (!hideCount) {
            final EditText count = new EditText(this);
            count.setText(String.valueOf(item.count));
            count.setTextSize(13);
            count.setGravity(Gravity.CENTER);
            count.setInputType(InputType.TYPE_CLASS_NUMBER);
            count.setBackgroundResource(R.drawable.st_bg_input);
            count.setPadding(UiKit.dp(this, 6), UiKit.dp(this, 2), UiKit.dp(this, 6), UiKit.dp(this, 2));
            count.addTextChangedListener(new TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int start, int c, int after) {
                }

                @Override
                public void onTextChanged(CharSequence s, int start, int before, int c) {
                }

                @Override
                public void afterTextChanged(Editable s) {
                    try {
                        int oldCount = item.count;
                        item.count = parseInt(s == null ? "1" : s.toString(), 1);
                        if (oldCount != item.count) {
                            selDirty = true;
                        }
                    } catch (Throwable ignored) {
                    }
                }
            });
            LinearLayout.LayoutParams countParams = new LinearLayout.LayoutParams(
                    UiKit.dp(this, 56), ViewGroup.LayoutParams.WRAP_CONTENT);
            countParams.leftMargin = UiKit.dp(this, 8);
            row.addView(count, countParams);
        }

        if (item.source instanceof AlipayUser) {
            row.setOnLongClickListener(v -> {
                showFriendSelectionMenu(item);
                return true;
            });
        }

        row.setOnClickListener(v -> {
            boolean was = item.checked;
            if ("SELECT_ONE".equals(selField == null ? "" : selField.getType())) {
                for (SelRow other : selRows) {
                    other.checked = false;
                }
                item.checked = !was;
            } else {
                // 主题弹窗：兜底主题不可取消勾选（照切号账号列表「常态不可取消勾选」）
                if (was && isWalkThemeSelect() && item.id != null && item.id.equals(selFallbackThemeId)) {
                    ToastUtil.show(this, "请先把兜底主题（圆圈）改为其他主题");
                    return;
                }
                item.checked = !item.checked;
            }
            selDirty = true;
            if (selOrdered) {
                // 有序多选（List 值）：勾选顺序即执行顺序——新勾选排到已勾选末尾，取消勾选挪到未勾选区末尾
                if (item.checked) {
                    moveSelToCheckedTail(item);
                } else {
                    selRows.remove(item);
                    selRows.add(item);
                }
                renderSelect();
                return;
            }
            if (canReorderPlainRows()) {
                reorderPlainSelRows();
                refreshSelectRowsKeepingScroll();
            } else {
                updateAllSelRowViews();
                updateSelCount();
                updateSelAllButtonLabel();
            }
            if (isToggleSelectField()) {
                commitSelectValues();
            }
        });
        return row;
    }

    /** 有序多选：把刚勾选的项移到当前已勾选区末尾（勾选先后即存储顺序） */
    private void moveSelToCheckedTail(SelRow item) {
        int idx = selRows.indexOf(item);
        if (idx < 0) {
            return;
        }
        selRows.remove(idx);
        int lastChecked = -1;
        for (int i = 0; i < selRows.size(); i++) {
            if (selRows.get(i).checked) {
                lastChecked = i;
            }
        }
        selRows.add(lastChecked + 1, item);
    }

    /**
     * 普通好友选择列表的长按菜单：只读查看支付宝页面，或把好友从当前选人名单中移除。
     * 这里绝不调用好友删除接口；真正删除只发生在好友统计页。
     */
    private void showFriendSelectionMenu(final SelRow item) {
        if (!(item.source instanceof AlipayUser)) {
            return;
        }
        final AlipayUser friend = (AlipayUser) item.source;
        List<String> options = new ArrayList<>();
        options.add("查看森林");
        options.add("查看庄园");
        options.add("查看资料");
        options.add("从列表移除");
        new AlertDialog.Builder(this)
                .setTitle(friend.name == null ? friend.id : friend.name)
                .setItems(options.toArray(new String[0]), (dialog, which) -> {
                    if (which == 0) {
                        openFriendPage("alipays://platformapi/startapp?saId=10000007&qrcode=https%3A%2F%2F60000002.h5app.alipay.com%2Fwww%2Fhome.html%3FuserId%3D", friend.id);
                    } else if (which == 1) {
                        openFriendPage("alipays://platformapi/startapp?saId=10000007&qrcode=https%3A%2F%2F66666674.h5app.alipay.com%2Fwww%2Findex.htm%3Fuid%3D", friend.id);
                    } else if (which == 2) {
                        openFriendPage("alipays://platformapi/startapp?appId=20000166&actionType=profile&userId=", friend.id);
                    } else if (which == 3) {
                        if (!item.checked) {
                            ToastUtil.show(this, "该好友当前未选中");
                            return;
                        }
                        item.checked = false;
                        selDirty = true;
                        if (canReorderPlainRows()) {
                            reorderPlainSelRows();
                            refreshSelectRowsKeepingScroll();
                        } else {
                            updateAllSelRowViews();
                            updateSelCount();
                            updateSelAllButtonLabel();
                        }
                        ToastUtil.show(this, "已从当前配置列表移除");
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void openFriendPage(String prefix, String userId) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(prefix + userId)));
        } catch (Throwable t) {
            ToastUtil.show(this, "打开失败，请确认已安装支付宝");
        }
    }

    private void moveSel(SelRow item, int delta) {
        int index = selRows.indexOf(item);
        int target = index + delta;
        if (index < 0 || target < 0 || target >= selRows.size()) {
            return;
        }
        SelRow other = selRows.get(target);
        // 只在已选之间上下移动
        if (!other.checked) {
            return;
        }
        selRows.set(target, item);
        selRows.set(index, other);
        selDirty = true;
        renderSelect();
        if (isToggleSelectField()) {
            commitSelectValues();
        }
    }

    private boolean commitSelectValues() {
        if (selField == null) {
            return false;
        }
        try {
            String type = selField.getType() == null ? "" : selField.getType();
            if (selCountable) {
                JSONObject object = new JSONObject();
                for (SelRow row : selRows) {
                    if (row.checked) {
                        object.put(row.id, row.count <= 0 ? 1 : row.count);
                    }
                }
                selField.setConfigValue(object.toString());
            } else if ("SELECT_ONE".equals(type)) {
                String picked = "";
                for (SelRow row : selRows) {
                    if (row.checked) {
                        picked = row.id;
                        break;
                    }
                }
                selField.setConfigValue(picked);
            } else {
                JSONArray array = new JSONArray();
                for (SelRow row : selRows) {
                    if (row.checked) {
                        array.put(row.id);
                    }
                }
                selField.setConfigValue(array.toString());
                // 主题多选弹窗：行内圆圈选中的兜底主题写入 walkFallbackTheme
                if (isWalkThemeSelect() && curModel != null) {
                    ModelField<?> fbField = curModel.getFields().get("walkFallbackTheme");
                    int fbIndex = walkThemeIndexById(selFallbackThemeId);
                    if (fbField != null && fbIndex >= 0) {
                        fbField.setConfigValue(String.valueOf(fbIndex));
                        markFieldDirty(fbField);
                    }
                }
            }
            markFieldDirty(selField);
            selDirty = false;
            return true;
        } catch (Throwable t) {
            Log.printStackTrace(t);
            ToastUtil.show(this, "保存失败");
            return false;
        }
    }

    private void applySelect() {
        if (selField == null) {
            return;
        }
        // 主题弹窗：兜底主题必须已勾选（照切号「请选择常态保持账号」的校验）
        if (selDirty && isWalkThemeSelect()) {
            boolean fallbackChecked = false;
            for (SelRow row : selRows) {
                if (row.checked && row.id != null && row.id.equals(selFallbackThemeId)) {
                    fallbackChecked = true;
                    break;
                }
            }
            if (selFallbackThemeId == null || !fallbackChecked) {
                ToastUtil.show(this, "请选择兜底主题（圆圈），且它需保持勾选");
                return;
            }
        }
        // 只是打开列表再返回、没有任何勾选/数量变化时，不要无谓提交并触发全账号下发。
        if (selDirty && !commitSelectValues()) {
            return;
        }
        saveIfDirty();
        closeOverlayToFields(selField);
    }

    // ==================== 第 4 屏：文本编辑 ====================

    private void openTextEditor(ModelField<?> field) {
        textField = field;
        openOverlay(LEVEL_TEXT);
        content.removeAllViews();
        setBaseTitle(TextUtils.isEmpty(field.getName()) ? "编辑" : field.getName());
        showAccountContext();

        LinearLayout bar = UiKit.row(this);
        TextView save = smallButton("保存", UiKit.BLUE);
        save.setOnClickListener(v -> applyText());
        bar.addView(save);
        TextView hint0 = new TextView(this);
        hint0.setText("长文本内容，改动后点保存");
        hint0.setTextSize(12);
        hint0.setTextColor(UiKit.TEXT_SECONDARY);
        hint0.setGravity(Gravity.END);
        bar.addView(hint0, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        content.addView(bar);

        textInput = new EditText(this);
        textInput.setText(field.getConfigValue() == null ? "" : field.getConfigValue());
        textInput.setTextSize(14);
        textInput.setGravity(Gravity.TOP | Gravity.START);
        textInput.setMinLines(8);
        textInput.setGravity(Gravity.TOP);
        textInput.setBackgroundResource(R.drawable.st_bg_input);
        textInput.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 10),
                UiKit.dp(this, 12), UiKit.dp(this, 10));
        LinearLayout.LayoutParams inputParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        inputParams.topMargin = UiKit.dp(this, 6);
        inputParams.leftMargin = UiKit.dp(this, 4);
        inputParams.rightMargin = UiKit.dp(this, 4);
        content.addView(textInput, inputParams);

        TextView hint = new TextView(this);
        hint.setText(TextUtils.isEmpty(field.getDescription()) ? "请输入…" : field.getDescription());
        hint.setTextSize(12);
        hint.setTextColor(UiKit.TEXT_SECONDARY);
        hint.setPadding(UiKit.dp(this, 16), UiKit.dp(this, 10), UiKit.dp(this, 16), 0);
        content.addView(hint);
    }

    private void applyText() {
        if (textField == null) {
            return;
        }
        String text = textInput == null ? "" : textInput.getText().toString();
        textField.setConfigValue(text);
        markFieldDirty(textField);
        saveIfDirty();
        ToastUtil.show(this, "已保存");
        closeOverlayToFields(textField);
    }

    // ==================== 第 5 屏：账号顺序 ====================

    private void openAccounts(ModelField<?> field) {
        accField = field;
        accUids.clear();
        accNames.clear();

        Object value = field.getValue();
        if (value instanceof List) {
            for (Object id : (List<?>) value) {
                if (id == null) {
                    continue;
                }
                String uid = String.valueOf(id);
                accUids.add(uid);
                accNames.add(displayName(uid));
            }
        }

        openOverlay(LEVEL_ACCOUNTS);
        renderAccounts();
    }

    private String displayName(String uid) {
        try {
            String name = UserIdMap.getShowName(uid);
            if (!TextUtils.isEmpty(name)) {
                return name;
            }
        } catch (Throwable ignored) {
        }
        return uid;
    }

    private void renderAccounts() {
        content.removeAllViews();
        setBaseTitle(accField == null ? "账号顺序" : accField.getName());
        showAccountContext();

        LinearLayout bar = UiKit.row(this);
        TextView hint = new TextView(this);
        hint.setText("顺序即切号顺序，用 ↑ ↓ 调整");
        hint.setTextSize(12.5f);
        hint.setTextColor(UiKit.TEXT_SECONDARY);
        bar.addView(hint, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView ok = smallButton("完成", UiKit.BLUE);
        ok.setOnClickListener(v -> applyAccounts());
        bar.addView(ok);
        content.addView(bar);

        if (accUids.isEmpty()) {
            content.addView(emptyText("暂无账号，启动模块后会自动读取支付宝登录账号"));
            return;
        }

        LinearLayout card = UiKit.card(this);
        for (int i = 0; i < accUids.size(); i++) {
            if (i > 0) {
                card.addView(UiKit.divider(this));
            }
            final int index = i;
            LinearLayout row = UiKit.row(this);

            TextView name = new TextView(this);
            name.setText((i + 1) + ". " + accNames.get(i));
            name.setTextSize(14);
            name.setTextColor(UiKit.TEXT_PRIMARY);
            name.setSingleLine(true);
            name.setEllipsize(TextUtils.TruncateAt.END);
            row.addView(name, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView up = smallButton("↑", index == 0 ? 0xFFC8C9CC : UiKit.TEXT_SECONDARY);
            up.setOnClickListener(v -> moveAccount(index, -1));
            row.addView(up);

            TextView down = smallButton("↓", index == accUids.size() - 1 ? 0xFFC8C9CC : UiKit.TEXT_SECONDARY);
            down.setOnClickListener(v -> moveAccount(index, 1));
            LinearLayout.LayoutParams downParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            downParams.leftMargin = UiKit.dp(this, 6);
            row.addView(down, downParams);

            card.addView(row);
        }
        content.addView(card);
    }

    private void moveAccount(int index, int delta) {
        int target = index + delta;
        if (index < 0 || target < 0 || target >= accUids.size()) {
            return;
        }
        String uid = accUids.get(index);
        String name = accNames.get(index);
        accUids.set(index, accUids.get(target));
        accNames.set(index, accNames.get(target));
        accUids.set(target, uid);
        accNames.set(target, name);
        renderAccounts();
    }

    private void applyAccounts() {
        if (accField == null) {
            return;
        }
        try {
            JSONArray array = new JSONArray();
            for (String uid : accUids) {
                array.put(uid);
            }
            accField.setConfigValue(array.toString());
            markFieldDirty(accField);
            saveIfDirty();
            closeOverlayToFields(accField);
        } catch (Throwable t) {
            Log.printStackTrace(t);
            ToastUtil.show(this, "保存失败");
        }
    }

    // ==================== 保存 ====================

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        menu.add(Menu.NONE, MENU_EXPORT_CONFIG, 0, "导出配置");
        menu.add(Menu.NONE, MENU_IMPORT_CONFIG, 1, "导入配置");
        menu.add(Menu.NONE, MENU_DELETE_CONFIG, 2, "删除配置");
        menu.add(Menu.NONE, MENU_RESTORE_LATEST_CONFIG, 3, "恢复最近备份");
        return super.onCreateOptionsMenu(menu);
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        int id = item.getItemId();
        if (id == android.R.id.home) {
            onBackPressed();
            return true;
        }
        if (id == MENU_EXPORT_CONFIG) {
            startExportConfig();
            return true;
        }
        if (id == MENU_IMPORT_CONFIG) {
            startImportConfig();
            return true;
        }
        if (id == MENU_DELETE_CONFIG) {
            confirmDeleteConfig();
            return true;
        }
        if (id == MENU_RESTORE_LATEST_CONFIG) {
            confirmRestoreLatestConfig();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    /** v21171：账号维度恢复最近滚动备份（原设置页备份①区挪入，打开哪个账号就恢复哪个） */
    private void confirmRestoreLatestConfig() {
        if (!ready) {
            ToastUtil.show(this, "正在加载配置，请稍候");
            return;
        }
        if (TextUtils.isEmpty(userId)) {
            ToastUtil.show(this, "全局页没有账号滚动备份，请进入具体账号");
            return;
        }
        java.io.File backup = FileUtil.findLatestBackupFile(userId);
        if (backup == null || !backup.exists()) {
            ToastUtil.show(this, "该账号暂无滚动备份");
            return;
        }
        String time = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US)
                .format(new java.util.Date(backup.lastModified()));
        new AlertDialog.Builder(this)
                .setTitle("恢复最近备份")
                .setMessage("账号：" + userName + "\n最新滚动备份：" + time + "\n（" + backup.getName() + "）\n\n确认后将先强制留底当前配置，再用该备份覆盖恢复。")
                .setNegativeButton("取消", null)
                .setPositiveButton("确认恢复", (d, w) -> {
                    if (dirty) {
                        saveIfDirty();
                    }
                    cancelPendingSave();
                    if (!ConfigV2.restoreLatestBackup(userId)) {
                        ToastUtil.show(this, "恢复失败，配置未变动");
                        return;
                    }
                    broadcastRestart();
                    ToastUtil.show(this, "恢复成功（已先强制留底）");
                    recreate();
                })
                .show();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null) {
            return;
        }
        Uri uri = data.getData();
        if (uri == null) {
            return;
        }
        if (requestCode == REQUEST_EXPORT_CONFIG) {
            exportConfigToUri(uri);
        } else if (requestCode == REQUEST_IMPORT_CONFIG) {
            importConfigFromUri(uri);
        }
    }

    private void startExportConfig() {
        if (!ready) {
            ToastUtil.show(this, "正在加载配置，请稍候");
            return;
        }
        if (dirty) {
            saveIfDirty();
        }
        // v21166 P1-4：导出前先问要不要剔除黑名单（分享给他人建议剔除，自己备份保留）
        new AlertDialog.Builder(this)
                .setTitle("导出配置")
                .setMessage("黑名单是本账号跑任务失败攒下的经验记录（被拉黑的任务会跳过不跑）。\n自己换机/备份请保留；分享给他人建议剔除，避免别人的新账号被你账号的历史经验误跳任务。")
                .setPositiveButton("保留黑名单", (dialog, which) -> launchExportPicker(false))
                .setNegativeButton("剔除黑名单", (dialog, which) -> launchExportPicker(true))
                .setNeutralButton("取消", null)
                .show();
    }

    /** v21166 P1-4：带着「是否剔除黑名单」打开系统文件保存窗口，默认文件名加“-无黑名单”后缀便于区分 */
    private void launchExportPicker(boolean stripBlacklist) {
        exportStripBlacklist = stripBlacklist;
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/json");
        String name = configExportName();
        if (stripBlacklist) {
            int dot = name.lastIndexOf('.');
            if (dot > 0) {
                name = name.substring(0, dot) + "-无黑名单" + name.substring(dot);
            } else {
                name = name + "-无黑名单";
            }
        }
        intent.putExtra(Intent.EXTRA_TITLE, name);
        try {
            startActivityForResult(intent, REQUEST_EXPORT_CONFIG);
        } catch (Throwable t) {
            Log.printStackTrace(t);
            ToastUtil.show(this, "无法打开文件保存窗口");
        }
    }

    private void startImportConfig() {
        if (!ready) {
            ToastUtil.show(this, "正在加载配置，请稍候");
            return;
        }
        if (dirty) {
            saveIfDirty();
        }
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        try {
            startActivityForResult(intent, REQUEST_IMPORT_CONFIG);
        } catch (Throwable t) {
            Log.printStackTrace(t);
            ToastUtil.show(this, "无法打开文件选择窗口");
        }
    }

    private String configExportName() {
        if (globalEdit) {
            return "全局-global_config.json";
        }
        String label = TextUtils.isEmpty(userName) ? userId : userName;
        if (TextUtils.isEmpty(label)) {
            label = "config";
        }
        return "[" + label + "]-config_v2.json";
    }

    private String exportConfigContent() {
        if (globalEdit) {
            return GlobalConfig.exportJson();
        }
        if (TextUtils.isEmpty(userId)) {
            return "";
        }
        return FileUtil.readFromFile(FileUtil.getConfigV2File(userId));
    }

    private void exportConfigToUri(Uri uri) {
        try {
            String content = exportConfigContent();
            if (TextUtils.isEmpty(content)) {
                ToastUtil.show(this, "没有可导出的配置");
                return;
            }
            // v21166 P1-4：用户在确认框选了「剔除黑名单」时，落盘前移除对应字段
            if (exportStripBlacklist) {
                String stripped = stripBlacklistFromConfig(content);
                if (stripped != null) {
                    content = stripped;
                }
            }
            try (OutputStream os = getContentResolver().openOutputStream(uri)) {
                if (os == null) {
                    ToastUtil.show(this, "导出失败：无法打开目标文件");
                    return;
                }
                os.write(content.getBytes(StandardCharsets.UTF_8));
                os.flush();
            }
            ToastUtil.show(this, "导出成功");
        } catch (Throwable t) {
            Log.printStackTrace(t);
            ToastUtil.show(this, "导出失败");
        }
    }

    /**
     * v21166 P1-4：从导出的配置 JSON 里剔除黑名单类字段。
     * 识别规则：遍历全部模块的字段注册表，字段中文名含「黑名单」即视为黑名单字段（代码里的字段 code
     * 没有统一后缀——TaskList/BlackList/DisallowList 混杂，按中文名筛最稳）。
     * config_v2 实际结构是三层：modelFieldsMap → 模块 code → 字段 code → {value, default}，
     * 所以要在 modelFieldsMap 里面逐模块删；顶层再兜底扫一遍（防其他结构）。
     * 返回 null 表示解析失败，调用方应回退为原样导出（保底不丢配置）。
     */
    private String stripBlacklistFromConfig(String content) {
        try {
            JSONObject object = new JSONObject(content);
            Set<String> blacklistCodes = blacklistFieldCodes();
            int removed = 0;
            // 主结构：modelFieldsMap → 模块 code → 字段 code
            JSONObject modelFieldsMap = object.optJSONObject("modelFieldsMap");
            if (modelFieldsMap != null) {
                java.util.Iterator<String> models = modelFieldsMap.keys();
                while (models.hasNext()) {
                    JSONObject fields = modelFieldsMap.optJSONObject(models.next());
                    if (fields == null) {
                        continue;
                    }
                    java.util.Iterator<String> keys = fields.keys();
                    while (keys.hasNext()) {
                        if (blacklistCodes.contains(keys.next())) {
                            keys.remove();
                            removed++;
                        }
                    }
                }
            }
            // 兜底：顶层直接是字段 code 的其他结构
            java.util.Iterator<String> topKeys = object.keys();
            while (topKeys.hasNext()) {
                if (blacklistCodes.contains(topKeys.next())) {
                    topKeys.remove();
                    removed++;
                }
            }
            Log.other("P1-4 导出剔除黑名单字段数：" + removed);
            return object.toString();
        } catch (Throwable t) {
            Log.printStackTrace(t);
            ToastUtil.show(this, "黑名单剔除失败，本次按原样导出");
            return null;
        }
    }

    /**
     * v21166 P1-4：收集导出时要剔除的「账号经验/私有数据」字段 code 集合。
     * 用户拍板口径（方案A：只剔列表类经验，开关和手动配置一律保留）：
     * ① 显示名含「黑名单」或「黑白名单」的**列表类**字段（SelectModelField）——含新版保护地「黑白名单列表」，
     *    它不叫黑名单，只按黑名单单字筛会漏；
     *    「自动/推荐黑名单」类开关是 BooleanModelField，属于使用偏好，一律保留不剔；
     * ② 例外放回：请走小摊黑名单（sendBackShopBlackList）是手动挑的好友清单，导出保留；
     * ③ 好友模块 4 个名单全部剔除：白名单 whiteList、待删除名单 pendingList、
     *    单向好友 singleDeletedList、删除开关 deleteSingle（用户明确要求全剔；这 4 个 code 全项目仅 FriendModel 有，无重名误删风险）。
     */
    private Set<String> blacklistFieldCodes() {
        Set<String> codes = new LinkedHashSet<>();
        try {
            Map<String, ModelConfig> modelConfigMap = ModelTask.getModelConfigMap();
            if (modelConfigMap != null) {
                for (ModelConfig modelConfig : modelConfigMap.values()) {
                    for (ModelField<?> field : modelConfig.getFields().values()) {
                        String name = field.getName();
                        if (!TextUtils.isEmpty(name)
                                && (name.contains("黑名单") || name.contains("黑白名单"))
                                && field instanceof io.github.stone.sesame.data.modelFieldExt.SelectModelField) {
                            codes.add(field.getCode());
                        }
                    }
                }
            }
            codes.remove("sendBackShopBlackList");
            codes.add("whiteList");
            codes.add("pendingList");
            codes.add("singleDeletedList");
            codes.add("deleteSingle");
        } catch (Throwable t) {
            Log.printStackTrace(t);
        }
        return codes;
    }

    private void importConfigFromUri(Uri uri) {
        if (globalEdit) {
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                if (in == null) {
                    ToastUtil.show(this, "导入失败：无法读取文件");
                    return;
                }
                byte[] bytes = FileUtil.readAllBytes(in);
                if (bytes == null || bytes.length == 0) {
                    ToastUtil.show(this, "导入失败：文件内容为空");
                    return;
                }
                String json = new String(bytes, StandardCharsets.UTF_8);
                cancelPendingSave();
                if (!GlobalConfig.importJson(json)) {
                    ToastUtil.show(this, "导入失败：文件不是有效的全局配置");
                    return;
                }
                broadcastRestartAll();
                ToastUtil.show(this, "导入成功，旧配置已备份");
                recreate();
            } catch (Throwable t) {
                Log.printStackTrace(t);
                ToastUtil.show(this, "导入失败");
            }
            return;
        }
        if (TextUtils.isEmpty(userId)) {
            ToastUtil.show(this, "导入失败：当前没有账号配置");
            return;
        }
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            if (in == null) {
                ToastUtil.show(this, "导入失败：无法读取文件");
                return;
            }
            cancelPendingSave();
            if (!ConfigV2.importConfig(userId, in)) {
                ToastUtil.show(this, "导入失败：文件不是有效的账号配置");
                return;
            }
            broadcastRestart();
            ToastUtil.show(this, "导入成功，旧配置已备份");
            recreate();
        } catch (Throwable t) {
            Log.printStackTrace(t);
            ToastUtil.show(this, "导入失败");
        }
    }

    private void confirmDeleteConfig() {
        if (!ready) {
            ToastUtil.show(this, "正在加载配置，请稍候");
            return;
        }
        String message = globalEdit
                ? "将先备份 global_config.json，再清空全局配置。\n账号的跟随/独立关系、统计、日志、好友数据不动。"
                : "将先备份当前 config_v2.json，再把当前账号配置恢复为默认值。\n统计、日志、好友数据不动。";
        new AlertDialog.Builder(this)
                .setTitle("删除配置")
                .setMessage(message)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.ok, (dialog, which) -> performDeleteConfig())
                .show();
    }

    private void performDeleteConfig() {
        cancelPendingSave();
        if (globalEdit) {
            if (!GlobalConfig.clearWithBackup()) {
                ToastUtil.show(this, "删除失败");
                return;
            }
            GlobalConfig.readFresh();
            broadcastRestartAll();
            ToastUtil.show(this, "全局配置已清空，旧配置已备份");
            recreate();
            return;
        }
        if (TextUtils.isEmpty(userId)) {
            ToastUtil.show(this, "删除失败：当前没有账号配置");
            return;
        }
        if (!ConfigV2.resetToDefaults(userId)) {
            ToastUtil.show(this, "删除失败");
            return;
        }
        broadcastRestart();
        ToastUtil.show(this, "配置已恢复为默认，旧配置已备份");
        recreate();
    }

    private void cancelPendingSave() {
        try {
            saveHandler.removeCallbacks(saveTask);
        } catch (Throwable ignored) {
        }
        dirty = false;
        dirtyGlobalKeys.clear();
    }

    /**
     * 切换页面层级：先记住旧屏滚动位置；进入下一级页面一律从顶部开始，只有返回上一级才恢复离开时的位置。
     * 同一层级内重绘不经过这里，保持原有行为。
     */
    private void switchLevel(int newLevel) {
        if (newLevel == level) {
            return;
        }
        scrollRestoreGen++;
        boolean back = newLevel < level;
        if (scroll != null) {
            levelScrollY.put(level, scroll.getScrollY());
        }
        level = newLevel;
        if (scroll != null) {
            Integer saved = back ? levelScrollY.get(newLevel) : null;
            final int y = saved == null ? 0 : saved;
            scroll.post(() -> scroll.scrollTo(0, y));
        }
    }

    @Override
    public void onBackPressed() {
        switch (level) {
            case LEVEL_FIELDS:
                renderModels();
                return;
            case LEVEL_SELECT:
                // 选人页没有“必须点完成”才能保存：返回也提交当前勾选/数量
                applySelect();
                return;
            case LEVEL_TEXT:
                // 文本编辑只有点“保存”才落值；返回只撤覆盖层，详情页原样保留
                saveIfDirty();
                closeOverlayToFields(textField);
                return;
            case LEVEL_ACCOUNTS:
                saveIfDirty();
                closeOverlayToFields(accField);
                return;
            case LEVEL_RUNPICK:
                saveIfDirty();
                renderFields();
                return;
            default:
                break;
        }
        super.onBackPressed();
    }

    @Override
    protected void onPause() {
        super.onPause();
        saveIfDirty();
    }

    @Override
    protected void onStop() {
        super.onStop();
        saveIfDirty();
    }

    private final android.os.Handler saveHandler =
            new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable saveTask = this::saveIfDirty;

    /** 改完 800 毫秒自动落盘，防止用户直接杀进程丢值 */
    private void scheduleSave() {
        saveHandler.removeCallbacks(saveTask);
        saveHandler.postDelayed(saveTask, 800);
    }

    private void markFieldDirty(ModelField<?> field) {
        dirty = true;
        if (globalEdit && curModel != null && field != null) {
            dirtyGlobalKeys.add(GlobalConfig.key(curModel.getCode(), field.getCode()));
        }
        scheduleSave();
    }

    private void saveIfDirty() {
        if (!ready || !dirty) {
            return;
        }
        if (globalEdit) {
            saveGlobal();
            return;
        }
        try {
            if (ConfigV2.isModify(userId) && ConfigV2.save(userId, false)) {
                dirty = false;
                broadcastRestart();
            }
        } catch (Throwable t) {
            Log.printStackTrace(t);
        }
    }

    /** 全局配置：写 global_config.json，再下发到所有跟随的账号 */
    private void saveGlobal() {
        if (dirtyGlobalKeys.isEmpty()) {
            dirty = false;
            return;
        }
        final Map<String, List<String>> changedByModel = new LinkedHashMap<>();
        try {
            for (String key : dirtyGlobalKeys) {
                int idx = key.indexOf('|');
                if (idx <= 0) {
                    continue;
                }
                String modelCode = key.substring(0, idx);
                String fieldCode = key.substring(idx + 1);
                ModelConfig mc = ModelTask.getModelConfigMap().get(modelCode);
                if (mc == null) {
                    continue;
                }
                ModelField<?> field = mc.getFields().get(fieldCode);
                if (field == null) {
                    continue;
                }
                GlobalConfig.put(modelCode, fieldCode, field.getConfigValue());
                List<String> list = changedByModel.get(modelCode);
                if (list == null) {
                    list = new ArrayList<>();
                    changedByModel.put(modelCode, list);
                }
                list.add(fieldCode);
            }
            dirtyGlobalKeys.clear();
            dirty = false;
        } catch (Throwable t) {
            Log.printStackTrace(t);
            return;
        }
        final String currentUid = UserIdMap.getCurrentUid();
        ConfigV2.applyGlobalConfig(currentUid);
        new Thread(() -> {
            for (Map.Entry<String, List<String>> entry : changedByModel.entrySet()) {
                try {
                    // 只写各账号的 config_v2 文件，不加载进当前进程的 ModelFields，
                    // 避免后台同步把全局页/当前账号页的字段串成最后一个账号的值。
                    for (String line : GlobalConfig.applyGlobalToAllAccounts(
                            entry.getKey(), entry.getValue())) {
                        Log.system(line);
                    }
                } catch (Throwable t) {
                    Log.printStackTrace(t);
                }
            }
        }, "Sesame-ApplyGlobal").start();
    }

    private void broadcastRestart() {
        if (TextUtils.isEmpty(userId)) {
            return;
        }
        try {
            Intent intent = new Intent("com.eg.android.AlipayGphone.sesame.restart");
            intent.putExtra("userId", userId);
            sendBroadcast(intent);
        } catch (Throwable t) {
            Log.printStackTrace(t);
        }
    }

    private void broadcastRestartAll() {
        try {
            sendBroadcast(new Intent("com.eg.android.AlipayGphone.sesame.restart"));
        } catch (Throwable t) {
            Log.printStackTrace(t);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        applyFriendScope();
        // 返回设置页时重新读取账号好友，避免页面打开期间好友发生变化后继续用旧缓存。
        accountFriendIds = null;
        accountFriendIdsUid = null;
    }

    private void applyFriendScope() {
        AccountFriendOverride.activateForOwner(friendScopeOwner, globalEdit, userId);
    }

    private Set<String> accountFriendIds() {
        if (globalEdit || userId == null) {
            return Collections.emptySet();
        }
        if (accountFriendIds == null || !userId.equals(accountFriendIdsUid)) {
            accountFriendIds = FriendFieldFilter.friendIdsForAccount(userId);
            accountFriendIdsUid = userId;
        }
        return accountFriendIds;
    }

    /** 账号页好友字段的“已设置”数量按本账号实际好友过滤；全局页保持并集原值。 */
    private int displayedCount(ModelField<?> field) {
        if (!globalEdit && field != null && FriendFieldFilter.isFriendField(field.getCode())) {
            return FriendFieldFilter.countEffective(field.getValue(), accountFriendIds());
        }
        if (!globalEdit && field != null && "vitality_SecKillList".equals(field.getCode())) {
            try {
                Set<String> own = ownSecKillSkuIds();
                Object val = field.getValue();
                int n = 0;
                if (val instanceof Set) {
                    for (Object id : (Set<?>) val) {
                        if (id != null && own.contains(String.valueOf(id))) {
                            n++;
                        }
                    }
                }
                return n;
            } catch (Throwable ignored) {
            }
        }
        return countSelected(field);
    }

    /** 本账号（当前查看账号）活力值商品清单里的商品编号。 */
    private Set<String> ownSecKillSkuIds() {
        try {
            return new java.util.HashSet<>(VitalityBenefitIdMap.getMap().keySet());
        } catch (Throwable t) {
            return new java.util.HashSet<>();
        }
    }

    @Override
    protected void onDestroy() {
        AccountFriendOverride.clearIfOwner(friendScopeOwner);
        AccountOrnamentsOverride.disable();
        super.onDestroy();
    }
}
