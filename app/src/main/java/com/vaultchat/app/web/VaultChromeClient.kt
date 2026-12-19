package com.vaultchat.app.web

import android.Manifest
import android.app.Dialog
import android.graphics.Bitmap
import android.net.Uri
import android.os.Message
import android.util.Log
import android.view.View
import android.webkit.ConsoleMessage
import android.webkit.GeolocationPermissions
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import androidx.appcompat.app.AlertDialog
import com.vaultchat.app.BuildConfig
import com.vaultchat.app.Config
import com.vaultchat.app.MainActivity
import com.vaultchat.app.R

class VaultChromeClient(private val act: MainActivity) : WebChromeClient() {

    // ---------- كاميرا / مايك (getUserMedia) ----------
    override fun onPermissionRequest(request: PermissionRequest) {
        if (request.origin.host != Config.HOST) { request.deny(); return }
        val map = LinkedHashMap<String, String>() // web resource -> android permission
        for (r in request.resources) when (r) {
            PermissionRequest.RESOURCE_VIDEO_CAPTURE -> map[r] = Manifest.permission.CAMERA
            PermissionRequest.RESOURCE_AUDIO_CAPTURE -> map[r] = Manifest.permission.RECORD_AUDIO
        }
        if (map.isEmpty()) { request.deny(); return }
        act.requestPerms(map.values.toList()) {
            val ok = map.filter { act.has(it.value) }.keys.toTypedArray()
            if (ok.isEmpty()) request.deny() else request.grant(ok)
        }
    }

    // ---------- الموقع (الأشخاص القريبون) ----------
    override fun onGeolocationPermissionsShowPrompt(origin: String, callback: GeolocationPermissions.Callback) {
        if (!origin.contains(Config.HOST)) { callback.invoke(origin, false, false); return }
        act.requestPerms(listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)) {
            val ok = act.has(Manifest.permission.ACCESS_FINE_LOCATION) || act.has(Manifest.permission.ACCESS_COARSE_LOCATION)
            callback.invoke(origin, ok, false)
        }
    }

    // ---------- اختيار الملفات ----------
    override fun onShowFileChooser(
        webView: WebView, callback: ValueCallback<Array<Uri>>, params: FileChooserParams
    ): Boolean {
        act.showFileChooser(callback, params)
        return true
    }

    // ---------- ملء الشاشة (فيديو / requestFullscreen) ----------
    override fun onShowCustomView(view: View, callback: CustomViewCallback) = act.showCustomView(view, callback)
    override fun onHideCustomView() = act.hideCustomView()
    override fun getDefaultVideoPoster(): Bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)

    // ---------- target=_blank / window.open ----------
    override fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message): Boolean {
        val tmp = WebView(act)
        var done = false
        fun go(url: String?) {
            if (done || url.isNullOrBlank() || url == "about:blank") return
            done = true
            act.openExternal(url)
            tmp.post { tmp.stopLoading(); tmp.destroy() }
        }
        tmp.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(v: WebView, r: android.webkit.WebResourceRequest): Boolean {
                go(r.url.toString()); return true
            }
            override fun onPageStarted(v: WebView, url: String?, f: Bitmap?) { go(url) }
        }
        (resultMsg.obj as WebView.WebViewTransport).webView = tmp
        resultMsg.sendToTarget()
        return true
    }

    // ---------- alert / confirm / prompt ----------
    override fun onJsAlert(view: WebView, url: String?, message: String?, result: JsResult): Boolean {
        if (act.isFinishing) { result.cancel(); return true }
        AlertDialog.Builder(act).setMessage(message)
            .setPositiveButton(R.string.ok) { _, _ -> result.confirm() }
            .setOnCancelListener { result.cancel() }.show()
        return true
    }

    override fun onJsConfirm(view: WebView, url: String?, message: String?, result: JsResult): Boolean {
        if (act.isFinishing) { result.cancel(); return true }
        AlertDialog.Builder(act).setMessage(message)
            .setPositiveButton(R.string.ok) { _, _ -> result.confirm() }
            .setNegativeButton(R.string.cancel) { _, _ -> result.cancel() }
            .setOnCancelListener { result.cancel() }.show()
        return true
    }

    override fun onJsPrompt(view: WebView, url: String?, message: String?, defaultValue: String?, result: JsPromptResult): Boolean {
        if (act.isFinishing) { result.cancel(); return true }
        val input = EditText(act).apply { setText(defaultValue ?: "") }
        AlertDialog.Builder(act).setMessage(message).setView(input)
            .setPositiveButton(R.string.ok) { _, _ -> result.confirm(input.text.toString()) }
            .setNegativeButton(R.string.cancel) { _, _ -> result.cancel() }
            .setOnCancelListener { result.cancel() }.show()
        return true
    }

    override fun onConsoleMessage(m: ConsoleMessage): Boolean {
        if (BuildConfig.DEBUG) Log.d("VaultWeb", "${m.messageLevel()} ${m.sourceId()}:${m.lineNumber()} ${m.message()}")
        return true
    }
}
