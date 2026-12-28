package com.musicglass.desktop
import com.musicglass.data.*
import kotlinx.coroutines.*

/** Stages pages in memory; only a complete, still-current refresh replaces the saved account snapshot. */
internal class ProviderLibraryController(private val host:HostContext):AutoCloseable {
    private var job:Job?=null
    @Volatile private var generation=0L
    @Volatile private var fetchedAtMs=0L
    private var requested=false
    @Volatile var reader:ProviderLibrary?=null;private set
    /**
     * Publishes one state, not an empty view followed by a reload: another thread reading between the two saw the library
     * empty and not refreshing (25 November 2026). A forced load sets the whole view on every path, as a cleared view would.
     */
    fun accountChanged()=with(host){job?.cancel();generation++;fetchedAtMs=0L;reader=null;if(requested)load(true)else mutableState.value=snapshot.copy(accountLibrary=AccountLibraryView())}
    fun mutated(){if(requested)load(true)}
    /** Library is visited again: refresh in place if signed in and [PAGE_REVISIT_REFRESH_MS] elapsed since last sync. */
    fun shown(nowMs:Long=System.currentTimeMillis())=with(host){
        val token=accounts.token.value
        if(musicSessions.lease(token)==null||job?.isActive==true)return@with
        if(snapshot.accountLibrary.pages.isEmpty())load(false)
        else if(fetchedAtMs>0L&&nowMs-fetchedAtMs>=PAGE_REVISIT_REFRESH_MS)load(true)
    }
    /** Window returned to focus: refresh account library in place if [HOME_RETURN_REFRESH_MS] elapsed. */
    fun returned(nowMs:Long=System.currentTimeMillis())=with(host){
        if(requested&&job?.isActive!=true&&fetchedAtMs>0L&&nowMs-fetchedAtMs>=HOME_RETURN_REFRESH_MS&&musicSessions.lease(accounts.token.value)!=null)load(true)
    }
    fun load(force:Boolean=false):Unit=with(host){
        requested=true
        val token=accounts.token.value;val lease=musicSessions.lease(token)
        val retained=token.scope.startsWith("account_")&&accounts.state.value is AccountState.Expired
        if(lease==null&&!retained){job?.cancel();generation++;reader=null;mutableState.value=snapshot.copy(accountLibrary=AccountLibraryView());return}
        if(!force&&snapshot.accountLibrary.owner==token.scope&&(job?.isActive==true||snapshot.accountLibrary.pages.isNotEmpty()))return
        val storage=library?.accountCache?:run{mutableState.value=snapshot.copy(accountLibrary=AccountLibraryView());return}
        job?.cancel();val ticket=++generation
        val keepExisting=lease!=null&&snapshot.accountLibrary.owner==token.scope&&snapshot.accountLibrary.pages.values.any{it is PageState.Ready||it is PageState.Empty}
        mutableState.value=snapshot.copy(accountLibrary=if(keepExisting)snapshot.accountLibrary.copy(refreshing=true,connected=lease!=null)else AccountLibraryView(token.scope,AccountLibraryKind.entries.associateWith{PageState.Loading},true,connected=lease!=null))
        // 29 December 2026: a load that takes over from an unfinished one keeps what is shown, but what is still blank fills as it comes.
        val blank=if(keepExisting)snapshot.accountLibrary.pages.filterValues{it==PageState.Loading}.keys else emptySet()
        job=scope.launch(Dispatchers.IO){
            fun current()=snapshot.running&&ticket==generation&&accounts.isCurrent(token)&&(lease==null||musicSessions.accepts(lease))
            fun publish(action:(AccountLibraryView)->AccountLibraryView){enqueue{if(current())mutableState.value=snapshot.copy(accountLibrary=action(snapshot.accountLibrary))}}
            try{
                val saved=storage.load(token.scope)
                if(!current())return@launch
                val cached=saved?.rows?.groupBy{AccountLibraryKind.valueOf(it.kind)}?.mapValues{(_,rows)->rows.sortedBy{it.position}.map{decodeLibraryCard(it.payload)}}
                if(cached!=null&&!keepExisting)publish{view->view.copy(pages=AccountLibraryKind.entries.associateWith{kind->cached[kind].orEmpty().let{if(it.isEmpty())PageState.Empty else PageState.Ready(it,cached=true)}})}
                if(lease==null){publish{view->view.copy(refreshing=false,message="Reconnect to refresh your account library.",pages=if(saved==null)AccountLibraryKind.entries.associateWith{PageState.Failed("No saved account library is available.",true)}else view.pages)};return@launch}
                val revision=(saved?.revision?:0)+1
                val service=ProviderLibrary(token,revision,{command->catalogGateway?.invoke(command)?:musicCatalog.client(lease).readLibrary(command)},::current)
                reader=service
                val results=coroutineScope{AccountLibraryKind.entries.map{kind->async{
                    // Owner, 11 December 2026 (start-up lag): a kind with a saved copy keeps it until its refresh is complete,
                    // instead of swapping the whole list for its first page and then growing it page by page. Each of those
                    // steps was an app-state change that rebuilt the window, about fifteen in the first seconds after launch.
                    val partial=if(keepExisting)kind in blank else cached?.get(kind).isNullOrEmpty()
                    kind to service.all(kind){cards,next->if(partial)publish{view->view.copy(pages=view.pages+(kind to if(cards.isEmpty())PageState.Empty else PageState.Ready(cards,next)))}}
                }}.awaitAll().toMap()}
                if(!current())return@launch
                val rows=results.flatMap{(kind,cards)->cards.mapIndexed{position,card->ProviderLibraryRow(kind.name,card.key(),position.toLong(),encodeLibraryCard(card))}}
                storage.replace(token.scope,revision,rows,::current)
                fetchedAtMs=System.currentTimeMillis()
                publish{view->view.copy(refreshing=false,message=null,pages=results.mapValues{(_,cards)->if(cards.isEmpty())PageState.Empty else PageState.Ready(cards)})}
            }catch(c:CancellationException){throw c}catch(e:Exception){
                if(!current())return@launch
                if(e is MusicSessionRefused)accountRuntime.checkSession(token, forced = true)
                publish{view->view.copy(refreshing=false,message="Could not finish refreshing your account library. Showing available items; try again.",pages=view.pages.mapValues{(_,page)->if(page==PageState.Loading)PageState.Failed("Account items could not be loaded",true)else page})}
            }
        }
    }
    override fun close(){generation++;job?.cancel();reader=null}
}
