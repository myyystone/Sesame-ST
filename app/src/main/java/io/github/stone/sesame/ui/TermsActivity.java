package io.github.stone.sesame.ui;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import io.github.stone.sesame.data.TermsConsent;
import io.github.stone.sesame.ui.nativeui.AboutContent;
import io.github.stone.sesame.util.PermissionUtil;

/**
 * 首次启动「使用前请阅读」（v21162）：
 * 滚动看完免责声明 → 勾选 → 输入「我已阅读并同意」→ 开启「所有文件访问权限」→ 阅读满 15 秒，
 * 五件事都满足才能「同意并继续」。
 */
public class TermsActivity extends AppCompatActivity {

    private static final int READ_SECONDS = 15;
    private static final String AGREE_PHRASE = "我已阅读并同意";
    private static final int C_BLUE = 0xFF1F6FEB;
    private static final int C_BLUE_DISABLED = 0xFFBBD3FA;
    private static final int C_TEXT = 0xFF1A1A1A;
    private static final int C_BODY = 0xFF4B5563;
    private static final int C_SUB = 0xFF6B7280;

    private int remaining = READ_SECONDS;
    private boolean granted;

    private CheckBox checkBox;
    private EditText input;
    private LinearLayout permCard;
    private TextView permText;
    private TextView permAction;
    private TextView btnAgree;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (remaining > 0) {
                remaining--;
                updateAgreeButton();
                if (remaining > 0) {
                    handler.postDelayed(this, 1000L);
                }
            } else {
                updateAgreeButton();
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        setContentView(buildUi());
        granted = PermissionUtil.checkFilePermissions(this);
        refreshPermission();
        updateAgreeButton();
        handler.postDelayed(tick, 1000L);
    }

    @Override
    protected void onResume() {
        super.onResume();
        granted = PermissionUtil.checkFilePermissions(this);
        refreshPermission();
        updateAgreeButton();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacks(tick);
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        // 必须明确选择同意或退出；返回键不跳过
        Toast.makeText(this, "请阅读后选择「同意并继续」或「不同意并退出」", Toast.LENGTH_SHORT).show();
    }

    private View buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFFFFFFFF);

        // 标题
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setPadding(dp(20), dp(18), dp(20), dp(10));
        TextView title = new TextView(this);
        title.setText("使用前请阅读");
        title.setTextSize(24f);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(C_TEXT);
        header.addView(title);

        TextView pill = new TextView(this);
        pill.setText("条款日期 " + AboutContent.TERMS_DATE);
        pill.setTextSize(11f);
        pill.setTextColor(C_BLUE);
        pill.setBackground(roundBg(0xFFEAF2FF, 99, 0, 0));
        pill.setPadding(dp(10), dp(4), dp(10), dp(4));
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.topMargin = dp(8);
        header.addView(pill, plp);
        root.addView(header);

        // 免责声明正文（可滚动）
        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        root.addView(scroll, slp);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(18), dp(2), dp(18), dp(14));

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(roundBg(0xFFF8F9FB, 16, 0xFFEDF0F4, 1));

        String raw = AboutContent.DISCLAIMER.trim();
        String[] blocks = raw.split("\\n\\s*\\n");
        int index = 0;
        for (String block : blocks) {
            String[] lines = block.split("\\n");
            if (lines.length == 0) {
                continue;
            }
            String heading = lines[0].trim();
            if (heading.length() < 2 || heading.indexOf('、') < 0) {
                continue;
            }
            index++;
            if (index > 1) {
                View div = new View(this);
                div.setBackgroundColor(0xFFEEF0F3);
                LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
                dlp.leftMargin = dp(46);
                card.addView(div, dlp);
            }

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setPadding(dp(14), dp(12), dp(14), dp(12));

            TextView num = new TextView(this);
            num.setText(String.valueOf(index));
            num.setTextSize(11f);
            num.setTypeface(Typeface.DEFAULT_BOLD);
            num.setTextColor(C_BLUE);
            num.setGravity(Gravity.CENTER);
            num.setBackground(roundBg(0xFFE8F1FF, 99, 0, 0));
            LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(dp(22), dp(22));
            nlp.topMargin = dp(1);
            row.addView(num, nlp);

            LinearLayout right = new LinearLayout(this);
            right.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            rlp.leftMargin = dp(12);
            row.addView(right, rlp);

            TextView h = new TextView(this);
            h.setText(heading);
            h.setTextSize(14f);
            h.setTypeface(Typeface.DEFAULT_BOLD);
            h.setTextColor(C_TEXT);
            right.addView(h);

            StringBuilder bodySb = new StringBuilder();
            for (int i = 1; i < lines.length; i++) {
                if (bodySb.length() > 0) {
                    bodySb.append('\n');
                }
                bodySb.append(lines[i].trim());
            }
            String body = bodySb.toString();
            if (!body.isEmpty()) {
                TextView b = new TextView(this);
                b.setText(body);
                b.setTextSize(13f);
                b.setTextColor(C_BODY);
                b.setLineSpacing(dp(3), 1f);
                LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                blp.topMargin = dp(4);
                right.addView(b, blp);
            }
            card.addView(row);
        }
        content.addView(card);
        scroll.addView(content);

        // 底部固定操作区
        View divider = new View(this);
        divider.setBackgroundColor(0xFFE9ECF1);
        root.addView(divider, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));

        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.VERTICAL);
        bottom.setBackgroundColor(0xFFFFFFFF);
        bottom.setPadding(dp(18), dp(10), dp(18), dp(16));
        root.addView(bottom);

        checkBox = new CheckBox(this);
        checkBox.setText("我已阅读并理解上述内容，自愿承担使用风险");
        checkBox.setTextSize(13.5f);
        checkBox.setTextColor(0xFF374151);
        checkBox.setButtonTintList(ColorStateList.valueOf(C_BLUE));
        checkBox.setPadding(0, 0, 0, 0);
        checkBox.setOnCheckedChangeListener((buttonView, isChecked) -> updateAgreeButton());
        bottom.addView(checkBox);

        input = new EditText(this);
        input.setHint("请输入：" + AGREE_PHRASE);
        input.setHintTextColor(0xFF9CA3AF);
        input.setTextSize(14f);
        input.setTextColor(0xFF111827);
        input.setSingleLine(true);
        input.setImeOptions(EditorInfo.IME_ACTION_DONE);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setBackground(roundBg(0xFFF3F5F8, 12, 0, 0));
        input.setPadding(dp(14), dp(12), dp(14), dp(12));
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ilp.topMargin = dp(10);
        bottom.addView(input, ilp);
        input.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                updateAgreeButton();
            }
        });

        permCard = new LinearLayout(this);
        permCard.setOrientation(LinearLayout.HORIZONTAL);
        permCard.setGravity(Gravity.CENTER_VERTICAL);
        permCard.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams plp2 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp2.topMargin = dp(10);
        bottom.addView(permCard, plp2);

        permText = new TextView(this);
        permText.setTextSize(12.5f);
        permText.setLineSpacing(dp(2), 1f);
        LinearLayout.LayoutParams ptlp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        permCard.addView(permText, ptlp);

        permAction = new TextView(this);
        permAction.setTextSize(12.5f);
        permAction.setTypeface(Typeface.DEFAULT_BOLD);
        permAction.setPadding(dp(10), dp(4), 0, dp(4));
        LinearLayout.LayoutParams palp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        permCard.addView(permAction, palp);

        View.OnClickListener permClick = v -> {
            if (!granted) {
                PermissionUtil.checkOrRequestFilePermissions(TermsActivity.this);
            }
        };
        permCard.setOnClickListener(permClick);
        permAction.setOnClickListener(permClick);

        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams blp2 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp2.topMargin = dp(12);
        bottom.addView(btns, blp2);

        TextView btnReject = new TextView(this);
        btnReject.setText("不同意并退出");
        btnReject.setTextSize(14.5f);
        btnReject.setTextColor(C_SUB);
        btnReject.setGravity(Gravity.CENTER);
        btnReject.setPadding(0, dp(13), 0, dp(13));
        btnReject.setBackground(roundBg(0xFFFFFFFF, 12, 0xFFD1D5DB, 1));
        LinearLayout.LayoutParams rlp2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        btns.addView(btnReject, rlp2);
        btnReject.setOnClickListener(v -> {
            finishAffinity();
        });

        View gap = new View(this);
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(dp(10), dp(1));
        btns.addView(gap, glp);

        btnAgree = new TextView(this);
        btnAgree.setTextSize(15f);
        btnAgree.setTypeface(Typeface.DEFAULT_BOLD);
        btnAgree.setTextColor(Color.WHITE);
        btnAgree.setGravity(Gravity.CENTER);
        btnAgree.setPadding(0, dp(13), 0, dp(13));
        btnAgree.setBackground(roundBg(C_BLUE_DISABLED, 12, 0, 0));
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        btns.addView(btnAgree, alp);
        btnAgree.setOnClickListener(v -> tryAccept());

        return root;
    }

    private void refreshPermission() {
        if (permCard == null) {
            return;
        }
        if (granted) {
            permCard.setBackground(roundBg(0xFFEEF9F0, 12, 0xFFCDEED3, 1));
            permText.setText("已开启「所有文件访问权限」");
            permText.setTextColor(0xFF1F7A3D);
            permAction.setText("✓ 已开启");
            permAction.setTextColor(0xFF1F7A3D);
            permAction.setVisibility(View.VISIBLE);
        } else {
            permCard.setBackground(roundBg(0xFFFFF7E6, 12, 0xFFFFE1A8, 1));
            permText.setText("还需要开启「所有文件访问权限」，才能保存设置");
            permText.setTextColor(0xFF92400E);
            permAction.setText("去开启");
            permAction.setTextColor(C_BLUE);
            permAction.setVisibility(View.VISIBLE);
        }
    }

    private void updateAgreeButton() {
        if (btnAgree == null) {
            return;
        }
        if (remaining > 0) {
            btnAgree.setText("请阅读（" + remaining + " 秒）");
            btnAgree.setBackground(roundBg(C_BLUE_DISABLED, 12, 0, 0));
            return;
        }
        btnAgree.setText("同意并继续");
        boolean checked = checkBox != null && checkBox.isChecked();
        boolean typed = input != null && AGREE_PHRASE.equals(input.getText().toString().trim());
        boolean ready = checked && typed && granted;
        btnAgree.setBackground(roundBg(ready ? C_BLUE : C_BLUE_DISABLED, 12, 0, 0));
    }

    private void tryAccept() {
        if (remaining > 0) {
            Toast.makeText(this, "请阅读满 15 秒", Toast.LENGTH_SHORT).show();
            return;
        }
        if (checkBox == null || !checkBox.isChecked()) {
            Toast.makeText(this, "请先勾选「我已阅读并理解上述内容」", Toast.LENGTH_SHORT).show();
            return;
        }
        if (input == null || !AGREE_PHRASE.equals(input.getText().toString().trim())) {
            Toast.makeText(this, "请输入：" + AGREE_PHRASE, Toast.LENGTH_SHORT).show();
            return;
        }
        if (!granted) {
            Toast.makeText(this, "请先开启「所有文件访问权限」", Toast.LENGTH_SHORT).show();
            return;
        }
        if (!TermsConsent.markAccepted()) {
            Toast.makeText(this, "同意状态保存失败，请检查权限后重试", Toast.LENGTH_SHORT).show();
            return;
        }
        Intent intent = new Intent(this, NativeShellActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    private int dp(int v) {
        return Math.round(getResources().getDisplayMetrics().density * v);
    }

    private GradientDrawable roundBg(int fill, int radiusDp, int stroke, int strokeDp) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(fill);
        bg.setCornerRadius(dp(radiusDp));
        if (strokeDp > 0) {
            bg.setStroke(dp(strokeDp), stroke);
        }
        return bg;
    }
}
