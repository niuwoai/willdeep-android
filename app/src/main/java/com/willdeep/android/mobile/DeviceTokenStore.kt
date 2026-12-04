package com.willdeep.android.mobile

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import org.json.JSONArray
import org.json.JSONObject
import java.security.GeneralSecurityException
import java.security.MessageDigest

/**
 * A message the phone has handed to the WebSocket but has not yet received host acceptance for.
 * The WebSocket delivering it is not acceptance: the host must ACK with the matching request id
 * (or a later request.status lookup) before the draft may be cleared.
 */
data class PendingMessageSend(
    val requestId: String,
    val sessionId: String?,
    val text: String,
    val sentAtEpochMillis: Long = 0L,
)

data class StoredGatewayCredential(
    val baseUrl: String,
    val fallbackBaseUrls: List<String> = emptyList(),
    val deviceToken: String,
    val desktopName: String,
    val protocolVersion: String,
    val relayRoom: String? = null,
    val certificateDer: String? = null,
    val lastDesktopResponseAtEpochMillis: Long = 0L,
    val alias: String = "",
    val computerPlatform: String = "",
    val publicRelay: PublicRelayRoute? = null,
) {
    val displayName: String get() = alias.ifBlank { desktopName }
    val isRestrictedLan: Boolean get() = publicRelay != null || !certificateDer.isNullOrBlank()
    // This affects only the picker identity. The authenticated snapshot still decides control scope.
    val isMuseTermConnection: Boolean
        get() = publicRelay != null || (desktopName == "MuseTerm" && !certificateDer.isNullOrBlank())

    val id: String
        get() = if (publicRelay != null) {
            stableGatewayCredentialId(null, "museterm-public:${publicRelay.room}")
        } else if (!certificateDer.isNullOrBlank()) {
            // A LAN host is uniquely identified by its scanned certificate trust anchor.
            try {
                CertificateTrustAnchor.identityForDer(certificateDer)
            } catch (_: RuntimeException) {
                // A corrupt stored certificate must not crash the host list; fall back to the URL.
                stableGatewayCredentialId(relayRoom, baseUrl)
            }
        } else {
            stableGatewayCredentialId(relayRoom, baseUrl)
        }

    fun connectionBaseUrls(): List<String> {
        // A public relay obtains its loopback endpoint from an active tunnel only.
        if (publicRelay != null || relayRoom?.startsWith(PUBLIC_RELAY_PREFIX) == true) return emptyList()
        return if (isRestrictedLan) {
            connectionBaseUrls(baseUrl, emptyList())
        } else {
            connectionBaseUrls(baseUrl, fallbackBaseUrls)
        }
    }
}

class DeviceTokenStore(context: Context) {
    private val masterKey = MasterKey.Builder(context)
        .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
        .build()

    private val preferences = createEncryptedPreferences(context, masterKey)

    fun load(): StoredGatewayCredential? {
        val credentials = loadAll()
        if (credentials.isEmpty()) return null
        val selectedId = preferences.getString(KEY_SELECTED_CREDENTIAL_ID, null)
        return credentials.firstOrNull { it.id == selectedId } ?: credentials.first()
    }

    fun loadAll(): List<StoredGatewayCredential> {
        preferences.getString(KEY_CREDENTIALS_JSON, null)?.let { raw ->
            return decodeStoredGatewayCredentials(raw)
        }
        return loadLegacyCredential()?.let(::listOf).orEmpty()
    }

    private fun loadLegacyCredential(): StoredGatewayCredential? {
        val baseUrl = preferences.getString(KEY_BASE_URL, null) ?: return null
        val token = preferences.getString(KEY_DEVICE_TOKEN, null) ?: return null
        return StoredGatewayCredential(
            baseUrl = baseUrl,
            fallbackBaseUrls = decodeFallbackBaseUrls(preferences.getString(KEY_FALLBACK_BASE_URLS, null)),
            deviceToken = token,
            desktopName = preferences.getString(KEY_DESKTOP_NAME, null) ?: "WillDeep Mac",
            protocolVersion = preferences.getString(KEY_PROTOCOL_VERSION, null) ?: MOBILE_GATEWAY_PROTOCOL_VERSION,
            relayRoom = preferences.getString(KEY_RELAY_ROOM, null)?.takeIf { it.isNotBlank() },
            certificateDer = preferences.getString(KEY_CERTIFICATE_DER, null)?.takeIf { it.isNotBlank() },
        )
    }

    fun save(credential: StoredGatewayCredential) {
        val credentials = loadAll()
        val existing = credentials.firstOrNull { it.id == credential.id }
        val normalized = credential.preservingLocalIdentity(existing)
        val updated = listOf(normalized) + credentials.filterNot { it.id == normalized.id }
        val edit = preferences.edit()
        if (existing != null && existing.deviceToken != normalized.deviceToken) {
            edit.remove(pendingCreateKey(normalized.id))
        }
        edit.putString(KEY_CREDENTIALS_JSON, encodeStoredGatewayCredentials(updated))
            .putString(KEY_SELECTED_CREDENTIAL_ID, normalized.id)
            .remove(KEY_BASE_URL)
            .remove(KEY_FALLBACK_BASE_URLS)
            .remove(KEY_DEVICE_TOKEN)
            .remove(KEY_DESKTOP_NAME)
            .remove(KEY_PROTOCOL_VERSION)
            .remove(KEY_RELAY_ROOM)
            .remove(KEY_CERTIFICATE_DER)
            .apply()
    }

    fun select(credentialId: String): StoredGatewayCredential? {
        val credential = loadAll().firstOrNull { it.id == credentialId } ?: return null
        preferences.edit().putString(KEY_SELECTED_CREDENTIAL_ID, credential.id).apply()
        return credential
    }

    fun updateIdentity(credentialId: String, alias: String, platform: String) {
        val updated = loadAll().map { credential ->
            if (credential.id == credentialId) credential.copy(
                alias = alias.trim().take(MAX_COMPUTER_ALIAS_LENGTH),
                computerPlatform = platform.takeIf { it in COMPUTER_PLATFORMS }.orEmpty(),
            ) else credential
        }
        preferences.edit()
            .putString(KEY_CREDENTIALS_JSON, encodeStoredGatewayCredentials(updated))
            .apply()
    }

    fun remove(credentialId: String): StoredGatewayCredential? {
        val remaining = loadAll().filterNot { it.id == credentialId }
        val nextSelected = remaining.firstOrNull()
        preferences.edit()
            .putString(KEY_CREDENTIALS_JSON, encodeStoredGatewayCredentials(remaining))
            .putString(KEY_SELECTED_CREDENTIAL_ID, nextSelected?.id)
            .remove(pendingCreateKey(credentialId))
            .apply()
        return nextSelected
    }

    fun updateLastDesktopResponse(credentialId: String, epochMillis: Long) {
        val credentials = loadAll()
        if (credentials.none { it.id == credentialId }) return
        val updated = credentials.map { credential ->
            if (credential.id == credentialId) {
                credential.copy(lastDesktopResponseAtEpochMillis = epochMillis)
            } else {
                credential
            }
        }
        preferences.edit()
            .putString(KEY_CREDENTIALS_JSON, encodeStoredGatewayCredentials(updated))
            .apply()
    }

    internal fun savePendingCreate(credentialId: String, requestId: String): Boolean =
        preferences.edit().putString(pendingCreateKey(credentialId), requestId).commit()

    internal fun loadPendingCreate(credentialId: String): String? =
        preferences.getString(pendingCreateKey(credentialId), null)

    internal fun clearPendingCreate(credentialId: String) {
        preferences.edit().remove(pendingCreateKey(credentialId)).apply()
    }

    fun savePendingSend(credentialId: String, pending: PendingMessageSend) {
        val all = loadPending().toMutableMap()
        all[credentialId] = pending
        preferences.edit().putString(KEY_PENDING_SENDS_JSON, encodePendingSends(all)).apply()
    }

    fun loadPendingSend(credentialId: String): PendingMessageSend? {
        return loadPending()[credentialId]
    }

    fun clearPendingSend(credentialId: String) {
        val all = loadPending().toMutableMap()
        if (all.remove(credentialId) != null) {
            preferences.edit().putString(KEY_PENDING_SENDS_JSON, encodePendingSends(all)).apply()
        }
    }

    private fun loadPending(): Map<String, PendingMessageSend> {
        val raw = preferences.getString(KEY_PENDING_SENDS_JSON, null) ?: return emptyMap()
        return decodePendingSends(raw)
    }

    fun clear() {
        preferences.edit().clear().apply()
    }

    private companion object {
        const val PREFERENCES_NAME = "willdeep_mobile_gateway"
        const val KEY_CREDENTIALS_JSON = "credentials_json"
        const val KEY_PENDING_SENDS_JSON = "pending_sends_json"
        const val KEY_SELECTED_CREDENTIAL_ID = "selected_credential_id"
        const val KEY_BASE_URL = "base_url"
        const val KEY_FALLBACK_BASE_URLS = "fallback_base_urls"
        const val KEY_DEVICE_TOKEN = "device_token"
        const val KEY_DESKTOP_NAME = "desktop_name"
        const val KEY_PROTOCOL_VERSION = "protocol_version"
        const val KEY_RELAY_ROOM = "relay_room"
        const val KEY_CERTIFICATE_DER = "certificate_der"

        fun createEncryptedPreferences(
            context: Context,
            masterKey: MasterKey,
        ): SharedPreferences {
            return try {
                openEncryptedPreferences(context, masterKey)
            } catch (_: GeneralSecurityException) {
                // A restored or stale encrypted preference file can no longer be authenticated
                // against this installation's Android Keystore key. Pairing data is recoverable,
                // so reset only this secure store instead of crashing app startup.
                context.deleteSharedPreferences(PREFERENCES_NAME)
                openEncryptedPreferences(context, masterKey)
            }
        }

        fun openEncryptedPreferences(
            context: Context,
            masterKey: MasterKey,
        ): SharedPreferences {
            return EncryptedSharedPreferences.create(
                context,
                PREFERENCES_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
            )
        }
    }
}

internal fun pendingCreateKey(credentialId: String): String = "lan_pending_create:$credentialId"

internal fun encodeStoredGatewayCredentials(credentials: List<StoredGatewayCredential>): String {
    return JSONArray().also { array ->
        credentials.forEach { credential ->
            array.put(
                JSONObject()
                    .put("base_url", credential.baseUrl)
                    .put("fallback_base_urls", JSONArray(credential.fallbackBaseUrls))
                    .put("device_token", credential.deviceToken)
                    .put("desktop_name", credential.desktopName)
                    .put("alias", credential.alias)
                    .put("computer_platform", credential.computerPlatform)
                    .put("protocol_version", credential.protocolVersion)
                    .put("relay_room", credential.relayRoom.orEmpty())
                    .put("certificate_der", credential.certificateDer.orEmpty())
                    .put("last_desktop_response_at", credential.lastDesktopResponseAtEpochMillis)
                    .apply {
                        credential.publicRelay?.let { route ->
                            put("public_relay", JSONObject().put("room", route.room).put("token", route.token))
                        }
                    },
            )
        }
    }.toString()
}

internal fun decodeStoredGatewayCredentials(raw: String): List<StoredGatewayCredential> {
    return runCatching {
        val array = JSONArray(raw)
        buildList {
            for (index in 0 until array.length()) {
                val json = array.optJSONObject(index) ?: continue
                val baseUrl = json.optString("base_url").trim()
                val deviceToken = json.optString("device_token").trim()
                val relayRoom = json.optString("relay_room").takeIf { it.isNotBlank() }
                val certificateDer = json.optString("certificate_der").takeIf { it.isNotBlank() }
                val fallbackBaseUrls = decodeFallbackBaseUrls(json.optJSONArray("fallback_base_urls")?.toString())
                if (deviceToken.isBlank()) continue
                val publicRelay = if (json.has("public_relay")) {
                    val route = json.optJSONObject("public_relay") ?: continue
                    if (baseUrl.isNotEmpty() || relayRoom != null || fallbackBaseUrls.isNotEmpty() || certificateDer == null) continue
                    if (runCatching { CertificateTrustAnchor.identityForDer(certificateDer) }.isFailure) continue
                    PublicRelayRoute.parse(route.optString("room"), route.optString("token")) ?: continue
                } else {
                    if (baseUrl.isBlank()) continue
                    null
                }
                add(
                    StoredGatewayCredential(
                        baseUrl = baseUrl,
                        fallbackBaseUrls = fallbackBaseUrls,
                        deviceToken = deviceToken,
                        desktopName = json.optString("desktop_name", "WillDeep Mac"),
                        alias = json.optString("alias"),
                        computerPlatform = json.optString("computer_platform")
                            .takeIf { it in COMPUTER_PLATFORMS }.orEmpty(),
                        protocolVersion = json.optString(
                            "protocol_version",
                            MOBILE_GATEWAY_PROTOCOL_VERSION,
                        ),
                        relayRoom = relayRoom,
                        certificateDer = certificateDer,
                        publicRelay = publicRelay,
                        lastDesktopResponseAtEpochMillis = json.optLong(
                            "last_desktop_response_at",
                            0L,
                        ),
                    )
                )
            }
        }
    }.getOrDefault(emptyList())
}

private fun stableGatewayCredentialId(relayRoom: String?, baseUrl: String): String {
    val source = relayRoom
        ?.trim()
        ?.trim('/')
        ?.takeIf { it.isNotBlank() }
        ?.let { "relay:$it" }
        ?: "gateway:${baseUrl.trim().trimEnd('/')}"
    return MessageDigest.getInstance("SHA-256")
        .digest(source.toByteArray(Charsets.UTF_8))
        .take(12)
        .joinToString(separator = "") { byte -> "%02x".format(byte) }
}

private fun encodeFallbackBaseUrls(urls: List<String>): String {
    val array = JSONArray()
    urls.forEach { array.put(it) }
    return array.toString()
}

private fun decodeFallbackBaseUrls(raw: String?): List<String> {
    if (raw.isNullOrBlank()) return emptyList()
    return runCatching {
        val array = JSONArray(raw)
        List(array.length()) { index -> array.optString(index).trim() }
            .filter { it.isNotBlank() }
    }.getOrDefault(emptyList())
}

internal fun encodePendingSends(sends: Map<String, PendingMessageSend>): String {
    return JSONObject().also { root ->
        sends.forEach { (credentialId, pending) ->
            root.put(
                credentialId,
                JSONObject()
                    .put("request_id", pending.requestId)
                    .put("session_id", pending.sessionId.orEmpty())
                    .put("text", pending.text)
                    .put("sent_at", pending.sentAtEpochMillis),
            )
        }
    }.toString()
}

internal fun decodePendingSends(raw: String?): Map<String, PendingMessageSend> {
    if (raw.isNullOrBlank()) return emptyMap()
    return runCatching {
        val root = JSONObject(raw)
        val keys = root.keys()
        buildMap {
            while (keys.hasNext()) {
                val credentialId = keys.next()
                val json = root.optJSONObject(credentialId) ?: continue
                val requestId = json.optString("request_id").trim()
                if (requestId.isBlank()) continue
                put(
                    credentialId,
                    PendingMessageSend(
                        requestId = requestId,
                        sessionId = json.optString("session_id").takeIf { it.isNotBlank() },
                        text = json.optString("text"),
                        sentAtEpochMillis = json.optLong("sent_at", 0L),
                    ),
                )
            }
        }
    }.getOrDefault(emptyMap())
}
