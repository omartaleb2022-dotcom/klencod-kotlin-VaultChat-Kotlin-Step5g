package com.vaultchat.app.data

import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** فحص الإيميل الحقيقي: قائمة مؤقتة + سجل MX للدومين عبر DNS over HTTPS (نفس منطق emailReal). */
object EmailCheck {
    enum class Verdict { OK, BAD, DISPOSABLE }

    private val FORMAT = Regex("^[A-Za-z0-9._%+\\-]+@[A-Za-z0-9\\-]+(\\.[A-Za-z0-9\\-]+)*\\.[A-Za-z]{2,}$")
    val SIMPLE = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")

    private val DISP = setOf(
        "mailinator.com", "guerrillamail.com", "guerrillamail.net", "guerrillamail.org", "sharklasers.com", "grr.la", "10minutemail.com", "10minutemail.net", "tempmail.com", "temp-mail.org", "temp-mail.io", "tempmailo.com", "tempmail.net", "throwawaymail.com", "yopmail.com", "yopmail.fr", "yopmail.net", "trashmail.com", "trashmail.net", "getnada.com", "nada.email", "maildrop.cc", "dispostable.com", "fakeinbox.com", "mintemail.com", "mohmal.com", "emailondeck.com", "moakt.com", "mytemp.email", "burnermail.io", "spamgourmet.com", "mailnesia.com", "discard.email", "discardmail.com", "fakemail.net", "minutemail.com", "tmpmail.org", "tmpmail.net", "tempinbox.com", "tempr.email", "inboxkitten.com", "anonbox.net", "harakirimail.com", "mailcatch.com", "meltmail.com", "spambox.us", "33mail.com", "emltmp.com", "tmail.ws", "tmailor.com", "internxt.com", "cs.email", "luxusmail.org", "dropmail.me", "gmailnator.com", "mail.tm", 
    )

    suspend fun verdict(email: String): Verdict {
        if (!FORMAT.matches(email) || email.length > 254 || email.contains("..")) return Verdict.BAD
        val d = email.substringAfter('@').lowercase()
        if (d in DISP) return Verdict.DISPOSABLE
        return if (hasMx(d) == false) Verdict.BAD else Verdict.OK
    }

    /** true = فيه MX، false = ما فيه، null = ما قدرنا نتحقق (نسمح) */
    private suspend fun hasMx(domain: String): Boolean? = withContext(Dispatchers.IO) {
        val urls = listOf(
            "https://dns.google/resolve?name=${URLEncoder.encode(domain, "UTF-8")}&type=MX",
            "https://cloudflare-dns.com/dns-query?name=${URLEncoder.encode(domain, "UTF-8")}&type=MX",
        )
        for (u in urls) {
            try {
                val c = URL(u).openConnection() as HttpURLConnection
                c.connectTimeout = 5000; c.readTimeout = 5000
                c.setRequestProperty("accept", "application/dns-json")
                val body = c.inputStream.bufferedReader().use { it.readText() }
                val j = JSONObject(body)
                val ans = j.optJSONArray("Answer")
                if (ans != null && ans.length() > 0) return@withContext true
                if (j.optInt("Status", 0) == 3) return@withContext false // NXDOMAIN
                return@withContext (ans != null && ans.length() > 0)
            } catch (_: Exception) { /* جرّب المزوّد التالي */ }
        }
        null
    }
}
