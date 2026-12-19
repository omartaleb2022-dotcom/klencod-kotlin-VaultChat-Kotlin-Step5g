package com.vaultchat.app.web

import android.content.Intent
import android.net.Uri
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import com.vaultchat.app.Config
import com.vaultchat.app.MainActivity

class VaultWebViewClient(
    private val act: MainActivity,
    private val assets: AssetServer
) : WebViewClient() {

    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
        assets.handle(request)

    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
        route(request.url)

    @Deprecated("legacy")
    @Suppress("DEPRECATION")
    override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean = route(Uri.parse(url))

    /** true = تم التعامل معه خارج التطبيق (أو حُجب)، false = يبقى داخل الـ WebView */
    private fun route(u: Uri): Boolean {
        val scheme = u.scheme?.lowercase() ?: return true
        if ((scheme == "https") && u.host == Config.HOST) return false
        if (scheme == "about" || scheme == "blob" || scheme == "javascript") return false
        act.openExternal(u.toString())
        return true
    }

    override fun onPageStarted(view: WebView, url: String?, favicon: android.graphics.Bitmap?) {
        super.onPageStarted(view, url, favicon)
        if (url != null && url.startsWith(Config.ORIGIN)) act.injectNative()
    }

    override fun onPageFinished(view: WebView, url: String?) {
        super.onPageFinished(view, url)
        if (url != null && url.startsWith(Config.ORIGIN)) {
            act.injectNative()
            act.onPageReady()
        }
    }

    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
        act.onRendererGone()
        return true
    }
}
