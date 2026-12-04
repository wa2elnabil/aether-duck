package com.aetherproxy.app.data.model

import kotlinx.serialization.Serializable

@Serializable
data class Subscription(
    val id: String,
    val remark: String,
    val url: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val isManual: Boolean = false,
    val uploadBytes: Long = 0L,
    val downloadBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val expireAtEpochSeconds: Long = 0L,
    val updateIntervalHours: Int = 0,
    val lastError: String? = null,
    /** True once the provider has sent a Subscription-Userinfo header. */
    val hasUserInfo: Boolean = false,
    /** Extra request headers, one `Name: Value` per line (or a JSON object). */
    val customHeaders: String = ""
) {
    val usedBytes: Long get() = uploadBytes + downloadBytes

    val hasQuota: Boolean get() = totalBytes > 0L

    val isExpired: Boolean
        get() = expireAtEpochSeconds > 0L &&
            System.currentTimeMillis() / 1000L >= expireAtEpochSeconds
}
