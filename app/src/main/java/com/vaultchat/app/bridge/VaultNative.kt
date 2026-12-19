package com.vaultchat.app.bridge

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.util.Base64
import android.webkit.JavascriptInterface
import android.webkit.URLUtil
import android.widget.Toast
import com.vaultchat.app.Config
import com.vaultchat.app.MainActivity
import com.vaultchat.app.R
import com.vaultchat.app.notifications.PushTokenStore
import com.vaultchat.app.service.CallForegroundService
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * window.VaultNative — الجسر الذي يتوقعه التطبيق (apkStart / apkChunk / apkInstall)
 * + إشعارات النظام، البصمة، المشاركة، لون الشريط، وتنزيل الملفات.
 * كل دوال @JavascriptInterface تعمل على خيط خلفي، لذا أي عمل على الواجهة يمر عبر runOnUiThread.
 */
class VaultNative(private val act: MainActivity) {

    private val apk = ApkInstaller(act)
    private val bio = Biometrics(act)
    private val io = Executors.newSingleThreadExecutor()

    // ---------------- تحديث APK ----------------
    @JavascriptInterface fun apkStart(name: String) { apk.start(name) }

    @JavascriptInterface fun apkChunk(b64: String): Boolean = apk.chunk(b64)

    @JavascriptInterface fun apkInstall() {
        act.runOnUiThread {
            val msg = when (apk.install()) {
                ApkInstaller.Result.OK -> null
                ApkInstaller.Result.NEED_PERMISSION -> act.getString(R.string.allow_install)
                ApkInstaller.Result.REJECTED -> act.getString(R.string.apk_rejected)
                ApkInstaller.Result.NO_FILE -> act.getString(R.string.download_failed)
            }
            if (msg != null) Toast.makeText(act, msg, Toast.LENGTH_LONG).show()
        }
    }

    // ---------------- الإشعارات ----------------
    @JavascriptInterface fun notifPerm(): String = act.notifState()

    @JavascriptInterface fun notifRequest() { act.runOnUiThread { act.requestNotifPermission() } }

    @JavascriptInterface fun showNotification(id: String, title: String, body: String, tag: String, peer: String, icon: String) {
        AppNotifications.show(act, id, title, body, tag, peer, icon)
    }

    @JavascriptInterface fun notifCancel(tagOrId: String) { AppNotifications.cancel(act, tagOrId) }

    /** رمز FCM يكتبه Web SDK في قاعدة البيانات باستخدام جلسة تسجيل الدخول الحالية. */
    @JavascriptInterface fun pushToken(): String = PushTokenStore.token(act)

    /** خدمة Android الأصلية للمكالمة النشطة؛ تُشغّل بعد نجاح فتح المايك/الكاميرا. */
    @JavascriptInterface fun callForegroundStart(peerName: String, video: Boolean) {
        CallForegroundService.start(act, peerName, video)
    }

    @JavascriptInterface fun callForegroundStop() { CallForegroundService.stop(act) }

    // ---------------- البصمة ----------------
    @JavascriptInterface fun bioAvailable(): Boolean = bio.available()

    @JavascriptInterface fun bioAuth(id: String) { act.runOnUiThread { bio.authenticate(id) } }

    // ---------------- أخرى ----------------
    @JavascriptInterface fun setThemeColor(css: String) {
        val c = try { Color.parseColor(css.trim()) } catch (_: Exception) { return }
        act.runOnUiThread { act.applyThemeColor(c) }
    }

    @JavascriptInterface fun share(title: String, text: String, url: String) {
        val body = listOf(text, url).filter { it.isNotBlank() }.joinToString("\n")
        if (body.isBlank()) return
        act.runOnUiThread {
            val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, body)
                .apply { if (title.isNotBlank()) putExtra(Intent.EXTRA_SUBJECT, title) }
            act.startActivity(Intent.createChooser(send, null))
        }
    }

    @Volatile private var hintName: String? = null
    @Volatile private var hintAt = 0L

    /** الصفحة تعرف اسم الملف (a[download]) قبل أن يصلنا طلب التنزيل */
    @JavascriptInterface fun dlHint(name: String) { hintName = name; hintAt = System.currentTimeMillis() }

    // ---------------- تنزيل blob: (يُستدعى بنونس سري من الواجهة الرئيسية فقط) ----------------
    private class Session(val name: String, val mime: String, val file: File) {
        val out = FileOutputStream(file)
    }

    private val sessions = ConcurrentHashMap<String, Session>()

    @JavascriptInterface fun dlStart(nonce: String): Boolean {
        val s = pendingBlob.remove(nonce) ?: return false
        return try {
            val f = File.createTempFile("dl", ".tmp", act.cacheDir)
            sessions[nonce] = Session(s.first, s.second, f); true
        } catch (_: Exception) { false }
    }

    @JavascriptInterface fun dlChunk(nonce: String, b64: String): Boolean {
        val s = sessions[nonce] ?: return false
        return try { s.out.write(Base64.decode(b64, Base64.DEFAULT)); true } catch (_: Exception) { sessions.remove(nonce); false }
    }

    @JavascriptInterface fun dlEnd(nonce: String, ok: Boolean) {
        val s = sessions.remove(nonce)
        if (s == null) { pendingBlob.remove(nonce); if (!ok) toast(R.string.download_failed); return }
        try { s.out.close() } catch (_: Exception) {}
        io.execute {
            val saved = ok && Downloads.save(act, s.name, s.mime) { o -> s.file.inputStream().use { it.copyTo(o) } }
            s.file.delete()
            toast(if (saved) R.string.saved_to_downloads else R.string.download_failed)
        }
    }

    private val pendingBlob = ConcurrentHashMap<String, Pair<String, String>>()

    // ---------------- DownloadListener ----------------
    fun onDownloadStart(url: String, ua: String?, contentDisposition: String?, mime: String?) {
        val hint = hintName?.takeIf { System.currentTimeMillis() - hintAt < 8000 }
        var name = hint ?: URLUtil.guessFileName(url, contentDisposition, mime)
        when {
            url.startsWith("blob:") -> {
                val nonce = java.util.UUID.randomUUID().toString().replace("-", "")
                pendingBlob[nonce] = name to (mime ?: "application/octet-stream")
                act.runJs(blobJs(url, nonce))
            }
            url.startsWith("data:") -> io.execute {
                try {
                    val head = url.substringBefore(',')
                    val data = url.substringAfter(',')
                    val bytes = if (head.contains(";base64")) Base64.decode(data, Base64.DEFAULT)
                    else Uri.decode(data).toByteArray()
                    val m = head.removePrefix("data:").substringBefore(';').ifBlank { mime ?: "application/octet-stream" }
                    val ok = Downloads.save(act, name, m) { it.write(bytes) }
                    toast(if (ok) R.string.saved_to_downloads else R.string.download_failed)
                } catch (_: Exception) { toast(R.string.download_failed) }
            }
            url.startsWith("http://") || url.startsWith("https://") -> io.execute {
                try {
                    val c = URL(url).openConnection() as HttpURLConnection
                    c.connectTimeout = 15000; c.readTimeout = 30000
                    if (!ua.isNullOrBlank()) c.setRequestProperty("User-Agent", ua)
                    android.webkit.CookieManager.getInstance().getCookie(url)?.let { c.setRequestProperty("Cookie", it) }
                    c.connect()
                    if (c.responseCode !in 200..299) throw IllegalStateException("http ${c.responseCode}")
                    val ok = Downloads.save(act, name, mime ?: c.contentType) { o -> c.inputStream.use { it.copyTo(o) } }
                    toast(if (ok) R.string.saved_to_downloads else R.string.download_failed)
                } catch (_: Exception) { toast(R.string.download_failed) }
            }
        }
    }

    /** يجلب blob داخل الصفحة ويرسله على دفعات 384KB عبر الجسر مع نونس لا تعرفه الإطارات الأخرى */
    private fun blobJs(url: String, nonce: String): String {
        val u = org.json.JSONObject.quote(url)
        return """
(function(){var N=window.VaultNative,n='$nonce';
fetch($u).then(function(r){return r.blob()}).then(async function(b){
 if(!N.dlStart(n))throw 0;
 var CH=393216;
 for(var o=0;o<b.size;o+=CH){
  var d=await new Promise(function(res,rej){var f=new FileReader();f.onload=function(){res(f.result)};f.onerror=rej;f.readAsDataURL(b.slice(o,o+CH))});
  if(!N.dlChunk(n,d.slice(d.indexOf(',')+1)))throw 0;
 }
 N.dlEnd(n,true)
}).catch(function(){try{N.dlEnd(n,false)}catch(e){}})})();
""".trimIndent()
    }

    private fun toast(res: Int) = act.runOnUiThread { Toast.makeText(act, res, Toast.LENGTH_SHORT).show() }
}
