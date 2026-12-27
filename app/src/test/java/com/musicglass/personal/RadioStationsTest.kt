package com.musicglass.personal

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** 0.46.0, item 6: which floor a stream is on, how many a channel may have, what is dark, and a station that started again. */
@RunWith(RobolectricTestRunner::class)
class RadioStationsTest {
    @get:Rule val folder = TemporaryFolder()
    private val lofiGirl = radioChannels.first { it.handle == "LofiGirl" }; private val noise = radioChannels.first { it.handle == "RelaxingWhiteNoise" }
    private fun card(title: String, watching: Long, id: String = "v" + (title + watching).hashCode().toUInt().toString(36)) = ProviderHomeCard(title, "", null, videoId = id.padEnd(11, '0').take(11), kind = CatalogKind.Live, facts = CardFacts("$watching watching", watching))
    private fun floor(title: String, channel: RadioChannel = lofiGirl) = radioFloorOf(title, channel)

    /** Titles that were on air on 4 December 2026. */
    @Test fun aStreamIsSortedByItsOwnTitle() {
        listOf("lofi hip hop radio 📚 beats to relax/study to" to LOFI, "christmas lofi radio 🎄 cozy ambience to relax to" to LOFI, "jazz lofi radio 🎷 beats to chill/study to" to JAZZ, "lofi house radio 🌅  lounge music to vibe/chill to" to HOUSE,
            "synthwave radio 🌌 beats to chill/game to" to SYNTHWAVE, "classical music radio 🎻 relaxing songs to read/study to" to CLASSICAL, "relaxing piano radio 🎹 calm music to focus to" to CLASSICAL, "gentle rain ambience 🌧 cozy sound to chill to" to NATURE,
            "sleep ambient music 💤 relaxing radio to fall asleep to" to SLEEP, "dark ambient radio 🌃 music to escape/dream to" to SLEEP, "Study With Me 📚 Pomodoro" to LOFI).forEach { (title, floor) -> assertEquals(title, floor, floor(title)) }
        val cafe = radioChannels.first { it.handle == "CafeMusicBGMchannel" }
        assertEquals("piano in a jazz title is jazz", JAZZ, floor("Relaxing Jazz Piano Radio - Slow Jazz Music - 24/7 Live Stream", cafe))
        assertEquals("a word inside another is none", LOFI, floor("training beats"))
    }
    @Test fun someChannelsAreOfOneKindWhateverTheySay() {
        assertEquals(NATURE, floor("White Noise for Babies | Sleep Sounds for Baby Colic Relief", noise))
        assertEquals(WORLD, floor("Cafe De Anatolia • Ethno World | Best Ethnic Deep House Music", radioChannels.first { it.handle == "CafeDeAnatolia" }))
        assertEquals(INDIAN, floor("Raagam 24x7 - Indian Classical Music Channel", radioChannels.first { it.handle == "akashvaniair" }))
        assertEquals(NEWS, floor("LIVE: House debates the bill", radioChannels.first { it.handle == "NDTV" }))
    }
    @Test fun aTitleLosesItsLittlePictures() {
        assertEquals("lofi hip hop radio beats to relax/study to", radioTitle("lofi hip hop radio 📚 beats to relax/study to"))
        assertEquals("Al Jazeera English | Live", radioTitle("🔴 Al Jazeera English | Live")); assertEquals("chill music", radioTitle("chill music #lofi #study")); assertEquals("🎄", radioTitle("🎄"))
    }
    @Test fun aChannelHasAFewWindowsOnEachFloorAndTheLoudestFirst() {
        val many = (1..22L).map { card("lofi hip hop radio $it", it * 10) } + card("synthwave radio", 5)
        val taken = radioStations(many, lofiGirl)
        assertEquals(listOf(220L, 210L, 200L), taken.filter { it.category == LOFI }.map { it.listeners }); assertEquals(1, taken.count { it.category == SYNTHWAVE })
        assertEquals(2, radioStations((1..30L).map { card("White noise $it", it) }, noise).size)
        assertTrue("an old recording is no station", radioStations(listOf(card("lofi", 3).copy(kind = CatalogKind.Song)), lofiGirl).isEmpty())
    }
    @Test fun theListIsOfTenKindsEachChannelOnce() {
        assertEquals(radioCategories, radioChannels.map { it.category }.distinct().sortedBy(radioCategories::indexOf)); assertEquals(radioChannels.size, radioChannels.map { it.handle.lowercase() }.toSet().size)
    }
    /** Asked by its id, a channel answers in an eighth of its page. */
    @Test fun eachChannelCanBeAskedByItsId() {
        assertEquals(radioChannels.size, radioChannels.map { it.id }.filter { Regex("UC[A-Za-z0-9_-]{22}").matches(it) }.toSet().size)
        assertTrue(channelStreamsBody("UCSJ4gkVC6NrvII8umztf0Ow").toString().startsWith("{\"browseId\":\"UCSJ4gkVC6NrvII8umztf0Ow\",\"params\""))
    }
    @Test fun aFloorKnowsWhoIsOffAir() {
        val channels = listOf(lofiGirl, radioChannels.first { it.handle == "CollegeMusic" }, noise)
        val floors = radioFloors(mapOf("LofiGirl" to radioStations(listOf(card("lofi", 12)), lofiGirl), "CollegeMusic" to emptyList()), emptyList(), "Yours", channels)
        assertEquals(listOf(LOFI), floors.map { it.name }); assertEquals(listOf("College Music"), floors[0].dark.map { it.name })
        assertTrue("a channel that has not answered is neither lit nor dark", radioFloors(emptyMap(), emptyList(), "Yours", channels).isEmpty())
    }
    @Test fun aKeptStationIsFoundAgainUnderANewId() {
        val old = RadioStation("old00000000", "Chill House 2026 • Radio 24/7", "ChillYourMind", "ChillYourMind", HOUSE)
        val again = old.copy(id = "new00000000", title = "Chill House 2027 • Radio 24/7"); val other = old.copy(id = "oth00000000", title = "Chillout Lounge")
        assertEquals(again, stationFor(old.kept(), listOf(other, again))); assertTrue(keeps(listOf(old.kept()), again)); assertFalse(keeps(listOf(old.kept()), other))
        val floors = radioFloors(mapOf("ChillYourMind" to listOf(again)), listOf(old.kept()), "Yours")
        assertEquals("Yours", floors[0].name); assertEquals(listOf(again), floors[0].stations)
        val dark = radioFloors(mapOf("ChillYourMind" to listOf(other)), listOf(old.kept()), "Yours")[0]
        assertTrue(dark.stations.isEmpty()); assertEquals(listOf(old.title), dark.dark.map { it.name })
    }
    @Test fun countsAreShortAndQuietStationsDarker() {
        assertEquals(listOf("6", "337", "1K", "1.5K", "8.7K", "12K"), listOf(6L, 337, 1000, 1500, 8700, 12_000).map(::listenersShort))
        assertTrue(windowDim(5) > windowDim(500)); assertTrue(windowDim(500) > windowDim(12_000)); assertEquals(0f, windowDim(100_000))
    }
    @Test fun theLargeWindowTakesFourPlacesAndTheOthersFillUp() {
        assertEquals(listOf(WindowPlace(0, 0, 2, 2), WindowPlace(2, 0), WindowPlace(2, 1), WindowPlace(0, 2)), windowPlaces(4, 3, large = true, right = false))
        assertEquals(listOf(WindowPlace(1, 0, 2, 2), WindowPlace(0, 0), WindowPlace(0, 1)), windowPlaces(3, 3, large = true, right = true))
        assertEquals(listOf(WindowPlace(0, 0), WindowPlace(1, 0)), windowPlaces(2, 3, large = false, right = false))
    }
    @Test fun theSkyFollowsTheClock() { assertEquals(listOf(RadioSky.Night, RadioSky.Dusk, RadioSky.Day, RadioSky.Dusk, RadioSky.Night), listOf(2, 6, 12, 18, 22).map(::radioSky)) }

    @Test fun theLastBuildingIsThereAtOnceAndAFailingChannelKeepsWhatItHad() = runBlocking {
        val file = folder.newFile(); val channels = listOf(lofiGirl, noise); var clock = 1_000_000L; var asked = 0; var down = setOf<String>()
        val ask: suspend (RadioChannel) -> List<ProviderHomeCard>? = { asked++; if (it.handle in down) null else listOf(card("sound of ${it.name}", 40)) }
        RadioDirectory(file, channels, { clock }, ask).load(); assertEquals(2, asked)
        val second = RadioDirectory(file, channels, { clock }, ask); second.load(); assertEquals("ten minutes have not passed", 2, asked); assertEquals(setOf("LofiGirl", "RelaxingWhiteNoise"), second.answers.keys.toSet())
        clock += RadioDirectory.FRESH_MS + 1; down = setOf("LofiGirl"); second.load(); assertEquals(4, asked); assertEquals(1, second.answers["LofiGirl"]!!.size); assertFalse(second.failed)
    }
    /** The channels may answer on several threads at once: none is lost, and the list told from is not changed while it is read. */
    @Test fun channelsThatAnswerAllAtOnceAreAllThere() = runBlocking {
        repeat(40) {
            val directory = RadioDirectory(java.io.File(folder.root, "at-once-$it"), radioChannels, { 5 }) { emptyList() }
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { directory.load() }
            assertEquals(radioChannels.map { c -> c.handle }.toSet(), directory.answers.keys.toSet()); assertFalse(directory.busy)
        }
    }
    @Test fun withNothingReachedAndNothingOlderItHasFailed() = runBlocking {
        val directory = RadioDirectory(folder.newFile(), listOf(lofiGirl, noise), { 5 }) { null }
        directory.load(); assertTrue(directory.failed); assertFalse(directory.busy); assertTrue(directory.answers.isEmpty())
    }
    @Test fun keptRoomsBelongToTheAccount() {
        val context = ApplicationProvider.getApplicationContext<Context>(); var who = "a"; val rooms = KeptRooms(context) { who }; val station = RadioStation("one00000000", "lofi", "Lofi Girl", "LofiGirl", LOFI)
        assertTrue(rooms.toggle(station)); who = "b"; assertTrue(rooms.rooms.isEmpty()); who = "a"
        assertEquals(listOf(station.kept()), KeptRooms(context) { who }.rooms); assertFalse(rooms.toggle(station)); assertTrue(rooms.rooms.isEmpty())
    }
    @Test fun howManyListenIsReadFromAChannelsPage() {
        val page = """{"lockupViewModel":{"contentId":"video000001","metadata":{"lockupMetadataViewModel":{"title":{"content":"lofi"},"metadata":{"contentMetadataViewModel":{"metadataRows":[{"metadataParts":[{"text":{"content":"4.8K watching"}}]}]}}}},"contentImage":{"thumbnailViewModel":{"overlays":[{"badge":{"text":"LIVE","badgeStyle":"THUMBNAIL_OVERLAY_BADGE_STYLE_LIVE"}}]}}}}"""
        val card = parseCatalogCards(Json.parseToJsonElement(page)).single(); assertEquals(CatalogKind.Live, card.kind); assertEquals(4800L, card.facts?.number)
    }
    @Test fun aStationFromOutsideTheBuildingStandsBeforeIt() {
        val a = RadioStation("a", "a", "", "", LOFI); val b = a.copy(id = "b"); assertEquals(listOf(a, b), roomOrder(listOf(a, b), b)); assertEquals(listOf(b, a), roomOrder(listOf(a), b))
    }
}
