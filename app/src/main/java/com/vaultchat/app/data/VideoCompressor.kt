package com.vaultchat.app.data

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import kotlin.coroutines.resume
import kotlin.math.max
import kotlin.math.min

/**
 * ضغط الفيديو قبل الإرسال (بديل compressVideo بالنسخة القديمة اللي كانت تعيد تسجيله بالمتصفح).
 * هنا: H.264 + AAC داخل MP4 عبر Media3 Transformer، الضلع الأقصر ≤ 540px،
 * ونفس معادلة البت-ريت القديمة (هدف ≈ 4.5 ميغا، بين 0.4 و 1.5 ميغابت/ث).
 */
@OptIn(UnstableApi::class)
object VideoCompressor {
    const val SHORT_SIDE = 540
    private const val TARGET_BYTES = 4.5 * 1024 * 1024

    data class Info(val durMs: Long, val w: Int, val h: Int)

    /** المدة والأبعاد (بعد تطبيق الدوران)، أو null لو تعذّرت القراءة. */
    fun probe(file: File): Info? {
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(file.absolutePath)
            fun i(k: Int) = r.extractMetadata(k)?.toIntOrNull() ?: 0
            val dur = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            var w = i(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
            var h = i(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
            val rot = i(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
            if (rot == 90 || rot == 270) { val t = w; w = h; h = t }
            if (w <= 0 || h <= 0) null else Info(dur, w, h)
        } catch (_: Throwable) { null } finally { runCatching { r.release() } }
    }

    fun bitrateFor(durMs: Long): Int {
        val d = max(1.0, durMs / 1000.0)
        return (TARGET_BYTES * 8 / d - 64_000).toInt().coerceIn(400_000, 1_500_000)
    }

    /**
     * يضغط [src] إلى [dst] (MP4). يرجع true عند النجاح.
     * [onProgress] من 0 إلى 1. الإلغاء يتم بإلغاء الـ coroutine (يوقف المحوّل فوراً).
     */
    suspend fun compress(ctx: Context, src: File, dst: File, info: Info, onProgress: (Float) -> Unit): Boolean =
        withContext(Dispatchers.Main) {   // Transformer يحتاج خيطاً فيه Looper
            dst.delete()
            val scaleDown = min(info.w, info.h) > SHORT_SIDE
            val effects = mutableListOf<Effect>()
            if (scaleDown) {
                val k = SHORT_SIDE.toDouble() / min(info.w, info.h)
                val w = (info.w * k).toInt().coerceAtLeast(2) and 1.inv()
                val h = (info.h * k).toInt().coerceAtLeast(2) and 1.inv()
                effects += Presentation.createForWidthAndHeight(w, h, Presentation.LAYOUT_SCALE_TO_FIT)
            }
            val item = EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(src)))
                .setEffects(Effects(emptyList(), effects))
                .build()
            val encoder = DefaultEncoderFactory.Builder(ctx)
                .setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder().setBitrate(bitrateFor(info.durMs)).build())
                .build()
            // مهلة: الترميز بالعتاد عادةً أسرع من زمن الفيديو، فنعطي 3x (وأدنى 60 ثانية)
            val limitMs = max(60_000L, info.durMs * 3)
            val ok = withTimeoutOrNull(limitMs) {
                coroutineScope {
                    var tr: Transformer? = null
                    val poll = launch {
                        val holder = ProgressHolder()
                        while (true) {
                            delay(300)
                            val t = tr ?: continue
                            if (t.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) onProgress(holder.progress / 100f)
                        }
                    }
                    try {
                        suspendCancellableCoroutine<Boolean> { cont ->
                            val t = Transformer.Builder(ctx)
                                .setVideoMimeType(MimeTypes.VIDEO_H264)
                                .setAudioMimeType(MimeTypes.AUDIO_AAC)
                                .setEncoderFactory(encoder)
                                .addListener(object : Transformer.Listener {
                                    override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                                        if (cont.isActive) cont.resume(true)
                                    }
                                    override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                                        if (cont.isActive) cont.resume(false)
                                    }
                                })
                                .build()
                            tr = t
                            cont.invokeOnCancellation { runCatching { t.cancel() } }
                            try { t.start(item, dst.absolutePath) } catch (e: Throwable) { if (cont.isActive) cont.resume(false) }
                        }
                    } finally { poll.cancel() }
                }
            } ?: false
            if (!ok) dst.delete()
            ok && dst.exists() && dst.length() > 0
        }
}
