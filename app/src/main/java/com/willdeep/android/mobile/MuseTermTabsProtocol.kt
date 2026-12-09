package com.willdeep.android.mobile

import org.json.JSONObject
import java.util.UUID

public enum class MuseTermTabState { Running, Exited, Unknown }
public enum class MuseTermAgentKind { Claude, Codex, WillDeep, Agy }
public enum class MuseTermAgentActivity { Working, Idle, Blocked, Exited, Unknown }

public data class MuseTermTab(
    val id: String,
    val title: String?,
    val state: MuseTermTabState,
    val isSelected: Boolean,
    val agentKind: MuseTermAgentKind?,
    val agentActivity: MuseTermAgentActivity?,
)

public data class MuseTermTabsPayload(
    val tabs: List<MuseTermTab>,
    val canCreate: Boolean,
    val createdTabId: UUID?,
)

enum class MuseTermTabsOperation(private val type: String) {
    List("museterm.tabs.list"),
    Create("museterm.tabs.create");

    fun envelope() = GatewayEnvelope(type = type)
}

private const val MAX_TAB_TITLE_LENGTH = 120
private val unsafeTabTitleCharacters = Regex("""[\p{Cc}\p{Cf}\p{Zl}\p{Zp}/\\]""")
private val exitedWithCode = Regex("""exited\(-?\d+\)""")

internal fun JSONObject.toMuseTermTabsPayload(): MuseTermTabsPayload? {
    val rows = optJSONArray("tabs") ?: return null
    val canCreate = opt("can_create") as? Boolean ?: return null
    val createdId = if (isNull("created_tab_id")) null else {
        val raw = opt("created_tab_id") as? String ?: return null
        val parsed = runCatching { UUID.fromString(raw) }.getOrNull() ?: return null
        if (!parsed.toString().equals(raw, ignoreCase = true)) return null
        parsed
    }
    val tabs = LinkedHashMap<String, MuseTermTab>()
    for (index in 0 until rows.length()) {
        val row = rows.optJSONObject(index) ?: return null
        val tab = row.toMuseTermTab() ?: return null
        if (tabs.put(tab.id, tab) != null) return null
    }
    return MuseTermTabsPayload(tabs.values.toList(), canCreate, createdId)
}

private fun JSONObject.toMuseTermTab(): MuseTermTab? {
    val id = (opt("id") as? String)?.takeIf(String::isNotBlank) ?: return null
    val title = opt("title") as? String ?: return null
    val state = opt("state") as? String ?: return null
    val isSelected = opt("isSelected") as? Boolean ?: return null
    return MuseTermTab(
        id = id,
        title = title.trim().takeIf {
            it.isNotEmpty() && it.length <= MAX_TAB_TITLE_LENGTH && !unsafeTabTitleCharacters.containsMatchIn(title)
        },
        state = when {
            state == "running" -> MuseTermTabState.Running
            state == "exited" || exitedWithCode.matches(state) -> MuseTermTabState.Exited
            else -> MuseTermTabState.Unknown
        },
        isSelected = isSelected,
        agentKind = when (opt("agentKind")) {
            "claude" -> MuseTermAgentKind.Claude
            "codex" -> MuseTermAgentKind.Codex
            "willdeep" -> MuseTermAgentKind.WillDeep
            "agy" -> MuseTermAgentKind.Agy
            else -> null
        },
        agentActivity = when (opt("agentActivity")) {
            "working" -> MuseTermAgentActivity.Working
            "idle" -> MuseTermAgentActivity.Idle
            "blocked" -> MuseTermAgentActivity.Blocked
            "exited" -> MuseTermAgentActivity.Exited
            "unknown" -> MuseTermAgentActivity.Unknown
            else -> null
        },
    )
}
