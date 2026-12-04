package com.willdeep.android.mobile

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.Socket
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class PublicRelayPairingTest {
    // Shared MAC vector: 16 zero room bytes, 32 x 0x01 route, 32 x 0x02 claim,
    // SHA-256(0x30), expires 2030-01-01T00:00:00Z. Values are public test fixtures only.
    // Base45 text computed independently of the production decoder.
    private val room = "mtr-" + "0".repeat(32)
    private val routeToken = "AQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQE"
    private val claim = "AgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgI"
    private val fingerprint = "X+zrZv/IbzjZUnhsbWlsecLbwjndTpG0ZynXOif7V+k="
    private val macVector =
        "000000000000000000000000W50W50W50W50W50W50W50W50W50W50W50W50W50W50W50W50" +
            "JB0JB0JB0JB0JB0JB0JB0JB0JB0JB0JB0JB0JB0JB0JB0JB0V5C7YT5FWW2EELR3AFJ" +
            "\$D4WDNSO-OO:/R+II*1DI9RK2555B1CETGR"

    @Test
    fun macVectorDecodesRoomRouteClaimAndFingerprint() {
        val payload = PublicRelayPairing.decode(macVector)
        assertEquals("", payload.baseUrl) // Never a user-supplied relay origin.
        assertEquals(claim, payload.pairingToken)
        assertEquals(fingerprint, payload.certificateSha256)
        assertEquals("2030-01-01T00:00:00Z", payload.expiresAt)
        assertEquals(MOBILE_GATEWAY_PROTOCOL_VERSION, payload.protocolVersion)
        assertNull(payload.certificateDer)
        assertTrue(payload.requiresCertificateFetch())
        assertTrue(payload.isLanPinned())
        assertTrue(payload.fallbackBaseUrls.isEmpty())
        assertFalse(payload.hasRelay())
        val route = payload.publicRelay!!
        assertEquals(room, route.room)
        assertEquals(routeToken, route.token)
        assertEquals(
            "https://j.niuwoai.com/ws/broadcast/$room",
            route.endpoint().toString(),
        )
    }

    @Test
    fun qrEnvelopeIsParsedOnlyWithTheFixedMtrPrefix() {
        val code = PublicRelayPairing.PREFIX + macVector
        val payload = PairingPayload.parse(code)
        assertNotNull(payload.publicRelay)
        assertEquals(fingerprint, payload.certificateSha256)
        assertThrows(InvalidPairingPayloadException::class.java) {
            PairingPayload.parse("MTL1:" + macVector)
        }
        assertThrows(InvalidPairingPayloadException::class.java) {
            PairingPayload.parse(PublicRelayPairing.PREFIX + macVector.dropLast(1))
        }
    }

    @Test
    fun jsonCannotInjectAPublicRouteOrAReservedRoom() {
        assertThrows(InvalidPairingPayloadException::class.java) {
            PairingPayload.parse(
                """{"base_url":"https://127.0.0.1:9443","pairing_token":"token",
                   "protocol_version":"mobile-gateway.v1","desktop_name":"MuseTerm",
                   "expires_at":"2030-01-01T00:00:00Z",
                   "public_relay":{"room":"$room","token":"$routeToken"}}""",
            )
        }
        assertThrows(InvalidPairingPayloadException::class.java) {
            PairingPayload.parse(
                """{"relay_base_url":"https://j.niuwoai.com","relay_room":"$room",
                   "relay_token":"$routeToken","protocol_version":"mobile-gateway.v1",
                   "desktop_name":"MuseTerm","expires_at":"2030-01-01T00:00:00Z"}""",
            )
        }
        val legacy = PairingPayload.parse(
            """{"relay_base_url":"https://relay.example.com","relay_room":"room-1",
               "relay_token":"token","protocol_version":"mobile-gateway.v1",
               "desktop_name":"MuseTerm","expires_at":"2099-01-01T00:00:00Z"}""",
        )
        assertNull(legacy.publicRelay)
        assertTrue(legacy.hasRelay())
    }

    @Test
    fun framesCarryNoPaddingAndRejectWrongSequence() {
        val pipe = "pipe-1"
        val frames = PublicRelayFrames(pipe)
        val outgoing = JSONObject(frames.open())
        assertEquals("museterm.pilot-tls.v1", outgoing.getString("protocol"))
        assertEquals("phone", outgoing.getString("sender"))
        assertEquals("open", outgoing.getString("kind"))

        val ready = JSONObject()
            .put("protocol", "museterm.pilot-tls.v1").put("sender", "host")
            .put("pipe", pipe).put("kind", "ready")
        assertEquals(PublicRelayFrame.Ready, frames.incoming(ready.toString()))

        val data = JSONObject()
            .put("protocol", "museterm.pilot-tls.v1").put("sender", "host")
            .put("pipe", pipe).put("kind", "data").put("seq", 0)
            .put("tls", Base64.getEncoder().withoutPadding().encodeToString(byteArrayOf(1, 2, 3)))
        assertEquals(listOf<Byte>(1, 2, 3), (frames.incoming(data.toString()) as PublicRelayFrame.Data).bytes.toList())

        val replay = JSONObject(data.toString()).put("seq", 0)
        assertThrows(PublicRelayProtocolException::class.java) { frames.incoming(replay.toString()) }
        val skip = JSONObject(data.toString()).put("seq", 2)
        assertThrows(PublicRelayProtocolException::class.java) { frames.incoming(skip.toString()) }
        val wrongPipe = JSONObject(data.toString()).put("pipe", "other")
        assertNull(frames.incoming(wrongPipe.toString()))
        assertNull(frames.incoming("""{"hello":"world"}"""))
        val oversized = JSONObject(data.toString()).put("seq", 1).put("tls", "A".repeat(11_000))
        assertThrows(PublicRelayProtocolException::class.java) { frames.incoming(oversized.toString()) }
        val empty = JSONObject(data.toString()).put("seq", 1).put("tls", "")
        assertThrows(PublicRelayProtocolException::class.java) { frames.incoming(empty.toString()) }
    }

    @Test
    fun dataBeforeReadyAndMismatchedCloseAreRejected() {
        val pipe = "pipe-2"
        val beforeReady = PublicRelayFrames(pipe)
        val data = JSONObject()
            .put("protocol", "museterm.pilot-tls.v1").put("sender", "host")
            .put("pipe", pipe).put("kind", "data").put("seq", 0).put("tls", "AQ")
        assertThrows(PublicRelayProtocolException::class.java) { beforeReady.incoming(data.toString()) }

        val frames = PublicRelayFrames(pipe)
        frames.incoming(JSONObject().put("protocol", "museterm.pilot-tls.v1")
            .put("sender", "host").put("pipe", pipe).put("kind", "ready").toString())
        val close = JSONObject()
            .put("protocol", "museterm.pilot-tls.v1").put("sender", "host")
            .put("pipe", pipe).put("kind", "close").put("seq", 1)
        assertThrows(PublicRelayProtocolException::class.java) { frames.incoming(close.toString()) }
        assertEquals(
            PublicRelayFrame.Close,
            frames.incoming(close.put("seq", 0).toString()),
        )
    }

    @Test
    fun publicRouteRequiresTheExactRoomAndUnpaddedToken() {
        assertNull(PublicRelayRoute.parse(room, routeToken.dropLast(1)))
        assertNull(PublicRelayRoute.parse(room, routeToken + "="))
        assertNull(PublicRelayRoute.parse("mtr-" + "A".repeat(32), routeToken))
        assertNull(PublicRelayRoute.parse("mtr-" + "0".repeat(31), routeToken))
        assertEquals(room, PublicRelayRoute.parse(room, routeToken)?.room)
        assertEquals("PublicRelayRoute([redacted])", PublicRelayRoute.parse(room, routeToken).toString())
    }

    @Test
    fun publicCredentialRoundTripsOnlyWithItsCertificateAndReleasesTunnelEndpoints() {
        val credential = StoredGatewayCredential(
            baseUrl = "",
            deviceToken = "device_test_token",
            desktopName = "MuseTerm",
            protocolVersion = MOBILE_GATEWAY_PROTOCOL_VERSION,
            certificateDer = testCertificateDer,
            publicRelay = PublicRelayRoute.parse(room, routeToken),
        )
        val restored = decodeStoredGatewayCredentials(encodeStoredGatewayCredentials(listOf(credential))).single()
        assertEquals(credential, restored)
        assertTrue(restored.isRestrictedLan)
        assertTrue(restored.connectionBaseUrls().isEmpty())
        assertEquals(restored.id, restored.copy(alias = "renamed").id)

        val noCertificate = restored.copy(certificateDer = null)
        assertTrue(decodeStoredGatewayCredentials(encodeStoredGatewayCredentials(listOf(noCertificate))).isEmpty())

        val strayEndpoint = credential.copy(baseUrl = "https://192.168.1.5:9443")
        assertTrue(decodeStoredGatewayCredentials(encodeStoredGatewayCredentials(listOf(strayEndpoint))).isEmpty())

        val legacy = StoredGatewayCredential(
            baseUrl = "https://j.niuwoai.com",
            deviceToken = "legacy_device_token",
            desktopName = "WillDeep CLI",
            protocolVersion = MOBILE_GATEWAY_PROTOCOL_VERSION,
            relayRoom = "legacy-room",
        )
        assertEquals(legacy, decodeStoredGatewayCredentials(encodeStoredGatewayCredentials(listOf(legacy))).single())
    }

    @Test
    fun publicCredentialKeepsItsIdentityWhileTheRouteTokenRotates() {
        fun credential(token: String) = StoredGatewayCredential(
            baseUrl = "",
            deviceToken = "device_test_token",
            desktopName = "MuseTerm",
            protocolVersion = MOBILE_GATEWAY_PROTOCOL_VERSION,
            certificateDer = testCertificateDer,
            publicRelay = PublicRelayRoute.parse(room, token),
        )
        val rotated = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32) { 0x03 })
        assertEquals(credential(routeToken).id, credential(rotated).id)
        assertNotEquals(
            credential(routeToken).id,
            credential(routeToken).copy(
                publicRelay = PublicRelayRoute.parse("mtr-" + "1".repeat(32), routeToken),
            ).id,
        )
    }

    @Test
    fun exactCertificatePinningAcceptsOnlyTheScannedDer() {
        val leaf = java.security.cert.CertificateFactory.getInstance("X.509")
            .generateCertificate(Base64.getDecoder().decode(testCertificateDer).inputStream())
            as java.security.cert.X509Certificate
        CertificateTrustAnchor.trustManagerForExactDer(testCertificateDer)
            .checkServerTrusted(arrayOf(leaf), "RSA")
        val wrongPin = Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-256").digest(byteArrayOf(0x30)))
        assertThrows(CertificateTrustAnchor.FingerprintMismatchException::class.java) {
            CertificateTrustAnchor.trustManagerForFingerprint(wrongPin)
                .checkServerTrusted(arrayOf(leaf), "RSA")
        }
    }

    @Test
    fun pinnedHealthProbeSendsTlsThroughTheTunnel() = runBlocking {
        val relay = FakeRelay()
        val route = requireNotNull(PublicRelayRoute.parse(room, routeToken))
        withPublicRelayTunnel(route, webSocketFactory = relay, testOrigin = "https://relay.invalid".toHttpUrl()) { tunnel ->
            val probe = async {
                runCatching { MobileGatewayClient.through(tunnel, testCertificateDer).checkHealth(tunnel.baseUrl) }
            }
            val frame = withContext(Dispatchers.IO) { relay.frames.awaitKind("data") }
            val tlsRecord = Base64.getDecoder().decode(frame.getString("tls"))
            assertEquals(TLS_HANDSHAKE_RECORD_TYPE, tlsRecord.first().toInt())
            // The fake relay does not send a TLS server response.
            tunnel.close()
            assertTrue(probe.await().exceptionOrNull() is IOException)
        }
    }

    private companion object {
        const val TLS_HANDSHAKE_RECORD_TYPE = 22

        // 127.0.0.1 with IP SAN 127.0.0.1 (shared test fixture, not a production secret).
        const val testCertificateDer = "MIIC+TCCAeGgAwIBAgIUVg7oXR74PGhSA4hACmC1t5d+VGAwDQYJKoZIhvcNAQELBQAwFDESMBAGA1UEAwwJMTI3LjAuMC4xMB4XDTI2MTIwMjA5MDUwM1oXDTM2MTEyOTA5MDUwM1owFDESMBAGA1UEAwwJMTI3LjAuMC4xMIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEAxNqxH/3nw4Y2Kme3TA1oK/GYQaDUkq+xkn7cihfPLBu46o4IdvyWhvPuXXq7ldlu72Gn6khvrb33kkQ6bR6vlEkXlPX2AjZg/qV25vY7qNJMK7pjCoy4n5eQ075RgYmAqOKZuVHWTcFAKRFAehljP2hTAJZNFgJIiiRiuFcA0+W9MYU75pJAMU0rWy72ZPGpjtgn6SIZuDzbYtZ8hoUZRkGz3mdyTOnv4/l+l+GPLw78JAOIS4thorYRSMCWFJOrXBYNDOr688/+eouHH6UgftPVHYRtG+Bq8i1USmb7cWe0ziSOemJSVG5o5myXCQ7kwvDLTa0Ni3nb6Pfjhdfx6wIDAQABo0MwQTAdBgNVHQ4EFgQU9DhohSRHBSjhKWaJwBOgc7j7vTwwDwYDVR0TAQH/BAUwAwEB/zAPBgNVHREECDAGhwR/AAABMA0GCSqGSIb3DQEBCwUAA4IBAQC9l1+AQ8n2tEovDSj3cIfGbcdVFLgRu0PlrIHf0QWJU/DBbkqR1Nw1N8k4+ttNELTI//DhlrJMdH9u/sho56hWaOILdMrHYZmJC+vyo/rov4PR2RTVit31YzsWFiOwDrBC3OSQClbdA4ZB2CxNujVK+74doQJVt1Nxw6DGAnA3OruH+mpA+QrPGd2lIj5im+erYkoCxf2hycrKdOEpz0EkIu3OIppM5GpZD/zeA7RPqLz1jnOaIB4KmBNFMhShUa0gRB0SCQhc/YUC8+yBxdRlziTYias8vQ0nccUZqMoptAUeNmbiwT+gPeuZHA/OPQJSUAWzl+Q83CrbGUhoqKrG"
    }
}

class PublicRelayTunnelTest {
    @Test
    fun admittedLoopbackSocketIsFramedAndSequenceErrorsCloseTheStream() = runBlocking {
        val relay = FakeRelay()
        val route = PublicRelayRoute.parse(
            "mtr-" + "0".repeat(32),
            Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32) { 1 }),
        )!!
        withTimeout(5_000) {
            withPublicRelayTunnel(route, webSocketFactory = relay, testOrigin = "https://relay.invalid".toHttpUrl()) { tunnel ->
                Socket().use { client ->
                    // A socket that did not come from the tunnel's own factory is closed immediately.
                    client.connect(java.net.InetSocketAddress("127.0.0.1", tunnel.port), 2_000)
                    client.soTimeout = 2_000
                    assertEquals(-1, client.getInputStream().read())
                }
                val local = tunnel.socketFactory.createSocket()
                local.connect(java.net.InetSocketAddress(PUBLIC_TUNNEL_HOST, tunnel.port), 2_000)
                local.soTimeout = 2_000
                assertTrue(relay.openLatch.await(2, TimeUnit.SECONDS))
                local.getOutputStream().write(byteArrayOf(9, 8, 7))
                val forwarded = relay.frames.awaitKind("data")
                assertEquals(0, forwarded.getInt("seq"))
                assertEquals(
                    Base64.getEncoder().withoutPadding().encodeToString(byteArrayOf(9, 8, 7)),
                    forwarded.getString("tls"),
                )
                relay.pushData(pipeOf(forwarded), 0, byteArrayOf(4, 5))
                val first = local.getInputStream().read()
                val second = local.getInputStream().read()
                assertEquals(listOf(4, 5), listOf(first, second))
                relay.pushData(pipeOf(forwarded), 2, byteArrayOf(6))
                assertEquals(-1, local.getInputStream().read())
                local.close()
            }
        }
        val deadline = System.currentTimeMillis() + 2_000
        while (!relay.cancelled && System.currentTimeMillis() < deadline) Thread.sleep(10)
        assertTrue(relay.cancelled)
    }

    private fun pipeOf(frame: JSONObject): String = frame.getString("pipe")
}

private class FakeRelay : okhttp3.WebSocket.Factory {
    val frames = FrameLog()
    val openLatch = CountDownLatch(1)
    @Volatile var cancelled = false
    private lateinit var listener: WebSocketListener
    private lateinit var socket: WebSocket

    override fun newWebSocket(request: Request, listener: WebSocketListener): WebSocket {
        this.listener = listener
        socket = object : WebSocket {
            override fun request(): Request = request
            override fun queueSize(): Long = 0L
            override fun send(text: String): Boolean {
                val frame = JSONObject(text)
                frames.add(frame)
                return when (frame.optString("kind")) {
                    "open" -> {
                        openLatch.countDown()
                        // Answer on the calling thread exactly like a host would.
                        listener.onMessage(this, readyFrame(frame.getString("pipe")))
                        true
                    }
                    else -> true
                }
            }
            override fun send(bytes: ByteString): Boolean = false
            override fun close(code: Int, reason: String?): Boolean {
                listener.onClosed(this, code, reason.orEmpty())
                return true
            }
            override fun cancel() {
                cancelled = true
            }
        }
        Thread {
            listener.onOpen(socket, Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(101)
                .message("Switching Protocols")
                .build())
        }.start()
        return socket
    }

    fun pushData(pipe: String, seq: Int, bytes: ByteArray) {
        listener.onMessage(
            socket,
            JSONObject()
                .put("protocol", "museterm.pilot-tls.v1").put("sender", "host")
                .put("pipe", pipe).put("kind", "data").put("seq", seq)
                .put("tls", Base64.getEncoder().withoutPadding().encodeToString(bytes))
                .toString(),
        )
    }

    private fun readyFrame(pipe: String): String = JSONObject()
        .put("protocol", "museterm.pilot-tls.v1").put("sender", "host")
        .put("pipe", pipe).put("kind", "ready").toString()
}

private class FrameLog {
    private val lock = Object()
    private val items = CopyOnWriteArrayList<JSONObject>()

    fun add(frame: JSONObject) {
        items += frame
        synchronized(lock) { lock.notifyAll() }
    }

    fun awaitKind(kind: String): JSONObject {
        val deadline = System.currentTimeMillis() + 3_000
        while (System.currentTimeMillis() < deadline) {
            items.firstOrNull { it.optString("kind") == kind }?.let { return it }
            synchronized(lock) { lock.wait(50) }
        }
        throw AssertionError("frame not observed: $kind")
    }
}
