package io.github.stone.sesame.dingtalk;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 钉钉群类字段的“本账号群”有效集合过滤（对应支付宝侧 FriendFieldFilter 的思路）。
 *
 * <p>免打扰/批量退群的「选择群」在全局配置里可能按群筛选的并集保存了多个账号的群；
 * 单账号跟随全局时，只应显示/处理该账号真正在的群。这里维护字段白名单，
 * 只对这两个字段做过滤，避免影响其它列表。</p>
 */
public final class DdGroupFieldFilter {

    private static final Set<String> GROUP_FIELDS = new HashSet<>(Arrays.asList(
            DdConfigV2.F_MUTE_GROUPS,
            DdConfigV2.F_QUIT_GROUPS
    ));

    private DdGroupFieldFilter() {
    }

    public static boolean isGroupField(String fieldCode) {
        return fieldCode != null && GROUP_FIELDS.contains(fieldCode);
    }

    /**
     * 过滤出属于 validCids 的 cid。非群类字段、value 为空或 validCids 为空时原样返回
     * （群快照还没拿到时不误裁，交给执行端再校验）。
     */
    public static List<String> filterList(String fieldCode, List<String> value, Set<String> validCids) {
        if (!isGroupField(fieldCode) || value == null || validCids == null || validCids.isEmpty()) {
            return value;
        }
        List<String> filtered = new ArrayList<>();
        for (String cid : value) {
            if (cid != null && validCids.contains(cid)) {
                filtered.add(cid);
            }
        }
        return filtered;
    }

    /** 只计算配置值里属于该账号实际群的条数；不修改配置值。 */
    public static int countEffective(String fieldCode, List<String> value, Set<String> validCids) {
        if (value == null) {
            return 0;
        }
        if (!isGroupField(fieldCode) || validCids == null || validCids.isEmpty()) {
            return value.size();
        }
        int count = 0;
        for (String cid : value) {
            if (cid != null && validCids.contains(cid)) {
                count++;
            }
        }
        return count;
    }

    /** 便利：取集合形式的交集（保持原顺序）。 */
    public static Set<String> intersect(String fieldCode, List<String> value, Set<String> validCids) {
        Set<String> out = new LinkedHashSet<>();
        if (value == null) {
            return out;
        }
        if (!isGroupField(fieldCode) || validCids == null || validCids.isEmpty()) {
            for (String cid : value) {
                if (cid != null) {
                    out.add(cid);
                }
            }
            return out;
        }
        for (String cid : value) {
            if (cid != null && validCids.contains(cid)) {
                out.add(cid);
            }
        }
        return out;
    }
}
