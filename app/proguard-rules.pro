# BiliPai release R8 configuration.
# Keep the configuration intentionally minimal so R8 can shrink, optimize and
# obfuscate all statically reachable app and library code.

# Runtime reflection metadata used by Retrofit/kotlinx.serialization and
# framework callbacks. These preserve metadata only; they do not keep classes.
-keepattributes Signature
-keepattributes *Annotation*
-keepattributes InnerClasses,EnclosingMethod
-keepattributes SourceFile,LineNumberTable

# 历史校验异常记录涉及的两个文件类暂时退出水平类合并。
# 这是兼容隔离，不代表已确认它们是生成错误字节码的根因。
# 只约束两个类的优化边界；不保留全部成员，静态方法仍可裁剪、混淆和优化。
# 避免为单个卡片路径全局关闭类合并。
-keep,allowshrinking,allowobfuscation class com.android.purebilibili.feature.home.components.cards.VideoCardKt
-keep,allowshrinking,allowobfuscation class androidx.compose.foundation.text.HeightInLinesModifierKt

# 调度器的 API 34 分支与缺失 API 回退必须留在独立方法边界内。
# 仅保护访问器和命名空间入口；同文件内的任务查询、错误说明等辅助方法可继续优化。
-keep,allowshrinking,allowobfuscation class androidx.work.impl.background.systemjob.JobSchedulerExtKt {
    public static android.app.job.JobScheduler getWmJobScheduler(android.content.Context);
}
-keep,allowshrinking,allowobfuscation class androidx.work.impl.background.systemjob.JobScheduler34 {
    public android.app.job.JobScheduler forNamespace(android.app.job.JobScheduler);
}
-keepclassmembers,allowshrinking,allowobfuscation class androidx.work.impl.background.systemjob.SystemJobScheduler {
    public static void cancelAllInAllNamespaces(android.content.Context);
}

# Optional classes referenced by third-party libraries on specific code paths.
# Consumer rules supplied by each dependency remain authoritative.
-dontwarn javax.annotation.**
-dontwarn org.jetbrains.annotations.**
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn dev.chrisbanes.haze.**
-dontwarn io.github.alexzhirkevich.cupertino.**
-dontwarn androidx.room.paging.**
-dontwarn androidx.media3.**
-dontwarn coil3.**
-dontwarn com.google.zxing.**
-dontwarn org.fourthline.cling.**
-dontwarn javax.enterprise.context.**
-dontwarn javax.inject.**
-dontwarn org.seamless.**

# slf4j-api 1.7.x (pulled in transitively by readability4j) looks up its logging
# binding reflectively from LoggerFactory's static initializer. This app bundles
# no binding, so SLF4J deliberately falls back to the NOP logger; tell R8 that the
# absent binding class is expected instead of keeping a dead implementation.
-dontwarn org.slf4j.impl.StaticLoggerBinder

# WebView JavaScript bridges are discovered by annotation at runtime.
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
# Loaded by name; the superclass and callback entry points are supplied by the ROM.
-keep class com.android.purebilibili.feature.video.OplusAnimationCallbackBridge { *; }
-dontwarn com.oplus.animation.OplusViewSeamless
-dontwarn com.oplus.animation.OplusViewSeamless$AnimationCallback

# v0.9.x MaterialKolor 反射平台类在 AGP R8 下缺失告警，安全忽略
-dontwarn com.materialkolor.scheme.DynamicScheme
-dontwarn com.materialkolor.scheme.DynamicScheme$Platform

# blpal 放置游戏 C++/JNI 数值引擎：external 方法名必须与 native-lib.cpp 的
# Java_... 符号一致，禁止 R8 重命名；GameBridge 的 @JavascriptInterface 由上方规则保护。
-keep class com.android.purebilibili.core.nativebridge.GameMath {
    native <methods>;
    public *;
}
-keep class com.android.purebilibili.core.nativebridge.GameBridge { public *; }

# blpal 性能热点原生引擎：external 方法名必须与 native-lib.cpp 的 Java_... 符号一致，禁止 R8 重命名。
-keep class com.android.purebilibili.core.nativebridge.NativeCore {
    native <methods>;
    public *;
}
