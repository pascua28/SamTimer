# Full R8 shrinking & optimization for smallest release APK
-repackageclasses
-allowaccessmodification
-overloadaggressively

# Shizuku API & Binder IPC
-keep class rikka.shizuku.** { *; }
-keep class moe.shizuku.** { *; }
-dontwarn rikka.shizuku.**
-dontwarn moe.shizuku.**

# AIDL interfaces used across process boundary with Shizuku UserService
-keep class com.roottimer.app.IRootService { *; }
-keep class com.roottimer.app.IRootService$* { *; }
-keep class com.roottimer.app.IRootCallback { *; }
-keep class com.roottimer.app.IRootCallback$* { *; }

# Shizuku UserService is instantiated reflectively via its (Context) constructor
-keep class com.roottimer.app.RootService {
    public <init>(android.content.Context);
    public void destroy();
    public *;
}

# Android components
-keep class com.roottimer.app.RootAndroidService { *; }
-keep class com.roottimer.app.BootReceiver { *; }
-keep class com.roottimer.app.MainActivity { *; }

# WorkManager Workers instantiated reflectively via (Context, WorkerParameters)
-keep class com.roottimer.app.ShizukuWaitWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
-keep class com.roottimer.app.AutoRootWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}

# Strip verbose debug logging in release
-assumenosideeffects class android.util.Log {
    public static int d(...);
    public static int v(...);
}
