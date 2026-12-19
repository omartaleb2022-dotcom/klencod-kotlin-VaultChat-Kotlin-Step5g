package com.vaultchat.app.data

/** users/{uid} */
data class UserProfile(
    val uid: String = "",
    val name: String = "",
    val email: String = "",
    val code: String = "",
    val photo: String = "",
    val bio: String = "",
    /** موثّق (verified=true وما انتهت مدته) */
    val verified: Boolean = false,
)

/** userChats/{me}/{peer} — ملخص المحادثة بالقائمة الرئيسية */
data class ChatSummary(
    val peer: String,
    val last: String = "",
    val lastType: String = "text",
    val lastFrom: String = "",
    val ts: Long = 0,
    val unread: Int = 0,
)

/** banned/{uid}: true أو {until: millis, ...} */
data class BanInfo(val forever: Boolean, val until: Long = 0, val reason: String = "") {
    fun active(now: Long = System.currentTimeMillis()) = forever || until > now
}

/** الرد على رسالة: يُخزَّن داخل الرسالة نفسها كـ reply:{k,from,t} (نفس النسخة القديمة). */
data class ReplyRef(val k: String, val from: String, val t: String) {
    fun toMap(): Map<String, Any?> = mapOf("k" to k, "from" to from, "t" to t)
}

/** chats/{cid}/messages/{key} */
data class ChatMessage(
    val key: String,
    val from: String,
    val type: String,
    val text: String,
    val ts: Long,
    val edited: Boolean = false,
    // ---- ملفات وصوتيات (الخطوة 4) ----
    val name: String = "",
    val size: Long = 0,
    val mime: String = "",
    /** image | video | audio | file */
    val kind: String = "",
    /** عدد القطع داخل voiceData/{cid}/{key}/c0..c{n-1} */
    val n: Int = 1,
    /** صورة مصغّرة data URL */
    val thumb: String = "",
    /** مشاهدة لمرة واحدة */
    val once: Boolean = false,
    /** القطع على قاعدة الاحتياط (attak-687bf) بدل قاعدة المستخدمين */
    val fb: Boolean = false,
    /** مدة الرسالة الصوتية بالثواني */
    val dur: Int = 0,
    val played: Boolean = false,
    // ---- الرد والتفاعلات والحذف (الخطوة 2 المؤجلة) ----
    val reply: ReplyRef? = null,
    /** التفاعلات: uid ← إيموجي (chats/{cid}/messages/{key}/react/{uid}) */
    val react: Map<String, String> = emptyMap(),
    /** علامة حذف من عند الجميع (del:true) — لا تُعرض أبداً */
    val del: Boolean = false,
)

/** chats/{cid}/meta/{uid}: علامات التسليم والقراءة والكتابة */
data class PeerMeta(val read: Long = 0, val delivered: Long = 0, val typing: Long = 0)

/** إعدادات الإدارة من config/ التي تؤثر على الإرسال */
data class ChatConfig(
    val lockdownOn: Boolean = false,
    val lockdownUntil: Long = 0,
    val lockdownText: String = "",
    val slowSeconds: Int = 0,
    val noLinks: Boolean = false,
    val badWords: String = "",
)

/** muted/{uid}: until = 0 كتم دائم، أو وقت الانتهاء */
data class MuteInfo(val until: Long?)

/** عنصر بصندوق الصادر الدائم: ملف أو رسالة صوتية قيد الرفع (يبقى حتى بعد إغلاق التطبيق). */
data class OutItem(
    val k: String,
    val peer: String,
    /** file | voice */
    val type: String,
    val ts: Long,
    val name: String = "",
    val size: Long = 0,
    val mime: String = "",
    val kind: String = "",
    val n: Int = 1,
    val thumb: String = "",
    val once: Boolean = false,
    val dur: Int = 0,
    /** عدد القطع التي رُفعت فعلاً (للاستئناف) */
    val done: Int = 0,
    /** رد على رسالة (يُحفظ مع الصادر ليبقى بعد إغلاق التطبيق) */
    val reply: ReplyRef? = null,
)

enum class TStatus { Waiting, Active, Failed }

/** حالة رفع/تنزيل جارٍ لرسالة معيّنة */
data class Transfer(
    val up: Boolean,
    val got: Long = 0,
    val total: Long = 0,
    val status: TStatus = TStatus.Waiting,
    /** بايت بالثانية (0 = غير معروف بعد) */
    val bps: Long = 0,
)

/** فتح صورة/فيديو بملء الشاشة */
data class ViewerItem(val path: String, val kind: String, val name: String, val mime: String, val canSave: Boolean = true, val once: Boolean = false)

// ================= الحالات (الخطوة 5) =================

/** موسيقى الحالة: مقطع معاينة https (iTunes) يبدأ من الثانية [start] */
data class StatusMusic(val title: String, val artist: String, val url: String, val start: Int = 0, val cover: String = "")

/** statuses/{owner}/{sid} — الميديا نفسها بقاعدة الحالات: statusData/{owner}/{sid} */
data class StatusItem(
    val sid: String,
    val owner: String,
    /** image | video */
    val type: String,
    val ts: Long,
    /** صورة مصغّرة data URL */
    val thumb: String = "",
    val dur: Double = 0.0,
    /** db = صورة بقيمة واحدة، dbc = فيديو مقطّع c0..c{n-1} + n */
    val src: String = "db",
    val cap: String = "",
    /** فيه طبقة نص/ملصقات PNG بـ statusData/{owner}/{sid}/ov */
    val hasOv: Boolean = false,
    /** كتم صوت الفيديو الأصلي لأن عليه موسيقى */
    val mute: Boolean = false,
    val music: StatusMusic? = null,
)

/** كل حالات شخص (آخر 24 ساعة) للقائمة */
data class StatusGroup(val owner: String, val items: List<StatusItem>, val allSeen: Boolean)

/** عنصر من statusViews/{owner}/{sid}/{uid} أو statusLikes/...: الوقت بالميلي ثانية */
data class StatusReaction(val uid: String, val ts: Long)

/** حالة النشر الجارية: [fraction] من 0 لـ 1، و[extra] نص إضافي مثل "12.3 MB متبقي" */
data class StatusUpload(val fraction: Float, val extra: String = "")

/** عارض الحالات المفتوح */
data class StatusView(
    val owner: String,
    val items: List<StatusItem>,
    val index: Int,
    val media: java.io.File? = null,
    val overlay: java.io.File? = null,
    val loading: Boolean = true,
    val liked: Boolean = false,
    /** لصاحب الحالة فقط */
    val viewCount: Int = 0,
    val likeCount: Int = 0,
)

