package com.musicglass.personal.jellyfin

import android.content.Context
import com.musicglass.personal.LyricsDocument
import com.musicglass.personal.ProviderTrack
import com.musicglass.personal.keep.KeepPlan
import com.musicglass.personal.keep.KeepStopped
import com.musicglass.personal.keep.KeepStore
import com.musicglass.personal.keep.KeepTrouble
import com.musicglass.personal.keep.Kept
import com.musicglass.personal.watch.episodeWords
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** A server's songs and films kept on the phone. */
internal fun ProviderTrack.toKeep(order: Int) = Kept(videoId, film = false, title, artist, album, ((durationMs ?: 0) / 1000).toInt(), artworkUrl, order)
internal fun JellyfinFilm.toKeep() = Kept(id, film = true, title, series, if (kind == JellyfinKind.Episode) episodeWords() else year, seconds, order = (season ?: 0) * 1_000 + (episode ?: 0), placeMs = placeMs)
internal fun Kept.asTrack() = ProviderTrack(id, title, by, artwork, album = album, durationMs = seconds * 1000L)
/** What a server knows of a kept film, for a page without it. */
internal fun Kept.asFilm() = JellyfinFilm(id, if (by.isEmpty()) JellyfinKind.Film else JellyfinKind.Episode, title, if (by.isEmpty()) album else "", seconds, series = by, placeMs = placeMs)

/** Where the files of [kept] are: the server's own file, or a converted one when this phone cannot play that. */
internal suspend fun jellyfinKeepPlan(context: Context, kept: Kept): KeepPlan = withContext(Dispatchers.IO) {
    val id = JellyfinId.of(kept.id) ?: throw KeepStopped(KeepTrouble.Server); val account = JellyfinAccounts.get(context).all.firstOrNull { it.key == id.server }
    val token = account?.token ?: throw KeepStopped(KeepTrouble.Refused); val api = JellyfinAccounts.api(context); val headers = mapOf("Authorization" to api.device.header(token))
    try { if (kept.film) JellyfinVideos(api, account).keep(id.item, jellyfinProfile(), headers) else KeepPlan(JellyfinMusic(api, account).keep(id.item), headers) }
    catch (e: JellyfinException) { throw when (e.trouble) { JellyfinTrouble.Unreachable -> IOException(e); JellyfinTrouble.Refused -> KeepStopped(KeepTrouble.Refused); else -> KeepStopped(KeepTrouble.Server) } }
}

/** The lyrics that came with a kept song. */
internal fun keptLyrics(context: Context, mediaId: String, durationMs: Long): LyricsDocument? = KeepStore.get(context).beside(mediaId, KeepStore.LYRICS)?.let { file -> try { lyricsIn(file.readText(), durationMs) } catch (_: IOException) { null } }

/** Notes where a kept film is; [known] when the server was told too. */
internal fun notePlace(context: Context, mediaId: String, placeMs: Long, known: Boolean) { val store = KeepStore.get(context); if (store.of(mediaId)?.film == true) store.change(mediaId) { it.copy(placeMs = placeMs, unsent = !known) } }
/** Where a kept film was left, for when its server does not answer; the beginning once it was watched to its end. */
internal suspend fun keptPlace(context: Context, id: String): Long { val store = KeepStore.get(context); store.settled(); return store.of(id)?.let { if (it.seconds > 0 && it.placeMs > it.seconds * 950L) 0 else it.placeMs } ?: 0 }
/** Tells [account]'s server the places it does not know, because it was out of reach then. Blocks. */
internal fun sendPlaces(context: Context, api: JellyfinApi, account: JellyfinAccount) { val store = KeepStore.get(context); val token = account.token ?: return
    store.all.value.filter { it.unsent && it.id.startsWith("${JellyfinId.MARK}${account.key}:") }.forEach { one -> val ended = one.seconds > 0 && one.placeMs > one.seconds * 950L
        try { api.call(account.server.url, "/UserItems/${JellyfinId.of(one.id)!!.item}/UserData", buildJsonObject { put("PlaybackPositionTicks", if (ended) 0 else one.placeMs * JellyfinMusic.TICKS_A_MS); put("Played", ended) }, token, listOf("userId" to account.userId))
            store.change(one.id) { if (it.placeMs == one.placeMs) it.copy(unsent = false) else it } } catch (_: JellyfinException) { return } } }
