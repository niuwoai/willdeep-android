package com.willdeep.android.mobile

import org.json.JSONObject
import java.nio.ByteBuffer
import java.time.Instant
import java.util.Base64

/** Decodes MuseTerm's QR envelopes without changing the HTTPS trust or claim protocol. */
internal object CompactLanPairing {
    const val PREFIX_V1 = "MTL1:"
    const val PREFIX_V2 = "MTL2:"
    private const val BASE45 = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ $%*+-./:"
    private const val IPV4_BYTES = 4
    private const val TOKEN_BYTES = 32
    private const val DIGEST_BYTES = 32
    private const val HEADER_BYTES = IPV4_BYTES + Short.SIZE_BYTES + Int.SIZE_BYTES + TOKEN_BYTES
    private const val V1_MAX_CERTIFICATE_BYTES = 1024

    fun decodeJson(code: String): String = when {
        code.startsWith(PREFIX_V2) -> decodeV2(code.removePrefix(PREFIX_V2))
        code.startsWith(PREFIX_V1) -> decodeV1(code.removePrefix(PREFIX_V1))
        else -> throw IllegalArgumentException("Unknown compact pairing version")
    }

    /** MTL2 replaces the DER with its SHA-256; the phone fetches the certificate and checks this digest. */
    private fun decodeV2(encoded: String): String {
        val expected = HEADER_BYTES + DIGEST_BYTES
        require(encoded.length <= (3 * expected + 1) / 2 && encoded.length % 3 != 1)
        val bytes = decodeBase45(encoded)
        require(bytes.size == expected)
        val input = ByteBuffer.wrap(bytes)
        val common = readCommon(input)
        val digest = ByteArray(DIGEST_BYTES).also { input.get(it) }
        return common.toJson().put("certificate_sha256", Base64.getEncoder().encodeToString(digest)).toString()
    }

    private fun decodeV1(encoded: String): String {
        val maxBytes = HEADER_BYTES + V1_MAX_CERTIFICATE_BYTES
        require(encoded.length <= (3 * maxBytes + 1) / 2 && encoded.length % 3 != 1)
        val bytes = decodeBase45(encoded)
        require(bytes.size in (HEADER_BYTES + 1)..maxBytes)
        val input = ByteBuffer.wrap(bytes)
        val common = readCommon(input)
        val certificate = ByteArray(input.remaining()).also { input.get(it) }
        return common.toJson().put("certificate_der", Base64.getEncoder().encodeToString(certificate)).toString()
    }

    private fun readCommon(input: ByteBuffer): CompactCommon {
        val address = List(IPV4_BYTES) { input.get().toInt() and 0xff }.joinToString(".")
        require(isPrivateIPv4(address))
        val port = input.short.toInt() and 0xffff
        require(port > 0)
        val expiry = Instant.ofEpochSecond(Integer.toUnsignedLong(input.int))
        val token = ByteArray(TOKEN_BYTES).also { input.get(it) }
        return CompactCommon(address, port, expiry, token)
    }

    fun isPrivateIPv4(host: String): Boolean {
        val parts = host.split('.')
        if (parts.size != IPV4_BYTES) return false
        val octets = parts.map { part ->
            val number = part.toIntOrNull() ?: return false
            if (number !in 0..255 || part != number.toString()) return false
            number
        }
        return octets[0] == 10 ||
            octets[0] == 172 && octets[1] in 16..31 ||
            octets[0] == 192 && octets[1] == 168
    }

    private data class CompactCommon(
        val host: String,
        val port: Int,
        val expiry: Instant,
        val token: ByteArray,
    ) {
        fun toJson(): JSONObject = JSONObject()
            .put("base_url", "https://$host:$port")
            .put("pairing_token", Base64.getUrlEncoder().withoutPadding().encodeToString(token))
            .put("protocol_version", MOBILE_GATEWAY_PROTOCOL_VERSION)
            .put("desktop_name", "MuseTerm")
            .put("expires_at", expiry.toString())
    }

    internal fun decodeBase45(encoded: String): ByteArray {
        require(encoded.length % 3 != 1)
        val radix = BASE45.length
        val bytes = ByteArray(encoded.length * 2 / 3)
        var out = 0
        for (offset in encoded.indices step 3) {
            val hasPair = offset + 2 < encoded.length
            val first = BASE45.indexOf(encoded[offset])
            val second = BASE45.indexOf(encoded[offset + 1])
            val third = if (hasPair) BASE45.indexOf(encoded[offset + 2]) else 0
            require(first >= 0 && second >= 0 && third >= 0)
            val value = first + second * radix + third * radix * radix
            require(value <= if (hasPair) 0xffff else 0xff)
            if (hasPair) bytes[out++] = (value ushr 8).toByte()
            bytes[out++] = value.toByte()
        }
        return bytes
    }
}
