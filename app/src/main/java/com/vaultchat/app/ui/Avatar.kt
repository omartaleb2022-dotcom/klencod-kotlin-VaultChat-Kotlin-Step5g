package com.vaultchat.app.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** الصور مخزّنة كـ data:image/...;base64 داخل قاعدة البيانات. */
fun decodeDataUrl(s: String, sample: Int = 2): Bitmap? {
    if (!s.startsWith("data:image")) return null
    return try {
        val b = Base64.decode(s.substringAfter("base64,"), Base64.DEFAULT)
        val o = BitmapFactory.Options().apply { inSampleSize = sample }
        BitmapFactory.decodeByteArray(b, 0, b.size, o)
    } catch (_: Throwable) { null }
}

@Composable
fun Avatar(photo: String, name: String, size: Dp = 52.dp) {
    val bmp = remember(photo) { decodeDataUrl(photo) }
    if (bmp != null) {
        Image(
            bitmap = bmp.asImageBitmap(), contentDescription = name, contentScale = ContentScale.Crop,
            modifier = Modifier.size(size).clip(CircleShape),
        )
    } else {
        Box(
            Modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                name.trim().take(1).uppercase().ifEmpty { "?" },
                color = MaterialTheme.colorScheme.primary, fontSize = (size.value * 0.4f).sp,
            )
        }
    }
}
