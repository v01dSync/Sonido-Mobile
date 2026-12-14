-keep class uniffi.sonido_core.** { *; }
-keep class com.sun.jna.** { *; }
-dontwarn com.sun.jna.**
-keepattributes *Annotation*
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
