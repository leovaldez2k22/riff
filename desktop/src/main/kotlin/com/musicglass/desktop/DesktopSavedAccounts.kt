package com.musicglass.desktop

import com.musicglass.data.Scopes
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

internal const val DESKTOP_SAVED_ACCOUNTS_LIMIT = 20

/**
 * Non-secret display record for an account previously signed in on this PC (6d, matching Android SavedAccount).
 * Never stores cookies, tokens, or private email addresses.
 */
internal data class SavedDesktopAccount(
    val scope: String,
    val name: String,
    val handle: String? = null,
    val avatarUrl: String? = null,
    val lastUsedMs: Long = 0L,
    val accountIndex: String? = null,
) {
    fun toProfile(): AccountProfile = AccountProfile(name.ifBlank { "YouTube Music" }, handle, avatarUrl)
}

internal enum class SwitchAccountResult {
    Switched,
    AlreadyCurrent,
    Stale,
    NeedsSignIn,
}

/** Encodes/decodes the DPAPI-sealed saved-accounts manifest (stored under Scopes.GUEST / "saved_accounts"). */
internal object DesktopSavedAccountsCodec {
    private const val MAX_BYTES = 32_768

    fun encode(accounts: List<SavedDesktopAccount>): ByteArray {
        val merged = merge(accounts).take(DESKTOP_SAVED_ACCOUNTS_LIMIT)
        val array: JsonArray = buildJsonArray {
            for (item in merged) {
                add(buildJsonObject {
                    put("scope", item.scope)
                    put("name", item.name.take(120))
                    item.handle?.take(120)?.let { put("handle", it) }
                    item.avatarUrl?.take(512)?.let { put("avatarUrl", it) }
                    put("lastUsedMs", item.lastUsedMs)
                    item.accountIndex?.take(4)?.let { put("accountIndex", it) }
                })
            }
        }
        return buildJsonObject {
            put("version", 1)
            put("accounts", array)
        }.toString().toByteArray(Charsets.UTF_8).also { require(it.size <= MAX_BYTES) }
    }

    fun decode(bytes: ByteArray): List<SavedDesktopAccount> = runCatching {
        if (bytes.size > MAX_BYTES) return emptyList()
        val root = Json.parseToJsonElement(bytes.toString(Charsets.UTF_8)).jsonObject
        val rows = root["accounts"]?.jsonArray ?: return emptyList()
        val parsed = rows.mapNotNull { element ->
            val obj: JsonObject = element as? JsonObject ?: return@mapNotNull null
            val scope = obj["scope"]?.jsonPrimitive?.contentOrNull?.takeIf {
                it.startsWith("account_") && runCatching { Scopes.validate(it); true }.getOrDefault(false)
            } ?: return@mapNotNull null
            val name = obj["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().take(120)
            val handle = obj["handle"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf(String::isNotBlank)?.take(120)
            val avatarUrl = obj["avatarUrl"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.startsWith("https://") }?.take(512)
            val lastUsedMs = obj["lastUsedMs"]?.jsonPrimitive?.longOrNull?.coerceAtLeast(0L) ?: 0L
            val index = obj["accountIndex"]?.jsonPrimitive?.contentOrNull?.takeIf { it.matches(Regex("[0-9]{1,2}")) }
            SavedDesktopAccount(scope, name, handle, avatarUrl, lastUsedMs, index)
        }
        merge(parsed).take(DESKTOP_SAVED_ACCOUNTS_LIMIT)
    }.getOrDefault(emptyList())

    fun recordUsed(
        current: List<SavedDesktopAccount>,
        scope: String,
        profile: AccountProfile,
        nowMs: Long,
        accountIndex: String? = null,
    ): List<SavedDesktopAccount> {
        val previous = current.firstOrNull { it.scope == scope }
        val updated = SavedDesktopAccount(
            scope = scope,
            name = profile.name.ifBlank { previous?.name.orEmpty() },
            handle = profile.handle ?: previous?.handle,
            avatarUrl = profile.avatarUrl ?: previous?.avatarUrl,
            lastUsedMs = nowMs,
            accountIndex = accountIndex ?: previous?.accountIndex,
        )
        return merge(listOf(updated) + current.filterNot { it.scope == scope }).take(DESKTOP_SAVED_ACCOUNTS_LIMIT)
    }

    fun remove(current: List<SavedDesktopAccount>, scope: String): List<SavedDesktopAccount> =
        current.filterNot { it.scope == scope }

    fun merge(rows: List<SavedDesktopAccount>): List<SavedDesktopAccount> {
        val out = mutableListOf<SavedDesktopAccount>()
        for (row in rows.sortedByDescending { it.lastUsedMs }) {
            val at = out.indexOfFirst { it.scope == row.scope }
            if (at < 0) {
                out += row
            } else {
                val kept = out[at]
                out[at] = kept.copy(
                    name = kept.name.ifBlank { row.name },
                    handle = kept.handle ?: row.handle,
                    avatarUrl = kept.avatarUrl ?: row.avatarUrl,
                    accountIndex = kept.accountIndex ?: row.accountIndex,
                )
            }
        }
        return out
    }
}

/** Matches Android SignInDesign.lastUsedLabel wording for saved account rows. */
internal fun desktopAccountLastUsedLabel(nowMs: Long, thenMs: Long): String {
    if (thenMs <= 0L) return "Saved on this PC"
    val days = ((nowMs - thenMs).coerceAtLeast(0L) / 86_400_000L).toInt()
    return when {
        days == 0 -> "Used today"
        days == 1 -> "Used yesterday"
        days < 14 -> "Used $days days ago"
        days < 60 -> "Used ${days / 7} weeks ago"
        else -> "Used a long time ago"
    }
}
