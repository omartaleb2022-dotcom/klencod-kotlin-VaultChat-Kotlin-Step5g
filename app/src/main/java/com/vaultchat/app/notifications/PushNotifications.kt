package com.vaultchat.app.notifications

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.vaultchat.app.Config
import com.vaultchat.app.MainActivity
import com.vaultchat.app.R
import com.vaultchat.app.data.NativeFirebase

/** حالة الواجهة في الذاكرة فقط؛ تعود false تلقائياً إذا أُعيد تشغيل العملية. */
object AppVisibility {
    @Volatile var foreground: Boolean = false
        private set
    private var startedActivities = 0

    @Synchronized fun onActivityStarted() {
        startedActivities += 1
        foreground = startedActivities > 0
    }

    @Synchronized fun onActivityStopped() {
        startedActivities = (startedActivities - 1).coerceAtLeast(0)
        foreground = startedActivities > 0
    }
}

/** حفظ رمز FCM ومزامنته مع الحساب. يدعم تطبيق WebView والنسخة Kotlin الأصلية. */
object PushTokenStore {
    const val ACTION_TOKEN_CHANGED = "com.vaultchat.app.PUSH_TOKEN_CHANGED"
    private const val PREFS = "vault_native"
    private const val KEY = "fcm_token"

    fun token(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "").orEmpty()

    fun save(context: Context, value: String) {
        if (value.isBlank()) return
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, value).apply()
        context.sendBroadcast(Intent(ACTION_TOKEN_CHANGED).setPackage(context.packageName).putExtra(KEY, value))
    }

    /** نفس مفتاح Base64URL الذي تستخدمه دالة JavaScript في WebView. */
    fun childKey(token: String): String =
        android.util.Base64.encodeToString(
            token.toByteArray(Charsets.UTF_8),
            android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP or android.util.Base64.NO_PADDING,
        )

    /** يُطلب عند تشغيل التطبيق أيضاً حتى لا نعتمد على onNewToken وحده بعد تحديث التطبيق. */
    fun refresh(context: Context) {
        FirebaseMessaging.getInstance().token
            .addOnSuccessListener { value ->
                save(context, value)
                FirebaseAuth.getInstance().currentUser?.uid?.let { uid ->
                    val user = NativeFirebase.db.getReference("users/$uid")
                    val key = childKey(value)
                    user.child("fcmTokens/$key").setValue(value)
                    user.child("fcmToken").setValue(value)
                }
            }
    }

    fun syncNativeAccount(context: Context, uid: String) {
        if (uid.isBlank()) return
        FirebaseMessaging.getInstance().token.addOnSuccessListener { value ->
            save(context, value)
            val user = NativeFirebase.db.getReference("users/$uid")
            val key = childKey(value)
            user.child("fcmTokens/$key").setValue(value)
            user.child("fcmToken").setValue(value)
        }
    }
}

/** تستقبل رسائل FCM عالية الأولوية حتى عندما تكون واجهة التطبيق بالخلفية. */
class VaultMessagingService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        super.onNewToken(token)
        PushTokenStore.save(this, token)
        FirebaseAuth.getInstance().currentUser?.uid?.let { uid ->
            val user = FirebaseDatabase.getInstance().getReference("users/$uid")
            user.child("fcmTokens/${PushTokenStore.childKey(token)}").setValue(token)
            user.child("fcmToken").setValue(token)
        }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        if (AppVisibility.foreground) return

        val data = message.data
        val kind = data["kind"].orEmpty()
        val isCall = kind == "call"
        val peer = data["peer"].orEmpty().ifBlank { data["from"].orEmpty() }
        val tag = data["tag"].orEmpty().ifBlank { if (isCall) "call" else "message" }
        val title = data["title"].orEmpty().ifBlank { if (isCall) "مكالمة واردة" else "رسالة جديدة" }
        val body = data["body"].orEmpty().ifBlank { if (isCall) "لديك مكالمة واردة" else "لديك رسالة جديدة" }
        val rawId = (data["notificationId"] ?: data["callId"] ?: peer).hashCode()
        val open = Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(Config.EXTRA_TAG, tag)
            .putExtra(Config.EXTRA_PEER, peer)
            .putExtra(Config.EXTRA_CALL_ID, data["callId"].orEmpty())
        val pending = PendingIntent.getActivity(
            this, rawId, open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val channel = if (isCall) Config.CH_CALLS else Config.CH_MESSAGES
        val notification = NotificationCompat.Builder(this, channel)
            .setSmallIcon(R.drawable.ic_stat_vault)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setCategory(if (isCall) NotificationCompat.CATEGORY_CALL else NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(if (isCall) NotificationCompat.PRIORITY_MAX else NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setOnlyAlertOnce(false)
            .setContentIntent(pending)
            .setVibrate(if (isCall) longArrayOf(0, 500, 250, 500, 250, 500) else longArrayOf(0, 120, 60, 120))
            .apply { if (isCall) setTimeoutAfter(55_000) }
            .build()

        val allowed = Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(
            this, Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
        if (!allowed || !NotificationManagerCompat.from(this).areNotificationsEnabled()) return
        try { NotificationManagerCompat.from(this).notify(rawId, notification) } catch (_: SecurityException) { }
    }
}
