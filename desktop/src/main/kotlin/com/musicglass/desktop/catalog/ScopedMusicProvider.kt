package com.musicglass.desktop

import com.musicglass.data.Scopes
import kotlinx.coroutines.CancellationException

internal class MusicSessionRefused:java.io.IOException("YouTube Music refused the request")
internal interface MusicFeedClient:AutoCloseable {
    suspend fun readFeed(command:DesktopCommand.BrowseProvider):DesktopCatalogPage
    suspend fun readLibrary(command:DesktopCommand.BrowseProvider):DesktopCatalogPage=readFeed(command)
    /** Android ProviderCatalogRepository.podcastSections: "For you" is the podcast feed; any other chip is that genre's shows. */
    suspend fun readPodcasts(genre:String="For you"):List<ProviderHomeSection>
    /** Lag audit Fix 4: allows Podcasts "For you" to reuse an already-loaded Home feed instead of fetching Home twice. */
    suspend fun readPodcasts(genre:String="For you",cachedHome:DesktopCatalogPage?):List<ProviderHomeSection> = readPodcasts(genre)
}
/** One active HTTP client; replacing a verified session closes the outgoing client's requests. */
internal class ScopedMusicProvider(private val sessions:DesktopMusicSessions,private val factory:(MusicSessionLease?)->MusicFeedClient):AutoCloseable {
    private var active:MusicFeedClient?=null
    private var captured:MusicSessionLease?=null
    @Synchronized fun client(lease:MusicSessionLease?):MusicFeedClient {
        if(lease!=null&&!sessions.accepts(lease))throw CancellationException("Account changed")
        if (active == null || captured?.session !== lease?.session || captured?.token != lease?.token) {
            active?.close()
            active = null
            captured = null
            active = factory(lease)
            captured = lease
        }
        return checkNotNull(active)
    }
    @Synchronized override fun close(){active?.close();active=null;captured=null}
}
internal data class ScopedFeedKey(val scope:String,val request:String,val cursor:String?=null){init{Scopes.validate(scope)}}
internal class ScopedFeedMemory<T>(private val limit:Int=32,private val clock:()->Long=System::currentTimeMillis) {
    private data class Entry<T>(val value:T,val at:Long)
    private val entries=linkedMapOf<ScopedFeedKey,Entry<T>>()
    @Synchronized fun put(key:ScopedFeedKey,value:T){entries.remove(key);entries[key]=Entry(value,clock());while(entries.size>limit)entries.remove(entries.keys.first())}
    @Synchronized fun get(key:ScopedFeedKey):T?=entries[key]?.takeIf{clock()-it.at in 0..600000}?.value
}

/** Android SessionHealth.isAuthFailure: 403/bot checks and rate limits are not expiry. */
internal fun musicAuthenticationRefusal(error:Throwable?):Boolean=generateSequence(error){it.cause}.take(16).any{it is MusicSessionRefused||it is com.metrolist.innertubex.InnerTubeHttpException&&it.status.value==401}
