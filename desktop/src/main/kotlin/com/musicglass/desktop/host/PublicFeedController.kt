package com.musicglass.desktop
import com.musicglass.data.*
import kotlinx.coroutines.*
import kotlinx.serialization.json.*

/** The building is drawn again at most this often while the channels answer. */
private const val RADIO_LIGHT_MS=500L
internal class PublicFeedController(private val host:HostContext) {
    private val jobs=mutableMapOf<Boolean,Job>()
    private val tickets=java.util.concurrent.ConcurrentHashMap<Boolean,Long>()
    private val fetchedAtMs=java.util.concurrent.ConcurrentHashMap<Boolean,Long>()
    private val memory=ScopedFeedMemory<List<ProviderHomeSection>>()
    private var podcastsRequested=false
    /** The genre chip last loaded; an account change reloads it, not the first chip. */
    private var podcastGenre="For you"
    fun accountChanged()=with(host){jobs.remove(true)?.cancel();tickets[true]=(tickets[true]?:0)+1;fetchedAtMs.remove(true);mutableState.value=snapshot.copy(podcastFeed=PageState.Empty,podcastFeedScope=Scopes.GUEST);if(podcastsRequested)load(DesktopCommand.LoadPublicFeed(true,podcastGenre))}
    /** Podcasts or Radio is visited again: load if empty/failed, or refresh in place if stale ([PAGE_REVISIT_REFRESH_MS]). */
    fun shown(podcasts:Boolean,category:String,nowMs:Long=System.currentTimeMillis())=with(host){
        val current=if(podcasts)snapshot.podcastFeed else snapshot.radioFeed
        if(current==PageState.Empty||current is PageState.Failed){
            load(DesktopCommand.LoadPublicFeed(podcasts,category))
            return@with
        }
        val last=fetchedAtMs[podcasts]?:0L
        if(jobs[podcasts]?.isActive!=true&&last>0L&&nowMs-last>=PAGE_REVISIT_REFRESH_MS){
            load(DesktopCommand.LoadPublicFeed(podcasts,category),quiet=true)
        }
    }
    /** Window returned to focus: refresh the active Podcasts or Radio page in place if [HOME_RETURN_REFRESH_MS] elapsed. */
    fun returned(nowMs:Long=System.currentTimeMillis())=with(host){
        val podcasts=when(snapshot.currentRoute){WorkspaceRoute.Podcasts->true;WorkspaceRoute.Radio->false;else->return@with}
        val last=fetchedAtMs[podcasts]?:0L
        if(jobs[podcasts]?.isActive!=true&&last>0L&&nowMs-last>=HOME_RETURN_REFRESH_MS){
            load(DesktopCommand.LoadPublicFeed(podcasts,if(podcasts)snapshot.podcastGenre else snapshot.radioCategory),quiet=true)
        }
    }
    fun load(command:DesktopCommand.LoadPublicFeed,quiet:Boolean=false)=with(host) {
        // A podcast request names one of the phone's chips; anything else (the command's default) is "For you".
        val genre=command.category.takeIf{command.podcasts&&it in podcastChips}?:"For you"
        if(command.podcasts){podcastsRequested=true;podcastGenre=genre}
        require(command.podcasts||command.category in radioCategories)
        val kind=command.podcasts;val ticket=(tickets[kind]?:0)+1;tickets[kind]=ticket
        jobs.remove(kind)?.cancel();val token=accounts.token.value;val accountState=accounts.state.value
        val lease=if(kind)musicSessions.lease(token)else null
        val requestedCategory=if(kind)genre else command.category
        val key=publicFeedKey(lease?.token?.scope?:Scopes.GUEST,kind,requestedCategory)
        val existingFeed=if(kind)snapshot.podcastFeed else snapshot.radioFeed
        val existingScope=if(kind)snapshot.podcastFeedScope else Scopes.GUEST
        val existingCategory=if(kind)snapshot.podcastGenre else snapshot.radioCategory
        val inPlace=quiet&&existingFeed is PageState.Ready&&existingScope==key.scope&&existingCategory==requestedCategory
        if(!inPlace){
            // Lag audit (11 December 2026): a feed this run already holds is shown at once, not after a loading page.
            val first:PageState<ProviderHomeSection> = memory.get(key)?.takeIf{it.isNotEmpty()}?.let{PageState.Ready(it,cached=true)}?:PageState.Loading
            mutableState.value=if(kind)snapshot.copy(podcastFeed=first,podcastFeedScope=key.scope,podcastGenre=genre)else snapshot.copy(radioFeed=first,radioCategory=command.category,radioCheck=null)
        }
        fun current()=snapshot.running&&(!kind||accounts.isCurrent(token)&&accounts.state.value==accountState&&!(accountState is AccountState.SignedIn&&lease==null))&&tickets[kind]==ticket&&(lease==null||musicSessions.accepts(lease))
        fun publish(state:PageState<ProviderHomeSection>) {enqueue{if(current())mutableState.value=if(kind)snapshot.copy(podcastFeed=state,podcastFeedScope=key.scope)else snapshot.copy(radioFeed=state)}}
        // Feature 42: the building lights up as the channels answer, and says which it could not ask.
        val lit=LinkedHashMap<String,ProviderHomeSection>();var asked=RadioCheck();var lastLit=0L
        fun light() {
            val shown=asked;val shelves=synchronized(lit){uniqueRadioShelves(radioChannels.mapNotNull{lit[it.name]})}
            enqueue{if(current())mutableState.value=snapshot.copy(radioCheck=shown,radioFeed=if(shelves.isEmpty())snapshot.radioFeed else PageState.Ready(shelves))}
        }
        fun answered(channel:RadioChannel,cards:List<ProviderHomeCard>?)=synchronized(lit) {
            asked=if(cards==null)asked.copy(failed=asked.failed+channel.handle)else asked.copy(answered=asked.answered+channel.handle)
            if(cards.isNullOrEmpty())lit.remove(channel.name)else lit[channel.name]=ProviderHomeSection(channel.name,cards)
            val now=System.nanoTime()
            if(!inPlace&&now-lastLit>=RADIO_LIGHT_MS*1_000_000L){lastLit=now;light()}
        }
        jobs[kind]=scope.launch(Dispatchers.IO) {
            val cache=library?.store?.let(::CatalogCacheRepository)
            fun saved():List<ProviderHomeSection>?=memory.get(key)?:runCatching{cache?.get(key.scope,key.request,null)?.payload?.let{decodePublicFeed(Json.parseToJsonElement(it))}}.getOrNull()
            val cachedSections=if(inPlace)null else saved()
            try {
                // Lag audit Fix 4: show the saved copy at once and refresh in the background.
                if(!cachedSections.isNullOrEmpty()&&current())publish(PageState.Ready(cachedSections,cached=true))
                if(!kind)synchronized(lit){cachedSections?.forEach{lit[it.title]=it}}
                if(!current())return@launch
                val sections=catalogGateway?.invoke(DesktopCommand.BrowseProvider(id=key.request,accountScope=lease?.token?.scope))?.sections
                    ?:if(kind)musicCatalog.client(lease).readPodcasts(genre,if(genre=="For you")homeFeed.cachedHomePage(key.scope)else null)else publicCatalogProvider.value.liveStations(command.category,::answered)
                if(!current())return@launch
                memory.put(key,sections);runCatching{cache?.put(key.scope,key.request,null,encodePublicFeed(sections).toString(),null)}
                fetchedAtMs[kind]=System.currentTimeMillis()
                if(!kind&&asked!=RadioCheck())asked.copy(done=true).let{shown->enqueue{if(current())mutableState.value=snapshot.copy(radioCheck=shown)}}
                if(!(inPlace&&sections.isEmpty()))publish(if(sections.isEmpty())PageState.Empty else PageState.Ready(sections))
            }catch(cancel:CancellationException){throw cancel}catch(error:Exception){
                if(!current())return@launch
                if(error is MusicSessionRefused&&lease!=null)accountRuntime.checkSession(token, forced = true)
                if(inPlace)return@launch
                val saved=cachedSections?:saved()
                if(!kind&&!saved.isNullOrEmpty())enqueue{if(current())mutableState.value=snapshot.copy(radioCheck=asked.copy(done=true))}
                publish(if(!saved.isNullOrEmpty())PageState.Ready(saved,cached=true)else if(error is ProviderUnavailableException)PageState.Unsupported(error.message.orEmpty())else PageState.Failed("${if(kind)"Podcasts"else"Radio"} unavailable (${error.javaClass.simpleName})",true,offline=isOfflineFailure(error)))
            }
        }
    }
}
