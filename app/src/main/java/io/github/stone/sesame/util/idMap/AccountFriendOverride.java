package io.github.stone.sesame.util.idMap;

import java.util.LinkedHashMap;
import java.util.Map;

import io.github.stone.sesame.entity.UserEntity;

/**
 * 好友并集开关/作用域（自 ST 20572 移植，GR 适配版）。
 * - enable(): 使用全部账号并集
 * - enableForAccount(uid): 只使用该账号好友
 * - disable(): 恢复默认（当前账号）
 */
public final class AccountFriendOverride {

    private static volatile boolean active;
    private static volatile Map<String, UserEntity> merged;
    private static String editingAccount;
    /** 当前设置作用域的页面；旧页面销毁时不能清掉新页面的作用域。 */
    private static Object scopeOwner;

    private AccountFriendOverride() {
    }

    public static void enable() {
        merged = AccountFriendMerge.loadMergedMap();
        active = true;
    }

    public static void enableForAccount(String uid) {
        merged = AccountFriendMerge.loadAccountMap(uid);
        editingAccount = uid;
        active = true;
    }

    public static void enableForAccountCurrent() {
        enableForAccount(editingAccount);
    }

    public static void disable() {
        active = false;
        merged = null;
        editingAccount = null;
        scopeOwner = null;
    }

    /** 由配置页在 onCreate/onResume 调用，作用域归当前页面所有。 */
    public static synchronized void activateForOwner(Object owner, boolean global, String uid) {
        setEditingAccount(uid);
        if (global) {
            enable();
        } else {
            enableForAccount(uid);
        }
        scopeOwner = owner;
    }

    /** 只有仍持有作用域的页面销毁时才清理，避免页面栈切换时旧页面清掉新页面。 */
    public static synchronized void clearIfOwner(Object owner) {
        if (scopeOwner == owner) {
            disable();
        }
    }

    public static void setScope(boolean global) {
        if (global) {
            enable();
        } else {
            enableForAccount(editingAccount);
        }
    }

    public static void setEditingAccount(String uid) {
        editingAccount = uid;
    }

    public static boolean isActive() {
        return active;
    }

    public static Map<String, UserEntity> getMergedMap() {
        Map<String, UserEntity> current = merged;
        if (current == null) {
            current = new LinkedHashMap<>();
        }
        return current;
    }

    public static int getCount() {
        Map<String, UserEntity> current = merged;
        return current == null ? 0 : current.size();
    }

    public static void noopDisable() {
        // 兼容占位
    }
}
