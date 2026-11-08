package com.musicglass.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.musicglass.data.LibraryCollectionKind
import kotlinx.coroutines.*

@Stable internal class CollectionFeedState {
    var ids by mutableStateOf<List<String>>(emptyList())
    var loading by mutableStateOf(true)
    var error by mutableStateOf<String?>(null)
    val pages=mutableStateMapOf<Int,Map<String,CollectionCard>>()
    private val loadingPages=mutableSetOf<Int>()
    suspend fun page(source:CollectionPageSource,kind:LibraryCollectionKind,index:Int) {
        val page=index/64
        if(page in pages||!loadingPages.add(page))return
        try {
            val start=(page*64).coerceAtMost(ids.size)
            val selected=ids.subList(start,(start+64).coerceAtMost(ids.size))
            val rows=withContext(Dispatchers.IO){source.records(kind,selected)}
            while(pages.size>=8)pages.remove(pages.keys.first())
            pages[page]=rows.associateBy{it.id}
        }catch(cancel:CancellationException){throw cancel}catch(failure:Exception){error=failure.message?:"Collections unavailable"}
        finally{loadingPages.remove(page)}
    }
    fun card(index:Int)=ids.getOrNull(index)?.let{pages[index/64]?.get(it)}
}
@Composable private fun rememberCollectionFeed(source:CollectionPageSource,kind:LibraryCollectionKind,artistId:String?,attempt:Int):CollectionFeedState {
    val revision by source.revisions.collectAsState()
    val feed=remember(source,kind,artistId,revision,attempt){CollectionFeedState()}
    LaunchedEffect(feed) {
        try{feed.ids=withContext(Dispatchers.IO){source.identities(kind,artistId)}}
        catch(cancel:CancellationException){throw cancel}catch(failure:Exception){feed.error=failure.message?:"Collections unavailable"}
        finally{feed.loading=false}
    }
    return feed
}
@Composable private fun CollectionFeedMessage(feed:CollectionFeedState,retry:()->Unit) {
    when {
        feed.loading->RiffText("Loading collections…",color=RiffColors.muted)
        feed.error!=null->{RiffText(feed.error.orEmpty(),color=RiffColors.muted,maxLines=3);DataAction("Retry",onClick=retry)}
        feed.ids.isEmpty()->RiffText("No collections in this library",color=RiffColors.muted)
    }
}
@Composable private fun CollectionTile(index:Int,feed:CollectionFeedState,source:CollectionPageSource,kind:LibraryCollectionKind,dispatch:HostCommandSink,scope:CoroutineScope) {
    LaunchedEffect(feed,index/64){scope.launch{feed.page(source,kind,index)}}
    Box(Modifier.width(RiffDesktop.providerTileWidth)) {
        val card=feed.card(index)
        if(card==null)Box(Modifier.fillMaxWidth().height(RiffDesktop.homeShelfHeight),contentAlignment=Alignment.Center){RiffText(if(feed.error==null)"Loading…"else"Unavailable",color=RiffColors.muted)}
        else if(kind==LibraryCollectionKind.ALBUM)AlbumCard(AlbumItem(card.id,card.title,card.subtitle,0,card.cover.dominantColor,listOf(card.cover))){dispatch(DesktopCommand.OpenAlbumDetail(card.id))}
        else ArtistCard(ArtistItem(card.id,card.title,"${card.trackCount} songs",card.cover.dominantColor,listOf(card.cover),emptyList())){dispatch(DesktopCommand.OpenArtistDetail(card.id))}
    }
}
@Composable internal fun LibraryCollectionGrid(source:CollectionPageSource,kind:LibraryCollectionKind,dispatch:HostCommandSink,modifier:Modifier=Modifier) {
    var attempt by remember{mutableIntStateOf(0)}
    val feed=rememberCollectionFeed(source,kind,null,attempt)
    val scope=rememberCoroutineScope()
    BoxWithConstraints(modifier.fillMaxSize()) {
        val columns=adaptiveGridColumns(maxWidth)
        RiffLazyColumn(verticalArrangement=Arrangement.spacedBy(RiffSpace.block)) {
            item{CollectionFeedMessage(feed){attempt++};if(!feed.loading)RiffText("${feed.ids.size} ${if(kind==LibraryCollectionKind.ALBUM)"albums"else"artists"}",style=RiffText.subtitle,color=RiffColors.muted)}
            items((feed.ids.size+columns-1)/columns,key={feed.ids[it*columns]}) {row->
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(RiffSpace.block)) {
                    repeat(columns){column->val index=row*columns+column;Box(Modifier.weight(1f)){if(index<feed.ids.size)CollectionTile(index,feed,source,kind,dispatch,scope)}}
                }
            }
        }
    }
}
@Composable internal fun ArtistAlbumShelf(source:CollectionPageSource,artistId:String,dispatch:HostCommandSink) {
    var attempt by remember{mutableIntStateOf(0)}
    val feed=rememberCollectionFeed(source,LibraryCollectionKind.ALBUM,artistId,attempt)
    val scope=rememberCoroutineScope()
    Column(verticalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
        RiffText("Albums",style=RiffText.sectionHeading);CollectionFeedMessage(feed){attempt++}
        if(feed.ids.isNotEmpty())RiffLazyRow(Modifier.fillMaxWidth().height(RiffDesktop.homeShelfHeight),horizontalArrangement=Arrangement.spacedBy(RiffSpace.block)) {
            items(feed.ids.size,key={feed.ids[it]}){index->CollectionTile(index,feed,source,LibraryCollectionKind.ALBUM,dispatch,scope)}
        }
    }
}
