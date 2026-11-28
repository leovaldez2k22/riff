package com.musicglass.desktop

import com.musicglass.data.*
import java.io.File
import java.net.URI
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal data class ScrobbleServiceView(val service:ScrobbleService,val connected:Boolean=false,val user:String="",val enabled:Boolean=false,val broken:Boolean=false,val pending:Int=0)
internal data class ScrobblingState(val services:List<ScrobbleServiceView> = listOf(ScrobbleServiceView(ScrobbleService.ListenBrainz)),val nowPlaying:Boolean=false,val localFiles:Boolean=false,val historyOn:Boolean=true,val busy:Boolean=false,val finishLastFm:Boolean=false,val message:String?=null)
internal sealed interface ScrobbleAction {
    class ConnectListenBrainz(val token:String):ScrobbleAction {override fun toString()="ConnectListenBrainz([redacted])"}
    data object BeginLastFm:ScrobbleAction
    data object FinishLastFm:ScrobbleAction
    data class Disconnect(val service:ScrobbleService,val confirmed:Boolean):ScrobbleAction
    data class Enable(val service:ScrobbleService,val enabled:Boolean):ScrobbleAction
    data class NowPlaying(val enabled:Boolean):ScrobbleAction
    data class LocalFiles(val enabled:Boolean):ScrobbleAction
}
/** One device's connections. No credential is reachable from [state], diagnostics or portable exports. */
internal class DesktopScrobbling(directory:File,store:SqliteLibraryRepository,
    private val http:ScrobbleHttp=DesktopScrobbleHttp(),secrets:ScrobbleSecretStore=DpapiScrobbleSecrets(File(directory,"scrobble-credentials")),
    private val config:LastFmConfiguration=DesktopBuildIdentity.lastFmConfiguration(),private val now:()->Long=System::currentTimeMillis,
    private val browse:(URI)->Boolean={uri->java.awt.Desktop.getDesktop().browse(uri);true}) :AutoCloseable {
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.IO)
    private val repository=ScrobbleRepository(store,now)
    internal val settings=ScrobbleSettings(repository,secrets)
    internal val outbox=ScrobbleOutbox(repository)
    @Volatile private var historyAllowed=true
    private var pendingLastFm:String?=null
    private val operations=Mutex()
    private val mutable=MutableStateFlow(ScrobblingState())
    val state:StateFlow<ScrobblingState> = mutable
    private val offered=setOf(ScrobbleService.ListenBrainz)+if(config.available)setOf(ScrobbleService.LastFm)else emptySet()
    internal val engine=Scrobbler(settings,outbox,scope,{historyAllowed},events={scope.launch{publish()}},wallNow=now,offered=offered,
        clientFactory={service,valid->val guarded=ScrobbleHttp{url,headers,body,type->if(!valid())throw CancellationException("Scrobbling stopped");http.call(url,headers,body,type)}
            when(service){ScrobbleService.ListenBrainz->ListenBrainzClient(guarded);ScrobbleService.LastFm->LastFmClient(config,guarded)}
        },changed={scope.launch{publish()}})
    init{scope.launch{publish()}}
    private fun publish(busy:Boolean=mutable.value.busy,message:String?=mutable.value.message) {
        mutable.value=ScrobblingState(offered.sortedBy{it.ordinal}.map{s->val a=settings.account(s);ScrobbleServiceView(s,a!=null,a?.user.orEmpty(),settings.enabled(s),a?.broken==true||(a==null&&repository.preference(s.key+"_configured")=="true"),outbox.rows(s).size)},settings.nowPlaying,settings.phoneFiles,historyAllowed,busy,pendingLastFm!=null,message)
    }
    fun historyChanged(on:Boolean){if(historyAllowed!=on){historyAllowed=on;if(!on){engine.cancelSends();engine.restart()};scope.launch{publish()}}}
    fun observe(clock:ScrobbleClockSample,play:ScrobblePlay?){engine.observe(clock,play)}
    fun accountChanged(){engine.restart()}
    suspend fun act(action:ScrobbleAction)=operations.withLock {
        if(action is ScrobbleAction.Enable||action is ScrobbleAction.Disconnect||action is ScrobbleAction.NowPlaying||action is ScrobbleAction.LocalFiles)engine.cancelSends()
        publish(busy=true,message=null)
        try {
            val message=when(action){
                is ScrobbleAction.ConnectListenBrainz->{
                    require(action.token.length in 1..200&&!action.token.any{it.isWhitespace()})
                    val user=ListenBrainzClient(http).validate(action.token)
                    when{user==null->"ListenBrainz refused the token";!settings.connect(ScrobbleService.ListenBrainz,user,action.token)->"Windows could not keep this connection";else->{engine.restart();"ListenBrainz connected"}}
                }
                ScrobbleAction.BeginLastFm->{
                    check(config.available);val client=LastFmClient(config,http);val token=client.requestToken()
                    if(token==null)"Last.fm could not start authorization"else {
                        val uri=URI(client.authorizeUrl(token));check(uri.scheme=="https"&&uri.host=="www.last.fm"&&uri.path=="/api/auth/"&&uri.userInfo==null&&uri.port==-1)
                        if(browse(uri)){pendingLastFm=token;"Allow Riff in your browser, then choose I have allowed Riff"}else"The browser could not be opened"
                    }
                }
                ScrobbleAction.FinishLastFm->{
                    check(config.available);val token=checkNotNull(pendingLastFm);val got=LastFmClient(config,http).session(token)
                    when {got==null->"Last.fm has not authorized Riff yet";!settings.connect(ScrobbleService.LastFm,got.first,got.second)->"Windows could not keep this connection";else->{pendingLastFm=null;engine.restart();"Last.fm connected"}}
                }
                is ScrobbleAction.Disconnect->{check(action.service in offered);if(!action.confirmed)"Confirm disconnect to remove the connection and its pending plays"else{settings.disconnect(action.service);engine.restart();"Disconnected; pending plays removed"}}
                is ScrobbleAction.Enable->{check(action.service in offered);settings.setEnabled(action.service,action.enabled);engine.restart();null}
                is ScrobbleAction.NowPlaying->{settings.nowPlaying=action.enabled;engine.restart();null}
                is ScrobbleAction.LocalFiles->{settings.phoneFiles=action.enabled;engine.restart();null}
            }
            publish(busy=false,message=message)
        }catch(c:CancellationException){publish(busy=false);throw c}catch(_:Exception){publish(busy=false,message="The connection could not be updated. No secret was logged; try again.")}
    }
    suspend fun clearOwner(scope:String)=operations.withLock{engine.cancelSends();outbox.clearScope(scope);if(engine.meter.play?.scope==scope)engine.restart();publish()}
    override fun close(){engine.cancelSends();scope.cancel();pendingLastFm=null;(http as? AutoCloseable)?.close()}
}
internal fun HostContext.observeScrobbling(service:DesktopScrobbling) {
    scope.launch {service.state.collect {view->enqueue{if(snapshot.running)mutableState.value=snapshot.copy(scrobbling=view)}}}
    scope.launch(Dispatchers.IO){var token=accounts.token.value
        combine(state,clock,accounts.token){s,c,a->Triple(s,c,a)}.collect{(s,c,a)->
            if(a!=token){service.accountChanged();token=a}
            service.historyChanged(s.historyPrivacy.saveHistory)
            val time=c.asPresented();val shown=s.asPresented();val entry=time.entryId
            if(s.running&&entry!=null&&shown.currentEntryId==entry){
                service.observe(ScrobbleClockSample(entry,time.presentation?.cycle?:0,time.epoch,time.anchorNanos,time.positionMs,time.playing&&shown.isPlaying&&!shown.isBuffering),scrobblePlay(shown.currentTrack,a.scope,id=""))
            }
        }
    }
}
