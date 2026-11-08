package com.musicglass.desktop

import com.musicglass.data.*
import kotlinx.coroutines.*
import kotlinx.serialization.json.*

internal class PublicFeedController(private val host:HostContext) {
    private val jobs=mutableMapOf<Boolean,Job>()
    private val tickets=java.util.concurrent.ConcurrentHashMap<Boolean,Long>()
    fun load(command:DesktopCommand.LoadPublicFeed)=with(host) {
        require(command.podcasts||command.category in radioCategories)
        val kind=command.podcasts;val ticket=(tickets[kind]?:0)+1;tickets[kind]=ticket
        jobs.remove(kind)?.cancel();val token=accounts.token.value
        mutableState.value=if(kind)snapshot.copy(podcastFeed=PageState.Loading)else snapshot.copy(radioFeed=PageState.Loading,radioCategory=command.category)
        fun publish(state:PageState<ProviderHomeSection>) {enqueue {
            if(snapshot.running&&accounts.isCurrent(token)&&tickets[kind]==ticket)
                mutableState.value=if(kind)snapshot.copy(podcastFeed=state)else snapshot.copy(radioFeed=state)
        }}
        jobs[kind]=scope.launch(Dispatchers.IO) {
            val cache=library?.store?.let(::CatalogCacheRepository)
            val key=if(kind)"public-podcasts"else"public-radio:${command.category}"
            try {
                val sections=catalogGateway?.invoke(DesktopCommand.BrowseProvider(id=key))?.sections
                    ?:if(kind)publicCatalogProvider.value.podcastSections()else publicCatalogProvider.value.liveStations(command.category)
                val encoded=encodePublicFeed(sections).toString()
                runCatching{cache?.put(Scopes.GUEST,key,null,encoded,null)}
                publish(if(sections.isEmpty())PageState.Empty else PageState.Ready(sections))
            }catch(cancel:CancellationException){throw cancel}catch(error:Exception) {
                val saved=runCatching{cache?.get(Scopes.GUEST,key,null)?.payload?.let{raw->decodePublicFeed(Json.parseToJsonElement(raw))}}.getOrNull()
                publish(if(!saved.isNullOrEmpty())PageState.Ready(saved,cached=true)else if(error is ProviderUnavailableException)PageState.Unsupported(error.message.orEmpty())else PageState.Failed("${if(kind)"Podcasts"else"Radio"} unavailable (${error.javaClass.simpleName})",true))
            }
        }
    }
}
