package com.willdeep.android.ui

import com.willdeep.android.mobile.GatewayEvent
import com.willdeep.android.mobile.GatewayMessage

private const val LAN_HISTORY_LIMIT = 80

public enum class LanCreateNotice {
    Waiting, Accepted, Unknown, Rejected, Unavailable, StorageFailed,
}

data class MuseTermControlState(
    val isEnabled: Boolean = false,
    val hasHostSnapshot: Boolean = false,
    val openAfterPairing: Boolean = false,
    val initialSessionId: String? = null,
    val tabsDirectory: MuseTermTabsDirectory = MuseTermTabsDirectory(),
)

internal val MobileGatewayUiState.isMuseTermControl: Boolean
    get() = isRestrictedLan && museTermControl.isEnabled

internal val MobileGatewayUiState.isAwaitingPublicHostSnapshot: Boolean
    get() = isPaired && isPublicRelay && !museTermControl.hasHostSnapshot

internal fun MobileGatewayUiState.withSelectedGatewayHost(
    hostId: String?,
    openControlAfterPairing: Boolean = false,
): MobileGatewayUiState = copy(
    selectedMacId = hostId,
    isPairingPublicRelay = false,
    museTermControl = MuseTermControlState(openAfterPairing = openControlAfterPairing),
)

internal fun MobileGatewayUiState.isCurrentGatewayHost(hostId: String): Boolean =
    isPaired && selectedMacId == hostId

internal fun MobileGatewayUiState.consumeInitialControlSession(hostId: String, sessionId: String): MobileGatewayUiState =
    if (isCurrentGatewayHost(hostId) && museTermControl.initialSessionId == sessionId) {
        copy(museTermControl = museTermControl.copy(initialSessionId = null))
    } else this

internal fun MobileGatewayUiState.applyLanSnapshot(event: GatewayEvent.Snapshot): MobileGatewayUiState {
    val sessionIds = event.sessions.mapTo(mutableSetOf()) { it.id }
    val activeId = event.activeSessionId?.takeIf(sessionIds::contains)
    val pendingId = pendingSessionSelectionId?.takeIf { it in sessionIds && it != activeId }
    val retainedId = selectedSessionId?.takeIf { it in sessionIds && it != activeId }
    val selectedId = pendingId ?: activeId ?: retainedId ?: event.sessions.firstOrNull()?.id
    val histories = lanHistories.filterKeys(sessionIds::contains).toMutableMap()
    val groupedMessages = event.messages.mapNotNull { message ->
        val id = (message.sessionId ?: activeId)?.takeIf(sessionIds::contains) ?: return@mapNotNull null
        message.copy(sessionId = id)
    }.groupBy { it.sessionId }
    groupedMessages.forEach { (id, messages) ->
        if (id != null) histories[id] = messages.takeLast(LAN_HISTORY_LIMIT)
    }
    if (activeId != null && activeId !in groupedMessages) histories[activeId] = emptyList()
    val isControl = event.isRestrictedLan && event.isMuseTermControl
    val initialSessionId = if (museTermControl.openAfterPairing) activeId else museTermControl.initialSessionId
    return copy(
        status = ConnectionStatus.Connected,
        isRestrictedLan = true,
        museTermControl = MuseTermControlState(
            isEnabled = isControl,
            hasHostSnapshot = true,
            openAfterPairing = museTermControl.openAfterPairing && !isControl,
            initialSessionId = initialSessionId?.takeIf { isControl && it in sessionIds },
            tabsDirectory = museTermControl.tabsDirectory.onSnapshot(isControl && event.supportsMuseTermTabs),
        ),
        canCreate = event.canCreate,
        canSend = selectedId != null && selectedId == activeId && pendingId == null && event.canSend,
        lanActiveSessionId = activeId,
        sessions = event.sessions.map { it.copy(workspacePath = "") },
        selectedSessionId = selectedId,
        pendingSessionSelectionId = pendingId,
        lanSelectionCommandId = lanSelectionCommandId.takeIf { pendingId != null },
        lanHistories = histories,
        lanDrafts = lanDrafts.filterKeys(sessionIds::contains),
        conversationMessages = histories[selectedId].orEmpty(),
        messageText = lanDrafts[selectedId].orEmpty(),
        pendingTools = emptyList(),
        toolAnswers = emptyMap(),
        toolConfirmations = emptyMap(),
        patchProposals = emptyList(),
        patchDiffs = emptyMap(),
        jobs = emptyList(),
        queuedMessages = emptyList(),
        queueEdit = null,
        worktree = null,
        loadedFile = null,
        workspaces = emptyList(),
        workspacePickerVisible = false,
        attachments = emptyList(),
    )
}

internal fun MobileGatewayUiState.showLanSession(sessionId: String?, commandId: String? = null): MobileGatewayUiState = copy(
    selectedSessionId = sessionId,
    pendingSessionSelectionId = sessionId.takeIf { commandId != null },
    lanSelectionCommandId = commandId,
    conversationMessages = lanHistories[sessionId].orEmpty(),
    messageText = lanDrafts[sessionId].orEmpty(),
    canSend = canSend && commandId == null && lanActiveSessionId == sessionId,
)

internal fun MobileGatewayUiState.updateLanDraft(sessionId: String, text: String): MobileGatewayUiState = copy(
    lanDrafts = if (text.isEmpty()) lanDrafts - sessionId else lanDrafts + (sessionId to text),
    messageText = if (sessionId == selectedSessionId) text else messageText,
)

internal fun MobileGatewayUiState.acceptLanCreation(requestId: String, sessionId: String): MobileGatewayUiState =
    if (pendingLanCreateId == requestId) {
        copy(
            confirmedLanCreateSessionId = sessionId,
            pendingSessionSelectionId = null,
            lanSelectionCommandId = null,
        )
    } else this

internal fun MobileGatewayUiState.canOpenCreatedLanSession(): Boolean =
    confirmedLanCreateSessionId != null && confirmedLanCreateSessionId == lanActiveSessionId &&
        confirmedLanCreateSessionId == selectedSessionId && pendingSessionSelectionId == null

internal fun MobileGatewayUiState.updateLanHistory(
    sessionId: String?,
    update: (List<GatewayMessage>) -> List<GatewayMessage>,
): MobileGatewayUiState {
    if (sessionId == null || sessions.none { it.id == sessionId }) return this
    val messages = update(lanHistories[sessionId].orEmpty()).takeLast(LAN_HISTORY_LIMIT)
    return copy(
        lanHistories = lanHistories + (sessionId to messages),
        conversationMessages = if (selectedSessionId == sessionId) messages else conversationMessages,
    )
}
