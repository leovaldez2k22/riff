package com.musicglass.desktop

import com.musicglass.data.*
import kotlinx.coroutines.*
import kotlinx.serialization.json.Json

/** Anonymous feed/cache requests are fenced to both request generation and the account lifetime. */
internal class HomeFeedController(private val host:HostContext) {
    private var job:Job?=null
    @Volatile private var generation=0L
    fun load(cursor:String?)=with(host) {
        require((cursor?.length?:0)<=32768)
        job?.cancel();val ticket=++generation;val token=accounts.token.value;val mood=snapshot.homeMood
        val previous=if(cursor!=null)(snapshot.homeFeed as? PageState.Ready)?.items.orEmpty()else emptyList()
        val command=DesktopCommand.BrowseProvider(mood?.browseId?:"FEmusic_home",cursor,mood?.params)
        val key="home:${command.id}:${command.params.orEmpty()}"
        if(cursor==null)mutableState.value=snapshot.copy(homeFeed=PageState.Loading)
        job=scope.launch(Dispatchers.IO) {
            val cache=library?.store?.let(::CatalogCacheRepository)
            fun current()=ticket==generation&&accounts.isCurrent(token)&&snapshot.running&&snapshot.homeMood==mood
            fun publish(page:DesktopCatalogPage,cached:Boolean) {enqueue {
                if(current()) {
                    val shelves=page.sections
                    mutableState.value=snapshot.copy(homeMoods=if(page.moods.isNotEmpty())page.moods else snapshot.homeMoods,
                        homeFeed=if(shelves.isEmpty()&&previous.isEmpty())PageState.Empty else PageState.Ready(mergeHomeSections(previous,shelves),page.next,cached))
                }
            }}
            try {
                val page=catalogGateway?.invoke(command)?:publicCatalogProvider.value.catalog(command.id,cursor,command.params)
                if(!current())return@launch
                page.raw?.let{runCatching{cache?.put(Scopes.GUEST,key,cursor,it,page.next)}}
                publish(page,false)
            }catch(cancel:CancellationException){throw cancel}
            catch(error:Exception) {
                if(!current())return@launch
                val saved=runCatching{cache?.get(Scopes.GUEST,key,cursor)}.getOrNull()
                val page=saved?.let{runCatching{parseDesktopCatalogPage(Json.parseToJsonElement(it.payload))}.getOrNull()}
                if(page!=null)publish(page,true)
                else enqueue {if(current())mutableState.value=snapshot.copy(homeFeed=if(error is ProviderUnavailableException)PageState.Unsupported(error.message.orEmpty())else PageState.Failed("Home feed unavailable (${error.javaClass.simpleName})",true))}
            }
        }
    }
}
