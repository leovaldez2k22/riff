package com.musicglass.personal

import android.content.Context
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.playlist.DefaultHlsPlaylistParserFactory
import androidx.media3.exoplayer.hls.playlist.HlsMediaPlaylist
import androidx.media3.exoplayer.hls.playlist.HlsMultivariantPlaylist
import androidx.media3.exoplayer.hls.playlist.HlsPlaylist
import androidx.media3.exoplayer.hls.playlist.HlsPlaylistParserFactory
import androidx.media3.exoplayer.upstream.ParsingLoadable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * 0.46.0 (plan 10): whether a station or an episode is listened to or watched. Songs are only ever listened to.
 * Service and UI live in the app process: the page that shows the picture says so here and [PictureSwitch], in the service,
 * gets a stream with or without it.
 */
internal object PlaybackModes {
    /** What the person chose for what plays now. */
    var watch by mutableStateOf(false)
    /** False with the app in the background or the screen off: nobody sees the picture, so nothing fetches it. */
    var seen by mutableStateOf(true)
    /** Rises when a picture was asked for and could not be had; Listen goes on. */
    var failures by mutableIntStateOf(0)
    /** Chosen video quality cap (default 1080p; no mobile-data cap). */
    var quality by mutableStateOf(DEFAULT_VIDEO_QUALITY)
    /** Whether closed captions/subtitles are enabled on video playback. */
    var captions by mutableStateOf(false)
    /** The phone is silent and captions are wanted then. */
    var quiet by mutableStateOf(false)
    val words get() = captions || quiet
    /** The speed the next video of Watch starts at; songs and episodes keep their own ([PlaybackSpeeds]). */
    @Volatile var watchSpeed = 1f
    /** Whether Watch passes over silence, whatever the setting for songs says. */
    @Volatile var watchSkipsSilence = false
    /** Whether Watch plays loud and quiet videos equally loud. */
    @Volatile var watchEvens = false
    /** More is loaded before a video begins and ahead of it, for slow internet. */
    @Volatile var watchAhead = false
    /** How much later than its sound a picture is shown, for headphones that are late themselves. */
    @Volatile var pictureLateUs = 0L
    /** What Watch's settings ask of a video's stream; null in Listen, which takes what comes. */
    @Volatile var wishes: StreamWishes? = null
    /** The media id of what is about to be replaced: neither its picture nor another quality of it is fetched any more. */
    @Volatile var leaving: String? = null
    fun watches(item: MediaItem?) = item?.mediaMetadata?.extras?.getBoolean(WATCH_ITEM) == true
    val picture get() = watch && seen

    /** True while Watch is shown: its own quality holds, also when the service starts after it. */
    @Volatile var watchDecides = false
    fun loadDefaultQuality(context: Context) { if (!watchDecides) quality = defaultVideoQuality(context); captions = prefs(context).getBoolean("captions", captions) }
    fun keepCaptions(context: Context) = prefs(context).edit().putBoolean("captions", captions).apply()

    private fun prefs(context: Context) = context.getSharedPreferences("playback_mode", Context.MODE_PRIVATE)
    fun chosen(context: Context, station: Boolean) = prefs(context).getBoolean(if (station) "station" else "episode", false)
    fun choose(context: Context, station: Boolean, watching: Boolean) { watch = watching; prefs(context).edit().putBoolean(if (station) "station" else "episode", watching).apply() }
    /** Something else starts: the last choice for its kind, and on mobile data sound until the picture is asked for. */
    fun start(context: Context, station: Boolean) { watch = startsWatching(chosen(context, station), MeteredNetwork.metered(context) || dataSaverOn(context)) }
}
/**
 * [codec] is the only kind of picture wanted ("vp9", "av01", "avc1"), [softly] the kinds this phone's chip cannot play, [hdr]
 * whether HDR pictures may come, [small] the smallest version of each size, [language] an automatic dub, and [client] what
 * Riff connects as first. A wish that would leave a size without a picture is dropped for that size.
 */
internal data class StreamWishes(val codec: String? = null, val softly: Set<String> = emptySet(), val hdr: Boolean = true, val small: Boolean = false, val language: String? = null, val client: String? = null)
internal fun startsWatching(chosen: Boolean, metered: Boolean) = chosen && !metered

/** Only live streams and what is not music can have a picture. */
internal fun takesPicture(live: Boolean, music: Boolean) = live || !music
internal fun takesPicture(item: MediaItem) = item.mediaMetadata.extras.let { it != null && takesPicture(it.getBoolean("live"), it.getBoolean("music", true)) }

internal enum class PictureStep { Nothing, Show, Hide, Reload }
/**
 * What brings the stream in line with [wanted]. [has]: its stream came with a picture; [apart]: in a stream of its own, which
 * can stop and start by itself while the sound goes on. A station's picture is one with its sound, so it needs another stream.
 */
internal fun pictureStep(wanted: Boolean, able: Boolean, has: Boolean, apart: Boolean): PictureStep = when {
    !able -> PictureStep.Hide
    wanted -> if (has) PictureStep.Show else PictureStep.Reload
    has && !apart -> PictureStep.Reload
    else -> PictureStep.Hide
}

internal enum class QualitySwitchAction { None, FlushSeek, ReloadStream }
/** What a manual video quality change must do immediately so buffered old-resolution segments are flushed. */
internal fun qualitySwitchAction(wanted: Boolean, able: Boolean, has: Boolean, qualityChanged: Boolean, hls: Boolean): QualitySwitchAction = when {
    !qualityChanged || !wanted || !able || !has -> QualitySwitchAction.None
    hls -> QualitySwitchAction.FlushSeek
    else -> QualitySwitchAction.ReloadStream
}

/** Follows [PlaybackModes] in the service, where it goes on working with the app closed. */
internal class PictureSwitch(scope: CoroutineScope, private val player: ExoPlayer, private val context: Context, private val reload: suspend (String, Boolean, Boolean) -> Boolean) {
    private var moved by mutableIntStateOf(0)
    private var appliedQuality: VideoQuality = PlaybackModes.quality
    /** The player's own level is touched only when this changes: otherwise it belongs to the crossfade. */
    private var silent = false
    private fun hush() { val now = screenMute.value && PlaybackModes.watches(player.currentMediaItem); if (now != silent) { silent = now; player.volume = if (now) 0f else 1f } }
    init {
        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                PlaybackModes.leaving = null
                hush()
                if (PlaybackModes.picture && mediaItem != null && takesPicture(mediaItem) && mediaItem.mediaMetadata.extras?.getBoolean("video") == true) {
                    player.showPicture(true, context)
                }
                VideoWords.over(); moved++
            }
            override fun onCues(cueGroup: androidx.media3.common.text.CueGroup) = VideoWords.say(cueGroup)
            override fun onTracksChanged(tracks: androidx.media3.common.Tracks) = player.chooseWords(tracks)
        })
        scope.launch { snapshotFlow { listOf(PlaybackModes.picture, PlaybackModes.seen, moved, PlaybackModes.quality, PlaybackModes.words, SoundTracks.turn) }.collectLatest {
            val wanted = PlaybackModes.picture; val seen = PlaybackModes.seen
            // A glance at another app should not cost a station two gaps.
            if (!wanted && !seen && PlaybackModes.watch) delay(LEAVE_MS)
            follow(wanted); player.chooseWords()
        } }
        scope.launch { snapshotFlow { PlaybackModes.captions }.collectLatest { PlaybackModes.keepCaptions(context) } }
        scope.launch { snapshotFlow { VideoWords.picked to VideoWords.language }.collectLatest { player.chooseWords() } }
        scope.launch { screenMute.collect { hush() } }
    }
    private suspend fun follow(wanted: Boolean) {
        val item = player.currentMediaItem ?: return; val extras = item.mediaMetadata.extras
        val able = takesPicture(item)
        val has = extras?.getBoolean("video") == true
        val quality = PlaybackModes.quality
        val qualityChanged = quality != appliedQuality
        appliedQuality = quality
        // Another language of the same video is another stream, taken up where this one is.
        SoundTracks.changed?.takeIf { it == item.mediaId.removePrefix("yt:") }?.let { id ->
            if (wanted && able) player.showPicture(true, context)
            if (!reload(item.entryId(), wanted && able, true) && SoundTracks.picked(id) != null) SoundTracks.giveUp(id)
            SoundTracks.taken(id); return
        }
        // Another video was tapped: what is asked of it now must not bring this one, paused, in between.
        if (PlaybackModes.leaving == item.mediaId) return
        val isHls = item.localConfiguration?.mimeType == androidx.media3.common.MimeTypes.APPLICATION_M3U8
        when (qualitySwitchAction(wanted, able, has, qualityChanged, isHls)) {
            QualitySwitchAction.FlushSeek -> {
                player.showPicture(true, context)
                val targetPos = if (extras?.getBoolean("live") == true) C.TIME_UNSET else player.currentPosition.coerceAtLeast(0L)
                player.seekTo(player.currentMediaItemIndex, targetPos)
                return
            }
            QualitySwitchAction.ReloadStream -> {
                player.showPicture(true, context)
                reload(item.entryId(), true, true)
                return
            }
            QualitySwitchAction.None -> Unit
        }
        when (pictureStep(wanted, able, has, extras?.getString("videoUri") != null)) {
            PictureStep.Show -> player.showPicture(true, context)
            PictureStep.Hide -> player.showPicture(false, context)
            PictureStep.Reload -> { if (wanted) player.showPicture(true, context)
                if (!reload(item.entryId(), wanted, false) && wanted && player.currentMediaItem === item) { PlaybackModes.watch = false; PlaybackModes.failures++ }
                if (!wanted) player.showPicture(false, context) }
            PictureStep.Nothing -> Unit
        }
    }
    private companion object { const val LEAVE_MS = 10_000L }
}
private fun Player.showPicture(on: Boolean, context: Context) {
    val (maxW, maxH) = effectiveVideoSize(PlaybackModes.quality, MeteredNetwork.metered(context))
    trackSelectionParameters = trackSelectionParameters.buildUpon()
        .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, !on)
        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !on || !PlaybackModes.words)
        // Watch: as large either way, for tall videos too, and what was chosen rather than what the connection seems to bear.
        .setMaxVideoSize(maxW, if (PlaybackModes.wishes == null) maxH else maxW)
        .setForceHighestSupportedBitrate(on && PlaybackModes.wishes != null && PlaybackModes.quality != VideoQuality.Auto && currentMediaItem?.mediaMetadata?.extras?.getBoolean("live") != true).build()
}
/** The player as songs need it: decoded sound only (amplification needs it), and no picture until one is asked for. */
@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
internal fun soundOnly(now: TrackSelectionParameters): TrackSelectionParameters = now.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true)
    .setAudioOffloadPreferences(TrackSelectionParameters.AudioOffloadPreferences.Builder().setAudioOffloadMode(TrackSelectionParameters.AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_DISABLED).build()).build()

/**
 * When a station's sound is not to be had alone, its playlist with the picture is played without showing it. Media3 then
 * stays with the first entry, so the one that costs the least and still has good sound goes first (360p, at most 430 MB an hour);
 * on mobile data [small] the least of all (144p, 120 MB, with sound of 48 kbps).
 */
@OptIn(UnstableApi::class)
internal class CheapestFirstPlaylists(private val small: Boolean) : HlsPlaylistParserFactory {
    private val usual = DefaultHlsPlaylistParserFactory()
    override fun createPlaylistParser(): ParsingLoadable.Parser<HlsPlaylist> = usual.createPlaylistParser().let { parser ->
        ParsingLoadable.Parser { uri, input -> parser.parse(uri, input).let { if (it is HlsMultivariantPlaylist) cheapestFirst(it) else it } } }
    override fun createPlaylistParser(multivariantPlaylist: HlsMultivariantPlaylist, previousMediaPlaylist: HlsMediaPlaylist?) =
        usual.createPlaylistParser(multivariantPlaylist, previousMediaPlaylist)
    private fun cheapestFirst(p: HlsMultivariantPlaylist) = HlsMultivariantPlaylist(p.baseUri, p.tags, p.variants.sortedWith(compareBy({ !small && !goodSound(it.format.codecs) }, { it.format.bitrate })),
        p.videos, p.audios, p.subtitles, p.closedCaptions, p.muxedAudioFormat, p.muxedCaptionFormats, p.hasIndependentSegments, p.variableDefinitions, p.sessionKeyDrmInitData, p.contentSteeringInfo)
}
/** AAC-LC, 128 kbps and more; the smallest variants have HE-AAC at 48. */
internal fun goodSound(codecs: String?) = codecs?.contains("mp4a.40.2") == true
/** As far behind the station as its playlist allows, so that a slow part does not stop the sound; and never faster or slower to catch up. */
internal val LIVE_DISTANCE = MediaItem.LiveConfiguration.Builder().setTargetOffsetMs(30_000).setMinPlaybackSpeed(1f).setMaxPlaybackSpeed(1f).build()
