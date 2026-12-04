package com.willdeep.android.ui

import com.willdeep.android.mobile.GatewayEvent
import com.willdeep.android.mobile.GatewayMessage
import com.willdeep.android.mobile.GatewaySession
import com.willdeep.android.mobile.parseGatewayEvent
import com.willdeep.android.mobile.restrictedLanCreateEnvelope
import com.willdeep.android.mobile.restrictedLanCreateStatusEnvelope
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** JVM verification for the LAN-restricted create/select contract; no gateway, device or account. */
class LanChatStateTest {
    private val first = GatewaySession("s1", "First", "MuseTerm", 0, true, false)
    private val second = GatewaySession("s2", "Second", "MuseTerm", 0, true, false)

    private fun state(): MobileGatewayUiState = MobileGatewayUiState(
        isPaired = true,
        selectedMacId = "host",
        status = ConnectionStatus.Connected,
        isRestrictedLan = true,
        canCreate = true,
    )

    private fun snapshot(canCreate: Boolean, canSend: Boolean, active: String?, sessions: List<GatewaySession>) =
        GatewayEvent.Snapshot(
            sessions = sessions,
            activeSessionId = active,
            pendingTools = emptyList(),
            patchProposals = emptyList(),
            jobs = emptyList(),
            queuedMessages = emptyList(),
            messages = emptyList(),
            worktrees = emptyList(),
            isRestrictedLan = true,
            canSend = canSend,
            canCreate = canCreate,
        )

    @Test
    fun controlModeRequiresBothMarkersToBeJsonBooleans() {
        val cases = listOf(
            """{"museterm_lan":true,"museterm_control":true}""" to true,
            """{"museterm_lan":true}""" to false,
            """{"museterm_lan":true,"museterm_control":false}""" to false,
            """{"museterm_lan":true,"museterm_control":"true"}""" to false,
            """{"museterm_lan":"true","museterm_control":true}""" to false,
            """{"museterm_lan":false,"museterm_control":true}""" to false,
            """{"museterm_control":true}""" to false,
            "{}" to false,
        )
        for ((payload, expected) in cases) {
            val parsed = parseGatewayEvent("""{"type":"state.snapshot","payload":$payload}""") as GatewayEvent.Snapshot
            assertEquals(payload, expected, parsed.isMuseTermControl)
            assertEquals(payload, expected, state().applyLanSnapshot(parsed).museTermControl.isEnabled)
        }
    }

    @Test
    fun publicPairingWaitsForSnapshotThenKeepsTheLegacyRestrictedViewIfUnmarked() {
        val pairing = state().withSelectedGatewayHost("host", openControlAfterPairing = true).copy(isPublicRelay = true)
        assertTrue(pairing.isAwaitingPublicHostSnapshot)
        assertFalse(pairing.museTermControl.isEnabled)
        val next = pairing.applyLanSnapshot(snapshot(true, false, "s1", listOf(first)))
        assertFalse(next.isAwaitingPublicHostSnapshot)
        assertTrue(next.isRestrictedLan)
        assertTrue(next.canCreate)
        assertFalse(next.canSend)
        assertFalse(next.museTermControl.isEnabled)
        assertNull(next.museTermControl.initialSessionId)
    }

    @Test
    fun firstControlSnapshotOpensHostSelectedChatOnceThroughLaterSnapshotsAndReconnect() {
        val event = snapshot(true, false, "s2", listOf(first, second)).copy(isMuseTermControl = true)
        val paired = state().withSelectedGatewayHost("host", openControlAfterPairing = true).copy(isPublicRelay = true)
        val ready = paired.applyLanSnapshot(event)
        assertFalse(ready.isAwaitingPublicHostSnapshot)
        assertTrue(ready.museTermControl.isEnabled)
        assertEquals("s2", ready.selectedSessionId)
        assertEquals("s2", ready.museTermControl.initialSessionId)
        assertTrue(ready.conversationMessages.isEmpty())
        assertTrue(ready.canCreate)
        assertFalse(ready.canSend)
        val opened = ready.consumeInitialControlSession("host", "s2")
        assertNull(opened.museTermControl.initialSessionId)
        assertSame(opened, opened.consumeInitialControlSession("host", "s2"))
        val refreshed = opened.applyLanSnapshot(event)
        assertNull(refreshed.museTermControl.initialSessionId)
        val reconnected = refreshed.copy(status = ConnectionStatus.Reconnecting)
            .applyLanSnapshot(event.copy(canSend = true))
        assertTrue(reconnected.canSend)
        assertNull(reconnected.museTermControl.initialSessionId)
        val legacy = reconnected.applyLanSnapshot(event.copy(isMuseTermControl = false))
        assertFalse(legacy.museTermControl.isEnabled)
        assertFalse(legacy.isAwaitingPublicHostSnapshot)
    }

    @Test
    fun controlSnapshotDoesNotAutoOpenWhenHostHasNotSelectedAGrantedSession() {
        val event = snapshot(true, true, "unshared", listOf(first)).copy(isMuseTermControl = true)
        val paired = state().withSelectedGatewayHost("host", openControlAfterPairing = true)
        val initial = paired.applyLanSnapshot(event)
        assertEquals("s1", initial.selectedSessionId)
        assertNull(initial.museTermControl.initialSessionId)
        assertFalse(initial.canSend)
        val later = initial.applyLanSnapshot(event.copy(activeSessionId = "s1"))
        assertTrue(later.canSend)
        assertNull(later.museTermControl.initialSessionId)
    }

    @Test
    fun switchingCredentialsDropsControlModeAndRejectsOldHostEvents() {
        val event = snapshot(true, true, "s1", listOf(first)).copy(isMuseTermControl = true)
        val oldHost = state().withSelectedGatewayHost("host", openControlAfterPairing = true)
            .applyLanSnapshot(event)
        assertEquals("s1", oldHost.museTermControl.initialSessionId)
        val nextHost = oldHost.withSelectedGatewayHost("next").copy(isPublicRelay = true)
        assertTrue(nextHost.isAwaitingPublicHostSnapshot)
        assertFalse(nextHost.museTermControl.isEnabled)
        assertNull(nextHost.museTermControl.initialSessionId)
        assertFalse(nextHost.isCurrentGatewayHost("host"))
        assertTrue(nextHost.isCurrentGatewayHost("next"))
        assertSame(nextHost, nextHost.consumeInitialControlSession("host", "s1"))
        val loaded = nextHost.applyLanSnapshot(event)
        assertTrue(loaded.museTermControl.isEnabled)
        assertNull(loaded.museTermControl.initialSessionId)
        assertEquals(MuseTermControlState(), loaded.withSelectedGatewayHost("host").museTermControl)
    }

    @Test
    fun snapshotWithoutSharingStillShowsCreatePermission() {
        val next = state().applyLanSnapshot(snapshot(canCreate = true, canSend = false, active = null, sessions = emptyList()))
        assertTrue(next.canCreate)
        assertFalse(next.canSend)
        assertNull(next.selectedSessionId)
        assertTrue(next.lanHistories.isEmpty())
    }

    @Test
    fun selectOnlyUsesKnownSessionsAndWaitsForHostSelection() {
        val loaded = MobileGatewayUiState(
            isPaired = true,
            selectedMacId = "host",
            status = ConnectionStatus.Connected,
            isRestrictedLan = true,
            canCreate = true,
            sessions = listOf(first, second),
            lanActiveSessionId = "s1",
            selectedSessionId = "s1",
            canSend = true,
        )
        val switching = loaded.showLanSession("s2", "command-2")
        assertEquals("s2", switching.selectedSessionId)
        assertEquals("command-2", switching.lanSelectionCommandId)
        assertFalse("send pauses until the host confirms the switch", switching.canSend)
        val confirmed = switching.applyLanSnapshot(snapshot(true, true, "s2", listOf(first, second)))
        assertTrue(confirmed.canSend)
        assertEquals("s2", confirmed.selectedSessionId)
        assertNull(confirmed.pendingSessionSelectionId)
    }

    @Test
    fun unsentSelectionKeepsEachChatDraftAndHistorySeparately() {
        val loaded = state()
            .applyLanSnapshot(snapshot(true, true, "s1", listOf(first, second)))
            .updateLanDraft("s1", "draft one")
            .updateLanHistory("s1") { listOf(message("m1", "s1")) }
            .showLanSession("s2")
            .updateLanDraft("s2", "draft two")
            .updateLanHistory("s2") { listOf(message("m2", "s2")) }
        assertEquals("draft two", loaded.messageText)
        assertEquals(listOf("m2"), loaded.conversationMessages.map { it.id })
        assertEquals("draft one", loaded.lanDrafts["s1"])
        assertEquals(listOf("m1"), loaded.lanHistories["s1"]?.map { it.id })
        val back = loaded.showLanSession("s1", "command-3")
        assertEquals("draft one", back.messageText)
        assertEquals(listOf("m1"), back.conversationMessages.map { it.id })
    }

    @Test
    fun snapshotDropsUngrantedSessionsAndKeepsOnlyGrantedHistory() {
        val loaded = state()
            .applyLanSnapshot(snapshot(true, true, "s1", listOf(first, second)))
            .updateLanHistory("s2") { listOf(message("m2", "s2")) }
        val reduced = loaded.applyLanSnapshot(
            GatewayEvent.Snapshot(
                sessions = listOf(first),
                activeSessionId = "s1",
                pendingTools = emptyList(),
                patchProposals = emptyList(),
                jobs = emptyList(),
                queuedMessages = emptyList(),
                messages = emptyList(),
                worktrees = emptyList(),
                isRestrictedLan = true,
                canSend = false,
                canCreate = true,
            ),
        )
        assertEquals(listOf("s1"), reduced.sessions.map { it.id })
        assertNull(reduced.lanHistories["s2"])
        assertEquals("s1", reduced.selectedSessionId)
        assertFalse(reduced.canSend)
    }

    @Test
    fun createEnvelopesCarryOnlyTheRequestAndItsReadOnlyLookup() {
        val create = restrictedLanCreateEnvelope("request-1")
        assertEquals("request-1", create.id)
        assertEquals("session.create", create.type)
        assertNull(create.sessionId)
        assertEquals(0, create.payload.length())

        val status = restrictedLanCreateStatusEnvelope("request-1")
        assertEquals("request.status", status.type)
        assertEquals(2, status.payload.length())
        assertEquals("request-1", status.payload.getString("request_id"))
        assertEquals("session.create", status.payload.getString("operation"))
    }

    @Test
    fun hostCreateAckAndStatusAreParsedAndCorrelated() {
        val created = parseGatewayEvent(
            """{"id":"request-1","type":"ack","session_id":"s9","payload":{
               "type":"session.create","status":"accepted","request_id":"request-1","session_id":"s9"}}""",
        )
        assertEquals(GatewayEvent.SessionCreated("request-1", "s9"), created)

        // An ack whose request id does not echo the envelope id is not a create confirmation.
        assertTrue(
            parseGatewayEvent(
                """{"id":"other","type":"ack","session_id":"s9","payload":{
                   "type":"session.create","status":"accepted","request_id":"request-1","session_id":"s9"}}""",
            ) !is GatewayEvent.SessionCreated,
        )
        assertNull(
            "an unrelated request id must not be accepted as this host's create",
            state().copy(pendingLanCreateId = "request-1")
                .acceptLanCreation("request-2", "s9")
                .confirmedLanCreateSessionId,
        )

        val status = parseGatewayEvent(
            """{"id":"query-1","type":"request.status","payload":{
               "request_id":"request-1","operation":"session.create","status":"accepted","session_id":"s9"}}""",
        ) as GatewayEvent.RequestStatus
        assertEquals("request-1", status.requestId)
        assertEquals("session.create", status.operation)
        assertEquals("s9", status.sessionId)
        assertEquals("accepted", status.status)

        val unknown = parseGatewayEvent(
            """{"type":"request.status","payload":{"request_id":"request-1",
               "operation":"session.create","status":"unknown"}}""",
        ) as GatewayEvent.RequestStatus
        assertNull("a create lookup must not borrow the snapshot's session", unknown.sessionId)
        assertEquals("unknown", unknown.status)
    }

    @Test
    fun createdSessionOpensOnlyAfterTheHostSharesAndSelectsIt() {
        var current = state()
            .applyLanSnapshot(snapshot(true, false, null, emptyList()))
            .copy(pendingLanCreateId = "request-1")
            .acceptLanCreation("request-1", "s9")
        assertEquals("s9", current.confirmedLanCreateSessionId)
        assertFalse("nothing opens before the new chat is shared", current.canOpenCreatedLanSession())

        current = current.applyLanSnapshot(
            snapshot(true, false, "s9", listOf(GatewaySession("s9", "New", "MuseTerm", 0, true, false))),
        )
        assertTrue("once shared and selected by the host, the chat opens", current.canOpenCreatedLanSession())
        assertFalse("the new chat is read-only until the Mac grants sending", current.canSend)
    }

    private fun message(id: String, sessionId: String) = GatewayMessage(
        id = id,
        role = "user",
        content = id,
        createdAt = "",
        sessionId = sessionId,
    )

    @Test
    fun lanStateJsonNeverCarriesWorkspacePathOrConfiguration() {
        val payload = restrictedLanCreateEnvelope("request-1").toJsonString()
        val json = JSONObject(payload)
        assertFalse(json.has("session_id"))
        assertEquals(0, json.getJSONObject("payload").length())
        assertFalse(payload.contains("workspace"))
        assertFalse(payload.contains("config"))
    }
}
