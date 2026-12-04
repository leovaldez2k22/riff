package com.musicglass.personal

import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Close
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.text.font.FontWeight
import kotlinx.coroutines.launch
import androidx.lifecycle.compose.collectAsStateWithLifecycle

internal fun openCatalogCard(model: ShellModel, card: ProviderHomeCard, play: (ProviderTrack)->Unit) {
    if(card.browseId != null && card.kind !in setOf(CatalogKind.Song,CatalogKind.Live,CatalogKind.Episode)) {
        model.openCollection(card.browseId,card.title)
    } else card.track()?.let(play) ?: card.browseId?.let {
        model.openCollection(it,card.title)
    }
}
@Composable internal fun CatalogCardRow(card:ProviderHomeCard,onEnqueue:(()->Unit)?=null,onOpen:()->Unit) {
    val scope=rememberCoroutineScope()
    var menu by remember(card.key()) {mutableStateOf(false)}
    var playlistTrack by remember {mutableStateOf<ProviderTrack?>(null)}
    playlistTrack?.let {PlaylistPicker(it,{playlistTrack=null},{})}
    Row(Modifier.fillMaxWidth().heightIn(min=60.dp).cardPeek(card,14.dp,onOpen).testTag("catalog_${card.kind.name.lowercase()}_${card.key()}"),
        verticalAlignment=Alignment.CenterVertically) {
        CatalogArtwork(card.artworkUrl,card.key(),
            modifier=Modifier.size(48.dp).clip(if(card.kind==CatalogKind.Artist) CircleShape else RoundedCornerShape(12.dp)).background(Raised))
        Column(Modifier.weight(1f).padding(start=12.dp)) {
            Text(card.title,color=White,fontSize=14.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
            Text(catalogRowLabel(card.kind,card.subtitle),color=Muted,fontSize=RiffType.detail,maxLines=2,overflow=TextOverflow.Ellipsis)
        }
        if(onEnqueue!=null && card.track()!=null) Box {
            IconButton({ uiHaptic(); menu=true},modifier=Modifier.testTag("catalog_menu_${card.key()}")) {Icon(Icons.Rounded.MoreHoriz,string(R.string.song_options),tint=Muted)}
            SongActionMenu(menu,{menu=false}) {
                SongActionItem("Add to queue",onClick={ menu=false;onEnqueue()})
                SendToLaptopActions(card.track()) {menu=false}
                card.track()?.let {DownloadSongAction(it,onDismiss={menu=false},scope=scope);AddToPlaylistAction(it,{menu=false}) {playlistTrack=it}
                    EncoreHistoryAction(EncoreKind.SONG,encoreSongKey(it.videoId),card.title) {menu=false}}
            }
        }
    }
}
@Composable internal fun CatalogDetailScreen(model:ShellModel,bottom:Dp,provider:YouTubeMusicProvider,
    playback:PlaybackGateway,onNotice:(String)->Unit) {
    val shownRoute=LocalCollectionRoute.current
    val scope=rememberCoroutineScope();val id=shownRoute?.id?:model.selectedPlaylistId;val routeTitle=shownRoute?.title?:model.selectedCollectionTitle
    var page by remember(id) { mutableStateOf(provider.cachedCollection(id)) };var loading by remember(id) { mutableStateOf(true) }
    var error by remember(id) { mutableStateOf<String?>(null) };var retry by remember(id) { mutableIntStateOf(0) }
    var moreError by remember(id) { mutableStateOf<String?>(null) }
    LaunchedEffect(id,provider.authRevision,provider.libraryRevision,retry) {
        loading=true;error=null;moreError=null
        (if(collectionNeedsAll(id)) provider.completeCollection(id) else provider.browseCatalog(id)).fold(onSuccess={page=it},onFailure={error=it.message});loading=false
    }
    val shown=page?:provider.partialCollection(id)
    if(shown!=null && id.startsWith("UC")) {key(id) {ArtistPage(model,bottom,id,shown,provider,playback,onNotice,error) {retry++}};return}
    if(shown!=null && (id.startsWith("MPRE") || id.startsWith("VL"))) {
        key(id) {ImmersiveCollectionDetail(model,bottom,shown,provider,playback,onNotice,complete=page!=null,loadingError=error,onRetry={retry++})};return
    }
    fun open(card:ProviderHomeCard)=openCatalogCard(model,card) { scope.launch { playRealTrack(provider,playback,it,onNotice) } }
    ScreenList(model,bottom) {
        item { BackHeading(string(R.string.back),model::back) }
        page?.artworkUrl?.let { art -> item { CatalogArtwork(art,id,
            modifier=Modifier.fillMaxWidth().height(240.dp).clip(RoundedCornerShape(RiffRadius.hero)).testTag("collection_artwork")) } }
        item { ScreenTitle(page?.title?.ifBlank { routeTitle }?:routeTitle,
            page?.subtitle?.takeIf(String::isNotBlank)?.take(600)) }
        if(loading && page==null) item(key="state:loading") { ListSkeleton(string(R.string.loading)) }
        error?.let { item(key="state:problem") { ContentProblem(it,onRetry={retry++},onSignIn={model.push(Route.Account)}) } }
        val data=page
        if(!loading && error==null && data!=null && data.cards.isEmpty() && data.shelves.isEmpty()) item(key="state:empty") { ContentEmpty(string(R.string.nothing_here_yet)) }
        if(data!=null) {
            if(data.shelves.size>1) data.shelves.forEachIndexed { i,shelf -> item(key="shelf:$i") {
                HomeCardShelf(shelf.title,shelf.cards,150.dp,onOpen=::open)
            } } else items(data.cards,key={it.key()}) {card->CatalogCardRow(card,onEnqueue={scope.launch{enqueueRealTrack(provider,playback,card,onNotice)}}) {open(card)}}
            moreError?.let { item(key="state:more") { Text(it,color=White,fontSize=RiffType.body,modifier=Modifier.testTag("load_more_problem")) } }
            if(data.next!=null) item { Button({ uiHaptic(); 
                val token=data.next;val revision=provider.authRevision;loading=true;moreError=null
                scope.launch { val result=provider.browseCatalog(id,token)
                    if(revision==provider.authRevision) {
                        result.fold(onSuccess={ page=data.copy(cards=(data.cards+it.cards).distinctBy {c->c.key()},next=it.next?.takeUnless {n->n==token},shelves=emptyList()) },onFailure={moreError=it.message?:string(R.string.could_not_load_more)});loading=false
                    }
                }
            },enabled=!loading) {Text(string(R.string.load_more))} }
        }
    }
}
@Composable internal fun MediaExploreScreen(model:ShellModel,bottom:Dp,title:String,provider:YouTubeMusicProvider,
    playback:PlaybackGateway,onNotice:(String)->Unit) {
    val scope=rememberCoroutineScope();val genre=if(title=="Radio") model.radioCategory else model.podcastGenre
    val epoch by provider.feedCache.revision.collectAsStateWithLifecycle()
    val cacheKey=if(title=="Radio") radioFeedKey(genre) else "podcasts:$genre"
    var shelves by remember(title,genre,provider.authRevision) {mutableStateOf(provider.cachedFeed(cacheKey).orEmpty())}
    var loading by remember {mutableStateOf(true)};var error by remember {mutableStateOf<String?>(null)};var retry by remember {mutableIntStateOf(0)}
    
    LaunchedEffect(title,genre,provider.authRevision,epoch,retry) {
        loading=provider.cachedFeed(cacheKey)==null;error=null
        val result=if(title=="Radio") provider.liveStations(genre) else provider.podcastSections(genre)
        result.fold(onSuccess={shelves=it},onFailure={error=it.message});loading=false
    }
    fun open(card:ProviderHomeCard)=openCatalogCard(model,card) {scope.launch {playRealTrack(provider,playback,it,onNotice)}}
    ScreenList(model,bottom) {
        item { ScreenTitle(title,if(title=="Radio") string(R.string.live_now_on_youtube) else string(R.string.shows_and_episodes_for_you)) }
        if(title=="Radio") item {Row(Modifier.fillMaxWidth().fullBleed(20.dp).horizontalScroll(rememberScrollState()).padding(horizontal=20.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            radioCategories.forEach {g->GlassCategoryChip(g,key="radio:$g",selected=genre==g) {model.radioCategory=g}}
        }}
        if(title=="Podcasts") item {Row(Modifier.fillMaxWidth().fullBleed(20.dp).horizontalScroll(rememberScrollState()).padding(horizontal=20.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            listOf("For you","Tech","True crime","Politics","Science","History","Comedy","Business","Health","Education","Sports").forEach {g->
                GlassCategoryChip(g,key="podcast:$g",selected=genre==g,tag="podcast_genre_${g.lowercase().replace(' ','_')}") {model.podcastGenre=g}}
        }}

        if(loading && shelves.isEmpty()) item(key="state:loading") {ListSkeleton(string(R.string.loading_x, title))}
        error?.let {item(key="state:problem") {ContentProblem(it,onRetry={retry++},onSignIn={model.push(Route.Account)})}}
        shelves.forEachIndexed {i,shelf->item(key="explore:$i"){HomeCardShelf(shelf.title,shelf.cards,180.dp,maxCards=if(title=="Radio") Int.MAX_VALUE else 12,onOpen=::open)}}
        if(!loading && error==null && shelves.isEmpty()) item(key="state:empty") {ContentEmpty(if(title=="Radio") string(R.string.stations_appear_when_their_channels_are_live) else string(R.string.no_recommended_shows_available_yet))}
        item {ToolLink(if(title=="Radio") string(R.string.find_more_live_stations) else string(R.string.find_a_podcast)) {
            model.searchQuery=if(title=="Radio") "live radio" else "podcasts";model.searchFilter=if(title=="Radio") "All" else "Podcasts";model.select("Search")
        }}
    }
}
internal suspend fun enqueueRealTrack(provider:YouTubeMusicProvider,playback:PlaybackGateway,
    card:ProviderHomeCard,onNotice:(String)->Unit) {
    val track=card.track()?:return
    if(playback is MusicPlaybackGateway) {
        val outcome=if(playback.state.queue.isEmpty()) EnqueueOutcome.Added else enqueueOutcome(playback.state.queue,playback.state.index,track)
        playback.enqueueSong(track);uiHaptic(HapticCue.Queue);onNotice(enqueueNotice(outcome));return
    }
    val revision=provider.authRevision
    provider.resolve(track.videoId,track.isLive).fold(onSuccess={stream->
        if(revision==provider.authRevision) {
            if(playback.state.queue.isEmpty()) playback.playProvider(track,stream)
            else playback.enqueueProvider(track,stream)
            uiHaptic(HapticCue.Confirm)
            onNotice(string(R.string.added_to_queue))
        }
    },onFailure={onNotice(it.message?:string(R.string.could_not_add_to_queue))})
}
