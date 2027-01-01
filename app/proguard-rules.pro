# Keep GeckoView classes & native JNI entrypoints under R8
-keep class org.mozilla.geckoview.** { *; }
-keep class com.etched.browser.browser.blocker.WebsiteBlockerNative {
    native <methods>;
}
-keep class org.mozilla.gecko.WebAuthnCredentialManager { *; }
-keep class org.mozilla.gecko.WebAuthnCredentialManager$* { *; }
-keepnames class com.google.android.gms.fido.** implements android.os.Parcelable
-keepclassmembers class com.google.android.gms.fido.** implements android.os.Parcelable {
    static android.os.Parcelable$Creator CREATOR;
}
-dontwarn org.mozilla.geckoview.**
-keepattributes *Annotation*

# Strip verbose/debug/info logging in release builds so no URLs/titles/telemetry leak to logcat
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
    public static int i(...);
}
