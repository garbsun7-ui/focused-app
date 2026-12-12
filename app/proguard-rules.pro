-keepattributes JavascriptInterface
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
-keep class com.garbsun.focused.MainActivity$FocusBridge { *; }
-dontwarn com.google.android.gms.**
