package com.willdeep.android.mobile

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.nio.ByteBuffer
import java.time.Instant
import java.util.Base64

internal const val PUBLIC_RELAY_PREFIX = "mtr-"
private const val ROOM_BYTES = 16
private const val TOKEN_BYTES = 32
private const val DIGEST_BYTES = 32
private const val PAYLOAD_BYTES = ROOM_BYTES + 2 * TOKEN_BYTES + DIGEST_BYTES + Int.SIZE_BYTES
private val relayOrigin = "https://j.niuwoai.com/".toHttpUrl()
private val roomPattern = Regex("$PUBLIC_RELAY_PREFIX[0-9a-f]{${ROOM_BYTES * 2}}")
private val base64Url = Base64.getUrlEncoder().withoutPadding()

/** Only the route capability belongs in the outer WebSocket handshake. */
class PublicRelayRoute private constructor(
    internal val room: String,
    internal val token: String,
) {
    internal fun endpoint(origin: HttpUrl = relayOrigin): HttpUrl = origin.newBuilder()
        .addPathSegments("ws/broadcast")
        .addPathSegment(room)
        .build()

    override fun equals(other: Any?): Boolean =
        other is PublicRelayRoute && room == other.room && token == other.token

    override fun hashCode(): Int = 31 * room.hashCode() + token.hashCode()

    override fun toString(): String = "PublicRelayRoute([redacted])"

    internal companion object {
        fun parse(room: String, token: String): PublicRelayRoute? {
            if (!roomPattern.matches(room) || token.length != (TOKEN_BYTES * 4 + 2) / 3) return null
            val decoded = try {
                Base64.getUrlDecoder().decode(token)
            } catch (_: IllegalArgumentException) {
                return null
            }
            if (decoded.size != TOKEN_BYTES || base64Url.encodeToString(decoded) != token) return null
            return PublicRelayRoute(room, token)
        }
    }
}

internal object PublicRelayPairing {
    const val PREFIX = "MTR1:"

    fun decode(encoded: String): PairingPayload {
        require(encoded.length == PAYLOAD_BYTES * 3 / 2)
        val input = ByteBuffer.wrap(CompactLanPairing.decodeBase45(encoded))
        val room = PUBLIC_RELAY_PREFIX + input.readBytes(ROOM_BYTES).joinToString("") { "%02x".format(it) }
        val route = checkNotNull(PublicRelayRoute.parse(room, base64Url.encodeToString(input.readBytes(TOKEN_BYTES))))
        val claim = base64Url.encodeToString(input.readBytes(TOKEN_BYTES))
        val fingerprint = Base64.getEncoder().encodeToString(input.readBytes(DIGEST_BYTES))
        val expiry = Instant.ofEpochSecond(Integer.toUnsignedLong(input.int))
        return PairingPayload(
            baseUrl = "", // This pairing has no address until the app opens a private tunnel.
            pairingToken = claim,
            protocolVersion = MOBILE_GATEWAY_PROTOCOL_VERSION,
            desktopName = "MuseTerm",
            expiresAt = expiry.toString(),
            certificateSha256 = fingerprint,
            publicRelay = route,
        )
    }
}

private fun ByteBuffer.readBytes(size: Int): ByteArray = ByteArray(size).also { get(it) }
