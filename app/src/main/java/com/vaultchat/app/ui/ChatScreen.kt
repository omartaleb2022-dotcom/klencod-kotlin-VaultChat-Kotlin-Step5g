package com.vaultchat.app.ui

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.vaultchat.app.data.AudioRecorder
import com.vaultchat.app.data.ChatMessage
import com.vaultchat.app.data.MediaUtil
import com.vaultchat.app.data.PeerMeta
import com.vaultchat.app.data.VoiceFx
import com.vaultchat.app.data.ReplyRef
import com.vaultchat.app.data.ViewerItem
import com.vaultchat.app.data.chatId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(vm: AppViewModel, peer: String) {
    BackHandler { vm.closeChat() }
    val ctx = LocalContext.current
    val me by vm.me.collectAsState()
    val people by vm.people.collectAsState()
    val messages by vm.messages.collectAsState()
    val meta by vm.peerMeta.collectAsState()
    val pending by vm.pending.collectAsState()
    val loading by vm.chatLoading.collectAsState()
    val onceView by vm.onceView.collectAsState()
    val hasMore by vm.hasMoreOlder.collectAsState()
    val olderBusy by vm.olderBusy.collectAsState()
    val p = people[peer]
    val myUid = me?.uid.orEmpty()

    var text by remember(peer) { mutableStateOf(vm.draft(peer)) }
    var viewer by remember { mutableStateOf<ViewerItem?>(null) }
    var attach by remember { mutableStateOf(false) }
    var askQuality by remember { mutableStateOf<List<Uri>?>(null) }
    var recording by remember { mutableStateOf(false) }
    var recSecs by remember { mutableIntStateOf(0) }
    val recorder = remember { AudioRecorder(ctx) }
    var fx by remember { mutableStateOf(VoiceFx.NONE) }
    var voiceBusy by remember { mutableStateOf(false) }
    val compressing by vm.compress.collectAsState()
    val uiScope = rememberCoroutineScope()
    var camUri by remember { mutableStateOf<Uri?>(null) }

    // ---- الرد / التعديل / قائمة الرسالة ----
    var replyTo by remember(peer) { mutableStateOf<ReplyRef?>(null) }
    var editing by remember(peer) { mutableStateOf<ChatMessage?>(null) }
    var draftBeforeEdit by remember(peer) { mutableStateOf("") }
    var menu by remember { mutableStateOf<MsgMenuState?>(null) }
    var flashKey by remember { mutableStateOf<String?>(null) }
    val clipboard = LocalClipboardManager.current
    val haptic = LocalHapticFeedback.current
    val composerFocus = remember { FocusRequester() }
    val peerName = p?.name.orEmpty()
    fun whoName(uid: String) = if (uid == myUid) "أنت" else peerName.ifBlank { "…" }
    fun takeReply(): ReplyRef? { val r = replyTo; replyTo = null; return r }
    fun cancelEdit() { editing = null; text = draftBeforeEdit; draftBeforeEdit = "" }
    fun startReply(m: ChatMessage) { if (editing != null) cancelEdit(); replyTo = replyRefOf(m) }
    fun startEdit(m: ChatMessage) {
        if (editing == null) draftBeforeEdit = text
        replyTo = null; editing = m; text = m.text
    }
    LaunchedEffect(replyTo?.k, editing?.key) {
        if (replyTo != null || editing != null) runCatching { composerFocus.requestFocus() }
    }

    DisposableEffect(Unit) { onDispose { vm.audio.stop(); recorder.cancel() } }

    // ساعة تتحدّث كل ثانية لإخفاء "يكتب الآن" بعد انتهاء المهلة
    var now by remember { mutableLongStateOf(vm.serverNow()) }
    LaunchedEffect(Unit) { while (true) { now = vm.serverNow(); delay(1000) } }
    val lastIn = messages.lastOrNull { it.from != myUid }?.ts ?: 0L
    val typingNow = meta.typing > lastIn && (now - meta.typing) in -4000..4500

    // ---------- اختيار الملفات ----------
    fun onPicked(uris: List<Uri>, once: Boolean) {
        if (uris.isEmpty()) return
        val hasMedia = uris.any {
            val q = MediaUtil.query(ctx, it)
            MediaUtil.kindOf(q.mime, q.name).let { k -> k == "image" || k == "video" }
        }
        if (hasMedia && !once) askQuality = uris else vm.sendFiles(peer, uris, "orig", once, takeReply())
    }

    val pickMedia = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(10)) { onPicked(it, false) }
    val pickOnce = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u -> if (u != null) onPicked(listOf(u), true) }
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { onPicked(it, false) }
    val takePic = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val u = camUri
        if (ok && u != null) onPicked(listOf(u), false)
    }
    fun startCamera() {
        val f = File(File(ctx.cacheDir, "camera").apply { mkdirs() }, "IMG_${System.currentTimeMillis()}.jpg")
        val u = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f)
        camUri = u
        takePic.launch(u)
    }
    val camPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) startCamera() else vm.showToast("اسمح بالكاميرا لالتقاط صورة")
    }

    // ---------- التسجيل الصوتي ----------
    fun startRec() {
        if (voiceBusy) return
        if (recorder.start()) { recording = true; recSecs = 0; fx = VoiceFx.NONE } else vm.showToast("تعذّر بدء التسجيل")
    }
    fun finishRec(send: Boolean) {
        recording = false
        if (!send) { recorder.cancel(); fx = VoiceFx.NONE; return }
        val chosen = fx; fx = VoiceFx.NONE
        val target = peer
        val rp = takeReply()
        voiceBusy = true
        uiScope.launch {
            // تأثير الصوت + ترميز AAC ثقيلان: خارج الخيط الرئيسي
            val r = try { withContext(Dispatchers.Default) { recorder.finish(chosen) } } finally { voiceBusy = false }
            when {
                r == null -> vm.showToast("تعذّر التسجيل")
                r.secs < 1 -> { r.file.delete(); vm.showToast("التسجيل قصير جداً") }
                else -> { r.note?.let { vm.showToast(it) }; vm.sendVoice(target, r.file, r.secs, rp) }
            }
        }
    }
    val micPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) startRec() else vm.showToast("اسمح بالمايك لتسجيل الصوت")
    }
    LaunchedEffect(recording) {
        while (recording) {
            delay(250)
            recSecs = recorder.elapsedSec()
            if (recSecs >= 120) finishRec(true)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = { vm.closeChat() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "رجوع") } },
                title = {
                    Row(Modifier.clickable { vm.openProfile(peer) }, verticalAlignment = Alignment.CenterVertically) {
                        Avatar(p?.photo.orEmpty(), p?.name.orEmpty(), 38.dp)
                        Spacer(Modifier.width(10.dp))
                        Column {
                            VerifiedName(p?.name.orEmpty(), p?.verified == true)
                            if (typingNow) Text("يكتب الآن…", fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                },
            )
        },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 2.dp) {
                Column {
                    compressing?.let { pr ->
                        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("جارٍ ضغط الفيديو… ${(pr * 100).roundToInt()}%", fontSize = 12.sp)
                                Spacer(Modifier.height(4.dp))
                                LinearProgressIndicator(progress = { pr.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                            }
                            TextButton(onClick = { vm.cancelCompress() }) { Text("إلغاء") }
                        }
                    }
                    if (voiceBusy) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text("جارٍ تجهيز الصوت…", fontSize = 12.sp)
                        }
                    }
                    if (!recording) {
                        val ed = editing
                        val rp = replyTo
                        if (ed != null) ComposerBar("تعديل الرسالة", ed.text) { cancelEdit() }
                        else if (rp != null) ComposerBar("الرد على " + whoName(rp.from), rp.t) { replyTo = null }
                    }
                    if (recording) {
                        Row(
                            Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            IconButton(onClick = { finishRec(false) }) { Icon(Icons.Filled.Close, "إلغاء") }
                            Spacer(Modifier.width(4.dp))
                            Box(Modifier.size(10.dp).background(Color(0xFFE53935), CircleShape))
                            Spacer(Modifier.width(8.dp))
                            Text(MediaUtil.mmss(recSecs), fontSize = 16.sp)
                            Spacer(Modifier.weight(1f))
                            // تأثير الصوت: كل ضغطة تبدّل (عادي ← طفل ← عملاق ← روبوت ← صدى) ويُطبَّق وقت الإرسال
                            FilledTonalIconButton(
                                onClick = { fx = fx.next(); vm.showToast(fx.label) },
                                modifier = Modifier.size(44.dp),
                            ) { Text(fx.emoji, fontSize = 20.sp) }
                            Spacer(Modifier.width(8.dp))
                            FilledIconButton(onClick = { finishRec(true) }, modifier = Modifier.size(52.dp)) {
                                Icon(Icons.AutoMirrored.Filled.Send, "إرسال")
                            }
                        }
                    } else {
                        Row(
                            Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(8.dp),
                            verticalAlignment = Alignment.Bottom,
                        ) {
                            IconButton(onClick = { attach = true }, enabled = editing == null, modifier = Modifier.size(52.dp)) { Icon(Icons.Filled.AttachFile, "إرفاق") }
                            OutlinedTextField(
                                value = text,
                                onValueChange = {
                                    text = it
                                    // أثناء التعديل ما نلمس المسودة المحفوظة
                                    if (editing == null) vm.saveDraft(peer, it)
                                    if (it.isNotBlank()) vm.typing(peer)
                                },
                                placeholder = { Text(if (editing != null) "عدّل الرسالة" else "اكتب رسالة") },
                                maxLines = 5, shape = RoundedCornerShape(22.dp),
                                modifier = Modifier.weight(1f).focusRequester(composerFocus),
                            )
                            Spacer(Modifier.width(6.dp))
                            if (text.isBlank() && editing == null) {
                                FilledIconButton(
                                    onClick = {
                                        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) startRec()
                                        else micPerm.launch(Manifest.permission.RECORD_AUDIO)
                                    },
                                    enabled = !voiceBusy,
                                    modifier = Modifier.size(52.dp),
                                ) { Icon(Icons.Filled.Mic, "تسجيل صوت") }
                            } else {
                                FilledIconButton(
                                    enabled = text.isNotBlank(),
                                    onClick = {
                                        val ed = editing
                                        if (ed != null) {
                                            if (vm.editMessage(peer, ed, text)) { editing = null; text = draftBeforeEdit; draftBeforeEdit = "" }
                                        } else if (vm.sendText(peer, text, replyTo)) {
                                            text = ""; vm.saveDraft(peer, ""); replyTo = null
                                        }
                                    },
                                    modifier = Modifier.size(52.dp),
                                ) { Icon(if (editing != null) Icons.Filled.Check else Icons.AutoMirrored.Filled.Send, if (editing != null) "حفظ التعديل" else "إرسال") }
                            }
                        }
                    }
                }
            }
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            if (loading) CircularProgressIndicator(Modifier.align(Alignment.Center))
            else if (messages.isEmpty()) Text("ابدأ المحادثة 👋", Modifier.align(Alignment.Center), color = MaterialTheme.colorScheme.onSurfaceVariant)
            else {
                val state = rememberLazyListState()
                val scope = rememberCoroutineScope()
                val rev = remember(messages) { messages.asReversed() }

                // رسالة جديدة: ننزل لآخر المحادثة لو أنا أرسلتها أو كنت قريب من الأسفل (لا نقطع قراءة الأقدم)
                LaunchedEffect(rev.firstOrNull()?.key) {
                    val newest = rev.firstOrNull() ?: return@LaunchedEffect
                    if (newest.from == myUid || state.firstVisibleItemIndex <= 2) state.animateScrollToItem(0)
                }
                // وصلنا لأعلى المحادثة: حمّل 50 أقدم
                val nearTop by remember {
                    derivedStateOf {
                        val li = state.layoutInfo
                        li.totalItemsCount > 0 && (li.visibleItemsInfo.lastOrNull()?.index ?: 0) >= li.totalItemsCount - 6
                    }
                }
                LaunchedEffect(nearTop, olderBusy, hasMore, rev.size) { if (nearTop && hasMore && !olderBusy) vm.loadOlder() }

                fun jumpTo(k: String) {
                    val i = rev.indexOfFirst { it.key == k }
                    if (i < 0) { vm.showToast("الرسالة غير محمّلة"); return }
                    scope.launch {
                        state.animateScrollToItem(i)
                        flashKey = k; delay(1300); if (flashKey == k) flashKey = null
                    }
                }

                LazyColumn(
                    state = state, reverseLayout = true, modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    items(rev, key = { it.key }) { m ->
                        val mine = m.from == myUid
                        val isPending = m.key in pending
                        Bubble(
                            m, mine = mine, meta = meta, pending = isPending, vm = vm, peer = peer, myUid = myUid,
                            flash = flashKey == m.key, peerName = peerName,
                            onView = { viewer = it },
                            onMenu = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                menu = MsgMenuState(
                                    m = m, mine = mine, pending = isPending,
                                    inOutbox = isPending && m.type != "text",
                                    canEdit = mine && m.type == "text" && !isPending,
                                    canDeleteAll = vm.canDeleteForAll(m),
                                    reacted = m.react[myUid], canReact = !isPending,
                                )
                            },
                            onSwipeReply = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); startReply(m) },
                            onToggleReact = { e -> vm.toggleReaction(peer, m, e) },
                            onJump = { k -> jumpTo(k) },
                        )
                    }
                    if (hasMore || olderBusy) item(key = "older-loader") {
                        Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
                            if (olderBusy) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                            else TextButton(onClick = { vm.loadOlder() }) { Text("تحميل رسائل أقدم") }
                        }
                    }
                }
            }
        }
    }

    // ---------- شاشات إضافية ----------
    if (attach) {
        ModalBottomSheet(onDismissRequest = { attach = false }) {
            SheetRow("📷 صور / فيديو من المعرض") { attach = false; pickMedia.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) }
            SheetRow("📸 كاميرا") { attach = false
                if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) startCamera()
                else camPerm.launch(Manifest.permission.CAMERA)
            }
            SheetRow("1️⃣ صورة / فيديو لمشاهدة مرة واحدة") { attach = false; pickOnce.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) }
            SheetRow("📎 ملف") { attach = false; pickFile.launch(arrayOf("*/*")) }
            Spacer(Modifier.height(24.dp))
        }
    }

    askQuality?.let { uris ->
        val last = remember { vm.mediaQuality }
        AlertDialog(
            onDismissRequest = { askQuality = null },
            title = { Text("اختر الجودة قبل الإرسال") },
            text = { Text("${uris.size} ملف") },
            confirmButton = {
                Column {
                    TextButton(onClick = { vm.mediaQuality = "orig"; vm.sendFiles(peer, uris, "orig", false, takeReply()); askQuality = null }) {
                        Text((if (last == "orig") "✓ " else "") + "📷 أصلية — بدون ضغط")
                    }
                    TextButton(onClick = { vm.mediaQuality = "comp"; vm.sendFiles(peer, uris, "comp", false, takeReply()); askQuality = null }) {
                        Text((if (last == "comp") "✓ " else "") + "🗜 مضغوطة — توفير بيانات (صور وفيديو)")
                    }
                }
            },
        )
    }

    menu?.let { st ->
        val m = st.m
        MessageMenu(
            st = st,
            onDismiss = { menu = null },
            onReact = { e -> vm.toggleReaction(peer, m, e); menu = null },
            onReply = { startReply(m); menu = null },
            onCopy = { clipboard.setText(AnnotatedString(m.text)); vm.showToast("تم النسخ"); menu = null },
            onEdit = { startEdit(m); menu = null },
            onDeleteMe = { vm.deleteForMe(peer, m); menu = null },
            onDeleteAll = { vm.deleteForAll(peer, m); menu = null },
        )
    }

    viewer?.let { MediaViewer(it) { viewer = null } }
    onceView?.let { MediaViewer(it) { vm.closeOnce() } }
}

@Composable
private fun SheetRow(label: String, onClick: () -> Unit) {
    ListItem(headlineContent = { Text(label) }, modifier = Modifier.clickable(onClick = onClick))
}

/** 0 = بالانتظار، 1 = أُرسلت، 2 = وصلت، 3 = انقرأت */
private fun tickState(m: ChatMessage, meta: PeerMeta, pending: Boolean): Int =
    if (pending) 0 else if (m.ts <= meta.read) 3 else if (m.ts <= meta.delivered) 2 else 1

@Composable
private fun Bubble(
    m: ChatMessage, mine: Boolean, meta: PeerMeta, pending: Boolean,
    vm: AppViewModel, peer: String, myUid: String,
    flash: Boolean, peerName: String,
    onView: (ViewerItem) -> Unit,
    onMenu: () -> Unit, onSwipeReply: () -> Unit,
    onToggleReact: (String) -> Unit, onJump: (String) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    var dragX by remember { mutableFloatStateOf(0f) }
    val shape = RoundedCornerShape(16.dp)
    val flashW by animateDpAsState(if (flash) 2.dp else 0.dp, tween(250), label = "flash")
    Row(
        Modifier.fillMaxWidth().offset { IntOffset(dragX.roundToInt(), 0) },
        horizontalArrangement = if (mine) Arrangement.Start else Arrangement.End,
    ) {
        Column(horizontalAlignment = if (mine) Alignment.Start else Alignment.End) {
            Column(
                Modifier.widthIn(max = 300.dp)
                    .messageGestures(onLongPress = onMenu, onSwipeReply = onSwipeReply, onDrag = { dragX = it })
                    .background(if (mine) cs.primary else cs.surfaceVariant, shape)
                    .then(if (flashW > 0.dp) Modifier.border(flashW, cs.tertiary, shape) else Modifier)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                val fgm = if (mine) cs.onPrimary else cs.onSurface
                m.reply?.let { r ->
                    QuoteBox(r, if (r.from == myUid) "أنت" else peerName.ifBlank { "…" }, mine) { if (r.k.isNotEmpty()) onJump(r.k) }
                }
                when (m.type) {
                    "text" -> Text(m.text, color = fgm, fontSize = 15.sp)
                    "file" -> FileBubble(m, mine, vm, peer, myUid, pending, fgm, onView)
                    "voice" -> VoiceBubble(m, vm, peer, fgm)
                    else -> Text("📎 هذا النوع من الرسائل يُحوَّل بخطوة لاحقة", fontSize = 12.sp, color = if (mine) cs.onPrimary else cs.onSurfaceVariant)
                }
                Row(Modifier.align(Alignment.End), verticalAlignment = Alignment.CenterVertically) {
                    if (m.edited) Text("معدّلة ", fontSize = 10.sp, color = (if (mine) cs.onPrimary else cs.onSurfaceVariant).copy(alpha = .7f))
                    Text(
                        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(m.ts)), fontSize = 10.sp,
                        color = (if (mine) cs.onPrimary else cs.onSurfaceVariant).copy(alpha = .75f),
                    )
                    if (mine) {
                        val t = tickState(m, meta, pending)
                        Spacer(Modifier.width(4.dp))
                        Text(
                            when (t) { 0 -> "🕓"; 1 -> "✓"; else -> "✓✓" }, fontSize = 11.sp,
                            color = if (t == 3) Color(0xFF7CF5FF) else cs.onPrimary.copy(alpha = .75f),
                        )
                    }
                }
            }
            ReactionsRow(m.react, myUid, onToggleReact)
        }
    }
}
