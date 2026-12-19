package com.vaultchat.app.data

/** ثوابت التطبيق (نفس قيم index.html). */
object Const {
    const val MOD_EMAIL = "supfayssal@gmail.com"
    const val MOD_UID = "FiBqNxrJsCURFXoSkQT3KWMcH6l2"
    const val MOD = "16876435"
    const val MODU = "SupFayssal"
    const val DEV = "49834121"
    const val DEVU = "Dev_Omar"
}

/** اسم المستخدم الخاص للمالك/المشرف، أو "" لباقي الناس */
fun unameOf(code: String): String = when (code) { Const.DEV -> Const.DEVU; Const.MOD -> Const.MODU; else -> "" }

/** معرّف المحادثة بين شخصين: الاثنين مرتبين أبجدياً ويُدمجان بـ _ */
fun chatId(a: String, b: String): String = listOf(a, b).sorted().joinToString("_")
