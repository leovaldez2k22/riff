package com.musicglass.personal.watch

import com.musicglass.personal.keep.KeepTrouble
import com.musicglass.personal.keep.KeepStopped
import com.musicglass.personal.keep.KeepRefused
import com.musicglass.personal.PlainFiles
import android.content.Context
import com.metrolist.innertubex.sabr.ExperimentalSabrApi
import com.metrolist.innertubex.sabr.SabrAudioStream
import com.metrolist.innertubex.sabr.SabrVideoStream
import com.musicglass.personal.YouTubeMusicProvider
import com.musicglass.personal.keep.KeepFile
import com.musicglass.personal.keep.KeepPlan
import com.musicglass.personal.keep.KeepStore
import com.musicglass.personal.keep.Kept
import com.musicglass.personal.keep.KeptWords
import com.musicglass.personal.sharePlaybackConnections
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.map

/** Clients YouTube refused while a video was fetched, so that the next try goes another way. */
private val refused = ConcurrentHashMap<String, Set<String>>()
/** Whose account a download was begun with: tried again after another one signed in, it goes on with the one it had, as long as a side of the app still uses that. */
private val began = ConcurrentHashMap<String, String>()
private fun keepsWith(context: Context, id: String): YouTubeMusicProvider { val accounts = WatchAccounts.get(context); val now = accounts.provider; val key = now.storageScopeKey(); val first = began.putIfAbsent(id, key) ?: key
    return if (first == key) now else accounts.base.takeIf { it.storageScopeKey() == first } ?: now.also { began[id] = key } }
private val sabr by lazy { HttpClient(OkHttp) { engine { sharePlaybackConnections() } } }

/** Where YouTube has the picture and the sound of [kept]: apart, as a rule, so they are kept as two files and played as one. */
@OptIn(ExperimentalSabrApi::class)
internal suspend fun videoKeepPlan(context: Context, kept: Kept): KeepPlan {
    val id = kept.media.removePrefix("yt:"); val provider = keepsWith(context, id); val pictured = kept.high > 0
    // For a file of its own YouTube is asked anew: what is known already may be of a kind only Riff plays.
    if (kept.phone) { PlainFiles.begin(id); provider.invalidateStream(id) }
    val stream = try { provider.resolve(id, excludedProfiles = refused[id].orEmpty(), video = pictured, download = true, maxVideoHeight = if (pictured) kept.high else 1080).getOrElse { throw KeepRefused(it) } } finally { if (kept.phone) PlainFiles.end(id) }
    if (stream.mimeType?.contains("mpegurl", true) == true) throw KeepStopped(KeepTrouble.Live)
    val soundName = if (pictured && (stream.videoUrl != null || stream.sabrVideoBootstrap != null)) KeepStore.SOUND else KeepStore.MEDIA
    val sound = stream.sabrBootstrap?.let { from -> KeepFile(soundName, "", length = from.contentLengthBytes ?: 0) { SabrAudioStream(sabr, from).chunks().map { it.data } } }
        ?: KeepFile(soundName, stream.url, headers = stream.headers, ranged = stream.boundedRange, length = stream.contentLength ?: 0)
    val picture = if (soundName == KeepStore.MEDIA) null else stream.sabrVideoBootstrap?.let { from -> KeepFile(KeepStore.MEDIA, "", length = from.selectedVideoContentLengthBytes ?: 0) { SabrVideoStream(sabr, from).chunks().map { it.data } } }
        ?: KeepFile(KeepStore.MEDIA, stream.videoUrl!!, headers = stream.headers, ranged = stream.boundedRange)
    // The words come along, in the language of the settings.
    val catalog = WatchCatalog(provider.sessionManager); val choices = WatchChoices(context); val language = wordLanguage(choices.pick(WatchPick.WordsLanguage))
    val words = if (pictured && !kept.phone) catalog.words(id).getOrNull()?.let { chooseTrack(it, language, choices.pick(WatchPick.WordsAuto)) } else null
    val text = words?.let { (track, to) -> KeptWords("words-0.vtt", to ?: track.language, if (to == null) track.name else languageName(to), true) to KeepFile("words-0.vtt", track.asked(to, "vtt"), needed = false, whole = false) }
    return KeepPlan(listOfNotNull(sound, picture, KeepFile(KeepStore.PICTURE, watchStill(id), needed = false), text?.second,
        // What to pass over comes along too, for when there is no internet.
        if (!kept.phone && choices.on(WatchSwitch.Parts) && choices.on(WatchSwitch.PartsKept)) KeepFile(PARTS_FILE, WatchExtras.shared.partsAddress(id).toString(), needed = false, whole = false) else null), words = listOfNotNull(text?.first)) { provider.invalidateStream(id); stream.profileId?.let { gone -> refused.merge(id, setOf(gone)) { a, b -> if (a.size > 3) b else a + b } } }
}
private fun watchStill(id: String) = "https://i.ytimg.com/vi/$id/hqdefault.jpg"
