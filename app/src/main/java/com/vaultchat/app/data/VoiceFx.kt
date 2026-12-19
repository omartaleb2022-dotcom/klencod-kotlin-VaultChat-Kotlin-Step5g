package com.vaultchat.app.data

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.tanh

/** تأثيرات الصوت (نفس VFX بالنسخة القديمة): عادي / طفل / عملاق / روبوت / صدى. */
enum class VoiceFx(val emoji: String, val label: String) {
    NONE("🎙️", "عادي"), KID("🐿️", "طفل"), DEEP("👹", "عملاق"), ROBOT("🤖", "روبوت"), ECHO("🏔️", "صدى");

    fun next() = entries[(ordinal + 1) % entries.size]
}

object VoiceFxProcessor {
    /** التأثير للتسجيلات حتى 90 ثانية (مثل القديمة). */
    const val MAX_SEC = 90
    const val OUT_SR = 22050

    /**
     * يطبّق التأثير على PCM أحادي 16-bit. طفل/عملاق = تغيير سرعة القراءة (النغمة والمدة معاً مثل playbackRate)،
     * روبوت = تضمين حلقي 55Hz، صدى = تأخير 0.22ث بتغذية راجعة 0.4 + ذيل 0.8ث.
     * يرجع PCM بمعدل [OUT_SR].
     */
    fun apply(pcm: ShortArray, sr: Int, fx: VoiceFx): ShortArray {
        val rate = when (fx) { VoiceFx.KID -> 1.45; VoiceFx.DEEP -> 0.75; else -> 1.0 }
        var x = resample(pcm, sr, OUT_SR, rate)
        when (fx) {
            VoiceFx.ROBOT -> for (i in x.indices) x[i] *= sin(2.0 * PI * 55.0 * i / OUT_SR).toFloat()
            VoiceFx.ECHO -> {
                val d = (0.22 * OUT_SR).toInt()
                val y = FloatArray(x.size + (0.8 * OUT_SR).toInt())
                val wet = FloatArray(y.size)
                for (i in y.indices) {
                    val dry = if (i < x.size) x[i] else 0f
                    val w = if (i >= d) 0.4f * ((if (i - d < x.size) x[i - d] else 0f) + wet[i - d]) else 0f
                    wet[i] = w
                    y[i] = dry + w
                }
                x = y
            }
            else -> {}
        }
        var peak = 0f
        for (v in x) peak = max(peak, abs(v))
        val g = if (peak > 0.98f) 0.98f / peak else 1f
        return ShortArray(x.size) { (x[it] * g * 32767f).toInt().coerceIn(-32768, 32767).toShort() }
    }

    /** إعادة أخذ عينات بسرعة قراءة [rate]: متوسط صندوقي عند التصغير (يخفف التشويه)، وخطّي عند التكبير. */
    private fun resample(src: ShortArray, srcSr: Int, outSr: Int, rate: Double): FloatArray {
        if (src.isEmpty()) return FloatArray(0)
        val step = rate * srcSr / outSr
        val n = (src.size / step).toInt()
        val out = FloatArray(n)
        for (j in 0 until n) {
            val pos = j * step
            if (step > 1.0) {
                val a = pos.toInt()
                val b = minOf(src.size, max(a + 1, (pos + step).toInt()))
                var s = 0f
                for (k in a until b) s += src[k]
                out[j] = s / (b - a) / 32768f
            } else {
                val i = pos.toInt().coerceAtMost(src.size - 1)
                val f = (pos - i).toFloat()
                val s0 = src[i].toFloat()
                val s1 = if (i + 1 < src.size) src[i + 1].toFloat() else s0
                out[j] = (s0 + (s1 - s0) * f) / 32768f
            }
        }
        return out
    }

    /**
     * تعزيز المستوى أثناء التسجيل (بديل سلسلة الويب: رومبل 90Hz ← ×2 ← قص ناعم فوق 0.7).
     * فلتر تمرير عالٍ بسيط + رفع ×[GAIN] + قص ناعم بـ tanh كي لا يتشوّه الصوت العالي.
     */
    class Booster(private val sr: Int) {
        private val a = run { val rc = 1.0 / (2 * PI * 90.0); val dt = 1.0 / sr; (rc / (rc + dt)).toFloat() }
        private var px = 0f
        private var py = 0f

        fun process(buf: ShortArray, len: Int) {
            for (i in 0 until len) {
                val x = buf[i] / 32768f
                val y = a * (py + x - px)
                px = x; py = y
                val v = y * GAIN
                val av = abs(v)
                val s = if (av < 0.7f) v else Math.signum(v) * (0.7f + 0.3f * tanh((av - 0.7f) / 0.3f))
                buf[i] = (s * 32767f).toInt().coerceIn(-32768, 32767).toShort()
            }
        }

        companion object { const val GAIN = 2f }
    }
}
