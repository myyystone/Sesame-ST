package io.github.stone.sesame.model.normal.answerAI;

import java.net.URLEncoder;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.github.stone.sesame.util.Log;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/**
 * 百度搜索答题兜底：当「AI答」未配置自定义 AI 接口（或 AI 未返回有效答案）时，
 * 用题目搜索百度，把搜索结果正文按选项文本出现次数打分，得分最高的选项即为答案。
 */
public final class BaiduAnswerSearch {

    private static final String TAG = "BaiduAnswerSearch";

    private static final String UA = "Mozilla/5.0 (Linux; Android 13; M2102K1C) AppleWebKit/537.36 "
            + "(KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36";

    private static final OkHttpClient CLIENT = new OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .writeTimeout(8, TimeUnit.SECONDS)
            .build();

    private static final Pattern SCRIPT_STYLE = Pattern.compile("(?is)<(script|style)[^>]*>.*?</\\1>");
    private static final Pattern HTML_TAG_PATTERN = Pattern.compile("(?s)<[^>]+>");
    private static final Pattern SPACE = Pattern.compile("\\s+");
    private static final Pattern ENTITY_NUM = Pattern.compile("&#(x?)([0-9a-fA-F]+);");

    private BaiduAnswerSearch() {
    }

    /**
     * 搜索并选出最可能的选项文本。
     *
     * @return 命中的选项文本；未命中或请求失败返回空串
     */
    public static String searchAnswer(String question, List<String> options) {
        if (question == null || question.isEmpty() || options == null || options.isEmpty()) {
            return "";
        }
        try {
            String encoded = URLEncoder.encode(question, "UTF-8");
            String html = fetch("https://m.baidu.com/s?word=" + encoded);
            if (isEmptyHtml(html)) {
                html = fetch("https://www.baidu.com/s?ie=utf-8&wd=" + encoded);
            }
            if (isEmptyHtml(html)) {
                Log.i(TAG, "百度搜索无返回");
                return "";
            }
            String text = stripHtml(html);
            if (text.isEmpty()) {
                return "";
            }
            String best = "";
            int bestCount = 0;
            int bestPos = Integer.MAX_VALUE;
            for (String raw : options) {
                if (raw == null) {
                    continue;
                }
                String opt = raw.trim();
                if (opt.isEmpty()) {
                    continue;
                }
                int count = countOccurrences(text, opt);
                if (count <= 0) {
                    continue;
                }
                int pos = text.indexOf(opt);
                if (count > bestCount || (count == bestCount && pos >= 0 && pos < bestPos)) {
                    best = raw;
                    bestCount = count;
                    bestPos = pos < 0 ? Integer.MAX_VALUE : pos;
                }
            }
            if (!best.isEmpty()) {
                Log.i(TAG, "百度搜索命中[" + best + "]出现" + bestCount + "次");
            } else {
                Log.i(TAG, "百度搜索结果未命中任何选项");
            }
            return best;
        } catch (Throwable t) {
            Log.i(TAG, "百度搜索异常: " + t);
            return "";
        }
    }

    private static boolean isEmptyHtml(String html) {
        return html == null || html.trim().isEmpty();
    }

    private static String fetch(String url) {
        try {
            Request request = new Request.Builder()
                    .url(url)
                    .header("User-Agent", UA)
                    .header("Accept-Language", "zh-CN,zh;q=0.9")
                    .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                    .get()
                    .build();
            try (Response response = CLIENT.newCall(request).execute()) {
                if (!response.isSuccessful() || response.body() == null) {
                    return "";
                }
                return response.body().string();
            }
        } catch (Throwable t) {
            Log.i(TAG, "请求百度失败: " + t);
            return "";
        }
    }

    private static String stripHtml(String html) {
        try {
            String s = SCRIPT_STYLE.matcher(html).replaceAll(" ");
            s = HTML_TAG_PATTERN.matcher(s).replaceAll(" ");
            s = decodeEntities(s);
            s = SPACE.matcher(s).replaceAll(" ");
            return s;
        } catch (Throwable t) {
            return "";
        }
    }

    private static String decodeEntities(String s) {
        try {
            String r = s.replace("&nbsp;", " ").replace("&amp;", "&")
                    .replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
                    .replace("&#39;", "'").replace("&ldquo;", "“").replace("&rdquo;", "”");
            Matcher m = ENTITY_NUM.matcher(r);
            StringBuffer sb = new StringBuffer();
            while (m.find()) {
                try {
                    String hex = m.group(1);
                    int code = Integer.parseInt(m.group(2), hex.isEmpty() ? 10 : 16);
                    m.appendReplacement(sb, Matcher.quoteReplacement(new String(Character.toChars(code))));
                } catch (Throwable ignored) {
                    m.appendReplacement(sb, "");
                }
            }
            m.appendTail(sb);
            return sb.toString();
        } catch (Throwable t) {
            return s;
        }
    }

    private static int countOccurrences(String text, String sub) {
        if (text == null || sub == null || sub.isEmpty()) {
            return 0;
        }
        int count = 0;
        int from = 0;
        while (true) {
            int idx = text.indexOf(sub, from);
            if (idx < 0) {
                break;
            }
            count++;
            from = idx + sub.length();
            if (count > 1000) {
                break;
            }
        }
        return count;
    }
}