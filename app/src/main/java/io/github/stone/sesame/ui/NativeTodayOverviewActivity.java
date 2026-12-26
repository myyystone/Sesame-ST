package io.github.stone.sesame.ui;

import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import io.github.stone.sesame.ui.nativeui.UiKit;

/**
 * 今日概览（v21165 P0 骨架）：主界面首页「今日概览」入口进入的运行诊断页空壳。
 * 只搭页面框架与分区，顶部状态 / 模块执行区等内容待 P6-2 批次填充；
 * 数据通道（文件快照 vs ContentProvider）动工前另行确认，本页不读任何数据。
 */
public class NativeTodayOverviewActivity extends AppCompatActivity {

    private static final int C_BLUE = 0xFF216EEE;
    private static final int C_TEXT = 0xFF1A1A1A;
    private static final int C_SUB = 0xFF8A919C;
    private static final int C_TAG = 0xFFB4BAC6;
    private static final int C_SECTION_TEXT = 0xFF6E7681;
    private static final int C_SECTION_BG = 0xFFF7F8FA;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(buildUi());
    }

    private View buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFFF4F5F7);

        // 顶栏：‹ 今日概览
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setBackgroundColor(0xFFFFFFFF);
        top.setPadding(dp(8), dp(8), dp(12), dp(8));

        TextView back = new TextView(this);
        back.setText("‹");
        back.setTextSize(26f);
        back.setTextColor(C_BLUE);
        back.setGravity(Gravity.CENTER);
        back.setPadding(dp(8), 0, dp(8), dp(2));
        back.setOnClickListener(v -> finish());
        top.addView(back, new LinearLayout.LayoutParams(dp(40), dp(40)));

        TextView title = new TextView(this);
        title.setText("今日概览");
        title.setTextSize(17f);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(C_TEXT);
        top.addView(title);

        root.addView(top);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(10);
        content.setPadding(pad, dp(8), pad, dp(24));
        scroll.addView(content, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView hint = new TextView(this);
        hint.setText("P0 骨架页，内容待 P6-2 批次填充：宿主产出只读快照，这里展示各模块最近执行结果、耗时、接口冷却、限停状态与今日次数。");
        hint.setTextSize(12.5f);
        hint.setTextColor(C_SUB);
        hint.setLineSpacing(dp(4), 1f);
        hint.setPadding(dp(4), dp(6), dp(4), dp(10));
        content.addView(hint);

        content.addView(statusCard());
        content.addView(moduleCard());

        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        return root;
    }

    /** 顶部状态占位卡（FP6-2 填充） */
    private View statusCard() {
        LinearLayout card = newCard();
        card.addView(sectionTitle("顶部状态"));
        card.addView(pendingRow("整体状态", "正常 / 风控限停 / 宿主离线 / 暂无数据"));
        card.addView(UiKit.divider(this));
        card.addView(pendingRow("版本 · 快照时间", "取快照时的版本与时间点"));
        return card;
    }

    /** 本轮模块执行占位卡（FP6-2 填充） */
    private View moduleCard() {
        LinearLayout card = newCard();
        card.addView(sectionTitle("本轮 · 模块执行"));
        card.addView(pendingRow("森林", "最近结果 · 耗时 · 接口冷却"));
        card.addView(UiKit.divider(this));
        card.addView(pendingRow("农场 / 庄园", "最近结果 · 今日次数"));
        card.addView(UiKit.divider(this));
        card.addView(pendingRow("运动 / 会员 / 海洋 / …", "各启用模块逐项展示"));
        return card;
    }

    private LinearLayout newCard() {
        LinearLayout card = UiKit.card(this);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = dp(10);
        card.setLayoutParams(params);
        return card;
    }

    /** 卡内小节标题（样式同设置页 subTitle） */
    private View sectionTitle(String title) {
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setBackgroundColor(C_SECTION_BG);
        header.setPadding(dp(22), dp(6), dp(12), dp(6));

        TextView name = new TextView(this);
        name.setText(title);
        name.setTextSize(13f);
        name.setTextColor(C_SECTION_TEXT);
        name.setTypeface(Typeface.DEFAULT_BOLD);
        header.addView(name, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return header;
    }

    /** 占位行：整行不可点，右侧灰色标注，功能就位后整行替换 */
    private View pendingRow(String title, String desc) {
        LinearLayout row = UiKit.row(this);
        LinearLayout block = new LinearLayout(this);
        block.setOrientation(LinearLayout.VERTICAL);

        TextView name = new TextView(this);
        name.setText(title);
        name.setTextSize(15f);
        name.setTextColor(C_TEXT);
        block.addView(name);

        TextView sub = new TextView(this);
        sub.setText(desc);
        sub.setTextSize(11.5f);
        sub.setTextColor(C_SUB);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sp.topMargin = dp(3);
        block.addView(sub, sp);

        row.addView(block, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView tag = new TextView(this);
        tag.setText("待建设 · P6-2");
        tag.setTextSize(11f);
        tag.setTextColor(C_TAG);
        tag.setSingleLine(true);
        row.addView(tag);
        return row;
    }

    private int dp(float value) {
        return Math.round(getResources().getDisplayMetrics().density * value);
    }
}
