package com.willdeep.android

import android.Manifest
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.willdeep.android.mobile.CertificateTrustAnchor
import com.willdeep.android.mobile.GatewayEnvelope
import com.willdeep.android.mobile.GatewayEvent
import com.willdeep.android.mobile.GatewayHttpException
import com.willdeep.android.mobile.MOBILE_GATEWAY_PROTOCOL_VERSION
import com.willdeep.android.mobile.MobileGatewayClient
import com.willdeep.android.mobile.PairingPayload
import com.willdeep.android.mobile.PublicRelayPairing
import com.willdeep.android.mobile.parseGatewayEvent
import com.willdeep.android.mobile.withPublicRelayTunnel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.net.HttpURLConnection.HTTP_UNAUTHORIZED
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket

@RunWith(AndroidJUnit4::class)
class PublicRelayLivePairingTest {
    @Test
    fun publicShortCodeClaimsOverCellularAndRevokes() = runBlocking {
        val portArgument = InstrumentationRegistry.getArguments().getString("fixturePort")
        assumeTrue("Live pairing requires the USB fixturePort argument", portArgument != null)
        val fixturePort = portArgument?.toIntOrNull()
        check(fixturePort != null && fixturePort in 1..65535) { "Invalid fixturePort" }
        requireCellularDefaultNetwork()

        Socket(Proxy.NO_PROXY).use { control ->
            control.connect(InetSocketAddress("127.0.0.1", fixturePort), CONTROL_CONNECT_TIMEOUT_MS)
            control.soTimeout = CONTROL_READ_TIMEOUT_MS
            val input = control.getInputStream().bufferedReader(Charsets.US_ASCII)
            val output = control.getOutputStream().bufferedWriter(Charsets.US_ASCII)
            fun signal(stage: String) {
                output.write(stage)
                output.write("\n")
                output.flush()
            }

            val code = input.readLine()
            check(code != null && code.startsWith(PublicRelayPairing.PREFIX)) { "Expected an MTR1 fixture code" }
            val payload = credentialStage("MTR1 parsing") { PairingPayload.parse(code) }
            val route = checkNotNull(payload.publicRelay) { "Missing public relay route" }
            val fingerprint = checkNotNull(payload.certificateSha256) { "Missing gateway fingerprint" }
            requireCellularDefaultNetwork()
            val (certificate, deviceToken) = withPublicRelayTunnel(route) { tunnel ->
                val der = credentialStage("Pinned TLS handshake") {
                    CertificateTrustAnchor.fetchPinnedDer(tunnel, fingerprint)
                }
                val client = MobileGatewayClient.through(tunnel, der)
                val health = credentialStage("Gateway health") { client.checkHealth(tunnel.baseUrl) }
                check(health.status == "ok" && health.pairingAllowed) { "Gateway is not accepting pairing" }
                check(health.protocolVersion == MOBILE_GATEWAY_PROTOCOL_VERSION) { "Unexpected gateway protocol" }
                val claim = credentialStage("Pairing claim") {
                    client.claimPairing(payload.copy(baseUrl = tunnel.baseUrl), TEST_DEVICE_NAME)
                }
                check(claim.protocolVersion == MOBILE_GATEWAY_PROTOCOL_VERSION) { "Unexpected claim protocol" }
                check(claim.device.id.isNotBlank() && claim.deviceToken.isNotBlank()) { "Incomplete pairing claim" }

                val observer = GatewaySocketObserver()
                // Use the production client TLS and transport. A listener observes the peer Close
                // frame directly, before OkHttp waits for the client to acknowledge the handshake.
                val webSocket = credentialStage("Paired WebSocket upgrade") {
                    val request = Request.Builder()
                        .url("${tunnel.baseUrl}/mobile/ws")
                        .header("Authorization", "Bearer ${claim.deviceToken}")
                        .header("X-App-Version", BuildConfig.VERSION_NAME)
                        .build()
                    client.httpClientForTest().newWebSocket(request, observer)
                }
                try {
                    val initial = observer.awaitEvent<GatewayEvent.Snapshot>("Unscoped snapshot")
                    check(initial.isRestrictedLan && initial.sessions.isEmpty() && initial.activeSessionId == null &&
                        initial.messages.isEmpty() && !initial.canSend && !initial.canCreate
                    ) { "A newly paired device has access before a grant" }
                    signal("paired")
                    check(input.readLine() == "granted") { "Expected the fixture grant signal" }

                    val scoped = observer.awaitEvent<GatewayEvent.Snapshot>("Read-only snapshot") {
                        it.sessions.isNotEmpty()
                    }
                    check(scoped.isRestrictedLan && scoped.sessions.size == 1 &&
                        scoped.activeSessionId == scoped.sessions.single().id && !scoped.canSend && !scoped.canCreate
                    ) { "The grant did not expose exactly one read-only session" }
                    signal("scoped")
                    check(input.readLine() == "revoked") { "Expected the fixture revoke signal" }

                    val closed = observer.awaitEvent<GatewayEvent.ConnectionClosed>("Revocation close")
                    check(closed.code == POLICY_VIOLATION) { "Unexpected revocation close code ${closed.code}" }
                } finally {
                    webSocket.cancel()
                }
                der to claim.deviceToken
            }

            requireCellularDefaultNetwork()
            withPublicRelayTunnel(route) { freshTunnel ->
                val client = MobileGatewayClient.through(freshTunnel, certificate)
                val event = credentialStage("Revoked credential upgrade") {
                    withTimeoutOrNull(EVENT_TIMEOUT_MS) {
                        client.connect(freshTunnel.baseUrl, deviceToken).firstOrNull()
                    }
                }
                check(event is GatewayEvent.ConnectionFailed && event.httpCode == HTTP_UNAUTHORIZED) {
                    val status = (event as? GatewayEvent.ConnectionFailed)?.httpCode
                    "Expected HTTP 401 for the revoked credential (status=${status ?: "none"})"
                }
            }
            requireCellularDefaultNetwork()
            signal("done")
        }
    }

    private fun requireCellularDefaultNetwork() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val connectivity = instrumentation.targetContext.getSystemService(ConnectivityManager::class.java)
        val automation = instrumentation.uiAutomation
        automation.adoptShellPermissionIdentity(Manifest.permission.ACCESS_NETWORK_STATE)
        try {
            val network = checkNotNull(connectivity.activeNetwork) { "No default network" }
            val capabilities = checkNotNull(connectivity.getNetworkCapabilities(network)) {
                "No capabilities for the default network"
            }
            check(capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) &&
                capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) &&
                !capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
                !capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
            ) { "The default network must be validated cellular with Wi-Fi and VPN absent" }
        } finally {
            automation.dropShellPermissionIdentity()
        }
    }

    private class GatewaySocketObserver : WebSocketListener() {
        private val events = Channel<GatewayEvent>(Channel.BUFFERED)

        override fun onOpen(webSocket: WebSocket, response: Response) {
            if (!webSocket.send(GatewayEnvelope(type = "session.list").toJsonString())) {
                events.close(AssertionError("Could not request the session list"))
            }
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            val event = try {
                parseGatewayEvent(text)
            } catch (_: Exception) {
                events.close(AssertionError("Could not parse a gateway event"))
                return
            }
            if (event is GatewayEvent.Snapshot && !events.trySend(event).isSuccess) {
                events.close(AssertionError("Could not queue a gateway snapshot"))
            }
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            if (code == POLICY_VIOLATION) webSocket.close(code, null)
            if (!events.trySend(GatewayEvent.ConnectionClosed(code, "")).isSuccess) {
                events.close(AssertionError("Could not queue the gateway close frame"))
            }
            events.close()
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            events.close(AssertionError("Paired WebSocket failed (${response?.code ?: t.javaClass.simpleName})"))
        }

        suspend inline fun <reified T : GatewayEvent> awaitEvent(
            stage: String,
            crossinline matches: (T) -> Boolean = { true },
        ): T {
            val event = withTimeoutOrNull(EVENT_TIMEOUT_MS) {
                for (event in events) {
                    if (event is T && matches(event)) return@withTimeoutOrNull event
                    check(event !is GatewayEvent.ConnectionClosed) { "Gateway closed during $stage" }
                }
                null
            }
            return checkNotNull(event) { "$stage did not arrive" }
        }
    }

    private suspend fun <T> credentialStage(stage: String, block: suspend () -> T): T = try {
        block()
    } catch (error: CancellationException) {
        throw error
    } catch (error: GatewayHttpException) {
        throw AssertionError("$stage failed (HTTP ${error.statusCode})")
    } catch (error: Exception) {
        // Parser and transport exceptions may contain request or response data.
        throw AssertionError("$stage failed (${error.javaClass.simpleName})")
    }

    private companion object {
        const val TEST_DEVICE_NAME = "Android public pairing test"
        const val POLICY_VIOLATION = 1008
        const val CONTROL_CONNECT_TIMEOUT_MS = 5_000
        const val CONTROL_READ_TIMEOUT_MS = 45_000
        const val EVENT_TIMEOUT_MS = 30_000L
    }
}
