package com.vaultchat.app.data

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Base64
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.DatabaseReference
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ServerValue
import com.google.firebase.database.ValueEventListener
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/** خطأ برسالة جاهزة للعرض للمستخدم */
class StatusError(msg: String) : Exception(msg)

/** ثوابت الحالات (نفس قيم index.html، ما عدا MAX_BYTES: 30 ميغا كما طلبت) */
object StatusConst {
    const val DAY = 86_400_000L
    /** 307200 = مضاعف 3 فالـ base64 ما بيتخرب، و300 كيلوبايت بالثانية */
    const val RAW = 307_200
    const val MAX_BYTES = 30L * 1024 * 1024
    const val MAX_DUR = 1000
    const val IMG_MS = 5_000L
    /** مدة الصورة لما يكون عليها صوت */
    const val IMG_MUSIC_MS = 15_000L
}

/**
 * كاش ميديا الحالات على الجهاز (بديل IndexedDB بالنسخة القديمة): تتحمل مرة وحدة بس.
 * نفس الحدود: 26 ساعة، 60 حالة، 160 ميغا. (الطبقة .ov ملف مستقل فنحسب لها ضعف عدد الملفات.)
 */
class StatusCache(ctx: Context) {
    private val dir = File(ctx.cacheDir, "status").apply { mkdirs() }
    fun file(owner: String, sid: String) = File(dir, "${owner}_$sid")
    fun overlayFile(owner: String, sid: String) = File(dir, "${owner}_$sid.ov")

    fun prune() {
        val now = System.currentTimeMillis()
        val fs = (dir.listFiles()?.filter { it.isFile && !it.name.endsWith(".part") } ?: emptyList())
            .sortedBy { it.lastModified() }.toMutableList()
        val old = fs.filter { now - it.lastModified() > TTL }
        old.forEach { it.delete() }
        fs.removeAll(old.toSet())
        var tot = fs.sumOf { it.length() }
        while (fs.isNotEmpty() && (fs.size > MAX_FILES || tot > MAX_BYTES)) {
            val f = fs.removeAt(0)
            tot -= f.length()
            f.delete()
        }
    }

    private companion object {
        const val TTL = 26L * 3_600_000
        const val MAX_FILES = 120
        const val MAX_BYTES = 160L * 1024 * 1024
    }
}

/**
 * الحالات. المعطيات بقاعدتين (مثل النسخة القديمة):
 * - قاعدة المستخدمين of-chat-4c6c8: statuses/{owner}/{sid} (بيانات الحالة) + statusViews + statusLikes
 * - قاعدة الحالات vault-chat-7ala-w: statusData/{owner}/{sid} (الميديا نفسها). القراءة تجرّب قاعدة المستخدمين
 *   كاحتياط لحالات قديمة، لكن الكتابة دائماً على قاعدة الحالات.
 */
class StatusRepository(private val ctx: Context) {
    private val db get() = NativeFirebase.db
    private val sdb get() = NativeFirebase.statusDb
    val cache = StatusCache(ctx)

    // ---------------- القراءة ----------------

    /** كل حالات [owner] (بدون فلترة 24 ساعة؛ الفلترة بالـ ViewModel) مرتّبة من الأقدم. */
    fun observeStatuses(owner: String): Flow<List<StatusItem>> = callbackFlow {
        val ref = db.getReference("statuses/$owner")
        val l = object : ValueEventListener {
            override fun onDataChange(s: DataSnapshot) { trySend(s.children.mapNotNull { parse(owner, it) }.sortedBy { it.ts }) }
            override fun onCancelled(e: DatabaseError) {}
        }
        ref.addValueEventListener(l)
        awaitClose { ref.removeEventListener(l) }
    }

    private fun parse(owner: String, c: DataSnapshot): StatusItem? {
        val sid = c.key ?: return null
        val ts = (c.child("ts").value as? Number)?.toLong() ?: return null
        val type = c.child("type").getValue(String::class.java) ?: return null
        if (type != "image" && type != "video") return null
        val mp = c.child("music")
        val url = mp.child("p").getValue(String::class.java).orEmpty()
        val music = if (url.startsWith("https://")) StatusMusic(
            title = mp.child("t").getValue(String::class.java).orEmpty(),
            artist = mp.child("a").getValue(String::class.java).orEmpty(),
            url = url,
            start = (mp.child("s").value as? Number)?.toInt() ?: 0,
            cover = mp.child("c").getValue(String::class.java).orEmpty(),
        ) else null
        return StatusItem(
            sid = sid, owner = owner, type = type, ts = ts,
            thumb = c.child("thumb").getValue(String::class.java).orEmpty(),
            dur = (c.child("dur").value as? Number)?.toDouble() ?: 0.0,
            src = c.child("src").getValue(String::class.java) ?: "db",
            cap = c.child("cap").getValue(String::class.java).orEmpty(),
            hasOv = c.child("ov").value != null,
            mute = c.child("mute").getValue(Boolean::class.java) == true,
            music = music,
        )
    }

    // ---------------- المشاهدات والإعجابات ----------------

    /** عدد أبناء مسار (statusViews/{owner}/{sid} أو statusLikes/...) مباشرة. */
    fun observeCount(path: String): Flow<Int> = callbackFlow {
        val ref = db.getReference(path)
        val l = object : ValueEventListener {
            override fun onDataChange(s: DataSnapshot) { trySend(s.childrenCount.toInt()) }
            override fun onCancelled(e: DatabaseError) {}
        }
        ref.addValueEventListener(l)
        awaitClose { ref.removeEventListener(l) }
    }

    /** كل إعجابات حالاتي: sid → قائمة من أعجب (لإشعار "تفاعل مع حالتك"). */
    fun observeLikes(uid: String): Flow<Map<String, List<String>>> = callbackFlow {
        val ref = db.getReference("statusLikes/$uid")
        val l = object : ValueEventListener {
            override fun onDataChange(s: DataSnapshot) {
                trySend(s.children.associate { sid -> sid.key.orEmpty() to sid.children.mapNotNull { it.key } })
            }
            override fun onCancelled(e: DatabaseError) {}
        }
        ref.addValueEventListener(l)
        awaitClose { ref.removeEventListener(l) }
    }

    fun markViewed(owner: String, sid: String, uid: String) {
        db.getReference("statusViews/$owner/$sid/$uid").setValue(ServerValue.TIMESTAMP)
    }

    suspend fun isLiked(owner: String, sid: String, uid: String): Boolean =
        db.getReference("statusLikes/$owner/$sid/$uid").get().await().exists()

    suspend fun setLike(owner: String, sid: String, uid: String, on: Boolean) {
        val r = db.getReference("statusLikes/$owner/$sid/$uid")
        if (on) r.setValue(ServerValue.TIMESTAMP).await() else r.removeValue().await()
    }

    /** قائمة من شاف/أعجب من [path] (statusViews/{me}/{sid} أو statusLikes/{me}/{sid}) الأحدث أولاً. */
    suspend fun reactions(path: String): List<StatusReaction> =
        db.getReference(path).get().await().children.mapNotNull { c ->
            val u = c.key ?: return@mapNotNull null
            StatusReaction(u, (c.value as? Number)?.toLong() ?: 0L)
        }.sortedByDescending { it.ts }

    // ---------------- الحذف ----------------

    /** نفس delStatusFiles: الحالة + ميديتها + مشاهداتها + إعجاباتها، ومن قاعدة الحالات أيضاً. */
    suspend fun delete(uid: String, sid: String) {
        runCatching { sdb.getReference("statusData/$uid/$sid").removeValue() }
        db.reference.updateChildren(
            mapOf(
                "statuses/$uid/$sid" to null,
                "statusData/$uid/$sid" to null,
                "statusViews/$uid/$sid" to null,
                "statusLikes/$uid/$sid" to null,
            ),
        ).await()
    }

    // ---------------- النشر ----------------

    /** كتابة مع مهلة 90 ثانية وإعادة محاولة بتباطؤ تصاعدي (ما نعيد عند PERMISSION_DENIED). */
    private suspend fun fbSet(ref: DatabaseReference, v: Any?, tries: Int = 4) {
        var t = 0
        while (true) {
            try {
                withTimeout(90_000) { ref.setValue(v).await() }
                return
            } catch (e: TimeoutCancellationException) {
                if (t >= tries - 1) throw IOException("timeout")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (t >= tries - 1 || (e.message ?: "").contains("permission", ignoreCase = true)) throw e
            }
            delay(minOf(6000L, 700L shl t))
            t++
        }
    }

    /**
     * ينشر صورة أو فيديو كحالة.
     * - صورة: JPEG 1080 جودة 82 بقيمة وحدة statusData/{uid}/{sid} + مصغّرة 96px.
     * - فيديو: قطع 300 كيلوبايت (قطعة كل ثانية على الأقل) statusData/{uid}/{sid}/c{i} ثم n.
     * عند أي فشل نحذف ما انكتب من الميديا.
     */
    suspend fun post(uid: String, uri: Uri, cap: String, edit: StatusEdit? = null, onProgress: (Float, String) -> Unit) {
        val picked = MediaUtil.query(ctx, uri)
        val kind = MediaUtil.kindOf(picked.mime, picked.name)
        if (kind != "image" && kind != "video") throw StatusError("اختر صورة أو فيديو فقط")
        if (picked.size > StatusConst.MAX_BYTES) throw StatusError(BIG)
        val sid = db.getReference("statuses/$uid").push().key ?: throw IOException("key")
        onProgress(0f, "")
        val rec = HashMap<String, Any?>()
        val layers = edit?.layers.orEmpty()
        var tmp: File? = null
        var tmp2: File? = null
        try {
            if (kind == "image") {
                val (data, thumb) = try {
                    if (layers.isEmpty() && edit?.crop == null) PhotoUtil.toDataUrl(ctx, uri, 1080, 82) to PhotoUtil.toDataUrl(ctx, uri, 96, 60)
                    else withContext(Dispatchers.Default) {
                        // القص والطبقات تُدمج بالصورة نفسها (مثل الويب): JPEG 1080 + مصغّرة 96
                        var src = PhotoUtil.decodeUpright(ctx, uri, StatusOverlay.IMG_MAX)
                        edit?.crop?.let { c -> val cb = c.apply(src); if (cb !== src) src.recycle(); src = cb }
                        val base = StatusOverlay.drawOnto(src, layers)
                        val r = PhotoUtil.bitmapToDataUrl(base, StatusOverlay.IMG_MAX, 82) to PhotoUtil.bitmapToDataUrl(base, 96, 60)
                        base.recycle(); r
                    }
                } catch (e: IllegalArgumentException) {
                    throw StatusError("صيغة الصورة غير مدعومة، جرّب صورة JPG أو PNG")
                }
                onProgress(0.3f, "")
                fbSet(sdb.getReference("statusData/$uid/$sid"), data)
                rec["type"] = "image"; rec["thumb"] = thumb; rec["dur"] = 0; rec["src"] = "db"
            } else {
                val f = copyToCache(uri, sid).also { tmp = it }
                if (f.length() > StatusConst.MAX_BYTES) throw StatusError(BIG)
                var (thumb, dur) = videoInfo(f)
                if (dur > StatusConst.MAX_DUR) throw StatusError("الفيديو طويل جداً. اختر فيديو مدته 1000 ثانية أو أقل")
                var mime = picked.mime.takeIf { it.startsWith("video/") } ?: "video/mp4"
                var upFile = f
                // ضغط الفيديو قبل النشر (مثل compressVideo بالويب: > 2 ميغا ومدته ≤ 60 ثانية)، ويبقى الأصل لو ما نقص الحجم
                if (f.length() > 2L * 1024 * 1024 && dur > 0 && dur <= 60) {
                    val info = VideoCompressor.probe(f)
                    if (info != null) {
                        val cf = File(f.path + ".c.mp4").also { tmp2 = it }
                        onProgress(0f, "ضغط الفيديو…")
                        val ok = try { VideoCompressor.compress(ctx, f, cf, info) { onProgress(it, "ضغط الفيديو…") } } catch (e: CancellationException) { throw e } catch (_: Throwable) { false }
                        if (ok && cf.length() in 1L until (f.length() * 0.95).toLong()) {
                            upFile = cf; mime = "video/mp4"
                            videoInfo(cf).let { thumb = it.first ?: thumb; dur = if (it.second > 0) it.second else dur }
                        }
                    }
                }
                putChunks(uid, sid, upFile, mime, onProgress)
                rec["type"] = "video"; rec["thumb"] = thumb.orEmpty(); rec["dur"] = dur; rec["src"] = "dbc"
                if (layers.isNotEmpty()) {
                    // نص/ملصقات/رسم فوق الفيديو: طبقة PNG شفافة (أكبر ضلع 720) بـ statusData/{uid}/{sid}/ov
                    val png = withContext(Dispatchers.Default) {
                        val info = VideoCompressor.probe(f)
                        val (w0, w1) = if (info != null) info.w to info.h else 720 to 1280
                        val k = minOf(1f, StatusOverlay.OV_MAX.toFloat() / maxOf(w0, w1))
                        val b = StatusOverlay.overlayBitmap(maxOf(1, (w0 * k).toInt()), maxOf(1, (w1 * k).toInt()), layers)
                        StatusOverlay.pngDataUrl(b).also { b.recycle() }
                    }
                    try { fbSet(sdb.getReference("statusData/$uid/$sid/ov"), png); rec["ov"] = 1 }
                    catch (e: CancellationException) { throw e }
                    catch (_: Throwable) { /* الطبقة اختيارية: ننشر الفيديو بدونها */ }
                }
            }
            edit?.music?.let { m ->
                rec["music"] = hashMapOf<String, Any?>("t" to m.title.take(120), "a" to m.artist.take(120), "p" to m.url, "c" to m.cover, "s" to m.start)
                if (kind == "video" && edit.mute) rec["mute"] = true
            }
            if (cap.isNotBlank()) rec["cap"] = cap.trim().take(200)
            rec["ts"] = ServerValue.TIMESTAMP
            fbSet(db.getReference("statuses/$uid/$sid"), rec)
        } catch (e: Throwable) {
            runCatching { sdb.getReference("statusData/$uid/$sid").removeValue() }
            runCatching { db.getReference("statusData/$uid/$sid").removeValue() }
            throw e
        } finally {
            tmp?.delete(); tmp2?.delete()
        }
    }

    private suspend fun copyToCache(uri: Uri, sid: String): File = withContext(Dispatchers.IO) {
        val f = File(File(ctx.cacheDir, "status_up").apply { mkdirs() }, sid)
        ctx.contentResolver.openInputStream(uri)?.use { i -> f.outputStream().use { o -> i.copyTo(o) } }
            ?: throw StatusError("تعذر قراءة الملف. اختاره مرة ثانية من الملفات أو الاستوديو")
        f
    }

    private suspend fun putChunks(uid: String, sid: String, f: File, mime: String, onProgress: (Float, String) -> Unit) {
        val size = f.length()
        val raw = StatusConst.RAW
        val n = maxOf(1, ((size + raw - 1) / raw).toInt())
        fun left(i: Int) = MediaUtil.fmtSize(maxOf(0L, size - i.toLong() * raw)) + " متبقي"
        onProgress(0f, left(0))
        for (i in 0 until n) {
            val t0 = System.currentTimeMillis()
            var d = chunkB64(f, i)
            if (i == 0) d = "data:$mime;base64,$d"
            fbSet(sdb.getReference("statusData/$uid/$sid/c$i"), d)
            onProgress((i + 1f) / n, left(i + 1))
            val el = System.currentTimeMillis() - t0
            if (i < n - 1 && el < 1000) delay(1000 - el)
        }
        fbSet(sdb.getReference("statusData/$uid/$sid/n"), n)
    }

    private suspend fun chunkB64(f: File, i: Int): String = withContext(Dispatchers.IO) {
        RandomAccessFile(f, "r").use { raf ->
            val off = i.toLong() * StatusConst.RAW
            val len = minOf(StatusConst.RAW.toLong(), f.length() - off).toInt().coerceAtLeast(0)
            val buf = ByteArray(len)
            raf.seek(off); raf.readFully(buf)
            Base64.encodeToString(buf, Base64.NO_WRAP)
        }
    }

    /** المدة بالثواني + لقطة مصغّرة 96px (JPEG 60) كـ data URL. */
    private suspend fun videoInfo(f: File): Pair<String?, Double> = withContext(Dispatchers.IO) {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(f.absolutePath)
            val dur = (r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L) / 1000.0
            val fr = r.getFrameAtTime(400_000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            val thumb = fr?.let { b ->
                val k = minOf(1f, 96f / maxOf(b.width, b.height))
                val s = if (k < 1f) Bitmap.createScaledBitmap(b, maxOf(1, (b.width * k).toInt()), maxOf(1, (b.height * k).toInt()), true) else b
                val bos = ByteArrayOutputStream()
                s.compress(Bitmap.CompressFormat.JPEG, 60, bos)
                "data:image/jpeg;base64," + Base64.encodeToString(bos.toByteArray(), Base64.NO_WRAP)
            }
            thumb to dur
        } catch (_: Throwable) {
            null to 0.0
        } finally {
            runCatching { r.release() }
        }
    }

    // ---------------- تحميل الميديا ----------------

    private val locks = ConcurrentHashMap<String, Mutex>()

    /** ملف الحالة: من الكاش، وإلا من الشبكة (ويُخزَّن بالكاش). null = ما انحمّل/انحذف. */
    suspend fun media(item: StatusItem): File? {
        val dst = cache.file(item.owner, item.sid)
        if (dst.exists() && dst.length() > 0) return dst
        return locks.getOrPut(item.owner + item.sid) { Mutex() }.withLock {
            if (dst.exists() && dst.length() > 0) return@withLock dst
            val tmp = File(dst.path + ".part")
            try {
                val bytesOk = if (item.src == "dbc") fetchVideo(item.owner, item.sid, tmp) else fetchImage(item.owner, item.sid, tmp)
                if (!bytesOk) { tmp.delete(); return@withLock null }
                dst.delete()
                if (!tmp.renameTo(dst)) { tmp.copyTo(dst, overwrite = true); tmp.delete() }
                withContext(Dispatchers.IO) { cache.prune() }
                dst
            } catch (e: CancellationException) {
                tmp.delete(); throw e
            } catch (_: Throwable) {
                tmp.delete(); null
            }
        }
    }

    private suspend fun numAt(base: FirebaseDatabase, o: String, sid: String): Int =
        (base.getReference("statusData/$o/$sid/n").get().await().value as? Number)?.toInt() ?: 0

    /** فيديو مقطّع: 8 مسارات متوازية، كل قطعة تعاد 5 مرات. القطعة الأولى عليها بادئة data:...;base64, */
    private suspend fun fetchVideo(o: String, sid: String, out: File): Boolean = withContext(Dispatchers.IO) {
        var base: FirebaseDatabase = sdb
        var n = runCatching { numAt(base, o, sid) }.getOrDefault(0)
        if (n == 0) { base = db; n = numAt(base, o, sid) }
        if (n == 0) return@withContext false
        val parts = arrayOfNulls<ByteArray>(n)
        val next = AtomicInteger(0)
        val b = base
        coroutineScope {
            repeat(minOf(8, n)) {
                launch {
                    while (true) {
                        val i = next.getAndIncrement()
                        if (i >= n) break
                        var c: String? = null
                        var t = 0
                        while (true) {
                            try {
                                c = b.getReference("statusData/$o/$sid/c$i").get().await().getValue(String::class.java)
                                break
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Throwable) {
                                if (t >= 4) throw e
                                delay(1000L * (t + 1)); t++
                            }
                        }
                        var s = c ?: throw FileGone()
                        if (i == 0) DATA_URL.find(s)?.let { s = s.substring(it.value.length) }
                        parts[i] = Base64.decode(s, Base64.DEFAULT)
                    }
                }
            }
        }
        out.outputStream().use { os -> parts.forEach { os.write(it ?: throw FileGone()) } }
        true
    }

    /** صورة: data URL واحدة، أو (قديم) كائن {n, c0..}. */
    private suspend fun fetchImage(o: String, sid: String, out: File): Boolean = withContext(Dispatchers.IO) {
        suspend fun read(base: FirebaseDatabase): String? {
            val s = base.getReference("statusData/$o/$sid").get().await()
            if (!s.exists()) return null
            (s.value as? String)?.let { return it }
            val n = (s.child("n").value as? Number)?.toInt() ?: 0
            return (0 until n).joinToString("") { s.child("c$it").getValue(String::class.java).orEmpty() }
        }
        var d = runCatching { read(sdb) }.getOrNull()
        if (d.isNullOrEmpty()) d = read(db)
        val b64 = d?.substringAfter("base64,", "").orEmpty()
        if (b64.isEmpty()) return@withContext false
        out.writeBytes(Base64.decode(b64, Base64.DEFAULT))
        true
    }

    /** طبقة النص/الملصقات (PNG) فوق الفيديو، اختيارية. */
    suspend fun overlay(item: StatusItem): File? = withContext(Dispatchers.IO) {
        val dst = cache.overlayFile(item.owner, item.sid)
        if (dst.exists() && dst.length() > 0) return@withContext dst
        var d = runCatching { sdb.getReference("statusData/${item.owner}/${item.sid}/ov").get().await().getValue(String::class.java) }.getOrNull()
        if (d.isNullOrEmpty()) d = runCatching { db.getReference("statusData/${item.owner}/${item.sid}/ov").get().await().getValue(String::class.java) }.getOrNull()
        if (d == null || !d.startsWith("data:image/png;base64,")) return@withContext null
        dst.writeBytes(Base64.decode(d.substringAfter("base64,"), Base64.DEFAULT))
        dst
    }

    companion object {
        private const val BIG = "الحد الأقصى للملف 30 ميغابايت"
        private val DATA_URL = Regex("^data:([^;,]+)[^,]*;base64,")

        /** نفس errTxt بالنسخة القديمة */
        fun errText(e: Throwable): String {
            val s = e.message ?: e.toString()
            return when {
                e is StatusError -> s
                Regex("permission[_ -]?denied", RegexOption.IGNORE_CASE).containsMatchIn(s) -> "صلاحيات Firebase (Rules) تمنع النشر - PERMISSION_DENIED"
                Regex("timeout", RegexOption.IGNORE_CASE).containsMatchIn(s) -> "الاتصال ضعيف أو السيرفر مشغول، حاول مرة ثانية"
                else -> s
            }
        }
    }
}
