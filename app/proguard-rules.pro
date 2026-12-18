# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.kts.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# WEB_REMIX Streaming - WebView JavaScript interfaces
-keepclassmembers class iad1tya.echo.music.utils.sabr.EjsNTransformSolver$SolverWebView {
    @android.webkit.JavascriptInterface public *;
}
-keepclassmembers class iad1tya.echo.music.utils.cipher.CipherWebView {
    @android.webkit.JavascriptInterface public *;
}
-keepclassmembers class iad1tya.echo.music.utils.potoken.PoTokenWebView {
    @android.webkit.JavascriptInterface public *;
}
-keepclassmembers class iad1tya.echo.music.ui.screens.LoginSessionBridge {
    @android.webkit.JavascriptInterface public *;
}

# Keep streaming utility classes
-keep class iad1tya.echo.music.utils.cipher.** { *; }
-keep class iad1tya.echo.music.utils.sabr.** { *; }
-keep class iad1tya.echo.music.utils.potoken.** { *; }

# Keep coroutine continuation for WebView callbacks
-keepclassmembers class * {
    void resume(...);
    void resumeWithException(...);
}

# If your project uses WebView with JS, uncomment the following
# and specify the fully qualified class name to the JavaScript interface
# class:
#-keepclassmembers class fqcn.of.javascript.interface.for.webview {
#   public *;
#}

# Uncomment this to preserve the line number information for
# debugging stack traces.
#-keepattributes SourceFile,LineNumberTable

# If you keep the line number information, uncomment this to
# hide the original source file name.
#-renamesourcefileattribute SourceFile

## Kotlin Serialization
# Keep `Companion` object fields of serializable classes.
# This avoids serializer lookup through `getDeclaredClasses` as done for named companion objects.
-if @kotlinx.serialization.Serializable class **
-keepclasseswithmembers class <1> {
    static <1>$Companion Companion;
}

# Keep `serializer()` on companion objects (both default and named) of serializable classes.
-if @kotlinx.serialization.Serializable class ** {
    static **$* *;
}
-keepclasseswithmembers class <2>$<3> {
    kotlinx.serialization.KSerializer serializer(...);
}

# Keep `INSTANCE.serializer()` of serializable objects.
-if @kotlinx.serialization.Serializable class ** {
    public static ** INSTANCE;
}
-keepclasseswithmembers class <1> {
    public static <1> INSTANCE;
    kotlinx.serialization.KSerializer serializer(...);
}

# @Serializable and @Polymorphic are used at runtime for polymorphic serialization.
-keepattributes RuntimeVisibleAnnotations,AnnotationDefault

-dontwarn javax.servlet.ServletContainerInitializer
-dontwarn org.bouncycastle.jsse.BCSSLParameters
-dontwarn org.bouncycastle.jsse.BCSSLSocket
-dontwarn org.bouncycastle.jsse.provider.BouncyCastleJsseProvider
-dontwarn org.conscrypt.Conscrypt$Version
-dontwarn org.conscrypt.Conscrypt
-dontwarn org.conscrypt.ConscryptHostnameVerifier
-dontwarn org.openjsse.javax.net.ssl.SSLParameters
-dontwarn org.openjsse.javax.net.ssl.SSLSocket
-dontwarn org.openjsse.net.ssl.OpenJSSE
-dontwarn org.slf4j.impl.StaticLoggerBinder

## Rules for PipePipeExtractor (SimpMusic's NewPipeExtractor fork — package renamed to dev.maxrave.pipepipe)
-keep class dev.maxrave.pipepipe.extractor.services.youtube.protos.** { *; }
-keep class dev.maxrave.pipepipe.extractor.timeago.patterns.** { *; }
-keep class org.mozilla.javascript.** { *; }
-keep class org.mozilla.javascript.engine.** { *; }
-dontwarn org.mozilla.javascript.JavaToJSONConverters
-dontwarn org.mozilla.javascript.tools.**
-keep class javax.script.** { *; }
-dontwarn javax.script.**
-keep class jdk.dynalink.** { *; }
-dontwarn jdk.dynalink.**

## Logging (does not affect Timber)
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
    ## Leave in release builds
    #public static int i(...);
    #public static int w(...);
    #public static int e(...);
}

# Generated automatically by the Android Gradle plugin.
-dontwarn java.beans.BeanDescriptor
-dontwarn java.beans.BeanInfo
-dontwarn java.beans.IntrospectionException
-dontwarn java.beans.Introspector
-dontwarn java.beans.PropertyDescriptor

# Keep all classes within the kuromoji package
-keep class com.atilika.kuromoji.** { *; }

## Queue Persistence Rules
# Keep queue-related classes to prevent serialization issues in release builds
-keep class iad1tya.echo.music.models.PersistQueue { *; }
-keep class iad1tya.echo.music.models.PersistPlayerState { *; }
-keep class iad1tya.echo.music.models.PersistOfflineSwap { *; }
-keep class iad1tya.echo.music.models.PersistOfflineSwapProgress { *; }
-keep class iad1tya.echo.music.models.QueueData { *; }
-keep class iad1tya.echo.music.models.QueueType { *; }
-keep class iad1tya.echo.music.models.QueueType$* { *; }
-keep class iad1tya.echo.music.models.QueueData$* { *; }
-keep class iad1tya.echo.music.playback.queues.** { *; }
# Row 345: the SONGS inside the saved queue. Java serialization writes the CLASS NAME into
# persistent_queue.data; without this R8 renamed MediaMetadata (and Artist/Album) differently in every
# build ("InvalidClassException: n87; class invalid for deserialization" in the beta4 log), so every app
# update threw the saved queue away. Names and fields pinned; serialVersionUID is already pinned in code.
-keep class iad1tya.echo.music.models.MediaMetadata { *; }
-keep class iad1tya.echo.music.models.MediaMetadata$* { *; }
-keep class iad1tya.echo.music.models.QueueData$* { *; }
-keep class iad1tya.echo.music.models.QueueType$* { *; }

# Keep serialization members for queue persistence
-keepclassmembers class * implements java.io.Serializable {
    static final long serialVersionUID;
    private static final java.io.ObjectStreamField[] serialPersistentFields;
    !static !transient <fields>;
    private void writeObject(java.io.ObjectOutputStream);
    private void readObject(java.io.ObjectInputStream);
    java.lang.Object writeReplace();
    java.lang.Object readResolve();
}

## UCrop Rules
-dontwarn com.yalantis.ucrop**
-keep class com.yalantis.ucrop** { *; }
-keep interface com.yalantis.ucrop** { *; }

## Google Cast Rules
-keep class iad1tya.echo.music.cast.** { *; }
-keep class com.google.android.gms.cast.** { *; }
-keep class androidx.mediarouter.** { *; }

## JSoup re2j optional dependency
-dontwarn com.google.re2j.**

# Vibra fingerprint library
-keep class iad1tya.echo.music.recognition.VibraSignature { *; }
-keepclassmembers class iad1tya.echo.music.recognition.VibraSignature {
    native <methods>;
}

## Kotlin Reflection Fix
-keep class kotlin.Metadata { *; }
-keep class kotlin.reflect.** { *; }
-dontwarn kotlin.reflect.**

## Ktor Serialization
-keep class io.ktor.** { *; }
-keepclassmembers class io.ktor.** { *; }
-dontwarn io.ktor.**

## Shazam Models
-keep class com.music.shazamkit.models.** { *; }
-keepclassmembers class com.music.shazamkit.models.** {
    *;
}

## Kotlinx Serialization
-keepattributes *Annotation*
-keepclassmembers class com.music.shazamkit.models.** {
    *** Companion;
}
-keepclasseswithmembers class com.music.shazamkit.models.** {
    kotlinx.serialization.KSerializer serializer(...);
}

## Listen Together Serialization
-keep class iad1tya.echo.music.listentogether.** { *; }
-keepclassmembers class iad1tya.echo.music.listentogether.** {
    *;
}
-keepclassmembers class iad1tya.echo.music.listentogether.** {
    *** Companion;
}
-keepclasseswithmembers class iad1tya.echo.music.listentogether.** {
    kotlinx.serialization.KSerializer serializer(...);
}

## ffmpeg-kit (com.antonkarpenko:ffmpeg-kit-audio): its native code calls these back by name over JNI
## (log, statistics, safOpen, safClose; class names in libffmpegkit.so). The old com.arthenica AAR shipped
## these as consumer rules; the replacement AAR ships none, so R8 would strip or rename them in release.
-keep class com.antonkarpenko.ffmpegkit.FFmpegKitConfig {
    native <methods>;
    void log(long, int, byte[]);
    void statistics(long, int, float, float, long, double, double, double);
    int safOpen(int);
    int safClose(int);
}
-keep class com.antonkarpenko.ffmpegkit.AbiDetect {
    native <methods>;
}


## Row 1691 («Similitud por sonido»): LiteRT (com.google.ai.edge.litert). Its AARs ship consumer rules for the classes they
## annotate (@UsedByReflection / @UsedByNative); its native code may still reach the Java side by class name, so the classic
## interpreter package and the LiteRT API are kept whole (≈165 KB of classes). [NO VERIFICADO en release] until a minified
## build runs the analysis once.
-keep class org.tensorflow.lite.** { *; }
-keep class com.google.ai.edge.litert.** { *; }
