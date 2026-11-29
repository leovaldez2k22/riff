package com.musicglass.desktop

import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.yield
import kotlinx.serialization.json.*
import org.junit.Test
import java.io.File
import kotlin.test.*

/** The overnight wireframes of 22 November 2026, built on the owner's word the same day. */
class WireframeBuildTest {
    private val song=FixtureTracks.all.first().copy(scope="local")

    @Test fun theSongMenuSavesOnlyWhenItDoesNotKnow() {
        val sent=mutableListOf<DesktopCommand>()
        fun save(saved:Boolean?)=songActions(song,ActionContext({sent+=it},saved=saved)).single{it.id=="save"}
        assertEquals("Save on this PC",save(null).label)
        assertEquals("Save locally",save(false).label)
        assertEquals("Remove local save",save(true).label)
        save(null).run();save(true).run()
        assertEquals(listOf(true,false),sent.map{(it as DesktopCommand.ToggleSavedTrack).onlySave})
    }

    @Test fun saveOnThisPcNeverRemovesASavedSong() {
        val directory=kotlin.io.path.createTempDirectory("riff-save-only-").toFile()
        val host=DesktopHost(directory=directory,lyricsLookup=LocalOnlyTestLyricsLookup,
            initialState=HostSnapshot(searchSuggestionsEnabled=false),enableDataLayer=true,searchProvider={emptyList()})
        fun idle()=host.awaitIdle().get(20,java.util.concurrent.TimeUnit.SECONDS)
        try {
            val deadline=System.nanoTime()+30_000_000_000
            while(!host.snapshot.initialized){check(System.nanoTime()<deadline){"host did not start"};Thread.sleep(5)}
            host.dispatch(DesktopCommand.ToggleSavedTrack(song,onlySave=true));idle()
            assertEquals("Saved locally",host.snapshot.notificationMessage)
            host.dispatch(DesktopCommand.ToggleSavedTrack(song,onlySave=true));idle()
            assertEquals("Already saved on this PC",host.snapshot.notificationMessage)
            host.dispatch(DesktopCommand.ToggleSavedTrack(song));idle()
            assertEquals("Removed from local saved tracks",host.snapshot.notificationMessage)
        } finally { host.close();directory.deleteRecursively() }
    }

    @Test fun theAudioFactsReadAsWords() {
        assertTrue(audioFacts(JsonObject(emptyMap())).isEmpty())
        val facts=audioFacts(buildJsonObject{
            put("outputDeviceId",JsonNull);put("primarySourceKind","local");put("underrunFrames",0);put("playbackRate",1.0)
            put("blendKind","automix");put("blendLengthMs",8000);put("equalizerEnabled",false);put("normalizationEnabled",true)
        }).toMap()
        assertEquals("Windows default",facts["Output"]);assertEquals("Local",facts["Playing from"]);assertEquals("None",facts["Underruns"])
        assertNull(facts["Speed"],"normal speed is not a fact worth a row");assertEquals("Automix · 8 s",facts["Last blend"])
        assertEquals("Off",facts["Equalizer"]);assertEquals("On",facts["Normalization"])
    }

    @Test fun theReleaseNotesAreTheDesktopsOwn() {
        val parsed=desktopReleaseNotes("# 0.41.0\nOne\n\n# 0.40.0\nTwo\nThree\n")
        assertEquals(listOf("0.41.0","0.40.0"),parsed.map{it.version});assertEquals(listOf("Two","Three"),parsed[1].lines)
        val bundled=desktopReleaseNotes()
        assertEquals("0.45.0",bundled.first().version)
        val words=bundled.flatMap{it.lines}.joinToString("\n")
        listOf("rc","README","Android","APK","adb").forEach{assertFalse(Regex("\\b$it\\b").containsMatchIn(words),"a maintainer's word in the listeners' notes: $it")}
    }

    @Test fun recentImportsAreTheImportedPlaylistsNewestFirst() {
        fun list(id:String,description:String)=PlaylistItem(id,id,description,Color.Black,emptyList())
        val all=listOf(list("new","Imported playlist · kept on this device"),list("mine","Made here"),
            list("b","Imported playlist · kept on this device"),list("c","Imported playlist · kept on this device"),list("d","Imported playlist · kept on this device"))
        assertEquals(listOf("new","b","c"),recentImports(all).map{it.id})
    }

    private fun settingsText(state:DesktopSettings,section:SettingsSection,scrobbling:ScrobblingState=ScrobblingState(),shot:String?=null):List<String> = withOffscreenUi{ui->
        val scene=ImageComposeScene(1200,1800,Density(1f),ui){RiffTheme(true){RiffShellSurface({FixtureTracks.all.first()},GlassQuality.Full){
            SettingsStage(state,{},scrobbling=scrobbling,initialSection=section)}}}
        try {
            repeat(6){Snapshot.sendApplyNotifications();scene.render(it*16_000_000L).close();yield()}
            shot?.let{name->val file=File("../artifacts/desktop/wireframe-build/$name.png").apply{parentFile.mkdirs()}
                scene.render(96_000_000L).use{image->image.encodeToData()!!.use{file.writeBytes(it.bytes)}}}
            scene.renderedText()
        } finally { scene.close() }
    }

    @Test fun soundShowsTheBlendsChoicesOnlyWhileItIsOn() {
        // Task 13.17 (phone Phase S): transitions, silence, speed, sleep timer and mute behaviour moved from Sound to Playback.
        val sound=settingsText(DesktopSettings(crossfadeEnabled=false),SettingsSection.Sound,shot="sound-off")
        assertTrue("Audio output" in sound&&"Equalizer" in sound&&"Volume boost" in sound,"Sound holds output, equalizer and volume: $sound")
        listOf("Between songs","All silence","End silence","Playback speed","Sleep timer").forEach{assertFalse(it in sound,"$it moved to Playback: $sound")}
        val off=settingsText(DesktopSettings(crossfadeEnabled=false),SettingsSection.Playback,shot="playback-off")
        assertTrue("Between songs" in off)
        listOf("Crossfade","Smart","Automix (beta)","No crossfade").forEach{assertFalse(it in off,"$it shows while the blend is off: $off")}
        assertTrue("All silence" in off&&"End silence" in off&&"Streaming" in off&&"Playback speed" in off&&"Sleep timer" in off,"Playback holds transitions, silence, speed and sleep timer: $off")
        assertFalse(off.any{it.contains("Only the same device")},"misc plan M1: the explanation is a tooltip")
        val on=settingsText(DesktopSettings(crossfadeEnabled=true),SettingsSection.Playback)
        assertTrue("Smart" in on&&"6 s between songs" in on,"the choices while on: $on")
    }

    @Test fun lookAndFeelSaysBackgroundOnceAndPreviewsTheGlass() {
        val text=settingsText(DesktopSettings(),SettingsSection.Appearance,shot="look")
        assertEquals(1,text.count{it=="Background"},"Background once: $text")
        assertTrue("Glass quality" in text && "Full" in text && "Frost" in text && "Solid" in text,"Glass quality picker shown: $text")
        assertFalse(text.any{it.contains("Frosted glass")||it.contains("Frost intensity")},"old frost slider/switch stay gone: $text")
        assertTrue("Glass intensity" in text)
        assertFalse(text.any{it.contains("artwork wash spreads")||it.contains("How much the glass")||it.contains("Colours actions")})
    }

    @Test fun libraryAndPrivacyGivesScrobblingACard() {
        val text=settingsText(DesktopSettings(),SettingsSection.Privacy,shot="privacy")
        assertTrue("Blocked songs" in text&&"None" in text,"blocked songs card: $text")
        assertTrue("Scrobbling" in text&&"Off" in text,"scrobbling card: $text")
        assertFalse("Provider suggestions" in text,"the second suggestions switch went: $text")
        val connected=settingsText(DesktopSettings(),SettingsSection.Privacy,ScrobblingState(listOf(ScrobbleServiceView(ScrobbleService.ListenBrainz,connected=true,enabled=true))))
        assertTrue("ListenBrainz" in connected,"a connected service names itself: $connected")
    }

    @Test fun aboutLeadsWithRiffAndShowsTheDesktopsNotes() {
        val text=settingsText(DesktopSettings(),SettingsSection.About,shot="about")
        assertTrue(text.any{it.startsWith(DesktopBuildIdentity.displayName)},"the Riff card: $text")
        assertTrue("Check for updates" in text&&"Keyboard shortcuts" in text&&"Diagnostics" in text,"$text")
        assertTrue(text.any{it.startsWith("What’s new in ")},"the notes: $text")
        assertFalse(text.any{it.contains("Release candidates")},"the phone's changelog is gone: $text")
    }

    @Test fun diagnosticsOpensOnTheAudioFacts():Unit=withOffscreenUi{ui->
        val values=buildJsonObject{put("outputDeviceId",JsonNull);put("underrunFrames",0);put("primarySourceKind","stream")}
        val scene=ImageComposeScene(1000,900,Density(1f),ui){RiffTheme(true){DiagnosticsStage(values,null,{})}}
        try {
            repeat(6){Snapshot.sendApplyNotifications();scene.render(it*16_000_000L).close();yield()}
            val text=scene.renderedText()
            assertTrue("Audio now" in text&&"Underruns" in text&&"None" in text&&"Windows default" in text,"$text")
            assertTrue("Export report" in text&&"What’s new" in text,"$text")
            assertFalse(text.any{it.startsWith("Refresh to read")},"$text")
        } finally { scene.close() }
    }

    @Test fun accountStartsAtTheLeftWithoutItsOwnBackButton():Unit=withOffscreenUi{ui->
        val scene=ImageComposeScene(1000,900,Density(1f),ui){RiffTheme(true){
            AccountStage(AccountState.SignedIn(fakeMusicProfile),MusicSignInView(available=false),AccountToken("guest",0,"fake"),{})}}
        try {
            repeat(6){Snapshot.sendApplyNotifications();scene.render(it*16_000_000L).close();yield()}
            val text=scene.renderedText()
            assertFalse("Back" in text,"the title bar's arrow is the way back: $text")
            assertTrue("Sign-in needs Microsoft WebView2" in text&&"How to fix" in text,"one-line notice: $text")
            assertTrue("Sign out" in text&&"YouTube Music connected" in text,"$text")
        } finally { scene.close() }
    }
}
