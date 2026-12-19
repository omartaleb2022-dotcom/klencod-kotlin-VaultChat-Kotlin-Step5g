package com.vaultchat.app

/** إعدادات ثابتة للغلاف. التطبيق نفسه (index.html والألعاب) يُخدم من assets عبر هذا النطاق. */
object Config {
    val HOST: String = BuildConfig.ASSET_HOST
    val ORIGIN: String = "https://$HOST"
    val START_URL: String = "$ORIGIN/assets/index.html"

    const val CH_MESSAGES = "messages"
    const val CH_CALLS = "calls"
    const val EXTRA_TAG = "vc_tag"
    const val EXTRA_PEER = "vc_peer"
    const val EXTRA_CALL_ID = "vc_call_id"
}
