package com.vaultchat.app.data

import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/** صندوق الصادر الدائم للملفات والرسائل الصوتية (يُستأنف الرفع بعد إغلاق التطبيق أو انقطاع النت). */
class OutboxStore(private val prefs: SharedPreferences) {
    private fun key(uid: String) = "outbox_$uid"

    fun load(uid: String): List<OutItem> = runCatching {
        val a = JSONArray(prefs.getString(key(uid), "[]"))
        (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            OutItem(
                k = o.getString("k"), peer = o.getString("peer"), type = o.getString("type"), ts = o.optLong("ts"),
                name = o.optString("name"), size = o.optLong("size"), mime = o.optString("mime"),
                kind = o.optString("kind"), n = o.optInt("n", 1), thumb = o.optString("thumb"),
                once = o.optBoolean("once"), dur = o.optInt("dur"), done = o.optInt("done"),
                reply = o.optString("rk").takeIf { it.isNotEmpty() }
                    ?.let { ReplyRef(it, o.optString("rf"), o.optString("rt")) },
            )
        }
    }.getOrDefault(emptyList())

    fun save(uid: String, list: List<OutItem>) {
        val a = JSONArray()
        list.forEach {
            a.put(JSONObject().apply {
                put("k", it.k); put("peer", it.peer); put("type", it.type); put("ts", it.ts)
                put("name", it.name); put("size", it.size); put("mime", it.mime); put("kind", it.kind)
                put("n", it.n); put("thumb", it.thumb); put("once", it.once); put("dur", it.dur); put("done", it.done)
                it.reply?.let { r -> put("rk", r.k); put("rf", r.from); put("rt", r.t) }
            })
        }
        prefs.edit().putString(key(uid), a.toString()).apply()
    }
}
