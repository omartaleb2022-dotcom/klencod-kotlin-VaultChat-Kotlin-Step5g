package com.vaultchat.app

import android.Manifest
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.IntentFilter
import android.content.ClipData
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.vaultchat.app.bridge.VaultNative
import com.vaultchat.app.notifications.PushTokenStore
import com.vaultchat.app.notifications.AppVisibility
import com.vaultchat.app.web.AssetServer
import com.vaultchat.app.web.VaultChromeClient
import com.vaultchat.app.web.VaultWebViewClient
import java.io.File
import kotlin.math.max

class MainActivity : AppCompatActivity() {

    lateinit var webView: WebView
        private set
    private lateinit var content: FrameLayout
    private lateinit var page: FrameLayout
    private lateinit var fsHolder: FrameLayout
    private lateinit var bridge: VaultNative
    private lateinit var insetsCtl: WindowInsetsControllerCompat

    private val ui = Handler(Looper.getMainLooper())
    private var customView: View? = null
    private var customCb: WebChromeClient.CustomViewCallback? = null
    private var pageReady = false
    private var coldOpen: Pair<String, String>? = null
    private var nativeJs: String? = null
    private var barColor = Color.parseColor("#05070D")

    // ---------- الصلاحيات (طابور) ----------
    private class PermJob(val perms: List<String>, val done: () -> Unit)
    private val permQueue = ArrayDeque<PermJob>()
    private var permCurrent: PermJob? = null
    private val permLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        val job = permCurrent; permCurrent = null
        job?.done?.invoke()
        nextPerm()
    }

    // ---------- اختيار الملفات ----------
    private var fileCb: ValueCallback<Array<Uri>>? = null
    private var cameraFile: File? = null
    private var cameraUri: Uri? = null
    private val chooserLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val cb = fileCb; fileCb = null
        if (cb == null) return@registerForActivityResult
        var res: Array<Uri>? = null
        if (r.resultCode == RESULT_OK) {
            val d = r.data
            res = if (d != null && (d.data != null || d.clipData != null)) WebChromeClient.FileChooserParams.parseResult(r.resultCode, d)
            else cameraUri?.takeIf { (cameraFile?.length() ?: 0L) > 0 }?.let { arrayOf(it) }
        }
        cb.onReceiveValue(res)
        cameraFile = null; cameraUri = null
    }

    private val notifPrefs by lazy { getSharedPreferences("vault_native", MODE_PRIVATE) }
    private var tokenReceiverRegistered = false
    private val pushTokenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val token = intent?.getStringExtra("fcm_token").orEmpty()
            if (token.isNotBlank() && pageReady) deliverPushToken(token)
        }
    }

    private fun deliverPushToken(token: String = PushTokenStore.token(this)) {
        if (token.isBlank() || !pageReady) return
        val q = org.json.JSONObject.quote(token)
        runJs("window.__vaultPushToken&&window.__vaultPushToken($q)")
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        androidx.core.content.ContextCompat.registerReceiver(
            this, pushTokenReceiver, IntentFilter(PushTokenStore.ACTION_TOKEN_CHANGED),
            androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        tokenReceiverRegistered = true
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false

        content = FrameLayout(this).apply { setBackgroundColor(barColor) }
        page = FrameLayout(this)
        fsHolder = FrameLayout(this).apply { visibility = View.GONE; setBackgroundColor(Color.BLACK) }
        webView = WebView(this)
        page.addView(webView, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        content.addView(page, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        content.addView(fsHolder, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        setContentView(content)

        insetsCtl = WindowCompat.getInsetsController(window, content)
        insetsCtl.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        ViewCompat.setOnApplyWindowInsetsListener(content) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            page.setPadding(bars.left, bars.top, bars.right, max(bars.bottom, ime.bottom))
            insets
        }
        applyThemeColor(barColor)

        setupWebView()
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    customView != null -> hideCustomView()
                    webView.canGoBack() -> webView.goBack()
                    else -> finish()   // الصفحة نفسها تعرض «اضغط مرة ثانية للخروج»
                }
            }
        })

        val first = intent
        webView.loadUrl(Config.START_URL + (deepLinkHash(first) ?: ""))
        if (deepLinkHash(first) == null) pendingOpenFrom(first)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView() {
        val assets = AssetServer(this)
        bridge = VaultNative(this)
        webView.setBackgroundColor(barColor)
        webView.overScrollMode = View.OVER_SCROLL_NEVER
        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            mediaPlaybackRequiresUserGesture = false
            allowFileAccess = false
            allowContentAccess = false
            setSupportMultipleWindows(true)
            javaScriptCanOpenWindowsAutomatically = true
            textZoom = 100
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            setGeolocationEnabled(true)
            setSupportZoom(false)
            builtInZoomControls = false
            useWideViewPort = true
            loadWithOverviewMode = false
        }
        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(webView, true)
        }
        webView.addJavascriptInterface(bridge, "VaultNative")
        webView.webViewClient = VaultWebViewClient(this, assets)
        webView.webChromeClient = VaultChromeClient(this)
        webView.setDownloadListener { url, ua, cd, mime, _ -> bridge.onDownloadStart(url, ua, cd, mime) }
    }

    // ================= واجهة للمكوّنات الأخرى =================

    fun has(perm: String) = ContextCompat.checkSelfPermission(this, perm) == PackageManager.PERMISSION_GRANTED

    fun runJs(js: String) { ui.post { webView.evaluateJavascript(js, null) } }

    fun injectNative() {
        val js = nativeJs ?: resources.openRawResource(R.raw.vault_native).bufferedReader().use { it.readText() }.also { nativeJs = it }
        webView.evaluateJavascript(js, null)
    }

    fun onPageReady() {
        pageReady = true
        deliverPushToken()
        coldOpen?.let { (tag, peer) ->
            coldOpen = null
            ui.postDelayed({ openFromNotification(tag, peer) }, 3500) // انتظر إقلاع التطبيق وتسجيل الدخول
        }
    }

    fun onRendererGone() { recreate() }

    fun openExternal(url: String) {
        try {
            val i = if (url.startsWith("intent:")) Intent.parseUri(url, Intent.URI_INTENT_SCHEME)
            else Intent(Intent.ACTION_VIEW, Uri.parse(url))
            i.addCategory(Intent.CATEGORY_BROWSABLE)
            i.component = null; i.selector = null
            startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: ActivityNotFoundException) {
        } catch (_: Exception) {
        }
    }

    fun requestPerms(perms: List<String>, done: () -> Unit) {
        val missing = perms.distinct().filter { !has(it) }
        if (missing.isEmpty()) { done(); return }
        permQueue.addLast(PermJob(missing, done))
        nextPerm()
    }

    private fun nextPerm() {
        if (permCurrent != null) return
        val job = permQueue.removeFirstOrNull() ?: return
        permCurrent = job
        permLauncher.launch(job.perms.toTypedArray())
    }

    // ---------- حالة الإشعارات كما يراها Notification.permission ----------
    fun notifState(): String = when {
        NotificationManagerCompat.from(this).areNotificationsEnabled() -> "granted"
        Build.VERSION.SDK_INT >= 33 && !notifPrefs.getBoolean("asked", false) -> "default"
        else -> "denied"
    }

    fun requestNotifPermission() {
        fun report() = runJs("window.__vnPerm&&window.__vnPerm('${notifState()}')")
        if (Build.VERSION.SDK_INT < 33) { report(); return }
        requestPerms(listOf(Manifest.permission.POST_NOTIFICATIONS)) {
            notifPrefs.edit().putBoolean("asked", true).apply()
            report()
        }
    }

    // ---------- لون الشريط ----------
    fun applyThemeColor(c: Int) {
        barColor = c
        content.setBackgroundColor(c)
        webView.setBackgroundColor(c)
        val light = ColorUtils.calculateLuminance(c) > 0.5
        insetsCtl.isAppearanceLightStatusBars = light
        insetsCtl.isAppearanceLightNavigationBars = light
    }

    // ---------- ملء الشاشة ----------
    fun showCustomView(v: View, cb: WebChromeClient.CustomViewCallback) {
        if (customView != null) { cb.onCustomViewHidden(); return }
        customView = v; customCb = cb
        fsHolder.addView(v, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        fsHolder.visibility = View.VISIBLE
        insetsCtl.hide(WindowInsetsCompat.Type.systemBars())
    }

    fun hideCustomView() {
        val v = customView ?: return
        fsHolder.removeView(v)
        fsHolder.visibility = View.GONE
        customView = null
        insetsCtl.show(WindowInsetsCompat.Type.systemBars())
        customCb?.onCustomViewHidden(); customCb = null
    }

    // ---------- اختيار الملفات (مع الكاميرا) ----------
    fun showFileChooser(cb: ValueCallback<Array<Uri>>, p: WebChromeClient.FileChooserParams) {
        fileCb?.onReceiveValue(null)
        fileCb = cb
        val accept = p.acceptTypes.joinToString(",").lowercase()
        val wantsImage = accept.contains("image")
        val wantsVideo = accept.contains("video")
        if (p.isCaptureEnabled && (wantsImage || wantsVideo)) {
            requestPerms(listOf(Manifest.permission.CAMERA)) { launchChooser(p, wantsImage, wantsVideo) }
        } else {
            launchChooser(p, wantsImage, wantsVideo)
        }
    }

    private fun launchChooser(p: WebChromeClient.FileChooserParams, wantsImage: Boolean, wantsVideo: Boolean) {
        try {
            val initial = mutableListOf<Intent>()
            cameraFile = null; cameraUri = null
            if (has(Manifest.permission.CAMERA)) {
                if (wantsImage) {
                    val dir = File(cacheDir, "camera").apply { mkdirs() }
                    val f = File(dir, "cap_${System.currentTimeMillis()}.jpg")
                    val uri = FileProvider.getUriForFile(this, "$packageName.files", f)
                    cameraFile = f; cameraUri = uri
                    initial += Intent(MediaStore.ACTION_IMAGE_CAPTURE).apply {
                        putExtra(MediaStore.EXTRA_OUTPUT, uri)
                        clipData = ClipData.newRawUri("", uri)
                        addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                }
                if (wantsVideo) initial += Intent(MediaStore.ACTION_VIDEO_CAPTURE)
            }
            val intent = if (p.isCaptureEnabled && initial.isNotEmpty()) initial.first()
            else Intent.createChooser(p.createIntent(), p.title).apply {
                if (initial.isNotEmpty()) putExtra(Intent.EXTRA_INITIAL_INTENTS, initial.toTypedArray())
            }
            chooserLauncher.launch(intent)
        } catch (e: Exception) {
            fileCb?.onReceiveValue(null); fileCb = null
        }
    }

    // ================= الروابط والإشعارات =================

    private fun deepLinkHash(i: Intent?): String? {
        if (i?.action != Intent.ACTION_VIEW) return null
        val s = i.data?.toString() ?: return null
        Regex("^vaultchat:(\\d{8})$").find(s)?.let { return "#u=${it.groupValues[1]}" }
        Regex("^vaultg:([A-Z0-9]{8})$").find(s)?.let { return "#g=${it.groupValues[1]}" }
        return null
    }

    private fun pendingOpenFrom(i: Intent?) {
        val tag = i?.getStringExtra(Config.EXTRA_TAG)
        val peer = i?.getStringExtra(Config.EXTRA_PEER)
        if (tag == null && peer == null) return
        if (pageReady) openFromNotification(tag ?: "", peer ?: "") else coldOpen = (tag ?: "") to (peer ?: "")
    }

    private fun openFromNotification(tag: String, peer: String) {
        val t = org.json.JSONObject.quote(tag)
        val p = org.json.JSONObject.quote(peer)
        runJs("window.__vnOpen&&window.__vnOpen($t,$p)")
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val h = deepLinkHash(intent)
        if (h != null) {
            pageReady = false
            // تغيّر ?dl يجبر إعادة تحميل الصفحة حتى تقرأ التطبيق الرابط #u= / #g= عند الإقلاع
            webView.loadUrl("${Config.START_URL}?dl=${System.currentTimeMillis()}$h")
        } else pendingOpenFrom(intent)
    }

    // ================= دورة الحياة =================
    // مقصود: لا نستدعي webView.onPause() حتى تبقى اتصالات Firebase والمكالمات شغّالة بالخلفية.

    override fun onStart() {
        super.onStart()
        AppVisibility.onActivityStarted()
    }

    override fun onStop() {
        AppVisibility.onActivityStopped()
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        webView.onResume()
        webView.resumeTimers()
        deliverPushToken()
    }

    override fun onDestroy() {
        if (isFinishing) {
            fileCb?.onReceiveValue(null); fileCb = null
        }
        if (tokenReceiverRegistered) {
            runCatching { unregisterReceiver(pushTokenReceiver) }
            tokenReceiverRegistered = false
        }
        ui.removeCallbacksAndMessages(null)
        (webView.parent as? ViewGroup)?.removeView(webView)
        webView.destroy()
        super.onDestroy()
    }
}