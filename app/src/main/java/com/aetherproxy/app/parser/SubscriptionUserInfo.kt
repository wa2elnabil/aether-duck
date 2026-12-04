package com.aetherproxy.app.parser

data class SubscriptionUserInfo(
    val uploadBytes: Long = 0L,
    val downloadBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val expireAtEpochSeconds: Long = 0L
) {
    val usedBytes: Long get() = uploadBytes + downloadBytes

    companion object {
        /**
         * Parses the de-facto standard `Subscription-Userinfo` header:
         * `upload=1; download=2; total=3; expire=1700000000`.
         */
        fun parse(header: String?): SubscriptionUserInfo? {
            if (header.isNullOrBlank()) return null
            val values = HashMap<String, Long>()
            header.split(';').forEach { part ->
                val idx = part.indexOf('=')
                if (idx <= 0) return@forEach
                val key = part.substring(0, idx).trim().lowercase()
                val value = part.substring(idx + 1).trim().toLongOrNull() ?: return@forEach
                values[key] = value
            }
            if (values.isEmpty()) return null
            return SubscriptionUserInfo(
                uploadBytes = values["upload"] ?: 0L,
                downloadBytes = values["download"] ?: 0L,
                totalBytes = values["total"] ?: 0L,
                expireAtEpochSeconds = values["expire"] ?: 0L
            )
        }
    }
}
