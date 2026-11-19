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
    fun accountChanged()=with(host){job?.cancel();generation++;mutableState.value=snapshot.copy(homeFeed=PageState.Empty,homeMood=null,homeMoods=emptyList());if(requested)load(null,true)}
    fun load(cursor:String?,preferCache:Boolean=false)=with(host) {
        requested=true
        require((cursor?.length?:0)<=32768)
        job?.cancel();val ticket=++generation;val token=accounts.token.value;val mood=snapshot.homeMood;val accountState=accounts.state.value
        val lease=musicSessions.lease(token);val owner=lease?.token?.scope?:Scopes.GUEST
        val previous=if(cursor!=null&&snapshot.homeFeedScope==owner)(snapshot.homeFeed as? PageState.Ready)?.items.orEmpty()else emptyList()
        val command=DesktopCommand.BrowseProvider(mood?.browseId?:"FEmusic_home",cursor,mood?.params,accountScope=lease?.token?.scope)
        val key=homeFeedKey(owner,command)
        if(cursor==null)mutableState.value=snapshot.copy(homeFeed=PageState.Loading,homeFeedScope=owner,homeMoods=if(snapshot.homeFeedScope==owner)snapshot.homeMoods else emptyList())
        job=scope.launch(Dispatchers.IO) {
            val cache=library?.store?.let(::CatalogCacheRepository)
            fun current()=ticket==generation&&accounts.isCurrent(token)&&snapshot.running&&snapshot.homeMood==mood&&accounts.state.value==accountState&&!(accountState is AccountState.SignedIn&&lease==null)&&(lease==null||musicSessions.accepts(lease))
            fun publish(page:DesktopCatalogPage,cached:Boolean) {enqueue {
                if(current())mutableState.value=snapshot.copy(homeOffline=false,homeFeedScope=owner,homeMoods=when {
                        page.moods.isEmpty()->snapshot.homeMoods
                        mood!=null||cursor!=null->(snapshot.homeMoods+page.moods).distinctBy{it.title}
                        else->page.moods
                    },
                    homeFeed=if(page.sections.isEmpty()&&previous.isEmpty())PageState.Empty else PageState.Ready(mergeHomeSections(previous,page.sections),page.next,cached))
            }}
            fun saved():DesktopCatalogPage?=memory.get(key)?:runCatching{cache?.get(key.scope,key.request,key.cursor)?.let{row->
                parseDesktopCatalogPage(Json.parseToJsonElement(row.payload))
            }}.getOrNull()
            try {
                if(preferCache){saved()?.let{publish(it,true);return@launch}}
                if(!current())return@launch
                val page=catalogGateway?.invoke(command)?:musicCatalog.client(lease).readFeed(command)
                if(!current())return@launch
                memory.put(key,page);page.raw?.let{runCatching{cache?.put(key.scope,key.request,key.cursor,it,page.next)}}
                publish(page,false)
            }catch(cancel:CancellationException){throw cancel}
            catch(error:Exception) {
                if(!current())return@launch
                if(error is MusicSessionRefused&&lease!=null){musicSessions.expire(token);return@launch}
                val page=saved()
                if(page!=null)publish(page,true)
                else enqueue{if(current())mutableState.value=snapshot.copy(homeOffline=isOfflineFailure(error),homeFeed=if(error is ProviderUnavailableException)PageState.Unsupported(error.message.orEmpty())else PageState.Failed("Home feed unavailable (${error.javaClass.simpleName})",true))}
            }
        }
    }
}
