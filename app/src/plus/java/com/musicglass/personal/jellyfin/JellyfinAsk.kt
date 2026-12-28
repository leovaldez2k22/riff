package com.musicglass.personal.jellyfin

import com.musicglass.personal.watch.get
import com.musicglass.personal.watch.list
import com.musicglass.personal.watch.string
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** Asking one server as one user. Every call blocks and throws only [JellyfinException]. */
internal abstract class JellyfinAsk(protected val api: JellyfinApi, protected val account: JellyfinAccount) {
    protected val url = account.server.url
    private val token get() = account.token ?: throw JellyfinException(JellyfinTrouble.Refused)
    protected fun ask(path: String, vararg query: Pair<String, String>): JsonElement? = read(api.call(url, path, token = token, query = listOf("userId" to account.userId) + query))
    /** How [item] can be played here: the first of its files, with what the server says about it. */
    protected fun sourceOf(item: String, profile: JsonObject): JsonElement? = playing(item, profile)["MediaSources"].list.firstOrNull() ?: throw JellyfinException(JellyfinTrouble.Failed)
    /** All a server says when [item] is about to be played. */
    protected fun playing(item: String, profile: JsonObject, vararg query: Pair<String, String>): JsonElement? = read(api.call(url, "/Items/$item/PlaybackInfo", profile, token, listOf("userId" to account.userId) + query))
    /** Asks the server to do something it answers nothing to. */
    protected fun tell(path: String, body: JsonObject? = null, method: String = "POST", vararg query: Pair<String, String>) { api.call(url, path, body, token, query.toList(), method) }
    private fun read(text: String) = runCatching { Json.parseToJsonElement(text) }.getOrElse { throw JellyfinException(JellyfinTrouble.Failed, it) }
    protected fun total(all: JsonElement?, got: Int) = all["TotalRecordCount"].string?.toIntOrNull()?.coerceAtLeast(got) ?: got
    protected fun mark(item: String) = JellyfinId(account.key, item).toString()

    companion object { val ID = Regex("[A-Za-z0-9-]{1,64}") }
}
