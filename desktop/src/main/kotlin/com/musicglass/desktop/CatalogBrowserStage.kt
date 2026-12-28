package com.musicglass.desktop

import androidx.compose.runtime.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import com.musicglass.data.*

internal data class CatalogScreenState(val title:String,val subtitle:String,val artwork:String?,val sections:List<ProviderHomeSection>,val page:PageState<ProviderHomeCard>,val request:DesktopCommand.BrowseProvider,val headerSongCount:Int?=null,val truncation:String?=null,val facts:CatalogFacts=CatalogFacts())
@Composable internal fun CatalogBrowserStage() {
    val host=LocalDesktopHost.current?:return
    val screen by host.collectSlice{CatalogScreenState(it.catalogTitle,it.catalogSubtitle,it.catalogArtwork,it.catalogSections,it.catalogPage,it.catalogRequest,it.catalogHeaderSongCount,it.catalogTruncation,it.catalogFacts)}
    CatalogBrowserStage(screen,host::dispatch)
}
@Composable internal fun CatalogBrowserStage(state:CatalogScreenState,dispatch:HostCommandSink,modifier:Modifier=Modifier) {
    // 0.50.0 Phase 1.5: the count belongs to the root request, so it survives the Loading/Ready swap that a page load causes.
    val autoPages=remember(state.request.copy(cursor=null)){mutableIntStateOf(0)}
    // Owner, 21 November 2026: a YouTube Music page fades in from its loading state instead of snapping.
    RiffSwap(state,{it.request.copy(cursor=null) to (it.page is PageState.Ready)},Modifier.fillMaxSize(),"catalog page"){shown->
        CatalogBrowserBody(shown,dispatch,modifier,state.request.copy(cursor=null),autoPages)
    }
}
@Composable private fun CatalogBrowserBody(state:CatalogScreenState,dispatch:HostCommandSink,modifier:Modifier,
    rootRequest:DesktopCommand.BrowseProvider,autoPages:MutableIntState) {
    val owner=state.request.accountScope?:Scopes.GUEST
    // Problem 4: an album, playlist or artist stands with the title and cover that were clicked while its songs load.
    if(state.page is PageState.Loading) {
        val kind=providerDetailKind(state.request)
        val artwork=EmptyDesktopTrack.copy(id=state.request.id,title=state.title,artworkUrl=state.artwork,scope=owner)
        if(kind=="album"||kind=="playlist") {
            CollectionPage(CollectionPageModel(kind,state.title,"",emptyList(),"",artwork.dominantColor,0,false,artwork=artwork.takeIf{state.artwork!=null},
                remoteBrowseId=state.request.id,summaryLine1Override=" ",loading=true),dispatch,onPlay={},onPlayCollection={_,_->},
                onBack={dispatch(DesktopCommand.NavigateBack)},modifier=modifier)
            return
        }
        if(kind=="artist") {
            ArtistPage(CollectionScreenState(state.request.id,"artist",state.title,"",emptyList(),PageState.Loading,0,artwork,owner=owner),emptyList(),dispatch,modifier)
            return
        }
    }
    if(state.page is PageState.Ready) {
        val page=state.page
        val kind=providerDetailKind(state.request)
        val all=if(kind in setOf("album","playlist")) {
            page.items.filter{it.videoId!=null}.ifEmpty{state.sections.flatMap{it.cards}.filter{it.videoId!=null}}
        }else (page.items+state.sections.flatMap{it.cards}).distinctBy{it.rowKey()}
        val songList=kind=="album"||kind=="playlist"&&!listsVideos(state.title)
        val tracks=all.filter{it.videoId!=null}.map{if(songList)it.listed(owner) else it.song(owner)}
        val artwork=EmptyDesktopTrack.copy(id=state.request.id,title=state.title,artworkUrl=state.artwork,scope=owner)
        val more=page.cursor?.let{cursor->{dispatch(state.request.copy(cursor=cursor))}}
        // T6.3: a "See all" request with params answers with albums; it opens the artist's Drift/Posters wall.
        if(isArtistShelfPage(state)) {
            // T6.3: a keyboard-only or screen-reader route opens on the Posters list.
            val keyboardOnly=androidx.compose.ui.platform.LocalInputModeManager.current.inputMode==
                androidx.compose.ui.input.InputMode.Keyboard
            ArtistShelfStage(state,dispatch,modifier,keyboardOnly=keyboardOnly)
            return
        }
        // Podcast channels can also use UC IDs; episode-only pages keep their podcast browser.
        if(kind=="artist"&&!(tracks.isNotEmpty()&&tracks.all{it.isEpisode})) {
            // Without a Songs shelf, Top songs falls back to the page's songs, not its music videos.
            val songs=tracks.filter{!it.isVideo}.ifEmpty{tracks.map{it.copy(isVideo=false)}}
            // Problem 44 and feature 1: who the artist is, how many listen, and the station YouTube keeps for them.
            val about=state.facts.artist
            val audience=listOfNotNull(about?.audience?.takeIf(String::isNotBlank),about?.subscribers?.takeIf(String::isNotBlank)?.let{"$it subscribers"}).joinToString(" \u00b7 ")
            ArtistPage(CollectionScreenState(state.request.id,"artist",state.title,state.subtitle.ifBlank{audience},songs,
                PageState.Ready(songs),songs.size.toLong(),artwork,state.sections,more,owner),emptyList(),dispatch,modifier,
                biography=state.facts.description,views=about?.views.orEmpty(),station=about?.radio?.let{SongStation(it.playlistId,it.params,it.videoId)})
            return
        }
        if(kind in setOf("album","playlist")&&tracks.isNotEmpty()) {
            val keys=tracks.mapIndexed{index,song->songSelectionKey(song)+":"+index}
            val remoteEditable = kind == "playlist" && state.request.id.startsWith("VL") && state.request.id !in setOf("VLLM", "VLSE") && state.request.accountScope?.startsWith("account_") == true
            RiffTrackSelectionScope(keys,keys.zip(tracks).toMap(),listKey=state.request.copy(cursor=null),dispatch=dispatch) {
                // Owner, 11 December 2026: the artist on the link line, the type and year on the line below it.
                val (albumArtist,albumTypeLine)=if(kind=="album")albumHeaderLines(state.subtitle,tracks.map{it.artist}) else state.subtitle to null
                // Feature 2: the album's own words, its other editions and more records, all of it in the same answer.
                val records=if(kind=="album")state.sections.filter{shelf->shelf.cards.isNotEmpty()&&shelf.cards.all{it.kind==CatalogKind.Album&&it.browseId!=null}}else emptyList()
                val editions=records.firstOrNull{it.title.equals("Other versions",true)}
                val also=records.firstOrNull{it!==editions}
                fun tiles(shelf:ProviderHomeSection?)=shelf?.cards.orEmpty().distinctBy{it.browseId}.map{card->LibraryTile(checkNotNull(card.browseId),card.title,card.subtitle,card.song(owner))}
                val openRecord:(LibraryTile)->Unit={dispatch(DesktopCommand.BrowseProvider(it.key,accountScope=state.request.accountScope))}
                CollectionPage(CollectionPageModel(kind!!,state.title,albumArtist,tracks,state.facts.description,artwork.dominantColor,
                    tracks.size.toLong(),false,keys=keys,artwork=artwork.takeIf{state.artwork!=null},onLoadMore=more,headerSongCount=state.headerSongCount,
                    summaryLine1Override=albumTypeLine,
                    otherVersions=tiles(editions),onOpenOtherVersion=openRecord,moreTitle=also?.title.orEmpty(),more=tiles(also),onOpenMore=openRecord,
                    remoteBrowseId=state.request.id,remoteEditable=remoteEditable,notice=state.truncation,
                    remoteEntries=all.filter{it.videoId!=null}.map{it.setVideoId}),dispatch,
                    onPlay={dispatch(DesktopCommand.PlayTrack(it))},
                    onPlayCollection={songs,index->dispatch(DesktopCommand.PlayCollection(songs,index))},
                    onBack={dispatch(DesktopCommand.NavigateBack)},modifier=modifier)
            }
            return
        }
    }
    val songCards=if(state.sections.isEmpty())(state.page as? PageState.Ready)?.items.orEmpty()else emptyList()
    val keys=songCards.mapIndexed{index,card->card.key()+":"+index}
    val shelfSongs=state.sections.flatMapIndexed{section,shelf->shelf.cards.mapIndexedNotNull{index,card->if(card.videoId!=null) "shelf:$section:$index:${card.key()}" to card.song(owner) else null}}
    val songs=songCards.map{it.song(owner)}
    val listState=rememberRiffLazyListState()
    RiffTrackSelectionScope(keys.filterIndexed{index,_->songCards[index].videoId!=null}+shelfSongs.map{it.first},keys.zip(songs).toMap()+shelfSongs.toMap(),listKey=state.request.copy(cursor=null),dispatch=dispatch) {
    // A detail request whose page has no detail layout (an album with no songs) still runs under the dock: clear it.
    RiffLazyColumn(modifier.fillMaxSize().padding(start=LocalSidebarClearance.current,top=LocalPageTopInset.current).padding(RiffSpace.screenEdge),
        state=listState,verticalArrangement=Arrangement.spacedBy(RiffSpace.block)) {
        item(key="catalog-header") {
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(RiffSpace.block)) {
                Box(Modifier.size(RiffDesktop.collectionArtwork).clip(RoundedCornerShape(RiffRadius.hero)).trackArtwork(EmptyDesktopTrack.copy(id=state.request.id,title=state.title,artworkUrl=state.artwork),fallbackKey=state.request.id))
                Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
                    RiffText(state.title,style=RiffText.largeTitle)
                    if(state.subtitle.isNotBlank())RiffText(inRiffDots(state.subtitle),color=RiffColors.muted,maxLines=3)
                    val playable=(state.page as? PageState.Ready)?.items.orEmpty().filter{it.videoId!=null}.map{it.song(owner)}.take(5000)
                    if(playable.isNotEmpty())RiffButton("Play loaded tracks (${playable.size})",{dispatch(DesktopCommand.PlayCollection(playable))})
                }
            }
        }
        when(val page=state.page) {
            PageState.Loading->item(key="catalog-loading"){CollectionLoadingRows()}
            PageState.Empty->item(key="catalog-empty"){RiffEmptyState(RiffIcons.Library,"Nothing here yet","The provider returned no items.","Explore public music",{dispatch(DesktopCommand.BrowseProvider(query="music"))})}
            PageState.NotFound->item(key="catalog-missing"){RiffEmptyState(RiffIcons.Library,"This collection is unavailable","It may have been removed or made private.","Open Library",{dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Library))})}
            is PageState.Unsupported->item(key="catalog-unsupported"){RiffText(page.reason,color=RiffColors.muted,maxLines=3);RiffLink("Search public music",{dispatch(DesktopCommand.BrowseProvider(query="music"))})}
            is PageState.Failed->item(key="catalog-failed"){RiffEmptyState(RiffIcons.Refresh,"Could not load this collection",page.message,"Retry",{dispatch(state.request)})}
            is PageState.Ready->{
                if(page.cached)item(key="catalog-cached"){RiffText("Showing cached collection",color=RiffColors.muted)}
                if(state.sections.isNotEmpty())state.sections.forEachIndexed{section,shelf->
                    item(key="catalog-shelf-$section"){Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){RiffText(shelf.title,style=RiffText.sectionHeading);shelf.more?.let{more->RiffLink("See all",{dispatch(DesktopCommand.BrowseProvider(more.browseId,params=more.params,accountScope=state.request.accountScope))})}}}
                    // UI-17: shelf position, row position and the card's own id: unique even when a page names one browseId twice.
                    itemsIndexed(shelf.cards,key={index,card->"shelf:$section:$index:${card.key()}"},
                        contentType={_,card->if(card.videoId!=null)"track" else "card"}){index,card->
                        if(card.videoId!=null)TrackListRow(card.song(owner),selectionKey="shelf:$section:$index:${card.key()}"){dispatch(DesktopCommand.PlayTrack(card.song(owner)))}
                        else ProviderTile(card,false,dispatch,compact=true,owner=owner)
                    }
                }else {
                    // UI-17: the key list and the cards come from this same page; the fallback keeps a key even if a
                    // later page ever hands over a longer list than the keys were built from (f62a5e22's crash).
                    itemsIndexed(page.items,key={index,card->keys.getOrNull(index)?:"${card.key()}:$index"},
                        contentType={_,card->if(card.videoId!=null)"track" else "card"}){index,card->
                        if(card.videoId!=null)TrackListRow(card.song(owner),selectionKey=keys.getOrNull(index)?:"${card.key()}:$index"){dispatch(DesktopCommand.PlayTrack(card.song(owner)))}
                        else ProviderTile(card,false,dispatch,compact=true,owner=owner)
                    }
                }
                page.cursor?.let{cursor->item(key="catalog-load-more"){RiffButton("Load more",{dispatch(state.request.copy(cursor=cursor))})}}
            }
        }
    }
    // 0.50.0 Phase 1.5: a short first page is completed before the reader ever sees an unscrollable list.
    (state.page as? PageState.Ready<ProviderHomeCard>)?.let{page->
        CatalogAutoPager(page,page.items.size+state.sections.sumOf{it.cards.size},listState,dispatch,state.request,
            rootRequest,autoPages)
    }
}
}

/**
 * 0.50.0 Phase 1.5 (f62a5e22): a "See all" page can arrive with a continuation token but too few rows to fill the
 * viewport, so there is nothing to scroll and the next page is never asked for. Once the rows are measured, a page with
 * nothing to scroll asks for the next one (a bounded number of times, so a provider that repeats a token cannot loop).
 */
@Composable private fun CatalogAutoPager(page:PageState.Ready<ProviderHomeCard>,rows:Int,listState:LazyListState,
    dispatch:HostCommandSink,request:DesktopCommand.BrowseProvider,rootRequest:DesktopCommand.BrowseProvider,
    autoPages:MutableIntState) {
    val cursor=page.cursor
    LaunchedEffect(cursor,rows,request.cursor,rootRequest) {
        // A page still fading out for a route the reader left must not load more of that route.
        if(request.copy(cursor=null)!=rootRequest)return@LaunchedEffect
        if(cursor==null||cursor==request.cursor||rows==0||autoPages.intValue>=CATALOG_AUTO_PAGES)return@LaunchedEffect
        // Wait for this page's rows to be measured: an unmeasured list also reports no scroll, and would ask for a page
        // it did not need (and a list measured for the previous page reports the wrong answer).
        repeat(2){withFrameNanos{}}
        if(!listState.canScrollForward){autoPages.intValue+=1;dispatch(request.copy(cursor=cursor))}
    }
}

/** How many short pages one browse page may pull by itself before leaving the rest to "Load more". */
private const val CATALOG_AUTO_PAGES=8
/**
 * A song out of a list of songs (Speed dial, Home, the charts, a radio). YouTube names many of them by their music video,
 * and Riff then opened the video instead of playing the song (owner, 27 December 2026). As on the phone it is heard, by its
 * audio track where YouTube names that; only lists of videos open videos.
 */
internal fun ProviderHomeCard.heard()=if(kind==CatalogKind.Song&&musicVideo)copy(videoId=songId?:videoId,musicVideo=false,officialMusicVideo=false,isMusic=true,songId=null)else this
/**
 * A row of an album, a playlist or Liked songs: the recording the list names, as the owner decided on 9 December 2026, but in
 * the song player like the same list on the phone. "Watch video" in its menu shows the picture.
 */
internal fun ProviderHomeCard.listed(owner:String=Scopes.GUEST)=song(owner).copy(isVideo=false)
/** A playlist of videos by its own name ("Top 100 Music Videos"); its rows open as videos. */
internal fun listsVideos(title:String)=Regex("\\bvideos?\\b",RegexOption.IGNORE_CASE).containsMatchIn(title)
/** Each song once, also where one card names it by its audio track and another by its music video. */
internal fun List<ProviderHomeCard>.oncePerSong():List<ProviderHomeCard> { val seen=HashSet<String>();return filter{card->val same=listOf(card.key(),card.heard().key());same.none{it in seen}.also{if(it)seen+=same}} }
internal fun ProviderHomeCard.song(owner:String=Scopes.GUEST)=SongItem(videoId?.let{"youtube:$it"}?:browseId.orEmpty(),title,subtitle,album,durationMs?:0,RiffColors.raised,IntArray(36){0xFF181A22.toInt()},emptyList(),scope=owner,albumId=albumId,artistId=artistId,artworkUrl=artworkUrl?:videoId?.let(::providerArtworkUrl),isEpisode=kind==CatalogKind.Episode,isLive=kind==CatalogKind.Live,isVideo=musicVideo,trackNumber=trackNumber,singers=singers,explicit=facts?.explicit==true,available=!unavailable)

/**
 * T6.3: a "See all" shelf from an artist ("params" set) whose cards are records opens the Drift/Posters wall, not the
 * generic catalog list. A song or video "See all" keeps the ordinary page.
 */
internal fun isArtistShelfPage(state:CatalogScreenState):Boolean {
    if(state.request.params==null)return false
    val page=state.page as? PageState.Ready<ProviderHomeCard>?:return false
    val cards=page.items.ifEmpty{state.sections.flatMap{it.cards}}
    return cards.size>=4&&cards.all{it.kind==CatalogKind.Album}
}

/** Only known collection endpoints get detail layouts. Moods, charts and paged search stay browse pages. */
internal fun providerDetailKind(request:DesktopCommand.BrowseProvider):String?=when {
    request.query!=null||request.radioVideoId!=null->null
    request.id.startsWith("MPRE")->"album"
    request.id.startsWith("VL")->"playlist"
    request.id.startsWith("UC")->"artist"
    else->null
}
