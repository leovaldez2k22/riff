package com.musicglass.desktop

import androidx.compose.ui.input.key.Key
import com.musicglass.data.EpisodeProgressRepository
import com.musicglass.data.EpisodeProgressRecord
import com.musicglass.data.RadioRoomRecord
import com.musicglass.data.RadioRoomRepository
import com.musicglass.data.Scopes
import com.musicglass.data.SqliteLibraryRepository
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * Wave C (0.50.0 phases 7.1, 7.2, 7.3): the Radio Building, the Podcasts Film Stage and the desktop Theater.
 *
 * The tests are headless on purpose: the floor sorting, the bounded building snapshot, `Your rooms` and
 * `episode_progress` persistence, the storyboard frame maths, the keyboard map, the 3 s auto-hide and the quality
 * flush are all pure or repository-level rules, so they run without Gradle's UI harness and without a window.
 */
class WaveCRadioPodcastsTheaterTest {
    @get:Rule internal val hosts = DesktopHostTestFixture()
    @get:Rule val folder = TemporaryFolder()

    private val lofi = radioChannels.first { it.category == LOFI }

    // ---------------------------------------------------------------- T7.1 Radio Building

    /** Title-based floors: a channel listed under one floor still lands where its own words name it. */
    @Test fun aStationsTitleDecidesItsFloor() {
        assertEquals(JAZZ, radioFloorOf("rainy jazz café radio", lofi))
        assertEquals(SYNTHWAVE, radioFloorOf("synthwave 24/7", lofi))
        assertEquals(HOUSE, radioFloorOf("deep house live", lofi))
        assertEquals(CLASSICAL, radioFloorOf("Chopin at night", lofi))
        assertEquals(NATURE, radioFloorOf("rain on a roof", lofi))
        // A whole channel keeps its own floor whatever the title says.
        val nature = radioChannels.first { it.category == NATURE }
        assertEquals(NATURE, radioFloorOf("lofi beats in a forest", nature))
        // Nothing the words know: the channel's floor.
        assertEquals(LOFI, radioFloorOf("late night studying", lofi))
    }

    /** Every station on a floor, the loudest first; the building keeps the phone's floor order. */
    @Test fun floorsListStationsLoudestFirstInThePhonesOrder() {
        val answers = mapOf(
            lofi.handle to listOf(
                RadioStation("aaaaaaaaaaa", "quiet lofi", lofi.name, lofi.handle, LOFI, 12),
                RadioStation("bbbbbbbbbbb", "loud jazz", lofi.name, lofi.handle, JAZZ, 9_000),
                RadioStation("ccccccccccc", "loud lofi", lofi.name, lofi.handle, LOFI, 1_200),
            ),
        )
        val floors = radioFloors(answers, emptyList(), YOUR_ROOMS)
        assertEquals(listOf(LOFI, JAZZ), floors.map { it.name }, "Your rooms is empty, so the floors keep their order")
        assertEquals(listOf("ccccccccccc", "aaaaaaaaaaa"), floors.first().stations.map { it.id })
        assertEquals(9_000L, floors.last().stations.single().listeners)
    }

    /** `Your rooms` sits above the floors and keeps a station that was restarted under a new id by its words. */
    @Test fun yourRoomsFindsAKeptStationAgainByItsWords() {
        val kept = listOf(RadioRoomRecord(Scopes.GUEST, "oldstation1", "Rainy Jazz 2026", null, 1L))
        val answers = mapOf(lofi.handle to listOf(RadioStation("newstation1", "Rainy Jazz 2027", lofi.name, lofi.handle, JAZZ, 50)))
        val floors = radioFloors(answers, kept, YOUR_ROOMS)
        assertEquals(YOUR_ROOMS, floors.first().name)
        assertEquals("newstation1", floors.first().stations.single().id, "the room came back under the new stream")
    }

    /** The window grid: the first window takes four cells on alternate floors, and every window is placed once. */
    @Test fun windowPlacesAreUniqueAndTheLargestHoldsFourCells() {
        val places = windowPlaces(9, columns = 4, large = true, right = false)
        assertEquals(9, places.size)
        assertEquals(WindowPlace(0, 0, 2, 2), places.first())
        assertEquals(places.size, places.map { it.column to it.row }.distinct().size)
        assertTrue(places.none { it.column in 0..1 && it.row in 0..1 && it !== places.first() })
        assertEquals(WindowPlace(2, 0, 2, 2), windowPlaces(1, 4, large = true, right = true).single())
    }

    /** The cached building: it round-trips, keeps its `at`, and a station the reader cannot trust is dropped. */
    @Test fun theCachedBuildingRoundTripsAndDropsUnplayableRows() {
        val answers = mapOf(lofi.handle to listOf(
            RadioStation("aaaaaaaaaaa", "lofi beats", lofi.name, lofi.handle, LOFI, 4_200),
            RadioStation("bbbbbbbbbbb", "rainy jazz", lofi.name, lofi.handle, JAZZ, 300),
        ))
        val text = writeRadioBuilding(answers, 1_700_000_000_000L)
        val (read, at) = readRadioBuilding(text)
        assertEquals(1_700_000_000_000L, at)
        assertEquals(2, read.getValue(lofi.handle).size)
        assertEquals("lofi beats", read.getValue(lofi.handle).first().title)
        assertEquals(4_200L, read.getValue(lofi.handle).first().listeners)

        // A hand-written payload with a bad id and an unknown floor keeps neither.
        val bad = """{"at":5,"channels":{"${lofi.handle}":[
            {"id":"not-an-id","title":"Bad","floor":"$LOFI","listeners":1},
            {"id":"ccccccccccc","title":"Bad floor","floor":"Attic","listeners":1},
            {"id":"ddddddddddd","title":"Good","floor":"$JAZZ","listeners":9}]}}"""
        val (kept, whenRead) = readRadioBuilding(bad)
        assertEquals(5L, whenRead)
        assertEquals(listOf("ddddddddddd"), kept.getValue(lofi.handle).map { it.id })
    }

    /** The snapshot is bounded (~2 MB against the phone's ~11 MB cold open) however large the answer was. */
    @Test fun theCachedBuildingStaysWithinItsTwoMegabyteBudget() {
        val channels = (1..40).map { RadioChannel(LOFI, "Channel $it", "Channel$it") }
        val answers = channels.associate { channel ->
            channel.handle to (1..400).map { n ->
                RadioStation("%011d".format(n).takeLast(11), "A very long station title $n " + "x".repeat(150),
                    channel.name, channel.handle, LOFI, n.toLong())
            }
        }
        val text = writeRadioBuilding(answers, 7L)
        assertTrue(text.toByteArray(Charsets.UTF_8).size <= MAX_BUILDING_BYTES, "the snapshot is ${text.length} chars")
        val (read, at) = readRadioBuilding(text, channels)
        assertEquals(7L, at)
        assertTrue(read.values.all { it.size <= 24 }, "each channel keeps at most the loudest 24")
        assertEquals(400L, read.getValue("Channel1").first().listeners, "the loudest are the ones kept")
        assertTrue(readRadioBuilding("x".repeat(MAX_BUILDING_BYTES + 1)).first.isEmpty(), "an oversized payload is refused")
    }

    /** `Your rooms` is the Track 2 repository: re-adding refreshes the title and keeps the first-added order. */
    @Test fun radioRoomsPersistThroughTheRepository() {
        val directory = folder.newFolder()
        SqliteLibraryRepository(directory).use { store ->
            val rooms = RadioRoomRepository(store)
            rooms.add(RadioRoomRecord(Scopes.GUEST, "aaaaaaaaaaa", "Lofi Girl", null, 10))
            rooms.add(RadioRoomRecord(Scopes.GUEST, "bbbbbbbbbbb", "Jazz Café", null, 20))
            assertEquals(listOf("aaaaaaaaaaa", "bbbbbbbbbbb"), rooms.list(listOf(Scopes.GUEST)).map { it.handle })
            rooms.add(RadioRoomRecord(Scopes.GUEST, "aaaaaaaaaaa", "Lofi Girl · live", null, 30))
            val back = rooms.list(listOf(Scopes.GUEST))
            assertEquals(listOf("aaaaaaaaaaa", "bbbbbbbbbbb"), back.map { it.handle }, "the first-added order stands")
            assertEquals("Lofi Girl · live", back.first().title, "the newest title wins")
            assertTrue(rooms.contains(listOf(Scopes.GUEST), "aaaaaaaaaaa"))
            rooms.remove(Scopes.GUEST, "aaaaaaaaaaa")
            assertFalse(rooms.contains(listOf(Scopes.GUEST), "aaaaaaaaaaa"))
            assertTrue(rooms.list(listOf(Scopes.LOCAL)).isEmpty(), "another scope keeps its own rooms")
        }
    }

    /** The host's commands write `Your rooms` and a later host reads them back. */
    @Test fun theHostKeepsYourRoomsAcrossARestart() {
        val directory = folder.newFolder()
        val station = RadioStation("aaaaaaaaaaa", "lofi beats", lofi.name, lofi.handle, LOFI, 4_000)
        hosts.create(directory, enableDataLayer = true).use { host ->
            host.awaitIdle().get(60, TimeUnit.SECONDS)
            host.dispatch(DesktopCommand.KeepRadioRoom(station))
            waitUntil(10_000) { host.snapshot.radioRooms.any { it.handle == station.id } }
            assertEquals("lofi beats", host.snapshot.radioRooms.single { it.handle == station.id }.title)
        }
        hosts.create(directory, enableDataLayer = true).use { host ->
            host.awaitIdle().get(60, TimeUnit.SECONDS)
            assertEquals(listOf(station.id), host.snapshot.radioRooms.map { it.handle })
            host.dispatch(DesktopCommand.RemoveRadioRoom(station.id))
            waitUntil(10_000) { host.snapshot.radioRooms.none { it.handle == station.id } }
        }
    }

    /** The LIVE badge's `Go live` is offered only more than 30 s past the station's intentional 30 s offset. */
    @Test fun goLiveNeedsMoreThanThirtySecondsBeyondTheStationOffset() {
        assertFalse(shouldGoLive(0))
        assertFalse(shouldGoLive(LIVE_TARGET_OFFSET_MS), "at the normal live offset")
        assertFalse(shouldGoLive(LIVE_TARGET_OFFSET_MS + GO_LIVE_THRESHOLD_MS), "exactly 30 s further is still fine")
        assertTrue(shouldGoLive(LIVE_TARGET_OFFSET_MS + GO_LIVE_THRESHOLD_MS + 1))
        assertEquals(15_000L, extraBehindLiveMs(45_000))
        assertEquals(0L, extraBehindLiveMs(10_000))
        assertEquals(5_000L, clampLiveSeekMs(5_000, 60_000))
        assertEquals(60_000L, clampLiveSeekMs(99_000, 60_000))
        assertEquals(0L, clampLiveSeekMs(-1, 60_000))
    }

    /** The room's Listen picture drifts at the phone's 0.0425 rad/s and the title strips its decorations. */
    @Test fun theRoomsDriftKeepsThePhonesSpeed() {
        assertEquals(.0425f, RADIO_DRIFT_SPEED)
        assertEquals(.0425f, advanceDriftPhase(0f, 1_000_000_000), 1e-6f)
        assertEquals("lofi beats", radioTitle("🔴 lofi beats #lofi"))
        assertEquals("12K", listenersShort(12_000))
        assertEquals("1.5K", listenersShort(1_500))
        assertEquals("337", listenersShort(337))
        assertEquals(0f, windowDim(50_000), "a very loud station is not dimmed")
        assertTrue(windowDim(1) > windowDim(50_000))
    }

    // ---------------------------------------------------------------- T7.2 Podcasts

    private val episode = Episode("episode0001", "Why we hum", "Night Owls", "MPSPshow0001", null, 3_600, "12K views", "2d ago",
        "Live at 10:30\n00:00 Cold open\n02:30 The first hum\n15:00 Why we hum\n59:59 Credits")

    @Test fun aChaptersTimesAreReadFromTheDescription() {
        val parts = chapters(episode.about, episode.lengthMs)
        assertEquals(listOf(0L, 150_000L, 900_000L, 3_599_000L), parts.map { it.startMs })
        assertEquals(listOf("Cold open", "The first hum", "Why we hum", "Credits"), parts.map { it.title })
        assertTrue(chaptersAreOrdered(parts, episode.lengthMs))
        assertEquals(2, chapterAt(parts, 1_000_000), "15:00 is the third")
        assertEquals(900_000L, chapterFor(parts, 1_000_000)?.startMs)
        assertEquals(3_599_000L, chapterEnd(parts, 2, episode.lengthMs))
        // One time is no chapter list; a lone "live at 10:30" is not one either.
        assertTrue(chapters("00:00 Intro", 60_000).isEmpty())
        assertTrue(chapters("Live at 10:30 today", 3_600_000).isEmpty())
        assertEquals("Cold open", chapters("00:00 Cold open\n05:00 Second", 600_000).first().title, "The words before a lone time are the title")
    }

    @Test fun anEpisodesDescriptionLosesItsChapterList() {
        val parts = chapters(episode.about, episode.lengthMs)
        val about = "Our third season about humming.\n\nChapters:\n00:00 Cold open\n02:30 The first hum"
        assertEquals("Our third season about humming.", aboutWithout(about, chapters(about, 3_600_000)))
        assertEquals(about.trim(), aboutWithout(about, emptyList()), "with no chapters, the whole description stays")
    }

    @Test fun storyboardFrameIndexMathFindsTheSheetAndTheTile() {
        val base = "https://i.ytimg.com/sb/abcdefghijk/storyboard3_L\$L/\$N.jpg?sqp=abc"
        val level = assertNotNull(frameLevels("$base|120#68#100#10#10#1000#M0#sig0|120#68#100#10#10#1000#M1#sig1").firstOrNull())
        assertEquals(10, level.columns)
        assertEquals(1, level.sheets, "100 tiles at 10x10 are one sheet")
        assertEquals(120, level.width)
        // 1000 ms a tile: 0:00 is the first tile; 12.3 s is the 13th, on the first sheet's second row.
        assertEquals(FrameSpot("https://i.ytimg.com/sb/abcdefghijk/storyboard3_L0/M0.jpg?sqp=abc&sigh=sig0", 0, 0), level.at(0, 60_000))
        val at12 = level.at(12_300, 60_000)
        assertEquals("https://i.ytimg.com/sb/abcdefghijk/storyboard3_L0/M0.jpg?sqp=abc&sigh=sig0", at12.sheet)
        assertEquals(120 * 2, at12.x)
        assertEquals(68, at12.y)
        assertEquals(12, level.indexAt(12_300, 60_000))
        assertTrue(frameSpotInside(level, at12, 1200, 680))
        assertFalse(frameSpotInside(level, FrameSpot("s", 1_190, 0), 1200, 680))
        assertEquals(listOf(100), framesOnSheets(level).toList())
    }

    @Test fun aStoryboardSpecIsOnlyReadFromYouTubeAndOtherSpecsAreIgnored() {
        val root = Json.parseToJsonElement("""{"playerStoryboardSpecRenderer":{"spec":"${
            "https://i.ytimg.com/sb/x/storyboard3_L\$L/\$N.jpg|120#68#100#10#10#1000#M0#sig"
        }"}}""").jsonObject
        assertEquals(1, frameLevels(storyboardSpec(root).orEmpty()).size)
        assertNull(storyboardSpec(Json.parseToJsonElement("{}")))
        assertTrue(frameLevels("https://example.com/sb|120#68#100#10#10#1000#M0#sig").isEmpty())
        assertTrue(frameLevels("https://i.ytimg.com/sb/x|broken").isEmpty())
    }

    @Test fun theFilmHasTwentyPicturesAcrossItsLength() {
        assertEquals(20, FILM_FRAMES)
        assertEquals(0, frameAt(0, 1_000_000))
        assertEquals(19, frameAt(1_000_000, 1_000_000))
        assertEquals(0, frameAt(5_000, 0))
        assertTrue(frameMs(0, 1_000_000) < frameMs(19, 1_000_000))
        assertEquals("1:02:03", episodeClock(3_723_000))
        assertEquals("4:05", episodeClock(245_000))
        assertEquals("28 min", episodeSpan(1_680))
        assertEquals("1 h 5 min", episodeSpan(3_900))
        assertEquals("2 h", episodeSpan(7_200))
        assertEquals(1_680, lengthSeconds("28 min"))
        assertEquals(3_900, lengthSeconds("1 hr 5 min"))
        assertNull(lengthSeconds("a while"))
    }

    /** An episode is "Sound only" when its sampled storyboard pictures all but match. */
    @Test fun soundOnlyIsDecidedByWhetherTheSampledFramesMove() {
        val still = intArrayOf(0xFF203040.toInt(), 0xFF203040.toInt())
        val other = intArrayOf(0xFFFF0000.toInt(), 0xFF00FF00.toInt())
        assertTrue(framesStill(listOf(still, still, still)))
        assertTrue(framesStill(listOf(still, still, other)), "one moving pair is tolerated")
        assertFalse(framesStill(listOf(still, other, still)))
        assertFalse(framesStill(listOf(still)), "one picture is not enough to be sure")
        assertEquals(0.0, frameDifference(still, still), 1e-9)
        assertTrue(frameDifference(still, other) > STILL_FRAME_DIFFERENCE)
    }

    @Test fun progressIsSharedAsAPlaceWithAResumePointAndAFinishedFlag() {
        val place = assertNotNull(EpisodeProgressRecord(Scopes.GUEST, episode.id, episode.showId, 600_000, 3_600_000).place())
        assertEquals(600_000L, place.resumeMs)
        assertEquals(1f / 6f, place.part, 1e-4f)
        val early = assertNotNull(EpisodeProgressRecord(Scopes.GUEST, episode.id, null, 5_000, 3_600_000).place())
        assertEquals(0L, early.resumeMs, "the first seconds are a start, not a place to carry on from")
        assertTrue(episodeFinished(3_500_000, 3_600_000))
        assertFalse(episodeFinished(3_000_000, 3_600_000))
        val places = recentPlaces(listOf(
            EpisodeProgressRecord(Scopes.GUEST, episode.id, null, 600_000, 3_600_000, updatedMs = 2),
            EpisodeProgressRecord(Scopes.GUEST, "another0001", null, 120_000, 3_600_000, updatedMs = 1),
        ))
        assertEquals(listOf(episode.id, "another0001"), places.keys.toList())
        assertEquals(1, carryOn(places, listOf(episode)).size)
        assertEquals(episode.id, carryOn(places, listOf(episode)).single().id)
        assertTrue(carryOn(places, listOf(episode.copy(id = "unheard0001"))).isEmpty())
    }

    @Test fun theRulerKeepsTheLongestEpisodesThatFitTheTimeYouHave() {
        val episodes = listOf(episode.copy(id = "e1", seconds = 1_200), episode.copy(id = "e2", seconds = 600),
            episode.copy(id = "e3", seconds = 5_400))
        assertEquals(2, rulerFits(episodes, 25))
        assertEquals(listOf("e1", "e2"), rulerPicks(episodes, 25).map { it.id })
        assertEquals(0, rulerFits(episodes, 5))
        assertEquals(.25f, lengthShare(1_200, 4_800), 1e-6f)
        assertEquals(.04f, lengthShare(0, 4_800), 1e-6f)
    }

    @Test fun theCarouselShowsOneNewestEpisodePerShow() {
        val shows = listOf(episode, episode.copy(id = "episode0002", title = "Older"), episode.copy(id = "episode0003", showId = "MPSPshow0002", show = "Signal"))
        assertEquals(listOf("episode0001", "episode0003"), newestPerShow(shows).map { it.id })
        val cards = listOf(ProviderHomeSection("Latest", listOf(
            episode.card(), episode.copy(id = "episode0004").card(), ProviderHomeCard("A show", "", null, browseId = "MPSPx", kind = CatalogKind.Podcast))))
        assertEquals(listOf("episode0001", "episode0004"), episodeCards(cards).map { it.id })
        assertEquals("https://i.ytimg.com/vi/episode0001/hqdefault.jpg", episode.thumbnail)
    }

    /** The host checkpoints `episode_progress` from the playing episode and clears it with the listening history. */
    @Test fun episodeProgressIsCheckpointedAndClearedWithTheHistory() {
        val directory = folder.newFolder()
        val song = episode.card().song(owner = Scopes.GUEST)
        val initial = HostSnapshot(currentTrack = song, currentEntryId = "ep-1",
            queueEntries = listOf(QueueEntry("ep-1", song)), playbackPositionMs = 600_000L, isPlaying = false)
        val context = HostContext(audioBridge = testAudioBridge(directory), directory = directory,
            executor = java.util.concurrent.Executor { it.run() }, audioExecutor = java.util.concurrent.Executor { it.run() },
            initialState = initial, enableDataLayer = true, lyricsLookup = LocalOnlyTestLyricsLookup)
        try {
            context.awaitIdle().get(60, TimeUnit.SECONDS)
            context.checkpointEpisode(positionMs = 600_000L, force = true)
            // The snapshot's list is read from the repository after the save, so an entry here is a committed row.
            waitUntil(10_000) { context.snapshot.episodeProgress.any { it.episodeId == episode.id } }
            val saved = context.snapshot.episodeProgress.single { it.episodeId == episode.id }
            assertEquals(600_000L, saved.positionMs)
            assertEquals(3_600_000L, saved.durationMs)
            assertFalse(saved.completed)

            // Track 2's HistoryRepository.clear already deletes episode_progress in the same transaction.
            context.dispatch(DesktopCommand.ClearHistory)
            context.awaitIdle().get(60, TimeUnit.SECONDS)
            assertTrue(context.snapshot.episodeProgress.isEmpty(), "the pages' copy is cleared too: ${context.snapshot.episodeProgress}")
        } finally {
            context.close()
        }
        // And the row itself is gone from SQLite, not just hidden from the snapshot.
        SqliteLibraryRepository(File(directory, "library")).use { store ->
            assertNull(EpisodeProgressRepository(store).get(Scopes.GUEST, episode.id))
        }
    }

    // ---------------------------------------------------------------- T7.3 Theater

    @Test fun theTheatersKeyboardIsSpaceLeftRightAndEscape() {
        assertEquals(TheaterAction.PlayPause, theaterAction(Key.Spacebar))
        assertEquals(TheaterAction.PlayPause, theaterAction(Key.Enter))
        assertEquals(TheaterAction.SeekBack, theaterAction(Key.DirectionLeft))
        assertEquals(TheaterAction.SeekForward, theaterAction(Key.DirectionRight))
        assertEquals(TheaterAction.Exit, theaterAction(Key.Escape))
        assertEquals(TheaterAction.ToggleFill, theaterAction(Key.F))
        assertEquals(TheaterAction.ToggleCaptions, theaterAction(Key.C))
        assertEquals(TheaterAction.ToggleSoundOnly, theaterAction(Key.M))
        assertNull(theaterAction(Key.A), "typing elsewhere is never stolen")
        // A double-click on the outer thirds goes back 15 s and on 30 s; the middle only shows the controls.
        assertEquals(-15, theaterSkipAt(10f, 900f))
        assertEquals(30, theaterSkipAt(890f, 900f))
        assertEquals(0, theaterSkipAt(450f, 900f))
        assertEquals(FS_BACK_SECONDS, -theaterSkipAt(10f, 900f))
        assertEquals(FS_FORWARD_SECONDS, theaterSkipAt(890f, 900f))
    }

    @Test fun repeatedDoubleClicksAddUpUntilTheChainWaitEnds() {
        val taps = DoubleTapAccumulator()
        assertEquals(30, taps.tap(forward = true, nowMs = 1_000))
        assertEquals(60, taps.tap(forward = true, nowMs = 1_400))
        assertEquals(-15, taps.tap(forward = false, nowMs = 1_800), "the other side starts again")
        taps.clear()
        assertEquals(30, taps.tap(forward = true, nowMs = 3_000))
        assertEquals(30, taps.tap(forward = true, nowMs = 4_000), "a slow second click is a new skip")
    }

    @Test fun theControlsHideAfterThreeSecondsOfPlayback() {
        val hide = ControlsAutoHide()
        assertTrue(hide.visible)
        hide.interaction(nowMs = 1_000)
        hide.update(nowMs = 3_999, playing = true)
        assertTrue(hide.visible, "not three seconds yet")
        hide.update(nowMs = 4_000, playing = true)
        assertFalse(hide.visible, "three seconds of playback hides them")
        // Paused or scrubbing, they stay; the timer restarts when the hold ends.
        hide.update(nowMs = 5_000, playing = false)
        assertTrue(hide.visible, "a pause holds the controls up")
        hide.update(nowMs = 40_000, playing = true, scrubbing = true)
        assertTrue(hide.visible)
        hide.update(nowMs = 41_000, playing = true)
        assertTrue(hide.visible, "the three seconds restart when the seek ends")
        hide.update(nowMs = 44_000, playing = true)
        assertFalse(hide.visible)
        hide.toggle(nowMs = 50_000)
        assertTrue(hide.visible, "a click brings them back")
        hide.toggle(nowMs = 50_100)
        assertFalse(hide.visible)
    }

    @Test fun listenWatchAndSoundOnlyFollowThePlayersRules() {
        var flushes = 0
        val modes = PlaybackModeController(onFlush = { flushes++ })
        assertEquals(PlaybackMode.Listen, modes.mode)
        modes.start(chosenWatch = true, metered = false, still = false)
        assertEquals(PlaybackMode.Watch, modes.mode)
        modes.start(chosenWatch = true, metered = true, still = false)
        assertEquals(PlaybackMode.Listen, modes.mode, "a metered connection starts in Listen")
        modes.start(chosenWatch = false, metered = false, still = false)
        assertEquals(PlaybackMode.Listen, modes.mode)
        modes.start(chosenWatch = true, metered = false, still = true)
        assertEquals(PlaybackMode.SoundOnly, modes.mode, "a still film says Sound only")
        modes.watchPicture()
        assertEquals(PlaybackMode.SoundOnly, modes.mode, "Sound only cannot become Watch by itself")
        modes.markSoundOnly(); assertEquals(PlaybackMode.SoundOnly, modes.mode)
        modes.failed()
        assertEquals(PlaybackMode.Listen, modes.mode)
        assertEquals(1, modes.failures)
        assertTrue(takesPicture(live = true, music = true))
        assertTrue(takesPicture(live = false, music = false))
        assertFalse(takesPicture(live = false, music = true))
        assertTrue(startsWatching(true, metered = false))
        assertFalse(startsWatching(true, metered = true))
        assertEquals(0, flushes)
    }

    @Test fun aQualityChangeFlushesTheBufferedPictureAtOnce() {
        var flushes = 0
        val modes = PlaybackModeController(quality = VideoQuality.P1080, onFlush = { flushes++ })
        assertEquals(QualitySwitchAction.None, modes.setQuality(VideoQuality.P1080, has = true), "the same quality changes nothing")
        assertEquals(0, flushes)
        // Listening: nothing is flushed, because there is no picture to flush.
        assertEquals(QualitySwitchAction.None, modes.setQuality(VideoQuality.P720, has = true))
        assertEquals(0, flushes)
        modes.watchPicture()
        assertEquals(QualitySwitchAction.ReloadStream, modes.setQuality(VideoQuality.P480, has = true, hls = false))
        assertEquals(1, flushes, "a visible picture flushes its buffer on a progressive stream")
        assertEquals(QualitySwitchAction.FlushSeek, modes.setQuality(VideoQuality.P360, has = true, hls = true))
        assertEquals(2, flushes, "and seeks in place on HLS")
        assertEquals(QualitySwitchAction.None, modes.setQuality(VideoQuality.P144, has = false))
        assertEquals(2, flushes, "a stream with no picture is not flushed")
        assertEquals(VideoQuality.P144, modes.quality)
        assertEquals(QualitySwitchAction.None, qualitySwitchAction(wanted = true, able = true, has = true, qualityChanged = false, hls = true))
        assertEquals(QualitySwitchAction.FlushSeek, qualitySwitchAction(wanted = true, able = true, has = true, qualityChanged = true, hls = true))
        assertEquals(QualitySwitchAction.ReloadStream, qualitySwitchAction(wanted = true, able = true, has = true, qualityChanged = true, hls = false))
        assertEquals(QualitySwitchAction.None, qualitySwitchAction(wanted = false, able = true, has = true, qualityChanged = true, hls = true))
    }

    @Test fun theQualitySettingIs1080pByDefaultAndIsClampedToTheKnownChoices() {
        assertEquals("1080p", DEFAULT_VIDEO_QUALITY_KEY)
        assertEquals(VideoQuality.P1080, DEFAULT_VIDEO_QUALITY)
        assertEquals(VideoQuality.P1080, VideoQuality.of("1080p"))
        assertEquals(VideoQuality.Auto, VideoQuality.of("auto"))
        assertEquals(VideoQuality.P1080, VideoQuality.of("Hologram"))
        assertEquals(7, allowedQualities().size)
        assertEquals(1920 to 1080, effectiveVideoSize(VideoQuality.P1080))
        assertEquals("720p", checkedVideoQuality("720p"))
        assertEquals("720p", checkedVideoQuality("720"))
        assertEquals("1080p", checkedVideoQuality(null))
        // The theater's next-speed and next-sleep buttons wrap through the phone's lists.
        assertEquals(.75f, nextSpeed(.5f))
        assertEquals(.5f, nextSpeed(2f))
        assertEquals(15, nextSleepMinutes(0))
        assertEquals(0, nextSleepMinutes(60))
        assertEquals(30_000L, hoverTime(50f, 100f, 60_000))
        assertEquals(0L, hoverTime(-3f, 100f, 60_000))
        assertEquals(0L, hoverTime(50f, 100f, 0))
    }

    // ---------------------------------------------------------------- helpers

    /** Polls [condition] on a short sleep so an IO write or an actor pass can land; fails after [timeoutMs]. */
    private fun waitUntil(timeoutMs: Long, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) { if (condition()) return; Thread.sleep(25) }
        assertTrue(condition(), "the condition did not hold within $timeoutMs ms")
    }
}
