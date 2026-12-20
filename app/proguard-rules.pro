# Keep GeckoView classes & native JNI entrypoints under R8
-keep class org.mozilla.geckoview.** { *; }
-dontwarn org.mozilla.geckoview.**
-keepattributes *Annotation*

# Strip verbose/debug/info logging in release builds so no URLs/titles/telemetry leak to logcat
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
    public static int i(...);
}
