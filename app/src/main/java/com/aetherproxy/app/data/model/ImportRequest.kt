package com.aetherproxy.app.data.model

import android.net.Uri

sealed interface ImportRequest {
    data class ShareLink(val link: String) : ImportRequest
    data class SubscriptionUrl(val url: String, val name: String) : ImportRequest
}

object ImportRequests {
    private val shareSchemes = setOf("vless", "trojan", "ss", "hysteria2", "hy2")

    /** Clipboard text: only a single proxy share link counts. */
    fun fromText(text: String?): ImportRequest.ShareLink? {
        val value = text?.trim() ?: return null
        if (value.length > 4000 || value.any { it == '\n' || it == ' ' }) return null
        val scheme = value.substringBefore("://", "").lowercase()
        return if (scheme in shareSchemes && value.length > scheme.length + 5) {
            ImportRequest.ShareLink(value)
        } else {
            null
        }
    }

    /** Links opened from outside the app (browser, chat, QR scanner). */
    fun fromUri(uri: Uri): ImportRequest? {
        val scheme = uri.scheme?.lowercase() ?: return null
        if (scheme in shareSchemes) return ImportRequest.ShareLink(uri.toString())
        val url: String? = when (scheme) {
            "aether", "v2rayng", "clash", "clashmeta", "sing-box" -> uri.getQueryParameter("url")
            "hiddify" -> uri.toString().substringAfter("hiddify://import/", "")
                .substringBefore('#')
                .ifBlank { uri.getQueryParameter("url").orEmpty() }
            else -> null
        }
        val clean = url?.trim().orEmpty()
        if (!clean.startsWith("http://", true) && !clean.startsWith("https://", true)) return null
        val name = uri.getQueryParameter("name") ?: uri.fragment.orEmpty()
        return ImportRequest.SubscriptionUrl(clean, name)
    }
}
