package com.vaultchat.app.ui

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.Uri
import android.util.Base64
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.vaultchat.app.data.*
import com.vaultchat.app.notifications.PushTokenStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.launch

sealed interface Screen {
    data object Loading : Screen
    data object Auth : Screen
    data class Verify(val email: String) : Screen
    data object Home : Screen
    data class Chat(val peer: String) : Screen
    data object Search : Screen
    data class Profile(val peer: String, val from: Screen) : Screen
    data class StatusViewer(val owner: String) : Screen
}

data class SearchState(
    val loading: Boolean = false,
    val local: List<UserProfile> = emptyList(),
    val global: UserProfile? = null,
    val done: Boolean = false,
)

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val auth = AuthRepository()
    private val users = UserRepository()
    private val chatRepo = ChatRepository()
    private val files = FileRepository(app)
    private val statusRepo = StatusRepository(app)
    private val outboxStore = OutboxStore(app.getSharedPreferences("vault_native", Context.MODE_PRIVATE))
    val audio = AudioController()
    private val prefs = app.getSharedPreferences("vault_native", Context.MODE_PRIVATE)

    private val _screen = MutableStateFlow<Screen>(Screen.Loading)
    val screen: StateFlow<Screen> = _screen.asStateFlow()

    private val _toast = MutableStateFlow<String?>(null)
    val toast: StateFlow<String?> = _toast.asStateFlow()
    fun toastShown() { _toast.value = null }

    /** تقدّم ضغط الفيديو قبل الإرسال (0..1)، أو null لو ما في ضغط جارٍ */
    private val _compress = MutableStateFlow<Float?>(null)
    val compress: StateFlow<Float?> = _compress.asStateFlow()
    private var compressJob: Job? = null
    private var compressCancelled = false
    fun cancelCompress() { compressCancelled = true; compressJob?.cancel() }

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _me = MutableStateFlow<UserProfile?>(null)
    val me: StateFlow<UserProfile?> = _me.asStateFlow()

    private val _chats = MutableStateFlow<List<ChatSummary>>(emptyList())
    val chats: StateFlow<List<ChatSummary>> = _chats.asStateFlow()

    /** كاش بيانات الأشخاص (الاسم والصورة) للقائمة. */
    private val _people = MutableStateFlow<Map<String, UserProfile>>(emptyMap())
    val people: StateFlow<Map<String, UserProfile>> = _people.asStateFlow()

    // ---- المحادثة المفتوحة ----
    private val _messages = MutableStateFlow<List<ChatMessage>>(emptyList())

    // ---- تحميل الأقدم / الحذف من عندي / علامات الحذف (قبل init لأن stopSession قد تُستدعى مبكراً) ----
    private val _hidden = MutableStateFlow<Set<String>>(emptySet())
    private val _hasMore = MutableStateFlow(false)
    /** يوجد رسائل أقدم بالقاعدة لم تُحمَّل بعد */
    val hasMoreOlder: StateFlow<Boolean> = _hasMore.asStateFlow()
    private val _olderBusy = MutableStateFlow(false)
    val olderBusy: StateFlow<Boolean> = _olderBusy.asStateFlow()
    private var liveLimit = ChatRepository.PAGE
    private var liveJob: Job? = null

    // ---- الملفات والصوتيات (الخطوة 4) — قاعدة المستخدمين of-chat-4c6c8 ----
    /** صندوق الصادر الدائم: ملفات/صوتيات لم تكتمل بعد */
    private val _out = MutableStateFlow<List<OutItem>>(emptyList())
    private val _xfers = MutableStateFlow<Map<String, Transfer>>(emptyMap())
    val xfers: StateFlow<Map<String, Transfer>> = _xfers.asStateFlow()
    /** مفاتيح الرسائل التي ملفها موجود على الجهاز */
    private val _have = MutableStateFlow<Set<String>>(emptySet())
    val have: StateFlow<Set<String>> = _have.asStateFlow()
    /** ملفات انحذفت قطعها من القاعدة ولا نسخة عندنا */
    private val _gone = MutableStateFlow<Set<String>>(emptySet())
    val gone: StateFlow<Set<String>> = _gone.asStateFlow()
    private val _onceOpened = MutableStateFlow<Set<String>>(emptySet())
    val onceOpened: StateFlow<Set<String>> = _onceOpened.asStateFlow()
    private val _onceBusy = MutableStateFlow<Set<String>>(emptySet())
    val onceBusy: StateFlow<Set<String>> = _onceBusy.asStateFlow()
    private val _onceView = MutableStateFlow<ViewerItem?>(null)
    val onceView: StateFlow<ViewerItem?> = _onceView.asStateFlow()

    // ---- الحالات + الإعجابات والمشاهدات (الخطوة 5) ----
    // statuses/statusViews/statusLikes على قاعدة المستخدمين، وميديا الحالات على قاعدة الحالات vault-chat-7ala-w
    private val statusMap = MutableStateFlow<Map<String, List<StatusItem>>>(emptyMap())
    private val seenIds = MutableStateFlow<List<String>>(emptyList())
    private val statusNow = MutableStateFlow(System.currentTimeMillis())
    private val statusJobs = HashMap<String, Job>()

    /** تبويب الرئيسية المفتوح (0 = المحادثات، 1 = الحالات...). بالـ ViewModel لأن الرجوع من عارض الحالات يعيد بناء الشاشة. */
    private val _homeTab = MutableStateFlow(0)
    val homeTab: StateFlow<Int> = _homeTab.asStateFlow()
    fun setHomeTab(i: Int) { _homeTab.value = i }

    private fun activeOf(list: List<StatusItem>?, now: Long): List<StatusItem> =
        list.orEmpty().filter { it.ts > now - StatusConst.DAY }.sortedBy { it.ts }

    /** حالاتي الفعّالة (آخر 24 ساعة) */
    val myStatuses: StateFlow<List<StatusItem>> = combine(statusMap, statusNow, _me) { m, now, me -> activeOf(m[me?.uid], now) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** حالات أشخاص محادثاتي، الأحدث أولاً */
    val statusGroups: StateFlow<List<StatusGroup>> = combine(statusMap, seenIds, _chats, statusNow) { m, seen, chats, now ->
        val sn = seen.toHashSet()
        chats.mapNotNull { c ->
            val a = activeOf(m[c.peer], now)
            if (a.isEmpty()) null else StatusGroup(c.peer, a, a.all { it.sid in sn })
        }.sortedByDescending { it.items.last().ts }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** عدد الأشخاص اللي عندهم حالات ما شفتها (شارة التبويب) */
    val statusUnseen: StateFlow<Int> = statusGroups.map { g -> g.count { !it.allSeen } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, 0)

    private val _upl = MutableStateFlow<StatusUpload?>(null)
    val upl: StateFlow<StatusUpload?> = _upl.asStateFlow()
    /** شريط "المتبقي" يظهر ثانيتين فقط: عند البداية وعند كل ضغطة على تبويب سفلي */
    private val _uplShow = MutableStateFlow(false)
    val uplShow: StateFlow<Boolean> = _uplShow.asStateFlow()
    private var uplHide: Job? = null
    private var postJob: Job? = null

    private val _sv = MutableStateFlow<StatusView?>(null)
    val statusView: StateFlow<StatusView?> = _sv.asStateFlow()
    private var svJob: Job? = null

    /** رسائل القاعدة + الملفات/الصوتيات المعلّقة بالصادر لهذه المحادثة (تظهر بعلامة 🕓) */
    val messages: StateFlow<List<ChatMessage>> = combine(_messages, _out, _screen, _hidden) { all, out, sc, hidden ->
        // علامات الحذف من عند الجميع (del) والمحذوفة "من عندي" لا تُعرض أبداً
        val db = all.filter { !it.del && it.key !in hidden }
        val peer = (sc as? Screen.Chat)?.peer ?: return@combine db
        val me = NativeFirebase.auth.currentUser?.uid ?: return@combine db
        val have = all.mapTo(HashSet()) { it.key }
        db + out.filter { it.peer == peer && it.k !in have && it.k !in hidden }.sortedBy { it.ts }.map { it.toMessage(me) }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    private val _peerMeta = MutableStateFlow(PeerMeta())
    val peerMeta: StateFlow<PeerMeta> = _peerMeta.asStateFlow()
    private val _pending = MutableStateFlow<Set<String>>(emptySet())
    val pending: StateFlow<Set<String>> = combine(_pending, _out) { p, o -> p + o.map { it.k } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())
    private val _chatLoading = MutableStateFlow(false)
    val chatLoading: StateFlow<Boolean> = _chatLoading.asStateFlow()
    private var chatJobs = mutableListOf<Job>()
    private var cfg = ChatConfig()
    private var mute: MuteInfo? = null
    private var role = ""
    private var lastSentAt = 0L
    private var lastTypingAt = 0L
    private val delivered = HashMap<String, Long>()
    private val foreground = MutableStateFlow(true)
    private val _serverOffset = MutableStateFlow(0L)
    /** وقت السيرفر التقريبي الآن */
    fun serverNow() = System.currentTimeMillis() + _serverOffset.value

    private val _search = MutableStateFlow(SearchState())
    val search: StateFlow<SearchState> = _search.asStateFlow()
    private var searchJob: Job? = null

    private val _resendIn = MutableStateFlow(0)
    val resendIn: StateFlow<Int> = _resendIn.asStateFlow()

    // تسجيل قيد التأكيد
    private var pendingUser: FirebaseUser? = null
    private var pendingName: String = ""
    @Volatile private var signingUp = false
    private var verifyJob: Job? = null
    private val sessionJobs = mutableListOf<Job>()

    private val listener = FirebaseAuth.AuthStateListener { fa -> onAuth(fa.currentUser) }

    // حالة طابور الرفع/التنزيل (تُعرَّف قبل init لأن مستمع الدخول قد يستدعي stopSession)
    private val qJobs = HashMap<String, Job>()
    private var retryJob: Job? = null
    private var failCount = 0
    private val upCancel = HashSet<String>()
    private val dlCancel = HashSet<String>()
    private val dlJobs = HashMap<String, Job>()
    private val autoTried = HashSet<String>()
    private val dlSem = Semaphore(2)

    private var netCb: ConnectivityManager.NetworkCallback? = null

    init {
        NativeFirebase.auth.addAuthStateListener(listener)
        // أول ما يرجع النت نكمل رفع الملفات المعلّقة
        runCatching {
            val cm = app.getSystemService(ConnectivityManager::class.java)
            val cb = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) { viewModelScope.launch { failCount = 0; flushOutbox() } }
            }
            cm.registerDefaultNetworkCallback(cb)
            netCb = cb
        }
    }

    override fun onCleared() {
        NativeFirebase.auth.removeAuthStateListener(listener)
        runCatching { netCb?.let { getApplication<Application>().getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(it) } }
        audio.stop()
        super.onCleared()
    }

    private var claimRole = ""
    private suspend fun loadClaimRole(u: FirebaseUser): String =
        try { u.getIdToken(false).await().claims["role"]?.toString().orEmpty() } catch (_: Throwable) { "" }
    private fun roleFor(code: String, claim: String): String = when {
        claim.isNotEmpty() -> claim
        code == Const.DEV -> "owner"
        code == Const.MOD -> "mod"
        else -> ""
    }

    private fun pendKey(uid: String) = "pend_$uid"

    private fun stopSession() {
        sessionJobs.forEach { it.cancel() }; sessionJobs.clear()
        _me.value = null; _chats.value = emptyList(); _people.value = emptyMap()
        closeChatJobs(); _messages.value = emptyList(); _pending.value = emptySet()
        _hidden.value = emptySet(); _hasMore.value = false; _olderBusy.value = false
        qJobs.values.forEach { it.cancel() }; qJobs.clear(); retryJob?.cancel()
        dlJobs.values.forEach { it.cancel() }; dlJobs.clear(); autoTried.clear()
        _out.value = emptyList(); _xfers.value = emptyMap(); _have.value = emptySet(); _gone.value = emptySet()
        _onceOpened.value = emptySet(); closeOnce(); audio.stop()
        cfg = ChatConfig(); mute = null; role = ""; delivered.clear()
        _search.value = SearchState(); searchJob?.cancel()
        statusJobs.values.forEach { it.cancel() }; statusJobs.clear(); statusMap.value = emptyMap(); seenIds.value = emptyList()
        postJob?.cancel(); _upl.value = null; uplHide?.cancel(); _uplShow.value = false
        svJob?.cancel(); _sv.value = null; _homeTab.value = 0
    }

    private fun onAuth(u: FirebaseUser?) {
        if (pendingUser != null || signingUp) return // نحن بنص عملية تسجيل
        stopSession()
        if (u == null) { _screen.value = Screen.Auth; return }
        viewModelScope.launch {
            // مستخدم غير مؤكد وما عنده ملف = تسجيل ما اكتمل
            if (u.uid != Const.MOD_UID && !u.isEmailVerified) {
                val has = runCatching { users.getUser(u.uid) != null }.getOrDefault(true)
                if (!has) {
                    val name = prefs.getString(pendKey(u.uid), null)
                    if (name != null) { startVerify(u, name) }
                    else { auth.cancelPending(u); _toast.value = Msg.V_REDO; _screen.value = Screen.Auth }
                    return@launch
                }
            }
            startSession(u)
        }
    }

    private fun startSession(u: FirebaseUser) {
        val uid = u.uid
        PushTokenStore.syncNativeAccount(getApplication(), uid)
        _hidden.value = loadHidden(uid)
        if (uid == Const.MOD_UID) viewModelScope.launch { auth.ensureMod() }
        sessionJobs += viewModelScope.launch {
            users.observeBan(uid).collect { b ->
                if (b != null && b.active()) { _toast.value = Msg.BANNED; auth.signOut() }
            }
        }
        sessionJobs += viewModelScope.launch {
            users.observeMe(uid).collect { p -> _me.value = p; if (role.isEmpty()) role = roleFor(p?.code.orEmpty(), claimRole) }
        }
        sessionJobs += viewModelScope.launch { claimRole = loadClaimRole(u); role = roleFor(_me.value?.code.orEmpty(), claimRole) }
        sessionJobs += viewModelScope.launch { chatRepo.observeConfig().collect { cfg = it } }
        sessionJobs += viewModelScope.launch { chatRepo.observeMute(uid).collect { mute = it } }
        sessionJobs += viewModelScope.launch { chatRepo.observeServerOffset().collect { _serverOffset.value = it } }
        sessionJobs += viewModelScope.launch {
            users.observeChats(uid).collect { list ->
                _chats.value = list
                // "وصلت": أي رسالة واردة جديدة بالقائمة نعلّمها واصلة
                if (foreground.value) list.forEach { c ->
                    if (c.lastFrom.isNotEmpty() && c.lastFrom != uid && c.ts > 0 && delivered[c.peer] != c.ts) {
                        delivered[c.peer] = c.ts
                        launch { runCatching { chatRepo.markDelivered(uid, c.peer) } }
                    }
                }
                list.forEach { watchStatuses(it.peer) }
                list.map { it.peer }.filter { it !in _people.value }.forEach { p ->
                    launch { users.getUser(p)?.let { pr -> _people.value = _people.value + (p to pr) } }
                }
            }
        }
        // استئناف الملفات/الصوتيات التي لم تكتمل (حتى بعد إغلاق التطبيق)
        _out.value = outboxStore.load(uid)
        _onceOpened.value = prefs.getStringSet("once_$uid", emptySet()).orEmpty().toSet()
        flushOutbox()
        // الحالات: حالاتي + إشعار الإعجابات + ساعة تنتهي بها حالات الـ 24 ساعة
        seenIds.value = loadSeen(uid)
        watchStatuses(uid)
        startLikes(uid)
        sessionJobs += viewModelScope.launch { while (true) { statusNow.value = serverNow(); delay(60_000) } }
        sessionJobs += viewModelScope.launch(Dispatchers.IO) { statusRepo.cache.prune() }
        _screen.value = Screen.Home
    }

    // ---------------- الدخول / التسجيل ----------------
    fun signIn(email: String, pass: String) = launchBusy {
        auth.signIn(email, pass)
    }

    fun signUp(email: String, pass: String, name: String) = launchBusy {
        signingUp = true
        try {
            val u = auth.signUp(email, pass, name)
            pendingUser = u; pendingName = name.trim()
            prefs.edit().putString(pendKey(u.uid), pendingName).apply()
            _toast.value = Msg.V_SENT
            beginVerifyUi(u)
        } catch (e: Throwable) {
            signingUp = false
            onAuth(NativeFirebase.auth.currentUser)
            throw e
        }
        signingUp = false
    }

    fun forgot(email: String) = launchBusy {
        auth.resetPassword(email); _toast.value = Msg.RS_SENT
    }

    private fun launchBusy(block: suspend () -> Unit) {
        if (_busy.value) return
        viewModelScope.launch {
            _busy.value = true
            try { block() } catch (e: UserFacingError) { _toast.value = e.message }
            catch (e: Throwable) { _toast.value = e.message ?: Msg.BAD }
            _busy.value = false
        }
    }

    // ---------------- تأكيد البريد ----------------
    private fun startVerify(u: FirebaseUser, name: String) {
        pendingUser = u; pendingName = name
        beginVerifyUi(u)
    }

    private fun beginVerifyUi(u: FirebaseUser) {
        _screen.value = Screen.Verify(u.email.orEmpty())
        verifyJob?.cancel()
        _resendIn.value = 60
        verifyJob = viewModelScope.launch {
            var tick = 0
            while (true) {
                delay(1000)
                if (_resendIn.value > 0) _resendIn.value -= 1
                tick++
                if (tick % 4 == 0) checkVerified(false)
            }
        }
    }

    fun checkVerified(manual: Boolean) {
        val u = pendingUser ?: return
        viewModelScope.launch {
            try {
                if (auth.checkVerified(u, pendingName)) {
                    verifyJob?.cancel()
                    prefs.edit().remove(pendKey(u.uid)).apply()
                    pendingUser = null
                    startSession(NativeFirebase.auth.currentUser ?: u)
                } else if (manual) _toast.value = "لسا ما تأكد البريد"
            } catch (e: Throwable) { if (manual) _toast.value = e.message ?: Msg.V_FAIL }
        }
    }

    fun resend() {
        val u = pendingUser ?: return
        if (_resendIn.value > 0) return
        viewModelScope.launch {
            try { auth.sendVerification(u); _toast.value = Msg.V_SENT; _resendIn.value = 60 }
            catch (e: UserFacingError) { _toast.value = e.message; _resendIn.value = 30 }
        }
    }

    fun cancelVerify() {
        val u = pendingUser ?: return
        verifyJob?.cancel()
        viewModelScope.launch {
            prefs.edit().remove(pendKey(u.uid)).apply()
            auth.cancelPending(u)
            pendingUser = null
            onAuth(NativeFirebase.auth.currentUser)
        }
    }

    // ---------------- المحادثة ----------------
    fun setForeground(on: Boolean) { foreground.value = on }

    private fun closeChatJobs() { chatJobs.forEach { it.cancel() }; chatJobs.clear(); liveJob = null }

    fun openChat(peer: String) {
        val uid = NativeFirebase.auth.currentUser?.uid ?: return
        closeChatJobs()
        _messages.value = emptyList(); _peerMeta.value = PeerMeta(); _chatLoading.value = true
        liveLimit = ChatRepository.PAGE; _hasMore.value = false; _olderBusy.value = false
        _screen.value = Screen.Chat(peer)
        val cid = chatId(uid, peer)
        if (peer !in _people.value) chatJobs += viewModelScope.launch {
            users.getUser(peer)?.let { _people.value = _people.value + (peer to it) }
        }
        chatJobs += viewModelScope.launch {
            chatRepo.observeMeta(cid, peer).collect { _peerMeta.value = it; sweepTombs(uid, cid, it.read) }
        }
        subscribeLive(uid, peer, first = true)
    }

    /**
     * الاشتراك بآخر [liveLimit] رسالة. تحميل الأقدم = إعادة الاشتراك بحد أكبر؛ نبقي القائمة الحالية
     * ظاهرة إلى أن تصل البيانات الأولية للاشتراك الجديد (بدون وميض ولا قفزة بالتمرير).
     */
    private fun subscribeLive(uid: String, peer: String, first: Boolean) {
        val cid = chatId(uid, peer)
        liveJob?.let { chatJobs.remove(it); it.cancel() }
        val limit = liveLimit
        val prevSize = if (first) 0 else _messages.value.size
        val job = viewModelScope.launch {
            val ready = CompletableDeferred<Unit>()
            var swapped = first
            // حارس: لو النت ضعيف أو الكاش ناقص ما يبقى مؤشر "جارٍ التحميل" للأبد
            if (!first) launch { delay(4000); _olderBusy.value = false }
            chatRepo.observeMessages(cid, limit) { cnt ->
                // أول نتيجة كاملة للاشتراك: أقل من الحد = وصلنا لأقدم رسالة بالقاعدة
                ready.complete(Unit)
                if (cnt < limit) { _hasMore.value = false; _olderBusy.value = false }
            }.conflate().collectLatest { list ->
                if (!swapped) {
                    if (!ready.isCompleted && list.size < prevSize) withTimeoutOrNull(1500) { ready.await() }
                    swapped = true
                }
                _messages.value = list; _chatLoading.value = false
                if (list.size >= limit) { _hasMore.value = true; _olderBusy.value = false }
                else if (ready.isCompleted) { _hasMore.value = false; _olderBusy.value = false }
                syncLocalFiles(cid, peer, list)
                // نعلّم "انقرأت" بعد ما تظهر الرسائل فعلاً وبالواجهة الأمامية فقط
                delay(300)
                foreground.first { it }
                val mx = list.filter { it.from != uid && it.key !in _pending.value }.maxOfOrNull { it.ts } ?: 0L
                val unread = _chats.value.firstOrNull { it.peer == peer }?.unread ?: 0
                runCatching { chatRepo.markRead(uid, peer, mx, unread > 0 || mx > 0) }
            }
        }
        liveJob = job; chatJobs += job
    }

    /** يحمّل 50 رسالة أقدم (يُستدعى عند الوصول لأعلى المحادثة أو بزر "تحميل رسائل أقدم"). */
    fun loadOlder() {
        val peer = (_screen.value as? Screen.Chat)?.peer ?: return
        val uid = NativeFirebase.auth.currentUser?.uid ?: return
        if (_olderBusy.value || !_hasMore.value || _chatLoading.value) return
        _olderBusy.value = true
        liveLimit += ChatRepository.PAGE
        subscribeLive(uid, peer, first = false)
    }

    fun closeChat() {
        closeChatJobs(); _messages.value = emptyList()
        _hasMore.value = false; _olderBusy.value = false; liveLimit = ChatRepository.PAGE
        _screen.value = Screen.Home
    }

    fun sendText(peer: String, raw: String, reply: ReplyRef? = null): Boolean {
        val uid = NativeFirebase.auth.currentUser?.uid ?: return false
        val text = raw.trim()
        if (text.isEmpty()) return false
        val now = serverNow()
        if (ChatRules.isMuted(mute, now)) { _toast.value = "أنت مكتوم حالياً ولا يمكنك الإرسال"; return false }
        ChatRules.block(text, cfg, role, now, lastSentAt)?.let { _toast.value = it; return false }
        lastSentAt = now
        val key = chatRepo.newKey(chatId(uid, peer))
        _pending.value = _pending.value + key
        viewModelScope.launch {
            try { chatRepo.sendText(key, uid, peer, text, reply?.toMap()) }
            catch (e: Throwable) { _toast.value = "تعذّر إرسال الرسالة" }
            finally { _pending.value = _pending.value - key }
        }
        return true
    }

    /** يُستدعى أثناء الكتابة؛ يرسل إشارة "يكتب..." كل 2.5 ثانية كحد أقصى. */
    fun typing(peer: String) {
        val uid = NativeFirebase.auth.currentUser?.uid ?: return
        val t = System.currentTimeMillis()
        if (t - lastTypingAt < 2500) return
        lastTypingAt = t
        runCatching { chatRepo.setTyping(uid, peer) }
    }

    // ======================================================================
    //  الرد / التعديل / الحذف / التفاعلات (الخطوة 2 المؤجلة)
    // ======================================================================

    private data class Tomb(val cid: String, val k: String, val t: Long)

    private fun hideKey(uid: String) = "hide_$uid"
    private fun tombKey(uid: String) = "tomb_$uid"

    private fun loadHidden(uid: String): Set<String> = runCatching {
        val a = JSONArray(prefs.getString(hideKey(uid), "[]"))
        (0 until a.length()).mapTo(LinkedHashSet()) { a.getString(it) }
    }.getOrDefault(emptySet())

    /** "حذف من عندي": تُخفى الرسالة على هذا الجهاز فقط (آخر 2000 مثل النسخة القديمة). */
    private fun hideLocal(k: String) {
        val uid = NativeFirebase.auth.currentUser?.uid ?: return
        val l = (_hidden.value + k).toList().takeLast(2000)
        _hidden.value = l.toSet()
        prefs.edit().putString(hideKey(uid), JSONArray(l).toString()).apply()
    }

    private fun unhideLocal(k: String) {
        val uid = NativeFirebase.auth.currentUser?.uid ?: return
        val l = (_hidden.value - k).toList()
        _hidden.value = l.toSet()
        prefs.edit().putString(hideKey(uid), JSONArray(l).toString()).apply()
    }

    private fun tombLoad(uid: String): List<Tomb> = runCatching {
        val a = JSONArray(prefs.getString(tombKey(uid), "[]"))
        (0 until a.length()).map { i -> a.getJSONObject(i).let { Tomb(it.getString("c"), it.getString("k"), it.optLong("t")) } }
    }.getOrDefault(emptyList())

    private fun tombSave(uid: String, l: List<Tomb>) {
        val a = JSONArray()
        l.takeLast(300).forEach { a.put(JSONObject().put("c", it.cid).put("k", it.k).put("t", it.t)) }
        prefs.edit().putString(tombKey(uid), a.toString()).apply()
    }

    /**
     * علامات "حذف من عند الجميع" التي كتبتها: نشيلها نهائياً من القاعدة بعد ما الطرف الثاني
     * يقرأ (read ≥ وقت الحذف) وتمرّ دقيقتان (نفس sweepChat القديمة).
     */
    private fun sweepTombs(uid: String, cid: String, read: Long) {
        if (read <= 0) return
        val all = tombLoad(uid)
        if (all.isEmpty()) return
        val now = serverNow()
        val done = all.filter { it.cid == cid && it.t <= read && now - it.t > 120_000 }
        if (done.isEmpty()) return
        tombSave(uid, all - done.toSet())
        viewModelScope.launch {
            val failed = done.filter { runCatching { chatRepo.removeTombstone(it.cid, it.k) }.isFailure }
            if (failed.isNotEmpty()) tombSave(uid, tombLoad(uid) + failed)
        }
    }

    /** أنا صاحب الرسالة وما انقرأت/انسمعت بعد؟ فقط حينها يصح "حذف من عند الجميع". */
    fun canDeleteForAll(m: ChatMessage): Boolean {
        val uid = NativeFirebase.auth.currentUser?.uid ?: return false
        return m.from == uid && m.key !in pending.value && !m.played && !m.del && m.ts > _peerMeta.value.read
    }

    /** تفاعل بإيموجي، وضغطة ثانية على نفس الإيموجي تشيله. */
    fun toggleReaction(peer: String, m: ChatMessage, emoji: String) {
        val uid = NativeFirebase.auth.currentUser?.uid ?: return
        if (m.key in pending.value) return
        if (ChatRules.isMuted(mute, serverNow())) { _toast.value = "تم منعك من إرسال الرسائل مؤقتاً من الإدارة"; return }
        val next = if (m.react[uid] == emoji) null else emoji
        viewModelScope.launch {
            try { chatRepo.setReaction(uid, peer, m.key, next) }
            catch (e: CancellationException) { throw e }
            catch (e: Throwable) { _toast.value = "تعذر إرسال التفاعل" }
        }
    }

    /** تعديل نص رسالتي. true = أُغلق وضع التعديل (نجح أو ما تغيّر شي). */
    fun editMessage(peer: String, m: ChatMessage, raw: String): Boolean {
        val uid = NativeFirebase.auth.currentUser?.uid ?: return false
        if (m.from != uid || m.type != "text" || m.key in pending.value) return false
        val t = raw.trim().take(5000)
        if (t.isEmpty()) return false
        if (t == m.text) return true
        val now = serverNow()
        if (ChatRules.isMuted(mute, now)) { _toast.value = "تم منعك من إرسال الرسائل مؤقتاً من الإدارة"; return false }
        // التعديل ما يخضع للوضع البطيء (lastSentAt = 0) لكن يخضع للروابط/الكلمات الممنوعة/الإغلاق
        ChatRules.block(t, cfg, role, now, 0L)?.let { _toast.value = it; return false }
        viewModelScope.launch {
            try { chatRepo.editText(uid, peer, m.key, t) }
            catch (e: CancellationException) { throw e }
            catch (e: Throwable) { _toast.value = "تعذر تعديل الرسالة" }
        }
        return true
    }

    /** حذف من عندي فقط. لو كانت قيد الرفع يُلغى الرفع. */
    fun deleteForMe(peer: String, m: ChatMessage) {
        val uid = NativeFirebase.auth.currentUser?.uid ?: return
        if (_out.value.any { it.k == m.key }) { cancelUpload(peer, m.key); return }
        val cid = chatId(uid, peer)
        hideLocal(m.key)
        if (m.type == "file" || m.type == "voice") {
            _have.update { it - m.key }
            viewModelScope.launch { withContext(Dispatchers.IO) { files.store.delete(cid, m.key) } }
        }
    }

    /** حذف من عند الجميع (مسموح فقط لو [canDeleteForAll]). يُخفى فوراً عندي؛ والكتابة تنتظر النت لو ما في. */
    fun deleteForAll(peer: String, m: ChatMessage) {
        val uid = NativeFirebase.auth.currentUser?.uid ?: return
        if (!canDeleteForAll(m)) { _toast.value = "ما بتقدر تحذفها من عند الجميع"; return }
        val cid = chatId(uid, peer)
        tombSave(uid, tombLoad(uid) + Tomb(cid, m.key, serverNow()))
        hideLocal(m.key)
        _have.update { it - m.key }
        viewModelScope.launch {
            withContext(Dispatchers.IO) { files.store.delete(cid, m.key) }
            try { chatRepo.deleteForAll(uid, peer, m.key) }
            catch (e: CancellationException) { throw e }
            catch (e: Throwable) {
                unhideLocal(m.key)
                tombSave(uid, tombLoad(uid).filter { it.k != m.key })
                _toast.value = "تعذّر الحذف من عند الجميع"
            }
        }
    }

    fun draft(peer: String): String =
        prefs.getString("draft_${NativeFirebase.auth.currentUser?.uid}_$peer", "").orEmpty()

    fun saveDraft(peer: String, text: String) {
        prefs.edit().putString("draft_${NativeFirebase.auth.currentUser?.uid}_$peer", text).apply()
    }

    // ---------------- البحث والملفات الشخصية ----------------
    fun openSearch() { _search.value = SearchState(); _screen.value = Screen.Search }

    private fun poolKey(u: UserProfile) = "${u.name} ${u.code} ${unameOf(u.code)}".lowercase()

    /** بحث: محلي بين ناس محادثاتك + عالمي بالرمز/اسم المستخدم لو طوله 8 أو أكثر. */
    fun search(term: String) {
        searchJob?.cancel()
        val t = term.trim()
        if (t.isEmpty()) { _search.value = SearchState(); return }
        val key = t.lowercase().removePrefix("@")
        val loc = _people.value.values.filter { it.uid != me.value?.uid && poolKey(it).contains(key) }
        val glob = t.removePrefix("@").length >= 8
        _search.value = SearchState(loading = glob, local = loc, done = !glob)
        if (!glob) return
        searchJob = viewModelScope.launch {
            val g = runCatching { users.findByCode(t) }.getOrNull()
            if (g != null) _people.value = _people.value + (g.uid to g)
            _search.value = SearchState(false, loc, g?.takeIf { x -> loc.none { it.uid == x.uid } }, true)
        }
    }

    fun openProfile(peer: String) {
        if (peer == NativeFirebase.auth.currentUser?.uid) return
        val from = _screen.value
        _screen.value = Screen.Profile(peer, from)
        viewModelScope.launch { users.getUser(peer)?.let { _people.value = _people.value + (peer to it) } }
    }

    /** زر الرجوع العام للشاشات الثانوية */
    fun goBack() {
        when (val s = _screen.value) {
            is Screen.Profile -> _screen.value = s.from
            Screen.Search -> _screen.value = Screen.Home
            is Screen.Chat -> closeChat()
            is Screen.StatusViewer -> closeStatus()
            else -> {}
        }
    }

    /** زر "محادثة" من الملف الشخصي */
    fun chatFromProfile(peer: String, from: Screen) {
        if (from is Screen.Chat && from.peer == peer) _screen.value = from else openChat(peer)
    }

    fun saveProfile(name: String, bio: String) {
        val uid = NativeFirebase.auth.currentUser?.uid ?: return
        val n = name.trim()
        if (n.isEmpty()) { _toast.value = "اكتب اسمك"; return }
        viewModelScope.launch {
            try { users.updateProfile(uid, n, bio.trim()); _toast.value = "تم الحفظ" }
            catch (e: Throwable) { _toast.value = "تعذّر الحفظ" }
        }
    }

    fun changePhoto(uri: Uri) {
        val uid = NativeFirebase.auth.currentUser?.uid ?: return
        viewModelScope.launch {
            try {
                val data = PhotoUtil.toDataUrl(getApplication<Application>(), uri)
                users.setPhoto(uid, data); _toast.value = "تم تغيير الصورة"
            } catch (e: Throwable) { _toast.value = "تعذّر قراءة الصورة" }
        }
    }

    fun showToast(msg: String) { _toast.value = msg }

    // ======================================================================
    //  الخطوة 4: الصور والملفات والصوتيات (قطع داخل Realtime Database)
    //  كل شيء هنا على قاعدة المستخدمين of-chat-4c6c8 (chats/ + userChats/ + voiceData/ + fileAck/)،
    //  عدا قراءة قطع الرسائل القديمة fb=1 من قاعدة الاحتياط attak-687bf.
    // ======================================================================
    private fun OutItem.toMessage(me: String) = ChatMessage(
        key = k, from = me, type = type, text = "", ts = ts, name = name, size = size, mime = mime,
        kind = kind, n = n, thumb = thumb, once = once, dur = dur, reply = reply,
    )

    private fun setX(k: String, t: Transfer) { _xfers.update { it + (k to t) } }
    private fun clearX(k: String) { _xfers.update { it - k } }
    private fun persistOut() { NativeFirebase.auth.currentUser?.uid?.let { outboxStore.save(it, _out.value) } }
    private fun dropItem(k: String) { _out.update { l -> l.filter { it.k != k } }; persistOut(); clearX(k); upCancel.remove(k) }
    private fun online(): Boolean = runCatching {
        getApplication<Application>().getSystemService(ConnectivityManager::class.java).activeNetwork != null
    }.getOrDefault(true)

    fun savedFile(cid: String, k: String): File = files.store.savedFile(cid, k)
    fun outboxFile(k: String): File = files.store.outboxFile(k)

    var mediaQuality: String
        get() = prefs.getString("mq", "orig") ?: "orig"
        set(v) { prefs.edit().putString("mq", v).apply() }

    /** نفس فلاتر الإرسال للنص (كتم/إغلاق عام/وضع بطيء). true = ممنوع. */
    private fun blockSend(): Boolean {
        val now = serverNow()
        if (ChatRules.isMuted(mute, now)) { _toast.value = "أنت مكتوم حالياً ولا يمكنك الإرسال"; return true }
        ChatRules.block("", cfg, role, now, lastSentAt)?.let { _toast.value = it; return true }
        lastSentAt = now
        return false
    }

    /** يعلّم الملفات الموجودة محلياً، ويبدأ التنزيل التلقائي للواردة (مرة واحدة لكل ملف بالجلسة). */
    private fun syncLocalFiles(cid: String, peer: String, list: List<ChatMessage>) {
        val uid = NativeFirebase.auth.currentUser?.uid ?: return
        val fm = list.filter { it.type == "file" }
        val present = fm.filter { files.store.exists(cid, it.key) }.map { it.key }
        if (present.isNotEmpty()) _have.update { it + present }
        if (!online()) return
        fm.filter { it.from != uid && !it.once && it.key !in _have.value && it.key !in autoTried && it.key !in _gone.value }
            .forEach { autoTried += it.key; startDownload(peer, it, auto = true) }
    }

    // ---------------- الإرسال ----------------

    /** يُستدعى بعد اختيار الصور/الملفات أو الالتقاط بالكاميرا. [quality]: orig | comp */
    fun sendFiles(peer: String, uris: List<Uri>, quality: String, once: Boolean, reply: ReplyRef? = null) {
        val uid = NativeFirebase.auth.currentUser?.uid ?: return
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            var rep = reply   // الرد يلصق بأول ملف فقط (مثل النسخة القديمة)
            for (u in uris) {
                val p = withContext(Dispatchers.IO) { MediaUtil.query(ctx, u) }
                val kind = MediaUtil.kindOf(p.mime, p.name)
                // الفيديو بخيار "مضغوطة" يُقبل حتى 100 ميغا لأنه يُضغط قبل الرفع (الناتج لازم ≤ 10 ميغا)
                val srcLimit = if (quality == "comp" && kind == "video") MediaUtil.MAX_VIDEO_SRC else MediaUtil.MAX_FILE
                if (p.size > srcLimit) {
                    _toast.value = if (srcLimit == MediaUtil.MAX_FILE) "الملف كبير جداً (الحد 10 ميغا) · ${p.name}"
                    else "الفيديو كبير جداً (الحد 100 ميغا) · ${p.name}"
                    continue
                }
                if (blockSend()) return@launch
                val cid = chatId(uid, peer)
                val k = chatRepo.newKey(cid)
                try {
                    var size = files.store.copyToOutbox(u, k)
                    val f = files.store.outboxFile(k)
                    if (size <= 0 || size > srcLimit) {
                        f.delete(); _toast.value = "تعذّر قراءة الملف · ${p.name}"; continue
                    }
                    var mime = p.mime.ifBlank { "application/octet-stream" }
                    var name = p.name
                    if (quality == "comp" && kind == "image") {
                        val tmp = File(f.path + ".c")
                        if (PhotoUtil.compressTo(ctx, f, tmp, p.mime)) {
                            f.delete(); tmp.renameTo(f)
                            size = f.length(); mime = "image/jpeg"; name = name.substringBeforeLast('.', name) + ".jpg"
                        } else tmp.delete()
                    }
                    if (quality == "comp" && kind == "video" && size >= 2L * 1024 * 1024) {
                        val r = compressVideoFile(ctx, f, name)
                        if (r != null) { size = r.first; name = r.second; mime = "video/mp4" }
                    }
                    if (size > MediaUtil.MAX_FILE) {
                        f.delete(); _toast.value = "الملف كبير جداً (الحد 10 ميغا) · $name"; continue
                    }
                    val isOnce = once && (kind == "image" || kind == "video")
                    val thumb = if (isOnce) "" else when (kind) {
                        "image" -> PhotoUtil.thumb(ctx, f).orEmpty()
                        "video" -> MediaUtil.videoThumb(f).orEmpty()
                        else -> ""
                    }
                    val item = OutItem(
                        k = k, peer = peer, type = "file", ts = serverNow(),
                        name = if (isOnce) "مشاهدة لمرة واحدة" else name, size = size, mime = mime, kind = kind,
                        n = ((size + MediaUtil.RAW - 1) / MediaUtil.RAW).toInt().coerceAtLeast(1),
                        thumb = thumb, once = isOnce, reply = rep,
                    )
                    rep = null
                    _out.update { it + item }; persistOut()
                    flushOutbox()
                } catch (e: Throwable) {
                    files.store.outboxFile(k).delete()
                    _toast.value = "تعذّر قراءة الملف · ${p.name}"
                }
            }
        }
    }

    /**
     * يضغط فيديو الصادر [f] في مكانه (H.264/AAC داخل MP4).
     * @return (الحجم الجديد، الاسم الجديد .mp4) لو تم الاستبدال، أو null لو بقي الأصل (قصير/فشل/ما نقص الحجم/أُلغي).
     */
    private suspend fun compressVideoFile(ctx: Context, f: File, name: String): Pair<Long, String>? {
        val info = withContext(Dispatchers.IO) { VideoCompressor.probe(f) } ?: return null
        if (info.durMs <= 0) return null
        if (info.durMs > MediaUtil.MAX_COMPRESS_SEC * 1000L) {
            _toast.value = "الفيديو أطول من دقيقتين، يُرسل بدون ضغط"; return null
        }
        val tmp = File(f.path + ".c.mp4")
        val before = f.length()
        compressCancelled = false
        _compress.value = 0f
        val job = viewModelScope.async { VideoCompressor.compress(ctx, f, tmp, info) { _compress.value = it } }
        compressJob = job
        val ok = try { job.await() } catch (e: CancellationException) {
            if (!currentCoroutineContext().isActive) throw e   // أُلغي الإرسال كله، مو الضغط فقط
            false
        } finally { _compress.value = null; compressJob = null }
        if (ok && tmp.exists() && tmp.length() in 1L until (before * 0.95).toLong()) {
            f.delete(); tmp.renameTo(f)
            return f.length() to (name.substringBeforeLast('.', name) + ".mp4")
        }
        tmp.delete()
        if (!compressCancelled && !ok) _toast.value = "تعذّر ضغط الفيديو، يُرسل كما هو"
        return null
    }

    /** رسالة صوتية مسجّلة (AAC/MP4) بمدة [dur] ثانية. */
    fun sendVoice(peer: String, rec: File, dur: Int, reply: ReplyRef? = null) {
        val uid = NativeFirebase.auth.currentUser?.uid ?: return
        if (blockSend()) { rec.delete(); return }
        val k = chatRepo.newKey(chatId(uid, peer))
        viewModelScope.launch {
            val dst = files.store.outboxFile(k)
            withContext(Dispatchers.IO) { if (!rec.renameTo(dst)) { rec.copyTo(dst, overwrite = true); rec.delete() } }
            val item = OutItem(k = k, peer = peer, type = "voice", ts = serverNow(), size = dst.length(), mime = "audio/mp4", dur = dur, reply = reply)
            _out.update { it + item }; persistOut()
            flushOutbox()
        }
    }

    // ---------------- طابور الرفع ----------------
    // مساران منفصلان: الصوتيات ما تنتظر الملفات الكبيرة (مثل flushOutbox / flushFiles القديمة)

    fun flushOutbox() { runQueue("voice"); runQueue("file") }

    private fun runQueue(type: String) {
        if (qJobs[type]?.isActive == true) return
        if (NativeFirebase.auth.currentUser == null) return
        qJobs[type] = viewModelScope.launch {
            while (true) {
                if (ChatRules.isMuted(mute, serverNow())) break
                val item = _out.value.firstOrNull { it.type == type } ?: break
                val ok = if (type == "file") processFile(item) else processVoice(item)
                if (!ok) { scheduleRetry(); break }
                failCount = 0
            }
        }
    }

    private fun scheduleRetry() {
        failCount = minOf(failCount + 1, 8)
        retryJob?.cancel()
        retryJob = viewModelScope.launch { delay(minOf(15_000L, 1200L * failCount)); flushOutbox() }
    }

    /** true = انتهى العنصر (أُرسل أو أُلغي)، false = فشل ويُعاد لاحقاً. */
    private suspend fun processFile(item: OutItem): Boolean {
        val uid = NativeFirebase.auth.currentUser?.uid ?: return false
        val k = item.k
        val cid = chatId(uid, item.peer)
        val f = files.store.outboxFile(k)
        if (!f.exists()) { dropItem(k); return true }
        val total = f.length()
        val start = minOf(total, item.done.toLong() * MediaUtil.RAW)
        val t0 = System.currentTimeMillis()
        setX(k, Transfer(true, start, total, TStatus.Active))
        return try {
            files.uploadChunks(cid, k, f, item.n, item.done, onChunk = { done, sent ->
                _out.update { l -> l.map { if (it.k == k) it.copy(done = done) else it } }; persistOut()
                val el = (System.currentTimeMillis() - t0) / 1000.0
                setX(k, Transfer(true, sent, total, TStatus.Active, if (el > 1.2 && sent > start) ((sent - start) / el).toLong() else 0))
            }, cancelled = { k in upCancel })
            if (k in upCancel) throw TransferCancelled()
            val payload = HashMap<String, Any?>().apply {
                put("name", item.name); put("size", item.size); put("mime", item.mime); put("kind", item.kind); put("n", item.n)
                if (item.thumb.isNotEmpty()) put("thumb", item.thumb)
                if (item.once) put("once", 1)
                item.reply?.let { put("reply", it.toMap()) }
            }
            files.commit(k, uid, item.peer, "file", payload, MediaUtil.kindIcon(item.kind) + item.name.take(50))
            files.store.finishOutgoing(cid, k, keep = !item.once, voice = false)
            if (!item.once) _have.update { it + k }
            dropItem(k)
            true
        } catch (e: TransferCancelled) {
            files.store.outboxFile(k).delete()
            files.removeChunks(cid, k, false)
            dropItem(k)
            _toast.value = "تم إلغاء الإرسال"
            true
        } catch (e: TimeoutCancellationException) {
            setX(k, Transfer(true, start, total, TStatus.Failed)); false
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            setX(k, Transfer(true, minOf(total, _out.value.firstOrNull { it.k == k }?.done?.toLong()?.times(MediaUtil.RAW) ?: 0L), total, TStatus.Failed))
            false
        }
    }

    private suspend fun processVoice(item: OutItem): Boolean {
        val uid = NativeFirebase.auth.currentUser?.uid ?: return false
        val k = item.k
        val cid = chatId(uid, item.peer)
        val f = files.store.outboxFile(k)
        if (!f.exists()) { dropItem(k); return true }
        setX(k, Transfer(true, 0, f.length(), TStatus.Active))
        return try {
            val data = withContext(Dispatchers.IO) { "data:${item.mime};base64," + Base64.encodeToString(f.readBytes(), Base64.NO_WRAP) }
            files.putVoice(cid, k, data)
            if (k in upCancel) throw TransferCancelled()
            files.commit(
                k, uid, item.peer, "voice",
                HashMap<String, Any?>().apply {
                    put("dur", item.dur); put("mime", item.mime)
                    item.reply?.let { put("reply", it.toMap()) }
                },
                "",
            )
            files.store.finishOutgoing(cid, k, keep = true, voice = true)
            dropItem(k)
            true
        } catch (e: TransferCancelled) {
            files.store.outboxFile(k).delete(); files.removeChunks(cid, k, false); dropItem(k); true
        } catch (e: TimeoutCancellationException) {
            setX(k, Transfer(true, 0, f.length(), TStatus.Failed)); false
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            setX(k, Transfer(true, 0, f.length(), TStatus.Failed)); false
        }
    }

    /** إلغاء رفع جارٍ أو فاشل (يُحذف من الصادر ويُمسح ما رُفع من القطع). */
    fun cancelUpload(peer: String, k: String) {
        val uid = NativeFirebase.auth.currentUser?.uid ?: return
        val item = _out.value.firstOrNull { it.k == k } ?: return
        val activeNow = _xfers.value[k]?.status == TStatus.Active
        upCancel += k
        if (!activeNow) {
            val cid = chatId(uid, peer)
            files.store.outboxFile(k).delete()
            viewModelScope.launch { files.removeChunks(cid, k, false) }
            dropItem(item.k)
            _toast.value = "تم إلغاء الإرسال"
        }
    }

    fun retryUpload() { failCount = 0; flushOutbox() }

    // ---------------- التنزيل ----------------

    fun startDownload(peer: String, m: ChatMessage, auto: Boolean = false) {
        val uid = NativeFirebase.auth.currentUser?.uid ?: return
        val k = m.key
        if (dlJobs[k]?.isActive == true || k in _have.value) return
        val cid = chatId(uid, peer)
        dlCancel.remove(k)
        setX(k, Transfer(false, 0, m.size, TStatus.Waiting))
        dlJobs[k] = viewModelScope.launch {
            try {
                dlSem.withPermit {
                    val t0 = System.currentTimeMillis()
                    setX(k, Transfer(false, 0, m.size, TStatus.Active))
                    files.download(cid, m, files.store.savedFile(cid, k), onProgress = { got ->
                        val el = (System.currentTimeMillis() - t0) / 1000.0
                        setX(k, Transfer(false, got, m.size, TStatus.Active, if (el > 1.2) (got / el).toLong() else 0))
                    }, cancelled = { k in dlCancel })
                }
                _have.update { it + k }
                clearX(k)
                // الملف صار محفوظاً بالجهاز → نخبر السيرفر ليحذف القطع
                if (m.from != uid) launch { files.ack(cid, m) }
            } catch (e: FileGone) {
                clearX(k); _gone.update { it + k }
            } catch (e: TransferCancelled) {
                clearX(k)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                setX(k, Transfer(false, 0, m.size, TStatus.Failed))
                if (!auto) _toast.value = "تعذّر تحميل الملف"
            }
        }
    }

    fun cancelDownload(k: String) { dlCancel += k }

    // ---------------- مشاهدة لمرة واحدة ----------------

    fun openOnce(peer: String, m: ChatMessage) {
        val uid = NativeFirebase.auth.currentUser?.uid ?: return
        val k = m.key
        if (k in _onceOpened.value || k in _onceBusy.value) return
        val cid = chatId(uid, peer)
        _onceBusy.update { it + k }
        viewModelScope.launch {
            val dst = files.store.onceFile(k)
            try {
                files.download(cid, m, dst, onProgress = {}, cancelled = { false })
                val here = (_screen.value as? Screen.Chat)?.peer == peer && foreground.value
                if (here) {
                    markOnceOpened(uid, k)
                    _onceView.value = ViewerItem(dst.path, m.kind, m.name, m.mime, canSave = false, once = true)
                    launch { runCatching { files.markPlayed(cid, k) }; files.removeChunks(cid, k, m.fb) }
                } else dst.delete()
            } catch (e: FileGone) {
                markOnceOpened(uid, k)
            } catch (e: CancellationException) {
                dst.delete(); throw e
            } catch (e: Throwable) {
                dst.delete(); _toast.value = "تعذّر تحميل الملف"
            } finally {
                _onceBusy.update { it - k }
            }
        }
    }

    private fun markOnceOpened(uid: String, k: String) {
        _onceOpened.update { (it + k).toList().takeLast(3000).toSet() }
        prefs.edit().putStringSet("once_$uid", _onceOpened.value).apply()
    }

    fun closeOnce() {
        _onceView.value?.let { File(it.path).delete() }
        _onceView.value = null
    }

    // ---------------- الصوت ----------------

    fun playVoice(peer: String, m: ChatMessage) {
        val uid = NativeFirebase.auth.currentUser?.uid ?: return
        if (audio.key.value == m.key) { audio.toggle(); return }
        val cid = chatId(uid, peer)
        viewModelScope.launch {
            val f = try {
                // رسالتي ما زالت بالصادر؟ نشغّل ملف الصادر مباشرة
                files.store.outboxFile(m.key).takeIf { it.exists() && m.from == uid } ?: files.voiceFile(cid, m)
            } catch (e: CancellationException) { throw e } catch (e: Throwable) {
                _toast.value = "تعذّر تحميل الرسالة الصوتية"; return@launch
            }
            if (!audio.start(viewModelScope, m.key, f)) { _toast.value = "تعذّر تشغيل الصوت"; return@launch }
            if (m.from != uid && !m.played) launch { runCatching { files.markPlayed(cid, m.key) } }
        }
    }

    /** تشغيل ملف صوتي مُرسل كملف (kind=audio) من نسخة الجهاز. */
    fun playLocalAudio(key: String, f: File) {
        if (audio.key.value == key) { audio.toggle(); return }
        if (!audio.start(viewModelScope, key, f)) _toast.value = "تعذّر تشغيل الصوت"
    }

    // ---------------- الحالات (الخطوة 5) ----------------

    private fun watchStatuses(p: String) {
        if (statusJobs.containsKey(p)) return
        val uid = NativeFirebase.auth.currentUser?.uid ?: return
        statusJobs[p] = viewModelScope.launch {
            statusRepo.observeStatuses(p).collect { list ->
                statusMap.update { it + (p to list) }
                if (p == uid) cleanupMine(uid, list)
            }
        }
    }

    /** حالاتي اللي مرّ عليها 24 ساعة تنحذف بكل ملفاتها (نفس cleanupMine) */
    private fun cleanupMine(uid: String, list: List<StatusItem>) {
        val lim = serverNow() - StatusConst.DAY
        list.filter { it.ts < lim }.forEach { s -> viewModelScope.launch { runCatching { statusRepo.delete(uid, s.sid) } } }
    }

    private fun seenKey(uid: String) = "seen_$uid"
    private fun loadSeen(uid: String): List<String> =
        prefs.getString(seenKey(uid), "").orEmpty().split(',').filter { it.isNotEmpty() }
    private fun markSeen(uid: String, sid: String) {
        if (sid in seenIds.value) return
        val l = (seenIds.value + sid).takeLast(500)
        seenIds.value = l
        prefs.edit().putString(seenKey(uid), l.joinToString(",")).apply()
    }

    private fun buzz() {
        runCatching {
            val v = getApplication<Application>().getSystemService(android.os.Vibrator::class.java)
            if (android.os.Build.VERSION.SDK_INT >= 26) {
                v?.vibrate(android.os.VibrationEffect.createOneShot(60, android.os.VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION") v?.vibrate(60)
            }
        }
    }

    /**
     * إشعار "تفاعل مع حالتك ❤️" (نفس startLikes): الإعجابات المعروفة نحفظها، وأول مرة بتاريخ الجهاز تمرّ بصمت.
     * يظهر كرسالة + اهتزاز أثناء استخدام التطبيق؛ إشعار النظام بالخلفية يجي مع خطوة الإشعارات (6).
     */
    private fun startLikes(uid: String) {
        val key = "stl_$uid"
        val had = prefs.contains(key)
        val seen = LinkedHashSet<String>(prefs.getString(key, "").orEmpty().split('|').filter { it.isNotEmpty() })
        var first = true
        sessionJobs += viewModelScope.launch {
            statusRepo.observeLikes(uid).collect { all ->
                val fresh = ArrayList<String>()
                for ((sid, likers) in all) for (l in likers) if (seen.add("$sid/$l")) fresh += l
                val silent = first && !had
                first = false
                prefs.edit().putString(key, seen.toList().takeLast(400).joinToString("|")).apply()
                if (silent || fresh.isEmpty()) return@collect
                val uniq = fresh.distinct()
                val names = uniq.take(3).mapNotNull { l ->
                    (_people.value[l] ?: runCatching { users.getUser(l) }.getOrNull())?.name?.takeIf { it.isNotBlank() }
                }
                if (names.isEmpty()) return@collect
                val extra = uniq.size - names.size
                _toast.value = names.joinToString("، ") + (if (extra > 0) " +$extra" else "") + " تفاعل مع حالتك ❤️"
                buzz()
            }
        }
    }

    /** يظهر شريط التقدّم ثانيتين (يُستدعى عند بداية النشر وعند كل ضغطة على تبويب سفلي) */
    fun peekUpl() {
        if (_upl.value == null) return
        _uplShow.value = true
        uplHide?.cancel()
        uplHide = viewModelScope.launch { delay(2000); _uplShow.value = false }
    }

    fun postStatus(uri: Uri, cap: String, edit: StatusEdit? = null) {
        if (postJob?.isActive == true) return
        val uid = NativeFirebase.auth.currentUser?.uid ?: return
        _upl.value = StatusUpload(0f)
        peekUpl()
        postJob = viewModelScope.launch {
            try {
                statusRepo.post(uid, uri, cap, edit) { f, t -> _upl.value = StatusUpload(f, t) }
                _toast.value = "تم نشر الحالة"
                _homeTab.value = 1
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _toast.value = "تعذر النشر: " + StatusRepository.errText(e)
            } finally {
                _upl.value = null
            }
        }
    }

    fun openStatus(owner: String) {
        val uid = NativeFirebase.auth.currentUser?.uid ?: return
        val items = activeOf(statusMap.value[owner], serverNow())
        if (items.isEmpty()) return
        val sn = seenIds.value.toHashSet()
        // حالاتي من الأولى، وحالات غيري من أول حالة ما شفتها
        val i = if (owner == uid) 0 else maxOf(0, items.indexOfFirst { it.sid !in sn })
        _sv.value = StatusView(owner, items, i)
        _screen.value = Screen.StatusViewer(owner)
        showStatusItem()
    }

    private fun showStatusItem() {
        svJob?.cancel()
        val uid = NativeFirebase.auth.currentUser?.uid ?: return
        val v = _sv.value ?: return
        val item = v.items[v.index]
        val mine = v.owner == uid
        _sv.value = v.copy(media = null, overlay = null, loading = true, liked = false, viewCount = 0, likeCount = 0)
        fun current() = _sv.value?.let { it.owner == v.owner && it.items.getOrNull(it.index)?.sid == item.sid } == true
        svJob = viewModelScope.launch {
            if (mine) {
                // صاحب الحالة: عدّاد المشاهدات والقلوب مباشر
                launch { statusRepo.observeCount("statusViews/$uid/${item.sid}").collect { c -> if (current()) _sv.update { it?.copy(viewCount = c) } } }
                launch { statusRepo.observeCount("statusLikes/$uid/${item.sid}").collect { c -> if (current()) _sv.update { it?.copy(likeCount = c) } } }
            } else {
                launch {
                    val l = runCatching { statusRepo.isLiked(v.owner, item.sid, uid) }.getOrDefault(false)
                    if (current()) _sv.update { it?.copy(liked = l) }
                }
            }
            val f = try { statusRepo.media(item) } catch (e: CancellationException) { throw e } catch (_: Throwable) { null }
            if (!current()) return@launch
            if (f == null) { _toast.value = "تعذر تحميل الحالة"; nextStatus(); return@launch }
            _sv.update { it?.copy(media = f, loading = false) }
            // المشاهدة تنسجّل بعد ما تظهر الحالة فعلاً
            if (!mine && item.sid !in seenIds.value) {
                markSeen(uid, item.sid)
                runCatching { statusRepo.markViewed(v.owner, item.sid, uid) }
            }
            if (item.type == "video" && item.hasOv) launch {
                val o = runCatching { statusRepo.overlay(item) }.getOrNull()
                if (o != null && current()) _sv.update { it?.copy(overlay = o) }
            }
            // تحميل الحالة اللي بعدها مسبقاً
            v.items.getOrNull(v.index + 1)?.let { nx -> launch { runCatching { statusRepo.media(nx) } } }
        }
    }

    fun nextStatus() {
        val v = _sv.value ?: return
        if (v.index < v.items.size - 1) { _sv.value = v.copy(index = v.index + 1); showStatusItem() } else closeStatus()
    }

    fun prevStatus() {
        val v = _sv.value ?: return
        if (v.index > 0) _sv.value = v.copy(index = v.index - 1)
        showStatusItem()
    }

    fun closeStatus() {
        svJob?.cancel(); _sv.value = null
        if (_screen.value is Screen.StatusViewer) _screen.value = Screen.Home
    }

    /** قلب الإعجاب على حالة غيري (فوري ثم يتراجع لو فشل) */
    fun toggleStatusLike() {
        val uid = NativeFirebase.auth.currentUser?.uid ?: return
        val v = _sv.value ?: return
        if (v.owner == uid) return
        val sid = v.items[v.index].sid
        val want = !v.liked
        _sv.update { it?.copy(liked = want) }
        viewModelScope.launch {
            try { statusRepo.setLike(v.owner, sid, uid, want) }
            catch (e: CancellationException) { throw e }
            catch (_: Throwable) {
                _sv.update { cur -> if (cur != null && cur.items.getOrNull(cur.index)?.sid == sid) cur.copy(liked = !want) else cur }
                _toast.value = "تعذر إرسال التفاعل"
            }
        }
    }

    /** حذف الحالة المعروضة (لصاحبها فقط) */
    fun deleteCurrentStatus() {
        val uid = NativeFirebase.auth.currentUser?.uid ?: return
        val v = _sv.value ?: return
        if (v.owner != uid) return
        val sid = v.items[v.index].sid
        viewModelScope.launch {
            try { statusRepo.delete(uid, sid) } catch (e: CancellationException) { throw e } catch (_: Throwable) {
                _toast.value = "تعذر إكمال الحذف، جرّب مرة ثانية"; return@launch
            }
            val cur = _sv.value ?: return@launch
            val left = cur.items.filter { it.sid != sid }
            if (left.isEmpty()) { closeStatus(); return@launch }
            _sv.value = cur.copy(items = left, index = minOf(cur.index, left.size - 1))
            showStatusItem()
        }
    }

    /** الرد على حالة: رسالة نصية لصاحبها (نفس نص النسخة القديمة) */
    fun replyToStatus(text: String): Boolean {
        val v = _sv.value ?: return false
        val t = text.trim()
        if (t.isEmpty()) return false
        val ok = sendText(v.owner, "↩️ رد على حالتك: " + t.take(2000))
        if (ok) _toast.value = "انبعت الرد"
        return ok
    }

    /** من شاف الحالة المعروضة، أو من أعجب بها (لصاحبها): الأحدث أولاً */
    suspend fun statusReactions(likes: Boolean): List<Pair<UserProfile, Long>> {
        val uid = NativeFirebase.auth.currentUser?.uid ?: return emptyList()
        val v = _sv.value ?: return emptyList()
        val sid = v.items[v.index].sid
        val path = (if (likes) "statusLikes" else "statusViews") + "/$uid/$sid"
        return statusRepo.reactions(path).map { r ->
            val p = _people.value[r.uid]
                ?: users.getUser(r.uid)?.also { pr -> _people.value = _people.value + (r.uid to pr) }
                ?: UserProfile(uid = r.uid)
            p to r.ts
        }
    }

    fun signOut() = auth.signOut()
}
