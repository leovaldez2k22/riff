package com.musicglass.personal.watch

import android.content.Context
import com.musicglass.personal.ProviderSessionManager
import com.musicglass.personal.cookieIdentityDigest
import com.musicglass.personal.sha256Hex
import java.util.Collections
import java.util.WeakHashMap
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/** Marks whose searches are kept: the sign-in, which several accounts can share, and after the dot the account and the channel it speaks for. Nothing can be read from it; null when nobody is signed in. */
internal fun searchesMark(session: ProviderSessionManager): String? { val account = session.innerTube.sessionSnapshot(); if (!session.signedIn) return null
    val signIn = cookieIdentityDigest(account.cookie) ?: return null
    return "${sha256Hex("searches:$signIn").take(SIGN_IN_LONG)}.${sha256Hex("$signIn:${account.authUser}:${(account.delegatedSessionId ?: account.dataSyncId)?.substringBefore("||").orEmpty()}")}" }
private const val SIGN_IN_LONG = 16

/** What was found out last about one account's searches: the keys of its field, when its page was read ([at]), and the searches. */
internal class PastHeld(val keys: FieldKeys?, val at: Long, val lines: List<AskedBefore>)

/**
 * The searches of each account that is signed in, as YouTube last told them, and the token they are asked for with. They are
 * kept on the phone because YouTube's page, which alone knows the token, is large and slow to come. Every account has a place
 * of its own, read by nobody else, so changing between two of them neither mixes them nor begins anew. What belongs to a
 * sign-in that is over is thrown away as soon as this is looked at, and what is an account's when it signs out.
 */
internal class PastKeep(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("watch_searches", Context.MODE_PRIVATE)

    fun of(mark: String?): PastHeld? { val lives = mark?.substringBefore('.'); val over = prefs.all.keys.filter { !it.startsWith(HELD) || lives == null || it.removePrefix(HELD).substringBefore('.') != lives }
        if (over.isNotEmpty()) prefs.edit().apply { over.forEach(::remove) }.apply()
        return if (mark == null) null else prefs.getString(HELD + mark, null)?.let { said -> runCatching { readHeld(Json.parseToJsonElement(said)) }.getOrNull() } }
    fun keep(mark: String?, held: PastHeld) { if (mark != null) prefs.edit().putString(HELD + mark, written(held)).apply() }
    fun wipe(mark: String?) { if (mark != null) prefs.edit().remove(HELD + mark).apply() }
    /** From now on what is kept goes when [session] signs out, whether or not Watch is still open then. */
    fun guards(session: ProviderSessionManager) { if (guarded.add(session)) { val mine = prefs; var was = searchesMark(session); session.onReset { val now = searchesMark(session); if (now == null) was?.let { mine.edit().remove(HELD + it).apply() }; was = now } } }

    private fun written(held: PastHeld): String = buildJsonObject { put("at", held.at); held.keys?.let { keys -> put("token", keys.token); put("visitor", keys.visitor); put("index", keys.index); put("page", keys.page); put("sync", keys.sync); if (keys.bare) put("bare", true) }
        putJsonArray("lines") { held.lines.take(MOST).forEach { line -> addJsonArray { add(line.words); line.forget?.let { add(it) } } } } }.toString()
    private fun readHeld(root: JsonElement): PastHeld { val token = root["token"].string
        return PastHeld(token?.let { FieldKeys(it, root["visitor"].string, root["index"].string, root["page"].string, root["sync"].string, root["bare"].string == "true") }, root["at"].string?.toLongOrNull() ?: 0L,
            root["lines"].list.mapNotNull { line -> line.list.firstOrNull().string?.let { AskedBefore(it, line.list.getOrNull(1).string) } }) }
    private companion object { const val HELD = "held:"; const val MOST = 100
        val guarded: MutableSet<ProviderSessionManager> = Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap())) }
}
