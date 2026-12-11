package com.musicglass.desktop
import com.musicglass.data.*
import kotlinx.coroutines.*
import kotlinx.serialization.json.*

internal class PublicFeedController(private val host:HostContext) {
    private val jobs=mutableMapOf<Boolean,Job>()
    private val tickets=java.util.concurrent.ConcurrentHashMap<Boolean,Long>()
    private val memory=ScopedFeedMemory<List<ProviderHomeSection>>()
    private var podcastsRequested=false
    /** The genre chip last loaded; an account change reloads it, not the first chip. */
    private var podcastGenre="For you"
    fun accountChanged()=with(host){jobs.remove(true)?.cancel();tickets[true]=(tickets[true]?:0)+1;mutableState.value=snapshot.copy(podcastFeed=PageState.Empty,podcastFeedScope=Scopes.GUEST);if(podcastsRequested)load(DesktopCommand.LoadPublicFeed(true,podcastGenre))}
    fun load(command:DesktopCommand.LoadPublicFeed)=with(host) {
        // A podcast request names one of the phone's chips; anything else (the command's default) is "For you".
        val genre=command.category.takeIf{command.podcasts&&it in podcastChips}?:"For you"
        if(command.podcasts){podcastsRequested=true;podcastGenre=genre}
        require(command.podcasts||command.category in radioCategories)
        val kind=command.podcasts;val ticket=(tickets[kind]?:0)+1;tickets[kind]=ticket
        jobs.remove(kind)?.cancel();val token=accounts.token.value;val accountState=accounts.state.value
        val lease=if(kind)musicSessions.lease(token)else null
        val key=publicFeedKey(lease?.token?.scope?:Scopes.GUEST,kind,if(kind)genre else command.category)
        // Lag audit (11 December 2026): a feed this run already holds is shown at once, not after a loading page.
        val first:PageState<ProviderHomeSection> = memory.get(key)?.takeIf{it.isNotEmpty()}?.let{PageState.Ready(it,cached=true)}?:PageState.Loading
        mutableState.value=if(kind)snapshot.copy(podcastFeed=first,podcastFeedScope=key.scope,podcastGenre=genre)else snapshot.copy(radioFeed=first,radioCategory=command.category)
        fun current()=snapshot.running&&(!kind||accounts.isCurrent(token)&&accounts.state.value==accountState&&!(accountState is AccountState.SignedIn&&lease==null))&&tickets[kind]==ticket&&(lease==null||musicSessions.accepts(lease))
        fun publish(state:PageState<ProviderHomeSection>) {enqueue{if(current())mutableState.value=if(kind)snapshot.copy(podcastFeed=state,podcastFeedScope=key.scope)else snapshot.copy(radioFeed=state)}}
        jobs[kind]=scope.launch(Dispatchers.IO) {
            val cache=library?.store?.let(::CatalogCacheRepository)
            fun saved():List<ProviderHomeSection>?=memory.get(key)?:runCatching{cache?.get(key.scope,key.request,null)?.payload?.let{decodePublicFeed(Json.parseToJsonElement(it))}}.getOrNull()
            val cachedSections=saved()
            try {
                // Lag audit Fix 4: show the saved copy at once and refresh in the background.
                if(!cachedSections.isNullOrEmpty()&&current())publish(PageState.Ready(cachedSections,cached=true))
                if(!current())return@launch
                val sections=catalogGateway?.invoke(DesktopCommand.BrowseProvider(id=key.request,accountScope=lease?.token?.scope))?.sections
                    ?:if(kind)musicCatalog.client(lease).readPodcasts(genre,if(genre=="For you")homeFeed.cachedHomePage(key.scope)else null)else publicCatalogProvider.value.liveStations(command.category)
                if(!current())return@launch
                memory.put(key,sections);runCatching{cache?.put(key.scope,key.request,null,encodePublicFeed(sections).toString(),null)}
                publish(if(sections.isEmpty())PageState.Empty else PageState.Ready(sections))
            }catch(cancel:CancellationException){throw cancel}catch(error:Exception){
                if(!current())return@launch
                if(error is MusicSessionRefused&&lease!=null)accountRuntime.checkSession(token, forced = true)
                val saved=cachedSections?:saved()
                publish(if(!saved.isNullOrEmpty())PageState.Ready(saved,cached=true)else if(error is ProviderUnavailableException)PageState.Unsupported(error.message.orEmpty())else PageState.Failed("${if(kind)"Podcasts"else"Radio"} unavailable (${error.javaClass.simpleName})",true,offline=isOfflineFailure(error)))
            }
        }
    }
}
