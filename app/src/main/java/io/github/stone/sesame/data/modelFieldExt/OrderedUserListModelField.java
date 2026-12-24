package io.github.stone.sesame.data.modelFieldExt;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import io.github.stone.sesame.R;
import io.github.stone.sesame.data.ConfigV2;
import io.github.stone.sesame.data.ModelField;
import io.github.stone.sesame.entity.IdAndName;
import io.github.stone.sesame.util.FriendFieldFilter;
import io.github.stone.sesame.util.idMap.UserIdMap;

/**
 * 有序好友多选控件：勾选 + ↑↓ 手动排序，保存勾选顺序。
 *
 * 交互：勾选即上浮到已选区末尾；取消勾选自动落到未选区；变化即保存（防抖），无需点确定。
 * 只给「小鸡大厨 | 赠送好友列表」使用；公共 SelectModelField 全 App 60 多处引用，不能改。
 */
public class OrderedUserListModelField extends ModelField<List<String>> {

    private final SelectModelField.SelectListFunc selectListFunc;

    public OrderedUserListModelField(String code, String name, List<String> value,
                                     SelectModelField.SelectListFunc selectListFunc) {
        super(code, name, value);
        this.selectListFunc = selectListFunc;
    }

    @Override
    public String getType() {
        // 走配置页现有的「选择页」通道，保存与其他选择型设置完全一致
        return "SELECT";
    }

    @Override
    public List<String> getValue() {
        return FriendFieldFilter.filterList(getCode(), super.getValue());
    }

    public List<? extends IdAndName> getExpandValue() {
        return selectListFunc == null ? new ArrayList<>() : selectListFunc.getList();
    }

    @Override
    public View getView(Context context) {
        Button btn = new Button(context);
        btn.setText(getName());
        btn.setAllCaps(false);
        btn.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        btn.setTextColor(ContextCompat.getColor(context, R.color.button));
        btn.setBackground(ContextCompat.getDrawable(context, R.drawable.button));
        btn.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        btn.setMinHeight(150);
        btn.setMaxHeight(180);
        btn.setPaddingRelative(40, 0, 40, 0);
        btn.setOnClickListener(v -> showDialog(v.getContext()));
        return btn;
    }

    private static class Row {
        final String id;
        final String name;
        boolean checked;

        Row(String id, String name, boolean checked) {
            this.id = id;
            this.name = name;
            this.checked = checked;
        }
    }

    private void showDialog(Context context) {
        List<? extends IdAndName> all = getExpandValue();
        Set<String> checkedSet = new HashSet<>();
        List<String> ordered = new ArrayList<>();
        if (getValue() != null) {
            for (String id : getValue()) {
                if (id == null || id.isEmpty() || checkedSet.contains(id)) {
                    continue;
                }
                checkedSet.add(id);
                ordered.add(id);
            }
        }
        final List<Row> rows = new ArrayList<>();
        for (String id : ordered) {
            rows.add(new Row(id, nameOf(all, id), true));
        }
        for (IdAndName item : all) {
            if (item == null || item.getId() == null || checkedSet.contains(item.getId())) {
                continue;
            }
            rows.add(new Row(item.getId(), item.getName(), false));
        }

        LinearLayout container = new LinearLayout(context);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(dp(context, 16), dp(context, 8), dp(context, 16), dp(context, 8));
        ScrollView scroll = new ScrollView(context);
        scroll.addView(container);

        final Handler handler = new Handler(Looper.getMainLooper());
        final Runnable[] saveNow = new Runnable[1];
        saveNow[0] = () -> {
            try {
                List<String> result = new ArrayList<>();
                for (Row r : rows) {
                    if (r.checked) {
                        result.add(r.id);
                    }
                }
                setValue(result);
                ConfigV2.save(UserIdMap.getCurrentUid(), true);
            } catch (Throwable ignored) {
            }
        };
        final Runnable[] scheduleSave = new Runnable[1];
        scheduleSave[0] = () -> {
            handler.removeCallbacks(saveNow[0]);
            handler.postDelayed(saveNow[0], 350);
        };

        final Runnable[] refresh = new Runnable[1];
        refresh[0] = () -> fillRows(context, container, rows, refresh[0], scheduleSave[0]);
        refresh[0].run();

        AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle(getName())
                .setView(scroll)
                .setPositiveButton("关闭", null)
                .setNeutralButton("全选/取消", null)
                .setNegativeButton(R.string.cancel, (d, w) -> {
                    handler.removeCallbacks(saveNow[0]);
                    saveNow[0].run();
                })
                .create();
        dialog.setOnShowListener(d -> {
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
                boolean allChecked = true;
                for (Row r : rows) {
                    if (!r.checked) {
                        allChecked = false;
                        break;
                    }
                }
                for (Row r : rows) {
                    r.checked = !allChecked;
                }
                reorder(rows);
                refresh[0].run();
                saveNow[0].run();
            });
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                handler.removeCallbacks(saveNow[0]);
                saveNow[0].run();
                dialog.dismiss();
            });
        });
        dialog.show();
    }

    /** 已选在前、未选在后，保持各自相对顺序。 */
    private static void reorder(List<Row> rows) {
        List<Row> checked = new ArrayList<>();
        List<Row> unchecked = new ArrayList<>();
        for (Row r : rows) {
            if (r.checked) {
                checked.add(r);
            } else {
                unchecked.add(r);
            }
        }
        rows.clear();
        rows.addAll(checked);
        rows.addAll(unchecked);
    }

    private void fillRows(Context context, LinearLayout container, List<Row> rows, Runnable refresh, Runnable onChanged) {
        container.removeAllViews();
        TextView hint = new TextView(context);
        hint.setText("勾选=参与赠送（自动上浮，顺序即先后）；↑ ↓ 调整；改动自动保存");
        hint.setTextSize(11.5f);
        hint.setPadding(0, 0, 0, dp(context, 6));
        container.addView(hint);
        if (rows.isEmpty()) {
            TextView empty = new TextView(context);
            empty.setText("暂无好友数据，请先运行一次庄园");
            empty.setPadding(0, dp(context, 16), 0, dp(context, 16));
            container.addView(empty);
            return;
        }
        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            LinearLayout line = new LinearLayout(context);
            line.setOrientation(LinearLayout.HORIZONTAL);
            line.setGravity(Gravity.CENTER_VERTICAL);
            line.setPadding(0, dp(context, 1), 0, dp(context, 1));

            CheckBox check = new CheckBox(context);
            check.setChecked(row.checked);
            check.setMinWidth(dp(context, 32));
            check.setMinimumWidth(dp(context, 32));
            check.setPadding(0, 0, 0, 0);
            check.setOnCheckedChangeListener((b, v) -> {
                row.checked = v;
                reorder(rows);
                refresh.run();
                if (onChanged != null) {
                    onChanged.run();
                }
            });
            line.addView(check);

            TextView name = new TextView(context);
            name.setText(row.name);
            name.setTextSize(13.5f);
            name.setSingleLine(true);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            name.setPadding(dp(context, 2), 0, dp(context, 2), 0);
            name.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            line.addView(name);

            final int index = i;
            Button up = smallButton(context, "↑");
            up.setEnabled(index > 0);
            up.setOnClickListener(v -> {
                if (index <= 0) {
                    return;
                }
                Row prev = rows.get(index - 1);
                rows.set(index - 1, rows.get(index));
                rows.set(index, prev);
                refresh.run();
                if (onChanged != null) {
                    onChanged.run();
                }
            });
            line.addView(up);

            Button down = smallButton(context, "↓");
            down.setEnabled(index < rows.size() - 1);
            down.setOnClickListener(v -> {
                if (index >= rows.size() - 1) {
                    return;
                }
                Row next = rows.get(index + 1);
                rows.set(index + 1, rows.get(index));
                rows.set(index, next);
                refresh.run();
                if (onChanged != null) {
                    onChanged.run();
                }
            });
            line.addView(down);

            container.addView(line);
        }
    }

    private static String nameOf(List<? extends IdAndName> all, String id) {
        for (IdAndName item : all) {
            if (item != null && id.equals(item.getId())) {
                return item.getName();
            }
        }
        return id;
    }

    private static Button smallButton(Context context, String text) {
        Button b = new Button(context);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(13);
        b.setGravity(Gravity.CENTER);
        b.setPadding(0, 0, 0, 0);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(context, 34), dp(context, 30));
        lp.setMarginStart(dp(context, 5));
        b.setLayoutParams(lp);
        return b;
    }

    private static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}
