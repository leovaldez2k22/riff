package com.musicglass.personal

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch

@Composable internal fun ImmersiveCollectionDetail(model:ShellModel,bottom:Dp,data:CatalogPage,
    provider:YouTubeMusicProvider,playback:PlaybackGateway,onNotice:(String)->Unit,complete:Boolean=true,
    loadingError:String?=null,onRetry:()->Unit={}) {
    // This screen's own collection; the model's is whichever screen is on top.
    val shown=LocalCollectionRoute.current
    val collectionId=shown?.id?:model.selectedPlaylistId;val collectionTitle=shown?.title?:model.selectedCollectionTitle
    val playlist=collectionId.startsWith("VL")
    val scope=rememberCoroutineScope()
    val staticTone=rememberArtworkColor(data.artworkUrl).readableArtworkTone()
    var animatedTone by remember(collectionId) { mutableStateOf<Color?>(null) }
    val tone by androidx.compose.animation.animateColorAsState(if (BlackPages.on) Color.Black else animatedTone ?: staticTone, GlassMotion.timed(GlassMotion.artworkMs, LocalMotionPolicy.current), label = "collection tone")
    val context=LocalContext.current
    val playCounts = remember(context) { AppContainer.get(context).playCounts }
    val height=(LocalConfiguration.current.screenHeightDp*RiffCollection.HERO).dp
    var playlistTrack by remember {mutableStateOf<ProviderTrack?>(null)}
    playlistTrack?.let {PlaylistPicker(it,{playlistTrack=null},onNotice)}
    var removing by remember {mutableStateOf<ProviderHomeCard?>(null)}
    var removeBusy by remember {mutableStateOf(false)}
    removing?.let {card->FrostedAlertDialog(onDismissRequest={if(!removeBusy) removing=null},title={Text(string(R.string.remove_from_playlist))},text={Text(card.title)},
        confirmButton={TextButton(enabled=!removeBusy,onClick={removeBusy=true;scope.launch {provider.removePlaylistSong(collectionId,card).fold(onSuccess={uiHaptic(HapticCue.Confirm);removing=null;provider.refreshLibraryIndex()
            // Feature 26: YouTube adds a song back at the end; the notice says so.
            val videoId=card.videoId
            if(videoId==null) onNotice(string(R.string.removed_from_playlist))
            else UndoNotices.show(string(R.string.removed_from_playlist)) {scope.launch {provider.addPlaylistSong(collectionId,videoId).fold(
                onSuccess={provider.refreshLibraryIndex();onNotice(string(R.string.added_back_at_the_end))},onFailure={onNotice(it.message?:string(R.string.collection_is_unavailable))})}}},onFailure={onNotice(it.message?:string(R.string.could_not_remove_song))});removeBusy=false}}) {Text(string(R.string.remove))}},
        dismissButton={TextButton(enabled=!removeBusy,onClick={removing=null}) {Text(string(R.string.cancel))}})}
    var expanded by remember(collectionId) {mutableStateOf(false)}
    var sortedPage by remember(data) {mutableStateOf<CatalogPage?>(null)}
    var remoteSort by remember(data) {mutableStateOf<CollectionSort?>(data.selectedSort)}
    var sorting by remember(collectionId) {mutableStateOf(false)}
    val source=sortedPage?:data
    // What can be offered for this list as it stands: the session, whether it is editable, and whether it is the whole collection.
    val caps=collectionCapabilities(source,complete,playlist,provider.capabilities)
    // Q18-104: rename and delete for a playlist the account can edit; never Liked songs or episodes for later.
    val manageable=caps.removeEntries.available && collectionId !in setOf("VLLM","VLSE")
    var renamedTitle by remember(collectionId) {mutableStateOf<String?>(null)}
    val shownTitle=renamedTitle?:data.title.ifBlank {collectionTitle}
    var playlistMenu by remember {mutableStateOf(false)}
    var renaming by remember {mutableStateOf(false)}
    var deleting by remember {mutableStateOf(false)}
    if(renaming) RenamePlaylistDialog(provider,collectionId,shownTitle,{renaming=false}) {title->renaming=false;renamedTitle=title;onNotice(string(R.string.playlist_renamed))}
    if(deleting) DeletePlaylistDialog(provider,collectionId,shownTitle,{deleting=false}) {deleting=false;onNotice(string(R.string.playlist_deleted));model.back()}
    val songs=if(source.albumTracks.isNotEmpty()) source.albumTracks else source.cards.filter {it.kind in setOf(CatalogKind.Song,CatalogKind.Episode)}
    var query by rememberSaveable(collectionId) {mutableStateOf("")}
    var sortName by rememberSaveable(collectionId) {mutableStateOf((data.selectedSort?:CollectionSort.Original).name)}
    val sort=CollectionSort.valueOf(sortName)
    LaunchedEffect(data) {
        data.selectedSort?.let {sortName=it.name;remoteSort=it} ?: run {
            if(sort==CollectionSort.TopVoted || sort in setOf(CollectionSort.Newest,CollectionSort.Oldest) && data.albumTracks.none {it.addedAt!=null}) sortName=CollectionSort.Original.name
        }
    }
    val ordered=remember(songs,sort,remoteSort) {collectionView(songs,"",if(remoteSort==sort) CollectionSort.Original else sort,{it.title},{it.subtitle},{it.addedAt},{it.album})}
    val visible=remember(songs,query,sort,remoteSort) {collectionView(songs,query,if(remoteSort==sort) CollectionSort.Original else sort,{it.title},{it.subtitle},{it.addedAt},{it.album})}
    val listState = rememberLazyListState()
    // Followed from beside the page: read in it, each row that passed made the whole page anew.
    LaunchedEffect(visible) {
        if (visible.isNotEmpty()) snapshotFlow { listState.firstVisibleItemIndex }.collect { first ->
            val start = (first - 5).coerceIn(0, visible.size)
            val window = visible.subList(start, minOf(start + 40, visible.size)).map { it.value }
            playCounts.enqueue(window, dataSaverOn(context))
        }
    }
    val tracks=remember(songs,data,playlist,collectionId) {songs.mapNotNull {it.track()}.map {it.copy(albumId=if(playlist) it.albumId else collectionId,album=if(playlist) it.album else data.title,
        artworkUrl=if(playlist) it.artworkUrl else data.artworkUrl?:it.artworkUrl,artist=it.artist.ifBlank {if(playlist) "" else data.artistName},artistId=it.artistId?:data.artistId.takeUnless {playlist})}}
    // While later pages are still loading, hold the request so the queue gets the whole collection.
    var pendingPlay by remember(collectionId) {mutableStateOf<Pair<Int?,Boolean>?>(null)}
    var pendingDownload by remember(collectionId) {mutableStateOf(false)}
    var downloading by remember(collectionId) {mutableStateOf(false)}
    LaunchedEffect(complete,pendingDownload) {
        if(!complete || !pendingDownload) return@LaunchedEffect
        try {requestCollectionDownload(context,tracks,onNotice)}
        finally {pendingDownload=false;downloading=false}
    }
    // 4.3.2: a tapped song that started before every page loaded; the rest is appended once they have.
    var growing by remember(collectionId) {mutableStateOf<Pair<String,Int>?>(null)}
    fun play(index:Int?=null,shuffle:Boolean=false) {
        if(tracks.isEmpty()) return
        // Play and Shuffle mean the whole collection. One row of a list that is labelled as partial plays from what is loaded.
        if(index==null || shuffle) caps.playAll.reason?.let {onNotice(it);return}
        // A tapped row plays at once from what is loaded, when the list is in its own order so later pages belong at
        // the end. Play, Shuffle and a sorted list still wait for every page: a fair shuffle or sort needs them all.
        val inOrder=sort==CollectionSort.Original || remoteSort==sort
        if(!complete && (index==null || shuffle || !inOrder)) {pendingPlay=index to shuffle;onNotice(string(R.string.starting_once_all_songs_load));return}
        val queue=ordered.mapNotNull {tracks.getOrNull(it.index)}
        val start=if(index==null) 0 else ordered.indexOfFirst {it.index==index}.coerceAtLeast(0)
        if(index!=null && !shuffle) queue.getOrNull(start)?.let {SongTaps.tapped("yt:${it.videoId}")}
        if(!complete) growing=playback.playGrowingCollection(queue,start,data.title) to queue.size
        else {growing=null;playback.playCollection(queue,start,data.title,shuffle)}
    }
    LaunchedEffect(complete,growing) {
        val (request,loaded)=growing?:return@LaunchedEffect
        if(!complete) return@LaunchedEffect
        growing=null
        // A queue holds at most 2,000 songs, as a whole-collection play does.
        val rest=ordered.mapNotNull {tracks.getOrNull(it.index)}.drop(loaded).take((2000-loaded).coerceAtLeast(0))
        playback.appendToCollection(request,rest)
    }
    LaunchedEffect(complete,pendingPlay) {
        val (index,shuffle)=pendingPlay?:return@LaunchedEffect
        if(!complete || tracks.isEmpty()) return@LaunchedEffect
        pendingPlay=null
        play(index,shuffle)
    }
    LazyColumn(Modifier.fillMaxSize().background(tone).testTag(if(playlist) "playlist_detail" else "album_detail"),
        state = listState,
        contentPadding=PaddingValues(bottom=bottom)) {
        item {
            Box(Modifier.fillMaxWidth().height(height)) {
                if (!playlist) {
                    val heroVisible by remember(listState) { derivedStateOf { listState.firstVisibleItemIndex == 0 } }
                    val albumArtist = data.artistName.ifBlank { tracks.firstOrNull()?.artist.orEmpty() }
                    AlbumHeroArtwork(
                        collectionId = collectionId,
                        albumTitle = shownTitle,
                        artistName = albumArtist,
                        leadTrackTitle = tracks.firstOrNull()?.title,
                        artworkUrl = data.artworkUrl,
                        active = heroVisible && model.sheet.isEmpty(),
                        modifier = Modifier.fillMaxSize().testTag("collection_artwork"),
                        onAnimatedToneChanged = { animatedTone = it },
                    )
                } else {
                    CatalogArtwork(data.artworkUrl,collectionId,Modifier.fillMaxSize().testTag("collection_artwork"))
                }
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Black.copy(alpha=.18f),.46f to Color.Transparent,1f to tone)))
                Box(Modifier.statusBarsPadding().padding(horizontal=16.dp)) {BackHeading(string(R.string.back),model::back,overPicture=true)}
                val canSendCollection = wifiSyncShown && tracks.isNotEmpty() && wifiSyncLink?.connected != null
                if(manageable || canSendCollection) Box(Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(horizontal=RiffSpace.item)) {
                    IconButton({ uiHaptic(); playlistMenu=true},modifier=Modifier.testTag("playlist_options")) {
                        Icon(Icons.Rounded.MoreVert,string(R.string.playlist_options),tint=White)
                    }
                    SongActionMenu(playlistMenu,{playlistMenu=false}) {
                        SendCollectionToLaptopActions(tracks, onNotice) { playlistMenu = false }
                        if (manageable) {
                            SongActionItem(string(R.string.rename_playlist)) {playlistMenu=false;renaming=true}
                            SongActionItem(string(R.string.delete_playlist)) {playlistMenu=false;deleting=true}
                        }
                    }
                }
                Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(RiffCollection.inner),
                    horizontalAlignment=Alignment.CenterHorizontally) {
                    Text(shownTitle,color=White,style=LocalTextStyle.current.merge(RiffCollection.title),textAlign=TextAlign.Center,maxLines=3,overflow=TextOverflow.Ellipsis,
                        modifier=Modifier.fillMaxWidth())
                    if(data.artistName.isNotBlank()) Text(data.artistName,color=White.copy(alpha=.8f),style=LocalTextStyle.current.merge(RiffCollection.artist),
                        textAlign=TextAlign.Center,
                        modifier=Modifier.padding(top=6.dp).then(if(data.artistId!=null) Modifier.clickable { uiHaptic(); model.openCollection(data.artistId,data.artistName)} else Modifier))
                    if(data.subtitle.isNotBlank() && data.subtitle.length<200) Text(data.subtitle,color=White.copy(alpha=.76f),
                        fontSize=RiffOverPicture.headerLine,textAlign=TextAlign.Center,modifier=Modifier.fillMaxWidth().padding(top=RiffOverPicture.headerLineGap),maxLines=3)
                    collectionSummary(data.headerSongCount,songs,complete)?.let {
                        Text(it,color=White.copy(alpha=.76f),fontSize=RiffOverPicture.headerLine,textAlign=TextAlign.Center,
                            modifier=Modifier.fillMaxWidth().padding(top=RiffOverPicture.headerLineGap).testTag("collection_summary"))
                    }
                }
            }
        }
        if(tracks.isNotEmpty()) item {
            Row(Modifier.fillMaxWidth().padding(horizontal=RiffCollection.edge,vertical=RiffSpace.rowGap),verticalAlignment=Alignment.CenterVertically,
                horizontalArrangement=Arrangement.spacedBy(RiffCollection.between)) {
                FilledTonalIconButton({ uiHaptic(); play(tracks.indices.random(),true)},enabled=caps.playAll !is Capability.Unavailable,modifier=Modifier.size(RiffCollection.round).testTag("album_shuffle"),
                    colors=IconButtonDefaults.filledTonalIconButtonColors(containerColor=White.copy(alpha=.12f))) {Icon(Icons.Rounded.Shuffle,if(playlist) string(R.string.shuffle_playlist) else string(R.string.shuffle_album),tint=White)}
                Button({ uiHaptic(); play()},enabled=caps.playAll !is Capability.Unavailable,modifier=Modifier.weight(1f).height(RiffCollection.play).testTag("album_play"),shape=RoundedCornerShape(50),
                    colors=ButtonDefaults.buttonColors(containerColor=White,contentColor=tone)) {
                    Icon(Icons.Rounded.PlayArrow,null);Spacer(Modifier.width(8.dp));Text(string(R.string.play),fontSize=22.sp.larger(),fontWeight=FontWeight.SemiBold)
                }
                FilledTonalIconButton({if(!caps.save.available) onNotice(caps.save.reason?:CHECKING_ACCOUNT_NOTICE) else scope.launch {
                    provider.saveAlbum(collectionId).fold(onSuccess={uiHaptic(HapticCue.Confirm);onNotice(if(playlist) string(R.string.playlist_saved_to_youtube_music) else string(R.string.album_saved_to_youtube_music))},onFailure={uiHaptic(HapticCue.Reject);onNotice(it.message?:string(R.string.could_not_save_collection))})
                }},modifier=Modifier.size(RiffCollection.round).testTag("album_save"),colors=IconButtonDefaults.filledTonalIconButtonColors(containerColor=White.copy(alpha=.12f))) {
                    Icon(Icons.Rounded.Add,if(playlist) string(R.string.save_playlist) else string(R.string.save_album),tint=White)
                }
            }
        }
        if(tracks.isNotEmpty()) item {
            OutlinedButton(onClick={uiHaptic();downloading=true;pendingDownload=true
                if(!complete) onNotice(string(R.string.download_will_start_once_all_songs_load))},enabled=!downloading && caps.downloadAll !is Capability.Unavailable,
                modifier=Modifier.fillMaxWidth().padding(horizontal=RiffCollection.edge).testTag("collection_download_all"),shape=RoundedCornerShape(50)) {
                Icon(Icons.Rounded.Download,null);Spacer(Modifier.width(8.dp))
                Text(if(downloading && !complete) string(R.string.waiting_for_all_songs) else if(downloading) string(R.string.queuing_downloads) else string(R.string.download_all_songs),color=White)
            }
        }
        source.truncation?.let {cut->item {
            Text(cut.label,color=White.copy(alpha=.82f),fontSize=14.sp.larger(),modifier=Modifier.padding(horizontal=20.dp,vertical=8.dp).testTag("collection_truncated"))
        }}
        if(loadingError!=null) item {
            Column(Modifier.padding(horizontal=20.dp)) {
                Text(loadingError,color=Pink)
                TextButton(onClick=hapticClick(onRetry)) {Text(string(R.string.retry_loading_songs))}
            }
        }
        if(data.description.isNotBlank()) item {
            Column(Modifier.padding(horizontal=20.dp,vertical=12.dp)) {
                Text(data.description,color=White.copy(alpha=.78f),fontSize=16.sp.larger(),maxLines=if(expanded) Int.MAX_VALUE else 3,overflow=TextOverflow.Ellipsis)
                TextButton({ uiHaptic(); expanded=!expanded}) {Text(if(expanded) string(R.string.less) else string(R.string.more),color=White)}
            }
        }
        item {CollectionTools(if(playlist) string(R.string.this_playlist) else string(R.string.this_album),query,{query=it},sort,{option->
            val endpoint=source.sortEndpoints[option]
            if(endpoint!=null) {
                sorting=true
                scope.launch {
                    try {provider.sortedCollection(collectionId,endpoint).fold(onSuccess={
                        sortedPage=it;remoteSort=option;sortName=option.name
                    },onFailure={onNotice(it.message?:string(R.string.could_not_sort_playlist))})} finally {sorting=false}
                }
            } else {sortedPage=null;remoteSort=null;sortName=option.name}
        },songs.any {it.addedAt!=null},playlist,source.sortEndpoints.keys,sorting || !caps.sort.available)}
        if(sorting) item {Text(string(R.string.sorting_playlist),color=Muted,modifier=Modifier.padding(horizontal=20.dp))}
        if(!complete) item {Text(string(R.string.loading_more_songs_x_so_far, songs.size),color=White.copy(alpha=.7f),fontSize=14.sp.larger(),
            modifier=Modifier.padding(horizontal=20.dp,vertical=8.dp).testTag("collection_loading_more"))}
        if(query.isNotBlank() && visible.isEmpty()) item {Text(string(R.string.no_songs_match_this_search),color=Muted,modifier=Modifier.padding(20.dp))}
        itemsIndexed(visible,key={_,entry->"album:${entry.index}:${entry.value.key()}"},contentType={_,_->if(playlist) "playlist_song" else "album_song"}) {_,entry->
            val index=entry.index;val card=entry.value
            var menu by remember {mutableStateOf(false)}
            val selection=LocalSongSelection.current;val occurrence="album:$index:${card.key()}"
            val track=remember(card) {card.track()?.takeIf {!it.isLive}}
            val pick:(()->Unit)?=if(selection!=null && track!=null) ({uiHaptic(if(selection.active) HapticCue.Check else HapticCue.SelectStart);selection.toggle(occurrence,track)}) else null
            val picking=pick!=null && selection?.active==true;val picked=pick!=null && selection?.contains(occurrence)==true
            val isPlaying by remember(playback, card.videoId) { derivedStateOf { playback.state.mediaId == "yt:${card.videoId}" } }
            Column(lively().padding(horizontal=20.dp)) {
                HorizontalDivider(color=White.copy(alpha=.1f))
                Row(Modifier.fillMaxWidth().heightIn(min=if(playlist) RiffCollection.row else RiffCollection.track)
                    .selectionCheck(picking,picked)
                    .then(if(pick==null) Modifier else Modifier.semantics {selected=picked
                        customActions=listOf(CustomAccessibilityAction(string(if(picked) R.string.selection_unselect else R.string.selection_select)) {pick();true})})
                    .combinedClickable(onLongClick=pick,onClick=if(picking) pick!! else ({ uiHaptic(); play(index)})).testTag("album_track_$index"),verticalAlignment=Alignment.CenterVertically) {
                    Text(if(isPlaying) "\u2022" else if(provider.songLikes[card.videoId]==true) "★" else "",
                        color=White.copy(alpha=.7f),modifier=Modifier.width(if(playlist) 0.dp else RiffCollection.mark))
                    if(!playlist) Text("${index+1}",color=White.copy(alpha=.65f),fontSize=18.sp.larger(),modifier=Modifier.width(RiffCollection.number))
                    if(playlist) {
                        CatalogArtwork(card.artworkUrl,card.key(),Modifier.size(RiffCollection.cover).clip(RoundedCornerShape(RiffCollection.coverCorner)).testTag("playlist_art_$index"))
                        val artistText = playerArtistLabel(card.track()?.artist ?: card.subtitle)
                        val resolvedPlays = card.facts?.count?.trim()?.takeIf {it.isNotEmpty()} ?: playCounts.shown(card.videoId)
                        val subtitle = listOfNotNull(artistText.takeIf {it.isNotBlank()}, resolvedPlays).joinToString(" · ")
                        Column(Modifier.weight(1f).padding(start=RiffCollection.coverGap,top=RiffSpace.chipGap,bottom=RiffSpace.chipGap)) {
                            Text(card.title,color=White,fontSize=RiffCollection.name,maxLines=1,overflow=TextOverflow.Ellipsis)
                            Text(subtitle,color=White.copy(alpha=.64f),fontSize=RiffCollection.line,maxLines=1,overflow=TextOverflow.Ellipsis,modifier=Modifier.testTag("playlist_artist_$index"))
                        }
                    } else {
                        val plays = card.facts?.count?.trim()?.takeIf {it.isNotEmpty()} ?: playCounts.shown(card.videoId)
                        Column(Modifier.weight(1f).padding(vertical=RiffSpace.chipGap)) {
                            Text(card.title,color=White,fontSize=RiffCollection.trackName,maxLines=1,overflow=TextOverflow.Ellipsis)
                            if(plays!=null) Text(plays,color=White.copy(alpha=.64f),style=RiffArtist.small,maxLines=1,overflow=TextOverflow.Ellipsis,modifier=Modifier.testTag("album_plays_$index"))
                        }
                    }
                    card.durationMs?.takeIf {it>0}?.let {ms->
                        Text(trackLength(ms),color=White.copy(alpha=.64f),style=RiffArtist.small,maxLines=1,modifier=Modifier.padding(start=RiffSpace.item).testTag("album_length_$index"))
                    }
                    Box {IconButton({ uiHaptic(); menu=true}) {Icon(Icons.Rounded.MoreVert,string(R.string.song_options),tint=White.copy(alpha=.6f))}
                        SongActionMenu(menu,{menu=false}) {
                            card.track()?.let {DownloadSongAction(it,onNotice,onDismiss={menu=false},scope=scope);AddToPlaylistAction(it,{menu=false}) {playlistTrack=it}}
                            if(caps.removeEntries.available && card.setVideoId!=null) SongActionItem(string(R.string.remove_from_playlist_2)) {menu=false;removing=card}
                            SongActionItem("Add to queue",onClick={ menu=false;scope.launch {enqueueRealTrack(provider,playback,card,onNotice)}})
                            SendToLaptopActions(card.track()) {menu=false}
                            card.track()?.let {EncoreHistoryAction(EncoreKind.SONG,encoreSongKey(it.videoId),card.title) {menu=false}}
                        }
                    }
                }
            }
        }
    }
}
