package com.musicglass.desktop

import kotlinx.coroutines.*

/** Actor requests ahead of the tail. Only an unchanged queue/account accepts the single append patch. */
internal class RadioContinuation(private val host:HostContext) {
    private var job:Job?=null
    private var last:String?=null
    private var attemptedAt=0L
    fun maybeExtend():Unit=with(host) {
        if(!snapshot.running||!snapshot.playWhenReady||snapshot.repeatMode!=RepeatMode.Off||snapshot.queueEntries.size>=5000)return
        val index=snapshot.queueEntries.indexOfFirst{it.queueId==snapshot.currentEntryId}
        if(index<0||index<snapshot.queueEntries.size-2)return
        val entry=snapshot.queueEntries.lastOrNull()?:return
        val seed=radioSeed(entry)?:return
        val token=accounts.token.value
        val revision=snapshot.queueRevision
        val key="${token.scope}:${entry.queueId}:$revision"
        if(job?.isActive==true||(last==key&&System.currentTimeMillis()-attemptedAt<60_000))return
        last=key;attemptedAt=System.currentTimeMillis()
        job=tracked{scope.launch(Dispatchers.IO) {
            try {
                val page=catalogGateway?.invoke(DesktopCommand.BrowseProvider(radioVideoId=seed))?:publicCatalogProvider.value.recommendations(seed)
                enqueue {
                    if(snapshot.running&&accounts.isCurrent(token)&&snapshot.queueRevision==revision&&snapshot.queueEntries.lastOrNull()?.queueId==entry.queueId) {
                        val additions=radioCandidates(page.cards,snapshot.queueEntries,snapshot.neverPlayEntries).take(minOf(25,5000-snapshot.queueEntries.size)).map{QueueEntry(song=it)}
                        if(additions.isNotEmpty())commitQueue(snapshot.queueEntries+additions)
                    }
                }
            }catch(cancel:CancellationException){throw cancel}catch(_:Exception){ }
        }}
    }
}
