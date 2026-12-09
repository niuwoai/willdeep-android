package com.willdeep.android.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import com.willdeep.android.R
import com.willdeep.android.mobile.GatewaySession
import com.willdeep.android.mobile.MuseTermAgentActivity
import com.willdeep.android.mobile.MuseTermAgentKind
import com.willdeep.android.mobile.MuseTermTabState

@Composable
internal fun museTermAgentName(kind: MuseTermAgentKind): String = stringResource(
    when (kind) {
        MuseTermAgentKind.Claude -> R.string.museterm_tab_agent_claude
        MuseTermAgentKind.Codex -> R.string.museterm_tab_agent_codex
        MuseTermAgentKind.WillDeep -> R.string.museterm_tab_agent_willdeep
        MuseTermAgentKind.Agy -> R.string.museterm_tab_agent_agy
    },
)

@Composable
internal fun museTermAgentActivityLabel(activity: MuseTermAgentActivity): String = stringResource(
    when (activity) {
        MuseTermAgentActivity.Working -> R.string.museterm_tab_agent_working
        MuseTermAgentActivity.Idle -> R.string.museterm_tab_agent_idle
        MuseTermAgentActivity.Blocked -> R.string.museterm_tab_agent_blocked
        MuseTermAgentActivity.Exited -> R.string.museterm_tab_agent_exited
        MuseTermAgentActivity.Unknown -> R.string.museterm_tab_agent_unknown
    },
)

@Composable
internal fun museTermTabStateLabel(state: MuseTermTabState): String = stringResource(
    when (state) {
        MuseTermTabState.Running -> R.string.museterm_tab_running
        MuseTermTabState.Exited -> R.string.museterm_tab_exited
        MuseTermTabState.Unknown -> R.string.museterm_tab_state_unknown
    },
)

@Composable
internal fun GatewaySession.museTermProcessName(): String? = when {
    agentKind != null -> museTermAgentName(agentKind)
    isTerminalTab || tabState != null -> stringResource(R.string.museterm_tab_process_shell)
    else -> null
}

@Composable
internal fun GatewaySession.museTermProcessSummary(): String? {
    val process = museTermProcessName()
    val activity = agentActivity?.let { museTermAgentActivityLabel(it) }
    val state = tabState?.let { museTermTabStateLabel(it) }
    return when {
        agentKind != null && activity != null -> stringResource(
            R.string.museterm_tab_agent_activity,
            requireNotNull(process),
            activity,
        )
        process != null && state != null -> "$process · $state"
        else -> process ?: activity ?: state
    }
}

@Composable
internal fun GatewaySession.museTermCardMetadata(): String {
    val process = museTermProcessName()
    val activity = agentActivity?.let { museTermAgentActivityLabel(it) }
    val state = tabState?.let { museTermTabStateLabel(it) }
    val agentSummary = when {
        agentKind != null && activity != null -> stringResource(
            R.string.museterm_tab_agent_activity,
            requireNotNull(process),
            activity,
        )
        agentKind != null -> process
        else -> process ?: activity
    }
    return buildList {
        if (agentSummary != null) add(agentSummary)
        if (state != null) add(state)
        if (isResponding) add(stringResource(R.string.museterm_tab_responding))
    }.joinToString(" · ")
}

@Composable
internal fun GatewaySession.museTermStatusColor(): Color = when {
    isResponding || agentActivity == MuseTermAgentActivity.Working -> Color(0xFF2F9E44)
    agentActivity == MuseTermAgentActivity.Blocked -> Color(0xFFD89B2B)
    tabState == MuseTermTabState.Exited || agentActivity == MuseTermAgentActivity.Exited ->
        MaterialTheme.colorScheme.outline
    tabState == MuseTermTabState.Running || agentActivity == MuseTermAgentActivity.Idle ->
        MaterialTheme.colorScheme.primary
    else -> MaterialTheme.colorScheme.outline
}
