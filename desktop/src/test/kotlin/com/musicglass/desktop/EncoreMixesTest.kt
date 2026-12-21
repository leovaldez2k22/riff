package com.musicglass.desktop

import com.musicglass.data.*
import com.musicglass.data.encore.*
import org.junit.Test
import org.junit.Before
import org.junit.After
import org.junit.Assert.*
import java.time.*

/** All seven shipped Android cases, on the real desktop history/Encore store. */
class EncoreMixesTest {
    private lateinit var store:SqliteLibraryRepository
    private lateinit var db:EncoreReadDatabase
    private lateinit var history:HistoryRepository
    private lateinit var dir:java.io.File
    private var serial=0
    private val owner=Scopes.GUEST
    @Before fun open(){
        dir=kotlin.io.path.createTempDirectory("riff-mixes-").toFile();store=SqliteLibraryRepository(dir)
        store.setPrivacy(owner,PrivacyPreferences(retentionDays=0));store.setPrivacy(Scopes.LOCAL,PrivacyPreferences(retentionDays=0))
        db=EncoreReadDatabase(store);history=HistoryRepository(store,ZoneOffset.UTC)
    }
    @After fun close(){db.close();store.close();dir.deleteRecursively()}
    private fun id(n:Int)="song%07d".format(n).take(11)
    private fun song(record:TrackRecord)=ProviderHomeCard(record.title,record.artist,record.artworkUrl,videoId=record.id.removePrefix("youtube:")).song(record.scope)
    private fun play(day:LocalDate,hour:Int,song:Int,artist:String,minutes:Long=3,scope:String=owner){
        val at=day.atTime(hour,0).toInstant(ZoneOffset.UTC).toEpochMilli()
        val key="youtube:"+id(song)
        store.upsert(TrackRecord(scope,key,"Song $song",artist,durationMs=240000,sourceKind="youtube"))
        val event="e-${serial++}"
        store.transaction { repeat((minutes*60000/5000).toInt()){part->history.record(ListeningSpan(scope,"$event-$part",event,key,at+part*5000,5000))} }
    }
    private object Plain : MixText {
        override fun onRepeat() = "On repeat"; override fun onRepeatDetail() = ""
        override fun timeOfDay(part: DayPart) = "Your ${part.name}"; override fun timeOfDayDetail() = ""
        override fun heatingUp() = "Heating up"; override fun heatingUpDetail() = ""
        override fun newFinds() = "New finds"; override fun newFindsDetail() = ""
        override fun artist(name: String) = "$name mix"; override fun artistDetail() = ""
        override fun weekday(day: DayOfWeek) = "Your $day"; override fun weekdayDetail() = ""
        override fun season() = "Season throwback"; override fun seasonDetail(from: LocalDate, to: LocalDate) = "$from..$to"
        override fun genre(name: String) = "Your $name"; override fun genreDetail() = ""
    }

    private val today = LocalDate.parse("2026-11-06") // a Friday
    private fun mixes(hour: Int = 9, genres: Map<String, List<String>> = emptyMap(), blocked: Set<String> = emptySet()) =
        EncoreMixer(db, listOf(owner, Scopes.LOCAL), today, hour, ZoneOffset.UTC, { genres }, { neverPlayVideoId(it) in blocked }, {key->listOf(owner,Scopes.LOCAL).firstNotNullOfOrNull{store.get(it,key)}?.let(::song)}, Plain).build()

    @Test fun noHistoryMakesNoMixesAndAFewPlaysAreNotEnough() {
        assertEquals(emptyList<EncoreMix>(), mixes())
        (1..5).forEach { s -> repeat(3) { play(today.minusDays(1), 9, s, "Band") } }
        assertTrue("Five songs are fewer than a mix needs", mixes().none { it.kind == MixKind.OnRepeat })
    }

    @Test fun onRepeatRanksByPlaysAndLeavesOutBlockedSongs() {
        (1..12).forEach { s -> repeat(2 + s) { play(today.minusDays(2), 20, s, "Band $s") } }
        val mix = mixes(blocked = setOf(id(12))).single { it.kind == MixKind.OnRepeat }
        assertEquals(id(11), neverPlayVideoId(mix.tracks.first()))
        assertTrue(mix.tracks.none { neverPlayVideoId(it) == id(12) }); assertEquals(11, mix.tracks.size)
        assertEquals("Deterministic", mix, mixes(blocked = setOf(id(12))).single { it.kind == MixKind.OnRepeat })
    }

    @Test fun timeOfDayTakesOnlyPlaysInThisPartOfTheDay() {
        (1..9).forEach { s -> repeat(2) { play(today.minusDays(3), 7, s, "Morning band") } }
        (20..29).forEach { s -> repeat(2) { play(today.minusDays(3), 22, s, "Night band") } }
        val morning = mixes(hour = 8).single { it.kind == MixKind.TimeOfDay }
        assertEquals("Your Morning", morning.title); assertTrue(morning.tracks.all { it.artist == "Morning band" })
        assertEquals("Your Evening", mixes(hour = 21).single { it.kind == MixKind.TimeOfDay }.title)
        assertNull(mixes(hour = 14).firstOrNull { it.kind == MixKind.TimeOfDay })
    }

    @Test fun heatingUpAndNewFindsFollowTheirRules() {
        // Old favourites played a lot before and the same this week: not heating up.
        (1..9).forEach { s -> (8..34 step 2).forEach { d -> play(today.minusDays(d.toLong()), 12, s, "Old") }; repeat(3) { play(today.minusDays(1), 12, s, "Old") } }
        // New songs, first heard this week, played three times: heating up and new finds.
        (40..48).forEach { s -> repeat(3) { play(today.minusDays(2), 12, s, "New") } }
        val all = mixes()
        assertTrue(all.single { it.kind == MixKind.HeatingUp }.tracks.all { it.artist == "New" })
        assertTrue(all.single { it.kind == MixKind.NewFinds }.tracks.all { it.artist == "New" })
    }

    @Test fun artistWeekdaySeasonAndGenreMixes() {
        // Two credits per song: "Lead & Guest" counts for both, as Encore does.
        (1..10).forEach { s -> repeat(2) { play(today.minusDays(7), 18, s, "Lead & Guest", 10) } }
        (11..20).forEach { s -> repeat(2) { play(today.minusDays(14), 18, s, "Other", 1) } }
        // Last autumn (September to November 2025).
        (30..39).forEach { s -> repeat(2) { play(LocalDate.parse("2025-10-10"), 12, s, "Autumn") } }
        val all = mixes(genres = mapOf("Lead" to listOf("jazz"), "Guest" to listOf("jazz"), "Other" to listOf("rock")))
        val artists = all.filter { it.kind == MixKind.Artist }.map { it.title }
        assertEquals("Ties go by name", listOf("Guest mix", "Lead mix", "Other mix"), artists)
        val friday = all.single { it.kind == MixKind.Weekday }
        assertEquals("Your FRIDAY", friday.title); assertEquals(20, friday.tracks.size)
        val season = all.single { it.kind == MixKind.Season }
        assertEquals("2025-09-01..2025-11-30", season.detail); assertTrue(season.tracks.all { it.artist == "Autumn" })
        assertEquals(listOf("Your jazz", "Your rock"), all.filter { it.kind == MixKind.Genre }.map { it.title })
        assertTrue("Genres off: no genre mixes", mixes().none { it.kind == MixKind.Genre })
    }

    @Test fun seasonsAndDayParts() {
        assertEquals(LocalDate.parse("2025-12-01"), seasonStart(LocalDate.parse("2026-02-28")))
        assertEquals(LocalDate.parse("2026-12-01"), seasonStart(LocalDate.parse("2026-12-31")))
        assertEquals(LocalDate.parse("2026-03-01"), seasonStart(LocalDate.parse("2026-05-31")))
        assertEquals(LocalDate.parse("2026-09-01"), seasonStart(LocalDate.parse("2026-11-08")))
        assertEquals(DayPart.Night, DayPart.of(4)); assertEquals(DayPart.Morning, DayPart.of(5)); assertEquals(DayPart.Evening, DayPart.of(23))
    }

    private fun key(day:LocalDate=today,part:DayPart=DayPart.Morning,zone:ZoneId=ZoneOffset.UTC,start:LocalDate?=today.minusDays(3),scope:String=owner,genres:Boolean=false,epoch:Long=0,plays:Long=0)=EncoreMixKey(listOf(scope),day,part,zone,start,genres,listOf(epoch),emptyList(),plays)
    @Test fun theCacheIsKeyedByOwnerDayPartAndHistory(){
        val cache=EncoreMixCache();val a=key();cache.put(a,emptyList());assertNotNull(cache.get(a))
        assertNull(cache.get(key(start=null)));assertNull(cache.get(key(scope=Scopes.LOCAL)));assertNull(cache.get(key(day=today.plusDays(1))))
        assertNull(cache.get(key(plays=1)))
        cache.clear();assertNull(cache.get(a))
    }
    @Test fun midnightTimezoneDayPartGenresAndClearRebuildButSecondOpenUsesCache(){
        val cache=EncoreMixCache();var builds=0
        fun load(k:EncoreMixKey)=cache.load(k){builds++;emptyList()}
        load(key());load(key());assertEquals(1,builds)
        load(key(day=today.plusDays(1)));assertEquals(2,builds)
        load(key(zone=ZoneId.of("Asia/Kolkata")));assertEquals(3,builds)
        load(key(part=DayPart.Evening));assertEquals(4,builds)
        load(key(genres=true));assertEquals(5,builds)
        load(key(epoch=1));assertEquals(6,builds)
        load(key(plays=16));assertEquals(7,builds)
    }
    @Test fun limitsDuplicatesScopesAndReadOnlyState(){
        (1..60).forEach{s->repeat(2){play(today,9,s,"Band")}}
        val before=store.revisions.value
        val repeat=mixes().single{it.kind==MixKind.OnRepeat};assertEquals(50,repeat.tracks.size)
        assertEquals(before,store.revisions.value)
        val blocked=(1..53).map(::id).toSet();assertTrue(mixes(blocked=blocked).isEmpty())
        val other=musicScopeFor("other-owner")
        store.setPrivacy(other,PrivacyPreferences(retentionDays=0));(80..90).forEach{s->repeat(5){play(today,9,s,"Other owner",scope=other)}}
        assertTrue(mixes().flatMap{it.tracks}.none{it.artist=="Other owner"})
    }
    @Test fun clearDuringBuildDoesNotRepopulateTheCache(){
        val cache=EncoreMixCache();cache.load(key()){cache.clear();emptyList()}
        assertNull(cache.get(key()))
    }

}
