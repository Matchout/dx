# WebView resolves the legacy bridge method by its Java name at runtime.
-keepclassmembers class com.dcard.lite.MainActivity$NativeBridge {
    @android.webkit.JavascriptInterface public void postMessage(java.lang.String);
}
-keepattributes RuntimeVisibleAnnotations
