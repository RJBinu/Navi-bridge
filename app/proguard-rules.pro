# NavBridge R8 / ProGuard optimization rules

# Preserve Huawei Wear Engine SDK & HMS Task callbacks / AIDL Binder IPC interfaces
-keep class com.huawei.wearengine.** { *; }
-keep interface com.huawei.wearengine.** { *; }
-keep class com.huawei.hmf.tasks.** { *; }
-keep interface com.huawei.hmf.tasks.** { *; }
-dontwarn com.huawei.wearengine.**
-dontwarn com.huawei.hms.**

# Keep AndroidManifest-declared services and providers
-keep class com.example.NavListenerService { *; }
-keep class com.example.RelayTileService { *; }
-keep class androidx.core.content.FileProvider { *; }

# Keep Parcelable & Binder stubs used by Wear Engine IPC
-keepclassmembers class * implements android.os.Parcelable {
    public static final ** CREATOR;
}
-keepclassmembers class * implements android.os.IInterface { *; }

# Strip verbose debug log calls in shrunk builds (errors/warnings preserved)
-assumenosideeffects class android.util.Log {
    public static int d(...);
    public static int v(...);
}
