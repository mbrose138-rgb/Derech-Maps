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
