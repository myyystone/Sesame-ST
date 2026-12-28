package io.github.stone.sesame.util;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.github.stone.sesame.data.SettingsStore;

/**
 * v21168 P3：三项目（ST / GR / Love）GitHub 最新版本检测。
 *
 * <p>数据源与 GR 官方源码一致：releases 列表 API 取最高版本（含预发布，跳过草稿）；
 * API 不可达/限流时走 releases/latest 网页重定向抠 tag 兜底。UA 必须显式设置（GitHub 对缺失 UA 直接 403）。</p>
 *
 * <p>「有新版」口径：仅 ST 比较 tag 尾部水位号（v1.0.4-21164 → 21164 > 当前 versionCode）；
 * v21175 起 GR / Love 不再判断「有新版」，只展示 GitHub 最新版号，基线仅作展示用。</p>
 *
 * <p>结果缓存 config/update_check.json（内存 + 磁盘），自动检查每天一次（autoDate）。
 * 仅在 ST 应用进程使用；检测全程后台线程，失败只标记 error，不抛异常、不崩溃。</p>
 */
public final class UpdateChecker {

    public static final int ST = 0;
    public static final int GR = 1;
    public static final int LOVE = 2;
    /** v21194：新增芝麻粒-F（Daqinshihuang/Sesame-F）展示行 */
    public static final int F = 3;
    public static final int COUNT = 4;

    private static final String[] NAMES = {"芝麻粒-ST", "芝麻粒-GR", "LoveKey", "芝麻粒-F"};
    private static final String[] SHORT_NAMES = {"ST", "GR", "Love", "F"};
    private static final String[] REPOS = {
            "myyystone/Sesame-ST",
            "Dragon813/Sesame-GR",
            "Loveskyfullmoon/Sesame-Lovesky",
            "Daqinshihuang/Sesame-F"};
    /** GR / Love / F 的移植基线：每次上游功能移植后同步更新（格式：主体基线/参考到的版本） */
    private static final String[] BASELINES = {"", "2.0.0/2.1.5", "1.5.37/1.6.9", "3.8.12/3.9.1"};
    private static final String UA = "SesameST-Updater";
    private static final Pattern TAG_IN_URL = Pattern.compile("/releases/tag/([^/?#]+)");
    private static final Pattern BUILD_IN_TAG = Pattern.compile("-(\\d+)$");

    /** 单项目检测结果：latest 原始 tag；error=true 表示本次检测失败 */
    public static final class Result {
        public String latest = "";
        public boolean hasUpdate;
        public boolean error;
        public long time;
    }

    private static final Result[] cache = {new Result(), new Result(), new Result(), new Result()};
    private static String autoDate = "";
    private static boolean loaded;
    private static volatile boolean checking;

    private UpdateChecker() {
    }

    public static String projectName(int p) {
        return NAMES[p];
    }

    /** GR / Love 基线展示文本 */
    public static String baseline(int p) {
        return BASELINES[p];
    }

    /** 点击行打开发布页 */
    public static String releasesPage(int p) {
        return "https://github.com/" + REPOS[p] + "/releases";
    }

    public static boolean isChecking() {
        return checking;
    }

    public static synchronized Result getResult(int p) {
        ensureLoaded();
        return cache[p];
    }

    /** 设置首页关于入口摘要：仅 ST 有新版时返回「ST 有新版」，否则空串（v21175：GR/Love 不再提示有新版） */
    public static String updatesSummary() {
        ensureLoaded();
        Result r = cache[ST];
        if (r.hasUpdate && !r.error) {
            return SHORT_NAMES[ST] + " 有新版";
        }
        return "";
    }

    /** 后台检测三个项目；完成后保存缓存并回调（调用方负责切主线程） */
    public static synchronized void checkAll(final int currentBuild, final Runnable done) {
        if (checking) {
            return;
        }
        checking = true;
        ensureLoaded();
        new Thread(() -> {
            try {
                for (int p = 0; p < COUNT; p++) {
                    Result r;
                    try {
                        r = fetchOne(p, currentBuild);
                    } catch (Throwable t) {
                        r = new Result();
                        r.error = true;
                        r.time = System.currentTimeMillis();
                    }
                    synchronized (UpdateChecker.class) {
                        cache[p] = r;
                    }
                }
                autoDate = today();
                save();
            } finally {
                checking = false;
            }
            if (done != null) {
                done.run();
            }
        }, "update-check").start();
    }

    /** 自动检查：开关开启且当天未查过时静默检测一次（只写缓存，不打扰界面） */
    public static void autoCheckIfNeeded(int currentBuild) {
        try {
            if (SettingsStore.updateAutoCheck == null || !SettingsStore.updateAutoCheck.getValue()) {
                return;
            }
            ensureLoaded();
            if (today().equals(autoDate) || checking) {
                return;
            }
            checkAll(currentBuild, null);
        } catch (Throwable ignored) {
        }
    }

    private static String today() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
    }

    // ==================== 单项目检测 ====================

    private static Result fetchOne(int p, int currentBuild) {
        Result r = new Result();
        r.time = System.currentTimeMillis();
        String tag = fetchLatestTag(REPOS[p]);
        if (tag == null || tag.isEmpty()) {
            r.error = true;
            return r;
        }
        r.latest = tag;
        // v21175：仅 ST 判断「有新版」；GR / Love 只展示最新版号
        if (p == ST) {
            int latestBuild = extractBuild(tag);
            r.hasUpdate = latestBuild > 0 && currentBuild > 0 && latestBuild > currentBuild;
        } else {
            r.hasUpdate = false;
        }
        return r;
    }

    /** 列表 API 取最高版本 tag；失败走网页兜底；都失败返回 null */
    private static String fetchLatestTag(String repo) {
        try {
            String json = httpGet("https://api.github.com/repos/" + repo + "/releases?per_page=20");
            if (json != null) {
                JSONArray releases = new JSONArray(json);
                String newest = null;
                for (int i = 0; i < releases.length(); i++) {
                    JSONObject candidate = releases.optJSONObject(i);
                    if (candidate == null || candidate.optBoolean("draft", false)) {
                        continue;
                    }
                    String tag = candidate.optString("tag_name", "");
                    if (tag.isEmpty()) {
                        continue;
                    }
                    if (newest == null || compareTag(tag, newest) > 0) {
                        newest = tag;
                    }
                }
                if (newest != null) {
                    return newest;
                }
            }
        } catch (Throwable t) {
            Log.record("更新检测#API 失败，尝试网页兜底: " + t.getMessage());
        }
        // 网页兜底：releases/latest 重定向到 /releases/tag/<tag>
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL("https://github.com/" + repo + "/releases/latest").openConnection();
            conn.setRequestProperty("User-Agent", UA);
            conn.setConnectTimeout(10_000);
            conn.setReadTimeout(15_000);
            conn.setInstanceFollowRedirects(true);
            int code = conn.getResponseCode();
            String finalUrl = conn.getURL() != null ? conn.getURL().toString() : "";
            Matcher m = TAG_IN_URL.matcher(finalUrl);
            if (code == 200 && m.find()) {
                return m.group(1);
            }
            Log.record("更新检测#网页兜底失败 http=" + code + " url=" + finalUrl);
        } catch (Throwable ignored) {
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
        return null;
    }

    /** 两个 tag 比大小：都含水位段比水位，否则点分版本比较 */
    private static int compareTag(String a, String b) {
        int ba = extractBuild(a);
        int bb = extractBuild(b);
        if (ba > 0 && bb > 0) {
            return Integer.compare(ba, bb);
        }
        return compareVersions(stripV(a), stripV(b));
    }

    private static int extractBuild(String tag) {
        Matcher m = BUILD_IN_TAG.matcher(tag == null ? "" : tag);
        if (m.find()) {
            try {
                return Integer.parseInt(m.group(1));
            } catch (Throwable ignored) {
            }
        }
        return -1;
    }

    private static String stripV(String version) {
        String result = version == null ? "" : version.trim();
        while (result.startsWith("v") || result.startsWith("V")) {
            result = result.substring(1);
        }
        return result;
    }

    /** 点分版本比较（支持 2.1.0-beta.N 预发布段）；无法解析时返回 0，避免误报更新 */
    private static int compareVersions(String left, String right) {
        List<Integer> lp = parseVersion(left);
        List<Integer> rp = parseVersion(right);
        if (lp == null || rp == null) {
            return 0;
        }
        int len = Math.max(lp.size(), rp.size());
        for (int i = 0; i < len; i++) {
            int lv = i < lp.size() ? lp.get(i) : 0;
            int rv = i < rp.size() ? rp.get(i) : 0;
            if (lv != rv) {
                return Integer.compare(lv, rv);
            }
        }
        return 0;
    }

    private static List<Integer> parseVersion(String version) {
        List<Integer> parts = new ArrayList<>();
        for (String token : version.split("\\.")) {
            String trimmed = token.trim();
            if (trimmed.isEmpty()) {
                return null;
            }
            int dash = trimmed.indexOf('-');
            if (dash >= 0) {
                String base = trimmed.substring(0, dash);
                String suffix = trimmed.substring(dash + 1);
                if (!base.matches("\\d+")) {
                    return null;
                }
                parts.add(Integer.parseInt(base));
                if (suffix.matches("(beta|pre)\\d*")) {
                    parts.add(-1);
                    int prefix = suffix.startsWith("beta") ? 4 : 3;
                    String digits = suffix.substring(prefix);
                    parts.add(digits.isEmpty() ? 0 : Integer.parseInt(digits));
                } else if (suffix.matches("\\d+")) {
                    parts.add(Integer.parseInt(suffix));
                } else {
                    return null;
                }
                continue;
            }
            if (!trimmed.matches("\\d+")) {
                return null;
            }
            parts.add(Integer.parseInt(trimmed));
        }
        return parts;
    }

    private static String httpGet(String urlString) throws Exception {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(urlString).openConnection();
            conn.setRequestProperty("User-Agent", UA);
            conn.setRequestProperty("Accept", "application/vnd.github+json");
            conn.setConnectTimeout(10_000);
            conn.setReadTimeout(15_000);
            InputStream in = conn.getInputStream();
            try {
                StringBuilder sb = new StringBuilder();
                try (BufferedReader reader = new BufferedReader(new InputStreamReader(in))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        sb.append(line);
                    }
                }
                return sb.toString();
            } finally {
                in.close();
            }
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    // ==================== 磁盘缓存 ====================

    private static File cacheFile() {
        return new File(FileUtil.CONFIG_DIRECTORY_FILE, "update_check.json");
    }

    private static synchronized void ensureLoaded() {
        if (loaded) {
            return;
        }
        loaded = true;
        try {
            File f = cacheFile();
            if (!f.exists()) {
                return;
            }
            StringBuilder sb = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(new FileInputStream(f), "UTF-8"))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    sb.append(line);
                }
            }
            JSONObject root = new JSONObject(sb.toString());
            autoDate = root.optString("autoDate", "");
            for (int p = 0; p < COUNT; p++) {
                JSONObject o = root.optJSONObject(SHORT_NAMES[p]);
                if (o != null) {
                    Result r = cache[p];
                    r.latest = o.optString("latest", "");
                    r.hasUpdate = o.optBoolean("hasUpdate", false);
                    r.error = o.optBoolean("error", false);
                    r.time = o.optLong("time", 0L);
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private static synchronized void save() {
        try {
            JSONObject root = new JSONObject();
            root.put("autoDate", autoDate);
            for (int p = 0; p < COUNT; p++) {
                Result r = cache[p];
                JSONObject o = new JSONObject();
                o.put("latest", r.latest);
                o.put("hasUpdate", r.hasUpdate);
                o.put("error", r.error);
                o.put("time", r.time);
                root.put(SHORT_NAMES[p], o);
            }
            FileUtil.write2File(root.toString(), cacheFile());
        } catch (Throwable ignored) {
        }
    }
}
