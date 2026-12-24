package io.github.stone.sesame.model.task.sesameSports;

import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;

import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import io.github.stone.sesame.hook.WebViewBridge;
import io.github.stone.sesame.util.Log;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;

/**
 * 体育游乐记「真 Nebula 环境取证」。
 *
 * <p>目的: 之前 mock AlipayJSBridge 失败, 是因为在"猜" Nebula 容器到底往页面里注入了什么
 * (报错从 {@code undefined.jsApi} 一路补到 {@code jsApiCacheWhitelist}, 是无底洞)。
 * 正确做法是先取证: 在真容器打开页面后, 把 {@code window} 的全局变量名、{@code AlipayJSBridge}
 * 的完整字段结构、以及 UA / referrer / location 一次性 dump 下来, 再据此精确复刻到后台 WebView。
 *
 * <p>本类只在取证版启用: 任意 H5 容器加载一个页面后, 延迟数秒执行一次 JS 快照, 成功后停止。
 * 取证完成即可从 {@link io.github.stone.sesame.hook.ApplicationHook} 移除 install 调用。
 */
public final class SesameSportsProbe {

    private static final String TAG = "SPORTS_PROBE";

    /** 原始脚本/环境快照内容 dump 开关: 默认关闭。每条最长 4000 字的 javascript: 注入脚本与 [快照 N] 正文
     *  会刷爆 record/sports 日志; 需要重新取证时改回 true。 */
    private static final boolean LOG_RAW_SCRIPT = false;

    private static final AtomicInteger SCHEDULED = new AtomicInteger(0);
    private static final int MAX_SCHEDULE = 12;
    private static final Set<String> DUMPED_URLS = new HashSet<>();

    /** 只对体育游乐记活动页取证, 跳过 ele.me 登录检查等无关跳转页。 */
    private static boolean isTargetPage(String url) {
        return url != null && url.contains("huodong.taobao.com");
    }

    private static final Set<String> INSTALLED = new HashSet<>();

    /** 支付宝 H5 容器可能出现的页面/WebView 类名(与 WebViewBridge 保持一致)。 */
    private static final String[] H5_CLASSES = {
            "com.alipay.mobile.nebulacore.web.H5WebView",
            "com.alipay.mobile.h5container.core.H5WebView",
            "com.alipay.mobile.nebulax.xriver.web.BizWebView",
            "com.alipay.mobile.nebulacore.core.H5PageImpl",
            "com.alipay.mobile.h5container.core.H5PageImpl",
    };

    private SesameSportsProbe() {
    }

    public static void install(ClassLoader classLoader) {
        // 先复用 WebViewBridge 的容器登记能力, 保证 evaluate 能 unwrap 到内层 WebView
        WebViewBridge.installH5Container(classLoader);
        // 标准 WebView 构造登记: 任何子类构造都会调父类构造, 支付宝自研 H5WebView 也能被登记
        try {
            WebViewBridge.install(Class.forName("android.webkit.WebView", false, classLoader));
        } catch (Throwable ignored) {
        }
        for (String name : H5_CLASSES) {
            try {
                Class<?> clazz = Class.forName(name, false, classLoader);
                hookLoadUrl(clazz);
            } catch (Throwable ignored) {
            }
        }
        try {
            Class<?> webView = Class.forName("android.webkit.WebView", false, classLoader);
            hookLoadUrl(webView);
        } catch (Throwable ignored) {
        }
        Log.sports("体育游乐记🔬 取证 hook 已安装");
    }

    private static void hookLoadUrl(final Class<?> clazz) {
        synchronized (INSTALLED) {
            if (!INSTALLED.add(clazz.getName())) {
                return;
            }
        }
        try {
            XposedBridge.hookAllMethods(clazz, "loadUrl", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    try {
                        Object target = param.thisObject;
                        String url = (param.args != null && param.args.length > 0 && param.args[0] != null)
                                ? String.valueOf(param.args[0]) : "";
                        if (url.startsWith("javascript:")) {
                            // Nebula 往页面注入的原生脚本, 这是复刻环境的关键原料; 原始 dump 默认关闭
                            if (LOG_RAW_SCRIPT) {
                                String body = url.length() > 4000 ? url.substring(0, 4000) : url;
                                Log.sports("体育游乐记🔬 [注入脚本] " + clazz.getSimpleName() + " | " + body);
                            }
                            return;
                        }
                        if (url.startsWith("http://") || url.startsWith("https://")
                                || url.startsWith("file://")) {
                            if (isTargetPage(url)) {
                                scheduleDump(target, url);
                            }
                        }
                    } catch (Throwable ignored) {
                    }
                }
            });
            Log.debug("[" + TAG + "] loadUrl hook 已安装: " + clazz.getName());
        } catch (Throwable t) {
            Log.err(TAG, "probe loadUrl hook err:" + clazz.getName(), t);
        }
    }

    private static void scheduleDump(final Object target, final String url) {
        synchronized (DUMPED_URLS) {
            if (!DUMPED_URLS.add(url)) {
                return;
            }
        }
        if (SCHEDULED.incrementAndGet() > MAX_SCHEDULE) {
            return;
        }
        new Handler(Looper.getMainLooper()).postDelayed(() -> dump(target, url), 5000L);
    }

    private static void dump(final Object target, final String url) {
        Log.sports("体育游乐记🔬 取证页面: " + url);
        boolean ok = WebViewBridge.evaluate(target, JS, new WebViewBridge.ResultHandler() {
            @Override
            public void onResult(String value) {
                try {
                    if (value == null || value.length() < 8) {
                        Log.sports("体育游乐记🔬 取证返回空, 稍后重试");
                        return;
                    }
                    writeChunks(decode(value));
                } catch (Throwable t) {
                    Log.err(TAG, "取证结果处理失败", t);
                }
            }
        });
        if (!ok) {
            Log.sports("体育游乐记🔬 取证提交失败: "
                    + (target == null ? "null" : target.getClass().getName()));
        }
    }

    /** 标准 WebView 的 evaluateJavascript 返回的是 JSON 字符串(带外层引号), 这里还原。 */
    private static String decode(String value) {
        String v = value.trim();
        if (v.startsWith("\"") && v.endsWith("\"")) {
            try {
                JSONArray arr = new JSONArray("[" + v + "]");
                String d = arr.getString(0);
                if (d != null && !d.isEmpty()) {
                    return d;
                }
            } catch (Throwable ignored) {
            }
        }
        return value;
    }

    private static void writeChunks(String value) {
        Log.sports("体育游乐记🔬 ===== JSAPI 环境快照开始 =====");
        int len = value.length();
        int idx = 0;
        int chunk = 2800;
        int part = 1;
        while (idx < len) {
            int end = Math.min(len, idx + chunk);
            if (LOG_RAW_SCRIPT) {
                Log.sports("体育游乐记🔬 [快照 " + part + "] " + value.substring(idx, end));
            }
            idx = end;
            part++;
        }
        Log.sports("体育游乐记🔬 ===== JSAPI 环境快照结束 (共 " + len + " 字, " + (part - 1) + " 段) =====");
    }

    private static final String JS =
            "(function(){"
            + "var r={};"
            + "r.href=location.href;"
            + "try{var c=document.cookie;"
            + " var m=c.match(/(?:^|;\\s*)cna=([^;]+)/i);"
            + " r.cna=m?m[1]:('len='+c.length+'_head='+c.substring(0,140));"
            + "}catch(e){r.cna='err:'+e;}"
            + "function scan(o,name){"
            + " var out=[];"
            + " if(o===undefined||o===null)return out;"
            + " try{var ks=Object.keys(o);"
            + "  for(var i=0;i<ks.length&&out.length<25;i++){"
            + "   var k=ks[i];var v;try{v=o[k];}catch(e){continue;}"
            + "   if(typeof v==='string'&&v.length<80){"
            + "    if(/uid|ali|cn|nick|user|login/i.test(k)||/^tKYi0HC4r4591w-bD3CjTg/.test(v)||/^\\d{8,}$/.test(v)){"
            + "     out.push(name+'.'+k+'='+v);"
            + "    }"
            + "   }"
            + "  }"
            + " }catch(e){out.push(name+'.err='+e);}"
            + " return out;"
            + "}"
            + "r.fromAplus=scan(window.aplus,'aplus');"
            + "r.fromGoldlog=scan(window.goldlog,'goldlog');"
            + "r.fromAP=scan(window._AP,'_AP');"
            + "r.fromAp=scan(window.ap,'ap');"
            + "r.fromAliJS=scan((window.AlipayJSBridge&&window.AlipayJSBridge.my),'my');"
            + "var g={};"
            + "['spUidMatch','uidaplus','aliuid','userId','_gr_uid_','g_SPM','nick','aplus_uid'].forEach(function(k){"
            + " try{var v=window[k];if(v!==undefined&&v!==null){"
            + "  g[k]=(typeof v==='string'&&v.length<120)?v:JSON.stringify(v).substring(0,120);}}catch(e){}"
            + "});"
            + "r.globals=g;"
            + "return JSON.stringify(r);"
            + "})()";
}
