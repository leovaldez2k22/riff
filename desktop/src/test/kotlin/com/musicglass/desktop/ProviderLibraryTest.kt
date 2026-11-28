package com.musicglass.desktop
import com.musicglass.data.*
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import org.junit.Test
import kotlin.test.*
class ProviderLibraryTest {
 private fun fixture(name:String)=javaClass.getResourceAsStream("/account-library/$name")!!.use{Json.parseToJsonElement(it.readBytes().toString(Charsets.UTF_8))}
 private val token=AccountToken(musicScopeFor("fixture-owner"),1,"fixture-nonce")
 @Test fun androidLibraryPlaylistsIncludeLikedMusicAndExcludeSpecialListsOnlyFromEditableChoices():Unit=runBlocking {
    val raw=parseDesktopCatalogPage(fixture("library-playlists.json"));val requests=mutableListOf<DesktopCommand.BrowseProvider>()
    val library=ProviderLibrary(token,1,{requests+=it;raw},{true})
    assertEquals(listOf("VLLM","VLPLfixtureOwned0000000001","VLPLfixturePublic000000001"),library.playlists().cards.map{it.browseId})
    assertEquals(listOf("VLPLfixtureOwned0000000001","VLPLfixturePublic000000001"),library.editablePlaylists().map{it.browseId})
    assertTrue(requests.all{it.id=="FEmusic_liked_playlists"&&it.accountScope==token.scope});assertEquals(1,requests.size)
 }
 @Test fun androidLikedMusicPagesAreCachedPerRevisionAndNeverUseTheLibrarySongsEndpoint():Unit=runBlocking {
    val requests=mutableListOf<DesktopCommand.BrowseProvider>();var current=true
    val read:suspend (DesktopCommand.BrowseProvider)->DesktopCatalogPage={request->requests+=request;parseDesktopCatalogPage(Json.parseToJsonElement(if(request.cursor==null)libraryFixtureCollectionPage(1..100,"p2")else libraryFixtureCollectionPage(101..120)))}
    val library=ProviderLibrary(token,1,read){current}
    assertEquals(100,library.likedSongs().cards.size);assertEquals("p2",library.likedSongs().next);assertEquals(20,library.likedSongs("p2").cards.size);library.likedSongs();assertEquals(2,requests.size)
    ProviderLibrary(token,2,read){current}.likedSongs();assertEquals(3,requests.size);assertTrue(requests.all{it.id=="VLLM"});assertTrue(requests.none{it.id=="FEmusic_liked_videos"})
    current=false;assertFailsWith<CancellationException>{library.likedSongs()}
 }
 @Test fun albumsAndArtistsKeepTheirTypedPrimaryEndpoints():Unit=runBlocking {
    val raw=parseDesktopCatalogPage(fixture("search-mixed.json"));val requests=mutableListOf<String>();val library=ProviderLibrary(token,1,{requests+=it.id;raw},{true})
    assertTrue(library.albums().cards.any{it.browseId=="MPREb_fixtureAlbum01"});assertTrue(library.artists().cards.any{it.browseId=="UCfixtureArtist00000001"})
    assertEquals(listOf("FEmusic_liked_albums","FEmusic_library_corpus_track_artists"),requests)
 }
 @Test fun repeatedContinuationIsAnErrorAndDuplicateRowsDoNotDuplicateTheLibrary():Unit=runBlocking {
    val card=ProviderHomeCard("Album","Artist",null,browseId="MPREb_fixture",kind=CatalogKind.Album)
    val loop=ProviderLibrary(token,1,{DesktopCatalogPage(listOf(card,card),"same")},{true});assertFailsWith<IllegalStateException>{loop.all(AccountLibraryKind.Albums)}
    val dedup=ProviderLibrary(token,2,{DesktopCatalogPage(listOf(card,card),null)},{true});assertEquals(listOf(card),dedup.all(AccountLibraryKind.Albums))
 }
 @Test fun savedCardCodecKeepsMetadataAndDropsFeedbackAndOccurrenceTokens(){
    val marker="private-fixture-marker";val original=ProviderHomeCard("A","B",null,videoId="abcdefghijk",setVideoId=marker,notInterestedToken=marker,durationMs=123000)
    val encoded=encodeLibraryCard(original);assertFalse(encoded.contains(marker));val read=decodeLibraryCard(encoded);assertEquals(original.videoId,read.videoId);assertEquals(123000L,read.durationMs)
 }
}
