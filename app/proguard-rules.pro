# Keep GeckoView classes & native JNI entrypoints under R8
-keep class org.mozilla.geckoview.** { *; }
-dontwarn org.mozilla.geckoview.**
-keepattributes *Annotation*
