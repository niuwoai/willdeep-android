package com.willdeep.android.mobile

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withContext
import com.willdeep.android.BuildConfig
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.io.IOException
import java.net.Proxy
import java.util.concurrent.TimeUnit

class MobileGatewayClient(
    httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.SECONDS)
        .pingInterval(5, TimeUnit.SECONDS)
        .build(),
    private val certificateDer: String? = null,
    private val tunnelBaseUrl: String? = null,
) {
    // A scanned LAN DER is the only trust anchor. Hostname verification is preserved (OkHttp's
    // default); only the CA store is replaced so the self-signed gateway certificate is accepted.
    private val httpClient: OkHttpClient = httpClient.newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        .also { builder ->
            if (!certificateDer.isNullOrBlank()) {
                val trust = if (tunnelBaseUrl == null) CertificateTrustAnchor.trustManagerForDer(certificateDer)
                else CertificateTrustAnchor.trustManagerForExactDer(certificateDer)
                builder.sslSocketFactory(CertificateTrustAnchor.sslContext(trust).socketFactory, trust)
            }
        }
        .build()
    @Volatile private var webSocket: WebSocket? = null

    private fun checkedBaseUrl(baseUrl: String): String {
        if (tunnelBaseUrl != null && baseUrl != tunnelBaseUrl) throw InvalidPairingPayloadException()
        return baseUrl
    }

    suspend fun checkHealth(baseUrl: String): GatewayHealth {
        val request = Request.Builder()
            .url(checkedBaseUrl(baseUrl).endpoint("mobile/health"))
            .get()
            .header("X-App-Version", BuildConfig.VERSION_NAME)
            .build()
        return withContext(Dispatchers.IO) {
            httpClient.newCall(request).execute().use { response ->
                parseGatewayHealth(
                    raw = response.requireBody(),
                    appVersionHeader = response.header("X-App-Version").orEmpty(),
                    serverVersionHeader = response.header("X-Server-Version").orEmpty(),
                )
            }
        }
    }

    suspend fun claimPairing(payload: PairingPayload, deviceName: String): PairingClaim {
        val body = JSONObject()
            .put("pairing_token", payload.pairingToken)
            .put("device_name", deviceName.ifBlank { "Android Device" })
            .toString()
            .toRequestBody(JSON)
        val request = Request.Builder()
            .url(checkedBaseUrl(payload.baseUrl).endpoint("mobile/pair/claim"))
            .post(body)
            .header("X-App-Version", BuildConfig.VERSION_NAME)
            .build()
        return withContext(Dispatchers.IO) {
            httpClient.newCall(request).execute().use { response ->
                parsePairingClaim(response.requireBody())
            }
        }
    }

    fun connect(baseUrl: String, deviceToken: String, relayRoom: String? = null): Flow<GatewayEvent> = callbackFlow {
        val room = relayRoom?.trim()?.trim('/')?.takeIf { it.isNotBlank() }
        if (room != null && (tunnelBaseUrl != null || room.startsWith(PUBLIC_RELAY_PREFIX))) {
            throw InvalidPairingPayloadException()
        }
        val path = room?.let { "ws/broadcast/$it" } ?: "mobile/ws"
        val request = Request.Builder()
            .url(checkedBaseUrl(baseUrl).wsEndpoint(path))
            .header("Authorization", "Bearer $deviceToken")
            .header("X-App-Version", BuildConfig.VERSION_NAME)
            .build()
        val listener = object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                trySend(GatewayEvent.Connected)
                webSocket.send(GatewayEnvelope(type = "session.list").toJsonString())
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                runCatching { parseGatewayEvent(text) }
                    .onSuccess { trySend(it) }
                    .onFailure {
                        // Parser exceptions can contain the input document; never log or echo them.
                        trySend(GatewayEvent.Error(null, "Invalid gateway event"))
                    }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                val message = if (tunnelBaseUrl == null) t.message ?: "WebSocket failed" else ""
                trySend(GatewayEvent.ConnectionFailed(message, response?.code))
                close()
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                trySend(GatewayEvent.ConnectionClosed(code, reason))
                close()
            }
        }
        val socket = httpClient.newWebSocket(request, listener)
        webSocket = socket
        awaitClose {
            socket.close(1000, "Android client closed")
            if (webSocket === socket) {
                webSocket = null
            }
        }
    }

    fun sendCommand(envelope: GatewayEnvelope): Boolean {
        return webSocket?.send(envelope.toJsonString()) == true
    }

    fun disconnect() {
        webSocket?.close(1000, "Android client disconnected")
        webSocket = null
    }

    /** Test-only view of the configured client so redirect and hostname-verification policy is verifiable. */
    internal fun httpClientForTest(): OkHttpClient = httpClient

    companion object {
        val JSON = "application/json; charset=utf-8".toMediaType()

        fun default(): MobileGatewayClient = MobileGatewayClient()

        fun pinnedTo(certificateDer: String?): MobileGatewayClient = MobileGatewayClient(certificateDer = certificateDer)

        internal fun through(tunnel: PublicRelayTunnel, certificateDer: String): MobileGatewayClient = MobileGatewayClient(
            httpClient = OkHttpClient.Builder()
                .proxy(Proxy.NO_PROXY)
                .socketFactory(tunnel.socketFactory)
                .retryOnConnectionFailure(false)
                .connectTimeout(PUBLIC_TLS_TIMEOUT_MILLIS.toLong(), TimeUnit.MILLISECONDS)
                .readTimeout(PUBLIC_TLS_TIMEOUT_MILLIS.toLong(), TimeUnit.MILLISECONDS)
                .pingInterval(5, TimeUnit.SECONDS)
                .build(),
            certificateDer = certificateDer,
            tunnelBaseUrl = tunnel.baseUrl,
        )
    }
}

private fun parseGatewayHealth(
    raw: String,
    appVersionHeader: String,
    serverVersionHeader: String,
): GatewayHealth {
    val data = JSONObject(raw).asApiData()
    val versionValue = data.optJSONObject("version")?.optString("version").orEmpty()
        .ifBlank { data.optString("version") }
    return GatewayHealth(
        status = data.optString("status", "ok"),
        appVersion = appVersionHeader.ifBlank { versionValue },
        serverVersion = serverVersionHeader.ifBlank { versionValue },
        protocolVersion = data.optString("protocol_version", MOBILE_GATEWAY_PROTOCOL_VERSION),
        pairingAllowed = data.optBoolean("pairing_allowed", false),
    )
}

internal class GatewayHttpException(val statusCode: Int) : IOException("HTTP $statusCode")

private fun Response.requireBody(): String {
    if (!isSuccessful) {
        // Remote error bodies may echo submitted tokens. Keep only the status code.
        throw GatewayHttpException(code)
    }
    return body?.string().orEmpty()
}

private fun String.endpoint(path: String): String {
    return GatewayTransportPolicy.requireSecureBaseUrl(this).toString().trimEnd('/') + "/" + path.trimStart('/')
}

private fun String.wsEndpoint(path: String): String {
    val http = endpoint(path)
    return when {
        http.startsWith("https://") -> "wss://" + http.removePrefix("https://")
        http.startsWith("http://") -> "ws://" + http.removePrefix("http://")
        else -> http
    }
}
