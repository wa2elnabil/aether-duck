package com.aetherproxy.app.data.net

import com.aetherproxy.app.parser.SubscriptionUserInfo
import java.io.IOException
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import okhttp3.Request

data class FetchedSubscription(
    val content: String,
    val userInfo: SubscriptionUserInfo?,
    val updateIntervalHours: Int,
    val finalUrl: String
)

class SubscriptionFetcher(
    private val client: OkHttpClient = defaultClient()
) {
    suspend fun fetch(url: String, extraHeaders: Map<String, String> = emptyMap()): FetchedSubscription {
        val normalized = normalizeUrl(url)
        val builder = Request.Builder()
            .url(normalized)
            .header("User-Agent", "AetherProxy/1.0 (Android)")
            .header("Accept", "*/*")
        extraHeaders.forEach { (name, value) -> builder.header(name, value) }
        val request = builder.build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("Subscription server returned HTTP ${response.code}")
            }
            val body = response.body ?: throw IOException("Empty response body")
            if (body.contentLength() > MAX_BODY_BYTES) {
                throw IOException("Subscription is larger than 5 MiB")
            }
            // contentLength may be unknown (chunked transfer) or dishonest. Enforce
            // the limit while reading so a remote server cannot force an unbounded
            // allocation through body.string().
            val content = body.byteStream().use { input ->
                val output = ByteArrayOutputStream(minOf(MAX_BODY_BYTES, 16 * 1024))
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                var total = 0
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    if (total > MAX_BODY_BYTES) {
                        throw IOException("Subscription is larger than 5 MiB")
                    }
                    output.write(buffer, 0, count)
                }
                output.toByteArray().toString(Charsets.UTF_8)
            }
            if (content.isBlank()) throw IOException("Subscription response is empty")

            val userInfo = SubscriptionUserInfo.parse(
                response.header("Subscription-Userinfo")
                    ?: response.header("X-Subscription-Userinfo")
            )
            val interval = response.header("X-Profile-Update-Interval")
                ?: response.header("Profile-Update-Interval")
            return FetchedSubscription(
                content = content,
                userInfo = userInfo,
                updateIntervalHours = interval?.trim()?.toIntOrNull()?.coerceIn(0, 24 * 30) ?: 0,
                finalUrl = response.request.url.toString()
            )
        }
    }

    private fun normalizeUrl(url: String): String {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) throw IllegalArgumentException("Subscription URL is empty")
        val withScheme = if ("://" in trimmed) trimmed else "https://$trimmed"
        if (!withScheme.startsWith("http://", ignoreCase = true) &&
            !withScheme.startsWith("https://", ignoreCase = true)
        ) {
            throw IllegalArgumentException("Only http:// and https:// subscription URLs are supported")
        }
        return withScheme
    }

    companion object {
        private const val MAX_BODY_BYTES = 5 * 1024 * 1024

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .build()
    }
}
