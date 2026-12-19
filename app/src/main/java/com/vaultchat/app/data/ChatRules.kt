package com.vaultchat.app.data

/** فلاتر الإرسال (نفس chatBlock و isMuted في النسخة القديمة). ترجع نص الرفض أو null. */
object ChatRules {
    private val LINK_RE = Regex(
        """(https?://|www\.|t\.me/|wa\.me/|\b[a-z0-9-]{2,}\.(com|net|org|io|me|ly|xyz|info|app|co|tv|gg|link|site|online|cc)\b)""",
        RegexOption.IGNORE_CASE,
    )
    private val DIACRITICS = Regex("[\u064B-\u0652\u0640]")
    private fun norm(t: String) = t.lowercase().replace(DIACRITICS, "")

    fun isMuted(m: MuteInfo?, now: Long): Boolean {
        val u = m?.until ?: return false
        return u == 0L || u > now
    }

    /**
     * @param role "owner" | "mod" | ""  — المالك مستثنى بالكامل، والمشرف/المالك مستثنيان من الإغلاق العام.
     * @param lastSentAt وقت آخر رسالة أرسلتها (للوضع البطيء)
     */
    fun block(text: String, cfg: ChatConfig, role: String, now: Long, lastSentAt: Long): String? {
        if (role == "owner") return null
        if (cfg.lockdownOn && !(cfg.lockdownUntil != 0L && cfg.lockdownUntil <= now) && role.isEmpty()) {
            return cfg.lockdownText.ifBlank { "المحادثة مغلقة مؤقتاً من الإدارة" }
        }
        if (cfg.slowSeconds > 0) {
            val left = Math.ceil((lastSentAt + cfg.slowSeconds * 1000L - now) / 1000.0).toInt()
            if (left > 0) return "الوضع البطيء: انتظر $left ثانية"
        }
        if (cfg.noLinks && LINK_RE.containsMatchIn(text)) return "الروابط ممنوعة حالياً"
        if (cfg.badWords.isNotBlank()) {
            val n = norm(text)
            for (w in cfg.badWords.split(Regex("[,\\n،]+"))) {
                val x = norm(w.trim())
                if (x.length >= 2 && n.contains(x)) return "رسالتك تحتوي كلمات ممنوعة"
            }
        }
        return null
    }
}
