# Keep rules for R8 code shrinking. Anything reached from native code (JNI), by name from
# the manifest or through reflection must stay as it is.

# LibretroDroid: the native emulator layer calls back into these classes by name.
-keep class com.swordfish.libretrodroid.** { *; }
-keepclasseswithmembernames class * { native <methods>; }

# WebRTC (casting and friends' fast lane): large JNI surface, called from native code.
-keep class org.webrtc.** { *; }
-dontwarn org.webrtc.**

# Google Cast: the options provider is named in the manifest and created by reflection.
-keep class com.burningdisk.app.cast.CastOptionsProvider { *; }
-keep class * implements com.google.android.gms.cast.framework.OptionsProvider { <init>(); *; }

# kotlinx.serialization: library, settings and layout files keep their field names.
-keepattributes *Annotation*, InnerClasses, Signature, EnclosingMethod
-keepclassmembers @kotlinx.serialization.Serializable class com.burningdisk.app.** {
    *** Companion;
    *** INSTANCE;
    kotlinx.serialization.KSerializer serializer(...);
    <fields>;
}
-keepclasseswithmembers class com.burningdisk.app.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.burningdisk.app.**$$serializer { *; }

# Enums are saved by name (settings, sort order, backgrounds): keep their names stable.
-keepclassmembers enum com.burningdisk.app.** { <fields>; public static **[] values(); public static ** valueOf(java.lang.String); }

# Crash reports in Play Console stay readable with the mapping file; keep line numbers.
-keepattributes SourceFile, LineNumberTable
-renamesourcefileattribute SourceFile

# Archive readers (zip/7z/rar import and xdelta/xz patches). Kept whole: small, and some
# formats are found by name at runtime.
-keep class org.apache.commons.compress.** { *; }
-keep class com.github.junrar.** { *; }
-keep class org.tukaani.xz.** { *; }
-dontwarn org.apache.commons.compress.**
-dontwarn org.slf4j.**
-dontwarn org.brotli.**
-dontwarn com.github.luben.zstd.**
-dontwarn org.objectweb.asm.**
