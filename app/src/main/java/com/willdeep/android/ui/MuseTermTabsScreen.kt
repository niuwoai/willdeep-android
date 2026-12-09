package com.willdeep.android.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.willdeep.android.R
import com.willdeep.android.mobile.MuseTermAgentActivity
import com.willdeep.android.mobile.MuseTermAgentKind
import com.willdeep.android.mobile.MuseTermTab
import com.willdeep.android.mobile.MuseTermTabState
import com.willdeep.android.mobile.MuseTermTabsOperation

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MuseTermTabsScreen(
    directory: MuseTermTabsDirectory,
    isOnline: Boolean,
    status: ConnectionStatus,
    onBack: () -> Unit,
    onConnect: () -> Unit,
    onRefresh: () -> Unit,
    onCreate: () -> Unit,
    onSelectTab: (String) -> Unit = {},
) {
    val pending = directory.pending?.operation
    val result = directory.result
    val failure = directory.failedOperation
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.museterm_tabs_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.back_button))
                    }
                },
                actions = {
                    if (isOnline) {
                        TextButton(onClick = onRefresh, enabled = pending == null) {
                            Text(stringResource(R.string.workspace_picker_refresh_button))
                        }
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (!isOnline) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.museterm_tabs_disconnected))
                        if (status == ConnectionStatus.Disconnected || status == ConnectionStatus.Error) {
                            FilledTonalButton(onClick = onConnect) { Text(stringResource(R.string.connect_button)) }
                        }
                    }
                }
            } else {
                if (directory.canCreate) {
                    item {
                        FilledTonalButton(onClick = onCreate, enabled = pending == null) {
                            Text(stringResource(R.string.museterm_tabs_create))
                        }
                    }
                }
                when {
                    pending != null || (result == null && failure == null) -> item {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            Text(stringResource(if (pending == MuseTermTabsOperation.Create) {
                                R.string.museterm_tabs_creating
                            } else R.string.museterm_tabs_loading))
                        }
                    }
                    failure != null -> item {
                        Text(
                            text = stringResource(if (failure == MuseTermTabsOperation.Create) {
                                R.string.museterm_tabs_create_failed
                            } else R.string.museterm_tabs_load_failed),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    result?.createdTabId != null -> item { Text(stringResource(R.string.museterm_tabs_created)) }
                }
                if (pending == null && result?.tabs?.isEmpty() == true) {
                    item { Text(stringResource(R.string.museterm_tabs_empty)) }
                }
                items(result?.tabs.orEmpty(), key = { it.id }) { tab ->
                    MuseTermTabRow(tab = tab, onClick = { onSelectTab(tab.id) })
                }
            }
        }
    }
}

@Composable
private fun MuseTermTabRow(tab: MuseTermTab, onClick: () -> Unit) {
    val state = stringResource(when (tab.state) {
        MuseTermTabState.Running -> R.string.museterm_tab_running
        MuseTermTabState.Exited -> R.string.museterm_tab_exited
        MuseTermTabState.Unknown -> R.string.museterm_tab_state_unknown
    })
    val agent = tab.agentKind?.let {
        stringResource(when (it) {
            MuseTermAgentKind.Claude -> R.string.museterm_tab_agent_claude
            MuseTermAgentKind.Codex -> R.string.museterm_tab_agent_codex
            MuseTermAgentKind.WillDeep -> R.string.museterm_tab_agent_willdeep
            MuseTermAgentKind.Agy -> R.string.museterm_tab_agent_agy
        })
    }
    val activity = tab.agentActivity?.let {
        stringResource(when (it) {
            MuseTermAgentActivity.Working -> R.string.museterm_tab_agent_working
            MuseTermAgentActivity.Idle -> R.string.museterm_tab_agent_idle
            MuseTermAgentActivity.Blocked -> R.string.museterm_tab_agent_blocked
            MuseTermAgentActivity.Exited -> R.string.museterm_tab_agent_exited
            MuseTermAgentActivity.Unknown -> R.string.museterm_tab_agent_unknown
        })
    }
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = if (tab.isSelected) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.surface,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
                Text(
                    text = tab.title ?: stringResource(R.string.museterm_tab_untitled),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (tab.isSelected) stringResource(R.string.museterm_tab_selected_state, state) else state,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val agentLabel = when {
                    agent != null && activity != null -> stringResource(R.string.museterm_tab_agent_activity, agent, activity)
                    else -> agent ?: activity
                }
                if (agentLabel != null) {
                    Text(agentLabel, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null)
        }
    }
}
