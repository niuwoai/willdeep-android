package com.willdeep.android.mobile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.cert.CertificateException
import java.security.cert.CertificateFactory
import java.util.Base64

/**
 * JVM verification for the LAN-restricted gateway contract: the scanned certificate is the only
 * trust anchor, no relay/fallback is accepted, snapshots mark a restricted host, and message sends
 * keep their persistent request id and original (untrimmed) text until the host ACKs.
 */
class LanGatewayTest {
    // 127.0.0.1 with IP SAN 127.0.0.1 (test fixture only, not a production secret).
    private val certDer = "MIIC+TCCAeGgAwIBAgIUVg7oXR74PGhSA4hACmC1t5d+VGAwDQYJKoZIhvcNAQELBQAwFDESMBAGA1UEAwwJMTI3LjAuMC4xMB4XDTI2MTIwMjA5MDUwM1oXDTM2MTEyOTA5MDUwM1owFDESMBAGA1UEAwwJMTI3LjAuMC4xMIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEAxNqxH/3nw4Y2Kme3TA1oK/GYQaDUkq+xkn7cihfPLBu46o4IdvyWhvPuXXq7ldlu72Gn6khvrb33kkQ6bR6vlEkXlPX2AjZg/qV25vY7qNJMK7pjCoy4n5eQ075RgYmAqOKZuVHWTcFAKRFAehljP2hTAJZNFgJIiiRiuFcA0+W9MYU75pJAMU0rWy72ZPGpjtgn6SIZuDzbYtZ8hoUZRkGz3mdyTOnv4/l+l+GPLw78JAOIS4thorYRSMCWFJOrXBYNDOr688/+eouHH6UgftPVHYRtG+Bq8i1USmb7cWe0ziSOemJSVG5o5myXCQ7kwvDLTa0Ni3nb6Pfjhdfx6wIDAQABo0MwQTAdBgNVHQ4EFgQU9DhohSRHBSjhKWaJwBOgc7j7vTwwDwYDVR0TAQH/BAUwAwEB/zAPBgNVHREECDAGhwR/AAABMA0GCSqGSIb3DQEBCwUAA4IBAQC9l1+AQ8n2tEovDSj3cIfGbcdVFLgRu0PlrIHf0QWJU/DBbkqR1Nw1N8k4+ttNELTI//DhlrJMdH9u/sho56hWaOILdMrHYZmJC+vyo/rov4PR2RTVit31YzsWFiOwDrBC3OSQClbdA4ZB2CxNujVK+74doQJVt1Nxw6DGAnA3OruH+mpA+QrPGd2lIj5im+erYkoCxf2hycrKdOEpz0EkIu3OIppM5GpZD/zeA7RPqLz1jnOaIB4KmBNFMhShUa0gRB0SCQhc/YUC8+yBxdRlziTYias8vQ0nccUZqMoptAUeNmbiwT+gPeuZHA/OPQJSUAWzl+Q83CrbGUhoqKrG"
    // A second self-signed certificate (192.168.9.9) that must never be trusted by the first anchor.
    private val otherCertDer = "MIIC/TCCAeWgAwIBAgIUKqLaDFswSHwIi/Lrw6CwzHCNUh0wDQYJKoZIhvcNAQELBQAwFjEUMBIGA1UEAwwLMTkyLjE2OC45LjkwHhcNMjYxMjAyMDkwNTA0WhcNMzYxMTI5MDkwNTA0WjAWMRQwEgYDVQQDDAsxOTIuMTY4LjkuOTCCASIwDQYJKoZIhvcNAQEBBQADggEPADCCAQoCggEBALrCfvKxcCd/oN2YpalT2JklC1W9lCq2jD6xVY13c698mlvuAR2sd/rnmoKY+4IL/OKRzzb3hSN1X+gK/ZxsRMtaETfFj6LTu9JCTk8VifK5fXim6EJrAeJ4rhiKGkZUmYmV+6E1kjaV+eCXHEIr+ELBdZ3TKr7NrvMNCooQdUBgjucDfWjPZ8xX7WAtbS/rXGz+hxA5YXFPbjbP4Bp6KppHgkm3BNR/wZUHaJQY99nvZA0T4L9HR5D7KyNmlSDHaWPKKV8vn3D5e7+Z8TYtFg2dv3kYZragFQBSe+1ZOMV4c6e/GicgQGhB9b4V6D08fDEgqTgAqOHgmsZLe2gVp8kCAwEAAaNDMEEwHQYDVR0OBBYEFEOqNhova+w6SB0pbqhQcwzpgRVSMA8GA1UdEwEB/wQFMAMBAf8wDwYDVR0RBAgwBocEwKgJCTANBgkqhkiG9w0BAQsFAAOCAQEAsX2J0fu01wAPde5QrP3EEMcE7sNBccuxDZp6HRE8TjVyWn9OgYUAqmBq6tpNUL1c7mV2q1b1QFw0tvfPnp7A/ZoA2eMFz9RqwY6jsmooeuZN+m6fCitz7ktRkcPm+5MAB83nM4JtJINcBPW82b/2dNQCqrmLtefg2v55P/7TRk4w1CW9JVvXSRGp2b7Iw5mO/z+WYZDw3t7SpKo4DLm15LOTnqR7juyJAmEluHCD1/55RQ+X58GuCeEsQAjOBVayH2jDpayQbilQFeHXVEiLDuoMUdpr79Me/KkqYJ7CMM6H1BTfJsYThlys9Ih4N6014sju+rJgHbrAY1PN2JOJYw=="

    @Test
    fun pairingPayloadParsesScannedCertificateAndForbidsRelayOrFallback() {
        val payload = PairingPayload.parse(
            """{"base_url":"https://192.168.1.20:9443","pairing_token":"pair-token",
               "protocol_version":"mobile-gateway.v1","desktop_name":"MuseTerm",
               "expires_at":"2099-01-01T00:00:00Z","certificate_der":"$certDer"}""",
        )
        assertEquals(certDer, payload.certificateDer)
        assertTrue(payload.hasCertificateAnchor())
        assertTrue(payload.fallbackBaseUrls.isEmpty())

        assertThrows(InvalidPairingPayloadException::class.java) {
            PairingPayload.parse(
                """{"base_url":"https://192.168.1.20:9443","pairing_token":"pair-token",
                   "protocol_version":"mobile-gateway.v1","desktop_name":"MuseTerm",
                   "expires_at":"2099-01-01T00:00:00Z","certificate_der":"$certDer",
                   "fallback_base_urls":["https://10.0.0.2:9443"]}""",
            )
        }
        assertThrows(InvalidPairingPayloadException::class.java) {
            PairingPayload.parse(
                """{"base_url":"https://192.168.1.20:9443","pairing_token":"pair-token",
                   "protocol_version":"mobile-gateway.v1","desktop_name":"MuseTerm",
                   "expires_at":"2099-01-01T00:00:00Z","certificate_der":"$certDer",
                   "relay_base_url":"https://relay.example","relay_room":"room","relay_token":"relay"}""",
            )
        }
    }

    @Test
    fun certificateAnchorIsTheOnlyTrustedCertificate() {
        val trustManager = CertificateTrustAnchor.trustManagerForDer(certDer)
        val factory = CertificateFactory.getInstance("X.509")
        val pinned = factory.generateCertificate(Base64.getDecoder().decode(certDer).inputStream()) as java.security.cert.X509Certificate
        val other = factory.generateCertificate(Base64.getDecoder().decode(otherCertDer).inputStream()) as java.security.cert.X509Certificate

        // The scanned certificate is accepted as the trust anchor.
        trustManager.checkServerTrusted(arrayOf(pinned), "RSA")

        // Any other certificate is rejected; the system store is not consulted.
        assertThrows(CertificateException::class.java) {
            trustManager.checkServerTrusted(arrayOf(other), "RSA")
        }
    }

    @Test
    fun certificateIdentityIsStableAndDistinctPerHost() {
        val first = CertificateTrustAnchor.identityForDer(certDer)
        assertEquals(first, CertificateTrustAnchor.identityForDer(certDer))
        assertNotEquals(first, CertificateTrustAnchor.identityForDer(otherCertDer))

        val lan = credential(certificateDer = certDer, baseUrl = "https://192.168.1.20:9443")
        val sameAnchorDifferentUrl = lan.copy(baseUrl = "https://192.168.1.21:9443")
        val otherAnchor = lan.copy(certificateDer = otherCertDer)
        assertEquals(lan.id, sameAnchorDifferentUrl.id)
        assertNotEquals(lan.id, otherAnchor.id)
    }

    @Test
    fun lanCredentialNeverFallsBackToOtherEndpoints() {
        val lan = credential(certificateDer = certDer, baseUrl = "https://192.168.1.20:9443")
            .copy(fallbackBaseUrls = listOf("https://10.0.0.2:9443", "https://relay.example"))
        assertTrue(lan.isRestrictedLan)
        assertEquals(listOf("https://192.168.1.20:9443"), lan.connectionBaseUrls())
    }

    @Test
    fun restrictedSnapshotAndHostAckAreParsed() {
        val snapshot = parseGatewayEvent(
            """{"type":"state.snapshot","payload":{"museterm_lan":true,"can_send":false,
               "active_session_id":"s1","sessions":[{"id":"s1","title":"Term"}]}}""",
        ) as GatewayEvent.Snapshot
        assertTrue(snapshot.isRestrictedLan)
        assertFalse(snapshot.canSend)
        assertEquals("s1", snapshot.activeSessionId)

        val ack = parseGatewayEvent(
            """{"id":"server-id","type":"ack","payload":{"type":"message.send",
               "request_id":"phone-uuid","turn_id":"turn-1","status":"accepted"}}""",
        ) as GatewayEvent.RoundTripAccepted
        assertEquals("phone-uuid", ack.requestId)
        assertEquals("turn-1", ack.turnId)
        assertEquals("message.send", ack.commandType)

        val status = parseGatewayEvent(
            """{"type":"request.status","session_id":"s1","payload":{"request_id":"phone-uuid","status":"unknown"}}""",
        ) as GatewayEvent.RequestStatus
        assertEquals("phone-uuid", status.requestId)
        assertEquals("unknown", status.status)
        assertEquals("s1", status.sessionId)
    }

    @Test
    fun lanSendEnvelopeCarriesOnlyUntrimmedTextAndPersistentId() {
        val envelope = restrictedLanSendEnvelope(
            requestId = "request-123",
            sessionId = "session-1",
            text = "  keep my whitespace  ",
        )
        assertEquals("request-123", envelope.id)
        assertEquals("message.send", envelope.type)
        assertEquals("session-1", envelope.sessionId)
        assertEquals(1, envelope.payload.length())
        assertEquals("  keep my whitespace  ", envelope.payload.getString("text"))

        val status = restrictedLanStatusEnvelope("request-123", "session-1")
        assertEquals("request.status", status.type)
        assertEquals("request-123", status.payload.getString("request_id"))
        assertFalse(status.payload.has("text"))
    }

    @Test
    fun lanClientKeepsHostnameVerificationAndDisablesRedirects() {
        val client = MobileGatewayClient.pinnedTo(certDer).httpClientForTest()
        assertFalse(client.followRedirects)
        assertFalse(client.followSslRedirects)
        // Never install a permissive hostname verifier for the self-signed LAN gateway.
        assertTrue(
            "hostname verifier must stay OkHttp's default, was ${client.hostnameVerifier.javaClass.name}",
            client.hostnameVerifier.javaClass.name.contains("OkHostnameVerifier"),
        )
    }

    @Test
    fun storedLanCredentialRoundTripsCertificateAndPendingSend() {
        val credential = credential(certificateDer = certDer, baseUrl = "https://192.168.1.20:9443")
        val restored = decodeStoredGatewayCredentials(
            encodeStoredGatewayCredentials(listOf(credential)),
        ).single()
        assertEquals(credential, restored)
        assertEquals(certDer, restored.certificateDer)

        val pending = PendingMessageSend(
            requestId = "request-abc",
            sessionId = "session-1",
            text = "keep  spaces ",
            sentAtEpochMillis = 42L,
        )
        val decoded = decodePendingSends(encodePendingSends(mapOf(credential.id to pending)))
        assertEquals(pending, decoded[credential.id])
    }

    private fun credential(certificateDer: String?, baseUrl: String): StoredGatewayCredential {
        return StoredGatewayCredential(
            baseUrl = baseUrl,
            fallbackBaseUrls = emptyList(),
            deviceToken = "test-device-token",
            desktopName = "MuseTerm",
            protocolVersion = MOBILE_GATEWAY_PROTOCOL_VERSION,
            certificateDer = certificateDer,
        )
    }
}