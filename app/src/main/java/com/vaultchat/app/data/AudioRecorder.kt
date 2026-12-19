package com.vaultchat.app.data

import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import java.io.BufferedOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * تسجيل رسالة صوتية: التقاط PCM أحادي عبر AudioRecord مع تعزيز المستوى (×2 + فلتر رومبل + قص ناعم)،
 * وعند الإنهاء: تأثير اختياري (طفل/عملاق/روبوت/صدى) ثم ترميز AAC-LC داخل MP4 (audio/mp4، 48kbps).
 */
class AudioRecorder(private val ctx: Context) {
    companion object { const val SR = 44100 }

    data class Finished(val file: File, val secs: Int, /** ملاحظة للمستخدم (مثلاً فشل التأثير فأُرسل عادي) */ val note: String? = null)

    private var rec: AudioRecord? = null
    private var thread: Thread? = null
    private var pcmFile: File? = null
    @Volatile private var running = false
    @Volatile private var samples = 0L
    private var ns: NoiseSuppressor? = null
    private var aec: AcousticEchoCanceler? = null

    val isRecording get() = running
    fun elapsedSec(): Int = (samples / SR).toInt()

    fun start(): Boolean {
        if (running) return false
        val min = AudioRecord.getMinBufferSize(SR, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (min <= 0) return false
        val r = try {
            @Suppress("MissingPermission")
            AudioRecord(MediaRecorder.AudioSource.MIC, SR, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, 8192) * 2)
        } catch (_: Throwable) { return false }
        if (r.state != AudioRecord.STATE_INITIALIZED) { r.release(); return false }
        val f = File(ctx.cacheDir, "rec_${System.currentTimeMillis()}.pcm")
        try { r.startRecording() } catch (_: Throwable) { r.release(); return false }
        if (r.recordingState != AudioRecord.RECORDING_STATE_RECORDING) { r.release(); return false }
        // نفس noiseSuppression:true بالنسخة القديمة (لو الجهاز يدعمها)
        if (NoiseSuppressor.isAvailable()) ns = runCatching { NoiseSuppressor.create(r.audioSessionId)?.also { it.enabled = true } }.getOrNull()
        rec = r; pcmFile = f; samples = 0; running = true
        thread = Thread {
            val boost = VoiceFxProcessor.Booster(SR)
            val buf = ShortArray(2048)
            val bb = ByteBuffer.allocate(buf.size * 2).order(ByteOrder.LITTLE_ENDIAN)
            try {
                BufferedOutputStream(f.outputStream(), 64 * 1024).use { os ->
                    while (running) {
                        val n = r.read(buf, 0, buf.size)
                        if (n <= 0) { if (n < 0) break else continue }
                        boost.process(buf, n)
                        bb.clear(); bb.asShortBuffer().put(buf, 0, n)
                        os.write(bb.array(), 0, n * 2)
                        samples += n
                    }
                }
            } catch (_: Throwable) { running = false }
        }.also { it.name = "vault-rec"; it.start() }
        return true
    }

    /** يوقف الالتقاط ويرجع ملف PCM الخام (أو null). */
    private fun stopCapture(): File? {
        val r = rec ?: return null
        val f = pcmFile
        running = false
        runCatching { thread?.join(1500) }
        thread = null
        runCatching { r.stop() }
        runCatching { ns?.release() }; runCatching { aec?.release() }
        ns = null; aec = null
        runCatching { r.release() }
        rec = null; pcmFile = null
        return f
    }

    /**
     * يوقف التسجيل ويجهّز الملف النهائي (ثقيل نسبياً: شغّله خارج الخيط الرئيسي).
     * لو فشل التأثير يُرسل الصوت عادياً مع [Finished.note].
     */
    fun finish(fx: VoiceFx): Finished? {
        val f = stopCapture() ?: return null
        try {
            val pcm = readPcm(f)
            if (pcm.isEmpty()) return null
            val secs = Math.round(pcm.size / SR.toDouble()).toInt()
            val out = File(ctx.cacheDir, "rec_${System.currentTimeMillis()}.m4a")
            if (fx != VoiceFx.NONE) {
                if (secs > VoiceFxProcessor.MAX_SEC) {
                    return normal(pcm, secs, out, "التأثير للتسجيلات لحد ${VoiceFxProcessor.MAX_SEC} ثانية، أُرسل عادي")
                }
                val fxPcm = runCatching { VoiceFxProcessor.apply(pcm, SR, fx) }.getOrNull()
                if (fxPcm != null && fxPcm.isNotEmpty() && AacEncoder.encode(fxPcm, VoiceFxProcessor.OUT_SR, out)) {
                    return Finished(out, maxOf(1, Math.round(fxPcm.size / VoiceFxProcessor.OUT_SR.toDouble()).toInt()))
                }
                return normal(pcm, secs, out, "ما زبط التأثير، أُرسل عادي")
            }
            return normal(pcm, secs, out, null)
        } catch (_: Throwable) {
            return null
        } finally { f.delete() }
    }

    private fun normal(pcm: ShortArray, secs: Int, out: File, note: String?): Finished? =
        if (AacEncoder.encode(pcm, SR, out)) Finished(out, secs, note) else null

    private fun readPcm(f: File): ShortArray {
        val b = f.readBytes()
        val n = b.size / 2
        val out = ShortArray(n)
        ByteBuffer.wrap(b, 0, n * 2).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(out)
        return out
    }

    fun cancel() { stopCapture()?.delete() }
}
