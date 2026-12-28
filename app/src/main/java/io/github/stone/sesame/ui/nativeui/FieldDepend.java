package io.github.stone.sesame.ui.nativeui;

import java.util.HashMap;
import java.util.Map;

import io.github.stone.sesame.data.ModelField;

/**
 * 字段「值依赖」显隐（v21194）。
 * parentCode 只能表达「父开关是不是 true」，表达不了「某个单选选了哪一项才显示」。
 * 这里补一张规则表：字段 -> (依赖字段, 期望值)，渲染时只要依赖字段的值不等于期望值就隐藏。
 * 只影响显示，不清用户已保存的值。
 */
public final class FieldDepend {

    /** 按字段 code 找字段（设置页与账号配置页的字段池不同，各自传各自的） */
    public interface Lookup {
        ModelField<?> get(String code);
    }

    /** key = 字段 code -> {依赖字段 code, 期望值} */
    private static final Map<String, String[]> RULES = new HashMap<>();

    static {
        // 农场「支付宝种子」：只有种子来源选「支付宝种子」时才显示
        rule("orchardAutoPlantSeedList", "orchardAutoPlantSeedSource", "1");
    }

    private FieldDepend() {
    }

    private static void rule(String code, String dependCode, String expectValue) {
        RULES.put(code, new String[]{dependCode, expectValue});
    }

    /** 该字段是否因为「值依赖」不满足而应隐藏 */
    public static boolean hiddenByValue(String code, Lookup lookup) {
        String[] rule = RULES.get(code);
        if (rule == null || lookup == null) {
            return false;
        }
        ModelField<?> depend = lookup.get(rule[0]);
        if (depend == null) {
            return false;
        }
        Object value = depend.getValue();
        return !rule[1].equals(value == null ? "" : String.valueOf(value));
    }
}
