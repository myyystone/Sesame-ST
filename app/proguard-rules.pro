# ============================================================
# 芝麻粒-ST R8 keep 规则（第一版：保守）
# 思路：模块自身代码全部保留原名（不混淆），只让 R8 删无用代码/资源。
# 原因：本模块大量用反射按类名/方法名查（Xposed、配置读写、Jackson），
#       混淆后会找不到导致崩溃。等验证稳定后再逐步放开混淆。
# ============================================================

# 1. 模块自身所有类/接口/方法/字段：保留原名
-keep class io.github.stone.sesame.** { *; }
-keep interface io.github.stone.sesame.** { *; }
-keep enum io.github.stone.sesame.** { *; }

# 2. Xposed 入口（assets/xposed_init 里的类必须保留）
-keep class de.robv.android.xposed.** { *; }
-dontwarn de.robv.android.xposed.**
-keepclassmembers class * implements de.robv.android.xposed.IXposedHookLoadPackage { *; }
-keepclassmembers class * implements de.robv.android.xposed.IXposedHookZygoteInit { *; }
-keepclassmembers class * implements de.robv.android.xposed.IXposedHookInitPackageResources { *; }

# 3. Jackson（配置/实体序列化用注解+反射）
-keep class com.fasterxml.jackson.** { *; }
-dontwarn com.fasterxml.jackson.**
-keepclassmembers class * {
    @com.fasterxml.jackson.annotation.* <fields>;
    @com.fasterxml.jackson.annotation.* <methods>;
}

# 4. WebView 的 JS 接口（@JavascriptInterface 方法不能被改名）
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# 5. 内置 HTTP 服务
-keep class org.nanohttpd.** { *; }
-dontwarn org.nanohttpd.**

# 6. 日志库
-keep class com.elvishew.xlog.** { *; }
-dontwarn com.elvishew.xlog.**

# 7. Lombok 生成的 getter/setter 不删
-keepclassmembers class * {
    @lombok.Generated <methods>;
}

# 8. 关闭部分会干扰反射的优化
-dontoptimize