package com.musicglass.desktop

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.float
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** PLAN.md Task 3.5: every setting survives a restart, an unreadable file falls back with a notice, old sessions import. */
class SettingsStoreTest {
    @get:Rule internal val hosts = DesktopHostTestFixture()
    @get:Rule val folder = TemporaryFolder()

    private val preset = EQ_PRESETS.keys.first { it != "Flat" }
    private val changed = DesktopSettings(
        singEnabled=true,visualizerShown=true,djMode=com.musicglass.desktop.automix.DjMode.BuildUp,resumeOutput=false,pauseOnMute=false,
        glassQuality = GlassQuality.Frost, glassIntensity = 0.8f, frostedGlass = false, frostIntensity = 0.4f, accent = "violet", accentTint = false, accentMode = AccentMode.Custom.key, customAccentColor = 0xFF42C8F5, iconStyle = IconDesign.Duotone.key, playerLyricLine = false, playerStats = true, analyseAhead = false, nightMode = com.musicglass.desktop.audio.NightModePreset.Medium.key, vocalClarity = com.musicglass.desktop.audio.VocalClarityLevel.Plus6.key, spatialAudioEnabled = true, shellBackground = "glow", reducedMotion = true, motionPace = "quick", sidebarPlaylistSort = "title", lyricsBlur=false, lyricsTranslation=true, closeToTray = true, globalShortcutsEnabled = true, sidebarWidthDp = 300f, inspectorWidthDp = 300f,
        outputDeviceId="{stable-endpoint}",alwaysOnTop = true, crossfadeEnabled = true,skipAllSilence=true,skipEndSilence=true,unmeteredQuality=StreamQuality.Medium,meteredQuality=StreamQuality.Low,dataSaver=true,cacheSizeBytes=512L*1024*1024,blendMode=com.musicglass.desktop.automix.BlendMode.Smart,blendLengthMs=9000,
        equalizer = EqualizerConfig(enabled = true, mode = EqMode.Manual, manual = EQ_PRESETS.getValue(preset), preset = preset),
        eqPreset = preset, volumeBoost = true,boostPercent=250, normalizationEnabled = true, episodePlaybackRate = 1.5f,
        searchSuggestionsEnabled = false, lyricsRomanMode = LyricsRomanMode.Both,
        chosenSoundMood="Work",savedSoundMoods=listOf(desktopSoundMoods.first().copy(name="Work")),
        homeMood=HomeMood("Focus","FEmusic_home","focus-params"),speedDialPins=listOf(ProviderHomeCard("Pinned","",null,browseId="VLpin",kind=CatalogKind.Playlist)),moodFiltersEnabled=false,
        showStatsForNerds=false,
        livingBackdrop=false, animatedCovers=false, animatedCoversWifiOnly=true,
        videoQuality="720p",
        chartsCountry="IN",
        hiddenPcSongs=setOf("local-song"),
    )

    @Test fun olderSettingsMissingTheFieldsUseTheNewDefaults() {
        val settings = DesktopSettings.fromJson(Json.parseToJsonElement("{\"version\":1}").jsonObject)
        assertTrue(settings.resumeOutput)
        assertTrue(settings.pauseOnMute)
        assertEquals(StreamQuality.High, settings.unmeteredQuality)
        assertEquals(StreamQuality.High, settings.meteredQuality)
        assertEquals(256L * 1024 * 1024, settings.cacheSizeBytes)
        assertEquals("1080p", settings.videoQuality, "0.50.0's video quality defaults to the phone's 1080p")
    }

    /** T7.3: a later build's unknown quality label, or a nonsense one, falls back to 1080p rather than failing the load. */
    @Test fun anUnknownVideoQualityFallsBackTo1080p() {
        assertEquals("1080p", DesktopSettings.fromJson(Json.parseToJsonElement("""{"videoQuality":"Hologram"}""").jsonObject).videoQuality)
        assertEquals("720p", DesktopSettings.fromJson(Json.parseToJsonElement("""{"videoQuality":"720p"}""").jsonObject).videoQuality)
        assertEquals("Auto", DesktopSettings.fromJson(Json.parseToJsonElement("""{"videoQuality":"auto"}""").jsonObject).videoQuality)
        assertEquals("144p", DesktopSettings.fromJson(Json.parseToJsonElement("""{"videoQuality":"144"}""").jsonObject).videoQuality)
    }

    @Test fun roundTripKeepsEveryField() {
        val fields = DesktopSettings::class.java.declaredFields.filterNot { java.lang.reflect.Modifier.isStatic(it.modifiers) }
        fields.forEach { it.isAccessible = true }
        assertEquals(61, fields.size, "a new setting needs a value here")
        assertTrue(fields.none { it.get(DesktopSettings()) == it.get(changed) }, "the test value must change every field")
        assertEquals(changed, DesktopSettings.fromJson(changed.toJson()))
        val directory = folder.newFolder()
        runBlocking { SettingsStore(directory).update { changed } }
        val loaded = SettingsStore(directory).load()
        assertEquals(SettingsLoad.Loaded(changed), loaded)
        assertEquals(DesktopSettings.VERSION, Json.parseToJsonElement(File(directory, SettingsStore.FILE_NAME).readText()).jsonObject.getValue("version").jsonPrimitive.int)
        assertEquals(listOf(SettingsStore.FILE_NAME), directory.list()!!.toList(), "a write leaves no temporary file")
    }

    /**
     * DESK-HOST-02: `jsonPrimitive` throws for a JSON object, and the speed-dial pins were the one field decoded
     * without runCatching, so a forward-compatible settings file aborted start-up instead of taking its default.
     */
    @Test fun aNonPrimitiveSpeedDialFieldTakesItsDefaultInsteadOfStoppingTheLoad() {
        val json = Json.parseToJsonElement("""{"version":1,"speedDialPins":[
            {"title":"Pinned","browse":"VLpin","kind":"Playlist","musicVideo":{"v":1},"trackNumber":["x"]}]}""").jsonObject
        val pin = DesktopSettings.fromJson(json).speedDialPins.single()
        assertEquals("Pinned", pin.title)
        assertEquals(false, pin.musicVideo)
        assertEquals(null, pin.trackNumber)
    }

    @Test fun unknownFieldsAreIgnoredAndABadFieldTakesItsDefault() {
        val json = Json.parseToJsonElement("""{"version":9,"someLaterSetting":{"x":1},"glassQuality":"Hologram","reducedMotion":true,
            "sidebarWidthDp":5000,"inspectorWidthDp":"wide","episodeRate":99,"equalizer":"broken"}""").jsonObject
        val settings = DesktopSettings.fromJson(json)
        assertEquals(DesktopSettings(reducedMotion = true, sidebarWidthDp = WorkspaceLayoutCalculator.SIDEBAR_MAX_WIDTH.toFloat(),
            episodePlaybackRate = settings.episodePlaybackRate,blendLengthMs=2000), settings)
        assertTrue(settings.episodePlaybackRate in 0.25f..4f, "the rate is checked: ${settings.episodePlaybackRate}")
    }

    @Test fun everySettingSurvivesARestart() {
        val directory = folder.newFolder()
        hosts.create(directory).use { host ->
            host.dispatch(DesktopCommand.SetGlassQuality(GlassQuality.Frost))
            host.dispatch(DesktopCommand.SetGlassIntensity(0.8f))
            host.dispatch(DesktopCommand.SetFrostedGlass(false))
            host.dispatch(DesktopCommand.SetFrostIntensity(0.4f))
            host.dispatch(DesktopCommand.SetAccent("violet",false,AccentMode.Custom.key,0xFF42C8F5))
            host.dispatch(DesktopCommand.SetIconStyle(IconDesign.Duotone.key))
            host.dispatch(DesktopCommand.SetPlayerLyricLine(false))
            host.dispatch(DesktopCommand.SetPlayerStats(true))
            host.dispatch(DesktopCommand.SetAnalyseAhead(false))
            host.dispatch(DesktopCommand.SetNightMode(com.musicglass.desktop.audio.NightModePreset.Medium.key))
            host.dispatch(DesktopCommand.SetVocalClarity(com.musicglass.desktop.audio.VocalClarityLevel.Plus6.key))
            host.dispatch(DesktopCommand.SetSpatialAudio(true))
            host.dispatch(DesktopCommand.SetShellBackground("glow"))
            host.dispatch(DesktopCommand.Sing(SingPanelAction.Enabled(true)))
            host.dispatch(DesktopCommand.SetVisualizerShown(true))
            host.dispatch(DesktopCommand.SetReducedMotion(true))
            host.dispatch(DesktopCommand.SetMotionPace("quick"))
            host.dispatch(DesktopCommand.SetLyricsBlur(false))
            host.dispatch(DesktopCommand.SetCloseToTray(true))
            host.dispatch(DesktopCommand.SetGlobalShortcuts(true))
            host.dispatch(DesktopCommand.SetSidebarWidth(300f))
            host.dispatch(DesktopCommand.SetInspectorWidth(300f))
            host.dispatch(DesktopCommand.SetAlwaysOnTop(true))
            host.dispatch(DesktopCommand.SetBlend(com.musicglass.desktop.automix.BlendMode.Smart,9000,true))
            host.dispatch(DesktopCommand.SetEqPreset(preset))
            host.dispatch(DesktopCommand.SetStreamingPolicy(DesktopStreamingPolicy(StreamQuality.High,StreamQuality.Low,true,512L*1024*1024)))
            host.dispatch(DesktopCommand.SetSkipAllSilence(true))
            host.dispatch(DesktopCommand.SetSkipEndSilence(true))
            host.dispatch(DesktopCommand.SetVolumeBoost(true))
            host.dispatch(DesktopCommand.SetBoostPercent(250))
            host.dispatch(DesktopCommand.SetNormalization(true))
            host.dispatch(DesktopCommand.SetSearchSuggestions(true))
            host.dispatch(DesktopCommand.SetMoodFilters(false))
            host.dispatch(DesktopCommand.SetShowStatsForNerds(false))
            host.dispatch(DesktopCommand.SetVideoQuality("720p"))
            host.dispatch(DesktopCommand.PinHomeCard(ProviderHomeCard("Pinned","",null,browseId="VLpin",kind=CatalogKind.Playlist),true))
        }
        hosts.create(directory).use { host ->
            val s = host.state.value
            assertEquals(GlassQuality.Frost, s.glassQuality); assertEquals(0.8f,s.glassIntensity); assertEquals(false,s.frostedGlass); assertEquals(0.4f,s.frostIntensity); assertEquals("violet",s.accent); assertEquals(false,s.accentTint); assertEquals(AccentMode.Custom.key,s.accentMode); assertEquals(0xFF42C8F5,s.customAccentColor); assertEquals(IconDesign.Duotone.key,s.iconStyle); assertEquals(false,s.playerLyricLine); assertEquals(true,s.playerStats); assertEquals(false,s.analyseAhead); assertEquals(com.musicglass.desktop.audio.NightModePreset.Medium.key,s.nightMode); assertEquals(com.musicglass.desktop.audio.VocalClarityLevel.Plus6.key,s.vocalClarity); assertEquals(true,s.spatialAudioEnabled); assertEquals("glow",s.shellBackground); assertTrue(s.reducedMotion);assertTrue(s.visualizerShown);assertTrue(s.singEnabled); assertEquals(false,s.lyricsBlur); assertTrue(s.closeToTray); assertTrue(s.globalShortcutsEnabled)
            assertEquals(300f, s.sidebarWidthDp); assertEquals(300f, s.inspectorWidthDp); assertTrue(s.isAlwaysOnTop)
            assertTrue(s.crossfadeEnabled);assertEquals(com.musicglass.desktop.automix.BlendMode.Smart,s.blendMode);assertEquals(9000,s.blendLengthMs); assertEquals(preset, s.eqPreset); assertEquals(preset, s.equalizerConfig.preset)
            assertEquals(StreamQuality.High,s.unmeteredQuality);assertEquals(StreamQuality.Low,s.meteredQuality);assertTrue(s.dataSaver);assertEquals(512L*1024*1024,s.cacheSizeBytes);assertTrue(s.skipAllSilence);assertTrue(s.skipEndSilence);assertTrue(s.volumeBoost);assertEquals(250,s.boostPercent); assertTrue(s.normalizationEnabled)
            assertTrue(s.searchSuggestionsEnabled, "the fixture starts with suggestions off; the saved setting wins")
            assertEquals(false,s.moodFiltersEnabled);assertEquals(listOf("VLpin"),s.speedDialPins.map{it.browseId})
            assertEquals(false,s.showStatsForNerds)
            assertEquals(null, s.notificationMessage)
            assertEquals("quick", s.motionPace, "the motion pace survives a restart")
            assertEquals("720p", s.videoQuality, "the video quality survives a restart")
        }
    }

    @Test fun glassAndAccentValuesAreClampedAndUnknownAccentsAreRose() {
        val directory = folder.newFolder()
        hosts.create(directory).use { host ->
            host.dispatch(DesktopCommand.SetGlassIntensity(99f))
            host.dispatch(DesktopCommand.SetFrostIntensity(-2f))
            host.dispatch(DesktopCommand.SetAccent("Hologram",true))
            assertEquals(1.5f,host.snapshot.glassIntensity)
            assertEquals(0f,host.snapshot.frostIntensity)
            assertEquals("rose",host.snapshot.accent)
        }
    }

    @Test fun anOldSessionIsImported() {
        val directory = folder.newFolder()
        hosts.create(directory).use { host ->
            host.dispatch(DesktopCommand.SetCrossfadeEnabled(true))
            host.dispatch(DesktopCommand.SetVolumeBoost(true))
            host.dispatch(DesktopCommand.SetEqPreset(preset))
            host.dispatch(DesktopCommand.SetGlassQuality(GlassQuality.Solid))
        }
        // A build from before this store: the session holds the audio preferences, and there is no settings file.
        assertTrue(File(directory, SettingsStore.FILE_NAME).delete())
        hosts.create(directory).use { host ->
            val s = host.state.value
            assertTrue(s.crossfadeEnabled); assertTrue(s.volumeBoost); assertEquals(preset, s.eqPreset)
            assertEquals(GlassQuality.Full, s.glassQuality, "the session never held glass quality")
        }
        val file = (SettingsStore(directory).load() as SettingsLoad.Loaded).settings
        assertTrue(file.crossfadeEnabled && file.volumeBoost && file.eqPreset == preset, "the import became the settings file: $file")
    }

    @Test fun anUnreadableFileFallsBackWithANotice() {
        val directory = folder.newFolder()
        hosts.create(directory).use { it.dispatch(DesktopCommand.SetCrossfadeEnabled(true)) }
        File(directory, SettingsStore.FILE_NAME).writeText("{ not json")
        hosts.create(directory).use { host ->
            val s = host.state.value
            assertTrue(s.notificationMessage.orEmpty().startsWith("Settings could not be read"), "notice: ${s.notificationMessage}")
            assertTrue(s.crossfadeEnabled, "the session's settings are used")
        }
        val backup = assertNotNull(directory.listFiles()!!.singleOrNull { it.name.startsWith("${SettingsStore.FILE_NAME}.corrupt-") })
        assertEquals("{ not json", backup.readText(), "the unreadable file is kept")
        assertTrue(SettingsStore(directory).load() is SettingsLoad.Loaded, "a readable file replaced it")
    }

    @Test fun aFailedWriteKeepsTheOldFileAndNoTemporary() {
        val directory = folder.newFolder()
        val blocker = File(directory, SettingsStore.FILE_NAME).apply { mkdir(); File(this, "x").writeText("x") }
        val failure = runCatching { runBlocking { SettingsStore(directory).update { changed } } }
        assertTrue(failure.isFailure, "replacing a non-empty folder must fail")
        assertTrue(blocker.isDirectory && File(blocker, "x").exists(), "the old entry is untouched")
        assertTrue(directory.listFiles()!!.none { it.name.startsWith("settings-") }, "the temporary file is removed")
    }

    @Test fun aSidebarDragWritesTheLastWidth() {
        val directory = folder.newFolder()
        hosts.create(directory).use { host -> (0..60).forEach { host.dispatch(DesktopCommand.SetSidebarWidth(200f + it)) } }
        val json = Json.parseToJsonElement(File(directory, SettingsStore.FILE_NAME).readText()).jsonObject
        assertEquals(260f, json.getValue("sidebarWidthDp").jsonPrimitive.float)
        assertTrue(directory.listFiles()!!.none { it.name.startsWith("settings-") }, "no temporary file is left")
    }
    @Test fun newSettingsUseAndroidSixSecondsButExistingFilesKeepTheirChoice(){
        assertEquals(6000,DesktopSettings().blendLengthMs)
        assertEquals(2000,DesktopSettings.fromJson(Json.parseToJsonElement("{} ").jsonObject).blendLengthMs)
        assertEquals(9000,DesktopSettings.fromJson(Json.parseToJsonElement("""{"blendLengthMs":9000}""").jsonObject).blendLengthMs)
        val host=hosts.create(folder.newFolder());host.awaitIdle().get(20,java.util.concurrent.TimeUnit.SECONDS)
        assertEquals(6000,host.snapshot.blendLengthMs);assertEquals(false,host.snapshot.crossfadeEnabled)
    }
    @Test fun sessionFallbackKeepsModernChoicesAndLegacySessionsKeepTwoSeconds(){
        for(legacy in listOf(false,true)){
            val root=folder.newFolder()
            hosts.create(root).use{host->host.dispatch(DesktopCommand.SetBlend(com.musicglass.desktop.automix.BlendMode.Smart,9000,true));host.awaitIdle().get(20,java.util.concurrent.TimeUnit.SECONDS)}
            assertTrue(File(root,SettingsStore.FILE_NAME).delete())
            if(legacy)DesktopSessionRepository(root).use{repository->
                val old=assertNotNull(repository.load());repository.save(kotlinx.serialization.json.JsonObject(old-"blendLengthMs"-"blendMode"),0)
            }
            hosts.create(root).use{host->
                host.awaitIdle().get(20,java.util.concurrent.TimeUnit.SECONDS)
                assertEquals(if(legacy)2000 else 9000,host.snapshot.blendLengthMs)
                assertEquals(if(legacy)com.musicglass.desktop.automix.BlendMode.Crossfade else com.musicglass.desktop.automix.BlendMode.Smart,host.snapshot.blendMode)
            }
        }
    }

}
