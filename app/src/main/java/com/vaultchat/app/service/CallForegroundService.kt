package com.vaultchat.app.service

import android.Manifest
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.vaultchat.app.Config
import com.vaultchat.app.MainActivity
import com.vaultchat.app.R

/**
 * خدمة أمامية تُشغّل فقط أثناء مكالمة فعلية. وجودها يحافظ على عملية التطبيق
 * وموارد الصوت/الفيديو أثناء انتقال المستخدم إلى تطبيق آخر أو إطفاء الشاشة.
 * استقبال المكالمات أثناء إغلاق التطبيق يتم عبر FCM، وليس عبر إبقاء الخدمة مستيقظة دائماً.
 */
class CallForegroundService : Service() {
    private var callWakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        // يمنع تعليق مسار الصوت عندما تُطفأ الشاشة؛ يُحرر عند نهاية المكالمة فقط.
        runCatching {
            val pm = getSystemService(POWER_SERVICE) as PowerManager
            callWakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "$packageName:CallActive").apply {
                setReferenceCounted(false)
                acquire(4 * 60 * 60 * 1000L)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val peerName = intent?.getStringExtra(EXTRA_NAME).orEmpty().ifBlank { "مكالمة" }
        val video = intent?.getBooleanExtra(EXTRA_VIDEO, false) == true
        val openIntent = PendingIntent.getActivity(
            this,
            4402,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification: Notification = NotificationCompat.Builder(this, Config.CH_CALLS)
            .setSmallIcon(R.drawable.ic_stat_vault)
            .setContentTitle(if (video) "مكالمة فيديو جارية" else "مكالمة صوتية جارية")
            .setContentText(peerName)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openIntent)
            .build()

        val hasMic = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val hasCamera = video && ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        var type = 0
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            if (hasMic) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            if (hasCamera && Build.VERSION.SDK_INT >= 30) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
        }
        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type)
        } catch (_: SecurityException) {
            stopSelf(startId)
        } catch (_: RuntimeException) {
            stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        runCatching { if (callWakeLock?.isHeld == true) callWakeLock?.release() }
        callWakeLock = null
        super.onDestroy()
    }

    companion object {
        private const val ACTION_START = "com.vaultchat.app.action.CALL_START"
        private const val EXTRA_NAME = "call_peer_name"
        private const val EXTRA_VIDEO = "call_video"
        private const val NOTIFICATION_ID = 4402

        fun start(context: Context, peerName: String, video: Boolean) {
            val intent = Intent(context, CallForegroundService::class.java)
                .setAction(ACTION_START)
                .putExtra(EXTRA_NAME, peerName.take(100))
                .putExtra(EXTRA_VIDEO, video)
            try { ContextCompat.startForegroundService(context, intent) } catch (_: Exception) { }
        }

        fun stop(context: Context) {
            // stopService لا يحتاج بدء خدمة جديدة، ويظل آمناً لو انتهت المكالمة من الخلفية.
            runCatching { context.stopService(Intent(context, CallForegroundService::class.java)) }
        }
    }
}
