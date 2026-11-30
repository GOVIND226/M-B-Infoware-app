# Targeted R8 / ProGuard rules for M B Infoware

# Keep Firestore / JSON DTO models annotated with @Keep and their fields/constructors
-keep @androidx.annotation.Keep class com.mbinfoware.app.** { *; }
-keepclassmembers class com.mbinfoware.app.data.model.** { *; }
-keepclassmembers class com.mbinfoware.app.data.remoteconfig.** { *; }

# Keep Kotlinx Serialization / Firebase AI reflection metadata
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod

# Strip debug/verbose Logcat calls from production release builds
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
}
