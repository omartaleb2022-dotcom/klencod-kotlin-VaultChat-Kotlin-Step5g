package com.vaultchat.app.data

import android.content.Context
import android.util.Base64
import com.google.firebase.database.DatabaseReference
import com.google.firebase.database.ServerValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.util.concurrent.atomic.AtomicInteger

class TransferCancelled : Exception("cancel")
/** القطع انحذفت من القاعدة (المستلم نزّلها أو انتهت صلاحيتها) */
class FileGone : Exception("gone")

/**
 * رفع/تنزيل الملفات والصوتيات كقطع داخل Realtime Database.
 * - قاعدة المستخدمين (of-chat-4c6c8): voiceData/{cid}/{key}/c{i} + fileAck/{cid}/{key}
 * - قاعدة الاحتياط attak-687bf: chatFiles/{cid}/{key}/c{i} (قراءة فقط، لرسائل fb=1 القادمة من النسخة القديمة)
 * الرسالة نفسها دائماً بقاعدة المستخدمين: chats/{cid}/messages/{key}
 */
class FileRepository(ctx: Context) {
    private val db get() = NativeFirebase.db
    val store = FileStore(ctx)
    private val stDay get() = System.currentTimeMillis() / 86_400_000L

    private fun ref(cid: String, k: String, fb: Boolean, suffix: String = ""): DatabaseReference =
        if (fb) NativeFirebase.attakDb.getReference("chatFiles/$cid/$k$suffix")
        else db.getReference("voiceData/$cid/$k$suffix")

    /** إعادة المحاولة لكل قطعة على حدة (نت ضعيف) بدل ما يفشل الملف كله. */
    private suspend fun <T> withRetry(max: Int, timeoutMs: Long, baseMs: Long, cancelled: () -> Boolean, op: suspend () -> T): T {
        var t = 0
        while (true) {
            try {
                return withTimeout(timeoutMs) { op() }
            } catch (e: TimeoutCancellationException) {
                if (cancelled()) throw TransferCancelled()
                if (t >= max) throw IOException("timeout")
            } catch (e: CancellationException) {
                throw e
            } catch (e: TransferCancelled) {
                throw e
            } catch (e: FileGone) {
                throw e
            } catch (e: Throwable) {
                if (cancelled()) throw TransferCancelled()
                if (t >= max) throw e
            }
            delay(minOf(8000L, baseMs * (1L shl t)))
            t++
        }
    }

    // ---------------- الرفع ----------------

    /** يرفع القطع [startAt, n) من [f] إلى voiceData/{cid}/{k}/c{i}. يستأنف من startAt. */
    suspend fun uploadChunks(
        cid: String, k: String, f: File, n: Int, startAt: Int,
        onChunk: (doneChunks: Int, sentBytes: Long) -> Unit, cancelled: () -> Boolean,
    ) {
        val total = f.length()
        for (i in startAt until n) {
            if (cancelled()) throw TransferCancelled()
            val s = store.readChunkB64(f, i)
            if (cancelled()) throw TransferCancelled()
            withRetry(6, 90_000, 800, cancelled) { ref(cid, k, false, "/c$i").setValue(s).await() }
            onChunk(i + 1, minOf(total, (i + 1L) * MediaUtil.RAW))
            delay(60)
        }
    }

    /** رسالة صوتية: data URL كاملة بقيمة واحدة voiceData/{cid}/{k} (نفس النسخة القديمة). */
    suspend fun putVoice(cid: String, k: String, dataUrl: String) {
        withRetry(6, 90_000, 800, { false }) { db.getReference("voiceData/$cid/$k").setValue(dataUrl).await() }
    }

    /** كتابة واحدة ذرّية: الرسالة + ملخص المحادثة عند الطرفين (نفس commitItem). */
    suspend fun commit(key: String, me: String, peer: String, type: String, payload: Map<String, Any?>, last: String) {
        val cid = chatId(me, peer)
        val up = HashMap<String, Any?>()
        val msg = hashMapOf<String, Any?>("from" to me, "type" to type, "ts" to ServerValue.TIMESTAMP)
        msg.putAll(payload)
        up["chats/$cid/messages/$key"] = msg
        for ((x, y) in listOf(me to peer, peer to me)) {
            val b = "userChats/$x/$y/"
            up[b + "last"] = last
            up[b + "lt"] = type
            up[b + "lastFrom"] = me
            up[b + "ts"] = ServerValue.TIMESTAMP
            up[b + "unread"] = if (x == me) 0 else ServerValue.increment(1)
            up[b + (if (x == me) "sm" else "sh")] = stDay
        }
        try {
            withTimeout(60_000) { db.reference.updateChildren(up).await() }
        } catch (e: TimeoutCancellationException) {
            throw IOException("timeout")
        }
    }

    suspend fun removeChunks(cid: String, k: String, fb: Boolean) {
        runCatching { ref(cid, k, fb).removeValue().await() }
    }

    // ---------------- التنزيل ----------------

    /**
     * ينزّل كل قطع الملف (6 بالتوازي) ويكتبها بمكانها الصحيح داخل [dst].
     * @throws FileGone لو القطع غير موجودة، [TransferCancelled] عند الإلغاء.
     */
    suspend fun download(cid: String, m: ChatMessage, dst: File, onProgress: (Long) -> Unit, cancelled: () -> Boolean) {
        val n = m.n
        dst.parentFile?.mkdirs()
        val tmp = File(dst.path + ".part")
        tmp.delete()
        try {
            RandomAccessFile(tmp, "rw").use { raf ->
                val mu = Mutex()
                var got = 0L
                val next = AtomicInteger(0)
                coroutineScope {
                    repeat(minOf(6, n)) {
                        launch(Dispatchers.IO) {
                            while (true) {
                                if (cancelled()) throw TransferCancelled()
                                val i = next.getAndIncrement()
                                if (i >= n) break
                                val s = withRetry(5, 40_000, 1200, cancelled) {
                                    ref(cid, m.key, m.fb, "/c$i").get().await().getValue(String::class.java)
                                } ?: throw FileGone()
                                val bytes = Base64.decode(s, Base64.DEFAULT)
                                mu.withLock {
                                    raf.seek(i.toLong() * MediaUtil.RAW)
                                    raf.write(bytes)
                                    got += bytes.size
                                    onProgress(got)
                                }
                            }
                        }
                    }
                }
            }
            if (m.size > 0 && tmp.length() != m.size) throw IOException("size mismatch")
            dst.delete()
            if (!tmp.renameTo(dst)) { tmp.copyTo(dst, overwrite = true); tmp.delete() }
        } catch (e: Throwable) {
            tmp.delete()
            throw e
        }
    }

    /**
     * بعد التأكد من حفظ الملف محلياً: نكتب fileAck (قاعدة المستخدمين) ليحذف السيرفر القطع،
     * ونحاول حذفها من هنا أيضاً (إن منعته القواعد يفشل بصمت وهذا مقبول).
     */
    suspend fun ack(cid: String, m: ChatMessage) {
        if (!m.fb) runCatching {
            db.getReference("fileAck/$cid/${m.key}").setValue(mapOf("n" to m.n, "ts" to ServerValue.TIMESTAMP)).await()
        }
        removeChunks(cid, m.key, m.fb)
    }

    // ---------------- الصوتيات ----------------

    /** ملف الصوت المحلي، وإن لم يوجد يُجلب من voiceData ويُحفظ مؤقتاً. */
    suspend fun voiceFile(cid: String, m: ChatMessage): File {
        val f = store.voiceFile(cid, m.key)
        if (f.exists() && f.length() > 0) return f
        val s = withRetry(4, 40_000, 1200, { false }) {
            db.getReference("voiceData/$cid/${m.key}").get().await().getValue(String::class.java)
        } ?: throw FileGone()
        val b64 = s.substringAfter("base64,", "")
        if (b64.isEmpty()) throw FileGone()
        withContext(Dispatchers.IO) { f.writeBytes(Base64.decode(b64, Base64.DEFAULT)) }
        return f
    }

    suspend fun markPlayed(cid: String, k: String) {
        db.getReference("chats/$cid/messages/$k/played").setValue(true).await()
    }
}
