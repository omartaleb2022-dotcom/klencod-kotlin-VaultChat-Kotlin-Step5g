package com.vaultchat.app.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** بحث iTunes عن مقاطع معاينة (30 ثانية) لموسيقى الحالات — نفس muSearch بالنسخة القديمة. */
object MusicSearch {
    val CHIPS = listOf("ترند", "عمرو دياب", "فيروز", "ويجز", "راغب علامة", "Taylor Swift", "The Weeknd", "Drake")

    /** @return القائمة، أو null لو فشل الاتصال (ليس نفس القائمة الفارغة) */
    suspend fun search(q: String): List<StatusMusic>? = withContext(Dispatchers.IO) {
        val term = if (q.isBlank() || q == CHIPS[0]) "arabic hits" else q
        val url = "https://itunes.apple.com/search?media=music&entity=song&limit=30&country=sa&term=" + URLEncoder.encode(term, "UTF-8")
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply { connectTimeout = 9000; readTimeout = 9000 }
            if (conn.responseCode != 200) return@withContext null
            val arr = JSONObject(conn.inputStream.bufferedReader().use { it.readText() }).optJSONArray("results")
                ?: return@withContext emptyList()
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.getJSONObject(i)
                val p = o.optString("previewUrl")
                if (!p.startsWith("https://")) null
                else StatusMusic(
                    title = o.optString("trackName").take(120),
                    artist = o.optString("artistName").take(120),
                    url = p,
                    cover = o.optString("artworkUrl100").replace("http:", "https:"),
                )
            }
        } catch (_: Throwable) { null } finally { runCatching { conn?.disconnect() } }
    }

    /** غلاف الأغنية (صغير) */
    suspend fun cover(url: String): Bitmap? = withContext(Dispatchers.IO) {
        if (!url.startsWith("https://")) return@withContext null
        runCatching { URL(url).openStream().use { BitmapFactory.decodeStream(it) } }.getOrNull()
    }
}
