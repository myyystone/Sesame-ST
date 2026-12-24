package io.github.stone.sesame.data;

import org.json.JSONObject;

import java.io.File;
import java.util.Calendar;

import io.github.stone.sesame.util.FileUtil;
import io.github.stone.sesame.util.idMap.UserIdMap;

/**
 * 首页仪表盘 / 账号概况页基础资产快照。
 * 落在每个账号的 runtimeInfo.json 的 Dashboard::state 键下，数据归属只认 uid，显示昵称不参与数据归属。
 * 写入只在任务进程（当前登录账号）进行；页面侧只读。
 * 5 项数字跨天保留；1v1 只认本地当天。
 */
public final class DashboardState {
    public static final String KEY = "Dashboard::state";

    private static final Object LOCK = new Object();


    private DashboardState() {
    }

    // ==================== 任务侧写入（当前登录账号） ====================

    public static void putInt(String field, int value) {
        synchronized (LOCK) {
            try {
                JSONObject snap = editSnapshot();
                putValue(snap, field, value, System.currentTimeMillis());
                commit(snap);
            } catch (Throwable ignored) {
            }
        }
    }

    public static void putInts(String field1, int value1, String field2, int value2) {
        synchronized (LOCK) {
            try {
                JSONObject snap = editSnapshot();
                long now = System.currentTimeMillis();
                putValue(snap, field1, value1, now);
                putValue(snap, field2, value2, now);
                commit(snap);
            } catch (Throwable ignored) {
            }
        }
    }

    /** 一次写入多组 字段名/值（null 值跳过不覆盖，统一同一时间戳）；数值/字符串原样存 */
    public static void putFields(Object... keyValues) {
        if (keyValues == null || keyValues.length < 2) {
            return;
        }
        synchronized (LOCK) {
            try {
                JSONObject snap = editSnapshot();
                long now = System.currentTimeMillis();
                boolean changed = false;
                for (int i = 0; i + 1 < keyValues.length; i += 2) {
                    if (!(keyValues[i] instanceof String)) {
                        continue;
                    }
                    String field = (String) keyValues[i];
                    Object val = keyValues[i + 1];
                    if (field.isEmpty() || val == null) {
                        continue;
                    }
                    Object stored;
                    if (val instanceof Double || val instanceof Float) {
                        double d = ((Number) val).doubleValue();
                        if (Double.isNaN(d) || Double.isInfinite(d)) {
                            continue;
                        }
                        stored = d;
                    } else if (val instanceof Number) {
                        stored = ((Number) val).intValue();
                    } else {
                        stored = String.valueOf(val);
                    }
                    JSONObject item = new JSONObject();
                    item.put("v", stored);
                    item.put("at", now);
                    snap.put(field, item);
                    changed = true;
                }
                if (changed) {
                    commit(snap);
                }
            } catch (Throwable ignored) {
            }
        }
    }

    public static void putDuel(String status, String attackerName, int attackerWin, int attackerEnergy,
                               String defenderName, int defenderWin, int defenderEnergy) {
        synchronized (LOCK) {
            try {
                String myName = "";
                try {
                    myName = UserIdMap.getShowName(UserIdMap.getCurrentUid());
                } catch (Throwable ignored) {
                }
                boolean attackerIsMe = isSelfName(attackerName, myName);
                boolean defenderIsMe = isSelfName(defenderName, myName);
                if (!attackerIsMe && !defenderIsMe) {
                    attackerIsMe = attackerWin >= defenderWin;
                }
                JSONObject duel = new JSONObject();
                duel.put("status", status == null ? "" : status);
                duel.put("attackerName", attackerName == null ? "" : attackerName);
                duel.put("attackerWin", attackerWin);
                duel.put("attackerEnergy", attackerEnergy);
                duel.put("defenderName", defenderName == null ? "" : defenderName);
                duel.put("defenderWin", defenderWin);
                duel.put("defenderEnergy", defenderEnergy);
                duel.put("mySide", attackerIsMe ? "attacker" : "defender");
                duel.put("at", System.currentTimeMillis());
                JSONObject snap = editSnapshot();
                snap.put("duel", duel);
                commit(snap);
            } catch (Throwable ignored) {
            }
        }
    }

    private static JSONObject editSnapshot() {
        JSONObject snap = null;
        try {
            snap = asObject(RuntimeInfo.getInstance().getObject(KEY));
        } catch (Throwable ignored) {
        }
        if (snap == null) {
            snap = new JSONObject();
        }
        return snap;
    }

    private static void commit(JSONObject snap) {
        RuntimeInfo.getInstance().put(KEY, snap);
    }

    private static void putValue(JSONObject snap, String field, int value, long at) {
        try {
            JSONObject item = new JSONObject();
            item.put("v", value);
            item.put("at", at);
            snap.put(field, item);
        } catch (Throwable ignored) {
        }
    }

    // ==================== 页面侧只读 ====================

    /** 读某账号快照；不主动创建 runtimeInfo.json，不走 RuntimeInfo 内存缓存 */
    public static JSONObject read(String uid) {
        if (uid == null || uid.isEmpty()) {
            return null;
        }
        JSONObject snap = null;
        try {
            File f = new File(FileUtil.getUserConfigDirectoryFile(uid), "runtimeInfo.json");
            if (f.exists()) {
                String text = FileUtil.readFromFile(f);
                if (text != null && !text.trim().isEmpty()) {
                    JSONObject root = new JSONObject(text);
                    JSONObject acc = root.optJSONObject(uid);
                    if (acc != null) {
                        snap = asObject(acc.opt(KEY));
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        if (snap == null) {
            snap = new JSONObject();
        }
        return snap;
    }

    private static JSONObject asObject(Object o) {
        if (o instanceof JSONObject) {
            return (JSONObject) o;
        }
        if (o instanceof String) {
            try {
                return new JSONObject((String) o);
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    public static int getInt(JSONObject snap, String field) {
        if (snap == null) {
            return -1;
        }
        try {
            JSONObject item = snap.optJSONObject(field);
            if (item != null && item.has("v")) {
                return item.optInt("v", -1);
            }
            Object o = snap.opt(field);
            if (o instanceof Number) {
                return ((Number) o).intValue();
            }
        } catch (Throwable ignored) {
        }
        return -1;
    }

    /** 取字符串型字段（缺失/空返回 null；不判断时效，可跨天保留字段用） */
    public static String getString(JSONObject snap, String field) {
        if (snap == null) {
            return null;
        }
        try {
            JSONObject item = snap.optJSONObject(field);
            if (item == null || !item.has("v")) {
                return null;
            }
            Object o = item.opt("v");
            if (o == null || o == JSONObject.NULL) {
                return null;
            }
            String s;
            if (o instanceof Double || o instanceof Float) {
                double d = ((Number) o).doubleValue();
                if (!Double.isNaN(d) && !Double.isInfinite(d) && d == Math.rint(d)) {
                    s = String.valueOf((long) d);
                } else {
                    s = String.valueOf(d);
                }
            } else {
                s = String.valueOf(o);
            }
            return s.isEmpty() ? null : s;
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** 取小数字段；缺失返回 def */
    public static double getDouble(JSONObject snap, String field, double def) {
        if (snap == null) {
            return def;
        }
        try {
            JSONObject item = snap.optJSONObject(field);
            if (item == null || !item.has("v")) {
                return def;
            }
            Object o = item.opt("v");
            if (o instanceof Number) {
                return ((Number) o).doubleValue();
            }
            if (o != null) {
                return Double.parseDouble(String.valueOf(o).trim());
            }
        } catch (Throwable ignored) {
        }
        return def;
    }

    /** 仅当字段记录时间是当天才返回整数，否则 -1（当日有效字段：今日步数等） */
    public static int getTodayInt(JSONObject snap, String field) {
        if (snap == null) {
            return -1;
        }
        try {
            JSONObject item = snap.optJSONObject(field);
            if (item == null || !item.has("v")) {
                return -1;
            }
            if (!isToday(item.optLong("at", 0L))) {
                return -1;
            }
            return item.optInt("v", -1);
        } catch (Throwable ignored) {
            return -1;
        }
    }

    public static boolean isToday(long at) {
        if (at <= 0L) {
            return false;
        }
        Calendar a = Calendar.getInstance();
        a.setTimeInMillis(at);
        Calendar b = Calendar.getInstance();
        return a.get(Calendar.YEAR) == b.get(Calendar.YEAR)
                && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR);
    }

    /** 1v1 显示文本：只认本地当天；空对手显示状态中文；过期/缺失返回 null */
    public static String renderDuel(JSONObject d) {
        if (d == null || !isToday(d.optLong("at", 0L))) {
            return null;
        }
        String status = d.optString("status", "");
        String aName = d.optString("attackerName", "");
        String dName = d.optString("defenderName", "");
        if (aName.trim().isEmpty() && dName.trim().isEmpty()) {
            String text = battleStatusText(status);
            return text.isEmpty() ? null : text;
        }
        boolean attackerIsMe = !"defender".equals(d.optString("mySide", "attacker"));
        String rivalName = attackerIsMe ? dName : aName;
        int myWin = attackerIsMe ? d.optInt("attackerWin", 0) : d.optInt("defenderWin", 0);
        int myEnergy = attackerIsMe ? d.optInt("attackerEnergy", 0) : d.optInt("defenderEnergy", 0);
        int rivalWin = attackerIsMe ? d.optInt("defenderWin", 0) : d.optInt("attackerWin", 0);
        int rivalEnergy = attackerIsMe ? d.optInt("defenderEnergy", 0) : d.optInt("attackerEnergy", 0);
        return "我" + myWin + "胜(" + myEnergy + "g)VS" + rivalName + rivalWin + "胜(" + rivalEnergy + "g)";
    }

    private static String battleStatusText(String s) {
        if (s == null) {
            return "";
        }
        switch (s.trim()) {
            case "FIGHTING":
            case "IN_PROGRESS":
            case "ONGOING":
            case "PROGRESSING":
                return "进行中";
            case "SETTLE":
            case "SETTLING":
            case "SETTLEMENT":
                return "结算中";
            case "FINISH":
            case "FINISHED":
            case "END":
            case "ENDED":
                return "已结束";
            case "WIN":
                return "胜利";
            case "LOSE":
            case "LOST":
                return "失利";
            case "DRAW":
                return "平局";
            case "MATCHING":
            case "MATCH":
                return "匹配中";
            case "WAIT":
            case "WAITING":
                return "待开始";
            default:
                return s.trim();
        }
    }

    private static boolean isSelfName(String name, String myName) {
        if (name == null || name.trim().isEmpty()) {
            return false;
        }
        String a = name.replaceAll("[(（].*?[)）]", "").trim();
        if (myName != null && !myName.trim().isEmpty()) {
            String b = myName.replaceAll("[(（].*?[)）]", "").trim();
            if (!a.isEmpty() && a.equals(b)) {
                return true;
            }
        }
        return a.contains("我");
    }

}
