# Derech release build rules.
-keep class com.rosestudios.derech.** { *; }
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod, SourceFile, LineNumberTable

# MapLibre uses JNI and reflection
-keep class org.maplibre.** { *; }
-dontwarn org.maplibre.**
-dontwarn com.google.gson.**
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.**

# Offline routing (Valhalla JNI + Moshi reflection on its models)
-keep class com.valhalla.** { *; }
-keep class com.osrm.** { *; }
-keep class kotlin.Metadata { *; }
-keep class kotlin.reflect.** { *; }
-dontwarn com.valhalla.**
-dontwarn com.osrm.**
-dontwarn kotlin.reflect.**
