package com.vaultchat.app.data

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import java.io.File

/** حفظ الملف بمجلد التنزيلات أو فتحه بتطبيق آخر. */
object FileActions {
    private fun safe(name: String) = name.replace(Regex("[\\\\/:*?\"<>|]"), "_").ifBlank { "file" }

    fun saveToDownloads(ctx: Context, src: File, name: String, mime: String): Boolean = runCatching {
        val nm = safe(name)
        val mt = mime.ifBlank { "application/octet-stream" }
        if (Build.VERSION.SDK_INT >= 29) {
            val cv = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, nm)
                put(MediaStore.Downloads.MIME_TYPE, mt)
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            }
            val uri = ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv) ?: error("insert")
            ctx.contentResolver.openOutputStream(uri)?.use { o -> src.inputStream().use { it.copyTo(o) } } ?: error("open")
        } else {
            val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).apply { mkdirs() }
            var dst = File(dir, nm)
            var i = 1
            while (dst.exists()) { dst = File(dir, nm.substringBeforeLast('.', nm) + "($i)" + nm.substringAfterLast('.', "").let { if (it.isEmpty()) "" else ".$it" }); i++ }
            src.copyTo(dst)
        }
        true
    }.getOrDefault(false)

    fun open(ctx: Context, src: File, mime: String): Boolean = runCatching {
        val u = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", src)
        val i = Intent(Intent.ACTION_VIEW).setDataAndType(u, mime.ifBlank { "*/*" })
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(i)
        true
    }.getOrDefault(false)
}
