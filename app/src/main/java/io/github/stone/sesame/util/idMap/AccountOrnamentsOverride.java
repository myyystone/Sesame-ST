package io.github.stone.sesame.util.idMap;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 庄园套装列表作用域：
 * - 全局配置页：显示所有账号的交集（交集为空时显示拥有账号数最多的前 3 套）
 * - 单账号配置页：只显示该账号自己的套装
 * 仅影响配置页的选项来源，不影响执行逻辑（执行端本来就只挑自己有且被勾选的套装）。
 */
public final class AccountOrnamentsOverride {

    /** 交集为空时退回的套装数量。 */
    private static final int TOP_WHEN_EMPTY = 3;

    private static volatile boolean active;
    private static volatile Map<String, String> merged;
    private static String editingAccount;

    private AccountOrnamentsOverride() {
    }

    /** 全局配置：所有账号交集（空则前 3）。 */
    public static void enable() {
        merged = AccountOrnamentsMerge.loadIntersectionOrTop(TOP_WHEN_EMPTY);
        active = true;
    }

    /** 单账号配置：只用该账号自己的套装。 */
    public static void enableForAccount(String uid) {
        editingAccount = uid;
        merged = AccountOrnamentsMerge.loadAccountMap(uid);
        active = true;
    }

    public static void disable() {
        active = false;
        merged = null;
        editingAccount = null;
    }

    public static void setEditingAccount(String uid) {
        editingAccount = uid;
    }

    public static boolean isActive() {
        return active;
    }

    public static Map<String, String> getMap() {
        Map<String, String> current = merged;
        return current == null ? new LinkedHashMap<>() : current;
    }
}
