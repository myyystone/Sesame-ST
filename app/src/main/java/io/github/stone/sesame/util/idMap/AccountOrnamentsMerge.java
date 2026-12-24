package io.github.stone.sesame.util.idMap;

import com.fasterxml.jackson.core.type.TypeReference;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import io.github.stone.sesame.data.AccountSwitchConfig;
import io.github.stone.sesame.util.FileUtil;
import io.github.stone.sesame.util.JsonUtil;

/**
 * 庄园套装（装扮焕新）多账号合并：读取每个账号自己的 farmOrnaments.json。
 * 全局配置使用：优先取所有账号的交集；交集为空时退回「拥有账号数最多的前 N 套」。
 * （执行端本来就只挑「自己有 + 在列表里」的套装，所以这里只影响选项显示。）
 */
public final class AccountOrnamentsMerge {

    private static final TypeReference<Map<String, String>> TYPE =
            new TypeReference<Map<String, String>>() {
            };

    private AccountOrnamentsMerge() {
    }

    /** 读单个账号的套装表（id → 名称）。 */
    public static Map<String, String> loadAccountMap(String uid) {
        Map<String, String> result = new LinkedHashMap<>();
        if (uid == null || uid.trim().isEmpty()) {
            return result;
        }
        try {
            String body = FileUtil.readFromFile(FileUtil.getFarmOrnamentsIdMapFile(uid.trim()));
            if (body == null || body.isEmpty()) {
                return result;
            }
            Map<String, String> map = JsonUtil.parseObject(body, TYPE);
            if (map != null) {
                for (Map.Entry<String, String> entry : map.entrySet()) {
                    if (entry.getKey() == null || entry.getKey().isEmpty()) {
                        continue;
                    }
                    result.put(entry.getKey(), entry.getValue() == null ? "" : entry.getValue());
                }
            }
        } catch (Throwable ignored) {
        }
        return result;
    }

    private static List<String> allAccountUids() {
        List<String> uids = new ArrayList<>();
        try {
            for (AccountSwitchConfig.Account account : AccountSwitchConfig.read().getAccountSwitchAccounts()) {
                if (account != null && account.getUid() != null && !account.getUid().isEmpty()) {
                    uids.add(account.getUid());
                }
            }
        } catch (Throwable ignored) {
        }
        return uids;
    }

    /**
     * 所有账号的交集；交集为空时取「拥有该套装的账号数」最多的前 topN 套（同数按名称排序）。
     * 没有套装记录的账号（file 为空）不参与计算，避免样本缺失把交集挤成空。
     */
    /** 单个账号的套装统计。 */
    public static final class AccountStat {
        public String uid;
        public String name;
        public int count;
    }

    /** 所有切换账号的套装数量（含没有数据的账号）。 */
    public static List<AccountStat> accountStats() {
        List<AccountStat> out = new ArrayList<>();
        try {
            for (AccountSwitchConfig.Account account : AccountSwitchConfig.read().getAccountSwitchAccounts()) {
                if (account == null || account.getUid() == null || account.getUid().isEmpty()) {
                    continue;
                }
                AccountStat st = new AccountStat();
                st.uid = account.getUid();
                String n = account.getNickName();
                st.name = (n == null || n.isEmpty()) ? account.getUid() : n;
                st.count = loadAccountMap(account.getUid()).size();
                out.add(st);
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    /** 按套装数从多到少排序。 */
    public static List<AccountStat> sortedByCount(List<AccountStat> stats) {
        List<AccountStat> list = new ArrayList<>(stats);
        list.sort((a, b) -> b.count - a.count);
        return list;
    }

    /**
     * 剔除离群账号：按套装数降序后，某账号数量小于「前一名」的 50% 视为离群。
     */
    public static List<AccountStat> excludeOutliers(List<AccountStat> sorted) {
        List<AccountStat> keep = new ArrayList<>();
        for (int i = 0; i < sorted.size(); i++) {
            AccountStat st = sorted.get(i);
            if (i > 0 && st.count * 2 < sorted.get(i - 1).count) {
                continue;
            }
            keep.add(st);
        }
        return keep;
    }

    private static Map<String, String> intersect(List<Map<String, String>> maps) {
        Map<String, String> result = new LinkedHashMap<>();
        if (maps.isEmpty()) {
            return result;
        }
        result.putAll(maps.get(0));
        for (int i = 1; i < maps.size(); i++) {
            result.keySet().retainAll(maps.get(i).keySet());
            if (result.isEmpty()) {
                break;
            }
        }
        return result;
    }

    private static List<Map<String, String>> mapsOf(List<AccountStat> stats) {
        List<Map<String, String>> maps = new ArrayList<>();
        for (AccountStat st : stats) {
            maps.add(loadAccountMap(st.uid));
        }
        return maps;
    }

    /** 所有账号的并集（用于保住历史已选、但不在两栏里的套装）。 */
    public static Map<String, String> loadUnion() {
        Map<String, String> result = new LinkedHashMap<>();
        for (AccountStat st : accountStats()) {
            for (Map.Entry<String, String> entry : loadAccountMap(st.uid).entrySet()) {
                if (!result.containsKey(entry.getKey())) {
                    result.put(entry.getKey(), entry.getValue());
                }
            }
        }
        return result;
    }

    /** 严格交集：所有账号都必须有；任一账号没有数据则交集为空。 */
    public static Map<String, String> loadStrictIntersection() {
        List<AccountStat> stats = accountStats();
        if (stats.isEmpty()) {
            return new LinkedHashMap<>();
        }
        Map<String, String> result = intersect(mapsOf(stats));
        io.github.stone.sesame.util.Log.i("套装严格交集: 参与账号 " + stats.size() + " 个，结果 " + result.size() + " 套");
        return result;
    }

    /** 剔除离群账号后的交集；为空时退回「拥有账号数最多的前 topN 套」。 */
    public static Map<String, String> loadRelaxedIntersection(int topN) {
        List<AccountStat> stats = accountStats();
        if (stats.isEmpty()) {
            return new LinkedHashMap<>();
        }
        List<AccountStat> sorted = sortedByCount(stats);
        List<AccountStat> keep = excludeOutliers(sorted);
        List<Map<String, String>> maps = mapsOf(keep);
        Map<String, String> result = intersect(maps);
        if (!result.isEmpty()) {
            io.github.stone.sesame.util.Log.i("套装排除后交集: 参与账号 " + keep.size() + "/" + sorted.size()
                    + " 个，结果 " + result.size() + " 套");
            return result;
        }
        // 交集为空：按出现账号数排序取前 topN
        Map<String, Integer> count = new HashMap<>();
        Map<String, String> names = new HashMap<>();
        for (Map<String, String> one : maps) {
            for (Map.Entry<String, String> entry : one.entrySet()) {
                Integer old = count.get(entry.getKey());
                count.put(entry.getKey(), old == null ? 1 : old + 1);
                if (!names.containsKey(entry.getKey())) {
                    names.put(entry.getKey(), entry.getValue());
                }
            }
        }
        List<String> keys = new ArrayList<>(count.keySet());
        keys.sort((a, b) -> {
            int ca = count.get(a) == null ? 0 : count.get(a);
            int cb = count.get(b) == null ? 0 : count.get(b);
            if (ca != cb) {
                return cb - ca;
            }
            String na = names.get(a) == null ? "" : names.get(a);
            String nb = names.get(b) == null ? "" : names.get(b);
            return na.compareTo(nb);
        });
        int limit = Math.min(Math.max(topN, 1), keys.size());
        for (int i = 0; i < limit; i++) {
            String key = keys.get(i);
            result.put(key, names.get(key) == null ? "" : names.get(key));
        }
        io.github.stone.sesame.util.Log.i("套装排除后交集为空，改用前 " + result.size() + " 套");
        return result;
    }

    public static Map<String, String> loadIntersectionOrTop(int topN) {
        List<Map<String, String>> maps = new ArrayList<>();
        int totalAccounts = 0;
        for (String uid : allAccountUids()) {
            totalAccounts++;
            Map<String, String> one = loadAccountMap(uid);
            if (!one.isEmpty()) {
                maps.add(one);
            }
        }
        Map<String, String> result = new LinkedHashMap<>();
        if (maps.isEmpty()) {
            io.github.stone.sesame.util.Log.i("套装交集: 无账号套装记录（参与 " + totalAccounts + " 个账号）");
            return result;
        }

        // 1) 交集
        Map<String, String> first = maps.get(0);
        for (Map.Entry<String, String> entry : first.entrySet()) {
            boolean inAll = true;
            for (int i = 1; i < maps.size(); i++) {
                if (!maps.get(i).containsKey(entry.getKey())) {
                    inAll = false;
                    break;
                }
            }
            if (inAll) {
                result.put(entry.getKey(), entry.getValue());
            }
        }
        if (!result.isEmpty()) {
            io.github.stone.sesame.util.Log.i("套装交集: 参与账号 " + maps.size() + "/" + totalAccounts
                    + " 个（空文件跳过 " + (totalAccounts - maps.size()) + " 个），交集 " + result.size() + " 套");
            return result;
        }

        // 2) 交集为空：按出现账号数排序取前 topN
        Map<String, Integer> count = new HashMap<>();
        Map<String, String> names = new HashMap<>();
        for (Map<String, String> one : maps) {
            for (Map.Entry<String, String> entry : one.entrySet()) {
                Integer old = count.get(entry.getKey());
                count.put(entry.getKey(), old == null ? 1 : old + 1);
                if (!names.containsKey(entry.getKey())) {
                    names.put(entry.getKey(), entry.getValue());
                }
            }
        }
        List<String> keys = new ArrayList<>(count.keySet());
        keys.sort((a, b) -> {
            int ca = count.get(a) == null ? 0 : count.get(a);
            int cb = count.get(b) == null ? 0 : count.get(b);
            if (ca != cb) {
                return cb - ca;
            }
            String na = names.get(a) == null ? "" : names.get(a);
            String nb = names.get(b) == null ? "" : names.get(b);
            return na.compareTo(nb);
        });
        int limit = Math.min(Math.max(topN, 1), keys.size());
        for (int i = 0; i < limit; i++) {
            String key = keys.get(i);
            result.put(key, names.get(key) == null ? "" : names.get(key));
        }
        io.github.stone.sesame.util.Log.i("套装交集: 交集为空（参与账号 " + maps.size() + "/" + totalAccounts
                + " 个），改用拥有账号数最多的前 " + result.size() + " 套");
        return result;
    }
}
