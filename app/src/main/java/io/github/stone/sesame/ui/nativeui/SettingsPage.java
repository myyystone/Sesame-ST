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

    /** 方案 B（v21156）：-1=设置首页（6 个入口+实时摘要）；0..5=对应二级页 */
    private int currentGroup = -1;
    private static final String[] GROUP_TITLES = {
            "自动切号", "登录保护与保活", "运行调度", "查询工具", "AI 答题", "关于软件"};
    private static final String[] GROUP_ICONS = {"⏱️", "🛡️", "🗓️", "🧰", "🧠", "⚙️"};
    private static final int[] GROUP_ICON_BG = {
            0xFFF2F4F7, 0xFFF2F4F7, 0xFFF2F4F7, 0xFFF2F4F7, 0xFFF2F4F7, 0xFFF2F4F7};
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

    private static final String[][] LOG_AND_TOAST = {
            {"logAutoScrollSeconds", "记录刷新滚动间隔(秒)", "0 表示不滚动"},
            {"backupLogDays", "保留日志天数", ""},
            {"backupConfigDays", "配置备份保存数", ""},
            {"showToast", "气泡提示", ""},
            {"toastOffsetY", "气泡纵向偏移", ""},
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
            "toastOffsetY", "maxGameTaskSubmitPerDay"));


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
        if (ready) {
            refreshValues();
        }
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
            renderHome();
        } else {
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
                    return "版本 " + aboutVersionText()
                            + " · 隐藏图标 " + (isIconHidden() ? "开" : "关")
                            + " · 始终中文 " + (isChineseForced() ? "开" : "关");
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

    /** 二级页：顶部返回条 + 该分类全部内容（子分组不再二次折叠，只留小标题） */
    private void renderGroupPage(int group) {
        content.addView(backBar(GROUP_TITLES[group]));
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
            default:
                content.addView(aboutHeaderCard());
                content.addView(aboutLinksCard());
                content.addView(pageOther());
                break;
        }
    }

    /** 二级页标题条（v21157：不再放「‹ 返回」按钮，改由手机返回键回设置首页） */
    private View backBar(String title) {
        LinearLayout bar = new LinearLayout(host);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(UiKit.dp(host, 14), UiKit.dp(host, 6), UiKit.dp(host, 14), UiKit.dp(host, 10));

        TextView tvTitle = new TextView(host);
        tvTitle.setText(title);
        tvTitle.setTextSize(17);
        tvTitle.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        tvTitle.setTextColor(UiKit.TEXT_PRIMARY);
        bar.addView(tvTitle, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return bar;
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
        card.addView(UiKit.divider(host));
        card.addView(actionRow("导出统计", this::exportStatistics));
        card.addView(UiKit.divider(host));
        card.addView(actionRow("导入统计", this::importStatistics));

        card.addView(UiKit.divider(host));
        card.addView(subTitle("底层设置"));
        addRows(card, UNDERLYING, false);
        return card;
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

        card.addView(UiKit.switchRow(host, "隐藏图标", "隐藏桌面图标", isIconHidden(),
                checked -> setIconHidden(checked), 26, 46));
        card.addView(UiKit.divider(host));
        card.addView(UiKit.switchRow(host, "始终中文", "忽略系统语言，始终使用中文", isChineseForced(),
                checked -> setForceChinese(checked), 26, 46));
        card.addView(UiKit.divider(host));
        card.addView(actionRow("更新记录", this::openUpdateLog));
        return card;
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

    /** 关于软件（v21161）：项目链接 3 个按钮 + 文档 4 个按钮，合成一张卡 */
    private View aboutLinksCard() {
        LinearLayout card = newCard();

        LinearLayout linkBlock = new LinearLayout(host);
        linkBlock.setOrientation(LinearLayout.VERTICAL);
        linkBlock.setPadding(UiKit.dp(host, 14), UiKit.dp(host, 10), UiKit.dp(host, 14), UiKit.dp(host, 13));
        linkBlock.addView(blockLabel("项目链接"));
        linkBlock.addView(chipRow(
                new String[]{"芝麻粒-ST", "芝麻粒-GR", "LoveKey"},
                new Runnable[]{
                        () -> openUrl("https://github.com/myyystone/Sesame-ST"),
                        () -> openUrl("https://github.com/Dragon813/Sesame-GR"),
                        () -> openUrl("https://github.com/Loveskyfullmoon/Sesame-Lovesky")
                }));
        card.addView(linkBlock);
        card.addView(UiKit.divider(host));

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

    /** 0=结束，1=启动，2=重启 */
    private void runProcessAction(int action) {
        new Thread(() -> {
            int code;
            if (action == 0) {
                code = runSu(KILL_CMD);
            } else if (action == 1) {
                code = runSu(START_CMD);
            } else {
                runSu(KILL_CMD);
                try {
                    Thread.sleep(5000);
                } catch (Throwable ignored) {
                }
                code = runSu(START_CMD);
            }
            final String text = action == 0 ? "已执行结束（如被保活，会立即拉起）"
                    : action == 1 ? "已执行启动" : "已执行重启（如被保活，会立即拉起）";
            host.runOnUiThread(() -> ToastUtil.show(host, text));
        }, "native-settings-su").start();
    }

    private int runSu(String cmd) {
        try {
            Process p = Runtime.getRuntime().exec(new String[]{"/system/bin/su", "-c", cmd});
            return p.waitFor();
        } catch (Throwable t) {
            return -1;
        }
    }

    private void exportLogFile(java.io.File file) {
        try {
            java.io.File out = FileUtil.exportFile(file);
            ToastUtil.show(host, out == null ? "导出失败" : "已导出到: " + out.getPath());
        } catch (Throwable t) {
            ToastUtil.show(host, "导出失败");
        }
    }

    private java.io.File currentStatisticsFile() {
        String uid = null;
        try {
            uid = UserIdMap.getRealCurrentUid();
        } catch (Throwable ignored) {
        }
        return (uid != null && !uid.trim().isEmpty())
                ? FileUtil.getStatisticsFile(uid) : FileUtil.getStatisticsFile();
    }

    private void exportStatistics() {
        try {
            java.io.File out = FileUtil.exportFile(currentStatisticsFile());
            ToastUtil.show(host, out == null ? "导出失败" : "已导出到: " + out.getPath());
        } catch (Throwable t) {
            ToastUtil.show(host, "导出失败");
        }
    }

    private void importStatistics() {
        try {
            if (FileUtil.copyTo(FileUtil.getExportedStatisticsFile(), currentStatisticsFile())) {
                ToastUtil.show(host, "导入成功！");
            } else {
                ToastUtil.show(host, "导入失败");
            }
        } catch (Throwable t) {
            ToastUtil.show(host, "导入失败");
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
