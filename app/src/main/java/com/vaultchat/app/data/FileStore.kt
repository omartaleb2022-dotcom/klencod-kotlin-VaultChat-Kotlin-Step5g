package com.vaultchat.app.data

import android.content.Context
import android.net.Uri
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile

/**
 * تخزين الملفات محلياً. بعد ما المستلم ينزّل الملف تُحذف قطعه من قاعدة البيانات،
 * فنسخة الجهاز هي الوحيدة؛ لذلك تُحفظ بـ filesDir (لا cacheDir).
 */
class FileStore(private val ctx: Context) {
    private val root = File(ctx.filesDir, "chat_files").apply { mkdirs() }
    private val outDir = File(ctx.filesDir, "outbox").apply { mkdirs() }
    private val voiceDir = File(ctx.cacheDir, "voice").apply { mkdirs() }
    val onceDir = File(ctx.cacheDir, "once").apply { mkdirs() }

    fun outboxFile(k: String) = File(outDir, k)
    fun savedFile(cid: String, k: String) = File(File(root, cid).apply { mkdirs() }, k)
    fun exists(cid: String, k: String) = File(File(root, cid), k).let { it.exists() && it.length() > 0 }
    fun voiceFile(cid: String, k: String) = File(voiceDir, "${cid}_$k")
    fun tmpFile(cid: String, k: String) = File(File(root, cid).apply { mkdirs() }, "$k.part")
    fun onceFile(k: String) = File(onceDir, k)

    fun delete(cid: String, k: String) {
        File(File(root, cid), k).delete(); voiceFile(cid, k).delete()
    }

    /** ينسخ المحتوى المختار إلى صندوق الصادر ويرجع الحجم. */
    suspend fun copyToOutbox(uri: Uri, k: String): Long = withContext(Dispatchers.IO) {
        val dst = outboxFile(k)
        ctx.contentResolver.openInputStream(uri)?.use { i -> dst.outputStream().use { o -> i.copyTo(o) } }
            ?: throw IllegalArgumentException("unreadable")
        dst.length()
    }

    /** بعد نجاح الإرسال: ينقل ملف الصادر إلى التخزين الدائم (أو يحذفه إن كان مشاهدة لمرة واحدة). */
    suspend fun finishOutgoing(cid: String, k: String, keep: Boolean, voice: Boolean) = withContext(Dispatchers.IO) {
        val src = outboxFile(k)
        if (!src.exists()) return@withContext
        if (!keep) { src.delete(); return@withContext }
        val dst = if (voice) voiceFile(cid, k) else savedFile(cid, k)
        if (!src.renameTo(dst)) { src.copyTo(dst, overwrite = true); src.delete() }
    }

    /** القطعة [i] من الملف كـ base64 بدون بادئة. */
    suspend fun readChunkB64(f: File, i: Int): String = withContext(Dispatchers.IO) {
        RandomAccessFile(f, "r").use { raf ->
            val off = i.toLong() * MediaUtil.RAW
            val len = minOf(MediaUtil.RAW.toLong(), f.length() - off).toInt().coerceAtLeast(0)
            val buf = ByteArray(len)
            raf.seek(off); raf.readFully(buf)
            Base64.encodeToString(buf, Base64.NO_WRAP)
        }
    }
}
