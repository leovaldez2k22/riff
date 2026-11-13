package com.musicglass.desktop
import com.musicglass.data.*
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.*
import java.util.concurrent.ConcurrentHashMap

internal enum class AccountLibraryKind(val label:String,val browseId:String) {
    Playlists("Playlists","FEmusic_liked_playlists"),Favorites("Liked songs","VLLM"),Albums("Albums","FEmusic_liked_albums"),Artists("Artists","FEmusic_library_corpus_track_artists")
}
internal data class AccountLibraryView(val owner:String?=null,val pages:Map<AccountLibraryKind,PageState<ProviderHomeCard>> = emptyMap(),val refreshing:Boolean=false,val message:String?=null,val connected:Boolean=false)
/** Android ProviderLibraryRepository read facade. The stable owner and content revision are part of this cache's identity. */
internal class ProviderLibrary(val token:AccountToken,val revision:Long,private val request:suspend (DesktopCommand.BrowseProvider)->DesktopCatalogPage,private val current:()->Boolean) {
    init{Scopes.validate(token.scope);require(token.scope.startsWith("account_")&&revision>=0)}
    private val cache=ConcurrentHashMap<Pair<AccountLibraryKind,String?>,DesktopCatalogPage>()
    private fun checkOwner(){if(!current())throw CancellationException("Account changed while reading library")}
    suspend fun page(kind:AccountLibraryKind,cursor:String?=null):DesktopCatalogPage {
        checkOwner();require((cursor?.length?:0)<=32768)
        val key=kind to cursor;cache[key]?.let{return it}
        val response=request(DesktopCommand.BrowseProvider(kind.browseId,cursor,accountScope=token.scope));checkOwner()
        val cards=response.cards.filter{card->when(kind){
            AccountLibraryKind.Favorites->card.videoId!=null&&card.kind in setOf(CatalogKind.Song,CatalogKind.Episode)
            AccountLibraryKind.Playlists->card.kind==CatalogKind.Playlist&&card.browseId!=null
            AccountLibraryKind.Albums->card.kind==CatalogKind.Album&&card.browseId!=null
            AccountLibraryKind.Artists->card.kind==CatalogKind.Artist&&card.browseId!=null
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
        do{val page=page(kind,cursor);page.cards.forEach{cards[it.key()]=it};check(cards.size<=100000){"Account library exceeds the supported snapshot size"};onPage(cards.values.toList(),page.next)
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
}
internal fun encodeLibraryCard(card:ProviderHomeCard):String=buildJsonObject{
    encodeSpeedDialPins(listOf(card)).single().jsonObject.forEach{(key,value)->put(key,value)}
    card.durationMs?.let{put("duration",it)}
}.toString()
internal fun decodeLibraryCard(payload:String):ProviderHomeCard {
    val o=Json.parseToJsonElement(payload).jsonObject
    return checkNotNull(decodeSpeedDialPins(JsonArray(listOf(o))).singleOrNull()).copy(durationMs=o["duration"]?.jsonPrimitive?.longOrNull)
}
