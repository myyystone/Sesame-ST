package io.github.stone.sesame.hook;

import android.os.Handler;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.net.URL;

import io.github.stone.sesame.util.CaptureSwitch;
import io.github.stone.sesame.util.Log;
import io.github.stone.sesame.util.StringUtil;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.XC_MethodHook;

/**
 * 页面埋点(dis-point / spm / aplus)的上报探针 —— 只观察, 不改任何行为, 且刻意做得极轻。
 *
 * <p>背景: 体育游乐记浏览类任务靠页面曝光计数。2026-12-13 复核确认:
 * <ul>
 *   <li>mtop 层抓到的 30 个接口全是 {@code mtop.alisports.*} 业务接口, 一条埋点都没有;</li>
 *   <li>埋点走 aplus, 域名 {@code wgo.mmstat.com} / {@code gm.mmstat.com} / {@code log.mmstat.com};</li>
 *   <li>参数**全在 query 里且明文**, 没有 sign: {@code cna}(设备指纹)、{@code aliuid}(用户)、
 *       {@code spm_cd}(曝光点)、{@code gmkey=EXP}、{@code spm} 等。</li>
 * </ul>
 *
 * <p>性能约束(踩过的坑): 1.5.53 为了拿 POST body 对每个 H5 请求做全字段反射 + gzip + 落盘,
 * 结果 12MB 同步 IO 把容器加载线程堵死, 任务页一直转圈。所以这里只做两件事:
 * 读 {@code mUrl} 字段判断域名, 命中 mmstat 才落一条记录, 其余一律 return。
 */
public final class HttpTraceHook {

    private static final String TAG = "HttpTrace";
    /** 只看 URL 里的域名特征, 命中才落盘。 */
    private static final String[] HOST_HINTS = {"mmstat", "amdc", "aplus"};
    private static final int MAX_ATTEMPTS = 6;

    private static volatile boolean installed;
    private static volatile int attempts;

    private HttpTraceHook() {
    }

    public static boolean isInstalled() {
        return installed;
    }

    /** 延迟挂载, 与 MTOP 探针同一节奏。 */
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
                }
            }
        }, 13000L);
    }

    private static synchronized void install(ClassLoader cl) {
        if (installed) {
            return;
        }
        int hooked = 0;
        hooked += hookStdlibUrl();
        hooked += hookAlipayRequest(cl);
        if (hooked > 0) {
            installed = true;
            if (CaptureSwitch.isTraceEnabled()) {
                Log.sports("HttpTrace: 已挂载 " + hooked + " 个观察点(轻量模式, 只记 mmstat 域名)");
            }
        } else {
            Log.debug("[" + TAG + "] 第 " + attempts + " 次尝试: 没有可挂的入口");
        }
    }

    /**
     * 标准库出口: {@code java.net.URL#openConnection()}。
     *
     * <p>2026-12-13 实测: aplus 的 wgo 埋点走的是这条路, 不走支付宝自研 transport。
     * 1.5.51 靠它抓到过 680 条 wgo 请求, 后来为降噪删掉, 结果 1.5.54/1.5.55 一条都抓不到。
     * 这里加回来, 用 host 前置过滤保证开销可忽略。
     */
    private static int hookStdlibUrl() {
        try {
            Method m = URL.class.getDeclaredMethod("openConnection");
            XposedBridge.hookMethod(m, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    try {
                        Object o = param.thisObject;
                        if (!(o instanceof URL)) {
                            return;
                        }
                        String host = ((URL) o).getHost();
                        if (StringUtil.isEmpty(host) || !hostHit(host)) {
                            return;
                        }
                        String url = o.toString();
                        if (url.length() > 8000) {
                            url = url.substring(0, 8000);
                        }
                        if (CaptureSwitch.isTraceEnabled()) {
                            SportsTrace.record("httpurl", host, url, null);
                            Log.sports("HttpTrace[url]: " + url);
                        }
                    } catch (Throwable ignored) {
                    }
                }
            });
            return 1;
        } catch (Throwable t) {
            Log.debug("[" + TAG + "] URL#openConnection 挂不上: " + t);
            return 0;
        }
    }

    private static boolean hostHit(String host) {
        String low = host.toLowerCase();
        for (String h : HOST_HINTS) {
            if (low.contains(h)) {
                return true;
            }
        }
        return false;
    }

    /** 支付宝自研 transport: HttpUrlRequest#getUrl()。埋点 URL 在 mUrl 字段里。 */
    private static int hookAlipayRequest(ClassLoader cl) {
        String[] candidates = {
                "com.alipay.mobile.common.transport.http.HttpUrlRequest",
                "com.alipay.mobile.common.transport.http.HttpUrlRequestImpl",
                "com.alipay.mobile.common.transport.http.inner.HttpUrlRequest"
        };
        for (String name : candidates) {
            Class<?> c = XposedHelpers.findClassIfExists(name, cl);
            if (c == null) {
                continue;
            }
            int hooked = 0;
            Class<?> cur = c;
            while (cur != null) {
                for (Method m : cur.getDeclaredMethods()) {
                    if (!"getUrl".equals(m.getName()) || m.getParameterTypes().length != 0) {
                        continue;
                    }
                    if (java.lang.reflect.Modifier.isAbstract(m.getModifiers())) {
                        continue;
                    }
                    try {
                        XposedBridge.hookMethod(m, new XC_MethodHook() {
                            @Override
                            protected void afterHookedMethod(MethodHookParam param) {
                                try {
                                    onRequest(param.thisObject);
                                } catch (Throwable ignored) {
                                }
                            }
                        });
                        hooked++;
                    } catch (Throwable ignored) {
                    }
                }
                if (hooked > 0) {
                    return hooked;
                }
                cur = cur.getSuperclass();
            }
        }
        return 0;
    }

    private static void onRequest(Object req) {
        if (req == null) {
            return;
        }
        // 2026-12-13 教训: 按固定字段名(mUrl)读会在 getUrl 时机读不到 —— 不同请求对象
        // 字段名和赋值时机都不一样。1.5.53 之所以能抓到, 是因为它遍历了所有字段。
        // 这里保留"遍历", 但只碰 String/byte[] 两种类型, 只做 contains 判断, 命中才落盘,
        // 不做 gzip、不写大文件, 所以不会像 1.5.53 那样把容器线程拖死。
        boolean hit = false;
        try {
            Class<?> c = req.getClass();
            int guard = 0;
            while (c != null && c != Object.class && guard++ < 6) {
                for (Field f : c.getDeclaredFields()) {
                    if (java.lang.reflect.Modifier.isStatic(f.getModifiers())) {
                        continue;
                    }
                    Class<?> t = f.getType();
                    if (t != String.class && t != byte[].class) {
                        continue;
                    }
                    try {
                        f.setAccessible(true);
                        Object v = f.get(req);
                        String s = asText(v);
                        if (s == null) {
                            continue;
                        }
                        String low = s.toLowerCase();
                        if (!low.contains("mmstat") && !low.contains("amdc") && !low.contains("aplus")) {
                            continue;
                        }
                        if (s.length() > 8000) {
                            s = s.substring(0, 8000);
                        }
                        if (CaptureSwitch.isTraceEnabled()) {
                            SportsTrace.record("httpurl", f.getName(), s, null);
                            Log.sports("HttpTrace[" + f.getName() + "]: " + s);
                        }
                        hit = true;
                    } catch (Throwable ignored) {
                    }
                }
                c = c.getSuperclass();
            }
        } catch (Throwable ignored) {
        }
        if (!hit) {
            return;
        }
    }

    private static String asText(Object v) {
        if (v == null) {
            return null;
        }
        try {
            if (v instanceof String) {
                String s = (String) v;
                return s.length() < 12 ? null : s;
            }
            if (v instanceof byte[]) {
                byte[] a = (byte[]) v;
                if (a.length < 12 || a.length > 65536) {
                    return null;
                }
                return new String(a, "UTF-8");
            }
        } catch (Throwable ignored) {
        }
        return null;
    }
}
