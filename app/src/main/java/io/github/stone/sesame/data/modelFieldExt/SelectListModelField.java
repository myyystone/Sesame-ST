package io.github.stone.sesame.data.modelFieldExt;

import java.util.List;

import io.github.stone.sesame.data.ModelField;
import io.github.stone.sesame.entity.WalkPathThemeMapList;

/**
 * 有序多选列表（List&lt;String&gt; 保序，勾选顺序即执行顺序）。
 * 配置页走「已设置：N ›」进入勾选页（NativeModelConfigActivity.openSelect 对 List 值自动启用勾选顺序 + ↑↓ 排序）。
 * 候选取自 WalkPathThemeMapList（路线主题，随每日同步更新）。
 */
public class SelectListModelField extends ModelField<List<String>> {

    public SelectListModelField(String code, String name, List<String> value) {
        super(code, name, value);
    }

    public SelectListModelField(String code, String name, List<String> value, String description) {
        super(code, name, value, description);
    }

    @Override
    public String getType() {
        return "SELECT";
    }

    @Override
    public Object getExpandValue() {
        return WalkPathThemeMapList.getList();
    }
}
