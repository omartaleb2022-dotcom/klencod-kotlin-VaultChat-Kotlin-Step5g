package com.vaultchat.app.ui

import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import com.vaultchat.app.data.StatusConst
import com.vaultchat.app.data.StatusMusic
import com.vaultchat.app.data.UserProfile
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private fun fmtT(ts: Long): String {
    if (ts <= 0) return ""
    val now = Calendar.getInstance()
    val t = Calendar.getInstance().apply { timeInMillis = ts }
    val same = now.get(Calendar.YEAR) == t.get(Calendar.YEAR) && now.get(Calendar.DAY_OF_YEAR) == t.get(Calendar.DAY_OF_YEAR)
    return SimpleDateFormat(if (same) "HH:mm" else "d/M HH:mm", Locale.getDefault()).format(Date(ts))
}

// =====================================================================
//  شريط "المتبقي" أثناء رفع الحالة (يظهر ثانيتين فقط: البداية + كل ضغطة تبويب)
// =====================================================================

@Composable
fun UploadBanner(vm: AppViewModel) {
    val upl by vm.upl.collectAsState()
    val show by vm.uplShow.collectAsState()
    val u = upl
    if (u != null && show) {
        Column(
            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Text("جاري نشر الحالة…" + if (u.extra.isNotEmpty()) " · ${u.extra}" else "", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            LinearProgressIndicator(progress = { u.fraction.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
        }
    }
}

// =====================================================================
//  تبويب الحالات
// =====================================================================

@Composable
fun StatusTab(vm: AppViewModel) {
    val me by vm.me.collectAsState()
    val mine by vm.myStatuses.collectAsState()
    val groups by vm.statusGroups.collectAsState()
    val people by vm.people.collectAsState()
    var picked by remember { mutableStateOf<Uri?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) picked = uri }
    val launchPick = { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) }
    val unseenRing = MaterialTheme.colorScheme.primary
    val seenRing = MaterialTheme.colorScheme.outlineVariant

    LazyColumn(Modifier.fillMaxSize()) {
        // حالتي
        item(key = "mine") {
            Row(
                Modifier.fillMaxWidth().clickable { if (mine.isNotEmpty()) vm.openStatus(me?.uid.orEmpty()) else launchPick() }
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RingAvatar(me?.photo.orEmpty(), me?.name.orEmpty(), if (mine.isNotEmpty()) unseenRing else null, badge = mine.isEmpty())
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("حالتي", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                    Text(
                        if (mine.isNotEmpty()) "${mine.size} · ${fmtT(mine.last().ts)}" else "اضغط لإضافة حالة",
                        fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = { launchPick() }) { Icon(Icons.Filled.Add, "إضافة حالة") }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
        }
        if (groups.isNotEmpty()) item(key = "hdr") {
            Text(
                "آخر الحالات", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            )
        }
        items(groups, key = { it.owner }) { g ->
            val p = people[g.owner]
            val last = g.items.last()
            Row(
                Modifier.fillMaxWidth().clickable { vm.openStatus(g.owner) }.padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RingAvatar(p?.photo.orEmpty(), p?.name.orEmpty(), if (g.allSeen) seenRing else unseenRing)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    VerifiedName(p?.name.orEmpty(), p?.verified == true)
                    Text(fmtT(last.ts), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                val th = remember(last.thumb) { decodeDataUrl(last.thumb, 1) }
                if (th != null) {
                    Image(
                        th.asImageBitmap(), null, contentScale = ContentScale.Crop,
                        modifier = Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)),
                    )
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
        }
        if (groups.isEmpty()) item(key = "empty") {
            Text(
                "ما في حالات من أشخاصك بعد", textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth().padding(32.dp),
            )
        }
    }

    picked?.let { uri ->
        StatusEditor(uri, onDismiss = { picked = null }, onPost = { cap, edit -> vm.postStatus(uri, cap, edit); picked = null })
    }
}

@Composable
private fun RingAvatar(photo: String, name: String, ring: Color?, badge: Boolean = false) {
    Box {
        Box(
            Modifier.size(62.dp).then(if (ring != null) Modifier.border(2.5.dp, ring, CircleShape) else Modifier).padding(4.dp),
            contentAlignment = Alignment.Center,
        ) { Avatar(photo, name, 54.dp) }
        if (badge) {
            Box(
                Modifier.align(Alignment.BottomEnd).size(22.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Filled.Add, null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(15.dp)) }
        }
    }
}

// =====================================================================
//  عارض الحالات (ملء الشاشة)
// =====================================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatusViewerScreen(vm: AppViewModel, owner: String) {
    BackHandler { vm.closeStatus() }
    val sv by vm.statusView.collectAsState()
    val people by vm.people.collectAsState()
    val me by vm.me.collectAsState()
    val v = sv
    if (v == null) { Box(Modifier.fillMaxSize().background(Color.Black)); return }

    val item = v.items[v.index]
    val isMine = v.owner == me?.uid
    val u = if (isMine) me else people[v.owner]
    var paused by remember { mutableStateOf(false) }
    var progress by remember(item.sid) { mutableFloatStateOf(0f) }
    var sheet by remember { mutableStateOf<String?>(null) }
    var confirmDel by remember { mutableStateOf(false) }
    var replying by remember { mutableStateOf(false) }
    val frozen = paused || sheet != null || confirmDel || replying
    val frozenNow by rememberUpdatedState(frozen)

    // إذا طلع المستخدم من التطبيق نوقف الفيديو والصوت
    val owner0 = LocalContext.current as? LifecycleOwner
    DisposableEffect(owner0) {
        val ob = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_PAUSE) paused = true else if (e == Lifecycle.Event.ON_RESUME) paused = false
        }
        owner0?.lifecycle?.addObserver(ob)
        onDispose { owner0?.lifecycle?.removeObserver(ob) }
    }

    // نجهّز أغاني الحالتين التاليتين مسبقاً، ونفضي الكاش لما نطلع من العارض
    LaunchedEffect(v.index, v.items) {
        for (j in v.index + 1..minOf(v.items.lastIndex, v.index + 2)) v.items[j].music?.let { MusicPreload.warm(it.url) }
    }
    DisposableEffect(Unit) { onDispose { MusicPreload.clear() } }

    var vview by remember(item.sid) { mutableStateOf<VideoView?>(null) }
    val ended = remember(item.sid) { BooleanArray(1) }

    // مؤقت الصورة: 5 ثواني (15 لو عليها صوت)، يتوقف بالضغط المطوّل أو أثناء النوافذ
    LaunchedEffect(item.sid, v.media) {
        if (v.media == null || item.type == "video") return@LaunchedEffect
        val total = if (item.music != null) StatusConst.IMG_MUSIC_MS.toFloat() else StatusConst.IMG_MS.toFloat()
        var el = 0f
        while (el < total) {
            delay(50)
            if (!frozenNow) el += 50f
            progress = (el / total).coerceIn(0f, 1f)
        }
        vm.nextStatus()
    }
    // تقدّم الفيديو
    LaunchedEffect(item.sid, vview) {
        val vw = vview ?: return@LaunchedEffect
        while (true) {
            delay(100)
            val d = vw.duration
            if (d > 0) progress = (vw.currentPosition.toFloat() / d).coerceIn(0f, 1f)
        }
    }
    LaunchedEffect(frozen, vview) {
        val vw = vview ?: return@LaunchedEffect
        if (frozen) { if (vw.isPlaying) vw.pause() } else if (!vw.isPlaying && !ended[0]) vw.start()
    }

    Box(
        Modifier.fillMaxSize().background(Color.Black).pointerInput(item.sid) {
            detectTapGestures(
                onPress = { paused = true; tryAwaitRelease(); paused = false },
                onTap = { off -> if (off.x < size.width * 0.3f) vm.prevStatus() else vm.nextStatus() },
            )
        },
    ) {
        val f = v.media
        if (f != null) {
            if (item.type == "video") {
                // key: كل فيديو VideoView جديد (الـ factory ما بيعيد تشغيل نفسه لما تتغير الحالة)
                key(item.sid) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { c ->
                            VideoView(c).apply {
                                setVideoPath(f.absolutePath)
                                setOnPreparedListener { mp ->
                                    if (item.music != null && item.mute) mp.setVolume(0f, 0f)
                                    mp.isLooping = false
                                    if (!frozenNow) mp.start()
                                }
                                setOnCompletionListener { ended[0] = true; vm.nextStatus() }
                                vview = this
                            }
                        },
                        onRelease = { it.stopPlayback() },
                    )
                }
                val ov = v.overlay
                if (ov != null) {
                    val ob = rememberFileBitmap(ov, 1080)
                    if (ob != null) Image(ob.asImageBitmap(), null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                }
            } else {
                val bmp = rememberFileBitmap(f, 2048)
                if (bmp != null) Image(bmp.asImageBitmap(), null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
            }
        }
        if (v.loading) CircularProgressIndicator(Modifier.align(Alignment.Center), color = Color.White)
        item.music?.let { StatusMusicPlayer(it, frozen, item.sid) }

        // تدرّج أعلى وأسفل لتوضيح النصوص
        Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(120.dp).background(Brush.verticalGradient(listOf(Color(0xAA000000), Color.Transparent))))
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(160.dp).background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xAA000000)))))

        // أشرطة التقدّم + الاسم
        Column(Modifier.align(Alignment.TopCenter).fillMaxWidth().statusBarsPadding().padding(horizontal = 8.dp, vertical = 8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                v.items.forEachIndexed { j, _ ->
                    LinearProgressIndicator(
                        progress = { when { j < v.index -> 1f; j == v.index -> progress; else -> 0f } },
                        modifier = Modifier.weight(1f).height(3.dp), color = Color.White, trackColor = Color.White.copy(alpha = 0.3f),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(u?.photo.orEmpty(), u?.name.orEmpty(), 36.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    if (isMine) Text("حالتي", color = Color.White, fontWeight = FontWeight.SemiBold)
                    else VerifiedName(u?.name.orEmpty(), u?.verified == true)
                    Text(fmtT(item.ts), color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp)
                }
                IconButton(onClick = { vm.closeStatus() }) { Icon(Icons.Filled.Close, "إغلاق", tint = Color.White) }
            }
        }

        // الأسفل: صوت + تعليق + أزرار
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(12.dp)) {
            item.music?.let { m ->
                Text(
                    "🎵 " + m.title + if (m.artist.isNotEmpty()) " · ${m.artist}" else "",
                    color = Color.White, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(Color(0x66000000)).padding(horizontal = 10.dp, vertical = 4.dp),
                )
                Spacer(Modifier.height(8.dp))
            }
            if (item.cap.isNotEmpty()) {
                Text(
                    item.cap, color = Color.White, fontSize = 16.sp, textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                if (isMine) {
                    CountButton(Icons.Filled.Visibility, v.viewCount.toString(), "المشاهدات", Color.White) { sheet = "views" }
                    CountButton(Icons.Filled.Favorite, if (v.likeCount > 0) v.likeCount.toString() else "", "التفاعلات", Color(0xFFFF5470)) { sheet = "likes" }
                    CountButton(Icons.Filled.Delete, "", "حذف", Color.White) { confirmDel = true }
                } else {
                    CountButton(
                        if (v.liked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, "", "إعجاب",
                        if (v.liked) Color(0xFFFF5470) else Color.White,
                    ) { vm.toggleStatusLike() }
                    CountButton(Icons.AutoMirrored.Filled.Reply, "", "رد", Color.White) { replying = true }
                }
            }
        }
    }

    sheet?.let { kind -> ReactionsSheet(vm, likes = kind == "likes", onClose = { sheet = null }) }

    if (confirmDel) {
        AlertDialog(
            onDismissRequest = { confirmDel = false },
            title = { Text("حذف هذه الحالة") },
            text = { Text("بتنحذف الحالة مع مشاهداتها وتفاعلاتها.") },
            confirmButton = { TextButton(onClick = { confirmDel = false; vm.deleteCurrentStatus() }) { Text("حذف", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { confirmDel = false }) { Text("إلغاء") } },
        )
    }

    if (replying) {
        var text by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { replying = false },
            title = { Text("الرد على الحالة") },
            text = { OutlinedTextField(text, { text = it }, placeholder = { Text("اكتب ردك...") }, modifier = Modifier.fillMaxWidth()) },
            confirmButton = { TextButton(onClick = { if (vm.replyToStatus(text)) replying = false }) { Text("إرسال") } },
            dismissButton = { TextButton(onClick = { replying = false }) { Text("إلغاء") } },
        )
    }
}

@Composable
private fun CountButton(icon: androidx.compose.ui.graphics.vector.ImageVector, count: String, desc: String, tint: Color, onClick: () -> Unit) {
    Row(Modifier.clip(RoundedCornerShape(50)).clickable { onClick() }.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, desc, tint = tint, modifier = Modifier.size(26.dp))
        if (count.isNotEmpty()) {
            Spacer(Modifier.width(6.dp))
            Text(count, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** قائمة من شاف الحالة أو من أعجب بها (لصاحبها) */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReactionsSheet(vm: AppViewModel, likes: Boolean, onClose: () -> Unit) {
    var list by remember { mutableStateOf<List<Pair<UserProfile, Long>>?>(null) }
    LaunchedEffect(likes) { list = runCatching { vm.statusReactions(likes) }.getOrDefault(emptyList()) }
    ModalBottomSheet(onDismissRequest = onClose) {
        val l = list
        Text(
            (if (likes) "❤ التفاعلات" else "المشاهدات") + " (${l?.size ?: 0})",
            fontWeight = FontWeight.Bold, fontSize = 17.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        when {
            l == null -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            l.isEmpty() -> Text(
                if (likes) "ما حدا تفاعل بعد" else "ما حدا شاف الحالة بعد",
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(20.dp),
            )
            else -> LazyColumn(Modifier.fillMaxWidth().navigationBarsPadding()) {
                items(l, key = { it.first.uid }) { (p, t) ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Avatar(p.photo, p.name, 44.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) { VerifiedName(p.name, p.verified) }
                        Text(fmtT(t), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

/** صوت الحالة (مقطع معاينة https): يبدأ من الثانية [StatusMusic.start] ويعيد نفسه، ويتوقف مع الإيقاف المؤقت. */
/**
 * تحميل الأغاني مسبقاً (مثل preMus بالويب): قبل ما نوصل للحالة التالية نجهّز مشغّلها فيبدأ الصوت فوراً.
 * كل الاستدعاءات من الخيط الرئيسي (مركّبات Compose).
 */
object MusicPreload {
    private class Entry(val player: MediaPlayer) { var ready = false }
    private val map = LinkedHashMap<String, Entry>()
    private const val MAX = 4

    fun warm(url: String) {
        if (!url.startsWith("https://") || map.containsKey(url)) return
        if (map.size >= MAX) map.entries.first().let { runCatching { it.value.player.release() }; map.remove(it.key) }
        val p = MediaPlayer()
        val e = Entry(p)
        map[url] = e
        runCatching {
            p.setAudioAttributes(AudioAttributes.Builder().setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).setUsage(AudioAttributes.USAGE_MEDIA).build())
            p.setDataSource(url)
            p.setOnPreparedListener { e.ready = true }
            p.prepareAsync()
        }.onFailure { map.remove(url); runCatching { p.release() } }
    }

    /** يسلّم المشغّل المجهّز (والمعلومة: هل خلص التحضير) ويشيله من الكاش، أو null. */
    fun take(url: String): Pair<MediaPlayer, Boolean>? = map.remove(url)?.let { it.player to it.ready }

    fun clear() { map.values.forEach { runCatching { it.player.release() } }; map.clear() }
}

@Composable
private fun StatusMusicPlayer(m: StatusMusic, paused: Boolean, key: Any) {
    val taken = remember(key) { MusicPreload.take(m.url) }
    val player = remember(key) { taken?.first ?: MediaPlayer() }
    var ready by remember(key) { mutableStateOf(taken?.second == true) }
    DisposableEffect(key) {
        runCatching {
            player.setOnPreparedListener { mp -> runCatching { mp.seekTo(m.start * 1000) }; ready = true }
            player.setOnCompletionListener { mp -> runCatching { mp.seekTo(m.start * 1000); mp.start() } }
            if (taken == null) {
                player.setAudioAttributes(
                    AudioAttributes.Builder().setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).setUsage(AudioAttributes.USAGE_MEDIA).build(),
                )
                player.setDataSource(m.url)
                player.prepareAsync()
            } else if (taken.second) player.seekTo(m.start * 1000)   // جاهز مسبقاً: نروح لنقطة البداية ونشغّل
        }
        onDispose { runCatching { player.release() } }
    }
    LaunchedEffect(ready, paused) {
        if (!ready) return@LaunchedEffect
        runCatching { if (paused) { if (player.isPlaying) player.pause() } else if (!player.isPlaying) player.start() }
    }
}
