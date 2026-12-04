# libXray / gobind
-keep class go.** { *; }
-keep class libXray.** { *; }
-keep class hev.htproxy.** { *; }

# Kotlinx serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.aetherproxy.app.**$$serializer { *; }
-keepclassmembers class com.aetherproxy.app.** {
    *** Companion;
}
-keepclasseswithmembers class com.aetherproxy.app.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# OkHttp
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# JNI / reflection entry points that must survive R8
-keep class com.tencent.mmkv.** { *; }
-keep class com.aetherproxy.app.service.** { *; }
-keep class com.aetherproxy.app.tile.** { *; }
-keep class com.aetherproxy.app.work.** { *; }
-keepclassmembers enum * { public static **[] values(); public static ** valueOf(java.lang.String); }
-dontwarn go.**
-dontwarn libXray.**
