package com.musicglass.desktop

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import com.musicglass.desktop.automix.BlendMode
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * PLAN.md Task 3.5: the user's preferences, kept apart from the queue so every one of them survives a restart. Before
 * this, glass quality, reduced motion, the pane widths and always-on-top were never saved, and the audio preferences
 * rode in the queue checkpoint ([DesktopHost.persist] still writes them there, so an older build can read its session).
 *
 * The file is JSON with a [VERSION] field. Every field is optional: a missing or invalid one takes its default, and
 * unknown ones are ignored, so a newer build's file still loads. [closeToTray] is stored for Task 4.10, which uses it.
 */
internal data class DesktopSettings(
    val djMode:com.musicglass.desktop.automix.DjMode=com.musicglass.desktop.automix.DjMode.Steady,
    val glassQuality: GlassQuality = GlassQuality.Full,
    val accent:String="rose",
    val accentTint:Boolean=true,
    val accentMode:String=AccentMode.Preset.key,
    val customAccentColor:Long=AccentPreset.Rose.ui,
    val iconStyle:String=IconDesign.A.key,
    val playerLyricLine:Boolean=true,
    val playerStats:Boolean=false,
    val analyseAhead:Boolean=true,
    val nightMode:String=com.musicglass.desktop.audio.NightModePreset.Off.key,
    val vocalClarity:String=com.musicglass.desktop.audio.VocalClarityLevel.Off.key,
    val spatialAudioEnabled:Boolean=false,
    /** Owner, 19 November 2026: the window's background, the artwork wash or the darker glow. */
    val shellBackground:String=ShellBackground.Default.key,
    val singEnabled:Boolean=false,
    val reducedMotion: Boolean = false,
    /** `Animations.key`; [reducedMotion] keeps what it came to, for the start-up picture. */
    val animations: String = Animations.System.key,
    /** R4.6: the sidebar playlist order (SidebarSort.key). */
    val sidebarPlaylistSort: String = "original",
    val lyricsBlur:Boolean=true,
    val lyricsTranslation:Boolean=false,
    val closeToTray: Boolean = false,
    val startWithWindows: Boolean = false,
    val skipTalking: Boolean = false,
    val globalShortcutsEnabled: Boolean = false,
    val sidebarWidthDp: Float = WorkspaceLayoutCalculator.SIDEBAR_DEFAULT_WIDTH.toFloat(),
    val inspectorWidthDp: Float = WorkspaceLayoutCalculator.INSPECTOR_DEFAULT_WIDTH.toFloat(),
    val alwaysOnTop: Boolean = false,
    val crossfadeEnabled: Boolean = false,
    val outputDeviceId:String?=null,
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
    val equalizer: EqualizerConfig = EqualizerConfig(),
    val eqPreset: String = "Flat",
    val volumeBoost: Boolean = false,
    val boostPercent:Int=200,
    val normalizationEnabled: Boolean = false,
    val episodePlaybackRate: Float = 1f,
    val searchSuggestionsEnabled: Boolean = true,
    /** Feature 19: Encore's weekly goal in hours, kept; 0 is off. */
    val encoreGoalHours: Int = 0,
    /** Feature 54: YouTube Music is told what is played, once the user has read that it is. */
    val tellYouTube: Boolean = true,
    val tellYouTubeNoticed: Boolean = false,
    val choices: Map<String, String> = emptyMap(),
    val smartRules: List<SmartRule> = emptyList(),
    val lyricsRomanMode: LyricsRomanMode = LyricsRomanMode.Original,
    val homeMood:HomeMood?=null,
    val speedDialPins:List<ProviderHomeCard> = emptyList(),
    val moodFiltersEnabled:Boolean=true,
    val savedSoundMoods:List<DesktopSoundMood> = emptyList(),
    val chosenSoundMood:String?=null,
    val soundBeforeMood:DesktopSoundMood?=null,
    val showStatsForNerds:Boolean=true,
    /** T5.1: the living player backdrop (0.50.0 Phase 3.1); no network, reads Riff's own post-EQ audio. */
    val livingBackdrop:Boolean=true,
    /** T5.2 (`G1=A1`, `G3`): looping Apple Music/TIDAL covers; excluded from every portable backup. */
    val animatedCovers:Boolean=true,
    val animatedCoversWifiOnly:Boolean=false,
    /** T7.3: the video quality cap (Auto, 1080p … 144p); 1080p as on the phone. */
    val videoQuality:String=DEFAULT_VIDEO_QUALITY_KEY,
    /** Redesign v2 T3.5: chosen country ISO code for YouTube Music Charts (default Global / ZZ). */
    val chartsCountry:String=DEFAULT_CHARTS_COUNTRY,
    val hiddenPcSongs:Set<String> = emptySet(),
) {
    fun toJson(): JsonObject = buildJsonObject {
        put("savedSoundMoods",encodeSoundMoods(savedSoundMoods));put("chosenSoundMood",chosenSoundMood);soundBeforeMood?.let{put("soundBeforeMood",encodeSoundMoods(listOf(it)))};put("showStatsForNerds",showStatsForNerds)
        put("resumeOutput",resumeOutput);put("pauseOnMute",pauseOnMute);put("djMode",djMode.key);put("version", VERSION);put("outputDeviceId",outputDeviceId);put("homeMood",encodeHomeMood(homeMood));put("speedDialPins",encodeSpeedDialPins(speedDialPins));put("moodFilters",moodFiltersEnabled)
        put("singEnabled",singEnabled);put("lyricsTranslation",lyricsTranslation);put("lyricsBlur",lyricsBlur);put("glassQuality", glassQuality.name); put("reducedMotion", reducedMotion); put("animations", animations); put("sidebarPlaylistSort", sidebarPlaylistSort); put("closeToTray", closeToTray); put("globalShortcuts",globalShortcutsEnabled)
        put("accent",accent);put("accentTint",accentTint);put("accentMode",accentMode);put("customAccentColor",customAccentColor);put("iconStyle",iconStyle);put("playerLyricLine",playerLyricLine);put("playerStats",playerStats);put("analyseAhead",analyseAhead);put("nightMode",nightMode);put("vocalClarity",vocalClarity);put("spatialAudioEnabled",spatialAudioEnabled);put("shellBackground",shellBackground)
        put("sidebarWidthDp", sidebarWidthDp); put("inspectorWidthDp", inspectorWidthDp); put("alwaysOnTop", alwaysOnTop)
        put("unmeteredQuality",unmeteredQuality.key);put("meteredQuality",meteredQuality.key);put("dataSaver",dataSaver);put("cacheSizeBytes",cacheSizeBytes);put("skipAllSilence",skipAllSilence);put("skipEndSilence",skipEndSilence);put("blendMode",blendMode.wire);put("blendLengthMs",blendLengthMs);put("crossfade", crossfadeEnabled); put("equalizer", equalizer.toJson()); put("eqPreset", eqPreset)
        put("volumeBoost", volumeBoost);put("boostPercent",boostPercent); put("normalize", normalizationEnabled); put("episodeRate", episodePlaybackRate)
        put("searchSuggestions", searchSuggestionsEnabled); put("encoreGoalHours", encoreGoalHours); put("tellYouTube", tellYouTube); put("tellYouTubeNoticed", tellYouTubeNoticed); put("lyricsRomanMode", lyricsRomanMode.name)
        put("livingBackdrop", livingBackdrop); put("animatedCovers", animatedCovers); put("animatedCoversWifiOnly", animatedCoversWifiOnly)
        put("videoQuality", videoQuality)
        put("hiddenPcSongs", JsonArray(hiddenPcSongs.map(::JsonPrimitive)))
        put("chartsCountry", chartsCountry)
        put("choices", buildJsonObject { choices.forEach { (name, value) -> put(name, value) } })
        put("startWithWindows", startWithWindows); put("skipTalking", skipTalking); put("smartPlaylists", JsonArray(smartRules.map(SmartRule::toJson)))
    }

    companion object {
        const val VERSION = 1

        /** Reads what [toJson] writes. Each field falls back to its default on its own; nothing here throws. */
        fun fromJson(json: JsonObject): DesktopSettings {
            val d = DesktopSettings()
            fun <T> field(key: String, read: (JsonPrimitive) -> T?): T? = runCatching { json[key]?.jsonPrimitive?.let(read) }.getOrNull()
            fun width(key: String, min: Int, max: Int, default: Float) =
                field(key) { it.floatOrNull }?.takeIf { it.isFinite() }?.coerceIn(min.toFloat(), max.toFloat()) ?: default
            return DesktopSettings(
                savedSoundMoods=decodeSoundMoods(json["savedSoundMoods"]),chosenSoundMood=field("chosenSoundMood"){it.contentOrNull?.take(80)},
                soundBeforeMood=decodeSoundMoods(json["soundBeforeMood"]).firstOrNull(),
                showStatsForNerds=field("showStatsForNerds"){it.booleanOrNull}?:d.showStatsForNerds,
                resumeOutput=field("resumeOutput"){it.booleanOrNull}?:d.resumeOutput,pauseOnMute=field("pauseOnMute"){it.booleanOrNull}?:d.pauseOnMute,
                djMode=field("djMode"){p->com.musicglass.desktop.automix.DjMode.entries.firstOrNull{it.key==p.contentOrNull}}?:d.djMode,
                homeMood=decodeHomeMood(json["homeMood"]),speedDialPins=decodeSpeedDialPins(json["speedDialPins"]),moodFiltersEnabled=field("moodFilters"){it.booleanOrNull}?:true,
                glassQuality = field("glassQuality") { p -> GlassQuality.entries.firstOrNull { it.name == p.contentOrNull } } ?: d.glassQuality,
                accent = field("accent") { it.contentOrNull }?.let { key -> AccentPreset.of(key).key } ?: d.accent,
                accentTint = field("accentTint") { it.booleanOrNull } ?: d.accentTint,
                accentMode = field("accentMode") { it.contentOrNull }?.let { AccentMode.of(it).key } ?: d.accentMode,
                customAccentColor = field("customAccentColor") { it.longOrNull }?.let(::checkedCustomAccentColor) ?: d.customAccentColor,
                iconStyle = field("iconStyle") { it.contentOrNull }?.let { IconDesign.of(it).key } ?: d.iconStyle,
                playerLyricLine = field("playerLyricLine") { it.booleanOrNull } ?: d.playerLyricLine,
                playerStats = field("playerStats") { it.booleanOrNull } ?: d.playerStats,
                analyseAhead = field("analyseAhead") { it.booleanOrNull } ?: d.analyseAhead,
                nightMode = com.musicglass.desktop.audio.NightModePreset.of(field("nightMode") { it.contentOrNull }).key,
                vocalClarity = com.musicglass.desktop.audio.VocalClarityLevel.of(field("vocalClarity") { it.contentOrNull }).key,
                spatialAudioEnabled = field("spatialAudioEnabled") { it.booleanOrNull } ?: d.spatialAudioEnabled,
                shellBackground = field("shellBackground") { p -> p.contentOrNull?.let { ShellBackground.of(it).key } } ?: d.shellBackground,
                lyricsTranslation=field("lyricsTranslation"){it.booleanOrNull}?:d.lyricsTranslation,
                lyricsBlur=field("lyricsBlur"){it.booleanOrNull}?:d.lyricsBlur,
                singEnabled=field("singEnabled"){it.booleanOrNull}?:false,
                reducedMotion = field("reducedMotion") { it.booleanOrNull } ?: d.reducedMotion,
                // Before 24 December 2026 only "Reduce motion" was stored: on stays off, off now follows Windows.
                animations = Animations.of(field("animations") { it.contentOrNull } ?: if (field("reducedMotion") { it.booleanOrNull } == true) Animations.Off.key else null).key,
                sidebarPlaylistSort = field("sidebarPlaylistSort") { p -> p.contentOrNull?.let(SidebarSort::of)?.key } ?: d.sidebarPlaylistSort,
                globalShortcutsEnabled = field("globalShortcuts") { it.booleanOrNull } ?: d.globalShortcutsEnabled,
                closeToTray = field("closeToTray") { it.booleanOrNull } ?: d.closeToTray,
                startWithWindows = field("startWithWindows") { it.booleanOrNull } ?: d.startWithWindows,
                skipTalking = field("skipTalking") { it.booleanOrNull } ?: d.skipTalking,
                sidebarWidthDp = width("sidebarWidthDp", WorkspaceLayoutCalculator.SIDEBAR_MIN_WIDTH, WorkspaceLayoutCalculator.SIDEBAR_MAX_WIDTH, d.sidebarWidthDp),
                inspectorWidthDp = width("inspectorWidthDp", WorkspaceLayoutCalculator.INSPECTOR_MIN_WIDTH, WorkspaceLayoutCalculator.INSPECTOR_MAX_WIDTH, d.inspectorWidthDp),
                alwaysOnTop = field("alwaysOnTop") { it.booleanOrNull } ?: d.alwaysOnTop,
                blendMode=field("blendMode"){p->BlendMode.entries.firstOrNull{it.wire==p.contentOrNull}}?:d.blendMode,
                blendLengthMs=field("blendLengthMs"){it.intOrNull?.takeIf{ms->ms in 1000..12000}}?:2000, // Existing files without a valid value retain the former desktop default.
                unmeteredQuality=field("unmeteredQuality"){p->StreamQuality.entries.firstOrNull{it.key==p.contentOrNull}}?:d.unmeteredQuality,
                meteredQuality=field("meteredQuality"){p->StreamQuality.entries.firstOrNull{it.key==p.contentOrNull}}?:d.meteredQuality,
                dataSaver=field("dataSaver"){it.booleanOrNull}?:d.dataSaver,
                cacheSizeBytes=field("cacheSizeBytes"){it.longOrNull}?.takeIf{it in 64L*1024*1024..2L*1024*1024*1024}?:d.cacheSizeBytes,
                outputDeviceId=field("outputDeviceId"){if(it.isString)it.contentOrNull?.let(::checkedOutputDeviceId)else null},
                skipAllSilence=field("skipAllSilence"){it.booleanOrNull}?:false,
                skipEndSilence=field("skipEndSilence"){it.booleanOrNull}?:d.skipEndSilence,
                crossfadeEnabled = field("crossfade") { it.booleanOrNull } ?: d.crossfadeEnabled,
                equalizer = runCatching { json["equalizer"]?.jsonObject?.let(::equalizerFromJson) }.getOrNull() ?: d.equalizer,
                eqPreset = field("eqPreset") { it.contentOrNull?.take(64) } ?: d.eqPreset,
                boostPercent=field("boostPercent"){it.intOrNull}?.let(::desktopBoostPercent)?:if(field("volumeBoost"){it.booleanOrNull}==true)150 else 200,
                volumeBoost = field("volumeBoost") { it.booleanOrNull } ?: d.volumeBoost,
                normalizationEnabled = field("normalize") { it.booleanOrNull } ?: d.normalizationEnabled,
                episodePlaybackRate = field("episodeRate") { it.floatOrNull?.let(::checkedPlaybackRate) } ?: d.episodePlaybackRate,
                searchSuggestionsEnabled = field("searchSuggestions") { it.booleanOrNull } ?: d.searchSuggestionsEnabled,
                encoreGoalHours = field("encoreGoalHours") { it.intOrNull }?.takeIf { it in 0..168 } ?: d.encoreGoalHours,
                tellYouTube = field("tellYouTube") { it.booleanOrNull } ?: d.tellYouTube,
                tellYouTubeNoticed = field("tellYouTubeNoticed") { it.booleanOrNull } ?: d.tellYouTubeNoticed,
                lyricsRomanMode = field("lyricsRomanMode") { p -> LyricsRomanMode.entries.firstOrNull { it.name == p.contentOrNull } } ?: d.lyricsRomanMode,
                livingBackdrop = field("livingBackdrop") { it.booleanOrNull } ?: d.livingBackdrop,
                animatedCovers = field("animatedCovers") { it.booleanOrNull } ?: d.animatedCovers,
                animatedCoversWifiOnly = field("animatedCoversWifiOnly") { it.booleanOrNull } ?: d.animatedCoversWifiOnly,
                videoQuality = field("videoQuality") { it.contentOrNull }?.let(::checkedVideoQuality) ?: d.videoQuality,
                hiddenPcSongs = runCatching { json["hiddenPcSongs"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull?.takeIf { id -> id.length in 1..512 } }?.takeLast(MAX_HIDDEN_PC_SONGS)?.toSet() }.getOrNull() ?: d.hiddenPcSongs,
                choices = runCatching { json["choices"]?.jsonObject?.mapNotNull { (name, value) -> value.jsonPrimitive.contentOrNull?.let { keptChoice(name, it) } }?.toMap() }.getOrNull() ?: d.choices,
                smartRules = runCatching { json["smartPlaylists"]?.jsonArray?.mapNotNull { smartRuleFromJson(it.jsonObject) }?.distinctBy { it.id }?.take(MAX_SMART_PLAYLISTS) }.getOrNull() ?: d.smartRules,
                chartsCountry = field("chartsCountry") { it.contentOrNull }?.let(::checkedChartsCountry) ?: d.chartsCountry,
            )
        }

        /** The durable settings held by the actor snapshot. */
        fun from(snapshot: HostSnapshot) = DesktopSettings(
            savedSoundMoods=snapshot.savedSoundMoods,chosenSoundMood=snapshot.chosenSoundMood,soundBeforeMood=snapshot.soundBeforeMood,
            showStatsForNerds=snapshot.showStatsForNerds,
            resumeOutput=snapshot.resumeOutput,pauseOnMute=snapshot.pauseOnMute,
            djMode=snapshot.djMode,
            outputDeviceId=snapshot.outputDeviceId,homeMood=snapshot.homeMood,speedDialPins=snapshot.speedDialPins,moodFiltersEnabled=snapshot.moodFiltersEnabled,
            lyricsTranslation=snapshot.lyricsTranslation,lyricsBlur=snapshot.lyricsBlur,glassQuality = snapshot.glassQuality, accent=snapshot.accent, accentTint=snapshot.accentTint, accentMode=snapshot.accentMode, customAccentColor=snapshot.customAccentColor, iconStyle=snapshot.iconStyle, playerLyricLine=snapshot.playerLyricLine, playerStats=snapshot.playerStats, analyseAhead=snapshot.analyseAhead, nightMode=snapshot.nightMode, vocalClarity=snapshot.vocalClarity, spatialAudioEnabled=snapshot.spatialAudioEnabled, shellBackground=snapshot.shellBackground, singEnabled=snapshot.singEnabled, reducedMotion = snapshot.reducedMotion, animations = snapshot.animations, sidebarPlaylistSort = snapshot.sidebarPlaylistSort, closeToTray = snapshot.closeToTray, globalShortcutsEnabled=snapshot.globalShortcutsEnabled,
            sidebarWidthDp = snapshot.sidebarWidthDp, inspectorWidthDp = snapshot.inspectorWidthDp, alwaysOnTop = snapshot.isAlwaysOnTop,
            unmeteredQuality=snapshot.unmeteredQuality,meteredQuality=snapshot.meteredQuality,dataSaver=snapshot.dataSaver,cacheSizeBytes=snapshot.cacheSizeBytes,skipAllSilence=snapshot.skipAllSilence,skipEndSilence=snapshot.skipEndSilence,blendMode=snapshot.blendMode,blendLengthMs=snapshot.blendLengthMs,
            crossfadeEnabled = snapshot.crossfadeEnabled, equalizer = snapshot.equalizerConfig, eqPreset = snapshot.eqPreset,
            volumeBoost = snapshot.volumeBoost,boostPercent=snapshot.boostPercent, normalizationEnabled = snapshot.normalizationEnabled,
            episodePlaybackRate = snapshot.episodePlaybackRate, searchSuggestionsEnabled = snapshot.searchSuggestionsEnabled, encoreGoalHours = snapshot.encoreGoalHours, tellYouTube = snapshot.tellYouTube, tellYouTubeNoticed = snapshot.tellYouTubeNoticed,
            lyricsRomanMode = snapshot.lyricsRomanMode,
            livingBackdrop = snapshot.livingBackdrop, animatedCovers = snapshot.animatedCovers,
            animatedCoversWifiOnly = snapshot.animatedCoversWifiOnly,
            videoQuality = snapshot.videoQuality,
            hiddenPcSongs = snapshot.hiddenPcSongs,
            chartsCountry = snapshot.chartsCountry, choices = snapshot.choices, startWithWindows = snapshot.startWithWindows, skipTalking = snapshot.skipTalking, smartRules = snapshot.smartRules,
        )
    }
}

/** [this] snapshot with [settings] applied. */
internal fun HostSnapshot.withSettings(settings: DesktopSettings) = copy(
    savedSoundMoods=settings.savedSoundMoods,chosenSoundMood=settings.chosenSoundMood,soundBeforeMood=settings.soundBeforeMood,
    showStatsForNerds=settings.showStatsForNerds,
    resumeOutput=settings.resumeOutput,pauseOnMute=settings.pauseOnMute,
    djMode=settings.djMode,
    outputDeviceId=settings.outputDeviceId,homeMood=settings.homeMood,speedDialPins=settings.speedDialPins,moodFiltersEnabled=settings.moodFiltersEnabled,
    unmeteredQuality=settings.unmeteredQuality,meteredQuality=settings.meteredQuality,dataSaver=settings.dataSaver,cacheSizeBytes=settings.cacheSizeBytes,skipAllSilence=settings.skipAllSilence,skipEndSilence=settings.skipEndSilence,blendMode=settings.blendMode,blendLengthMs=settings.blendLengthMs,
    closeToTray=settings.closeToTray, globalShortcutsEnabled=settings.globalShortcutsEnabled,
    singEnabled=settings.singEnabled,lyricsTranslation=settings.lyricsTranslation,lyricsBlur=settings.lyricsBlur,glassQuality = settings.glassQuality, accent=settings.accent, accentTint=settings.accentTint, accentMode=settings.accentMode, customAccentColor=settings.customAccentColor, iconStyle=settings.iconStyle, playerLyricLine=settings.playerLyricLine, playerStats=settings.playerStats, analyseAhead=settings.analyseAhead, nightMode=settings.nightMode, vocalClarity=settings.vocalClarity, spatialAudioEnabled=settings.spatialAudioEnabled, shellBackground=settings.shellBackground, reducedMotion = settings.reducedMotion, animations = settings.animations, sidebarPlaylistSort = settings.sidebarPlaylistSort, sidebarWidthDp = settings.sidebarWidthDp,
    inspectorWidthDp = settings.inspectorWidthDp, isAlwaysOnTop = settings.alwaysOnTop, crossfadeEnabled = settings.crossfadeEnabled,
    equalizerConfig = settings.equalizer, eqPreset = settings.eqPreset, volumeBoost = settings.volumeBoost,boostPercent=settings.boostPercent,
    normalizationEnabled = settings.normalizationEnabled, episodePlaybackRate = settings.episodePlaybackRate,
    searchSuggestionsEnabled = settings.searchSuggestionsEnabled, encoreGoalHours = settings.encoreGoalHours, tellYouTube = settings.tellYouTube, tellYouTubeNoticed = settings.tellYouTubeNoticed, lyricsRomanMode = settings.lyricsRomanMode,
    livingBackdrop = settings.livingBackdrop, animatedCovers = settings.animatedCovers,
    animatedCoversWifiOnly = settings.animatedCoversWifiOnly,
    videoQuality = settings.videoQuality,
    hiddenPcSongs = settings.hiddenPcSongs,
    chartsCountry = settings.chartsCountry, choices = settings.choices, startWithWindows = settings.startWithWindows, skipTalking = settings.skipTalking, smartRules = settings.smartRules,
)

/** What [SettingsStore.load] found on disk. */
internal sealed interface SettingsLoad {
    data class Loaded(val settings: DesktopSettings) : SettingsLoad
    /** No file yet: the first start of a build with this store. The caller imports from the old session. */
    data object Missing : SettingsLoad
    /** The file could not be read as settings. It was moved aside to [backup] so a later save cannot destroy it. */
    data class Corrupt(val reason: String, val backup: File?) : SettingsLoad
}

/**
 * PLAN.md Task 3.5: `settings.json` in the host's directory ([DesktopPaths.root] in the app). Writes go to a temporary
 * file in the same directory, which then replaces the old one in one move, so a crash leaves the old file or the new
 * one, never half of either. [update] runs one change at a time.
 */
internal class SettingsStore(directory: File) {
    val file = File(directory, FILE_NAME)
    private val mutex = Mutex()
    private val mutableSettings = MutableStateFlow(DesktopSettings())
    val settings: StateFlow<DesktopSettings> = mutableSettings

    fun load(): SettingsLoad {
        if (!file.exists()) return SettingsLoad.Missing
        val parsed = runCatching { Json.parseToJsonElement(file.readText(Charsets.UTF_8)).jsonObject }
        val json = parsed.getOrNull()
            ?: return SettingsLoad.Corrupt(parsed.exceptionOrNull()?.message?.take(160) ?: "not a JSON object", moveAside())
        return SettingsLoad.Loaded(DesktopSettings.fromJson(json).also { mutableSettings.value = it })
    }

    /** Applies [transform] and writes the result when it changed. Returns the settings now in force. */
    suspend fun update(transform: (DesktopSettings) -> DesktopSettings): DesktopSettings = mutex.withLock {
        withContext(Dispatchers.IO) { synchronized(lock) { apply(transform(mutableSettings.value)) } }
    }

    /** PLAN.md Task 3.7: the same as [update], for a thread that may block (the host's session writer) and isn't a coroutine. */
    fun replace(next: DesktopSettings): DesktopSettings = synchronized(lock) { apply(next) }

    private val lock = Any()
    private fun apply(next: DesktopSettings): DesktopSettings {
        if (next != mutableSettings.value || !file.exists()) write(next)
        mutableSettings.value = next
        return next
    }

    private fun write(settings: DesktopSettings) {
        val directory = checkNotNull(file.parentFile)
        check(directory.mkdirs() || directory.isDirectory) { "Cannot create the settings directory" }
        val temporary = File.createTempFile("settings-", ".tmp", directory)
        try {
            temporary.writeText(settings.toJson().toString() + "\n", Charsets.UTF_8)
            try {
                Files.move(temporary.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(temporary.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            temporary.delete()
        }
    }

    private fun moveAside(): File? = runCatching {
        val backup = File(file.parentFile, "$FILE_NAME.corrupt-${System.currentTimeMillis()}")
        Files.move(file.toPath(), backup.toPath(), StandardCopyOption.REPLACE_EXISTING)
        backup
    }.getOrNull()

    companion object { const val FILE_NAME = "settings.json" }
}

/** The most songs the On this PC page can hide. */
internal const val MAX_HIDDEN_PC_SONGS = 5_000
