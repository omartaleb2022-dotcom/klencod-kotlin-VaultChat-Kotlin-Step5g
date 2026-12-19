package com.vaultchat.app.data

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sin

/** حزم الملصقات (STK_PACKS) وحركاتها (STK_MV) من النسخة القديمة: [الأيقونة، الإيموجي...] */
object StickerPacks {
    val PACKS: List<Pair<String, List<String>>> = listOf(
        "😀" to "😀 😃 😄 😁 😆 🥹 😅 😂 🤣 🥲 😊 😇 🙂 🙃 😉 😌 😍 🥰 😘 😗 😋 😛 😜 🤪 😎 🤩 🥳 😏 😒 😞 😔 😟 😕 🙁 😣 😖 😫 😩 🥺 😢 😭 😤 😠 😡 🤬 🤯 😳 🥵 🥶 😱 😨 😰 😥 😓 🤗 🤔 🫡 🤭 🤫 😶 😐 😑 😬 🙄 😯 😴 🤤 😷 🤒 🤕 🤢 🤮 🥴 😵 🤠 🥸 😈 👿 👻 💀 🤡 👽 🤖 💩".split(' ').filter { it.isNotBlank() }.distinct(),
        "❤️" to "❤️ 🧡 💛 💚 💙 💜 🖤 🤍 🤎 💔 ❤️‍🔥 💕 💞 💓 💗 💖 💘 💝 💋 😍 🥰 😘 💍 🌹 🥀 💐 🫶 💑 💏".split(' ').filter { it.isNotBlank() }.distinct(),
        "👍" to "👍 👎 👌 🤌 🤏 ✌️ 🤞 🫰 🤟 🤘 🤙 👈 👉 👆 👇 ☝️ ✋ 🤚 🖐️ 🖖 👋 🤝 🙏 👏 🙌 🫶 💪 🦾 ✍️ 🫵 🫱 🫲 🖕 🤲 👀 🧠".split(' ').filter { it.isNotBlank() }.distinct(),
        "🎉" to "🎉 🎊 🎈 🎁 🎂 🍰 🥂 🍾 🏆 🥇 🥈 🥉 🏅 ⭐ 🌟 ✨ 💫 🔥 💯 ✅ ❌ ⚡ 💥 💢 💤 💦 🎵 🎶 🎮 🕹️ 🎲 🎯 ⚽ 🏀 🏈 🎤 🎧".split(' ').filter { it.isNotBlank() }.distinct(),
        "🐱" to "🐶 🐱 🐭 🐹 🐰 🦊 🐻 🐼 🐨 🐯 🦁 🐮 🐷 🐸 🐵 🙈 🙉 🙊 🐔 🐧 🐦 🦅 🦉 🦇 🐺 🐴 🦄 🐝 🦋 🐢 🐍 🐙 🦈 🐬 🐳 🐘 🦒 🐪 🐑".split(' ').filter { it.isNotBlank() }.distinct(),
        "🍕" to "🍕 🍔 🍟 🌭 🥪 🌮 🌯 🥙 🍗 🍖 🥩 🍳 🥞 🧇 🥓 🍞 🧀 🍎 🍌 🍉 🍇 🍓 🍒 🍑 🥭 🍍 🥥 🥑 🌽 🥕 ☕ 🍵 🥤 🧃 🍫 🍩 🍪 🍦 🍿".split(' ').filter { it.isNotBlank() }.distinct(),
        "🚗" to "🚗 🚕 🚙 🏎️ 🚓 🚑 🚒 🚀 ✈️ 🚁 🚢 🏍️ 🚲 🏠 🏢 🕌 🌍 🌙 ☀️ ⛅ 🌧️ ⛈️ ❄️ 🌈 🌊 🏖️ ⛰️ 🔔 📱 💻 📷 🎥 💡 🔑 🔒 💰 💎 📚".split(' ').filter { it.isNotBlank() }.distinct(),
    )

    /** (اسم الحركة، الإيموجي التي تتحرك بها) */
    private val MOVES: List<Pair<String, String>> = listOf(
        "sob" to "😢😭🥺😥😓😞😔😟😣😖😫😩🥹🥲",
        "sad" to "💔🥀😕🙁",
        "lol" to "😂🤣😹",
        "laugh" to "😆😅😁😄😃😀😜🤪😝😛😊🙂🙃😉😇😋🤗😏😌🤭",
        "beat" to "😍🥰",
        "beat" to "❤🧡💛💚💙💜🖤🤍🤎💕💞💓💗💖💘💝💑💏🫶🌹💐",
        "beat" to "😘😗💋",
        "flick" to "🔥",
        "pop" to "💥💢⚡💯❌✅🤯",
        "spin" to "⭐🌟✨💫☀🌍",
        "party" to "🎉🎊🥳🎈🎁🎂🍾🥂🏆🥇🥈🥉🏅🍰",
        "angry" to "😠😡🤬😤👿😈🖕",
        "snore" to "😴🤤💤",
        "shiver" to "😱😨😰😳",
        "shiver" to "🥶",
        "wob" to "🥵💦",
        "wob" to "🤢🤮🤒🤕😷",
        "wob" to "🥴😵",
        "wob" to "🤔🧠",
        "wob" to "🤫😶😐😑😬😯😒🙄🤨🫡",
        "hop" to "😎🤠🥸🤩🤓",
        "wob" to "👻🤡👽💀",
        "wob" to "💩",
        "pop" to "🤖",
        "clap" to "👏🙌",
        "wave" to "👋🤚🖐🖖✋🙏",
        "beat" to "👍👎👌🤌🤏✌🤞🫰🤟🤘🤙🤝💪🦾✍🫵🫱🫲🤲",
        "go" to "👈👉👆👇☝",
        "look" to "👀",
        "hop" to "🐱🐶🐭🐹🐰🦊🐻🐼🐨🐯🦁🐮🐷🐸🐵🐔🐧🐺🐴🐑🐘🦒🐪",
        "wob" to "🙈🙉🙊🐢🐍",
        "go" to "🐦🦅🦉🦇🐝🦋",
        "hop" to "🦄",
        "wob" to "🐙🦈🐬🐳🌊🏖🚢",
        "wob" to "☕🍵🍳🍗🍖🥩🍕🍔🍟🌭🥪🌮🌯🥙🥞🧇🥓",
        "wob" to "🍞🧀🍎🍌🍉🍇🍓🍒🍑🥭🍍🥥🥑🌽🥕🥤🧃🍫🍩🍪🍦🍿",
        "go" to "🚗🚕🚙🏎🚓🚑🚒🏍🚲",
        "go" to "🚀✈🚁",
        "hop" to "⚽🏀🏈🎮🕹🎲🎯",
        "swing" to "🔔",
        "glow" to "💡",
        "spin" to "💎💍",
        "hop" to "💰",
        "hop" to "🎵🎶🎤🎧",
        "float" to "🌙",
        "wob" to "🌧",
        "pop" to "⛈",
        "wob" to "❄",
        "float" to "🌈⛰⛅",
        "wob" to "📱💻📷🎥🔑🔒📚",
        "float" to "🏠🏢🕌",
    )

    fun kindOf(emoji: String): String {
        val t = emoji.trim()
        if (t.isEmpty()) return "float"
        val c = String(Character.toChars(t.codePointAt(0)))
        return MOVES.firstOrNull { it.second.contains(c) }?.first ?: "float"
    }

    private fun wave(t: Float, period: Float) = sin(2.0 * PI * t / period).toFloat()
    private fun arc(t: Float, period: Float) = abs(wave(t, period))
    private fun pos(t: Float, period: Float) = max(0f, wave(t, period))

    /**
     * حركة الملصق عند الزمن [t] بالثواني (معاينة بالمحرر فقط): [دوران بالدرجات، مقياس أفقي، مقياس عمودي،
     * إزاحة أفقية، إزاحة عمودية] — الإزاحة كنسبة من حجم الملصق. مبنية على نفس keyframes الويب (skFloat/skBeat/...).
     */
    fun motion(kind: String, t: Float): FloatArray {
        var rot = 0f; var sx = 1f; var sy = 1f; var tx = 0f; var ty = 0f
        when (kind) {
            "beat" -> { val s = 1f + 0.12f * arc(t, 1.2f); sx = s; sy = s }
            "laugh", "lol" -> { rot = 9f * wave(t, 0.7f); ty = -0.1f * arc(t, 0.7f) }
            "clap" -> { sx = 1f - 0.12f * arc(t, 0.6f); sy = 1f + 0.04f * arc(t, 0.6f) }
            "wave" -> rot = 14f * wave(t, 1f)
            "party" -> { val s = 1f + 0.1f * wave(t, 1f); sx = s; sy = s; rot = 10f * wave(t, 1f) }
            "go" -> { tx = 0.2f * wave(t, 1.6f); ty = -0.05f * arc(t, 1.6f) }
            "sad" -> { ty = 0.12f * arc(t, 1.5f); sx = 1f - 0.05f * arc(t, 1.5f); sy = sx }
            "angry" -> tx = 0.04f * wave(t, 0.25f)
            "sob" -> { ty = 0.08f * arc(t, 1.1f); sx = 1f + 0.04f * arc(t, 1.1f); sy = 1f - 0.05f * arc(t, 1.1f) }
            "hop" -> { ty = -0.28f * pos(t, 1.3f); sy = 1f + 0.06f * pos(t, 1.3f) }
            "flick" -> { sx = 1f + 0.04f * wave(t, 0.9f); sy = 1f - 0.04f * wave(t, 0.9f) }
            "spin" -> rot = 360f * ((t / 7f) % 1f)
            "snore" -> { val s = 1f + 0.08f * wave(t, 2.6f); sx = s; sy = s }
            "shiver" -> { tx = 0.05f * wave(t, 0.35f); rot = 2f * wave(t, 0.35f) }
            "wob" -> { rot = 6f * wave(t, 2f); ty = -0.05f * arc(t, 2f) }
            "swing" -> rot = 16f * wave(t, 1.8f)
            "glow" -> { val s = 1f + 0.05f * wave(t, 1.6f); sx = s; sy = s }
            "pop" -> { val s = 1f + 0.22f * pos(t, 1.5f); sx = s; sy = s; rot = -6f * pos(t, 1.5f) }
            "look" -> tx = 0.12f * wave(t, 2f)
            else -> { rot = 3f * wave(t, 2.4f); ty = -0.12f * arc(t, 2.4f) }   // float
        }
        return floatArrayOf(rot, sx, sy, tx, ty)
    }
}
