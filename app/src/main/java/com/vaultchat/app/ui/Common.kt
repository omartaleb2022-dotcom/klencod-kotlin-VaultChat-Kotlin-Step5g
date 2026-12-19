package com.vaultchat.app.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vaultchat.app.data.unameOf

/** الاسم + علامة التوثيق */
@Composable
fun VerifiedName(
    name: String, verified: Boolean, modifier: Modifier = Modifier,
    size: TextUnit = 16.sp, weight: FontWeight = FontWeight.SemiBold,
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(name.ifBlank { "…" }, fontSize = size, fontWeight = weight, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        if (verified) {
            Spacer(Modifier.width(4.dp))
            Text("✔", fontSize = size * 0.85f, color = Color(0xFF3DA5FF), fontWeight = FontWeight.Bold)
        }
    }
}

/** المعرّف الظاهر: @اسم_خاص للمالك/المشرف، وإلا ID: الرمز */
fun displayId(code: String): String =
    if (code.isEmpty()) "" else unameOf(code).let { if (it.isNotEmpty()) "@$it" else "ID: $code" }
