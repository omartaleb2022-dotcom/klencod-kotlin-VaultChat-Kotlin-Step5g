# الجسر يُستدعى من JavaScript بالاسم
-keepclassmembers class com.vaultchat.app.bridge.VaultNative {
    @android.webkit.JavascriptInterface <methods>;
}
-keepattributes JavascriptInterface
