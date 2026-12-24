package io.github.stone.sesame.ui;

import android.content.Context;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import io.github.stone.sesame.entity.CooperateUser;
import io.github.stone.sesame.ui.nativeui.UiKit;

/**
 * DD 浇水模块专用群选择弹窗：搜索筛选、逐行直接勾选、切换搜索保留选择、
 * 全选/反选只作用于当前筛选结果；计数模式提供明确的“批量设置”按钮。
 *
 * <p>不复用支付宝的 ListDialog，避免影响其它选择弹窗的既有行为。</p>
 */
public final class DdGroupPickerDialog {

    public interface Listener {
        void onSaved(Map<String, Integer> selected);
    }

    private DdGroupPickerDialog() {
    }

    public static void show(Context context, String title, Map<String, String> groups,
                            Map<String, Integer> initial, boolean countMode,
                            Listener listener) {
        new Picker(context, title, groups, initial, countMode, listener);
    }

    private static final class Picker {
        private final Context context;
        private final String title;
        private final Map<String, String> groups;
        private final Map<String, Integer> selected = new LinkedHashMap<>();
        private final List<String> visible = new ArrayList<>();
        private final boolean countMode;
        private final Listener listener;
        private final LinearLayout rows;
        private final TextView status;
        private final EditText search;
        private final Button batchButton;
        private final EditText batchInput;

        Picker(Context context, String title, Map<String, String> groups,
               Map<String, Integer> initial, boolean countMode, Listener listener) {
            this.context = context;
            this.title = title;
            this.groups = groups == null ? new LinkedHashMap<>() : groups;
            if (initial != null) {
                selected.putAll(initial);
            }
            this.countMode = countMode;
            this.listener = listener;

            LinearLayout root = new LinearLayout(context);
            root.setOrientation(LinearLayout.VERTICAL);
            root.setPadding(dp(16), dp(8), dp(16), dp(4));

            search = new EditText(context);
            search.setHint("搜索群名或群ID");
            search.setSingleLine(true);
            search.setTextSize(14f);
            root.addView(search);

            status = new TextView(context);
            status.setTextColor(UiKit.TEXT_SECONDARY);
            status.setTextSize(12f);
            status.setPadding(dp(4), dp(4), dp(4), dp(6));
            root.addView(status);

            if (countMode) {
                LinearLayout batchRow = new LinearLayout(context);
                batchRow.setOrientation(LinearLayout.HORIZONTAL);
                batchRow.setGravity(Gravity.CENTER_VERTICAL);
                batchInput = new EditText(context);
                batchInput.setHint("批量设置克数");
                batchInput.setInputType(InputType.TYPE_CLASS_NUMBER);
                batchInput.setSingleLine(true);
                batchInput.setTextSize(14f);
                // 常规克数就是 500，默认填好，省得每次手输
                batchInput.setText("500");
                batchRow.addView(batchInput, new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                batchButton = smallButton("批量设置");
                batchButton.setOnClickListener(v -> applyBatch());
                batchRow.addView(batchButton, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));
                root.addView(batchRow);
            } else {
                batchInput = null;
                batchButton = null;
            }

            LinearLayout actions = new LinearLayout(context);
            actions.setOrientation(LinearLayout.HORIZONTAL);
            actions.setPadding(0, dp(2), 0, dp(4));
            Button all = smallButton("全选当前筛选");
            all.setOnClickListener(v -> {
                for (String cid : visible) {
                    if (!selected.containsKey(cid)) {
                        selected.put(cid, 0);
                    }
                }
                rebuildRows();
            });
            Button invert = smallButton("反选当前筛选");
            invert.setOnClickListener(v -> {
                for (String cid : new ArrayList<>(visible)) {
                    if (selected.containsKey(cid)) {
                        selected.remove(cid);
                    } else {
                        selected.put(cid, 0);
                    }
                }
                rebuildRows();
            });
            Button clear = smallButton("清空选择");
            clear.setOnClickListener(v -> {
                selected.clear();
                rebuildRows();
            });
            actions.addView(all, weight1());
            actions.addView(invert, weight1());
            actions.addView(clear, weight1());
            root.addView(actions);

            rows = new LinearLayout(context);
            rows.setOrientation(LinearLayout.VERTICAL);
            ScrollView scroll = new ScrollView(context);
            scroll.addView(rows);
            scroll.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(340)));
            root.addView(scroll);

            new AlertDialog.Builder(context)
                    .setTitle(title)
                    .setView(root)
                    .setPositiveButton("保存", (d, w) -> {
                        if (listener != null) {
                            listener.onSaved(new LinkedHashMap<>(selected));
                        }
                    })
                    .setNegativeButton("取消", null)
                    .create()
                    .show();

            search.addTextChangedListener(new TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int start, int count, int after) {
                }

                @Override
                public void onTextChanged(CharSequence s, int start, int before, int count) {
                }

                @Override
                public void afterTextChanged(Editable s) {
                    rebuildRows();
                }
            });
            rebuildRows();
        }

        private void rebuildRows() {
            rows.removeAllViews();
            visible.clear();
            String word = search.getText() == null ? ""
                    : search.getText().toString().trim().toLowerCase(Locale.ROOT);
            List<Map.Entry<String, String>> matched = new ArrayList<>();
            for (Map.Entry<String, String> entry : groups.entrySet()) {
                String cid = entry.getKey();
                String name = entry.getValue() == null || entry.getValue().isEmpty()
                        ? cid : entry.getValue();
                if (!word.isEmpty()
                        && !name.toLowerCase(Locale.ROOT).contains(word)
                        && !cid.toLowerCase(Locale.ROOT).contains(word)) {
                    continue;
                }
                matched.add(entry);
            }
            // 对齐支付宝 ListAdapter：已勾选优先，同组按名称/拼音排序，cid 兜底。
            // 每次勾选、取消、批量、全选/反选、清空、搜索后都重新计算顺序。
            Collections.sort(matched, (left, right) -> {
                String cidL = left.getKey();
                String cidR = right.getKey();
                boolean selectedL = selected.containsKey(cidL);
                boolean selectedR = selected.containsKey(cidR);
                if (selectedL != selectedR) {
                    return selectedL ? -1 : 1;
                }
                String nameL = left.getValue() == null || left.getValue().isEmpty()
                        ? cidL : left.getValue();
                String nameR = right.getValue() == null || right.getValue().isEmpty()
                        ? cidR : right.getValue();
                int cmp = new CooperateUser(cidL, nameL)
                        .compareTo(new CooperateUser(cidR, nameR));
                if (cmp != 0) {
                    return cmp;
                }
                return cidL.compareTo(cidR);
            });
            for (Map.Entry<String, String> entry : matched) {
                String cid = entry.getKey();
                String name = entry.getValue() == null || entry.getValue().isEmpty()
                        ? cid : entry.getValue();
                visible.add(cid);
                rows.addView(buildRow(cid, name));
            }
            updateStatus();
        }

        private View buildRow(final String cid, final String name) {
            LinearLayout row = new LinearLayout(context);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(4), dp(4), dp(4), dp(4));

            final CheckBox box = new CheckBox(context);
            box.setChecked(selected.containsKey(cid));
            box.setClickable(true);
            box.setFocusable(true);
            final TextView countView = countMode ? new TextView(context) : null;
            if (countView != null) {
                countView.setTextColor(UiKit.TEXT_SECONDARY);
                countView.setTextSize(13f);
                updateCountText(countView, cid);
            }
            box.setOnCheckedChangeListener((buttonView, isChecked) -> {
                if (isChecked) {
                    if (!selected.containsKey(cid)) {
                        selected.put(cid, 0);
                    }
                } else {
                    selected.remove(cid);
                }
                if (countView != null) {
                    updateCountText(countView, cid);
                }
                // 勾选状态变化立即重排：已勾选群移到前面，取消后回到未勾选区。
                rebuildRows();
            });
            row.addView(box);

            TextView nameView = new TextView(context);
            nameView.setText(name);
            nameView.setTextColor(UiKit.TEXT_PRIMARY);
            nameView.setTextSize(14f);
            row.addView(nameView, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            if (countMode) {
                row.addView(countView);
                row.setOnClickListener(v -> editCount(cid, name));
            } else {
                row.setOnClickListener(v -> box.toggle());
            }
            return row;
        }

        private void updateCountText(TextView view, String cid) {
            Integer value = selected.get(cid);
            view.setText(value != null && value > 0 ? value + "g" : "");
        }

        private void editCount(final String cid, final String name) {
            final EditText input = new EditText(context);
            input.setInputType(InputType.TYPE_CLASS_NUMBER);
            input.setHint("浇水克数");
            Integer old = selected.get(cid);
            if (old != null && old > 0) {
                input.setText(String.valueOf(old));
            } else {
                // 常规克数就是 500，未填时默认给 500
                input.setText("500");
            }
            new AlertDialog.Builder(context)
                    .setTitle(name)
                    .setView(input)
                    .setPositiveButton("确定", (d, w) -> {
                        int value = parseInt(input.getText() == null ? ""
                                : input.getText().toString());
                        if (value > 0) {
                            selected.put(cid, value);
                        } else {
                            selected.remove(cid);
                        }
                        rebuildRows();
                    })
                    .setNegativeButton("取消", null)
                    .show();
        }

        private void applyBatch() {
            if (selected.isEmpty()) {
                toast("请先勾选要设置的群");
                return;
            }
            int value = parseInt(batchInput.getText() == null ? ""
                    : batchInput.getText().toString());
            if (value <= 0) {
                toast("批量设置请输入大于 0 的克数");
                return;
            }
            int visibleSelected = 0;
            for (String cid : visible) {
                if (selected.containsKey(cid)) {
                    visibleSelected++;
                }
            }
            int hidden = selected.size() - visibleSelected;
            String msg = "将把已勾选的 " + selected.size() + " 个群设为 " + value + "g。";
            if (hidden > 0) {
                msg += "\n其中 " + hidden + " 个已勾选群不在当前筛选结果中，也会被设置。";
            }
            new AlertDialog.Builder(context)
                    .setTitle("确认批量设置")
                    .setMessage(msg)
                    .setPositiveButton("设置", (d, w) -> {
                        for (String cid : new ArrayList<>(selected.keySet())) {
                            selected.put(cid, value);
                        }
                        rebuildRows();
                    })
                    .setNegativeButton("取消", null)
                    .show();
        }

        private void updateStatus() {
            int visibleSelected = 0;
            for (String cid : visible) {
                if (selected.containsKey(cid)) {
                    visibleSelected++;
                }
            }
            int hidden = selected.size() - visibleSelected;
            String text = "当前显示 " + visible.size() + " / " + groups.size()
                    + " 群 · 已勾选 " + selected.size() + " 群";
            if (hidden > 0) {
                text += "（筛选外 " + hidden + " 群）";
            }
            status.setText(text);
        }

        private Button smallButton(String text) {
            Button b = new Button(context);
            b.setText(text);
            b.setAllCaps(false);
            b.setTextSize(12f);
            b.setMinHeight(0);
            b.setMinimumHeight(0);
            b.setMinWidth(0);
            b.setMinimumWidth(0);
            b.setPadding(dp(2), dp(8), dp(2), dp(8));
            return b;
        }

        private LinearLayout.LayoutParams weight1() {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.setMargins(dp(2), 0, dp(2), 0);
            return lp;
        }

        private int dp(int value) {
            return UiKit.dp(context, value);
        }

        private void toast(String text) {
            Toast.makeText(context, text, Toast.LENGTH_SHORT).show();
        }

        private int parseInt(String text) {
            try {
                return Integer.parseInt(text == null ? "" : text.trim());
            } catch (Throwable ignored) {
                return 0;
            }
        }
    }
}
