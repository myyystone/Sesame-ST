package io.github.stone.sesame.hook;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

import io.github.stone.sesame.util.FileUtil;
import io.github.stone.sesame.util.Log;
import io.github.stone.sesame.util.StringUtil;

/**
 * MTOP 原始报文留存(体育游乐记排障用)。
 *
 * <p>背景: 体育游乐记的任务接口(mtop.alisports.*)全部经宿主 {@code MtopService.syncRequestFastJson}
 * 发出, 返回的是**已由 SDK 解密过的明文 JSON**。在 Reqable 里看到的 TLS 密文没法直接用,
 * 所以把 Sent 请求体与 Received 明文按行写成 JSONL 落到本地, 离线就能对着分析:
 * <ul>
 *   <li>目录: {@code /sdcard/Android/media/<支付宝包名>/sesame-Lovesky/trace/}</li>
 *   <li>文件: {@code alisports-YYYY-MM-DD.jsonl}, 一行一条完整报文(不截断);</li>
 *   <li>单文件超过 16MB 自动换序号, 不会无限涨。</li>
 * </ul>
 *
 * <p>只在本机留存, 不上传。含 sso_token 等凭证, 导出给他人前需要自行删减。
 */
public final class SportsTrace {

    private static final String TAG = "SportsTrace";
    private static final long MAX_FILE_BYTES = 16L * 1024 * 1024;
    private static final SimpleDateFormat TS = new SimpleDateFormat("HH:mm:ss.SSS", Locale.ROOT);
    private static final SimpleDateFormat DAY = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT);

    private static volatile boolean enabled = true;

    private SportsTrace() {
    }

    public static void setEnabled(boolean on) {
        enabled = on;
    }

    public static boolean isEnabled() {
        return enabled;
    }

    /** 落一条完整报文。任何异常都吞掉, 不能影响任务本身。 */
    public static void record(String channel, String api, String requestBody, String responseBody) {
        if (!enabled || StringUtil.isEmpty(api)) {
            return;
        }
        try {
            File dir = new File(FileUtil.MAIN_DIRECTORY_FILE, "trace");
            if (!dir.exists() && !dir.mkdirs()) {
                return;
            }
            File file = pickFile(dir, channel);
            StringBuilder sb = new StringBuilder(512);
            sb.append("{\"t\":\"").append(TS.format(new Date()))
                    .append("\",\"ch\":\"").append(escape(channel))
                    .append("\",\"api\":\"").append(escape(api))
                    .append("\",\"req\":").append(quote(requestBody))
                    .append(",\"resp\":").append(quote(responseBody))
                    .append("}\n");
            OutputStreamWriter w = new OutputStreamWriter(
                    new FileOutputStream(file, true), "UTF-8");
            try {
                w.write(sb.toString());
            } finally {
                w.close();
            }
        } catch (Throwable t) {
            Log.err(TAG, "record err", t);
        }
    }

    private static File pickFile(File dir, String channel) {
        String base = (StringUtil.isEmpty(channel) ? "mtop" : channel) + "-" + DAY.format(new Date());
        File f = new File(dir, base + ".jsonl");
        if (f.exists() && f.length() > MAX_FILE_BYTES) {
            int i = 2;
            while (true) {
                File next = new File(dir, base + "-" + i + ".jsonl");
                if (!next.exists() || next.length() < MAX_FILE_BYTES) {
                    return next;
                }
                i++;
                if (i > 20) {
                    return next;
                }
            }
        }
        return f;
    }

    private static String quote(String s) {
        if (s == null) {
            return "null";
        }
        return "\"" + escape(s) + "\"";
    }

    private static String escape(String s) {
        if (s == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(s.length() + 16);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"':
                    sb.append("\\\"");
                    break;
                case '\\':
                    sb.append("\\\\");
                    break;
                case '\n':
                    sb.append("\\n");
                    break;
                case '\r':
                    sb.append("\\r");
                    break;
                case '\t':
                    sb.append("\\t");
                    break;
                default:
                    if (c < 0x20) {
                        sb.append(String.format(Locale.ROOT, "\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
            }
        }
        return sb.toString();
    }
}
