package io.github.stone.sesame.data;

import android.content.Context;

import io.github.stone.sesame.ui.nativeui.AboutContent;
import io.github.stone.sesame.util.PermissionUtil;

/**
 * 首次启动「使用前请阅读」同意状态（v21162）。
 * 存 settings.json 的 termsAcceptedDate（需要「所有文件访问权限」才能读写）。
 */
public final class TermsConsent {

    private TermsConsent() {
    }

    private static final String KEY = "termsAcceptedDate";

    /** 当前免责声明日期是否已同意 */
    public static boolean isAccepted(Context context) {
        try {
            if (!PermissionUtil.checkFilePermissions(context)) {
                return false;
            }
            SettingsStore.load();
            return AboutContent.TERMS_DATE.equals(SettingsStore.get(KEY));
        } catch (Throwable t) {
            return false;
        }
    }

    /** 记录已同意当前日期版本；成功返回 true */
    public static boolean markAccepted() {
        try {
            SettingsStore.load();
            SettingsStore.put(KEY, AboutContent.TERMS_DATE);
            return AboutContent.TERMS_DATE.equals(SettingsStore.get(KEY));
        } catch (Throwable t) {
            return false;
        }
    }
}
