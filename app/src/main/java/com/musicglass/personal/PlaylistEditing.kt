package com.musicglass.personal

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.json.*

/** HTTP 200 can still contain a failed edit. Never report an unacknowledged save. */
internal fun playlistEditAccepted(body:String):Boolean=runCatching {
    val root=Json.parseToJsonElement(body).jsonObject
    root["error"]==null && root["status"]?.jsonPrimitive?.contentOrNull=="STATUS_SUCCEEDED"
}.getOrDefault(false)

/** A provider visitor/session refresh may cancel its request, never the whole picker coroutine. */
internal suspend fun <T> sessionSafeMutation(block:suspend ()->T):Result<T> = supervisorScope {
    try {Result.success(async(Dispatchers.IO) {block()}.await())}
    catch(error:CancellationException) {ensureActive();Result.failure(IllegalStateException(string(R.string.youtube_music_refreshed_its_session_retry_th)))}
    catch(error:MutationUnconfirmed) {Result.failure(error)}
    catch(error:Exception) {Result.failure(IllegalStateException(error.message?.takeIf {!it.contains("http",true)}?:string(R.string.youtube_music_could_not_update_this_playlist)))}
}

/**
 * One result for each destination. [unconfirmed] are among [failures]: sent, with no answer that could be
 * read back. They stay selected like any other failure; the next attempt reads the playlist before sending.
 */
internal data class PlaylistBatchResult(val completed:Set<String>,val failures:Map<String,String>,val unconfirmed:Set<String> = emptySet()) {
    fun summary():String = listOfNotNull(string(R.string.x_saved_x_could_not_be_updated, completed.size, failures.size),
        if(unconfirmed.isNotEmpty()) quantity(R.plurals.n_not_confirmed_by_youtube_music, unconfirmed.size) else null,
        string(R.string.x_retry_the_remaining_selections, failures.values.first().trimEnd('.'))).joinToString(" ")
}
internal suspend fun addToSelectedPlaylists(ids:Set<String>,add:suspend (String)->Result<Unit>):PlaylistBatchResult {
    val completed=linkedSetOf<String>();val failures=linkedMapOf<String,String>();val unconfirmed=linkedSetOf<String>()
    ids.forEach {id->add(id).fold(onSuccess={completed+=id},onFailure={error->
        if(error is kotlinx.coroutines.CancellationException) throw error
        failures[id]=error.message?:string(R.string.could_not_update_playlist)
        if(error is MutationUnconfirmed) unconfirmed+=id
    })}
    return PlaylistBatchResult(completed,failures,unconfirmed)
}
/**
 * Adds [track] to one playlist: read it whole, refuse a read-only or partly loaded one, leave a song that
 * is already there alone, and only then send the edit.
 */
internal suspend fun addTrackToPlaylist(reader:ProviderCatalogReader,mutations:ProviderMutations,id:String,name:String,track:ProviderTrack):Result<Unit> =
    reader.completeCollection(id).fold(onSuccess={page->
        when {
            !page.editable -> Result.failure(IllegalStateException("$name is read-only"))
            page.albumTracks.any {it.videoId==track.videoId} -> Result.success(Unit)
            // Past the part that is loaded the song may already be there, and adding it again would add it twice.
            page.truncation!=null -> Result.failure(IllegalStateException("$name is too large for Riff to check for this song"))
            else -> mutations.addPlaylistSong(id,track.videoId)
        }
    },onFailure={Result.failure(it)})
internal const val PLAYLIST_SCAN_CONCURRENCY = 4

/**
 * Cache-first, bounded-parallel scan of [playlistIds] for [targetVideoIds]. Calls [onPlaylistScanned] progressively
 * as each playlist resolves (cached playlists resolve immediately; uncached ones run at most [concurrency] in flight).
 */
internal suspend fun scanPlaylistsForTracks(
    playlistIds: List<String>,
    targetVideoIds: Set<String>,
    concurrency: Int = PLAYLIST_SCAN_CONCURRENCY,
    dispatcher: CoroutineDispatcher = Dispatchers.IO,
    loadPlaylist: suspend (String) -> Result<CatalogPage>,
    onPlaylistScanned: (playlistId: String, matchedCount: Int) -> Unit,
) = coroutineScope {
    if (playlistIds.isEmpty() || targetVideoIds.isEmpty()) return@coroutineScope
    val gate = Semaphore(concurrency.coerceAtLeast(1))
    val callerContext = currentCoroutineContext()
    playlistIds.map { id ->
        async(dispatcher) {
            gate.withPermit {
                loadPlaylist(id).onSuccess { page ->
                    val existing = page.albumTracks.mapTo(HashSet(page.albumTracks.size * 2)) { it.videoId }
                    val matched = targetVideoIds.count { it in existing }
                    withContext(callerContext) {
                        onPlaylistScanned(id, matched)
                    }
                }
            }
        }
    }.awaitAll()
}

@Composable internal fun PlaylistPicker(track:ProviderTrack,onDismiss:()->Unit,onNotice:(String)->Unit)=PlaylistPicker(listOf(track),onDismiss,onNotice)
/** Feature 22: [tracks] in the order picked, to every playlist chosen; songs already in a playlist are greyed out and left alone. */
@Composable internal fun PlaylistPicker(tracks:List<ProviderTrack>,onDismiss:()->Unit,onNotice:(String)->Unit) {
    val track=tracks.firstOrNull() ?: run { LaunchedEffect(Unit) { onDismiss() }; return }
    val targetIds=remember(tracks) {tracks.map {it.videoId}.filter {it.isNotBlank()}.toSet()}
    val provider=YouTubeMusicProvider.shared(LocalContext.current)
    val scope=rememberCoroutineScope()
    var pages by remember {mutableStateOf<List<ProviderHomeCard>>(emptyList())}
    var selected by remember(provider.authRevision) {mutableStateOf(setOf<String>())}
    var matchedCounts by remember(provider.authRevision, targetIds) {mutableStateOf<Map<String,Int>>(emptyMap())}
    var scanning by remember(provider.authRevision, targetIds) {mutableStateOf(false)}
    var loading by remember {mutableStateOf(true)};var busy by remember {mutableStateOf(false)}
    var error by remember {mutableStateOf<String?>(null)};var progress by remember {mutableStateOf("")}
    var retry by remember {mutableIntStateOf(0)}
    var naming by remember {mutableStateOf(false)};var newName by remember {mutableStateOf("")}
    fun create() {
        val name=newName.trim();if(name.isEmpty() || busy) return
        busy=true;error=null;progress=name;val revision=provider.authRevision
        scope.launch {
            val result=if(provider.authRevision!=revision) Result.failure(IllegalStateException(string(R.string.account_changed)))
                else if(tracks.size==1) newPlaylistWith(provider,name,track) else newPlaylistWithAll(provider,name,tracks)
            busy=false;provider.refreshLibraryIndex()
            result.fold(onSuccess={uiHaptic(HapticCue.Confirm);onNotice(string(R.string.added_to_new_playlist_x,name));onDismiss()},
                onFailure={uiHaptic(HapticCue.Reject);error=it.message;naming=false;newName="";retry++})
        }
    }
    LaunchedEffect(provider.authRevision,retry) {
        loading=true;error=null
        provider.editablePlaylists().fold(onSuccess={pages=it},onFailure={error=it.message});loading=false
    }
    LaunchedEffect(pages, targetIds, provider.authRevision) {
        val ids=pages.mapNotNull {it.browseId}
        if(ids.isEmpty() || targetIds.isEmpty()) { scanning=false; return@LaunchedEffect }
        scanning=true
        try {
            scanPlaylistsForTracks(
                playlistIds = ids,
                targetVideoIds = targetIds,
                loadPlaylist = { id -> provider.completeCollection(id) },
                onPlaylistScanned = { id, count ->
                    matchedCounts = matchedCounts + (id to count)
                    if(count >= targetIds.size) selected = selected - id
                },
            )
        } finally {
            scanning=false
        }
    }
    FrostedAlertDialog(onDismissRequest={if(!busy) onDismiss()},title={Text(string(R.string.add_to_playlists))},
        text={Column(Modifier.testTag("playlist_picker")) {
            Text(if(tracks.size==1) track.title else string(R.string.selection_songs,tracks.size),maxLines=1,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            if(loading || busy || scanning) LinearProgressIndicator(Modifier.fillMaxWidth())
            if(busy) Text(progress)
            error?.let {Text(it,color=Pink);if(pages.isEmpty()) TextButton({retry++}) {Text(string(R.string.retry))}}
            if(!loading && error==null && pages.isEmpty() && !naming) Text(string(R.string.no_playlists_yet_make_one))
            LazyColumn(Modifier.heightIn(max=360.dp)) {items(pages,key={it.key()}) {card->
                val id=card.browseId?:return@items
                val matched=matchedCounts[id]?:0
                val alreadyIn=targetIds.isNotEmpty() && matched>=targetIds.size
                val rowEnabled=!busy && !alreadyIn
                Row(
                    Modifier.fillMaxWidth()
                        .alpha(if(alreadyIn) 0.45f else 1f)
                        .clickable(enabled=rowEnabled) {selected=if(id in selected) selected-id else selected+id;uiHaptic(HapticCue.Selection)}
                        .padding(vertical=6.dp),
                    verticalAlignment=androidx.compose.ui.Alignment.CenterVertically,
                ) {
                    Checkbox(
                        checked = alreadyIn || (id in selected),
                        enabled = rowEnabled,
                        onCheckedChange = if(!rowEnabled) null else {value->selected=if(value) selected+id else selected-id;uiHaptic(HapticCue.Selection)},
                    )
                    Column(Modifier.weight(1f)) {
                        Text(card.title,maxLines=2,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        when {
                            alreadyIn -> Text(string(R.string.playlist_already_in),style=MaterialTheme.typography.bodySmall,color=Muted,maxLines=1)
                            matched>0 -> Text(string(R.string.playlist_partly_in,matched,targetIds.size),style=MaterialTheme.typography.bodySmall,color=Muted,maxLines=1)
                        }
                    }
                }
            }}
            if(!loading && provider.signedIn) {
                if(naming) Row(verticalAlignment=androidx.compose.ui.Alignment.CenterVertically) {
                    OutlinedTextField(newName,{newName=it.take(PLAYLIST_TITLE_LIMIT)},enabled=!busy,singleLine=true,
                        label={Text(string(R.string.playlist_name))},modifier=Modifier.weight(1f).testTag("new_playlist_name"))
                    TextButton(enabled=newName.isNotBlank() && !busy,onClick={create()},modifier=Modifier.testTag("create_playlist")) {Text(string(R.string.create))}
                } else TextButton(enabled=!busy,onClick={naming=true;uiHaptic(HapticCue.Selection)},modifier=Modifier.testTag("new_playlist")) {Text(string(R.string.new_playlist))}
            }
        }},confirmButton={TextButton(enabled=selected.isNotEmpty() && !busy && !loading,onClick={
            busy=true;error=null;val revision=provider.authRevision;val requested=selected
            scope.launch {
                var alreadyThere=0
                val result=addToSelectedPlaylists(requested) {id->
                    progress=pages.firstOrNull {it.browseId==id}?.title.orEmpty()
                    if(provider.authRevision!=revision) Result.failure(IllegalStateException(string(R.string.account_changed)))
                    else if(tracks.size==1) addTrackToPlaylist(provider,provider,id,progress,track)
                    else addTracksToPlaylist(provider,provider,id,progress,tracks) {provider.authRevision==revision}.map {alreadyThere+=it.alreadyThere}
                }
                selected=selected-result.completed;busy=false
                if(result.completed.isNotEmpty()) provider.refreshLibraryIndex()
                if(result.failures.isEmpty()) {uiHaptic(HapticCue.Confirm);onNotice(listOfNotNull(string(R.string.song_saved_in_x_playlists, result.completed.size),
                    if(alreadyThere>0) quantity(R.plurals.n_songs_already_there,alreadyThere) else null).joinToString(" "));onDismiss()}
                else {uiHaptic(HapticCue.Reject);error=result.summary()}
            }
        }) {Text(if(busy) string(R.string.saving) else string(R.string.add_to_x_playlists, selected.size))}},
        dismissButton={TextButton(enabled=!busy,onClick=onDismiss) {Text(string(R.string.cancel))}})
}

/**
 * Q18-081: a new playlist with [track] in it. A playlist made a moment ago cannot hold the song yet, so it is
 * added without reading first. When the add fails the playlist is still made; the message says so.
 */
internal suspend fun newPlaylistWith(mutations:ProviderMutations,name:String,track:ProviderTrack):Result<String> {
    val id=mutations.createPlaylist(name).getOrElse {return Result.failure(it)}
    return mutations.addPlaylistSong(id,track.videoId).fold(onSuccess={Result.success(id)},
        onFailure={Result.failure(IllegalStateException(string(R.string.x_was_made_the_song_was_not_added,name.trim(),it.message.orEmpty().trimEnd('.'))))})
}

/**
 * Feature 12: a new private playlist holding [tracks] in their order, added one at a time ([added] hears each count).
 * Once made, the playlist stays even when some songs could not be added; the result says how many were.
 */
internal suspend fun newPlaylistWithAll(mutations:ProviderMutations,name:String,tracks:List<ProviderTrack>,added:(Int)->Unit={}):Result<Int> {
    val id=mutations.createPlaylist(name).getOrElse {return Result.failure(it)}
    var count=0
    for(track in tracks) if(mutations.addPlaylistSong(id,track.videoId).isSuccess) added(++count)
    return Result.success(count)
}

/** Feature 12, "Save to YouTube Music": Encore's top songs as a new private playlist, named as the owner likes. */
@Composable internal fun SaveTracksPlaylistDialog(provider:YouTubeMusicProvider,suggested:String,tracks:List<ProviderTrack>,onDismiss:()->Unit,onSaved:(String,Int)->Unit) {
    val scope=rememberCoroutineScope()
    var name by remember {mutableStateOf(suggested.take(PLAYLIST_TITLE_LIMIT))};var busy by remember {mutableStateOf(false)}
    var done by remember {mutableStateOf(0)};var error by remember {mutableStateOf<String?>(null)}
    FrostedAlertDialog(onDismissRequest={if(!busy) onDismiss()},title={Text(string(R.string.encore_save_playlist))},
        text={Column(Modifier.testTag("encore_save_dialog")) {
            OutlinedTextField(name,{name=it.take(PLAYLIST_TITLE_LIMIT)},enabled=!busy,singleLine=true,
                label={Text(string(R.string.playlist_name))},modifier=Modifier.fillMaxWidth().testTag("encore_save_name"))
            val got=rememberSteady(done.toFloat()/tracks.size.coerceAtLeast(1))
            if(busy) LinearProgressIndicator({got.value},Modifier.fillMaxWidth().padding(top=RiffSpace.item))
            Text(string(R.string.encore_save_playlist_detail,tracks.size),color=Muted,modifier=Modifier.padding(top=RiffSpace.item))
            error?.let {Text(it,color=Pink,modifier=Modifier.padding(top=RiffSpace.item))}
        }},
        confirmButton={TextButton(enabled=name.isNotBlank() && !busy && tracks.isNotEmpty(),modifier=Modifier.testTag("encore_save_confirm"),onClick={
            busy=true;error=null;done=0;val title=name.trim();val revision=provider.authRevision
            scope.launch {
                newPlaylistWithAll(provider,title,tracks) {done=it}.fold(onSuccess={count->
                    provider.refreshLibraryIndex()
                    if(provider.authRevision==revision) {uiHaptic(HapticCue.Confirm);onSaved(title,count)} else {busy=false;onDismiss()}
                },onFailure={uiHaptic(HapticCue.Reject);error=it.message;busy=false})
            }
        }) {Text(if(busy) string(R.string.saving) else string(R.string.save))}},
        dismissButton={TextButton(enabled=!busy,onClick=onDismiss) {Text(string(R.string.cancel))}})
}

/** Q18-081: Library's New playlist. An empty private playlist on the account; [onCreated] hears its name. */
@Composable internal fun NewPlaylistDialog(provider:YouTubeMusicProvider,onDismiss:()->Unit,more:@Composable ()->Unit={},onCreated:(String)->Unit) {
    val scope=rememberCoroutineScope()
    var name by remember {mutableStateOf("")};var busy by remember {mutableStateOf(false)};var error by remember {mutableStateOf<String?>(null)}
    FrostedAlertDialog(onDismissRequest={if(!busy) onDismiss()},title={Text(string(R.string.new_playlist))},
        text={Column(Modifier.testTag("new_playlist_dialog")) {
            OutlinedTextField(name,{name=it.take(PLAYLIST_TITLE_LIMIT)},enabled=!busy,singleLine=true,
                label={Text(string(R.string.playlist_name))},modifier=Modifier.fillMaxWidth().testTag("new_playlist_name"))
            if(busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top=RiffSpace.item))
            error?.let {Text(it,color=Pink,modifier=Modifier.padding(top=RiffSpace.item))}
            if(!busy) Box(Modifier.padding(top=RiffSpace.item)) {more()}
        }},
        confirmButton={TextButton(enabled=name.isNotBlank() && !busy,modifier=Modifier.testTag("create_playlist"),onClick={
            busy=true;error=null;val title=name.trim()
            scope.launch {
                provider.createPlaylist(title).fold(onSuccess={uiHaptic(HapticCue.Confirm);provider.refreshLibraryIndex();onCreated(title)},
                    onFailure={uiHaptic(HapticCue.Reject);error=it.message;busy=false})
            }
        }) {Text(string(R.string.create))}},
        dismissButton={TextButton(enabled=!busy,onClick=onDismiss) {Text(string(R.string.cancel))}})
}

/** Q18-104: a new name for a playlist the account can edit. */
@Composable internal fun RenamePlaylistDialog(provider:YouTubeMusicProvider,id:String,current:String,onDismiss:()->Unit,onRenamed:(String)->Unit) {
    val scope=rememberCoroutineScope()
    var name by remember {mutableStateOf(current)};var busy by remember {mutableStateOf(false)};var error by remember {mutableStateOf<String?>(null)}
    FrostedAlertDialog(onDismissRequest={if(!busy) onDismiss()},title={Text(string(R.string.rename_playlist))},
        text={Column(Modifier.testTag("rename_playlist_dialog")) {
            OutlinedTextField(name,{name=it.take(PLAYLIST_TITLE_LIMIT)},enabled=!busy,singleLine=true,
                label={Text(string(R.string.playlist_name))},modifier=Modifier.fillMaxWidth().testTag("rename_playlist_name"))
            if(busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top=RiffSpace.item))
            error?.let {Text(it,color=Pink,modifier=Modifier.padding(top=RiffSpace.item))}
        }},
        confirmButton={TextButton(enabled=name.isNotBlank() && name.trim()!=current && !busy,modifier=Modifier.testTag("rename_playlist_confirm"),onClick={
            busy=true;error=null;val title=name.trim()
            scope.launch {
                provider.renamePlaylist(id,title).fold(onSuccess={uiHaptic(HapticCue.Confirm);provider.refreshLibraryIndex();onRenamed(title)},
                    onFailure={uiHaptic(HapticCue.Reject);error=it.message;busy=false})
            }
        }) {Text(string(R.string.save))}},
        dismissButton={TextButton(enabled=!busy,onClick=onDismiss,modifier=Modifier.testTag("rename_playlist_cancel")) {Text(string(R.string.cancel))}})
}

/** Q18-104: asks first, naming the playlist and that YouTube Music loses it too. */
@Composable internal fun DeletePlaylistDialog(provider:YouTubeMusicProvider,id:String,title:String,onDismiss:()->Unit,onDeleted:()->Unit) {
    val scope=rememberCoroutineScope()
    var busy by remember {mutableStateOf(false)};var error by remember {mutableStateOf<String?>(null)}
    FrostedAlertDialog(onDismissRequest={if(!busy) onDismiss()},title={Text(string(R.string.delete_x_q,title))},
        text={Column(Modifier.testTag("delete_playlist_dialog")) {
            Text(string(R.string.delete_playlist_body))
            if(busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top=RiffSpace.item))
            error?.let {Text(it,color=Pink,modifier=Modifier.padding(top=RiffSpace.item))}
        }},
        confirmButton={TextButton(enabled=!busy,modifier=Modifier.testTag("delete_playlist_confirm"),onClick={
            busy=true;error=null
            scope.launch {
                provider.deletePlaylist(id).fold(onSuccess={uiHaptic(HapticCue.Confirm);provider.refreshLibraryIndex();onDeleted()},
                    onFailure={uiHaptic(HapticCue.Reject);error=it.message;busy=false})
            }
        }) {Text(string(R.string.delete),color=Pink)}},
        dismissButton={TextButton(enabled=!busy,onClick=onDismiss,modifier=Modifier.testTag("delete_playlist_cancel")) {Text(string(R.string.cancel))}})
}

/** Shared action used by player, search, album and playlist rows. */
@Composable internal fun AddToPlaylistAction(track:ProviderTrack,onDismiss:()->Unit,onSelect:(ProviderTrack)->Unit) {
    if(track.isMusic && !track.isLive) SongActionItem("Add to playlist") {onDismiss();uiHaptic();onSelect(track)}
}
