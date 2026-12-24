package io.github.stone.sesame.hook;

import android.os.Handler;
import android.os.Looper;

import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedList;
import java.util.List;

import io.github.stone.sesame.util.Log;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;

/**
 * WebView / H5 页面实例登记与 JS 注入通道。
 *
 * <p>背景: 乐游记任务中心的「去完成」必须由活动页自己的 H5 发起跳转才会被服务端计数
 * (2026-12-10 真机验证: 外部 startActivity 打开同一链接、后台不可见 WebView 加载同一链接都不计数)。
 * 所以要拿到"活动页那个 WebView", 在它上面执行一小段 JS, 让页面自己点按钮。
 *
 * <p>实测(2026-12-11 真机): 只 hook {@code android.webkit.WebView.loadUrl} 一条都抓不到——
 * 支付宝 Nebula/XRiver 的 H5WebView 重写了 loadUrl, 父类 hook 不生效。
 * 因此这里改为从容器层取实例: hook H5WebView / H5PageImpl 的构造函数登记对象,
 * 需要时再反射 getUrl() 判断是哪个页面、反射 getWebView() 拿到可执行 JS 的内层 WebView。
 */
public final class WebViewBridge {

    private static final String TAG = "WebViewBridge";
    /** 超过这个时间没再加载页面的实例不再使用, 避免操作到已经销毁的 WebView */
    private static final long MAX_IDLE_MS = 5 * 60 * 1000L;
    private static final int MAX_RECORDS = 40;

    /** 支付宝 H5 容器里可能出现 WebView / 页面对象的类名(不同版本位置不同, 逐个尝试)。 */
    private static final String[] H5_WEBVIEW_CLASSES = {
            "com.alipay.mobile.nebulacore.web.H5WebView",
            "com.alipay.mobile.h5container.core.H5WebView",
            "com.alipay.mobile.nebulax.xriver.web.BizWebView",
            "com.alipay.mobile.nebulacore.core.H5PageImpl",
            "com.alipay.mobile.h5container.core.H5PageImpl",
    };

    private static final List<Rec> RECORDS = new LinkedList<>();
    private static final List<Class<?>> INSTALLED = new ArrayList<>();

    private WebViewBridge() {
    }

    private static final class Rec {
        final WeakReference<Object> ref;
        String url;
        final long at;

        Rec(Object target, String url) {
            this.ref = new WeakReference<>(target);
            this.url = url == null ? "" : url;
            this.at = System.currentTimeMillis();
        }
    }

    /**
     * 在 WebView 类上挂 hook。标准 WebView 的 {@code <init>} 一定要挂:
     * 任何子类构造都会调父类构造, 因此支付宝自研的 H5WebView / XRiver 容器实例也能被登记,
     * 不必事先知道子类类名(2026-12-11 实测: 只 hook loadUrl 时乐游记活动页完全抓不到)。
     */
    public static void install(Class<?> webViewClass) {
        if (webViewClass == null) {
            return;
        }
        synchronized (INSTALLED) {
            if (INSTALLED.contains(webViewClass)) {
                return;
            }
            INSTALLED.add(webViewClass);
        }
        try {
            XposedBridge.hookAllMethods(webViewClass, "<init>", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    try {
                        record(param.thisObject, null);
                    } catch (Throwable ignored) {
                    }
                }
            });
            Log.debug("[" + TAG + "] WebView <init> hook 已安装: " + webViewClass.getName());
        } catch (Throwable t) {
            Log.err(TAG, "init hook err:" + webViewClass.getName(), t);
        }
        try {
            XposedBridge.hookAllMethods(webViewClass, "loadUrl", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    try {
                        if (param.args == null || param.args.length == 0 || param.args[0] == null) {
                            return;
                        }
                        String url = String.valueOf(param.args[0]);
                        updateUrl(param.thisObject, url);
                    } catch (Throwable ignored) {
                    }
                }
            });
            Log.debug("[" + TAG + "] WebView loadUrl hook 已安装: " + webViewClass.getName());
        } catch (Throwable t) {
            Log.err(TAG, "loadUrl hook err:" + webViewClass.getName(), t);
        }
    }

    /**
     * 挂 H5 容器: 监听 H5WebView / H5PageImpl 的构造, 把实例登记下来。
     * 不依赖 loadUrl 是否被重写, 因此对支付宝自研 WebView 同样有效。
     */
    public static void installH5Container(ClassLoader classLoader) {
        for (final String name : H5_WEBVIEW_CLASSES) {
            try {
                hookH5Class(Class.forName(name, false, classLoader));
            } catch (Throwable ignored) {
            }
        }
    }

    /** 该类是否是 H5 容器类(供 loadClass 监听判断)。 */
    public static boolean isH5ContainerClass(String name) {
        if (name == null) {
            return false;
        }
        for (String candidate : H5_WEBVIEW_CLASSES) {
            if (candidate.equals(name)) {
                return true;
            }
        }
        return false;
    }

    /** 单个 H5 容器类: hook 构造 + 自身声明的 loadUrl。可重复调用, 已挂过会跳过。 */
    public static void hookH5Class(final Class<?> clazz) {
        if (clazz == null) {
            return;
        }
        synchronized (INSTALLED) {
            if (INSTALLED.contains(clazz)) {
                return;
            }
            INSTALLED.add(clazz);
        }
        try {
            XposedBridge.hookAllMethods(clazz, "<init>", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    record(param.thisObject, null);
                }
            });
            XposedBridge.hookAllMethods(clazz, "loadUrl", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    try {
                        if (param.args != null && param.args.length > 0 && param.args[0] != null) {
                            updateUrl(param.thisObject, String.valueOf(param.args[0]));
                        }
                    } catch (Throwable ignored) {
                    }
                }
            });
            Log.debug("[" + TAG + "] H5 容器 hook 已安装: " + clazz.getName());
        } catch (Throwable t) {
            Log.err(TAG, "h5 install err:" + clazz.getName(), t);
        }
    }

    private static void record(Object target, String url) {
        if (target == null) {
            return;
        }
        synchronized (RECORDS) {
            RECORDS.add(0, new Rec(target, url));
            while (RECORDS.size() > MAX_RECORDS) {
                RECORDS.remove(RECORDS.size() - 1);
            }
        }
    }

    private static void updateUrl(Object target, String url) {
        if (target == null) {
            return;
        }
        synchronized (RECORDS) {
            for (Rec rec : RECORDS) {
                if (rec.ref.get() == target) {
                    rec.url = url;
                    return;
                }
            }
        }
        record(target, url);
    }

    /**
     * 取页面地址含指定关键字的实例。关键字按顺序优先匹配(前面的更精确),
     * 这样活动页的 appId 不会被小程序容器的通用域名抢先命中。
     */
    public static Object find(String... keywords) {
        if (keywords != null) {
            for (String keyword : keywords) {
                if (keyword == null || keyword.isEmpty()) {
                    continue;
                }
                Object hit = findOne(keyword);
                if (hit != null) {
                    return hit;
                }
            }
        }
        return findOne(null);
    }

    private static Object findOne(String keyword) {
        long now = System.currentTimeMillis();
        synchronized (RECORDS) {
            Iterator<Rec> it = RECORDS.iterator();
            while (it.hasNext()) {
                Rec rec = it.next();
                if (now - rec.at > MAX_IDLE_MS) {
                    it.remove();
                    continue;
                }
                Object target = rec.ref.get();
                if (target == null) {
                    it.remove();
                    continue;
                }
                String url = urlOf(target, rec.url);
                if (url != null && !url.isEmpty() && !url.equals(rec.url)) {
                    rec.url = url;
                }
                if (matches(url, keyword)) {
                    return target;
                }
            }
        }
        return null;
    }

    private static boolean matches(String url, String... keywords) {
        if (keywords == null || keywords.length == 0) {
            return true;
        }
        boolean onlyEmpty = true;
        String u = url == null ? "" : url;
        for (String keyword : keywords) {
            if (keyword != null && !keyword.isEmpty()) {
                onlyEmpty = false;
                if (u.contains(keyword)) {
                    return true;
                }
            }
        }
        return onlyEmpty;
    }

    /** 反射读页面当前地址(对象可能是 WebView, 也可能是 H5Page)。 */
    private static String urlOf(Object target, String fallback) {
        for (String name : new String[]{"getUrl", "getOriginalUrl", "getLastUrl"}) {
            try {
                Method m = target.getClass().getMethod(name);
                Object v = m.invoke(target);
                if (v instanceof String && !((String) v).isEmpty()) {
                    return (String) v;
                }
            } catch (Throwable ignored) {
            }
        }
        return fallback;
    }

    /** 记录里所有页面地址(排查用)。 */
    public static String dumpUrls() {
        StringBuilder sb = new StringBuilder();
        synchronized (RECORDS) {
            for (Rec rec : RECORDS) {
                Object t = rec.ref.get();
                if (t == null) {
                    continue;
                }
                String u = urlOf(t, rec.url);
                if (sb.length() > 0) {
                    sb.append(" | ");
                }
                sb.append(t.getClass().getSimpleName()).append(':')
                        .append(u == null || u.isEmpty() ? "?" : (u.length() > 50 ? u.substring(0, 50) : u));
            }
        }
        return sb.toString();
    }

    /** 主线程执行 evaluateJavascript(js)。对象可以是 WebView 也可以是 H5Page。 */
    public static boolean evaluate(Object target, final String js) {
        return evaluate(target, js, null);
    }

    /** JS 执行结果回调(即 evaluateJavascript 的 ValueCallback.onReceiveValue)。 */
    public interface ResultHandler {
        void onResult(String value);
    }

    /**
     * 主线程执行 evaluateJavascript(js), 并把 JS 的返回值回传。
     *
     * <p>支付宝的 H5 容器可能把 console.log 吞掉(2026-12-11 真机: 注入后日志里一条回执都没有),
     * 所以判断"脚本到底跑没跑", 靠的是 evaluateJavascript 的返回值。
     */
    public static boolean evaluate(Object target, final String js, final ResultHandler handler) {
        if (target == null || js == null || js.isEmpty()) {
            return false;
        }
        final Object webView = unwrapToWebView(target);
        if (webView == null) {
            Log.debug("[" + TAG + "] 找不到可执行 JS 的对象: " + target.getClass().getName());
            return false;
        }
        final Method method = findEvaluate(webView.getClass());
        if (method == null) {
            Log.debug("[" + TAG + "] 找不到 evaluateJavascript: " + webView.getClass().getName());
            return false;
        }
        new Handler(Looper.getMainLooper()).post(new Runnable() {
            @Override
            public void run() {
                try {
                    Object callback = null;
                    Class<?>[] types = method.getParameterTypes();
                    if (types.length == 2 && handler != null) {
                        callback = buildCallback(types[1], handler);
                    }
                    method.invoke(webView, js, callback);
                    Log.sports("WebViewBridge: JS已提交 " + webView.getClass().getSimpleName()
                            + " cb=" + (callback != null));
                } catch (Throwable t) {
                    Log.sports("WebViewBridge: JS提交异常 " + t);
                }
            }
        });
        return true;
    }

    /** 动态实现 evaluateJavascript 第二个参数(标准 WebView 与 UC WebView 的回调接口不同)。 */
    private static Object buildCallback(Class<?> cbType, final ResultHandler handler) {
        try {
            return java.lang.reflect.Proxy.newProxyInstance(
                    cbType.getClassLoader(), new Class<?>[]{cbType},
                    (proxy, method, args) -> {
                        try {
                            if ("onReceiveValue".equals(method.getName())) {
                                String v = (args != null && args.length > 0 && args[0] != null)
                                        ? String.valueOf(args[0]) : "null";
                                handler.onResult(v);
                            }
                        } catch (Throwable ignored) {
                        }
                        return null;
                    });
        } catch (Throwable t) {
            Log.debug("[" + TAG + "] 回调构造失败: " + t.getMessage());
            return null;
        }
    }

    /** 反射读某个页面对象当前地址(日志用)。 */
    public static String pageUrl(Object target) {
        return target == null ? "" : urlOf(target, "");
    }

    /** H5Page → getWebView(); WebView 本身则原样返回。 */
    private static Object unwrapToWebView(Object target) {
        if (findEvaluate(target.getClass()) != null) {
            return target;
        }
        for (String name : new String[]{"getWebView", "getAPWebView", "getH5View"}) {
            try {
                Method m = target.getClass().getMethod(name);
                Object v = m.invoke(target);
                if (v != null) {
                    if (findEvaluate(v.getClass()) != null) {
                        return v;
                    }
                    Object deeper = unwrapToWebView(v);
                    if (deeper != null) {
                        return deeper;
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    private static Method findEvaluate(Class<?> clazz) {
        Class<?> c = clazz;
        while (c != null && c != Object.class) {
            try {
                for (Method m : c.getDeclaredMethods()) {
                    if ("evaluateJavascript".equals(m.getName()) && m.getParameterTypes().length == 2) {
                        m.setAccessible(true);
                        return m;
                    }
                }
            } catch (Throwable ignored) {
            }
            c = c.getSuperclass();
        }
        return null;
    }
}
