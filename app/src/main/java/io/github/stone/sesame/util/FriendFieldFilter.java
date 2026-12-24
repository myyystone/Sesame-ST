package io.github.stone.sesame.util;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import io.github.stone.sesame.entity.UserEntity;
import io.github.stone.sesame.util.idMap.AccountFriendMerge;
import io.github.stone.sesame.util.idMap.UserIdMap;

/**
 * 好友类字段的账号有效集合过滤。
 *
 * <p>全局配置的候选列表是所有账号并集；单账号配置/任务执行只应处理当前账号真正有的好友。
 * 这里维护字段代码白名单，避免对所有选择型字段一刀切。</p>
 */
public final class FriendFieldFilter {

    private static final Set<String> FRIEND_FIELDS = new HashSet<>(Arrays.asList(
            "collectToFriendList",
            "giftToFriendList",
            "giftAiKitchenIngredientFriendList",
            "feedFriendAnimalList",
            "hireAnimalList",
            "sendFriendList",
            "notifyFriendList",
            "notInviteList",
            "visitFriendList",
            "dontCollectList",
            "wateredFriendList",
            "waterFriendList",
            "helpFriendCollectList",
            "whoYouWantToGiveTo",
            "giveEnergyRainList",
            "cleanOceanList",
            "assistFriendList",
            "clubTradeMemberList",
            "openShopList",
            "pasteTicketList",
            "throwManureList",
            "sendBackShopWhiteList",
            "sendBackShopBlackList",
            "inviteOpenShopList",
            "inviteRegisterList",
            "whiteList",
            "singleDeletedList"
    ));

    /** 任务线程内当前账号的有效好友 ID；为空集合表示该账号没有好友。 */
    private static final ThreadLocal<Set<String>> TASK_FRIEND_IDS = new ThreadLocal<>();
    /** 嵌套 beginTask 的深度，sync 任务可能在同线程内再启动。 */
    private static final ThreadLocal<Integer> TASK_DEPTH = new ThreadLocal<>();
    /** ConfigV2.save 序列化时临时关闭读取过滤，避免把过滤后的值写回磁盘。 */
    private static final ThreadLocal<Integer> SAVE_SUPPRESS = new ThreadLocal<>();

    private FriendFieldFilter() {
    }

    public static boolean isFriendField(String fieldCode) {
        return fieldCode != null && FRIEND_FIELDS.contains(fieldCode);
    }

    /**
     * 进入任务执行线程。任务读好友字段时返回与当前账号好友的交集。
     * 孩子任务/同步子任务也应成对调用。
     */
    public static void beginTask() {
        Integer depth = TASK_DEPTH.get();
        if (depth != null && depth > 0) {
            TASK_DEPTH.set(depth + 1);
            return;
        }
        TASK_DEPTH.set(1);
        String uid = UserIdMap.getCurrentUid();
        Set<String> ids = new LinkedHashSet<>();
        if (uid != null) {
            ids.addAll(AccountFriendMerge.loadAccountMap(uid).keySet());
            if (ids.isEmpty()) {
                // friend.json 尚未落盘时退回当前进程的好友缓存
                try {
                    ids.addAll(UserIdMap.getUserMap().keySet());
                } catch (Throwable ignored) {
                }
            }
        }
        TASK_FRIEND_IDS.set(ids);
    }

    public static void endTask() {
        Integer depth = TASK_DEPTH.get();
        if (depth == null) {
            return;
        }
        if (depth <= 1) {
            TASK_DEPTH.remove();
            TASK_FRIEND_IDS.remove();
        } else {
            TASK_DEPTH.set(depth - 1);
        }
    }

    private static boolean isTaskFilterActive() {
        Integer suppressed = SAVE_SUPPRESS.get();
        return TASK_FRIEND_IDS.get() != null && (suppressed == null || suppressed == 0);
    }

    /**
     * 序列化/保存配置时临时关闭过滤；返回的 token 必须传回 restoreSuppress。
     */
    public static int suppressDuringSave() {
        Integer current = SAVE_SUPPRESS.get();
        int depth = current == null ? 0 : current;
        SAVE_SUPPRESS.set(depth + 1);
        return depth;
    }

    public static void restoreSuppress(int previousDepth) {
        if (previousDepth <= 0) {
            SAVE_SUPPRESS.remove();
        } else {
            SAVE_SUPPRESS.set(previousDepth);
        }
    }

    public static Set<String> filterSet(String fieldCode, Set<String> value) {
        if (!isFriendField(fieldCode) || !isTaskFilterActive() || value == null) {
            return value;
        }
        Set<String> valid = TASK_FRIEND_IDS.get();
        Set<String> filtered = new LinkedHashSet<>();
        for (String id : value) {
            if (valid.contains(id)) {
                filtered.add(id);
            }
        }
        return filtered;
    }

    public static Map<String, Integer> filterMap(String fieldCode, Map<String, Integer> value) {
        if (!isFriendField(fieldCode) || !isTaskFilterActive() || value == null) {
            return value;
        }
        Set<String> valid = TASK_FRIEND_IDS.get();
        Map<String, Integer> filtered = new LinkedHashMap<>();
        for (Map.Entry<String, Integer> entry : value.entrySet()) {
            if (valid.contains(entry.getKey())) {
                filtered.put(entry.getKey(), entry.getValue());
            }
        }
        return filtered;
    }

    public static List<String> filterList(String fieldCode, List<String> value) {
        if (!isFriendField(fieldCode) || !isTaskFilterActive() || value == null) {
            return value;
        }
        Set<String> valid = TASK_FRIEND_IDS.get();
        List<String> filtered = new ArrayList<>();
        for (String id : value) {
            if (valid.contains(id)) {
                filtered.add(id);
            }
        }
        return filtered;
    }

    /** 当前账号有效好友 ID；UI 的账号页计数用。 */
    public static Set<String> friendIdsForAccount(String uid) {
        if (uid == null || uid.isEmpty()) {
            return Collections.emptySet();
        }
        Set<String> ids = new LinkedHashSet<>(AccountFriendMerge.loadAccountMap(uid).keySet());
        if (ids.isEmpty() && uid.equals(UserIdMap.getCurrentUid())) {
            try {
                ids.addAll(UserIdMap.getUserMap().keySet());
            } catch (Throwable ignored) {
            }
        }
        return ids;
    }

    /** 只计算配置值里属于该账号实际好友的数量；不修改配置值。 */
    public static int countEffective(Object value, Set<String> validIds) {
        if (value == null || validIds == null || validIds.isEmpty()) {
            return 0;
        }
        int count = 0;
        if (value instanceof Map) {
            for (Object key : ((Map<?, ?>) value).keySet()) {
                if (key != null && validIds.contains(String.valueOf(key))) {
                    count++;
                }
            }
        } else if (value instanceof Iterable) {
            for (Object item : (Iterable<?>) value) {
                if (item != null && validIds.contains(String.valueOf(item))) {
                    count++;
                }
            }
        } else if (value instanceof String) {
            String one = ((String) value).trim();
            if (!one.isEmpty() && validIds.contains(one)) {
                count++;
            }
        }
        return count;
    }
}
