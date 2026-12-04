package com.willdeep.android.mobile

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import javax.net.SocketFactory
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.Base64
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLSocket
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
    private const val FINGERPRINT_BYTES = 32
    private const val HANDSHAKE_TIMEOUT_MILLIS = 5_000

    internal class FingerprintMismatchException : CertificateException("LAN certificate fingerprint mismatch")

    /**
     * The short QR authenticates the peer during TLS itself. No HTTP request or pairing secret is
     * sent on this socket. Afterward the normal HTTPS client still checks the IP SAN.
     */
    internal suspend fun fetchPinnedDer(baseUrl: String, fingerprintBase64: String): String =
        withContext(Dispatchers.IO) {
            val url = GatewayTransportPolicy.requireSecureBaseUrl(baseUrl)
            require(url.isHttps && CompactLanPairing.isPrivateIPv4(url.host))
            fetchPinnedDer(url.host, url.port, fingerprintBase64, SocketFactory.getDefault(), HANDSHAKE_TIMEOUT_MILLIS)
        }

    internal suspend fun fetchPinnedDer(tunnel: PublicRelayTunnel, fingerprintBase64: String): String =
        withContext(Dispatchers.IO) {
            fetchPinnedDer(PUBLIC_TUNNEL_HOST, tunnel.port, fingerprintBase64, tunnel.socketFactory, PUBLIC_TLS_TIMEOUT_MILLIS)
        }

    private fun fetchPinnedDer(
        host: String,
        port: Int,
        fingerprintBase64: String,
        socketFactory: SocketFactory,
        timeoutMillis: Int,
    ): String {
        val context = sslContext(trustManagerForFingerprint(fingerprintBase64))
        return socketFactory.createSocket().use { tcp ->
            tcp.connect(InetSocketAddress(host, port), timeoutMillis)
            (context.socketFactory.createSocket(tcp, host, port, true) as SSLSocket).use { socket ->
                socket.soTimeout = timeoutMillis
                try {
                    socket.startHandshake()
                } catch (error: SSLHandshakeException) {
                    val mismatch = generateSequence<Throwable>(error) { it.cause }
                        .filterIsInstance<FingerprintMismatchException>().firstOrNull()
                    throw mismatch ?: error
                }
                Base64.getEncoder().encodeToString(socket.session.peerCertificates.first().encoded)
            }
        }
    }

    internal fun trustManagerForFingerprint(fingerprintBase64: String): X509TrustManager {
        val expected = Base64.getDecoder().decode(fingerprintBase64)
        require(expected.size == FINGERPRINT_BYTES)
        return object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) {
                throw CertificateException("Client authentication is unsupported")
            }

            override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
                val leaf = chain.firstOrNull() ?: throw CertificateException("Missing LAN certificate")
                if (!MessageDigest.isEqual(MessageDigest.getInstance("SHA-256").digest(leaf.encoded), expected)) {
                    throw FingerprintMismatchException()
                }
                leaf.checkValidity()
            }

            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }
    }

    class InvalidCertificateException(cause: Throwable? = null) : IllegalArgumentException(
        "Invalid LAN certificate",
        cause,
    )

    fun sslContextForDer(derBase64: String): SSLContext = sslContext(trustManagerForDer(derBase64))

    internal fun sslContext(trustManager: X509TrustManager): SSLContext = SSLContext.getInstance("TLS").apply {
        init(null, arrayOf<TrustManager>(trustManager), SecureRandom())
    }

    internal fun trustManagerForExactDer(derBase64: String): X509TrustManager = trustManagerForFingerprint(
        Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-256").digest(decodeDer(derBase64))),
    )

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