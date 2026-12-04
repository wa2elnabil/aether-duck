package com.aetherproxy.app.core

import java.net.InetSocketAddress
import java.net.Socket
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.X509Certificate
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

/**
 * Reads the certificate a server presents. The handshake accepts any certificate on
 * purpose (we only read it, no data is sent), so confirm a fingerprint over a network
 * you trust before pinning it.
 */
object CertFingerprint {
    private val IPV4 = Regex("""^\d{1,3}(\.\d{1,3}){3}$""")

    data class TlsInfo(
        val protocol: String,
        val cipher: String,
        val subject: String,
        val notAfterMillis: Long,
        val sha256: String,
        val millis: Long
    )

    fun fetch(host: String, port: Int, sni: String?): String = probe(host, port, sni).sha256

    fun probe(host: String, port: Int, sni: String?): TlsInfo {
        val started = System.currentTimeMillis()
        val readOnly = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) = Unit
            override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) = Unit
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }
        val context = SSLContext.getInstance("TLS").apply {
            init(null, arrayOf<TrustManager>(readOnly), SecureRandom())
        }
        val name = sni?.takeIf { it.isNotBlank() } ?: host
        val raw = Socket()
        try {
            raw.connect(InetSocketAddress(host, port), 8_000)
            raw.soTimeout = 8_000
            val socket = context.socketFactory.createSocket(raw, name, port, true) as SSLSocket
            if (!IPV4.matches(name) && ':' !in name) {
                val params = socket.sslParameters
                params.serverNames = listOf(SNIHostName(name))
                socket.sslParameters = params
            }
            socket.startHandshake()
            val cert = socket.session.peerCertificates.first() as X509Certificate
            return TlsInfo(
                protocol = socket.session.protocol,
                cipher = socket.session.cipherSuite,
                subject = cert.subjectX500Principal.name,
                notAfterMillis = cert.notAfter.time,
                sha256 = MessageDigest.getInstance("SHA-256").digest(cert.encoded)
                    .joinToString("") { "%02x".format(it) },
                millis = System.currentTimeMillis() - started
            )
        } finally {
            runCatching { raw.close() }
        }
    }
}
