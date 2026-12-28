package com.musicglass.personal

import com.musicglass.personal.watch.ListenOver
import android.content.Context
import kotlinx.coroutines.launch

@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
internal object Edition : EditionFeatures {
    override val plus = true
    @androidx.compose.runtime.Composable
    override fun Sides(listen: @androidx.compose.runtime.Composable () -> Unit) { FullWindow(); com.musicglass.personal.watch.WatchSides(listen) }
    override val statusBar get() = ListenShows.now
    override fun opened(intent: android.content.Intent?) {
        // The app's first session was just made, before the first page is drawn; Watch's own, if there is one, comes with it.
        AppContainer.existing()?.existingProvider()?.let { com.musicglass.personal.watch.WatchAccounts.get(it.appContext).ready() }
        com.musicglass.personal.watch.openedByWatch(intent)
    }
    override fun providerBeside() = com.musicglass.personal.watch.WatchAccounts.apartNow
    override fun watchProvider(context: Context, listen: YouTubeMusicProvider) = com.musicglass.personal.watch.WatchAccounts.beside(context, listen)?.provider ?: listen
    override fun accountBeside(context: Context, listen: YouTubeMusicProvider): AccountBeside? = com.musicglass.personal.watch.WatchAccounts.beside(context, listen)?.asWatch
    override fun accountChanges(context: Context, listen: YouTubeMusicProvider, incoming: AccountScope) { com.musicglass.personal.watch.WatchAccounts.beside(context, listen)?.listenChanges(incoming) }
    override fun accountChanged(context: Context, listen: YouTubeMusicProvider) { com.musicglass.personal.watch.WatchAccounts.beside(context, listen)?.listenChanged() }
    override fun accountsLeft(context: Context, listen: YouTubeMusicProvider) { com.musicglass.personal.watch.WatchAccounts.beside(context, listen)?.mend() }
    override fun signOutBeside(context: Context) = com.musicglass.personal.watch.WatchAccounts.get(context).leave()
    override fun followListen(context: Context) = com.musicglass.personal.watch.WatchAccounts.get(context).join()
    override suspend fun giveListen(context: Context) = com.musicglass.personal.watch.WatchAccounts.get(context).giveListen()
    override fun takesLink(context: Context, link: String) = com.musicglass.personal.watch.takeLink(context, link)
    override fun watched(context: Context, scope: String, track: ProviderTrack, positionMs: Long, durationMs: Long) {
        if (!historyEnabled(context) || !com.musicglass.personal.watch.keepsHistory(context)) return
        // The service knows Listen's name for the owner; what is watched belongs to whom Watch is signed in as.
        val now = System.currentTimeMillis(); val owner = com.musicglass.personal.watch.WatchAccounts.get(context).owner(scope)
        EncoreWriter.post { runCatching { com.musicglass.personal.watch.WatchStore.get(context).watched(owner, track, positionMs, durationMs, now) } }
    }
    @androidx.compose.runtime.Composable
    override fun FilmFull(film: FullFilm, picture: @androidx.compose.runtime.Composable androidx.compose.foundation.layout.BoxScope.(VideoZoom) -> Unit) = com.musicglass.personal.watch.ListenFull(film, picture)
    @androidx.compose.runtime.Composable
    override fun FilmOver(scope: androidx.compose.foundation.layout.BoxScope, playback: PlaybackGateway, onFull: () -> Unit) = scope.ListenOver(playback, onFull)
    override fun placeBeside(context: Context, scope: String, id: String, heardAt: Long) = com.musicglass.personal.watch.placeForListen(context, com.musicglass.personal.watch.WatchAccounts.get(context).owner(scope), id, heardAt)
    @androidx.compose.runtime.Composable
    override fun WatchActions(track: ProviderTrack?, artistId: String?, atMs: () -> Long, onDone: () -> Unit) = com.musicglass.personal.watch.SongWatchActions(track, artistId, atMs, onDone)
    override val statsCommand = GET_NERD_STATS
    override val statsUi: EditionStatsUi = PlusStatsUi
    override fun createStats(): EditionPlaybackStats = NerdStatsCollector()
    override val blendModes = BlendMode.entries.toList()
    override fun keyReader(sampleRate: Int, channels: Int): KeyReader = ChromaKeyReader(sampleRate, channels)
    override fun vocalReader(context: Context, mediaId: String, sampleRate: Int, channels: Int, startMs: Long): VocalReader? =
        SingStore.get(context).open(mediaId)?.takeIf { it.rate == sampleRate && it.channels == channels }?.let { StemVocalReader(it, startMs) }
    override fun hasVocals(context: Context, mediaId: String) = SingStore.get(context).has(mediaId)
    override fun songStructure(context: Context, mediaId: String) = SongStructureStore.get(context).read(mediaId)
    override fun wantsSongStructure(context: Context, mediaId: String) = BeatModel.present(context) && SongStructureStore.get(context).read(mediaId) == null
    override fun analyseSong(context: Context, mediaId: String, audio: java.io.File) {
        val struct = SongStructureReader.read(context, audio)?.also { SongStructureStore.get(context).write(mediaId, it) }
        val dj = DjAnalysisStore.get(context).read(mediaId)
        val loudness = BundleLoudness.read(audio.parentFile)
        val profile = YamnetAudioModel.embedAudioFile(
            context = context,
            mediaId = mediaId,
            audio = audio,
            bpm = struct?.bpm?.takeIf { it > 0 } ?: dj?.bpm,
            keyNumber = dj?.key?.tonic,
            major = dj?.key?.let { !it.minor },
            loudnessDb = loudness,
            structure = struct,
        )
        AudioTagStore.get(context).write(profile)
    }
    override fun audioEffects(context: Context): EditionAudio = PlusAudioEffects(context)
    @androidx.compose.runtime.Composable
    override fun EqualizerEntry(model: ShellModel, modifier: androidx.compose.ui.Modifier) = PlusEqualizerEntry(model, modifier)
    @androidx.compose.runtime.Composable
    override fun EqualizerPage(model: ShellModel, bottom: androidx.compose.ui.unit.Dp, playback: PlaybackGateway?) = EqualizerScreen(model, bottom, playback)
    @androidx.compose.runtime.Composable
    override fun downloadExport(onNotice: (String) -> Unit): ((ProviderTrack, String, Long) -> Unit)? =
        rememberM4aExport(onNotice)
    override fun visualizerShown(context: Context): Boolean? { VisualizerSettings.revision; return VisualizerSettings.shown(context) }
    override fun showVisualizer(context: Context, on: Boolean) = VisualizerSettings.setShown(context, on)
    @androidx.compose.runtime.Composable
    override fun Visualizer(playback: PlaybackGateway) = VisualizerStrip(playback)
    @androidx.compose.runtime.Composable
    override fun PitchControl(playback: PlaybackGateway) = PitchSteps(playback)
    @androidx.compose.runtime.Composable
    override fun HomeMixes(provider: YouTubeMusicProvider, playback: PlaybackGateway, onCover: (String?) -> Unit) = EncoreMixShelf(provider, playback, onCover)
    override fun onActivityCreate(activity: android.app.Activity) = Appearance.onActivityCreate(activity)
    override fun startupLook(context: Context) = Appearance.choice(context).startupLook()
    override fun widgetAccent(context: Context): Int? = Appearance.widgetAccent(context)
    override fun onArtworkColor(context: Context, color: androidx.compose.ui.graphics.Color) = Appearance.onArtworkColor(context, color)
    override val appearance = true
    override fun sideData(context: Context): SideData = com.musicglass.personal.watch.WatchCopy.of(context)
    override fun carVideos(context: Context): CarVideos? = com.musicglass.personal.watch.WatchCar.of(context)
    override fun shortcuts(context: Context, listen: List<android.content.pm.ShortcutInfo>) = listen + com.musicglass.personal.watch.iconShortcuts(context)
    override val travels get() = Looks.travels + com.musicglass.personal.watch.watchTravels
    @androidx.compose.runtime.Composable
    override fun AppearanceEntry(model: ShellModel) = AppearanceTile(model)
    @androidx.compose.runtime.Composable
    override fun AppearancePage(model: ShellModel, bottom: androidx.compose.ui.unit.Dp) = AppearanceScreen(model, bottom)
    override val jellyfin = true
    override suspend fun ownSource(context: Context, item: androidx.media3.common.MediaItem) = com.musicglass.personal.jellyfin.keptSource(context, item) ?: com.musicglass.personal.jellyfin.jellyfinSource(context, item)
    override fun keptHere(mediaId: String) = com.musicglass.personal.keep.KeepStore.here(mediaId)
    override fun appStarted(context: Context) { com.musicglass.personal.jellyfin.JellyfinAccounts.started(context); com.musicglass.personal.keep.Keeping.started(context); CacheKeeper.started(context); com.musicglass.personal.watch.WatchNews.started(context) }
    override fun cacheReady(context: Context) = CacheKeeper.ready(context)
    @androidx.compose.runtime.Composable
    override fun CacheKeeperPart(onNotice: (String) -> Unit, onCleaned: () -> Unit) = CacheKeeperTile(onNotice, onCleaned)
    override fun ownArtwork(url: String) = com.musicglass.personal.jellyfin.JellyfinAccounts.owns(url)
    override fun sharesQueue(context: Context) = com.musicglass.personal.jellyfin.JellyfinAccounts.get(context).mixed
    @androidx.compose.runtime.Composable
    override fun OwnServerRow(model: ShellModel) = com.musicglass.personal.jellyfin.JellyfinLibraryRow(model)
    @androidx.compose.runtime.Composable
    override fun OwnServerPage(model: ShellModel, bottom: androidx.compose.ui.unit.Dp, route: Route.OwnServer, playback: PlaybackGateway, onNotice: (String) -> Unit) = com.musicglass.personal.jellyfin.JellyfinMusicScreen(model, bottom, route, playback, onNotice)
    @androidx.compose.runtime.Composable
    override fun OwnServerFound(words: String, model: ShellModel, playback: PlaybackGateway, onNotice: (String) -> Unit) = com.musicglass.personal.jellyfin.JellyfinFoundRow(words, model, playback, onNotice)
    override fun ownTick(context: Context, item: androidx.media3.common.MediaItem?, placeMs: Long, playing: Boolean, lengthMs: Long, speed: Float) {
        com.musicglass.personal.jellyfin.JellyfinReport.tell(context, item?.takeUnless { isWatch(it) && !com.musicglass.personal.watch.keepsHistory(context) }?.mediaId, placeMs, playing, android.os.SystemClock.elapsedRealtime())
        com.musicglass.personal.watch.WatchTold.ticked(context, item, placeMs, lengthMs, playing, speed)
    }
    override suspend fun ownLyrics(context: Context, mediaId: String, durationMs: Long) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.musicglass.personal.jellyfin.jellyfinLyrics(context, mediaId, durationMs) }
    @androidx.compose.runtime.Composable
    override fun JellyfinEntry(model: ShellModel) = com.musicglass.personal.jellyfin.JellyfinTile(model)
    @androidx.compose.runtime.Composable
    override fun JellyfinManagePage(model: ShellModel, bottom: androidx.compose.ui.unit.Dp, onNotice: (String) -> Unit) = com.musicglass.personal.jellyfin.JellyfinManageScreen(model, bottom, onNotice)
    @androidx.compose.runtime.Composable
    override fun JellyfinPage(model: ShellModel, bottom: androidx.compose.ui.unit.Dp, onNotice: (String) -> Unit) = com.musicglass.personal.jellyfin.JellyfinScreen(model, bottom, onNotice)
    override val queueOrder = true
    override val queueMixes = true
    @androidx.compose.runtime.Composable
    override fun QueueOrderAction(playback: PlaybackGateway) = DjOrderAction(playback)
    override val songBackground = true
    override val sing = true
    @androidx.compose.runtime.Composable
    override fun PlaylistLinkEntry(model: ShellModel, onOpen: () -> Unit) = ToolLink(string(R.string.link_entry)) { onOpen(); model.push(Route.PlaylistLink) }
    @androidx.compose.runtime.Composable
    override fun PlaylistLinkPage(model: ShellModel, bottom: androidx.compose.ui.unit.Dp, provider: YouTubeMusicProvider, onNotice: (String) -> Unit) = PlaylistLinkScreen(model, bottom, provider, onNotice)
    override fun glassWidgets(context: Context) = GlassWidgets.on(context)
    @androidx.compose.runtime.Composable
    override fun SmartLists(provider: YouTubeMusicProvider, playback: PlaybackGateway, onNotice: (String) -> Unit) = com.musicglass.personal.smart.SmartRows(provider, playback, onNotice)
    @androidx.compose.runtime.Composable
    override fun BlendWithFriend(provider: YouTubeMusicProvider, playback: PlaybackGateway, onNotice: (String) -> Unit) =
        com.musicglass.personal.BlendEntry(provider, playback, onNotice)
    @androidx.compose.runtime.Composable
    override fun SingPanel(playback: PlaybackGateway, onDismiss: () -> Unit) = SingDialog(playback, onDismiss)
    @androidx.compose.runtime.Composable
    override fun SingStorageRow(onNotice: (String) -> Unit) = SingStorageSettings(onNotice)
    @androidx.compose.runtime.Composable
    override fun SongBackgroundPanel(title: String, artist: String, onDismiss: () -> Unit) = SongBackgroundDialog(title, artist, onDismiss)
    @androidx.compose.runtime.Composable
    override fun SoundExtras() {
        NightModeTile()
        VocalClarityTile()
        SpatialAudioTile()
    }
    @androidx.compose.runtime.Composable
    override fun SideSwitchTile() = com.musicglass.personal.watch.OneTapTile()
    override val lookWords get() = R.string.settings_keywords_sides
    @androidx.compose.runtime.Composable
    override fun PlaybackExtras() {
        RunningModeTile()
    }
    @androidx.compose.runtime.Composable
    override fun PlayerSoundSheet(onDismiss: () -> Unit) = PlusSoundSheetDialog(onDismiss)
    @androidx.compose.runtime.Composable
    override fun SleepQueueAction(playback: PlaybackGateway, onDismiss: () -> Unit) = SleepQueueDialogAction(playback, onDismiss)
    @androidx.compose.runtime.Composable
    override fun RingtoneEditor(track: ProviderTrack, scopeKey: String, durationMs: Long, onDismiss: () -> Unit, onNotice: (String) -> Unit) =
        PlusRingtoneDialog(track, scopeKey, durationMs, onDismiss, onNotice)
    override fun playSimilarSongs(context: Context, track: ProviderTrack, playback: PlaybackGateway, onNotice: (String) -> Unit) {
        val app = context.applicationContext
        val title = app.getString(R.string.similar_songs_title, track.title)
        val emptyMsg = app.getString(R.string.similar_songs_empty)
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            val tracks = buildSimilarSongQueue(app, track)
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                if (tracks.isEmpty()) onNotice(emptyMsg)
                else playback.playCollection(tracks, 0, title)
            }
        }
    }
    override suspend fun timePlainLyrics(context: Context, mediaId: String, durationMs: Long, doc: LyricsDocument) =
        LyricTimer.timed(context, mediaId, durationMs, doc)
    override fun hasBeatModel(context: Context) = BeatModel.present(context)
    override fun beatAnalysis(context: Context): BeatAnalysis? = BeatModel.get(context)?.let { model ->
        BeatAnalysis { mono, rate, startMs -> modelBeats(mono, rate, startMs, model) }
    }
    override fun trimMemory() { BeatModel.trim(); YamnetAudioModel.trim() }
    override fun playerAnswered(answer: kotlinx.serialization.json.JsonObject) = com.musicglass.personal.watch.WatchEndings.learn(answer)
    @androidx.compose.runtime.Composable
    override fun rememberArtworkPulse(active: Boolean, remote: Boolean): () -> Float = rememberPlusArtworkPulse(active, remote)
}
