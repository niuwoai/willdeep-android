package com.willdeep.android.ui

import com.willdeep.android.mobile.GatewayEnvelope
import com.willdeep.android.mobile.MuseTermTabsOperation
import com.willdeep.android.mobile.MuseTermTabsPayload

internal fun MobileGatewayUiState.withTabsDirectory(directory: MuseTermTabsDirectory): MobileGatewayUiState =
    copy(museTermControl = museTermControl.copy(tabsDirectory = directory))

public data class MuseTermTabsRequest(val id: String, val operation: MuseTermTabsOperation)

public data class MuseTermTabsDirectory(
    val isSupported: Boolean = false,
    val hasCurrentSnapshot: Boolean = false,
    val result: MuseTermTabsPayload? = null,
    val pending: MuseTermTabsRequest? = null,
    val failedOperation: MuseTermTabsOperation? = null,
) {
    val canCreate: Boolean
        get() = hasCurrentSnapshot && result?.canCreate == true

    internal fun onSnapshot(supported: Boolean): MuseTermTabsDirectory = when {
        !supported -> MuseTermTabsDirectory()
        hasCurrentSnapshot -> this
        else -> MuseTermTabsDirectory(isSupported = true, hasCurrentSnapshot = true)
    }

    internal fun onDisconnect(): MuseTermTabsDirectory = MuseTermTabsDirectory(isSupported = isSupported)

    internal fun begin(operation: MuseTermTabsOperation, envelope: GatewayEnvelope): MuseTermTabsDirectory {
        if (!hasCurrentSnapshot || pending != null || (operation == MuseTermTabsOperation.Create && !canCreate)) {
            return this
        }
        return copy(pending = MuseTermTabsRequest(envelope.id, operation), failedOperation = null)
    }

    internal fun complete(commandId: String, payload: MuseTermTabsPayload?): MuseTermTabsDirectory {
        val request = pending?.takeIf { it.id == commandId } ?: return this
        return copy(
            result = payload,
            pending = null,
            failedOperation = request.operation.takeIf { payload == null },
        )
    }
}
