package com.musicglass.desktop
import com.musicglass.data.*
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.*
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal enum class AccountLibraryKind(val label:String,val browseId:String) {
    Playlists("Playlists","FEmusic_liked_playlists"),Favorites("Liked songs","VLLM"),Albums("Albums","FEmusic_liked_albums"),Artists("Artists","FEmusic_library_corpus_track_artists"),
    /** Owner, 11 December 2026: the account's saved library songs, as the phone's Songs list reads them; Liked songs (VLLM) also holds songs only given a thumbs up. */
    Songs("Songs","FEmusic_liked_videos"),
    /**
     * Owner, 11 December 2026 ("please dont find artists from the artist page for the all page"): the library's main
     * page, as YouTube Music shows it (the phone's "All"): the collections and artists the account keeps, in its order.
     */
    Landing("Library","FEmusic_library_landing")
}
internal data class AccountLibraryView(val owner:String?=null,val pages:Map<AccountLibraryKind,PageState<ProviderHomeCard>> = emptyMap(),val refreshing:Boolean=false,val message:String?=null,val connected:Boolean=false)
/** Android ProviderLibraryRepository read facade. The stable owner and content revision are part of this cache's identity. */
internal class ProviderLibrary(val token:AccountToken,val revision:Long,private val request:suspend (DesktopCommand.BrowseProvider)->DesktopCatalogPage,private val current:()->Boolean,private val mutations:AccountMutationClient?) {
    constructor(token:AccountToken,revision:Long,request:suspend(DesktopCommand.BrowseProvider)->DesktopCatalogPage,current:()->Boolean):this(token,revision,request,current,null)
    init{Scopes.validate(token.scope);require(token.scope.startsWith("account_")&&revision>=0)}
    private val cache=ConcurrentHashMap<Pair<AccountLibraryKind,String?>,DesktopCatalogPage>()
    private fun checkOwner(){if(!current())throw CancellationException("Account changed while reading library")}
    suspend fun page(kind:AccountLibraryKind,cursor:String?=null):DesktopCatalogPage {
        checkOwner();require((cursor?.length?:0)<=32768)
        val key=kind to cursor;cache[key]?.let{return it}
        val response=request(DesktopCommand.BrowseProvider(kind.browseId,cursor,accountScope=token.scope));checkOwner()
        val cards=response.cards.filter{card->when(kind){
            AccountLibraryKind.Favorites,AccountLibraryKind.Songs->card.videoId!=null&&card.kind in setOf(CatalogKind.Song,CatalogKind.Episode)
            AccountLibraryKind.Playlists->card.kind==CatalogKind.Playlist&&card.browseId!=null
            AccountLibraryKind.Albums->card.kind==CatalogKind.Album&&card.browseId!=null
            AccountLibraryKind.Artists->card.kind==CatalogKind.Artist&&card.browseId!=null
            AccountLibraryKind.Landing->card.browseId!=null&&card.kind in setOf(CatalogKind.Album,CatalogKind.Artist,CatalogKind.Playlist,CatalogKind.Podcast)
        }}
        return response.copy(cards=cards).also{cache[key]=it}
    }
    suspend fun playlists(cursor:String?=null)=page(AccountLibraryKind.Playlists,cursor)
    suspend fun albums(cursor:String?=null)=page(AccountLibraryKind.Albums,cursor)
    suspend fun artists(cursor:String?=null)=page(AccountLibraryKind.Artists,cursor)
    suspend fun likedSongs(cursor:String?=null)=page(AccountLibraryKind.Favorites,cursor)
    fun cachedLibrary(kind:AccountLibraryKind)=cache[kind to null]
    suspend fun all(kind:AccountLibraryKind,onPage:(List<ProviderHomeCard>,String?)->Unit={_,_->}):List<ProviderHomeCard> {
        val cards=linkedMapOf<String,ProviderHomeCard>();val seen=mutableSetOf<String>();var cursor:String?=null
        // HOST-07: the page callback is fed a snapshot that shares its earlier chunks, instead of copying every card
        // gathered so far on each page (O(n²/2) for a large account library). The list is immutable and complete.
        var shown=PageCards.EMPTY
        do{val page=page(kind,cursor)
            val added=page.cards.filter{cards.put(it.key(),it)==null}
            check(cards.size<=100000){"Account library exceeds the supported snapshot size"}
            if(added.isNotEmpty())shown=shown.plus(added)
            onPage(shown,page.next)
            cursor=page.next;if(cursor!=null)check(seen.add(cursor)){"The provider repeated a library continuation"}
        }while(cursor!=null)
        checkOwner();return cards.values.toList()
    }
    suspend fun scanLibraryPlaylists():List<ProviderHomeCard> {
        val cards=linkedMapOf<String,ProviderHomeCard>();val seen=mutableSetOf<String>();var cursor:String?=null
        do{val p=playlists(cursor);p.cards.forEach{cards[it.key()]=it};cursor=p.next}while(cursor!=null&&seen.add(cursor)&&cards.size<2000)
        checkOwner();return cards.values.toList()
    }
    suspend fun editablePlaylists()=scanLibraryPlaylists().filter{it.browseId !in setOf("VLLM","VLSE")}
    private val editGate=Mutex()
    private val uncertainLikes=mutableSetOf<String>()
    private fun video(id:String){require(id.matches(Regex("[A-Za-z0-9_-]{11}"))){"Choose a YouTube Music song"}}
    private fun writer()=checkNotNull(mutations){"Account writes are unavailable"}
    private suspend fun sent(send:suspend()->MutationOutcome):MutationOutcome=try{send()}catch(c:CancellationException){currentCoroutineContext().ensureActive();MutationOutcome.Unknown}catch(e:MusicSessionRefused){throw e}catch(e:Exception){
        val neverSent=generateSequence<Throwable>(e){it.cause}.take(8).any{it is java.net.UnknownHostException||it is java.net.ConnectException||it is java.net.NoRouteToHostException}
        if(neverSent)MutationOutcome.Rejected else MutationOutcome.Unknown
    }
    private fun failed(error:Exception,added:Int=0,already:Int=0)=WriteResult(false,added,already,if(error is AccountMutationUnconfirmed)error.message else "YouTube Music could not confirm the change. Review the account and try again.",error is AccountMutationUnconfirmed)
    suspend fun rating(id:String):Boolean? {video(id);checkOwner();return writer().rating(id).also{checkOwner()}}
    private suspend fun readBackRating(id:String):Boolean=try{rating(id)?:throw AccountMutationUnconfirmed()}catch(c:CancellationException){throw c}catch(e:MusicSessionRefused){throw e}catch(_:Exception){throw AccountMutationUnconfirmed()}
    suspend fun setLiked(id:String,liked:Boolean):WriteResult=editGate.withLock {
        try {video(id);checkOwner()
            if(id in uncertainLikes){val known=readBackRating(id);uncertainLikes.remove(id);if(known==liked)return@withLock WriteResult(true).also{cache.clear()}}
            val outcome=sent{likeOutcome(writer().rate(id,liked))};checkOwner()
            when(outcome){
                MutationOutcome.Acknowledged->Unit
                MutationOutcome.Rejected->throw AccountMutationRejected()
                MutationOutcome.Unknown->{uncertainLikes+=id;val known=readBackRating(id);uncertainLikes.remove(id);if(known!=liked)throw AccountMutationRejected()}
            }
            cache.clear();WriteResult(true)
        }catch(c:CancellationException){throw c}catch(e:MusicSessionRefused){throw e}catch(e:Exception){failed(e)}
    }
    /** Fresh and complete; preserves repeated occurrences for resumable copying. */
    suspend fun completePlaylist(id:String):AccountPlaylistContents {
        checkedRemotePlaylist(id);checkOwner();var cursor:String?=null;var editable=false;val seen=mutableSetOf<String>();val songs=mutableListOf<String>()
        do{val p=request(DesktopCommand.BrowseProvider(id,cursor,accountScope=token.scope));checkOwner();if(cursor==null)editable=p.editable
            songs+=p.cards.mapNotNull{it.videoId?.takeIf{v->v.matches(Regex("[A-Za-z0-9_-]{11}"))}};check(songs.size<=100000){"Playlist is too large to check safely"}
            cursor=p.next;if(cursor!=null)check(seen.add(cursor)){"Playlist paging did not finish"}
        }while(cursor!=null)
        return AccountPlaylistContents(songs,editable)
    }
    private suspend fun appendChecked(id:String,videoId:String,before:Int){
        checkOwner();val outcome=sent{playlistEditOutcome(writer().append(id,videoId))};checkOwner();cache.clear()
        when(outcome){MutationOutcome.Acknowledged->Unit;MutationOutcome.Rejected->throw AccountMutationRejected();MutationOutcome.Unknown->{val now=try{completePlaylist(id).ids.count{it==videoId}}catch(c:CancellationException){throw c}catch(e:MusicSessionRefused){throw e}catch(_:Exception){throw AccountMutationUnconfirmed()};if(now<=before)throw AccountMutationUnconfirmed()}}
    }
    /** One occurrence, including repeats, for an explicitly confirmed playlist copy. */
    suspend fun appendOccurrence(id:String,videoId:String):Result<Unit> =editGate.withLock {
        try{video(videoId);val list=completePlaylist(id);check(list.editable){"Playlist is read-only"};appendChecked(id,videoId,list.ids.count{it==videoId});Result.success(Unit)}
        catch(c:CancellationException){throw c}catch(e:MusicSessionRefused){throw e}catch(e:Exception){Result.failure(if(e is AccountMutationUnconfirmed)e else AccountMutationRejected())}
    }
    suspend fun addToPlaylist(playlistId:String,ids:List<String>):WriteResult=editGate.withLock {
        var added=0;var already=0
        try{require(ids.size in 1..5000);ids.forEach(::video);val list=completePlaylist(playlistId);check(list.editable){"Playlist is read-only"};val there=list.ids.toMutableSet()
            for(id in ids){if(!there.add(id)){already++;continue};appendChecked(playlistId,id,0);added++}
            WriteResult(true,added,already)
        }catch(c:CancellationException){throw c}catch(e:MusicSessionRefused){throw e}catch(e:Exception){failed(e,added,already)}
    }
    /** Several songs at the end of a playlist in one request, in order and with repeats. An unanswered one is not sent again here. */
    suspend fun addMany(id:String,ids:List<String>):Result<Unit> =editGate.withLock {
        try{
            checkedRemotePlaylist(id);ids.forEach(::video);checkOwner()
            val outcome=sent{playlistEditOutcome(writer().appendMany(id,ids))};checkOwner();cache.clear()
            when(outcome){MutationOutcome.Acknowledged->Result.success(Unit);MutationOutcome.Rejected->Result.failure(AccountMutationRejected());MutationOutcome.Unknown->Result.failure(AccountMutationUnconfirmed())}
        }catch(c:CancellationException){throw c}catch(e:MusicSessionRefused){throw e}catch(_:Exception){Result.failure(AccountMutationRejected())}
    }
    suspend fun createPlaylist(title:String,ids:List<String> = emptyList()):Result<String> =editGate.withLock {
        try{checkOwner();val name=title.trim();require(name.isNotEmpty()&&name.length<=150){"Use a playlist name up to 150 characters"};var reply:MutationReply?=null
            val outcome=sent{(if(ids.isEmpty())writer().create(name)else writer().createFilled(name,ids)).also{reply=it}.let(::createPlaylistOutcome)};checkOwner();cache.clear()
            when(outcome){MutationOutcome.Acknowledged->Result.success(checkNotNull(createdPlaylistId(checkNotNull(reply))).let{if(it.startsWith("VL"))it else "VL$it"});MutationOutcome.Rejected->Result.failure(com.musicglass.data.PlaylistCreateRejected());MutationOutcome.Unknown->Result.failure(com.musicglass.data.PlaylistCreateUnconfirmed())}
        }catch(c:CancellationException){throw c}catch(e:MusicSessionRefused){throw e}catch(_:Exception){Result.failure(com.musicglass.data.PlaylistCreateRejected())}
    }

    /** Task 15.7: sends YouTube Music's "Not interested" feedback token when available, else dislikes the song. */
    suspend fun sendNotInterested(videoId:String?,token:String?):Result<NotInterestedSent> = editGate.withLock {
        try {
            checkOwner()
            val song=videoId?.takeIf{it.matches(Regex("[A-Za-z0-9_-]{11}"))}
            val feedback=token?.takeIf(String::isNotBlank) ?: song?.let { id ->
                val reply=writer().nextForFeedback(id)
                checkOwner()
                if(reply.status in 200..299) runCatching { notInterestedTokenFor(Json.parseToJsonElement(reply.body), id) }.getOrNull() else null
            }
            if(feedback!=null) {
                val reply=writer().feedback(listOf(feedback))
                checkOwner()
                when(likeOutcome(reply)) {
                    MutationOutcome.Acknowledged -> return@withLock Result.success(NotInterestedSent.Feedback)
                    MutationOutcome.Rejected -> throw AccountMutationRejected()
                    MutationOutcome.Unknown -> throw AccountMutationUnconfirmed()
                }
            }
            if(song==null) return@withLock Result.success(NotInterestedSent.None)
            val outcome=sent{likeOutcome(writer().dislike(song))}
            checkOwner()
            when(outcome) {
                MutationOutcome.Acknowledged -> { cache.clear(); Result.success(NotInterestedSent.Disliked) }
                MutationOutcome.Rejected -> throw AccountMutationRejected()
                MutationOutcome.Unknown -> throw AccountMutationUnconfirmed()
            }
        } catch(c:CancellationException){throw c} catch(e:MusicSessionRefused){throw e} catch(e:Exception){Result.failure(e)}
    }

    /** Task 15.8: renames an editable YouTube Music playlist; settles unknown replies by reading the title back. */
    suspend fun renamePlaylist(playlistId:String,title:String):WriteResult = editGate.withLock {
        try {
            checkedRemotePlaylist(playlistId); checkOwner()
            val name=title.trim()
            require(name.isNotEmpty()&&name.length<=150){"Use a playlist name up to 150 characters"}
            val outcome=sent{playlistEditOutcome(writer().renamePlaylist(playlistId,name))}
            checkOwner(); cache.clear()
            when(outcome) {
                MutationOutcome.Acknowledged -> WriteResult(true)
                MutationOutcome.Rejected -> throw AccountMutationRejected()
                MutationOutcome.Unknown -> {
                    val page=request(DesktopCommand.BrowseProvider(playlistId,accountScope=token.scope))
                    checkOwner()
                    if(page.title==name) WriteResult(true) else throw AccountMutationUnconfirmed()
                }
            }
        } catch(c:CancellationException){throw c} catch(e:MusicSessionRefused){throw e} catch(e:Exception){failed(e)}
    }

    /** Task 15.8: deletes an editable YouTube Music playlist (never sent twice). */
    suspend fun deletePlaylist(playlistId:String):WriteResult = editGate.withLock {
        try {
            checkedRemotePlaylist(playlistId); checkOwner()
            val outcome=sent{likeOutcome(writer().deletePlaylist(playlistId))}
            checkOwner(); cache.clear()
            when(outcome) {
                MutationOutcome.Acknowledged -> WriteResult(true)
                MutationOutcome.Rejected -> throw AccountMutationRejected()
                MutationOutcome.Unknown -> throw AccountMutationUnconfirmed()
            }
        } catch(c:CancellationException){throw c} catch(e:MusicSessionRefused){throw e} catch(e:Exception){failed(e)}
    }

    /** Task 15.8: reorders an item inside an editable YouTube Music playlist by setVideoId. */
    suspend fun reorderPlaylistSong(playlistId:String,setVideoId:String,successorSetVideoId:String?):WriteResult = editGate.withLock {
        try {
            checkedRemotePlaylist(playlistId); checkOwner()
            require(setVideoId.isNotBlank()){"Missing playlist entry identifier"}
            val outcome=sent{playlistEditOutcome(writer().movePlaylistSong(playlistId,setVideoId,successorSetVideoId))}
            checkOwner(); cache.clear()
            when(outcome) {
                MutationOutcome.Acknowledged -> WriteResult(true)
                MutationOutcome.Rejected -> throw AccountMutationRejected()
                MutationOutcome.Unknown -> throw AccountMutationUnconfirmed()
            }
        } catch(c:CancellationException){throw c} catch(e:MusicSessionRefused){throw e} catch(e:Exception){failed(e)}
    }

    /**
     * Parity register, ProviderLibraryRepository.removePlaylistSong: takes one entry (by its setVideoId) out of an editable
     * YouTube Music playlist. An unknown answer is settled by reading the whole playlist back: the song gone counts as
     * done; still there (or there twice) is reported unconfirmed rather than sent again.
     */
    suspend fun removePlaylistSong(playlistId:String,setVideoId:String,videoId:String):WriteResult = editGate.withLock {
        try {
            checkedRemotePlaylist(playlistId); checkOwner(); video(videoId)
            require(setVideoId.isNotBlank()){"Missing playlist entry identifier"}
            val outcome=sent{playlistEditOutcome(writer().removePlaylistSong(playlistId,setVideoId,videoId))}
            checkOwner(); cache.clear()
            when(outcome) {
                MutationOutcome.Acknowledged -> WriteResult(true)
                MutationOutcome.Rejected -> throw AccountMutationRejected()
                MutationOutcome.Unknown -> {
                    val back=try{completePlaylist(playlistId)}catch(c:CancellationException){throw c}catch(e:MusicSessionRefused){throw e}catch(_:Exception){throw AccountMutationUnconfirmed()}
                    if(videoId !in back.ids) WriteResult(true) else throw AccountMutationUnconfirmed()
                }
            }
        } catch(c:CancellationException){throw c} catch(e:MusicSessionRefused){throw e} catch(e:Exception){failed(e)}
    }

    /** Task 15.8: saves or unsaves an album on YouTube Music (resolves album playlistId from browse if needed). */
    suspend fun setAlbumSaved(browseId:String,saved:Boolean,knownPlaylistId:String?=null):WriteResult = editGate.withLock {
        try {
            checkOwner()
            require(browseId.matches(Regex("[A-Za-z0-9_-]{2,200}"))){"This album cannot be saved"}
            val playlistId=knownPlaylistId?.takeIf(String::isNotBlank) ?: if(browseId.startsWith("VL")) {
                browseId.removePrefix("VL")
            } else {
                val page=request(DesktopCommand.BrowseProvider(browseId,accountScope=token.scope))
                checkOwner()
                val root=page.raw?.let{Json.parseToJsonElement(it)}
                val header=catalogRenderer(root,"musicResponsiveHeaderRenderer")?:catalogRenderer(root,"musicDetailHeaderRenderer")
                catalogValue(header,"playlistId") ?: throw AccountMutationRejected()
            }
            val outcome=sent{likeOutcome(writer().saveAlbum(playlistId,saved))}
            checkOwner(); cache.clear()
            when(outcome) {
                MutationOutcome.Acknowledged -> WriteResult(true)
                MutationOutcome.Rejected -> throw AccountMutationRejected()
                MutationOutcome.Unknown -> throw AccountMutationUnconfirmed()
            }
        } catch(c:CancellationException){throw c} catch(e:MusicSessionRefused){throw e} catch(e:Exception){failed(e)}
    }

}
/**
 * HOST-07: an append-only, immutable `List` for the account-library pages. Adding a page copies at most one
 * [CHUNK]-sized array plus the (small) chunk index, so a 100-page library costs linear work, not a full copy per page.
 * Callers see an ordinary `List`, in insertion order, exactly as `cards.values.toList()` presented before.
 */
private class PageCards private constructor(private val chunks:List<Array<ProviderHomeCard?>>,private val used:Int,override val size:Int):AbstractList<ProviderHomeCard>() {
    override fun get(index:Int):ProviderHomeCard {
        if(index<0||index>=size)throw IndexOutOfBoundsException("index $index, size $size")
        return checkNotNull(chunks[index/CHUNK][index%CHUNK])
    }
    fun plus(cards:List<ProviderHomeCard>):PageCards {
        if(cards.isEmpty())return this
        val out=ArrayList<Array<ProviderHomeCard?>>(chunks.size+1+cards.size/CHUNK).apply{addAll(chunks)}
        var lastUsed=used;var at=0;var copied=false
        while(at<cards.size){
            if(out.isEmpty()||lastUsed==CHUNK){
                // A fresh chunk is this snapshot's own, so it is filled in place.
                out.add(arrayOfNulls(CHUNK));lastUsed=0;copied=true
            }else if(!copied){
                // The last chunk may be shared with an earlier snapshot: copy it once before writing.
                out[out.lastIndex]=out.last().copyOf();copied=true
            }
            val chunk=out.last();val take=minOf(CHUNK-lastUsed,cards.size-at)
            for(i in 0 until take)chunk[lastUsed+i]=cards[at+i]
            at+=take;lastUsed+=take
        }
        return PageCards(out,lastUsed,size+cards.size)
    }
    companion object {
        const val CHUNK=512
        val EMPTY=PageCards(emptyList(),0,0)
    }
}
internal fun encodeLibraryCard(card:ProviderHomeCard):String=buildJsonObject{
    encodeSpeedDialPins(listOf(card)).single().jsonObject.forEach{(key,value)->put(key,value)}
    card.durationMs?.let{put("duration",it)}
}.toString()
internal fun decodeLibraryCard(payload:String):ProviderHomeCard {
    val o=Json.parseToJsonElement(payload).jsonObject
    return checkNotNull(decodeSpeedDialPins(JsonArray(listOf(o))).singleOrNull()).copy(durationMs=o["duration"]?.jsonPrimitive?.longOrNull)
}
