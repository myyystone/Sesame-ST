package io.github.stone.sesame.ui;

import android.content.BroadcastReceiver;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.CheckBox;

import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import io.github.stone.sesame.R;
import io.github.stone.sesame.data.ViewAppInfo;
import io.github.stone.sesame.dingtalk.DdAccount;
import io.github.stone.sesame.dingtalk.DdAccountSwitchConfig;
import io.github.stone.sesame.dingtalk.DdConfig;
import io.github.stone.sesame.dingtalk.DdConfigV2;
import io.github.stone.sesame.dingtalk.DdGlobalConfig;
import io.github.stone.sesame.dingtalk.DdHostEntry;
import io.github.stone.sesame.hook.ApplicationHook;
import io.github.stone.sesame.entity.UserEntity;
import io.github.stone.sesame.data.SettingsStore;
import io.github.stone.sesame.data.TermsConsent;
import io.github.stone.sesame.ui.nativeui.SettingsPage;
import io.github.stone.sesame.ui.nativeui.UiKit;
import io.github.stone.sesame.util.FileUtil;
import io.github.stone.sesame.util.ForestRestrictStore;
import io.github.stone.sesame.util.LogConfig;
import io.github.stone.sesame.util.PermissionUtil;
import io.github.stone.sesame.util.NicknameStore;
import io.github.stone.sesame.util.idMap.UserIdMap;

/**
 * 原生外壳：底部 5 个页签（首页 / 日志 / 配置 / 钉钉 / 设置）。
 * 配置页、日志页已接真实数据；首页与设置页仍是静态样式。
 */
public class NativeShellActivity extends BaseActivity {

    private static final String[] TITLES = {"首页", "日志中心", "配置", "钉钉", "设置"};

    private final View[] pages = new View[5];
    private final View[] navs = new View[5];
    private final ImageView[] icons = new ImageView[5];
    private final TextView[] labels = new TextView[5];

    private int current = -1;

    /** 第 5 个页签的设置页（内嵌，不单开 Activity） */
    private SettingsPage settingsPage;
    private FrameLayout pageContainer;
    private LinearLayout ddContent;
    private boolean storagePermission;

    /** 钉钉账号列表的显示顺序文件（仅界面读取，不影响自动切号顺序） */
    private static final String DD_ACCOUNT_ORDER_FILE = "dd_account_order.json";
    private static final String ALIPAY_PACKAGE = "com.eg.android.AlipayGphone";

    /** 手动直切（ST 账号列表点切号）：等待宿主回执的轮询与结果接收 */
    private final Handler manualSwitchHandler = new Handler(Looper.getMainLooper());
    private BroadcastReceiver manualSwitchResultReceiver;
    private String pendingManualReqId;
    private boolean pendingManualDingTalk;
    private boolean pendingManualLaunchAttempted;
    private boolean pendingManualAck;
    private long pendingManualStartedAt;
    private Runnable manualSwitchTick;

    /** 固定归到「其它日志」的通道，与网页版一致 */
    private static final java.util.List<String> FIXED_OTHER = Arrays.asList(
            "debug", "error", "runtime", "system", "record");

    /** 日志中心分组（原 StHomeActivity.LOG_GROUPS 搬过来）。
     *  第三列是该开关实际写入 log_switch.json 的 key，必须与 Log.java 各通道 isEnabled 的 key 一致。 */
    private static final String[][] LOG_GROUPS = {
            {"forest", "森林", "forest"},
            {"farm", "庄园", "farm"},
            {"stall", "新村", "stall"},
            {"orchard", "农场", "orchard"},
            {"protect", "保护", "protect"},
            {"dodo", "物种", "dodo"},
            {"ocean", "海洋", "ocean"},
            {"sports", "运动", "sports"},
            {"member", "会员", "member"},
            {"friend", "好友", "friend"},
            {"info", "信息", "info"},
            {"system", "系统", "system"},
            {"switchVerify", "切号验证", "switchVerify"},
            {"other", "其他记录", "other"},
            {"record", "全部记录", "record"},
            {"debug", "抓包日志(含小程序数据)", "debug"},
            {"error", "异常日志", "error"},
            {"runtime", "运行日志", "runtime"}
    };


    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // v21162：首次启动先出「使用前请阅读」，同意后才进入首页
        if (!TermsConsent.isAccepted(this)) {
            startActivity(new Intent(this, TermsActivity.class));
            finish();
            return;
        }
        // STT 测试包首次启动：从正式包目录复制一份数据（正式包 CONFIG_SEED_FROM 为空，空操作）
        if (!FileUtil.seedConfigDirectoryIfNeeded()) {
            android.widget.Toast.makeText(this, "STT 首次复制未完成：请授予「所有文件访问」权限后重新打开",
                    android.widget.Toast.LENGTH_LONG).show();
        }
        setContentView(R.layout.activity_native_shell);
        storagePermission = PermissionUtil.checkFilePermissions(this);

        pages[0] = findViewById(R.id.st_page_home);
        pages[1] = findViewById(R.id.st_page_log);
        pages[2] = findViewById(R.id.st_page_config);
        pages[3] = findViewById(R.id.st_page_dd);
        ddContent = findViewById(R.id.st_dd_content);

        navs[0] = findViewById(R.id.st_nav_home);
        navs[1] = findViewById(R.id.st_nav_log);
        navs[2] = findViewById(R.id.st_nav_config);
        navs[3] = findViewById(R.id.st_nav_dd);
        navs[4] = findViewById(R.id.st_nav_settings);

        icons[0] = findViewById(R.id.st_nav_home_icon);
        icons[1] = findViewById(R.id.st_nav_log_icon);
        icons[2] = findViewById(R.id.st_nav_config_icon);
        icons[3] = findViewById(R.id.st_nav_dd_icon);
        icons[4] = findViewById(R.id.st_nav_settings_icon);

        labels[0] = findViewById(R.id.st_nav_home_text);
        labels[1] = findViewById(R.id.st_nav_log_text);
        labels[2] = findViewById(R.id.st_nav_config_text);
        labels[3] = findViewById(R.id.st_nav_dd_text);
        labels[4] = findViewById(R.id.st_nav_settings_text);

        for (int i = 0; i < navs.length; i++) {
            final int index = i;
            if (navs[i] != null) {
                navs[i].setOnClickListener(v -> select(index));
            }
        }

        buildConfigPage();
        buildLogPage();
        buildHomePage();
        buildDdPage();

        int start = 0;
        if (getIntent() != null) {
            start = getIntent().getIntExtra("page", 0);
        }
        registerManualSwitchReceiver();
        select(start);
    }

    private void select(int index) {
        if (index < 0 || index >= pages.length) {
            index = 0;
        }
        // 设置页是嵌在第 5 个页签里的原生页：首次点开才构建，之后只切可见性，没有转场
        if (index == 4 && pages[4] == null) {
            pages[4] = createSettingsPage();
        }
        int selected = color(R.color.st_nav_selected);
        int normal = color(R.color.st_nav_normal);

        for (int i = 0; i < pages.length; i++) {
            if (pages[i] != null) {
                pages[i].setVisibility(i == index ? View.VISIBLE : View.GONE);
            }
            if (icons[i] != null) {
                icons[i].setColorFilter(i == index ? selected : normal, PorterDuff.Mode.SRC_IN);
            }
            if (labels[i] != null) {
                labels[i].setTextColor(i == index ? selected : normal);
            }
        }

        current = index;
        // 抬头只显示当前页名（B 方案），页内不再重复写页名
        setBaseTitle(TITLES[index]);
        setBaseSubtitle(null);

        if (index == 0) {
            startHomeRefresh();
        } else {
            stopHomeRefresh();
        }
        if (index == 4 && settingsPage != null) {
            settingsPage.onShown();
        }
        if (index == 3) {
            buildDdPage();
        }
        if (index == 2) {
            buildConfigPage();
        }
    }

    private View createSettingsPage() {
        if (pageContainer == null) {
            pageContainer = findViewById(R.id.st_page_container);
        }
        settingsPage = new SettingsPage(this);
        settingsPage.setVisibility(View.GONE);
        if (pageContainer != null) {
            pageContainer.addView(settingsPage, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        return settingsPage;
    }

    @Override
    public void onBackPressed() {
        // 设置页二级页：返回键先回设置首页（v21157）
        if (current == 4 && settingsPage != null && settingsPage.handleBack()) {
            return;
        }
        // 与网页版一致：不在首页时返回键回首页，首页再按才退出
        if (current > 0) {
            select(0);
            return;
        }
        super.onBackPressed();
    }

    @Override
    protected void onResume() {
        super.onResume();
        // 授权后返回时补一次复制（正式包空操作；已复制过则直接返回）
        FileUtil.seedConfigDirectoryIfNeeded();
        syncStoragePermission();
        if (current == 0) {
            startHomeRefresh();
        }
        // 从日志详情返回时刷新列表大小/开关（清空日志后大小要跟着变）
        if (current == 1) {
            buildLogPage();
        }
        // 从模块页返回时刷新账号列表（试探解除「森林受限」后标签要跟着消失）
        if (current == 2) {
            buildConfigPage();
        }
        // 从钉钉侧切号返回时重建钉钉页，刷新账号列表与「· 当前登录」标记
        if (current == 3) {
            buildDdPage();
        }
        if (current == 4 && settingsPage != null) {
            settingsPage.onShown();
        }
    }

    /** 检查“所有文件访问”权限：新装首次进入给引导；授权返回后重建页面、隐藏提示条。 */
    private void syncStoragePermission() {
        boolean granted = PermissionUtil.checkFilePermissions(this);
        boolean gained = granted && !storagePermission;
        storagePermission = granted;
        View banner = findViewById(R.id.st_home_perm_banner);
        if (banner != null) {
            banner.setVisibility(granted ? View.GONE : View.VISIBLE);
        }
        if (gained) {
            buildConfigPage();
            buildLogPage();
            refreshHome();
            if (current == 4 && settingsPage != null) {
                settingsPage.onShown();
            }
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        syncStoragePermission();
    }

    @Override
    protected void onPause() {
        super.onPause();
        stopHomeRefresh();
    }

    @Override
    protected void onDestroy() {
        pendingManualReqId = null;
        try {
            manualSwitchHandler.removeCallbacksAndMessages(null);
        } catch (Throwable ignored) {
        }
        if (manualSwitchResultReceiver != null) {
            try {
                unregisterReceiver(manualSwitchResultReceiver);
            } catch (Throwable ignored) {
            }
            manualSwitchResultReceiver = null;
        }
        super.onDestroy();
    }

    @Override
    public String getBaseTitle() {
        return TITLES[current < 0 ? 0 : current];
    }

    @Override
    public String getBaseSubtitle() {
        return null;
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (intent != null) {
            select(intent.getIntExtra("page", 0));
        }
    }

    // ==================== 配置页 ====================

    /** 钉钉页：全局配置 + 钉钉账号列表（进入后是 ST 原生模块页）。 */
    private void buildDdPage() {
        if (ddContent == null) {
            return;
        }
        ddContent.removeAllViews();

        TextView globalHead = new TextView(this);
        globalHead.setText("全局配置");
        globalHead.setTextColor(color(R.color.st_text_secondary));
        globalHead.setTextSize(12);
        globalHead.setPadding(UiKit.dp(this, 4), 0, 0, UiKit.dp(this, 6));
        ddContent.addView(globalHead);

        LinearLayout globalCard = UiKit.card(this);
        String globalEnabled = DdGlobalConfig.get("enabled");
        String globalDesc = "全局总开关：" + ("true".equals(globalEnabled) ? "开" : "关")
                + " · 字段 / 群配置块 / 公共设置";
        LinearLayout globalRow = UiKit.row(this);
        globalRow.addView(UiKit.titleBlock(this, "全局配置", globalDesc),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView sortPill = ddSortPill();
        globalRow.addView(sortPill);
        globalRow.setOnClickListener(v -> openDdConfig(true, null, "全局配置"));
        sortPill.setOnClickListener(v -> showDdAccountOrderDialog());
        globalCard.addView(globalRow);
        ddContent.addView(globalCard);

        LinearLayout.LayoutParams accountHeadParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        accountHeadParams.topMargin = UiKit.dp(this, 14);
        TextView accountHead = new TextView(this);
        accountHead.setText("钉钉账号");
        accountHead.setTextColor(color(R.color.st_text_secondary));
        accountHead.setTextSize(12);
        accountHead.setPadding(UiKit.dp(this, 4), 0, 0, UiKit.dp(this, 6));
        ddContent.addView(accountHead, accountHeadParams);

        Map<String, DdConfigV2> profiles = DdConfigV2.listProfiles();
        LinearLayout accountCard = UiKit.card(this);
        if (profiles.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("尚未发现钉钉账号配置。请在钉钉中登录账号，宿主同步后这里会出现。");
            empty.setTextColor(UiKit.TEXT_SECONDARY);
            empty.setTextSize(13);
            empty.setLineSpacing(0, 1.35f);
            empty.setPadding(UiKit.dp(this, 16), UiKit.dp(this, 14),
                    UiKit.dp(this, 16), UiKit.dp(this, 16));
            accountCard.addView(empty);
        } else {
            Map<String, DdAccountSwitchConfig.Account> byUid = new LinkedHashMap<>();
            for (DdAccountSwitchConfig.Account account : DdAccountSwitchConfig.getAccountSwitchAccounts()) {
                if (account != null && !TextUtils.isEmpty(account.getUid())) {
                    byUid.put(account.getUid(), account);
                }
            }
            List<String> ordered = orderedDdAccountIds(profiles, byUid);
            for (int i = 0; i < ordered.size(); i++) {
                if (i > 0) {
                    accountCard.addView(UiKit.divider(this));
                }
                String id = ordered.get(i);
                DdAccountSwitchConfig.Account account = byUid.get(id);
                String name = account != null && !TextUtils.isEmpty(account.getName())
                        ? account.getName() : "钉钉账号 " + id;
                String mobile = account == null || account.getMobile() == null
                        ? "" : account.getMobile().trim();
                boolean current = isCurrentDdAccount(id);
                View accountRow = ddAccountRow(id, name, mobile, current);
                accountRow.setOnLongClickListener(v -> {
                    showDdAccountLongPress(id, name);
                    return true;
                });
                accountCard.addView(accountRow);
            }
        }
        ddContent.addView(accountCard);
    }

    private List<String> defaultDdAccountOrder(Map<String, DdConfigV2> profiles,
                                               Map<String, DdAccountSwitchConfig.Account> byUid) {
        // 默认顺序不再把当前登录账号放第一：按已有账号配置顺序追加，缺的再按配置文件顺序补
        List<String> ordered = new ArrayList<>();
        for (DdAccountSwitchConfig.Account account : byUid.values()) {
            if (profiles.containsKey(account.getUid()) && !ordered.contains(account.getUid())) {
                ordered.add(account.getUid());
            }
        }
        for (String id : profiles.keySet()) {
            if (!ordered.contains(id)) {
                ordered.add(id);
            }
        }
        return ordered;
    }

    private List<String> orderedDdAccountIds(Map<String, DdConfigV2> profiles,
                                             Map<String, DdAccountSwitchConfig.Account> byUid) {
        List<String> ordered = new ArrayList<>();
        try {
            File f = new File(FileUtil.CONFIG_DIRECTORY_FILE, DD_ACCOUNT_ORDER_FILE);
            if (f.exists()) {
                String text = FileUtil.readFromFile(f);
                if (!TextUtils.isEmpty(text)) {
                    org.json.JSONArray arr = new org.json.JSONObject(text).optJSONArray("order");
                    if (arr != null) {
                        for (int i = 0; i < arr.length(); i++) {
                            String id = arr.optString(i, "");
                            if (profiles.containsKey(id) && !ordered.contains(id)) {
                                ordered.add(id);
                            }
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        for (String id : defaultDdAccountOrder(profiles, byUid)) {
            if (!ordered.contains(id)) {
                ordered.add(id);
            }
        }
        return ordered;
    }

    private void saveDdAccountOrder(List<String> ids) {
        try {
            org.json.JSONArray arr = new org.json.JSONArray();
            for (String id : ids) {
                arr.put(id);
            }
            org.json.JSONObject root = new org.json.JSONObject();
            root.put("order", arr);
            FileUtil.write2File(root.toString(2), new File(FileUtil.CONFIG_DIRECTORY_FILE, DD_ACCOUNT_ORDER_FILE));
        } catch (Throwable ignored) {
        }
    }

    private TextView ddSortPill() {
        TextView tv = new TextView(this);
        tv.setText("排序");
        tv.setTextSize(12.5f);
        tv.setTextColor(Color.parseColor("#1989FA"));
        tv.setBackgroundResource(R.drawable.st_bg_tag);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(10), dp(5), dp(10), dp(5));
        tv.setClickable(true);
        return tv;
    }

    private View ddAccountRow(final String id, final String name,
                              final String mobile, final boolean current) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), dp(12), dp(16), dp(12));
        row.setOnClickListener(v -> openDdConfig(false, id, name));

        TextView tvNick = new TextView(this);
        tvNick.setText(name);
        tvNick.setTextSize(17);
        tvNick.setTypeface(Typeface.DEFAULT_BOLD);
        tvNick.setSingleLine(true);
        tvNick.setEllipsize(TextUtils.TruncateAt.END);
        tvNick.setTextColor(color(R.color.st_text_primary));
        tvNick.setMaxWidth((int) (getResources().getDisplayMetrics().widthPixels * 0.44f));
        row.addView(tvNick, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout meta = new LinearLayout(this);
        meta.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams metaParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        metaParams.leftMargin = dp(12);
        row.addView(meta, metaParams);

        if (!TextUtils.isEmpty(mobile)) {
            TextView tvMobile = new TextView(this);
            tvMobile.setText(mobile);
            tvMobile.setTextSize(13);
            tvMobile.setSingleLine(true);
            tvMobile.setEllipsize(TextUtils.TruncateAt.END);
            tvMobile.setTextColor(Color.parseColor("#323233"));
            meta.addView(tvMobile);
        }

        TextView tvUid = new TextView(this);
        tvUid.setText("UID " + id);
        tvUid.setTextSize(11.5f);
        tvUid.setSingleLine(true);
        tvUid.setTextColor(Color.parseColor("#9B9C9C"));
        meta.addView(tvUid);

        if (current) {
            TextView tag = accountActionPill("当前", Color.parseColor("#1A9E5C"), Color.parseColor("#EEF9F2"));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.leftMargin = dp(8);
            row.addView(tag, lp);
        } else {
            TextView btn = accountActionPill("切号", color(R.color.st_blue), Color.parseColor("#ECF3FE"));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.leftMargin = dp(8);
            btn.setOnClickListener(v -> confirmManualSwitch(true, id, name));
            row.addView(btn, lp);
        }
        return row;
    }

    private TextView accountActionPill(String text, int textColor, int bgColor) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(12f);
        tv.setTextColor(textColor);
        tv.setSingleLine(true);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(9), dp(3), dp(9), dp(3));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(bgColor);
        bg.setCornerRadius(dp(999));
        tv.setBackground(bg);
        return tv;
    }

    private void showDdAccountOrderDialog() {
        final Map<String, DdConfigV2> profiles = DdConfigV2.listProfiles();
        final Map<String, DdAccountSwitchConfig.Account> byUid = new LinkedHashMap<>();
        for (DdAccountSwitchConfig.Account account : DdAccountSwitchConfig.getAccountSwitchAccounts()) {
            if (account != null && !TextUtils.isEmpty(account.getUid())) {
                byUid.put(account.getUid(), account);
            }
        }
        final List<String> work = new ArrayList<>(orderedDdAccountIds(profiles, byUid));
        if (work.isEmpty()) {
            android.widget.Toast.makeText(this, "暂无账号配置", android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        LinearLayout wrapper = new LinearLayout(this);
        wrapper.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(16);
        wrapper.setPadding(pad, dp(8), pad, dp(4));

        TextView hint = new TextView(this);
        hint.setText("仅调整钉钉账号列表显示顺序，不影响自动切号顺序");
        hint.setTextSize(12);
        hint.setTextColor(color(R.color.st_text_secondary));
        hint.setPadding(0, 0, 0, dp(6));
        wrapper.addView(hint);

        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(container);
        wrapper.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final Runnable[] refill = new Runnable[1];
        refill[0] = () -> {
            container.removeAllViews();
            for (int i = 0; i < work.size(); i++) {
                final int index = i;
                String uid = work.get(i);
                DdAccountSwitchConfig.Account account = byUid.get(uid);
                String nick = account != null && !TextUtils.isEmpty(account.getName())
                        ? account.getName() : "钉钉账号 " + uid;
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(0, dp(7), 0, dp(7));

                TextView name = new TextView(this);
                name.setText((i + 1) + ". " + nick);
                name.setTextSize(15);
                name.setTextColor(color(R.color.st_text_primary));
                name.setSingleLine(true);
                name.setEllipsize(TextUtils.TruncateAt.END);
                row.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                TextView up = orderButton("↑");
                up.setAlpha(i > 0 ? 1f : 0.3f);
                up.setEnabled(i > 0);
                up.setOnClickListener(v -> {
                    if (index > 0) {
                        String t = work.remove(index);
                        work.add(index - 1, t);
                        refill[0].run();
                    }
                });
                LinearLayout.LayoutParams upLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                upLp.leftMargin = dp(6);
                row.addView(up, upLp);

                TextView down = orderButton("↓");
                down.setAlpha(i < work.size() - 1 ? 1f : 0.3f);
                down.setEnabled(i < work.size() - 1);
                down.setOnClickListener(v -> {
                    if (index < work.size() - 1) {
                        String t = work.remove(index);
                        work.add(index + 1, t);
                        refill[0].run();
                    }
                });
                LinearLayout.LayoutParams downLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                downLp.leftMargin = dp(6);
                row.addView(down, downLp);

                container.addView(row);
            }
        };
        refill[0].run();

        new AlertDialog.Builder(this)
                .setTitle("钉钉账号显示顺序")
                .setView(wrapper)
                .setNegativeButton("取消", null)
                .setPositiveButton("保存", (dialog, which) -> {
                    saveDdAccountOrder(work);
                    buildDdPage();
                })
                .show();
    }

    private void confirmManualSwitch(final boolean dingTalk, final String uid, final String name) {
        String account = "";
        try {
            if (dingTalk) {
                for (DdAccountSwitchConfig.Account a : DdAccountSwitchConfig.getAccountSwitchAccounts()) {
                    if (a != null && uid.equals(a.getUid()) && !TextUtils.isEmpty(a.getMobile())) {
                        account = a.getMobile();
                        break;
                    }
                }
            } else {
                UserIdMap.loadSelf(uid);
                UserEntity ue = UserIdMap.get(uid);
                if (ue != null && ue.getAccount() != null) {
                    account = ue.getAccount();
                }
            }
        } catch (Throwable ignored) {
        }
        String tail = TextUtils.isEmpty(account) ? ("UID " + uid) : (account + " / UID " + uid);
        new AlertDialog.Builder(this)
                .setTitle("切换账号")
                .setMessage("确定切换到「" + name + "」（" + tail + "）吗？\n"
                        + "切换前会结束当前账号正在运行的任务，再按手动切号方式切换。")
                .setNegativeButton("取消", null)
                .setPositiveButton("确认切换", (dialog, which) -> sendManualSwitchRequest(dingTalk, uid))
                .show();
    }

    private void registerManualSwitchReceiver() {
        if (manualSwitchResultReceiver != null) {
            return;
        }
        manualSwitchResultReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                handleManualSwitchResult(intent);
            }
        };
        IntentFilter filter = new IntentFilter(DdHostEntry.ACTION_MANUAL_SWITCH_RESULT);
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(manualSwitchResultReceiver, filter, Context.RECEIVER_EXPORTED);
            } else {
                registerReceiver(manualSwitchResultReceiver, filter);
            }
        } catch (Throwable t) {
            manualSwitchResultReceiver = null;
        }
    }

    private void sendManualSwitchRequest(final boolean dingTalk, final String uid) {
        if (pendingManualReqId != null) {
            return;
        }
        final String reqId = "ms_" + System.currentTimeMillis();
        pendingManualReqId = reqId;
        pendingManualDingTalk = dingTalk;
        pendingManualLaunchAttempted = false;
        pendingManualAck = false;
        pendingManualStartedAt = System.currentTimeMillis();
        sendManualSwitchBroadcast(dingTalk, uid, reqId);
        android.widget.Toast.makeText(this,
                dingTalk ? "正在切换钉钉账号…" : "正在切换支付宝账号…",
                android.widget.Toast.LENGTH_SHORT).show();
        manualSwitchTick = new Runnable() {
            @Override
            public void run() {
                if (pendingManualReqId == null || !pendingManualReqId.equals(reqId)) {
                    return;
                }
                long now = System.currentTimeMillis();
                if (now - pendingManualStartedAt > 24000L) {
                    pendingManualReqId = null;
                    manualSwitchTick = null;
                    android.widget.Toast.makeText(NativeShellActivity.this,
                            "未收到" + (dingTalk ? "钉钉" : "支付宝") + "响应，请手动打开后再试",
                            android.widget.Toast.LENGTH_LONG).show();
                    return;
                }
                // 给宿主（钉钉/支付宝）收广播回执留足时间：5 秒内没回执才唤起，
                // 避免后台切号因宿主回执稍慢就被拉起界面
                if (!pendingManualAck && !pendingManualLaunchAttempted
                        && now - pendingManualStartedAt >= 5000L) {
                    pendingManualLaunchAttempted = true;
                    try {
                        Intent launch = getPackageManager().getLaunchIntentForPackage(
                                dingTalk ? DdHostEntry.PACKAGE_NAME : ALIPAY_PACKAGE);
                        if (launch != null) {
                            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                            startActivity(launch);
                            android.widget.Toast.makeText(NativeShellActivity.this,
                                    "未收到" + (dingTalk ? "钉钉" : "支付宝")
                                            + "响应，正在唤起后自动切换…",
                                    android.widget.Toast.LENGTH_SHORT).show();
                        }
                    } catch (Throwable ignored) {
                    }
                }
                if (!pendingManualAck) {
                    sendManualSwitchBroadcast(dingTalk, uid, reqId);
                }
                manualSwitchHandler.postDelayed(this, 1000L);
            }
        };
        manualSwitchHandler.postDelayed(manualSwitchTick, 1000L);
    }

    private void sendManualSwitchBroadcast(boolean dingTalk, String uid, String reqId) {
        try {
            Intent intent = new Intent(dingTalk ? DdHostEntry.ACTION_MANUAL_SWITCH
                    : ApplicationHook.ACTION_ALIPAY_MANUAL_SWITCH);
            intent.setPackage(dingTalk ? DdHostEntry.PACKAGE_NAME : ALIPAY_PACKAGE);
            intent.putExtra(DdHostEntry.EXTRA_MANUAL_UID, uid);
            intent.putExtra(DdHostEntry.EXTRA_MANUAL_REQ_ID, reqId);
            sendBroadcast(intent);
        } catch (Throwable ignored) {
        }
    }

    private void handleManualSwitchResult(Intent intent) {
        if (intent == null) {
            return;
        }
        String reqId = intent.getStringExtra(DdHostEntry.EXTRA_MANUAL_REQ_ID);
        if (pendingManualReqId == null || reqId == null || !reqId.equals(pendingManualReqId)) {
            return;
        }
        String status = intent.getStringExtra(DdHostEntry.EXTRA_MANUAL_RESULT_STATUS);
        String message = intent.getStringExtra(DdHostEntry.EXTRA_MANUAL_RESULT_MESSAGE);
        if ("accepted".equals(status)) {
            pendingManualAck = true;
            return;
        }
        pendingManualReqId = null;
        if (manualSwitchTick != null) {
            manualSwitchHandler.removeCallbacks(manualSwitchTick);
            manualSwitchTick = null;
        }
        if (TextUtils.isEmpty(message)) {
            message = "ok".equals(status) ? "切换成功" : "切换失败";
        }
        android.widget.Toast.makeText(this, message, android.widget.Toast.LENGTH_LONG).show();
        if (current == 2) {
            buildConfigPage();
        } else if (current == 3) {
            buildDdPage();
        }
    }

    private void showDdAccountLongPress(final String id, final String name) {
        String[] items = {"复制 ID", "删除该账号配置…"};
        new AlertDialog.Builder(this)
                .setTitle(name + " · " + id)
                .setItems(items, (dialog, which) -> {
                    if (which == 0) {
                        copyAccountId(id);
                    } else {
                        confirmDeleteAccount(id, name, true);
                    }
                })
                .show();
    }

    private void showAlipayAccountLongPress(final String id, final String name) {
        String[] items = {"复制 ID", "删除该账号配置…"};
        new AlertDialog.Builder(this)
                .setTitle(name + " · " + id)
                .setItems(items, (dialog, which) -> {
                    if (which == 0) {
                        copyAccountId(id);
                    } else {
                        confirmDeleteAccount(id, name, false);
                    }
                })
                .show();
    }

    private void copyAccountId(String id) {
        try {
            ClipboardManager manager = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (manager == null) {
                android.widget.Toast.makeText(this, "剪贴板不可用", android.widget.Toast.LENGTH_SHORT).show();
                return;
            }
            manager.setPrimaryClip(ClipData.newPlainText("账号ID", id));
            android.widget.Toast.makeText(this, "已复制 ID：" + id, android.widget.Toast.LENGTH_SHORT).show();
        } catch (Throwable t) {
            android.widget.Toast.makeText(this, "复制 ID 失败", android.widget.Toast.LENGTH_SHORT).show();
        }
    }

    private boolean isCurrentDdAccount(String id) {
        try {
            org.json.JSONObject account = DdAccount.load();
            long uid = account.optLong("uid", 0L);
            String userId = account.optString("userId", "").trim();
            return (uid > 0L && id.equals(String.valueOf(uid)))
                    || (!userId.isEmpty() && id.equals(userId));
        } catch (Throwable ignored) {
            return false;
        }
    }

    private boolean isCurrentAlipayAccount(String id) {
        try {
            String current = UserIdMap.getRealCurrentUid();
            return current != null && current.equals(id);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private void confirmDeleteAccount(final String id, final String name, final boolean dd) {
        if (dd ? isCurrentDdAccount(id) : isCurrentAlipayAccount(id)) {
            android.widget.Toast.makeText(this, "当前登录账号禁止在这里删除", android.widget.Toast.LENGTH_LONG).show();
            return;
        }
        File dir = dd ? DdConfigV2.getUserConfigDirectory(id)
                : new File(FileUtil.CONFIG_DIRECTORY_FILE, id);
        if (!dir.isDirectory() || !id.equals(dir.getName())) {
            android.widget.Toast.makeText(this, "账号配置文件夹不存在", android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        CheckBox backup = new CheckBox(this);
        backup.setText("删除前备份该账号配置文件夹（备份失败则不删除）");
        backup.setChecked(true);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(8), dp(16), dp(8));
        TextView message = new TextView(this);
        message.setText("将删除账号 " + name + "（" + id + "）的配置文件夹：\n"
                + "config/" + id + "/\n\n只删除这个以账号 ID 命名的配置文件夹，"
                + "不删除全局配置、其它账号和日志。当前登录账号禁止删除。");
        message.setTextSize(13);
        message.setLineSpacing(0, 1.25f);
        box.addView(message);
        box.addView(backup);
        new AlertDialog.Builder(this)
                .setTitle("删除账号配置")
                .setView(box)
                .setPositiveButton("删除", (dialog, which) ->
                        performDeleteAccount(id, name, dd, backup.isChecked()))
                .setNegativeButton("取消", null)
                .show();
    }

    private void performDeleteAccount(String id, String name, boolean dd, boolean backup) {
        File dir = dd ? DdConfigV2.getUserConfigDirectory(id)
                : new File(FileUtil.CONFIG_DIRECTORY_FILE, id);
        if (!dir.isDirectory() || !id.equals(dir.getName())) {
            android.widget.Toast.makeText(this, "账号配置文件夹不存在", android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        if (backup) {
            File backupRoot = dd ? new File(DdConfig.getConfigDirectory(), "bak")
                    : FileUtil.getBackupDirectoryFile();
            File dest = new File(backupRoot, "account_" + safeFileName(id) + "_" + stamp());
            if (!copyDirectoryTree(dir, dest)) {
                android.widget.Toast.makeText(this, "备份失败，未删除账号配置",
                        android.widget.Toast.LENGTH_LONG).show();
                return;
            }
        }
        if (!deleteDirectoryTree(dir)) {
            android.widget.Toast.makeText(this, "删除账号配置失败", android.widget.Toast.LENGTH_LONG).show();
            return;
        }
        if (dd) {
            buildDdPage();
        } else {
            buildConfigPage();
        }
        android.widget.Toast.makeText(this, "已删除账号配置：" + name + "（" + id + "）",
                android.widget.Toast.LENGTH_LONG).show();
    }

    private String stamp() {
        return new SimpleDateFormat("yyyyMMdd-HHmmss-SSS", Locale.US).format(new Date());
    }

    private String safeFileName(String value) {
        if (value == null || value.isEmpty()) {
            return "unknown";
        }
        return value.replaceAll("[^0-9A-Za-z_-]", "_");
    }

    private boolean copyDirectoryTree(File from, File to) {
        try {
            if (from == null || !from.isDirectory() || to == null) {
                return false;
            }
            if (!to.exists() && !to.mkdirs()) {
                return false;
            }
            File[] children = from.listFiles();
            if (children == null) {
                return false;
            }
            for (File child : children) {
                File target = new File(to, child.getName());
                if (child.isDirectory()) {
                    if (!copyDirectoryTree(child, target)) {
                        return false;
                    }
                } else if (!FileUtil.copyTo(child, target)) {
                    return false;
                }
            }
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private boolean deleteDirectoryTree(File file) {
        try {
            if (file == null || !file.exists()) {
                return true;
            }
            if (file.isDirectory()) {
                File[] children = file.listFiles();
                if (children != null) {
                    for (File child : children) {
                        if (!deleteDirectoryTree(child)) {
                            return false;
                        }
                    }
                }
            }
            return file.delete();
        } catch (Throwable ignored) {
            return false;
        }
    }

    private void openDdConfig(boolean global, String accountId, String name) {
        Intent intent = new Intent(this, NativeDdConfigActivity.class);
        intent.putExtra(NativeDdConfigActivity.EXTRA_GLOBAL, global);
        if (accountId != null) {
            intent.putExtra(NativeDdConfigActivity.EXTRA_ACCOUNT_ID, accountId);
        }
        if (name != null) {
            intent.putExtra(NativeDdConfigActivity.EXTRA_ACCOUNT_NAME, name);
        }
        startActivity(intent);
    }

    private static final String ACCOUNT_ORDER_FILE = "config_page_account_order.json";


    private List<String> orderedAccountUids() {
        return io.github.stone.sesame.util.AccountOrder.orderedUids();
    }

    private void saveAccountOrder(List<String> uids) {
        try {
            org.json.JSONArray arr = new org.json.JSONArray();
            for (String uid : uids) {
                arr.put(uid);
            }
            org.json.JSONObject root = new org.json.JSONObject();
            root.put("order", arr);
            FileUtil.write2File(root.toString(2), new File(FileUtil.CONFIG_DIRECTORY_FILE, ACCOUNT_ORDER_FILE));
        } catch (Throwable ignored) {
        }
    }

    private void buildConfigPage() {
        View global = findViewById(R.id.st_config_global);
        if (global != null) {
            global.setOnClickListener(v -> {
                Intent intent = new Intent(this, NativeModelConfigActivity.class);
                intent.putExtra(NativeModelConfigActivity.EXTRA_GLOBAL, true);
                intent.putExtra(NativeModelConfigActivity.EXTRA_USER_NAME, "全局配置");
                startActivity(intent);
            });
        }
        View orderBtn = findViewById(R.id.st_config_global_order_btn);
        if (orderBtn != null) {
            orderBtn.setOnClickListener(v -> showAccountOrderDialog());
        }

        LinearLayout box = findViewById(R.id.st_config_accounts);
        TextView empty = findViewById(R.id.st_config_empty);
        if (box == null) {
            return;
        }
        box.removeAllViews();

        int count = 0;
        try {
            String realCurrentUid = UserIdMap.getRealCurrentUid();
            for (String uid : orderedAccountUids()) {
                UserIdMap.loadSelf(uid);
                UserEntity userEntity = UserIdMap.get(uid);
                String nick = userEntity == null ? NicknameStore.get(uid) : userEntity.getShowName();
                if (TextUtils.isEmpty(nick)) {
                    nick = uid;
                }
                String login = (userEntity == null || userEntity.getAccount() == null)
                        ? "" : userEntity.getAccount();
                boolean restricted;
                try {
                    restricted = ForestRestrictStore.readUntil(uid) > System.currentTimeMillis();
                } catch (Throwable t) {
                    restricted = false;
                }
                boolean current = !TextUtils.isEmpty(realCurrentUid) && realCurrentUid.equals(uid);
                if (count > 0) {
                    box.addView(divider());
                }
                box.addView(accountRow(uid, nick, login, restricted, current));
                count++;
            }
        } catch (Throwable ignored) {
        }

        if (empty != null) {
            empty.setVisibility(count == 0 ? View.VISIBLE : View.GONE);
        }
    }

    private void showAccountOrderDialog() {
        final List<String> work = new ArrayList<>(orderedAccountUids());
        if (work.isEmpty()) {
            android.widget.Toast.makeText(this, "暂无账号配置", android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        LinearLayout wrapper = new LinearLayout(this);
        wrapper.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(16);
        wrapper.setPadding(pad, dp(8), pad, dp(4));

        TextView hint = new TextView(this);
        hint.setText("仅调整配置页显示顺序，不影响自动切号顺序");
        hint.setTextSize(12);
        hint.setTextColor(color(R.color.st_text_secondary));
        hint.setPadding(0, 0, 0, dp(6));
        wrapper.addView(hint);

        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(container);
        wrapper.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final Runnable[] refill = new Runnable[1];
        refill[0] = () -> {
            container.removeAllViews();
            for (int i = 0; i < work.size(); i++) {
                final int index = i;
                String uid = work.get(i);
                UserIdMap.loadSelf(uid);
                UserEntity ue = UserIdMap.get(uid);
                String nick = ue == null ? NicknameStore.get(uid) : ue.getShowName();
                if (TextUtils.isEmpty(nick)) {
                    nick = uid;
                }
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(0, dp(7), 0, dp(7));

                TextView name = new TextView(this);
                name.setText((i + 1) + ". " + nick);
                name.setTextSize(15);
                name.setTextColor(color(R.color.st_text_primary));
                name.setSingleLine(true);
                name.setEllipsize(TextUtils.TruncateAt.END);
                row.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                TextView up = orderButton("↑");
                up.setAlpha(i > 0 ? 1f : 0.3f);
                up.setEnabled(i > 0);
                up.setOnClickListener(v -> {
                    if (index > 0) {
                        String t = work.remove(index);
                        work.add(index - 1, t);
                        refill[0].run();
                    }
                });
                LinearLayout.LayoutParams upLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                upLp.leftMargin = dp(6);
                row.addView(up, upLp);

                TextView down = orderButton("↓");
                down.setAlpha(i < work.size() - 1 ? 1f : 0.3f);
                down.setEnabled(i < work.size() - 1);
                down.setOnClickListener(v -> {
                    if (index < work.size() - 1) {
                        String t = work.remove(index);
                        work.add(index + 1, t);
                        refill[0].run();
                    }
                });
                LinearLayout.LayoutParams downLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                downLp.leftMargin = dp(6);
                row.addView(down, downLp);

                container.addView(row);
            }
        };
        refill[0].run();

        new AlertDialog.Builder(this)
                .setTitle("配置页账号顺序")
                .setView(wrapper)
                .setNegativeButton("取消", null)
                .setPositiveButton("保存", (dialog, which) -> {
                    saveAccountOrder(work);
                    buildConfigPage();
                })
                .show();
    }

    private TextView orderButton(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(16);
        tv.setTextColor(Color.parseColor("#1989FA"));
        tv.setGravity(Gravity.CENTER);
        tv.setBackgroundResource(R.drawable.st_bg_tag);
        tv.setPadding(dp(10), dp(3), dp(10), dp(3));
        return tv;
    }

    private View accountRow(String uid, String nick, String login, boolean restricted, boolean current) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), dp(12), dp(16), dp(12));
        row.setOnClickListener(v -> {
            Intent intent = new Intent(this, NativeModelConfigActivity.class);
            intent.putExtra(NativeModelConfigActivity.EXTRA_USER_ID, uid);
            intent.putExtra(NativeModelConfigActivity.EXTRA_USER_NAME, nick);
            startActivity(intent);
        });
        row.setOnLongClickListener(v -> {
            showAlipayAccountLongPress(uid, nick);
            return true;
        });

        TextView tvNick = new TextView(this);
        tvNick.setText(nick);
        tvNick.setTextSize(17);
        tvNick.setTypeface(Typeface.DEFAULT_BOLD);
        tvNick.setSingleLine(true);
        tvNick.setEllipsize(TextUtils.TruncateAt.END);
        tvNick.setTextColor(color(R.color.st_text_primary));
        tvNick.setMaxWidth((int) (getResources().getDisplayMetrics().widthPixels * 0.44f));
        row.addView(tvNick, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout meta = new LinearLayout(this);
        meta.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams metaParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        metaParams.leftMargin = dp(12);
        row.addView(meta, metaParams);

        if (!TextUtils.isEmpty(login) && !login.equals(uid)) {
            TextView tvLogin = new TextView(this);
            tvLogin.setText(login);
            tvLogin.setTextSize(13);
            tvLogin.setSingleLine(true);
            tvLogin.setEllipsize(TextUtils.TruncateAt.END);
            tvLogin.setTextColor(Color.parseColor("#323233"));
            meta.addView(tvLogin);
        }

        TextView tvUid = new TextView(this);
        tvUid.setText(uid);
        tvUid.setTextSize(11.5f);
        tvUid.setSingleLine(true);
        tvUid.setTextColor(Color.parseColor("#9B9C9C"));
        meta.addView(tvUid);

        if (restricted) {
            TextView tag = new TextView(this);
            tag.setText("森林受限中");
            tag.setTextSize(11.5f);
            tag.setTextColor(Color.parseColor("#C2410C"));
            tag.setBackgroundResource(R.drawable.st_bg_tag);
            tag.setGravity(Gravity.CENTER);
            tag.setPadding(dp(6), dp(1), dp(6), dp(1));
            LinearLayout.LayoutParams tagParams = new LinearLayout.LayoutParams(
                    dp(78), ViewGroup.LayoutParams.WRAP_CONTENT);
            tagParams.leftMargin = dp(8);
            row.addView(tag, tagParams);
        }

        if (current) {
            TextView tag = accountActionPill("当前", Color.parseColor("#1A9E5C"), Color.parseColor("#EEF9F2"));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.leftMargin = dp(8);
            row.addView(tag, lp);
        } else {
            TextView btn = accountActionPill("切号", color(R.color.st_blue), Color.parseColor("#ECF3FE"));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.leftMargin = dp(8);
            btn.setOnClickListener(v -> confirmManualSwitch(false, uid, nick));
            row.addView(btn, lp);
        }

        return row;
    }

    // ==================== 日志页 ====================

    private void buildLogPage() {
        LinearLayout box = findViewById(R.id.st_log_groups);
        if (box == null) {
            return;
        }
        box.removeAllViews();

        // 直接用日志目录常量：getRecordLogFile() 会在文件不存在时顺手创建，
        // 导致"只是打开日志页"就凭空多一个空日志文件。
        File dir = FileUtil.LOG_DIRECTORY_FILE;
        String today = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());

        java.util.List<String[]> commonList = new java.util.ArrayList<>();
        java.util.List<String[]> otherList = new java.util.ArrayList<>();
        for (String[] group : LOG_GROUPS) {
            if (group == null || group.length < 3) {
                continue;
            }
            boolean enabled = isLogEnabled(group[0], group[2]);
            if (!FIXED_OTHER.contains(group[0]) && enabled) {
                commonList.add(group);
            } else {
                otherList.add(group);
            }
        }
        java.util.Collections.sort(otherList, (a, b) -> {
            boolean ea = isLogEnabled(a[0], a[2]);
            boolean eb = isLogEnabled(b[0], b[2]);
            if (ea == eb) {
                return 0;
            }
            return ea ? -1 : 1;
        });

        box.addView(logGroupCard("常用日志", commonList, dir, today, true));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(10);
        box.addView(logGroupCard("其它日志", otherList, dir, today, false), params);
        addDdLogGroup(box, today);
    }

    private static final String[][] DD_LOG_GROUPS = {
            {"water", "执行结果(要情)"},
            {"record", "过程记录(记录)"},
            {"energy", "能量"},
            {"runtime", "运行详情(运行)"},
            {"debug", "抓包"}
    };

    private void addDdLogGroup(LinearLayout box, String today) {
        boolean open = getSharedPreferences("st_log_ui", MODE_PRIVATE)
                .getBoolean("log_open_dd", true);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.st_bg_card);
        card.addView(UiKit.groupHeader(this, "钉钉", DD_LOG_GROUPS.length, " 项", open, () -> {
            getSharedPreferences("st_log_ui", MODE_PRIVATE)
                    .edit().putBoolean("log_open_dd", !open).apply();
            buildLogPage();
        }));
        if (open) {
            for (int i = 0; i < DD_LOG_GROUPS.length; i++) {
                if (i > 0) {
                    card.addView(divider());
                }
                String key = DD_LOG_GROUPS[i][0];
                String name = DD_LOG_GROUPS[i][1];
                long size = 0L;
                try {
                    File f = new File(DdConfig.getLogDirectory(), key + "." + today + ".log");
                    if (f.exists()) {
                        size = f.length();
                    }
                } catch (Throwable ignored) {
                }
                card.addView(ddLogRow(key, name, size));
            }
        }
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(10);
        box.addView(card, params);
    }

    private View ddLogRow(final String key, String name, long size) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(24), dp(6), dp(12), dp(6));
        row.setOnClickListener(v -> {
            Intent intent = new Intent(this, LogDetailActivity.class);
            intent.putExtra("key", key);
            intent.putExtra("name", "钉钉-" + name);
            intent.putExtra("dd", true);
            startActivity(intent);
        });
        TextView tvName = new TextView(this);
        tvName.setText(name);
        tvName.setTextSize(14.5f);
        tvName.setTextColor(color(R.color.st_text_primary));
        row.addView(tvName, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView tvSize = new TextView(this);
        tvSize.setText(formatSize(size));
        tvSize.setTextSize(12);
        tvSize.setTextColor(color(R.color.st_text_secondary));
        LinearLayout.LayoutParams sizeParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sizeParams.rightMargin = dp(10);
        row.addView(tvSize, sizeParams);
        TextView arrow = new TextView(this);
        arrow.setText("›");
        arrow.setTextSize(16);
        arrow.setTextColor(Color.parseColor("#C8C9CC"));
        row.addView(arrow);
        return row;
    }

    private View logGroupCard(String title, java.util.List<String[]> items,
                              File dir, String today, final boolean isCommon) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.st_bg_card);

        final boolean open = logGroupOpen(isCommon);

        // 与设置页统一：左侧蓝色竖条的一级分组头（web .ghead）
        LinearLayout header = io.github.stone.sesame.ui.nativeui.UiKit.groupHeader(
                this, title, items.size(), " 项", open, () -> {
                    setLogGroupOpen(isCommon, !logGroupOpen(isCommon));
                    buildLogPage();
                });

        card.addView(header);

        if (open) {
            int index = 0;
            for (String[] group : items) {
                String key = group[0];
                String name = group[1];
                String cfgKey = group[2];
                long size = 0L;
                try {
                    File f = new File(dir, key + "." + today + ".log");
                    if (f.exists()) {
                        size = f.length();
                    }
                } catch (Throwable ignored) {
                }
                if (index > 0) {
                    card.addView(divider());
                }
                card.addView(logRow(key, name, cfgKey, size, isLogEnabled(key, cfgKey)));
                index++;
            }
        }

        return card;
    }

    private boolean logGroupOpen(boolean isCommon) {
        return getSharedPreferences("st_log_ui", MODE_PRIVATE)
                .getBoolean(isCommon ? "log_open_common" : "log_open_other", true);
    }

    private void setLogGroupOpen(boolean isCommon, boolean open) {
        getSharedPreferences("st_log_ui", MODE_PRIVATE)
                .edit().putBoolean(isCommon ? "log_open_common" : "log_open_other", open).apply();
    }

    private boolean isLogEnabled(String key, String cfgKey) {
        if ("debug".equals(key)) {
            try {
                return SettingsStore.getDebugMode() != null && SettingsStore.getDebugMode().getValue();
            } catch (Throwable t) {
                return false;
            }
        }
        try {
            return LogConfig.isEnabled(cfgKey);
        } catch (Throwable t) {
            return false;
        }
    }

    private View logRow(final String key, String name, final String cfgKey, long size, boolean enabled) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(24), dp(6), dp(12), dp(6));
        row.setOnClickListener(v -> {
            Intent intent = new Intent(this, LogDetailActivity.class);
            intent.putExtra("key", key);
            intent.putExtra("name", name);
            startActivity(intent);
        });

        TextView tvName = new TextView(this);
        tvName.setText(name);
        tvName.setTextSize(14.5f);
        tvName.setTextColor(color(R.color.st_text_primary));
        row.addView(tvName, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvSize = new TextView(this);
        tvSize.setText(formatSize(size));
        tvSize.setTextSize(12);
        tvSize.setTextColor(color(R.color.st_text_secondary));
        LinearLayout.LayoutParams sizeParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sizeParams.rightMargin = dp(10);
        row.addView(tvSize, sizeParams);

        Switch sw = new Switch(this);
        sw.setChecked(enabled);
        io.github.stone.sesame.ui.nativeui.UiKit.bindSwitch(sw, isChecked -> {
            if ("debug".equals(key)) {
                try {
                    SettingsStore.put("debugMode", String.valueOf(isChecked));
                    if (SettingsStore.getDebugMode() != null) {
                        SettingsStore.getDebugMode().setConfigValue(String.valueOf(isChecked));
                    }
                    io.github.stone.sesame.util.CaptureSwitch.invalidate();
                } catch (Throwable ignored) {
                }
            } else {
                LogConfig.setEnabled(cfgKey, isChecked);
            }
            // 开关一变，分组和排序要跟着变（关掉的挪到「其它日志」末尾，打开的回「常用」）
            row.postDelayed(this::buildLogPage, 250);
        }, 22, 36);
        row.addView(sw, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView arrow = new TextView(this);
        arrow.setText("›");
        arrow.setTextSize(16);
        arrow.setTextColor(Color.parseColor("#C8C9CC"));
        LinearLayout.LayoutParams arrowParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        arrowParams.leftMargin = dp(6);
        row.addView(arrow, arrowParams);

        return row;
    }

    private static String formatSize(long size) {
        if (size <= 0) {
            return "0 B";
        }
        if (size < 1024) {
            return size + " B";
        }
        if (size < 1024 * 1024) {
            return String.format(Locale.US, "%.1f KB", size / 1024.0);
        }
        return String.format(Locale.US, "%.1f MB", size / 1024.0 / 1024.0);
    }

    // ==================== 首页 ====================

    private static final long HOME_REFRESH_MS = 2000L;

    private final android.os.Handler homeHandler =
            new android.os.Handler(android.os.Looper.getMainLooper());
    private Runnable homeTick;

    private final List<String> statNames = new ArrayList<>();
    private final List<int[][]> statValues = new ArrayList<>();
    private int statIndex = 0;

    /** 统计表格：行 = 收/被/帮/浇水/被水，列 = 今日/本月/今年 */
    private static final int[][] STAT_CELL_IDS = {
            {R.id.st_home_c_day, R.id.st_home_c_month, R.id.st_home_c_year},
            {R.id.st_home_r_day, R.id.st_home_r_month, R.id.st_home_r_year},
            {R.id.st_home_h_day, R.id.st_home_h_month, R.id.st_home_h_year},
            {R.id.st_home_w_day, R.id.st_home_w_month, R.id.st_home_w_year},
            {R.id.st_home_wc_day, R.id.st_home_wc_month, R.id.st_home_wc_year}
    };

    private void buildHomePage() {
        View prev = findViewById(R.id.st_home_stat_prev);
        if (prev != null) {
            prev.setOnClickListener(v -> stepStat(-1));
        }
        View next = findViewById(R.id.st_home_stat_next);
        if (next != null) {
            next.setOnClickListener(v -> stepStat(1));
        }

        View permBanner = findViewById(R.id.st_home_perm_banner);
        if (permBanner != null) {
            permBanner.setOnClickListener(v -> PermissionUtil.checkOrRequestFilePermissions(this));
        }

        View card = findViewById(R.id.st_home_stats_card);
        if (card != null) {
            card.setOnTouchListener(new View.OnTouchListener() {
                private float downX;
                private float downY;

                @Override
                public boolean onTouch(View v, android.view.MotionEvent event) {
                    switch (event.getActionMasked()) {
                        case android.view.MotionEvent.ACTION_DOWN:
                            downX = event.getX();
                            downY = event.getY();
                            return true;
                        case android.view.MotionEvent.ACTION_UP: {
                            float dx = event.getX() - downX;
                            float dy = event.getY() - downY;
                            if (Math.abs(dx) > dp(40) && Math.abs(dx) > Math.abs(dy)) {
                                stepStat(dx < 0 ? 1 : -1);
                            }
                            return true;
                        }
                        default:
                            return true;
                    }
                }
            });
        }

        homeTick = new Runnable() {
            @Override
            public void run() {
                refreshHome();
                homeHandler.postDelayed(this, HOME_REFRESH_MS);
            }
        };
    }

    private void startHomeRefresh() {
        if (homeTick == null) {
            return;
        }
        homeHandler.removeCallbacks(homeTick);
        homeHandler.post(homeTick);
    }

    private void stopHomeRefresh() {
        if (homeTick != null) {
            homeHandler.removeCallbacks(homeTick);
        }
    }

    private void stepStat(int delta) {
        if (statValues.size() <= 1) {
            return;
        }
        statIndex = (statIndex + delta + statValues.size()) % statValues.size();
        renderStats();
    }

    private void refreshHome() {
        String uid = currentUidForDisplay();
        String nick = displayNameFor(uid);

        TextView title = findViewById(R.id.st_home_title);
        if (title != null) {
            title.setText(nick.isEmpty() ? "芝麻粒-ST" : nick);
        }

        boolean active = true;
        try {
            active = ViewAppInfo.getRunType() != io.github.stone.sesame.data.RunType.DISABLE;
        } catch (Throwable ignored) {
        }

        LinearLayout statusCard = findViewById(R.id.st_home_status_card);
        if (statusCard != null) {
            android.graphics.drawable.GradientDrawable bg =
                    new android.graphics.drawable.GradientDrawable();
            bg.setCornerRadius(dp(12));
            bg.setColor(active ? 0xFFE6F4EA : 0xFFECEEF1);
            statusCard.setBackground(bg);
        }

        TextView statusMain = findViewById(R.id.st_home_status_main);
        if (statusMain != null) {
            statusMain.setText(active ? "已激活" : "已关闭");
            statusMain.setTextColor(active ? color(R.color.st_green) : Color.parseColor("#6B7079"));
        }

        TextView statusSub = findViewById(R.id.st_home_status_sub);
        if (statusSub != null) {
            String version = "";
            try {
                version = ViewAppInfo.getAppVersion();
            } catch (Throwable ignored) {
            }
            String code = "";
            try {
                code = String.valueOf(getPackageManager()
                        .getPackageInfo(getPackageName(), 0).versionCode);
            } catch (Throwable ignored) {
            }
            String extra = code.isEmpty() ? "" : "(" + code + ")";
            statusSub.setText(version + extra + " · API " + android.os.Build.VERSION.SDK_INT);
            statusSub.setTextColor(active ? Color.parseColor("#6E8B78") : Color.parseColor("#7D838C"));
        }

        setRowValue(R.id.st_home_api, String.valueOf(android.os.Build.VERSION.SDK_INT));
        setRowValue(R.id.st_home_device,
                TextUtils.isEmpty(android.os.Build.MODEL) ? "-" : android.os.Build.MODEL);
        String arch = (android.os.Build.SUPPORTED_ABIS != null
                && android.os.Build.SUPPORTED_ABIS.length > 0)
                ? android.os.Build.SUPPORTED_ABIS[0] : "-";
        setRowValue(R.id.st_home_arch, arch);

        refreshDashboard(uid, nick);
        refreshStats();
    }

    private void refreshDashboard(String uid, String nick) {
        org.json.JSONObject snapData =
                io.github.stone.sesame.data.DashboardState.read(uid);
        int[] values = {
                io.github.stone.sesame.data.DashboardState.getInt(snapData, "totalEnergy"),
                io.github.stone.sesame.data.DashboardState.getInt(snapData, "farmManure"),
                io.github.stone.sesame.data.DashboardState.getInt(snapData, "goldenBeans"),
                io.github.stone.sesame.data.DashboardState.getInt(snapData, "eggDonated"),
                io.github.stone.sesame.data.DashboardState.getInt(snapData, "eggCurrent")
        };

        setRowValue(R.id.st_home_energy,
                values[0] < 0 ? "未加载" : String.format(Locale.US, "%,d g", values[0]));
        setRowValue(R.id.st_home_farm,
                values[1] < 0 ? "未加载" : String.format(Locale.US, "%.1f 万", values[1] / 10000.0));
        setRowValue(R.id.st_home_beans, values[2] < 0 ? "未加载" : String.valueOf(values[2]));
        setRowValue(R.id.st_home_eggs,
                (values[3] < 0 ? "-" : String.valueOf(values[3]))
                        + " / " + (values[4] < 0 ? "-" : String.valueOf(values[4])) + " 颗");
        org.json.JSONObject duel = snapData == null ? null : snapData.optJSONObject("duel");
        String duelText = io.github.stone.sesame.data.DashboardState.renderDuel(duel);
        setRowValue(R.id.st_home_duel, duelText == null ? "未加载" : duelText);
    }

    private void refreshStats() {
        List<String> uids = io.github.stone.sesame.util.AccountOrder.orderedUids();

        List<String> names = new ArrayList<>();
        List<int[][]> values = new ArrayList<>();
        int[][] total = new int[3][5];
        for (int p = 0; p < 3; p++) {
            for (int k = 0; k < 5; k++) {
                total[p][k] = -1;
            }
        }
        for (String uid : uids) {
            int[][] stat = readStat(uid);
            for (int period = 0; period < 3; period++) {
                for (int kind = 0; kind < 5; kind++) {
                    int v = stat[period][kind];
                    if (v >= 0) {
                        if (total[period][kind] < 0) {
                            total[period][kind] = 0;
                        }
                        total[period][kind] += v;
                    }
                }
            }
            names.add(FileUtil.displayName(uid));
            values.add(stat);
        }
        names.add(0, "全部账号合计");
        values.add(0, total);

        statNames.clear();
        statNames.addAll(names);
        statValues.clear();
        statValues.addAll(values);
        if (statIndex >= statValues.size()) {
            statIndex = 0;
        }
        renderStats();
    }

    private void renderStats() {
        TextView title = findViewById(R.id.st_home_stat_title);
        TextView index = findViewById(R.id.st_home_stat_index);
        if (title != null) {
            title.setText(statNames.isEmpty() ? "全部账号合计" : statNames.get(statIndex));
        }
        if (index != null) {
            index.setText((statIndex + 1) + "/" + Math.max(1, statValues.size()));
        }
        int[][] current;
        if (statValues.isEmpty()) {
            current = new int[3][5];
            for (int p = 0; p < 3; p++) {
                for (int k = 0; k < 5; k++) {
                    current[p][k] = -1;
                }
            }
        } else {
            current = statValues.get(Math.min(statIndex, statValues.size() - 1));
        }
        for (int row = 0; row < STAT_CELL_IDS.length; row++) {
            for (int period = 0; period < 3; period++) {
                int v = current[period][row];
                setRowValue(STAT_CELL_IDS[row][period], v < 0 ? "—" : String.valueOf(v));
            }
        }
    }

    /** 读单个账号：返回 [今日/本月/今年][收/被/帮/浇水/被水]；缺数据项为 -1（显示 —） */
    private int[][] readStat(String uid) {
        int[][] out = new int[3][5];
        for (int p = 0; p < 3; p++) {
            for (int k = 0; k < 5; k++) {
                out[p][k] = -1;
            }
        }
        // 统一读 statistics.json：收/被（支付宝口径；day=当日快照、month/year=累计，time 对不上当期视为缺 → —）
        // 以及 帮/浇水/被水（原样，沿用旧行为）
        try {
            File f = new File(FileUtil.getUserConfigDirectoryFile(uid), "statistics.json");
            if (f.exists()) {
                org.json.JSONObject root = new org.json.JSONObject(FileUtil.readFromFile(f));
                String[] periods = {"day", "month", "year"};
                for (int i = 0; i < periods.length; i++) {
                    org.json.JSONObject p = root.optJSONObject(periods[i]);
                    if (p == null) {
                        out[i][2] = 0;
                        out[i][3] = 0;
                        out[i][4] = 0;
                        continue;
                    }
                    out[i][2] = p.optInt("helped", 0);
                    out[i][3] = p.optInt("watered", 0);
                    out[i][4] = p.optInt("wateredcount", 0);
                }
                java.util.Calendar cal = java.util.Calendar.getInstance();
                int curY = cal.get(java.util.Calendar.YEAR);
                int curM = cal.get(java.util.Calendar.MONTH) + 1;
                int curD = cal.get(java.util.Calendar.DAY_OF_MONTH);
                org.json.JSONObject day = root.optJSONObject("day");
                org.json.JSONObject month = root.optJSONObject("month");
                org.json.JSONObject year = root.optJSONObject("year");
                int yt = year == null ? -1 : year.optInt("time", -1);
                int mt = month == null ? -1 : month.optInt("time", -1);
                int dt = day == null ? -1 : day.optInt("time", -1);
                boolean yearOk = yt == curY;
                boolean monthOk = yearOk && mt == curM;
                boolean dayOk = monthOk && dt == curD;
                if (dayOk) {
                    out[0][0] = day.optInt("collected", 0);
                    out[0][1] = day.optInt("robbed", 0);
                }
                if (monthOk) {
                    out[1][0] = month.optInt("collected", 0);
                    out[1][1] = month.optInt("robbed", 0);
                }
                if (yearOk) {
                    out[2][0] = year.optInt("collected", 0);
                    out[2][1] = year.optInt("robbed", 0);
                }
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    private String currentUidForDisplay() {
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
        try {
            File[] subs = FileUtil.CONFIG_DIRECTORY_FILE.listFiles();
            long best = 0L;
            String bestUid = null;
            if (subs != null) {
                for (File sub : subs) {
                    if (sub == null || !sub.isDirectory() || !sub.getName().matches("\\d{10,20}")) {
                        continue;
                    }
                    File st = new File(sub, "status.json");
                    long lm = st.exists() ? st.lastModified() : sub.lastModified();
                    if (lm > best) {
                        best = lm;
                        bestUid = sub.getName();
                    }
                }
            }
            return bestUid == null ? "" : bestUid;
        } catch (Throwable ignored) {
            return "";
        }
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

    private void setRowValue(int id, String text) {
        TextView tv = findViewById(id);
        if (tv != null) {
            tv.setText(text);
        }
    }

    // ==================== 工具 ====================

    private View divider() {
        View v = new View(this);
        v.setBackgroundColor(color(R.color.st_divider));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
        params.leftMargin = dp(14);
        v.setLayoutParams(params);
        return v;
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    private int color(int resId) {
        return ContextCompat.getColor(this, resId);
    }
}
