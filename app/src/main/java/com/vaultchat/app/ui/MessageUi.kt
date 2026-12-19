package com.vaultchat.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vaultchat.app.data.ChatMessage
import com.vaultchat.app.data.MediaUtil
import com.vaultchat.app.data.ReplyRef
import kotlin.math.abs

/** التفاعلات السريعة (نفس CHAT_RX بالنسخة القديمة). */
val QUICK_REACTIONS = listOf("👍", "❤️", "😂", "😮", "😢", "🙏")

/** معاينة الرسالة المقتبسة بالرد وبشريط الرد (نفس snip القديمة). */
fun replySnippet(m: ChatMessage): String = when (m.type) {
    "voice" -> "🎤 رسالة صوتية"
    "file" -> MediaUtil.kindIcon(m.kind) + m.name
    else -> m.text.take(80)
}

fun replyRefOf(m: ChatMessage): ReplyRef = ReplyRef(m.key, m.from, replySnippet(m))

/**
 * إيماءات الفقاعة بدون ما تعطّل أزرار داخلها (تنزيل/تشغيل/فتح صورة):
 *  - ضغطة مطوّلة → [onLongPress] (ونستهلك باقي اللمسة حتى ما ينفتح شي بالغلط)
 *  - سحب أفقي ≥ 60dp بأي اتجاه → [onSwipeReply]
 *  - [onDrag] يُبلَّغ بإزاحة الفقاعة أثناء السحب (ويرجع 0 عند الإفلات)
 * الضغطة العادية والتمرير العمودي ما نلمسهما (يمرّان للأزرار والقائمة).
 */
@Composable
fun Modifier.messageGestures(
    onLongPress: () -> Unit,
    onSwipeReply: () -> Unit,
    onDrag: (Float) -> Unit,
): Modifier {
    val longPress = rememberUpdatedState(onLongPress)
    val swipe = rememberUpdatedState(onSwipeReply)
    val drag = rememberUpdatedState(onDrag)
    return this.pointerInput(Unit) {
        val longMs = viewConfiguration.longPressTimeoutMillis
        val slop = viewConfiguration.touchSlop
        val trigger = 60.dp.toPx()
        val maxDrag = 90.dp.toPx()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            var moved = false
            var released = false
            var last = down.position
            // withTimeoutOrNull هنا هو المتاح داخل AwaitPointerEventScope (يرجع null عند انتهاء المهلة)
            val finished = withTimeoutOrNull(longMs) {
                while (!moved && !released) {
                    val ev = awaitPointerEvent(PointerEventPass.Initial)
                    val c = ev.changes.firstOrNull { it.id == down.id }
                    if (c == null || c.changedToUpIgnoreConsumed()) released = true
                    else {
                        last = c.position
                        if ((c.position - down.position).getDistance() > slop) moved = true
                    }
                }
            }
            if (finished == null) {
                // ضغطة مطوّلة: نبلّغ ثم نستهلك باقي اللمسة
                longPress.value()
                while (true) {
                    val ev = awaitPointerEvent(PointerEventPass.Initial)
                    val c = ev.changes.firstOrNull { it.id == down.id }
                    ev.changes.forEach { it.consume() }
                    if (c == null || c.changedToUpIgnoreConsumed()) break
                }
                return@awaitEachGesture
            }
            if (!moved) return@awaitEachGesture   // ضغطة عادية: للأزرار داخل الفقاعة
            var dx = last.x - down.position.x
            val dy = last.y - down.position.y
            if (abs(dx) <= abs(dy) * 1.6f) return@awaitEachGesture   // تمرير عمودي: للقائمة
            drag.value(dx.coerceIn(-maxDrag, maxDrag))
            while (true) {
                val ev = awaitPointerEvent(PointerEventPass.Initial)
                val c = ev.changes.firstOrNull { it.id == down.id } ?: break
                c.consume()
                if (c.changedToUpIgnoreConsumed()) break
                dx = c.position.x - down.position.x
                drag.value(dx.coerceIn(-maxDrag, maxDrag))
            }
            drag.value(0f)
            if (abs(dx) >= trigger) swipe.value()
        }
    }
}

/** مربع الاقتباس أعلى فقاعة الرد؛ الضغط عليه يقفز للرسالة الأصلية. */
@Composable
fun QuoteBox(r: ReplyRef, who: String, mine: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val fg = if (mine) cs.onPrimary else cs.onSurface
    Row(
        Modifier.fillMaxWidth().padding(bottom = 6.dp)
            .background(fg.copy(alpha = .12f), RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .height(IntrinsicSize.Min),
    ) {
        Box(Modifier.width(3.dp).fillMaxHeight().background(if (mine) cs.onPrimary else cs.primary))
        Column(Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
            Text(who, fontSize = 12.sp, color = if (mine) cs.onPrimary else cs.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(r.t.ifBlank { "…" }, fontSize = 12.sp, color = fg.copy(alpha = .85f), maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** شريحات التفاعلات تحت الفقاعة: "😂 2"؛ تفاعلي مميّز، والضغط عليه يشيله (أو يبدّله). */
@Composable
fun ReactionsRow(react: Map<String, String>, myUid: String, onToggle: (String) -> Unit) {
    if (react.isEmpty()) return
    val cs = MaterialTheme.colorScheme
    val counts = react.values.groupingBy { it }.eachCount().entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
    val mine = react[myUid]
    Row(Modifier.padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        counts.forEach { (e, n) ->
            val on = mine == e
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (on) cs.primaryContainer else cs.surface,
                border = BorderStroke(1.dp, if (on) cs.primary else cs.outlineVariant),
                modifier = Modifier.clickable { onToggle(e) },
            ) {
                Text(
                    if (n > 1) "$e $n" else e, fontSize = 13.sp,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
        }
    }
}

/** شريط فوق خانة الكتابة: "الرد على …" أو "تعديل الرسالة". */
@Composable
fun ComposerBar(title: String, body: String, onClose: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp).padding(top = 6.dp)
            .background(cs.surfaceVariant, RoundedCornerShape(12.dp)).height(IntrinsicSize.Min),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(4.dp).fillMaxHeight().background(cs.primary, RoundedCornerShape(topStart = 12.dp, bottomStart = 12.dp)))
        Column(Modifier.weight(1f).padding(horizontal = 10.dp, vertical = 6.dp)) {
            Text(title, fontSize = 12.sp, color = cs.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(body.ifBlank { "…" }, fontSize = 13.sp, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        IconButton(onClick = onClose) { Icon(Icons.Filled.Close, "إلغاء") }
    }
}

/** خيارات قائمة الرسالة (الضغط المطوّل). */
data class MsgMenuState(
    val m: ChatMessage,
    val mine: Boolean,
    /** لسه ما انكتبت بالقاعدة (نص قيد الإرسال أو ملف/صوت قيد الرفع) */
    val pending: Boolean,
    /** ملف/صوت بصندوق الصادر: يُعرض "إلغاء الإرسال" */
    val inOutbox: Boolean,
    val canEdit: Boolean,
    val canDeleteAll: Boolean,
    val reacted: String?,         // تفاعلي الحالي
    val canReact: Boolean,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MessageMenu(
    st: MsgMenuState,
    onDismiss: () -> Unit,
    onReact: (String) -> Unit,
    onReply: () -> Unit,
    onCopy: () -> Unit,
    onEdit: () -> Unit,
    onDeleteMe: () -> Unit,
    onDeleteAll: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    ModalBottomSheet(onDismissRequest = onDismiss) {
        if (st.canReact) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                QUICK_REACTIONS.forEach { e ->
                    val on = st.reacted == e
                    Box(
                        Modifier.size(46.dp)
                            .background(if (on) cs.primaryContainer else Color.Transparent, RoundedCornerShape(23.dp))
                            .then(if (on) Modifier.border(1.dp, cs.primary, RoundedCornerShape(23.dp)) else Modifier)
                            .clickable { onReact(e) },
                        contentAlignment = Alignment.Center,
                    ) { Text(e, fontSize = 24.sp) }
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 6.dp))
        }
        Row2("↩️  رد", onReply)
        if (st.m.type == "text" && st.m.text.isNotEmpty()) Row2("📋  نسخ", onCopy)
        if (st.canEdit) Row2("✏️  تعديل", onEdit)
        if (st.inOutbox) Row2("🚫  إلغاء الإرسال", onDeleteMe, danger = true)
        else if (!st.pending) Row2("🗑  حذف من عندي", onDeleteMe, danger = true)
        if (st.mine && !st.pending) {
            if (st.canDeleteAll) Row2("🗑  حذف من عند الجميع", onDeleteAll, danger = true)
            else Text(
                if (st.m.type == "voice") "ما بتقدر تحذف التسجيل من عند الجميع لأنه شافه أو سمعه"
                else "ما بتقدر تحذفها من عند الجميع لأنه شافها",
                fontSize = 12.sp, color = cs.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            )
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun Row2(label: String, onClick: () -> Unit, danger: Boolean = false) {
    ListItem(
        headlineContent = { Text(label, color = if (danger) MaterialTheme.colorScheme.error else Color.Unspecified) },
        modifier = Modifier.clickable(onClick = onClick),
    )
}
