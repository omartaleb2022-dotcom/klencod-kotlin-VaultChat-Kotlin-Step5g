package com.vaultchat.app.data

import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.ValueEventListener
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

/** قراءات Realtime Database كـ Flow (بديل onValue بالويب). */
class UserRepository {
    private val db get() = NativeFirebase.db

    fun observeMe(uid: String): Flow<UserProfile?> = callbackFlow {
        val ref = db.getReference("users/$uid")
        val l = object : ValueEventListener {
            override fun onDataChange(s: DataSnapshot) { trySend(if (s.exists()) parseUser(uid, s) else null) }
            override fun onCancelled(e: DatabaseError) {}
        }
        ref.addValueEventListener(l)
        awaitClose { ref.removeEventListener(l) }
    }

    fun observeBan(uid: String): Flow<BanInfo?> = callbackFlow {
        val ref = db.getReference("banned/$uid")
        val l = object : ValueEventListener {
            override fun onDataChange(s: DataSnapshot) { trySend(parseBan(s)) }
            override fun onCancelled(e: DatabaseError) {}
        }
        ref.addValueEventListener(l)
        awaitClose { ref.removeEventListener(l) }
    }

    fun observeChats(uid: String): Flow<List<ChatSummary>> = callbackFlow {
        val ref = db.getReference("userChats/$uid")
        val l = object : ValueEventListener {
            override fun onDataChange(s: DataSnapshot) {
                val list = s.children.mapNotNull { c ->
                    val peer = c.key ?: return@mapNotNull null
                    ChatSummary(
                        peer = peer,
                        last = c.child("last").value?.toString().orEmpty(),
                        lastType = c.child("lt").getValue(String::class.java) ?: "text",
                        lastFrom = c.child("lastFrom").getValue(String::class.java).orEmpty(),
                        ts = (c.child("ts").value as? Number)?.toLong() ?: 0,
                        unread = (c.child("unread").value as? Number)?.toInt() ?: 0,
                    )
                }.sortedByDescending { it.ts }
                trySend(list)
            }
            override fun onCancelled(e: DatabaseError) {}
        }
        ref.addValueEventListener(l)
        awaitClose { ref.removeEventListener(l) }
    }

    suspend fun getUser(uid: String): UserProfile? {
        val s = db.getReference("users/$uid").get().await()
        return if (s.exists()) parseUser(uid, s) else null
    }

    private fun parseBan(s: DataSnapshot): BanInfo? = when {
        s.value == true -> BanInfo(true)
        s.hasChildren() -> BanInfo(
            false,
            (s.child("until").value as? Number)?.toLong() ?: 0,
            s.child("reason").getValue(String::class.java).orEmpty(),
        )
        else -> null
    }

    /** بحث عالمي بالرمز (8 أرقام) أو اسم المستخدم الخاص؛ المحظورون ما يظهرون. */
    suspend fun findByCode(term: String): UserProfile? {
        var code = term.trim().removePrefix("@")
        if (code.length < 8 || Regex("[.#$\\[\\]/\\s]").containsMatchIn(code)) return null
        val lc = code.lowercase()
        code = when {
            lc == Const.DEVU.lowercase() -> Const.DEV
            lc == Const.MODU.lowercase() -> Const.MOD
            code == Const.DEV || code == Const.MOD -> "00000000"
            else -> code
        }
        return try {
            val c = db.getReference("codes/$code").get().await()
            if (!c.exists()) return null
            val fu = c.getValue(String::class.java) ?: return null
            val us = db.getReference("users/$fu").get().await()
            if (!us.exists()) return null
            val ban = runCatching { parseBan(db.getReference("banned/$fu").get().await()) }.getOrNull()
            if (ban != null && ban.active()) null else parseUser(fu, us)
        } catch (_: Throwable) { null }
    }

    suspend fun updateProfile(uid: String, name: String, bio: String) {
        db.getReference("users/$uid").updateChildren(mapOf("name" to name, "bio" to bio)).await()
    }

    suspend fun setPhoto(uid: String, dataUrl: String) {
        db.getReference("users/$uid/photo").setValue(dataUrl).await()
    }

    private fun parseUser(uid: String, s: DataSnapshot) = UserProfile(
        uid = uid,
        name = s.child("name").getValue(String::class.java).orEmpty(),
        email = s.child("email").getValue(String::class.java).orEmpty(),
        code = s.child("code").value?.toString().orEmpty(),
        photo = s.child("photo").getValue(String::class.java).orEmpty(),
        bio = s.child("bio").getValue(String::class.java).orEmpty(),
        verified = s.child("verified").getValue(Boolean::class.java) == true &&
            !(((s.child("verifiedUntil").value as? Number)?.toLong() ?: 0L).let { it > 0 && it <= System.currentTimeMillis() }),
    )
}
