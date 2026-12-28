package io.github.stone.sesame.ui.nativeui;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;

import io.github.stone.sesame.R;
import io.github.stone.sesame.data.AccountSwitchConfig;
import io.github.stone.sesame.data.AppConfig;

import io.github.stone.sesame.data.Model;
import io.github.stone.sesame.data.ModelConfig;
import io.github.stone.sesame.data.ModelField;
import io.github.stone.sesame.data.task.ModelTask;
import io.github.stone.sesame.data.SettingsStore;
import io.github.stone.sesame.data.modelFieldExt.AccountSwitchListModelField;
import io.github.stone.sesame.data.modelFieldExt.ChoiceModelField;
import io.github.stone.sesame.data.modelFieldExt.SelectAndCountModelField;
import io.github.stone.sesame.data.modelFieldExt.SelectModelField;

import io.github.stone.sesame.ui.ChoiceDialog;
import io.github.stone.sesame.ui.ListDialog;
import io.github.stone.sesame.ui.StringDialog;
import io.github.stone.sesame.util.FileUtil;
import io.github.stone.sesame.util.Log;
import io.github.stone.sesame.util.NicknameStore;
import io.github.stone.sesame.util.ToastUtil;
import io.github.stone.sesame.util.UpdateChecker;
import io.github.stone.sesame.util.idMap.AnimalIdMap;
import io.github.stone.sesame.util.idMap.AntDodoTaskListMap;
import io.github.stone.sesame.util.idMap.AntFarmChickenChefTaskListMap;
import io.github.stone.sesame.util.idMap.AntFarmDoFarmTaskListMap;
import io.github.stone.sesame.util.idMap.AntFarmDrawMachineTaskListMap;
import io.github.stone.sesame.util.idMap.AntForestHuntTaskListMap;
import io.github.stone.sesame.util.idMap.AntForestVitalityTaskListMap;
import io.github.stone.sesame.util.idMap.AntMemberTaskListMap;
import io.github.stone.sesame.util.idMap.AntOceanAntiepTaskListMap;
import io.github.stone.sesame.util.idMap.AntOceanFishBlackListMap;
import io.github.stone.sesame.util.idMap.AntOrchardDrawTaskListMap;
import io.github.stone.sesame.util.idMap.AntOrchardTaskListMap;
import io.github.stone.sesame.util.idMap.AntSportsTaskListMap;
import io.github.stone.sesame.util.idMap.AntStallTaskListMap;
import io.github.stone.sesame.util.idMap.BeachIdMap;
import io.github.stone.sesame.util.idMap.CooperationIdMap;
import io.github.stone.sesame.util.idMap.FarmOrnamentsIdMap;
import io.github.stone.sesame.util.idMap.ForestHuntIdMap;
import io.github.stone.sesame.util.idMap.GameCenterMallItemMap;
import io.github.stone.sesame.util.idMap.GoldenBeansMallItemMap;
import io.github.stone.sesame.util.idMap.GoldenBeansTaskListMap;
import io.github.stone.sesame.entity.AlipayGoldenBeansMallItem;
import io.github.stone.sesame.entity.AlipayWelfareFundTaskList;
import io.github.stone.sesame.entity.AlipayGoldTicketTaskList;
import io.github.stone.sesame.util.IconRegistry;
import io.github.stone.sesame.util.idMap.MarathonIdMap;
import io.github.stone.sesame.util.idMap.MemberBenefitIdMap;
import io.github.stone.sesame.util.idMap.MemberCreditSesameTaskListMap;
import io.github.stone.sesame.util.idMap.MonopolyTaskListMap;
import io.github.stone.sesame.util.idMap.NewAncientTreeIdMap;
import io.github.stone.sesame.util.idMap.PathThemeMapListMap;
import io.github.stone.sesame.util.idMap.PlantSceneIdMap;
import io.github.stone.sesame.util.idMap.PromiseSimpleTemplateIdMap;
import io.github.stone.sesame.util.idMap.ReserveIdMap;
import io.github.stone.sesame.util.idMap.TreeIdMap;
import io.github.stone.sesame.util.idMap.UserIdMap;
import io.github.stone.sesame.util.idMap.WelfareFundTaskListMap;
import io.github.stone.sesame.util.idMap.GoldTicketTaskListMap;
import io.github.stone.sesame.util.idMap.VitalityBenefitIdMap;
import io.github.stone.sesame.util.idMap.rpcRequestMap;

/**
 * 设置页（Shell 第 5 个页签内嵌，不再单独开 Activity）。
 * 内容与 web_st/settings.html 的 5 个折叠分组一一对应，行数据全部来自 BaseModel。
 * 直接挂进 {@code activity_native_shell} 的页面容器，页内没有标题栏和返回箭头，切换页签零转场。
 */
public class SettingsPage extends LinearLayout {

    private static final String KILL_CMD =
            "for p in $(ps -A -o pid,args | grep -E ' [c]om.eg.android.AlipayGphone' | sed -E 's/^ *([0-9]+) .*/\\1/'); "
                    + "do kill -9 $p 2>/dev/null; done; sleep 1; "
                    + "if ps -A -o args | grep -q -E '^[c]om.eg.android.AlipayGphone'; then exit 2; else exit 0; fi";
    private static final String START_CMD =
            "am start -n com.eg.android.AlipayGphone/com.eg.android.AlipayGphone.AlipayLogin >/dev/null 2>&1; sleep 2; "
                    + "if ps -A -o args | grep -q -E '^[c]om.eg.android.AlipayGphone'; then exit 0; else exit 1; fi";

    private final Activity host;

    private LinearLayout content;
    private ScrollView scroll;
    private boolean ready;
    private TextView switchStateView;
    /** 统一刷新：记录每个字段行及“重新从配置读值回填显示”的动作 */
    private static final class FieldRowBinding {
        final String code;
        final View row;
        final Runnable refresh;

        FieldRowBinding(String code, View row, Runnable refresh) {
            this.code = code;
            this.row = row;
            this.refresh = refresh;
        }
    }

    private final java.util.List<FieldRowBinding> fieldRows = new java.util.ArrayList<>();
    /** 静默刷新中：屏蔽开关/输入框的程序性赋值回调，避免把刷新当成用户修改又保存一次 */
    private boolean refreshingValues;

    private final android.os.Handler stateHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable stateTick = new Runnable() {
        @Override
        public void run() {
            try {
                if (isShown()) {
                    refreshValues();
                }
            } catch (Throwable ignored) {
            }
            stateHandler.postDelayed(this, 2000L);
        }
    };

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        stateHandler.removeCallbacks(stateTick);
        stateHandler.postDelayed(stateTick, 2000L);
    }

    @Override
    protected void onDetachedFromWindow() {
        stateHandler.removeCallbacks(stateTick);
        super.onDetachedFromWindow();
    }

    /** 方案 B（v21156）：-1=设置首页（入口+实时摘要）；0..6=对应二级页。v21175 移除定时任务空壳，恢复 7 个入口 */
    private int currentGroup = -1;
    private static final String[] GROUP_TITLES = {
            "自动切号", "登录保护与保活", "运行调度", "查询工具", "AI 答题",
            "备份与恢复", "关于软件"};
    private static final String[] GROUP_ICONS = {"⏱️", "🛡️", "🗓️", "🧰", "🧠", "💾", "⚙️"};
    private static final int[] GROUP_ICON_BG = {
            0xFFF2F4F7, 0xFFF2F4F7, 0xFFF2F4F7, 0xFFF2F4F7, 0xFFF2F4F7,
            0xFFEBF7EF, 0xFFF2F4F7};
    /** 首页入口摘要的刷新动作（与字段行一样定时对齐） */
    private final java.util.List<Runnable> summaryRefreshers = new java.util.ArrayList<>();

    private static final String[][] AUTO_SWITCH = {
            {"accountSwitchEnabled", "自动切换登录账号", ""},
            {"accountSwitchIntervalMinutes", "切号间隔(分钟)", "0=任务完成立即切；大于0=到点强制切"},
            {"accountSwitchRoundIntervalMinutes", "切号轮次间隔(分钟)", "0 不等待"},
            {"accountSwitchAccounts", "账号配置列表", "勾选参与、圆圈选常态"},
            {"accountSwitchScheduleTimes", "切换账号定时执行", "如 0800,2000；也支持 12 这种整点"},
            {"accountSwitchPauseTimes", "免切换时段", "如 0922-1100 或 12-13，逗号分隔"},
    };

    private static final String[][] LOGIN_PROTECT = {
            {"autoSlideCaptchaEnabled", "自动验证（滑动/拼图）", ""},
            {"unlockAccountLimitEnabled", "解除登录账号数限制", ""},
            {"timeoutRestart", "超时重启", "登录超时后自动重新登录"},
    };

    private static final String[][] KEEP_ALIVE = {
            {"stayAwake", "保持唤醒", ""},
            {"batteryPerm", "为支付宝申请后台运行权限", ""},
            {"enableOnGoing", "开启状态栏禁删", ""},
            {"keepAliveRimetEnabled", "保活Rimet", "钉钉未运行时定时尝试拉起"},
            {"keepAliveIntervalMinutes", "保活检测间隔(分钟)", "默认 15，最小 1"},
    };

    private static final String[][] SCHEDULE = {
            {"enable", "启用模块", "总开关，关后所有任务停止"},
            {"checkInterval", "执行间隔(分钟)", "两次任务之间的间隔"},
            {"timedTaskModel", "定时任务模式", ""},
            {"execAtTimeList", "定时执行", "如 0650,2350；关闭填 -1"},
            {"wakenAtTimeList", "定时唤醒", "如 0700；关闭填 -1"},
            {"energyTime", "只收能量时间(范围)", "如 0700-0731"},
            {"waitWhenException", "异常等待时间(分钟)", ""},
    };

    private static final String[][] UNDERLYING = {
            {"newRpc", "使用新接口", ""},
            {"maxGameTaskSubmitPerDay", "链接任务每日上限(0仅收集)", ""},
            {"miniGameTaskDisallowList", "跳转任务不允许执行列表", ""},
            {"rpcRequestList", "RPC请求列表及每日执行数", ""},
            {"rpcRequestTaskList", "RPC可选任务列表", ""},
    };

    /** v21167 P2 网络健壮性（运行调度页「网络与唤醒」卡） */
    private static final String[][] UPDATE_AUTO = {
            {"update_autoCheck", "自动检查更新", ""},
    };

    /** v21168 P3：项目与更新卡三行「最新」文本引用，检测回调刷新用 */
    private final TextView[] updateLatestViews = new TextView[UpdateChecker.COUNT];

    private static final String[][] NET_WAKE = {
            {"net_keepWifiOnWake", "定时唤醒时保持 WiFi", "跑任务窗口内保持 WiFi 连接，空闲 15 分钟自动释放"},
            {"net_wakeScreenOnNetworkFail", "网络失败时点亮屏幕", "断网时亮屏 30 秒并尝试重连，45 秒内不重复；默认关"},
    };

    /** v21173 P5-1 功能治理：黑名单周期重置（+ 立即清空按钮） */
    private static final String[][] GOVERNANCE = {
            {"governance_blacklistResetEnabled", "黑名单周期重置", "每隔 N 天清空各账号的任务黑名单（19 个列表），默认关"},
            {"governance_blacklistResetDays", "清理周期(天)", "1~30 天，到期后在下一次支付宝跑起来时清理"},
    };

    private static final String[][] LOG_AND_TOAST = {
            {"logAutoScrollSeconds", "记录刷新滚动间隔(秒)", "0 表示不滚动"},
            {"backupLogDays", "保留日志天数", ""},
            {"showToast", "气泡提示", ""},
            {"toastOffsetY", "气泡纵向偏移", ""},
    };

    /** v21169 P4：备份与恢复页②区（全局策略，独立成区；自运行调度页移入） */
    private static final String[][] BACKUP_POLICY = {
            {"backupConfigDays", "配置备份保存数", "每账号每天自动备份一次，超出替换最旧"},
    };

    /** v21170 P4-3：云端备份⑤区通用行（凭据三行手写，见 pageBackup c5） */
    private static final String[][] WEBDAV_POLICY = {
            {"webdav_dir", "云端目录", ""},
            {"webdav_device", "设备名", "多设备区分用"},
            {"webdav_keepCount", "保留份数", "超出自动删最旧"},
            {"webdav_autoEnabled", "每日自动上传", ""},
            {"webdav_autoTime", "每日上传时间点", ""},
    };

    private static final String[][] TOOL_ITEMS = {
            {"查询被浇水情况🍊", "actQueryWatered"},
            {"查询浇水情况🔍", "actQueryWatering"},
            {"查询树苗余量🌱", "actQueryTreeLeft"},
            {"查询树苗上新🌱", "actQueryTreeNew"},
    };

    private static final String[][] TOOL_PATH = {
            {"查询未解锁地区🗺️", "actQueryAreaTrees"},
            {"查询未解锁项目🙈", "actQueryUnlockTrees"},
    };

    private static final String[][] TOOL_FRIEND = {
            {"实收金球刷应被浇水🧹", "actFillWateredList"},
            {"清空光盘行动图片🗑️", "actClearDishImage"},
    };

    /** AI 答题（v21155：从账号配置的模块迁到设置页，全应用一份） */
    private static final String[][] AI_ROWS = {
            {"aiAnswerEnabled", "开启 AI 答题", "关闭后答题不使用 AI，走普通流程"},
            {"aiAnswerType", "AI 类型", "选择用哪家 AI 服务"},
            {"aiTongyiModel", "通义千问 | 模型", "点选常用模型或自定义（默认 qwen-flash）"},
            {"aiTongyiToken", "通义千问 | 设置令牌", "粘贴阿里云 DashScope 的 API Key"},
            {"aiGeminiModel", "GeminiAI | 模型", "点选常用模型或自定义（默认 gemini-1.5-flash）"},
            {"aiGeminiToken", "GeminiAI | 设置令牌", "选了 Gemini 时才需要填"},
    };

    /** 设置页改为行内数字输入的普通单值字段（标准 1/3 宽框） */
    private static final java.util.Set<String> INLINE_NUMERIC = new java.util.HashSet<>(java.util.Arrays.asList(
            "accountSwitchIntervalMinutes", "accountSwitchRoundIntervalMinutes",
            "keepAliveIntervalMinutes", "checkInterval", "waitWhenException",
            "logAutoScrollSeconds", "backupLogDays", "backupConfigDays",
            "toastOffsetY", "maxGameTaskSubmitPerDay", "webdav_keepCount",
            "governance_blacklistResetDays"));


    public SettingsPage(Activity host) {
        super(host);
        this.host = host;

        setOrientation(LinearLayout.VERTICAL);
        setBackgroundColor(UiKit.BG_PAGE);

        scroll = new ScrollView(host);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        content = new LinearLayout(host);
        content.setOrientation(LinearLayout.VERTICAL);
        int pad = UiKit.dp(host, 10);
        content.setPadding(pad, UiKit.dp(host, 8), pad, UiKit.dp(host, 24));
        scroll.addView(content, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        content.addView(loadingText());
        new Thread(this::doInit, "native-settings-init").start();
    }

    /** 页签切回设置时调用：不重建整页，只把各行显示按配置对齐 */
    public void onShown() {
        onShown(false);
    }

    /** 从别的页签切回设置：先回设置首页（同一页签内的弹窗/改值不受影响） */
    public void onShown(boolean resetToHome) {
        if (!ready) {
            return;
        }
        if (resetToHome && currentGroup >= 0) {
            currentGroup = -1;
            render();
            if (scroll != null) {
                scroll.scrollTo(0, 0);
            }
            return;
        }
        refreshValues();
    }

    @Override
    public void onWindowFocusChanged(boolean hasWindowFocus) {
        super.onWindowFocusChanged(hasWindowFocus);
        if (hasWindowFocus && isShown()) {
            refreshValues();
        }
    }

    private TextView loadingText() {
        TextView tv = new TextView(host);
        tv.setText("加载中…");
        tv.setTextSize(14);
        tv.setTextColor(UiKit.TEXT_SECONDARY);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(0, UiKit.dp(host, 40), 0, 0);
        return tv;
    }

    private void doInit() {
        try {
            Model.initAllModel();
            UserIdMap.setViewingUserId(null);
            UserIdMap.load(null);
            CooperationIdMap.load(null);
            VitalityBenefitIdMap.load(null);
            GameCenterMallItemMap.load(null);
            FarmOrnamentsIdMap.load(null);
            MemberBenefitIdMap.load(null);
            PromiseSimpleTemplateIdMap.load(null);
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
            PathThemeMapListMap.load();
            AntMemberTaskListMap.load();
            WelfareFundTaskListMap.load();
            AlipayWelfareFundTaskList.clear();
            GoldTicketTaskListMap.load();
            AlipayGoldTicketTaskList.clear();
        } catch (Throwable t) {
            Log.printStackTrace(t);
        }
        host.runOnUiThread(() -> {
            ready = true;
            render();
        });
    }

    // ==================== 渲染 ====================

    private void render() {
        if (!ready) {
            return;
        }
        content.removeAllViews();
        fieldRows.clear();
        summaryRefreshers.clear();
        switchStateView = null;
        if (currentGroup < 0) {
            syncHostTitle("设置");
            renderHome();
        } else {
            syncHostTitle(GROUP_TITLES[currentGroup]);
            renderGroupPage(currentGroup);
        }
    }

    /** 设置首页：6 个分类入口 + 一行实时摘要（只读，点整行进二级页） */
    private void renderHome() {
        // 标题由 Shell 顶部栏显示（“设置”），页内不再重复写大字
        // 自动切号状态栏（v21157：从“自动切号”二级页挪回设置首页顶部常驻）
        switchStateView = stateStrip();
        content.addView(switchStateView);

        for (int i = 0; i < GROUP_TITLES.length; i++) {
            content.addView(homeEntry(i));
        }

        TextView foot = new TextView(host);
        foot.setText("设置首页只放入口与摘要，点进去才是具体设置");
        foot.setTextSize(11.5f);
        foot.setTextColor(UiKit.TEXT_SECONDARY);
        foot.setGravity(Gravity.CENTER);
        foot.setPadding(0, UiKit.dp(host, 4), 0, 0);
        content.addView(foot);
    }

    private View homeEntry(final int group) {
        LinearLayout card = newCard();
        LinearLayout row = UiKit.row(host);
        row.setPadding(UiKit.dp(host, 14), UiKit.dp(host, 13), UiKit.dp(host, 12), UiKit.dp(host, 13));

        TextView icon = new TextView(host);
        icon.setText(GROUP_ICONS[group]);
        icon.setTextSize(18);
        icon.setGravity(Gravity.CENTER);
        icon.setBackgroundColor(GROUP_ICON_BG[group]);
        icon.setPadding(UiKit.dp(host, 8), UiKit.dp(host, 8), UiKit.dp(host, 8), UiKit.dp(host, 8));
        row.addView(icon);

        LinearLayout block = new LinearLayout(host);
        block.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams blockParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        blockParams.leftMargin = UiKit.dp(host, 12);
        row.addView(block, blockParams);

        TextView title = new TextView(host);
        title.setText(GROUP_TITLES[group]);
        title.setTextSize(15.5f);
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        title.setTextColor(UiKit.TEXT_PRIMARY);
        block.addView(title);

        final TextView desc = new TextView(host);
        desc.setTextSize(11.5f);
        desc.setTextColor(UiKit.TEXT_SECONDARY);
        LinearLayout.LayoutParams descParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        descParams.topMargin = UiKit.dp(host, 3);
        block.addView(desc, descParams);
        Runnable refresh = () -> {
            try {
                String s = groupSummary(group);
                if (!s.contentEquals(desc.getText())) {
                    desc.setText(s);
                }
            } catch (Throwable ignored) {
            }
        };
        refresh.run();
        summaryRefreshers.add(refresh);

        TextView chev = new TextView(host);
        chev.setText("›");
        chev.setTextSize(18);
        chev.setTextColor(0xFFC8C9CC);
        row.addView(chev);

        row.setOnClickListener(v -> {
            currentGroup = group;
            render();
            if (scroll != null) {
                scroll.scrollTo(0, 0);
            }
        });
        card.addView(row);
        return card;
    }

    /** 首页每个入口下面的一行实时摘要 */
    private String groupSummary(int group) {
        try {
            switch (group) {
                case 0: {
                    // 自动切号的真实开关/间隔存在 config_common.json，必须读 AccountSwitchConfig 快照
                    if (!AccountSwitchConfig.isAccountSwitchEnabled()) {
                        return "已关闭";
                    }
                    int on = 0;
                    java.util.List<AccountSwitchConfig.Account> accounts =
                            AccountSwitchConfig.getAccountSwitchAccounts();
                    for (AccountSwitchConfig.Account account : accounts) {
                        if (account.isSwitchEnabled()) {
                            on++;
                        }
                    }
                    return "已启用 · 每 " + AccountSwitchConfig.getAccountSwitchIntervalMinutes()
                            + " 分钟 · 轮次间隔 " + AccountSwitchConfig.getAccountSwitchRoundIntervalMinutes()
                            + " · " + on + " 参与 / " + accounts.size() + " 账号";
                }
                case 1:
                    return "自动验证 " + onOff("autoSlideCaptchaEnabled")
                            + " · 超时重启 " + onOff("timeoutRestart")
                            + " · 钉钉保活 " + onOff("keepAliveRimetEnabled");
                case 2: {
                    String s = "模块" + ("true".equals(fieldValue("enable")) ? "已启用" : "未启用")
                            + " · 每 " + fieldValue("checkInterval") + " 分钟";
                    String times = fieldValue("execAtTimeList");
                    if (!times.isEmpty() && !"-1".equals(times)) {
                        s += " · 定时 " + times;
                    }
                    return s;
                }
                case 3:
                    return "账号概况 · 好友统计 · "
                            + (TOOL_ITEMS.length + TOOL_PATH.length + TOOL_FRIEND.length) + " 个查询项";
                case 4: {
                    boolean on = "true".equals(fieldValue("aiAnswerEnabled"));
                    boolean gemini = "1".equals(fieldValue("aiAnswerType"));
                    String token = fieldValue(gemini ? "aiGeminiToken" : "aiTongyiToken");
                    return (on ? "已开启" : "已关闭") + " · " + (gemini ? "Gemini" : "通义千问")
                            + " · 令牌" + (TextUtils.isEmpty(token) ? "未设置" : "已设置");
                }
                case 5:
                    return "整包备份恢复 · 统计导入导出 · 云端 WebDAV · 滚动备份";
                case 6: {
                    String updates = UpdateChecker.updatesSummary();
                    return "版本 " + aboutVersionText()
                            + " · 隐藏图标 " + (isIconHidden() ? "开" : "关")
                            + " · 始终中文 " + (isChineseForced() ? "开" : "关")
                            + (updates.isEmpty() ? "" : " · " + updates);
                }
                default:
                    return "";
            }
        } catch (Throwable t) {
            return "";
        }
    }

    private String onOff(String code) {
        return "true".equals(fieldValue(code)) ? "开" : "关";
    }

    /** 二级页：该分类全部内容（子分组不再二次折叠，只留小标题）；标题显示在 Shell 顶部蓝条 */
    private void renderGroupPage(int group) {
        switch (group) {
            case 0:
                content.addView(pageAutoSwitch());
                break;
            case 1:
                content.addView(pageLoginProtect());
                break;
            case 2:
                content.addView(pageSchedule());
                break;
            case 3:
                content.addView(pageTools());
                break;
            case 4:
                content.addView(pageAi());
                break;
            case 5:
                content.addView(pageBackup());
                break;
            default:
                content.addView(aboutHeaderCard());
                content.addView(projectUpdateCard());
                content.addView(aboutDocsCard());
                content.addView(pageOther());
                break;
        }
    }

    /** 把二级页标题同步到 Shell 顶部蓝条（页内不再画标题条）；未挂到界面上时不动 */
    private void syncHostTitle(String title) {
        if (!isShown()) {
            return;
        }
        try {
            if (host instanceof io.github.stone.sesame.ui.BaseActivity) {
                ((io.github.stone.sesame.ui.BaseActivity) host).setBaseTitle(title);
            }
        } catch (Throwable ignored) {
        }
    }

    /** 系统返回键：在二级页时回设置首页并返回 true；在设置首页返回 false 交给 Shell */
    public boolean handleBack() {
        if (currentGroup >= 0) {
            currentGroup = -1;
            render();
            if (scroll != null) {
                scroll.scrollTo(0, 0);
            }
            return true;
        }
        return false;
    }

    /** 蓝色状态栏（自动切号运行状态） */
    private TextView stateStrip() {
        TextView state = new TextView(host);
        state.setText(switchState());
        state.setTextSize(12);
        state.setTextColor(0xFF4B7BEC);
        state.setBackgroundColor(0xFFF2F7FF);
        state.setPadding(UiKit.dp(host, 16), UiKit.dp(host, 8), UiKit.dp(host, 16), UiKit.dp(host, 8));
        return state;
    }

    private LinearLayout newCard() {
        LinearLayout card = UiKit.card(host);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = UiKit.dp(host, 10);
        card.setLayoutParams(params);
        return card;
    }

    private void addRows(LinearLayout card, String[][] rows, boolean firstNoDivider) {
        boolean first = true;
        for (String[] row : rows) {
            if (!isFieldVisible(row[0])) {
                continue;
            }
            if (!(first && firstNoDivider)) {
                card.addView(UiKit.divider(host));
            }
            card.addView(buildRow(row[0], row[1], row[2]));
            first = false;
        }
    }

    private View pageAutoSwitch() {
        LinearLayout card = newCard();

        // 状态栏已挪到设置首页顶部（v21157）
        addRows(card, AUTO_SWITCH, true);
        return card;
    }

    private View pageLoginProtect() {
        LinearLayout card = newCard();

        // 描述行 + 三个按钮（结束 / 启动 / 重启）
        LinearLayout descLine = UiKit.row(host);
        TextView title = new TextView(host);
        title.setText("支付宝进程控制");
        title.setTextSize(15);
        title.setTextColor(UiKit.TEXT_PRIMARY);
        descLine.addView(title, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        descLine.addView(miniButton("🔚 结束", () -> runProcessAction(0)));
        descLine.addView(miniButton("🔛 启动", () -> runProcessAction(1)));
        descLine.addView(miniButton("♻️ 重启", () -> runProcessAction(2)));
        card.addView(descLine);

        addRows(card, LOGIN_PROTECT, false);

        card.addView(UiKit.divider(host));
        card.addView(subTitle("进程保活"));
        addRows(card, KEEP_ALIVE, false);
        return card;
    }

    private View pageSchedule() {
        LinearLayout card = newCard();

        card.addView(subTitle("任务调度"));
        addRows(card, SCHEDULE, false);

        card.addView(UiKit.divider(host));
        card.addView(subTitle("日志与提示"));
        addRows(card, LOG_AND_TOAST, false);
        card.addView(UiKit.divider(host));
        card.addView(actionRow("导出异常日志", () -> exportLogFile(FileUtil.getErrorLogFile())));
        card.addView(UiKit.divider(host));
        card.addView(actionRow("导出运行日志", () -> exportLogFile(FileUtil.getRuntimeLogFile())));
        // v21169 P4：导出统计/导入统计已移至「备份与恢复」页④区；配置备份保存数移至该页②区

        card.addView(UiKit.divider(host));
        card.addView(subTitle("底层设置"));
        addRows(card, UNDERLYING, false);

        // v21167 P2：「网络与唤醒」区两个开关落地（替换 P0 占位行）
        LinearLayout netCard = newCard();
        netCard.addView(subTitle("网络与唤醒"));
        addRows(netCard, NET_WAKE, true);

        // v21173 P5-1：「功能治理」区落地（替换 P0 占位行）
        LinearLayout govCard = newCard();
        govCard.addView(subTitle("功能治理"));
        addRows(govCard, GOVERNANCE, true);
        govCard.addView(UiKit.divider(host));
        govCard.addView(actionRow("立即清空黑名单", "清空所有账号 19 个任务黑名单列表，清前自动留底，不影响周期", this::confirmClearBlacklistNow));

        LinearLayout wrap = new LinearLayout(host);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.addView(card);
        wrap.addView(netCard);
        wrap.addView(govCard);
        return wrap;
    }

    /** v21173 P5-1：立即清空所有账号黑名单（手工触发，不受周期开关影响，不改排期状态） */
    private void confirmClearBlacklistNow() {
        new android.app.AlertDialog.Builder(host)
                .setTitle("立即清空黑名单")
                .setMessage("将清空所有账号的 19 个任务黑名单列表。\n\n清空前会自动留底备份，需要时可在账号配置菜单用「恢复最近备份」找回；\n手动好友名单、各种开关不受影响。\n\n确定现在清空？")
                .setNegativeButton("取消", null)
                .setPositiveButton("确定清空", (d, w) -> {
                    ToastUtil.show(host, "正在清空…");
                    new Thread(() -> {
                        final io.github.stone.sesame.data.ConfigV2.BlacklistClearResult result;
                        try {
                            result = io.github.stone.sesame.data.ConfigV2.clearAllBlacklists();
                        } catch (Throwable t) {
                            Log.printStackTrace(t);
                            host.runOnUiThread(() -> ToastUtil.show(host, "清空失败"));
                            return;
                        }
                        host.runOnUiThread(() -> {
                            if (result.accountsChanged == 0 && result.allSucceeded) {
                                ToastUtil.show(host, "没有需要清空的黑名单");
                                return;
                            }
                            String msg;
                            if (result.accountsChanged == 0) {
                                msg = "清空失败";
                            } else {
                                msg = "已清空 " + result.accountsChanged + " 个账号共 " + result.clearedItems + " 项黑名单（已留底备份）";
                            }
                            if (!result.allSucceeded) {
                                msg += "；部分失败：留底" + result.backupFailed + " 写入" + result.writeFailed + " 解析" + result.parseFailed;
                            }
                            ToastUtil.show(host, msg);
                            if (result.accountsChanged > 0) {
                                try {
                                    // 通知宿主重新加载配置（与配置导入同一路径；支付宝未运行时无副作用）
                                    host.sendBroadcast(new Intent("com.eg.android.AlipayGphone.sesame.restart"));
                                } catch (Throwable ignored) {
                                }
                            }
                        });
                    }, "blacklist-clear").start();
                })
                .show();
    }

    private View pageTools() {
        LinearLayout card = newCard();

        card.addView(actionRow("账号概况👤", () -> openNative("NativeAccountProfileActivity")));
        card.addView(UiKit.divider(host));
        card.addView(actionRow("好友统计👥", () -> openNative("NativeFriendWatchActivity")));

        card.addView(UiKit.divider(host));
        card.addView(subTitle("道具获取"));
        for (String[] item : TOOL_ITEMS) {
            card.addView(UiKit.divider(host));
            card.addView(actionRow(item[0], () -> runToolAction(item[1])));
        }

        card.addView(UiKit.divider(host));
        card.addView(subTitle("解锁与路径"));
        for (String[] item : TOOL_PATH) {
            card.addView(UiKit.divider(host));
            card.addView(actionRow(item[0], () -> runToolAction(item[1])));
        }

        card.addView(UiKit.divider(host));
        card.addView(subTitle("好友与开发"));
        for (String[] item : TOOL_FRIEND) {
            card.addView(UiKit.divider(host));
            card.addView(actionRow(item[0], () -> runToolAction(item[1])));
        }
        return card;
    }

    private View pageAi() {
        LinearLayout card = newCard();

        TextView intro = new TextView(host);
        intro.setText("全应用共用一份：不再放在「账号配置」的模块列表里。支付宝侧农场答题、森林 1v1 竞猜、达答阅读都用这一份；以后钉钉侧新功能需要答题也读这里。");
        intro.setTextSize(12.5f);
        intro.setTextColor(UiKit.TEXT_SECONDARY);
        intro.setPadding(UiKit.dp(host, 14), UiKit.dp(host, 12), UiKit.dp(host, 14), UiKit.dp(host, 10));
        card.addView(intro);

        card.addView(UiKit.divider(host));
        addRows(card, new String[][]{AI_ROWS[0], AI_ROWS[1]}, true);
        card.addView(UiKit.divider(host));
        card.addView(actionRow("通义千问 | 获取令牌", this::openAiTokenHelp));
        card.addView(UiKit.divider(host));
        addRows(card, new String[][]{AI_ROWS[2], AI_ROWS[3]}, true);
        card.addView(UiKit.divider(host));
        addRows(card, new String[][]{AI_ROWS[4], AI_ROWS[5]}, true);
        card.addView(UiKit.divider(host));
        card.addView(actionRow("测试 AI 答题", this::runAiTest));
        return card;
    }

    /** 模型选择：常用模型 + 自定义…（v21157） */
    private void showModelChooser(final String code) {
        final String[] options = "aiTongyiModel".equals(code)
                ? new String[]{"qwen-flash", "qwen-plus", "qwen-max", "qwen-turbo", "自定义…"}
                : new String[]{"gemini-1.5-flash", "gemini-2.0-flash", "gemini-2.5-flash", "自定义…"};
        final String current = fieldValue(code);
        int checked = -1;
        for (int i = 0; i < options.length; i++) {
            if (options[i].equals(current)) {
                checked = i;
                break;
            }
        }
        new android.app.AlertDialog.Builder(host)
                .setTitle("aiTongyiModel".equals(code) ? "通义千问 | 模型" : "GeminiAI | 模型")
                .setSingleChoiceItems(options, checked, (dialog, which) -> {
                    dialog.dismiss();
                    if (which == options.length - 1) {
                        showModelInput(code, current);
                    } else {
                        saveModelName(code, options[which]);
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void showModelInput(final String code, String current) {
        EditText input = new EditText(host);
        input.setSingleLine(true);
        input.setHint("aiTongyiModel".equals(code) ? "例如 qwen-flash" : "例如 gemini-1.5-flash");
        input.setText(current);
        new android.app.AlertDialog.Builder(host)
                .setTitle("自定义模型")
                .setView(input)
                .setPositiveButton("确定", (d, w) -> saveModelName(code, input.getText().toString()))
                .setNegativeButton("取消", null)
                .show();
    }

    private void saveModelName(String code, String text) {
        try {
            String value = text == null ? "" : text.trim();
            if (value.isEmpty()) {
                ToastUtil.show(host, "模型名不能为空");
                return;
            }
            ModelField<?> f = field(code);
            if (f != null) {
                f.setConfigValue(value);
            }
            SettingsStore.put(code, value);
            refreshValues();
            ToastUtil.show(host, "已保存模型：" + value);
        } catch (Throwable t) {
            Log.printStackTrace(t);
            ToastUtil.show(host, "保存失败");
        }
    }

    /** 测试 AI 答题：按当前 AI 类型/模型/令牌实际问一句，弹窗显示结果 */
    private void runAiTest() {
        ToastUtil.show(host, "正在测试 AI 答题…");
        new Thread(() -> {
            String result;
            try {
                result = io.github.stone.sesame.model.normal.answerAI.AnswerAI.testConnection();
            } catch (Throwable t) {
                result = "异常：" + t;
            }
            try {
                Log.other("设置页测试AI🧠：" + result);
            } catch (Throwable ignored) {
            }
            final String msg = result;
            host.runOnUiThread(() -> {
                if (host.isFinishing()) {
                    return;
                }
                new android.app.AlertDialog.Builder(host)
                        .setTitle("AI 答题测试结果")
                        .setMessage(msg)
                        .setPositiveButton("知道了", null)
                        .show();
            });
        }, "ai-test").start();
    }

    private void openAiTokenHelp() {
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(
                    "https://help.aliyun.com/zh/dashscope/developer-reference/acquisition-and-configuration-of-api-key"));
            host.startActivity(intent);
        } catch (Throwable t) {
            ToastUtil.show(host, "打不开浏览器");
        }
    }

    private View pageOther() {
        LinearLayout card = newCard();

        // v21166 P1：系统与权限区三个入口落地（替换 P0 占位行）
        card.addView(subTitle("系统与权限"));
        card.addView(linkRow("系统通知", "跳转到系统里 ST 的通知设置",
                () -> openNotificationSettings(host.getPackageName())));
        card.addView(UiKit.divider(host));
        card.addView(linkRow("常驻通知", "跳转到支付宝的通知设置（秒杀铃声/震动）",
                () -> openNotificationSettings(io.github.stone.sesame.util.ClassUtil.PACKAGE_NAME)));
        card.addView(UiKit.divider(host));
        card.addView(filePermRow());
        card.addView(UiKit.divider(host));
        card.addView(UiKit.switchRow(host, "隐藏图标", "隐藏桌面图标", isIconHidden(),
                checked -> setIconHidden(checked), 26, 46));
        card.addView(UiKit.divider(host));
        card.addView(UiKit.switchRow(host, "始终中文", "忽略系统语言，始终使用中文", isChineseForced(),
                checked -> setForceChinese(checked), 26, 46));
        return card;
    }

    /** v21166 P1：系统与权限区（及其他页面）通用的可点击行：标题 + 说明 + 右侧箭头 */
    private View linkRow(String title, String desc, final Runnable onClick) {
        LinearLayout row = UiKit.row(host);
        row.addView(UiKit.titleBlock(host, title, desc), new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView chevron = new TextView(host);
        chevron.setText("›");
        chevron.setTextSize(16);
        chevron.setTextColor(0xFFC8C9CC);
        row.addView(chevron);
        row.setOnClickListener(v -> onClick.run());
        return row;
    }

    /**
     * v21166 P1-1 / P1-2：跳转到指定应用（ST 自己 / 支付宝）的系统通知设置页。
     * API 26+ 用官方通知设置页；老系统或跳转失败时退回该应用的「应用详情」页。
     */
    private void openNotificationSettings(String packageName) {
        try {
            if (android.os.Build.VERSION.SDK_INT >= 26) {
                Intent intent = new Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS);
                intent.putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, packageName);
                host.startActivity(intent);
                return;
            }
            openAppDetails(packageName);
        } catch (Throwable t) {
            Log.printStackTrace(t);
            try {
                openAppDetails(packageName);
            } catch (Throwable t2) {
                ToastUtil.show(host, "打不开通知设置（应用未安装？）");
            }
        }
    }

    /** v21166 P1：跳转到指定应用的「应用详情」系统页（通知设置的兜底落点） */
    private void openAppDetails(String packageName) {
        Intent intent = new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
        intent.setData(android.net.Uri.parse("package:" + packageName));
        host.startActivity(intent);
    }

    /**
     * v21166 P1-3：文件权限行——右侧实时显示「所有文件访问」授权状态（随页面刷新自动更新）；
     * 未授权时点击跳申请页，已授权时点击给出提示。
     */
    private View filePermRow() {
        LinearLayout row = UiKit.row(host);
        row.addView(UiKit.titleBlock(host, "文件权限", "所有文件访问的授权状态与申请"), new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final TextView state = new TextView(host);
        state.setTextSize(12.5f);
        state.setSingleLine(true);
        row.addView(state);
        final Runnable refresh = () -> {
            boolean granted = io.github.stone.sesame.util.PermissionUtil.checkFilePermissions(host);
            String text = granted ? "已授权 ✓" : "未授权";
            if (!text.contentEquals(state.getText())) {
                state.setText(text);
            }
            state.setTextColor(granted ? 0xFF157A47 : 0xFFB05A17);
        };
        refresh.run();
        summaryRefreshers.add(refresh);
        row.setOnClickListener(v -> {
            if (io.github.stone.sesame.util.PermissionUtil.checkFilePermissions(host)) {
                ToastUtil.show(host, "已授权，无需操作");
            } else {
                requestFilePermissions();
            }
        });
        return row;
    }

    /**
     * v21166 P1-3：跳系统「所有文件访问」申请页；个别 ROM 拦截单应用页时退回全局管理页。
     * 与首页横幅用的是同一套目标页，行为保持一致。
     */
    private void requestFilePermissions() {
        try {
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                Intent appIntent = new Intent(android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION);
                appIntent.setData(android.net.Uri.parse("package:" + host.getPackageName()));
                host.startActivity(appIntent);
            } else {
                ToastUtil.show(host, "当前系统按旧存储权限运行，请去系统设置手动开启");
            }
        } catch (Throwable t) {
            Log.printStackTrace(t);
            try {
                host.startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
            } catch (Throwable t2) {
                ToastUtil.show(host, "打不开权限设置页");
            }
        }
    }

    /** v21168 P3：项目与更新卡——ST/GR/Love 三行在线检测 + 自动检查开关 + 更新记录 */
    private View projectUpdateCard() {
        LinearLayout card = newCard();
        card.addView(subTitle("项目与更新"));
        for (int p = 0; p < UpdateChecker.COUNT; p++) {
            if (p > 0) {
                card.addView(UiKit.divider(host));
            }
            card.addView(projectUpdateRow(p));
        }
        card.addView(UiKit.divider(host));
        card.addView(actionRow("检测更新", this::startUpdateCheck));
        addRows(card, UPDATE_AUTO, false);
        card.addView(UiKit.divider(host));
        card.addView(actionRow("更新记录", this::openUpdateLog));
        // 进入关于页：先渲染上次缓存，再后台重新检测三个项目并刷新
        renderUpdateStates();
        startUpdateCheck();
        return card;
    }

    /** 三项目行：左项目名+当前/基线，右最新版+状态；点击打开发布页（失败时点击重试） */
    private View projectUpdateRow(final int p) {
        LinearLayout row = UiKit.row(host);
        row.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout left = new LinearLayout(host);
        left.setOrientation(LinearLayout.VERTICAL);
        TextView name = new TextView(host);
        name.setText(UpdateChecker.projectName(p));
        name.setTextSize(14.5f);
        name.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        name.setTextColor(UiKit.TEXT_PRIMARY);
        left.addView(name);
        TextView base = new TextView(host);
        base.setText(p == UpdateChecker.ST
                ? "当前 " + aboutVersionText()
                : "移植基线 " + UpdateChecker.baseline(p));
        base.setTextSize(11.5f);
        base.setTextColor(UiKit.TEXT_SECONDARY);
        left.addView(base);
        row.addView(left, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView latest = new TextView(host);
        latest.setTextSize(12f);
        latest.setSingleLine(true);
        updateLatestViews[p] = latest;
        row.addView(latest);

        TextView arrow = new TextView(host);
        arrow.setText(" ›");
        arrow.setTextSize(14f);
        arrow.setTextColor(0xFFB4BAC6);
        row.addView(arrow);

        row.setOnClickListener(v -> {
            if (UpdateChecker.getResult(p).error) {
                startUpdateCheck();
            } else {
                openUrl(UpdateChecker.releasesPage(p));
            }
        });
        return row;
    }

    /** 刷新三行「最新」状态文本（主线程调用） */
    private void renderUpdateStates() {
        for (int p = 0; p < UpdateChecker.COUNT; p++) {
            TextView tv = updateLatestViews[p];
            if (tv == null) {
                continue;
            }
            if (UpdateChecker.isChecking()) {
                tv.setText("检测中…");
                tv.setTextColor(UiKit.TEXT_SECONDARY);
                continue;
            }
            UpdateChecker.Result r = UpdateChecker.getResult(p);
            if (r.error) {
                tv.setText("检测失败 · 点按重试");
                tv.setTextColor(0xFFD97706);
            } else if (TextUtils.isEmpty(r.latest)) {
                tv.setText("点按检测新版本");
                tv.setTextColor(UiKit.TEXT_SECONDARY);
            } else if (p == UpdateChecker.ST && r.hasUpdate) {
                tv.setText("最新 " + r.latest + " · 有新版");
                tv.setTextColor(0xFFD93025);
                tv.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            } else if (p == UpdateChecker.ST) {
                tv.setText("最新 " + r.latest + " · 已是最新");
                tv.setTextColor(0xFF188038);
            } else {
                // v21175：GR / Love 只展示最新版号，不再提示「有新版」
                tv.setText("最新版 " + r.latest);
                tv.setTextColor(0xFF188038);
            }
        }
    }

    private void startUpdateCheck() {
        renderUpdateStates();
        UpdateChecker.checkAll(currentVersionCode(), () ->
                host.runOnUiThread(this::renderUpdateStates));
    }

    private int currentVersionCode() {
        try {
            return host.getPackageManager().getPackageInfo(host.getPackageName(), 0).versionCode;
        } catch (Throwable t) {
            return -1;
        }
    }

    /** v21171 修订：①整包备份 ②云端备份 ③统计导入导出 ④自动滚动备份（最后，用户指定顺序）。
     *  原「账号配置」区撤销：导出/导入配置本就在配置页三点菜单，「恢复最近备份」也已挪入该菜单。 */
    private View pageBackup() {
        LinearLayout wrap = new LinearLayout(host);
        wrap.setOrientation(LinearLayout.VERTICAL);

        // ① 整包备份
        LinearLayout c3 = newCard();
        c3.addView(subTitle("整包备份"));
        c3.addView(actionRow("立即整包备份", "所有账号的设置和统计，打包存到 Download/Sesame-ST/full_backup", this::doFullBackup));
        c3.addView(UiKit.divider(host));
        c3.addView(actionRow("整包恢复", "从备份包还原，恢复前自动留底，还原后需重启支付宝", this::chooseFullRestorePackage));
        wrap.addView(c3);

        // ② 云端备份（v21170 P4-3）
        LinearLayout c5 = newCard();
        c5.addView(subTitle("云端备份（WebDAV）"));
        c5.addView(authRow("服务器地址", "默认坚果云", 0));
        c5.addView(UiKit.divider(host));
        c5.addView(authRow("账号", "坚果云邮箱", 1));
        c5.addView(UiKit.divider(host));
        c5.addView(authRow("应用密码", "只存本机，不进备份包", 2));
        addRows(c5, WEBDAV_POLICY, true);
        c5.addView(actionRow("测试连接", "", this::testCloud));
        c5.addView(UiKit.divider(host));
        c5.addView(actionRow("立即上传", "打一份最新整包，传到云端", this::doCloudUpload));
        c5.addView(UiKit.divider(host));
        c5.addView(actionRow("云端恢复", "下载本机或其他设备的备份来还原", this::cloudRestore));
        wrap.addView(c5);

        // ③ 统计导入导出
        LinearLayout c4 = newCard();
        c4.addView(subTitle("统计导入导出"));
        c4.addView(actionRow("导出统计", "选账号导出，存到 Download/Sesame-ST", this::exportStatistics));
        c4.addView(UiKit.divider(host));
        c4.addView(actionRow("导入统计", "按账号对应还原，ID 一致才导入", this::importStatistics));
        wrap.addView(c4);

        // ④ 自动滚动备份（全局，置最后——v21171 用户要求）
        LinearLayout c2 = newCard();
        c2.addView(subTitle("自动滚动备份"));
        addRows(c2, BACKUP_POLICY, true);
        wrap.addView(c2);

        return wrap;
    }

    // ---------------- ⑤ 云端备份 ----------------

    private String authRowValue(int kind) {
        if (kind == 0) {
            return io.github.stone.sesame.util.WebDavClient.getServer().replace("https://", "");
        }
        if (kind == 1) {
            String a = io.github.stone.sesame.util.WebDavClient.getAccount();
            return a.isEmpty() ? "未设置" : a;
        }
        return io.github.stone.sesame.util.WebDavClient.getPassword().isEmpty()
                ? "未设置" : "已设置";
    }

    private View authRow(String title, String desc, final int kind) {
        final TextView[] tvRef = new TextView[1];
        return UiKit.valueRow(host, title, desc, authRowValue(kind),
                () -> editAuthField(kind, tvRef), tv -> tvRef[0] = tv);
    }

    /** 凭据编辑弹窗：服务器/账号文本；密码默认星号、勾选可切换显示（12-25 用户要求可显示或隐藏） */
    private void editAuthField(final int kind, final TextView[] tvRef) {
        String title = kind == 0 ? "服务器地址" : kind == 1 ? "账号（坚果云邮箱）" : "应用密码";
        LinearLayout box = new LinearLayout(host);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = UiKit.dp(host, 18);
        box.setPadding(pad, UiKit.dp(host, 6), pad, 0);
        final android.widget.EditText input = new android.widget.EditText(host);
        if (kind == 0) {
            input.setText(io.github.stone.sesame.util.WebDavClient.getServer());
        } else if (kind == 1) {
            input.setText(io.github.stone.sesame.util.WebDavClient.getAccount());
        } else {
            input.setText(io.github.stone.sesame.util.WebDavClient.getPassword());
            input.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                    | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        }
        box.addView(input, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        if (kind == 2) {
            android.widget.CheckBox show = new android.widget.CheckBox(host);
            show.setText("显示密码");
            show.setTextSize(13f);
            show.setOnCheckedChangeListener((b, checked) -> {
                input.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                        | (checked ? android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                        : android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD));
                input.setSelection(input.getText().length());
            });
            box.addView(show);
            TextView tip = new TextView(host);
            tip.setText("填坚果云「第三方应用密码」，不是登录密码。");
            tip.setTextSize(12f);
            tip.setTextColor(UiKit.TEXT_SECONDARY);
            box.addView(tip);
        }
        new android.app.AlertDialog.Builder(host)
                .setTitle(title)
                .setView(box)
                .setNegativeButton("取消", null)
                .setPositiveButton("保存", (d, w) -> {
                    try {
                        String v = input.getText().toString();
                        if (kind == 0) {
                            io.github.stone.sesame.util.WebDavClient.saveAuth(v, null, null);
                        } else if (kind == 1) {
                            io.github.stone.sesame.util.WebDavClient.saveAuth(null, v, null);
                        } else {
                            io.github.stone.sesame.util.WebDavClient.saveAuth(null, null, v);
                        }
                        if (tvRef[0] != null) {
                            tvRef[0].setText(authRowValue(kind));
                        }
                        ToastUtil.show(host, "已保存");
                    } catch (Exception e) {
                        ToastUtil.show(host, "保存失败：" + e.getMessage());
                    }
                })
                .show();
    }

    private void cloudFail(String title, Exception e) {
        host.runOnUiThread(() -> new android.app.AlertDialog.Builder(host)
                .setTitle(title).setMessage(e.getMessage() == null ? "未知错误" : e.getMessage())
                .setPositiveButton("好", null).show());
    }

    private void testCloud() {
        if (!io.github.stone.sesame.util.WebDavClient.isConfigured()) {
            ToastUtil.show(host, "请先填写账号与应用密码");
            return;
        }
        ToastUtil.show(host, "正在测试连接…");
        new Thread(() -> {
            try {
                final String msg = io.github.stone.sesame.util.WebDavClient
                        .testConnection(SettingsStore.getWebdavDir().getValue());
                host.runOnUiThread(() -> new android.app.AlertDialog.Builder(host)
                        .setTitle("连接成功 ✅").setMessage(msg).setPositiveButton("好", null).show());
            } catch (Exception e) {
                cloudFail("连接失败", e);
            }
        }, "webdav-test").start();
    }

    private void doCloudUpload() {
        if (!io.github.stone.sesame.util.WebDavClient.isConfigured()) {
            ToastUtil.show(host, "请先填写账号与应用密码");
            return;
        }
        ToastUtil.show(host, "正在打整包并上传…");
        new Thread(() -> {
            try {
                java.io.File zip = io.github.stone.sesame.util.FullBackupUtil.createFullBackup("");
                final String msg = io.github.stone.sesame.util.WebDavClient.upload(
                        SettingsStore.getWebdavDir().getValue(),
                        SettingsStore.getWebdavDevice().getValue(), zip,
                        SettingsStore.getWebdavKeepCount().getValue());
                host.runOnUiThread(() -> new android.app.AlertDialog.Builder(host)
                        .setTitle("上传成功 ✅").setMessage(msg).setPositiveButton("好", null).show());
            } catch (Exception e) {
                cloudFail("上传失败", e);
            }
        }, "webdav-upload").start();
    }

    private void cloudRestore() {
        if (!io.github.stone.sesame.util.WebDavClient.isConfigured()) {
            ToastUtil.show(host, "请先填写账号与应用密码");
            return;
        }
        ToastUtil.show(host, "正在读取云端列表…");
        new Thread(() -> {
            try {
                final String dir = SettingsStore.getWebdavDir().getValue();
                final java.util.List<String> names = new java.util.ArrayList<>();
                for (String n : io.github.stone.sesame.util.WebDavClient.listNames(dir)) {
                    if (n.endsWith(".zip")) {
                        names.add(n);
                    }
                }
                names.sort(java.util.Collections.reverseOrder());
                host.runOnUiThread(() -> {
                    if (names.isEmpty()) {
                        ToastUtil.show(host, "云端目录暂无备份包");
                        return;
                    }
                    final String[] items = names.toArray(new String[0]);
                    new android.app.AlertDialog.Builder(host)
                            .setTitle("云端恢复 · 选择备份包")
                            .setItems(items, (d, w) -> confirmCloudDownload(dir, items[w]))
                            .setNegativeButton("取消", null).show();
                });
            } catch (Exception e) {
                cloudFail("读取云端列表失败", e);
            }
        }, "webdav-list").start();
    }

    private void confirmCloudDownload(final String dir, final String name) {
        String device = SettingsStore.getWebdavDevice().getValue();
        final boolean mine = name.startsWith("SesameST_" + device + "_");
        String msg = (mine ? "" : "这不是本设备的备份，还原会覆盖本机设置。\n\n")
                + "将下载并还原：\n" + name
                + "\n\n先自动留底，完成后需重启支付宝。";
        new android.app.AlertDialog.Builder(host)
                .setTitle(mine ? "确认云端恢复" : "这是其他设备的备份")
                .setMessage(msg)
                .setNegativeButton("取消", null)
                .setPositiveButton("开始恢复", (d, w) -> {
                    ToastUtil.show(host, "正在下载…");
                    new Thread(() -> {
                        try {
                            final java.io.File f = io.github.stone.sesame.util.WebDavClient.download(dir, name);
                            host.runOnUiThread(() -> confirmFullRestore(f));
                        } catch (Exception e) {
                            cloudFail("下载失败", e);
                        }
                    }, "webdav-dl").start();
                })
                .show();
    }

    /** 小字说明行 */
    private TextView hintText(String text) {
        TextView tv = new TextView(host);
        tv.setText(text);
        tv.setTextSize(12f);
        tv.setTextColor(UiKit.TEXT_SECONDARY);
        tv.setPadding(UiKit.dp(host, 14), UiKit.dp(host, 4), UiKit.dp(host, 14), UiKit.dp(host, 12));
        return tv;
    }

    /** 带描述的动作行 */
    private View actionRow(String title, String desc, final Runnable onClick) {
        LinearLayout row = UiKit.row(host);
        row.addView(UiKit.titleBlock(host, title, desc), new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView arrow = new TextView(host);
        arrow.setText("›");
        arrow.setTextSize(16);
        arrow.setTextColor(0xFFC8C9CC);
        row.addView(arrow);
        row.setOnClickListener(v -> onClick.run());
        return row;
    }

    /** 关于软件（v21161）：顶部一行——小头像 + 芝麻粒-ST + 版本号 */
    private View aboutHeaderCard() {
        LinearLayout card = newCard();
        LinearLayout row = UiKit.row(host);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(UiKit.dp(host, 14), UiKit.dp(host, 12), UiKit.dp(host, 14), UiKit.dp(host, 12));

        TextView avatar = new TextView(host);
        avatar.setText("芝");
        avatar.setTextSize(14);
        avatar.setTextColor(0xFFFFFFFF);
        avatar.setGravity(Gravity.CENTER);
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        bg.setColor(UiKit.BLUE);
        avatar.setBackground(bg);
        int size = UiKit.dp(host, 34);
        row.addView(avatar, new LinearLayout.LayoutParams(size, size));

        TextView name = new TextView(host);
        name.setText("芝麻粒-ST");
        name.setTextSize(14.5f);
        name.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        name.setTextColor(UiKit.TEXT_PRIMARY);
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        np.leftMargin = UiKit.dp(host, 9);
        row.addView(name, np);

        TextView ver = new TextView(host);
        ver.setText(aboutVersionText());
        ver.setTextSize(12f);
        ver.setTextColor(UiKit.TEXT_SECONDARY);
        LinearLayout.LayoutParams vp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        vp.leftMargin = UiKit.dp(host, 8);
        row.addView(ver, vp);

        card.addView(row);
        return card;
    }

    /** 关于软件（v21168）：文档按钮独立成卡；原「项目链接」chip 行并入 projectUpdateCard */
    private View aboutDocsCard() {
        LinearLayout card = newCard();

        LinearLayout docBlock = new LinearLayout(host);
        docBlock.setOrientation(LinearLayout.VERTICAL);
        docBlock.setPadding(UiKit.dp(host, 14), UiKit.dp(host, 10), UiKit.dp(host, 14), UiKit.dp(host, 13));
        docBlock.addView(blockLabel("文档"));
        docBlock.addView(chipRow(
                new String[]{"使用说明", "免责声明", "开源致谢"},
                new Runnable[]{
                        () -> host.startActivity(new android.content.Intent(host,
                                io.github.stone.sesame.ui.NativeManualActivity.class)),
                        () -> showDocDialog("免责声明", AboutContent.DISCLAIMER),
                        () -> showDocDialog("开源致谢", AboutContent.CREDITS)
                }));
        card.addView(docBlock);
        return card;
    }

    private TextView blockLabel(String text) {
        TextView tv = new TextView(host);
        tv.setText(text);
        tv.setTextSize(11.5f);
        tv.setTextColor(UiKit.TEXT_SECONDARY);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = UiKit.dp(host, 8);
        tv.setLayoutParams(lp);
        return tv;
    }

    private LinearLayout chipRow(String[] labels, final Runnable[] actions) {
        LinearLayout row = new LinearLayout(host);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            TextView chip = new TextView(host);
            chip.setText(labels[i]);
            chip.setTextSize(12.5f);
            chip.setGravity(Gravity.CENTER);
            chip.setTextColor(0xFF1F6FEB);
            chip.setSingleLine(true);
            chip.setPadding(UiKit.dp(host, 4), UiKit.dp(host, 7), UiKit.dp(host, 4), UiKit.dp(host, 7));
            android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
            bg.setCornerRadius(UiKit.dp(host, 999));
            bg.setColor(0xFFF2F6FD);
            bg.setStroke(UiKit.dp(host, 1), 0xFFD9E7FB);
            chip.setBackground(bg);
            chip.setOnClickListener(v -> actions[idx].run());
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) {
                lp.leftMargin = UiKit.dp(host, 7);
            }
            row.addView(chip, lp);
        }
        return row;
    }

    private String aboutVersionText() {
        String name = "";
        try {
            name = io.github.stone.sesame.data.ViewAppInfo.getAppVersion();
        } catch (Throwable ignored) {
        }
        String code = "";
        try {
            code = String.valueOf(host.getPackageManager().getPackageInfo(host.getPackageName(), 0).versionCode);
        } catch (Throwable ignored) {
        }
        if (code.isEmpty()) {
            return name;
        }
        return name + " (v" + code + ")";
    }

    private void openUrl(String url) {
        try {
            host.startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)));
        } catch (Throwable t) {
            ToastUtil.show(host, "没有可用的浏览器");
        }
    }

    private void showDocDialog(String title, String body) {
        ScrollView sv = new ScrollView(host);
        TextView tv = new TextView(host);
        tv.setText(body);
        tv.setTextSize(13.5f);
        tv.setTextColor(0xFF2B2F36);
        tv.setLineSpacing(UiKit.dp(host, 4), 1f);
        int pad = UiKit.dp(host, 16);
        tv.setPadding(pad, pad, pad, pad);
        sv.addView(tv);
        new android.app.AlertDialog.Builder(host)
                .setTitle(title)
                .setView(sv)
                .setPositiveButton("知道了", null)
                .show();
    }

    /** 二级页里的小标题：不再可折叠（进二级页后内容已经不长） */
    private View subTitle(String title) {
        LinearLayout header = new LinearLayout(host);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setBackgroundColor(UiKit.SUB_BG);
        header.setPadding(UiKit.dp(host, 22), UiKit.dp(host, 6), UiKit.dp(host, 12), UiKit.dp(host, 6));

        TextView name = new TextView(host);
        name.setText(title);
        name.setTextSize(13);
        name.setTextColor(UiKit.SUB_TEXT);
        name.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        header.addView(name, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return header;
    }

    private boolean isFieldVisible(String code) {
        ModelField<?> field = field(code);
        if (field == null) {
            return false;
        }
        // 值依赖：如「支付宝种子列表」只在种子来源=支付宝种子时显示
        if (FieldDepend.hiddenByValue(code, this::field)) {
            return false;
        }
        String parent = field.getParentCode();
        if (TextUtils.isEmpty(parent)) {
            return true;
        }
        ModelField<?> parentField = field(parent);
        return parentField == null || Boolean.TRUE.equals(parentField.getValue());
    }

    private ModelField<?> field(String code) {
        try {
            return SettingsStore.getFields().get(code);
        } catch (Throwable t) {
            return null;
        }
    }

    /** 与网页 getBaseSettings 一致：非切号字段优先读全局值 */
    private String fieldValue(String code) {
        ModelField<?> f = field(code);
        if (f == null) {
            return "";
        }
        boolean accountSwitch = f.getClass().getName().contains("AccountSwitch");
        if (!accountSwitch) {
            String gv = SettingsStore.get(code);
            if (gv != null) {
                return gv;
            }
        }
        String value = f.getConfigValue();
        return value == null ? "" : value;
    }

    private View buildRow(final String code, String name, String desc) {
        ModelField<?> f = field(code);
        String type = f == null ? "" : f.getType();
        if ("BOOLEAN".equals(type)) {
            if ("accountSwitchEnabled".equals(code)) {
                LinearLayout row = UiKit.row(host);
                row.addView(UiKit.titleBlock(host, name, desc), new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                row.addView(miniButton("⏩ 立即", () -> sendSwitchCommand("now")));
                row.addView(miniButton("🔴 停止", () -> sendSwitchCommand("stop")));
                final Switch sw = new Switch(host);
                sw.setChecked("true".equals(fieldValue(code)));
                UiKit.bindSwitch(sw, checked -> {
                    if (refreshingValues) {
                        return;
                    }
                    setBaseSetting(code, String.valueOf(checked));
                }, 26, 46);
                row.addView(sw);
                registerBinding(code, row, () -> {
                    boolean v = "true".equals(fieldValue(code));
                    if (sw.isChecked() != v) {
                        sw.setChecked(v);
                    }
                });
                return row;
            }
            final Switch[] swRef = new Switch[1];
            View row = UiKit.switchRow(host, name, desc, "true".equals(fieldValue(code)),
                    true,
                    checked -> {
                        if (refreshingValues) {
                            return;
                        }
                        setBaseSetting(code, String.valueOf(checked));
                    },
                    26, 46,
                    sw -> swRef[0] = sw);
            registerBinding(code, row, () -> {
                if (swRef[0] != null) {
                    boolean v = "true".equals(fieldValue(code));
                    if (swRef[0].isChecked() != v) {
                        swRef[0].setChecked(v);
                    }
                }
            });
            return row;
        }
        if (INLINE_NUMERIC.contains(code)) {
            final EditText[] inputRef = new EditText[1];
            final UiKit.TextSetter[] setterRef = new UiKit.TextSetter[1];
            View row = UiKit.inputRow(host, name, desc, fieldValue(code), "请输入", true, true,
                    text -> saveInlineSetting(code, text),
                    (input, setter) -> {
                        inputRef[0] = input;
                        setterRef[0] = setter;
                    });
            registerBinding(code, row, () -> {
                if (inputRef[0] != null && !inputRef[0].hasFocus() && setterRef[0] != null) {
                    String v = fieldValue(code);
                    if (!v.contentEquals(String.valueOf(inputRef[0].getText()))) {
                        setterRef[0].setValue(v);
                    }
                }
            });
            return row;
        }
        final TextView[] tvRef = new TextView[1];
        View row = UiKit.valueRow(host, name, desc, valueText(code),
                () -> openFieldEditor(code), tv -> tvRef[0] = tv);
        registerBinding(code, row, () -> {
            if (tvRef[0] != null) {
                String v = valueText(code);
                if (!v.contentEquals(tvRef[0].getText())) {
                    tvRef[0].setText(v);
                }
            }
        });
        return row;
    }

    /** 行内输入保存：先写字段（自带范围/单位处理），再落盘设置并对齐各行显示 */
    private void saveInlineSetting(String code, String text) {
        try {
            ModelField<?> f = field(code);
            if (f != null) {
                f.setConfigValue(text);
                SettingsStore.put(code, f.getConfigValue());
            } else {
                SettingsStore.put(code, text);
            }
            content.post(this::refreshValues);
        } catch (Throwable t) {
            Log.printStackTrace(t);
            ToastUtil.show(host, "保存失败");
        }
    }

    private void registerBinding(String code, View row, Runnable refresh) {
        fieldRows.add(new FieldRowBinding(code, row, refresh));
    }

    /**
     * 设置页统一刷新：以配置为准，只更新各行显示；有显隐变化时才重建本页并恢复滚动位置。
     * 触发时机：进入/切回设置页、窗口重新拿到焦点（弹窗关闭）、每 2 秒定时。
     */
    public void refreshValues() {
        if (!ready || refreshingValues || !isShown()) {
            return;
        }
        refreshingValues = true;
        try {
            boolean needRebuild = false;
            for (FieldRowBinding b : fieldRows) {
                boolean shouldShow = isFieldVisible(b.code);
                boolean currently = b.row.getVisibility() == View.VISIBLE;
                if (shouldShow != currently) {
                    needRebuild = true;
                    break;
                }
            }
            if (needRebuild) {
                final int y = scroll == null ? 0 : scroll.getScrollY();
                render();
                if (scroll != null) {
                    scroll.post(() -> scroll.scrollTo(0, y));
                }
                return;
            }
            for (FieldRowBinding b : fieldRows) {
                try {
                    b.refresh.run();
                } catch (Throwable ignored) {
                }
            }
            if (switchStateView != null) {
                String st = switchState();
                if (!st.contentEquals(switchStateView.getText())) {
                    switchStateView.setText(st);
                }
            }
            for (Runnable r : summaryRefreshers) {
                try {
                    r.run();
                } catch (Throwable ignored) {
                }
            }
        } catch (Throwable t) {
            Log.printStackTrace(t);
        } finally {
            refreshingValues = false;
        }
    }

    private String valueText(String code) {
        ModelField<?> f = field(code);
        String value = fieldValue(code);
        if (f == null) {
            return value;
        }
        if ("aiTongyiToken".equals(code) || "aiGeminiToken".equals(code)) {
            return value == null || value.isEmpty() ? "未设置" : "已设置";
        }
        if (value.isEmpty() || "[]".equals(value) || "{}".equals(value)) {
            return "未设置";
        }
        String type = f.getType();
        if ("CHOICE".equals(type)) {
            Object expand = f.getExpandKey();
            int index = parseInt(value, -1);
            if (expand instanceof String[]) {
                String[] options = (String[]) expand;
                if (index >= 0 && index < options.length) {
                    return options[index];
                }
            } else if (expand instanceof List) {
                List<?> options = (List<?>) expand;
                if (index >= 0 && index < options.size()) {
                    return String.valueOf(options.get(index));
                }
            }
        }
        if ("SELECT_AND_COUNT".equals(type)) {
            try {
                JSONObject object = new JSONObject(value);
                int count = object.length();
                return count > 0 ? count + " 项" : "未设置";
            } catch (Throwable t) {
                return value;
            }
        }
        if ("ACCOUNT_LIST".equals(type)) {
            try {
                JSONArray array = new JSONArray(value);
                int on = 0;
                for (int i = 0; i < array.length(); i++) {
                    Object item = array.opt(i);
                    if (item instanceof JSONObject) {
                        if (((JSONObject) item).optBoolean("switchEnabled", false)) {
                            on++;
                        }
                    } else if (item != null) {
                        on++;
                    }
                }
                return on + " 参与 / " + array.length() + " 账号";
            } catch (Throwable t) {
                return value;
            }
        }
        if (value.startsWith("[")) {
            try {
                JSONArray array = new JSONArray(value);
                return array.length() > 0 ? array.length() + " 个" : "未设置";
            } catch (Throwable t) {
                return value;
            }
        }
        if ("true".equals(value)) {
            return "开启";
        }
        if ("false".equals(value)) {
            return "关闭";
        }
        return value;
    }

    private int parseInt(String text, int defaultValue) {
        try {
            return Integer.parseInt(text == null ? "" : text.trim());
        } catch (Throwable t) {
            return defaultValue;
        }
    }

    /** 与网页 setBaseSetting 一致：写全局配置 + 同步写字段（切号类字段落到 config_common.json） */
    private void setBaseSetting(String code, String value) {
        try {
            SettingsStore.put(code, value);
            // v21173 P5-1：关闭黑名单周期重置时清掉排期，避免重新打开后沿用旧到期时间立即清空
            if ("governance_blacklistResetEnabled".equals(code) && !"true".equals(value)) {
                SettingsStore.clearBlacklistResetState();
            }
            ModelField<?> f = field(code);
            if (f != null) {
                f.setConfigValue(value);
            }
            // 开关项改了：不重建整页，统一刷新会更新显示并处理子项显隐
            content.post(this::refreshValues);
        } catch (Throwable t) {
            Log.printStackTrace(t);
            ToastUtil.show(host, "保存失败");
        }
    }

    /** 非开关行：调用原有原生字段控件；对话框保存/关闭后落盘并刷新该行显示 */
    private void openFieldEditor(String code) {
        // 「切换账号定时执行」：不再用逗号文本输入，改为窗体（每个时间点单独配切号间隔）
        if ("accountSwitchScheduleTimes".equals(code)) {
            io.github.stone.sesame.ui.SchedulePlanDialog.show(host, this::refreshValues);
            return;
        }
        if ("aiTongyiModel".equals(code) || "aiGeminiModel".equals(code)) {
            showModelChooser(code);
            return;
        }
        ModelField<?> f = field(code);
        if (f == null) {
            ToastUtil.show(host, "配置项不存在");
            return;
        }
        // 账号配置列表：自带弹窗，确定后通过回调立即刷新本行（9/9 → 7/9 当场变）
        if (f instanceof AccountSwitchListModelField) {
            View view = ((AccountSwitchListModelField) f).getView(host, this::refreshValues);
            if (view == null) {
                ToastUtil.show(host, "暂无编辑界面");
                return;
            }
            view.performClick();
            return;
        }
        // 选择/多选列表：弹窗关闭后落盘并刷新“已设置数/N 项”
        if (f instanceof SelectModelField || f instanceof SelectAndCountModelField) {
            View view = f.getView(host);
            if (view == null) {
                ToastUtil.show(host, "暂无编辑界面");
                return;
            }
            final String editCode = code;
            final ModelField<?> editField = f;
            ListDialog.setAfterDismissCallback(() -> afterEditorClosed(editCode, editField));
            view.performClick();
            return;
        }
        // 单选项：选择弹窗关闭后落盘并刷新当前选项文字
        if (f instanceof ChoiceModelField) {
            final String editCode = code;
            final ModelField<?> editField = f;
            ChoiceDialog.show(host, f.getName(), (ChoiceModelField) f,
                    () -> afterEditorClosed(editCode, editField));
            return;
        }
        View view = f.getView(host);
        if (view == null) {
            ToastUtil.show(host, "暂无编辑界面");
            return;
        }
        final String editCode = code;
        final ModelField<?> editField = f;
        StringDialog.setStaticCallback(() -> {
            try {
                SettingsStore.put(editCode, editField.getConfigValue());
            } catch (Throwable t) {
                Log.printStackTrace(t);
            }
            refreshValues();
        });
        view.performClick();
    }

    private void afterEditorClosed(String code, ModelField<?> field) {
        try {
            if (field != null) {
                SettingsStore.put(code, field.getConfigValue());
            }
        } catch (Throwable t) {
            Log.printStackTrace(t);
        }
        refreshValues();
    }

    private View actionRow(String title, final Runnable onClick) {
        LinearLayout row = UiKit.row(host);
        TextView name = new TextView(host);
        name.setText(title);
        name.setTextSize(15);
        name.setTextColor(UiKit.TEXT_PRIMARY);
        row.addView(name, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView arrow = new TextView(host);
        arrow.setText("›");
        arrow.setTextSize(16);
        arrow.setTextColor(0xFFC8C9CC);
        row.addView(arrow);

        row.setOnClickListener(v -> onClick.run());
        return row;
    }

    private TextView miniButton(String text, final Runnable onClick) {
        TextView tv = new TextView(host);
        tv.setText(text);
        tv.setTextSize(12.5f);
        tv.setTextColor(0xFF1989FA);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(UiKit.dp(host, 8), UiKit.dp(host, 3), UiKit.dp(host, 8), UiKit.dp(host, 3));
        tv.setBackgroundResource(R.drawable.st_bg_tag);
        tv.setOnClickListener(v -> onClick.run());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.leftMargin = UiKit.dp(host, 6);
        tv.setLayoutParams(params);
        return tv;
    }

    // ==================== 切号状态 ====================

    private String switchState() {
        try {
            AccountSwitchConfig.Snapshot cfg = AccountSwitchConfig.readFresh();
            if (!cfg.isAccountSwitchEnabled()) {
                return "自动切号已关闭";
            }
            String curUid = UserIdMap.getRealCurrentUid();
            String curName = TextUtils.isEmpty(curUid) ? "未知" : UserIdMap.getShowName(curUid);
            if (!TextUtils.isEmpty(curUid) && (TextUtils.isEmpty(curName) || curName.contains("*")
                    || curName.equals(curUid) || "未知用户".equals(curName) || curName.matches("\\d+"))) {
                String nick = NicknameStore.get(curUid);
                if (!TextUtils.isEmpty(nick) && !nick.contains("*")) {
                    curName = nick;
                }
            }
            long now = System.currentTimeMillis();
            JSONObject state = new JSONObject();
            try {
                java.io.File sf = new java.io.File(FileUtil.CONFIG_DIRECTORY_FILE, "switch_state.json");
                if (sf.exists()) {
                    String text = FileUtil.readFromFile(sf);
                    if (!TextUtils.isEmpty(text)) {
                        state = new JSONObject(text);
                    }
                }
            } catch (Throwable ignored) {
            }
            String main;
            JSONObject wait = state.optJSONObject("roundWait");
            if (wait != null && wait.optBoolean("awaitingResume", false)
                    && wait.optLong("resumeAt", 0) > now) {
                long remain = (wait.optLong("resumeAt", 0) - now + 59_999L) / 60_000L;
                main = "轮次等待 ｜ " + curName + " ｜ 还需 " + remain + " 分钟";
            } else {
                JSONObject run = state.optJSONObject("runStart");
                long intervalMin = io.github.stone.sesame.hook.AccountSwitchController
                        .effectiveIntervalMinutes(cfg);
                if (run != null && intervalMin > 0 && !TextUtils.isEmpty(curUid)
                        && curUid.equals(run.optString("uid", ""))) {
                    long at = run.optLong("at", 0);
                    long remain = (at + intervalMin * 60_000L - now + 59_999L) / 60_000L;
                    if (remain < 0) {
                        remain = 0;
                    }
                    main = "运行中 ｜ " + curName + " ｜ " + remain + " 分钟后切号";
                } else {
                    main = "运行中 ｜ " + curName;
                }
            }
            JSONObject skip = state.optJSONObject("skip");
            int badCount = 0;
            if (skip != null) {
                for (java.util.Iterator<String> it = skip.keys(); it.hasNext(); ) {
                    String uid = it.next();
                    Object value = skip.opt(uid);
                    long until = value instanceof JSONObject
                            ? ((JSONObject) value).optLong("until", 0) : skip.optLong(uid, 0);
                    if (until > now) {
                        badCount++;
                    }
                }
            }
            return badCount > 0 ? main + " ｜ ⚠️ " + badCount + " 个待登录" : main;
        } catch (Throwable t) {
            return "";
        }
    }

    // ==================== 动作 ====================

    private void sendSwitchCommand(String action) {
        try {
            java.io.File file = new java.io.File(FileUtil.CONFIG_DIRECTORY_FILE, "switch_command.json");
            String json = "{\"action\":\"" + action + "\",\"time\":" + System.currentTimeMillis() + "}";
            if (FileUtil.write2File(json, file)) {
                ToastUtil.show(host, "已发送" + ("now".equals(action) ? "立即切号" : "停止切号") + "指令");
            } else {
                ToastUtil.show(host, "指令发送失败");
            }
        } catch (Throwable t) {
            ToastUtil.show(host, "指令发送失败：" + t.getMessage());
        }
    }

    private static final String TAG = "SettingsPage";

    /** root 探测候选：多路径逐个试（Love 1.6.6 同款） */
    private static final String[] ROOT_BINS = {
            "/system/bin/su", "su", "/debug_ramdisk/su", "/sbin/su", "/data/adb/ksu/bin/su"
    };

    /** 强制重启命令：整条在 root shell 里执行，杀支付宝时 root shell 不会被带走 */
    private static final String RESTART_CMD =
            "am force-stop com.eg.android.AlipayGphone >/dev/null 2>&1; sleep 1.5; "
                    + "am start -n com.eg.android.AlipayGphone/com.eg.android.AlipayGphone.AlipayLogin >/dev/null 2>&1";

    /** 0=结束，1=启动，2=重启（先多路径探测 root；无 root 时重启改走模块重载广播 + 拉起支付宝） */
    private void runProcessAction(int action) {
        new Thread(() -> {
            String text = "执行失败";
            try {
                boolean hasRoot = isRootAvailable();
                Log.record("进程控制[" + action + "]：root 可用=" + hasRoot);
                if (action == 2) {
                    if (hasRoot && runRootCmd(RESTART_CMD) == 0) {
                        Log.i(TAG, "已通过 root 强制重启支付宝");
                        text = "正在强制重启支付宝…";
                    } else {
                        boolean ok = restartWithoutRoot();
                        text = ok ? "已通过模块重载重启支付宝（未 root）" : "重启失败，请手动打开支付宝";
                    }
                } else if (!hasRoot) {
                    text = action == 0 ? "未获得 root，无法结束支付宝" : "未获得 root，无法启动支付宝";
                } else {
                    int code = runRootCmd(action == 0 ? KILL_CMD : START_CMD);
                    if (code == 0) {
                        text = action == 0 ? "已执行结束（如被保活，会立即拉起）" : "已执行启动";
                    } else {
                        text = action == 0 ? "结束失败（exit=" + code + "）" : "启动失败（exit=" + code + "）";
                    }
                }
            } catch (Throwable t) {
                Log.printStackTrace(TAG, t);
                text = "执行失败：" + t.getMessage();
            }
            final String finalText = text;
            Log.record("进程控制[" + action + "]：" + text);
            host.runOnUiThread(() -> ToastUtil.show(host, finalText));
        }, "native-settings-root").start();
    }

    /** 同步探测 root：su -c id 3 秒超时，退出码 0 且输出含 uid=0 才算有 root。 */
    private boolean isRootAvailable() {
        for (String bin : ROOT_BINS) {
            try {
                Process p = Runtime.getRuntime().exec(new String[]{bin, "-c", "id"});
                try {
                    p.getOutputStream().close();
                } catch (Throwable ignored) {
                }
                if (!p.waitFor(3, java.util.concurrent.TimeUnit.SECONDS)) {
                    try {
                        p.destroy();
                    } catch (Throwable ignored) {
                    }
                    continue;
                }
                String out = readStream(p.getInputStream());
                Log.i(TAG, "root 探测 " + bin + " exit=" + p.exitValue() + " out=" + out.trim());
                if (p.exitValue() == 0 && out.contains("uid=0")) {
                    return true;
                }
            } catch (Throwable t) {
                Log.i(TAG, "root 探测异常 " + bin + ": " + t.getMessage());
            }
        }
        return false;
    }

    /** 用 root 执行命令，8 秒超时，返回退出码（全失败返回 -1）。 */
    private int runRootCmd(String cmd) {
        for (String bin : ROOT_BINS) {
            try {
                Process p = Runtime.getRuntime().exec(new String[]{bin, "-c", cmd});
                try {
                    p.getOutputStream().close();
                } catch (Throwable ignored) {
                }
                if (!p.waitFor(8, java.util.concurrent.TimeUnit.SECONDS)) {
                    try {
                        p.destroy();
                    } catch (Throwable ignored) {
                    }
                    Log.i(TAG, bin + " 执行超时，继续尝试下一种方式");
                    continue;
                }
                int code = p.exitValue();
                Log.i(TAG, bin + " 执行结束 exit=" + code);
                if (code == 0) {
                    return 0;
                }
            } catch (Throwable t) {
                Log.i(TAG, bin + " 执行失败：" + t.getMessage());
            }
        }
        return -1;
    }

    private static String readStream(java.io.InputStream in) {
        try (java.io.BufferedReader reader = new java.io.BufferedReader(new java.io.InputStreamReader(in))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                sb.append(line).append('\n');
            }
            return sb.toString();
        } catch (Throwable t) {
            return "";
        }
    }

    /** 无 root 兜底：发模块重载广播（宿主整体重载），再把支付宝拉到前台。 */
    private boolean restartWithoutRoot() {
        try {
            Intent reload = new Intent("com.eg.android.AlipayGphone.sesame.restart");
            reload.setPackage("com.eg.android.AlipayGphone");
            host.sendBroadcast(reload);
        } catch (Throwable t) {
            Log.i(TAG, "发送模块重载广播失败：" + t.getMessage());
        }
        try {
            Thread.sleep(600);
        } catch (InterruptedException ignored) {
        }
        try {
            Intent launch = resolveAlipayLaunchIntent();
            if (launch == null) {
                Log.record("重启支付宝：取不到支付宝启动入口");
                return false;
            }
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            host.startActivity(launch);
            Log.record("重启支付宝：已发模块重载广播并拉起支付宝");
            return true;
        } catch (Throwable t) {
            Log.record("重启支付宝：拉起支付宝失败 " + t.getMessage());
            return false;
        }
    }

    /** 取支付宝启动入口：优先 launcher intent；取不到（Android 11+ 包可见性限制）就直接按组件构造登录页意图。 */
    private Intent resolveAlipayLaunchIntent() {
        try {
            PackageManager pm = host.getPackageManager();
            Intent launch = pm.getLaunchIntentForPackage("com.eg.android.AlipayGphone");
            if (launch != null) {
                return launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            }
            Intent probe = new Intent(Intent.ACTION_MAIN);
            probe.addCategory(Intent.CATEGORY_LAUNCHER);
            probe.setPackage("com.eg.android.AlipayGphone");
            java.util.List<android.content.pm.ResolveInfo> resolved = pm.queryIntentActivities(probe, 0);
            if (resolved != null && !resolved.isEmpty()) {
                android.content.pm.ActivityInfo info = resolved.get(0).activityInfo;
                return new Intent(Intent.ACTION_MAIN)
                        .addCategory(Intent.CATEGORY_LAUNCHER)
                        .setComponent(new ComponentName(info.packageName, info.name))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            }
        } catch (Throwable ignored) {
        }
        // 包不可见时 getLaunchIntentForPackage/queryIntentActivities 都返回空；显式组件启动不受可见性限制
        Intent login = new Intent();
        login.setComponent(new ComponentName("com.eg.android.AlipayGphone", "com.eg.android.AlipayGphone.AlipayLogin"));
        login.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return login;
    }

    private void exportLogFile(java.io.File file) {
        try {
            java.io.File out = FileUtil.exportFile(file);
            ToastUtil.show(host, out == null ? "导出失败" : "已导出到: " + out.getPath());
        } catch (Throwable t) {
            ToastUtil.show(host, "导出失败");
        }
    }

    // ==================== v21169 P4 备份与恢复 ====================

    private String currentUidSafe() {
        try {
            String uid = UserIdMap.getRealCurrentUid();
            return uid == null ? "" : uid.trim();
        } catch (Throwable t) {
            return "";
        }
    }

    private String tail(String uid) {
        if (uid == null || uid.isEmpty()) {
            return "无";
        }
        return uid.length() <= 6 ? uid : uid.substring(uid.length() - 6);
    }

    private String accountLabel(String uid) {
        if (uid == null || uid.isEmpty()) {
            return "全局统计";
        }
        // v21171：昵称用模块昵称库（nickname.json），不再用好友表（好友表没有自己的小号，会退化成 uid）
        String name;
        try {
            name = io.github.stone.sesame.util.NicknameStore.get(uid);
        } catch (Throwable t) {
            name = uid;
        }
        return (TextUtils.isEmpty(name) ? uid : name) + "（ID尾号 " + tail(uid) + "）";
    }

    private boolean accountExists(String uid) {
        if (uid == null || uid.isEmpty()) {
            return false;
        }
        if (uid.equals(currentUidSafe())) {
            return true;
        }
        // v21171：本机账号=config 下有该账号目录（统计恢复目标就是写该目录），不再用好友表误判
        try {
            return new java.io.File(FileUtil.CONFIG_DIRECTORY_FILE, uid).isDirectory();
        } catch (Throwable t) {
            return false;
        }
    }

    /** 有统计文件的本机账号列表（扫 config 账号目录），当前账号排最前 */
    private java.util.List<String> accountUids() {
        java.util.List<String> uids = new java.util.ArrayList<>();
        try {
            java.io.File[] dirs = FileUtil.CONFIG_DIRECTORY_FILE.listFiles();
            if (dirs != null) {
                java.util.Arrays.sort(dirs, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
                for (java.io.File d : dirs) {
                    if (d.isDirectory() && d.getName().matches("\\d{10,20}")
                            && new java.io.File(d, "statistics.json").exists()) {
                        uids.add(d.getName());
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        String cur = currentUidSafe();
        if (!cur.isEmpty() && uids.remove(cur)) {
            uids.add(0, cur);
        }
        return uids;
    }

    private String[] accountItems(java.util.List<String> uids) {
        String cur = currentUidSafe();
        String[] items = new String[uids.size()];
        for (int i = 0; i < uids.size(); i++) {
            String uid = uids.get(i);
            items[i] = accountLabel(uid) + (uid.equals(cur) ? "（当前账号）" : "");
        }
        return items;
    }

    /** ③区：立即整包备份 */
    private void doFullBackup() {
        ToastUtil.show(host, "正在打包…");
        new Thread(() -> {
            final java.io.File out = io.github.stone.sesame.util.FullBackupUtil.createFullBackup("");
            host.runOnUiThread(() -> ToastUtil.show(host, out == null
                    ? "整包备份失败"
                    : "备份完成：" + out.getPath() + "（" + (out.length() / 1024) + " KB）"));
        }, "full-backup").start();
    }

    /** v21171：整包列表可复选——勾一个恢复，也可勾选删除（留底/下载/备份标类型，避免越积越乱） */
    private void chooseFullRestorePackage() {
        final java.io.File[] pkgs = io.github.stone.sesame.util.FullBackupUtil.listBackupPackages();
        if (pkgs.length == 0) {
            ToastUtil.show(host, "还没有备份包");
            return;
        }
        String[] items = new String[pkgs.length + 1];
        items[0] = "全选 / 全不选";
        for (int i = 0; i < pkgs.length; i++) {
            String name = pkgs[i].getName();
            String type = name.startsWith("restore_before") ? "【留底】"
                    : name.contains("_下载") ? "【下载】" : "【备份】";
            String time = new java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.US)
                    .format(new java.util.Date(pkgs[i].lastModified()));
            items[i + 1] = type + name + "\n" + time + " · " + (pkgs[i].length() / 1024) + " KB";
        }
        final boolean[] checked = new boolean[pkgs.length + 1];
        new android.app.AlertDialog.Builder(host)
                .setTitle("整包恢复 · 恢复选1个，删除可多选")
                .setMultiChoiceItems(items, checked, (d, w, isChecked) ->
                        onSelectAllRow((android.app.AlertDialog) d, checked, w, isChecked))
                .setNegativeButton("取消", null)
                .setNeutralButton("删除所选", (d, w) -> {
                    final boolean[] real = new boolean[pkgs.length];
                    int count = 0;
                    for (int i = 0; i < pkgs.length; i++) {
                        real[i] = checked[i + 1];
                        if (real[i]) {
                            count++;
                        }
                    }
                    if (count == 0) {
                        ToastUtil.show(host, "未勾选任何备份包");
                        return;
                    }
                    confirmDeleteBackupPackages(pkgs, real);
                })
                .setPositiveButton("恢复所选", (d, w) -> {
                    java.io.File chosen = null;
                    int count = 0;
                    for (int i = 0; i < pkgs.length; i++) {
                        if (checked[i + 1]) {
                            chosen = pkgs[i];
                            count++;
                        }
                    }
                    if (count != 1) {
                        ToastUtil.show(host, "恢复请只勾选一个备份包");
                        return;
                    }
                    confirmFullRestore(chosen);
                })
                .show();
    }

    /** 复选弹窗首行"全选 / 全不选"：第0行为全选开关，其余行正常勾选 */
    private void onSelectAllRow(android.app.AlertDialog d, boolean[] checked, int w, boolean isChecked) {
        if (w != 0) {
            checked[w] = isChecked;
            return;
        }
        boolean all = true;
        for (int i = 1; i < checked.length; i++) {
            if (!checked[i]) {
                all = false;
                break;
            }
        }
        boolean set = !all;
        android.widget.ListView lv = d.getListView();
        for (int i = 1; i < checked.length; i++) {
            checked[i] = set;
            lv.setItemChecked(i, set);
        }
        checked[0] = set;
        lv.setItemChecked(0, set);
    }

    private void confirmDeleteBackupPackages(final java.io.File[] pkgs, final boolean[] checked) {
        int count = 0;
        for (boolean c : checked) {
            if (c) {
                count++;
            }
        }
        new android.app.AlertDialog.Builder(host)
                .setTitle("删除备份包")
                .setMessage("将删除 " + count + " 个备份包，删除后不可找回。确定？")
                .setNegativeButton("取消", null)
                .setPositiveButton("确认删除", (d, w) -> {
                    int done = 0;
                    for (int i = 0; i < pkgs.length; i++) {
                        if (checked[i] && pkgs[i].delete()) {
                            done++;
                        }
                    }
                    ToastUtil.show(host, "已删除 " + done + " 个备份包");
                    if (io.github.stone.sesame.util.FullBackupUtil.listBackupPackages().length > 0) {
                        chooseFullRestorePackage();
                    }
                })
                .show();
    }

    private void confirmFullRestore(final java.io.File zip) {
        new android.app.AlertDialog.Builder(host)
                .setTitle("确认整包恢复")
                .setMessage("将使用：\n" + zip.getName() + "\n\n先自动留底，再还原所有账号的设置和统计，完成后需重启支付宝。")
                .setNegativeButton("取消", null)
                .setPositiveButton("开始恢复", (d, w) -> {
                    ToastUtil.show(host, "正在恢复…");
                    new Thread(() -> {
                        final boolean ok = io.github.stone.sesame.util.FullBackupUtil.restoreFullBackup(zip);
                        if (ok) {
                            try {
                                SettingsStore.load();
                            } catch (Throwable ignored) {
                            }
                        }
                        host.runOnUiThread(() -> {
                            if (!ok) {
                                ToastUtil.show(host, "整包恢复失败，请检查 full_backup 目录的留底包");
                                return;
                            }
                            refreshValues();
                            rebootPrompt("整包恢复完成");
                        });
                    }, "full-restore").start();
                })
                .show();
    }

    /** 覆盖类操作完成后的重启引导：宿主旧内存不写回，结果才生效 */
    private void rebootPrompt(String prefix) {
        new android.app.AlertDialog.Builder(host)
                .setTitle(prefix)
                .setMessage("已自动留底。\n\n重启支付宝后生效。")
                .setNegativeButton("稍后自行重启", (d, w) ->
                        ToastUtil.show(host, "记得重启支付宝"))
                .setPositiveButton("立即重启支付宝", (d, w) -> runProcessAction(2))
                .show();
    }

    // ---------------- ④ 统计数据 ----------------

    private static final String[] STAT_FIELDS = {"collected", "helped", "watered", "wateredcount", "wateringcount", "robbed"};
    private static final String[] STAT_SECTIONS = {"year", "month", "day"};

    private java.io.File statsExportDir() {
        java.io.File dir = new java.io.File(
                android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS)
                        + java.io.File.separator + FileUtil.CONFIG_DIRECTORY_NAME);
        if (!dir.exists()) {
            dir.mkdirs();
        }
        return dir;
    }

    /** 导出统计：复选账号，每账号一份带昵称+ID尾号文件名、含完整 uid 信封的文件 */
    private void exportStatistics() {
        final java.util.List<String> uids = accountUids();
        if (uids.isEmpty()) {
            ToastUtil.show(host, "未检测到账号");
            return;
        }
        String[] items = new String[uids.size() + 1];
        items[0] = "全选 / 全不选";
        String[] accItems = accountItems(uids);
        System.arraycopy(accItems, 0, items, 1, accItems.length);
        final boolean[] checked = new boolean[uids.size() + 1];
        String cur = currentUidSafe();
        for (int i = 0; i < uids.size(); i++) {
            checked[i + 1] = uids.get(i).equals(cur);
        }
        new android.app.AlertDialog.Builder(host)
                .setTitle("导出统计")
                .setMultiChoiceItems(items, checked, (d, w, isChecked) ->
                        onSelectAllRow((android.app.AlertDialog) d, checked, w, isChecked))
                .setNegativeButton("取消", null)
                .setPositiveButton("导出所选", (d, w) -> {
                    int done = 0;
                    StringBuilder names = new StringBuilder();
                    for (int i = 0; i < uids.size(); i++) {
                        if (checked[i + 1] && exportOneStatistics(uids.get(i), names)) {
                            done++;
                        }
                    }
                    ToastUtil.show(host, done == 0 ? "未导出任何统计（所选账号暂无统计文件或导出失败）"
                            : "已导出 " + done + " 份到 Download/" + FileUtil.CONFIG_DIRECTORY_NAME + "/\n" + names);
                })
                .show();
    }

    private boolean exportOneStatistics(String uid, StringBuilder names) {
        try {
            java.io.File src = FileUtil.getStatisticsFile(uid);
            if (src == null || !src.exists()) {
                return false;
            }
            String raw = FileUtil.readFromFile(src);
            if (raw == null || raw.trim().isEmpty()) {
                return false;
            }
            JSONObject env = new JSONObject();
            env.put("uid", uid == null ? "" : uid);
            env.put("name", (uid == null || uid.isEmpty()) ? "全局" : io.github.stone.sesame.util.NicknameStore.get(uid));
            env.put("exportTime", System.currentTimeMillis());
            env.put("data", new JSONObject(raw));
            String ts = new java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.US).format(new java.util.Date());
            String label = (uid == null || uid.isEmpty()) ? "全局" : io.github.stone.sesame.util.NicknameStore.get(uid) + "_" + tail(uid);
            String fname = "统计_" + label.replaceAll("[\\\\/:*?\"<>|\\s]+", "_") + "_" + ts + ".json";
            boolean ok = FileUtil.write2File(env.toString(2), new java.io.File(statsExportDir(), fname));
            if (ok && names != null) {
                names.append(fname).append("\n");
            }
            return ok;
        } catch (Throwable t) {
            Log.printStackTrace(t);
            return false;
        }
    }

    /** 导入统计：来源二选一 */
    private void importStatistics() {
        String[] sources = {"① 统计文件（多选，按文件内完整 ID 自动对号）", "② 从整包提取（复选账号，只回统计）"};
        new android.app.AlertDialog.Builder(host)
                .setTitle("导入统计 · 选择来源")
                .setItems(sources, (d, w) -> {
                    if (w == 0) {
                        importStatsFromFiles();
                    } else {
                        importStatsFromZip();
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    // 批量导入队列：每个文件/条目的三选、确认等弹窗串行处理，全部结束后统一重启引导
    private final java.util.ArrayDeque<Runnable> statImportQueue = new java.util.ArrayDeque<>();
    private int statImportSuccess;

    private void startStatImportQueue() {
        statImportSuccess = 0;
        runStatImportQueue();
    }

    private void runStatImportQueue() {
        Runnable next = statImportQueue.poll();
        if (next == null) {
            if (statImportSuccess > 0) {
                rebootPrompt("统计导入完成 " + statImportSuccess + " 项");
            }
            return;
        }
        try {
            next.run();
        } catch (Throwable t) {
            Log.printStackTrace(t);
            runStatImportQueue();
        }
    }

    private void importStatsFromFiles() {
        java.io.File[] files = statsExportDir().listFiles((d, n) -> n.toLowerCase(java.util.Locale.ROOT).endsWith(".json")
                && (n.startsWith("统计_") || n.equals("statistics.json") || n.startsWith("statistics_")));
        if (files == null || files.length == 0) {
            ToastUtil.show(host, "Download/" + FileUtil.CONFIG_DIRECTORY_NAME + "/ 下暂无统计文件");
            return;
        }
        final java.io.File[] sorted = files;
        java.util.Arrays.sort(sorted, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        String[] names = new String[sorted.length + 1];
        names[0] = "全选 / 全不选";
        for (int i = 0; i < sorted.length; i++) {
            names[i + 1] = sorted[i].getName();
        }
        final boolean[] checked = new boolean[sorted.length + 1];
        new android.app.AlertDialog.Builder(host)
                .setTitle("选择统计文件（可多选）")
                .setMultiChoiceItems(names, checked, (d, w, isChecked) ->
                        onSelectAllRow((android.app.AlertDialog) d, checked, w, isChecked))
                .setNegativeButton("取消", null)
                .setPositiveButton("导入所选", (d, w) -> {
                    int chosen = 0;
                    for (int i = 0; i < sorted.length; i++) {
                        if (checked[i + 1]) {
                            final java.io.File f = sorted[i];
                            statImportQueue.add(() -> importStatFileTask(f));
                            chosen++;
                        }
                    }
                    if (chosen == 0) {
                        ToastUtil.show(host, "未选择文件");
                        return;
                    }
                    startStatImportQueue();
                })
                .show();
    }

    private void importStatsFromZip() {
        final java.io.File[] pkgs = io.github.stone.sesame.util.FullBackupUtil.listBackupPackages();
        if (pkgs.length == 0) {
            ToastUtil.show(host, "还没有备份包");
            return;
        }
        String[] items = new String[pkgs.length];
        for (int i = 0; i < pkgs.length; i++) {
            items[i] = pkgs[i].getName();
        }
        new android.app.AlertDialog.Builder(host)
                .setTitle("从整包提取 · 选择备份包")
                .setItems(items, (d, w) -> chooseStatsInZip(pkgs[w]))
                .setNegativeButton("取消", null)
                .show();
    }

    private void chooseStatsInZip(final java.io.File zip) {
        // v21172：跳过"全局统计"空壳条目（无账号时的兜底文件，实测全零）；文件本身仍随整包恢复还原
        final java.util.List<String[]> entries = new java.util.ArrayList<>();
        for (String[] e : io.github.stone.sesame.util.FullBackupUtil.listStatisticsEntries(zip)) {
            if (e[0] == null || e[0].isEmpty()) {
                continue;
            }
            entries.add(e);
        }
        if (entries.isEmpty()) {
            ToastUtil.show(host, "该包内没有统计数据");
            return;
        }
        String[] items = new String[entries.size() + 1];
        items[0] = "全选 / 全不选";
        for (int i = 0; i < entries.size(); i++) {
            String uid = entries.get(i)[0];
            items[i + 1] = accountLabel(uid) + (accountExists(uid) ? "" : " · 本机无此账号，不可恢复");
        }
        final boolean[] checked = new boolean[entries.size() + 1];
        new android.app.AlertDialog.Builder(host)
                .setTitle("导入统计 · 选择账号")
                .setMultiChoiceItems(items, checked, (d, w, isChecked) ->
                        onSelectAllRow((android.app.AlertDialog) d, checked, w, isChecked))
                .setNegativeButton("取消", null)
                .setPositiveButton("导入所选", (d, w) -> {
                    int chosen = 0;
                    for (int i = 0; i < entries.size(); i++) {
                        if (!checked[i + 1]) {
                            continue;
                        }
                        final String uid = entries.get(i)[0];
                        final String entryName = entries.get(i)[1];
                        if (!uid.isEmpty() && !accountExists(uid)) {
                            ToastUtil.show(host, "已跳过 ID 尾号 " + tail(uid) + "：本机无此账号");
                            continue;
                        }
                        final long exportTime = zip.lastModified();
                        statImportQueue.add(() -> {
                            String json = io.github.stone.sesame.util.FullBackupUtil.readEntry(zip, entryName);
                            if (json == null || json.trim().isEmpty()) {
                                ToastUtil.show(host, "条目读取失败：" + entryName);
                                runStatImportQueue();
                                return;
                            }
                            if (uid.isEmpty()) {
                                legacyImportDialog(json, exportTime);
                            } else {
                                importStatToAccount(uid, json, exportTime);
                            }
                        });
                        chosen++;
                    }
                    if (chosen == 0) {
                        ToastUtil.show(host, "未选择可导入的统计");
                        return;
                    }
                    startStatImportQueue();
                })
                .show();
    }

    /** 文件来源：有信封按 uid 自动对号；无信封走旧文件手动确认 */
    private void importStatFileTask(java.io.File f) {
        String raw = FileUtil.readFromFile(f);
        if (raw == null || raw.trim().isEmpty()) {
            ToastUtil.show(host, "文件为空或读取失败：" + f.getName());
            runStatImportQueue();
            return;
        }
        try {
            JSONObject parsed = new JSONObject(raw);
            if (parsed.has("data") && parsed.has("uid")) {
                String uid = parsed.optString("uid");
                long exportTime = parsed.optLong("exportTime");
                JSONObject data = parsed.optJSONObject("data");
                if (data == null) {
                    ToastUtil.show(host, "信封数据损坏：" + f.getName());
                    runStatImportQueue();
                    return;
                }
                String dataJson = data.toString();
                if (uid.isEmpty()) {
                    legacyImportDialog(dataJson, exportTime);
                    return;
                }
                if (!accountExists(uid)) {
                    ToastUtil.show(host, "已拒绝 " + f.getName() + "：本机无 ID 尾号 " + tail(uid) + " 的账号");
                    runStatImportQueue();
                    return;
                }
                importStatToAccount(uid, dataJson, exportTime);
            } else {
                legacyImportDialog(raw, 0L);
            }
        } catch (Throwable t) {
            Log.printStackTrace(t);
            ToastUtil.show(host, "不是有效的统计文件：" + f.getName());
            runStatImportQueue();
        }
    }

    /** 旧文件/全局兜底：无账号标识，手动选账号 + 醒目二次确认 */
    private void legacyImportDialog(final String dataJson, final long exportTime) {
        final java.util.List<String> uids = accountUids();
        if (uids.isEmpty()) {
            ToastUtil.show(host, "未检测到账号，无法导入");
            runStatImportQueue();
            return;
        }
        final int[] selected = {0};
        new android.app.AlertDialog.Builder(host)
                .setTitle("旧文件 · 选择目标账号")
                .setMessage("此文件无账号标识，无法自动核验，请手动选择导入目标。")
                .setSingleChoiceItems(accountItems(uids), 0, (d, w) -> selected[0] = w)
                .setNegativeButton("取消", (d, w) -> runStatImportQueue())
                .setPositiveButton("下一步", (d, w) -> {
                    final String uid = uids.get(selected[0]);
                    new android.app.AlertDialog.Builder(host)
                            .setTitle("二次确认")
                            .setMessage("此文件无账号标识，无法自动核验。\n\n确认导入到：" + accountLabel(uid) + "？")
                            .setNegativeButton("取消", (d2, w2) -> runStatImportQueue())
                            .setPositiveButton("确认导入该账号", (d2, w2) -> importStatToAccount(uid, dataJson, exportTime))
                            .show();
                })
                .show();
    }

    /** 导入到指定账号：已有非零统计时弹三选（默认取消），否则直接留底覆盖 */
    private void importStatToAccount(final String uid, final String dataJson, final long exportTime) {
        try {
            final JSONObject backup = new JSONObject(dataJson);
            java.io.File targetFile = FileUtil.getStatisticsFile(uid);
            String currentRaw = targetFile.exists() ? FileUtil.readFromFile(targetFile) : null;
            final String currentRawFinal = currentRaw;
            final JSONObject current = (currentRaw == null || currentRaw.trim().isEmpty())
                    ? new JSONObject() : new JSONObject(currentRaw);
            if (!hasAnyStat(current)) {
                doStatOverwrite(uid, backup, currentRawFinal);
                return;
            }
            new android.app.AlertDialog.Builder(host)
                    .setTitle("该账号已有统计")
                    .setMessage("账号：" + accountLabel(uid) + "\n\n累加：把备份的数值加到现有统计上（重装后重新累计时选这个）\n覆盖：回到备份时的数值（先自动留底）")
                    .setPositiveButton("累加", (d, w) -> checkMergeHistory(uid, backup, currentRawFinal, exportTime))
                    .setNeutralButton("覆盖", (d, w) -> doStatOverwrite(uid, backup, currentRawFinal))
                    .setNegativeButton("取消", (d, w) -> runStatImportQueue())
                    .setOnCancelListener(d -> runStatImportQueue())
                    .show();
        } catch (Throwable t) {
            Log.printStackTrace(t);
            ToastUtil.show(host, "统计数据解析失败，已跳过");
            runStatImportQueue();
        }
    }

    /** 防重复累加：同 uid + 同导出时间的备份已合并过则警告 */
    private void checkMergeHistory(final String uid, final JSONObject backup, final String currentRaw, final long exportTime) {
        if (wasMerged(uid, exportTime)) {
            String time = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US)
                    .format(new java.util.Date(exportTime));
            new android.app.AlertDialog.Builder(host)
                    .setTitle("防重复累加提醒")
                    .setMessage("该备份（导出于 " + time + "）已合并过一次。\n再次累加会重复计数、数值虚高。")
                    .setNegativeButton("取消", (d, w) -> runStatImportQueue())
                    .setPositiveButton("仍要继续", (d, w) -> doStatMerge(uid, backup, currentRaw, exportTime))
                    .show();
        } else {
            doStatMerge(uid, backup, currentRaw, exportTime);
        }
    }

    private void doStatOverwrite(String uid, JSONObject backup, String currentRaw) {
        backupCurrentStats(uid, currentRaw);
        if (writeStats(uid, backup)) {
            afterStatImport(uid);
            ToastUtil.show(host, "已导入：" + accountLabel(uid));
            statImportSuccess++;
        } else {
            ToastUtil.show(host, "写入失败：" + accountLabel(uid));
        }
        runStatImportQueue();
    }

    private void doStatMerge(String uid, JSONObject backup, String currentRaw, long exportTime) {
        try {
            backupCurrentStats(uid, currentRaw);
            JSONObject current = (currentRaw == null || currentRaw.trim().isEmpty())
                    ? new JSONObject() : new JSONObject(currentRaw);
            // 同年加 year、同月加 month；day 保留当前（备份 day 过期后本就会自动清零）
            for (String section : new String[]{"year", "month"}) {
                JSONObject c = current.optJSONObject(section);
                JSONObject b = backup.optJSONObject(section);
                if (c == null || b == null || c.optInt("time") != b.optInt("time")) {
                    continue;
                }
                for (String f : STAT_FIELDS) {
                    c.put(f, c.optInt(f) + b.optInt(f));
                }
            }
            if (writeStats(uid, current)) {
                recordMerge(uid, exportTime);
                afterStatImport(uid);
                ToastUtil.show(host, "已累加合并：" + accountLabel(uid));
                statImportSuccess++;
            } else {
                ToastUtil.show(host, "写入失败：" + accountLabel(uid));
            }
        } catch (Throwable t) {
            Log.printStackTrace(t);
            ToastUtil.show(host, "合并失败：" + accountLabel(uid));
        }
        runStatImportQueue();
    }

    private boolean hasAnyStat(JSONObject stat) {
        for (String section : STAT_SECTIONS) {
            JSONObject s = stat.optJSONObject(section);
            if (s == null) {
                continue;
            }
            for (String f : STAT_FIELDS) {
                if (s.optInt(f) != 0) {
                    return true;
                }
            }
        }
        return false;
    }

    /** 覆盖/合并前留底：bak/statistics_<uid>_before_import_<时间戳>.json */
    private void backupCurrentStats(String uid, String currentRaw) {
        try {
            if (currentRaw == null || currentRaw.trim().isEmpty()) {
                return;
            }
            String safe = (uid == null || uid.isEmpty()) ? "global" : uid;
            java.io.File out = new java.io.File(FileUtil.getBackupDirectoryFile(),
                    "statistics_" + safe + "_before_import_" + System.currentTimeMillis() + ".json");
            FileUtil.write2File(currentRaw, out);
        } catch (Throwable t) {
            Log.printStackTrace(t);
        }
    }

    private boolean writeStats(String uid, JSONObject stat) {
        return FileUtil.write2File(stat.toString(), FileUtil.getStatisticsFile(uid));
    }

    /** 模块进程内存刷新；宿主进程内存靠重启支付宝刷新（rebootPrompt 统一引导） */
    private void afterStatImport(String uid) {
        try {
            if (uid != null && uid.equals(currentUidSafe())) {
                io.github.stone.sesame.util.Statistics.load(uid);
            }
        } catch (Throwable t) {
            Log.printStackTrace(t);
        }
    }

    private java.io.File mergeHistoryFile() {
        return new java.io.File(FileUtil.CONFIG_DIRECTORY_FILE, "stats_import_history.json");
    }

    private boolean wasMerged(String uid, long exportTime) {
        try {
            java.io.File f = mergeHistoryFile();
            if (!f.exists()) {
                return false;
            }
            String raw = FileUtil.readFromFile(f);
            if (raw == null || raw.trim().isEmpty()) {
                return false;
            }
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o != null && o.optLong("exportTime") == exportTime
                        && uid.equals(o.optString("uid"))) {
                    return true;
                }
            }
        } catch (Throwable t) {
            Log.printStackTrace(t);
        }
        return false;
    }

    private void recordMerge(String uid, long exportTime) {
        try {
            JSONArray arr = new JSONArray();
            java.io.File f = mergeHistoryFile();
            if (f.exists()) {
                String raw = FileUtil.readFromFile(f);
                if (raw != null && !raw.trim().isEmpty()) {
                    arr = new JSONArray(raw);
                }
            }
            JSONObject o = new JSONObject();
            o.put("uid", uid);
            o.put("exportTime", exportTime);
            o.put("mergeTime", System.currentTimeMillis());
            arr.put(o);
            FileUtil.write2File(arr.toString(2), f);
        } catch (Throwable t) {
            Log.printStackTrace(t);
        }
    }

    private void sendItemsBroadcast(String type, String method, String data) {
        try {
            Intent intent = new Intent("com.eg.android.AlipayGphone.sesame.rpctest");
            intent.setPackage("com.eg.android.AlipayGphone");
            intent.putExtra("type", type);
            intent.putExtra("method", method);
            intent.putExtra("data", data);
            getContext().sendBroadcast(intent);
        } catch (Throwable t) {
            Log.printStackTrace(t);
        }
    }

    private void runToolAction(String action) {
        switch (action) {
            case "actQueryWatered":
                sendItemsBroadcast("antForest", "getWateredItems", null);
                ToastUtil.show(host, "已发送查询请求，请在森林日志查看结果！");
                break;
            case "actQueryWatering":
                sendItemsBroadcast("antForest", "getWateringItems", null);
                ToastUtil.show(host, "已发送查询请求，请在森林日志查看结果！");
                break;
            case "actQueryTreeLeft":
                sendItemsBroadcast("antForest", "getTreeItems", null);
                ToastUtil.show(host, "已发送查询请求，请在森林日志查看结果！");
                break;
            case "actQueryTreeNew":
                sendItemsBroadcast("antForest", "getNewTreeItems", null);
                ToastUtil.show(host, "已发送查询请求，请在森林日志查看结果！");
                break;
            case "actQueryAreaTrees":
                sendItemsBroadcast("antForest", "queryAreaTrees", null);
                ToastUtil.show(host, "已发送查询请求，请在森林日志查看结果！");
                break;
            case "actQueryUnlockTrees":
                sendItemsBroadcast("antForest", "getUnlockTreeItems", null);
                ToastUtil.show(host, "已发送查询请求，请在森林日志查看结果！");
                break;
            case "actFillWateredList":
                sendItemsBroadcast("antForest", "fillWateredFriendList", null);
                ToastUtil.show(host, "已发送填入请求，请在森林日志查看结果！");
                break;
            case "actClearDiscImage": {
                int count = io.github.stone.sesame.data.TokenConfig.getDishImageCount();
                new android.app.AlertDialog.Builder(host)
                        .setTitle("清空光盘行动图片")
                        .setMessage("确认清空" + count + "组光盘行动图片？")
                        .setPositiveButton("确定", (dialog, which) -> {
                            boolean ok = io.github.stone.sesame.data.TokenConfig.clearDishImage();
                            ToastUtil.show(host, ok ? "光盘行动图片清空成功" : "光盘行动图片清空失败");
                        })
                        .setNegativeButton("取消", null)
                        .show();
                break;
            }
            default:
                break;
        }
    }


    private interface OnText {
        void onText(String text);
    }

    private boolean isIconHidden() {
        try {
            ComponentName cn = new ComponentName(host,
                    "io.github.stone.sesame.ui.MainActivityAlias");
            return host.getPackageManager().getComponentEnabledSetting(cn)
                    == PackageManager.COMPONENT_ENABLED_STATE_DISABLED;
        } catch (Throwable t) {
            return false;
        }
    }

    private void setIconHidden(boolean hidden) {
        try {
            ComponentName cn = new ComponentName(host,
                    "io.github.stone.sesame.ui.MainActivityAlias");
            int state = hidden
                    ? PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                    : PackageManager.COMPONENT_ENABLED_STATE_ENABLED;
            host.getPackageManager().setComponentEnabledSetting(cn, state, PackageManager.DONT_KILL_APP);
            ToastUtil.show(host, hidden ? "已隐藏桌面图标" : "已恢复桌面图标");
        } catch (Throwable e) {
            ToastUtil.show(host, "设置失败：" + e.getMessage());
        }
    }

    private boolean isChineseForced() {
        try {
            AppConfig.load();
            return AppConfig.INSTANCE.getLanguageSimplifiedChinese();
        } catch (Throwable t) {
            return false;
        }
    }

    private void setForceChinese(boolean on) {
        AppConfig.load();
        AppConfig.INSTANCE.setLanguageSimplifiedChinese(on);
        if (AppConfig.save()) {
            ToastUtil.show(host, on ? "已切换为始终使用中文" : "已恢复跟随系统语言");
            host.recreate();
        } else {
            ToastUtil.show(host, "保存失败");
        }
    }

    private void openUpdateLog() {
        new android.app.AlertDialog.Builder(host)
                .setTitle("更新记录")
                .setMessage(host.getString(R.string.start_message))
                .setPositiveButton("知道了", null)
                .show();
    }

    /** 用类名打开同包原生页，避免依赖尚未生成的类 */
    private void openNative(String simpleClassName) {
        try {
            Intent intent = new Intent();
            intent.setClassName(host, "io.github.stone.sesame.ui." + simpleClassName);
            host.startActivity(intent);
        } catch (Throwable t) {
            ToastUtil.show(host, "页面暂不可用：" + simpleClassName);
        }
    }
}
