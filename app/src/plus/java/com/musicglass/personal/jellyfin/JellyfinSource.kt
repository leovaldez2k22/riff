package com.musicglass.personal.jellyfin

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.extractor.DefaultExtractorsFactory
import com.musicglass.personal.OkHttpStreamDataSource
import com.musicglass.personal.isWatch
import com.musicglass.personal.keep.KeepStore
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What plays a song or a film of the user's own server, or null for any other song: the copy on the phone, or the server's. */
@OptIn(UnstableApi::class)
internal suspend fun jellyfinSource(context: Context, item: MediaItem): MediaSource? {
    val id = JellyfinId.of(item.mediaId) ?: return null
    if (isWatch(item)) {
        val (film, data) = withContext(Dispatchers.IO) { val (api, account, data) = way(context, id)
            (if (item.mediaMetadata.extras?.getBoolean("live") == true) JellyfinLive(api, account).open(id.item, jellyfinProfile(live = true)) else JellyfinVideos(api, account).stream(id.item, jellyfinProfile())) to data }
        if (film.converted) JellyfinReport.sessions[item.mediaId] = film.session else JellyfinReport.sessions.remove(item.mediaId)
        // The subtitles the server hands out apart from the film; which of them shows is up to the captions switch.
        val first = film.words.firstOrNull { it.first } ?: film.words.firstOrNull()
        val words = film.words.map { MediaItem.SubtitleConfiguration.Builder(Uri.parse(it.url)).setMimeType(MimeTypes.TEXT_VTT).setLanguage(it.language).setLabel(it.name).setSelectionFlags(if (it === first) C.SELECTION_FLAG_DEFAULT else 0).build() }
        val ready = item.buildUpon().setUri(film.url).setCustomCacheKey(null).setSubtitleConfigurations(words).apply { if (film.converted) setMimeType(MimeTypes.APPLICATION_M3U8) }.build()
        return DefaultMediaSourceFactory(data).createMediaSource(ready)
    }
    val (sound, data) = withContext(Dispatchers.IO) {
        val (api, account, data) = way(context, id); JellyfinMusic(api, account).sound(id.item) to data
    }
    val ready = item.buildUpon().setUri(sound.url).setCustomCacheKey(null).apply { if (sound.converted) setMimeType(MimeTypes.APPLICATION_M3U8) }.build()
    return if (sound.converted) HlsMediaSource.Factory(data).createMediaSource(ready) else DefaultMediaSourceFactory(data).createMediaSource(ready)
}

/** The file on the phone; a converted one has no list of places to jump to, so those are worked out. */
@OptIn(UnstableApi::class)
internal suspend fun keptSource(context: Context, item: MediaItem): MediaSource? { val store = KeepStore.get(context); val file = withContext(Dispatchers.IO) { store.media(item.mediaId) } ?: return null; store.settled(); val words = store.of(item.mediaId)?.words.orEmpty(); val first = words.firstOrNull { it.first } ?: words.firstOrNull()
    val subs = words.mapNotNull { one -> val at = store.beside(item.mediaId, one.file) ?: return@mapNotNull null; MediaItem.SubtitleConfiguration.Builder(Uri.fromFile(at)).setMimeType(MimeTypes.TEXT_VTT).setLanguage(one.language).setLabel(one.name).setSelectionFlags(if (one === first) C.SELECTION_FLAG_DEFAULT else 0).build() }
    val make = DefaultMediaSourceFactory(context, DefaultExtractorsFactory().setConstantBitrateSeekingEnabled(true)); val shown = make.createMediaSource(item.buildUpon().setUri(Uri.fromFile(file)).setCustomCacheKey(null).setSubtitleConfigurations(subs).build())
    // YouTube hands out the picture and the sound apart.
    val sound = store.beside(item.mediaId, KeepStore.SOUND) ?: return shown
    return MergingMediaSource(shown, make.createMediaSource(MediaItem.fromUri(Uri.fromFile(sound)))) }

private data class Way(val api: JellyfinApi, val account: JellyfinAccount, val data: DataSource.Factory)
/** The server [id] is on, and how its files are read: with the sign-in in a header, never in an address. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
private fun way(context: Context, id: JellyfinId): Way {
    val account = JellyfinAccounts.get(context).all.firstOrNull { it.key == id.server } ?: throw JellyfinException(JellyfinTrouble.Refused)
    val token = account.token ?: throw JellyfinException(JellyfinTrouble.Refused); val api = JellyfinAccounts.api(context)
    return Way(api, account) { OkHttpStreamDataSource(api.streaming, mapOf("Authorization" to api.device.header(token))) }
}
