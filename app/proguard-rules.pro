# OkHttp ships its own consumer rules; these only silence optional platform classes.
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# The Mermaid page talks to the app through @JavascriptInterface methods, which R8 must not rename or remove.
-keepclassmembers class com.sanatanai.android.ui.markdown.DiagramBridge {
    @android.webkit.JavascriptInterface <methods>;
}

# The chat page's bridge, for the same reason.
-keepclassmembers class com.sanatanai.android.ui.markdown.ChatBridge {
    @android.webkit.JavascriptInterface <methods>;
}
