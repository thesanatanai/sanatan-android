# OkHttp ships its own consumer rules; these only silence optional platform classes.
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# The reply page talks to the app through @JavascriptInterface methods, which R8 must not rename or remove.
-keepclassmembers class com.sanatanai.main.ui.markdown.ChatBridge {
    @android.webkit.JavascriptInterface <methods>;
}
