package com.vaultchat.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.net.Uri
import android.util.Base64
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File

/** ضغط الصور: بنفس منطق readPhoto/compressMedia بالنسخة القديمة (خلفية بيضاء، JPEG). */
object PhotoUtil {
    /** يفك الصورة بأكبر ضلع [max] (لا تُكبَّر) مع تصحيح اتجاه EXIF وخلفية بيضاء. Bitmap قابل للرسم عليه. */
    fun decodeUpright(ctx: Context, uri: Uri, max: Int): Bitmap {
        val cr = ctx.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IllegalArgumentException("img")
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > max * 2) sample *= 2
        val src = cr.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: throw IllegalArgumentException("img")
        val deg = runCatching { cr.openInputStream(uri)?.use { ExifInterface(it).rotationDegrees } ?: 0 }.getOrDefault(0)
        val k = minOf(1f, max.toFloat() / maxOf(src.width, src.height))
        val m = Matrix().apply { postRotate(deg.toFloat()); postScale(k, k) }
        val scaled = Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
        val out = Bitmap.createBitmap(scaled.width, scaled.height, Bitmap.Config.ARGB_8888)
        Canvas(out).apply { drawColor(Color.WHITE); drawBitmap(scaled, 0f, 0f, null) }
        if (scaled !== src) src.recycle()
        scaled.recycle()
        return out
    }

    /** يرسم الصورة بأكبر ضلع [max] (لا تُكبَّر)، مع تصحيح اتجاه EXIF، ويرجع بايتات JPEG. */
    private fun render(ctx: Context, uri: Uri, max: Int, quality: Int): ByteArray {
        val out = decodeUpright(ctx, uri, max)
        val bos = ByteArrayOutputStream()
        out.compress(Bitmap.CompressFormat.JPEG, quality, bos)
        out.recycle()
        return bos.toByteArray()
    }

    /** Bitmap جاهز (مثلاً بعد رسم الطبقات عليه) ← JPEG data URL بأكبر ضلع [max]. */
    fun bitmapToDataUrl(b: Bitmap, max: Int, quality: Int): String {
        val k = minOf(1f, max.toFloat() / maxOf(b.width, b.height))
        val s = if (k < 1f) Bitmap.createScaledBitmap(b, maxOf(1, (b.width * k).toInt()), maxOf(1, (b.height * k).toInt()), true) else b
        val bos = ByteArrayOutputStream()
        s.compress(Bitmap.CompressFormat.JPEG, quality, bos)
        if (s !== b) s.recycle()
        return "data:image/jpeg;base64," + Base64.encodeToString(bos.toByteArray(), Base64.NO_WRAP)
    }

    /** نفس readPhoto القديمة: أكبر ضلع 320، JPEG جودة 78، كـ data URL. */
    suspend fun toDataUrl(ctx: Context, uri: Uri, max: Int = 320, quality: Int = 78): String =
        withContext(Dispatchers.IO) {
            "data:image/jpeg;base64," + Base64.encodeToString(render(ctx, uri, max, quality), Base64.NO_WRAP)
        }

    /** صورة مصغّرة لفقاعة الصورة: 220px، جودة 60. ترجع null عند الفشل. */
    suspend fun thumb(ctx: Context, file: File): String? =
        runCatching { toDataUrl(ctx, Uri.fromFile(file), 220, 60) }.getOrNull()

    /**
     * ضغط الصورة للإرسال (مثل compressMedia): أكبر ضلع 1600، JPEG 72.
     * يتجاوز GIF/SVG والصور الأصغر من 150KB، ويحتفظ بالأصل إن لم ينقص الحجم 5% على الأقل.
     * @return true إن كُتب الناتج المضغوط في [dst].
     */
    suspend fun compressTo(ctx: Context, src: File, dst: File, mime: String): Boolean = withContext(Dispatchers.IO) {
        if (Regex("gif|svg", RegexOption.IGNORE_CASE).containsMatchIn(mime) || src.length() < 150 * 1024) return@withContext false
        val bytes = runCatching { render(ctx, Uri.fromFile(src), 1600, 72) }.getOrNull() ?: return@withContext false
        if (bytes.size >= src.length() * 0.95) return@withContext false
        dst.writeBytes(bytes)
        true
    }
}
