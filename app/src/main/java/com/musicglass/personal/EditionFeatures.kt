package com.musicglass.personal

import android.content.Context

/** The capabilities supplied by the installed edition. Shared playback owns no model runtime. */
internal interface EditionFeatures {
    val plus: Boolean
    /** The provider of the app's other side while it has an account of its own; both use one set of Google's cookies. */
    fun providerBeside(): YouTubeMusicProvider? = null
    /** Whose account a video plays with: the other side's when it has one of its own, else [listen]'s. */
    fun watchProvider(context: Context, listen: YouTubeMusicProvider): YouTubeMusicProvider = listen
    /** The app's other side and its account, beside [listen]; null in an edition with one side. */
    fun accountBeside(context: Context, listen: YouTubeMusicProvider): AccountBeside? = null
    /** [listen]'s account is about to become [incoming]: the other side keeps the one it had. */
    fun accountChanges(context: Context, listen: YouTubeMusicProvider, incoming: AccountScope) = Unit
    /** That is done, or came to nothing. */
    fun accountChanged(context: Context, listen: YouTubeMusicProvider) = Unit
    /** The account pages were left, perhaps in the middle of a sign-in that had already changed the cookies both sides use. */
    fun accountsLeft(context: Context, listen: YouTubeMusicProvider) = Unit
    fun signOutBeside(context: Context) = Unit
    /** The other side uses Listen's account from now on, whoever that is. */
    fun followListen(context: Context) = Unit
    /** Listen uses the other side's account from now on. False when that could not be done safely. */
    suspend fun giveListen(context: Context): Boolean = false
    /** 1.0: Listen and Watch, one at a time. An edition without Watch is [listen] alone. */
    @androidx.compose.runtime.Composable
    fun Sides(listen: @androidx.compose.runtime.Composable () -> Unit) = listen()
    /** 1.0: whether the phone's status bar stays while the app is open. */
    /** A link from another app the edition opens itself; Riff's own way with it is skipped then. */
    fun takesLink(context: android.content.Context, link: String): Boolean = false
    /** Where the other side left the episode [id], if it played it after [heardAt]; null otherwise. Not on the main thread. */
    fun placeBeside(context: Context, scope: String, id: String, heardAt: Long): Long? = null
    /** What the menu of a song or of an artist in Listen has of the other side: its video, and the artist's channel. [atMs] is where the song is. */
    @androidx.compose.runtime.Composable
    fun WatchActions(track: ProviderTrack?, artistId: String?, atMs: () -> Long, onDone: () -> Unit) = Unit
    val statusBar: Boolean get() = true
    /** The app was opened with [intent], before anything is shown of it. */
    fun opened(intent: android.content.Intent?) = Unit
    /** What this edition itself says once after an update from [lastSeen], above the release's cards. */
    fun updateCards(lastSeen: Int): List<WhatsNewCard> = emptyList()
    /** 1.0: about every five seconds while a video of Watch's plays, also with the app closed. */
    fun watched(context: Context, scope: String, track: ProviderTrack, positionMs: Long, durationMs: Long) = Unit
    /** 1.0: Listen's films and stations over the whole screen; the full Riff has Watch's player there. */
    @androidx.compose.runtime.Composable
    fun FilmFull(film: FullFilm, picture: @androidx.compose.runtime.Composable androidx.compose.foundation.layout.BoxScope.(VideoZoom) -> Unit) = film.Plain(picture)
    /** What lies over a film in its page, with the way into full screen. */
    @androidx.compose.runtime.Composable
    fun FilmOver(scope: androidx.compose.foundation.layout.BoxScope, playback: PlaybackGateway, onFull: () -> Unit) = scope.FullOpen(onFull)
    val statsCommand: String?
    val statsUi: EditionStatsUi?
    fun createStats(): EditionPlaybackStats?
    val blendModes: List<BlendMode>
    /** Automix plan 2.5: reads the key of an analysed window (Riff+); null where the edition reads none. */
    fun keyReader(sampleRate: Int, channels: Int): KeyReader? = null
    /** Automix plan 2.6: reads [mediaId]'s vocals in a window from [startMs] (Riff+, from Sing's kept instrumental); null where there is none. */
    fun vocalReader(context: Context, mediaId: String, sampleRate: Int, channels: Int, startMs: Long): VocalReader? = null
    /** 2.6: whether [mediaId] has what [vocalReader] reads, so an analysis made before it is read again. */
    fun hasVocals(context: Context, mediaId: String): Boolean = false
    /** Automix plan 2.8: [mediaId]'s kept whole-song structure (Riff+); null where the edition reads none or it is not read yet. */
    fun songStructure(context: Context, mediaId: String): SongStructure? = null
    /** 2.8: whether [mediaId] still wants its whole song read; never where the edition reads none. */
    fun wantsSongStructure(context: Context, mediaId: String): Boolean = false
    /** 2.8: reads [mediaId]'s whole song from [audio] (a download) and keeps its structure; inside 2.7's idle job only. */
    fun analyseSong(context: Context, mediaId: String, audio: java.io.File) = Unit
    fun audioEffects(context: Context): EditionAudio
    @androidx.compose.runtime.Composable
    fun EqualizerEntry(model: ShellModel, modifier: androidx.compose.ui.Modifier)
    @androidx.compose.runtime.Composable
    /** [playback] is null where no player is at hand (previews and tests); Riff+ then leaves out the key control. */
    fun EqualizerPage(model: ShellModel, bottom: androidx.compose.ui.unit.Dp, playback: PlaybackGateway?)
    /**
     * Feature 15: Riff+'s "Export as M4A" host owned above the Downloads list so scrolling a row off screen never
     * disposes an in-flight export (AND-UI-PLAYER-4-01). Riff offers nothing: null.
     */
    @androidx.compose.runtime.Composable
    fun downloadExport(onNotice: (String) -> Unit): ((ProviderTrack, String, Long) -> Unit)?
    /** Feature 10: whether Riff+'s visualizer is on (null: not offered), turning it on or off, and the strip itself. */
    fun visualizerShown(context: Context): Boolean?
    fun showVisualizer(context: Context, on: Boolean)
    @androidx.compose.runtime.Composable
    fun Visualizer(playback: PlaybackGateway)
    /** Feature 23: Riff+'s pitch steps under the speed control; Riff shows nothing. */
    @androidx.compose.runtime.Composable
    fun PitchControl(playback: PlaybackGateway)
    /** Feature 13: Riff+'s mixes from Encore, a Home shelf below speed dial; Riff shows nothing. */
    @androidx.compose.runtime.Composable
    fun HomeMixes(provider: YouTubeMusicProvider, playback: PlaybackGateway, onCover: (String?) -> Unit)
    /** Feature 17: whether Riff+'s "About this song" is offered, and its panel; Riff offers neither. */
    val songBackground: Boolean
    @androidx.compose.runtime.Composable
    fun SongBackgroundPanel(title: String, artist: String, onDismiss: () -> Unit)
    /**
     * Feature 21: called as MainActivity starts, before anything is drawn. Riff+ applies its accent, launch screen
     * and launcher icon; Riff clears a launch screen Riff+ left behind.
     */
    fun onActivityCreate(activity: android.app.Activity)
    /** Feature 21: how the startup logo is drawn; it follows the launcher icon. */
    fun startupLook(context: Context): StartupLook
    /** Feature 21: the widgets' accent (ARGB) when Riff+ tints the app; null keeps Riff's pink. */
    fun widgetAccent(context: Context): Int?
    /** Phase 3 (Riff+): updates the app accent from the playing song's cover colour when Match artwork is active. */
    fun onArtworkColor(context: Context, color: androidx.compose.ui.graphics.Color) = Unit
    /** Feature 21: Riff+'s Appearance page, opened from Look and feel; Riff has none. */
    val appearance: Boolean
    @androidx.compose.runtime.Composable
    fun AppearanceEntry(model: ShellModel)
    /** What the other side keeps on this phone, for a copy of Riff's data and for the user's other devices; null where there is no other side. */
    fun sideData(context: Context): SideData? = null
    /** What the car may play of the other side, in Library; null where there is none. */
    fun carVideos(context: Context): CarVideos? = null
    /** The app icon's shortcuts, with what the other side adds to [listen]. */
    fun shortcuts(context: Context, listen: List<android.content.pm.ShortcutInfo>): List<android.content.pm.ShortcutInfo> = listen
    /** What only this edition has of settings that a copy of Riff's data carries. */
    val travels: List<SettingSpec> get() = emptyList()
    @androidx.compose.runtime.Composable
    fun AppearancePage(model: ShellModel, bottom: androidx.compose.ui.unit.Dp)
    /** The user's own Jellyfin servers, opened from Library and privacy; Lite has none. */
    val jellyfin: Boolean get() = false
    /** What plays a song of the user's own server; null where there is none. */
    fun keptHere(mediaId: String): Boolean = false
    suspend fun ownSource(context: Context, item: androidx.media3.common.MediaItem): androidx.media3.exoplayer.source.MediaSource? = null
    /** The app's main process has started; before anything is shown. */
    fun appStarted(context: Context) = Unit
    /** Whether a picture's address belongs to a server the user is signed in to. */
    fun ownArtwork(url: String): Boolean = false
    /** Whether a server's songs and YouTube Music's may stand in one queue. */
    fun sharesQueue(context: Context): Boolean = true
    /** Library's way into the server's music. */
    @androidx.compose.runtime.Composable
    fun OwnServerRow(model: ShellModel) = Unit
    @androidx.compose.runtime.Composable
    fun OwnServerPage(model: ShellModel, bottom: androidx.compose.ui.unit.Dp, route: Route.OwnServer, playback: PlaybackGateway, onNotice: (String) -> Unit) = Unit
    /** What the user's own server has for a search in Listen, beside what YouTube Music found. */
    @androidx.compose.runtime.Composable
    fun OwnServerFound(words: String, model: ShellModel, playback: PlaybackGateway, onNotice: (String) -> Unit) = Unit
    /** Every few seconds while the player lives, and with no item once it ends: what the user's own server, or YouTube, is told of where a song or a film is. [lengthMs] is 0 for what is live. */
    fun ownTick(context: Context, item: androidx.media3.common.MediaItem?, placeMs: Long, playing: Boolean, lengthMs: Long = 0L, speed: Float = 1f) = Unit
    /** The lyrics the user's own server has of one of its songs. */
    suspend fun ownLyrics(context: Context, mediaId: String, durationMs: Long): LyricsDocument? = null
    @androidx.compose.runtime.Composable
    fun JellyfinEntry(model: ShellModel) = Unit
    @androidx.compose.runtime.Composable
    fun JellyfinPage(model: ShellModel, bottom: androidx.compose.ui.unit.Dp, onNotice: (String) -> Unit) = Unit
    /** Settings, Jellyfin, managing the server. */
    @androidx.compose.runtime.Composable
    fun JellyfinManagePage(model: ShellModel, bottom: androidx.compose.ui.unit.Dp, onNotice: (String) -> Unit) = Unit
    /** Feature 18: Riff+ orders the songs to come by key and tempo; Riff's session has no such command. */
    val queueOrder: Boolean
    /** 1.0: YouTube Music's mixes ("All", "Familiar", "Discover") under the queue's Autoplay. */
    val queueMixes: Boolean get() = false
    /** Feature 20 (Riff+): Sing, vocals removed from songs on the phone; false where the edition has none. */
    val sing: Boolean
    /** Feature 24 (Riff+): Blend with a friend by QR, on Phone playlists; nothing where the edition has none. */
    @androidx.compose.runtime.Composable
    fun BlendWithFriend(provider: YouTubeMusicProvider, playback: PlaybackGateway, onNotice: (String) -> Unit)
    @androidx.compose.runtime.Composable
    fun SingPanel(playback: PlaybackGateway, onDismiss: () -> Unit)
    /** 1.0: playlists that fill themselves, on the page of the phone's playlists; Lite has none. */
    @androidx.compose.runtime.Composable
    fun SmartLists(provider: YouTubeMusicProvider, playback: PlaybackGateway, onNotice: (String) -> Unit) = Unit
    /** 1.0: the way to a playlist whose link was pasted, and its page; Lite has neither. [onOpen]: it is being opened. */
    @androidx.compose.runtime.Composable
    fun PlaylistLinkEntry(model: ShellModel, onOpen: () -> Unit = {}) = Unit
    @androidx.compose.runtime.Composable
    fun PlaylistLinkPage(model: ShellModel, bottom: androidx.compose.ui.unit.Dp, provider: YouTubeMusicProvider, onNotice: (String) -> Unit) = Unit
    /** 1.0: whether the home screen blurs what lies behind a widget, so that Riff's let it through; Lite's never do. */
    fun glassWidgets(context: Context): Boolean = false
    /** Settings, Downloads: Sing's storage and its Clear (Riff+). */
    @androidx.compose.runtime.Composable
    fun SingStorageRow(onNotice: (String) -> Unit)
    /** The cache that keeps its own size (the full Riff): its part at the top of the Storage page. [onCleaned]: sizes changed. */
    @androidx.compose.runtime.Composable
    fun CacheKeeperPart(onNotice: (String) -> Unit, onCleaned: () -> Unit) = Unit
    /** The music cache is open, its play counts are loaded and its daily rules have run. Called on I/O. */
    fun cacheReady(context: Context) = Unit
    /** Feature 18: the queue's action for it, beside Reshuffle; Riff shows nothing. */
    @androidx.compose.runtime.Composable
    fun QueueOrderAction(playback: PlaybackGateway)
    /** Phase 2 & 6.1 (Riff+): Night mode, Vocal clarity, and 3D sound tiles on Sound settings; empty in Riff. */
    @androidx.compose.runtime.Composable
    fun SoundExtras() = Unit
    /** Look and feel: whether one tap on the icon switches between Listen and Watch; nothing where there is one side. */
    @androidx.compose.runtime.Composable
    fun SideSwitchTile() = Unit
    /** More words the search in Settings finds Look and feel by. */
    val lookWords: Int? get() = null
    /** Phase 6.2 (Riff+): Running mode tile on Playback settings; empty in Riff. */
    @androidx.compose.runtime.Composable
    fun PlaybackExtras() = Unit
    /** Phase 2 (Riff+): Night mode and Vocal clarity sheet from the player's Playback tools; empty in Riff. */
    @androidx.compose.runtime.Composable
    fun PlayerSoundSheet(onDismiss: () -> Unit) = Unit
    /** Phase 2.3 (Riff+): Sleep queue button inside the sleep timer dialog; empty in Riff. */
    @androidx.compose.runtime.Composable
    fun SleepQueueAction(playback: PlaybackGateway, onDismiss: () -> Unit) = Unit
    /** Phase 2.4 (Riff+): Ringtone & clip editor with waveform + fade + Save clip; Riff opens [RingtoneDialog]. */
    @androidx.compose.runtime.Composable
    fun RingtoneEditor(track: ProviderTrack, scopeKey: String, durationMs: Long, onDismiss: () -> Unit, onNotice: (String) -> Unit) =
        RingtoneDialog(track, scopeKey, durationMs, onDismiss, onNotice)
    /** Phase 5 (Riff+): starts a "Sounds like this" queue from analysed songs on the phone; no-op in Riff. */
    fun playSimilarSongs(context: Context, track: ProviderTrack, playback: PlaybackGateway, onNotice: (String) -> Unit) = Unit
    /** Phase 4 (Riff+): [doc] (plain lyrics) with times worked out on the phone, or null; Riff times none. */
    suspend fun timePlainLyrics(context: Context, mediaId: String, durationMs: Long, doc: LyricsDocument): LyricsDocument? = null
    fun hasBeatModel(context: Context): Boolean
    fun beatAnalysis(context: Context): BeatAnalysis?
    /** Releases optional edition-only native/model memory (e.g. idle ONNX BeatModel in Riff+); no-op in Riff. */
    fun trimMemory() = Unit
    /** Hybrid animated artwork: post-EQ bass pulse getter in Riff+ (0f in Riff, zero mic access). */
    @androidx.compose.runtime.Composable
    fun rememberArtworkPulse(active: Boolean, remote: Boolean): () -> Float = { 0f }
    /** Every answer about a video as YouTube sent it, on the thread it came on, for what the edition shows beyond the stream; Riff has no use for it. */
    fun playerAnswered(answer: kotlinx.serialization.json.JsonObject) = Unit
}

/** The other side of the app, Listen's or Watch's; null where the edition has one side only. */
internal val LocalOtherSide = androidx.compose.runtime.staticCompositionLocalOf<OtherSide?> { null }
/**
 * [open] asks which side first, [swift] goes there at once with a short crossing, [cross] goes there as it always does. [atOnce]: the
 * user chose that one tap on the icon switches; holding it asks then, and holding goes straight there otherwise.
 */
internal class OtherSide(private val open: (cross: () -> Unit) -> Unit, private val swift: (cross: () -> Unit) -> Unit, val atOnce: () -> Boolean, private val cross: () -> Unit) {
    fun tap(cross: () -> Unit = this.cross) = if (atOnce()) swift(cross) else open(cross)
    fun hold(cross: () -> Unit = this.cross) = if (atOnce()) open(cross) else cross()
    /** What holding the icon does, for a screen reader. */
    fun holdWords(): String = string(if (atOnce()) R.string.side_hold_choose else R.string.side_hold_straight)
    fun straight() = cross()
}
/**
 * What the side that is open does the moment it is left, by whichever way: the icon, a link, a shortcut or a widget. [stays]: it
 * is open again before the other one came.
 */
internal class SideDoor { var leaves: (() -> Unit)? = null; var stays: (() -> Unit)? = null }
internal val LocalSideDoor = androidx.compose.runtime.staticCompositionLocalOf<SideDoor?> { null }

/** The 16 startup animation variants matching Riff's 16 launcher icon designs. */
internal enum class StartupStyle(val key: String) {
    Classic("a"), Filled("c"), Crossed("d"), Outline("e"), Light("f"), Duo("h"), Ink("i"),
    Split("split"), Horizon("horizon"), Deep("deep"), Pastel("pastel"),
    Stripes("stripes"), Dots("dots"), Duotone("duotone"), Corner("corner"), Ring("ring");

    companion object {
        fun of(key: String?): StartupStyle = entries.firstOrNull { it.key == key } ?: Classic
    }
}

/** Linearly blends two opaque ARGB colours by [t] in 0..1. */
internal fun blendStartupArgb(a: Long, b: Long, t: Float): Long {
    val u = t.coerceIn(0f, 1f)
    fun ch(shift: Int): Long {
        val ca = (a shr shift) and 0xFFL
        val cb = (b shr shift) and 0xFFL
        return (ca + ((cb - ca) * u)).toLong().coerceIn(0L, 255L)
    }
    return 0xFF000000L or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
}

/**
 * The startup logo's colours and bespoke animation style: [ribbons] in front; [partner] for two-colour/crossing/split
 * designs; [tile] under the ribbons; [style] selects the choreographed animation matching the chosen icon design;
 * [accent] and [glowSecondary] drive the sweeping ambient radial glows behind the logo.
 */
internal data class StartupLook(
    val ribbons: Long = 0xFFF45B9A,
    val partner: Long? = null,
    val tile: Long? = null,
    val style: StartupStyle = StartupStyle.Classic,
    val accent: Long = ribbons,
    val glowSecondary: Long = partner ?: 0xFF8B6CF2,
)

/** A decoded window can be analysed without exposing a native runtime to shared playback. */
internal fun interface BeatAnalysis {
    fun beats(mono: FloatArray, rate: Int, startMs: Long): BeatGrid?
}

/** Who [item] is asked for with: a video plays with Watch's account, all else with Listen's ([listen]). One service plays both. */
internal fun providerOf(context: Context, listen: YouTubeMusicProvider, item: androidx.media3.common.MediaItem?): YouTubeMusicProvider =
    if (isWatch(item)) Edition.watchProvider(context, listen) else listen
/** Whose name what [who] streams is kept under in the disk cache; [current] is Listen's. */
internal fun cacheScope(who: YouTubeMusicProvider, listen: YouTubeMusicProvider, current: String): String = if (who === listen) current else who.storageScopeKey()
