# XMusic Release R8/ProGuard 规则

# 保留行号与混淆映射还原所需属性
-keepattributes SourceFile,LineNumberTable,*Annotation*,Signature,InnerClasses,EnclosingMethod
-renamesourcefileattribute SourceFile

# 保活 Android 组件（Activity / Service / BroadcastReceiver / AppWidgetProvider）
-keep public class * extends android.appwidget.AppWidgetProvider
-keep public class * extends android.content.BroadcastReceiver
-keep public class * extends android.app.Service

# 保活 kotlinx.serialization 伴生对象与序列化器
-keepattributes RuntimeVisibleAnnotations,AnnotationDefault
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class * {
    public static kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.xmusic.**$$serializer { *; }
-keepclassmembers class com.xmusic.** {
    *** Companion;
}

# 保活 QuickJS JNI 绑定（避免跨边界反射/原生回调丢失）
-keep class com.dokar.quickjs.** { *; }

# 保留 SentryNonFatalQuotaGuard 按类名过滤的外部网络/播放噪音异常名，防止 Release R8 混淆导致守卫失效
-keepnames class androidx.media3.datasource.HttpDataSource$HttpDataSourceException
-keepnames class androidx.media3.datasource.HttpDataSource$InvalidResponseCodeException
-keepnames class androidx.media3.exoplayer.source.UnrecognizedInputFormatException
-keepnames class io.ktor.client.plugins.HttpRequestTimeoutException
-keepnames class io.ktor.client.network.sockets.ConnectTimeoutException
-keepnames class io.ktor.client.plugins.ResponseException
-keepnames class io.ktor.client.plugins.ClientRequestException
-keepnames class io.ktor.client.plugins.ServerResponseException

# Release 构建剥离调试日志调用（保留 w / e）
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
}
