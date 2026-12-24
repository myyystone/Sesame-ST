package io.github.stone.sesame.model.task.localTheme;

import org.json.JSONObject;

import java.io.File;

import io.github.stone.sesame.util.FileUtil;
import io.github.stone.sesame.util.Log;

/**
 * 本地主题逻辑（原 LocalThemeModel 的执行体，2026-12-07 并入 OtherTask）。
 *
 * <p>主题包 = {@code Sesame-ST/themes/&lt;主题名&gt;/theme.css}；
 * 开启写 {@code localTheme.json}，网页加载时注入该 CSS，关闭立即恢复默认（不删文件）。
 */
public final class LocalThemeRunner {

    private static final String TAG = "LocalTheme";
    private static final String FILE_NAME = "localTheme.json";

    private LocalThemeRunner() {
    }

    public static void runOnce(boolean enable, String themeName) {
        try {
            File f = new File(FileUtil.CONFIG_DIRECTORY_FILE, FILE_NAME);
            JSONObject jo = new JSONObject();
            if (!enable) {
                jo.put("active", false);
                FileUtil.write2File(jo.toString(), f);
                Log.sports("本地主题🎨已关闭，恢复默认样式");
                return;
            }
            String name = themeName == null ? "" : themeName.trim();
            if (name.isEmpty()) {
                jo.put("active", false);
                FileUtil.write2File(jo.toString(), f);
                Log.sports("本地主题🎨未填写主题目录名，已恢复默认样式");
                return;
            }
            File dir = new File(FileUtil.CONFIG_DIRECTORY_FILE, "themes/" + name);
            File css = new File(dir, "theme.css");
            if (!css.exists()) {
                jo.put("active", false);
                FileUtil.write2File(jo.toString(), f);
                Log.sports("本地主题🎨主题包不存在：" + css.getAbsolutePath());
                return;
            }
            jo.put("active", true);
            jo.put("name", name);
            jo.put("css", css.getAbsolutePath());
            FileUtil.write2File(jo.toString(), f);
            Log.sports("本地主题🎨已启用主题「" + name + "」");
        } catch (Throwable t) {
            Log.error(TAG, "本地主题执行异常:");
            Log.printStackTrace(TAG, t);
        }
    }
}
