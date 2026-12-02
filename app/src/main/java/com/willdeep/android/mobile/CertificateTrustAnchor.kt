package com.willdeep.android.mobile

import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.Base64
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/**
 * A single scanned DER-encoded self-signed certificate is the only trust anchor for a
 * LAN gateway pairing. Server connection still performs hostname verification against the
 * base_url host; this only replaces the CA trust store so a self-signed certificate (whose
 * hostname and IP SAN match the scanned base_url) is accepted without trusting every other
 * self-signed certificate or the system root store.
 */
object CertificateTrustAnchor {
    private const val ALIAS = "lan-trust-anchor"

    class InvalidCertificateException(cause: Throwable? = null) : IllegalArgumentException(
        "Invalid LAN certificate",
        cause,
    )

    fun sslContextForDer(derBase64: String): SSLContext {
        val trustManager = trustManagerForDer(derBase64)
        return SSLContext.getInstance("TLS").apply {
            init(null, arrayOf<TrustManager>(trustManager), SecureRandom())
        }
    }

    /** Parse a base64 DER certificate and wrap it in a trust store containing exactly that cert. */
    fun trustManagerForDer(derBase64: String): X509TrustManager {
        val der = decodeDer(derBase64)
        val keyStore = KeyStore.getInstance(KeyStore.getDefaultType()).apply {
            load(null, null)
            setCertificateEntry(ALIAS, parseDer(der))
        }
        val factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        factory.init(keyStore)
        return factory.trustManagers
            .filterIsInstance<X509TrustManager>()
            .singleOrNull()
            ?: throw InvalidCertificateException()
    }

    /**
     * A stable identity for a LAN host pinned to its certificate. Re-pairing to the same
     * self-signed host (even with a new base_url) keeps the same credential id; a revoked or
     * replaced certificate maps to a new id so removing one pairing never removes another host.
     */
    fun identityForDer(derBase64: String): String {
        val der = decodeDer(derBase64)
        // Validate it is a real X.509 certificate, not just decodable bytes.
        parseDer(der)
        val digest = MessageDigest.getInstance("SHA-256").digest(der)
        return digest.take(16).joinToString(separator = "") { byte -> "%02x".format(byte) }
    }

    private fun decodeDer(derBase64: String): ByteArray {
        return runCatching { Base64.getDecoder().decode(derBase64.trim()) }
            .getOrElse { throw InvalidCertificateException(it) }
    }

    private fun parseDer(der: ByteArray): X509Certificate {
        val factory = CertificateFactory.getInstance("X.509")
        return factory.generateCertificate(der.inputStream()) as? X509Certificate
            ?: throw InvalidCertificateException()
    }
}