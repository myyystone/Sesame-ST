package io.github.stone.sesame.hook;

import android.os.Handler;

import java.lang.reflect.Method;
import java.util.Map;

import io.github.stone.sesame.util.Log;
import io.github.stone.sesame.util.StringUtil;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.XC_MethodHook;

/**
 * 宿主 MTOP 服务抓包(只观察, 不改返回值)。
 *
 * <p>目的: 体育游乐记里有一批任务(LINK_CLICK / BROWSE_EXTERNAL_PAGE / MINI_APP_INDEX_VISIT)
 * 用 {@code mtop.alisports.activity.taskcenter.done} 直接上报会被服务端拒
 * ({@code NOT_SUPPORT_CURRENT_REQUEST})。要弄清活动页自己点「去完成」时到底发了什么,
 * 只能抓宿主真正走的 MTOP 通道。{@code MtopService.syncRequestFastJson} 在宿主里是**抽象方法**
 * (接口), 所以必须挂到 {@code findServiceByInterface} 返回的真实实现类的同名方法上。
 *
 * <p>返回体是 SDK 已解密过的明文 JSON, 因此这里既是"抓包"也是"解密后的数据"。
 * 只挂一个具体方法, 不碰 ClassLoader / 类加载链路, 与 FPA/LSPatch 启动约束不冲突。
 */
public final class MtopTraceHook {

    private static final String TAG = "MtopTrace";
    private static final String SERVICE_INTERFACE = "com.alipay.android.phone.mobilesdk.mtop.MtopService";
    /**
     * 抓包范围。
     *
     * <p>2026-12-13 01:26 已确认宿主「去完成」只发 preDone(带 extendParams: chn + dis-point),
     * 完成判定靠 {@code dis-point} 这条支付宝页面埋点计时。但纯 API 补发 extendParams 仍是 0 计数,
     * 说明埋点必须由页面真实加载产生。要找到这个埋点接口, 必须放开到全域 MTOP:
     * 这里从 {@code mtop.alisports.} 放宽到 {@code mtop.}, 并把疑似埋点的接口额外写进运行日志,
     * 方便直接定位 dis-point 上报。
     */
    private static final String API_PREFIX = "mtop.";
    /** 疑似页面埋点/曝光上报的接口关键词。 */
    private static final String[] TRACK_HINTS = {
            "dispoint", "dis_point", "bury", "aplus", "track", "log", "spm", "expose", "behaviour", "behavior"
    };
    private static final int MAX_ATTEMPTS = 8;
    /** 非 alisports 接口的落盘上限, 防止启动期刷屏拖慢宿主。 */
    private static final int OTHER_LIMIT = 300;
    private static final java.util.concurrent.atomic.AtomicInteger OTHER_LOGGED =
            new java.util.concurrent.atomic.AtomicInteger();

    private static volatile boolean installed;
    private static volatile int attempts;
    private static final ThreadLocal<String> PENDING_API = new ThreadLocal<String>();
    private static final ThreadLocal<String> PENDING_DATA = new ThreadLocal<String>();

    private MtopTraceHook() {
    }

    public static boolean isInstalled() {
        return installed;
    }

    /** 延迟挂载: 每隔一段时间试一次, 直到拿到真实实现类或次数用完。 */
    public static void schedule(final ClassLoader cl, final Handler handler) {
        if (handler == null) {
            return;
        }
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (installed) {
                    return;
                }
                attempts++;
                install(cl);
                if (!installed && attempts < MAX_ATTEMPTS) {
                    handler.postDelayed(this, 15000L);
                } else if (!installed) {
                    Log.sports("MtopTrace: 多次尝试后仍未挂上(" + attempts
                            + " 次), 活动页点击请求抓不到; 别的功能不受影响");
                }
            }
        }, 12000L);
    }

    private static synchronized void install(ClassLoader cl) {
        if (installed) {
            return;
        }
        try {
            Object service = null;
            try {
                service = ApplicationHook.getServiceObject(SERVICE_INTERFACE);
            } catch (Throwable ignored) {
            }
            Class<?> target = null;
            if (service != null) {
                target = service.getClass();
            }
            if (target == null) {
                // 服务还没注册: 退一步找常见实现类名
                String[] candidates = {
                        "com.alipay.android.phone.mobilesdk.mtop.MtopServiceImpl",
                        "com.alipay.android.phone.mobilesdk.mtop.service.MtopServiceImpl",
                        "com.alipay.mobile.common.mtop.MtopServiceImpl"
                };
                for (String c : candidates) {
                    Class<?> found = XposedHelpers.findClassIfExists(c, cl);
                    if (found != null) {
                        target = found;
                        break;
                    }
                }
            }
            if (target == null) {
                Log.debug("[" + TAG + "] 第 " + attempts + " 次尝试: MtopService 仍未就绪");
                return;
            }
            int hooked = 0;
            Class<?> c = target;
            while (c != null && hooked == 0) {
                for (Method m : c.getDeclaredMethods()) {
                    if (!"syncRequestFastJson".equals(m.getName()) || m.getParameterTypes().length != 1) {
                        continue;
                    }
                    if (java.lang.reflect.Modifier.isAbstract(m.getModifiers())) {
                        continue;
                    }
                    hookOne(m);
                    hooked++;
                }
                c = c.getSuperclass();
            }
            if (hooked > 0) {
                installed = true;
                if (io.github.stone.sesame.util.CaptureSwitch.isTraceEnabled()) {
                    Log.sports("MtopTrace: 已挂载 " + hooked + " 个观察点(" + target.getName()
                            + "), alisports 报文会完整落盘到 trace 目录");
                }
            } else {
                Log.debug("[" + TAG + "] 第 " + attempts + " 次尝试: " + target.getName()
                        + " 上没有可挂的 syncRequestFastJson");
            }
        } catch (Throwable t) {
            Log.err(TAG, "install err", t);
        }
    }

    private static void hookOne(Method m) {
        XposedBridge.hookMethod(m, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                try {
                    if (!io.github.stone.sesame.util.CaptureSwitch.isTraceEnabled()) {
                        return;
                    }
                    Object arg = param.args == null || param.args.length == 0 ? null : param.args[0];
                    if (!(arg instanceof Map)) {
                        return;
                    }
                    Map<?, ?> req = (Map<?, ?>) arg;
                    Object apiValue = req.get("apiName");
                    String api = apiValue == null ? "" : String.valueOf(apiValue);
                    if (StringUtil.isEmpty(api) || !api.startsWith(API_PREFIX)) {
                        return;
                    }
                    // 落盘白名单: alisports 业务报文全留 + 疑似埋点接口。
                    // 2026-12-13 复核: 抓到的 30 个接口全是 mtop.alisports.*, 一条埋点都没有,
                    // 所以这里把"非 alisports 也记"(截断 + 总量封顶)作为双保险, 用来确认
                    // dis-point 到底走不走 mtop。
                    boolean ali = api.startsWith("mtop.alisports.");
                    Object dataValue = req.get("dataText");
                    String dataText = dataValue == null ? "" : String.valueOf(dataValue);
                    if (!ali) {
                        if (OTHER_LOGGED.get() >= OTHER_LIMIT) {
                            return;
                        }
                        OTHER_LOGGED.incrementAndGet();
                        if (dataText.length() > 300) {
                            dataText = dataText.substring(0, 300);
                        }
                    }
                    PENDING_API.set(api);
                    PENDING_DATA.set(ali ? dataText : "[other]" + dataText);
                } catch (Throwable ignored) {
                }
            }

            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                String api = PENDING_API.get();
                String data = PENDING_DATA.get();
                PENDING_API.remove();
                PENDING_DATA.remove();
                if (StringUtil.isEmpty(api)) {
                    return;
                }
                if (!io.github.stone.sesame.util.CaptureSwitch.isTraceEnabled()) {
                    return;
                }
                try {
                    String body;
                    if (param.hasThrowable()) {
                        body = "THROW:" + param.getThrowable();
                    } else {
                        Object r = param.getResult();
                        if (r instanceof android.util.Pair) {
                            Object second = ((android.util.Pair<?, ?>) r).second;
                            body = second == null ? null : String.valueOf(second);
                        } else {
                            body = r == null ? null : String.valueOf(r);
                        }
                    }
                    boolean self = MtopSender.isSelfCall();
                    SportsTrace.record("host", api, (self ? "[self]" : "[host]") + data, body);
                    // 埋点类请求单独写进运行日志: 定位 dis-point 上报接口要靠它, 翻 jsonl 太慢
                    if (!api.startsWith("mtop.alisports.") && looksLikeTrack(api)) {
                        Log.sports("MtopTrace: 疑似埋点 " + api + " | "
                                + (data == null ? "" : (data.length() > 300 ? data.substring(0, 300) : data)));
                    }
                    Log.debug("[" + TAG + "] " + (self ? "self" : "host") + " " + api
                            + " -> " + mask(body));
                } catch (Throwable t) {
                    Log.err(TAG, "after err", t);
                }
            }
        });
    }

    private static boolean looksLikeTrack(String api) {
        if (api == null) {
            return false;
        }
        String low = api.toLowerCase();
        for (String h : TRACK_HINTS) {
            if (low.contains(h)) {
                return true;
            }
        }
        return false;
    }

    private static String mask(String s) {
        if (s == null) {
            return "null";
        }
        String v = s.replaceAll("\"(sso_token|access_token|alipay_auth_token|alipay_refresh_token)\"\\s*:\\s*\"[^\"]*\"",
                "\"$1\":\"***\"");
        return v.length() > 600 ? v.substring(0, 600) + "...(" + v.length() + ")" : v;
    }
}
