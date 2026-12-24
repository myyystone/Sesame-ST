package io.github.stone.sesame.ui.nativeui;

import android.app.Activity;
import android.content.Intent;
import android.graphics.PorterDuff;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import io.github.stone.sesame.R;
import io.github.stone.sesame.ui.NativeShellActivity;

/**
 * 底部导航常驻：给「代码建根布局」的二级页复用（关于 / 好友统计 / 账号概况）。
 * 与主 Shell、日志详情页使用同一套 st_view_nav 控件，行为一致：
 * 点当前页签 = 返回，点其它页签 = 打开主 Shell 对应页并结束当前页。
 */
public final class BottomNav {

    private static final int[] IDS = {
            R.id.st_nav_home, R.id.st_nav_log, R.id.st_nav_config,
            R.id.st_nav_dd, R.id.st_nav_settings};
    private static final int[] ICONS = {
            R.id.st_nav_home_icon, R.id.st_nav_log_icon, R.id.st_nav_config_icon,
            R.id.st_nav_dd_icon, R.id.st_nav_settings_icon};
    private static final int[] TEXTS = {
            R.id.st_nav_home_text, R.id.st_nav_log_text, R.id.st_nav_config_text,
            R.id.st_nav_dd_text, R.id.st_nav_settings_text};

    private BottomNav() {
    }

    /**
     * 把底部导航挂到 root 末尾，并高亮第 selected 个页签。
     * 调用前请把页内容容器的高度改成 0dp + weight=1，否则会把内容挤出屏幕。
     */
    public static void attach(final Activity activity, LinearLayout root, final int selected) {
        if (activity == null || root == null) {
            return;
        }
        final View nav = activity.getLayoutInflater().inflate(R.layout.st_view_nav, root, false);
        root.addView(nav);
        for (int i = 0; i < IDS.length; i++) {
            final int page = i;
            View item = nav.findViewById(IDS[i]);
            if (item == null) {
                continue;
            }
            item.setOnClickListener(v -> {
                if (page == selected) {
                    activity.finish();
                    return;
                }
                Intent intent = new Intent(activity, NativeShellActivity.class);
                intent.putExtra("page", page);
                intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP
                        | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                activity.startActivity(intent);
                activity.finish();
            });
        }
        if (selected >= 0 && selected < IDS.length) {
            int color = ContextCompat.getColor(activity, R.color.st_nav_selected);
            ImageView icon = nav.findViewById(ICONS[selected]);
            if (icon != null) {
                icon.setColorFilter(color, PorterDuff.Mode.SRC_IN);
            }
            TextView label = nav.findViewById(TEXTS[selected]);
            if (label != null) {
                label.setTextColor(color);
            }
        }
    }
}
