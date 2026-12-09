package com.willdeep.android.ui

import android.app.Application
import android.net.Uri
import android.os.SystemClock
import android.os.Build
import android.util.Base64
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.willdeep.android.BuildConfig
import com.willdeep.android.MobileAttentionActionRequest
import com.willdeep.android.MobileAttentionActions
import com.willdeep.android.MobileAttentionDecision
import com.willdeep.android.MobileAttentionNotifier
import com.willdeep.android.R
import com.willdeep.android.mobile.CertificateTrustAnchor
import com.willdeep.android.mobile.DeviceTokenStore
import com.willdeep.android.mobile.GatewayCapabilities
import com.willdeep.android.mobile.GatewayCapabilityOption
import com.willdeep.android.mobile.GatewayEnvelope
import com.willdeep.android.mobile.GatewayEvent
import com.willdeep.android.mobile.GatewayFile
import com.willdeep.android.mobile.GatewayHealth
import com.willdeep.android.mobile.GatewayHttpException
import com.willdeep.android.mobile.GatewayJob
import com.willdeep.android.mobile.GatewayMessage
import com.willdeep.android.mobile.GatewayQueuedMessage
import com.willdeep.android.mobile.GatewaySession
import com.willdeep.android.mobile.GatewayWorkspace
import com.willdeep.android.mobile.GatewayWorktree
import com.willdeep.android.mobile.GatewayWorktreeFile
import com.willdeep.android.mobile.InvalidPairingPayloadException
import com.willdeep.android.mobile.MOBILE_GATEWAY_PROTOCOL_VERSION
import com.willdeep.android.mobile.MobileGatewayClient
import com.willdeep.android.mobile.MuseTermTabsOperation
import com.willdeep.android.mobile.MuseTermTabsPayload
import com.willdeep.android.mobile.PatchDiff
import com.willdeep.android.mobile.PatchProposal
import com.willdeep.android.mobile.PairingPayload
import com.willdeep.android.mobile.PendingMessageSend
import com.willdeep.android.mobile.PendingToolApproval
import com.willdeep.android.mobile.PublicRelayRoute
import com.willdeep.android.mobile.PublicRelayPairing
import com.willdeep.android.mobile.PublicRelayTunnel
import com.willdeep.android.mobile.ReconnectPolicy
import com.willdeep.android.mobile.withPublicRelayTunnel
import com.willdeep.android.mobile.reportedComputerPlatform
import com.willdeep.android.mobile.LAN_CREATE_OPERATION
import com.willdeep.android.mobile.restrictedLanCreateEnvelope
import com.willdeep.android.mobile.restrictedLanCreateStatusEnvelope
import com.willdeep.android.mobile.restrictedLanSendEnvelope
import com.willdeep.android.mobile.restrictedLanStatusEnvelope
import com.willdeep.android.mobile.StoredGatewayCredential
import com.willdeep.android.push.MobilePushManager
import com.willdeep.android.push.MobilePushTokenStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.util.UUID

private const val LAST_RESPONSE_PERSIST_INTERVAL_MILLIS = 60_000L
private const val LAN_CREATE_REPLY_TIMEOUT_MILLIS = 5_000L
// Include the Mac CLI's 35-second list budget plus 10 seconds of transport margin.
internal const val TAB_LIST_REPLY_TIMEOUT_MILLIS = 45_000L
// Include the Mac CLI's 60-second create budget plus 15 seconds of transport margin.
internal const val TAB_CREATE_REPLY_TIMEOUT_MILLIS = 75_000L

internal fun lanCreateReplyTimeoutMillis(state: MobileGatewayUiState): Long =
    if (state.isMuseTermControl && state.museTermControl.tabsDirectory.isSupported) {
        TAB_CREATE_REPLY_TIMEOUT_MILLIS
    } else {
        LAN_CREATE_REPLY_TIMEOUT_MILLIS
    }

enum class ConnectionStatus {
    Idle,
    Pairing,
    Connecting,
    AwaitingDesktop,
    Reconnecting,
    Connected,
    Disconnected,
    Error,
}

data class RemoteMacSummary(
    val id: String,
    val name: String,
    val lastDesktopResponseAtEpochMillis: Long = 0L,
    val isSelected: Boolean = false,
    val originalName: String = name,
    val alias: String = "",
    val computerPlatform: String = "",
    val isMuseTerm: Boolean = false,
)

data class GatewayLogLine(
    val kind: String,
    val text: String,
)

enum class MobileCommandState {
    Pending,
    Accepted,
    Failed,
}

data class ImageAttachment(
    val uri: Uri,
    val mimeType: String?,
    val approxBytes: Long?,
)

enum class ApprovalMode {
    AskEveryTime,
    SmartApproval,
    WorkspaceWritable,
    FullAccess,
}

data class MobileCapabilityOption(
    val id: String,
    val title: String,
    val subtitle: String? = null,
    val isActive: Boolean = false,
)

data class MobileCommandStatus(
    val id: String,
    val type: String,
    val state: MobileCommandState,
    val detail: String = "",
)

data class MobileGatewayUiState(
    val pairingPayloadText: String = "",
    val deviceName: String = Build.MODEL ?: "Android Device",
    val baseUrl: String = "",
    val fallbackBaseUrls: List<String> = emptyList(),
    val desktopName: String = "",
    val protocolVersion: String = "",
    val gatewayServerVersion: String = "",
    val pairingAllowed: Boolean? = null,
    val isCheckingGateway: Boolean = false,
    val gatewayLatencyMillis: Long? = null,
    val isPaired: Boolean = false,
    val pairedMacs: List<RemoteMacSummary> = emptyList(),
    val selectedMacId: String? = null,
    val isTransportConnected: Boolean = false,
    val lastDesktopResponseAtEpochMillis: Long = 0L,
    val desktopResponseAgeMillis: Long = 0L,
    val status: ConnectionStatus = ConnectionStatus.Idle,
    val errorMessage: String? = null,
    val reconnectAttempt: Int = 0,
    val reconnectDelayMillis: Long = 0,
    val filePathText: String = "",
    val loadedFile: GatewayFile? = null,
    val sessions: List<GatewaySession> = emptyList(),
    val selectedSessionId: String? = null,
    val messageText: String = "",
    val preferredWorkspacePath: String = "",
    val workspaces: List<GatewayWorkspace> = emptyList(),
    val isLoadingWorkspaces: Boolean = false,
    val workspacePickerVisible: Boolean = false,
    val workspacePickerError: String? = null,
    val recentWorkspacePaths: List<String> = emptyList(),
    val pendingTools: List<PendingToolApproval> = emptyList(),
    val toolAnswers: Map<String, String> = emptyMap(),
    val toolConfirmations: Map<String, String> = emptyMap(),
    val patchProposals: List<PatchProposal> = emptyList(),
    val patchDiffs: Map<String, PatchDiff> = emptyMap(),
    val jobs: List<GatewayJob> = emptyList(),
    val queuedMessages: List<GatewayQueuedMessage> = emptyList(),
    val queueEdit: QueueEditState? = null,
    val conversationMessages: List<GatewayMessage> = emptyList(),
    val worktree: GatewayWorktree? = null,
    val commandStatuses: List<MobileCommandStatus> = emptyList(),
    val logLines: List<GatewayLogLine> = emptyList(),
    val attachments: List<ImageAttachment> = emptyList(),
    val approvalMode: ApprovalMode = ApprovalMode.SmartApproval,
    val approvalModeReported: Boolean = false,
    val availableApprovalModes: List<ApprovalMode> = ApprovalMode.entries,
    val supportsConfiguration: Boolean = false,
    val capabilitiesLoaded: Boolean = false,
    val modelsStatus: String? = null,
    val isReadOnlyWorkspace: Boolean = false,
    val isRestrictedLan: Boolean = false,
    val isPublicRelay: Boolean = false,
    val isPairingPublicRelay: Boolean = false,
    val museTermControl: MuseTermControlState = MuseTermControlState(),
    val canSend: Boolean = false,
    val canCreate: Boolean = false,
    val lanActiveSessionId: String? = null,
    val lanSelectionCommandId: String? = null,
    val lanHistories: Map<String, List<GatewayMessage>> = emptyMap(),
    val lanDrafts: Map<String, String> = emptyMap(),
    val pendingSend: PendingMessageSend? = null,
    val pendingLanCreateId: String? = null,
    val confirmedLanCreateSessionId: String? = null,
    val lanCreateNotice: LanCreateNotice? = null,
    val pendingSessionSelectionId: String? = null,
    val pendingSessionCreateId: String? = null,
    val createdSessionId: String? = null,
    val providerOptions: List<MobileCapabilityOption> = emptyList(),
    val modelOptions: List<MobileCapabilityOption> = emptyList(),
    val skillOptions: List<MobileCapabilityOption> = emptyList(),
    val expertOptions: List<MobileCapabilityOption> = emptyList(),
    val pluginOptions: List<MobileCapabilityOption> = emptyList(),
    val selectedProviderId: String = "",
    val selectedModelId: String = "",
    val selectedSkillIds: Set<String> = emptySet(),
    val selectedExpertIds: Set<String> = emptySet(),
    val selectedPluginIds: Set<String> = emptySet(),
)

internal data class GatewayHealthTarget(
    val baseUrl: String,
    val fallbackBaseUrls: List<String> = emptyList(),
    val desktopName: String,
    val protocolVersion: String,
    val requiresPairingAllowed: Boolean,
)

private data class ReachableGateway(
    val baseUrl: String,
    val health: GatewayHealth,
)

class MobileGatewayViewModel(application: Application) : AndroidViewModel(application) {
    private val tokenStore = DeviceTokenStore(application)
    private var client: MobileGatewayClient = MobileGatewayClient.default()
    private var clientKey: String? = null
    private val attentionNotifier = MobileAttentionNotifier(application)
    private var socketJob: Job? = null
    private var pairingJob: Job? = null
    private var healthJob: Job? = null
    private var lanCreateReplyJob: Job? = null
    private var tabsReplyJob: Job? = null
    private var lanSnapshotReceived = false
    private var reconnectRequested = false
    private var heartbeatJob: Job? = null
    private var lastDesktopEventAtMillis: Long = 0L
    private var transportConnectedAtMillis: Long = 0L
    private var lastPersistedDesktopResponseAtEpochMillis: Long = 0L
    private var manuallyDisconnected = false
    private var pendingAttentionActions: List<MobileAttentionActionRequest> = emptyList()
    private var requestedAttentionSessionId: String? = null
    private var lastRegisteredRemotePushClientId: String? = null
    private val notifiedToolApprovalIds = mutableSetOf<String>()
    private val notifiedPatchProposalIds = mutableSetOf<String>()

    private val _state = MutableStateFlow(MobileGatewayUiState())
    val state: StateFlow<MobileGatewayUiState> = _state.asStateFlow()

    init {
        tokenStore.load()?.let { credential ->
            applySelectedCredential(credential)
            resumeConnectionIfAppropriate()
        }
    }

    fun updatePairingPayload(value: String) {
        _state.update {
            it.copy(
                pairingPayloadText = value,
                gatewayServerVersion = "",
                pairingAllowed = null,
            )
        }
    }

    fun loadPairingPayloadFromQr(value: String) {
        _state.update {
            it.copy(
                pairingPayloadText = value,
                logLines = it.logLines.append(
                    GatewayLogLine(
                        "ack",
                        getApplication<Application>().getString(R.string.qr_scanner_payload_loaded),
                    )
                ),
            )
        }
    }

    fun updateDeviceName(value: String) {
        _state.update { it.copy(deviceName = value) }
    }

    fun updateMessage(value: String) {
        _state.update { current ->
            if (!current.isRestrictedLan) return@update current.copy(messageText = value)
            val sessionId = current.selectedSessionId ?: return@update current
            current.updateLanDraft(sessionId, value)
        }
    }

    fun importSharedMessage(value: String) {
        val text = value.trim()
        if (text.isBlank()) return
        _state.update {
            val nextMessage = if (it.messageText.isBlank()) {
                text
            } else {
                it.messageText.trimEnd() + "\n\n" + text
            }
            val updated = if (it.isRestrictedLan && it.selectedSessionId != null) {
                it.updateLanDraft(it.selectedSessionId, nextMessage)
            } else {
                it.copy(messageText = nextMessage)
            }
            updated.copy(
                logLines = updated.logLines.append(
                    GatewayLogLine(
                        "ack",
                        getApplication<Application>().getString(R.string.shared_message_loaded_log),
                    )
                ),
            )
        }
    }

    fun updateFilePath(value: String) {
        _state.update { it.copy(filePathText = value) }
    }

    fun updatePreferredWorkspacePath(value: String) {
        _state.update { it.copy(preferredWorkspacePath = value) }
    }

    fun updateToolAnswer(approvalId: String, value: String) {
        _state.update {
            it.copy(toolAnswers = it.toolAnswers + (approvalId to value))
        }
    }

    fun updateToolConfirmation(approvalId: String, value: String) {
        _state.update {
            it.copy(toolConfirmations = it.toolConfirmations + (approvalId to value))
        }
    }

    fun handleAttentionAction(request: MobileAttentionActionRequest) {
        // A LAN-restricted host never grants approvals or patches. Never queue a notification
        // decision for it, so a stale notification cannot execute an action against that host.
        if (state.value.isRestrictedLan) {
            if (request.isDecision()) cancelAttentionNotification(request)
            return
        }
        request.sessionId?.let { sessionId ->
            requestedAttentionSessionId = sessionId
            _state.update { it.clearCapabilities().copy(selectedSessionId = sessionId) }
            if (state.value.status == ConnectionStatus.Connected) {
                send(GatewayEnvelope(type = "session.select", sessionId = sessionId))
                requestedAttentionSessionId = null
            }
        }
        if (request.isDecision()) {
            cancelAttentionNotification(request)
            pendingAttentionActions = (pendingAttentionActions.filterNot { it.sameAttentionTarget(request) } + request)
            flushPendingAttentionActions()
        } else if (state.value.isPaired && state.value.status != ConnectionStatus.Connected) {
            resumeConnectionIfAppropriate()
        }
    }

    fun scanAndPair(payload: String) {
        loadPairingPayloadFromQr(payload)
        pair()
    }

    fun pair() {
        val current = state.value
        pairingJob?.cancel()
        val isPublicCode = current.pairingPayloadText.trim().startsWith(PublicRelayPairing.PREFIX)
        _state.update {
            it.copy(status = ConnectionStatus.Pairing, errorMessage = null, isPairingPublicRelay = isPublicCode)
        }
        pairingJob = viewModelScope.launch {
            runCatching {
                val payload = parsePairingPayload(current.pairingPayloadText)
                ensurePairingPayloadUsable(payload)
                val route = payload.publicRelay
                val credential = when {
                    route != null -> withPublicGateway(route) { tunnel ->
                        pairRestrictedLan(resolveCompactCertificate(payload, tunnel), current.deviceName, tunnel)
                    }
                    payload.hasRelay() -> {
                        StoredGatewayCredential(
                            baseUrl = payload.relayBaseUrl.orEmpty(),
                            fallbackBaseUrls = emptyList(),
                            deviceToken = payload.relayToken.orEmpty(),
                            desktopName = payload.desktopName,
                            computerPlatform = reportedComputerPlatform(payload.desktopName),
                            protocolVersion = payload.protocolVersion,
                            relayRoom = payload.relayRoom,
                        )
                    }
                    payload.isLanPinned() -> pairRestrictedLan(resolveCompactCertificate(payload), current.deviceName)
                    else -> {
                        // Plain secured (HTTPS) LAN without a scanned certificate anchor.
                        val reachable = checkFirstReachableHealth(payload.baseUrl, payload.fallbackBaseUrls)
                        val health = reachable.health
                        updateGatewayHealth(payload, health)
                        ensureCompatibleGateway(health)
                        val claim = MobileGatewayClient.default()
                            .claimPairing(payload.copy(baseUrl = reachable.baseUrl), current.deviceName)
                        StoredGatewayCredential(
                            baseUrl = payload.baseUrl,
                            fallbackBaseUrls = payload.fallbackBaseUrls,
                            deviceToken = claim.deviceToken,
                            desktopName = payload.desktopName,
                            computerPlatform = reportedComputerPlatform(payload.desktopName),
                            protocolVersion = claim.protocolVersion,
                        )
                    }
                }
                currentCoroutineContext().ensureActive()
                tokenStore.save(credential)
                tokenStore.load() ?: credential
            }.onSuccess { credential ->
                healthJob?.cancel()
                socketJob?.cancel()
                client.disconnect()
                applySelectedCredential(credential, openControlAfterPairing = true)
                _state.update { it.copy(pairingPayloadText = "") }
                connect()
            }.onFailure { error ->
                if (error is CancellationException) throw error
                currentCoroutineContext().ensureActive()
                _state.update {
                    it.copy(
                        status = ConnectionStatus.Error,
                        isPairingPublicRelay = false,
                        errorMessage = if (error is IOException && isPublicCode) {
                            getApplication<Application>().getString(R.string.error_public_relay_unavailable)
                        } else {
                            error.message
                        },
                    )
                }
            }
        }
    }

    private suspend fun pairRestrictedLan(
        payload: PairingPayload,
        deviceName: String,
        tunnel: PublicRelayTunnel? = null,
    ): StoredGatewayCredential {
        val certificate = payload.certificateDer
        if (certificate.isNullOrBlank()) {
            throw IllegalStateException(
                getApplication<Application>().getString(R.string.error_lan_certificate_missing)
            )
        }
        if (payload.fallbackBaseUrls.isNotEmpty() || payload.hasRelay()) {
            throw IllegalStateException(
                getApplication<Application>().getString(R.string.error_lan_relay_forbidden)
            )
        }
        val lanClient = if (tunnel == null) MobileGatewayClient.pinnedTo(certificate)
        else MobileGatewayClient.through(tunnel, certificate)
        val gatewayUrl = tunnel?.baseUrl ?: payload.baseUrl
        val health = lanClient.checkHealth(gatewayUrl)
        updateGatewayHealth(healthTarget(payload, tunnel), health)
        ensureCompatibleGateway(health, isLanPairing = true)
        val claim = try {
            lanClient.claimPairing(payload.copy(baseUrl = gatewayUrl), deviceName)
        } catch (error: GatewayHttpException) {
            if (error.statusCode == HttpURLConnection.HTTP_UNAUTHORIZED) throw invalidatedLanPairing()
            throw error
        }
        return StoredGatewayCredential(
            baseUrl = payload.baseUrl,
            fallbackBaseUrls = emptyList(),
            deviceToken = claim.deviceToken,
            desktopName = payload.desktopName,
            computerPlatform = reportedComputerPlatform(payload.desktopName),
            protocolVersion = claim.protocolVersion,
            certificateDer = certificate,
            publicRelay = payload.publicRelay,
        )
    }

    private suspend fun probePairingHealth(payload: PairingPayload, tunnel: PublicRelayTunnel? = null): GatewayHealth {
        val certificate = payload.certificateDer
        return when {
            tunnel != null && certificate != null -> MobileGatewayClient.through(tunnel, certificate).checkHealth(tunnel.baseUrl)
            certificate != null -> MobileGatewayClient.pinnedTo(certificate).checkHealth(payload.baseUrl)
            else -> checkFirstReachableHealth(payload.baseUrl, payload.fallbackBaseUrls).health
        }
    }

    private fun healthTarget(payload: PairingPayload, tunnel: PublicRelayTunnel? = null) = GatewayHealthTarget(
        baseUrl = tunnel?.baseUrl ?: payload.baseUrl,
        fallbackBaseUrls = payload.fallbackBaseUrls,
        desktopName = payload.desktopName,
        protocolVersion = payload.protocolVersion,
        requiresPairingAllowed = true,
    )

    fun checkGatewayHealth() {
        healthJob?.cancel()
        healthJob = viewModelScope.launch {
            runCatching {
                _state.update { it.copy(isCheckingGateway = true, errorMessage = null) }
                val startedAtMillis = SystemClock.elapsedRealtime()
                val current = state.value
                val typedPayload = current.pairingPayloadText
                    .takeIf { it.isNotBlank() }
                    ?.let(::parsePairingPayload)
                    ?.also(::ensurePairingPayloadUsable)
                val (health, target) = when {
                    typedPayload == null -> {
                        val saved = tokenStore.load()
                        if (saved?.publicRelay != null) {
                            withPublicGateway(saved.publicRelay) { tunnel ->
                                val certificate = saved.certificateDer.orEmpty()
                                MobileGatewayClient.through(tunnel, certificate).checkHealth(tunnel.baseUrl) to
                                    GatewayHealthTarget(
                                        baseUrl = tunnel.baseUrl,
                                        desktopName = saved.displayName,
                                        protocolVersion = saved.protocolVersion,
                                        requiresPairingAllowed = false,
                                    )
                            }
                        } else {
                            val target = resolveGatewayHealthTarget(current)
                                ?: throw IllegalStateException(
                                    getApplication<Application>().getString(R.string.error_gateway_health_target_missing)
                                )
                            checkFirstReachableHealth(target.baseUrl, target.fallbackBaseUrls, savedHealthClient()).health to target
                        }
                    }
                    typedPayload.publicRelay != null -> withPublicGateway(typedPayload.publicRelay) { tunnel ->
                        val resolved = resolveCompactCertificate(typedPayload, tunnel)
                        probePairingHealth(resolved, tunnel) to healthTarget(resolved, tunnel)
                    }
                    else -> {
                        val resolved = resolveCompactCertificate(typedPayload)
                        probePairingHealth(resolved) to healthTarget(resolved)
                    }
                }
                updateGatewayHealth(target, health)
                ensureCompatibleGateway(
                    health,
                    requiresPairingAllowed = target.requiresPairingAllowed,
                    isLanPairing = typedPayload?.isLanPinned() == true,
                )
                health to (SystemClock.elapsedRealtime() - startedAtMillis)
            }.onSuccess { (health, latencyMillis) ->
                _state.update {
                    it.copy(
                        isCheckingGateway = false,
                        gatewayLatencyMillis = latencyMillis,
                        logLines = it.logLines.append(
                            GatewayLogLine(
                                "ack",
                                getApplication<Application>().getString(
                                    R.string.gateway_health_ok_log,
                                    health.serverVersion.ifBlank { health.appVersion },
                                ),
                            )
                        ),
                    )
                }
            }.onFailure { error ->
                if (error is CancellationException) throw error
                val isPublicCode = state.value.pairingPayloadText.trim().startsWith(PublicRelayPairing.PREFIX)
                _state.update {
                    it.copy(
                        isCheckingGateway = false,
                        status = ConnectionStatus.Error,
                        errorMessage = if (error is IOException && isPublicCode) {
                            getApplication<Application>().getString(R.string.error_public_relay_unavailable)
                        } else {
                            error.message
                        },
                    )
                }
            }
        }
    }

    fun connect() {
        val credential = tokenStore.load() ?: return
        manuallyDisconnected = false
        reconnectRequested = true
        stopHeartbeatMonitor()
        socketJob?.cancel()
        lastDesktopEventAtMillis = 0L
        transportConnectedAtMillis = 0L
        resetLanConnectionState()
        _state.update {
            it.copy(
                status = ConnectionStatus.Connecting,
                errorMessage = null,
                baseUrl = credential.baseUrl,
                fallbackBaseUrls = credential.fallbackBaseUrls,
                desktopName = credential.displayName,
                protocolVersion = credential.protocolVersion,
                isPaired = true,
                pairedMacs = tokenStore.loadAll().toRemoteMacSummaries(credential.id),
                selectedMacId = credential.id,
                isRestrictedLan = credential.isRestrictedLan,
                isPublicRelay = credential.publicRelay != null,
                isPairingPublicRelay = false,
                isTransportConnected = false,
                lastDesktopResponseAtEpochMillis = credential.lastDesktopResponseAtEpochMillis,
                desktopResponseAgeMillis = 0L,
                reconnectAttempt = 0,
                reconnectDelayMillis = 0,
            )
        }
        socketJob = viewModelScope.launch {
            runConnectionLoop()
        }
    }

    private suspend fun runConnectionLoop() {
        var attempt = 0
        while (reconnectRequested) {
            val credential = tokenStore.load() ?: return
            var terminalRequiresRePair = false
            var terminalMessage: String? = null
            val route = credential.publicRelay
            val endpoints = if (route != null) listOf("") else credential.connectionBaseUrls()
            if (endpoints.isEmpty()) {
                reconnectRequested = false
                _state.update { it.copy(
                    status = ConnectionStatus.Disconnected,
                    isTransportConnected = false,
                    errorMessage = getApplication<Application>().getString(R.string.error_gateway_secure_transport_required),
                ) }
                return
            }
            for (endpoint in endpoints) {
                if (!reconnectRequested) return
                _state.update {
                    it.copy(
                        status = if (attempt == 0) ConnectionStatus.Connecting else ConnectionStatus.Reconnecting,
                        errorMessage = null,
                        baseUrl = endpoint,
                        isRestrictedLan = credential.isRestrictedLan,
                        isPublicRelay = credential.publicRelay != null,
                        canSend = false,
                        fallbackBaseUrls = credential.fallbackBaseUrls,
                        desktopName = credential.displayName,
                        protocolVersion = credential.protocolVersion,
                        isPaired = true,
                        selectedMacId = credential.id,
                        isTransportConnected = false,
                        reconnectAttempt = attempt,
                        reconnectDelayMillis = if (attempt == 0) 0 else ReconnectPolicy.delayMillisForAttempt(attempt),
                    )
                }
                val collectEvents: suspend (MobileGatewayClient, String) -> Unit = { socketClient, url ->
                    socketClient.connect(url, credential.deviceToken, credential.relayRoom).collect { event ->
                        currentCoroutineContext().ensureActive()
                        if (!state.value.isCurrentGatewayHost(credential.id) || client !== socketClient) return@collect
                        when (event) {
                            GatewayEvent.Connected -> {
                                attempt = 0
                                handleGatewayEvent(event)
                            }
                            is GatewayEvent.ConnectionFailed -> {
                                terminalMessage = if (route != null && event.message.isBlank()) {
                                    getApplication<Application>().getString(R.string.error_public_relay_unavailable)
                                } else {
                                    event.message
                                }
                                terminalRequiresRePair =
                                    ReconnectPolicy.isAuthenticationRejected(event.httpCode, event.message)
                                handleGatewayEvent(event)
                            }
                            is GatewayEvent.ConnectionClosed -> {
                                terminalMessage = event.reason
                                handleGatewayEvent(event)
                            }
                            else -> handleGatewayEvent(event)
                        }
                    }
                }
                if (route != null) {
                    val certificate = credential.certificateDer?.takeIf { it.isNotBlank() } ?: return
                    withPublicGateway(route) { tunnel ->
                        val socketClient = MobileGatewayClient.through(tunnel, certificate)
                        client = socketClient
                        clientKey = null
                        try {
                            collectEvents(socketClient, tunnel.baseUrl)
                        } finally {
                            if (client === socketClient) {
                                client = MobileGatewayClient.default()
                                clientKey = null
                            }
                        }
                    }
                } else {
                    val socketClient = clientForCertificate(credential.certificateDer)
                    collectEvents(socketClient, endpoint)
                }

                if (terminalRequiresRePair || !reconnectRequested) {
                    break
                }
            }

            if (!reconnectRequested) {
                return
            }
            if (terminalRequiresRePair) {
                handleAuthenticationRejected()
                return
            }

            attempt += 1
            if (!ReconnectPolicy.shouldRetry(attempt)) {
                reconnectRequested = false
                _state.update {
                    it.copy(
                        status = ConnectionStatus.Disconnected,
                        isTransportConnected = false,
                        errorMessage = getApplication<Application>().getString(R.string.error_reconnect_exhausted),
                        reconnectAttempt = attempt,
                        reconnectDelayMillis = 0,
                    )
                }
                return
            }

            val delayMillis = ReconnectPolicy.delayMillisForAttempt(attempt)
            _state.update {
                it.copy(
                status = ConnectionStatus.Reconnecting,
                isTransportConnected = false,
                errorMessage = terminalMessage,
                    reconnectAttempt = attempt,
                    reconnectDelayMillis = delayMillis,
                )
            }
            delay(delayMillis)
        }
    }

    fun disconnect() {
        persistSelectedMacLastResponse()
        manuallyDisconnected = true
        reconnectRequested = false
        stopHeartbeatMonitor()
        socketJob?.cancel()
        socketJob = null
        client.disconnect()
        resetLanConnectionState()
        _state.update {
            it.copy(
                status = ConnectionStatus.Disconnected,
                isTransportConnected = false,
                reconnectAttempt = 0,
                reconnectDelayMillis = 0,
            )
        }
    }

    fun forgetToken() {
        val selectedId = state.value.selectedMacId
        pairingJob?.cancel()
        healthJob?.cancel()
        manuallyDisconnected = true
        reconnectRequested = false
        stopHeartbeatMonitor()
        socketJob?.cancel()
        socketJob = null
        client.disconnect()
        resetLanConnectionState()
        // A revoked pairing removes only this host; its pending draft must not linger after the host is gone.
        selectedId?.let { tokenStore.clearPendingSend(it) }
        val nextCredential = selectedId?.let(tokenStore::remove)
        if (nextCredential == null) {
            _state.update {
                MobileGatewayUiState(
                    deviceName = it.deviceName,
                    pairingPayloadText = it.pairingPayloadText,
                )
            }
            return
        }
        manuallyDisconnected = false
        applySelectedCredential(nextCredential)
        connect()
    }

    fun updateRemoteComputerIdentity(credentialId: String, alias: String, platform: String) {
        tokenStore.updateIdentity(credentialId, alias, platform)
        val credentials = tokenStore.loadAll()
        _state.update { current ->
            current.copy(
                pairedMacs = credentials.toRemoteMacSummaries(current.selectedMacId),
                desktopName = credentials.firstOrNull { it.id == current.selectedMacId }?.displayName
                    ?: current.desktopName,
            )
        }
    }

    fun selectRemoteMac(credentialId: String) {
        if (credentialId == state.value.selectedMacId) return
        val credential = tokenStore.select(credentialId) ?: return
        pairingJob?.cancel()
        healthJob?.cancel()
        persistSelectedMacLastResponse()
        reconnectRequested = false
        stopHeartbeatMonitor()
        socketJob?.cancel()
        socketJob = null
        client.disconnect()
        manuallyDisconnected = false
        applySelectedCredential(credential)
        connect()
    }

    fun refreshSessions() {
        send(GatewayEnvelope(type = "session.list"))
    }

    fun resumeConnectionIfAppropriate() {
        if (MobileGatewayConnectionPolicy.shouldAutoResume(
                isPaired = state.value.isPaired,
                status = state.value.status,
                manuallyDisconnected = manuallyDisconnected,
            )
        ) {
            connect()
        }
    }

    fun openWorkspacePicker() {
        if (state.value.isRestrictedLan) return
        if (state.value.status != ConnectionStatus.Connected) {
            connect()
        }
        _state.update {
            it.copy(
                workspacePickerVisible = true,
                workspacePickerError = null,
                isLoadingWorkspaces = true,
            )
        }
        requestWorkspaces()
    }

    fun closeWorkspacePicker() {
        _state.update {
            it.copy(
                workspacePickerVisible = false,
                workspacePickerError = null,
                isLoadingWorkspaces = false,
            )
        }
    }

    fun requestWorkspaces() {
        val sent = send(GatewayEnvelope(type = "workspace.list"))
        if (!sent) {
            _state.update {
                it.copy(
                    isLoadingWorkspaces = false,
                    workspacePickerError = getApplication<Application>().getString(
                        R.string.error_websocket_not_connected,
                    ),
                )
            }
        }
    }

    fun requestCapabilities() {
        // A LAN-restricted host grants no configuration; never probe capabilities for it.
        if (state.value.isRestrictedLan) return
        send(GatewayEnvelope(type = "capabilities.get", sessionId = state.value.selectedSessionId))
    }

    private fun handleUnsupportedCommand(event: GatewayEvent.Error, commandType: String) {
        if (commandType in OPTIONAL_GATEWAY_COMMANDS) {
            _state.update {
                it.copy(
                    commandStatuses = it.commandStatuses.filterNot { status ->
                        status.id == event.commandId || status.type == commandType
                    },
                )
            }
            return
        }
        val notice = getApplication<Application>().getString(R.string.error_desktop_command_unsupported)
        _state.update {
            it.copy(
                isLoadingWorkspaces = if (commandType == "workspace.list") false else it.isLoadingWorkspaces,
                workspacePickerError = if (commandType == "workspace.list") notice else it.workspacePickerError,
                commandStatuses = it.commandStatuses.markCommandFailed(
                    commandId = event.commandId,
                    message = notice,
                ),
                logLines = it.logLines.append(GatewayLogLine("error", event.message)),
            )
        }
    }

    private fun noteDesktopEventReceived() {
        val elapsedRealtime = SystemClock.elapsedRealtime()
        val epochMillis = System.currentTimeMillis()
        lastDesktopEventAtMillis = elapsedRealtime
        val selectedId = state.value.selectedMacId
        _state.update { current ->
            current.copy(
                status = ConnectionStatus.Connected,
                isTransportConnected = true,
                lastDesktopResponseAtEpochMillis = epochMillis,
                desktopResponseAgeMillis = 0L,
                errorMessage = null,
                reconnectAttempt = 0,
                reconnectDelayMillis = 0,
                pairedMacs = current.pairedMacs.map { mac ->
                    if (mac.id == selectedId) {
                        mac.copy(lastDesktopResponseAtEpochMillis = epochMillis)
                    } else {
                        mac
                    }
                },
            )
        }
        if (
            selectedId != null &&
            epochMillis - lastPersistedDesktopResponseAtEpochMillis >= LAST_RESPONSE_PERSIST_INTERVAL_MILLIS
        ) {
            tokenStore.updateLastDesktopResponse(selectedId, epochMillis)
            lastPersistedDesktopResponseAtEpochMillis = epochMillis
        }
    }

    private fun startHeartbeatMonitor() {
        stopHeartbeatMonitor()
        transportConnectedAtMillis = SystemClock.elapsedRealtime()
        lastDesktopEventAtMillis = 0L
        heartbeatJob = viewModelScope.launch {
            while (reconnectRequested) {
                delay(ReconnectPolicy.HEARTBEAT_INTERVAL_MILLIS)
                if (!reconnectRequested) return@launch
                if (!state.value.isTransportConnected) continue

                val now = SystemClock.elapsedRealtime()
                val responseReference = lastDesktopEventAtMillis.takeIf { it > 0L }
                    ?: transportConnectedAtMillis
                val responseAgeMillis = (now - responseReference).coerceAtLeast(0L)
                _state.update { it.copy(desktopResponseAgeMillis = responseAgeMillis) }
                if (ReconnectPolicy.isHeartbeatExpired(now, responseReference)) {
                    if (state.value.status != ConnectionStatus.Reconnecting) {
                        markDesktopHeartbeatTimedOut()
                    }
                }

                val sent = client.sendCommand(GatewayEnvelope(type = "session.list"))
                if (!sent) {
                    markDesktopHeartbeatTimedOut()
                    client.disconnect()
                    return@launch
                }
            }
        }
    }

    private fun stopHeartbeatMonitor() {
        heartbeatJob?.cancel()
        heartbeatJob = null
    }

    private fun markDesktopHeartbeatTimedOut() {
        val message = getApplication<Application>().getString(R.string.error_desktop_heartbeat_timeout)
        _state.update {
            it.withTabsDirectory(it.museTermControl.tabsDirectory.onDisconnect()).copy(
                status = ConnectionStatus.Reconnecting,
                isTransportConnected = true,
                errorMessage = message,
                logLines = it.logLines.append(
                    GatewayLogLine(
                        "error",
                        message,
                    )
                ),
            )
        }
    }

    private fun persistSelectedMacLastResponse() {
        val selectedId = state.value.selectedMacId ?: return
        val responseAt = state.value.lastDesktopResponseAtEpochMillis
        if (responseAt <= 0L) return
        tokenStore.updateLastDesktopResponse(selectedId, responseAt)
        lastPersistedDesktopResponseAtEpochMillis = responseAt
    }

    private fun applySelectedCredential(credential: StoredGatewayCredential, openControlAfterPairing: Boolean = false) {
        resetLanConnectionState()
        pendingAttentionActions.forEach(::cancelAttentionNotification)
        pendingAttentionActions = emptyList()
        requestedAttentionSessionId = null
        val credentials = tokenStore.loadAll()
        lastDesktopEventAtMillis = 0L
        transportConnectedAtMillis = 0L
        lastPersistedDesktopResponseAtEpochMillis = credential.lastDesktopResponseAtEpochMillis
        val restoredPending = if (credential.isRestrictedLan) tokenStore.loadPendingSend(credential.id) else null
        _state.update { current ->
            current.withSelectedGatewayHost(credential.id, openControlAfterPairing).clearCapabilities().copy(
                baseUrl = credential.baseUrl,
                fallbackBaseUrls = credential.fallbackBaseUrls,
                desktopName = credential.displayName,
                protocolVersion = credential.protocolVersion,
                isPaired = true,
                pairedMacs = credentials.toRemoteMacSummaries(credential.id),
                isTransportConnected = false,
                isCheckingGateway = false,
                lastDesktopResponseAtEpochMillis = credential.lastDesktopResponseAtEpochMillis,
                desktopResponseAgeMillis = 0L,
                status = ConnectionStatus.Disconnected,
                errorMessage = null,
                sessions = emptyList(),
                selectedSessionId = null,
                pendingSessionSelectionId = null,
                pendingSessionCreateId = null,
                createdSessionId = null,
                workspaces = emptyList(),
                pendingTools = emptyList(),
                toolAnswers = emptyMap(),
                toolConfirmations = emptyMap(),
                patchProposals = emptyList(),
                patchDiffs = emptyMap(),
                jobs = emptyList(),
                queuedMessages = emptyList(),
                queueEdit = null,
                conversationMessages = emptyList(),
                worktree = null,
                commandStatuses = emptyList(),
                attachments = emptyList(),
                isRestrictedLan = credential.isRestrictedLan,
                isPublicRelay = credential.publicRelay != null,
                canSend = false,
                canCreate = false,
                lanActiveSessionId = null,
                lanSelectionCommandId = null,
                lanHistories = emptyMap(),
                lanDrafts = restoredPending?.sessionId?.let { mapOf(it to restoredPending.text) }.orEmpty(),
                pendingSend = restoredPending,
                pendingLanCreateId = tokenStore.loadPendingCreate(credential.id).takeIf { credential.isRestrictedLan },
                confirmedLanCreateSessionId = null,
                lanCreateNotice = null,
                messageText = "",
                workspacePickerVisible = false,
                workspacePickerError = null,
                isLoadingWorkspaces = false,
            )
        }
    }

    fun createSession(workspacePath: String): Boolean {
        if (state.value.isRestrictedLan) return false
        if (state.value.pendingSessionCreateId != null) return false
        val path = workspacePath.trim()
        if (path.isEmpty()) {
            _state.update {
                it.copy(
                    workspacePickerError = getApplication<Application>().getString(
                        R.string.error_workspace_required,
                    ),
                )
            }
            return false
        }
        val payload = JSONObject().put("workspace_path", path)
        val envelope = GatewayEnvelope(type = "session.create", payload = payload)
        _state.update { it.copy(pendingSessionCreateId = envelope.id, createdSessionId = null) }
        if (!send(envelope)) {
            _state.update { it.copy(pendingSessionCreateId = null) }
            return false
        }
        _state.update {
            it.copy(
                preferredWorkspacePath = path,
                recentWorkspacePaths = (listOf(path) + it.recentWorkspacePaths.filter { existing -> existing != path }).take(8),
                workspacePickerVisible = false,
                workspacePickerError = null,
                isLoadingWorkspaces = false,
            )
        }
        return true
    }

    fun selectSession(sessionId: String): Boolean {
        if (state.value.isRestrictedLan) return selectLanSession(sessionId)
        _state.update { it.clearCapabilities().copy(selectedSessionId = sessionId, pendingSessionSelectionId = sessionId, preferredWorkspacePath = "") }
        send(GatewayEnvelope(type = "session.select", sessionId = sessionId))
        requestCapabilities()
        return true
    }

    private fun selectLanSession(sessionId: String): Boolean {
        val current = state.value
        val knownInSessions = current.sessions.any { it.id == sessionId }
        val knownInTabs = current.museTermControl.tabsDirectory.result?.tabs?.any { it.id == sessionId } == true
        if (!knownInSessions && !knownInTabs) return false
        val online = lanSnapshotReceived && current.status == ConnectionStatus.Connected
        if (!online || (current.lanActiveSessionId == sessionId && current.lanSelectionCommandId == null)) {
            _state.update { it.showLanSession(sessionId) }
            return true
        }
        if (current.pendingSessionSelectionId == sessionId) return true
        val envelope = GatewayEnvelope(type = "session.select", sessionId = sessionId)
        if (!client.sendCommand(envelope)) return false
        _state.update { it.showLanSession(sessionId, envelope.id) }
        return true
    }

    fun createLanSession() {
        val current = state.value
        val hostId = current.selectedMacId ?: return
        if (!current.isRestrictedLan || !current.canCreate || !lanSnapshotReceived ||
            current.status != ConnectionStatus.Connected || current.pendingLanCreateId != null
        ) return

        val requestId = UUID.randomUUID().toString()
        if (!tokenStore.savePendingCreate(hostId, requestId)) {
            _state.update { it.copy(lanCreateNotice = LanCreateNotice.StorageFailed) }
            return
        }
        _state.update {
            it.copy(pendingLanCreateId = requestId, lanCreateNotice = LanCreateNotice.Waiting, createdSessionId = null)
        }
        client.sendCommand(restrictedLanCreateEnvelope(requestId))
        val replyTimeout = lanCreateReplyTimeoutMillis(current)
        lanCreateReplyJob = viewModelScope.launch {
            delay(replyTimeout)
            checkLanCreation()
        }
    }

    fun checkLanCreation() {
        val current = state.value
        val requestId = current.pendingLanCreateId ?: return
        if (!current.isRestrictedLan || !lanSnapshotReceived || current.status != ConnectionStatus.Connected) return
        lanCreateReplyJob?.cancel()
        _state.update { it.copy(lanCreateNotice = LanCreateNotice.Waiting) }
        if (!client.sendCommand(restrictedLanCreateStatusEnvelope(requestId))) {
            showUnknownLanCreation()
            return
        }
        lanCreateReplyJob = viewModelScope.launch {
            delay(LAN_CREATE_REPLY_TIMEOUT_MILLIS)
            showUnknownLanCreation()
        }
    }

    private fun showUnknownLanCreation() {
        lanCreateReplyJob?.cancel()
        _state.update { it.copy(lanCreateNotice = LanCreateNotice.Unknown) }
    }

    private fun acceptLanCreation(requestId: String, sessionId: String) {
        if (state.value.pendingLanCreateId != requestId) return
        lanCreateReplyJob?.cancel()
        _state.update {
            it.acceptLanCreation(requestId, sessionId).copy(lanCreateNotice = LanCreateNotice.Accepted)
        }
        advanceLanCreation(afterSnapshot = false)
    }

    private fun advanceLanCreation(afterSnapshot: Boolean) {
        val current = state.value
        val sessionId = current.confirmedLanCreateSessionId ?: return
        val requestId = current.pendingLanCreateId ?: return
        if (current.canOpenCreatedLanSession()) {
            finishLanCreation(createdSessionId = sessionId)
        } else if (current.sessions.any { it.id == sessionId }) {
            lanCreateReplyJob?.cancel()
            selectLanSession(sessionId)
        } else if (lanCreateReplyJob?.isActive != true) {
            // The host confirmed the new chat but has not shared it yet. Keep the request scoped to
            // this host until the share arrives; a stale snapshot must not be taken as a rejection.
            scheduleLanShareTimeout(requestId, sessionId)
            if (!afterSnapshot) client.sendCommand(GatewayEnvelope(type = "session.list"))
        }
    }

    private fun scheduleLanShareTimeout(requestId: String, sessionId: String) {
        lanCreateReplyJob = viewModelScope.launch {
            delay(LAN_CREATE_REPLY_TIMEOUT_MILLIS)
            val current = state.value
            if (current.pendingLanCreateId == requestId &&
                current.confirmedLanCreateSessionId == sessionId &&
                current.sessions.none { it.id == sessionId }
            ) {
                finishLanCreation(notice = LanCreateNotice.Unavailable)
            }
        }
    }

    private fun finishLanCreation(notice: LanCreateNotice? = null, createdSessionId: String? = null) {
        lanCreateReplyJob?.cancel()
        state.value.selectedMacId?.let(tokenStore::clearPendingCreate)
        _state.update {
            it.copy(
                pendingLanCreateId = null,
                confirmedLanCreateSessionId = null,
                lanCreateNotice = notice,
                createdSessionId = createdSessionId,
            )
        }
    }

    fun consumeLanCreatedSession(sessionId: String) {
        _state.update {
            if (it.isRestrictedLan && it.createdSessionId == sessionId) it.copy(createdSessionId = null) else it
        }
    }

    internal fun consumeInitialControlSession(hostId: String, sessionId: String): Boolean {
        val current = state.value
        val consumed = current.consumeInitialControlSession(hostId, sessionId)
        return consumed !== current && _state.compareAndSet(current, consumed) &&
            current.status == ConnectionStatus.Connected && current.selectedSessionId == sessionId
    }

    fun refreshMuseTermTabs() = requestMuseTermTabs(MuseTermTabsOperation.List)

    fun createMuseTermTab() = requestMuseTermTabs(MuseTermTabsOperation.Create)

    private fun requestMuseTermTabs(operation: MuseTermTabsOperation) {
        val current = state.value
        if (!current.isMuseTermControl || !lanSnapshotReceived || !current.isTransportConnected ||
            current.status != ConnectionStatus.Connected
        ) return
        val directory = current.museTermControl.tabsDirectory
        val envelope = operation.envelope()
        val next = directory.begin(operation, envelope)
        if (next === directory || !_state.compareAndSet(current, current.withTabsDirectory(next))) return
        tabsReplyJob?.cancel()
        tabsReplyJob = null
        if (!client.sendCommand(envelope)) {
            completeMuseTermTabsRequest(envelope.id, null)
            return
        }
        tabsReplyJob = viewModelScope.launch {
            val timeout = when (operation) {
                MuseTermTabsOperation.List -> TAB_LIST_REPLY_TIMEOUT_MILLIS
                MuseTermTabsOperation.Create -> TAB_CREATE_REPLY_TIMEOUT_MILLIS
            }
            delay(timeout)
            completeMuseTermTabsRequest(envelope.id, null)
        }
    }

    private fun completeMuseTermTabsRequest(commandId: String, payload: MuseTermTabsPayload?): Boolean {
        val current = state.value
        val directory = current.museTermControl.tabsDirectory
        val next = directory.complete(commandId, payload)
        if (next === directory || !_state.compareAndSet(current, current.withTabsDirectory(next))) return false
        tabsReplyJob?.cancel()
        tabsReplyJob = null
        return true
    }

    private fun resetLanConnectionState() {
        lanSnapshotReceived = false
        lanCreateReplyJob?.cancel()
        tabsReplyJob?.cancel()
        tabsReplyJob = null
        _state.update {
            if (it.isRestrictedLan) it.copy(
                canSend = false,
                canCreate = false,
                museTermControl = it.museTermControl.copy(
                    initialSessionId = null,
                    supportsTerminalControl = false,
                    tabsDirectory = it.museTermControl.tabsDirectory.onDisconnect(),
                ),
                lanActiveSessionId = null,
                lanSelectionCommandId = null,
                pendingSessionSelectionId = null,
            ) else it
        }
    }

    fun addAttachment(uri: Uri) {
        if (state.value.isRestrictedLan) return
        val resolver = getApplication<Application>().contentResolver
        val mime = runCatching { resolver.getType(uri) }.getOrNull()
        val size = runCatching {
            resolver.openAssetFileDescriptor(uri, "r")?.use { it.length }
        }.getOrNull()
        _state.update {
            if (it.attachments.any { att -> att.uri == uri }) it
            else it.copy(attachments = it.attachments + ImageAttachment(uri, mime, size))
        }
    }

    fun removeAttachment(uri: Uri) {
        _state.update { it.copy(attachments = it.attachments.filterNot { att -> att.uri == uri }) }
    }

    fun updateApprovalMode(mode: ApprovalMode) {
        if (state.value.isReadOnlyWorkspace || mode !in state.value.availableApprovalModes) return
        _state.update { it.copy(approvalMode = mode, approvalModeReported = true) }
        configureSession(JSONObject().put("approval_mode", mode.gatewayValue()))
    }

    fun selectProvider(providerId: String) {
        _state.update {
            if (it.providerOptions.none { option -> option.id == providerId }) {
                it
            } else {
                it.copy(selectedProviderId = providerId)
            }
        }
        configureSession(JSONObject().put("provider_id", providerId))
    }

    fun selectModel(modelId: String) {
        _state.update {
            if (it.modelOptions.none { option -> option.id == modelId }) {
                it
            } else {
                it.copy(selectedModelId = modelId)
            }
        }
        configureSession(JSONObject().put("model", modelId))
    }

    fun toggleSkill(skillId: String) {
        _state.update {
            if (it.skillOptions.none { option -> option.id == skillId }) return@update it
            val next = if (skillId in it.selectedSkillIds) {
                it.selectedSkillIds - skillId
            } else {
                it.selectedSkillIds + skillId
            }
            it.copy(selectedSkillIds = next)
        }
        configureSession(JSONObject().put("skills", JSONArray(state.value.selectedSkillIds.toList())))
    }

    fun toggleExpert(expertId: String) {
        _state.update {
            if (it.expertOptions.none { option -> option.id == expertId }) return@update it
            val next = if (expertId in it.selectedExpertIds) {
                it.selectedExpertIds - expertId
            } else {
                it.selectedExpertIds + expertId
            }
            it.copy(selectedExpertIds = next)
        }
        configureSession(JSONObject().put("experts", JSONArray(state.value.selectedExpertIds.toList())))
    }

    fun togglePlugin(pluginId: String) {
        _state.update {
            if (it.pluginOptions.none { option -> option.id == pluginId }) return@update it
            val next = if (pluginId in it.selectedPluginIds) {
                it.selectedPluginIds - pluginId
            } else {
                it.selectedPluginIds + pluginId
            }
            it.copy(selectedPluginIds = next)
        }
        configureSession(JSONObject().put("plugins", JSONArray(state.value.selectedPluginIds.toList())))
    }

private fun configureSession(payload: JSONObject) {
    val current = state.value
    if (current.isRestrictedLan) return
    if (!current.supportsConfiguration || current.selectedSessionId == null) return
    send(GatewayEnvelope(type = "session.configure", sessionId = current.selectedSessionId, payload = payload))
}

    fun sendMessage() {
        val current = state.value
        if (current.isRestrictedLan) {
            sendRestrictedLanMessage(current)
            return
        }
        val text = current.messageText.trim()
        val attachments = current.attachments
        if (text.isEmpty() && attachments.isEmpty()) return

        val payload = JSONObject().put("text", text)
        val workspacePath = current.preferredWorkspacePath.trim().takeIf { it.isNotEmpty() }
        workspacePath?.let { payload.put("workspace_path", it) }
        if (current.approvalModeReported) payload.put("approval_mode", if (current.supportsConfiguration) current.approvalMode.gatewayValue() else current.approvalMode.legacyGatewayValue())
        current.selectedProviderId.trim().takeIf { it.isNotEmpty() }?.let { payload.put("provider_id", it) }
        current.selectedModelId.trim().takeIf { it.isNotEmpty() }?.let { payload.put("model", it) }
        if (current.selectedSkillIds.isNotEmpty()) {
            payload.put("skills", JSONArray(current.selectedSkillIds.toList()))
        }
        if (current.selectedExpertIds.isNotEmpty()) {
            payload.put("experts", JSONArray(current.selectedExpertIds.toList()))
        }
        if (current.selectedPluginIds.isNotEmpty()) {
            payload.put("plugins", JSONArray(current.selectedPluginIds.toList()))
        }

        if (attachments.isNotEmpty()) {
            val imagesArray = JSONArray()
            val resolver = getApplication<Application>().contentResolver
            attachments.forEach { att ->
                runCatching {
                    val bytes = resolver.openInputStream(att.uri)?.use { it.readBytes() }
                    if (bytes != null && bytes.isNotEmpty()) {
                        val mime = att.mimeType?.takeIf { it.startsWith("image/") } ?: "image/jpeg"
                        val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
                        imagesArray.put(
                            JSONObject()
                                .put("type", "image_url")
                                .put(
                                    "image_url",
                                    JSONObject().put("url", "data:$mime;base64,$b64"),
                                )
                        )
                    }
                }
            }
            if (imagesArray.length() > 0) {
                payload.put("images", imagesArray)
            }
        }

        val activeSession = current.sessions.firstOrNull { it.id == current.selectedSessionId }
        val shouldQueue = activeSession?.isResponding == true && current.selectedSessionId != null

        val envelope = composerMessageSubmission(
            sessionId = current.selectedSessionId,
            workspacePath = workspacePath,
            isResponding = activeSession?.isResponding == true,
            payload = payload,
        )
        val sent = send(envelope)
        if (!sent) return
        val logKind = if (shouldQueue) "mobile" else "mobile"
        val logText = if (shouldQueue) {
            getApplication<Application>().getString(R.string.queue_add_log)
        } else {
            text.ifBlank { "(image)" }
        }
        _state.update {
            it.copy(
                messageText = "",
                attachments = emptyList(),
                logLines = it.logLines.append(GatewayLogLine(logKind, logText)),
            )
        }
    }

    /**
 * Send a message to a LAN-restricted host. That host accepts only `message.send` with a text
 * payload carrying the original message verbatim (no trim). Sending through the WebSocket is
 * not acceptance: the composer text and a persistent request id are kept until the host ACKs
 * the matching request id, or a later request.status lookup resolves it. Nothing is auto-resent.
 */
private fun sendRestrictedLanMessage(current: MobileGatewayUiState) {
    if (!lanSnapshotReceived || current.status != ConnectionStatus.Connected || !current.canSend) return
    // Do not send a second copy while an earlier request is still unconfirmed; the host may have
    // accepted it even though the phone missed the ACK.
    if (current.pendingSend != null) return
    val text = current.messageText
    if (text.isBlank()) return
    val sessionId = current.lanActiveSessionId ?: return
    if (sessionId != current.selectedSessionId) return
    val requestId = UUID.randomUUID().toString()
    val envelope = restrictedLanSendEnvelope(
        requestId = requestId,
        sessionId = sessionId,
        text = text,
    )
    val pending = PendingMessageSend(
        requestId = requestId,
        sessionId = sessionId,
        text = text,
        sentAtEpochMillis = System.currentTimeMillis(),
    )
    tokenStore.savePendingSend(state.value.selectedMacId.orEmpty(), pending)
    _state.update {
        it.copy(
            pendingSend = pending,
            commandStatuses = it.commandStatuses.upsertCommandStatus(
                MobileCommandStatus(requestId, "message.send", MobileCommandState.Pending),
            ),
        )
    }
    val sent = client.sendCommand(envelope)
    if (!sent) {
        // Sending failed before the bytes left the phone: the draft and pending id stay ready so a
        // later request.status lookup (never an auto-resend) can reconcile the outcome.
        _state.update {
            it.copy(
                logLines = it.logLines.append(
                    GatewayLogLine(
                        "error",
                        getApplication<Application>().getString(R.string.lan_message_not_confirmed),
                    )
                ),
            )
        }
    }
}

private fun reconcileRestrictedLanPending() {
    val current = state.value
    val pending = current.pendingSend ?: return
    if (current.status != ConnectionStatus.Connected) return
    client.sendCommand(restrictedLanStatusEnvelope(pending.requestId, pending.sessionId))
}

/** The host accepted the message with the given request id; clear the persisted draft and id. */
private fun markRestrictedLanAccepted(requestId: String) {
    val current = state.value
    val pending = current.pendingSend
    if (pending == null || pending.requestId != requestId) return
    tokenStore.clearPendingSend(current.selectedMacId.orEmpty())
    _state.update {
        val sessionId = pending.sessionId
        val updated = if (sessionId != null && it.lanDrafts[sessionId] == pending.text) {
            it.updateLanDraft(sessionId, "")
        } else it
        updated.copy(pendingSend = null)
    }
}

/** A definitive rejection produced no side effect, so drop the id but keep the draft to retry. */
private fun releaseRestrictedLanPendingKeepDraft(requestId: String) {
    val current = state.value
    val pending = current.pendingSend
    if (pending == null || pending.requestId != requestId) return
    tokenStore.clearPendingSend(current.selectedMacId.orEmpty())
    _state.update { it.copy(pendingSend = null) }
}

fun queueCurrentMessage() {
        if (state.value.isRestrictedLan) return
        val current = state.value
        val text = current.messageText.trim()
        if (text.isEmpty()) return
        val payload = JSONObject()
            .put("action", "add")
            .put("text", text)
        val sent = send(
            GatewayEnvelope(
                type = "queue.update",
                sessionId = current.selectedSessionId,
                payload = payload,
            )
        )
        if (!sent) return
        _state.update {
            it.copy(
                messageText = "",
                logLines = it.logLines.append(
                    GatewayLogLine(
                        "mobile",
                        getApplication<Application>().getString(R.string.queue_add_log),
                    )
                ),
            )
        }
    }

    fun sendQueuedNow(message: GatewayQueuedMessage) {
        updateQueue(message, "send_now", R.string.queue_send_now_log)
    }

    fun beginQueueEdit(message: GatewayQueuedMessage) {
        val text = message.text ?: return
        if (message.sessionId == null) return
        _state.update { it.copy(queueEdit = QueueEditState(message, text)) }
    }

    fun updateQueueEditText(text: String) {
        _state.update { it.copy(queueEdit = it.queueEdit?.takeIf { edit -> edit.commandId == null }?.copy(text = text, error = null) ?: it.queueEdit) }
    }

    fun dismissQueueEdit() {
        _state.update { if (it.queueEdit?.commandId == null) it.copy(queueEdit = null) else it }
    }

    fun saveQueueEdit() {
        val envelope = state.value.queueEdit?.submission() ?: return
        _state.update { it.copy(queueEdit = it.queueEdit?.copy(commandId = envelope.id, error = null)) }
        if (!send(envelope)) {
            _state.update { it.copy(queueEdit = it.queueEdit?.copy(commandId = null, error = it.errorMessage)) }
            return
        }
        viewModelScope.launch {
            delay(QUEUE_EDIT_ACK_TIMEOUT_MILLIS)
            val error = getApplication<Application>().getString(R.string.queue_edit_timeout)
            _state.update {
                if (it.queueEdit?.commandId == envelope.id) {
                    it.copy(queueEdit = it.queueEdit.afterReply(envelope.id, error),
                        commandStatuses = it.commandStatuses.markCommandFailed(envelope.id, error))
                } else it
            }
        }
    }

    fun removeQueuedMessage(message: GatewayQueuedMessage) {
        updateQueue(message, "remove", R.string.queue_remove_log)
    }

    fun clearQueue() {
        if (state.value.isRestrictedLan) return
        val sent = send(
            GatewayEnvelope(
                type = "queue.update",
                sessionId = state.value.selectedSessionId,
                payload = JSONObject().put("action", "clear"),
            )
        )
        if (!sent) return
        _state.update {
            it.copy(
                logLines = it.logLines.append(
                    GatewayLogLine(
                        "mobile",
                        getApplication<Application>().getString(R.string.queue_clear_log),
                    )
                ),
            )
        }
    }

    fun decideTool(approval: PendingToolApproval, approved: Boolean) {
        if (state.value.isRestrictedLan) return
        val decision = if (approved) "approve" else "reject"
        val payload = JSONObject()
            .put("id", approval.id)
            .put("decision", decision)
            .put("approved", approved)
        val answer = state.value.toolAnswers[approval.id].orEmpty().trim()
        if (approved && approval.requiresAnswer) {
            if (answer.isEmpty()) {
                _state.update {
                    it.copy(errorMessage = getApplication<Application>().getString(R.string.error_answer_required))
                }
                return
            }
            payload.put("answer", answer)
        }
        val confirmation = state.value.toolConfirmations[approval.id].orEmpty().trim()
        if (approved && approval.requiresConfirmation) {
            if (!confirmation.equals("confirm", ignoreCase = true)) {
                _state.update {
                    it.copy(errorMessage = getApplication<Application>().getString(R.string.error_confirmation_required))
                }
                return
            }
            payload.put("typed_confirmation", confirmation.lowercase())
        }
        val sent = send(
            GatewayEnvelope(
                type = "tool.decide",
                sessionId = approval.sessionId ?: state.value.selectedSessionId,
                payload = payload,
            )
        )
        if (!sent) return
        attentionNotifier.cancelToolApproval(approval.id)
        notifiedToolApprovalIds.remove(approval.id)
        _state.update {
            it.copy(
                pendingTools = it.pendingTools.filterNot { item -> item.id == approval.id },
                toolAnswers = it.toolAnswers - approval.id,
                toolConfirmations = it.toolConfirmations - approval.id,
                logLines = it.logLines.append(
                    GatewayLogLine(
                        "mobile",
                        getApplication<Application>().getString(R.string.tool_decision_log, decision),
                    )
                ),
            )
        }
    }

    fun decidePatch(proposal: PatchProposal, approved: Boolean) {
        if (state.value.isRestrictedLan) return
        val decision = if (approved) "approve" else "reject"
        val payload = JSONObject()
            .put("id", proposal.id)
            .put("decision", decision)
            .put("approved", approved)
        val sent = send(
            GatewayEnvelope(
                type = "patch.decide",
                sessionId = proposal.sessionId ?: state.value.selectedSessionId,
                payload = payload,
            )
        )
        if (!sent) return
        attentionNotifier.cancelPatchProposal(proposal.id)
        notifiedPatchProposalIds.remove(proposal.id)
        _state.update {
            it.copy(
                patchProposals = it.patchProposals.filterNot { item -> item.id == proposal.id },
                patchDiffs = it.patchDiffs - proposal.id,
                logLines = it.logLines.append(
                    GatewayLogLine(
                        "mobile",
                        getApplication<Application>().getString(R.string.patch_decision_log, decision),
                    )
                ),
            )
        }
    }

    fun requestPatchDiff(proposal: PatchProposal) {
        val payload = JSONObject().put("patch_id", proposal.id)
        send(
            GatewayEnvelope(
                type = "diff.get",
                sessionId = proposal.sessionId ?: state.value.selectedSessionId,
                payload = payload,
            )
        )
    }

    fun requestFileRead() {
        val current = state.value
        sendFileRead(current.filePathText, current.selectedSessionId)
    }

    fun requestWorktreeFileRead(file: GatewayWorktreeFile, sessionId: String?) {
        val path = file.path.trim()
        if (path.isEmpty()) return
        _state.update { it.copy(filePathText = path) }
        sendFileRead(path, sessionId ?: state.value.selectedSessionId)
    }

    private fun sendFileRead(pathText: String, sessionId: String?): Boolean {
        val path = pathText.trim()
        if (path.isEmpty()) return false
        val payload = JSONObject()
            .put("path", path)
            .put("max_bytes", 65536)
        return send(
            GatewayEnvelope(
                type = "file.read",
                sessionId = sessionId,
                payload = payload,
            )
        )
    }

    fun killJob(job: GatewayJob) {
        if (state.value.isRestrictedLan) return
        val payload = JSONObject().put("job_id", job.handle.ifBlank { job.id })
        val sent = send(
            GatewayEnvelope(
                type = "job.kill",
                sessionId = job.sessionId ?: state.value.selectedSessionId,
                payload = payload,
            )
        )
        if (!sent) return
        _state.update {
            it.copy(
                logLines = it.logLines.append(
                    GatewayLogLine(
                        "mobile",
                        getApplication<Application>().getString(R.string.job_kill_log, job.handle.ifBlank { job.id }),
                    )
                ),
            )
        }
    }

    private fun updateQueue(message: GatewayQueuedMessage, action: String, logStringId: Int): Boolean {
        if (state.value.isRestrictedLan) return false
        val payload = JSONObject()
            .put("action", action)
            .put("message_id", message.id)
        val sent = send(
            GatewayEnvelope(
                type = "queue.update",
                sessionId = message.sessionId ?: state.value.selectedSessionId,
                payload = payload,
            )
        )
        if (!sent) return false
        _state.update {
            it.copy(
                logLines = it.logLines.append(
                    GatewayLogLine(
                        "mobile",
                        getApplication<Application>().getString(logStringId, message.textPreview.ifBlank { message.id }),
                    )
                ),
            )
        }
        return true
    }

    private fun ensureCompatibleGateway(
        health: GatewayHealth,
        requiresPairingAllowed: Boolean = true,
        isLanPairing: Boolean = false,
    ) {
        if (health.protocolVersion != MOBILE_GATEWAY_PROTOCOL_VERSION) {
            throw IllegalStateException(
                getApplication<Application>().getString(
                    R.string.error_gateway_protocol_mismatch,
                    health.protocolVersion,
                )
            )
        }
        if (requiresPairingAllowed && !health.pairingAllowed) {
            if (isLanPairing) throw invalidatedLanPairing()
            throw IllegalStateException(
                getApplication<Application>().getString(R.string.error_gateway_pairing_not_allowed)
            )
        }
    }

    private suspend fun resolveCompactCertificate(
        payload: PairingPayload,
        tunnel: PublicRelayTunnel? = null,
    ): PairingPayload {
        if (!payload.requiresCertificateFetch()) return payload
        val expected = payload.certificateSha256
            ?: throw IllegalStateException(getApplication<Application>().getString(R.string.error_pairing_payload_invalid))
        val certificateDer = try {
            if (tunnel == null) CertificateTrustAnchor.fetchPinnedDer(payload.baseUrl, expected)
            else CertificateTrustAnchor.fetchPinnedDer(tunnel, expected)
        } catch (error: CertificateTrustAnchor.FingerprintMismatchException) {
            throw IllegalStateException(
                getApplication<Application>().getString(R.string.error_lan_certificate_mismatch),
                error,
            )
        }
        return payload.copy(certificateDer = certificateDer)
    }

    private fun invalidatedLanPairing(): IllegalStateException = IllegalStateException(
        getApplication<Application>().getString(R.string.error_lan_pairing_invalidated)
    )

    private fun ensurePairingPayloadUsable(payload: PairingPayload) {
        if (!payload.hasCompatibleProtocol()) {
            throw IllegalStateException(
                getApplication<Application>().getString(
                    R.string.error_gateway_protocol_mismatch,
                    payload.protocolVersion,
                )
            )
        }
        if (payload.isExpiredBeforeContact()) {
            throw IllegalStateException(
                getApplication<Application>().getString(R.string.error_pairing_payload_expired)
            )
        }
    }

    private fun parsePairingPayload(raw: String): PairingPayload {
        return try {
            PairingPayload.parse(raw)
        } catch (_: InvalidPairingPayloadException) {
            throw IllegalStateException(
                getApplication<Application>().getString(R.string.error_pairing_payload_invalid)
            )
        }
    }

    private suspend fun checkFirstReachableHealth(
        baseUrl: String,
        fallbackBaseUrls: List<String>,
        healthClient: MobileGatewayClient = MobileGatewayClient.default(),
    ): ReachableGateway {
        var lastError: Throwable? = null
        com.willdeep.android.mobile.connectionBaseUrls(baseUrl, fallbackBaseUrls).forEach { candidate ->
            runCatching { healthClient.checkHealth(candidate) }
                .onSuccess { health -> return ReachableGateway(candidate, health) }
                .onFailure { lastError = it }
        }
        throw lastError ?: IllegalStateException(
            getApplication<Application>().getString(R.string.error_gateway_health_target_missing)
        )
    }

    // A saved restricted host is probed with a client pinned to its stored certificate.
    private fun savedHealthClient(): MobileGatewayClient =
        MobileGatewayClient.pinnedTo(tokenStore.load()?.takeIf { it.isRestrictedLan }?.certificateDer)

    private suspend fun <T> withPublicGateway(
        route: PublicRelayRoute,
        block: suspend (PublicRelayTunnel) -> T,
    ): T = withPublicRelayTunnel(route, block = block)

    private fun updateGatewayHealth(payload: PairingPayload, health: GatewayHealth) {
        updateGatewayHealth(
            GatewayHealthTarget(
                baseUrl = payload.baseUrl,
                fallbackBaseUrls = payload.fallbackBaseUrls,
                desktopName = payload.desktopName,
                protocolVersion = payload.protocolVersion,
                requiresPairingAllowed = true,
            ),
            health,
        )
    }

    private fun updateGatewayHealth(target: GatewayHealthTarget, health: GatewayHealth) {
        _state.update {
            it.copy(
                baseUrl = target.baseUrl,
                fallbackBaseUrls = target.fallbackBaseUrls,
                desktopName = target.desktopName,
                protocolVersion = health.protocolVersion.ifBlank { target.protocolVersion },
                gatewayServerVersion = health.serverVersion.ifBlank { health.appVersion },
                pairingAllowed = health.pairingAllowed,
            )
        }
    }

    override fun onCleared() {
        stopHeartbeatMonitor()
        client.disconnect()
        super.onCleared()
    }

    /**
     * Return the gateway client whose TLS trust matches the current credential. LAN pairings
     * pin the scanned DER; every other credential uses the system store. Recreating the client
     * for a LAN host only happens when the certificate anchor actually changes.
     */
    private fun clientForCertificate(der: String?): MobileGatewayClient {
        val key = der ?: ""
        val current = client
        if (clientKey == key) return current
        val next = MobileGatewayClient.pinnedTo(der)
        client = next
        clientKey = key
        return next
    }

    private fun send(envelope: GatewayEnvelope): Boolean {
        if (state.value.isRestrictedLan && envelope.type != "session.list") return false
        val sent = client.sendCommand(envelope)
        _state.update {
            val commandStatus = if (sent) {
                MobileCommandStatus(
                    id = envelope.id,
                    type = envelope.type,
                    state = MobileCommandState.Pending,
                )
            } else {
                MobileCommandStatus(
                    id = envelope.id,
                    type = envelope.type,
                    state = MobileCommandState.Failed,
                    detail = getApplication<Application>().getString(R.string.error_websocket_not_connected),
                )
            }
            val updated = it.copy(
                commandStatuses = it.commandStatuses.upsertCommandStatus(commandStatus),
            )
            if (!sent) {
                updated.copy(
                    status = ConnectionStatus.Error,
                    errorMessage = getApplication<Application>().getString(R.string.error_websocket_not_connected),
                )
            } else {
                updated
            }
        }
        return sent
    }

    private fun handleRestrictedLanEvent(event: GatewayEvent): Boolean {
        when (event) {
            GatewayEvent.Connected, GatewayEvent.Disconnected,
            is GatewayEvent.ConnectionClosed, is GatewayEvent.ConnectionFailed -> return false
            is GatewayEvent.Snapshot -> {
                val previous = state.value
                val firstSnapshot = !lanSnapshotReceived
                lanSnapshotReceived = true
                pendingAttentionActions.forEach(::cancelAttentionNotification)
                pendingAttentionActions = emptyList()
                requestedAttentionSessionId = null
                _state.update { it.applyLanSnapshot(event) }
                advanceLanCreation(afterSnapshot = true)
                if (firstSnapshot) {
                    val hasInitialControlSession = state.value.museTermControl.initialSessionId != null
                    if (previous.confirmedLanCreateSessionId == null && !hasInitialControlSession) {
                        previous.selectedSessionId?.let(::selectLanSession)
                    }
                    reconcileRestrictedLanPending()
                    checkLanCreation()
                }
            }
            is GatewayEvent.SessionCreated -> {
                if (lanSnapshotReceived) acceptLanCreation(event.requestId, event.sessionId)
            }
            is GatewayEvent.SessionUpsert -> _state.update { current ->
                current.copy(sessions = current.sessions.map { session ->
                    if (session.id == event.session.id) event.session.copy(workspacePath = "") else session
                })
            }
            is GatewayEvent.RequestStatus -> {
                when (event.operation) {
                    LAN_CREATE_OPERATION -> handleLanCreationStatus(event)
                    null, "message.send" -> updateLanSendStatus(event.requestId, event.status)
                }
            }
            is GatewayEvent.RoundTripAccepted -> updateLanSendStatus(event.requestId, event.status)
            is GatewayEvent.Ack -> Unit
            is GatewayEvent.MuseTermTabsUpdated -> completeMuseTermTabsRequest(event.commandId, event.result)
            is GatewayEvent.Error -> {
                val commandId = event.replyTo ?: event.commandId
                if (commandId != null && completeMuseTermTabsRequest(commandId, null)) return true
                val current = state.value
                if (event.commandId != null && event.commandId == current.lanSelectionCommandId) {
                    _state.update { it.showLanSession(current.lanActiveSessionId) }
                    client.sendCommand(GatewayEnvelope(type = "session.list"))
                }
                if (event.commandId != null && event.commandId == current.pendingLanCreateId) checkLanCreation()
            }
            is GatewayEvent.MessageAppend -> _state.update {
                it.updateLanHistory(event.message.sessionId) { messages ->
                    messages.filterNot { message -> message.id == event.message.id } + event.message
                }
            }
            is GatewayEvent.MessageDelta -> _state.update {
                it.updateLanHistory(event.sessionId) { messages ->
                    messages.appendDelta(event.sessionId, event.messageId, event.text)
                }
            }
            is GatewayEvent.MessageDone -> _state.update {
                it.updateLanHistory(event.sessionId) { messages ->
                    messages.markMessageDone(event.sessionId, event.messageId)
                }
            }
            else -> Unit
        }
        return true
    }

    private fun handleLanCreationStatus(event: GatewayEvent.RequestStatus) {
        if (!lanSnapshotReceived || event.requestId != state.value.pendingLanCreateId) return
        when (event.status) {
            "accepted" -> {
                if (event.sessionId == null) {
                    finishLanCreation(notice = LanCreateNotice.Unavailable)
                } else {
                    acceptLanCreation(event.requestId, event.sessionId)
                }
            }
            "rejected" -> finishLanCreation(notice = LanCreateNotice.Rejected)
            "unknown" -> showUnknownLanCreation()
        }
    }

    private fun updateLanSendStatus(requestId: String, status: String) {
        if (requestId != state.value.pendingSend?.requestId) return
        when (status) {
            "accepted" -> markRestrictedLanAccepted(requestId)
            "rejected" -> releaseRestrictedLanPendingKeepDraft(requestId)
        }
        _state.update {
            val statuses = if (status == "accepted") {
                it.commandStatuses.markCommandAccepted(requestId, "message.send")
            } else {
                it.commandStatuses.markCommandFailed(
                    requestId, getApplication<Application>().getString(R.string.lan_message_not_confirmed),
                )
            }
            it.copy(commandStatuses = statuses)
        }
    }

    private fun handleGatewayEvent(event: GatewayEvent) {
        val isLan = state.value.isRestrictedLan || (event is GatewayEvent.Snapshot && event.isRestrictedLan)
        if (isLan && event.isDesktopHeartbeatEvent()) noteDesktopEventReceived()
        if (isLan && handleRestrictedLanEvent(event)) return
        if (event.isDesktopHeartbeatEvent()) noteDesktopEventReceived()
        if (event is GatewayEvent.ConnectionClosed || event is GatewayEvent.ConnectionFailed || event == GatewayEvent.Disconnected) {
            resetLanConnectionState()
            _state.update {
                it.copy(queueEdit = it.queueEdit?.copy(commandId = null,
                    error = getApplication<Application>().getString(R.string.error_websocket_not_connected)))
            }
        }

        when (event) {
            GatewayEvent.Connected -> {
                resetLanConnectionState()
                transportConnectedAtMillis = SystemClock.elapsedRealtime()
                lastDesktopEventAtMillis = 0L
                _state.update {
                    it.clearCapabilities().copy(
                        status = ConnectionStatus.AwaitingDesktop,
                        pendingSessionSelectionId = null,
                        pendingSessionCreateId = null,
                        createdSessionId = null,
                        isTransportConnected = true,
                        desktopResponseAgeMillis = 0L,
                        errorMessage = null,
                        reconnectAttempt = 0,
                        reconnectDelayMillis = 0,
                    )
                }
                startHeartbeatMonitor()
                requestCapabilities()
                registerRemotePushIfAvailable()
            }
            GatewayEvent.Disconnected -> {
                _state.update {
                    if (it.status == ConnectionStatus.Error) {
                        it
                    } else {
                        it.copy(
                            status = ConnectionStatus.Disconnected,
                            isTransportConnected = false,
                        )
                    }
                }
            }
            is GatewayEvent.ConnectionClosed -> {
                stopHeartbeatMonitor()
                _state.update {
                    it.copy(
                        status = ConnectionStatus.Disconnected,
                        isTransportConnected = false,
                        errorMessage = event.reason.ifBlank { null },
                        logLines = it.logLines.append(
                            GatewayLogLine(
                                "error",
                                getApplication<Application>().getString(R.string.websocket_closed_log, event.code),
                            )
                        ),
                    )
                }
            }
            is GatewayEvent.ConnectionFailed -> {
                stopHeartbeatMonitor()
                val message = event.message.ifBlank {
                    if (state.value.isPublicRelay) {
                        getApplication<Application>().getString(R.string.error_public_relay_unavailable)
                    } else {
                        getApplication<Application>().getString(R.string.error_websocket_not_connected)
                    }
                }
                _state.update {
                    it.copy(
                        isTransportConnected = false,
                        errorMessage = message,
                        logLines = it.logLines.append(
                            GatewayLogLine(
                                "error",
                                getApplication<Application>().getString(R.string.websocket_failed_log, message),
                            )
                        ),
                    )
                }
            }
            is GatewayEvent.Snapshot -> {
                val previousSessionId = state.value.selectedSessionId
                event.pendingTools.forEach(::notifyToolApproval)
                event.patchProposals.forEach(::notifyPatchProposal)
                val attentionSessionId = requestedAttentionSessionId
                _state.update {
                    val selectedSessionId = attentionSessionId
                        ?: it.pendingSessionSelectionId
                        ?: event.activeSessionId
                        ?: it.selectedSessionId
                        ?: event.sessions.firstOrNull()?.id
                    it.copy(
                        sessions = event.sessions,
                        selectedSessionId = selectedSessionId,
                        canSend = true,
                        pendingTools = event.pendingTools,
                        toolAnswers = it.toolAnswers.keepAnswersFor(event.pendingTools),
                        toolConfirmations = it.toolConfirmations.keepConfirmationsFor(event.pendingTools),
                        patchProposals = event.patchProposals,
                        patchDiffs = it.patchDiffs.filterKeys { patchId ->
                            event.patchProposals.any { proposal -> proposal.id == patchId }
                        },
                        jobs = event.jobs,
                        queuedMessages = event.queuedMessages,
                        conversationMessages = event.messages.filterForSession(selectedSessionId),
                        worktree = event.worktrees.forSession(selectedSessionId),
                        status = ConnectionStatus.Connected,
                    )
                }
                if (previousSessionId != state.value.selectedSessionId) {
                    _state.update { it.clearCapabilities() }
                    requestCapabilities()
                }
                attentionSessionId?.let { sessionId ->
                    requestedAttentionSessionId = null
                    send(GatewayEnvelope(type = "session.select", sessionId = sessionId))
                }
                flushPendingAttentionActions()
            }
            is GatewayEvent.SessionCreated -> Unit
            is GatewayEvent.SessionUpsert -> {
                val previousSessionId = state.value.selectedSessionId
                _state.update {
                    val sessions = (it.sessions.filterNot { session -> session.id == event.session.id } + event.session)
                        .sortedByDescending { session -> session.isActive }
                    it.applyCreatedSession(event).copy(
                        sessions = sessions,
                        status = ConnectionStatus.Connected,
                    )
                }
                if (previousSessionId != state.value.selectedSessionId) {
                    _state.update { it.clearCapabilities() }
                    requestCapabilities()
                }
                if (state.value.createdSessionId == event.session.id && event.commandId != null) {
                    selectSession(event.session.id)
                }
            }
            is GatewayEvent.Ack -> {
                _state.update {
                    it.copy(
                        queueEdit = it.queueEdit.afterReply(event.commandId),
                        selectedSessionId = if (event.commandType !in setOf("session.select", "message.send") ||
                            it.pendingSessionCreateId != null ||
                            (it.pendingSessionSelectionId != null && event.sessionId != it.pendingSessionSelectionId)
                        ) it.selectedSessionId else event.sessionId ?: it.selectedSessionId,
                        pendingSessionSelectionId = if (event.commandType == "session.select" && event.sessionId == it.pendingSessionSelectionId) null else it.pendingSessionSelectionId,
                        commandStatuses = it.commandStatuses.markCommandAccepted(
                            commandId = event.commandId,
                            commandType = event.commandType,
                        ),
                        logLines = it.logLines.append(GatewayLogLine("ack", event.commandType)),
                    )
                }
                if (event.commandType == "session.configure" || event.commandType == "session.select") requestCapabilities()
                if (event.commandType in setOf("queue.update", "session.select")) send(GatewayEnvelope(type = "session.list"))
            }
            is GatewayEvent.RoundTripAccepted -> {
                // Host accepted this message only when the matching request id reports accepted.
                when (event.status) {
                    "accepted" -> markRestrictedLanAccepted(event.requestId)
                    "rejected" -> releaseRestrictedLanPendingKeepDraft(event.requestId)
                }
                _state.update {
                    it.copy(
                        commandStatuses = if (event.status == "accepted") {
                            it.commandStatuses.markCommandAccepted(
                                commandId = event.rawId ?: event.requestId,
                                commandType = event.commandType,
                            )
                        } else {
                            it.commandStatuses.markCommandFailed(
                                commandId = event.requestId,
                                message = getApplication<Application>().getString(R.string.lan_message_not_confirmed),
                            )
                        },
                    )
                }
            }
            is GatewayEvent.RequestStatus -> {
                when (event.status) {
                    "accepted" -> {
                        markRestrictedLanAccepted(event.requestId)
                        _state.update {
                            it.copy(
                                commandStatuses = it.commandStatuses.markCommandAccepted(
                                    commandId = event.requestId,
                                    commandType = "message.send",
                                ),
                            )
                        }
                    }
                    "rejected" -> {
                        // A definitive rejection had no side effect: drop the id, keep the draft for a retry.
                        releaseRestrictedLanPendingKeepDraft(event.requestId)
                        _state.update {
                            it.copy(
                                commandStatuses = it.commandStatuses.markCommandFailed(
                                    commandId = event.requestId,
                                    message = getApplication<Application>().getString(R.string.lan_message_not_confirmed),
                                ),
                            )
                        }
                    }
                    "unknown" -> {
                        // Outcome unknown: keep the draft and request id, surface the status, never auto-resend.
                        _state.update {
                            it.copy(
                                commandStatuses = it.commandStatuses.markCommandFailed(
                                    commandId = event.requestId,
                                    message = getApplication<Application>().getString(R.string.lan_message_not_confirmed),
                                ),
                            )
                        }
                    }
                }
            }
            is GatewayEvent.Error -> {
                val failedType = state.value.commandStatuses.firstOrNull { it.id == event.commandId }?.type
                if (failedType == "queue.update" || (event.commandId != null && event.commandId == state.value.queueEdit?.commandId)) {
                    _state.update { it.queueCommandFailed(event.commandId, event.message) }
                    send(GatewayEnvelope(type = "session.list"))
                    return
                }
                _state.update {
                    if (event.commandId != null && event.commandId == it.pendingSessionCreateId) {
                        it.copy(pendingSessionCreateId = null, workspacePickerVisible = true, workspacePickerError = event.message)
                    } else it
                }
                if (failedType == "session.configure") {
                    _state.update { it.copy(errorMessage = event.message, commandStatuses = it.commandStatuses.markCommandFailed(event.commandId, event.message)) }
                    requestCapabilities()
                    return
                }
                val unsupportedCommand = event.unsupportedCommandType()
                if (unsupportedCommand != null) {
                    // 桌面端（尤其 willdeep-rs CLI）只实现了协议子集：拒掉的是这一条命令，
                    // 连接本身是好的，不能把整条连接标成 Error。
                    handleUnsupportedCommand(event, unsupportedCommand)
                    return
                }
                _state.update {
                    it.copy(
                        status = ConnectionStatus.Error,
                        errorMessage = event.message,
                        commandStatuses = it.commandStatuses.markCommandFailed(
                            commandId = event.commandId,
                            message = event.message,
                        ),
                        logLines = it.logLines.append(GatewayLogLine("error", event.message)),
                    )
                }
            }
            is GatewayEvent.MessageDelta -> {
                _state.update {
                    val sessionId = event.sessionId ?: it.selectedSessionId
                    it.copy(
                        conversationMessages = it.conversationMessages.appendDelta(
                            sessionId = sessionId,
                            messageId = event.messageId,
                            text = event.text,
                        ),
                        logLines = it.logLines.append(GatewayLogLine("mac", event.text)),
                    )
                }
            }
            is GatewayEvent.MessageAppend -> {
                _state.update {
                    val sessionId = event.message.sessionId ?: it.selectedSessionId
                    it.copy(
                        conversationMessages = (it.conversationMessages
                            .filterNot { message -> message.id == event.message.id } + event.message)
                            .filterForSession(sessionId),
                    )
                }
            }
            is GatewayEvent.MessageDone -> {
                _state.update {
                    it.copy(
                        conversationMessages = it.conversationMessages.markMessageDone(
                            sessionId = event.sessionId ?: it.selectedSessionId,
                            messageId = event.messageId,
                        ),
                    )
                }
            }
            is GatewayEvent.WorktreeUpdated -> {
                _state.update {
                    it.copy(
                        worktree = event.worktree,
                        logLines = it.logLines.append(
                            GatewayLogLine(
                                "mac",
                                getApplication<Application>().getString(
                                    R.string.worktree_updated_log,
                                    event.worktree.fileCount,
                                ),
                            )
                        ),
                    )
                }
            }
            is GatewayEvent.ToolPending -> {
                notifyToolApproval(event.approval)
                _state.update {
                    it.copy(
                        pendingTools = (it.pendingTools.filterNot { item -> item.id == event.approval.id } + event.approval),
                        toolAnswers = if (event.approval.requiresAnswer) {
                            it.toolAnswers + (event.approval.id to it.toolAnswers[event.approval.id].orEmpty())
                        } else {
                            it.toolAnswers - event.approval.id
                        },
                        toolConfirmations = if (event.approval.requiresConfirmation) {
                            it.toolConfirmations + (event.approval.id to it.toolConfirmations[event.approval.id].orEmpty())
                        } else {
                            it.toolConfirmations - event.approval.id
                        },
                        logLines = it.logLines.append(GatewayLogLine("mac", event.approval.title)),
                    )
                }
                flushPendingAttentionActions()
            }
            is GatewayEvent.ToolUpdated -> {
                attentionNotifier.cancelToolApproval(event.id)
                notifiedToolApprovalIds.remove(event.id)
                _state.update {
                    it.removeToolApproval(event.id)
                }
            }
            is GatewayEvent.PatchUpsert -> {
                notifyPatchProposal(event.proposal)
                _state.update {
                    it.copy(
                        patchProposals = (it.patchProposals.filterNot { item -> item.id == event.proposal.id } + event.proposal),
                        logLines = it.logLines.append(GatewayLogLine("mac", event.proposal.title)),
                    )
                }
                flushPendingAttentionActions()
            }
            is GatewayEvent.PatchUpdated -> {
                attentionNotifier.cancelPatchProposal(event.id)
                notifiedPatchProposalIds.remove(event.id)
                _state.update {
                    it.removePatchProposal(event.id)
                }
            }
            is GatewayEvent.PatchDiffLoaded -> {
                _state.update {
                    it.copy(
                        patchDiffs = it.patchDiffs + (event.diff.patchId to event.diff),
                        commandStatuses = it.commandStatuses.markCommandAccepted(
                            commandId = event.commandId,
                            commandType = "diff.get",
                        ),
                        logLines = it.logLines.append(
                            GatewayLogLine(
                                "ack",
                                getApplication<Application>().getString(R.string.patch_diff_loaded_log, event.diff.title),
                            )
                        ),
                    )
                }
            }
            is GatewayEvent.JobUpdated -> {
                _state.update {
                    it.copy(
                        jobs = (it.jobs.filterNot { job -> job.id == event.job.id } + event.job)
                            .sortedWith(compareByDescending<GatewayJob> { it.isAlive }.thenBy { it.handle }),
                        logLines = it.logLines.append(GatewayLogLine("mac", event.job.handle)),
                    )
                }
            }
            is GatewayEvent.FileLoaded -> {
                _state.update {
                    it.copy(
                        loadedFile = event.file,
                        filePathText = event.file.path.ifBlank { it.filePathText },
                        commandStatuses = it.commandStatuses.markCommandAccepted(
                            commandId = event.commandId,
                            commandType = "file.read",
                        ),
                        logLines = it.logLines.append(
                            GatewayLogLine(
                                "ack",
                                getApplication<Application>().getString(R.string.file_read_loaded_log, event.file.path),
                            )
                        ),
                    )
                }
            }
            is GatewayEvent.WorkspacesUpdated -> {
                _state.update {
                    it.copy(
                        workspaces = event.workspaces,
                        isLoadingWorkspaces = false,
                        workspacePickerError = null,
                    )
                }
            }
            is GatewayEvent.CapabilitiesUpdated -> {
                _state.update { it.applyCapabilitiesEvent(event) }
            }
            is GatewayEvent.MuseTermTabsUpdated, is GatewayEvent.Raw -> Unit
        }
    }

    private fun handleAuthenticationRejected() {
        reconnectRequested = false
        stopHeartbeatMonitor()
        socketJob = null
        manuallyDisconnected = false
        client.disconnect()
        val revokedId = state.value.selectedMacId
        revokedId?.let { tokenStore.clearPendingSend(it) }
        // A revoked pairing removes only the current host; other paired hosts stay intact.
        val nextCredential = revokedId?.let(tokenStore::remove)
        if (nextCredential != null) {
            manuallyDisconnected = false
            applySelectedCredential(nextCredential)
            connect()
            return
        }
        _state.update {
            it.withSelectedGatewayHost(null).copy(
                isPaired = false,
                isRestrictedLan = false,
                isPublicRelay = false,
                createdSessionId = null,
                canSend = false,
                canCreate = false,
                pendingSend = null,
                pendingLanCreateId = null,
                confirmedLanCreateSessionId = null,
                lanCreateNotice = null,
                sessions = emptyList(),
                selectedSessionId = null,
                conversationMessages = emptyList(),
                lanHistories = emptyMap(),
                lanDrafts = emptyMap(),
                messageText = "",
                status = ConnectionStatus.Error,
                errorMessage = getApplication<Application>().getString(R.string.error_device_revoked),
                reconnectAttempt = 0,
                reconnectDelayMillis = 0,
                logLines = it.logLines.append(
                    GatewayLogLine(
                        "error",
                        getApplication<Application>().getString(R.string.error_device_revoked),
                    )
                ),
            )
        }
    }

    private fun notifyToolApproval(approval: PendingToolApproval) {
        if (notifiedToolApprovalIds.add(approval.id)) {
            attentionNotifier.showToolApproval(approval)
        }
    }

    private fun notifyPatchProposal(proposal: PatchProposal) {
        if (notifiedPatchProposalIds.add(proposal.id)) {
            attentionNotifier.showPatchProposal(proposal)
        }
    }

    private fun flushPendingAttentionActions() {
        val current = state.value
        if (pendingAttentionActions.isEmpty()) return
        if (current.status != ConnectionStatus.Connected) {
            if (current.isPaired) resumeConnectionIfAppropriate()
            return
        }

        val remaining = mutableListOf<MobileAttentionActionRequest>()
        pendingAttentionActions.forEach { request ->
            val approved = request.decision == MobileAttentionDecision.Approve
            when (request.targetType) {
                MobileAttentionActions.TARGET_TOOL -> {
                    val approval = current.pendingTools.firstOrNull { it.id == request.targetId }
                    when {
                        approval == null -> remaining += request
                        request.decision == null -> Unit
                        approved && approval.requiresConfirmation -> {
                            _state.update {
                                it.copy(errorMessage = getApplication<Application>().getString(R.string.error_confirmation_required))
                            }
                        }
                        approved && approval.requiresAnswer -> {
                            _state.update {
                                it.copy(errorMessage = getApplication<Application>().getString(R.string.error_answer_required))
                            }
                        }
                        else -> decideTool(approval, approved)
                    }
                }
                MobileAttentionActions.TARGET_PATCH -> {
                    val proposal = current.patchProposals.firstOrNull { it.id == request.targetId }
                    when {
                        proposal == null -> remaining += request
                        request.decision == null -> Unit
                        else -> decidePatch(proposal, approved)
                    }
                }
                else -> Unit
            }
        }
        pendingAttentionActions = remaining
    }

    private fun cancelAttentionNotification(request: MobileAttentionActionRequest) {
        when (request.targetType) {
            MobileAttentionActions.TARGET_TOOL -> {
                attentionNotifier.cancelToolApproval(request.targetId)
                notifiedToolApprovalIds.remove(request.targetId)
            }
            MobileAttentionActions.TARGET_PATCH -> {
                attentionNotifier.cancelPatchProposal(request.targetId)
                notifiedPatchProposalIds.remove(request.targetId)
            }
        }
    }

    private fun registerRemotePushIfAvailable() {
        if (state.value.isRestrictedLan) return
        if (!MobilePushManager.isUmengConfigured()) return
        val refreshedClientId = MobilePushManager.refreshStoredClientId(getApplication())
        val token = MobilePushTokenStore(getApplication()).load()
        val clientId = refreshedClientId ?: token?.clientId ?: return
        if (clientId == lastRegisteredRemotePushClientId) return
        val payload = JSONObject()
            .put("provider", token?.provider ?: MobilePushManager.PROVIDER_UMENG)
            .put("client_id", clientId)
            .put("app_id", token?.appId ?: BuildConfig.UMENG_APPKEY)
            .put("platform", "android")
            .put("app_version", BuildConfig.VERSION_NAME)
        if (send(GatewayEnvelope(type = "push.register", payload = payload))) {
            lastRegisteredRemotePushClientId = clientId
        }
    }
}

private fun List<StoredGatewayCredential>.toRemoteMacSummaries(
    selectedId: String?,
): List<RemoteMacSummary> {
    return map { credential ->
        RemoteMacSummary(
            id = credential.id,
            name = credential.displayName,
            originalName = credential.desktopName,
            alias = credential.alias,
            computerPlatform = credential.computerPlatform,
            isMuseTerm = credential.isMuseTermConnection,
            lastDesktopResponseAtEpochMillis = credential.lastDesktopResponseAtEpochMillis,
            isSelected = credential.id == selectedId,
        )
    }.sortedWith(
        compareByDescending<RemoteMacSummary> { it.isSelected }
            .thenByDescending { it.lastDesktopResponseAtEpochMillis }
            .thenBy { it.name.lowercase() },
    )
}

private fun MobileAttentionActionRequest.sameAttentionTarget(
    other: MobileAttentionActionRequest,
): Boolean {
    return targetType == other.targetType &&
        targetId == other.targetId &&
        sessionId == other.sessionId
}

/** 探测型命令：桌面端不支持时静默降级，不提示用户。 */
internal val OPTIONAL_GATEWAY_COMMANDS = setOf("capabilities.get", "push.register")

/**
 * macOS 桌面端回 `Unsupported mobile command: <type>.`，
 * willdeep-rs CLI 旧版回 `unsupported command: <type>`，两种都认。
 */
private val UNSUPPORTED_COMMAND_PATTERN =
    Regex("""unsupported (?:mobile )?command:\s*([A-Za-z_]+(?:\.[A-Za-z_]+)+)""", RegexOption.IGNORE_CASE)

internal fun GatewayEvent.Error.unsupportedCommandType(): String? {
    return UNSUPPORTED_COMMAND_PATTERN.find(message)?.groupValues?.get(1)?.lowercase()
}

internal fun GatewayEvent.isDesktopHeartbeatEvent(): Boolean {
    return when (this) {
        is GatewayEvent.Snapshot,
        is GatewayEvent.SessionCreated,
        is GatewayEvent.SessionUpsert,
        is GatewayEvent.MessageAppend,
        is GatewayEvent.MessageDelta,
        is GatewayEvent.MessageDone,
        is GatewayEvent.WorktreeUpdated,
        is GatewayEvent.ToolPending,
        is GatewayEvent.ToolUpdated,
        is GatewayEvent.PatchUpsert,
        is GatewayEvent.PatchUpdated,
        is GatewayEvent.PatchDiffLoaded,
        is GatewayEvent.JobUpdated,
        is GatewayEvent.FileLoaded,
        is GatewayEvent.WorkspacesUpdated,
        is GatewayEvent.CapabilitiesUpdated,
        is GatewayEvent.Ack,
        is GatewayEvent.RoundTripAccepted,
        is GatewayEvent.RequestStatus,
        is GatewayEvent.Error -> true
        GatewayEvent.Connected,
        GatewayEvent.Disconnected,
        is GatewayEvent.ConnectionClosed,
        is GatewayEvent.ConnectionFailed,
        is GatewayEvent.MuseTermTabsUpdated,
        is GatewayEvent.Raw -> false
    }
}

internal fun MobileGatewayUiState.applyCapabilities(
    capabilities: GatewayCapabilities,
): MobileGatewayUiState {
    val providers = capabilities.providers.toMobileOptions()
    val models = capabilities.models.toMobileOptions()
    val skills = capabilities.skills.toMobileOptions()
    val experts = capabilities.experts.toMobileOptions()
    val plugins = capabilities.plugins.toMobileOptions()

    val activeProviderId = capabilities.activeProviderId?.takeIf { candidate ->
        providers.any { it.id == candidate }
    }
    val activeModelId = capabilities.activeModelId?.takeIf { candidate ->
        models.any { it.id == candidate }
    }
    val selectedProvider = activeProviderId
        ?: selectedProviderId.takeIf { current -> providers.any { it.id == current } }
        ?: providers.firstOrNull { it.isActive }?.id
        ?: providers.firstOrNull()?.id
        ?: ""
    val selectedModel = activeModelId
        ?: selectedModelId.takeIf { current -> models.any { it.id == current } }
        ?: models.firstOrNull { it.isActive }?.id
        ?: models.firstOrNull()?.id
        ?: ""

    return copy(
        supportsConfiguration = capabilities.supportsConfiguration,
        capabilitiesLoaded = true,
        modelsStatus = capabilities.modelsStatus,
        isReadOnlyWorkspace = capabilities.activeApprovalMode?.replace('-', '_') == "read_only",
        approvalMode = capabilities.activeApprovalMode?.toApprovalMode() ?: approvalMode,
        approvalModeReported = if (capabilities.activeApprovalMode != null) capabilities.activeApprovalMode.toApprovalMode() != null else approvalModeReported,
        availableApprovalModes = capabilities.approvalModes?.mapNotNull { it.toApprovalMode() } ?: ApprovalMode.entries,
        providerOptions = providers,
        modelOptions = models,
        skillOptions = skills,
        expertOptions = experts,
        pluginOptions = plugins,
        selectedProviderId = selectedProvider,
        selectedModelId = selectedModel,
        selectedSkillIds = if (capabilities.supportsConfiguration) skills.filter { it.isActive }.map { it.id }.toSet() else selectedSkillIds.reconcileSelection(skills),
        selectedExpertIds = if (capabilities.supportsConfiguration) experts.filter { it.isActive }.map { it.id }.toSet() else selectedExpertIds.reconcileSelection(experts),
        selectedPluginIds = if (capabilities.supportsConfiguration) plugins.filter { it.isActive }.map { it.id }.toSet() else selectedPluginIds.reconcileSelection(plugins),
    )
}

private fun List<GatewayCapabilityOption>.toMobileOptions(): List<MobileCapabilityOption> {
    return map { option ->
        MobileCapabilityOption(
            id = option.id,
            title = option.title,
            subtitle = option.subtitle,
            isActive = option.isActive,
        )
    }
}

private fun Set<String>.reconcileSelection(
    options: List<MobileCapabilityOption>,
): Set<String> {
    val validIds = options.mapTo(mutableSetOf()) { it.id }
    val retained = filterTo(mutableSetOf()) { it in validIds }
    val active = options.filter { it.isActive }.mapTo(mutableSetOf()) { it.id }
    return retained + active
}

private fun List<GatewayLogLine>.append(line: GatewayLogLine): List<GatewayLogLine> {
    return (this + line).takeLast(80)
}

internal fun List<MobileCommandStatus>.upsertCommandStatus(
    status: MobileCommandStatus,
): List<MobileCommandStatus> {
    return (filterNot { it.id == status.id } + status).takeLast(20)
}

internal fun List<MobileCommandStatus>.markCommandAccepted(
    commandId: String?,
    commandType: String,
): List<MobileCommandStatus> {
    val index = indexForCommand(commandId, commandType)
    if (index < 0) {
        return upsertCommandStatus(
            MobileCommandStatus(
                id = commandId ?: "ack-$commandType-${size + 1}",
                type = commandType,
                state = MobileCommandState.Accepted,
            )
        )
    }
    return mapIndexed { currentIndex, status ->
        if (currentIndex == index) {
            status.copy(
                type = commandType.ifBlank { status.type },
                state = MobileCommandState.Accepted,
                detail = "",
            )
        } else {
            status
        }
    }
}

internal fun List<MobileCommandStatus>.markCommandFailed(
    commandId: String?,
    message: String,
): List<MobileCommandStatus> {
    val index = indexForCommand(commandId, commandType = "")
    if (index < 0) {
        return upsertCommandStatus(
            MobileCommandStatus(
                id = commandId ?: "error-${size + 1}",
                type = "command",
                state = MobileCommandState.Failed,
                detail = message,
            )
        )
    }
    return mapIndexed { currentIndex, status ->
        if (currentIndex == index) {
            status.copy(state = MobileCommandState.Failed, detail = message)
        } else {
            status
        }
    }
}

private fun List<MobileCommandStatus>.indexForCommand(
    commandId: String?,
    commandType: String,
): Int {
    if (!commandId.isNullOrBlank()) {
        val idIndex = indexOfLast { it.id == commandId }
        if (idIndex >= 0) return idIndex
    }
    if (commandType.isNotBlank()) {
        return indexOfLast { it.type == commandType && it.state == MobileCommandState.Pending }
    }
    return indexOfLast { it.state == MobileCommandState.Pending }
}

internal fun resolveGatewayHealthTarget(state: MobileGatewayUiState): GatewayHealthTarget? {
    if (state.pairingPayloadText.isNotBlank()) {
        val payload = PairingPayload.parse(state.pairingPayloadText)
        return GatewayHealthTarget(
            baseUrl = payload.baseUrl,
            fallbackBaseUrls = payload.fallbackBaseUrls,
            desktopName = payload.desktopName,
            protocolVersion = payload.protocolVersion,
            requiresPairingAllowed = true,
        )
    }
    if (state.baseUrl.isBlank()) {
        return null
    }
    return GatewayHealthTarget(
        baseUrl = state.baseUrl,
        fallbackBaseUrls = state.fallbackBaseUrls,
        desktopName = state.desktopName,
        protocolVersion = state.protocolVersion,
        requiresPairingAllowed = false,
    )
}

internal fun List<GatewayMessage>.filterForSession(sessionId: String?): List<GatewayMessage> {
    if (sessionId.isNullOrBlank()) {
        return takeLast(80)
    }
    return filter { it.sessionId == null || it.sessionId == sessionId }.takeLast(80)
}

internal fun List<GatewayMessage>.appendDelta(
    sessionId: String?,
    messageId: String?,
    text: String,
): List<GatewayMessage> {
    if (text.isBlank()) {
        return this
    }
    val targetIndex = when {
        !messageId.isNullOrBlank() -> indexOfLast { it.id == messageId }
        else -> indexOfLast { it.role == "assistant" && (sessionId == null || it.sessionId == sessionId) }
    }
    if (targetIndex >= 0) {
        return mapIndexed { index, message ->
            if (index == targetIndex) {
                message.copy(content = message.content + text, isStreaming = true)
            } else {
                message
            }
        }.filterForSession(sessionId)
    }
    return (this + GatewayMessage(
        id = messageId ?: "stream-${System.nanoTime()}",
        role = "assistant",
        content = text,
        createdAt = "",
        sessionId = sessionId,
        isStreaming = true,
    )).filterForSession(sessionId)
}

internal fun List<GatewayMessage>.markMessageDone(
    sessionId: String?,
    messageId: String?,
): List<GatewayMessage> {
    val targetIndex = when {
        !messageId.isNullOrBlank() -> indexOfLast { it.id == messageId }
        else -> indexOfLast { it.role == "assistant" && (sessionId == null || it.sessionId == sessionId) }
    }
    if (targetIndex < 0) {
        return filterForSession(sessionId)
    }
    return mapIndexed { index, message ->
        if (index == targetIndex) {
            message.copy(isStreaming = false)
        } else {
            message
        }
    }.filterForSession(sessionId)
}

internal fun ApprovalMode.gatewayValue(): String = when (this) {
    ApprovalMode.AskEveryTime -> "strict"
    ApprovalMode.SmartApproval -> "smart"
    ApprovalMode.WorkspaceWritable -> "workspace-write"
    ApprovalMode.FullAccess -> "full-access"
}

internal fun ApprovalMode.legacyGatewayValue(): String = when (this) {
    ApprovalMode.AskEveryTime -> "ask_every_time"
    ApprovalMode.SmartApproval -> "smart_approval"
    ApprovalMode.WorkspaceWritable -> "workspace_writable"
    ApprovalMode.FullAccess -> "full_access"
}

internal fun Map<String, String>.keepAnswersFor(approvals: List<PendingToolApproval>): Map<String, String> {
    return approvals
        .filter { it.requiresAnswer }
        .associate { approval -> approval.id to this[approval.id].orEmpty() }
}

internal fun Map<String, String>.keepConfirmationsFor(approvals: List<PendingToolApproval>): Map<String, String> {
    return approvals
        .filter { it.requiresConfirmation }
        .associate { approval -> approval.id to this[approval.id].orEmpty() }
}

internal fun MobileGatewayUiState.removeToolApproval(approvalId: String): MobileGatewayUiState {
    return copy(
        pendingTools = pendingTools.filterNot { item -> item.id == approvalId },
        toolAnswers = toolAnswers - approvalId,
        toolConfirmations = toolConfirmations - approvalId,
    )
}

internal fun MobileGatewayUiState.removePatchProposal(patchId: String): MobileGatewayUiState {
    return copy(
        patchProposals = patchProposals.filterNot { item -> item.id == patchId },
        patchDiffs = patchDiffs - patchId,
    )
}

private fun List<GatewayWorktree>.forSession(sessionId: String?): GatewayWorktree? {
    if (isEmpty()) return null
    if (sessionId.isNullOrBlank()) return firstOrNull()
    return firstOrNull { it.sessionId == sessionId } ?: firstOrNull()
}

internal fun String.toApprovalMode(): ApprovalMode? = when (lowercase().replace('-', '_')) {
    "strict", "ask_every_time", "request_every_time", "requesteverytime" -> ApprovalMode.AskEveryTime
    "smart", "smart_approval" -> ApprovalMode.SmartApproval
    "workspace_write", "workspace_access", "workspace_writable", "workspaceaccess" -> ApprovalMode.WorkspaceWritable
    "full_access", "fullaccess", "silent", "silent_mode" -> ApprovalMode.FullAccess
    else -> null
}

internal fun MobileGatewayUiState.clearCapabilities(): MobileGatewayUiState = copy(
    providerOptions = emptyList(), modelOptions = emptyList(), skillOptions = emptyList(),
    expertOptions = emptyList(), pluginOptions = emptyList(), selectedProviderId = "", selectedModelId = "",
    selectedSkillIds = emptySet(), selectedExpertIds = emptySet(), selectedPluginIds = emptySet(),
    approvalModeReported = false, supportsConfiguration = false, capabilitiesLoaded = false,
    approvalMode = ApprovalMode.SmartApproval,
    availableApprovalModes = ApprovalMode.entries, modelsStatus = null, isReadOnlyWorkspace = false,
)

internal fun MobileGatewayUiState.applyCapabilitiesEvent(event: GatewayEvent.CapabilitiesUpdated): MobileGatewayUiState {
    if (event.sessionId != null && selectedSessionId != null && event.sessionId != selectedSessionId) return this
    return applyCapabilities(event.capabilities).copy(selectedSessionId = selectedSessionId ?: event.sessionId)
}
