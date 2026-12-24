package io.github.stone.sesame.ui.nativeui;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

import io.github.stone.sesame.R;

/**
 * 原生界面通用零件：卡片、折叠分组、开关行、输入行、值行、按钮行。
 * 尺寸与颜色对应 web_st/settings.html、web_st/index.html 的样式：
 * 15px 字 = 15sp，padding 10px 16px = 10dp/16dp，圆角 12px = 12dp。
 */
public final class UiKit {

    /** 页面底色（web #F2F3F5 / 设置页 #F2F4F7，取通用灰底让白卡片能"浮"出来） */
    public static final int BG_PAGE = 0xFFF2F3F5;
    /** 卡片底色 */
    public static final int BG_CARD = 0xFFFFFFFF;
    /** 字段标题：web .frow .title #1a1a1a（此前用 #323233，偏灰 → 整体显暗淡） */
    public static final int TEXT_PRIMARY = 0xFF1A1A1A;
    /** 说明文字：web .frow .desc #969799 */
    public static final int TEXT_SECONDARY = 0xFF969799;
    /** 右侧值 #646566 */
    public static final int TEXT_VALUE = 0xFF646566;
    /** 主色 #216EEE（与 colorPrimary 统一） */
    public static final int BLUE = 0xFF216EEE;
    /** 行分隔线：web .frow border-bottom #f4f4f5 */
    public static final int LINE = 0xFFF4F4F5;
    /** 一级分组标题底：web .ghead #f6f8fc */
    public static final int BG_GROUP_HEAD = 0xFFF6F8FC;
    /** 一级分组标题文字：web .ghead .gtitle #1f4e79 */
    public static final int GROUP_TITLE = 0xFF1F4E79;
    /** 二级分组文字：web .subhead #1677ff */
    public static final int SUB_TEXT = 0xFF1677FF;
    /** 二级分组底色：web .subhead #f7f9fc */
    public static final int SUB_BG = 0xFFF7F9FC;
    /** 执行选择/蓝色小按钮：web .runpick #216eee on #f4f9ff, border #cfe4ff */
    public static final int PICK_BG = 0xFFF4F9FF;
    public static final int PICK_BORDER = 0xFFCFE4FF;
    /** 强制执行红：web .runbtn.force #d93025 */
    public static final int FORCE_RED = 0xFFD93025;
    /** 输入框边框 #E5DBDB（web .van-field） */
    public static final int BORDER = 0xFFE5DBDB;
    /** 开关关态轨道 #e5e7eb（web .switch） */
    public static final int SWITCH_OFF = 0xFFE5E7EB;

    private UiKit() {
    }

    public static int dp(Context context, float value) {
        return Math.round(context.getResources().getDisplayMetrics().density * value);
    }

    /** 白底 12dp 圆角卡片 */
    public static LinearLayout card(Context context) {
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.st_bg_card);
        return card;
    }

    /** 1dp 分隔线，按网页的 border-top 左侧留 16dp */
    public static View divider(Context context) {
        View line = new View(context);
        line.setBackgroundColor(LINE);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(context, 0.6f)));
        params.leftMargin = dp(context, 16);
        line.setLayoutParams(params);
        return line;
    }

    /**
     * 账号配置页“跟随全局”字段的统一蒙版。
     *
     * <p>inputRow 在 enabled=false 时会给整行设 alpha=0.45；这里先重置整行，
     * 再只对标题和内容各套一层，避免数字输入行变成 0.45 × 0.55 的两层蒙版。
     * 支付宝配置页与 DD 配置页共用，保证字段类型之间、两侧之间效果一致。</p>
     */
    public static void applyLockedRowAppearance(View row) {
        if (row == null) {
            return;
        }
        row.setAlpha(1f);
        View titleHost = row.findViewById(android.R.id.title);
        if (titleHost != null) {
            tintLockedTitle(titleHost);
        }
        tintLockedContent(row, titleHost);
    }

    private static void tintLockedTitle(View view) {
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

    private static void tintLockedContent(View view, View titleHost) {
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

    /** 一个标准行：左右 12dp、上下 9dp（对齐 web .frow padding:9px 12px） */
    public static LinearLayout row(Context context) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(context, 12), dp(context, 9), dp(context, 12), dp(context, 9));
        return row;
    }

    /** 行标题 + 灰色说明，返回左侧竖排容器。
     *  标题单独放在一个横向容器里，方便把「全局/独立/强独」徽标紧跟在标题后面（web 样式），
     *  而不是被挤到行尾开关/值旁边。 */
    public static LinearLayout titleBlock(Context context, String title, String desc) {
        LinearLayout block = new LinearLayout(context);
        block.setOrientation(LinearLayout.VERTICAL);

        LinearLayout titleRow = new LinearLayout(context);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        markTitleHost(titleRow);

        TextView tvTitle = new TextView(context);
        tvTitle.setText(styledTitle(title));
        tvTitle.setTextSize(14.5f);
        tvTitle.setTextColor(TEXT_PRIMARY);
        titleRow.addView(tvTitle, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        block.addView(titleRow);

        if (!TextUtils.isEmpty(desc)) {
            TextView tvDesc = new TextView(context);
            tvDesc.setText(desc);
            tvDesc.setTextSize(11.5f);
            tvDesc.setTextColor(TEXT_SECONDARY);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            params.topMargin = dp(context, 3);
            block.addView(tvDesc, params);
        }
        return block;
    }

    /** 标题里的括号注解（web fnameNote/.fnote：10px #a5a9ad）单独用小字，主语保持 14.5sp。 */
    private static CharSequence styledTitle(String title) {
        String s = title == null ? "" : title;
        int idx = -1;
        for (int i = 1; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '(' || c == '（') {
                idx = i;
                break;
            }
        }
        if (idx <= 0) {
            return s;
        }
        android.text.SpannableStringBuilder sb = new android.text.SpannableStringBuilder(s);
        sb.setSpan(new android.text.style.AbsoluteSizeSpan(10, true), idx, s.length(),
                android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.setSpan(new android.text.style.ForegroundColorSpan(0xFFA5A9AD), idx, s.length(),
                android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return sb;
    }

    /** 把徽标挂到行标题后面（titleBlock 的第一行横向容器里）。找到就返回 true。 */
    public static boolean attachToTitle(View row, View tag) {
        if (row == null || tag == null) {
            return false;
        }
        View titleHost = row.findViewById(android.R.id.title);
        if (titleHost instanceof LinearLayout) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.leftMargin = dp(tag.getContext(), 6);
            ((LinearLayout) titleHost).addView(tag, lp);
            return true;
        }
        return false;
    }

    /** 给 titleBlock 里的标题容器打上 android.R.id.title（供 attachToTitle 查找）。 */
    private static void markTitleHost(LinearLayout titleRow) {
        titleRow.setId(android.R.id.title);
    }

    /** 折叠分组标题（灰蓝底 + 三角），返回整行 */
    public static LinearLayout groupHeader(Context context, String title, int count, boolean open,
                                           final Runnable onToggle) {
        return groupHeader(context, title, count, "", open, onToggle);
    }

    /** 分组头（count 后可选后缀，如 "项"） */
    public static LinearLayout groupHeader(Context context, String title, int count, String countSuffix,
                                           boolean open, final Runnable onToggle) {
        LinearLayout header = new LinearLayout(context);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setBackgroundColor(BG_GROUP_HEAD);
        header.setPadding(dp(context, 0), dp(context, 11), dp(context, 12), dp(context, 11));

        // 一级分组左侧蓝色竖条：人眼一眼能分出"这是一级大组"
        View accent = new View(context);
        accent.setBackgroundColor(BLUE);
        LinearLayout.LayoutParams accentParams = new LinearLayout.LayoutParams(
                dp(context, 3), ViewGroup.LayoutParams.MATCH_PARENT);
        accentParams.rightMargin = dp(context, 9);
        header.addView(accent, accentParams);

        TextView tvTitle = new TextView(context);
        tvTitle.setText(title == null ? "" : title);
        tvTitle.setTextSize(15);
        tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
        tvTitle.setTextColor(GROUP_TITLE);
        header.addView(tvTitle, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (count > 0) {
            TextView tvCount = new TextView(context);
            tvCount.setText(count + (countSuffix == null ? "" : countSuffix));
            tvCount.setTextSize(11.5f);
            tvCount.setTextColor(TEXT_SECONDARY);
            LinearLayout.LayoutParams countParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            countParams.rightMargin = dp(context, 6);
            header.addView(tvCount, countParams);
        }

        TextView arrow = new TextView(context);
        arrow.setText(open ? "▾" : "▸");
        arrow.setTextSize(14);
        arrow.setTextColor(BLUE);
        header.addView(arrow);

        if (onToggle != null) {
            header.setOnClickListener(v -> onToggle.run());
        }
        return header;
    }

    /** 开关行 */
    public static View switchRow(Context context, String title, String desc, boolean checked,
                                 final OnChecked onChecked) {
        return switchRow(context, title, desc, checked, true, onChecked);
    }

    /** 开关行（可禁用：跟随全局的项不能在这里改） */
    public static View switchRow(Context context, String title, String desc, boolean checked,
                                 boolean enabled, final OnChecked onChecked) {
        return switchRow(context, title, desc, checked, enabled, onChecked, 24, 40);
    }

    /** 开关行（指定尺寸，默认可用） */
    public static View switchRow(Context context, String title, String desc, boolean checked,
                                 final OnChecked onChecked, int switchHeightDp, int switchWidthDp) {
        return switchRow(context, title, desc, checked, true, onChecked, switchHeightDp, switchWidthDp, null);
    }
    /** 开关行（指定尺寸：web 里字段行 van-switch=20px→约 40x24，设置页自定义 46x26） */
    public static View switchRow(Context context, String title, String desc, boolean checked,
                                 boolean enabled, final OnChecked onChecked,
                                 int switchHeightDp, int switchWidthDp) {
        return switchRow(context, title, desc, checked, enabled, onChecked,
                switchHeightDp, switchWidthDp, null);
    }

    /** 开关行（带开关引用回调，供设置页统一刷新静默回填） */
    public static View switchRow(Context context, String title, String desc, boolean checked,
                                 boolean enabled, final OnChecked onChecked,
                                 int switchHeightDp, int switchWidthDp, OnSwitchView onView) {
        LinearLayout row = row(context);
        row.addView(titleBlock(context, title, desc), new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final Switch sw = new Switch(context);
        sw.setChecked(checked);
        sw.setEnabled(enabled);
        bindSwitch(sw, onChecked, switchHeightDp, switchWidthDp);
        if (onView != null) {
            onView.onView(sw);
        }
        row.addView(sw, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return row;
    }

    /** 开关统一着色：自绘实心轨道 + 白色圆点（圆点略小，露出胶囊轮廓）。
     *  不用 trackTint：Android 默认开关轨道本身半透明，叠 #216EEE 会变成淡蓝"没气色"。 */
    public static void styleSwitch(Switch sw) {
        styleSwitch(sw, 24, 40);
    }

    /** 按上下文尺寸自绘开关（对齐 web：字段 20px、日志/头部 18px、设置 26px）。 */
    public static void styleSwitch(Switch sw, int heightDp, int widthDp) {
        if (sw == null) {
            return;
        }
        Context ctx = sw.getContext();
        int h = dp(ctx, heightDp);
        int w = dp(ctx, widthDp);
        int margin = Math.max(dp(ctx, 2), Math.round(h * 0.125f));
        int thumb = Math.max(dp(ctx, 8), h - margin * 2);

        android.graphics.drawable.GradientDrawable on = new android.graphics.drawable.GradientDrawable();
        on.setShape(android.graphics.drawable.GradientDrawable.RECTANGLE);
        on.setColor(BLUE);
        on.setCornerRadius(h / 2f);
        on.setSize(w, h);
        android.graphics.drawable.GradientDrawable off = new android.graphics.drawable.GradientDrawable();
        off.setShape(android.graphics.drawable.GradientDrawable.RECTANGLE);
        off.setColor(SWITCH_OFF);
        off.setCornerRadius(h / 2f);
        off.setSize(w, h);
        android.graphics.drawable.StateListDrawable track = new android.graphics.drawable.StateListDrawable();
        track.addState(new int[]{android.R.attr.state_checked}, on);
        track.addState(new int[]{}, off);
        sw.setTrackDrawable(track);

        // 圆点必须用“固有尺寸 = 胶囊高度”的自绘 Drawable：
        // InsetDrawable 的外边距不计入 intrinsic 尺寸，平台 Switch 会把轨道/圆点按缩小后的尺寸画，
        // 结果圆点撑满胶囊高度、贴右边，看不到胶囊轮廓（v21003 实测）。
        sw.setThumbDrawable(new CircleThumbDrawable(h, margin));
        sw.setSwitchMinWidth(w);
    }

    /** 绑定开关：先着色，再回调；状态变化时自动刷新轨道颜色。 */
    public static void bindSwitch(final Switch sw, final OnChecked onChecked) {
        bindSwitch(sw, onChecked, 24, 40);
    }

    public static void bindSwitch(final Switch sw, final OnChecked onChecked,
                                  final int heightDp, final int widthDp) {
        styleSwitch(sw, heightDp, widthDp);
        sw.setOnCheckedChangeListener((buttonView, isChecked) -> {
            styleSwitch(sw, heightDp, widthDp);
            if (onChecked != null) {
                onChecked.onChecked(isChecked);
            }
        });
    }

    /** 行内输入行：无按钮，失焦或键盘完成时回调一次 */
    public static View inputRow(Context context, String title, String desc, String value,
                                String hint, boolean numberOnly, final OnText onCommit) {
        return inputRow(context, title, desc, value, hint, numberOnly, true, onCommit);
    }

    /** 行内输入行（可禁用：跟随全局的项不能在这里改） */
    public static View inputRow(Context context, String title, String desc, String value,
                                String hint, boolean numberOnly, boolean enabled, final OnText onCommit) {
        return inputRow(context, title, desc, value, hint, numberOnly, enabled, onCommit, null);
    }

    /** 行内输入行（带输入框引用回调，供设置页统一刷新静默回填） */
    public static View inputRow(Context context, String title, String desc, String value,
                                String hint, boolean numberOnly, boolean enabled, final OnText onCommit,
                                OnEditView onView) {
        return inputRowInternal(context, title, desc, value, hint, numberOnly, enabled, onCommit, false, onView);
    }

    /** 宽框输入行：左侧只显示字段名，右侧输入框占满剩余宽度（长 Token/URL/时段列表用） */
    public static View wideInputRow(Context context, String title, String hint, String value,
                                    boolean numberOnly, boolean enabled, final OnText onCommit) {
        return wideInputRow(context, title, hint, value, numberOnly, enabled, onCommit, null);
    }

    public static View wideInputRow(Context context, String title, String hint, String value,
                                    boolean numberOnly, boolean enabled, final OnText onCommit,
                                    OnEditView onView) {
        return inputRowInternal(context, title, "", value, hint, numberOnly, enabled, onCommit, true, onView);
    }

    private static View inputRowInternal(Context context, String title, String desc, String value,
                                         String hint, boolean numberOnly, boolean enabled,
                                         final OnText onCommit, boolean wide, OnEditView onView) {
        LinearLayout row = row(context);
        if (wide) {
            LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            titleParams.rightMargin = dp(context, 10);
            row.addView(titleBlock(context, title, ""), titleParams);
        } else {
            LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            titleParams.rightMargin = dp(context, 10);
            row.addView(titleBlock(context, title, desc), titleParams);
        }

        EditText input = new EditText(context);
        input.setText(value == null ? "" : value);
        input.setTextSize(14);
        input.setTextColor(TEXT_VALUE);
        input.setGravity((wide ? Gravity.START : Gravity.END) | Gravity.CENTER_VERTICAL);
        input.setHint(hint == null ? "" : hint);
        input.setHintTextColor(0xFFC8C9CC);
        input.setSingleLine(true);
        input.setHorizontallyScrolling(true);
        input.setBackgroundResource(R.drawable.st_bg_input);
        input.setPadding(dp(context, wide ? 8 : 10), dp(context, 6), dp(context, wide ? 8 : 10), dp(context, 6));
        if (numberOnly) {
            input.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_SIGNED);
        }
        input.setImeOptions(EditorInfo.IME_ACTION_DONE);

        LinearLayout.LayoutParams inputParams = wide
                ? new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                : new LinearLayout.LayoutParams(dp(context, 120), ViewGroup.LayoutParams.WRAP_CONTENT);
        if (!enabled) {
            input.setEnabled(false);
            input.setFocusable(false);
            row.setAlpha(0.45f);
            row.addView(input, inputParams);
            if (onView != null) {
                onView.onView(input, v -> {
                    String nv = v == null ? "" : v;
                    if (!nv.equals(String.valueOf(input.getText()))) {
                        input.setText(nv);
                    }
                });
            }
            return row;
        }

        final String[] last = {value == null ? "" : value};
        Runnable commit = () -> {
            String now = input.getText() == null ? "" : input.getText().toString().trim();
            if (now.equals(last[0])) {
                return;
            }
            last[0] = now;
            if (onCommit != null) {
                onCommit.onText(now);
            }
        };
        // 停止输入 500 毫秒自动提交，与网页 350ms 自动保存的行为一致，避免用户直接杀进程时丢值
        final android.os.Handler handler = new android.os.Handler(android.os.Looper.getMainLooper());
        final Runnable[] pending = new Runnable[1];
        input.addTextChangedListener(new android.text.TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                if (pending[0] != null) {
                    handler.removeCallbacks(pending[0]);
                }
                pending[0] = commit;
                handler.postDelayed(pending[0], 500);
            }
        });
        input.setOnFocusChangeListener((v, hasFocus) -> {
            if (!hasFocus) {
                commit.run();
            }
        });
        input.setOnEditorActionListener((v, actionId, event) -> {
            commit.run();
            return false;
        });

        row.addView(input, inputParams);
        if (onView != null) {
            onView.onView(input, v -> {
                String nv = v == null ? "" : v;
                if (!nv.equals(String.valueOf(input.getText()))) {
                    // 程序性回填：同步基线，避免 500ms 防抖把它当成用户修改又提交一次
                    last[0] = nv;
                    input.setText(nv);
                }
            });
        }
        return row;
    }

    /** 值行：左标题右值，可点 */
    public static View valueRow(Context context, String title, String desc, String value,
                                final Runnable onClick) {
        return valueRow(context, title, desc, value, onClick, null);
    }

    /** 值行（带右侧值控件回调，供设置页统一刷新回填显示值） */
    public static View valueRow(Context context, String title, String desc, String value,
                                final Runnable onClick, OnTextView onView) {
        LinearLayout row = row(context);
        row.addView(titleBlock(context, title, desc), new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvValue = new TextView(context);
        tvValue.setText(value == null ? "" : value);
        tvValue.setTextSize(14);
        tvValue.setTextColor(onClick == null ? TEXT_VALUE : BLUE);
        tvValue.setSingleLine(true);
        tvValue.setEllipsize(TextUtils.TruncateAt.END);
        tvValue.setGravity(Gravity.END);
        tvValue.setMaxWidth((int) (context.getResources().getDisplayMetrics().widthPixels * 0.46f));
        if (onView != null) {
            onView.onView(tvValue);
        }
        row.addView(tvValue, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        if (onClick != null) {
            row.setOnClickListener(v -> onClick.run());
        }
        return row;
    }

    /** 按钮行：一行里平分几个按钮 */
    public static View buttonRow(Context context, String[] labels, final OnButton onButton) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(dp(context, 16), dp(context, 9), dp(context, 16), dp(context, 9));

        for (int i = 0; i < labels.length; i++) {
            final int index = i;
            TextView btn = new TextView(context);
            btn.setText(labels[i]);
            btn.setTextSize(14);
            btn.setTextColor(0xFF2F5F9E);
            btn.setGravity(Gravity.CENTER);
            btn.setBackgroundColor(0xFFF5F7FA);
            btn.setPadding(0, dp(context, 12), 0, dp(context, 12));

            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) {
                params.leftMargin = dp(context, 8);
            }
            btn.setOnClickListener(v -> {
                if (onButton != null) {
                    onButton.onButton(index);
                }
            });
            row.addView(btn, params);
        }
        return row;
    }

    /** 小节标题（网页 .subhead）：可折叠，右侧箭头。 */
    public static LinearLayout subHead(Context context, String title, boolean open, final Runnable onToggle) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackgroundColor(SUB_BG);
        row.setPadding(dp(context, 20), dp(context, 6), dp(context, 12), dp(context, 4));

        TextView tv = new TextView(context);
        tv.setText(title == null ? "" : title);
        tv.setTextSize(12);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setTextColor(SUB_TEXT);
        row.addView(tv, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView arrow = new TextView(context);
        arrow.setText(open ? "▾" : "▸");
        arrow.setTextSize(12);
        arrow.setTextColor(SUB_TEXT);
        row.addView(arrow);

        if (onToggle != null) {
            row.setOnClickListener(v -> onToggle.run());
        }
        return row;
    }

    /** 兼容旧调用：不可折叠的小节标题。 */
    public static LinearLayout subHead(Context context, String title) {
        return subHead(context, title, true, null);
    }

    public interface OnChecked {
        void onChecked(boolean checked);
    }

    public interface OnSwitchView {
        void onView(Switch sw);
    }

    public interface OnTextView {
        void onView(TextView tv);
    }

    public interface OnEditView {
        void onView(EditText input, TextSetter setter);
    }

    public interface TextSetter {
        void setValue(String value);
    }

    public interface OnText {
        void onText(String text);
    }

    public interface OnButton {
        void onButton(int index);
    }

    /** 自绘圆点：固有尺寸=胶囊高度，内部白色圆四周留边（胶囊轮廓可见）。 */
    private static final class CircleThumbDrawable extends android.graphics.drawable.Drawable {
        private final int size;
        private final int inset;
        private final android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);

        CircleThumbDrawable(int size, int inset) {
            this.size = size;
            this.inset = inset;
            paint.setColor(0xFFFFFFFF);
        }

        @Override
        public int getIntrinsicWidth() {
            return size;
        }

        @Override
        public int getIntrinsicHeight() {
            return size;
        }

        @Override
        public void draw(android.graphics.Canvas canvas) {
            android.graphics.Rect b = getBounds();
            float r = Math.min(b.width(), b.height()) / 2f - inset;
            if (r <= 0) {
                return;
            }
            canvas.drawCircle(b.exactCenterX(), b.exactCenterY(), r, paint);
        }

        @Override
        public void setAlpha(int alpha) {
            paint.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(android.graphics.ColorFilter colorFilter) {
            paint.setColorFilter(colorFilter);
        }

        @Override
        public int getOpacity() {
            return android.graphics.PixelFormat.TRANSLUCENT;
        }
    }
}
