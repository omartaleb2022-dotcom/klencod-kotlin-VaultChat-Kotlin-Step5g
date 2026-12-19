package com.vaultchat.app.ui

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.net.Uri
import android.widget.Toast
import android.widget.VideoView
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EmojiEmotions
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.vaultchat.app.data.CropRect
import com.vaultchat.app.data.Layer
import com.vaultchat.app.data.MediaUtil
import com.vaultchat.app.data.MusicSearch
import com.vaultchat.app.data.PhotoUtil
import com.vaultchat.app.data.StatusConst
import com.vaultchat.app.data.StatusEdit
import com.vaultchat.app.data.StatusMusic
import com.vaultchat.app.data.StatusOverlay
import com.vaultchat.app.data.StickerLayer
import com.vaultchat.app.data.StickerPacks
import com.vaultchat.app.data.StrokeLayer
import com.vaultchat.app.data.TextLayer
import com.vaultchat.app.data.cropped
import com.vaultchat.app.data.moveBy
import com.vaultchat.app.data.rotatedBy
import com.vaultchat.app.data.rotation
import com.vaultchat.app.data.scaledBy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

private val ED_COLORS = listOf(0xFFFFFFFF, 0xFF000000, 0xFFFF3B30, 0xFFFF9500, 0xFFFFCC00, 0xFF34C759, 0xFF2F80FF, 0xFFAF52DE).map { it.toInt() }

private val STICKERS = ("😀 😂 🤣 😍 🥰 😘 😎 🤩 🥳 😇 🤔 😴 😭 😡 🤯 🥺 😱 🙄 " +
    "👍 👎 👏 🙏 💪 🤝 ✌️ 🤞 👌 🙌 🫶 ❤️ 🧡 💛 💚 💙 💜 🖤 💔 💯 🔥 ✨ " +
    "⭐ 🌟 🎉 🎂 🎁 🎈 🎵 🎶 ☀️ 🌙 ⚡ 🌈 🌹 🌸 🍕 🍔 ☕ ⚽ 🏆 🚗 ✈️ 🏖️ 📍 👑").split(" ")

private enum class EdMode { None, Draw }

/** لمسة داخل مستطيل الطبقة (مع هامش 24px لتسهيل الإمساك) — بعد عكس دوران الطبقة حول مركزها */
private fun hits(l: Layer, x: Float, y: Float, w: Float, h: Float): Boolean {
    val r = StatusOverlay.bounds(l, w, h) ?: return false
    r.inset(-24f, -24f)
    val a = Math.toRadians(-l.rotation.toDouble())
    val dx = x - r.centerX()
    val dy = y - r.centerY()
    val rx = r.centerX() + (dx * cos(a) - dy * sin(a)).toFloat()
    val ry = r.centerY() + (dx * sin(a) + dy * cos(a)).toFloat()
    return r.contains(rx, ry)
}

/** المدة/الأبعاد (بعد الدوران) لفيديو من Uri → نسبة العرض للارتفاع */
private fun videoAspect(ctx: android.content.Context, uri: Uri): Float? {
    val r = MediaMetadataRetriever()
    return try {
        r.setDataSource(ctx, uri)
        fun i(k: Int) = r.extractMetadata(k)?.toIntOrNull() ?: 0
        var w = i(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
        var h = i(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
        val rot = i(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
        if (rot == 90 || rot == 270) { val t = w; w = h; h = t }
        if (w > 0 && h > 0) w.toFloat() / h else null
    } catch (_: Throwable) { null } finally { runCatching { r.release() } }
}

/**
 * محرر الحالة (ملء الشاشة): نص، ملصقات، رسم، صوت (iTunes) مع معاينة، وتعليق.
 * الصورة تُدمج فيها الطبقات عند النشر، والفيديو تنزل طبقة PNG فوقه (مثل الويب).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatusEditor(uri: Uri, onDismiss: () -> Unit, onPost: (cap: String, edit: StatusEdit) -> Unit) {
    val ctx = LocalContext.current
    val picked = remember(uri) { MediaUtil.query(ctx, uri) }
    val kind = remember(uri) { MediaUtil.kindOf(picked.mime, picked.name) }
    val isVid = kind == "video"

    var base by remember(uri) { mutableStateOf<Bitmap?>(null) }
    var aspect by remember(uri) { mutableFloatStateOf(9f / 16f) }
    var loaded by remember(uri) { mutableStateOf(false) }

    LaunchedEffect(uri) {
        if (kind != "image" && kind != "video") {
            Toast.makeText(ctx, "اختر صورة أو فيديو فقط", Toast.LENGTH_SHORT).show(); onDismiss(); return@LaunchedEffect
        }
        if (picked.size > StatusConst.MAX_BYTES) {
            Toast.makeText(ctx, "الحد الأقصى للملف 30 ميغابايت", Toast.LENGTH_SHORT).show(); onDismiss(); return@LaunchedEffect
        }
        val r = withContext(Dispatchers.IO) {
            if (isVid) null to videoAspect(ctx, uri)
            else {
                val b = runCatching { PhotoUtil.decodeUpright(ctx, uri, 1600) }.getOrNull()
                b to b?.let { it.width.toFloat() / it.height }
            }
        }
        if (!isVid && r.first == null) {
            Toast.makeText(ctx, "صيغة الصورة غير مدعومة، جرّب صورة JPG أو PNG", Toast.LENGTH_SHORT).show(); onDismiss(); return@LaunchedEffect
        }
        base = r.first; r.second?.let { aspect = it }; loaded = true
    }

    val layers = remember(uri) { mutableStateListOf<Layer>() }
    var mode by remember { mutableStateOf(EdMode.None) }
    var color by remember { mutableStateOf(ED_COLORS[0]) }
    var selected by remember { mutableStateOf<Long?>(null) }
    var cap by remember { mutableStateOf("") }
    var textDlg by remember { mutableStateOf<TextLayer?>(null) }     // نص جديد (id=0) أو قيد التعديل
    var showStickers by remember { mutableStateOf(false) }
    var showMusic by remember { mutableStateOf(false) }
    var music by remember { mutableStateOf<StatusMusic?>(null) }
    var mute by remember { mutableStateOf(true) }
    var musicDur by remember(music?.url) { mutableFloatStateOf(30f) }
    var musicPlaying by remember { mutableStateOf(true) }
    var crop by remember(uri) { mutableStateOf<CropRect?>(null) }
    var showCrop by remember { mutableStateOf(false) }
    var pack by remember { mutableIntStateOf(0) }
    // ساعة الحركة للملصقات (المعاينة فقط؛ الناتج المنشور ثابت)
    val clock = rememberInfiniteTransition(label = "stk").animateFloat(
        0f, 600f, infiniteRepeatable(tween(600_000, easing = LinearEasing), RepeatMode.Restart), label = "t",
    )
    val vmp = remember { arrayOfNulls<MediaPlayer>(1) }

    fun newId() = System.nanoTime()
    fun indexOf(id: Long?) = if (id == null) -1 else layers.indexOfFirst { it.id == id }

    // كتم صوت الفيديو الأصلي لما نختار موسيقى مع الكتم
    LaunchedEffect(music, mute) {
        val v = if (music != null && mute) 0f else 1f
        runCatching { vmp[0]?.setVolume(v, v) }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Surface(color = Color.Black, modifier = Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
                // ---- شريط الأدوات ----
                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, "إغلاق", tint = Color.White) }
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = { layers.removeLastOrNull(); selected = null }, enabled = layers.isNotEmpty()) {
                        Icon(Icons.AutoMirrored.Filled.Undo, "تراجع", tint = if (layers.isNotEmpty()) Color.White else Color.Gray)
                    }
                    if (!isVid) IconButton(onClick = { mode = EdMode.None; selected = null; showCrop = true }, enabled = base != null) {
                        Icon(Icons.Filled.Crop, "قص", tint = if (crop != null) MaterialTheme.colorScheme.primary else Color.White)
                    }
                    IconButton(onClick = { mode = if (mode == EdMode.Draw) EdMode.None else EdMode.Draw; selected = null }) {
                        Icon(Icons.Filled.Brush, "رسم", tint = if (mode == EdMode.Draw) MaterialTheme.colorScheme.primary else Color.White)
                    }
                    IconButton(onClick = { mode = EdMode.None; textDlg = TextLayer(0, "", color, 0.5f, 0.5f) }) {
                        Icon(Icons.Filled.TextFields, "نص", tint = Color.White)
                    }
                    IconButton(onClick = { mode = EdMode.None; showStickers = true }) {
                        Icon(Icons.Filled.EmojiEmotions, "ملصق", tint = Color.White)
                    }
                    IconButton(onClick = { showMusic = true }) {
                        Icon(Icons.Filled.MusicNote, "صوت", tint = if (music != null) MaterialTheme.colorScheme.primary else Color.White)
                    }
                }

                // ---- المعاينة ----
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    if (!loaded) CircularProgressIndicator(color = Color.White)
                    else Box(
                        Modifier.aspectRatio(aspect).clip(RoundedCornerShape(6.dp)).background(Color(0xFF111111))
                            .pointerInput(mode, color) {
                                if (mode == EdMode.Draw) {
                                    var cur = -1L
                                    detectDragGestures(
                                        onDragStart = { o ->
                                            cur = newId()
                                            layers.add(StrokeLayer(cur, color, listOf(o.x / size.width to o.y / size.height)))
                                        },
                                        onDrag = { ch, _ ->
                                            ch.consume()
                                            val i = indexOf(cur)
                                            if (i >= 0) (layers[i] as? StrokeLayer)?.let {
                                                layers[i] = it.copy(pts = it.pts + (ch.position.x / size.width to ch.position.y / size.height))
                                            }
                                        },
                                    )
                                } else {
                                    // لمسة وحدة: تحديد/سحب/تعديل نص — لمستين: تكبير وتدوير العنصر بالقرص
                                    awaitEachGesture {
                                        val w = size.width.toFloat(); val h = size.height.toFloat()
                                        val down = awaitFirstDown(requireUnconsumed = false)
                                        val prev = selected
                                        val hit = layers.lastOrNull { l -> hits(l, down.position.x, down.position.y, w, h) }
                                        if (hit != null) selected = hit.id
                                        var travel = 0f
                                        do {
                                            val ev = awaitPointerEvent()
                                            val pan = ev.calculatePan(); val zoom = ev.calculateZoom(); val rot = ev.calculateRotation()
                                            travel += pan.getDistance() + abs(zoom - 1f) * 200f + abs(rot)
                                            if (hit != null && (pan != Offset.Zero || zoom != 1f || rot != 0f)) {
                                                val i = indexOf(hit.id)
                                                if (i >= 0) layers[i] = layers[i].moveBy(pan.x / w, pan.y / h).scaledBy(zoom).rotatedBy(rot)
                                                ev.changes.forEach { if (it.positionChanged()) it.consume() }
                                            }
                                        } while (ev.changes.any { it.pressed })
                                        if (travel < 12f) {
                                            if (hit == null) selected = null
                                            else if (hit.id == prev && hit is TextLayer) {
                                                (layers.firstOrNull { it.id == hit.id } as? TextLayer)?.let { color = it.color; textDlg = it }
                                            }
                                        }
                                    }
                                }
                            },
                    ) {
                        if (isVid) {
                            AndroidView(
                                modifier = Modifier.fillMaxSize(),
                                factory = { c ->
                                    VideoView(c).apply {
                                        setVideoURI(uri)
                                        setOnPreparedListener { mp ->
                                            vmp[0] = mp; mp.isLooping = true
                                            val v = if (music != null && mute) 0f else 1f
                                            mp.setVolume(v, v); mp.start()
                                        }
                                    }
                                },
                                onRelease = { it.stopPlayback(); vmp[0] = null },
                            )
                        } else base?.let { Image(it.asImageBitmap(), null, contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize()) }

                        androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                            val snap = layers.toList()
                            val t = if (snap.any { it is StickerLayer }) clock.value else -1f
                            drawIntoCanvas { StatusOverlay.draw(it.nativeCanvas, size.width, size.height, snap, t) }
                            val sel = snap.firstOrNull { it.id == selected }
                            val r = sel?.let { StatusOverlay.bounds(it, size.width, size.height) }
                            if (r != null && sel != null) drawIntoCanvas {
                                val c = it.nativeCanvas
                                val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                                    style = android.graphics.Paint.Style.STROKE; color = android.graphics.Color.WHITE; strokeWidth = 2.dp.toPx()
                                }
                                c.save(); c.rotate(sel.rotation, r.centerX(), r.centerY())
                                c.drawRect(r.left - 8f, r.top - 8f, r.right + 8f, r.bottom + 8f, p)
                                c.restore()
                            }
                        }
                    }
                }

                // ---- أدوات العنصر المحدّد ----
                val si = indexOf(selected)
                if (si >= 0 && layers[si] !is StrokeLayer && mode == EdMode.None) {
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { layers[si] = layers[si].scaledBy(1f / 1.15f) }) { Text("A−", color = Color.White, fontSize = 18.sp) }
                        TextButton(onClick = { layers[si] = layers[si].scaledBy(1.15f) }) { Text("A+", color = Color.White, fontSize = 18.sp) }
                        (layers[si] as? TextLayer)?.let { t ->
                            IconButton(onClick = { color = t.color; textDlg = t }) { Icon(Icons.Filled.Edit, "تعديل", tint = Color.White) }
                        }
                        IconButton(onClick = { layers.removeAt(si); selected = null }) { Icon(Icons.Filled.Delete, "حذف", tint = Color(0xFFFF6B6B)) }
                    }
                }
                if (mode == EdMode.Draw) ColorRow(color) { color = it }

                // ---- شريط الصوت ----
                music?.let { m ->
                    MusicPreview(m, musicPlaying, isVid) { musicDur = it }
                    val maxStart = (musicDur - (if (isVid) 5f else 15f)).coerceAtLeast(0f)
                    var sv by remember(m.url) { mutableFloatStateOf(m.start.toFloat()) }
                    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { musicPlaying = !musicPlaying }) {
                                Icon(if (musicPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow, "تشغيل", tint = Color.White)
                            }
                            Text("🎵 " + m.title + if (m.artist.isNotBlank()) " · ${m.artist}" else "", color = Color.White, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            IconButton(onClick = { music = null }) { Icon(Icons.Filled.Close, "إزالة الصوت", tint = Color.White) }
                        }
                        if (maxStart > 0f) {
                            Text("اسحب لتختار من وين تبدأ الأغنية", color = Color.LightGray, fontSize = 11.sp)
                            Slider(value = sv.coerceAtMost(maxStart), onValueChange = { sv = it }, valueRange = 0f..maxStart,
                                onValueChangeFinished = { music = music?.copy(start = sv.toInt()); musicPlaying = true })
                        }
                    }
                }

                // ---- التعليق + إرسال ----
                Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = cap, onValueChange = { if (it.length <= 200) cap = it },
                        placeholder = { Text("أضف تعليق…") }, maxLines = 3, shape = RoundedCornerShape(24.dp),
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    FilledIconButton(
                        enabled = loaded,
                        onClick = { onPost(cap, StatusEdit(layers.toList(), crop, music, isVid && mute)) },
                        modifier = Modifier.size(52.dp),
                    ) { Icon(Icons.AutoMirrored.Filled.Send, "نشر") }
                }
            }
        }
    }

    // ---- نص جديد / تعديل ----
    textDlg?.let { t ->
        var txt by remember(t.id) { mutableStateOf(t.text) }
        AlertDialog(
            onDismissRequest = { textDlg = null },
            title = { Text(if (t.id == 0L) "نص جديد" else "تعديل النص") },
            text = {
                Column {
                    OutlinedTextField(value = txt, onValueChange = { if (it.length <= 80) txt = it }, maxLines = 3, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(10.dp))
                    ColorRow(color, dark = true) { color = it }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val v = txt.trim()
                    val i = indexOf(t.id)
                    if (t.id == 0L) {
                        if (v.isNotEmpty()) { val n = TextLayer(newId(), v, color, 0.5f, 0.5f); layers.add(n); selected = n.id }
                    } else if (i >= 0) {
                        if (v.isEmpty()) { layers.removeAt(i); selected = null } else layers[i] = (layers[i] as TextLayer).copy(text = v, color = color)
                    }
                    textDlg = null
                }) { Text("تم") }
            },
            dismissButton = { TextButton(onClick = { textDlg = null }) { Text("إلغاء") } },
        )
    }

    // ---- الملصقات (حزم الويب) ----
    if (showStickers) {
        ModalBottomSheet(onDismissRequest = { showStickers = false }) {
            LazyRow(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(StickerPacks.PACKS.size) { i ->
                    Text(
                        StickerPacks.PACKS[i].first, fontSize = 26.sp,
                        modifier = Modifier.clip(RoundedCornerShape(12.dp))
                            .background(if (i == pack) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                            .clickable { pack = i }.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }
            LazyVerticalGrid(GridCells.Fixed(6), Modifier.fillMaxWidth().height(300.dp).padding(horizontal = 8.dp)) {
                items(StickerPacks.PACKS[pack].second) { e ->
                    Text(e, fontSize = 30.sp, modifier = Modifier.clickable {
                        val n = StickerLayer(newId(), e, 0.5f, 0.5f); layers.add(n); selected = n.id; showStickers = false
                    }.padding(6.dp))
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    // ---- القص ----
    if (showCrop) base?.let { b0 ->
        CropDialog(
            bmp = b0, onCancel = { showCrop = false },
            onDone = { c ->
                showCrop = false
                if (c.l > 0.001f || c.t > 0.001f || c.r < 0.999f || c.b < 0.999f) {
                    val nb = c.apply(b0)
                    base = nb; aspect = nb.width.toFloat() / nb.height
                    for (i in layers.indices) layers[i] = layers[i].cropped(c)
                    crop = crop?.then(c) ?: c
                }
            },
        )
    }

    // ---- الصوت ----
    if (showMusic) {
        MusicSheet(
            isVid = isVid, initialMute = mute,
            onDismiss = { showMusic = false },
            onPick = { m, mu -> if (m != null) { music = m.copy(start = 0); musicPlaying = true } else music = null; mute = mu; showMusic = false },
        )
    }
}

@Composable
private fun ColorRow(selected: Int, dark: Boolean = false, onPick: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
        ED_COLORS.forEach { c ->
            Box(
                Modifier.size(28.dp).clip(CircleShape).background(Color(c))
                    .border(if (c == selected) 3.dp else 1.dp, if (c == selected) (if (dark) Color.Black else Color.White) else Color.Gray, CircleShape)
                    .clickable { onPick(c) },
            )
        }
    }
}

/** معاينة الأغنية بالمحرر: تعيد من نقطة البدء كل 15 ثانية (مثل الويب). */
@Composable
private fun MusicPreview(m: StatusMusic, playing: Boolean, isVid: Boolean, onDuration: (Float) -> Unit) {
    val player = remember(m.url) { MediaPlayer() }
    var ready by remember(m.url) { mutableStateOf(false) }
    DisposableEffect(m.url) {
        runCatching {
            player.setDataSource(m.url)
            player.setOnPreparedListener { ready = true; onDuration(it.duration / 1000f) }
            player.prepareAsync()
        }
        onDispose { runCatching { player.release() } }
    }
    LaunchedEffect(ready, playing, m.start) {
        if (!ready) return@LaunchedEffect
        if (!playing) { runCatching { player.pause() }; return@LaunchedEffect }
        runCatching { player.seekTo(m.start * 1000); player.start() }
        val window = if (isVid) Int.MAX_VALUE else (m.start + 15) * 1000 + 200
        while (true) {
            delay(250)
            if (runCatching { player.currentPosition }.getOrDefault(0) > window) runCatching { player.seekTo(m.start * 1000) }
            if (!runCatching { player.isPlaying }.getOrDefault(true)) runCatching { player.seekTo(m.start * 1000); player.start() }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MusicSheet(isVid: Boolean, initialMute: Boolean, onDismiss: () -> Unit, onPick: (StatusMusic?, Boolean) -> Unit) {
    var q by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<StatusMusic>?>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var sel by remember { mutableStateOf<StatusMusic?>(null) }
    var playing by remember { mutableStateOf<String?>(null) }
    var mute by remember { mutableStateOf(initialMute) }

    LaunchedEffect(q) {
        loading = true
        if (q.isNotBlank()) delay(450)
        results = MusicSearch.search(q.trim())
        loading = false
    }
    // معاينة الصف المضغوط
    DisposableEffect(playing) {
        val url = playing
        var mp: MediaPlayer? = null
        if (url != null) runCatching {
            mp = MediaPlayer().apply {
                setDataSource(url); isLooping = true
                setOnPreparedListener { it.start() }
                prepareAsync()
            }
        }
        onDispose { runCatching { mp?.release() } }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            Text("اختر صوت للحالة", fontSize = 18.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(value = q, onValueChange = { q = it }, singleLine = true, placeholder = { Text("ابحث عن أغنية أو فنان…") }, modifier = Modifier.fillMaxWidth())
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                items(MusicSearch.CHIPS) { c -> AssistChip(onClick = { q = if (c == MusicSearch.CHIPS[0]) "" else c }, label = { Text(c) }) }
            }
            Box(Modifier.fillMaxWidth().height(320.dp)) {
                val rs = results
                when {
                    loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                    rs == null -> Text("تعذر البحث، تأكد من النت", Modifier.align(Alignment.Center), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    rs.isEmpty() -> Text("ما لقينا شي، جرّب كلمة ثانية", Modifier.align(Alignment.Center), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    else -> LazyColumn(Modifier.fillMaxSize()) {
                        items(rs, key = { it.url }) { m ->
                            val isSel = sel?.url == m.url
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                                    .background(if (isSel) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                                    .clickable { sel = m; playing = m.url }.padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                val cover by produceState<Bitmap?>(null, m.cover) { value = MusicSearch.cover(m.cover) }
                                Box(Modifier.size(46.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
                                    val cb = cover
                                    if (cb != null) Image(cb.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) else Text("🎵")
                                }
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(m.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                                    Text(m.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                IconButton(onClick = { sel = m; playing = if (playing == m.url) null else m.url }) {
                                    Icon(if (playing == m.url) Icons.Filled.Pause else Icons.Filled.PlayArrow, "معاينة")
                                }
                            }
                        }
                    }
                }
            }
            if (isVid) Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = mute, onCheckedChange = { mute = it })
                Text("كتم صوت الفيديو الأصلي")
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { playing = null; onPick(null, true) }, modifier = Modifier.weight(1f)) { Text("بدون صوت") }
                androidx.compose.material3.Button(onClick = { playing = null; onPick(sel, mute) }, enabled = sel != null, modifier = Modifier.weight(1f)) { Text("تم") }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}


/** شاشة القص: مستطيل بأربع زوايا يُسحب ويُحرَّك، مع نسب جاهزة (حر / 1:1 / 4:5 / 9:16). */
@Composable
private fun CropDialog(bmp: Bitmap, onCancel: () -> Unit, onDone: (CropRect) -> Unit) {
    val bw = bmp.width.toFloat()
    val bh = bmp.height.toFloat()
    var l by remember { mutableFloatStateOf(0f) }
    var t by remember { mutableFloatStateOf(0f) }
    var r by remember { mutableFloatStateOf(1f) }
    var b by remember { mutableFloatStateOf(1f) }
    var ratio by remember { mutableStateOf<Float?>(null) }   // عرض/ارتفاع بالبكسل، null = حر

    fun preset(rt: Float?) {
        ratio = rt
        if (rt == null) { l = 0f; t = 0f; r = 1f; b = 1f; return }
        val cw: Float
        val ch: Float
        if (rt >= bw / bh) { cw = 1f; ch = (bw / rt) / bh } else { ch = 1f; cw = (bh * rt) / bw }
        l = (1f - cw) / 2; r = l + cw; t = (1f - ch) / 2; b = t + ch
    }

    /** تحريك زاوية [m] (1=يسار-أعلى 2=يمين-أعلى 3=يسار-أسفل 4=يمين-أسفل) مع تثبيت الزاوية المقابلة */
    fun resize(m: Int, dx: Float, dy: Float) {
        val ax = if (m == 1 || m == 3) r else l
        val ay = if (m == 1 || m == 2) b else t
        val mx = ((if (m == 1 || m == 3) l else r) + dx).coerceIn(0f, 1f)
        val my = ((if (m == 1 || m == 2) t else b) + dy).coerceIn(0f, 1f)
        var cw = abs(mx - ax)
        var ch = abs(my - ay)
        val rt = ratio
        if (rt != null) {
            ch = (cw * bw / rt) / bh
            val room = if (my < ay) ay else 1f - ay
            if (ch > room) { ch = room; cw = (ch * bh * rt) / bw }
        }
        cw = cw.coerceAtLeast(0.08f)
        ch = if (rt == null) ch.coerceAtLeast(0.08f) else (cw * bw / rt) / bh
        val nx = if (mx >= ax) ax + cw else ax - cw
        val ny = if (my >= ay) ay + ch else ay - ch
        l = min(ax, nx).coerceIn(0f, 1f); r = max(ax, nx).coerceIn(0f, 1f)
        t = min(ay, ny).coerceIn(0f, 1f); b = max(ay, ny).coerceIn(0f, 1f)
    }

    Dialog(onDismissRequest = onCancel, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(color = Color.Black, modifier = Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onCancel) { Icon(Icons.Filled.Close, "إلغاء", tint = Color.White) }
                    Spacer(Modifier.weight(1f))
                    listOf("حر" to null, "1:1" to 1f, "4:5" to 0.8f, "9:16" to 9f / 16f).forEach { (name, rt) ->
                        AssistChip(onClick = { preset(rt) }, label = { Text(name) }, modifier = Modifier.padding(horizontal = 3.dp))
                    }
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = { onDone(CropRect(l, t, r, b)) }) { Icon(Icons.Filled.Check, "تم", tint = Color.White) }
                }
                Box(Modifier.weight(1f).fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                    var mode by remember { mutableIntStateOf(0) }   // 1..4 زوايا، 5 تحريك
                    Box(
                        Modifier.aspectRatio(bw / bh).pointerInput(ratio) {
                            val hp = 44.dp.toPx()
                            detectDragGestures(
                                onDragStart = { o ->
                                    val w = size.width.toFloat(); val h = size.height.toFloat()
                                    fun near(cx: Float, cy: Float) = hypot(o.x - cx * w, o.y - cy * h) < hp
                                    mode = when {
                                        near(l, t) -> 1; near(r, t) -> 2; near(l, b) -> 3; near(r, b) -> 4
                                        o.x / w in l..r && o.y / h in t..b -> 5
                                        else -> 0
                                    }
                                },
                                onDrag = { ch, d ->
                                    ch.consume()
                                    val dx = d.x / size.width; val dy = d.y / size.height
                                    when (mode) {
                                        5 -> {
                                            val ww = r - l; val hh = b - t
                                            l = (l + dx).coerceIn(0f, 1f - ww); t = (t + dy).coerceIn(0f, 1f - hh)
                                            r = l + ww; b = t + hh
                                        }
                                        in 1..4 -> resize(mode, dx, dy)
                                    }
                                },
                            )
                        },
                    ) {
                        Image(bmp.asImageBitmap(), null, contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize())
                        androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                            val w = size.width; val h = size.height
                            val dim = Color(0x99000000)
                            drawRect(dim, Offset(0f, 0f), Size(w, t * h))
                            drawRect(dim, Offset(0f, b * h), Size(w, h - b * h))
                            drawRect(dim, Offset(0f, t * h), Size(l * w, (b - t) * h))
                            drawRect(dim, Offset(r * w, t * h), Size(w - r * w, (b - t) * h))
                            val tl = Offset(l * w, t * h); val sz = Size((r - l) * w, (b - t) * h)
                            drawRect(Color.White, tl, sz, style = Stroke(2.dp.toPx()))
                            for (k in 1..2) {   // خطوط الثلث
                                drawLine(Color(0x88FFFFFF), Offset(tl.x + sz.width * k / 3, tl.y), Offset(tl.x + sz.width * k / 3, tl.y + sz.height))
                                drawLine(Color(0x88FFFFFF), Offset(tl.x, tl.y + sz.height * k / 3), Offset(tl.x + sz.width, tl.y + sz.height * k / 3))
                            }
                            listOf(l to t, r to t, l to b, r to b).forEach { (cx, cy) -> drawCircle(Color.White, 9.dp.toPx(), Offset(cx * w, cy * h)) }
                        }
                    }
                }
            }
        }
    }
}
