package com.vaultchat.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File

/** ثوابت وأدوات الملفات (نفس RAW / MAXF / kindOf / fmtSz بالنسخة القديمة). */
object MediaUtil {
    /** حجم القطعة الخام بالبايت قبل base64 (نفس RAW بالنسخة القديمة) */
    const val RAW = 393_216
    /** الحد الأقصى للملف الواحد: 10 ميغا (نفس MAXF) */
    const val MAX_FILE = 10L * 1024 * 1024
    /** أكبر فيديو أصلي نقبله عند اختيار "مضغوطة" (الناتج يجب أن يصير ≤ MAX_FILE) */
    const val MAX_VIDEO_SRC = 100L * 1024 * 1024
    /** أطول فيديو يُضغط بالدردشة (ثانية)؛ الأطول يُرسل كما هو (مثل النسخة القديمة) */
    const val MAX_COMPRESS_SEC = 120

    data class Picked(val uri: Uri, val name: String, val size: Long, val mime: String)

    fun query(ctx: Context, uri: Uri): Picked {
        var name = ""
        var size = -1L
        runCatching {
            ctx.contentResolver.query(uri, null, null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val ni = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val si = c.getColumnIndex(OpenableColumns.SIZE)
                    if (ni >= 0) name = c.getString(ni).orEmpty()
                    if (si >= 0 && !c.isNull(si)) size = c.getLong(si)
                }
            }
        }
        if (name.isBlank()) name = uri.lastPathSegment?.substringAfterLast('/').orEmpty().ifBlank { "file" }
        val mime = ctx.contentResolver.getType(uri).orEmpty()
        return Picked(uri, name, size, mime)
    }

    fun kindOf(mime: String, name: String): String {
        val e = name.substringAfterLast('.', "").lowercase()
        return when {
            mime.startsWith("image/") || e in setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "avif") -> "image"
            mime.startsWith("video/") || e in setOf("mp4", "mov", "webm", "mkv", "3gp") -> "video"
            mime.startsWith("audio/") || e in setOf("mp3", "m4a", "wav", "ogg", "aac") -> "audio"
            else -> "file"
        }
    }

    fun kindIcon(k: String) = when (k) { "image" -> "📷 "; "video" -> "🎞 "; "audio" -> "🎵 "; else -> "📎 " }

    fun fmtSize(b: Long): String =
        if (b < 1024 * 1024) "${maxOf(1L, Math.round(b / 1024.0))} KB"
        else "%.${if (b < 10 * 1024 * 1024) 2 else 1}f MB".format(java.util.Locale.US, b / 1048576.0)

    fun mmss(sec: Int): String = "%d:%02d".format(sec / 60, sec % 60)

    /** لقطة مصغّرة من الفيديو (220px، JPEG 60) كـ data URL، أو null. */
    suspend fun videoThumb(file: File): String? = withContext(Dispatchers.IO) {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(file.absolutePath)
            val f = r.getFrameAtTime(100_000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) ?: return@withContext null
            val k = minOf(1f, 220f / maxOf(f.width, f.height))
            val b = if (k < 1f) Bitmap.createScaledBitmap(f, maxOf(1, (f.width * k).toInt()), maxOf(1, (f.height * k).toInt()), true) else f
            val bos = ByteArrayOutputStream()
            b.compress(Bitmap.CompressFormat.JPEG, 60, bos)
            "data:image/jpeg;base64," + Base64.encodeToString(bos.toByteArray(), Base64.NO_WRAP)
        } catch (_: Throwable) { null } finally { runCatching { r.release() } }
    }

    /** يفك صورة من ملف بحجم مناسب للعرض (أكبر ضلع تقريباً [max]). */
    fun decodeSampled(file: File, max: Int): Bitmap? = try {
        val b = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, b)
        var s = 1
        while (maxOf(b.outWidth, b.outHeight) / s > max) s *= 2
        BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = s })
    } catch (_: Throwable) { null }
}
