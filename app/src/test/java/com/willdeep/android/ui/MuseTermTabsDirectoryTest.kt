package com.willdeep.android.ui

import com.willdeep.android.mobile.GatewayEvent
import com.willdeep.android.mobile.MuseTermAgentActivity
import com.willdeep.android.mobile.MuseTermAgentKind
import com.willdeep.android.mobile.MuseTermTabState
import com.willdeep.android.mobile.MuseTermTabsOperation
import com.willdeep.android.mobile.MuseTermTabsPayload
import com.willdeep.android.mobile.parseGatewayEvent
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class MuseTermTabsDirectoryTest {
    @Test
    fun `reply budgets include cold helper startup and Mac CLI execution margin`() {
        val observedColdListMillis = 6_968L + 5_638L
        val macCliListBudgetMillis = 35_000L
        val macCliCreateBudgetMillis = 60_000L
        val listTransportMarginMillis = 10_000L
        val createTransportMarginMillis = 15_000L
        assertTrue(TAB_LIST_REPLY_TIMEOUT_MILLIS > observedColdListMillis)
        assertTrue(TAB_LIST_REPLY_TIMEOUT_MILLIS >= macCliListBudgetMillis + listTransportMarginMillis)
        assertTrue(TAB_CREATE_REPLY_TIMEOUT_MILLIS >= macCliCreateBudgetMillis + createTransportMarginMillis)
    }

    @Test
    fun `tab requests use unique standard ids and empty payloads without sessions`() {
        val operations = mapOf(
            MuseTermTabsOperation.List to "museterm.tabs.list",
            MuseTermTabsOperation.Create to "museterm.tabs.create",
        )
        val ids = operations.map { (operation, type) ->
            val json = JSONObject(operation.envelope().toJsonString())
            assertEquals(setOf("id", "type", "payload"), json.keys().asSequence().toSet())
            assertEquals(type, json.getString("type"))
            assertEquals(0, json.getJSONObject("payload").length())
            UUID.fromString(json.getString("id"))
        }
        assertNotEquals(ids[0], ids[1])
    }

    @Test
    fun `tab updates decode ordered rows optional metadata and correlation`() {
        val createdId = UUID.randomUUID()
        val payload = """{
            "tabs":[
                {"id":"first","title":"Build","state":"running","isSelected":true,"agentKind":"codex","agentActivity":"working"},
                {"id":"second","title":"Shell","state":"exited(1)","isSelected":false}
            ],
            "can_create":true,"created_tab_id":"$createdId"
        }"""
        val update = parseGatewayEvent(
            """{"id":"event","command_id":"request","type":"museterm.tabs.updated","payload":$payload}""",
        ) as GatewayEvent.MuseTermTabsUpdated
        assertEquals("request", update.commandId)
        val result = requireNotNull(update.result)
        assertEquals(createdId, result.createdTabId)
        assertTrue(result.canCreate)
        assertEquals(listOf("first", "second"), result.tabs.map { it.id })
        val (first, second) = result.tabs
        assertEquals("Build", first.title)
        assertTrue(first.isSelected)
        assertEquals(MuseTermTabState.Running, first.state)
        assertEquals(MuseTermAgentKind.Codex, first.agentKind)
        assertEquals(MuseTermAgentActivity.Working, first.agentActivity)
        assertEquals(MuseTermTabState.Exited, second.state)
        assertNull(second.agentKind)
        assertNull(second.agentActivity)
        val echoed = parseGatewayEvent(
            """{"id":"request","type":"museterm.tabs.updated","payload":{"tabs":[],"can_create":false}}""",
        ) as GatewayEvent.MuseTermTabsUpdated
        assertEquals("request", echoed.commandId)
        assertEquals(MuseTermTabsPayload(emptyList(), false, null), echoed.result)
    }

    @Test
    fun `missing correlation and malformed payload cannot grant creation`() {
        val raw = parseGatewayEvent("""{"type":"museterm.tabs.updated","payload":{"tabs":[],"can_create":true}}""")
        assertTrue(raw is GatewayEvent.Raw)
        val invalidPayloads = listOf(
            """{"tabs":[],"can_create":"true"}""",
            """{"tabs":[{}],"can_create":true}""",
            """{"tabs":[],"can_create":true,"created_tab_id":"1-1-1-1-1"}""",
        )
        invalidPayloads.forEach { payload ->
            val update = parseGatewayEvent(
                """{"id":"request","type":"museterm.tabs.updated","payload":$payload}""",
            ) as GatewayEvent.MuseTermTabsUpdated
            assertNull(update.result)
        }
    }

    @Test
    fun `only explicit capability and separate list permission allow creation`() {
        val list = MuseTermTabsOperation.List
        val create = MuseTermTabsOperation.Create
        val current = MobileGatewayUiState(isPaired = true, selectedMacId = "mac-a")
        val old = current.applyLanSnapshot(snapshot("")).museTermControl.tabsDirectory
        assertFalse(old.isSupported)
        assertSame(old, old.begin(list, list.envelope()))
        assertFalse(current.applyLanSnapshot(snapshot(",\"museterm_terminal_tabs\":\"true\""))
            .museTermControl.tabsDirectory.isSupported)

        val fresh = current.applyLanSnapshot(snapshot(",\"museterm_terminal_tabs\":true"))
        assertTrue(fresh.canCreate) // Permission for independent chats.
        val directory = fresh.museTermControl.tabsDirectory
        assertTrue(directory.isSupported)
        assertSame(directory, directory.begin(create, create.envelope()))
        val envelope = list.envelope()
        val pending = directory.begin(list, envelope)
        assertSame(pending, pending.complete("unrelated", granted))
        val denied = pending.complete(envelope.id, granted.copy(canCreate = false))
        assertFalse(denied.canCreate)
        assertSame(denied, denied.begin(create, create.envelope()))
        val allowed = pending.complete(envelope.id, granted)
        assertTrue(allowed.canCreate)
        val createEnvelope = create.envelope()
        val creating = allowed.begin(create, createEnvelope)
        assertSame(creating, creating.begin(create, create.envelope()))
        assertSame(creating, creating.begin(list, list.envelope()))
        assertSame(creating, creating.complete(envelope.id, granted))
        val error = parseGatewayEvent(
            """{"id":"error-event","command_id":"${createEnvelope.id}","type":"error","payload":{"code":"denied"}}""",
        ) as GatewayEvent.Error
        val failed = creating.complete(requireNotNull(error.replyTo ?: error.commandId), null)
        assertEquals(create, failed.failedOperation)
        assertFalse(failed.canCreate)
        assertNull(failed.pending)
        assertTrue(failed.begin(list, list.envelope()).pending != null)
    }

    @Test
    fun `disconnect capability removal and host switch discard old pending replies and permissions`() {
        val list = MuseTermTabsOperation.List
        val create = MuseTermTabsOperation.Create
        val first = MuseTermTabsDirectory().onSnapshot(true)
        val listEnvelope = list.envelope()
        val createEnvelope = create.envelope()
        val creating = first.begin(list, listEnvelope).complete(listEnvelope.id, granted)
            .begin(create, createEnvelope)
        val disconnected = creating.onDisconnect()
        assertTrue(disconnected.isSupported)
        assertNull(disconnected.result)
        assertFalse(disconnected.canCreate)
        assertSame(disconnected, disconnected.begin(list, list.envelope()))
        val reconnected = disconnected.onSnapshot(true).begin(list, list.envelope())
        assertSame(reconnected, reconnected.complete(createEnvelope.id, granted))
        val current = MobileGatewayUiState(isPaired = true, selectedMacId = "mac-a")
            .withTabsDirectory(creating)
        val switched = current.withSelectedGatewayHost("mac-b").museTermControl.tabsDirectory
        assertFalse(switched.isSupported)
        assertSame(switched, switched.complete(createEnvelope.id, granted))
        val downgraded = creating.onSnapshot(false)
        assertFalse(downgraded.isSupported)
        assertNull(downgraded.result)
        assertNull(downgraded.pending)
    }

    @Test
    fun `agy agent kind and 1-tab-1-session snapshot metadata decode cleanly`() {
        val update = parseGatewayEvent(
            """{"id":"req","type":"museterm.tabs.updated","payload":{"tabs":[{"id":"tab-1","title":"museterm","state":"running","isSelected":true,"agentKind":"agy","agentActivity":"working"}],"can_create":true}}""",
        ) as GatewayEvent.MuseTermTabsUpdated
        val tab = requireNotNull(update.result).tabs.single()
        assertEquals(MuseTermAgentKind.Agy, tab.agentKind)
        assertEquals(MuseTermAgentActivity.Working, tab.agentActivity)

        val snap = parseGatewayEvent(
            """{"type":"state.snapshot","payload":{"museterm_lan":true,"museterm_control":true,"museterm_terminal_tabs":true,"museterm_terminal_control":true,"can_create":true,"sessions":[{"id":"tab-1","title":"museterm","is_active":true,"is_responding":true,"is_terminal_tab":true,"tab_state":"running","agent_kind":"agy","agent_activity":"working"}]}}""",
        ) as GatewayEvent.Snapshot
        assertTrue(snap.supportsTerminalControl)
        val session = snap.sessions.single()
        assertTrue(session.isTerminalTab)
        assertEquals(MuseTermTabState.Running, session.tabState)
        assertEquals(MuseTermAgentKind.Agy, session.agentKind)
        assertEquals(MuseTermAgentActivity.Working, session.agentActivity)
        assertTrue(session.isResponding)

        val applied = MobileGatewayUiState(isPaired = true, selectedMacId = "mac-a").applyLanSnapshot(snap)
        assertTrue(applied.museTermControl.supportsTerminalControl)
        assertNull(applied.museTermControl.initialSessionId)
        assertEquals(TAB_CREATE_REPLY_TIMEOUT_MILLIS, lanCreateReplyTimeoutMillis(applied))
    }

    private fun snapshot(capability: String): GatewayEvent.Snapshot = parseGatewayEvent(
        """{"type":"state.snapshot","payload":{"museterm_lan":true,"museterm_control":true,"can_create":true$capability}}""",
    ) as GatewayEvent.Snapshot

    private val granted = MuseTermTabsPayload(emptyList(), true, null)
}
