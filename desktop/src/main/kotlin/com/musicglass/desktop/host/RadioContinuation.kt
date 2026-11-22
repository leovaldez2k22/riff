package com.musicglass.desktop

import kotlinx.coroutines.*

/** Actor requests ahead of the tail. Only an unchanged queue/account accepts the single append patch. */
internal class RadioContinuation(private val host:HostContext) {
    private var job:Job?=null
    private var last:String?=null
    private var attemptedAt=0L
    /** Video ids Refresh suggestions took out; the new batch and later extensions do not bring them back. */
    private val excluded=mutableSetOf<String>()
    /** The song [excluded] belongs to. A different current song starts a new queue's exclusions. */
    private var knownSeed:String?=null
    fun maybeExtend():Unit=with(host) {
        if(!snapshot.running||!snapshot.playWhenReady||snapshot.repeatMode!=RepeatMode.Off||radioAutoAdditions(snapshot.queueEntries.size)==0)return
        val index=snapshot.queueEntries.indexOfFirst{it.queueId==snapshot.currentEntryId}
        if(index<0||index<snapshot.queueEntries.size-2)return
        val entry=snapshot.queueEntries.lastOrNull()?:return
        val seed=radioSeed(entry)?:return
        rememberSeed(snapshot.queueEntries[index])
        val token=accounts.token.value
        val revision=snapshot.queueRevision
        val key="${token.scope}:${entry.queueId}:$revision"
        if(job?.isActive==true||(last==key&&System.currentTimeMillis()-attemptedAt<60_000))return
        last=key;attemptedAt=System.currentTimeMillis()
        job=tracked{scope.launch(Dispatchers.IO) {
            try {
                val page=request(seed,null)
                enqueue {
                    if(snapshot.running&&accounts.isCurrent(token)&&snapshot.queueRevision==revision&&snapshot.queueEntries.lastOrNull()?.queueId==entry.queueId) {
                        val additions=radioCandidates(page.cards,snapshot.queueEntries,snapshot.neverPlayEntries,excluded).take(radioAutoAdditions(snapshot.queueEntries.size)).map{QueueEntry(song=it,automatic=true)}
                        if(additions.isNotEmpty())commitQueue(snapshot.queueEntries+additions)
                    }
                }
            }catch(cancel:CancellationException){throw cancel}catch(_:Exception){ }
        }}
    }

    /**
     * Owner, 13 Nov: the queue's refresh button. The autoplay entries after the song playing go; the ones the user
     * chose stay where they are. A fresh batch follows, seeded by the song playing now. Songs taken out stay in
     * [excluded], so the new batch does not bring them back.
     */
    fun refresh():Unit=with(host) {
        if(!snapshot.running)return
        val entries=snapshot.queueEntries
        val current=entries.indexOfFirst{it.queueId==snapshot.asPresented().currentEntryId}
        if(current<0)return
        val entry=entries[current]
        if(entry.song.isLive)return
        val seed=radioSeed(entry)?:return
        rememberSeed(entry)
        job?.cancel();job=null;last=null;attemptedAt=0
        val removed=entries.drop(current+1).filter{it.automatic}
        removed.forEach{song->radioSeed(song)?.let(excluded::add)}
        val kept=entries.take(current+1)+entries.drop(current+1).filterNot{it.automatic}
        if(removed.isNotEmpty())commitQueue(kept)
        val known=snapshot.queueEntries
        val blocked=snapshot.neverPlayEntries
        val skip=excluded.toSet()
        val token=accounts.token.value
        val revision=snapshot.queueRevision
        job=tracked{scope.launch(Dispatchers.IO) {
            try {
                var cursor:String?=null
                var pages=0
                var found=emptyList<SongItem>()
                // A page with nothing new (after Refresh, every song on the first was just removed) is followed by
                // the next one, up to three. Without a continuation the provider gives one page.
                while(found.isEmpty()&&pages<3) {
                    pages++
                    val page=request(seed,cursor)
                    found=radioCandidates(page.cards,known,blocked,skip)
                    val next=page.next
                    if(next==null||next==cursor)break
                    cursor=next
                }
                enqueue {
                    if(snapshot.running&&accounts.isCurrent(token)&&snapshot.queueRevision==revision) {
                        val additions=found.take(minOf(25,5000-snapshot.queueEntries.size)).map{QueueEntry(song=it,automatic=true)}
                        if(additions.isNotEmpty())commitQueue(snapshot.queueEntries+additions)
                        else mutableState.value=snapshot.copy(notificationMessage="No more playable recommendations right now")
                    }
                }
            }catch(cancel:CancellationException){throw cancel}catch(_:Exception){ }
        }}
    }

    /** A new song playing is a new queue: its refresh exclusions start empty. */
    private fun rememberSeed(entry:QueueEntry) {
        val seed=radioSeed(entry)
        if(seed!=knownSeed){knownSeed=seed;excluded.clear()}
    }
    private suspend fun HostContext.request(seed:String,cursor:String?):DesktopCatalogPage =
        catalogGateway?.invoke(DesktopCommand.BrowseProvider(radioVideoId=seed,cursor=cursor))
            ?:publicCatalogProvider.value.recommendations(seed,cursor)
}
