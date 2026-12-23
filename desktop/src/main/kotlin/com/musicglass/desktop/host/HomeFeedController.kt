package com.musicglass.desktop
import com.musicglass.data.*
import kotlinx.coroutines.*
import kotlinx.serialization.json.Json

/** Account-scoped raw and memory caches; request and owner fences cover both publication and saving. */
internal class HomeFeedController(private val host:HostContext) {
    private var job:Job?=null
    @Volatile private var generation=0L
    private val memory=ScopedFeedMemory<DesktopCatalogPage>()
    private var requested=false
    private var picksJob:Job?=null
    private var mixesJob:Job?=null
    // Android PageMemoryCache's twice-daily window: the window the shown feed was loaded in, and the watch for the next.
    internal var clock:()->java.time.ZonedDateTime={java.time.ZonedDateTime.now()}
    private var loadedWindow:java.time.Instant?=null
    private var windowWatch:Job?=null
    /** Home is shown again: refresh in place if a feed window turned over (06:00/18:00) or [PAGE_REVISIT_REFRESH_MS] elapsed. */
    fun shown(nowMs:Long=System.currentTimeMillis()){
        if(requested&&job?.isActive!=true&&((loadedWindow!=null&&loadedWindow!=feedWindow(clock()))||(fetchedAtMs>0L&&nowMs-fetchedAtMs>=PAGE_REVISIT_REFRESH_MS)))load(null,quiet=true)
    }
    /** When the shown feed's first page last came from the network, for [returned]. */
    @Volatile private var fetchedAtMs=0L
    /**
     * Owner, 11 December 2026 ("the home page isn't getting regularly updated from YouTube Music"): Riff stays open in
     * the tray for days, so Home was fetched at launch and then only when it was shown again after 06:00 or 18:00. The
     * phone's Home is fetched each time the app is opened after its process ended. The window coming back into focus
     * [HOME_RETURN_REFRESH_MS] or more after the last fetch, or in a later window, fetches Home again in place: the
     * shown feed stays until the new one arrives, and stays if the fetch fails.
     */
    fun returned(nowMs:Long=System.currentTimeMillis()){
        if(requested&&fetchedAtMs>0L&&job?.isActive!=true&&(loadedWindow!=feedWindow(clock())||nowMs-fetchedAtMs>=HOME_RETURN_REFRESH_MS))load(null,quiet=true)
    }
    private fun watchWindow():Unit=with(host){
        if(windowWatch?.isActive==true)return@with
        windowWatch=scope.launch{while(isActive){
            val now=clock()
            delay(java.time.Duration.between(now.toInstant(),nextFeedRefresh(now)).toMillis().coerceIn(1,60_000))
            // Not under the listener's eyes: a Home that is open waits for its next showing ([shown]).
            enqueue{if(snapshot.running&&snapshot.currentRoute!=WorkspaceRoute.Home)shown()}
        }}
    }
    fun accountChanged()=with(host){job?.cancel();generation++;mutableState.value=snapshot.copy(homeFeed=PageState.Empty,homeMood=null,homeMoods=emptyList());if(requested)load(null)}
    /**
     * Owner, 22 November 2026: when speed dial has taken Quick picks' songs, the shelf is topped up from the radio of
     * its first song (read-only, the same request the queue's radio uses). One request per seed; a failure leaves the
     * shelf as it is.
     */
    /** Tops up Quick picks, or Song mixes with [mixes], from [seed]'s radio; each shelf has its own slot. */
    fun refillPicks(seed:String,mixes:Boolean=false):Unit=with(host) {
        fun slot()=if(mixes)snapshot.homeMixesRefill else snapshot.homePicksRefill
        fun put(value:HomePicksRefill)=snapshot.copy(homePicksRefill=if(mixes)snapshot.homePicksRefill else value,homeMixesRefill=if(mixes)value else snapshot.homeMixesRefill)
        if(!seed.matches(Regex("[A-Za-z0-9_-]{11}"))||slot().seed==seed)return@with
        (if(mixes)mixesJob else picksJob)?.cancel()
        mutableState.value=put(HomePicksRefill(seed))
        val job=scope.launch(Dispatchers.IO) {
            try {
                val page=catalogGateway?.invoke(DesktopCommand.BrowseProvider(radioVideoId=seed))?:publicCatalogProvider.value.recommendations(seed)
                val cards=page.cards.filter{it.kind==CatalogKind.Song&&it.videoId!=null&&it.videoId!=seed&&!it.podcastLike()}.distinctBy{it.videoId}
                enqueue{if(slot().seed==seed)mutableState.value=put(HomePicksRefill(seed,cards))}
            }catch(cancel:CancellationException){throw cancel}catch(_:Exception){}
        }
        if(mixes)mixesJob=job else picksJob=job
    }
    /** Lag audit Fix 4: exposes the cached default Home page for [owner] so Podcasts "For you" does not fetch Home twice. */
    fun cachedHomePage(owner:String):DesktopCatalogPage? {
        val key=homeFeedKey(owner,DesktopCommand.BrowseProvider("FEmusic_home",accountScope=owner.takeUnless{it==Scopes.GUEST}))
        memory.get(key)?.let{return it}
        val cache=host.library?.store?.let(::CatalogCacheRepository)?:return null
        return runCatching{cache.get(key.scope,key.request,key.cursor)?.let{row->
            parseDesktopCatalogPage(Json.parseToJsonElement(row.payload))
        }}.getOrNull()
    }
    fun load(cursor:String?,quiet:Boolean=false)=with(host) {
        requested=true
        if(cursor==null){loadedWindow=feedWindow(clock());watchWindow()}
        require((cursor?.length?:0)<=32768)
        job?.cancel();val ticket=++generation;val token=accounts.token.value;val mood=snapshot.homeMood;val accountState=accounts.state.value
        val lease=musicSessions.lease(token);val owner=lease?.token?.scope?:Scopes.GUEST
        val previous=if(cursor!=null&&snapshot.homeFeedScope==owner)(snapshot.homeFeed as? PageState.Ready)?.items.orEmpty()else emptyList()
        val command=DesktopCommand.BrowseProvider(mood?.browseId?:"FEmusic_home",cursor,mood?.params,accountScope=lease?.token?.scope)
        val key=homeFeedKey(owner,command)
        // A quiet refresh keeps the shown feed of the same owner and mood until the new one arrives.
        val inPlace=quiet&&cursor==null&&snapshot.homeFeedScope==owner&&snapshot.homeFeed is PageState.Ready
        // Lag audit (11 December 2026): a feed this run already holds (a mood chip visited before) is shown at once.
        val remembered=if(cursor==null&&!inPlace)memory.get(key)?.takeIf{it.sections.isNotEmpty()}else null
        if(cursor==null&&!inPlace)mutableState.value=snapshot.copy(homeFeedScope=owner,
            homeFeed=remembered?.let{PageState.Ready(mergeHomeSections(emptyList(),it.sections),it.next,true)}?:PageState.Loading,
            homeMoods=when {
                snapshot.homeFeedScope!=owner->remembered?.moods.orEmpty()
                remembered==null||remembered.moods.isEmpty()->snapshot.homeMoods
                mood!=null->(snapshot.homeMoods+remembered.moods).distinctBy{it.title}
                else->remembered.moods
            })
        job=scope.launch(Dispatchers.IO) {
            val cache=library?.store?.let(::CatalogCacheRepository)
            fun current()=ticket==generation&&accounts.isCurrent(token)&&snapshot.running&&snapshot.homeMood==mood&&accounts.state.value==accountState&&!(accountState is AccountState.SignedIn&&lease==null)&&(lease==null||musicSessions.accepts(lease))
            fun publish(page:DesktopCatalogPage,cached:Boolean) {enqueue {
                // L2: a refresh in place puts the new first page over the old one and keeps the rows loaded after it. The same
                // place in the feed (the next page) carries on from the new page's end when those rows ran out.
                val kept=if(inPlace&&!cached)(snapshot.homeFeed as? PageState.Ready)else null
                val fresh=page.sections.mapTo(HashSet()){it.title}
                val later=kept?.items.orEmpty().filterIndexed{index,row->index>=page.sections.size&&row.title !in fresh}
                if(current())mutableState.value=snapshot.copy(homeOffline=false,homeFeedScope=owner,homeMoods=when {
                        page.moods.isEmpty()->snapshot.homeMoods
                        mood!=null||cursor!=null->(snapshot.homeMoods+page.moods).distinctBy{it.title}
                        else->page.moods
                    },
                    homeFeed=if(page.sections.isEmpty()&&previous.isEmpty())PageState.Empty else PageState.Ready(mergeHomeSections(previous,page.sections)+later,if(later.isNotEmpty())kept?.cursor?:page.next else page.next,cached))
            }}
            fun saved():DesktopCatalogPage?=memory.get(key)?:runCatching{cache?.get(key.scope,key.request,key.cursor)?.let{row->
                parseDesktopCatalogPage(Json.parseToJsonElement(row.payload))
            }}.getOrNull()
            val cachedPage=if(cursor==null&&!inPlace)saved() else null
            try {
                // Lag audit Fix 4: show the saved Home copy immediately and refresh in the background.
                if(cachedPage!=null&&current())publish(cachedPage,true)
                if(!current())return@launch
                val page=catalogGateway?.invoke(command)?:musicCatalog.client(lease).readFeed(command)
                if(!current())return@launch
                memory.put(key,page);page.raw?.let{runCatching{cache?.put(key.scope,key.request,key.cursor,it,page.next)}}
                if(cursor==null)fetchedAtMs=System.currentTimeMillis()
                if(!(inPlace&&page.sections.isEmpty())){
                    val shownRows=if(inPlace)(snapshot.homeFeed as? PageState.Ready)?.items.orEmpty().size else 0
                    publish(page,false)
                    // L2: then the rows further down are fetched again too, and replaced together once they are all here.
                    var rows=mergeHomeSections(emptyList(),page.sections);var next=page.next;var pages=1
                    while(rows.size<shownRows&&next!=null&&pages<HOME_REFRESH_PAGES&&current()){
                        val more=command.copy(cursor=next).let{catalogGateway?.invoke(it)?:musicCatalog.client(lease).readFeed(it)}
                        if(more.sections.isEmpty())break
                        rows=mergeHomeSections(rows,more.sections);next=more.next;pages++
                    }
                    if(pages>1&&rows.size>=shownRows)enqueue{if(current())mutableState.value=snapshot.copy(homeFeed=PageState.Ready(rows,next,false))}
                }
            }catch(cancel:CancellationException){throw cancel}
            catch(error:Exception) {
                if(!current())return@launch
                if(error is MusicSessionRefused&&lease!=null)accountRuntime.checkSession(token, forced = true)
                if(inPlace)return@launch
                val page=cachedPage?:saved()
                // 23 December 2026: the next rows could not be read; the ones on the page stay instead of an error page.
                if(page==null&&previous.isNotEmpty())return@launch
                if(page!=null)publish(page,true)
                else enqueue{if(current())mutableState.value=snapshot.copy(homeOffline=isOfflineFailure(error),homeFeed=if(error is ProviderUnavailableException)PageState.Unsupported(error.message.orEmpty())else PageState.Failed(providerErrorMessage(error),true,offline=isOfflineFailure(error)))}
            }
        }
    }
}

/** How long after Home's last fetch the window coming back into focus fetches it again ([HomeFeedController.returned]). */
internal const val HOME_RETURN_REFRESH_MS=30L*60_000L
/** The most pages one refresh of Home fetches again, for someone who had scrolled that far. */
private const val HOME_REFRESH_PAGES=8
/** How long after any feed's last fetch revisiting that page refreshes it in place from YouTube Music. */
internal const val PAGE_REVISIT_REFRESH_MS=10L*60_000L
