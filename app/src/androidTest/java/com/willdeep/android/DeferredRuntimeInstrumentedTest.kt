package com.willdeep.android

import android.app.Application
import android.os.Bundle
import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.platform.app.InstrumentationRegistry
import com.willdeep.android.mobile.DeviceTokenStore
import com.willdeep.android.mobile.StoredGatewayCredential
import com.willdeep.android.ui.ApprovalCard
import com.willdeep.android.ui.ConnectionStatus
import com.willdeep.android.ui.MobileGatewayViewModel
import com.willdeep.android.ui.QueueCard
import com.willdeep.android.ui.theme.WillDeepTheme
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import java.io.File

/** Opt-in real-device acceptance against an isolated Runtime via adb reverse. */
class DeferredRuntimeInstrumentedTest {
    @get:Rule val compose = createComposeRule()

    @Test fun queueReconnectParkIndependentAndOriginalRecovery() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val args = InstrumentationRegistry.getArguments()
        val target = args.getString("deferred_session")
        assumeTrue("Requires an isolated live Runtime session", target != null)
        val context = instrumentation.targetContext
        check(context.packageName == "com.willdeep.android.deferredqa") {
            "Live acceptance must never run against the installed user application"
        }
        val store = DeviceTokenStore(context)
        store.save(StoredGatewayCredential("http://127.0.0.1:19853",
            deviceToken = "0123456789abcdef0123456789abcdef", desktopName = "Deferred QA",
            protocolVersion = "mobile-gateway.v1", relayRoom = "wd-0123456789abcdef0123456789abcdef"))
        val vm = MobileGatewayViewModel(context.applicationContext as Application)
        fun signal(stage: String) {
            if (stage == "parked_with_original_id") {
                val screenshot = instrumentation.uiAutomation.takeScreenshot()
                File(context.getExternalFilesDir(null), "deferred-parked.png").outputStream().use {
                    screenshot.compress(Bitmap.CompressFormat.PNG, 100, it)
                }
                screenshot.recycle()
            }
            instrumentation.sendStatus(0, Bundle().apply { putString("deferred_stage", stage) })
        }
        fun awaitState(timeout: Long = 30_000, predicate: () -> Boolean) =
            compose.waitUntil(timeoutMillis = timeout, condition = predicate)
        compose.setContent {
            val state by vm.state.collectAsState()
            WillDeepTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    QueueCard(state, vm::sendQueuedNow, vm::removeQueuedMessage, vm::clearQueue,
                        vm::beginQueueEdit, vm::runQueuedIndependently)
                    ApprovalCard(state, vm::decideTool, vm::updateToolAnswer,
                        vm::updateToolConfirmation, vm::decidePatch)
                }
            }
        }
        try {
            vm.connect()
            awaitState { vm.state.value.status == ConnectionStatus.Connected && vm.state.value.sessions.any { it.id == target } }
            vm.selectSession(target!!)
            awaitState { vm.state.value.pendingTools.any { it.sessionId == target } }
            val original = vm.state.value.pendingTools.first { it.sessionId == target }.id
            vm.updateMessage("DEPENDENT_ANDROID")
            vm.sendMessage()
            awaitState { vm.state.value.queuedMessages.any { it.text == "DEPENDENT_ANDROID" } }
            val queued = vm.state.value.queuedMessages.first { it.text == "DEPENDENT_ANDROID" }
            awaitState { vm.state.value.pendingTools.any { it.id == original && it.parked } }
            compose.onNodeWithText(context.getString(R.string.pending_input_parked)).assertIsDisplayed()
            signal("parked_with_original_id")

            vm.disconnect()
            vm.connect()
            awaitState { vm.state.value.status == ConnectionStatus.Connected && vm.state.value.queuedMessages.any { it.id == queued.id } }
            assertEquals(original, vm.state.value.pendingTools.first { it.sessionId == target }.id)
            vm.beginQueueEdit(vm.state.value.queuedMessages.first { it.id == queued.id })
            vm.updateQueueEditText("DEPENDENT_ANDROID_EDITED")
            vm.saveQueueEdit()
            awaitState { vm.state.value.queuedMessages.any { it.id == queued.id && it.text == "DEPENDENT_ANDROID_EDITED" } }
            signal("ready_for_web_edit")
            awaitState(180_000) { vm.state.value.queuedMessages.any { it.id == queued.id && it.text == "DEPENDENT_ANDROID_WEB_EDITED" } }
            signal("web_edit_received_same_id")

            vm.updateMessage("independent android acceptance")
            vm.sendMessage()
            awaitState(60_000) { vm.state.value.conversationMessages.any { it.content.contains("QA completed: independent android acceptance") } }
            assertTrue(vm.state.value.pendingTools.any { it.id == original })
            assertTrue(vm.state.value.queuedMessages.any { it.id == queued.id })
            signal("independent_completed_original_retained")
            vm.removeQueuedMessage(vm.state.value.queuedMessages.first { it.id == queued.id })
            awaitState { vm.state.value.queuedMessages.none { it.id == queued.id } }
            val approval = vm.state.value.pendingTools.first { it.id == original }
            val previousReplies = vm.state.value.conversationMessages.filter { it.role == "assistant" }.map { it.id }.toSet()
            vm.updateToolAnswer(original, "yes")
            vm.decideTool(approval, true)
            awaitState(60_000) { vm.state.value.pendingTools.none { it.id == original } &&
                vm.state.value.sessions.any { it.id == target && !it.isResponding } &&
                vm.state.value.conversationMessages.any { it.role == "assistant" && it.id !in previousReplies && it.content.startsWith("QA completed:") } }
            signal("original_request_completed")
        } finally {
            vm.disconnect()
            store.clear()
        }
    }
}
