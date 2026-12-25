package com.musicglass.personal.watch

import android.content.Context
import com.musicglass.personal.ProviderSessionManager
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

/** Marks whose searches are kept: the sign-in and the channel it speaks for. Nothing can be read from it; null when nobody is signed in. */
internal fun searchesMark(session: ProviderSessionManager): String? { val account = session.innerTube.sessionSnapshot(); if (!session.signedIn) return null
    return signInMark(session)?.let { sha256Hex("$it:${(account.delegatedSessionId ?: account.dataSyncId)?.substringBefore("||").orEmpty()}") } }

/** What was found out last about one account's searches: the keys of its field, when its page was read ([at]), and the searches. */
internal class PastHeld(val keys: FieldKeys?, val at: Long, val lines: List<AskedBefore>)

/**
 * The searches of the account that is signed in, as YouTube last told them, and the token they are asked for with. They are
 * kept on the phone because YouTube's page, which alone knows the token, is large and slow to come. There is room for one
 * account: whatever belongs to another is thrown away as soon as it is looked at, and all of it when the account signs out.
 */
internal class PastKeep(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("watch_searches", Context.MODE_PRIVATE)

    fun of(mark: String?): PastHeld? { val whose = prefs.getString(WHOSE, null) ?: return null
        if (mark == null || mark != whose) { wipe(); return null }
        return prefs.getString(HELD, null)?.let { said -> runCatching { readHeld(Json.parseToJsonElement(said)) }.getOrNull() } }
    fun keep(mark: String?, held: PastHeld) { if (mark == null) return wipe(); prefs.edit().putString(WHOSE, mark).putString(HELD, written(held)).apply() }
    fun wipe() = prefs.edit().clear().apply()
    /** From now on what is kept goes when [session] ends or becomes another account's, whether or not Watch is still open then. */
    fun guards(session: ProviderSessionManager) { if (guarded.add(session)) { val mine = prefs; session.onReset { val whose = mine.getString(WHOSE, null); if (whose != null && whose != searchesMark(session)) mine.edit().clear().apply() } } }

    private fun written(held: PastHeld): String = buildJsonObject { put("at", held.at); held.keys?.let { keys -> put("token", keys.token); put("visitor", keys.visitor); put("index", keys.index); put("page", keys.page); put("sync", keys.sync) }
        putJsonArray("lines") { held.lines.take(MOST).forEach { line -> addJsonArray { add(line.words); line.forget?.let { add(it) } } } } }.toString()
    private fun readHeld(root: JsonElement): PastHeld { val token = root["token"].string
        return PastHeld(token?.let { FieldKeys(it, root["visitor"].string, root["index"].string, root["page"].string, root["sync"].string) }, root["at"].string?.toLongOrNull() ?: 0L,
            root["lines"].list.mapNotNull { line -> line.list.firstOrNull().string?.let { AskedBefore(it, line.list.getOrNull(1).string) } }) }
    private companion object { const val WHOSE = "whose"; const val HELD = "held"; const val MOST = 100
        val guarded: MutableSet<ProviderSessionManager> = Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap())) }
}
