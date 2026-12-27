package io.github.stone.sesame.entity;

import java.util.ArrayList;
import java.util.List;

/**
 * 芭芭农场「支付宝种子列表」选项（自动种果树种子来源=支付宝时使用）。
 * <p>id=seedCode，name=种子名；列表顺序即种植优先级。来源：Love 1.6.9
 * 真机 {@code com.alipay.antfarm.orchardSeedList} 回包里的 seedList/unlimitSeedList。</p>
 */
public class AlipayOrchardSeed extends IdAndName {

    private static List<AlipayOrchardSeed> list;

    public AlipayOrchardSeed(String i, String n) {
        id = i;
        name = n;
    }

    public static List<AlipayOrchardSeed> getList() {
        if (list == null) {
            list = new ArrayList<>();
            list.add(new AlipayOrchardSeed("glpg", "苹果"));
            list.add(new AlipayOrchardSeed("xjxl", "梨子"));
            list.add(new AlipayOrchardSeed("hnm", "柠檬"));
            list.add(new AlipayOrchardSeed("ynym", "芒果"));
            list.add(new AlipayOrchardSeed("SEED_149048_VALUE_10", "大蒜头"));
            list.add(new AlipayOrchardSeed("SEED_144030_VALUE_10", "洋葱"));
            list.add(new AlipayOrchardSeed("SEED_149090_VALUE_10", "柑橘"));
            list.add(new AlipayOrchardSeed("SEED_149092_VALUE_10", "猕猴桃"));
            list.add(new AlipayOrchardSeed("SEED_161034_VALUE_10", "橙"));
        }
        return list;
    }
}
