package com.vaultchat.app.data

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.util.Base64
import java.io.ByteArrayOutputStream

/**
 * طبقات محرر الحالة (نص / ملصق / رسم). كل الإحداثيات والأحجام نِسَب من عرض/ارتفاع الميديا (0..1)،
 * فنفس الطبقات ترسم بالمعاينة وبالتصدير (صورة 1080 أو طبقة PNG فوق الفيديو) بنفس الشكل.
 */
sealed interface Layer { val id: Long }

/** نص مركزه (x,y)، [size] = ارتفاع الخط كنسبة من العرض */
data class TextLayer(override val id: Long, val text: String, val color: Int, val x: Float, val y: Float, val size: Float = 0.085f, val rot: Float = 0f) : Layer
/** ملصق إيموجي مركزه (x,y)، [size] = حجمه كنسبة من العرض */
data class StickerLayer(override val id: Long, val emoji: String, val x: Float, val y: Float, val size: Float = 0.2f, val rot: Float = 0f) : Layer
data class StrokeLayer(override val id: Long, val color: Int, val pts: List<Pair<Float, Float>>) : Layer

/** مستطيل القص كنسب (0..1) من الصورة الأصلية (بعد تصحيح الاتجاه) */
data class CropRect(val l: Float, val t: Float, val r: Float, val b: Float) {
    /** قص [o] (نسبةً لهذا المستطيل) فوق قص سابق → مستطيل واحد نسبةً للأصل */
    fun then(o: CropRect) = CropRect(l + o.l * (r - l), t + o.t * (b - t), l + o.r * (r - l), t + o.b * (b - t))

    /** يقصّ [bmp] بهذا المستطيل */
    fun apply(bmp: Bitmap): Bitmap {
        val x = (l * bmp.width).toInt().coerceIn(0, bmp.width - 1)
        val y = (t * bmp.height).toInt().coerceIn(0, bmp.height - 1)
        val w = ((r - l) * bmp.width).toInt().coerceIn(1, bmp.width - x)
        val h = ((b - t) * bmp.height).toInt().coerceIn(1, bmp.height - y)
        return Bitmap.createBitmap(bmp, x, y, w, h)
    }
}

/** ما يضيفه المحرر على الحالة قبل النشر */
data class StatusEdit(
    val layers: List<Layer> = emptyList(),
    /** قص الصورة (للصور فقط)؛ الطبقات إحداثياتها نسبةً للصورة بعد القص */
    val crop: CropRect? = null,
    val music: StatusMusic? = null,
    /** كتم صوت الفيديو الأصلي (للفيديو مع موسيقى فقط) */
    val mute: Boolean = false,
)

fun Layer.moveBy(dx: Float, dy: Float): Layer = when (this) {
    is TextLayer -> copy(x = (x + dx).coerceIn(0f, 1f), y = (y + dy).coerceIn(0f, 1f))
    is StickerLayer -> copy(x = (x + dx).coerceIn(0f, 1f), y = (y + dy).coerceIn(0f, 1f))
    else -> this
}

val Layer.rotation: Float get() = when (this) { is TextLayer -> rot; is StickerLayer -> rot; else -> 0f }

fun Layer.rotatedBy(deg: Float): Layer = when (this) {
    is TextLayer -> copy(rot = rot + deg)
    is StickerLayer -> copy(rot = rot + deg)
    else -> this
}

/** يعيد حساب إحداثيات الطبقة بعد قص الصورة بـ [c] (الحجم نسبة من العرض فيتكبّر بقدر 1/عرض القص) */
fun Layer.cropped(c: CropRect): Layer {
    val cw = c.r - c.l
    val ch = c.b - c.t
    fun nx(x: Float) = (x - c.l) / cw
    fun ny(y: Float) = (y - c.t) / ch
    return when (this) {
        is TextLayer -> copy(x = nx(x), y = ny(y), size = (size / cw).coerceIn(0.03f, 0.3f))
        is StickerLayer -> copy(x = nx(x), y = ny(y), size = (size / cw).coerceIn(0.06f, 0.6f))
        is StrokeLayer -> copy(pts = pts.map { nx(it.first) to ny(it.second) })
    }
}

fun Layer.scaledBy(f: Float): Layer = when (this) {
    is TextLayer -> copy(size = (size * f).coerceIn(0.03f, 0.3f))
    is StickerLayer -> copy(size = (size * f).coerceIn(0.06f, 0.6f))
    else -> this
}

object StatusOverlay {
    private const val STROKE_W = 0.014f
    /** أقصى ضلع لطبقة PNG فوق الفيديو (مثل الويب: 720) */
    const val OV_MAX = 720
    const val IMG_MAX = 1080

    private fun textPaint(l: TextLayer, w: Float): Pair<Paint, List<String>> {
        val lines = l.text.split('\n').take(4)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
            textSize = l.size * w
        }
        val widest = lines.maxOfOrNull { p.measureText(it) } ?: 0f
        if (widest > 0.9f * w) p.textSize *= 0.9f * w / widest   // نص طويل ينكمش بدل ما يطلع برا الإطار
        return p to lines
    }

    /** مستطيل الطبقة (بوحدات الرسم) لاختبار اللمس وإطار التحديد، أو null للرسم الحر. */
    fun bounds(l: Layer, w: Float, h: Float): RectF? = when (l) {
        is TextLayer -> {
            val (p, lines) = textPaint(l, w)
            val fm = p.fontMetrics
            val tw = lines.maxOfOrNull { p.measureText(it) } ?: 0f
            val th = (fm.descent - fm.ascent) * lines.size
            RectF(l.x * w - tw / 2, l.y * h - th / 2, l.x * w + tw / 2, l.y * h + th / 2)
        }
        is StickerLayer -> {
            val half = l.size * w * 0.6f
            RectF(l.x * w - half, l.y * h - half, l.x * w + half, l.y * h + half)
        }
        else -> null
    }

    /**
     * @param anim زمن بالثواني لتحريك الملصقات (معاينة المحرر فقط)؛ سالب = بدون حركة (التصدير).
     */
    fun draw(c: Canvas, w: Float, h: Float, layers: List<Layer>, anim: Float = -1f) {
        for (l in layers) when (l) {
            is StrokeLayer -> {
                if (l.pts.isEmpty()) continue
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = l.color; strokeWidth = STROKE_W * w
                    strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
                }
                if (l.pts.size == 1) {
                    p.style = Paint.Style.FILL
                    c.drawCircle(l.pts[0].first * w, l.pts[0].second * h, p.strokeWidth / 2, p)
                } else {
                    p.style = Paint.Style.STROKE
                    val path = Path()
                    l.pts.forEachIndexed { i, (x, y) -> if (i == 0) path.moveTo(x * w, y * h) else path.lineTo(x * w, y * h) }
                    c.drawPath(path, p)
                }
            }
            is TextLayer -> {
                val (p, lines) = textPaint(l, w)
                val fm = p.fontMetrics
                val lh = fm.descent - fm.ascent
                val top = l.y * h - lh * lines.size / 2
                val outline = Paint(p).apply { style = Paint.Style.STROKE; strokeWidth = p.textSize * 0.17f; strokeJoin = Paint.Join.ROUND; color = 0x99000000.toInt() }
                p.style = Paint.Style.FILL; p.color = l.color
                c.save()
                c.rotate(l.rot, l.x * w, l.y * h)
                lines.forEachIndexed { i, t ->
                    val by = top + lh * i - fm.ascent
                    c.drawText(t, l.x * w, by, outline)
                    c.drawText(t, l.x * w, by, p)
                }
                c.restore()
            }
            is StickerLayer -> {
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = l.size * w; textAlign = Paint.Align.CENTER }
                val fm = p.fontMetrics
                val cx = l.x * w
                val cy = l.y * h
                c.save()
                if (anim >= 0f) {
                    val m = StickerPacks.motion(StickerPacks.kindOf(l.emoji), anim)
                    c.translate(m[3] * p.textSize, m[4] * p.textSize)
                    c.rotate(l.rot + m[0], cx, cy)
                    c.scale(m[1], m[2], cx, cy)
                } else c.rotate(l.rot, cx, cy)
                c.drawText(l.emoji, cx, cy - (fm.ascent + fm.descent) / 2, p)
                c.restore()
            }
        }
    }

    /** طبقة شفافة بحجم [w]×[h] (تُنشر PNG فوق الفيديو). */
    fun overlayBitmap(w: Int, h: Int, layers: List<Layer>): Bitmap {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        draw(Canvas(b), w.toFloat(), h.toFloat(), layers)
        return b
    }

    /** يرسم الطبقات على [base] مباشرة ويرجعه. */
    fun drawOnto(base: Bitmap, layers: List<Layer>): Bitmap {
        val b = if (base.isMutable) base else base.copy(Bitmap.Config.ARGB_8888, true)
        draw(Canvas(b), b.width.toFloat(), b.height.toFloat(), layers)
        return b
    }

    fun pngDataUrl(b: Bitmap): String {
        val bos = ByteArrayOutputStream()
        b.compress(Bitmap.CompressFormat.PNG, 100, bos)
        return "data:image/png;base64," + Base64.encodeToString(bos.toByteArray(), Base64.NO_WRAP)
    }
}
