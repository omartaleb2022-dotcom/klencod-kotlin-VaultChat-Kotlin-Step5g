package com.vaultchat.app

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build

class VaultApp : Application() {
    override fun onCreate() {
        super.onCreate()
        runCatching { com.vaultchat.app.data.NativeFirebase.init(this) }
        runCatching { com.vaultchat.app.notifications.PushTokenStore.refresh(this) }
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(Config.CH_MESSAGES, getString(R.string.ch_messages), NotificationManager.IMPORTANCE_HIGH).apply {
                    enableVibration(true)
                    vibrationPattern = longArrayOf(0, 120, 60, 120)
                }
            )
            nm.createNotificationChannel(
                NotificationChannel(Config.CH_CALLS, getString(R.string.ch_calls), NotificationManager.IMPORTANCE_HIGH).apply {
                    enableVibration(true)
                    vibrationPattern = longArrayOf(0, 500, 250, 500, 250, 500)
                    lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
                }
            )
        }
    }
}
