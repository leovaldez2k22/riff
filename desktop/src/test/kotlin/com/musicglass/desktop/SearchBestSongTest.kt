package com.musicglass.desktop

import org.junit.Test
import kotlin.test.*

/** The phone's SearchBestSongTest (1.0): the answer for everything and the Songs answer are read as one. */
class SearchBestSongTest {
    private fun song(id:String,title:String,by:String)=ProviderHomeCard(title,by,null,videoId=id)
    private fun artist(name:String)=ProviderHomeCard(name,"Artist",null,browseId="UC$name",kind=CatalogKind.Artist)
    private val stars=song("ats","All the Stars","Kendrick Lamar & SZA")
    private val cover=song("cover","All the Stars (cover)","Someone")
    private fun ids(cards:List<ProviderHomeCard>)=cards.map{it.videoId}

    @Test fun theSongMissingFromAllGoesFirst()=assertEquals(listOf("ats","cover","x"),ids(searchTogether(listOf(cover,song("x","Stars","Other")),listOf(stars),"all the stars")))
    @Test fun aSongFurtherDownMovesUpAndIsNotShownTwice()=assertEquals(listOf("ats","cover"),ids(searchTogether(listOf(cover,stars),listOf(stars),"all the stars")))
    @Test fun theArtistInTheQueryCounts()=
        assertEquals("abba",searchTogether(listOf(artist("ABBA")),listOf(song("abba","Slipping Through My Fingers","ABBA")),"slipping through my fingers abba").first().videoId)
    @Test fun anArtistThatIsExactlyTheQueryKeepsTheTop() {
        val merged=searchTogether(listOf(artist("ABBA"),song("w","Waterloo","ABBA")),listOf(song("d","Dancing Queen ABBA","ABBA")),"abba")
        assertEquals(listOf("ABBA","Dancing Queen ABBA","Waterloo"),merged.map{it.title})
    }
    @Test fun nothingToChangeGivesTheSameList() {
        val all=listOf(cover);assertSame(all,searchTogether(all,listOf(song("n","Something Else","Other")),"all the stars"))
        val good=listOf(stars,cover);assertSame(good,searchTogether(good,listOf(stars),"all the stars"))
    }

    // ---- YouTube Music's own answers of 22 December 2026, signed out

    private val real by lazy{javaClass.getResource("/search/real-answers.tsv")!!.readText().trim().lines().map{it.trimEnd('\r').split('\t')}}
    private fun answer(query:String,part:String)=real.filter{it[0]==query&&it[1]==part}.map{row->
        val kind=row[2];val song=kind=="Song"||kind=="Video"
        ProviderHomeCard(row[3],row[4],null,videoId=row[5].takeIf{song},browseId=row[5].takeUnless{song},kind=if(song)CatalogKind.Song else CatalogKind.valueOf(kind),musicVideo=kind=="Video")}
    private fun together(query:String,mine:Set<String> = emptySet(),known:Set<String> = emptySet())=searchTogether(answer(query,"all"),answer(query,"songs"),query,mine,known)

    @Test fun everySongOfTheNameIsAmongTheSongsShown() {
        val cards=together("everything is romantic")
        assertEquals("Orchestra Club",cards.first().subtitle)
        assertTrue(searchSongCards(cards).drop(1).take(6).any{it.title=="Everything is romantic"&&it.subtitle=="Charli xcx"},"${searchSongCards(cards).take(7).map{it.subtitle}}")
        assertTrue(alsoCalled(cards.first(),cards).any{it.subtitle=="Charli xcx"})
    }
    @Test fun anArtistYouListenToComesFirstAndASongYouKnowBeforeThat() {
        val best=together("everything is romantic",setOf("charli xcx")).first()
        assertEquals("Charli xcx",best.subtitle);assertEquals("everything is romantic",searchNameKey(best.title))
        assertEquals("suLX95HgdSM",together("everything is romantic",setOf("charli xcx"),setOf("suLX95HgdSM")).first().videoId)
    }
    @Test fun afterDarkIsMrKittysAlsoWhenANamesakeStandsOnTop() {
        assertEquals("Mr.Kitty",together("after dark").first().subtitle)
        val all=listOf(song("other","After Dark","Someone Else"))+answer("after dark","all").filterNot{it.subtitle=="Mr.Kitty"}
        assertTrue(searchTogether(all,answer("after dark","songs"),"after dark").take(3).any{it.subtitle=="Mr.Kitty"})
    }
    @Test fun aNamedArtistStaysOnTopEvenByHalfTheName()=listOf("taylor swift" to "Taylor Swift","taylor" to "Taylor Swift","weeknd" to "The Weeknd").forEach{(query,name)->
        val first=together(query).first();assertEquals(CatalogKind.Artist,first.kind,query);assertEquals(name,first.title)}
    @Test fun nothingIsLostOrShownTwice()=real.map{it[0]}.distinct().forEach{query->
        val keys=together(query).map{it.key()};assertEquals(keys.distinct(),keys,query)
        assertTrue(keys.containsAll(answer(query,"all").map{it.key()}),query)}
    @Test fun aSongComesBeforeItsVersionsAndGuestsAreNoVersion() {
        val all=listOf(song("live","Hello (Live)","A"),song("feat","Hello (feat. B)","C"),song("own","Hello","D"))
        assertEquals(listOf("feat","own","live"),ids(searchTogether(all,emptyList(),"hello")))
    }
    @Test fun namesAreComparedWithoutVersionsAndAccentsButKeepEveryScript() {
        listOf("Hello","hello","Hello (Live at the Royal Albert Hall)","Hello [Remastered]","Hello - 2011 Remaster","Hélló!","Hello（ライブ）").forEach{assertEquals("hello",searchNameKey(it),it)}
        assertEquals("anti hero",searchNameKey("Anti-Hero"));assertEquals("(I Can't Get No) Satisfaction",bareName("(I Can't Get No) Satisfaction"))
        assertNotEquals(searchNameKey("かき"),searchNameKey("がき"));assertEquals("привет",searchNameKey("Привет!"))
    }

    // ---- songs that exist only as videos

    @Test fun aVideoStandsInOnlyForASongThatIsMissing() {
        val clip=song("clip","Unreleased Thing","Someone").copy(musicVideo=true);val near=song("near","Another Thing","Someone")
        val cards=listOf(near,clip);assertEquals(setOf("clip"),songsOnlyAsVideos(cards,"unreleased thing"))
        assertEquals(listOf("near","clip"),ids(searchSongCards(cards,setOf("clip"))));assertEquals(listOf("near"),ids(searchSongCards(cards)))
        assertTrue(searchShelfBlocks(cards,null,setOf("clip")).none{it.label=="Videos"},"it is not shown twice")
        assertTrue(songsOnlyAsVideos(listOf(song("real","Unreleased Thing","Someone"),clip),"unreleased thing").isEmpty(),"the song itself is there")
        assertTrue(songsOnlyAsVideos(listOf(artist("Someone"),clip),"someone").isEmpty(),"an artist was meant")
    }
}
