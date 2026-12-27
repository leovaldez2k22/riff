package com.musicglass.desktop

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

/** How much of a song has to be heard before YouTube is told, as for the scrobbling services; half of a shorter one. */
internal const val TOLD_AFTER_MS = 30_000L
internal const val TELL_YOUTUBE_NOTICE = "Songs you play now count in your YouTube Music history. To stop that: Settings, Library & privacy"

/** A song YouTube may be told about; null for everything that stays here. */
internal data class ToldPlay(val entry: String, val videoId: String, val lengthMs: Long, val token: AccountToken)
/** Who else hears of the songs played, by name; History says so instead of "never sent anywhere" (28 December 2026). */
internal fun HostSnapshot.playsToldTo(): List<String> = buildList {
    if (!historyPrivacy.saveHistory) return@buildList
    if (tellYouTube && accountState is AccountState.SignedIn) add("YouTube Music")
    scrobbling.services.filter { it.connected && it.enabled }.forEach { add(when (it.service) { ScrobbleService.ListenBrainz -> "ListenBrainz"; ScrobbleService.LastFm -> "Last.fm" }) }
}

internal fun HostSnapshot.toldPlay(token: AccountToken): ToldPlay? {
    if (!tellYouTube || !historyPrivacy.saveHistory || accountState !is AccountState.SignedIn || !token.scope.startsWith("account_") || remoteTargetPeerId != null) return null
    val shown = asPresented(); val song = shown.currentTrack
    if (song.isLive || song.isEpisode || song.scope !in setOf(com.musicglass.data.Scopes.LOCAL, com.musicglass.data.Scopes.GUEST, token.scope)) return null
    return ToldPlay(shown.currentEntryId ?: return null, song.accountVideoId() ?: return null, song.durationMs, token)
}

/**
 * Feature 54 (owner, 24 December 2026): tells the signed-in YouTube Music account what is played, so it counts there. On
 * at first; the first time it only says so, and tells from the next song on. Nothing is sent while the listening history
 * is off, and a play that could not be told is left out.
 */
internal fun HostContext.observeYouTubePlays() {
    scope.launch(Dispatchers.IO) {
        combine(state, accounts.token) { s, token -> if (s.running) s.toldPlay(token) else null }.distinctUntilChanged().collectLatest { play ->
            if (play == null) return@collectLatest
            val enough = if (play.lengthMs > 0) minOf(TOLD_AFTER_MS, play.lengthMs / 2) else TOLD_AFTER_MS
            var heard = 0L
            while (heard < enough) {
                delay(TICK_MS) // motion: music-timed
                val now = clock.value.asPresented()
                if (now.playing && now.entryId == play.entry && !snapshot.isBuffering) heard += TICK_MS
            }
            if (!snapshot.tellYouTubeNoticed) {
                enqueue {
                    if (!snapshot.tellYouTubeNoticed) mutableState.value = snapshot.copy(tellYouTubeNoticed = true, noticeSerial = snapshot.noticeSerial + 1, notificationMessage = TELL_YOUTUBE_NOTICE)
                }
                return@collectLatest
            }
            val lease = musicSessions.lease()?.takeIf { it.token == play.token } ?: return@collectLatest
            fun told(answer: String) { val at = java.time.LocalTime.now().format(java.time.format.DateTimeFormatter.ofPattern("HH:mm")); enqueue { mutableState.value = snapshot.copy(lastPlayTold = "$answer at $at") } }
            try {
                val answer = (accountMutationFactory?.invoke(lease) ?: musicCatalog.client(lease) as? AccountMutationClient)?.reportPlay(play.videoId)
                told(when (answer?.status) { null -> "No connection to the account"; in 200..299 -> "Accepted"; 404 -> if (answer.body.isBlank()) "Refused (404)" else "YouTube named no place to count it (${answer.body})"; else -> "Refused (${answer.status})" })
            } catch (cancel: CancellationException) { throw cancel } catch (problem: Exception) {
                told("Failed (${problem.javaClass.simpleName})")
                if (problem is MusicSessionRefused && musicSessions.accepts(lease)) accountRuntime.checkSession(lease.token, forced = true)
            }
        }
    }
}
private const val TICK_MS = 1_000L
/** How long the player's signature timestamp is reused before it is read again. */
internal const val PLAYER_STAMP_MS = 6 * 60 * 60_000L

private val PLAYER_STAMP = Regex("""(?:signatureTimestamp|\bsts)["']?\s*[:=]\s*["']?(\d{5})(?!\d)""")

/** The timestamp a player script signs for; null when it states none. */
internal fun playerStampIn(script: String): Int? = PLAYER_STAMP.find(script)?.groupValues?.get(1)?.toInt()

/** The one word YouTube's player answer gives for whether the song may be played ("OK", "UNPLAYABLE"). */
internal fun playerSays(body: String): String = runCatching {
    val said = catalogRenderer(kotlinx.serialization.json.Json.parseToJsonElement(body), "playabilityStatus")?.get("status") as? kotlinx.serialization.json.JsonPrimitive
    said?.content?.takeIf { word -> word.length <= 40 && word.all { it.isLetter() || it == '_' } }
}.getOrNull() ?: "no answer"

/** YouTube's address for "this was played", from the player's answer; only its own, and only over https. */
internal fun playReportUrl(body: String): String? {
    val tracking = catalogRenderer(kotlinx.serialization.json.Json.parseToJsonElement(body), "playbackTracking") ?: return null
    val text = ((tracking["videostatsPlaybackUrl"] as? kotlinx.serialization.json.JsonObject)?.get("baseUrl") as? kotlinx.serialization.json.JsonPrimitive)?.content ?: return null
    val uri = runCatching { java.net.URI(text) }.getOrNull() ?: return null
    return text.takeIf { uri.scheme == "https" && uri.userInfo == null && (uri.host == "youtube.com" || uri.host?.endsWith(".youtube.com") == true) }
}
private const val NONCE_LETTERS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
internal fun playNonce(random: java.util.Random = java.security.SecureRandom()): String = String(CharArray(16) { NONCE_LETTERS[random.nextInt(NONCE_LETTERS.length)] })
