# Native JS bridge must keep annotated methods.
-keepclassmembers class com.workbuddy.audiobook.MainActivity$Bridge {
    @android.webkit.JavascriptInterface <methods>;
}
