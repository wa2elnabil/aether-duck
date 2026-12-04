package com.aetherproxy.app.parser

import com.aetherproxy.app.data.model.ProxyProfile
import com.aetherproxy.app.util.Base64Codec

class SubscriptionParser(
    private val linkParser: ShareLinkParser = ShareLinkParser()
) {
    data class Result(
        val profiles: List<ProxyProfile>,
        val skippedLines: Int,
        val wasBase64: Boolean
    )

    /**
     * Accepts a raw (plain-text) or Base64-encoded newline-separated share-link
     * list. Empty lines, comments and unsupported schemes are skipped.
     */
    fun parse(
        content: String,
        subscriptionId: String,
        now: Long = System.currentTimeMillis()
    ): Result {
        val cleaned = content.removePrefix("\uFEFF").trim()
        require(cleaned.isNotEmpty()) { "Subscription is empty" }

        val wasBase64 = !cleaned.contains("://") && Base64Codec.looksLikeBase64(cleaned)
        val text = if (wasBase64) {
            Base64Codec.decodeUtf8(cleaned) ?: throw IllegalArgumentException("Invalid Base64 subscription")
        } else {
            cleaned
        }

        val seenLinks = HashSet<String>()
        val profiles = ArrayList<ProxyProfile>()
        var skipped = 0
        text.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .forEach { line ->
                if (line.startsWith("#") || line.startsWith("//") || line.startsWith(";")) {
                    return@forEach
                }
                val profile = linkParser.parse(
                    rawLink = line,
                    subscriptionId = subscriptionId,
                    sortOrder = profiles.size,
                    now = now
                )
                if (profile == null) {
                    skipped++
                } else if (seenLinks.add(profile.rawLink)) {
                    profiles += profile.copy(sortOrder = profiles.size)
                } else {
                    skipped++
                }
            }

        return Result(profiles = profiles, skippedLines = skipped, wasBase64 = wasBase64)
    }
}
