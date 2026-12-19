package com.vaultchat.app.ui

import android.graphics.Bitmap
import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.vaultchat.app.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Composable
internal fun rememberFileBitmap(file: File?, max: Int): Bitmap? {
    val st = produceState<Bitmap?>(null, file?.path) {
        value = if (file == null) null else withContext(Dispatchers.IO) { MediaUtil.decodeSampled(file, max) }
    }
    return st.value
}

private fun etaText(sec: Long): String = if (sec < 60) "$sec ث" else MediaUtil.mmss(sec.toInt())

/** نص التقدّم مثل progTxt القديمة: "⬆ انرسل X من Y — باقي Z · ETA" */
private fun progressText(x: Transfer): String {
    val got = minOf(x.got, x.total)
    val head = (if (x.up) "⬆ انرسل " else "⬇ تحمّل ") + MediaUtil.fmtSize(got) + " من " + MediaUtil.fmtSize(x.total)
    val left = "باقي " + MediaUtil.fmtSize(x.total - got) + if (x.bps > 0) " · " + etaText((x.total - got) / x.bps) else ""
    return head + "\n" + left
}

/** الحلقة الدائرية: تنزيل / تقدّم مع إلغاء / إعادة */
@Composable
private fun Ring(x: Transfer?, local: Boolean, tint: Color, onClick: () -> Unit) {
    Box(
        Modifier.size(46.dp).clip(CircleShape).background(Color.Black.copy(alpha = .35f)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        when {
            x != null && x.status == TStatus.Failed -> Icon(Icons.Filled.Refresh, "إعادة", tint = tint)
            x != null && x.total > 0 && x.status == TStatus.Active -> {
                CircularProgressIndicator(progress = { (x.got.toFloat() / x.total).coerceIn(0f, 1f) }, modifier = Modifier.size(40.dp), color = tint, strokeWidth = 3.dp)
                Icon(Icons.Filled.Close, "إلغاء", tint = tint, modifier = Modifier.size(16.dp))
            }
            x != null -> {
                CircularProgressIndicator(modifier = Modifier.size(40.dp), color = tint, strokeWidth = 3.dp)
                Icon(Icons.Filled.Close, "إلغاء", tint = tint, modifier = Modifier.size(16.dp))
            }
            local -> Icon(Icons.Filled.InsertDriveFile, "ملف", tint = tint)
            else -> Icon(Icons.Filled.Download, "تحميل", tint = tint)
        }
    }
}

/** فقاعة ملف / صورة / فيديو / ملف صوتي (type = "file") */
@Composable
fun FileBubble(
    m: ChatMessage, mine: Boolean, vm: AppViewModel, peer: String, myUid: String, pending: Boolean,
    fg: Color, onView: (ViewerItem) -> Unit,
) {
    val ctx = LocalContext.current
    val xfers by vm.xfers.collectAsState()
    val have by vm.have.collectAsState()
    val gone by vm.gone.collectAsState()
    val cid = chatId(myUid, peer)
    val x = xfers[m.key]
    if (m.once) { OnceBubble(m, mine, vm, peer, pending, x, fg); return }

    val local: File? = when {
        m.key in have -> vm.savedFile(cid, m.key)
        pending -> vm.outboxFile(m.key).takeIf { it.exists() }
        else -> null
    }
    val isMedia = m.kind == "image" || m.kind == "video"
    var menu by remember { mutableStateOf(false) }

    fun ringClick() {
        when {
            x == null -> if (local == null) vm.startDownload(peer, m)
            x.status == TStatus.Failed -> if (x.up) vm.retryUpload() else vm.startDownload(peer, m)
            x.up -> vm.cancelUpload(peer, m.key)
            else -> vm.cancelDownload(m.key)
        }
    }

    if (isMedia) {
        val thumb = remember(m.thumb) { if (m.thumb.isNotEmpty()) decodeDataUrl(m.thumb, 1) else null }
        val full = rememberFileBitmap(if (m.kind == "image") local else null, 1080)
        val bmp = full ?: thumb
        val ratio = bmp?.let { it.width.toFloat() / it.height }?.coerceIn(0.6f, 1.8f) ?: 1.33f
        val ready = local != null && x == null && !pending
        Box(
            Modifier.width(230.dp).aspectRatio(ratio).clip(RoundedCornerShape(12.dp)).background(Color(0x33808080))
                .clickable {
                    if (ready && local != null) onView(ViewerItem(local.path, m.kind, m.name, m.mime))
                    else if (x == null && local == null) vm.startDownload(peer, m)
                },
            contentAlignment = Alignment.Center,
        ) {
            if (bmp != null) Image(bmp.asImageBitmap(), m.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            when {
                ready && m.kind == "video" -> Box(Modifier.size(46.dp).clip(CircleShape).background(Color.Black.copy(alpha = .45f)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.PlayArrow, "تشغيل", tint = Color.White, modifier = Modifier.size(30.dp))
                }
                ready -> {}
                local == null && x == null && m.key in gone -> Text("انتهت صلاحية الملف", color = Color.White, fontSize = 12.sp)
                else -> Ring(x ?: if (pending) Transfer(true, status = TStatus.Waiting) else null, false, Color.White) { ringClick() }
            }
            if (!ready && local == null && x == null) {
                Text(
                    MediaUtil.fmtSize(m.size), color = Color.White, fontSize = 11.sp,
                    modifier = Modifier.align(Alignment.BottomStart).padding(6.dp).background(Color.Black.copy(alpha = .45f), RoundedCornerShape(8.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }
        if (x != null && x.status != TStatus.Failed && x.total > 0) Text(progressText(x), color = fg.copy(alpha = .8f), fontSize = 11.sp)
        if (x?.status == TStatus.Failed) Text(if (x.up) "تعذّر الإرسال — اضغط لإعادة المحاولة" else "تعذّر التحميل — اضغط لإعادة المحاولة", color = fg.copy(alpha = .8f), fontSize = 11.sp)
        return
    }

    // ملف عادي / ملف صوتي
    Row(
        Modifier.widthIn(min = 200.dp).clickable { if (local != null && x == null && !pending) menu = true },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Ring(x ?: if (pending) Transfer(true, status = TStatus.Waiting) else null, local != null && !pending, fg) { ringClick() }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f, fill = false)) {
            Text(m.name.ifBlank { "file" }, color = fg, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val st = when {
                x != null && x.status == TStatus.Failed -> if (x.up) "تعذّر الإرسال — اضغط الحلقة للإعادة" else "تعذّر التحميل — اضغط الحلقة للإعادة"
                x != null && x.total > 0 -> progressText(x)
                x != null -> "بالانتظار…"
                m.key in gone && local == null -> "انتهت صلاحية الملف"
                else -> MediaUtil.fmtSize(m.size)
            }
            Text(st, color = fg.copy(alpha = .75f), fontSize = 11.sp)
        }
    }
    if (m.kind == "audio" && local != null && x == null && !pending) {
        VoiceBar(vm, m.key, 0, fg) { vm.playLocalAudio(m.key, local) }
    }
    if (menu && local != null) {
        AlertDialog(
            onDismissRequest = { menu = false },
            title = { Text(m.name, maxLines = 2, overflow = TextOverflow.Ellipsis, fontSize = 16.sp) },
            text = { Text(MediaUtil.fmtSize(m.size)) },
            confirmButton = {
                TextButton(onClick = {
                    menu = false
                    vm.showToast(if (FileActions.saveToDownloads(ctx, local, m.name, m.mime)) "تم الحفظ في التنزيلات" else "تعذّر الحفظ")
                }) { Text("⬇ حفظ") }
            },
            dismissButton = {
                TextButton(onClick = {
                    menu = false
                    if (!FileActions.open(ctx, local, m.mime)) vm.showToast("ما في تطبيق يفتح هذا الملف")
                }) { Text("فتح") }
            },
        )
    }
}

/** زر المشاهدة لمرة واحدة (صورة/فيديو): لا تُحفظ على جهاز المستلم أبداً. */
@Composable
private fun OnceBubble(m: ChatMessage, mine: Boolean, vm: AppViewModel, peer: String, pending: Boolean, x: Transfer?, fg: Color) {
    val opened by vm.onceOpened.collectAsState()
    val busy by vm.onceBusy.collectAsState()
    val what = if (m.kind == "video") "فيديو" else "صورة"
    val isOpened = m.played || m.key in opened
    val label = when {
        mine && (pending || x != null) -> "1️⃣ جاري الإرسال" + (x?.takeIf { it.total > 0 }?.let { " " + (it.got * 100 / it.total) + "%" } ?: "…")
        mine -> "1️⃣ $what · مشاهدة لمرة واحدة"
        m.key in busy -> "جاري التحميل…"
        isOpened -> "✓ تم فتحها"
        else -> "1️⃣ $what · اضغط للمشاهدة مرة واحدة"
    }
    OutlinedButton(
        onClick = {
            if (mine) { if (pending || x != null) vm.cancelUpload(peer, m.key) } else vm.openOnce(peer, m)
        },
        enabled = if (mine) (pending || x != null) else (!isOpened && m.key !in busy),
        border = androidx.compose.foundation.BorderStroke(1.dp, fg.copy(alpha = .5f)),
    ) { Text(label, color = fg, fontSize = 13.sp) }
}

/** فقاعة رسالة صوتية (type = "voice") */
@Composable
fun VoiceBubble(m: ChatMessage, vm: AppViewModel, peer: String, fg: Color) {
    VoiceBar(vm, m.key, m.dur, fg) { vm.playVoice(peer, m) }
}

@Composable
fun VoiceBar(vm: AppViewModel, id: String, durSec: Int, fg: Color, onPlay: () -> Unit) {
    val cur by vm.audio.key.collectAsState()
    val playing by vm.audio.playing.collectAsState()
    val pos by vm.audio.pos.collectAsState()
    val dur by vm.audio.dur.collectAsState()
    val speed by vm.audio.speed.collectAsState()
    val active = cur == id
    val progress = if (active && dur > 0) pos.toFloat() / dur else 0f
    val shown = if (active) pos / 1000 else durSec
    // أعمدة شبه عشوائية ثابتة لكل رسالة (نفس فكرة النسخة القديمة)
    val bars = remember(id) {
        var seed = 0L
        for (c in id) seed = (seed * 31 + c.code) and 0xFFFFFFFFL
        List(30) { seed = (seed * 1664525L + 1013904223L) and 0xFFFFFFFFL; 0.22f + ((seed shr 8) % 78).toFloat() / 100f }
    }
    Row(Modifier.widthIn(min = 220.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onPlay, modifier = Modifier.size(40.dp)) {
            Icon(if (active && playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, "تشغيل", tint = fg)
        }
        Canvas(Modifier.weight(1f).height(28.dp)) {
            val w = size.width / bars.size
            bars.forEachIndexed { i, h ->
                val played = i < (progress * bars.size).toInt()
                val bh = size.height * h.coerceAtMost(1f)
                drawRoundRect(
                    color = fg.copy(alpha = if (played) 1f else .4f),
                    topLeft = androidx.compose.ui.geometry.Offset(i * w + w * 0.2f, (size.height - bh) / 2),
                    size = androidx.compose.ui.geometry.Size(w * 0.6f, bh),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(w * 0.3f),
                )
            }
        }
        Spacer(Modifier.width(6.dp))
        Text(MediaUtil.mmss(shown), color = fg.copy(alpha = .85f), fontSize = 12.sp)
        TextButton(onClick = { vm.audio.cycleSpeed() }, contentPadding = PaddingValues(horizontal = 6.dp), modifier = Modifier.height(32.dp)) {
            Text((if (speed == 1.5f) "1.5" else speed.toInt().toString()) + "x", color = fg, fontSize = 12.sp)
        }
    }
}

/** عرض صورة بملء الشاشة (تكبير بالقرص) أو فيديو، مع حفظ للصور/الفيديو العادي فقط. */
@Composable
fun MediaViewer(item: ViewerItem, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val f = remember(item.path) { File(item.path) }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnBackPress = true)) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            if (item.kind == "video") {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { c ->
                        VideoView(c).apply {
                            val mc = MediaController(c)
                            mc.setAnchorView(this)
                            setMediaController(mc)
                            setVideoPath(f.absolutePath)
                            setOnPreparedListener { start() }
                            setOnCompletionListener { if (item.once) onClose() }
                        }
                    },
                    onRelease = { it.stopPlayback() },
                )
            } else {
                val bmp = rememberFileBitmap(f, 2048)
                var scale by remember { mutableFloatStateOf(1f) }
                var ox by remember { mutableFloatStateOf(0f) }
                var oy by remember { mutableFloatStateOf(0f) }
                if (bmp != null) {
                    Image(
                        bmp.asImageBitmap(), item.name, contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                            .zoomPan { z, pan -> scale = (scale * z).coerceIn(1f, 5f); if (scale == 1f) { ox = 0f; oy = 0f } else { ox += pan.x; oy += pan.y } }
                            .graphicsLayer(scaleX = scale, scaleY = scale, translationX = ox, translationY = oy),
                    )
                } else CircularProgressIndicator(Modifier.align(Alignment.Center), color = Color.White)
            }
            Row(Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(8.dp)) {
                if (item.canSave) {
                    TextButton(onClick = {
                        vmToastSave(ctx, f, item)
                    }) { Text("⬇ حفظ", color = Color.White) }
                }
                IconButton(onClick = onClose) { Icon(Icons.Filled.Close, "إغلاق", tint = Color.White) }
            }
        }
    }
}

private fun Modifier.zoomPan(onGesture: (zoom: Float, pan: androidx.compose.ui.geometry.Offset) -> Unit): Modifier =
    this.pointerInput(Unit) { detectTransformGestures { _, pan, zoom, _ -> onGesture(zoom, pan) } }

private fun vmToastSave(ctx: android.content.Context, f: File, item: ViewerItem) {
    val ok = FileActions.saveToDownloads(ctx, f, item.name.ifBlank { "file" }, item.mime)
    android.widget.Toast.makeText(ctx, if (ok) "تم الحفظ في التنزيلات" else "تعذّر الحفظ", android.widget.Toast.LENGTH_SHORT).show()
}
