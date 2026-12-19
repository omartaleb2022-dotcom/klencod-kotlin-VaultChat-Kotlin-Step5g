package com.vaultchat.app.data

import com.google.firebase.database.ChildEventListener
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.MutableData
import com.google.firebase.database.Query
import com.google.firebase.database.ServerValue
import com.google.firebase.database.Transaction
import com.google.firebase.database.ValueEventListener
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.tasks.await
import java.util.TreeMap
import kotlin.coroutines.resume

class ChatRepository {
    companion object { const val PAGE = 50 }

    private val db get() = NativeFirebase.db
    private val stDay get() = System.currentTimeMillis() / 86_400_000L

    /** يحوّل عقدة رسالة إلى [ChatMessage] (نفس الحقول التي تكتبها النسخة القديمة). */
    private fun parse(s: DataSnapshot): ChatMessage? {
        val k = s.key ?: return null
        val rp = s.child("reply")
        val reply = if (rp.exists()) ReplyRef(
            k = rp.child("k").getValue(String::class.java).orEmpty(),
            from = rp.child("from").getValue(String::class.java).orEmpty(),
            t = rp.child("t").getValue(String::class.java).orEmpty(),
        ) else null
        val react = HashMap<String, String>()
        s.child("react").children.forEach { r ->
            val e = r.getValue(String::class.java)
            val u = r.key
            if (u != null && !e.isNullOrEmpty()) react[u] = e
        }
        return ChatMessage(
            key = k,
            from = s.child("from").getValue(String::class.java).orEmpty(),
            type = s.child("type").getValue(String::class.java) ?: "text",
            text = s.child("text").getValue(String::class.java).orEmpty(),
            ts = (s.child("ts").value as? Number)?.toLong() ?: System.currentTimeMillis(),
            edited = s.child("edited").value != null,
            name = s.child("name").getValue(String::class.java).orEmpty(),
            size = (s.child("size").value as? Number)?.toLong() ?: 0L,
            mime = s.child("mime").getValue(String::class.java).orEmpty(),
            kind = s.child("kind").getValue(String::class.java).orEmpty(),
            n = ((s.child("n").value as? Number)?.toInt() ?: 1).coerceAtLeast(1),
            thumb = s.child("thumb").getValue(String::class.java).orEmpty(),
            once = s.child("once").value.let { it != null && it != false && it != 0L },
            fb = s.child("fb").value.let { it != null && it != false && it != 0L },
            dur = (s.child("dur").value as? Number)?.toInt() ?: 0,
            played = s.child("played").value == true,
            reply = reply,
            react = react,
            del = s.child("del").value.let { it != null && it != false && it != 0L },
        )
    }

    /**
     * يتابع نتيجة استعلام على رسائل محادثة (إضافة/تعديل/حذف) كقائمة مرتبة بالمفتاح.
     * [onInitial] يُستدعى مرة واحدة بعدد ما رجع أول مرة (يُستخدم لمعرفة إن بقيت رسائل أقدم).
     */
    private fun observeQuery(q: Query, onInitial: ((Int) -> Unit)? = null): Flow<List<ChatMessage>> = callbackFlow {
        val map = TreeMap<String, ChatMessage>()
        fun put(s: DataSnapshot) {
            val m = parse(s) ?: return
            map[m.key] = m
            trySend(map.values.toList())
        }
        val l = object : ChildEventListener {
            override fun onChildAdded(s: DataSnapshot, prev: String?) = put(s)
            override fun onChildChanged(s: DataSnapshot, prev: String?) = put(s)
            override fun onChildRemoved(s: DataSnapshot) { s.key?.let { map.remove(it) }; trySend(map.values.toList()) }
            override fun onChildMoved(s: DataSnapshot, prev: String?) {}
            override fun onCancelled(e: DatabaseError) {}
        }
        q.addChildEventListener(l)
        // لو ما في نتائج ما رح يجي child_added؛ نرسل قائمة فاضية. ونبلّغ بعدد النتائج الأولى.
        val once = object : ValueEventListener {
            override fun onDataChange(s: DataSnapshot) {
                if (!s.exists()) trySend(emptyList())
                onInitial?.invoke(s.childrenCount.toInt())
            }
            override fun onCancelled(e: DatabaseError) { onInitial?.invoke(0) }
        }
        q.addListenerForSingleValueEvent(once)
        awaitClose { q.removeEventListener(l) }
    }

    /**
     * آخر [limit] رسالة، مرتبة بالمفتاح (مفاتيح push مرتبة زمنياً).
     * تحميل الأقدم = إعادة الاشتراك بحد أكبر (limit + PAGE): نافذة واحدة متصلة بدون فجوات،
     * والصفحات الأولى تأتي من كاش Firebase المحلي فوراً. [onInitial] = عدد ما رجع أول مرة.
     */
    fun observeMessages(cid: String, limit: Int = PAGE, onInitial: ((Int) -> Unit)? = null): Flow<List<ChatMessage>> =
        observeQuery(db.getReference("chats/$cid/messages").limitToLast(limit), onInitial)

    fun observeMeta(cid: String, who: String): Flow<PeerMeta> = callbackFlow {
        val ref = db.getReference("chats/$cid/meta/$who")
        val l = object : ValueEventListener {
            override fun onDataChange(s: DataSnapshot) {
                trySend(
                    PeerMeta(
                        read = (s.child("read").value as? Number)?.toLong() ?: 0,
                        delivered = (s.child("delivered").value as? Number)?.toLong() ?: 0,
                        typing = (s.child("typing").value as? Number)?.toLong() ?: 0,
                    )
                )
            }
            override fun onCancelled(e: DatabaseError) {}
        }
        ref.addValueEventListener(l)
        awaitClose { ref.removeEventListener(l) }
    }

    fun observeConfig(): Flow<ChatConfig> = callbackFlow {
        val ref = db.getReference("config")
        val l = object : ValueEventListener {
            override fun onDataChange(s: DataSnapshot) {
                trySend(
                    ChatConfig(
                        lockdownOn = s.child("lockdown/on").getValue(Boolean::class.java) == true,
                        lockdownUntil = (s.child("lockdown/until").value as? Number)?.toLong() ?: 0,
                        lockdownText = s.child("lockdown/text").getValue(String::class.java).orEmpty(),
                        slowSeconds = ((s.child("slowMode/s").value as? Number)?.toInt() ?: 0).coerceAtLeast(0),
                        noLinks = s.child("noLinks/on").getValue(Boolean::class.java) == true,
                        badWords = s.child("badWords/list").getValue(String::class.java).orEmpty(),
                    )
                )
            }
            override fun onCancelled(e: DatabaseError) {}
        }
        ref.addValueEventListener(l)
        awaitClose { ref.removeEventListener(l) }
    }

    fun observeMute(uid: String): Flow<MuteInfo?> = callbackFlow {
        val ref = db.getReference("muted/$uid")
        val l = object : ValueEventListener {
            override fun onDataChange(s: DataSnapshot) {
                trySend(if (s.exists()) MuteInfo((s.child("until").value as? Number)?.toLong()) else null)
            }
            override fun onCancelled(e: DatabaseError) {}
        }
        ref.addValueEventListener(l)
        awaitClose { ref.removeEventListener(l) }
    }

    /** فرق ساعة الجهاز عن ساعة السيرفر (لحساب "يكتب الآن" و"الوقت الآن" بدقة). */
    fun observeServerOffset(): Flow<Long> = callbackFlow {
        val ref = db.getReference(".info/serverTimeOffset")
        val l = object : ValueEventListener {
            override fun onDataChange(s: DataSnapshot) { trySend((s.value as? Number)?.toLong() ?: 0L) }
            override fun onCancelled(e: DatabaseError) {}
        }
        ref.addValueEventListener(l)
        awaitClose { ref.removeEventListener(l) }
    }

    fun newKey(cid: String): String = db.getReference("chats/$cid/messages").push().key!!

    /** إرسال رسالة نصية: كتابة واحدة ذرّية (رسالة + ملخص المحادثة عند الطرفين). */
    suspend fun sendText(key: String, me: String, peer: String, text: String, reply: Map<String, Any?>? = null) {
        val cid = chatId(me, peer)
        val up = HashMap<String, Any?>()
        val msg = hashMapOf<String, Any?>("from" to me, "type" to "text", "ts" to ServerValue.TIMESTAMP, "text" to text)
        if (reply != null) msg["reply"] = reply
        up["chats/$cid/messages/$key"] = msg
        for ((x, y) in listOf(me to peer, peer to me)) {
            val b = "userChats/$x/$y/"
            up[b + "last"] = text.take(60)
            up[b + "lt"] = "text"
            up[b + "lastFrom"] = me
            up[b + "ts"] = ServerValue.TIMESTAMP
            up[b + "unread"] = if (x == me) 0 else ServerValue.increment(1)
            up[b + (if (x == me) "sm" else "sh")] = stDay
        }
        db.reference.updateChildren(up).await()
    }

    /** "وصلت" لكل رسالة واردة معروضة بالقائمة. */
    suspend fun markDelivered(me: String, peer: String) {
        db.getReference("chats/${chatId(me, peer)}/meta/$me/delivered").setValue(ServerValue.TIMESTAMP).await()
    }

    /** "انقرأت" حتى آخر رسالة واردة ظهرت فعلاً + تصفير العدّاد. */
    suspend fun markRead(me: String, peer: String, maxIncomingTs: Long, clearUnread: Boolean) {
        val cid = chatId(me, peer)
        val meta = db.getReference("chats/$cid/meta/$me")
        meta.child("delivered").setValue(ServerValue.TIMESTAMP)
        if (maxIncomingTs > 0) {
            suspendCancellableCoroutine<Unit> { c ->
                meta.child("read").runTransaction(object : Transaction.Handler {
                    override fun doTransaction(d: MutableData): Transaction.Result {
                        val cur = (d.value as? Number)?.toLong()
                        if (cur != null && cur >= maxIncomingTs) return Transaction.abort()
                        d.value = maxIncomingTs
                        return Transaction.success(d)
                    }
                    override fun onComplete(e: DatabaseError?, ok: Boolean, s: DataSnapshot?) { if (c.isActive) c.resume(Unit) }
                })
            }
        }
        if (clearUnread) db.getReference("userChats/$me/$peer/unread").setValue(0)
    }

    fun setTyping(me: String, peer: String) {
        db.getReference("chats/${chatId(me, peer)}/meta/$me/typing").setValue(ServerValue.TIMESTAMP)
    }

    // ================= الرد والتعديل والحذف والتفاعلات =================

    /** نص المعاينة بقائمة المحادثات (نفس prevText القديمة). */
    private fun prevText(m: ChatMessage): String = when (m.type) {
        "text" -> m.text.take(60)
        "file" -> MediaUtil.kindIcon(m.kind) + m.name.take(50)
        else -> ""
    }

    /** يعيد حساب آخر رسالة بملخص المحادثة عند الطرفين (بعد تعديل/حذف) — نفس refreshLast. */
    suspend fun refreshLast(me: String, peer: String) {
        val cid = chatId(me, peer)
        val s = db.getReference("chats/$cid/messages").limitToLast(6).get().await()
        var last = ""; var lt = "text"; var lastFrom = me; var ts: Long? = null
        s.children.forEach { c ->
            val m = parse(c) ?: return@forEach
            if (m.del) return@forEach
            last = prevText(m); lt = m.type; lastFrom = m.from; ts = m.ts
        }
        val up = HashMap<String, Any?>()
        for ((x, y) in listOf(me to peer, peer to me)) {
            val b = "userChats/$x/$y/"
            up[b + "last"] = last; up[b + "lt"] = lt; up[b + "lastFrom"] = lastFrom
            ts?.let { up[b + "ts"] = it }
        }
        db.reference.updateChildren(up).await()
    }

    /** تعديل نص رسالتي: text + edited:true ثم تحديث المعاينة. */
    suspend fun editText(me: String, peer: String, key: String, text: String) {
        val cid = chatId(me, peer)
        db.getReference("chats/$cid/messages/$key").updateChildren(mapOf("text" to text, "edited" to true)).await()
        runCatching { refreshLast(me, peer) }
    }

    /** تفاعل (إيموجي) على رسالة، أو إزالته لو [emoji] = null. */
    suspend fun setReaction(me: String, peer: String, key: String, emoji: String?) {
        val r = db.getReference("chats/${chatId(me, peer)}/messages/$key/react/$me")
        if (emoji == null) r.removeValue().await() else r.setValue(emoji).await()
    }

    /**
     * حذف من عند الجميع: تُستبدل الرسالة بعلامة {from,type:"text",del:true,ts} (نفس النسخة القديمة
     * حتى تختفي عند الطرف الثاني بنسخة الويب أيضاً)، وتُمسح قطع الصوت، ويُنقص عدّاد غير المقروء عند الطرف الثاني.
     */
    suspend fun deleteForAll(me: String, peer: String, key: String) {
        val cid = chatId(me, peer)
        val up = HashMap<String, Any?>()
        up["chats/$cid/messages/$key"] = hashMapOf<String, Any?>("from" to me, "type" to "text", "del" to true, "ts" to ServerValue.TIMESTAMP)
        up["voiceData/$cid/$key"] = null
        db.reference.updateChildren(up).await()
        // قطع الملفات على قاعدة الاحتياط (إن وُجدت) — فشلها غير مهم
        runCatching { NativeFirebase.attakDb.getReference("chatFiles/$cid/$key").removeValue() }
        runCatching {
            suspendCancellableCoroutine<Unit> { c ->
                db.getReference("userChats/$peer/$me/unread").runTransaction(object : Transaction.Handler {
                    override fun doTransaction(d: MutableData): Transaction.Result {
                        d.value = maxOf(0L, ((d.value as? Number)?.toLong() ?: 0L) - 1)
                        return Transaction.success(d)
                    }
                    override fun onComplete(e: DatabaseError?, ok: Boolean, s: DataSnapshot?) { if (c.isActive) c.resume(Unit) }
                })
            }
        }
        runCatching { refreshLast(me, peer) }
    }

    /** يشيل علامة الحذف نهائياً من القاعدة (بعد ما الطرف الثاني قرأها). */
    suspend fun removeTombstone(cid: String, key: String) {
        db.getReference("chats/$cid/messages/$key").removeValue().await()
    }
}
