# Keep Android components & widgets
-keep class com.fckcensor.yam3.MainActivity { *; }
-keep class com.fckcensor.yam3.PlaybackService { *; }
-keep class com.fckcensor.yam3.AuralisWidgetProvider { *; }

# Keep Media3 / ExoPlayer classes instantiated via reflection
-keep class androidx.media3.** { *; }
-dontwarn androidx.media3.**

# OkHttp / Okio
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# Coil & Compose
-dontwarn coil.**
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
