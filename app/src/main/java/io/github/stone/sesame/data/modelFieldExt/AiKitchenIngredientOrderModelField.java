package io.github.stone.sesame.data.modelFieldExt;

import android.content.Context;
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

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import io.github.stone.sesame.R;
import io.github.stone.sesame.data.ModelField;
import io.github.stone.sesame.util.FileUtil;

/**
 * 小鸡大厨赠送食材的优先级控件：勾选 + ↑↓ 排序，保存为有序食材 ID 列表。
 *
 * 食材清单来自「最近一次执行庄园时缓存下来的厨房食材」（含 0 份的），
 * 缓存为空时用内置 8 种兜底；换赛季后跑一次庄园缓存会自动更新，不用改代码。
 */
public class AiKitchenIngredientOrderModelField extends ModelField<List<String>> {

    /** 江南风味季内置兜底（ID 与支付宝接口一致）。 */
    private static final String[][] BUILTIN = {
            {"JiangNanFengWeiJilianou", "莲藕"},
            {"JiangNanFengWeiJinuomi", "糯米"},
            {"JiangNanFengWeiJisun", "笋"},
            {"JiangNanFengWeiJixianggu", "香菇"},
            {"JiangNanFengWeiJixiaren", "河虾仁"},
            {"JiangNanFengWeiJiniangaopian", "年糕片"},
            {"JiangNanFengWeiJiwuhuarouding", "五花肉丁"},
            {"JiangNanFengWeiJidoufu", "豆腐"}
    };

    public AiKitchenIngredientOrderModelField(String code, String name, List<String> value) {
        super(code, name, value);
    }

    @Override
    public String getType() {
        // 走配置页现有的「选择页」通道，保存与其他选择型设置完全一致
        return "SELECT";
    }

    /** 供配置页选择列表使用：食材 id + 名称（附带当前库存数量）。 */
    @Override
    public Object getExpandValue() {
        List<java.util.Map<String, Object>> list = new ArrayList<>();
        for (Row row : loadIngredients()) {
            java.util.Map<String, Object> m = new java.util.LinkedHashMap<>();
            m.put("id", row.id);
            m.put("name", row.name + (row.count > 0 ? "（" + row.count + "）" : "（无）"));
            list.add(m);
        }
        return list;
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
        final int count;
        boolean checked;

        Row(String id, String name, int count, boolean checked) {
            this.id = id;
            this.name = name;
            this.count = count;
            this.checked = checked;
        }
    }

    private void showDialog(Context context) {
        List<Row> all = loadIngredients();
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
        List<Row> rows = new ArrayList<>();
        for (String id : ordered) {
            Row hit = null;
            for (Row r : all) {
                if (r.id.equals(id)) {
                    hit = r;
                    break;
                }
            }
            if (hit != null) {
                rows.add(new Row(hit.id, hit.name, hit.count, true));
            } else {
                rows.add(new Row(id, id, 0, true));
            }
        }
        for (Row r : all) {
            if (!checkedSet.contains(r.id)) {
                rows.add(new Row(r.id, r.name, r.count, false));
            }
        }

        LinearLayout container = new LinearLayout(context);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(dp(context, 20), dp(context, 12), dp(context, 20), dp(context, 12));
        ScrollView scroll = new ScrollView(context);
        scroll.addView(container);

        final Runnable[] refresh = new Runnable[1];
        refresh[0] = () -> fillRows(context, container, rows, refresh[0]);
        refresh[0].run();

        AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle(getName())
                .setView(scroll)
                .setPositiveButton(R.string.ok, (d, w) -> {
                    List<String> result = new ArrayList<>();
                    for (Row r : rows) {
                        if (r.checked) {
                            result.add(r.id);
                        }
                    }
                    setValue(result);
                })
                .setNegativeButton(R.string.cancel, null)
                .create();
        dialog.show();
    }

    private void fillRows(Context context, LinearLayout container, List<Row> rows, Runnable refresh) {
        container.removeAllViews();
        TextView hint = new TextView(context);
        hint.setText("勾选=优先使用；↑ ↓ 调整先后（越靠上越先送）。数量为上次执行时的库存，仅供参考");
        hint.setTextSize(12);
        hint.setPadding(0, 0, 0, dp(context, 10));
        container.addView(hint);
        if (rows.isEmpty()) {
            TextView empty = new TextView(context);
            empty.setText("暂无食材数据，请先运行一次庄园");
            empty.setPadding(0, dp(context, 20), 0, dp(context, 20));
            container.addView(empty);
            return;
        }
        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            LinearLayout line = new LinearLayout(context);
            line.setOrientation(LinearLayout.HORIZONTAL);
            line.setGravity(Gravity.CENTER_VERTICAL);
            line.setPadding(0, dp(context, 8), 0, dp(context, 8));

            CheckBox check = new CheckBox(context);
            check.setChecked(row.checked);
            check.setMinWidth(0);
            check.setMinimumWidth(0);
            check.setOnCheckedChangeListener((b, v) -> {
                row.checked = v;
                refresh.run();
            });
            line.addView(check);

            TextView name = new TextView(context);
            name.setText(row.name);
            name.setTextSize(14);
            name.setSingleLine(true);
            name.setPadding(dp(context, 6), 0, dp(context, 6), 0);
            name.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            line.addView(name);

            TextView count = new TextView(context);
            count.setText(row.count > 0 ? ("x" + row.count) : "无");
            count.setTextSize(12);
            count.setAlpha(0.6f);
            count.setPadding(dp(context, 4), 0, dp(context, 4), 0);
            line.addView(count);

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
            });
            line.addView(down);

            container.addView(line);
        }
    }

    /** 读「最近一次执行缓存」的食材；为空时用内置 8 种兜底。 */
    private static List<Row> loadIngredients() {
        List<Row> rows = new ArrayList<>();
        try {
            File file = FileUtil.getAiKitchenIngredientsFile();
            if (file != null && file.exists()) {
                JSONArray arr = new JSONArray(FileUtil.readFromFile(file));
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.optJSONObject(i);
                    if (o == null) {
                        continue;
                    }
                    String id = o.optString("id");
                    String name = o.optString("name");
                    if (id == null || id.isEmpty()) {
                        continue;
                    }
                    rows.add(new Row(id, name, o.optInt("count"), false));
                }
            }
        } catch (Throwable ignored) {
        }
        if (rows.isEmpty()) {
            for (String[] it : BUILTIN) {
                rows.add(new Row(it[0], it[1], 0, false));
            }
        }
        return rows;
    }

    private static Button smallButton(Context context, String text) {
        Button b = new Button(context);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(16);
        b.setGravity(Gravity.CENTER);
        b.setPadding(0, 0, 0, 0);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(context, 40), dp(context, 40));
        lp.setMarginStart(dp(context, 8));
        b.setLayoutParams(lp);
        return b;
    }

    private static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}
