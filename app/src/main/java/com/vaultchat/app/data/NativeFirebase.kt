package com.vaultchat.app.data

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.FirebaseDatabase

/**
 * تهيئة مشاريع Firebase برمجياً (بدون google-services.json) بنفس إعدادات التطبيق الأصلي.
 * المشروع الرئيسي (قاعدة المستخدمين of-chat-4c6c8) = الافتراضي.
 * مشروع "attak" (attak-687bf) = قاعدة احتياط لقطع الملفات فقط (chatFiles/) — للقراءة من رسائل fb=1.
 * مشروع الحالات (vault-chat-7ala-w) = قاعدة ميديا الحالات فقط (statusData/)، بدون تسجيل دخول وبدون تخزين محلي (مثل `sdb` بالنسخة القديمة).
 * قاعدة الألعاب (vault-chat-1bbe1) تُضاف بخطوتها لاحقاً.
 */
object NativeFirebase {
    private const val DB_URL = "https://of-chat-4c6c8-default-rtdb.firebaseio.com"
    private const val ATTAK = "attak"
    private const val STATUS = "status"

    fun init(ctx: Context) {
        if (FirebaseApp.getApps(ctx).isEmpty()) {
            val opts = FirebaseOptions.Builder()
                .setApiKey("AIzaSyDs1lw_HGzkQWN4HqQseDZGfsE4ceSGZoo")
                .setApplicationId("1:971919016633:android:424d1a04424e23eb1e1168")
                .setProjectId("of-chat-4c6c8")
                .setDatabaseUrl(DB_URL)
                .setStorageBucket("of-chat-4c6c8.firebasestorage.app")
                .setGcmSenderId("971919016633")
                .build()
            FirebaseApp.initializeApp(ctx, opts)
            runCatching { FirebaseDatabase.getInstance().setPersistenceEnabled(true) }
        }
        if (FirebaseApp.getApps(ctx).none { it.name == ATTAK }) {
            runCatching {
                val o = FirebaseOptions.Builder()
                    .setApiKey("AIzaSyBE-WvzGF_tB7HToXSPHZvFezII7Ir03Oo")
                    .setApplicationId("1:776676107054:android:4411f96fc3223f3a7650bf")
                    .setProjectId("attak-687bf")
                    .setDatabaseUrl("https://attak-687bf-default-rtdb.firebaseio.com")
                    .setGcmSenderId("776676107054")
                    .build()
                FirebaseApp.initializeApp(ctx, o, ATTAK)
            }
        }
        if (FirebaseApp.getApps(ctx).none { it.name == STATUS }) {
            runCatching {
                val o = FirebaseOptions.Builder()
                    .setApiKey("AIzaSyDT7q-dkNaM6D6LpLRa4keOhnbvOsSmtPo")
                    .setApplicationId("1:210657481572:android:444a8a1af1fdd787a9a071")
                    .setProjectId("vault-chat-7ala-w")
                    .setDatabaseUrl("https://vault-chat-7ala-w-default-rtdb.firebaseio.com")
                    .setStorageBucket("vault-chat-7ala-w.firebasestorage.app")
                    .setGcmSenderId("210657481572")
                    .build()
                FirebaseApp.initializeApp(ctx, o, STATUS)
            }
        }
    }

    val auth: FirebaseAuth get() = FirebaseAuth.getInstance()
    val db: FirebaseDatabase get() = FirebaseDatabase.getInstance()

    /** قاعدة الاحتياط attak-687bf (بدون تسجيل دخول، بدون تخزين محلي). */
    val attakDb: FirebaseDatabase get() = FirebaseDatabase.getInstance(FirebaseApp.getInstance(ATTAK))

    /** قاعدة الحالات vault-chat-7ala-w: ميديا الحالات فقط (statusData/). بدون تسجيل دخول وبدون تخزين محلي. */
    val statusDb: FirebaseDatabase get() = FirebaseDatabase.getInstance(FirebaseApp.getInstance(STATUS))
}
