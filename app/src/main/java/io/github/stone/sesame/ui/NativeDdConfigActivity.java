package io.github.stone.sesame.ui;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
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
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

import io.github.stone.sesame.R;
import io.github.stone.sesame.data.AccountSwitchConfig;
import io.github.stone.sesame.data.ModelField;
import io.github.stone.sesame.data.modelFieldExt.SelectAndCountModelField;
import io.github.stone.sesame.entity.CooperateUser;
import io.github.stone.sesame.dingtalk.DdAccount;
import io.github.stone.sesame.dingtalk.DdAccountSwitchConfig;
import io.github.stone.sesame.dingtalk.DdConfig;
import io.github.stone.sesame.dingtalk.DdConfigBackup;
import io.github.stone.sesame.dingtalk.DdEmotionJournal;
import io.github.stone.sesame.dingtalk.DdEnergyLogSync;
import io.github.stone.sesame.dingtalk.DdVerifyStats;
import io.github.stone.sesame.dingtalk.DdConfigV2;
import io.github.stone.sesame.dingtalk.DdGlobalConfig;
import io.github.stone.sesame.dingtalk.DdGroupBlocks;
import io.github.stone.sesame.dingtalk.DdGroupFieldFilter;
import io.github.stone.sesame.dingtalk.DdGroupCache;
import io.github.stone.sesame.dingtalk.DdGroupConfigPruner;
import io.github.stone.sesame.dingtalk.DdHostEntry;
import io.github.stone.sesame.dingtalk.DdRuntime;
import io.github.stone.sesame.dingtalk.DdWater;
import io.github.stone.sesame.ui.nativeui.UiKit;
import io.github.stone.sesame.ui.StringDialog;
import io.github.stone.sesame.util.ToastUtil;

/**
 * 钉钉 ST 原生配置页：模块列表 → 字段页。
 * 当前先接入账号级标量模块（基础/提醒）；群配置块、公共设置和贴情随后补。
 */
public class NativeDdConfigActivity extends BaseActivity {

    public static final String EXTRA_GLOBAL = "ddGlobal";
    public static final String EXTRA_ACCOUNT_ID = "ddAccountId";
    public static final String EXTRA_ACCOUNT_NAME = "ddAccountName";

    private android.content.res.Resources ddScaledResources;

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(newBase);
        try {
            Context base = getBaseContext();
            android.content.res.Configuration cfg =
                    new android.content.res.Configuration(base.getResources().getConfiguration());
            float baseFont = cfg.fontScale > 0f ? cfg.fontScale : 1f;
            // 只放大 DD 配置页和它弹出的选择弹窗；支付宝侧使用自己的页面字号，不受影响。
            cfg.fontScale = Math.min(1.45f, baseFont + 0.12f);
            ddScaledResources = base.createConfigurationContext(cfg).getResources();
        } catch (Throwable ignored) {
            ddScaledResources = null;
        }
    }

    @Override
    public android.content.res.Resources getResources() {
        if (ddScaledResources != null) {
            return ddScaledResources;
        }
        return super.getResources();
    }

    private static final int LEVEL_MODULES = 0;
    private static final int LEVEL_FIELDS = 1;
    private static final int LEVEL_MEMBERS = 2;
    private static final int LEVEL_WATER_GROUP = 3;
    private static final String ACTION_ALIPAY_ENERGY_DYNAMIC =
            "com.eg.android.AlipayGphone.sesame.energyDynamic";
    private static final String ACTION_ENERGY_DYNAMIC_RESULT =
            "io.github.stone.sesame.energyDynamic";
    private static final String ALIPAY_PACKAGE = "com.eg.android.AlipayGphone";

    private static final String MODULE_BASIC = "basic";
    private static final String MODULE_REMIND = "remind";
    private static final String MODULE_WATER = "water";
    private static final String MODULE_BLIND = "blind";
    private static final String MODULE_EMOTION = "emotion";
    private static final String MODULE_BE = "be";
    private static final String MODULE_TA = "ta";
    private static final String MODULE_VERIFY = "verify";
    private static final String MODULE_PUBLIC = "public";
    private static final int MENU_GROUP_SOURCE = 0xD001;

    /**
     * v21174 P5-2：基础（全局唯一一份）= 原基础字段 + 原公共设置，分 6 个可折叠分组。
     * 抓包、运行日志两个开关已搬去日志中心，不在此显示；
     * 原公共设置的「切号」「账号与保活」由独立渲染方法负责。
     */
    private static final String[] BASIC_GROUP_RUN = {
            DdConfigV2.F_ENABLED,
            DdConfigV2.F_INTERVAL,
            DdConfigV2.F_EXEC_AT_TIMES,
            DdConfigV2.F_GROUP_INTERVAL,
            DdConfigV2.F_RETRY
    };
    private static final String[] BASIC_GROUP_EMOTION = {
            DdConfigV2.F_PER_USER_LIMIT,
            DdConfigV2.F_DAILY_MSG_LIMIT,
            DdConfigV2.F_DAILY_USER_LIMIT,
            DdConfigV2.F_EMOTION_ANY_DAY,
            DdConfigV2.F_EMOTION_PER_MINUTE,
            DdConfigV2.F_EMOTION_GAP_MS,
            DdConfigV2.F_EMOTION_CONFIRM_MS,
            DdConfigV2.F_RECONCILE_GAP,
            DdConfigV2.F_MAX_SCAN,
            DdConfigV2.F_HISTORY_TIMEOUT
    };
    private static final String[] BASIC_GROUP_WATER = {
            DdConfigV2.F_WATER_RANK_REFRESH,
            DdConfigV2.F_WATER_CONTINUE_OVER200
    };
    private static final String[] BASIC_GROUP_KEEP = {
            DdConfigV2.F_MESSAGE_KEEP_DAYS,
            DdConfigV2.F_LOG_KEEP_DAYS
    };

    private static final String[] REMIND_FIELDS = DdConfigV2.REMIND_FIELD_CODES;

    private static final String[] WATER_FIELDS = {
            DdConfigV2.F_WATERING_ENABLED
    };

    private LinearLayout content;
    private boolean globalEdit;
    private String accountId;
    private String accountName;
    private int level = LEVEL_MODULES;
    private ScrollView scrollView;
    /** 各屏各自的滚动位置：换屏时保存旧屏、恢复目标屏，避免多屏共用一个滚动条导致位置串台。 */
    private final java.util.Map<Integer, Integer> levelScrollY = new java.util.HashMap<>();
    private String currentModule;
    private DdConfigV2 config;
    private DdConfigV2 groupConfig;
    private String currentGroupBlock;
    private String blindFilter = "";
    private LinearLayout blindListContainer;
    private String dailyFilter = "";
    private LinearLayout dailyListContainer;
    private String emotionFilter = "";
    private LinearLayout emotionListContainer;
    private LinearLayout emotionMemberListContainer;
    private String currentEmotionCid;
    private String currentEmotionName;
    private String beFilter = "";
    private LinearLayout beListContainer;
    private LinearLayout beMemberListContainer;
    private String currentBeCid;
    private String currentBeName;
    private LinearLayout waterMemberListContainer;
    private String currentWaterCid;
    private String currentWaterName;
    private boolean waterRankTotal;
    private TextView waterRankStatus;
    private LinearLayout waterRankContainer;
    private String taFilter = "";
    private LinearLayout taListContainer;
    private LinearLayout taMemberListContainer;
    private String currentTaCid;
    private String currentTaName;
    private BroadcastReceiver membersReceiver;
    private BroadcastReceiver energyReceiver;
    private boolean energySyncPending;
    private TextView energySyncStatus;
    private String verifyAlipayUid = "";
    private TextView verifyStatsView;
    private LinearLayout verifyGroupListContainer;
    private final android.os.Handler energySyncHandler =
            new android.os.Handler(android.os.Looper.getMainLooper());
    private Runnable energySyncTimeout;
    private final android.os.Handler groupSaveHandler =
            new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable groupSaveTask = this::saveAccountGroupsNow;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Intent intent = getIntent();
        globalEdit = intent.getBooleanExtra(EXTRA_GLOBAL, false);
        accountId = intent.getStringExtra(EXTRA_ACCOUNT_ID);
        accountName = intent.getStringExtra(EXTRA_ACCOUNT_NAME);
        setContentView(R.layout.activity_native_dd_config);
        bindBottomNav();
        content = findViewById(R.id.st_dd_config_content);
        scrollView = findViewById(R.id.st_dd_config_scroll);
        setBaseTitle("钉钉配置");
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        }
        loadConfig();
        registerMembersReceiver();
        registerEnergyReceiver();
        renderModules();
    }

    /** 与支付宝配置页复用同一套底部导航；本页停留在钉钉页签。 */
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
                // 钉钉页（index 3）就是当前页，点了直接回主界面
                if (page == 3) {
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
        android.widget.ImageView icon = findViewById(R.id.st_nav_dd_icon);
        if (icon != null) {
            icon.setColorFilter(selected, android.graphics.PorterDuff.Mode.SRC_IN);
        }
        android.widget.TextView label = findViewById(R.id.st_nav_dd_text);
        if (label != null) {
            label.setTextColor(selected);
        }
    }

    private void registerMembersReceiver() {
        if (membersReceiver != null) {
            return;
        }
        membersReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (intent == null) {
                    return;
                }
                if (DdHostEntry.ACTION_SWITCH_ACCOUNTS_UPDATED.equals(intent.getAction())) {
                    if (level == LEVEL_FIELDS && (MODULE_BASIC.equals(currentModule)
                            || MODULE_PUBLIC.equals(currentModule))) {
                        renderBasicSettings();
                    }
                    return;
                }
                if (DdHostEntry.ACTION_WATER_RANK_UPDATED.equals(intent.getAction())) {
                    if (level == LEVEL_WATER_GROUP && MODULE_WATER.equals(currentModule)) {
                        waterRankTotal = intent.getBooleanExtra(
                                DdHostEntry.EXTRA_RANK_TOTAL, waterRankTotal);
                        buildWaterRankList();
                    }
                    return;
                }
                if (DdHostEntry.ACTION_GROUPS_UPDATED.equals(intent.getAction())) {
                    if (level == LEVEL_MODULES) {
                        renderModules();
                    } else if (!TextUtils.isEmpty(currentModule)) {
                        renderFields(currentModule);
                    }
                    return;
                }
                if (DdHostEntry.ACTION_CLEAN_STALE_GROUPS_DONE.equals(intent.getAction())) {
                    int total = intent.getIntExtra(DdHostEntry.EXTRA_CLEAN_TOTAL, 0);
                    int removed = intent.getIntExtra(DdHostEntry.EXTRA_CLEAN_REMOVED, 0);
                    int skipped = intent.getIntExtra(DdHostEntry.EXTRA_CLEAN_SKIPPED, 0);
                    int failed = intent.getIntExtra(DdHostEntry.EXTRA_CLEAN_FAILED, 0);
                    ToastUtil.show(NativeDdConfigActivity.this, "失效群检测完成：检测 " + total + "，移除 " + removed
                            + "，正常/跳过 " + skipped + "，失败 " + failed);
                    return;
                }
                if (DdHostEntry.ACTION_PROBE_STALE_GROUPS_DONE.equals(intent.getAction())) {
                    ToastUtil.show(NativeDdConfigActivity.this,
                            "失效群诊断完成（未删任何群），结果见 钉钉→运行详情(运行) 搜“失效群诊断”");
                    return;
                }
                String cid = intent.getStringExtra(DdHostEntry.EXTRA_CID);
                if (level == LEVEL_WATER_GROUP && MODULE_WATER.equals(currentModule)
                        && currentWaterCid != null && currentWaterCid.equals(cid)) {
                    buildWaterMemberList();
                } else if (level == LEVEL_MEMBERS && MODULE_EMOTION.equals(currentModule)
                        && currentEmotionCid != null && currentEmotionCid.equals(cid)) {
                    buildEmotionMemberList();
                } else if (level == LEVEL_MEMBERS && MODULE_BE.equals(currentModule)
                        && currentBeCid != null && currentBeCid.equals(cid)) {
                    buildBeMemberList();
                }
            }
        };
        IntentFilter filter = new IntentFilter(DdHostEntry.ACTION_MEMBERS_UPDATED);
        filter.addAction(DdHostEntry.ACTION_SWITCH_ACCOUNTS_UPDATED);
        filter.addAction(DdHostEntry.ACTION_WATER_RANK_UPDATED);
        filter.addAction(DdHostEntry.ACTION_GROUPS_UPDATED);
        filter.addAction(DdHostEntry.ACTION_CLEAN_STALE_GROUPS_DONE);
        filter.addAction(DdHostEntry.ACTION_PROBE_STALE_GROUPS_DONE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(membersReceiver, filter, Context.RECEIVER_EXPORTED);
        } else {
            registerReceiver(membersReceiver, filter);
        }
    }

    private void unregisterMembersReceiver() {
        if (membersReceiver != null) {
            try {
                unregisterReceiver(membersReceiver);
            } catch (Throwable ignored) {
            }
            membersReceiver = null;
        }
    }

    private void registerEnergyReceiver() {
        if (energyReceiver != null) {
            return;
        }
        energyReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (intent != null && ACTION_ENERGY_DYNAMIC_RESULT.equals(intent.getAction())) {
                    handleEnergySyncResult(intent);
                }
            }
        };
        IntentFilter filter = new IntentFilter(ACTION_ENERGY_DYNAMIC_RESULT);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(energyReceiver, filter, Context.RECEIVER_EXPORTED);
        } else {
            registerReceiver(energyReceiver, filter);
        }
    }

    private void unregisterEnergyReceiver() {
        if (energyReceiver != null) {
            try {
                unregisterReceiver(energyReceiver);
            } catch (Throwable ignored) {
            }
            energyReceiver = null;
        }
        if (energySyncTimeout != null) {
            energySyncHandler.removeCallbacks(energySyncTimeout);
        }
    }

    private void loadConfig() {
        if (!globalEdit && !TextUtils.isEmpty(accountId)) {
            Map<String, String> live = DdGroupCache.loadGroupsForAccount(accountId);
            if (!live.isEmpty()) {
                DdGroupConfigPruner.pruneAccount(accountId, live.keySet());
            }
        }
        config = globalEdit ? DdConfigV2.load("") : DdConfigV2.load(accountId == null ? "" : accountId);
        showScopeSubtitle();
    }

    private void pruneAccountGroupsIfNeeded() {
        if (globalEdit || TextUtils.isEmpty(accountId)) {
            return;
        }
        Map<String, String> live = DdGroupCache.loadGroupsForAccount(accountId);
        if (live.isEmpty()) {
            return;
        }
        int removed = DdGroupConfigPruner.pruneAccount(accountId, live.keySet());
        if (removed > 0) {
            config = DdConfigV2.load(accountId);
            notifyDdHost();
        }
    }

    private void showScopeSubtitle() {
        if (globalEdit) {
            setBaseSubtitle("全局配置");
        } else {
            String label = TextUtils.isEmpty(accountName) ? accountId : accountName;
            setBaseSubtitle(label == null ? "钉钉账号" : label);
        }
    }

    private void renderModules() {
        saveAccountGroupsNow();
        switchLevel(LEVEL_MODULES);
        currentModule = null;
        content.removeAllViews();
        setBaseTitle("钉钉配置");
        showScopeSubtitle();

        TextView section = new TextView(this);
        section.setText("设置模块");
        section.setTextColor(UiKit.TEXT_SECONDARY);
        section.setTextSize(12);
        section.setPadding(UiKit.dp(this, 4), 0, 0, UiKit.dp(this, 6));
        content.addView(section);

        LinearLayout card = UiKit.card(this);
        // v21174 P5-2：基础只保留在全局配置（所有钉钉账号共用一份），账号页不再显示
        if (globalEdit) {
            card.addView(moduleRow("基础", "运行控制 / 切号 / 账号与保活 / 贴贴限制 / 浇水 / 保留",
                    MODULE_BASIC));
            card.addView(UiKit.divider(this));
        }
        card.addView(moduleRow("提醒", "群成员提醒 / 模板 / 时段 / 提醒发送",
                MODULE_REMIND));
        card.addView(UiKit.divider(this));
        card.addView(moduleRow("浇水", "公益林总开关 / 专列读取上限 / 单次加群上限",
                MODULE_WATER));
        card.addView(UiKit.divider(this));
        card.addView(moduleRow("盲贴", "按群勾选 / 时间范围 / 能量 / 正则",
                MODULE_BLIND));
        card.addView(UiKit.divider(this));
        card.addView(moduleRow("互贴", "按群进入成员列表 / 设置每人互贴能量",
                MODULE_EMOTION));
        card.addView(UiKit.divider(this));
        card.addView(moduleRow("应贴", "按群设置角色组 / 成员应贴与应收目标",
                MODULE_BE));
        card.addView(UiKit.divider(this));
        card.addView(moduleRow("核贴", "核贴判断偏离间隔(毫秒)",
                MODULE_VERIFY));
        if (!globalEdit) {
            card.addView(UiKit.divider(this));
            card.addView(moduleRow("贴情", "当天群成员贴出/收到统计与成员互贴明细",
                    MODULE_TA));
        }
        content.addView(card);

        LinearLayout refreshCard = UiKit.card(this);
        refreshCard.addView(UiKit.valueRow(this, "刷新钉钉群列表",
                "重新查询当前登录钉钉账号的群列表并更新缓存", "刷新 ›",
                this::requestGroupRefresh));
        refreshCard.addView(UiKit.divider(this));
        refreshCard.addView(UiKit.valueRow(this, "立即执行一轮",
                "总开关关闭时不会发送执行指令", "执行 ›",
                this::confirmManualRun));
        content.addView(refreshCard);

    }

    private void confirmManualRun() {
        if (config == null || !config.enabledValue()) {
            ToastUtil.show(this, "总开关未启用，未发送执行指令");
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("立即执行一轮")
                .setMessage("将让钉钉宿主立即执行一轮贴贴/浇水任务，可能发送群消息或执行群操作，是否继续？")
                .setPositiveButton("执行", (dialog, which) -> {
                    try {
                        Intent intent = new Intent(DdHostEntry.ACTION_RUN);
                        intent.setPackage(DdHostEntry.PACKAGE_NAME);
                        sendBroadcast(intent);
                        ToastUtil.show(this, "已提交立即执行");
                    } catch (Throwable t) {
                        ToastUtil.show(this, "执行请求发送失败");
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private int waterTargetCount(DdConfigV2 cfg) {
        if (cfg == null) {
            return 0;
        }
        Set<String> cids = new LinkedHashSet<>();
        if (cfg.getCooperateWaterList() != null) {
            for (Map.Entry<String, Integer> e : cfg.getCooperateWaterList().entrySet()) {
                if (e.getValue() != null && e.getValue() > 0) {
                    cids.add(e.getKey());
                }
            }
        }
        // 总水量上限只是日浇水的从属限制，只有总限的群不算实际浇水目标。
        if (cfg.getSpecialWaterList() != null) {
            for (Map.Entry<String, Integer> e : cfg.getSpecialWaterList().entrySet()) {
                if (e.getValue() != null && e.getValue() > 0) {
                    cids.add(e.getKey());
                }
            }
        }
        return cids.size();
    }

    private void confirmWaterOnlyRun() {
        if (config == null) {
            return;
        }
        int count = waterTargetCount(currentRunConfig());
        if (count <= 0) {
            ToastUtil.show(this, "当前没有配置浇水目标群");
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("只执行浇水")
                .setMessage("将只处理当前账号生效浇水配置中的 " + count
                        + " 个目标群，不扫描其它群，也不执行贴贴、提醒等其它模块。是否继续？")
                .setPositiveButton("执行", (d, w) -> sendScopedWaterRun(null))
                .setNegativeButton("取消", null)
                .show();
    }

    private void confirmWaterGroupRun() {
        if (TextUtils.isEmpty(currentWaterCid)) {
            return;
        }
        DdConfigV2 cfg = currentRunConfig();
        int daily = cfg == null ? 0 : valueOf(cfg.getCooperateWaterList(), currentWaterCid);
        int total = cfg == null ? 0 : valueOf(cfg.getCooperateWaterTotalLimitList(), currentWaterCid);
        int special = cfg == null ? 0 : valueOf(cfg.getSpecialWaterList(), currentWaterCid);
        if (daily <= 0 && total <= 0 && special <= 0) {
            ToastUtil.show(this, "该群没有配置浇水目标");
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("立即浇此群")
                .setMessage("将只处理群[" + currentWaterName + "]，不扫描其它群，也不执行贴贴、提醒等其它模块。是否继续？")
                .setPositiveButton("执行", (d, w) -> sendScopedWaterRun(currentWaterCid))
                .setNegativeButton("取消", null)
                .show();
    }

    /** 按钮执行的是当前登录钉钉号的生效配置，确认数量也按它显示。 */
    private DdConfigV2 currentRunConfig() {
        try {
            org.json.JSONObject account = DdAccount.load();
            String userId = account.optString("userId", "").trim();
            long uid = account.optLong("uid", 0L);
            String configKey = !userId.isEmpty() ? userId
                    : (uid > 0L ? String.valueOf(uid) : "");
            if (!configKey.isEmpty()) {
                return DdConfigV2.loadSnapshot(configKey);
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private void sendScopedWaterRun(String cid) {
        try {
            Intent intent = new Intent(DdHostEntry.ACTION_RUN_WATER);
            intent.setPackage(DdHostEntry.PACKAGE_NAME);
            if (!TextUtils.isEmpty(cid)) {
                intent.putExtra(DdHostEntry.EXTRA_CID, cid);
            }
            sendBroadcast(intent);
            ToastUtil.show(this, "已提交只执行浇水");
        } catch (Throwable t) {
            ToastUtil.show(this, "浇水执行请求发送失败");
        }
    }

    private void requestSwitchAccountsSync() {
        try {
            Intent intent = new Intent(DdHostEntry.ACTION_QUERY_SWITCH_ACCOUNTS);
            intent.setPackage(DdHostEntry.PACKAGE_NAME);
            sendBroadcast(intent);
            ToastUtil.show(this, "已请求同步钉钉账号列表");
        } catch (Throwable t) {
            ToastUtil.show(this, "同步请求发送失败");
        }
    }

    private void confirmCleanStaleGroups() {
        Map<String, String> groups = DdGroupCache.loadGroups();
        int count = groups == null ? 0 : groups.size();
        if (count <= 0) {
            ToastUtil.show(this, "当前登录钉钉账号暂无群列表缓存，请先到钉钉配置页刷新群列表");
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("失效群检测")
                .setMessage("将对当前登录钉钉账号的 " + count + " 个群逐个校验（不区分“我创建的/我加入的”）："
                        + "已退出或被踢的群交给钉钉从本地通讯录移除，正常群不动，不改群配置。\n"
                        + "仅对当前登录账号生效，每群约 1～2 秒。是否继续？\n"
                        + "只想核对判定结果、不删群：点「仅诊断」（只写诊断日志）。")
                .setPositiveButton("检测并清理", (d, w) -> sendCleanStaleGroupsRequest())
                .setNeutralButton("仅诊断", (d, w) -> sendProbeStaleGroupsRequest())
                .setNegativeButton("取消", null)
                .show();
    }

    private void sendCleanStaleGroupsRequest() {
        try {
            Intent intent = new Intent(DdHostEntry.ACTION_CLEAN_STALE_GROUPS);
            intent.setPackage(DdHostEntry.PACKAGE_NAME);
            sendBroadcast(intent);
            ToastUtil.show(this, "已提交，后台检测中（完成后在 执行结果(要情)/过程记录(记录) 查看）");
        } catch (Throwable t) {
            ToastUtil.show(this, "失效群检测请求发送失败");
        }
    }

    private void sendProbeStaleGroupsRequest() {
        try {
            Intent intent = new Intent(DdHostEntry.ACTION_PROBE_STALE_GROUPS);
            intent.setPackage(DdHostEntry.PACKAGE_NAME);
            sendBroadcast(intent);
            ToastUtil.show(this, "已提交只读诊断（不删群），结果在 钉钉→运行详情(运行) 搜“失效群诊断”");
        } catch (Throwable t) {
            ToastUtil.show(this, "失效群诊断请求发送失败");
        }
    }

    private void requestGroupRefresh() {
        try {
            Intent intent = new Intent(DdHostEntry.ACTION_QUERY_GROUPS);
            intent.setPackage(DdHostEntry.PACKAGE_NAME);
            sendBroadcast(intent);
            ToastUtil.show(this, "已请求刷新群列表");
        } catch (Throwable t) {
            ToastUtil.show(this, "刷新请求发送失败");
        }
    }

    private void requestGroupRefreshQuiet() {
        try {
            Intent intent = new Intent(DdHostEntry.ACTION_QUERY_GROUPS);
            intent.setPackage(DdHostEntry.PACKAGE_NAME);
            sendBroadcast(intent);
        } catch (Throwable ignored) {
        }
    }

    private View moduleRow(String title, String desc, final String module) {
        LinearLayout row = UiKit.row(this);
        row.addView(UiKit.titleBlock(this, title, desc),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView arrow = new TextView(this);
        arrow.setText("›");
        arrow.setTextSize(20);
        arrow.setTextColor(UiKit.TEXT_SECONDARY);
        row.addView(arrow);
        row.setOnClickListener(v -> renderFields(module));
        return row;
    }

    private void addModuleMasterSwitch(String code) {
        if (config == null) {
            return;
        }
        ModelField<?> field = config.get(code);
        if (field == null) {
            return;
        }
        LinearLayout card = UiKit.card(this);
        card.addView(buildFieldRow(field));
        content.addView(card);
    }

    /** 字段页内重绘（开关改值等）保持当前滚动位置，避免跳回顶部 */
    private void renderFieldsKeepingScroll(String module) {
        final int y = scrollView == null ? 0 : scrollView.getScrollY();
        renderFields(module);
        if (scrollView != null && y > 0) {
            scrollView.post(() -> scrollView.scrollTo(0, y));
        }
    }

    private void renderFields(String module) {
        saveAccountGroupsNow();
        pruneAccountGroupsIfNeeded();
        currentModule = module;
        switchLevel(LEVEL_FIELDS);
        if (MODULE_BASIC.equals(module) || MODULE_PUBLIC.equals(module)) {
            renderBasicSettings();
            return;
        }
        if (MODULE_VERIFY.equals(module)) {
            renderVerifySettings();
            return;
        }
        if (MODULE_BLIND.equals(module)) {
            renderBlindSettings();
            return;
        }
        if (MODULE_EMOTION.equals(module)) {
            renderEmotionSettings();
            return;
        }
        if (MODULE_BE.equals(module)) {
            renderBeSettings();
            return;
        }
        if (MODULE_TA.equals(module)) {
            renderTaSettings();
            return;
        }
        content.removeAllViews();
        String[] fields = MODULE_WATER.equals(module) ? WATER_FIELDS : REMIND_FIELDS;
        setBaseTitle(MODULE_WATER.equals(module) ? "浇水" : "提醒");
        showScopeSubtitle();

        LinearLayout card = UiKit.card(this);
        boolean first = true;
        for (String code : fields) {
            ModelField<?> field = config == null ? null : config.get(code);
            if (field == null) {
                continue;
            }
            if (!first) {
                card.addView(UiKit.divider(this));
            }
            first = false;
            card.addView(buildFieldRow(field));
        }
        content.addView(card);
        if (MODULE_REMIND.equals(module)) {
            addWaterRemindGroupRow();
            addDailyMessageSection();
        }
        if (MODULE_WATER.equals(module)) {
            addWaterGroupSection();
        }
    }

    private void addWaterGroupSection() {
        if (globalEdit) {
            ensureGlobalGroupConfig();
        }
        currentGroupBlock = DdGroupBlocks.WATER;
        DdConfigV2 groupConfig = currentGroupConfig();
        if (groupConfig == null) {
            return;
        }

        LinearLayout listCard = UiKit.card(this);
        listCard.addView(buildWaterCountRow("浇水 | 日浇水量列表",
                "每日目标可调整；执行时按服务端今日已浇补到目标",
                DdGroupBlocks.GF_WATER_DAILY, groupConfig.getCooperateWaterList()));
        listCard.addView(UiKit.divider(this));
        listCard.addView(buildWaterCountRow("浇水 | 总浇水量列表",
                "累计总水量上限，配合日浇水量生效（照 GR）",
                DdGroupBlocks.GF_WATER_TOTAL, groupConfig.getCooperateWaterTotalLimitList()));
        listCard.addView(UiKit.divider(this));
        listCard.addView(buildWaterCountRow("浇水 | 专列浇水",
                "专列群与累计目标；按置顶链接切车",
                DdGroupBlocks.GF_WATER_SPECIAL, groupConfig.getSpecialWaterList()));
        content.addView(listCard);

        LinearLayout specialCard = UiKit.card(this);
        specialCard.addView(buildFieldRow(config.get(DdConfigV2.F_SPECIAL_MAX_DEPTH)));
        specialCard.addView(UiKit.divider(this));
        specialCard.addView(buildFieldRow(config.get(DdConfigV2.F_SPECIAL_MAX_JOIN)));
        content.addView(specialCard);

        LinearLayout waterDetailCard = UiKit.card(this);
        waterDetailCard.addView(UiKit.valueRow(this, "查询浇水情况",
                "选择群查看浇水日榜/总榜与成员计划", "进入 ›",
                () -> showWaterGroupPicker("查询浇水情况")));
        waterDetailCard.addView(UiKit.divider(this));
        waterDetailCard.addView(UiKit.valueRow(this, "设置计划浇水情况",
                "按成员设置每日计划浇水克数", "进入 ›",
                () -> showWaterGroupPicker("设置计划浇水情况")));
        content.addView(waterDetailCard);

        LinearLayout runCard = UiKit.card(this);
        runCard.addView(UiKit.valueRow(this, "只执行浇水",
                "仅处理当前账号生效配置中的浇水目标群，不扫描其它群和其它模块", "执行 ›",
                this::confirmWaterOnlyRun));
        runCard.addView(UiKit.divider(this));
        runCard.addView(UiKit.valueRow(this, "浇水 | 失效群检测",
                "逐个校验当前登录钉钉账号的全部群，失效的交给钉钉移除；仅对当前登录账号生效", "执行 ›",
                this::confirmCleanStaleGroups));
        content.addView(runCard);
        addManualGroupTool("群消息免打扰", DdConfigV2.F_MUTE_TOOL_ENABLED,
                DdConfigV2.F_MUTE_GROUPS, false);
        addManualGroupTool("批量退群", DdConfigV2.F_QUIT_TOOL_ENABLED,
                DdConfigV2.F_QUIT_GROUPS, true);
    }

    private View buildWaterCountRow(final String title, final String desc,
                                    final String fieldKey, final Map<String, Integer> map) {
        final boolean editable = globalEdit || !groupFieldInheriting(fieldKey);
        final Map<String, String> candidates = new LinkedHashMap<>(mergedGroups());
        int visibleCount = 0;
        if (map != null) {
            for (Map.Entry<String, Integer> entry : map.entrySet()) {
                if (entry.getValue() != null && entry.getValue() > 0
                        && candidates.containsKey(entry.getKey())) {
                    visibleCount++;
                }
            }
        }
        View row = UiKit.valueRow(this, title, desc,
                "已设置数：" + visibleCount
                        + (editable ? "  进入 ›" : ""),
                editable ? () -> {
                    Map<String, Integer> initial = new LinkedHashMap<>();
                    if (map != null) {
                        for (Map.Entry<String, Integer> entry : map.entrySet()) {
                            if ((globalEdit || candidates.containsKey(entry.getKey()))
                                    && entry.getValue() != null && entry.getValue() > 0) {
                                initial.put(entry.getKey(), entry.getValue());
                            }
                        }
                    }
                    DdGroupPickerDialog.show(this, title,
                            candidates, initial, true,
                            chosen -> {
                                if (map != null) {
                                    map.clear();
                                    for (Map.Entry<String, Integer> entry : chosen.entrySet()) {
                                        if (entry.getValue() != null && entry.getValue() > 0) {
                                            map.put(entry.getKey(), entry.getValue());
                                        }
                                    }
                                }
                                scheduleAccountGroupSave();
                                renderFields(MODULE_WATER);
                            });
                } : null);
        if (row instanceof LinearLayout) {
            attachGroupFieldScopeTag((LinearLayout) row, fieldKey);
        }
        return row;
    }

    private void showWaterGroupPicker(String title) {
        Map<String, String> groups = mergedGroups();
        if (groups.isEmpty()) {
            ToastUtil.show(this, "暂无群数据，请先刷新群列表");
            return;
        }
        List<Map.Entry<String, String>> entries = new ArrayList<>(groups.entrySet());
        java.util.Collections.sort(entries, (a, b) -> {
            String na = TextUtils.isEmpty(a.getValue()) ? a.getKey() : a.getValue();
            String nb = TextUtils.isEmpty(b.getValue()) ? b.getKey() : b.getValue();
            int cmp = new CooperateUser(a.getKey(), na)
                    .compareTo(new CooperateUser(b.getKey(), nb));
            return cmp != 0 ? cmp : a.getKey().compareTo(b.getKey());
        });
        final String[] labels = new String[entries.size()];
        final String[] cids = new String[entries.size()];
        final String[] names = new String[entries.size()];
        for (int i = 0; i < entries.size(); i++) {
            cids[i] = entries.get(i).getKey();
            names[i] = TextUtils.isEmpty(entries.get(i).getValue())
                    ? cids[i] : entries.get(i).getValue();
            labels[i] = names[i];
        }
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setItems(labels, (dialog, which) -> openWaterGroup(cids[which], names[which]))
                .setNegativeButton("取消", null)
                .show();
    }

    private void addManualGroupTool(final String title, final String switchCode,
                                    final String groupsCode, final boolean quit) {
        final boolean global = globalEdit;
        final boolean current = !globalEdit && isCurrentAccountConfig();
        ModelField<?> switchField = config == null ? null : config.get(switchCode);
        ModelField<?> groupsField = config == null ? null : config.get(groupsCode);
        if (switchField == null || groupsField == null) {
            return;
        }
        boolean switchOn = Boolean.TRUE.equals(switchField.getValue());
        final List<String> chosen = effectiveGroupCids(groupsCode);
        LinearLayout card = UiKit.card(this);
        boolean hasGlobalSwitch = global || DdGlobalConfig.get(switchCode) != null;
        boolean switchInheriting = !global && hasGlobalSwitch
                && DdGlobalConfig.isInherit(accountId, switchCode);
        boolean switchLocked = !global && switchInheriting;
        View switchRow = UiKit.switchRow(this, switchField.getName(),
                global ? "全局总开关；账号可跟随或独立"
                        : (switchLocked ? "当前跟随全局；点“跟随”标签可改为独立"
                        : "手动工具总开关；关闭后不能执行"),
                switchOn, !switchLocked, checked -> {
                    switchField.setConfigValue(String.valueOf(checked));
                    onFieldChanged(switchField);
                    renderFields(MODULE_WATER);
                });
        if (switchRow instanceof LinearLayout) {
            if (switchLocked) {
                applyLockedAppearance(switchRow);
            }
            if (!global && hasGlobalSwitch) {
                boolean independent = !switchInheriting;
                TextView tag = inlineTag(independent ? "独立" : "跟随",
                        independent ? 0xFFA86400 : 0xFF1A9E5C,
                        independent ? 0xFFFFF8E6 : 0xFFEEF9F2);
                tag.setOnClickListener(v -> toggleInherit(switchField));
                attachTagAtRowEnd((LinearLayout) switchRow, tag);
            }
        }
        card.addView(switchRow);
        card.addView(UiKit.divider(this));

        // v21139: 免打扰/退群 的「选择群」不再是强独：
        // 全局页从「群筛选」结果里选（存全局原值）；账号页跟随全局时只显示本账号也在的群。
        final boolean groupsFollowing = !global
                && DdGlobalConfig.isInherit(accountId, groupsCode);
        String groupsDesc;
        String groupsValue;
        Runnable groupsClick;
        if (global) {
            groupsDesc = "候选来自全局「群筛选」结果；各账号跟随全局时只处理自己也在的群";
            groupsValue = "已选 " + chosen.size() + " 群  选择 ›";
            groupsClick = () -> openGlobalManualGroupSelector(title, groupsCode);
        } else if (groupsFollowing) {
            groupsDesc = "当前跟随全局：只显示本账号也在的群；点“跟随”标签可改为独立";
            groupsValue = "跟随全局 · 本账号 " + chosen.size() + " 群";
            groupsClick = null;
        } else {
            groupsDesc = "从该账号的群快照中选择；选群不会执行";
            groupsValue = "已选 " + chosen.size() + " 群  选择 ›";
            groupsClick = () -> openManualGroupSelector(title, groupsCode);
        }
        View groupRow = UiKit.valueRow(this, groupsField.getName(), groupsDesc,
                groupsValue, groupsClick);
        if (groupRow instanceof LinearLayout && !global) {
            if (groupsFollowing) {
                applyLockedAppearance(groupRow);
            }
            boolean independent = !groupsFollowing;
            TextView tag = inlineTag(independent ? "独立" : "跟随",
                    independent ? 0xFFA86400 : 0xFF1A9E5C,
                    independent ? 0xFFFFF8E6 : 0xFFEEF9F2);
            tag.setOnClickListener(v -> toggleGroupFieldInherit(groupsCode));
            attachTagAtRowEnd((LinearLayout) groupRow, tag);
        }
        card.addView(groupRow);
        card.addView(UiKit.divider(this));
        if (current) {
            card.addView(UiKit.valueRow(this,
                    quit ? "执行批量退群" : "执行群消息免打扰",
                    "只对已选群执行一次；不随浇水、轮次、定时或启动自动执行",
                    (switchOn && !chosen.isEmpty()) ? "执行 ›" : "需先启用并选择群",
                    () -> confirmManualGroupTool(title, switchCode, groupsCode, quit)));
        } else if (!global) {
            card.addView(UiKit.valueRow(this,
                    quit ? "执行批量退群" : "执行群消息免打扰",
                    "设置可随时修改；执行需要切换到该账号登录",
                    "切换登录后执行", null));
        } else {
            TextView hint = new TextView(this);
            hint.setText("全局只保存名单；退群/免打扰仍在当前登录账号的配置页执行一次");
            hint.setTextColor(UiKit.TEXT_SECONDARY);
            hint.setTextSize(12f);
            hint.setPadding(UiKit.dp(this, 16), UiKit.dp(this, 6),
                    UiKit.dp(this, 16), UiKit.dp(this, 6));
            card.addView(hint);
        }
        content.addView(card);
    }

    /** 账号页展示用：跟随全局的群类字段只保留本账号群快照里存在的群（交集，对齐支付宝 FriendFieldFilter）。 */
    private List<String> effectiveGroupCids(String groupsCode) {
        List<String> raw = selectedGroupCids(groupsCode);
        if (globalEdit || TextUtils.isEmpty(accountId)) {
            return raw;
        }
        Map<String, String> own = new LinkedHashMap<>(
                DdGroupCache.loadGroupsForAccount(accountId));
        if (own.isEmpty()) {
            return raw;
        }
        return DdGroupFieldFilter.filterList(groupsCode, raw, own.keySet());
    }

    /** 全局页：从「群筛选」结果里选择要下发给跟随账号的群（存全局原值，不筛）。 */
    private void openGlobalManualGroupSelector(final String title, final String groupsCode) {
        if (!globalEdit) {
            return;
        }
        Map<String, String> groups = new LinkedHashMap<>(globalGroupCandidates());
        if (groups.isEmpty()) {
            ToastUtil.show(this, "暂无群候选：请先在右上角「群筛选」选好账号并刷新群列表");
            return;
        }
        Map<String, Integer> initial = new LinkedHashMap<>();
        for (String cid : selectedGroupCids(groupsCode)) {
            initial.put(cid, 0);
        }
        DdGroupPickerDialog.show(this, title + " | 选择群（全局）", groups, initial, false,
                chosen -> {
                    ModelField<?> field = config == null ? null : config.get(groupsCode);
                    if (field != null) {
                        field.setConfigValue(TextUtils.join(",", chosen.keySet()));
                        onFieldChanged(field);
                    }
                    renderFields(MODULE_WATER);
                });
    }


    private List<String> selectedGroupCids(String groupsCode) {
        List<String> result = new ArrayList<>();
        ModelField<?> field = config == null ? null : config.get(groupsCode);
        Object value = field == null ? null : field.getValue();
        if (value instanceof List) {
            for (Object item : (List<?>) value) {
                if (item != null) {
                    result.add(String.valueOf(item));
                }
            }
        }
        return result;
    }

    private void openManualGroupSelector(final String title, final String groupsCode) {
        if (globalEdit || TextUtils.isEmpty(accountId)) {
            return;
        }
        Map<String, String> groups = new LinkedHashMap<>(
                DdGroupCache.loadGroupsForAccount(accountId));
        if (groups.isEmpty()) {
            ToastUtil.show(this, "该账号暂无群缓存，请登录该账号刷新群列表");
            return;
        }
        Map<String, Integer> initial = new LinkedHashMap<>();
        for (String cid : effectiveGroupCids(groupsCode)) {
            initial.put(cid, 0);
        }
        DdGroupPickerDialog.show(this, title + " | 选择群", groups, initial, false,
                chosen -> {
                    ModelField<?> field = config == null ? null : config.get(groupsCode);
                    if (field != null) {
                        field.setConfigValue(TextUtils.join(",", chosen.keySet()));
                        onFieldChanged(field);
                    }
                    renderFields(MODULE_WATER);
                });
    }

    private void confirmManualGroupTool(final String title, final String switchCode,
                                        final String groupsCode, final boolean quit) {
        if (globalEdit || !isCurrentAccountConfig()) {
            ToastUtil.show(this, "仅当前登录账号可执行");
            return;
        }
        ModelField<?> switchField = config == null ? null : config.get(switchCode);
        if (switchField == null || !Boolean.TRUE.equals(switchField.getValue())) {
            ToastUtil.show(this, "请先开启“" + title + "”");
            return;
        }
        final Map<String, String> currentGroups = DdGroupCache.loadGroups();
        final ArrayList<String> valid = new ArrayList<>();
        for (String cid : selectedGroupCids(groupsCode)) {
            if (currentGroups.containsKey(cid)) {
                valid.add(cid);
            }
        }
        if (valid.isEmpty()) {
            ToastUtil.show(this, "当前账号没有已选的可用群");
            return;
        }
        String action = quit ? "退出这些群" : "设置消息免打扰";
        new AlertDialog.Builder(this)
                .setTitle(quit ? "确认批量退群" : "确认设置免打扰")
                .setMessage("将只对当前登录账号的 " + valid.size()
                        + " 个已选群执行：" + action
                        + "。本次只执行一次，不会自动重复。是否继续？")
                .setPositiveButton("执行", (dialog, which) -> {
                    try {
                        Intent intent = new Intent(quit
                                ? DdHostEntry.ACTION_QUIT_GROUPS
                                : DdHostEntry.ACTION_MUTE_GROUPS);
                        intent.setPackage(DdHostEntry.PACKAGE_NAME);
                        intent.putStringArrayListExtra(DdHostEntry.EXTRA_CIDS, valid);
                        sendBroadcast(intent);
                        ToastUtil.show(this, "已提交 " + valid.size() + " 个群的手动任务");
                    } catch (Throwable t) {
                        ToastUtil.show(this, "请求发送失败");
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }



    private int valueOf(Map<String, Integer> map, String cid) {
        if (map == null || cid == null) {
            return 0;
        }
        Integer value = map.get(cid);
        return value == null ? 0 : value;
    }

    private void openWaterGroup(String cid, String name) {
        currentWaterCid = cid;
        currentWaterName = name;
        waterRankTotal = false;
        renderWaterGroup();
    }

    private void renderWaterGroup() {
        switchLevel(LEVEL_WATER_GROUP);
        content.removeAllViews();
        setBaseTitle("浇水");
        showScopeSubtitle();

        TextView head = new TextView(this);
        head.setText(currentWaterName == null ? "" : currentWaterName);
        head.setTextColor(UiKit.TEXT_PRIMARY);
        head.setTextSize(16);
        head.setTypeface(null, android.graphics.Typeface.BOLD);
        head.setPadding(0, 0, 0, UiKit.dp(this, 4));
        content.addView(head);

        DdConfigV2 groupConfig = currentGroupConfig();
        LinearLayout waterCard = UiKit.card(this);
        waterCard.addView(UiKit.inputRow(this, "日浇水量", "每日该群浇水目标(克)",
                valueText(groupConfig == null ? null : groupConfig.getCooperateWaterList()),
                "0", true, !groupFieldInheriting(DdGroupBlocks.GF_WATER_DAILY),
                text -> setWaterMapValue(0, text)));
        waterCard.addView(UiKit.divider(this));
        waterCard.addView(UiKit.inputRow(this, "总水量上限", "累计总水量上限(克)",
                valueText(groupConfig == null ? null
                        : groupConfig.getCooperateWaterTotalLimitList()),
                "0", true, !groupFieldInheriting(DdGroupBlocks.GF_WATER_TOTAL),
                text -> setWaterMapValue(1, text)));
        waterCard.addView(UiKit.divider(this));
        waterCard.addView(UiKit.inputRow(this, "专列浇水", "专列累计总水量目标(克)",
                valueText(groupConfig == null ? null : groupConfig.getSpecialWaterList()),
                "0", true, !groupFieldInheriting(DdGroupBlocks.GF_WATER_SPECIAL),
                text -> setWaterMapValue(2, text)));
        content.addView(waterCard);
        LinearLayout runCard = UiKit.card(this);
        runCard.addView(UiKit.valueRow(this, "立即浇此群",
                "只处理这个群，不扫描其它群和其它模块", "执行 ›",
                this::confirmWaterGroupRun));
        content.addView(runCard);

        TextView rankHead = new TextView(this);
        rankHead.setText("浇水榜查询");
        rankHead.setTextColor(UiKit.TEXT_SECONDARY);
        rankHead.setTextSize(12);
        rankHead.setPadding(UiKit.dp(this, 4), UiKit.dp(this, 14),
                0, UiKit.dp(this, 4));
        content.addView(rankHead);

        LinearLayout rankCard = UiKit.card(this);
        rankCard.addView(UiKit.buttonRow(this, new String[]{"查询日榜", "查询总榜"},
                index -> requestWaterRank(index == 1)));
        waterRankStatus = new TextView(this);
        waterRankStatus.setTextColor(UiKit.TEXT_SECONDARY);
        waterRankStatus.setTextSize(12);
        waterRankStatus.setLineSpacing(0, 1.35f);
        waterRankStatus.setPadding(UiKit.dp(this, 16), UiKit.dp(this, 8),
                UiKit.dp(this, 16), UiKit.dp(this, 6));
        rankCard.addView(waterRankStatus);
        waterRankContainer = new LinearLayout(this);
        waterRankContainer.setOrientation(LinearLayout.VERTICAL);
        rankCard.addView(waterRankContainer);
        content.addView(rankCard);
        buildWaterRankList();

        boolean remind = groupConfig != null && groupConfig.getRemindWaterGroups().contains(currentWaterCid);
        LinearLayout remindCard = UiKit.card(this);
        remindCard.addView(UiKit.switchRow(this, "浇水未浇够提醒", "每天提醒该群未浇够目标",
                remind, !groupFieldInheriting(DdGroupBlocks.GF_WATER_REMIND),
                checked -> setRemindWaterGroup(checked)));
        content.addView(remindCard);

        TextView memberHead = new TextView(this);
        memberHead.setText("成员计划浇水");
        memberHead.setTextColor(UiKit.TEXT_SECONDARY);
        memberHead.setTextSize(12);
        memberHead.setPadding(UiKit.dp(this, 4), UiKit.dp(this, 14),
                0, UiKit.dp(this, 4));
        content.addView(memberHead);

        TextView hint = new TextView(this);
        hint.setText("成员来自钉钉群缓存；输入每日计划浇水克数，0 表示不设置。");
        hint.setTextColor(UiKit.TEXT_SECONDARY);
        hint.setTextSize(12);
        hint.setLineSpacing(0, 1.35f);
        hint.setPadding(0, 0, 0, UiKit.dp(this, 8));
        content.addView(hint);

        waterMemberListContainer = new LinearLayout(this);
        waterMemberListContainer.setOrientation(LinearLayout.VERTICAL);
        content.addView(waterMemberListContainer);
        buildWaterMemberList();
        if (isCurrentAccountConfig()
                && DdGroupCache.loadMembers(currentWaterCid).isEmpty()) {
            requestGroupMembers(currentWaterCid);
        }
    }

    private void requestWaterRank(boolean total) {
        waterRankTotal = total;
        String label = total ? "总榜" : "日榜";
        if (waterRankStatus != null) {
            waterRankStatus.setText("正在查询" + label + "…");
        }
        try {
            Intent intent = new Intent(DdHostEntry.ACTION_QUERY_WATER_RANK);
            intent.setPackage(DdHostEntry.PACKAGE_NAME);
            intent.putExtra(DdHostEntry.EXTRA_CID, currentWaterCid);
            intent.putExtra(DdHostEntry.EXTRA_RANK_TOTAL, total);
            sendBroadcast(intent);
        } catch (Throwable t) {
            if (waterRankStatus != null) {
                waterRankStatus.setText("查询请求发送失败");
            }
        }
    }

    private void buildWaterRankList() {
        if (waterRankStatus == null || waterRankContainer == null
                || TextUtils.isEmpty(currentWaterCid)) {
            return;
        }
        waterRankContainer.removeAllViews();
        String label = waterRankTotal ? "总榜" : "日榜";
        org.json.JSONObject cached = waterRankTotal
                ? DdGroupCache.loadWaterTotalRank(currentWaterCid)
                : DdGroupCache.loadWaterRank(currentWaterCid);
        long time = cached == null ? 0L : cached.optLong("time", 0L);
        if (time <= 0L) {
            waterRankStatus.setText("尚未查询" + label + "，点击上方按钮查询");
            return;
        }
        org.json.JSONArray list = cached.optJSONArray("list");
        long remain = cached.optLong("remainEnergy", -1L);
        String when = new SimpleDateFormat("HH:mm:ss", Locale.getDefault())
                .format(new Date(time));
        waterRankStatus.setText((remain >= 0L ? "蓄水池剩余 " + remain + "g；" : "")
                + label + "查询于 " + when + "，上榜 " + (list == null ? 0 : list.length()) + " 人");
        if (list == null || list.length() == 0) {
            TextView empty = new TextView(this);
            empty.setText("暂无榜单数据。");
            empty.setTextColor(UiKit.TEXT_SECONDARY);
            empty.setTextSize(13);
            empty.setPadding(UiKit.dp(this, 16), UiKit.dp(this, 8),
                    UiKit.dp(this, 16), UiKit.dp(this, 14));
            waterRankContainer.addView(empty);
            return;
        }
        for (int i = 0; i < list.length(); i++) {
            org.json.JSONObject entry = list.optJSONObject(i);
            if (entry == null) {
                continue;
            }
            long uid = entry.optLong("userId", entry.optLong("uid",
                    entry.optLong("openId", 0L)));
            String name = entry.optString("displayName", "");
            if (TextUtils.isEmpty(name)) {
                name = entry.optString("nick", entry.optString("name", ""));
            }
            if (TextUtils.isEmpty(name) && uid > 0L) {
                name = DdGroupCache.memberName(currentWaterCid, uid);
            }
            if (TextUtils.isEmpty(name)) {
                name = uid > 0L ? "成员 " + uid : "成员";
            }
            long water = entry.optLong("totalEnergy", entry.optLong("personalTotalEnergy",
                    entry.optLong("energy", entry.optLong("waterEnergy", 0L))));
            waterRankContainer.addView(UiKit.valueRow(this, name,
                    "浇水 " + water + "g", "第 " + (i + 1) + " 名", null));
        }
    }

    private String valueText(Map<String, Integer> map) {
        int value = valueOf(map, currentWaterCid);
        return value > 0 ? String.valueOf(value) : "";
    }

    private void setWaterMapValue(int kind, String text) {
        String fieldKey = kind == 0 ? DdGroupBlocks.GF_WATER_DAILY
                : (kind == 1 ? DdGroupBlocks.GF_WATER_TOTAL : DdGroupBlocks.GF_WATER_SPECIAL);
        if (groupFieldInheriting(fieldKey)) {
            return;
        }
        int value = parseInt(text);
        DdConfigV2 groupConfig = currentGroupConfig();
        if (groupConfig == null) {
            return;
        }
        Map<String, Integer> map = kind == 0 ? groupConfig.getCooperateWaterList()
                : (kind == 1 ? groupConfig.getCooperateWaterTotalLimitList()
                : groupConfig.getSpecialWaterList());
        if (value > 0) {
            map.put(currentWaterCid, value);
        } else {
            map.remove(currentWaterCid);
        }
        scheduleAccountGroupSave();
    }

    private void setRemindWaterGroup(boolean enabled) {
        if (groupFieldInheriting(DdGroupBlocks.GF_WATER_REMIND)) {
            return;
        }
        DdConfigV2 groupConfig = currentGroupConfig();
        if (groupConfig == null) {
            return;
        }
        if (enabled) {
            groupConfig.getRemindWaterGroups().add(currentWaterCid);
        } else {
            groupConfig.getRemindWaterGroups().remove(currentWaterCid);
        }
        scheduleAccountGroupSave();
    }

    private void buildWaterMemberList() {
        if (waterMemberListContainer == null || currentWaterCid == null) {
            return;
        }
        waterMemberListContainer.removeAllViews();
        Map<Long, String> members = new LinkedHashMap<>();
        if (isCurrentAccountConfig()) {
            members.putAll(DdGroupCache.loadMembers(currentWaterCid));
        }
        DdConfig.Group group = findGroup(currentWaterCid);
        if (group != null && group.targets != null) {
            for (DdConfig.Target target : group.targets) {
                if (target == null || target.uid <= 0L) {
                    continue;
                }
                if (!members.containsKey(target.uid) || TextUtils.isEmpty(members.get(target.uid))) {
                    members.put(target.uid, target.name == null ? "" : target.name);
                }
            }
        }
        LinearLayout card = UiKit.card(this);
        if (members.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText(isCurrentAccountConfig()
                    ? "正在请求钉钉查询群成员，或成员缓存尚未就绪。"
                    : "当前不是钉钉当前登录账号，无法读取群成员缓存。");
            empty.setTextColor(UiKit.TEXT_SECONDARY);
            empty.setTextSize(13);
            empty.setLineSpacing(0, 1.35f);
            empty.setPadding(UiKit.dp(this, 16), UiKit.dp(this, 14),
                    UiKit.dp(this, 16), UiKit.dp(this, 14));
            card.addView(empty);
        } else {
            boolean first = true;
            for (Map.Entry<Long, String> entry : members.entrySet()) {
                long uid = entry.getKey();
                String name = entry.getValue();
                if (TextUtils.isEmpty(name)) {
                    name = "成员 " + uid;
                }
                int planned = 0;
                if (group != null && group.targets != null) {
                    for (DdConfig.Target target : group.targets) {
                        if (target != null && target.uid == uid) {
                            planned = target.plannedWater;
                            break;
                        }
                    }
                }
                if (!first) {
                    card.addView(UiKit.divider(this));
                }
                first = false;
                final String memberName = name;
                boolean locked = groupFieldInheriting(DdGroupBlocks.GF_WATER_PLAN);
                card.addView(UiKit.inputRow(this, name, "UID " + uid,
                        planned > 0 ? String.valueOf(planned) : "", "计划克数", true, !locked,
                        text -> {
                            if (!locked) {
                                updatePlannedWater(uid, memberName, parseInt(text));
                            }
                        }));
            }
        }
        waterMemberListContainer.addView(card);
    }

    private void updatePlannedWater(long uid, String memberName, int planned) {
        if (groupFieldInheriting(DdGroupBlocks.GF_WATER_PLAN)) {
            return;
        }
        DdConfig.Group group = findGroup(currentWaterCid);
        if (group == null) {
            group = ensureGroup(currentWaterCid, currentWaterName);
        }
        DdConfig.Target target = findTarget(group, uid);
        if (target == null) {
            target = new DdConfig.Target(uid, memberName);
            group.targets.add(target);
        }
        if (!TextUtils.isEmpty(memberName)) {
            target.name = memberName;
        }
        target.plannedWater = Math.max(0, planned);
        scheduleAccountGroupSave();
    }

    private void addDailyMessageSection() {
        if (globalEdit) {
            ensureGlobalGroupConfig();
        }
        currentGroupBlock = DdGroupBlocks.DAILY_MESSAGE;
        dailyFilter = "";
        LinearLayout.LayoutParams headParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        headParams.topMargin = UiKit.dp(this, 14);
        TextView head = new TextView(this);
        head.setText("每日群发消息");
        head.setTextColor(UiKit.TEXT_SECONDARY);
        head.setTextSize(12);
        head.setPadding(UiKit.dp(this, 4), 0, 0, UiKit.dp(this, 4));
        content.addView(head, headParams);
        addGroupFieldScopeRow("每日群消息 | 群配置",
                "群勾选 / 发送时间范围 / 消息内容", DdGroupBlocks.GF_DAILY_MESSAGE);

        TextView hint = new TextView(this);
        hint.setText("勾选群后，在设置时间范围内当天还没发过消息时，按内容一行一条顺序发送，最多10条。");
        hint.setTextColor(UiKit.TEXT_SECONDARY);
        hint.setTextSize(12);
        hint.setLineSpacing(0, 1.35f);
        hint.setPadding(0, 0, 0, UiKit.dp(this, 8));
        content.addView(hint);

        EditText search = new EditText(this);
        search.setHint("搜索群名");
        search.setTextSize(13);
        search.setSingleLine(true);
        search.setBackgroundResource(R.drawable.st_bg_search);
        search.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 6),
                UiKit.dp(this, 12), UiKit.dp(this, 6));
        search.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                dailyFilter = s == null ? "" : s.toString();
                buildDailyMessageGroupList();
            }
        });
        content.addView(search);

        dailyListContainer = new LinearLayout(this);
        dailyListContainer.setOrientation(LinearLayout.VERTICAL);
        content.addView(dailyListContainer);
        buildDailyMessageGroupList();
    }

    private void buildDailyMessageGroupList() {
        if (dailyListContainer == null) {
            return;
        }
        dailyListContainer.removeAllViews();
        Map<String, String> groups = mergedGroups();
        if (groups.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("暂无群数据，正在等待钉钉宿主同步群列表。");
            empty.setTextColor(UiKit.TEXT_SECONDARY);
            empty.setTextSize(13);
            empty.setPadding(UiKit.dp(this, 16), UiKit.dp(this, 14),
                    UiKit.dp(this, 16), UiKit.dp(this, 14));
            LinearLayout card = UiKit.card(this);
            card.addView(empty);
            dailyListContainer.addView(card);
            return;
        }
        String keyword = dailyFilter == null ? "" : dailyFilter.trim().toLowerCase();
        boolean followDaily = groupFieldInheriting(DdGroupBlocks.GF_DAILY_MESSAGE);
        LinearLayout card = UiKit.card(this);
        int shown = 0;
        for (Map.Entry<String, String> entry : groups.entrySet()) {
            String cid = entry.getKey();
            String name = TextUtils.isEmpty(entry.getValue()) ? cid : entry.getValue();
            if (!keyword.isEmpty() && !name.toLowerCase().contains(keyword)) {
                continue;
            }
            if (shown > 0) {
                card.addView(UiKit.divider(this));
            }
            card.addView(buildDailyMessageGroupBlock(cid, name, findGroup(cid), followDaily));
            shown++;
        }
        if (shown == 0) {
            TextView empty = new TextView(this);
            empty.setText("没有匹配的群");
            empty.setTextColor(UiKit.TEXT_SECONDARY);
            empty.setTextSize(13);
            empty.setPadding(UiKit.dp(this, 16), UiKit.dp(this, 14),
                    UiKit.dp(this, 16), UiKit.dp(this, 14));
            card.addView(empty);
        }
        dailyListContainer.addView(card);
    }

    private View buildDailyMessageGroupBlock(final String cid, final String name,
                                             DdConfig.Group existing, boolean locked) {
        boolean enabled = existing != null && existing.dailyMessageEnabled;
        LinearLayout block = new LinearLayout(this);
        block.setOrientation(LinearLayout.VERTICAL);
        block.setPadding(0, UiKit.dp(this, 4), 0, UiKit.dp(this, 4));

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 8),
                UiKit.dp(this, 12), UiKit.dp(this, 4));
        CheckBox check = new CheckBox(this);
        check.setChecked(enabled);
        check.setEnabled(!locked);
        top.addView(check);
        TextView title = new TextView(this);
        title.setText(name);
        title.setTextSize(14);
        title.setTextColor(UiKit.TEXT_PRIMARY);
        top.addView(title, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        title.setOnClickListener(v -> {
            if (!locked) {
                check.toggle();
            }
        });
        block.addView(top);

        check.setOnCheckedChangeListener((buttonView, checked) -> {
            if (locked) {
                return;
            }
            DdConfig.Group group = findGroup(cid);
            if (group == null) {
                group = ensureGroup(cid, name);
            } else if (TextUtils.isEmpty(group.name)) {
                group.name = name;
            }
            group.dailyMessageEnabled = checked;
            scheduleAccountGroupSave();
            buildDailyMessageGroupList();
        });

        if (enabled && existing != null) {
            LinearLayout body = new LinearLayout(this);
            body.setOrientation(LinearLayout.VERTICAL);
            body.setPadding(UiKit.dp(this, 24), 0, UiKit.dp(this, 12), UiKit.dp(this, 8));

            EditText range = new EditText(this);
            range.setHint("发送时间范围，如 01:00-12:00");
            range.setText(existing.dailyMessageTimeRange == null
                    ? "" : existing.dailyMessageTimeRange);
            range.setTextSize(13);
            range.setSingleLine(true);
            range.setBackgroundResource(R.drawable.st_bg_input);
            range.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 6),
                    UiKit.dp(this, 10), UiKit.dp(this, 6));
            range.addTextChangedListener(new TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int start, int count, int after) {
                }

                @Override
                public void onTextChanged(CharSequence s, int start, int before, int count) {
                }

                @Override
                public void afterTextChanged(Editable s) {
                    DdConfig.Group group = findGroup(cid);
                    if (group == null) {
                        group = ensureGroup(cid, name);
                        group.dailyMessageEnabled = true;
                    }
                    group.dailyMessageTimeRange = s == null ? "" : s.toString();
                    scheduleAccountGroupSave();
                }
            });
            body.addView(range, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            EditText messages = new EditText(this);
            messages.setHint("消息内容，一行一条，最多10条");
            messages.setText(existing.dailyMessages == null ? "" : existing.dailyMessages);
            messages.setTextSize(13);
            messages.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
            messages.setMinLines(2);
            messages.setGravity(Gravity.TOP | Gravity.START);
            messages.setBackgroundResource(R.drawable.st_bg_input);
            messages.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 6),
                    UiKit.dp(this, 10), UiKit.dp(this, 6));
            LinearLayout.LayoutParams msgParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            msgParams.topMargin = UiKit.dp(this, 6);
            messages.addTextChangedListener(new TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int start, int count, int after) {
                }

                @Override
                public void onTextChanged(CharSequence s, int start, int before, int count) {
                }

                @Override
                public void afterTextChanged(Editable s) {
                    DdConfig.Group group = findGroup(cid);
                    if (group == null) {
                        group = ensureGroup(cid, name);
                        group.dailyMessageEnabled = true;
                    }
                    group.dailyMessages = s == null ? "" : s.toString();
                    scheduleAccountGroupSave();
                }
            });
            body.addView(messages, msgParams);
            range.setEnabled(!locked);
            messages.setEnabled(!locked);
            range.setAlpha(locked ? 0.6f : 1f);
            messages.setAlpha(locked ? 0.6f : 1f);
            block.addView(body);
        }
        return block;
    }

    private boolean basicGroupOpen(String key) {
        return getSharedPreferences("dd_basic_ui", MODE_PRIVATE)
                .getBoolean("open_" + key, true);
    }

    private void toggleBasicGroup(String key) {
        getSharedPreferences("dd_basic_ui", MODE_PRIVATE)
                .edit().putBoolean("open_" + key, !basicGroupOpen(key)).apply();
        renderBasicSettings();
    }

    /**
     * v21174 P5-2：基础页（全局唯一一份）= 原基础 + 原公共设置，分 6 个可折叠分组：
     * 运行控制 5 / 切号 8 / 账号与保活 4 / 贴贴限制 10 / 浇水 2 / 保留 2（共 31 项）。
     * 抓包、运行日志两个日志开关已搬到日志中心，不在此显示。
     */
    private void renderBasicSettings() {
        currentModule = MODULE_BASIC;
        switchLevel(LEVEL_FIELDS);
        content.removeAllViews();
        setBaseTitle("基础");
        setBaseSubtitle("全局配置");

        TextView hint = new TextView(this);
        hint.setText("所有钉钉账号共用这一份基础配置（全局唯一），账号不再单独设置基础项");
        hint.setTextColor(UiKit.TEXT_SECONDARY);
        hint.setTextSize(12);
        hint.setPadding(UiKit.dp(this, 4), 0, 0, UiKit.dp(this, 6));
        content.addView(hint);

        addBasicFieldGroup("run", "运行控制", BASIC_GROUP_RUN);
        addBasicSwitchGroup();
        addBasicAccountGroup();
        addBasicFieldGroup("emotion", "贴贴限制", BASIC_GROUP_EMOTION);
        addBasicFieldGroup("water", "浇水", BASIC_GROUP_WATER);
        addBasicFieldGroup("keep", "保留", BASIC_GROUP_KEEP);
    }

    private void addBasicGroupCard(LinearLayout card) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = UiKit.dp(this, 10);
        content.addView(card, lp);
    }

    private void addBasicFieldGroup(String groupKey, String title, String[] codes) {
        boolean open = basicGroupOpen(groupKey);
        LinearLayout card = UiKit.card(this);
        card.addView(UiKit.groupHeader(this, title, codes.length, " 项", open,
                () -> toggleBasicGroup(groupKey)));
        if (open) {
            boolean first = true;
            for (String code : codes) {
                ModelField<?> field = config == null ? null : config.get(code);
                if (field == null) {
                    continue;
                }
                if (!first) {
                    card.addView(UiKit.divider(this));
                }
                first = false;
                card.addView(buildFieldRow(field));
            }
        }
        addBasicGroupCard(card);
    }

    /** 切号组（原公共设置 8 项，写 global_config.json 的 public 段） */
    private void addBasicSwitchGroup() {
        boolean open = basicGroupOpen("switch");
        DdAccountSwitchConfig.Snapshot snapshot = DdAccountSwitchConfig.readFresh();
        LinearLayout card = UiKit.card(this);
        card.addView(UiKit.groupHeader(this, "切号", 8, " 项", open,
                () -> toggleBasicGroup("switch")));
        if (open) {
            card.addView(UiKit.switchRow(this, "解除登录账号数限制", "账号上限 Hook",
                    snapshot.isUnlockAccountLimitEnabled(), true, checked ->
                            updatePublic(latest -> latest.setUnlockAccountLimitEnabled(checked))));
            card.addView(UiKit.divider(this));
            card.addView(UiKit.switchRow(this, "自动切换登录账号", "按账号顺序自动切换",
                    snapshot.isAccountSwitchEnabled(), true, checked ->
                            updatePublic(latest -> latest.setAccountSwitchEnabled(checked))));
            card.addView(UiKit.divider(this));
            card.addView(UiKit.inputRow(this, "切号间隔(分钟)", "0 = 任务完成立即切",
                    String.valueOf(snapshot.getAccountSwitchIntervalMinutes()), "0", true, true,
                    text -> updatePublic(latest -> latest.setAccountSwitchIntervalMinutes(parseInt(text)))));
            card.addView(UiKit.divider(this));
            card.addView(UiKit.inputRow(this, "切号轮次间隔(分钟)", "0 = 不等待",
                    String.valueOf(snapshot.getAccountSwitchRoundIntervalMinutes()), "0", true, true,
                    text -> updatePublic(latest -> latest.setAccountSwitchRoundIntervalMinutes(parseInt(text)))));
            card.addView(UiKit.divider(this));
            int switchCount = snapshot.getSwitchEnabledAccounts().size();
            card.addView(UiKit.valueRow(this, "账号顺序配置列表",
                    "账号数：" + snapshot.getAccountSwitchAccounts().size() + " / 勾选：" + switchCount,
                    "进入 ›", this::showAccountOrderDialog));
            card.addView(UiKit.divider(this));
            card.addView(UiKit.valueRow(this, "同步钉钉账号列表",
                    "从钉钉当前登录态重新读取可切号账号", "同步 ›",
                    this::requestSwitchAccountsSync));
            card.addView(UiKit.divider(this));
            String holdUid = snapshot.getAccountSwitchFinalAccountUid();
            String holdLabel = findDingAccountLabel(snapshot.getAccountSwitchAccounts(), holdUid);
            card.addView(UiKit.valueRow(this, "常态保持账号(轮完切入)",
                    "当前：" + (TextUtils.isEmpty(holdLabel) ? "未设置" : holdLabel),
                    "选择 ›", this::showHoldAccountDialog));
            card.addView(UiKit.divider(this));
            String schedule = TextUtils.join(",", snapshot.getAccountSwitchScheduleTimes());
            card.addView(UiKit.valueRow(this, "切换账号定时执行", "如 0800,2000",
                    TextUtils.isEmpty(schedule) ? "未设置 ›" : schedule + " ›",
                    this::editAccountSwitchTimes));
        }
        addBasicGroupCard(card);
    }

    /** 账号与保活组：授权续绑 + 保活 Alipay + 保活检测间隔 + 钉钉↔支付宝账号关联 */
    private void addBasicAccountGroup() {
        boolean open = basicGroupOpen("account");
        DdAccountSwitchConfig.Snapshot snapshot = DdAccountSwitchConfig.readFresh();
        LinearLayout card = UiKit.card(this);
        card.addView(UiKit.groupHeader(this, "账号与保活", 4, " 项", open,
                () -> toggleBasicGroup("account")));
        if (open) {
            ModelField<?> rebind = config == null ? null : config.get(DdConfigV2.F_AUTH_REBIND);
            if (rebind != null) {
                card.addView(buildFieldRow(rebind));
                card.addView(UiKit.divider(this));
            }
            card.addView(UiKit.switchRow(this, "保活 Alipay", "钉钉运行时唤醒支付宝",
                    snapshot.isKeepAliveAlipayEnabled(), true, checked ->
                            updatePublic(latest -> latest.setKeepAliveAlipayEnabled(checked))));
            card.addView(UiKit.divider(this));
            card.addView(UiKit.inputRow(this, "保活检测间隔(分钟)", "定时检查支付宝是否存活",
                    String.valueOf(snapshot.getKeepAliveIntervalMinutes()), "15", true, true,
                    text -> updatePublic(latest -> latest.setKeepAliveIntervalMinutes(parseInt(text)))));
            card.addView(UiKit.divider(this));
            List<DdAccountSwitchConfig.Account> dingAccounts = loadDingTalkAccounts(snapshot);
            if (dingAccounts.isEmpty()) {
                TextView empty = new TextView(this);
                empty.setText("钉钉账号 ↔ 实名支付宝账号关联：暂无钉钉账号，宿主同步账号后会出现在这里。");
                empty.setTextColor(UiKit.TEXT_SECONDARY);
                empty.setTextSize(13);
                empty.setPadding(UiKit.dp(this, 16), UiKit.dp(this, 14),
                        UiKit.dp(this, 16), UiKit.dp(this, 14));
                card.addView(empty);
            } else {
                Map<String, String> mapping = snapshot.getDingTalkAlipayUidMap();
                boolean first = true;
                for (DdAccountSwitchConfig.Account account : dingAccounts) {
                    if (!first) {
                        card.addView(UiKit.divider(this));
                    }
                    first = false;
                    String mapped = mapping == null ? null : mapping.get(account.getUid());
                    card.addView(UiKit.valueRow(this, "关联 " + dingTalkAccountLabel(account),
                            "钉钉 UID " + account.getUid(),
                            TextUtils.isEmpty(mapped) ? "未关联 ›" : mapped + " ›",
                            () -> showAlipayMappingDialog(account)));
                }
            }
        }
        addBasicGroupCard(card);
    }

    private void updatePublic(Consumer<DdAccountSwitchConfig.Snapshot> mutator) {
        try {
            DdAccountSwitchConfig.Snapshot latest = DdAccountSwitchConfig.readFresh();
            mutator.accept(latest);
            if (DdAccountSwitchConfig.saveSnapshot(latest)) {
                notifyDdHost();
            }
        } catch (Throwable t) {
            ToastUtil.show(this, "保存公共设置失败");
        }
    }

    private void editAccountSwitchTimes() {
        DdAccountSwitchConfig.Snapshot snapshot = DdAccountSwitchConfig.readFresh();
        String initial = TextUtils.join(",", snapshot.getAccountSwitchScheduleTimes());
        showTextInput("切换账号定时执行", initial, "格式如 0800,2000", false, text -> {
            List<String> parsed = new ArrayList<>();
            for (String part : text.split("[,，\\s]+")) {
                if (!part.trim().isEmpty()) {
                    parsed.add(part.trim());
                }
            }
            updatePublic(latest -> latest.setAccountSwitchScheduleTimes(
                    DdAccountSwitchConfig.normalizeScheduleTimes(parsed)));
            renderBasicSettings();
        });
    }

    private void showTextInput(String title, String initial, String hint, boolean numeric,
                               Consumer<String> onOk) {
        EditText input = new EditText(this);
        input.setText(initial == null ? "" : initial);
        input.setHint(hint == null ? "" : hint);
        input.setSingleLine(true);
        if (numeric) {
            input.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_SIGNED);
        }
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setView(input)
                .setPositiveButton("确定", (d, w) -> onOk.accept(input.getText() == null
                        ? "" : input.getText().toString().trim()))
                .setNegativeButton("取消", null)
                .show();
    }

    private void showAccountOrderDialog() {
        List<DdAccountSwitchConfig.Account> accounts = new ArrayList<>();
        for (DdAccountSwitchConfig.Account account
                : DdAccountSwitchConfig.readFresh().getAccountSwitchAccounts()) {
            if (account != null) {
                accounts.add(account.copy());
            }
        }
        if (accounts.isEmpty()) {
            ToastUtil.show(this, "暂无已同步账号，钉钉宿主同步后会出现在这里");
            return;
        }
        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(UiKit.dp(this, 20), UiKit.dp(this, 10),
                UiKit.dp(this, 20), UiKit.dp(this, 10));
        ScrollView scrollView = new ScrollView(this);
        scrollView.addView(container);
        long currentUidLong = DdAccount.load().optLong("uid", 0L);
        String currentUid = currentUidLong > 0L ? String.valueOf(currentUidLong) : "";
        final Runnable[] refresh = new Runnable[1];
        refresh[0] = () -> fillAccountOrderRows(container, accounts, currentUid, () -> refresh[0].run());
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("账号顺序配置列表")
                .setView(scrollView)
                .setPositiveButton("确定", (d, w) -> {
                    updatePublic(latest -> latest.setAccountSwitchAccounts(accounts));
                    renderBasicSettings();
                })
                .setNegativeButton("取消", null)
                .create();
        refresh[0].run();
        dialog.show();
    }

    private void fillAccountOrderRows(LinearLayout container,
                                      List<DdAccountSwitchConfig.Account> accounts,
                                      String currentUid, Runnable refresh) {
        container.removeAllViews();
        TextView hint = new TextView(this);
        hint.setText("勾选的账号参与自动切换，顺序即切换顺序；用 ↑ ↓ 调整顺序");
        hint.setTextSize(12);
        hint.setPadding(0, 0, 0, UiKit.dp(this, 6));
        container.addView(hint);
        for (int i = 0; i < accounts.size(); i++) {
            DdAccountSwitchConfig.Account account = accounts.get(i);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, UiKit.dp(this, 6), 0, UiKit.dp(this, 6));

            CheckBox checkBox = new CheckBox(this);
            checkBox.setChecked(account.isSwitchEnabled());
            checkBox.setOnCheckedChangeListener((buttonView, isChecked) ->
                    account.setSwitchEnabled(isChecked));
            row.addView(checkBox);

            LinearLayout info = new LinearLayout(this);
            info.setOrientation(LinearLayout.VERTICAL);
            info.setLayoutParams(new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView name = new TextView(this);
            boolean isCurrent = !currentUid.isEmpty() && currentUid.equals(account.getUid());
            name.setText(accountPrimaryLabel(account) + (isCurrent ? " [当前]" : ""));
            name.setTextSize(14);
            info.addView(name);
            TextView sub = new TextView(this);
            sub.setText(accountSecondaryLabel(account));
            sub.setTextSize(12);
            sub.setAlpha(0.6f);
            info.addView(sub);
            row.addView(info);

            final int index = i;
            TextView up = smallArrowButton("↑", index > 0);
            up.setOnClickListener(v -> {
                if (index <= 0) {
                    return;
                }
                DdAccountSwitchConfig.Account previous = accounts.get(index - 1);
                accounts.set(index - 1, accounts.get(index));
                accounts.set(index, previous);
                refresh.run();
            });
            row.addView(up);
            TextView down = smallArrowButton("↓", index < accounts.size() - 1);
            down.setOnClickListener(v -> {
                if (index >= accounts.size() - 1) {
                    return;
                }
                DdAccountSwitchConfig.Account next = accounts.get(index + 1);
                accounts.set(index + 1, accounts.get(index));
                accounts.set(index, next);
                refresh.run();
            });
            row.addView(down);
            container.addView(row);
        }
    }

    private TextView smallArrowButton(String text, boolean enabled) {
        TextView button = new TextView(this);
        button.setText(text);
        button.setTextSize(14);
        button.setGravity(Gravity.CENTER);
        button.setTextColor(enabled ? UiKit.BLUE : UiKit.TEXT_SECONDARY);
        button.setEnabled(enabled);
        button.setAlpha(enabled ? 1f : 0.35f);
        button.setPadding(UiKit.dp(this, 8), UiKit.dp(this, 6),
                UiKit.dp(this, 8), UiKit.dp(this, 6));
        return button;
    }

    private void showHoldAccountDialog() {
        List<DdAccountSwitchConfig.Account> accounts =
                DdAccountSwitchConfig.readFresh().getSwitchEnabledAccounts();
        if (accounts.isEmpty()) {
            ToastUtil.show(this, "暂无参与切换的账号，请先在账号顺序配置列表中勾选");
            return;
        }
        String currentHold = DdAccountSwitchConfig.getAccountSwitchFinalAccountUid();
        String[] labels = new String[accounts.size() + 1];
        labels[0] = "不保持（无）";
        int checked = 0;
        for (int i = 0; i < accounts.size(); i++) {
            labels[i + 1] = accounts.get(i).displayLabel();
            if (!TextUtils.isEmpty(currentHold) && currentHold.equals(accounts.get(i).getUid())) {
                checked = i + 1;
            }
        }
        final int[] selected = {checked};
        new AlertDialog.Builder(this)
                .setTitle("常态保持账号(轮完切入)")
                .setSingleChoiceItems(labels, selected[0], (dialog, which) -> selected[0] = which)
                .setPositiveButton("确定", (dialog, which) -> {
                    String uid = selected[0] == 0 ? "" : accounts.get(selected[0] - 1).getUid();
                    updatePublic(latest -> latest.setAccountSwitchFinalAccountUid(uid));
                    renderBasicSettings();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void showAlipayMappingDialog(DdAccountSwitchConfig.Account account) {
        DdAccountSwitchConfig.Snapshot snapshot = DdAccountSwitchConfig.readFresh();
        Map<String, String> mapping = snapshot.getDingTalkAlipayUidMap();
        String currentUid = mapping == null ? "" : mapping.get(account.getUid());
        List<String> labels = new ArrayList<>();
        List<String> optionUids = new ArrayList<>();
        try {
            for (AccountSwitchConfig.Account alipay
                    : AccountSwitchConfig.readFresh().getAccountSwitchAccounts()) {
                if (alipay == null || TextUtils.isEmpty(alipay.getUid())) {
                    continue;
                }
                String name = alipay.getName();
                if (TextUtils.isEmpty(name)) {
                    name = alipay.getLoginId();
                }
                if (TextUtils.isEmpty(name)) {
                    name = alipay.getUid();
                }
                labels.add(name + "（" + alipay.getUid() + "）");
                optionUids.add(alipay.getUid());
            }
        } catch (Throwable ignored) {
        }
        labels.add("手动输入支付宝 UID");
        labels.add("清除关联");
        new AlertDialog.Builder(this)
                .setTitle("关联 " + dingTalkAccountLabel(account))
                .setSingleChoiceItems(labels.toArray(new String[0]), -1, (dialog, which) -> {
                    dialog.dismiss();
                    if (which < optionUids.size()) {
                        saveAccountMapping(account.getUid(), optionUids.get(which));
                    } else if (which == optionUids.size()) {
                        showTextInput("支付宝 UID", currentUid, "输入支付宝账号 UID", false,
                                text -> saveAccountMapping(account.getUid(), text));
                    } else {
                        saveAccountMapping(account.getUid(), "");
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void saveAccountMapping(String dingUid, String alipayUid) {
        String uid = alipayUid == null ? "" : alipayUid.trim();
        if (!TextUtils.isEmpty(uid) && !DdAccountSwitchConfig.isValidUid(uid)) {
            ToastUtil.show(this, "请输入正确的支付宝 UID");
            return;
        }
        updatePublic(latest -> {
            Map<String, String> current = latest.getDingTalkAlipayUidMap();
            Map<String, String> next = current == null
                    ? new LinkedHashMap<>() : new LinkedHashMap<>(current);
            if (uid.isEmpty()) {
                next.remove(dingUid);
            } else {
                next.put(dingUid, uid);
            }
            latest.setDingTalkAlipayUidMap(next);
        });
        renderBasicSettings();
    }

    private List<DdAccountSwitchConfig.Account> loadDingTalkAccounts(
            DdAccountSwitchConfig.Snapshot snapshot) {
        Map<String, DdAccountSwitchConfig.Account> result = new LinkedHashMap<>();
        for (DdAccountSwitchConfig.Account account : snapshot.getAccountSwitchAccounts()) {
            if (account != null && !TextUtils.isEmpty(account.getUid())) {
                result.put(account.getUid(), account);
            }
        }
        try {
            DdAccount current = null;
            org.json.JSONObject json = DdAccount.load();
            String uid = String.valueOf(json.optLong("uid", 0L));
            if (!"0".equals(uid) && !result.containsKey(uid)) {
                result.put(uid, new DdAccountSwitchConfig.Account(
                        uid, "", json.optString("nick", "")));
            }
        } catch (Throwable ignored) {
        }
        return new ArrayList<>(result.values());
    }

    private String findDingAccountLabel(List<DdAccountSwitchConfig.Account> accounts, String uid) {
        if (TextUtils.isEmpty(uid)) {
            return "";
        }
        for (DdAccountSwitchConfig.Account account : accounts) {
            if (account != null && uid.equals(account.getUid())) {
                return account.displayLabel();
            }
        }
        return uid;
    }

    private String dingTalkAccountLabel(DdAccountSwitchConfig.Account account) {
        if (account == null) {
            return "未知账号";
        }
        String name = account.getName();
        if (TextUtils.isEmpty(name)) {
            name = account.getMobile();
        }
        return TextUtils.isEmpty(name)
                ? account.getUid() : name + "（" + account.getUid() + "）";
    }

    private String accountPrimaryLabel(DdAccountSwitchConfig.Account account) {
        if (account == null) {
            return "未知";
        }
        if (!TextUtils.isEmpty(account.getName())) {
            return account.getName().trim();
        }
        return "钉钉账号 " + (TextUtils.isEmpty(account.getUid()) ? "" : account.getUid());
    }

    private String accountSecondaryLabel(DdAccountSwitchConfig.Account account) {
        if (account == null) {
            return "";
        }
        String uid = account.getUid() == null ? "" : account.getUid();
        if (!TextUtils.isEmpty(account.getMobile())) {
            return account.getMobile().trim() + " / " + uid;
        }
        return uid;
    }

    private int parseInt(String text) {
        try {
            return Integer.parseInt(text == null ? "" : text.trim());
        } catch (Throwable ignored) {
            return 0;
        }
    }

    private void renderBlindSettings() {
        if (globalEdit) {
            ensureGlobalGroupConfig();
        }
        currentGroupBlock = DdGroupBlocks.BLIND;
        currentModule = MODULE_BLIND;
        switchLevel(LEVEL_FIELDS);
        blindFilter = "";
        content.removeAllViews();
        setBaseTitle("盲贴");
        showScopeSubtitle();
        addModuleMasterSwitch(DdConfigV2.F_BLIND_ENABLED);

        addGroupFieldScopeRow("盲贴 | 群配置",
                "群勾选 / 时间段 / 能量 / 正则", DdGroupBlocks.GF_BLIND);
        final boolean followGlobal = groupFieldInheriting(DdGroupBlocks.GF_BLIND);

        TextView hint = new TextView(this);
        hint.setText("勾选群后才会保存该群配置；群列表来自钉钉宿主。");
        hint.setTextColor(UiKit.TEXT_SECONDARY);
        hint.setTextSize(12);
        hint.setLineSpacing(0, 1.35f);
        hint.setPadding(0, UiKit.dp(this, 8), 0, UiKit.dp(this, 8));
        content.addView(hint);

        EditText search = new EditText(this);
        search.setHint("搜索群名");
        search.setTextSize(13);
        search.setSingleLine(true);
        search.setBackgroundResource(R.drawable.st_bg_search);
        search.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 6),
                UiKit.dp(this, 12), UiKit.dp(this, 6));
        search.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                blindFilter = s == null ? "" : s.toString();
                buildBlindGroupList();
            }
        });
        content.addView(search);

        blindListContainer = new LinearLayout(this);
        blindListContainer.setOrientation(LinearLayout.VERTICAL);
        content.addView(blindListContainer);
        buildBlindGroupList();
    }

    private void buildBlindGroupList() {
        if (blindListContainer == null) {
            return;
        }
        blindListContainer.removeAllViews();
        Map<String, String> groups = mergedGroups();
        if (groups.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("暂无群数据，正在等待钉钉宿主同步群列表。");
            empty.setTextColor(UiKit.TEXT_SECONDARY);
            empty.setTextSize(13);
            empty.setPadding(UiKit.dp(this, 16), UiKit.dp(this, 14),
                    UiKit.dp(this, 16), UiKit.dp(this, 14));
            LinearLayout card = UiKit.card(this);
            card.addView(empty);
            blindListContainer.addView(card);
            return;
        }
        String keyword = blindFilter == null ? "" : blindFilter.trim().toLowerCase();
        boolean followGlobal = groupFieldInheriting(DdGroupBlocks.GF_BLIND);
        LinearLayout card = UiKit.card(this);
        int shown = 0;
        for (Map.Entry<String, String> entry : groups.entrySet()) {
            String cid = entry.getKey();
            String name = TextUtils.isEmpty(entry.getValue()) ? cid : entry.getValue();
            if (!keyword.isEmpty() && !name.toLowerCase().contains(keyword)) {
                continue;
            }
            if (shown > 0) {
                card.addView(UiKit.divider(this));
            }
            card.addView(buildBlindGroupBlock(cid, name, findGroup(cid), followGlobal));
            shown++;
        }
        if (shown == 0) {
            TextView empty = new TextView(this);
            empty.setText("没有匹配的群");
            empty.setTextColor(UiKit.TEXT_SECONDARY);
            empty.setTextSize(13);
            empty.setPadding(UiKit.dp(this, 16), UiKit.dp(this, 14),
                    UiKit.dp(this, 16), UiKit.dp(this, 14));
            card.addView(empty);
        }
        blindListContainer.addView(card);
    }

    private View buildBlindGroupBlock(final String cid, final String name, DdConfig.Group existing,
                                      boolean locked) {
        boolean enabled = existing != null && existing.blindEmotionEnabled;
        LinearLayout block = new LinearLayout(this);
        block.setOrientation(LinearLayout.VERTICAL);
        block.setPadding(0, UiKit.dp(this, 4), 0, UiKit.dp(this, 4));

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 8),
                UiKit.dp(this, 12), UiKit.dp(this, 4));
        CheckBox check = new CheckBox(this);
        check.setChecked(enabled);
        check.setEnabled(!locked);
        top.addView(check);

        TextView title = new TextView(this);
        title.setText(name);
        title.setTextSize(14);
        title.setTextColor(UiKit.TEXT_PRIMARY);
        top.addView(title, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        title.setOnClickListener(v -> {
            if (!locked) {
                check.toggle();
            }
        });
        block.addView(top);

        check.setOnCheckedChangeListener((buttonView, checked) -> {
            if (locked) {
                return;
            }
            DdConfig.Group group = findGroup(cid);
            if (group == null) {
                group = ensureGroup(cid, name);
            } else if (TextUtils.isEmpty(group.name)) {
                group.name = name;
            }
            group.blindEmotionEnabled = checked;
            scheduleAccountGroupSave();
            buildBlindGroupList();
        });

        if (enabled && existing != null) {
            LinearLayout inputs = new LinearLayout(this);
            inputs.setOrientation(LinearLayout.HORIZONTAL);
            inputs.setGravity(Gravity.CENTER_VERTICAL);
            inputs.setPadding(UiKit.dp(this, 8), 0, UiKit.dp(this, 8), UiKit.dp(this, 6));

            EditText time = addBlindInput(inputs, existing.blindTimeRange,
                    "时间开始-时间结束", InputType.TYPE_CLASS_TEXT, 3f);
            EditText energy = addBlindInput(inputs,
                    existing.blindEnergy > 0 ? String.valueOf(existing.blindEnergy) : "",
                    "能量", InputType.TYPE_CLASS_NUMBER, 1f);
            EditText regex = addBlindInput(inputs, existing.blindRegex,
                    "消息正则", InputType.TYPE_CLASS_TEXT, 4f);
            bindBlindInput(time, cid, name, (group, value) -> group.blindTimeRange = value);
            bindBlindInput(energy, cid, name, (group, value) -> {
                try {
                    group.blindEnergy = Integer.parseInt(value.trim());
                } catch (Throwable ignored) {
                    group.blindEnergy = 0;
                }
            });
            bindBlindInput(regex, cid, name, (group, value) -> group.blindRegex = value);
            time.setEnabled(!locked);
            energy.setEnabled(!locked);
            regex.setEnabled(!locked);
            time.setAlpha(locked ? 0.6f : 1f);
            energy.setAlpha(locked ? 0.6f : 1f);
            regex.setAlpha(locked ? 0.6f : 1f);
            block.addView(inputs);
        }
        return block;
    }

    private EditText addBlindInput(LinearLayout parent, String value, String hint,
                                   int inputType, float weight) {
        EditText input = new EditText(this);
        input.setText(value == null ? "" : value);
        input.setHint(hint);
        input.setTextSize(12);
        input.setSingleLine(true);
        input.setInputType(inputType);
        input.setBackgroundResource(R.drawable.st_bg_input);
        input.setPadding(UiKit.dp(this, 8), UiKit.dp(this, 5),
                UiKit.dp(this, 8), UiKit.dp(this, 5));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, weight);
        lp.leftMargin = UiKit.dp(this, 4);
        lp.rightMargin = UiKit.dp(this, 4);
        parent.addView(input, lp);
        return input;
    }

    private void bindBlindInput(EditText input, final String cid, final String name,
                                BlindFieldSetter setter) {
        input.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                DdConfig.Group group = findGroup(cid);
                if (group == null) {
                    group = ensureGroup(cid, name);
                    group.blindEmotionEnabled = true;
                }
                setter.set(group, s == null ? "" : s.toString());
                scheduleAccountGroupSave();
            }
        });
    }

    private void scheduleAccountGroupSave() {
        groupSaveHandler.removeCallbacks(groupSaveTask);
        groupSaveHandler.postDelayed(groupSaveTask, 500);
    }

    private boolean groupFollow(String block) {
        if (DdGroupBlocks.BLIND.equals(block)) {
            return groupFieldInheriting(DdGroupBlocks.GF_BLIND);
        }
        if (DdGroupBlocks.DAILY_MESSAGE.equals(block)) {
            return groupFieldInheriting(DdGroupBlocks.GF_DAILY_MESSAGE);
        }
        if (DdGroupBlocks.EMOTION.equals(block)) {
            return groupFieldInheriting(DdGroupBlocks.GF_EMOTION);
        }
        if (DdGroupBlocks.BE.equals(block)) {
            return groupFieldInheriting(DdGroupBlocks.GF_BE);
        }
        if (DdGroupBlocks.WATER.equals(block)) {
            return groupFieldInheriting(DdGroupBlocks.GF_WATER_DAILY);
        }
        return false;
    }

    private boolean groupFieldInheriting(String fieldKey) {
        return !globalEdit && !TextUtils.isEmpty(accountId)
                && DdGlobalConfig.isInherit(accountId, fieldKey);
    }

    private void toggleGroupFieldInherit(String fieldKey) {
        if (globalEdit || TextUtils.isEmpty(accountId)) {
            return;
        }
        boolean inheriting = groupFieldInheriting(fieldKey);
        if (inheriting) {
            // 群类字段（免打扰/退群）切独立时，先把“全局 ∩ 本账号群”写成账号自己的独立值，
            // 避免把别的账号的群号带到账号配置里
            final List<String> effective = DdGroupFieldFilter.isGroupField(fieldKey)
                    ? effectiveGroupCids(fieldKey) : null;
            DdGlobalConfig.setInherit(accountId, fieldKey, false);
            if (effective != null && config != null) {
                ModelField<?> field = config.get(fieldKey);
                if (field != null) {
                    field.setConfigValue(TextUtils.join(",", effective));
                }
            }
            if (config != null) {
                config.save(accountId);
            }
            ToastUtil.show(this, "已设为独立，可以单独修改");
        } else {
            DdGlobalConfig.setInherit(accountId, fieldKey, true);
            config = DdConfigV2.load(accountId);
            if (config != null) {
                config.save(accountId);
            }
            ToastUtil.show(this, "已恢复跟随全局");
        }
        notifyDdHost();
        renderFields(currentModule == null ? MODULE_WATER : currentModule);
    }

    private void attachGroupFieldScopeTag(LinearLayout row, String fieldKey) {
        if (globalEdit || row == null || TextUtils.isEmpty(accountId)) {
            return;
        }
        boolean inheriting = groupFieldInheriting(fieldKey);
        TextView tag = inlineTag(inheriting ? "跟随" : "独立",
                inheriting ? 0xFF1A9E5C : 0xFFA86400,
                inheriting ? 0xFFEEF9F2 : 0xFFFFF8E6);
        tag.setOnClickListener(v -> toggleGroupFieldInherit(fieldKey));
        attachTagAtRowEnd(row, tag);
    }

    private void addGroupFieldScopeRow(String title, String desc, String fieldKey) {
        LinearLayout card = UiKit.card(this);
        LinearLayout row = UiKit.row(this);
        row.addView(UiKit.titleBlock(this, title, desc),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        attachGroupFieldScopeTag(row, fieldKey);
        card.addView(row);
        content.addView(card);
    }

    private void saveAccountGroupsNow() {
        groupSaveHandler.removeCallbacks(groupSaveTask);
        if (globalEdit) {
            if (groupConfig != null && currentGroupBlock != null) {
                saveGlobalGroupBlock(currentGroupBlock);
            }
        } else if (config != null) {
            config.save(accountId);
            notifyDdHost();
            // 保存后再按该账号唯一群快照对账一次：防止已退群配置被旧内存保存复活。
            // 先保存当前编辑，再 reload 清理，避免 prune 的 load 丢掉尚未落盘的编辑。
            if (!TextUtils.isEmpty(accountId)) {
                Map<String, String> live = DdGroupCache.loadGroupsForAccount(accountId);
                if (!live.isEmpty()) {
                    int removed = DdGroupConfigPruner.pruneAccount(accountId, live.keySet());
                    if (removed > 0) {
                        config = DdConfigV2.load(accountId);
                        notifyDdHost();
                    }
                }
            }
        }
    }

    private DdConfigV2 currentGroupConfig() {
        return globalEdit ? groupConfig : config;
    }

    private void ensureGlobalGroupConfig() {
        if (groupConfig != null) {
            return;
        }
        DdConfigV2 temp = new DdConfigV2();
        for (Map.Entry<String, String> entry : allGlobalGroupCandidates().entrySet()) {
            DdConfig.Group group = new DdConfig.Group();
            group.cid = entry.getKey();
            group.name = TextUtils.isEmpty(entry.getValue()) ? entry.getKey() : entry.getValue();
            group.enabled = true;
            temp.getGroups().add(group);
        }
        Set<String> allBlocks = new LinkedHashSet<>(Arrays.asList(
                DdGroupBlocks.BLIND, DdGroupBlocks.DAILY_MESSAGE,
                DdGroupBlocks.EMOTION, DdGroupBlocks.BE, DdGroupBlocks.WATER));
        DdGroupBlocks.applyForGlobalConfig(temp, DdGlobalConfig.readGroupBlocks(), allBlocks);
        groupConfig = temp;
    }

    private void saveGlobalGroupBlock(String block) {
        try {
            org.json.JSONObject all = DdGroupBlocks.extract(groupConfig);
            org.json.JSONObject root = DdGlobalConfig.readGroupBlocks();
            Object data = all.opt(block);
            Object old = root.opt(block);
            String newText = data == null ? null : data.toString();
            String oldText = old == null || old == org.json.JSONObject.NULL
                    ? null : old.toString();
            if (oldText == null ? newText == null : oldText.equals(newText)) {
                return;
            }
            if (DdConfigBackup.backupGlobal() == null) {
                DdRuntime.log("清理", "全局群配置保存中止: DD全局配置备份失败 block=" + block);
                return;
            }
            if (data == null) {
                root.remove(block);
            } else {
                root.put(block, data);
            }
            if (DdGlobalConfig.writeGroupBlocks(root)) {
                notifyDdHost();
            }
        } catch (Throwable ignored) {
        }
    }

    private Map<String, String> globalGroupCandidates() {
        List<String> selected = DdGlobalConfig.readGroupViewAccounts();
        List<String> keys = selected == null
                ? new ArrayList<>(globalKnownAccountKeys()) : new ArrayList<>(selected);
        java.util.Set<String> known = globalKnownAccountKeys();
        String mode = DdGlobalConfig.readGroupViewMode();
        List<Map<String, String>> snapshots = new ArrayList<>();
        for (String key : keys) {
            if (!known.contains(key) || !DdGroupCache.hasAccountSnapshot(key)) {
                continue;
            }
            snapshots.add(DdGroupCache.loadGroupsForAccount(key));
        }
        if (snapshots.isEmpty()) {
            return new LinkedHashMap<>();
        }
        Map<String, String> groups = new LinkedHashMap<>(snapshots.get(0));
        for (int i = 1; i < snapshots.size(); i++) {
            Map<String, String> one = snapshots.get(i);
            if ("intersection".equals(mode)) {
                java.util.Iterator<Map.Entry<String, String>> it = groups.entrySet().iterator();
                while (it.hasNext()) {
                    Map.Entry<String, String> entry = it.next();
                    if (!one.containsKey(entry.getKey())) {
                        it.remove();
                    } else if (TextUtils.isEmpty(entry.getValue())
                            && !TextUtils.isEmpty(one.get(entry.getKey()))) {
                        entry.setValue(one.get(entry.getKey()));
                    }
                }
            } else {
                for (Map.Entry<String, String> entry : one.entrySet()) {
                    if (!groups.containsKey(entry.getKey())
                            || TextUtils.isEmpty(groups.get(entry.getKey()))) {
                        groups.put(entry.getKey(), entry.getValue());
                    }
                }
            }
        }
        return groups;
    }

    private java.util.Set<String> globalKnownAccountKeys() {
        java.util.Set<String> keys = new java.util.LinkedHashSet<>();
        try {
            keys.addAll(DdConfigV2.listProfiles().keySet());
        } catch (Throwable ignored) {
        }
        String current = DdGroupCache.currentAccountKey();
        if (!TextUtils.isEmpty(current)) {
            keys.add(current);
        }
        return keys;
    }

    private Map<String, String> globalAccountLabels() {
        Map<String, String> labels = new LinkedHashMap<>();
        for (String key : globalKnownAccountKeys()) {
            labels.put(key, key);
        }
        try {
            for (DdAccountSwitchConfig.Account account
                    : DdAccountSwitchConfig.getAccountSwitchAccounts()) {
                if (account == null || TextUtils.isEmpty(account.getUid())) {
                    continue;
                }
                String name = account.getName();
                if (!TextUtils.isEmpty(name)) {
                    labels.put(account.getUid(), name);
                }
            }
        } catch (Throwable ignored) {
        }
        try {
            org.json.JSONObject account = DdAccount.load();
            String userId = account.optString("userId", "").trim();
            long uid = account.optLong("uid", 0L);
            String current = !userId.isEmpty() ? userId
                    : (uid > 0L ? String.valueOf(uid) : "");
            String nick = account.optString("nick", "").trim();
            if (!current.isEmpty() && !nick.isEmpty()) {
                labels.put(current, nick);
            }
        } catch (Throwable ignored) {
        }
        return labels;
    }

    private void showGlobalGroupSourceDialog() {
        if (!globalEdit) {
            return;
        }
        final Map<String, String> labels = globalAccountLabels();
        if (labels.isEmpty()) {
            ToastUtil.show(this, "暂无账号群快照");
            return;
        }
        final List<String> persisted = DdGlobalConfig.readGroupViewAccounts();
        final Set<String> chosen = new LinkedHashSet<>(persisted == null
                ? labels.keySet() : persisted);
        final String currentMode = DdGlobalConfig.readGroupViewMode();
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(UiKit.dp(this, 16), UiKit.dp(this, 8),
                UiKit.dp(this, 16), UiKit.dp(this, 8));
        TextView head = new TextView(this);
        head.setText("选择账号（可多选）");
        head.setTextColor(UiKit.TEXT_SECONDARY);
        head.setTextSize(12);
        box.addView(head);
        final Map<String, CheckBox> boxes = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : labels.entrySet()) {
            CheckBox checkBox = new CheckBox(this);
            String label = TextUtils.isEmpty(entry.getValue())
                    ? entry.getKey() : entry.getValue();
            checkBox.setText(label + "（" + entry.getKey() + "）");
            checkBox.setChecked(chosen.contains(entry.getKey()));
            boxes.put(entry.getKey(), checkBox);
            box.addView(checkBox);
        }
        TextView modeHead = new TextView(this);
        modeHead.setText("群列表方式");
        modeHead.setTextColor(UiKit.TEXT_SECONDARY);
        modeHead.setTextSize(12);
        modeHead.setPadding(0, UiKit.dp(this, 10), 0, 0);
        box.addView(modeHead);
        final android.widget.RadioGroup modes = new android.widget.RadioGroup(this);
        final android.widget.RadioButton union = new android.widget.RadioButton(this);
        union.setId(201);
        union.setText("并集：所选账号任一群都显示");
        modes.addView(union);
        final android.widget.RadioButton intersection = new android.widget.RadioButton(this);
        intersection.setId(202);
        intersection.setText("交集：所选账号都有的群才显示");
        modes.addView(intersection);
        modes.check("intersection".equals(currentMode) ? 202 : 201);
        box.addView(modes);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(box);
        new AlertDialog.Builder(this)
                .setTitle("全局群列表来源")
                .setView(scroll)
                .setPositiveButton("应用", (dialog, which) -> {
                    List<String> selected = new ArrayList<>();
                    for (Map.Entry<String, CheckBox> entry : boxes.entrySet()) {
                        if (entry.getValue().isChecked()) {
                            selected.add(entry.getKey());
                        }
                    }
                    String mode = modes.getCheckedRadioButtonId() == 202
                            ? "intersection" : "union";
                    if (!DdGlobalConfig.writeGroupView(selected, mode)) {
                        ToastUtil.show(this, "保存群筛选设置失败");
                        return;
                    }
                    if (level == LEVEL_MODULES) {
                        renderModules();
                    } else if (!TextUtils.isEmpty(currentModule)) {
                        renderFields(currentModule);
                    } else {
                        renderModules();
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private Map<String, String> allGlobalGroupCandidates() {
        Map<String, String> groups = new LinkedHashMap<>();
        for (String key : globalKnownAccountKeys()) {
            if (!DdGroupCache.hasAccountSnapshot(key)) {
                continue;
            }
            for (Map.Entry<String, String> entry
                    : DdGroupCache.loadGroupsForAccount(key).entrySet()) {
                if (!groups.containsKey(entry.getKey())
                        || TextUtils.isEmpty(groups.get(entry.getKey()))) {
                    groups.put(entry.getKey(), entry.getValue());
                }
            }
        }
        try {
            for (DdConfigV2 profile : DdConfigV2.listProfiles().values()) {
                if (profile == null) {
                    continue;
                }
                for (DdConfig.Group group : profile.getGroups()) {
                    if (group == null || TextUtils.isEmpty(group.cid)) {
                        continue;
                    }
                    if (!groups.containsKey(group.cid)
                            || TextUtils.isEmpty(groups.get(group.cid))) {
                        groups.put(group.cid, group.name == null ? "" : group.name);
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return groups;
    }

    private DdConfig.Group findGroup(String cid) {
        DdConfigV2 groupConfig = currentGroupConfig();
        if (groupConfig == null || cid == null) {
            return null;
        }
        for (DdConfig.Group group : groupConfig.getGroups()) {
            if (group != null && cid.equals(group.cid)) {
                return group;
            }
        }
        return null;
    }

    private DdConfig.Group ensureGroup(String cid, String name) {
        DdConfig.Group group = findGroup(cid);
        if (group != null) {
            if (TextUtils.isEmpty(group.name) && !TextUtils.isEmpty(name)) {
                group.name = name;
            }
            return group;
        }
        group = new DdConfig.Group();
        group.cid = cid;
        group.name = TextUtils.isEmpty(name) ? cid : name;
        group.enabled = true;
        DdConfigV2 groupConfig = currentGroupConfig();
        if (groupConfig != null) {
            groupConfig.getGroups().add(group);
        }
        return group;
    }

    private Map<String, String> mergedGroups() {
        if (globalEdit) {
            return globalGroupCandidates();
        }
        Map<String, String> groups = new LinkedHashMap<>();
        if (!TextUtils.isEmpty(accountId)) {
            groups.putAll(DdGroupCache.loadGroupsForAccount(accountId));
        }
        if (groups.isEmpty()) {
            DdConfigV2 groupConfig = currentGroupConfig();
            if (groupConfig != null) {
                for (DdConfig.Group group : groupConfig.getGroups()) {
                    if (group == null || TextUtils.isEmpty(group.cid)) {
                        continue;
                    }
                    if (!groups.containsKey(group.cid) || TextUtils.isEmpty(groups.get(group.cid))) {
                        groups.put(group.cid, group.name == null ? "" : group.name);
                    }
                }
            }
        }
        return groups;
    }

    private boolean isCurrentAccountConfig() {
        if (config == null || !config.hasAccount()) {
            return true;
        }
        try {
            org.json.JSONObject account = DdAccount.load();
            return config.matchesAccount(account.optLong("uid", 0L),
                    account.optString("userId", ""), account.optString("corpId", ""));
        } catch (Throwable ignored) {
            return true;
        }
    }

    private interface BlindFieldSetter {
        void set(DdConfig.Group group, String value);
    }

    private void renderEmotionSettings() {
        if (globalEdit) {
            ensureGlobalGroupConfig();
        }
        currentGroupBlock = DdGroupBlocks.EMOTION;
        currentModule = MODULE_EMOTION;
        switchLevel(LEVEL_FIELDS);
        emotionFilter = "";
        content.removeAllViews();
        setBaseTitle("互贴");
        showScopeSubtitle();
        addModuleMasterSwitch(DdConfigV2.F_EMOTION_ENABLED);

        addGroupFieldScopeRow("互贴 | 群配置",
                "群勾选 / 成员互贴能量目标", DdGroupBlocks.GF_EMOTION);

        TextView hint = new TextView(this);
        hint.setText("选择群进入成员列表，设置每个成员的每日互贴能量目标。");
        hint.setTextColor(UiKit.TEXT_SECONDARY);
        hint.setTextSize(12);
        hint.setLineSpacing(0, 1.35f);
        hint.setPadding(0, 0, 0, UiKit.dp(this, 8));
        content.addView(hint);

        EditText search = new EditText(this);
        search.setHint("搜索群名");
        search.setTextSize(13);
        search.setSingleLine(true);
        search.setBackgroundResource(R.drawable.st_bg_search);
        search.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 6),
                UiKit.dp(this, 12), UiKit.dp(this, 6));
        search.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                emotionFilter = s == null ? "" : s.toString();
                buildEmotionGroupList();
            }
        });
        content.addView(search);

        emotionListContainer = new LinearLayout(this);
        emotionListContainer.setOrientation(LinearLayout.VERTICAL);
        content.addView(emotionListContainer);
        buildEmotionGroupList();
    }

    private void buildEmotionGroupList() {
        if (emotionListContainer == null) {
            return;
        }
        emotionListContainer.removeAllViews();
        Map<String, String> groups = mergedGroups();
        if (groups.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("暂无群数据，正在等待钉钉宿主同步群列表。");
            empty.setTextColor(UiKit.TEXT_SECONDARY);
            empty.setTextSize(13);
            empty.setPadding(UiKit.dp(this, 16), UiKit.dp(this, 14),
                    UiKit.dp(this, 16), UiKit.dp(this, 14));
            LinearLayout card = UiKit.card(this);
            card.addView(empty);
            emotionListContainer.addView(card);
            return;
        }
        String keyword = emotionFilter == null ? "" : emotionFilter.trim().toLowerCase();
        LinearLayout card = UiKit.card(this);
        int shown = 0;
        for (Map.Entry<String, String> entry : groups.entrySet()) {
            String cid = entry.getKey();
            String name = TextUtils.isEmpty(entry.getValue()) ? cid : entry.getValue();
            if (!keyword.isEmpty() && !name.toLowerCase().contains(keyword)) {
                continue;
            }
            if (shown > 0) {
                card.addView(UiKit.divider(this));
            }
            DdConfig.Group group = findGroup(cid);
            int count = 0;
            int total = 0;
            if (group != null && group.targets != null) {
                for (DdConfig.Target target : group.targets) {
                    // 与上游一致: 设置了“我给TA贴”或“TA给我贴”任一能量即计入已设置数
                    if (target != null && (target.energy > 0 || target.beEmotionEnergy > 0)) {
                        count++;
                    }
                    if (target != null && target.energy > 0) {
                        total += target.energy;
                    }
                }
            }
            final String groupName = name;
            card.addView(UiKit.valueRow(this, name,
                    "已设置数 " + count + " 人 · 总能量 " + total + "g",
                    "进入 ›", () -> openEmotionGroup(cid, groupName)));
            shown++;
        }
        if (shown == 0) {
            TextView empty = new TextView(this);
            empty.setText("没有匹配的群");
            empty.setTextColor(UiKit.TEXT_SECONDARY);
            empty.setTextSize(13);
            empty.setPadding(UiKit.dp(this, 16), UiKit.dp(this, 14),
                    UiKit.dp(this, 16), UiKit.dp(this, 14));
            card.addView(empty);
        }
        emotionListContainer.addView(card);
    }

    private void openEmotionGroup(String cid, String name) {
        currentEmotionCid = cid;
        currentEmotionName = name;
        renderEmotionMembers();
    }

    private void renderEmotionMembers() {
        switchLevel(LEVEL_MEMBERS);
        content.removeAllViews();
        setBaseTitle("互贴");
        showScopeSubtitle();

        TextView head = new TextView(this);
        head.setText(currentEmotionName == null ? "" : currentEmotionName);
        head.setTextColor(UiKit.TEXT_PRIMARY);
        head.setTextSize(16);
        head.setTypeface(null, android.graphics.Typeface.BOLD);
        head.setPadding(0, 0, 0, UiKit.dp(this, 4));
        content.addView(head);

        if (groupFollow(DdGroupBlocks.EMOTION)) {
            TextView followHint = new TextView(this);
            followHint.setText("当前互贴跟随全局，仅查看；在互贴列表关闭跟随后可编辑。");
            followHint.setTextColor(0xFFA86400);
            followHint.setTextSize(12);
            followHint.setPadding(0, 0, 0, UiKit.dp(this, 4));
            content.addView(followHint);
        }

        TextView hint = new TextView(this);
        hint.setText("成员来自钉钉群缓存；分别输入“我给TA贴”和“TA给我贴”的每日目标，0 表示不设置。");
        hint.setTextColor(UiKit.TEXT_SECONDARY);
        hint.setTextSize(12);
        hint.setLineSpacing(0, 1.35f);
        hint.setPadding(0, 0, 0, UiKit.dp(this, 8));
        content.addView(hint);

        emotionMemberListContainer = new LinearLayout(this);
        emotionMemberListContainer.setOrientation(LinearLayout.VERTICAL);
        content.addView(emotionMemberListContainer);
        if (!groupFieldInheriting(DdGroupBlocks.GF_EMOTION)) {
            LinearLayout batchCard = UiKit.card(this);
            batchCard.addView(UiKit.valueRow(this, "一键设置我给TA贴",
                    "对所有当前成员统一设置我给出的目标", "设置 ›",
                    () -> showEmotionBatchDialog(false)));
            batchCard.addView(UiKit.divider(this));
            batchCard.addView(UiKit.valueRow(this, "一键设置TA给我贴",
                    "对所有当前成员统一设置对方给我的目标", "设置 ›",
                    () -> showEmotionBatchDialog(true)));
            content.addView(batchCard);
        }
        buildEmotionMemberList();
        if (isCurrentAccountConfig()) {
            requestGroupMembers(currentEmotionCid);
        }
    }

    private void buildEmotionMemberList() {
        if (emotionMemberListContainer == null || currentEmotionCid == null) {
            return;
        }
        emotionMemberListContainer.removeAllViews();
        Map<Long, String> members = new LinkedHashMap<>();
        if (isCurrentAccountConfig()) {
            members.putAll(DdGroupCache.loadMembers(currentEmotionCid));
        }
        DdConfig.Group group = findGroup(currentEmotionCid);
        if (group != null && group.targets != null) {
            for (DdConfig.Target target : group.targets) {
                if (target == null || target.uid <= 0L) {
                    continue;
                }
                if (!members.containsKey(target.uid) || TextUtils.isEmpty(members.get(target.uid))) {
                    members.put(target.uid, target.name == null ? "" : target.name);
                }
            }
        }
        if (isCurrentAccountConfig()) {
            long selfUid = DdAccount.load().optLong("uid", 0L);
            members.remove(selfUid);
        }
        LinearLayout card = UiKit.card(this);
        if (members.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText(isCurrentAccountConfig()
                    ? "正在请求钉钉查询群成员，或成员缓存尚未就绪。"
                    : "当前不是钉钉当前登录账号，无法读取群成员缓存。");
            empty.setTextColor(UiKit.TEXT_SECONDARY);
            empty.setTextSize(13);
            empty.setLineSpacing(0, 1.35f);
            empty.setPadding(UiKit.dp(this, 16), UiKit.dp(this, 14),
                    UiKit.dp(this, 16), UiKit.dp(this, 14));
            card.addView(empty);
        } else {
            boolean first = true;
            for (Map.Entry<Long, String> entry : members.entrySet()) {
                long uid = entry.getKey();
                String name = entry.getValue();
                if (TextUtils.isEmpty(name)) {
                    name = "成员 " + uid;
                }
                int energy = 0;
                int beEnergy = 0;
                if (group != null && group.targets != null) {
                    for (DdConfig.Target target : group.targets) {
                        if (target != null && target.uid == uid) {
                            energy = target.energy;
                            beEnergy = target.beEmotionEnergy;
                            if (TextUtils.isEmpty(target.name) && !TextUtils.isEmpty(entry.getValue())) {
                                target.name = entry.getValue();
                            }
                            break;
                        }
                    }
                }
                if (!first) {
                    card.addView(UiKit.divider(this));
                }
                first = false;
                final String memberName = name;
                boolean locked = groupFollow(DdGroupBlocks.EMOTION);
                card.addView(UiKit.inputRow(this, name, "UID " + uid,
                        energy > 0 ? String.valueOf(energy) : "", "能量", true, !locked,
                        text -> {
                            if (!locked) {
                                updateEmotionEnergy(uid, memberName, parseInt(text));
                            }
                        }));
                card.addView(UiKit.divider(this));
                card.addView(UiKit.inputRow(this, name + "｜TA给我贴",
                        "该成员每天应给我贴的克数", beEnergy > 0 ? String.valueOf(beEnergy) : "",
                        "TA给我", true, !locked, text -> {
                            if (!locked) {
                                updateBeEmotionEnergy(uid, memberName, parseInt(text));
                            }
                        }));
            }
        }
        emotionMemberListContainer.addView(card);
    }

    private void updateEmotionEnergy(long uid, String memberName, int energy) {
        DdConfig.Group group = findGroup(currentEmotionCid);
        if (group == null) {
            group = ensureGroup(currentEmotionCid, currentEmotionName);
        }
        DdConfig.Target target = null;
        if (group.targets != null) {
            for (DdConfig.Target item : group.targets) {
                if (item != null && item.uid == uid) {
                    target = item;
                    break;
                }
            }
        }
        if (target == null) {
            target = new DdConfig.Target(uid, memberName);
            group.targets.add(target);
        }
        if (!TextUtils.isEmpty(memberName)) {
            target.name = memberName;
        }
        target.energy = Math.max(0, energy);
        scheduleAccountGroupSave();
    }

    private void updateBeEmotionEnergy(long uid, String memberName, int beEnergy) {
        DdConfig.Group group = findGroup(currentEmotionCid);
        if (group == null) {
            group = ensureGroup(currentEmotionCid, currentEmotionName);
        }
        DdConfig.Target target = null;
        if (group.targets != null) {
            for (DdConfig.Target item : group.targets) {
                if (item != null && item.uid == uid) {
                    target = item;
                    break;
                }
            }
        }
        if (target == null) {
            target = new DdConfig.Target(uid, memberName);
            group.targets.add(target);
        }
        if (!TextUtils.isEmpty(memberName)) {
            target.name = memberName;
        }
        target.beEmotionEnergy = Math.max(0, beEnergy);
        scheduleAccountGroupSave();
    }

    private void showEmotionBatchDialog(final boolean beToMe) {
        final EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setHint("0 表示不设置");
        new AlertDialog.Builder(this)
                .setTitle(beToMe ? "一键设置TA给我贴" : "一键设置我给TA贴")
                .setView(input)
                .setPositiveButton("应用", (d, w) -> {
                    int value = Math.max(0, parseInt(input.getText().toString()));
                    DdConfig.Group group = findGroup(currentEmotionCid);
                    if (group == null) {
                        group = ensureGroup(currentEmotionCid, currentEmotionName);
                    }
                    java.util.Set<Long> uids = new java.util.LinkedHashSet<>();
                    Map<Long, String> members = new LinkedHashMap<>();
                    if (isCurrentAccountConfig()) {
                        members.putAll(DdGroupCache.loadMembers(currentEmotionCid));
                    }
                    if (group.targets != null) {
                        for (DdConfig.Target target : group.targets) {
                            if (target != null && target.uid > 0L) {
                                uids.add(target.uid);
                                if (!TextUtils.isEmpty(target.name)) {
                                    members.put(target.uid, target.name);
                                }
                            }
                        }
                    }
                    uids.addAll(members.keySet());
                    long selfUid = DdAccount.load().optLong("uid", 0L);
                    if (selfUid > 0L) {
                        uids.remove(selfUid);
                    }
                    for (Long uid : uids) {
                        if (uid == null || uid <= 0L) {
                            continue;
                        }
                        DdConfig.Target target = findTarget(group, uid);
                        if (target == null) {
                            target = new DdConfig.Target(uid,
                                    members.containsKey(uid) ? members.get(uid) : "");
                            group.targets.add(target);
                        } else if (TextUtils.isEmpty(target.name)
                                && !TextUtils.isEmpty(members.get(uid))) {
                            target.name = members.get(uid);
                        }
                        if (beToMe) {
                            target.beEmotionEnergy = value;
                        } else {
                            target.energy = value;
                        }
                    }
                    scheduleAccountGroupSave();
                    buildEmotionMemberList();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void requestGroupMembers(String cid) {
        if (TextUtils.isEmpty(cid)) {
            return;
        }
        try {
            Intent intent = new Intent(DdHostEntry.ACTION_QUERY_MEMBERS);
            intent.setPackage(DdHostEntry.PACKAGE_NAME);
            intent.putExtra(DdHostEntry.EXTRA_CID, cid);
            sendBroadcast(intent);
        } catch (Throwable ignored) {
        }
    }

    private void renderBeSettings() {
        if (globalEdit) {
            ensureGlobalGroupConfig();
        }
        currentGroupBlock = DdGroupBlocks.BE;
        currentModule = MODULE_BE;
        switchLevel(LEVEL_FIELDS);
        beFilter = "";
        content.removeAllViews();
        setBaseTitle("应贴");
        showScopeSubtitle();

        addGroupFieldScopeRow("应贴 | 群配置",
                "角色组（全局共用）/ 成员应贴与应收目标 / 提醒设置", DdGroupBlocks.GF_BE);

        addSharedRoleGroupsCard();

        TextView hint = new TextView(this);
        hint.setText("选择群进入应贴配置：角色组、成员应贴目标、应收目标和提醒设置。");
        hint.setTextColor(UiKit.TEXT_SECONDARY);
        hint.setTextSize(12);
        hint.setLineSpacing(0, 1.35f);
        hint.setPadding(0, 0, 0, UiKit.dp(this, 8));
        content.addView(hint);

        EditText search = new EditText(this);
        search.setHint("搜索群名");
        search.setTextSize(13);
        search.setSingleLine(true);
        search.setBackgroundResource(R.drawable.st_bg_search);
        search.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 6),
                UiKit.dp(this, 12), UiKit.dp(this, 6));
        search.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                beFilter = s == null ? "" : s.toString();
                buildBeGroupList();
            }
        });
        content.addView(search);

        beListContainer = new LinearLayout(this);
        beListContainer.setOrientation(LinearLayout.VERTICAL);
        content.addView(beListContainer);
        buildBeGroupList();
    }

    private void buildBeGroupList() {
        if (beListContainer == null) {
            return;
        }
        beListContainer.removeAllViews();
        Map<String, String> groups = mergedGroups();
        if (groups.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("暂无群数据，正在等待钉钉宿主同步群列表。");
            empty.setTextColor(UiKit.TEXT_SECONDARY);
            empty.setTextSize(13);
            empty.setPadding(UiKit.dp(this, 16), UiKit.dp(this, 14),
                    UiKit.dp(this, 16), UiKit.dp(this, 14));
            LinearLayout card = UiKit.card(this);
            card.addView(empty);
            beListContainer.addView(card);
            return;
        }
        String keyword = beFilter == null ? "" : beFilter.trim().toLowerCase();
        LinearLayout card = UiKit.card(this);
        int shown = 0;
        for (Map.Entry<String, String> entry : groups.entrySet()) {
            String cid = entry.getKey();
            String name = TextUtils.isEmpty(entry.getValue()) ? cid : entry.getValue();
            if (!keyword.isEmpty() && !name.toLowerCase().contains(keyword)) {
                continue;
            }
            if (shown > 0) {
                card.addView(UiKit.divider(this));
            }
            DdConfig.Group group = findGroup(cid);
            int roleCount = sharedRoleGroups().size();
            int targetCount = 0;
            if (group != null && group.targets != null) {
                for (DdConfig.Target target : group.targets) {
                    if (target != null && (target.expectGive > 0 || target.expectReceive > 0)) {
                        targetCount++;
                    }
                }
            }
            final String groupName = name;
            card.addView(UiKit.valueRow(this, name,
                    "角色组 " + roleCount + " · 应贴目标 " + targetCount + " 人",
                    "进入 ›", () -> openBeGroup(cid, groupName)));
            shown++;
        }
        if (shown == 0) {
            TextView empty = new TextView(this);
            empty.setText("没有匹配的群");
            empty.setTextColor(UiKit.TEXT_SECONDARY);
            empty.setTextSize(13);
            empty.setPadding(UiKit.dp(this, 16), UiKit.dp(this, 14),
                    UiKit.dp(this, 16), UiKit.dp(this, 14));
            card.addView(empty);
        }
        beListContainer.addView(card);
    }

    private void openBeGroup(String cid, String name) {
        currentBeCid = cid;
        currentBeName = name;
        renderBeMembers();
    }

    private void renderBeMembers() {
        switchLevel(LEVEL_MEMBERS);
        content.removeAllViews();
        setBaseTitle("应贴");
        showScopeSubtitle();

        TextView head = new TextView(this);
        head.setText(currentBeName == null ? "" : currentBeName);
        head.setTextColor(UiKit.TEXT_PRIMARY);
        head.setTextSize(16);
        head.setTypeface(null, android.graphics.Typeface.BOLD);
        head.setPadding(0, 0, 0, UiKit.dp(this, 4));
        content.addView(head);

        final boolean locked = groupFollow(DdGroupBlocks.BE);
        if (locked) {
            TextView followHint = new TextView(this);
            followHint.setText("当前应贴跟随全局，仅查看；在应贴列表关闭跟随后可编辑。");
            followHint.setTextColor(0xFFA86400);
            followHint.setTextSize(12);
            followHint.setPadding(0, 0, 0, UiKit.dp(this, 4));
            content.addView(followHint);
        }
        DdConfig.Group group = findGroup(currentBeCid);
        LinearLayout remindCard = UiKit.card(this);
        String mode = group == null || TextUtils.isEmpty(group.beRemindMode)
                ? "none" : group.beRemindMode;
        remindCard.addView(UiKit.valueRow(this, "应贴提醒方式", "应贴不足提醒", beModeLabel(mode),
                locked ? null : () -> showBeRemindModeDialog()));
        remindCard.addView(UiKit.divider(this));
        String range = group == null || TextUtils.isEmpty(group.beRemindRange)
                ? "18:00-23:00" : group.beRemindRange;
        remindCard.addView(UiKit.valueRow(this, "应贴提醒时间范围", "如 18:00-23:00", range + " ›",
                locked ? null : () -> showTextInput("应贴提醒时间范围", range, "如 18:00-23:00", false,
                        text -> {
                            DdConfig.Group g = findGroup(currentBeCid);
                            if (g == null) {
                                g = ensureGroup(currentBeCid, currentBeName);
                            }
                            g.beRemindRange = text;
                            scheduleAccountGroupSave();
                            renderBeMembers();
                        })));
        content.addView(remindCard);

        final boolean roleLocked = roleGroupsInheriting();
        if (roleLocked) {
            TextView roleHint = new TextView(this);
            roleHint.setText("当前角色组跟随全局，仅查看；回到应贴页点击角色组右侧标签可切换独立。");
            roleHint.setTextColor(0xFFA86400);
            roleHint.setTextSize(12);
            roleHint.setPadding(0, 0, 0, UiKit.dp(this, 4));
            content.addView(roleHint);
        }
        LinearLayout roleCard = UiKit.card(this);
        boolean firstRoleRow = true;
        for (DdConfig.RoleGroup role : sharedRoleGroups()) {
            if (role == null) {
                continue;
            }
            if (!firstRoleRow) {
                roleCard.addView(UiKit.divider(this));
            }
            firstRoleRow = false;
            final DdConfig.RoleGroup item = role;
            roleCard.addView(UiKit.valueRow(this, item.name,
                    "TA应贴别人 " + item.energy + "g / 别人应贴TA " + item.beEmotionEnergy + "g",
                    roleLocked ? "仅查看" : "编辑 ›",
                    roleLocked ? null : () -> showBeRoleDialog(item)));
        }
        if (!roleLocked) {
            if (!firstRoleRow) {
                roleCard.addView(UiKit.divider(this));
            }
            firstRoleRow = false;
            roleCard.addView(UiKit.valueRow(this, "新增角色组", "设置角色名与两个应贴目标",
                    "新增 ›", () -> showBeRoleDialog(null)));
        }
        if (!locked) {
            if (!firstRoleRow) {
                roleCard.addView(UiKit.divider(this));
            }
            roleCard.addView(UiKit.valueRow(this, "批量设置角色",
                    "勾选成员后统一应用角色组", "批量 ›",
                    () -> showBatchBeRoleDialog(group)));
        }
        content.addView(roleCard);

        if (group != null) {
            final List<BeDiffRow> giveRows = buildBeDiffRows(group, true);
            final List<BeDiffRow> receiveRows = buildBeDiffRows(group, false);
            TextView diffHead = new TextView(this);
            diffHead.setText("每日查贴");
            diffHead.setTextColor(UiKit.TEXT_SECONDARY);
            diffHead.setTextSize(12);
            diffHead.setPadding(UiKit.dp(this, 4), UiKit.dp(this, 14),
                    0, UiKit.dp(this, 4));
            content.addView(diffHead);
            LinearLayout diffCard = UiKit.card(this);
            diffCard.addView(UiKit.valueRow(this, "查询贴送差异明细",
                    "成员应贴别人与实际贴出差异",
                    giveRows.size() + " 项 ›", () -> showBeDiffDialog(group, true, giveRows)));
            diffCard.addView(UiKit.divider(this));
            diffCard.addView(UiKit.valueRow(this, "查询贴收差异明细",
                    "成员应收别人与实际收到差异",
                    receiveRows.size() + " 项 ›", () -> showBeDiffDialog(group, false, receiveRows)));
            content.addView(diffCard);

            if (!locked && isCurrentAccountConfig()) {
                LinearLayout remindActionCard = UiKit.card(this);
                remindActionCard.addView(UiKit.valueRow(this, "立即提醒",
                        "按当前应贴目标向群内未贴够成员发送提醒（会发群消息）", "发送 ›",
                        () -> confirmBeRemindNow(group)));
                remindActionCard.addView(UiKit.divider(this));
                remindActionCard.addView(UiKit.valueRow(this, "输出日志",
                        "把当前应贴/应收未够成员明细写入日志（不发群消息）", "输出 ›",
                        () -> outputBeRemindLog(group)));
                content.addView(remindActionCard);
            }
        }

        TextView memberHead = new TextView(this);
        memberHead.setText("群成员应贴目标");
        memberHead.setTextColor(UiKit.TEXT_SECONDARY);
        memberHead.setTextSize(12);
        memberHead.setPadding(UiKit.dp(this, 4), UiKit.dp(this, 14),
                0, UiKit.dp(this, 4));
        content.addView(memberHead);

        beMemberListContainer = new LinearLayout(this);
        beMemberListContainer.setOrientation(LinearLayout.VERTICAL);
        content.addView(beMemberListContainer);
        buildBeMemberList();
        if (isCurrentAccountConfig()) {
            requestGroupMembers(currentBeCid);
        }
    }

    private String beModeLabel(String mode) {
        if ("simple".equals(mode)) {
            return "简单提醒 ›";
        }
        if ("detail".equals(mode)) {
            return "明细提醒 ›";
        }
        return "不提醒 ›";
    }

    private void showBeRemindModeDialog() {
        final String[] values = {"none", "simple", "detail"};
        final String[] labels = {"不提醒", "简单提醒", "明细提醒"};
        DdConfig.Group group = findGroup(currentBeCid);
        String current = group == null || TextUtils.isEmpty(group.beRemindMode)
                ? "none" : group.beRemindMode;
        int checked = 0;
        for (int i = 0; i < values.length; i++) {
            if (values[i].equals(current)) {
                checked = i;
                break;
            }
        }
        new AlertDialog.Builder(this)
                .setTitle("应贴提醒方式")
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    dialog.dismiss();
                    DdConfig.Group g = findGroup(currentBeCid);
                    if (g == null) {
                        g = ensureGroup(currentBeCid, currentBeName);
                    }
                    g.beRemindMode = values[which];
                    scheduleAccountGroupSave();
                    renderBeMembers();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void buildBeMemberList() {
        if (beMemberListContainer == null || currentBeCid == null) {
            return;
        }
        beMemberListContainer.removeAllViews();
        Map<Long, String> members = new LinkedHashMap<>();
        if (isCurrentAccountConfig()) {
            members.putAll(DdGroupCache.loadMembers(currentBeCid));
        }
        DdConfig.Group group = findGroup(currentBeCid);
        if (group != null && group.targets != null) {
            for (DdConfig.Target target : group.targets) {
                if (target == null || target.uid <= 0L) {
                    continue;
                }
                if (!members.containsKey(target.uid) || TextUtils.isEmpty(members.get(target.uid))) {
                    members.put(target.uid, target.name == null ? "" : target.name);
                }
            }
        }
        LinearLayout card = UiKit.card(this);
        if (members.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText(isCurrentAccountConfig()
                    ? "正在请求钉钉查询群成员，或成员缓存尚未就绪。"
                    : "当前不是钉钉当前登录账号，无法读取群成员缓存。");
            empty.setTextColor(UiKit.TEXT_SECONDARY);
            empty.setTextSize(13);
            empty.setLineSpacing(0, 1.35f);
            empty.setPadding(UiKit.dp(this, 16), UiKit.dp(this, 14),
                    UiKit.dp(this, 16), UiKit.dp(this, 14));
            card.addView(empty);
        } else {
            boolean first = true;
            for (Map.Entry<Long, String> entry : members.entrySet()) {
                long uid = entry.getKey();
                String name = entry.getValue();
                if (TextUtils.isEmpty(name)) {
                    name = "成员 " + uid;
                }
                DdConfig.Target target = findTarget(group, uid);
                String role = memberRoleOf(group, uid);
                int give = target == null ? 0 : target.expectGive;
                int receive = target == null ? 0 : target.expectReceive;
                if (!first) {
                    card.addView(UiKit.divider(this));
                }
                first = false;
                final String memberName = name;
                card.addView(UiKit.valueRow(this, name,
                        (TextUtils.isEmpty(role) ? "未分组" : "角色：" + role)
                                + " · 应贴 " + give + "g / 应收 " + receive + "g",
                        "设置 ›", groupFollow(DdGroupBlocks.BE)
                                ? null : () -> showBeMemberDialog(uid, memberName)));
            }
        }
        beMemberListContainer.addView(card);
    }

    private DdConfig.Target findTarget(DdConfig.Group group, long uid) {
        if (group == null || group.targets == null) {
            return null;
        }
        for (DdConfig.Target target : group.targets) {
            if (target != null && target.uid == uid) {
                return target;
            }
        }
        return null;
    }

    private String memberRoleOf(DdConfig.Group group, long uid) {
        if (group == null || group.memberRoles == null) {
            return "";
        }
        String role = group.memberRoles.get(uid);
        return role == null ? "" : role;
    }

    /** 应贴角色组: 所有群共用一份(全局配置页可编辑全局列表; 账号页跟随全局或独立)。 */
    private List<DdConfig.RoleGroup> sharedRoleGroups() {
        if (config == null) {
            return new ArrayList<>();
        }
        if (config.getRoleGroups() == null) {
            config.setRoleGroups(new ArrayList<>());
        }
        return config.getRoleGroups();
    }

    private boolean roleGroupsInheriting() {
        return !globalEdit && !TextUtils.isEmpty(accountId)
                && DdGlobalConfig.isInherit(accountId, DdConfigV2.F_ROLE_GROUPS);
    }

    private void toggleRoleGroupsInherit() {
        if (globalEdit || TextUtils.isEmpty(accountId)) {
            return;
        }
        boolean inheriting = roleGroupsInheriting();
        if (inheriting) {
            DdGlobalConfig.setInherit(accountId, DdConfigV2.F_ROLE_GROUPS, false);
            // 当前内存里已是全局列表，先保存成账号独立值，再允许单独修改
            if (config != null) {
                config.setRoleGroupsSeeded(true);
                config.save(accountId);
            }
            ToastUtil.show(this, "角色组已设为独立，可以单独修改");
        } else {
            DdGlobalConfig.setInherit(accountId, DdConfigV2.F_ROLE_GROUPS, true);
            config = DdConfigV2.load(accountId);
            if (config != null) {
                config.save(accountId);
            }
            ToastUtil.show(this, "角色组已恢复跟随全局");
        }
        notifyDdHost();
        if (level == LEVEL_MEMBERS && MODULE_BE.equals(currentModule)) {
            renderBeMembers();
        } else {
            renderBeSettings();
        }
    }

    /** 保存角色组改动; globalEdit 写 global_config.json, 账号页写账号配置。 */
    private void saveRoleGroupsChange(boolean memberRolesChanged) {
        if (config == null) {
            return;
        }
        if (globalEdit) {
            if (DdConfigBackup.backupGlobal() == null) {
                DdRuntime.log("清理", "全局角色组保存中止: DD全局配置备份失败");
                return;
            }
            DdGlobalConfig.writeRoleGroups(DdConfigV2.roleGroupsToJson(sharedRoleGroups()));
            if (memberRolesChanged && groupConfig != null) {
                currentGroupBlock = DdGroupBlocks.BE;
                saveGlobalGroupBlock(DdGroupBlocks.BE);
            }
            notifyDdHost();
        } else {
            config.setRoleGroupsSeeded(true);
            config.save(accountId);
            notifyDdHost();
        }
    }

    private void addSharedRoleGroupsCard() {
        final boolean locked = roleGroupsInheriting();
        List<DdConfig.RoleGroup> roles = sharedRoleGroups();
        LinearLayout card = UiKit.card(this);
        LinearLayout row = UiKit.row(this);
        row.addView(UiKit.titleBlock(this, "角色组",
                        "所有群共用 · 内置四组可选可改 · 共 " + roles.size() + " 组"),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (!globalEdit && !TextUtils.isEmpty(accountId)) {
            boolean inheriting = roleGroupsInheriting();
            TextView tag = inlineTag(inheriting ? "跟随" : "独立",
                    inheriting ? 0xFF1A9E5C : 0xFFA86400,
                    inheriting ? 0xFFEEF9F2 : 0xFFFFF8E6);
            tag.setOnClickListener(v -> toggleRoleGroupsInherit());
            attachTagAtRowEnd(row, tag);
        }
        card.addView(row);
        boolean first = true;
        for (DdConfig.RoleGroup role : roles) {
            if (role == null) {
                continue;
            }
            if (!first) {
                card.addView(UiKit.divider(this));
            }
            first = false;
            final DdConfig.RoleGroup item = role;
            card.addView(UiKit.valueRow(this, item.name,
                    "TA应贴别人 " + item.energy + "g / 别人应贴TA " + item.beEmotionEnergy + "g",
                    locked ? "仅查看" : "编辑 ›",
                    locked ? null : () -> showBeRoleDialog(item)));
        }
        if (!locked) {
            if (!first) {
                card.addView(UiKit.divider(this));
            }
            card.addView(UiKit.valueRow(this, "新增角色组", "设置角色名与两个应贴目标",
                    "新增 ›", () -> showBeRoleDialog(null)));
        }
        content.addView(card);
    }

    private List<String> roleNames() {
        List<String> names = new ArrayList<>();
        for (DdConfig.RoleGroup role : sharedRoleGroups()) {
            if (role != null && !TextUtils.isEmpty(role.name) && !names.contains(role.name)) {
                names.add(role.name);
            }
        }
        return names;
    }

    private DdConfig.RoleGroup findRoleGroup(String name) {
        if (name == null) {
            return null;
        }
        for (DdConfig.RoleGroup role : sharedRoleGroups()) {
            if (role != null && name.equals(role.name)) {
                return role;
            }
        }
        return null;
    }

    private String matchRoleByValues(DdConfig.Group group, long uid, int give, int receive) {
        if (group == null || (give <= 0 && receive <= 0)) {
            return "";
        }
        String current = memberRoleOf(group, uid);
        DdConfig.RoleGroup currentRole = findRoleGroup(current);
        if (currentRole != null && Math.max(0, currentRole.energy) == give
                && Math.max(0, currentRole.beEmotionEnergy) == receive) {
            return current;
        }
        for (DdConfig.RoleGroup role : sharedRoleGroups()) {
            if (role == null || TextUtils.isEmpty(role.name)) {
                continue;
            }
            if (Math.max(0, role.energy) == give
                    && Math.max(0, role.beEmotionEnergy) == receive) {
                return role.name;
            }
        }
        return "";
    }

    private boolean renameMemberRole(String oldName, String newName) {
        boolean changed = false;
        DdConfigV2 targetConfig = currentGroupConfig();
        if (targetConfig == null || oldName == null || newName == null) {
            return false;
        }
        for (DdConfig.Group group : targetConfig.getGroups()) {
            if (group == null || group.memberRoles == null) {
                continue;
            }
            for (Map.Entry<Long, String> entry : group.memberRoles.entrySet()) {
                if (oldName.equals(entry.getValue())) {
                    entry.setValue(newName);
                    changed = true;
                }
            }
        }
        return changed;
    }

    private boolean clearMemberRole(String name) {
        boolean changed = false;
        DdConfigV2 targetConfig = currentGroupConfig();
        if (targetConfig == null || name == null) {
            return false;
        }
        for (DdConfig.Group group : targetConfig.getGroups()) {
            if (group == null || group.memberRoles == null) {
                continue;
            }
            java.util.Iterator<Map.Entry<Long, String>> iterator =
                    group.memberRoles.entrySet().iterator();
            while (iterator.hasNext()) {
                Map.Entry<Long, String> entry = iterator.next();
                if (name.equals(entry.getValue())) {
                    iterator.remove();
                    changed = true;
                }
            }
        }
        return changed;
    }

    private void showBeRoleDialog(final DdConfig.RoleGroup existing) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(UiKit.dp(this, 16), UiKit.dp(this, 8),
                UiKit.dp(this, 16), UiKit.dp(this, 8));

        final EditText nameInput = new EditText(this);
        nameInput.setHint("角色组名称");
        nameInput.setSingleLine(true);
        nameInput.setText(existing == null ? "" : existing.name);
        nameInput.setTextSize(13);
        box.addView(nameInput);

        final EditText giveInput = new EditText(this);
        giveInput.setHint("TA应贴别人总数");
        giveInput.setInputType(InputType.TYPE_CLASS_NUMBER);
        giveInput.setText(existing == null ? "" : String.valueOf(existing.energy));
        giveInput.setTextSize(13);
        box.addView(giveInput);

        final EditText receiveInput = new EditText(this);
        receiveInput.setHint("别人应贴TA总数");
        receiveInput.setInputType(InputType.TYPE_CLASS_NUMBER);
        receiveInput.setText(existing == null ? "" : String.valueOf(existing.beEmotionEnergy));
        receiveInput.setTextSize(13);
        box.addView(receiveInput);

        TextView hint = new TextView(this);
        hint.setText("角色组数值可被成员分配时带入；手动修改成员目标后会按数值重新匹配角色组。");
        hint.setTextSize(12);
        hint.setTextColor(UiKit.TEXT_SECONDARY);
        hint.setPadding(0, UiKit.dp(this, 8), 0, 0);
        box.addView(hint);

        AlertDialog.Builder builder = new AlertDialog.Builder(this)
                .setTitle(existing == null ? "新增成员角色组" : "编辑成员角色组")
                .setView(box)
                .setPositiveButton("保存", (dialog, which) -> {
                    String name = nameInput.getText().toString().trim();
                    if (name.isEmpty()) {
                        ToastUtil.show(this, "请输入角色组名称");
                        return;
                    }
                    List<DdConfig.RoleGroup> roles = sharedRoleGroups();
                    DdConfig.RoleGroup role = existing;
                    String oldName = existing == null ? "" : existing.name;
                    if (role == null) {
                        role = findRoleGroup(name);
                        if (role == null) {
                            role = new DdConfig.RoleGroup();
                            roles.add(role);
                        }
                    } else if (!name.equals(oldName)) {
                        if (findRoleGroup(name) != null) {
                            ToastUtil.show(this, "角色组名称已存在");
                            return;
                        }
                    }
                    role.name = name;
                    role.energy = Math.max(0, parseInt(giveInput.getText().toString()));
                    role.beEmotionEnergy = Math.max(0, parseInt(receiveInput.getText().toString()));
                    boolean memberRolesChanged = false;
                    if (!oldName.isEmpty() && !oldName.equals(name)) {
                        memberRolesChanged = renameMemberRole(oldName, name);
                    }
                    saveRoleGroupsChange(memberRolesChanged);
                    if (level == LEVEL_MEMBERS && MODULE_BE.equals(currentModule)) {
                        renderBeMembers();
                    } else {
                        renderBeSettings();
                    }
                })
                .setNegativeButton("取消", null);
        if (existing != null) {
            builder.setNeutralButton("删除", (dialog, which) -> {
                List<DdConfig.RoleGroup> roles = sharedRoleGroups();
                DdConfig.RoleGroup role = findRoleGroup(existing.name);
                if (role != null) {
                    roles.remove(role);
                }
                boolean memberRolesChanged = clearMemberRole(existing.name);
                saveRoleGroupsChange(memberRolesChanged);
                if (level == LEVEL_MEMBERS && MODULE_BE.equals(currentModule)) {
                    renderBeMembers();
                } else {
                    renderBeSettings();
                }
            });
        }
        builder.show();
    }

    private static final class BeDiffRow {
        long uid;
        String name;
        int expected;
        int actual;
        Map<Long, Integer> detail;
    }

    private List<BeDiffRow> buildBeDiffRows(DdConfig.Group group, boolean give) {
        List<BeDiffRow> rows = new ArrayList<>();
        if (group == null || TextUtils.isEmpty(group.cid)) {
            return rows;
        }
        DdEmotionJournal.Interact data = DdEmotionJournal.interactToday(group.cid);
        Map<Long, Map<Long, Integer>> actualMap = give ? data.given : data.received;
        Map<Long, Integer> expected = new LinkedHashMap<>();
        Map<Long, String> names = new LinkedHashMap<>();
        if (group.targets != null) {
            for (DdConfig.Target target : group.targets) {
                if (target == null || target.uid <= 0L) {
                    continue;
                }
                expected.put(target.uid, Math.max(0, give ? target.expectGive : target.expectReceive));
                if (!TextUtils.isEmpty(target.name)) {
                    names.put(target.uid, target.name);
                }
            }
        }
        Map<Long, Integer> all = new LinkedHashMap<>(expected);
        for (Long uid : actualMap.keySet()) {
            if (uid != null && uid > 0L && !all.containsKey(uid)) {
                all.put(uid, 0);
            }
        }
        for (Map.Entry<Long, Integer> entry : all.entrySet()) {
            long uid = entry.getKey();
            Map<Long, Integer> detail = actualMap.get(uid);
            int actual = 0;
            if (detail != null) {
                for (Integer value : detail.values()) {
                    if (value != null) {
                        actual += value;
                    }
                }
            }
            int wanted = entry.getValue() == null ? 0 : entry.getValue();
            if (actual == wanted) {
                continue;
            }
            BeDiffRow row = new BeDiffRow();
            row.uid = uid;
            row.name = names.get(uid);
            if (TextUtils.isEmpty(row.name)) {
                row.name = DdGroupCache.memberName(group.cid, uid);
            }
            if (TextUtils.isEmpty(row.name)) {
                row.name = "成员 " + uid;
            }
            row.expected = wanted;
            row.actual = actual;
            row.detail = detail;
            rows.add(row);
        }
        Collections.sort(rows, (a, b) -> Integer.compare(
                Math.abs(b.actual - b.expected), Math.abs(a.actual - a.expected)));
        return rows;
    }

    private void confirmBeRemindNow(DdConfig.Group group) {
        if (group == null) {
            return;
        }
        // 与上游一致: 应贴立即提醒只按群配置执行, 不再检查“提醒总开关/应贴提醒”全局开关
        new AlertDialog.Builder(this)
                .setTitle("立即提醒")
                .setMessage("将按当前应贴/应收目标和今日实际数据，向群“"
                        + (TextUtils.isEmpty(group.name) ? group.cid : group.name)
                        + "”发送应贴提醒。此操作会发送群消息，是否继续？")
                .setPositiveButton("发送", (dialog, which) -> {
                    try {
                        Intent intent = new Intent(DdHostEntry.ACTION_BE_REMIND_NOW);
                        intent.setPackage(DdHostEntry.PACKAGE_NAME);
                        intent.putExtra(DdHostEntry.EXTRA_CID, group.cid);
                        sendBroadcast(intent);
                        ToastUtil.show(this, "已提交立即提醒");
                    } catch (Throwable t) {
                        ToastUtil.show(this, "立即提醒请求发送失败");
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void outputBeRemindLog(DdConfig.Group group) {
        if (group == null) {
            return;
        }
        long selfUid = 0L;
        try {
            selfUid = DdAccount.load().optLong("uid", 0L);
        } catch (Throwable ignored) {
        }
        int limit = 0;
        ModelField<?> limitField = config == null ? null
                : config.get(DdConfigV2.F_PER_USER_LIMIT);
        if (limitField != null) {
            limit = Math.max(0, parseInt(String.valueOf(limitField.getValue())));
        }
        Map<Long, int[]> totals = DdEmotionJournal.loadMemberTotals(group.cid, limit);
        Map<Long, String> cached = DdGroupCache.loadMembers(group.cid);
        StringBuilder give = new StringBuilder();
        StringBuilder recv = new StringBuilder();
        if (group.targets != null) {
            for (DdConfig.Target target : group.targets) {
                if (target == null || target.uid <= 0L
                        || (selfUid > 0L && target.uid == selfUid)) {
                    continue;
                }
                int[] total = totals.get(target.uid);
                int given = total == null ? 0 : total[0];
                int received = total == null ? 0 : total[1];
                String name = cached == null ? null : cached.get(target.uid);
                if (TextUtils.isEmpty(name)) {
                    name = TextUtils.isEmpty(target.name)
                            ? String.valueOf(target.uid) : target.name;
                }
                if (target.expectGive > 0 && given < target.expectGive) {
                    if (give.length() > 0) {
                        give.append('，');
                    }
                    give.append(name).append("[应贴").append(target.expectGive)
                            .append("实贴").append(given).append(']');
                }
                if (target.expectReceive > 0 && received < target.expectReceive) {
                    if (recv.length() > 0) {
                        recv.append('，');
                    }
                    recv.append(name).append("[应收").append(target.expectReceive)
                            .append("实收").append(received).append(']');
                }
            }
        }
        StringBuilder detail = new StringBuilder(give);
        if (recv.length() > 0) {
            if (detail.length() > 0) {
                detail.append('；');
            }
            detail.append(recv);
        }
        String groupName = TextUtils.isEmpty(group.name) ? group.cid : group.name;
        DdWater.log("应贴提醒", "群[" + groupName + "] 应贴/应收未够明细"
                        + (detail.length() == 0 ? "：无" : "：" + detail),
                "手动输出应贴提醒日志 cid=" + group.cid);
        ToastUtil.show(this, detail.length() == 0
                ? "已输出日志（当前没有未贴够成员）" : "已输出应贴提醒日志");
    }

    private void showBatchBeRoleDialog(DdConfig.Group group) {
        if (group == null) {
            return;
        }
        List<String> roles = roleNames();
        if (roles.isEmpty()) {
            ToastUtil.show(this, "请先添加角色组");
            return;
        }
        String[] labels = roles.toArray(new String[0]);
        new AlertDialog.Builder(this)
                .setTitle("选择角色组")
                .setItems(labels, (dialog, which) -> chooseBatchBeRoleMembers(
                        group, labels[which]))
                .setNegativeButton("取消", null)
                .show();
    }

    private void chooseBatchBeRoleMembers(DdConfig.Group group, String roleName) {
        final DdConfig.RoleGroup role = findRoleGroup(roleName);
        if (role == null) {
            ToastUtil.show(this, "角色组不存在");
            return;
        }
        Map<Long, String> members = new LinkedHashMap<>(DdGroupCache.loadMembers(group.cid));
        if (group.targets != null) {
            for (DdConfig.Target target : group.targets) {
                if (target != null && target.uid > 0L) {
                    if (!members.containsKey(target.uid)
                            || TextUtils.isEmpty(members.get(target.uid))) {
                        members.put(target.uid, target.name == null ? "" : target.name);
                    }
                }
            }
        }
        if (members.isEmpty()) {
            ToastUtil.show(this, "暂无群成员数据");
            return;
        }
        List<Map.Entry<Long, String>> entries = new ArrayList<>(members.entrySet());
        Collections.sort(entries, (a, b) -> String.valueOf(a.getValue())
                .compareTo(String.valueOf(b.getValue())));
        final long[] uids = new long[entries.size()];
        String[] labels = new String[entries.size()];
        final boolean[] checked = new boolean[entries.size()];
        for (int i = 0; i < entries.size(); i++) {
            uids[i] = entries.get(i).getKey();
            String name = entries.get(i).getValue();
            labels[i] = TextUtils.isEmpty(name) ? "成员 " + uids[i] : name;
        }
        new AlertDialog.Builder(this)
                .setTitle("批量设置角色：" + roleName)
                .setMultiChoiceItems(labels, checked,
                        (dialog, which, isChecked) -> checked[which] = isChecked)
                .setPositiveButton("应用", (dialog, which) -> {
                    DdConfig.Group g = findGroup(currentBeCid);
                    if (g == null) {
                        return;
                    }
                    DdConfig.RoleGroup liveRole = findRoleGroup(roleName);
                    if (liveRole == null) {
                        return;
                    }
                    int done = 0;
                    for (int i = 0; i < checked.length; i++) {
                        if (!checked[i]) {
                            continue;
                        }
                        if (assignBeRole(g, uids[i], labels[i], liveRole)) {
                            done++;
                        }
                    }
                    scheduleAccountGroupSave();
                    renderBeMembers();
                    ToastUtil.show(this, "已设置 " + done + " 个成员为角色组 " + roleName);
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private boolean assignBeRole(DdConfig.Group group, long uid, String name,
                                 DdConfig.RoleGroup role) {
        if (group == null || role == null) {
            return false;
        }
        DdConfig.Target target = findTarget(group, uid);
        if (target == null) {
            target = new DdConfig.Target(uid, name);
            group.targets.add(target);
        }
        if (!TextUtils.isEmpty(name)) {
            target.name = name;
        }
        target.expectGive = Math.max(0, role.energy);
        target.expectReceive = Math.max(0, role.beEmotionEnergy);
        if (group.memberRoles == null) {
            group.memberRoles = new LinkedHashMap<>();
        }
        group.memberRoles.put(uid, role.name);
        return true;
    }

    private void showBeDiffDialog(DdConfig.Group group, boolean give, List<BeDiffRow> rows) {
        if (rows == null || rows.isEmpty()) {
            ToastUtil.show(this, "暂无差异");
            return;
        }
        if (group == null) {
            return;
        }
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        for (BeDiffRow row : rows) {
            int diff = row.actual - row.expected;
            int count = row.detail == null ? 0 : row.detail.size();
            TextView item = new TextView(this);
            item.setText((give ? "贴送：" : "贴收：") + row.name
                    + (diff > 0 ? "[多]" : "[少]") + Math.abs(diff) + "g（" + count + "人）");
            item.setTextSize(13);
            item.setTextColor(diff > 0 ? 0xFF2E7D32 : 0xFFD32F2F);
            item.setPadding(UiKit.dp(this, 20), UiKit.dp(this, 9),
                    UiKit.dp(this, 20), UiKit.dp(this, 9));
            item.setOnClickListener(v -> showBeDiffDetail(group, give, row));
            list.addView(item);
        }
        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);
        new AlertDialog.Builder(this)
                .setTitle((give ? "贴送" : "贴收") + "差异明细")
                .setView(scroll)
                .setPositiveButton("关闭", null)
                .show();
    }

    private void showBeDiffDetail(DdConfig.Group group, boolean give, BeDiffRow row) {
        StringBuilder sb = new StringBuilder();
        sb.append(row.name).append("\n");
        sb.append("应").append(give ? "贴" : "收").append(" ").append(row.expected).append("g，实际")
                .append(give ? "贴出" : "收到").append(" ").append(row.actual).append("g\n\n");
        if (row.detail == null || row.detail.isEmpty()) {
            sb.append("暂无实际明细。");
        } else {
            List<Map.Entry<Long, Integer>> entries = new ArrayList<>(row.detail.entrySet());
            Collections.sort(entries, (a, b) -> Integer.compare(
                    b.getValue() == null ? 0 : b.getValue(),
                    a.getValue() == null ? 0 : a.getValue()));
            for (Map.Entry<Long, Integer> entry : entries) {
                long other = entry.getKey();
                int energy = entry.getValue() == null ? 0 : entry.getValue();
                String otherName = DdGroupCache.memberName(group.cid, other);
                if (TextUtils.isEmpty(otherName)) {
                    otherName = "成员 " + other;
                }
                sb.append(give ? "给 " : "收自 ").append(otherName).append("：")
                        .append(energy).append("g\n");
            }
        }
        new AlertDialog.Builder(this)
                .setTitle("贴送/贴收明细")
                .setMessage(sb.toString())
                .setPositiveButton("关闭", null)
                .show();
    }

    private void showBeMemberDialog(final long uid, final String memberName) {
        DdConfig.Group group = findGroup(currentBeCid);
        DdConfig.Target target = findTarget(group, uid);
        String currentRole = memberRoleOf(group, uid);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(UiKit.dp(this, 16), UiKit.dp(this, 8),
                UiKit.dp(this, 16), UiKit.dp(this, 8));

        final AutoCompleteTextView roleInput = new AutoCompleteTextView(this);
        roleInput.setHint("角色组（可留空）");
        roleInput.setSingleLine(true);
        roleInput.setThreshold(0);
        roleInput.setTextSize(13);
        roleInput.setText(currentRole);
        List<String> roles = roleNames();
        roleInput.setAdapter(new ArrayAdapter<>(this,
                android.R.layout.simple_dropdown_item_1line, roles));
        roleInput.setOnClickListener(v -> roleInput.showDropDown());
        box.addView(roleInput);

        final EditText giveInput = new EditText(this);
        giveInput.setHint("TA应贴别人总数");
        giveInput.setInputType(InputType.TYPE_CLASS_NUMBER);
        giveInput.setText(String.valueOf(target == null ? 0 : target.expectGive));
        giveInput.setTextSize(13);
        box.addView(giveInput);

        final EditText receiveInput = new EditText(this);
        receiveInput.setHint("别人应贴TA总数");
        receiveInput.setInputType(InputType.TYPE_CLASS_NUMBER);
        receiveInput.setText(String.valueOf(target == null ? 0 : target.expectReceive));
        receiveInput.setTextSize(13);
        box.addView(receiveInput);

        roleInput.setOnItemClickListener((parent, view, position, id) -> {
            String name = String.valueOf(parent.getItemAtPosition(position));
            DdConfig.RoleGroup role = findRoleGroup(name);
            if (role != null) {
                giveInput.setText(String.valueOf(role.energy));
                receiveInput.setText(String.valueOf(role.beEmotionEnergy));
            }
        });

        new AlertDialog.Builder(this)
                .setTitle(memberName + " 应贴目标")
                .setView(box)
                .setPositiveButton("保存", (dialog, which) -> {
                    DdConfig.Group g = findGroup(currentBeCid);
                    if (g == null) {
                        g = ensureGroup(currentBeCid, currentBeName);
                    }
                    DdConfig.Target t = findTarget(g, uid);
                    if (t == null) {
                        t = new DdConfig.Target(uid, memberName);
                        g.targets.add(t);
                    }
                    t.name = memberName;
                    int give = Math.max(0, parseInt(giveInput.getText().toString()));
                    int receive = Math.max(0, parseInt(receiveInput.getText().toString()));
                    t.expectGive = give;
                    t.expectReceive = receive;
                    String roleName = roleInput.getText().toString().trim();
                    DdConfig.RoleGroup role = findRoleGroup(roleName);
                    if (role != null && Math.max(0, role.energy) == give
                            && Math.max(0, role.beEmotionEnergy) == receive) {
                        if (g.memberRoles == null) {
                            g.memberRoles = new LinkedHashMap<>();
                        }
                        g.memberRoles.put(uid, role.name);
                    } else {
                        String matched = matchRoleByValues(g, uid, give, receive);
                        if (g.memberRoles == null) {
                            g.memberRoles = new LinkedHashMap<>();
                        }
                        if (matched.isEmpty()) {
                            g.memberRoles.remove(uid);
                        } else {
                            g.memberRoles.put(uid, matched);
                        }
                    }
                    scheduleAccountGroupSave();
                    buildBeMemberList();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void renderTaSettings() {
        currentModule = MODULE_TA;
        switchLevel(LEVEL_FIELDS);
        taFilter = "";
        content.removeAllViews();
        setBaseTitle("贴情");
        showScopeSubtitle();

        TextView hint = new TextView(this);
        hint.setText("只读统计当天群成员的贴出/收到能量；不触发任何贴贴或发送操作。");
        hint.setTextColor(UiKit.TEXT_SECONDARY);
        hint.setTextSize(12);
        hint.setLineSpacing(0, 1.35f);
        hint.setPadding(0, 0, 0, UiKit.dp(this, 8));
        content.addView(hint);

        if (!isCurrentAccountConfig()) {
            TextView empty = new TextView(this);
            empty.setText("当前不是钉钉当前登录账号，贴情数据仅展示当前登录账号的统计。");
            empty.setTextColor(UiKit.TEXT_SECONDARY);
            empty.setTextSize(13);
            empty.setPadding(UiKit.dp(this, 16), UiKit.dp(this, 16),
                    UiKit.dp(this, 16), UiKit.dp(this, 16));
            LinearLayout card = UiKit.card(this);
            card.addView(empty);
            content.addView(card);
            return;
        }

        EditText search = new EditText(this);
        search.setHint("搜索群名");
        search.setTextSize(13);
        search.setSingleLine(true);
        search.setBackgroundResource(R.drawable.st_bg_search);
        search.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 6),
                UiKit.dp(this, 12), UiKit.dp(this, 6));
        search.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                taFilter = s == null ? "" : s.toString();
                buildTaGroupList();
            }
        });
        content.addView(search);

        taListContainer = new LinearLayout(this);
        taListContainer.setOrientation(LinearLayout.VERTICAL);
        content.addView(taListContainer);
        buildTaGroupList();
    }

    private void buildTaGroupList() {
        if (taListContainer == null) {
            return;
        }
        taListContainer.removeAllViews();
        Map<String, String> groups = mergedGroups();
        if (groups.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("暂无群数据。");
            empty.setTextColor(UiKit.TEXT_SECONDARY);
            empty.setTextSize(13);
            empty.setPadding(UiKit.dp(this, 16), UiKit.dp(this, 14),
                    UiKit.dp(this, 16), UiKit.dp(this, 14));
            LinearLayout card = UiKit.card(this);
            card.addView(empty);
            taListContainer.addView(card);
            return;
        }
        String keyword = taFilter == null ? "" : taFilter.trim().toLowerCase();
        LinearLayout card = UiKit.card(this);
        int shown = 0;
        for (Map.Entry<String, String> entry : groups.entrySet()) {
            String cid = entry.getKey();
            String name = TextUtils.isEmpty(entry.getValue()) ? cid : entry.getValue();
            if (!keyword.isEmpty() && !name.toLowerCase().contains(keyword)) {
                continue;
            }
            if (shown > 0) {
                card.addView(UiKit.divider(this));
            }
            final String groupName = name;
            int givenEnergy = taGivenEnergySum(cid);
            card.addView(UiKit.valueRow(this, name, "当天贴情",
                    "已贴能量：" + givenEnergy + "g ›", () -> openTaGroup(cid, groupName)));
            shown++;
        }
        if (shown == 0) {
            TextView empty = new TextView(this);
            empty.setText("没有匹配的群");
            empty.setTextColor(UiKit.TEXT_SECONDARY);
            empty.setTextSize(13);
            empty.setPadding(UiKit.dp(this, 16), UiKit.dp(this, 14),
                    UiKit.dp(this, 16), UiKit.dp(this, 14));
            card.addView(empty);
        }
        taListContainer.addView(card);
    }

    /**
     * 贴情页的已贴能量: 本群当天所有成员“TA给所有贴”的贴出量合计(克),
     * 与成员列表里“贴出 Xg”的口径一致(上游 2.1.4 同口径)。
     */
    private int taGivenEnergySum(String cid) {
        Map<Long, int[]> totals = DdEmotionJournal.loadMemberTotals(cid, ddDailyLimit());
        int sum = 0;
        for (int[] value : totals.values()) {
            if (value != null && value[0] > 0) {
                sum += value[0];
            }
        }
        return sum;
    }

    private void openTaGroup(String cid, String name) {
        currentTaCid = cid;
        currentTaName = name;
        renderTaMembers();
    }

    private int ddDailyLimit() {
        ModelField<?> field = config == null ? null : config.get(DdConfigV2.F_PER_USER_LIMIT);
        Object value = field == null ? null : field.getValue();
        return value instanceof Number ? ((Number) value).intValue() : 200;
    }

    private void renderTaMembers() {
        switchLevel(LEVEL_MEMBERS);
        content.removeAllViews();
        setBaseTitle("贴情");
        showScopeSubtitle();

        TextView head = new TextView(this);
        head.setText(currentTaName == null ? "" : currentTaName);
        head.setTextColor(UiKit.TEXT_PRIMARY);
        head.setTextSize(16);
        head.setTypeface(null, android.graphics.Typeface.BOLD);
        head.setPadding(0, 0, 0, UiKit.dp(this, 4));
        content.addView(head);

        TextView hint = new TextView(this);
        hint.setText("当天有效贴贴统计；仅读本地贴情记录，不请求宿主执行。");
        hint.setTextColor(UiKit.TEXT_SECONDARY);
        hint.setTextSize(12);
        hint.setPadding(0, 0, 0, UiKit.dp(this, 8));
        content.addView(hint);

        taMemberListContainer = new LinearLayout(this);
        taMemberListContainer.setOrientation(LinearLayout.VERTICAL);
        content.addView(taMemberListContainer);
        buildTaMemberList();
    }

    private void buildTaMemberList() {
        if (taMemberListContainer == null || currentTaCid == null) {
            return;
        }
        taMemberListContainer.removeAllViews();
        Map<Long, int[]> totals = DdEmotionJournal.loadMemberTotals(currentTaCid, ddDailyLimit());
        Map<Long, String> names = new LinkedHashMap<>(DdGroupCache.loadMembers(currentTaCid));
        DdConfig.Group group = findGroup(currentTaCid);
        if (group != null && group.targets != null) {
            for (DdConfig.Target target : group.targets) {
                if (target != null && target.uid > 0L
                        && (!names.containsKey(target.uid) || TextUtils.isEmpty(names.get(target.uid)))) {
                    names.put(target.uid, target.name == null ? "" : target.name);
                }
            }
        }
        LinearLayout card = UiKit.card(this);
        if (totals.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("当天暂无有效贴情记录。");
            empty.setTextColor(UiKit.TEXT_SECONDARY);
            empty.setTextSize(13);
            empty.setPadding(UiKit.dp(this, 16), UiKit.dp(this, 14),
                    UiKit.dp(this, 16), UiKit.dp(this, 14));
            card.addView(empty);
        } else {
            boolean first = true;
            for (Map.Entry<Long, int[]> entry : totals.entrySet()) {
                long uid = entry.getKey();
                int[] value = entry.getValue();
                String name = names.get(uid);
                if (TextUtils.isEmpty(name)) {
                    name = "成员 " + uid;
                }
                if (!first) {
                    card.addView(UiKit.divider(this));
                }
                first = false;
                final String memberName = name;
                final int given = value == null ? 0 : value[0];
                final int received = value == null ? 0 : value[1];
                card.addView(UiKit.valueRow(this, name,
                        "贴出 " + given + "g · 收到 " + received + "g",
                        "明细 ›", () -> showTaMemberDetail(uid, memberName, given, received, names)));
            }
        }
        taMemberListContainer.addView(card);
    }

    private void showTaMemberDetail(long uid, String memberName, int given, int received,
                                    Map<Long, String> names) {
        Map<Long, int[]> pairs = DdEmotionJournal.loadPairEmotions(
                currentTaCid, uid, ddDailyLimit());
        StringBuilder sb = new StringBuilder();
        sb.append("当天贴出 ").append(given).append("g，收到 ").append(received).append("g\n\n");
        if (pairs.isEmpty()) {
            sb.append("暂无与其他成员的互贴记录。");
        } else {
            for (Map.Entry<Long, int[]> entry : pairs.entrySet()) {
                long other = entry.getKey();
                int[] value = entry.getValue();
                String otherName = names.get(other);
                if (TextUtils.isEmpty(otherName)) {
                    otherName = "成员 " + other;
                }
                sb.append(otherName).append("（").append(other).append("）\n");
                sb.append("  我贴TA ").append(value == null ? 0 : value[0])
                        .append("g · TA贴我 ").append(value == null ? 0 : value[1]).append("g\n");
            }
        }
        ScrollView scroll = new ScrollView(this);
        TextView text = new TextView(this);
        text.setText(sb.toString());
        text.setTextSize(13);
        text.setTextColor(UiKit.TEXT_PRIMARY);
        text.setLineSpacing(0, 1.35f);
        text.setPadding(UiKit.dp(this, 20), UiKit.dp(this, 8),
                UiKit.dp(this, 20), UiKit.dp(this, 8));
        scroll.addView(text);
        new AlertDialog.Builder(this)
                .setTitle(memberName + " 贴情明细")
                .setView(scroll)
                .setPositiveButton("关闭", null)
                .show();
    }

    private void renderVerifySettings() {
        currentModule = MODULE_VERIFY;
        switchLevel(LEVEL_FIELDS);
        content.removeAllViews();
        setBaseTitle("核贴");
        showScopeSubtitle();

        String code = DdConfigV2.F_VERIFY_DEVIATION;
        boolean hasGlobal = DdGlobalConfig.get(code) != null;
        boolean inheriting = !globalEdit && hasGlobal && DdGlobalConfig.isInherit(accountId, code);
        boolean locked = !globalEdit && inheriting;
        int current = config == null ? 800 : config.getVerifyDeviationMs();

        LinearLayout card = UiKit.card(this);
        View row = UiKit.inputRow(this, "核贴判断偏离间隔(毫秒)",
                "核贴判断时允许的时间偏离", String.valueOf(current), "800", true, !locked,
                text -> {
                    int value = parseInt(text);
                    if (value <= 0) {
                        value = 800;
                    }
                    if (config != null) {
                        config.setVerifyDeviationMs(value);
                    }
                    if (globalEdit) {
                        DdGlobalConfig.put(code, String.valueOf(value));
                    } else if (config != null) {
                        config.save(accountId);
                    }
                    notifyDdHost();
                });
        if (row instanceof LinearLayout) {
            LinearLayout line = (LinearLayout) row;
            if (locked) {
                applyLockedAppearance(line);
            }
            if (!globalEdit && hasGlobal) {
                boolean independent = !inheriting;
                TextView tag = inlineTag(independent ? "独立" : "跟随",
                        independent ? 0xFFA86400 : 0xFF1A9E5C,
                        independent ? 0xFFFFF8E6 : 0xFFEEF9F2);
                tag.setOnClickListener(v -> toggleInheritCode(code));
                attachTagAtRowEnd(line, tag);
            }
        }
        card.addView(row);
        content.addView(card);

        TextView syncHint = new TextView(this);
        syncHint.setText("能量明细来自支付宝森林能量动态，拉取后写入钉钉 energy 日志；只读取，不执行森林任务。");
        syncHint.setTextColor(UiKit.TEXT_SECONDARY);
        syncHint.setTextSize(12);
        syncHint.setLineSpacing(0, 1.35f);
        syncHint.setPadding(0, UiKit.dp(this, 12), 0, UiKit.dp(this, 6));
        content.addView(syncHint);

        LinearLayout syncCard = UiKit.card(this);
        syncCard.addView(UiKit.buttonRow(this, new String[]{"同步支付宝能量明细"},
                index -> requestEnergySync()));
        energySyncStatus = new TextView(this);
        energySyncStatus.setText(energySyncPending ? "正在同步支付宝能量明细…"
                : "点击按钮从支付宝拉取能量到账记录");
        energySyncStatus.setTextColor(UiKit.TEXT_SECONDARY);
        energySyncStatus.setTextSize(12);
        energySyncStatus.setPadding(UiKit.dp(this, 16), UiKit.dp(this, 10),
                UiKit.dp(this, 16), UiKit.dp(this, 14));
        syncCard.addView(energySyncStatus);
        content.addView(syncCard);

        if (!globalEdit) {
            TextView statsHead = new TextView(this);
            statsHead.setText("今日核贴结果");
            statsHead.setTextColor(UiKit.TEXT_SECONDARY);
            statsHead.setTextSize(12);
            statsHead.setPadding(UiKit.dp(this, 4), UiKit.dp(this, 14),
                    0, UiKit.dp(this, 4));
            content.addView(statsHead);

            verifyStatsView = new TextView(this);
            verifyStatsView.setTextColor(UiKit.TEXT_SECONDARY);
            verifyStatsView.setTextSize(12);
            verifyStatsView.setLineSpacing(0, 1.35f);
            verifyStatsView.setPadding(0, 0, 0, UiKit.dp(this, 6));
            content.addView(verifyStatsView);

            verifyGroupListContainer = new LinearLayout(this);
            verifyGroupListContainer.setOrientation(LinearLayout.VERTICAL);
            content.addView(verifyGroupListContainer);
            buildVerifyStats();
        }
    }

    private void buildVerifyStats() {
        if (verifyStatsView == null || verifyGroupListContainer == null || config == null
                || globalEdit) {
            return;
        }
        if (!isCurrentAccountConfig()) {
            verifyStatsView.setText("核贴统计只展示当前登录账号。");
            verifyGroupListContainer.removeAllViews();
            return;
        }
        long selfUid = 0L;
        try {
            selfUid = DdAccount.load().optLong("uid", 0L);
        } catch (Throwable ignored) {
        }
        List<DdVerifyStats.Group> stats = DdVerifyStats.today(
                new ArrayList<>(config.getGroups()), selfUid,
                config.getVerifyDeviationMs(), String.valueOf(selfUid), verifyAlipayUid);
        int total = 0;
        int energy = 0;
        int confirmed = 0;
        int unconfirmedEnergy = 0;
        int failed = 0;
        for (DdVerifyStats.Group stat : stats) {
            total += stat.totalCount;
            energy += stat.totalEnergy;
            confirmed += stat.confirmedCount;
            unconfirmedEnergy += stat.unconfirmedEnergy;
            failed += stat.failedCount;
        }
        verifyStatsView.setText("今日收到贴贴" + total + "条，能量" + energy
                + "g，已确认" + confirmed + "条，未确认" + unconfirmedEnergy
                + "g，失败" + failed + "条。");
        verifyGroupListContainer.removeAllViews();
        if (stats.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("暂无收到贴贴记录。");
            empty.setTextColor(UiKit.TEXT_SECONDARY);
            empty.setTextSize(13);
            empty.setPadding(UiKit.dp(this, 16), UiKit.dp(this, 14),
                    UiKit.dp(this, 16), UiKit.dp(this, 14));
            LinearLayout card = UiKit.card(this);
            card.addView(empty);
            verifyGroupListContainer.addView(card);
            return;
        }
        for (DdVerifyStats.Group stat : stats) {
            LinearLayout card = UiKit.card(this);
            TextView head = new TextView(this);
            head.setText(stat.name + " · 共" + stat.totalCount + "条/" + stat.totalEnergy + "g");
            head.setTextColor(UiKit.TEXT_PRIMARY);
            head.setTextSize(14);
            head.setTypeface(null, android.graphics.Typeface.BOLD);
            head.setPadding(UiKit.dp(this, 14), UiKit.dp(this, 12),
                    UiKit.dp(this, 14), UiKit.dp(this, 6));
            card.addView(head);
            boolean first = true;
            for (DdVerifyStats.Member member : stat.members) {
                if (!first) {
                    card.addView(UiKit.divider(this));
                }
                first = false;
                final DdVerifyStats.Member finalMember = member;
                card.addView(UiKit.valueRow(this, member.name,
                        "已贴" + member.events.size() + "条 · 未确认"
                                + member.unconfirmedCount + "条 · 失败" + member.failedCount + "条",
                        "明细 ›", () -> showVerifyEvents(finalMember)));
            }
            verifyGroupListContainer.addView(card);
        }
    }

    private void showVerifyEvents(DdVerifyStats.Member member) {
        List<DdVerifyStats.Event> events = new ArrayList<>(member.events);
        Collections.sort(events, (a, b) -> Long.compare(a.time, b.time));
        SimpleDateFormat format = new SimpleDateFormat("HH:mm:ss.SSS", Locale.getDefault());
        StringBuilder sb = new StringBuilder();
        sb.append(member.name).append("\n\n");
        for (DdVerifyStats.Event event : events) {
            String time = event.time > 0L ? format.format(new Date(event.time)) : "--:--:--";
            String status = event.confirmed ? "已确认" : (event.failed ? "失败" : "未确认");
            sb.append(time).append("  ").append(event.energy).append("g  ")
                    .append(status).append("\n");
        }
        new AlertDialog.Builder(this)
                .setTitle("核贴明细")
                .setMessage(sb.toString())
                .setPositiveButton("关闭", null)
                .show();
    }

    private void requestEnergySync() {
        if (energySyncPending) {
            ToastUtil.show(this, "正在同步，请稍候");
            return;
        }
        energySyncPending = true;
        if (energySyncStatus != null) {
            energySyncStatus.setText("正在同步支付宝能量明细…");
        }
        try {
            Intent intent = new Intent(ACTION_ALIPAY_ENERGY_DYNAMIC);
            intent.setPackage(ALIPAY_PACKAGE);
            sendBroadcast(intent);
        } catch (Throwable t) {
            energySyncPending = false;
            if (energySyncStatus != null) {
                energySyncStatus.setText("同步请求发送失败");
            }
            ToastUtil.show(this, "同步请求发送失败");
            return;
        }
        if (energySyncTimeout != null) {
            energySyncHandler.removeCallbacks(energySyncTimeout);
        }
        energySyncTimeout = () -> {
            if (energySyncPending) {
                energySyncPending = false;
                if (energySyncStatus != null) {
                    energySyncStatus.setText("同步超时：请确认支付宝已启动并已登录，且模块已启用支付宝作用域");
                }
            }
        };
        energySyncHandler.postDelayed(energySyncTimeout, 30000L);
    }

    private void handleEnergySyncResult(Intent intent) {
        energySyncPending = false;
        if (energySyncTimeout != null) {
            energySyncHandler.removeCallbacks(energySyncTimeout);
        }
        if (!intent.getBooleanExtra("success", false)) {
            String message = intent.getStringExtra("message");
            String text = TextUtils.isEmpty(message) ? "支付宝数据同步失败" : message;
            if (energySyncStatus != null) {
                energySyncStatus.setText(text);
            }
            ToastUtil.show(this, text);
            return;
        }
        final int fetched = intent.getIntExtra("lines", 0);
        verifyAlipayUid = intent.getStringExtra("uid") == null
                ? "" : intent.getStringExtra("uid").trim();
        if (energySyncStatus != null) {
            energySyncStatus.setText("支付宝新增 " + fetched + " 条，正在写入钉钉日志…");
        }
        final int keepDays = logKeepDays();
        new Thread(() -> {
            int appended = 0;
            try {
                appended = DdEnergyLogSync.sync(keepDays);
            } catch (Throwable ignored) {
            }
            final int added = appended;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                if (energySyncStatus != null) {
                    energySyncStatus.setText("支付宝新增 " + fetched + " 条，钉钉侧追加 " + added + " 条");
                }
                buildVerifyStats();
                ToastUtil.show(this, "支付宝新增" + fetched + "条，钉钉侧追加" + added + "条");
            });
        }, "dd-energy-sync").start();
    }

    private int logKeepDays() {
        ModelField<?> field = config == null ? null : config.get(DdConfigV2.F_LOG_KEEP_DAYS);
        Object value = field == null ? null : field.getValue();
        return value instanceof Number ? Math.max(0, ((Number) value).intValue()) : 2;
    }

    private View buildFieldRow(final ModelField<?> field) {
        String type = field.getType() == null ? "" : field.getType();
        String title = field.getName();
        String desc = field.getDescription();
        String code = field.getCode();
        boolean hasGlobal = DdGlobalConfig.get(code) != null;
        boolean inheriting = !globalEdit && hasGlobal
                && DdGlobalConfig.isInherit(accountId, code);
        boolean locked = !globalEdit && inheriting;
        View row;

        switch (type) {
            case "BOOLEAN":
                row = UiKit.switchRow(this, title, desc, Boolean.TRUE.equals(field.getValue()),
                        !locked, checked -> {
                            field.setConfigValue(String.valueOf(checked));
                            onFieldChanged(field);
                            // 改值后立即重画当前字段页并保留滚动位置（为以后父子显隐联动做好刷新）
                            renderFieldsKeepingScroll(currentModule);
                        });
                break;
            case "INTEGER":
                row = UiKit.inputRow(this, title, desc, field.getConfigValue(), "请输入", true,
                        !locked, text -> {
                            field.setConfigValue(text);
                            onFieldChanged(field);
                        });
                break;
            case "CHOICE":
                if (DdConfigV2.F_REMIND_MODE.equals(code)) {
                    row = buildInlineChoiceRow(field, locked);
                } else {
                    row = UiKit.valueRow(this, title, desc, choiceLabel(field),
                            locked ? null : () -> chooseField(field));
                }
                break;
            case "STRING":
                if (isReminderTemplate(code)) {
                    // 钉钉 5 条提醒文案保持原本的新窗体编辑
                    row = UiKit.valueRow(this, title, desc,
                            TextUtils.isEmpty(field.getConfigValue()) ? "未设置" : field.getConfigValue(),
                            locked ? null : () -> editTextField(field));
                } else {
                    // 4 个提醒时间范围：行内输入（标准 1/3 框）
                    row = UiKit.inputRow(this, title, desc, field.getConfigValue(), "如 13:00-23:00",
                            false, !locked, text -> {
                                field.setConfigValue(text);
                                onFieldChanged(field);
                            });
                }
                break;
            case "LIST":
                if (DdConfigV2.F_EXEC_AT_TIMES.equals(code)) {
                    // 定时执行(关闭:-1)：时间列表会较长，用宽框行（左字段名 + 右侧输入框占满剩余宽度）
                    row = UiKit.wideInputRow(this, title, "如 0650,2350；关闭填 -1",
                            field.getConfigValue(), false, !locked, text -> {
                                field.setConfigValue(text);
                                onFieldChanged(field);
                            });
                } else {
                    row = UiKit.valueRow(this, title, desc,
                            TextUtils.isEmpty(field.getConfigValue()) ? "未设置" : field.getConfigValue(),
                            locked ? null : () -> editTextField(field));
                }
                break;
            case "MULTIPLY_INTEGER":
                row = UiKit.valueRow(this, title, desc,
                        TextUtils.isEmpty(field.getConfigValue()) ? "未设置" : field.getConfigValue(),
                        locked ? null : () -> editTextField(field));
                break;
            default:
                row = UiKit.valueRow(this, title, desc, field.getConfigValue(), null);
                break;
        }

        if (row instanceof LinearLayout) {
            LinearLayout line = (LinearLayout) row;
            if (locked) {
                applyLockedAppearance(line);
            }
            if (!globalEdit && hasGlobal) {
                boolean independent = !inheriting;
                TextView tag = inlineTag(independent ? "独立" : "跟随",
                        independent ? 0xFFA86400 : 0xFF1A9E5C,
                        independent ? 0xFFFFF8E6 : 0xFFEEF9F2);
                tag.setOnClickListener(v -> toggleInherit(field));
                attachTagAtRowEnd(line, tag);
            }
        }
        return row;
    }

    /** GR 提醒页的“浇水 | 提醒群列表”入口：全局/账号都有，按现有 WATER 群块跟随状态只读或可选。 */
    private void addWaterRemindGroupRow() {
        if (globalEdit) {
            ensureGlobalGroupConfig();
        }
        final DdConfigV2 groupConfig = currentGroupConfig();
        if (groupConfig == null) {
            return;
        }
        final Map<String, String> candidates = new LinkedHashMap<>(mergedGroups());
        final boolean editable = globalEdit
                || !groupFieldInheriting(DdGroupBlocks.GF_WATER_REMIND);
        final Set<String> selected = new LinkedHashSet<>(groupConfig.getRemindWaterGroups());
        int visible = 0;
        for (String cid : selected) {
            if (candidates.containsKey(cid)) {
                visible++;
            }
        }
        LinearLayout card = UiKit.card(this);
        View row = UiKit.valueRow(this, "浇水 | 提醒群列表",
                "浇水未浇够提醒的目标群；选群不会立即发送",
                "已设置数：" + visible + (editable ? "  进入 ›" : ""),
                editable ? () -> {
                    Map<String, Integer> initial = new LinkedHashMap<>();
                    for (String cid : selected) {
                        if (globalEdit || candidates.containsKey(cid)) {
                            initial.put(cid, 0);
                        }
                    }
                    DdGroupPickerDialog.show(this, "浇水 | 提醒群列表",
                            candidates, initial, false, chosen -> {
                                DdConfigV2 cfg = currentGroupConfig();
                                if (cfg == null) {
                                    return;
                                }
                                cfg.getRemindWaterGroups().clear();
                                cfg.getRemindWaterGroups().addAll(chosen.keySet());
                                if (globalEdit) {
                                    currentGroupBlock = DdGroupBlocks.WATER;
                                    saveGlobalGroupBlock(DdGroupBlocks.WATER);
                                } else {
                                    config.save(accountId);
                                    notifyDdHost();
                                }
                                renderFields(MODULE_REMIND);
                            });
                } : null);
        if (row instanceof LinearLayout) {
            attachGroupFieldScopeTag((LinearLayout) row, DdGroupBlocks.GF_WATER_REMIND);
        }
        card.addView(row);
        content.addView(card);
    }

    /** 钉钉 5 条提醒文案：保持原本新窗体编辑，不参与行内化 */
    private boolean isReminderTemplate(String code) {
        return DdConfigV2.F_NO_MESSAGE_TEMPLATE.equals(code)
                || DdConfigV2.F_EMOTION_SHORTFALL_TEMPLATE.equals(code)
                || DdConfigV2.F_REMIND_LIKE_TEMPLATE.equals(code)
                || DdConfigV2.F_REMIND_BE_TEMPLATE.equals(code)
                || DdConfigV2.F_REMIND_WATER_TEMPLATE.equals(code);
    }

    /** 群成员提醒方式：行内二选一（逐一提醒 / 统一提醒），不再弹窗 */
    private View buildInlineChoiceRow(final ModelField<?> field, boolean locked) {
        LinearLayout row = UiKit.row(this);
        row.addView(UiKit.titleBlock(this, field.getName(), field.getDescription()),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Object key = field.getExpandKey();
        if (!(key instanceof String[])) {
            return row;
        }
        final String[] options = (String[]) key;
        final int selected = field.getValue() instanceof Number
                ? ((Number) field.getValue()).intValue() : 0;
        LinearLayout choices = new LinearLayout(this);
        choices.setOrientation(LinearLayout.HORIZONTAL);
        choices.setGravity(android.view.Gravity.CENTER_VERTICAL);
        for (int i = 0; i < options.length; i++) {
            final int idx = i;
            TextView tv = new TextView(this);
            tv.setText(options[i]);
            tv.setTextSize(12.5f);
            tv.setPadding(UiKit.dp(this, 8), UiKit.dp(this, 4), UiKit.dp(this, 8), UiKit.dp(this, 4));
            if (i == selected) {
                tv.setTextColor(0xFF1989FA);
                tv.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
                tv.setBackgroundResource(R.drawable.st_bg_tag);
            } else {
                tv.setTextColor(UiKit.TEXT_SECONDARY);
            }
            if (!locked) {
                tv.setOnClickListener(v -> {
                    field.setConfigValue(String.valueOf(idx));
                    onFieldChanged(field);
                    renderFieldsKeepingScroll(currentModule);
                });
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) {
                lp.leftMargin = UiKit.dp(this, 6);
            }
            choices.addView(tv, lp);
        }
        row.addView(choices);
        return row;
    }

    private String choiceLabel(ModelField<?> field) {
        Object key = field.getExpandKey();
        if (key instanceof String[]) {
            String[] options = (String[]) key;
            int index = field.getValue() instanceof Number
                    ? ((Number) field.getValue()).intValue() : 0;
            if (index >= 0 && index < options.length) {
                return options[index] + " ›";
            }
        }
        return field.getConfigValue() + " ›";
    }

    private void chooseField(final ModelField<?> field) {
        Object key = field.getExpandKey();
        if (!(key instanceof String[])) {
            return;
        }
        String[] options = (String[]) key;
        int selected = field.getValue() instanceof Number
                ? ((Number) field.getValue()).intValue() : 0;
        new AlertDialog.Builder(this)
                .setTitle(field.getName())
                .setSingleChoiceItems(options, selected, (dialog, which) -> {
                    field.setConfigValue(String.valueOf(which));
                    onFieldChanged(field);
                    dialog.dismiss();
                    renderFieldsKeepingScroll(currentModule);
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void editTextField(final ModelField<?> field) {
        StringDialog.showEditDialog(this, field.getName(), field, null, () -> {
            onFieldChanged(field);
            renderFieldsKeepingScroll(currentModule);
        });
    }

    private void toggleInherit(final ModelField<?> field) {
        toggleInheritCode(field.getCode());
    }

    private void toggleInheritCode(String code) {
        if (globalEdit) {
            return;
        }
        boolean inheriting = DdGlobalConfig.isInherit(accountId, code);
        if (inheriting) {
            DdGlobalConfig.setInherit(accountId, code, false);
            // 当前内存里已是全局值，先保存成独立值，再允许编辑
            if (config != null) {
                config.save(accountId);
            }
            ToastUtil.show(this, "已设为独立，可以单独修改");
        } else {
            DdGlobalConfig.setInherit(accountId, code, true);
            config = DdConfigV2.load(accountId);
            if (config != null) {
                config.save(accountId);
            }
            ToastUtil.show(this, "已恢复跟随全局");
        }
        notifyDdHost();
        renderFields(currentModule);
    }

    private void onFieldChanged(final ModelField<?> field) {
        if (globalEdit) {
            DdGlobalConfig.put(field.getCode(), field.getConfigValue());
        } else if (config != null) {
            config.save(accountId);
        }
        notifyDdHost();
    }

    private void notifyDdHost() {
        try {
            Intent intent = new Intent(DdHostEntry.ACTION_RELOAD);
            intent.setPackage(DdHostEntry.PACKAGE_NAME);
            sendBroadcast(intent);
        } catch (Throwable ignored) {
        }
    }

    private TextView inlineTag(String text, int color, int bg) {
        TextView tag = new TextView(this);
        tag.setText(text);
        tag.setTextSize(9.5f);
        tag.setTextColor(color);
        GradientDrawable d = new GradientDrawable();
        d.setColor(bg);
        d.setStroke(UiKit.dp(this, 1), color);
        d.setCornerRadius(UiKit.dp(this, 4));
        tag.setBackground(d);
        tag.setPadding(UiKit.dp(this, 4), 0, UiKit.dp(this, 4), 0);
        tag.setIncludeFontPadding(false);
        return tag;
    }


    /** 与支付宝侧一致：标签放在整行最右侧，不挤在标题后面。 */
    private View attachTagAtRowEnd(LinearLayout row, TextView tag) {
        if (row == null || tag == null) {
            return row;
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = UiKit.dp(this, 6);
        lp.gravity = Gravity.CENTER_VERTICAL;
        row.addView(tag, lp);
        return row;
    }

    /**
     * 对齐支付宝 applyLockedAppearance：跟随全局的字段标题变灰、控件/值统一降低透明度；
     * 独立、强独字段不调用，保持正常颜色。
     */
    private void applyLockedAppearance(View row) {
        if (row == null) {
            return;
        }
        UiKit.applyLockedRowAppearance(row);
    }

    private void tintLockedTitle(View view) {
        if (view == null) {
            return;
        }
        if (view instanceof TextView) {
            ((TextView) view).setTextColor(0xFF8A8F99);
            return;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                tintLockedTitle(group.getChildAt(i));
            }
        }
    }

    private void tintLockedContent(View view, View titleHost) {
        if (view == null || view == titleHost) {
            return;
        }
        if (view instanceof android.widget.Switch
                || view instanceof EditText
                || view instanceof android.widget.RadioGroup
                || view instanceof android.widget.RadioButton
                || view instanceof TextView) {
            view.setAlpha(0.55f);
            return;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                tintLockedContent(group.getChildAt(i), titleHost);
            }
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!globalEdit && isCurrentAccountConfig()) {
            requestGroupRefreshQuiet();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (!globalEdit) {
            saveAccountGroupsNow();
        }
    }

    @Override
    protected void onDestroy() {
        unregisterMembersReceiver();
        unregisterEnergyReceiver();
        super.onDestroy();
    }

    /**
     * 切换页面层级：先记住旧屏滚动位置；进入下一级页面一律从顶部开始，只有返回上一级才恢复离开时的位置。
     * 同一层级内重绘不经过这里，保持原有行为。
     */
    private void switchLevel(int newLevel) {
        if (newLevel == level) {
            return;
        }
        boolean back = newLevel < level;
        if (scrollView != null) {
            levelScrollY.put(level, scrollView.getScrollY());
        }
        level = newLevel;
        if (scrollView != null) {
            Integer saved = back ? levelScrollY.get(newLevel) : null;
            final int y = saved == null ? 0 : saved;
            scrollView.post(() -> scrollView.scrollTo(0, y));
        }
    }

    @Override
    public void onBackPressed() {
        if (level == LEVEL_MEMBERS && MODULE_EMOTION.equals(currentModule)) {
            renderEmotionSettings();
            return;
        }
        if (level == LEVEL_MEMBERS && MODULE_BE.equals(currentModule)) {
            renderBeSettings();
            return;
        }
        if (level == LEVEL_WATER_GROUP && MODULE_WATER.equals(currentModule)) {
            renderFields(MODULE_WATER);
            return;
        }
        if (level == LEVEL_MEMBERS && MODULE_TA.equals(currentModule)) {
            renderTaSettings();
            return;
        }
        if (level == LEVEL_FIELDS) {
            renderModules();
            return;
        }
        super.onBackPressed();
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        if (globalEdit) {
            MenuItem item = menu.add(0, MENU_GROUP_SOURCE, 0, "群筛选");
            item.setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
        }
        return super.onCreateOptionsMenu(menu);
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            onBackPressed();
            return true;
        }
        if (item.getItemId() == MENU_GROUP_SOURCE) {
            showGlobalGroupSourceDialog();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }
}
