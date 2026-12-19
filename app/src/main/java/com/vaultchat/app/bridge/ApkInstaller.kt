package com.vaultchat.app.bridge

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream

/**
 * يستقبل ملف APK على دفعات (base64) من الصفحة ثم يفتح مثبّت النظام.
 * أمان: لا يُفتح المثبّت إلا إذا كان الملف لنفس الحزمة وموقّعاً بنفس شهادة التطبيق الحالي،
 * حتى لا تستطيع أي صفحة/لعبة تمرير تطبيق خبيث.
 */
class ApkInstaller(private val ctx: Context) {
    private var out: OutputStream? = null
    private var file: File? = null

    @Synchronized
    fun start(@Suppress("UNUSED_PARAMETER") name: String) {
        close()
        val dir = File(ctx.cacheDir, "apk").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val f = File(dir, "update.apk")
        file = f
        out = BufferedOutputStream(FileOutputStream(f), 64 * 1024)
    }

    @Synchronized
    fun chunk(b64: String): Boolean = try {
        val o = out ?: throw IllegalStateException("not started")
        o.write(android.util.Base64.decode(b64, android.util.Base64.DEFAULT))
        true
    } catch (e: Exception) {
        close(); false
    }

    @Synchronized
    fun finish(): File? {
        close()
        return file?.takeIf { it.exists() && it.length() > 0 }
    }

    private fun close() {
        try { out?.close() } catch (_: Exception) {}
        out = null
    }

    fun verify(f: File): Boolean {
        return try {
            val pm = ctx.packageManager
            val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES
            else @Suppress("DEPRECATION") PackageManager.GET_SIGNATURES
            val archive = pm.getPackageArchiveInfo(f.path, flags) ?: return false
            if (archive.packageName != ctx.packageName) return false
            val installed = pm.getPackageInfo(ctx.packageName, flags)
            val a = sigs(archive)
            val b = sigs(installed)
            a.isNotEmpty() && b.isNotEmpty() && a.all { s -> b.any { it == s } }
        } catch (e: Exception) {
            false
        }
    }

    @Suppress("DEPRECATION")
    private fun sigs(p: android.content.pm.PackageInfo): List<Signature> =
        if (Build.VERSION.SDK_INT >= 28) p.signingInfo?.apkContentsSigners?.toList().orEmpty()
        else p.signatures?.toList().orEmpty()

    /** يُستدعى من الخيط الرئيسي. يرجع رمز النتيجة. */
    fun install(): Result {
        val f = finish() ?: return Result.NO_FILE
        if (!verify(f)) return Result.REJECTED
        if (Build.VERSION.SDK_INT >= 26 && !ctx.packageManager.canRequestPackageInstalls()) {
            ctx.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            return Result.NEED_PERMISSION
        }
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f)
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        return Result.OK
    }

    enum class Result { OK, NO_FILE, REJECTED, NEED_PERMISSION }
}
