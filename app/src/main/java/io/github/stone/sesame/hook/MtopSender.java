package io.github.stone.sesame.hook;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

import io.github.stone.sesame.mtop.bridge.MtopCaller;
import io.github.stone.sesame.util.Log;
import io.github.stone.sesame.util.StringUtil;

/**
 * 体育游乐记 / 芝麻粒游乐记的 MTOP 发送基座（ST 版）。
 *
 * <p>Love 1.6.1 的 {@code MtopSender} 会反射捕获宿主 MtopBuilder；ST 已有稳定的
 * {@link MtopCaller}（经 {@code MtopService.syncRequestFastJson} 直调，宿主会话/签名自动带上），
 * 因此这里只保留 Love 侧业务代码依赖的 {@link Result} 结构与方法签名，底层改走 {@link MtopCaller}，
 * 避免重复引入整套 builder 反射逻辑。
 */
public final class MtopSender {

    private MtopSender() {
    }

    private static final String TAG = "MtopSender";
    private static final String REFERER = "https://2018073060792690.hybrid.alipay-eco.com/index.html";

    /** 标记「本模块自己发的请求」，供 MtopTraceHook 区分宿主自身流量 */
    private static final ThreadLocal<Boolean> SELF_CALL = new ThreadLocal<>();

    public static boolean isSelfCall() {
        return Boolean.TRUE.equals(SELF_CALL.get());
    }

    /**
     * 发一个 MTOP 请求（阻塞）。必须后台线程调用。
     *
     * @param apiName  接口名，如 mtop.alisports.play.sesamedog.forward
     * @param version  版本，如 1.0
     * @param dataText 业务参数 JSON 字符串
     * @param needWua  是否需要 wua 签名（forward 类接口必须 true）
     * @param headers  额外请求头（如 alty_ext / alty_sso_token），可为 null
     */
    public static Result send(String apiName, String version, String dataText, boolean needWua,
                              Map<String, String> headers) {
        SELF_CALL.set(Boolean.TRUE);
        try {
            Map<String, String> all = new LinkedHashMap<>();
            if (headers != null) {
                all.putAll(headers);
            }
            if (!all.containsKey("alty_ext")) {
                all.put("alty_ext", "version=2");
            }
            if (!all.containsKey("Referer")) {
                all.put("Referer", REFERER);
            }
            JSONObject headersJson = new JSONObject();
            for (Map.Entry<String, String> e : all.entrySet()) {
                try {
                    headersJson.put(e.getKey(), e.getValue() == null ? "" : e.getValue());
                } catch (Throwable ignored) {
                }
            }
            String raw = MtopCaller.call(ApplicationHook.getClassLoader(), apiName,
                    version == null || version.isEmpty() ? "1.0" : version,
                    dataText == null || dataText.isEmpty() ? "{}" : dataText,
                    headersJson.toString(), "", true, needWua, 15000);
            if (raw == null || raw.isEmpty()) {
                return fail(apiName, "无响应（宿主 MtopService 拒绝或网络异常）");
            }
            JSONObject r = new JSONObject(raw);
            JSONArray ret = r.optJSONArray("ret");
            boolean ok = false;
            StringBuilder retText = new StringBuilder();
            String retCode = "";
            String retMsg = "";
            if (ret != null) {
                for (int i = 0; i < ret.length(); i++) {
                    String v = ret.optString(i, "");
                    if (i > 0) {
                        retText.append(", ");
                    }
                    retText.append(v);
                    if (v.toUpperCase(Locale.ROOT).contains("SUCCESS")) {
                        ok = true;
                    }
                    if (i == 0) {
                        int idx = v.indexOf("::");
                        retCode = idx > 0 ? v.substring(0, idx) : v;
                        retMsg = idx > 0 ? v.substring(idx + 2) : "";
                    }
                }
            }
            Object dataValue = r.opt("data");
            JSONObject data;
            if (dataValue instanceof JSONObject) {
                data = (JSONObject) dataValue;
            } else if (dataValue != null) {
                data = new JSONObject();
                try {
                    data.put("data", dataValue);
                } catch (Throwable ignored) {
                }
            } else {
                data = null;
            }
            String reason = ok ? "" : (retText.length() == 0 ? "接口返回失败" : retText.toString());
            Log.debug("[" + TAG + "] ← " + apiName + " " + (ok ? "OK" : "FAIL") + " " + reason);
            return new Result(ok, apiName, retCode, retMsg, retText.toString(), data, reason, "mtop-service");
        } catch (Throwable t) {
            Log.err(TAG, "send " + apiName + " err:", t);
            return fail(apiName, "调用异常: " + t);
        } finally {
            SELF_CALL.remove();
        }
    }

    private static Result fail(String api, String reason) {
        Log.sports("芝麻狗MTOP⚠️ " + api + " → " + reason);
        return new Result(false, api, "", "", "", null, reason, "");
    }

    public static String stateText() {
        return "MTOP[宿主MtopService直调]";
    }

    // ═══════════════════════════ 结果对象 ═══════════════════════════

    /** 一次 MTOP 调用的结果（业务 + 排障信息）。 */
    public static final class Result {

        public final boolean ok;
        public final String api;
        public final String retCode;
        public final String retMsg;
        public final String retText;
        public final JSONObject data;
        public final String failReason;
        public final String note;

        Result(boolean ok, String api, String retCode, String retMsg, String retText, JSONObject data,
               String failReason, String note) {
            this.ok = ok;
            this.api = api;
            this.retCode = retCode == null ? "" : retCode;
            this.retMsg = retMsg == null ? "" : retMsg;
            this.retText = retText == null ? "" : retText;
            this.data = data;
            this.failReason = failReason == null ? "" : failReason;
            this.note = note == null ? "" : note;
        }

        /** 业务数据体：兼容 data 为字符串（未走 originaljson）时再解一层。 */
        public JSONObject body() {
            if (data == null) {
                return null;
            }
            Object inner = data.opt("data");
            if (inner instanceof JSONObject) {
                return (JSONObject) inner;
            }
            if (inner instanceof String) {
                String s = ((String) inner).trim();
                if (s.startsWith("{")) {
                    try {
                        return new JSONObject(s);
                    } catch (Throwable ignore) {
                    }
                }
            }
            return data;
        }

        /** 今日前进次数已达上限（要切城市记录的信号）。 */
        public boolean isDailyLimit() {
            return retText.contains("DAILY_LIMIT") || failReason.contains("DAILY_LIMIT");
        }

        /** 签名/鉴权类失败（可尝试用宿主真实请求头重发）。 */
        public boolean isSecurityFail() {
            String s = (retText + " " + retCode + " " + failReason).toUpperCase(Locale.ROOT);
            return s.contains("ILLEGAL") || s.contains("SIGN") || s.contains("WUA")
                    || s.contains("SECURITY") || s.contains("AUTH_FAILED") || s.contains("NOT_LOGIN")
                    || s.contains("UNAUTHORIZED") || s.contains("FAIL_SYS_ILLEGAL_ACCESS")
                    || s.contains("SESSION_EXPIRED");
        }

        /** 活动积分/余额不足（前进被拒，再刷也无意义）。 */
        public boolean isPointsNotEnough() {
            String s = (retText + " " + retCode + " " + failReason).toUpperCase(Locale.ROOT);
            return s.contains("INSUFFICIENT") || s.contains("NOT_ENOUGH") || s.contains("NOTENOUGH")
                    || s.contains("POINTS_LIMIT") || s.contains("BALANCE_LIMIT")
                    || s.contains("积分不足") || s.contains("余额不足");
        }

        /** 鉴权失效（需要刷 token 后重试）。 */
        public boolean isAuthExpired() {
            String s = (retText + " " + retCode + " " + failReason).toUpperCase(Locale.ROOT);
            return s.contains("TOKEN") || s.contains("NOT_LOGIN") || s.contains("SESSION_EXPIRED")
                    || s.contains("AUTH_EXPIRED") || s.contains("INVALID_SESSION");
        }

        public String brief() {
            if (ok) {
                return "OK";
            }
            return StringUtil.isEmpty(failReason) ? "失败" : failReason;
        }

        @Override
        public String toString() {
            return api + " " + brief();
        }
    }
}
