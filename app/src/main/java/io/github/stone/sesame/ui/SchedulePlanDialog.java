package io.github.stone.sesame.ui;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

import io.github.stone.sesame.data.AccountSwitchConfig;

/**
 * 「切换账号定时执行」编辑窗体。
 *
 * 每一行 = 一个定时时间点 + 该时间点触发那一轮要用的切号间隔；
 * 保存时自动按时间从早到晚排序、去重，并同步回旧的「定时执行」时间点列表，
 * 保证切号触发判定与日志完全沿用原有逻辑。
 */
public final class SchedulePlanDialog {

    private SchedulePlanDialog() {
    }

    public static void show(Context context, Runnable onSaved) {
        final List<AccountSwitchConfig.SchedulePlan> plans =
                new ArrayList<>(AccountSwitchConfig.getAccountSwitchSchedulePlans());
        final int defaultInterval = AccountSwitchConfig.getAccountSwitchIntervalMinutes();
        // 老配置只有时间点、没有间隔表：用默认间隔兜底，用户直接微调即可
        if (plans.isEmpty()) {
            for (String time : AccountSwitchConfig.getAccountSwitchScheduleTimes()) {
                plans.add(new AccountSwitchConfig.SchedulePlan(time, defaultInterval));
            }
        }

        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(context, 14);
        root.setPadding(pad, dp(context, 8), pad, dp(context, 4));

        TextView hint = new TextView(context);
        hint.setText("每一行：时间点 + 该时间点触发那一轮要用的切号间隔。\n"
                + "没列出来的时间点，仍用默认切号间隔（当前 " + defaultInterval + " 分钟）；"
                + "间隔填 0 表示任务做完就切。保存后按时间自动排序。");
        hint.setTextSize(12);
        hint.setTextColor(0xFF8A8F99);
        hint.setLineSpacing(0, 1.35f);
        root.addView(hint);

        final LinearLayout rows = new LinearLayout(context);
        rows.setOrientation(LinearLayout.VERTICAL);
        ScrollView scroll = new ScrollView(context);
        scroll.addView(rows);
        LinearLayout.LayoutParams scrollParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(context, 300));
        scrollParams.topMargin = dp(context, 8);
        root.addView(scroll, scrollParams);

        final List<EditText> timeEdits = new ArrayList<>();
        final List<EditText> intervalEdits = new ArrayList<>();

        final Runnable[] refillRef = new Runnable[1];
        refillRef[0] = () -> {
            rows.removeAllViews();
            timeEdits.clear();
            intervalEdits.clear();
            if (plans.isEmpty()) {
                TextView empty = new TextView(context);
                empty.setText("还没有时间点，点下面「＋ 新增一行」");
                empty.setTextSize(13);
                empty.setTextColor(0xFF8A8F99);
                empty.setPadding(0, dp(context, 16), 0, dp(context, 16));
                rows.addView(empty);
                return;
            }
            for (int i = 0; i < plans.size(); i++) {
                final int index = i;
                AccountSwitchConfig.SchedulePlan plan = plans.get(i);
                LinearLayout line = new LinearLayout(context);
                line.setOrientation(LinearLayout.HORIZONTAL);
                line.setGravity(Gravity.CENTER_VERTICAL);
                line.setPadding(0, dp(context, 4), 0, dp(context, 4));

                TextView order = new TextView(context);
                order.setText((i + 1) + ".");
                order.setTextSize(13);
                order.setTextColor(0xFF8A8F99);
                order.setMinWidth(dp(context, 24));
                line.addView(order);

                EditText time = edit(context, plan.getTime(), "如 0700");
                time.setInputType(InputType.TYPE_CLASS_NUMBER);
                bindIme(time);
                line.addView(time, new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                TextView arrow = new TextView(context);
                arrow.setText("→");
                arrow.setTextSize(13);
                arrow.setTextColor(0xFF8A8F99);
                arrow.setPadding(dp(context, 8), 0, dp(context, 8), 0);
                line.addView(arrow);

                EditText interval = edit(context,
                        plan.getIntervalMinutes() < 0 ? "" : String.valueOf(plan.getIntervalMinutes()),
                        "间隔");
                interval.setInputType(InputType.TYPE_CLASS_NUMBER);
                bindIme(interval);
                line.addView(interval, new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                TextView del = new TextView(context);
                del.setText("删除");
                del.setTextSize(13);
                del.setTextColor(0xFFD4380D);
                del.setGravity(Gravity.CENTER);
                del.setMinWidth(dp(context, 52));
                del.setMinHeight(dp(context, 40));
                del.setPadding(dp(context, 10), dp(context, 8), dp(context, 6), dp(context, 8));
                del.setOnClickListener(v -> {
                    if (index >= 0 && index < plans.size()) {
                        // 先把当前输入写回内存列表，再删除目标行（顺序反了会把下一行内容顶上来）
                        syncFromEdits(plans, timeEdits, intervalEdits);
                        plans.remove(index);
                        refillRef[0].run();
                    }
                });
                line.addView(del);

                timeEdits.add(time);
                intervalEdits.add(interval);
                rows.addView(line);
            }
        };
        refillRef[0].run();

        final AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle("切换账号定时执行")
                .setView(root)
                .setPositiveButton("保存", null)
                .setNeutralButton("＋ 新增一行", null)
                .setNegativeButton("取消", null)
                .create();
        dialog.setOnShowListener(d -> {
            dialog.getButton(DialogInterface.BUTTON_NEUTRAL).setOnClickListener(v -> {
                syncFromEdits(plans, timeEdits, intervalEdits);
                plans.add(new AccountSwitchConfig.SchedulePlan("0800",
                        defaultInterval > 0 ? defaultInterval : 30));
                refillRef[0].run();
            });
            dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener(v -> {
                List<AccountSwitchConfig.SchedulePlan> result = new ArrayList<>();
                for (int i = 0; i < timeEdits.size(); i++) {
                    String time = timeEdits.get(i).getText().toString().trim();
                    if (TextUtils.isEmpty(time)) {
                        continue;
                    }
                    String intervalText = intervalEdits.get(i).getText().toString().trim();
                    int minutes = -1;
                    if (!intervalText.isEmpty()) {
                        try {
                            minutes = Integer.parseInt(intervalText);
                        } catch (Throwable t) {
                            Toast.makeText(context, "间隔请填数字（0 表示任务做完就切）",
                                    Toast.LENGTH_SHORT).show();
                            return;
                        }
                        if (minutes < 0 || minutes > 1440) {
                            Toast.makeText(context, "间隔请填 0~1440 分钟",
                                    Toast.LENGTH_SHORT).show();
                            return;
                        }
                    }
                    result.add(new AccountSwitchConfig.SchedulePlan(time, minutes));
                }
                if (!AccountSwitchConfig.setAccountSwitchSchedulePlans(result)) {
                    Toast.makeText(context, "保存失败", Toast.LENGTH_SHORT).show();
                    return;
                }
                int saved = AccountSwitchConfig.getAccountSwitchScheduleTimes().size();
                if (saved < result.size()) {
                    Toast.makeText(context, "已保存；非法或重复的时间点被忽略",
                            Toast.LENGTH_LONG).show();
                }
                if (onSaved != null) {
                    onSaved.run();
                }
                dialog.dismiss();
            });
        });
        dialog.show();
        // 部分机型/系统在对话框内点输入框不会自动拉起输入法，这里显式指定软键盘模式
        if (dialog.getWindow() != null) {
            dialog.getWindow().setSoftInputMode(
                    WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                            | WindowManager.LayoutParams.SOFT_INPUT_STATE_UNSPECIFIED);
        }
    }

    /** 点输入框或获得焦点时主动拉起输入法，兼容对话框内不弹键盘的机型。 */
    private static void bindIme(final EditText edit) {
        edit.setOnClickListener(v -> showIme(edit));
        edit.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus) {
                showIme(edit);
            }
        });
    }

    private static void showIme(final EditText edit) {
        edit.requestFocus();
        edit.post(() -> {
            try {
                InputMethodManager imm = (InputMethodManager) edit.getContext()
                        .getSystemService(Context.INPUT_METHOD_SERVICE);
                if (imm != null) {
                    imm.showSoftInput(edit, InputMethodManager.SHOW_IMPLICIT);
                }
            } catch (Throwable ignored) {
            }
        });
    }

    /** 删除前把当前输入写回内存列表，避免正在编辑的内容丢失。 */
    private static void syncFromEdits(List<AccountSwitchConfig.SchedulePlan> plans,
                                      List<EditText> timeEdits, List<EditText> intervalEdits) {
        int count = Math.min(plans.size(), Math.min(timeEdits.size(), intervalEdits.size()));
        for (int i = 0; i < count; i++) {
            String time = timeEdits.get(i).getText().toString().trim();
            String intervalText = intervalEdits.get(i).getText().toString().trim();
            int minutes = -1;
            if (!intervalText.isEmpty()) {
                try {
                    minutes = Integer.parseInt(intervalText);
                } catch (Throwable ignored) {
                }
            }
            plans.set(i, new AccountSwitchConfig.SchedulePlan(
                    TextUtils.isEmpty(time) ? plans.get(i).getTime() : time, minutes));
        }
    }

    private static EditText edit(Context context, String value, String hint) {
        EditText edit = new EditText(context);
        edit.setText(value == null ? "" : value);
        edit.setHint(hint);
        edit.setTextSize(13.5f);
        edit.setSingleLine(true);
        edit.setPadding(dp(context, 8), dp(context, 2), dp(context, 8), dp(context, 2));
        return edit;
    }

    private static int dp(Context context, int value) {
        return (int) (value * context.getResources().getDisplayMetrics().density + 0.5f);
    }
}
