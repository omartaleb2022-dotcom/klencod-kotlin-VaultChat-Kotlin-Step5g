package com.vaultchat.app.web

import android.content.Context
import android.webkit.MimeTypeMap
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import com.vaultchat.app.Config
import java.io.ByteArrayInputStream
import java.io.FileNotFoundException

/**
 * يخدم ملفات التطبيق من assets على https://appassets.androidplatform.net/assets/...
 * - يدعم Range للصوت (ring.mp3, dev-song.m4a ...) لأن المشغّل يطلبه على دفعات.
 * - يُرجع 404 لـ sw.js: الملفات محلية أصلاً، ومنع الـ Service Worker يمنع بقاء نسخة index.html قديمة بعد تحديث الـ APK.
 */
class AssetServer(private val ctx: Context) {

    fun handle(req: WebResourceRequest): WebResourceResponse? {
        val u = req.url
        if (u.scheme != "https" || u.host != Config.HOST) return null
        val path = u.path ?: "/"
        if (path != "/assets" && !path.startsWith("/assets/")) return notFound()

        var rel = path.removePrefix("/assets").trimStart('/')
        if (rel.isEmpty() || rel.endsWith("/")) rel += "index.html"
        if (rel.split('/').any { it == ".." || it == "." }) return notFound()
        if (rel == "sw.js") return notFound()

        val range = req.requestHeaders?.entries?.firstOrNull { it.key.equals("Range", true) }?.value
        return try {
            if (range != null) ranged(rel, range) else full(rel)
        } catch (e: FileNotFoundException) {
            notFound()
        } catch (e: Exception) {
            notFound()
        }
    }

    private fun full(rel: String): WebResourceResponse {
        val stream = ctx.assets.open(rel)
        return WebResourceResponse(mimeOf(rel), encodingOf(rel), stream).apply {
            responseHeaders = baseHeaders()
        }
    }

    private fun ranged(rel: String, header: String): WebResourceResponse {
        val bytes = ctx.assets.open(rel).use { it.readBytes() }
        val total = bytes.size
        val m = Regex("bytes=(\\d*)-(\\d*)").find(header)
        var start = m?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        var end = m?.groupValues?.get(2)?.toLongOrNull() ?: (total - 1L)
        if (m != null && m.groupValues[1].isEmpty() && m.groupValues[2].isNotEmpty()) { // bytes=-N (آخر N بايت)
            start = (total - end).coerceAtLeast(0); end = total - 1L
        }
        end = end.coerceAtMost(total - 1L)
        if (start > end || start >= total) {
            return WebResourceResponse(mimeOf(rel), null, 416, "Range Not Satisfiable",
                baseHeaders() + mapOf("Content-Range" to "bytes */$total"), ByteArrayInputStream(ByteArray(0)))
        }
        val len = (end - start + 1).toInt()
        val headers = baseHeaders() + mapOf(
            "Content-Range" to "bytes $start-$end/$total",
            "Content-Length" to len.toString()
        )
        return WebResourceResponse(mimeOf(rel), null, 206, "Partial Content", headers,
            ByteArrayInputStream(bytes, start.toInt(), len))
    }

    private fun baseHeaders() = mapOf(
        "Access-Control-Allow-Origin" to "*",
        "Accept-Ranges" to "bytes",
        "Cache-Control" to "no-cache"
    )

    private fun notFound() = WebResourceResponse("text/plain", "utf-8", 404, "Not Found",
        mapOf("Access-Control-Allow-Origin" to "*"), ByteArrayInputStream("Not Found".toByteArray()))

    private fun encodingOf(rel: String): String? {
        val m = mimeOf(rel)
        return if (m.startsWith("text/") || m == "application/javascript" || m == "application/json" || m == "image/svg+xml") "utf-8" else null
    }

    private fun mimeOf(rel: String): String {
        return when (val ext = rel.substringAfterLast('.', "").lowercase()) {
            "html", "htm" -> "text/html"
            "js", "mjs" -> "application/javascript"
            "css" -> "text/css"
            "json", "map" -> "application/json"
            "svg" -> "image/svg+xml"
            "wasm" -> "application/wasm"
            "mp3" -> "audio/mpeg"
            "m4a" -> "audio/mp4"
            "wav" -> "audio/wav"
            "ogg" -> "audio/ogg"
            "webp" -> "image/webp"
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "gif" -> "image/gif"
            "ico" -> "image/x-icon"
            "woff2" -> "font/woff2"
            "woff" -> "font/woff"
            "txt" -> "text/plain"
            else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
        }
    }
}
