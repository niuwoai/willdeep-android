package com.willdeep.android

import android.app.Application
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.willdeep.android.mobile.GatewaySession
import com.willdeep.android.mobile.MuseTermAgentActivity
import com.willdeep.android.mobile.MuseTermAgentKind
import com.willdeep.android.mobile.MuseTermTab
import com.willdeep.android.mobile.MuseTermTabState
import com.willdeep.android.mobile.MuseTermTabsPayload
import com.willdeep.android.mobile.PendingToolApproval
import com.willdeep.android.ui.ConnectionStatus
import com.willdeep.android.ui.HomeScreen
import com.willdeep.android.ui.MobileGatewayViewModel
import com.willdeep.android.ui.MobileGatewayUiState
import com.willdeep.android.ui.MuseTermControlState
import com.willdeep.android.ui.MuseTermTabsDirectory
import com.willdeep.android.ui.MuseTermTabsScreen
import com.willdeep.android.ui.SessionDetailScreen
import com.willdeep.android.ui.theme.WillDeepTheme
import org.junit.Rule
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Compose verification for the LAN-restricted host: read-only by default, no attachment/
 * configuration/approval entrances, create only when can_create is granted, switching between
 * granted chats, and only a text send once the host grants can_send for the selected chat.
 * No real gateway, device, or account is used.
 */
@RunWith(AndroidJUnit4::class)
class LanRestrictedComposeTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val appContext: Application
        get() = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application

    private val session = GatewaySession(
        id = "s1",
        title = "Restricted terminal session",
        workspaceName = "MuseTerm",
        messageCount = 0,
        isActive = true,
        isResponding = false,
    )

    private fun restrictedState(
        canSend: Boolean,
        canCreate: Boolean = false,
        messageText: String = "",
        pendingTools: List<PendingToolApproval> = emptyList(),
        sessions: List<GatewaySession> = listOf(session),
        selectedSessionId: String? = sessions.firstOrNull()?.id,
    ): MobileGatewayUiState {
        return MobileGatewayUiState(
            isPaired = true,
            baseUrl = "https://192.168.1.20:9443",
            desktopName = "MuseTerm",
            selectedMacId = "lan-host",
            status = ConnectionStatus.Connected,
            sessions = sessions,
            selectedSessionId = selectedSessionId,
            lanActiveSessionId = selectedSessionId,
            messageText = messageText,
            isRestrictedLan = true,
            canSend = canSend,
            canCreate = canCreate,
            pendingTools = pendingTools,
        )
    }

    private fun home(
        state: MobileGatewayUiState,
        onSelectSession: (String) -> Unit = {},
        onOpenMuseTermTabs: () -> Unit = {},
    ) {
        composeRule.setContent {
            WillDeepTheme {
                HomeScreen(
                    state = state,
                    versionName = "test",
                    onScanClick = {},
                    onCreateSession = {},
                    onSelectSession = onSelectSession,
                    onConnect = {},
                    onDisconnect = {},
                    onForget = {},
                    onRemoteMacSelected = {},
                    onToolDecision = { _, _ -> },
                    onToolAnswerChange = { _, _ -> },
                    onToolConfirmationChange = { _, _ -> },
                    onPatchDecision = { _, _ -> },
                    onWorkspacePickerDismiss = {},
                    onWorkspacePickerRetry = {},
                    onWorkspaceSelected = {},
                    onOpenMuseTermTabs = onOpenMuseTermTabs,
                )
            }
        }
    }

    @Test
    fun restrictedLanHomeHidesCreateWhenHostHasNotGrantedIt() {
        home(restrictedState(canSend = false, canCreate = false))
        composeRule.onNodeWithText(appContext.getString(R.string.new_session_button))
            .assertDoesNotExist()
        composeRule.onNodeWithText(appContext.getString(R.string.lan_new_chat))
            .assertDoesNotExist()
    }

    @Test
    fun restrictedLanHomeShowsCreateOnlyWhenGranted() {
        home(restrictedState(canSend = false, canCreate = true))
        composeRule.onNodeWithText(appContext.getString(R.string.lan_new_chat))
            .assertIsDisplayed()
        composeRule.onNodeWithText(appContext.getString(R.string.new_session_button))
            .assertDoesNotExist()
    }

    @Test
    fun restrictedLanHomeSwitchesBetweenGrantedChats() {
        val second = session.copy(id = "s2", title = "Second granted chat")
        var selected: String? = null
        home(
            restrictedState(canSend = false, sessions = listOf(session, second)),
            onSelectSession = { selected = it },
        )
        composeRule.onNodeWithText(second.title).performClick()
        assertEquals("s2", selected)
    }

    @Test
    fun restrictedLanHomeHidesCreateAndApprovalEntrances() {
        val approval = PendingToolApproval(
            id = "tool-1",
            title = "Run a restricted command",
            summary = "summary",
            toolName = "shell",
            inputPreview = "ls",
            requiresAnswer = false,
            sessionId = session.id,
        )
        home(restrictedState(canSend = false, canCreate = false, pendingTools = listOf(approval)))
        composeRule.onNodeWithText(appContext.getString(R.string.new_session_button))
            .assertDoesNotExist()
        composeRule.onNodeWithText(approval.title).assertDoesNotExist()
    }

    @Test
    fun museTermControlOpensDirectoryFromItsOwnEntry() {
        var opened = false
        home(
            restrictedState(canSend = false).copy(
                museTermControl = MuseTermControlState(
                    isEnabled = true,
                    tabsDirectory = MuseTermTabsDirectory(isSupported = true),
                ),
            ),
            onOpenMuseTermTabs = { opened = true },
        )
        composeRule.onNodeWithText(session.title).assertIsDisplayed()
        composeRule.onNodeWithText(appContext.getString(R.string.museterm_tabs_title)).performClick()
        assertEquals(true, opened)
    }

    @Test
    fun museTermDirectoryShowsMetadataAndRequiresItsOwnCreatePermission() {
        val tab = MuseTermTab(
            id = "tab",
            title = "Build",
            state = MuseTermTabState.Running,
            isSelected = true,
            agentKind = MuseTermAgentKind.Codex,
            agentActivity = MuseTermAgentActivity.Working,
        )
        val directory = mutableStateOf(
            MuseTermTabsDirectory(
                isSupported = true,
                hasCurrentSnapshot = true,
                result = MuseTermTabsPayload(listOf(tab), canCreate = false, createdTabId = null),
            ),
        )
        val isOnline = mutableStateOf(true)
        var creates = 0
        var refreshes = 0
        composeRule.setContent {
            WillDeepTheme {
                MuseTermTabsScreen(
                    directory = directory.value,
                    isOnline = isOnline.value,
                    status = if (isOnline.value) ConnectionStatus.Connected else ConnectionStatus.Disconnected,
                    onBack = {},
                    onConnect = {},
                    onRefresh = { refreshes++ },
                    onCreate = { creates++ },
                )
            }
        }
        val create = composeRule.onNodeWithText(appContext.getString(R.string.museterm_tabs_create))
        create.assertDoesNotExist()
        composeRule.onNodeWithText("Build").assertIsDisplayed()
        composeRule.onNodeWithText(appContext.getString(
            R.string.museterm_tab_agent_activity,
            appContext.getString(R.string.museterm_tab_agent_codex),
            appContext.getString(R.string.museterm_tab_agent_working),
        )).assertIsDisplayed()
        composeRule.onNodeWithText(appContext.getString(R.string.workspace_picker_refresh_button)).performClick()
        assertEquals(1, refreshes)
        composeRule.runOnIdle {
            directory.value = directory.value.copy(result = directory.value.result?.copy(canCreate = true))
        }
        create.performClick()
        assertEquals(1, creates)
        composeRule.runOnIdle { isOnline.value = false }
        create.assertDoesNotExist()
        composeRule.onNodeWithText("Build").assertDoesNotExist()
        composeRule.onNodeWithText(appContext.getString(R.string.museterm_tabs_disconnected)).assertIsDisplayed()
    }

    @Test
    fun restrictedLanComposerIsReadOnlyAndHidesConfigurationAndAttachments() {
        val viewModel = MobileGatewayViewModel(appContext)
        composeRule.setContent {
            WillDeepTheme {
                SessionDetailScreen(
                    viewModel = viewModel,
                    state = restrictedState(canSend = false, messageText = ""),
                    onBack = {},
                    onScan = {},
                )
            }
        }
        composeRule.onNodeWithText(appContext.getString(R.string.lan_read_only_hint)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(appContext.getString(R.string.composer_add_image))
            .assertDoesNotExist()
        composeRule.onNodeWithContentDescription(appContext.getString(R.string.composer_provider_title))
            .assertDoesNotExist()
        composeRule.onNodeWithContentDescription(appContext.getString(R.string.send_button))
            .assertIsNotEnabled()
    }

    @Test
    fun restrictedLanComposerAllowsTextOnlySendWhenGranted() {
        val viewModel = MobileGatewayViewModel(appContext)
        composeRule.setContent {
            WillDeepTheme {
                SessionDetailScreen(
                    viewModel = viewModel,
                    state = restrictedState(canSend = true, messageText = "  keep spaces  "),
                    onBack = {},
                    onScan = {},
                )
            }
        }
        composeRule.onNodeWithContentDescription(appContext.getString(R.string.composer_add_image))
            .assertDoesNotExist()
        composeRule.onNodeWithContentDescription(appContext.getString(R.string.send_button))
            .assertIsEnabled()
    }
}