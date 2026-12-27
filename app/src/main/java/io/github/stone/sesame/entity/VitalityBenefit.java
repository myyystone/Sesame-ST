package io.github.stone.sesame.entity;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import io.github.stone.sesame.util.IconRegistry;
import io.github.stone.sesame.util.idMap.VitalityBenefitIdMap;

public class VitalityBenefit extends IdAndName {

    public VitalityBenefit(String i, String n) {
        id = i;
        name = n;
    }

    public static List<VitalityBenefit> getList() {
        List<VitalityBenefit> list = new ArrayList<>();
        Set<Map.Entry<String, String>> idSet = VitalityBenefitIdMap.getMap().entrySet();
        for (Map.Entry<String, String> entry: idSet) {
            VitalityBenefit item = new VitalityBenefit(entry.getKey(), entry.getValue());
            item.icon = IconRegistry.get(IconRegistry.SCOPE_VITALITY_BENEFIT, entry.getKey());
            list.add(item);
        }
        return list;
    }

    /** 所有账号商品清单的并集（活力值丨秒杀列表的候选，全局配置页也能看到全部账号的商品）。 */
    public static List<VitalityBenefit> getUnionList() {
        List<VitalityBenefit> list = new ArrayList<>();
        for (Map.Entry<String, String> entry : VitalityBenefitIdMap.getUnionMap().entrySet()) {
            VitalityBenefit item = new VitalityBenefit(entry.getKey(), entry.getValue());
            item.icon = IconRegistry.get(IconRegistry.SCOPE_VITALITY_BENEFIT, entry.getKey());
            list.add(item);
        }
        return list;
    }
}
