# Keep ViewModel constructor used by LauncherViewModelFactory
-keepclassmembers class com.minimaltv.launcher.ui.LauncherViewModel {
    <init>(...);
}

# Strip verbose/debug/info logs from release builds
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
    public static int i(...);
}

# Strip Kotlin coroutine debug metadata in release builds
-assumenosideeffects class kotlinx.coroutines.DebugKt {
    boolean getDEBUG() return false;
    boolean getRECOVER_STACK_TRACES() return false;
}
