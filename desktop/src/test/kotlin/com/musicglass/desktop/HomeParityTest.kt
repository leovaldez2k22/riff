package com.musicglass.desktop

import org.junit.Test
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import kotlin.test.*
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import com.musicglass.data.PageState
import java.util.concurrent.atomic.AtomicBoolean
import java.io.ByteArrayOutputStream
import java.awt.image.BufferedImage
import javax.imageio.ImageIO

class HomeParityTest {
    @get:Rule internal val hosts=DesktopHostTestFixture()
    @get:Rule val temporary=TemporaryFolder()
    private val payload="""{"musicCarouselShelfRenderer":{"header":{"musicCarouselShelfBasicHeaderRenderer":{"title":{"simpleText":"Listen again"},"moreContentButton":{"buttonRenderer":{"navigationEndpoint":{"browseEndpoint":{"browseId":"VLactual","params":"albums"}}}}}},"contents":[{"musicTwoRowItemRenderer":{"title":{"simpleText":"Actual row"},"navigationEndpoint":{"watchEndpoint":{"videoId":"aaaaaaaaaaa"}}}}]},"chipCloudChipRenderer":{"text":{"simpleText":"Focus"},"navigationEndpoint":{"browseEndpoint":{"browseId":"FEmusic_moods_and_genres","params":"focus"}}}}"""
    private fun waitFor(condition:()->Boolean) {
        val deadline=System.nanoTime()+5_000_000_000
        while(!condition()){check(System.nanoTime()<deadline){"Timed out waiting for Home state"};Thread.sleep(5)}
    }
    @Test fun shelvesKeepTitlesRealEndpointsMoodsAndDistinctPagination() {
        val page=parseDesktopCatalogPage(Json.parseToJsonElement(payload))
        assertEquals("Listen again",page.sections.single().title)
        assertEquals("aaaaaaaaaaa",page.sections.single().cards.single().videoId)
        assertEquals(ProviderMoreEndpoint("VLactual","albums"),page.sections.single().more)
        assertEquals(HomeMood("Focus","FEmusic_moods_and_genres","focus"),page.moods.single())
        assertEquals(page.sections,mergeHomeSections(page.sections,page.sections))
    }
    @Test fun homeKeepsEveryNavigableProviderCategoryInProviderOrder() {
        val labels=listOf("All","Music","Videos","Podcasts","Focus","New releases")
        val root=buildJsonObject {
            put("contents",buildJsonArray {
                labels.forEachIndexed { index,label->add(buildJsonObject {
                    put("chipCloudChipRenderer",buildJsonObject {
                        put("text",buildJsonObject{put("simpleText",label)})
                        put("navigationEndpoint",buildJsonObject {
                            put("browseEndpoint",buildJsonObject{put("browseId","FEmusic_home");put("params","category-$index")})
                        })
                    })
                }) }
            })
        }
        val categories=parseHomeMoods(root)
        assertEquals(labels.drop(1),categories.map{it.title})
        assertEquals(listOf("category-1","category-2","category-3","category-4","category-5"),categories.map{it.params})
    }

    /** Android PageMemoryCache: Home's feed belongs to a 06:00-18:00 or 18:00-06:00 window, and the next one starts on time. */
    @Test fun homeFeedWindowsTurnOverAtSixAndEighteen() {
        val zone=java.time.ZoneId.of("Asia/Kolkata")
        fun at(day:Int,hour:Int,minute:Int=0)=java.time.ZonedDateTime.of(2026,11,day,hour,minute,0,0,zone)
        assertEquals(at(22,6).toInstant(),feedWindow(at(22,6)))
        assertEquals(at(22,6).toInstant(),feedWindow(at(22,17,59)))
        assertEquals(at(22,18).toInstant(),feedWindow(at(22,23,30)))
        assertEquals(at(21,18).toInstant(),feedWindow(at(22,3)),"before 06:00 is still the evening before")
        assertEquals(at(22,6).toInstant(),nextFeedRefresh(at(22,3)))
        assertEquals(at(22,18).toInstant(),nextFeedRefresh(at(22,9)))
        assertEquals(at(23,6).toInstant(),nextFeedRefresh(at(22,18)))
        assertNotEquals(feedWindow(at(22,17,59)),feedWindow(at(22,18)),"18:00 starts a new window")
    }

    @Test fun aFilteredResponseDoesNotRemoveOtherHomeCategories() {
        val categories=listOf(HomeMood("Music","FEmusic_home","music"),HomeMood("Podcasts","FEmusic_home","podcasts"))
        val original=parseDesktopCatalogPage(Json.parseToJsonElement(payload))
        val host=hosts.create(catalogGateway={command->
            original.copy(moods=if(command.params==null)categories else listOf(categories[1]))
        },enableDataLayer=true)
        host.dispatch(DesktopCommand.LoadHome())
        waitFor{host.state.value.homeFeed is PageState.Ready}
        assertEquals(categories,host.state.value.homeMoods)
        host.dispatch(DesktopCommand.SelectHomeMood(categories[1]))
        waitFor{host.state.value.homeMood==categories[1]&&host.state.value.homeFeed is PageState.Ready}
        assertEquals(categories,host.state.value.homeMoods)
    }

    @Test fun speedDialExcludesPodcastsPreservesPinsAndDropsSensitiveFields() {
        val song=ProviderHomeCard("Song","Artist",null,videoId="aaaaaaaaaaa",notInterestedToken="private",setVideoId="account-entry")
        val podcast=song.copy(title="Podcast",videoId="bbbbbbbbbbb",kind=CatalogKind.Episode)
        val shelves=listOf(ProviderHomeSection("Listen again",listOf(song,podcast)))
        assertEquals(listOf(song),homeSpeedDialCandidates(emptyList(),shelves))
        val pinned=ProviderHomeCard("Collection","",null,browseId="VLactual",kind=CatalogKind.Playlist)
        assertEquals(listOf(pinned,song),withSpeedDialPins(listOf(pinned),listOf(song,pinned)))
        val encoded=encodeSpeedDialPins(listOf(song,pinned))
        assertFalse(encoded.toString().contains("private"));assertFalse(encoded.toString().contains("account-entry"))
        assertEquals(listOf("aaaaaaaaaaa","VLactual"),decodeSpeedDialPins(encoded).map{it.key()})
    }
    /** Owner, 11 December 2026: Home is fetched again in place when the window returns 30 minutes or more after its last fetch. */
    @Test fun homeRefreshesInPlaceWhenTheWindowReturnsAfterHalfAnHour() {
        val calls=java.util.concurrent.atomic.AtomicInteger();val fail=AtomicBoolean(false)
        val entered=java.util.concurrent.CountDownLatch(1);val release=java.util.concurrent.CountDownLatch(1)
        fun page(title:String)=DesktopCatalogPage(emptyList(),null,sections=listOf(ProviderHomeSection(title,listOf(ProviderHomeCard("Song","Artist",null,videoId="aaaaaaaaaaa")))))
        val host=hosts.create(catalogGateway={
            when(calls.incrementAndGet()){
                1->page("First")
                2->{entered.countDown();release.await(10,java.util.concurrent.TimeUnit.SECONDS);page("Second")}
                else->if(fail.get())throw java.io.IOException("offline") else page("Third")
            }
        })
        fun shown()=(host.state.value.homeFeed as? PageState.Ready)?.items?.firstOrNull()?.title
        host.dispatch(DesktopCommand.LoadHome());waitFor{shown()=="First"}
        val start=System.currentTimeMillis()
        host.refreshHomeOnReturn(start+29*60_000L);Thread.sleep(200)
        assertEquals(1,calls.get(),"Within half an hour of the last fetch Home is left as it is")
        host.refreshHomeOnReturn(start+31*60_000L)
        assertTrue(entered.await(10,java.util.concurrent.TimeUnit.SECONDS))
        assertEquals("First",shown(),"The shown feed stays while the new one is fetched")
        release.countDown();waitFor{shown()=="Second"}
        assertEquals(false,(host.state.value.homeFeed as PageState.Ready).cached)
        // The feed is shown a moment before its fetch has ended, and a return in that moment is rightly left alone: ask again.
        fail.set(true);waitFor{host.refreshHomeOnReturn(System.currentTimeMillis()+31*60_000L);calls.get()>=3};Thread.sleep(200)
        assertEquals("Second",shown(),"A failed refresh keeps the shown feed");assertEquals(false,(host.state.value.homeFeed as PageState.Ready).cached)
    }
    @Test fun podcastsAndRadioRefreshInPlaceWhenWindowReturnsAfterHalfAnHour() {
        val calls=java.util.concurrent.atomic.AtomicInteger()
        fun page(title:String)=DesktopCatalogPage(emptyList(),null,sections=listOf(ProviderHomeSection(title,listOf(ProviderHomeCard("Episode","Show",null,videoId="aaaaaaaaaaa",kind=CatalogKind.Episode)))))
        val host=hosts.create(catalogGateway={
            when(calls.incrementAndGet()){
                1->page("First")
                else->page("Second")
            }
        })
        fun shown()=(host.state.value.podcastFeed as? PageState.Ready)?.items?.firstOrNull()?.title
        host.dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Podcasts))
        waitFor{shown()=="First"}
        val start=System.currentTimeMillis()
        host.refreshHomeOnReturn(start+20*60_000L);Thread.sleep(150)
        assertEquals(1,calls.get(),"Within half an hour of the last fetch Podcasts stays as it is")
        host.refreshHomeOnReturn(start+31*60_000L)
        waitFor{shown()=="Second"}
        assertEquals(2,calls.get(),"Returning after half an hour refreshes Podcasts in place")
    }
    @Test fun homeFallsBackToItsActualCachedPayloadAndPinsSurviveRestart() {
        val directory=temporary.newFolder();val offline=AtomicBoolean(false)
        val host=hosts.create(directory,catalogGateway={if(offline.get())throw java.io.IOException("offline") else parseDesktopCatalogPage(Json.parseToJsonElement(payload))},enableDataLayer=true)
        host.dispatch(DesktopCommand.LoadHome());waitFor{host.state.value.homeFeed is PageState.Ready}
        offline.set(true);host.dispatch(DesktopCommand.LoadHome());waitFor{(host.state.value.homeFeed as? PageState.Ready)?.cached==true}
        val card=ProviderHomeCard("Pinned","",null,browseId="VLactual",kind=CatalogKind.Playlist)
        host.dispatch(DesktopCommand.PinHomeCard(card,true));host.close()
        val reopened=hosts.create(directory)
        assertEquals(listOf("VLactual"),reopened.state.value.speedDialPins.map{it.key()})
    }
    @Test fun dailyPhotosKeepTheirImageAndAttributionTogetherAcrossFailure()=runBlocking {
        val directory=temporary.newFolder();var day="2026-11-08";var now=0L;var fail=false;var author="First";var id="aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa"
        val image=BufferedImage(1000,600,BufferedImage.TYPE_INT_RGB);val encoded=ByteArrayOutputStream().also{ImageIO.write(image,"jpg",it)}.toByteArray()
        val repository=DailyMoodPhotos(directory,{day},{now},{_,picture->
            if(picture)encoded else """{"results":[{"id":"$id","title":"Landscape photograph","license":"by","license_version":"4.0","width":1000,"height":600,"url":"https://upload.wikimedia.org/test.jpg","creator":"$author","foreign_landing_url":"https://commons.wikimedia.org/wiki/Example","license_url":"https://creativecommons.org/licenses/by/4.0/"}]}""".toByteArray()
        },{if(fail)throw java.io.IOException("metadata unavailable")})
        val first=assertNotNull(repository.obtain("Focus"));assertEquals("First",first.author)
        day="2026-11-09";now+=86_400_000;author="Second";id="bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb";fail=true
        val retained=assertNotNull(repository.obtain("Focus"));assertEquals(first,retained);assertTrue(first.file.isFile)
        assertEquals(1,directory.listFiles()!!.count{it.extension=="jpg"})
        now+=3_600_001;fail=false
        val second=assertNotNull(repository.obtain("Focus"));assertEquals("Second",second.author);assertNotEquals(first.file,second.file);assertFalse(first.file.exists())
        assertEquals("2026-11-09",second.day)
    }
}
