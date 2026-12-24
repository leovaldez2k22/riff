package com.musicglass.desktop

import kotlinx.serialization.json.Json
import kotlin.test.*

/** YouTube's charts page as it answered on 24 December 2026, cut down to what Riff reads. */
class ChartsPageTest {
    private fun playlist(title:String,id:String)="""{"musicTwoRowItemRenderer":{"title":{"runs":[{"text":"$title"}]},"subtitle":{"runs":[{"text":"Chart"},{"text":" \u2022 "},{"text":"YouTube Charts"}]},"navigationEndpoint":{"browseEndpoint":{"browseId":"VL$id","browseEndpointContextSupportedConfigs":{"browseEndpointContextMusicConfig":{"pageType":"MUSIC_PAGE_TYPE_PLAYLIST"}}}}}}"""
    private fun artist(name:String,id:String,rank:Int,icon:String?)="""{"musicResponsiveListItemRenderer":{"customIndexColumn":{"musicCustomIndexColumnRenderer":{"text":{"runs":[{"text":"$rank"}]}${if(icon==null)"" else ""","icon":{"iconType":"$icon"}"""}}},"flexColumns":[{"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"$name"}]}}},{"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"2.4M subscribers"}]}}}],"navigationEndpoint":{"browseEndpoint":{"browseId":"$id","browseEndpointContextSupportedConfigs":{"browseEndpointContextMusicConfig":{"pageType":"MUSIC_PAGE_TYPE_ARTIST"}}}}}}"""
    private fun shelf(title:String,vararg items:String)="""{"musicCarouselShelfRenderer":{"header":{"musicCarouselShelfBasicHeaderRenderer":{"title":{"runs":[{"text":"$title"}]}}},"contents":[${items.joinToString(",")}]}}"""
    private fun option(name:String,key:String)="""{"musicMultiSelectMenuItemRenderer":{"title":{"runs":[{"text":"$name"}]},"formItemEntityKey":"$key"}}"""
    private fun choice(key:String,code:String)="""{"payload":{"musicFormBooleanChoice":{"id":"$key","opaqueToken":"$code"}}}"""
    private val page="""{"contents":{"singleColumnBrowseResultsRenderer":{"tabs":[{"tabRenderer":{"content":{"sectionListRenderer":{"contents":[
        {"musicShelfRenderer":{"subheaders":[{"musicSideAlignedItemRenderer":{"startItems":[{"musicSortFilterButtonRenderer":{"menu":{"musicMultiSelectMenuRenderer":{"options":[${option("Iceland","k1")},${option("Global","k2")}]}}}}]}}]}},
        ${shelf("Video charts",playlist("Trending 20 Iceland","OLAK5uy_a"),playlist("Daily Top Music Videos - Iceland","PLb"),playlist("Top 100 Music Videos Iceland","PLc"))},
        ${shelf("Genres",playlist("Top 50 Jazz Music Videos Iceland","PLd"))},
        ${shelf("Top artists",artist("Aa","UCaaaaaaaaaaaaaaaaaaaaaa",1,"ARROW_DROP_UP"),artist("Bb","UCbbbbbbbbbbbbbbbbbbbbbb",2,"ARROW_DROP_DOWN"),artist("Cc","UCcccccccccccccccccccccc",3,"ARROW_CHART_NEUTRAL"),artist("Dd","UCdddddddddddddddddddddd",4,null))}
        ]}}}}]}},"frameworkUpdates":{"entityBatchUpdate":{"mutations":[${choice("k1","IS")},${choice("k2","ZZ")}]}}}"""
    private val charts=parseChartsPage(Json.parseToJsonElement(page),"is")

    @Test fun everyCountryYouTubeOffersIsOffered(){
        assertEquals(listOf("IS" to "Iceland","ZZ" to "Global"),charts.countries.map{it.code to it.name})
        assertEquals("Iceland",charts.countryName)
    }
    @Test fun playlistsAreNotShownAsSongs(){
        assertTrue(charts.topVideos.isEmpty()&&charts.topSongs.isEmpty())
        assertEquals("VLPLc",charts.topSongsList?.browseId);assertEquals("VLPLb",charts.topVideosList?.browseId)
        assertEquals("VLOLAK5uy_a",charts.trendingList?.browseId)
        assertEquals(listOf("Top 50 Jazz Music Videos"),charts.lists.map{chartListName(it.title,charts.countryName)})
        assertEquals("Daily Top Music Videos",chartListName("Daily Top Music Videos - Iceland","Iceland"))
    }
    @Test fun theArrowsAreYouTubes(){
        assertEquals(listOf(ChartMove.Up(null),ChartMove.Down(null),ChartMove.Same,null),charts.topArtists.map{it.move})
        assertEquals(listOf(1,2,3,4),charts.topArtists.map{it.rank})
    }
}
