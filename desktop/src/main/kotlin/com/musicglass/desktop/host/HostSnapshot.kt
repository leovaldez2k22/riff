package com.musicglass.desktop

import androidx.compose.ui.graphics.Color
import com.musicglass.data.*
import com.musicglass.desktop.automix.BlendMode
import java.io.File
import kotlinx.serialization.json.JsonObject

// PLAN.md Task 3.6: the host's command and state types, moved unchanged from DesktopHost.kt.

/** Transport-independent application boundary commands for desktop UI. */
internal sealed interface DesktopCommand {
    data object ShowMain : Shell
    data class SetCloseToTray(val enabled: Boolean) : Shell
    data class SetShowStatsForNerds(val enabled: Boolean) : Shell
    data class SetGlobalShortcuts(val enabled: Boolean) : Shell
    data class OsCapabilityNotice(val message: String) : Shell
    data object Quit : DesktopCommand
    data class SetLyricsBlur(val enabled:Boolean):Shell
    data object OpenSing:Shell
    data class Sing(val action:SingPanelAction,val expected:AccountToken?=null,val expectedKey:String?=null):Shell
    data class WifiSync(val action:com.musicglass.desktop.sync.WifiSyncAction):Shell
    data class SetVisualizerShown(val enabled:Boolean):Shell
    /** H10: songs the listener hid from the On this PC page. */
    data class SetPcSongHidden(val ids:Set<String>,val hidden:Boolean):Shell
    data class SetReducedMotion(val enabled: Boolean) : Shell
    /** R4.1: the user's motion pace, `MotionPace.key`. */
    data class SetMotionPace(val pace: String) : Shell
    /** R4.6: the sidebar's playlist order, `SidebarSort.key`. */
    data class SetSidebarPlaylistSort(val sort: String) : Shell
    data class SetGlassQuality(val quality: GlassQuality) : Shell
    data class SetGlassIntensity(val value:Float):Shell
    data class SetFrostedGlass(val enabled:Boolean):Shell
    data class SetFrostIntensity(val value:Float):Shell
    data class SetAccent(val key:String,val tint:Boolean=true,val mode:String=AccentMode.Preset.key,val customColor:Long=AccentPreset.Rose.ui):Shell
    data class SetIconStyle(val key:String):Shell
    data class SetPlayerLyricLine(val enabled:Boolean):Shell
    data class SetPlayerStats(val enabled:Boolean):Shell
    data class SetAnalyseAhead(val enabled:Boolean):Shell
    data class SetNightMode(val key:String):Shell
    data class SetVocalClarity(val key:String):Shell
    data class SetSpatialAudio(val enabled:Boolean):Shell
    data object StartCalmSleepQueue:Shell
    /** H11: plays [tracks] on the connected phone; with none connected it says so and opens the page that connects one. */
    data class SendToPhone(val tracks:List<SongItem>):Shell
    data class SaveClip(val track:SongItem,val destination:File,val cut:ClipCut?=null,val fade:Boolean=false):Shell
    data class SetShellBackground(val key:String):Shell
    /** T5.1: the living player backdrop. Handled by [HostContext] so its settings survive like a Shell command's. */
    data class SetLivingBackdrop(val enabled:Boolean):DesktopCommand
    /** T5.2: animated covers and their Wi-Fi-only policy; deliberately excluded from every portable backup. */
    data class SetAnimatedCovers(val enabled:Boolean):DesktopCommand
    data class SetAnimatedCoversWifiOnly(val enabled:Boolean):DesktopCommand
    /** T7.1: `Your rooms` on the Radio Building, kept by [com.musicglass.data.RadioRoomRepository]. */
    data class KeepRadioRoom(val station:RadioStation):DesktopCommand
    data class RemoveRadioRoom(val handle:String):DesktopCommand
    /** T7.3: the video quality cap; a visible picture flushes its buffered frames at once. */
    data class SetVideoQuality(val quality:String):DesktopCommand
    /** Redesign v2 Track 3: Explore moods & genres, new releases, and Charts country persistence. */
    data object LoadExplore : Provider
    data class LoadCharts(val countryCode: String? = null) : Provider
    data class SetChartsCountry(val countryCode: String) : DesktopCommand
    data class SetRoute(val route: WorkspaceRoute) : Shell
    data class SetRemoteTarget(val peerId: String?) : Shell
    data class OpenRemotePlayer(val peerId: String, val panel: PlayerPanel = PlayerPanel.Controls) : Shell
    data class SetSettingsSection(val section: SettingsSection?) : Shell
    data object NavigateBack : Shell
    data object NavigateForward : Shell
    data object TogglePlayPause : Playback
    data class SetPlaying(val isPlaying: Boolean) : Playback
    data class JumpToReplayPeak(val expected:ReplayPeakState):Playback
    data class SeekTo(val positionMs: Long) : Playback
    data object NextTrack : Playback
    data object PreviousTrack : Playback
    data class Dj(val action:DjAction):Queue
    data object ReshuffleQueue : Queue
    data object ToggleShuffle : Queue
    data object ToggleRepeat : Playback
    data class SetVolume(val fraction: Float) : Playback
    data class OpenSongBackground(val track:SongItem) : Shell
    data class ToggleInspector(val tab: InspectorTab) : Shell
    data class SetWindowMode(val mode: WindowMode) : Shell
    data class PlayPlaylist(val id:String): Playback
    data class PlayTrack(val track: SongItem) : Playback
    data class PlayQueueEntry(val entryId:String,val expectedRevision:Long): Playback
    data class PlayCollection(val tracks: List<SongItem>, val startIndex: Int = 0) : Playback
    data class ApplySyncHandoff(val tracks: List<SongItem>, val startIndex: Int, val positionMs: Long, val shuffle: Boolean, val repeat: RepeatMode) : Playback
    data class ReorderQueue(val fromIndex: Int, val toIndex: Int) : Queue
    data class ReorderQueueByEntryId(val entryId: String, val moveUp: Boolean, val expectedRevision: Long? = null) : Queue
    data class MoveQueueEntryToPosition(val entryId: String, val targetIndex: Int, val expectedRevision: Long? = null) : Queue
    data class RemoveFromQueue(val trackId: String) : Queue
    data class RemoveQueueEntry(val queueId: String) : Queue
    data object UndoQueueAction : Queue
    /** Feature 24: brings back the queue a clicked song or list replaced, the newest first. */
    data object RestoreReplacedQueue : Queue
    data class SetNeverPlay(val entry:NeverPlayEntry,val blocked:Boolean,val expected:AccountToken):Library
    data class NeverPlaySelection(val tracks:List<SongItem>,val expected:AccountToken):Library
    data class QueueSelection(val tracks:List<SongItem>,val expected:AccountToken):Queue
    data class DownloadSelection(val tracks:List<SongItem>,val expected:AccountToken):Library
    data class AddSelectionToPlaylist(val id:String,val tracks:List<SongItem>,val expected:AccountToken):Library
    data class AddTracksToQueue(val tracks:List<SongItem>):Queue
    data class AddTrackToQueue(val track:SongItem):Queue
    data object RefreshSuggestions : Queue
    data object ExtendRadio : Queue
    data class AddFileToQueue(val file: File) : Queue
    data class DismissNotification(val dummy: Unit = Unit) : Shell
    data object LoadAccountLibrary:Provider
    data object RefreshAccountLibrary:Provider
    data object ClearSearchHistory:Provider
    /** Feature 26: puts back the searches the last Clear removed, ahead of any typed since. */
    data object UndoClearSearchHistory:Provider
    /** R4.12: one past search removed from the drop-down. */
    data class RemoveRecentSearch(val query:String):Provider
    data class SetSearchQuery(val query: String) : Provider
    data class SetSearchMode(val mode:SearchMode):Provider
    data class SubmitSearch(val query:String): Provider
    data class OpenYouTubeLink(val text:String): Provider
    data class SetSearchSuggestions(val enabled:Boolean): Provider
    data class SetSidebarWidth(val widthDp: Float) : Shell
    data class SetInspectorWidth(val widthDp: Float) : Shell
    data class SetAlwaysOnTop(val enabled: Boolean) : Shell
    data class SetPitch(val semitones:Int,val expectedEntry:String?=null): Playback
    data class SetPlaybackSpeed(val rate:Float,val expectedEntry:String?=null): Playback
    data class ApplyHeadphoneProfile(val fit:AutoEqFit): Playback
    data object RevertHeadphoneProfile: Playback
    data class SetEqualizer(val configuration:EqualizerConfig): Playback
    data class SetEqPreset(val preset: String) : Playback
    data class SetBoostPercent(val percent:Int):Playback
    data class SetVolumeBoost(val enabled: Boolean) : Playback
    data class SetNormalization(val enabled:Boolean): Playback
    data class SetRouteOptions(val resume:Boolean,val mute:Boolean):Playback
    data object RefreshOutputDevices:Playback
    data class SetOutputDevice(val endpointId:String?):Playback
    data class SetStreamingPolicy(val policy:DesktopStreamingPolicy):Playback
    data class SetSkipEndSilence(val enabled:Boolean):Playback
    data class SetSkipAllSilence(val enabled:Boolean):Playback
    data class SetBlend(val mode:BlendMode,val durationMs:Int,val enabled:Boolean=true):Playback
    data class SetCrossfadeEnabled(val enabled: Boolean) : Playback
    data class OpenAlbumDetail(val albumId: String) : Shell
    data class OpenArtistDetail(val artistId: String) : Shell
    /** View album / View artist from a song menu: looks the id up when the song came without it (SongLinks.kt). */
    data class OpenSongAlbum(val song: SongItem) : Shell
    data class OpenSongArtist(val song: SongItem) : Shell
    data class OpenPlaylistDetail(val playlistId: String) : Shell
    data class OpenCharts(val countryCode: String? = null) : Shell
    data object OpenThisPc : Shell
    data class OpenHistory(val scope: String? = null) : Shell
    data class OpenBrowse(val browseId: String, val params: String? = null, val title: String = "", val kind: String = "mood", val toneArgb: Long? = null) : Shell
    data class OpenSeeAll(val title: String, val source: String, val browseId: String? = null, val params: String? = null, val kind: String = "albums", val accountScope: String? = null) : Shell
    data object OpenWifiSync : Shell
    data object OpenVideoPlayer : Shell
    data class Scrobble(val action:ScrobbleAction):Library
    data class PlaylistImport(val action:PlaylistImportAction,val expected:String?=null):Library
    data class PreviewAndroidBackup(val file:File):Library
    data object ImportAndroidBackup:Library
    /** Android's Cancel: the import or export stops before anything is replaced; the message says what happened. */
    data object CancelDataTransfer:Library
    data class ExportDesktopBackup(val file:File):Library
    data class RegisterLibraryRoot(val directory:File): Library
    data class BrowseProvider(val id:String="FEmusic_home",val cursor:String?=null,val params:String?=null,val radioVideoId:String?=null,val query:String?=null,val accountScope:String?=null): Provider
    /** Reads the open local album or artist again (Try again). */
    data object ReloadLocalCollection: Library
    /** K11: puts [entry] at place [index] of the playlist, counted without it. */
    data class MovePlaylistEntry(val id:String,val entry:String,val index:Int): Library
    data class CreatePlaylist(val title:String): Library
    data class CreatePlaylistFromTracks(val title:String,val tracks:List<SongItem>,val expected:AccountToken?=null):Library
    data class RenamePlaylist(val id:String,val title:String): Library
    data class DeletePlaylist(val id:String): Library
    data class AddToPlaylist(val id:String,val track:SongItem): Library
    data class RemovePlaylistEntry(val id:String,val entryId:String): Library
    data object UndoPlaylistEdit:Library
    data class SortPlaylist(val id:String,val sort:com.musicglass.data.TrackSort,val descending:Boolean=false):Library
    data class ReorderPlaylist(val id:String,val entries:List<String>): Library
    data class SetHistoryPrivacy(val preferences:PrivacyPreferences): Library
    data class LoadPublicFeed(val podcasts:Boolean,val category:String="Featured"):Provider
    data object LoadEncoreMixes:Provider
    data class LoadHome(val cursor:String?=null):Provider
    /** Owner, 22 November 2026: songs to top up Quick picks once speed dial has taken some of its own. */
    /** [mixes]: for Song mixes, which repeats speed dial the same way (owner, 22 November 2026). */
    data class RefillHomePicks(val seed:String,val mixes:Boolean=false):Provider
    data class SelectHomeMood(val mood:HomeMood?):Provider
    data class PinHomeCard(val card:ProviderHomeCard,val pinned:Boolean):Shell
    data class SetMoodFilters(val enabled:Boolean):Shell
    data class ApplySoundMood(val mood:DesktopSoundMood):Shell
    data class KeepSoundMood(val name:String):Shell
    data class RemoveSoundMood(val name:String):Shell
    data class BeginMusicSignIn(val owner:Long):Provider
    data object FinishMusicSignIn:Provider
    data object CancelMusicSignIn:Provider
    data class SwitchSavedAccount(val scope:String,val expected:AccountToken,val owner:Long=0L):Provider
    data class RemoveSavedAccount(val scope:String):Provider
    data class ConfirmSignOut(val expected:AccountToken):Provider
    data object DismissSessionBanner:Provider
    data object SignIn: Provider
    data object SignOut: Provider
    data class MarkEncoreStorySeen(val period:com.musicglass.data.encore.EncorePeriod): Library
    data object ClearHistory: Library
    data class ClearHistoryRange(val scope:String,val sinceMs:Long?=null): Library
    data class SetSleepTimer(val plan:SleepPlan): Playback
    data class AccountWrite(val action:AccountWriteAction):Library
    /** [onlySave]: the menu did not know the saved state, so it offered "Save on this PC"; a saved song stays saved. */
    data class ToggleSavedTrack(val track:SongItem,val onlySave:Boolean=false): Library
    data class SetDownloadFolder(val folder:File):Library
    data object RefreshDiagnostics:Shell
    /** Owner, 22 November 2026: reads the playing song's format for the player's line ([HostSnapshot.audioFormat]). */
    data object ReadAudioFormat:Shell
    /** Owner, 20 November 2026: the top bar's Refresh button reloads the page on screen from the network. */
    data object RefreshPage:Shell
    data object CloseSongBackground:Shell
    data class Blend(val action:BlendAction):Library
    data class M4aExport(val action:M4aAction):Library
    data class DownloadTrack(val track:SongItem): Library
    data class PauseDownload(val scope:String,val id:String,val paused:Boolean): Library
    data class RemoveDownload(val scope:String,val id:String): Library
    /** Owner, 11 December 2026: Downloads' "Remove all downloads", after its confirmation. */
    data object RemoveAllDownloads: Library
    data object UndoDownloadRemoval: Library
    data object LoadLyrics: Lyrics
    data class SetLyricsTranslation(val enabled:Boolean):Lyrics
    data class ChooseLyricsSource(val source:String?,val trackId:String,val scope:String):Lyrics
    data object RetryLyrics:Lyrics
    data class SelectLyricsCandidate(val id:String): Lyrics
    data class SetLyricsPreferences(val offsetMs:Long,val romanized:Boolean,val mode:LyricsRomanMode?=null,val expectedTrackId:String?=null,val expectedScope:String?=null,val expectedDocumentId:String?=null,val deltaMs:Long?=null): Lyrics
    data object OpenFocusedPlayer : Shell
    /** R4.8: closes the full player without touching the page under it. */
    data object CloseFocusedPlayer : Shell
    /** R4.9: shows one of the player's panels instead of its controls. */
    data class SetPlayerPanel(val panel: PlayerPanel) : Shell
    /** R4.9: opens the player straight at a panel (the bar's lyrics button). */
    data class OpenPlayerPanel(val panel: PlayerPanel) : Shell
    /** PLAN.md Task 3.6: transport, the play commands and the sound settings; [PlaybackController] handles them. */
    sealed interface Playback : DesktopCommand
    /** PLAN.md Task 3.6: queue edits; [QueueCommands] handles them. */
    sealed interface Queue : DesktopCommand
    /** PLAN.md Task 3.6: the local library, playlists, history, saved tracks and downloads; [LibraryCommands] handles them. */
    sealed interface Library : DesktopCommand
    /** PLAN.md Task 3.6: search, shared links, catalog browsing and the account; [ProviderCommands] handles them. */
    sealed interface Provider : DesktopCommand
    /** PLAN.md Task 3.6: lyrics for the current track; [LyricsCommands] handles them. */
    sealed interface Lyrics : DesktopCommand
    /** PLAN.md Task 3.6: the window, navigation, the inspector and appearance; [ShellCommands] handles them. */
    sealed interface Shell : DesktopCommand
}

/** Redesign v2 Track 4 (T4.2): watched local folder card state for On this PC. */
internal enum class WatchedFolderState { Watching, Scanning, Unavailable }

internal data class WatchedFolderInfo(
    val id: String,
    val path: String,
    val songCount: Int = 0,
    val sizeBytes: Long = 0L,
    val state: WatchedFolderState = WatchedFolderState.Watching,
    val scannedFiles: Int = 0,
    val totalFiles: Int = 0,
    val newFound: Int = 0,
)

/** Real file-level metadata for a local track on On this PC (codec/bit-depth/sample-rate, year, play count, file size). */
internal data class LocalTrackMetadata(
    val qualityLabel: String? = null,
    val lossless: Boolean = false,
    val year: Int? = null,
    val playCount: Int? = null,
    val fileDetails: String? = null,
    val sourcePath: String? = null,
)

/** Complete snapshot of desktop application state. */
internal data class HostSnapshot(
    val neverPlayEntries:List<NeverPlayEntry> = emptyList(),
    /** Android NotInterestedStore.entries, kept here so Home and Settings follow a mark or an Undo at once. */
    val notInterestedEntries:List<NotInterestedEntry> = emptyList(),
    val neverPlayScope:String="guest",
    val neverPlayOverride:String?=null,
    val protocolMajor: Int = 2,
    val running: Boolean = true,
    val closeToTray: Boolean = false,
    val showStatsForNerds: Boolean = true,
    val globalShortcutsEnabled: Boolean = false,
    val singEnabled:Boolean=false,
    val sing:SingView=SingView(),
    val visualizerShown:Boolean=false,
    /** R4.8: the full player is an overlay over the workspace, not a route; Back and Escape close it. */
    val playerOpen:Boolean=false,
    /** R4.9: which panel the full player shows (the artwork never changes). */
    val playerPanel:PlayerPanel=PlayerPanel.Controls,
    val reducedMotion: Boolean = false,
    /** R4.1: the user's motion pace (`MotionPace.key`); reduce motion still wins. */
    val motionPace: String = "calm",
    /** R4.6: the sidebar's playlist order (SidebarSort.key). */
    val sidebarPlaylistSort: String = "original",
    val lyricsBlur:Boolean=true,
    val glassQuality: GlassQuality = GlassQuality.Full,
    /** R3.4: the phone's 0.30.0 defaults (AccessibilitySettings): glass 150 %, frosted on, frost 10 %. */
    val glassIntensity: Float = 1.5f,
    val frostedGlass: Boolean = true,
    val frostIntensity: Float = 0.10f,
    /** R3.4 / Task 15.2-15.3 accent preset, mode (Preset/MatchArtwork/Custom), custom ARGB, tint, and 16 icon designs. */
    val accent: String = "rose",
    val accentTint: Boolean = true,
    val accentMode: String = AccentMode.Preset.key,
    val customAccentColor: Long = AccentPreset.Rose.ui,
    val iconStyle: String = IconDesign.A.key,
    val playerLyricLine: Boolean = true,
    val playerStats: Boolean = false,
    val analyseAhead: Boolean = true,
    val nightMode: String = com.musicglass.desktop.audio.NightModePreset.Off.key,
    val vocalClarity: String = com.musicglass.desktop.audio.VocalClarityLevel.Off.key,
    val spatialAudioEnabled: Boolean = false,
    /** Owner decision (0.50.0): a new install starts on the dark glow; saved files keep their own choice. */
    val shellBackground: String = ShellBackground.Glow.key,
    /** T5.1: the living player backdrop (0.50.0 Phase 3.1). */
    val livingBackdrop: Boolean = true,
    /** T5.2 (`G1=A1`, `G3`): looping covers; excluded from portable backup by construction. */
    val animatedCovers: Boolean = true,
    val animatedCoversWifiOnly: Boolean = false,
    /** T7.3: the video quality cap shown in Settings → Downloads & data; 1080p as on the phone. */
    val videoQuality: String = "1080p",
    /** Redesign v2 Track 3: chosen Charts country ISO code (persisted in SettingsStore). */
    val chartsCountry: String = DEFAULT_CHARTS_COUNTRY,
    /** Redesign v2 Track 3: YouTube Music Explore moods & genres, new releases, and Charts sections. */
    val exploreMoods: List<ExploreMoodTile> = emptyList(),
    val exploreNewReleases: List<ProviderHomeCard> = emptyList(),
    val chartsData: ChartsData = ChartsData(),
    /** T7.1: the Radio Building's `Your rooms`, for the signed-in account and local scope. */
    val radioRooms: List<RadioRoomRecord> = emptyList(),
    /** T7.2: episode resume checkpoints, the last heard first (see `EpisodeProgressRepository`). */
    val episodeProgress: List<EpisodeProgressRecord> = emptyList(),
    val scrobbling:ScrobblingState=ScrobblingState(),
    val accountState:AccountState=AccountState.SignedOut,
    val accountToken:AccountToken?=null,
    val musicSignIn:MusicSignInView=MusicSignInView(),
    val savedAccounts:List<SavedDesktopAccount> = emptyList(),
    val sessionBannerDismissed:Boolean=false,
    val playlistImport:PlaylistImportState=PlaylistImportState(),
    val dataTransfer:DataTransferState=DataTransferState(),
    val currentRoute: WorkspaceRoute = WorkspaceRoute.Home,
    val previousRoute: WorkspaceRoute? = null,
    val navigationEntry: NavEntry = NavEntry(WorkspaceRoute.Home, RouteArgs(), "nav-0"),
    val navigationKeys: Set<String> = setOf("nav-0"),
    val canNavigateBack: Boolean = false,
    val canNavigateForward: Boolean = false,
    val windowMode: WindowMode = WindowMode.Main,
    val savedRouteBeforeMini: WorkspaceRoute = WorkspaceRoute.Home,
    val savedInspectorTabBeforeMini: InspectorTab = InspectorTab.None,
    val inspectorTab: InspectorTab = InspectorTab.None,
    val backgroundTrack: SongItem? = null,
    val backgroundPanelOpen:Boolean=false,
    val currentTrack: SongItem = EmptyDesktopTrack,
    val replayPeak:ReplayPeakState?=null,
    val isPlaying: Boolean = false,
    val playWhenReady: Boolean = false,
    /** R3.19: a fault stopped playback; the dock shows it in place of the artist and its play button retries. */
    val playbackFailure:String?=null,
    val isBuffering: Boolean = false,
    val playbackPositionMs: Long = 0L,
    val presentation: AudioPresentation? = null,
    val volume: Float = 0.8f,
    val isShuffle: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.Off,
    val queueEntries: List<QueueEntry> = emptyList(),
    val queueRevision: Long = 0L,
    val currentEntryId: String? = null,
    /** R4.6: the playlist PlayPlaylist started, so the sidebar can mark it as playing; null for other sources. */
    val queueSourcePlaylistId: String? = null,
    val secondaryEntryId: String? = null,
    val secondaryPositionMs: Long = 0L,
    val crossfadeEnabled: Boolean = false,
    val outputDeviceId:String?=null,
    val outputRouteState:AudioEvent.OutputRoute?=null,
    val outputDevices:OutputDeviceState=OutputDeviceState(),
    val skipEndSilence: Boolean = false,
    val skipAllSilence: Boolean = false,
    val resumeOutput:Boolean=true,
    val pauseOnMute:Boolean=true,
    val unmeteredQuality:StreamQuality=StreamQuality.High,
    val meteredQuality:StreamQuality=StreamQuality.High,
    val dataSaver:Boolean=false,
    val cacheSizeBytes:Long=256L*1024*1024,
    val blendMode:BlendMode=BlendMode.Crossfade,
    val blendLengthMs:Int=6000,
    val initialized: Boolean = false,
    val busy: Boolean = false,
    val isCurrentTrackSaved:Boolean=false,
    val accountLikes:Map<String,Boolean> = emptyMap(),
    val savedAccountAlbums:Map<String,Boolean> = emptyMap(),
    val accountWrite:AccountWriteView=AccountWriteView(),
    val downloadFolder:String="",
    val diagnostics:JsonObject=JsonObject(emptyMap()),
    val wifiSync:com.musicglass.desktop.sync.WifiSyncUiState=com.musicglass.desktop.sync.WifiSyncUiState(),
    val remoteTargetPeerId: String? = null,
    val projectedLyricsPeerId: String? = null,
    val projectingLyricsToPeerId: String? = null,
    val remoteSeek: RemotePhoneSeek? = null,
    /** The player's format line for one queue entry, as the phone's stats line ("Opus · 48.0 kHz · 160 kbps · Stereo"). */
    val audioFormat:AudioFormatLine?=null,
    val diagnosticsStatus:String?=null,
    val blend:BlendView=BlendView(),
    val dj:DjView=DjView(),
    val djUndoAvailable:Boolean=false,
    val djMode:com.musicglass.desktop.automix.DjMode=com.musicglass.desktop.automix.DjMode.Steady,
    val m4aExport:M4aView=M4aView(),
    val downloads:List<DesktopDownloadItem> = emptyList(),
    val playlistUndoAvailable:Boolean=false,
    val pendingDownloadRemoval:Pair<String,String>?=null,
    /**
     * Feature 26: the notice an Undo belongs to. The pill offers Undo only beside this message, so a later, unrelated
     * notice never carries an earlier removal's Undo; when the notice goes, the removal stands.
     */
    val undoMessage:String?=null,
    /** The YouTube Music playlist entry just removed, for the notice's Undo (Android adds it back at the end). */
    val removedRemoteEntry:RemovedRemoteEntry?=null,
    /** Feature 26: the recent searches Clear removed, kept while its notice offers Undo. */
    val clearedSearches:List<String>?=null,
    val libraryTracks: List<SongItem> = emptyList(),
    val libraryCount:Long=0,
    val collectionHeader:CollectionCard?=null,
    val collectionTracks:List<SongItem> = emptyList(),
    val collectionState:PageState<SongItem> = PageState.Empty,
    val searchStatus:String?=null,
    /** R3.19: a new search is running while the previous query's rows stay, dimmed. */
    val searchUpdating:Boolean=false,
    /** The account scope the shown search rows were found under. */
    val searchOwner:String?=null,
    val suggestions:SearchSuggestions=SearchSuggestions(),
    val searchSuggestionsEnabled:Boolean=true,
    val recentSearches:Map<String,List<String>> = emptyMap(),
    val sleep:SleepPlan=SleepPlan(),
    val lyricsState:LyricsLoadState=LyricsLoadState.Idle,
    val lyricsSelection:LyricsSourceSelection=LyricsSourceSelection(),
    val lyricsTranslation:Boolean=false,
    val lyricsTrackId:String?=null,
    val lyricsTrackScope:String?=null,
    val lyricsRomanMode:LyricsRomanMode=LyricsRomanMode.Original,
    val collectionKind:String?=null,
    val collectionId:String?=null,
    val collectionCount:Long=0,
    val catalogPage:PageState<ProviderHomeCard> = PageState.Empty,
    val catalogArtwork:String?=null,
    val catalogSubtitle:String="",
    /** Q18-093: the song count the open collection's header states, kept across its later pages. */
    val catalogHeaderSongCount:Int?=null,
    /** Android CollectionTruncation: why the open album or playlist is not its whole track list; null when it is. */
    val catalogTruncation:String?=null,
    val catalogSections:List<ProviderHomeSection> = emptyList(),
    val catalogTitle:String="Discover",
    val podcastFeed:PageState<ProviderHomeSection> = PageState.Empty,
    val radioFeed:PageState<ProviderHomeSection> = PageState.Empty,
    val radioCategory:String="Featured",
    val encoreMixes:List<EncoreMix> = emptyList(),
    val homeFeed:PageState<ProviderHomeSection> = PageState.Empty,
    val homeMoods:List<HomeMood> = emptyList(),
    val homeMood:HomeMood?=null,
    val speedDialPins:List<ProviderHomeCard> = emptyList(),
    val homePicksRefill:HomePicksRefill=HomePicksRefill(),
    val homeMixesRefill:HomePicksRefill=HomePicksRefill(),
    val accountLibrary:AccountLibraryView=AccountLibraryView(),
    /** Redesign v2 Track 4: saved podcast shows in Library and primary watched local folder basename. */
    val savedPodcasts: List<ProviderHomeCard> = emptyList(),
    val primaryLibraryFolderName: String? = null,
    val watchedFolders: List<WatchedFolderInfo> = emptyList(),
    val localTrackMetadata: Map<String, LocalTrackMetadata> = emptyMap(),
    val homeFeedScope:String="guest",
    /** R3.18: the last Home failure was a network failure, so the error row offers Downloads. */
    val homeOffline:Boolean=false,
    val podcastFeedScope:String="guest",
    /** The podcast chip last chosen; the page shows it again after another page or an account change. */
    val podcastGenre:String="For you",
    val moodFiltersEnabled:Boolean=true,
    val savedSoundMoods:List<DesktopSoundMood> = emptyList(),
    val chosenSoundMood:String?=null,
    val catalogRequest:DesktopCommand.BrowseProvider=DesktopCommand.BrowseProvider(),
    val libraryPlaylists:List<PlaylistItem> = emptyList(),
    val hiddenPcSongs:Set<String> = emptySet(),
    val scanStatus:String?=null,
    val scanIssues:List<Pair<String,String>> = emptyList(),
    val encore:ListeningTotals?=null,
    val encoreSeen:Set<String> = emptySet(),
    val historyPrivacy:PrivacyPreferences=PrivacyPreferences(),
    /** The stored 90 days may be the old default: the listener is asked, and nothing is deleted until then. */
    val historyChoicePending:Boolean=false,
    val sourceDescriptors: Map<String, DurableAudioSource> = emptyMap(),
    val searchResults: List<SongItem> = emptyList(),
    val searchCards: List<ProviderHomeCard> = emptyList(),
    val searchTopResult: ProviderHomeCard? = null,
    val shuffleSeed: Long = 0L,
    val unshuffledOrder: List<String> = emptyList(),
    val lastRemovedQueueItem: Pair<Int, QueueEntry>? = null,
    /** Feature 24: how many replaced queues [DesktopCommand.RestoreReplacedQueue] can still bring back. */
    val replacedQueues: Int = 0,
    val notificationMessage: String? = null,
    /** G4: a new number for every notice, so the same words said twice are two notices. */
    val noticeSerial: Long = 0L,
    val searchMode:SearchMode=SearchMode.Catalog,
    val lyricsSearchHits:List<LyricsSearchHit> = emptyList(),
    val searchQuery: String = "",
    val sidebarWidthDp: Float = 224f,
    val inspectorWidthDp: Float = 360f,
    val isAlwaysOnTop: Boolean = false,
    val musicPlaybackRate:Float=1f,
    val musicPitchSemitones:Int=0,
    val episodePlaybackRate:Float=1f,
    val eqPreset: String = "Flat",
    val equalizerConfig:EqualizerConfig=EqualizerConfig(),
    val headphoneProfile:HeadphoneProfileState?=null,
    val volumeBoost: Boolean = false,
    val boostPercent:Int=200,
    val normalizationEnabled:Boolean=false,
    val activeAlbumId: String? = null,
    val activeArtistId: String? = null,
    val activePlaylistId: String? = null
) {
    /** Backward compatible queue access for legacy callers and tests. */
    val queue: List<SongItem> get() = queueEntries.map { it.song }
}

internal val EmptyDesktopTrack = SongItem("", "Choose a track", "", "", 0L, RiffColors.raised, IntArray(36) { 0xFF181A22.toInt() }, emptyList())

/** PLAN.md Task 2.13: how often the playing tick runs and how often it may write the position. Tests shorten both. */
internal data class SessionTiming(val tickMs: Long = 1_000, val positionIntervalMs: Long = 5_000)
internal data class SavedPosition(val revision: Long, val entryId: String?, val positionMs: Long, val secondaryId: String?, val secondaryMs: Long, val presentedId: String? = null, val presentedSecondary: Boolean = false)

/** A9: the state as the window still shows it, while its size is changing from [applied] to the new mode. */
internal fun HostSnapshot.inMode(applied: WindowMode?): HostSnapshot =
    if (applied == null || applied == windowMode) this else copy(windowMode = applied)
