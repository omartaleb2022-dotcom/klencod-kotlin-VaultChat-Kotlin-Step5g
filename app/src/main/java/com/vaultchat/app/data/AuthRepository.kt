package com.vaultchat.app.data

import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.MutableData
import com.google.firebase.database.Transaction
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.tasks.await
import kotlin.coroutines.resume
import kotlin.random.Random

/** خطأ يحمل رسالة جاهزة للعرض للمستخدم. */
class UserFacingError(message: String) : Exception(message)

object Msg {
    const val FILL = "اكتب بريدك وكلمة مرور من 6 أحرف على الأقل"
    const val NAME = "اكتب اسمك"
    const val MAIL = "البريد غير صالح"
    const val DISP = "البريد المؤقت غير مسموح"
    const val FAKE = "هذا البريد غير حقيقي، استخدم بريداً صالحاً"
    const val USED = "هذا البريد مستخدم من قبل"
    const val BAD = "البريد أو كلمة المرور غير صحيحة"
    const val WEAK = "كلمة المرور ضعيفة"
    const val REG_LOCKED = "التسجيل الجديد مغلق حالياً"
    const val V_SENT = "تم إرسال رابط التأكيد"
    const val V_MANY = "طلبات كثيرة، حاول بعد دقائق"
    const val V_FAIL = "تعذّر إرسال الرابط"
    const val V_REDO = "ما اكتمل التسجيل، سجّل من جديد"
    const val RS_NEED = "اكتب بريدك أولاً"
    const val RS_SUP = "هذا الحساب لا يمكنه استخدام رابط الاستعادة"
    const val RS_SENT = "تم إرسال رابط الاستعادة لبريدك (شوف الرسائل غير المرغوبة كمان)"
    const val RS_MANY = "محاولات كثيرة، حاول لاحقاً"
    const val RS_FAIL = "تعذّر إرسال الرابط، حاول مرة ثانية"
    const val BANNED = "تم حظر هذا الحساب"
    const val NET = "لا يوجد اتصال بالإنترنت"
}

class AuthRepository {
    private val auth get() = NativeFirebase.auth
    private val db get() = NativeFirebase.db

    val current: FirebaseUser? get() = auth.currentUser

    private fun isSuper(v: String): Boolean {
        val t = v.trim()
        return t.removePrefix("@").equals(Const.MODU, true) || t.equals(Const.MOD_EMAIL, true)
    }

    private fun map(e: Throwable): String = when (e) {
        is UserFacingError -> e.message ?: Msg.BAD
        is FirebaseAuthUserCollisionException -> Msg.USED
        is FirebaseAuthWeakPasswordException -> Msg.WEAK
        is FirebaseAuthInvalidCredentialsException ->
            if (e.errorCode == "ERROR_INVALID_EMAIL") Msg.MAIL else Msg.BAD
        is FirebaseAuthInvalidUserException -> Msg.BAD
        is FirebaseNetworkException -> Msg.NET
        is FirebaseAuthException -> if (e.errorCode == "ERROR_TOO_MANY_REQUESTS") Msg.V_MANY else (e.message ?: Msg.BAD)
        else -> e.message ?: Msg.BAD
    }

    suspend fun signIn(raw: String, pass: String) {
        val r = raw.trim()
        val email = if (isSuper(r)) Const.MOD_EMAIL else r
        if (email.isEmpty() || pass.length < 6) throw UserFacingError(Msg.FILL)
        try { auth.signInWithEmailAndPassword(email, pass).await() }
        catch (e: Throwable) { throw UserFacingError(map(e)) }
    }

    /**
     * تسجيل جديد: ينشئ الحساب ويرسل رابط تأكيد؛ ما نكتب ملف المستخدم قبل التأكيد.
     * يرجع المستخدم المعلّق (للشاشة التي تنتظر التأكيد).
     */
    suspend fun signUp(raw: String, pass: String, name: String): FirebaseUser {
        val email = raw.trim()
        if (isSuper(email)) throw UserFacingError(Msg.MAIL)
        if (email.isEmpty() || pass.length < 6) throw UserFacingError(Msg.FILL)
        if (name.isBlank()) throw UserFacingError(Msg.NAME)
        if (!EmailCheck.SIMPLE.matches(email)) throw UserFacingError(Msg.MAIL)
        when (EmailCheck.verdict(email)) {
            EmailCheck.Verdict.BAD -> throw UserFacingError(Msg.FAKE)
            EmailCheck.Verdict.DISPOSABLE -> throw UserFacingError(Msg.DISP)
            EmailCheck.Verdict.OK -> {}
        }
        val user = try { auth.createUserWithEmailAndPassword(email, pass).await().user!! }
        catch (e: Throwable) { throw UserFacingError(map(e)) }
        // قفل التسجيل من لوحة التحكم
        try {
            val rl = db.getReference("config/regLock").get().await()
            if (rl.child("on").getValue(Boolean::class.java) == true) {
                runCatching { user.delete().await() }
                throw UserFacingError(rl.child("text").getValue(String::class.java) ?: Msg.REG_LOCKED)
            }
        } catch (e: UserFacingError) { throw e } catch (_: Throwable) { /* نكمل */ }
        sendVerification(user)
        return user
    }

    suspend fun sendVerification(user: FirebaseUser) {
        try { auth.setLanguageCode("ar"); user.sendEmailVerification().await() }
        catch (e: FirebaseAuthException) {
            throw UserFacingError(if (e.errorCode == "ERROR_TOO_MANY_REQUESTS") Msg.V_MANY else Msg.V_FAIL)
        } catch (e: Throwable) { throw UserFacingError(Msg.V_FAIL) }
    }

    /** يتحقق إن كان البريد تأكّد؛ لو تأكد يكتب users/{uid} ويرجع true. */
    suspend fun checkVerified(user: FirebaseUser, pendingName: String): Boolean {
        user.reload().await()
        if (!user.isEmailVerified) return false
        user.getIdToken(true).await()
        val ref = db.getReference("users/${user.uid}")
        if (!ref.get().await().exists()) {
            val code = claimCode(user.uid)
            val email = user.email.orEmpty()
            ref.setValue(
                mapOf(
                    "name" to pendingName.ifBlank { email.substringBefore('@') },
                    "email" to email, "code" to code, "photo" to "", "bio" to "",
                )
            ).await()
        }
        return true
    }

    suspend fun cancelPending(user: FirebaseUser) {
        try { user.delete().await() } catch (_: Throwable) { auth.signOut() }
    }

    suspend fun resetPassword(raw: String) {
        val r = raw.trim()
        if (r.isEmpty()) throw UserFacingError(Msg.RS_NEED)
        if (r.removePrefix("@").equals(Const.MODU, true)) throw UserFacingError(Msg.RS_SUP)
        if (!EmailCheck.SIMPLE.matches(r)) throw UserFacingError(Msg.MAIL)
        try { auth.setLanguageCode("ar"); auth.sendPasswordResetEmail(r).await() }
        catch (e: FirebaseAuthInvalidCredentialsException) { throw UserFacingError(Msg.MAIL) }
        catch (e: FirebaseAuthException) {
            throw UserFacingError(if (e.errorCode == "ERROR_TOO_MANY_REQUESTS") Msg.RS_MANY else Msg.RS_FAIL)
        } catch (e: Throwable) { throw UserFacingError(Msg.RS_FAIL) }
    }

    fun signOut() = auth.signOut()

    /** يحجز رمز مستخدم من 8 أرقام بشكل ذرّي (codes/{code} = uid). */
    private suspend fun claimCode(uid: String): String {
        while (true) {
            val code = (10_000_000 + Random.nextInt(90_000_000)).toString()
            if (tryClaim(code, uid)) return code
        }
    }

    private suspend fun tryClaim(code: String, uid: String): Boolean =
        suspendCancellableCoroutine { cont ->
            db.getReference("codes/$code").runTransaction(object : Transaction.Handler {
                override fun doTransaction(d: MutableData): Transaction.Result {
                    if (d.value != null) return Transaction.abort()
                    d.value = uid
                    return Transaction.success(d)
                }
                override fun onComplete(err: DatabaseError?, committed: Boolean, snap: DataSnapshot?) {
                    if (cont.isActive) cont.resume(err == null && committed)
                }
            })
        }

    /** حساب المشرف يجهّز نفسه أول ما يسجل دخول (مثل ensureMod). */
    suspend fun ensureMod() {
        try {
            val c = db.getReference("codes/${Const.MOD}")
            if (c.get().await().getValue(String::class.java) != Const.MOD_UID) c.setValue(Const.MOD_UID).await()
            val u = db.getReference("users/${Const.MOD_UID}")
            if (!u.get().await().exists()) {
                u.setValue(mapOf("name" to "Fayssal", "email" to Const.MOD_EMAIL, "code" to Const.MOD, "photo" to "", "bio" to "")).await()
            }
        } catch (_: Throwable) {}
    }
}
