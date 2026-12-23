package com.musicglass.personal.jellyfin

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import com.musicglass.personal.OkHttpStreamDataSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What plays a song of the user's own server, or null for any other song. Nothing of it is kept on the phone. */
@OptIn(UnstableApi::class)
internal suspend fun jellyfinSource(context: Context, item: MediaItem): MediaSource? {
    val id = JellyfinId.of(item.mediaId) ?: return null
    val (sound, data) = withContext(Dispatchers.IO) {
        val account = JellyfinAccounts.get(context).all.firstOrNull { it.key == id.server } ?: throw JellyfinException(JellyfinTrouble.Refused)
        val token = account.token ?: throw JellyfinException(JellyfinTrouble.Refused); val api = JellyfinAccounts.api(context)
        JellyfinMusic(api, account).sound(id.item) to DataSource.Factory { OkHttpStreamDataSource(api.streaming, mapOf("Authorization" to api.device.header(token))) }
    }
    val ready = item.buildUpon().setUri(sound.url).setCustomCacheKey(null).apply { if (sound.converted) setMimeType(MimeTypes.APPLICATION_M3U8) }.build()
    return if (sound.converted) HlsMediaSource.Factory(data).createMediaSource(ready) else DefaultMediaSourceFactory(data).createMediaSource(ready)
}
