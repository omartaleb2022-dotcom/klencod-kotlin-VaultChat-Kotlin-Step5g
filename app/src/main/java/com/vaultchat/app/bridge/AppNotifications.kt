package com.vaultchat.app.bridge

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.vaultchat.app.Config
import com.vaultchat.app.MainActivity
import com.vaultchat.app.R
import java.util.concurrent.atomic.AtomicInteger

/** يحوّل new Notification(...) بالصفحة إلى إشعار نظام حقيقي. */
object AppNotifications {
    private val counter = AtomicInteger(1000)

    private fun idFor(tag: String, jsId: String): Int =
        if (tag.isNotEmpty()) tag.hashCode() else jsId.hashCode().let { if (it == 0) counter.incrementAndGet() else it }

    @SuppressLint("MissingPermission")
    fun show(ctx: Context, jsId: String, title: String, body: String, tag: String, peer: String, iconDataUrl: String) {
        val nm = NotificationManagerCompat.from(ctx)
        if (!nm.areNotificationsEnabled()) return
        val id = idFor(tag, jsId)
        val open = Intent(ctx, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(Config.EXTRA_TAG, tag)
            .putExtra(Config.EXTRA_PEER, peer)
        val pi = PendingIntent.getActivity(ctx, id, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val b = NotificationCompat.Builder(ctx, Config.CH_MESSAGES)
            .setSmallIcon(R.drawable.ic_stat_vault)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVibrate(longArrayOf(0, 120, 60, 120))
            .setAutoCancel(true)
            .setOnlyAlertOnce(false)
            .setContentIntent(pi)
        decode(iconDataUrl)?.let { b.setLargeIcon(it) }
        try { nm.notify(id, b.build()) } catch (_: SecurityException) {}
    }

    fun cancel(ctx: Context, tagOrId: String) {
        NotificationManagerCompat.from(ctx).cancel(tagOrId.hashCode())
    }

    private fun decode(dataUrl: String): Bitmap? {
        if (!dataUrl.startsWith("data:image")) return null
        return try {
            val raw = Base64.decode(dataUrl.substringAfter(','), Base64.DEFAULT)
            if (raw.size > 512 * 1024) null else BitmapFactory.decodeByteArray(raw, 0, raw.size)
        } catch (_: Exception) { null }
    }
}
