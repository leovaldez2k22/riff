package com.musicglass.desktop

import com.musicglass.data.*
import java.io.File
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicLong

internal interface ScrobbleSecretStore {
    fun store(service:ScrobbleService,token:String)
    fun load(service:ScrobbleService):String?
    fun delete(service:ScrobbleService)
}
/** Separate entropy kinds from OAuth credentials. Current-user DPAPI, never a portable backup. */
internal class DpapiScrobbleSecrets(directory:File):ScrobbleSecretStore {
    private val vault by lazy{DpapiCredentialVault(directory)}
    override fun store(service:ScrobbleService,token:String){val bytes=token.toByteArray();try{vault.store("local",service.key,bytes)}finally{bytes.fill(0)}}
    override fun load(service:ScrobbleService):String? {val bytes=vault.load("local",service.key)?:return null;return try{bytes.toString(Charsets.UTF_8)}finally{bytes.fill(0)}}
    override fun delete(service:ScrobbleService)=vault.delete("local",service.key)
}
internal class ScrobbleAccount(val user:String,val token:String,val broken:Boolean=false) {
    override fun toString()="ScrobbleAccount(user=[redacted], token=[redacted], broken=$broken)"
    override fun equals(other:Any?)=other is ScrobbleAccount&&user==other.user&&token==other.token&&broken==other.broken
    override fun hashCode()=user.hashCode()+broken.hashCode()
}
internal class ScrobbleSettings(private val repository:ScrobbleRepository,private val secrets:ScrobbleSecretStore) {
    private val opened=mutableMapOf<ScrobbleService,ScrobbleAccount>()
    private val flags=java.util.concurrent.ConcurrentHashMap(repository.preferences())
    private fun put(key:String,value:String){repository.set(key,value);flags[key]=value}
    private val revision=AtomicLong()
    val generation get()=revision.get()
    @Synchronized fun account(service:ScrobbleService):ScrobbleAccount? {
        if(flags.get(service.key+"_configured")!="true")return null
        val account=opened[service]?:runCatching{secrets.load(service)?.let{ScrobbleAccount(flags.get(service.key+"_user").orEmpty(),it)}}.getOrNull()?.also{opened[service]=it}?:return null
        return ScrobbleAccount(account.user,account.token,flags.get(service.key+"_broken")=="true")
    }
    @Synchronized fun connect(service:ScrobbleService,user:String,token:String):Boolean {
        require(token.length in 1..4096&&!token.any{it=='\r'||it=='\n'})
        var stored=false
        return try{secrets.store(service,token);stored=true;opened.remove(service);put(service.key+"_user",user.replace(token,"[redacted]").take(80));put(service.key+"_broken","false");put(service.key+"_configured","true");put(service.key+"_on","true");revision.incrementAndGet();true}catch(_:Exception){if(stored)runCatching{secrets.delete(service)};false}
    }
    @Synchronized fun disconnect(service:ScrobbleService){setEnabled(service,false);revision.incrementAndGet();secrets.delete(service);opened.remove(service);repository.disconnect(service.key);listOf("_user","_on","_broken","_configured","_pause").forEach{flags.remove(service.key+it)}}
    fun enabled(service:ScrobbleService)=flags.get(service.key+"_on")=="true"
    fun setEnabled(service:ScrobbleService,on:Boolean){revision.incrementAndGet();flags[service.key+"_on"]=on.toString();put(service.key+"_on",on.toString())}
    fun markBroken(service:ScrobbleService){revision.incrementAndGet();put(service.key+"_broken","true")}
    fun active(service:ScrobbleService)=if(enabled(service))account(service)?.takeUnless{it.broken}else null
    var nowPlaying:Boolean
        get()=flags.get("now_playing")=="true"
        set(value){revision.incrementAndGet();put("now_playing",value.toString())}
    var phoneFiles:Boolean
        get()=flags.get("local_files")=="true"
        set(value){revision.incrementAndGet();put("local_files",value.toString())}
    fun pausedUntil(service:ScrobbleService)=flags.get(service.key+"_pause")?.toLongOrNull()?:0
    fun pause(service:ScrobbleService,until:Long)=put(service.key+"_pause",until.toString())
}
internal class ScrobbleOutbox(private val repository:ScrobbleRepository) {
    fun rows(service:ScrobbleService)=repository.rows(service.key).mapNotNull(::decode)
    private fun decode(r:ScrobblePendingRecord)=decodePending(r.payload).singleOrNull()?.copy(attempts=r.attempts,notBefore=r.notBefore)
    fun add(service:ScrobbleService,p:ScrobblePlay)=repository.add(service.key,ScrobblePendingRecord(p.id,p.scope,p.startedAtMs,encodePending(listOf(PendingScrobble(p)))))
    fun due(service:ScrobbleService,limit:Int=SCROBBLE_BATCH,includeDevice:Boolean=true)=repository.due(service.key,500).mapNotNull(::decode).filter{includeDevice||!it.play.device}.take(limit)
    fun remove(service:ScrobbleService,ids:Collection<String>)=repository.remove(service.key,ids)
    fun later(service:ScrobbleService,ids:Collection<String>,waitMs:Long)=repository.later(service.key,ids,waitMs)
    fun clear(service:ScrobbleService)=repository.clear(service.key)
    fun clearScope(scope:String)=repository.clearScope(scope)
}
/** No polling timer: a clock/state event or a connection action batches due work. */
internal class Scrobbler(private val settings:ScrobbleSettings,private val outbox:ScrobbleOutbox,private val scope:CoroutineScope,
    private val historyOn:()->Boolean,private val events:(String)->Unit={},private val wallNow:()->Long=System::currentTimeMillis,
    private val clients:Map<ScrobbleService,ScrobbleClient> = emptyMap(),private val offered:Set<ScrobbleService> = setOf(ScrobbleService.ListenBrainz),
    private val clientFactory:((ScrobbleService,()->Boolean)->ScrobbleClient)?=null,private val changed:()->Unit={}) {
    private val counter=ScrobbleClockCounter(wallNow)
    val meter get()=counter.meter
    private var fresh=true
    private var announced:String?=null
    private var lastFlush=0L
    private val sending=Mutex()
    @Volatile private var sender:Job?=null
    private val announcements=java.util.concurrent.CopyOnWriteArrayList<Job>()
    private fun active()=ScrobbleService.entries.filter{it in offered}.mapNotNull{s->settings.active(s)?.let{s to it}}
    @Synchronized fun restart(){fresh=true;counter.reset();announced=null}
    fun cancelSends(){sender?.cancel();announcements.forEach{it.cancel()};announcements.clear()}
    private fun eligible(p:ScrobblePlay?)=p?.takeIf{(!it.device||settings.phoneFiles)&&scrobbleThresholdMs(it.durationMs)!=null}
    @Synchronized fun tick(deltaMs:Long,playing:Boolean,positionMs:Long,play:()->ScrobblePlay?) {
        if(!historyOn()){restart();cancelSends();return}
        if(fresh&&playing){
            val ready=eligible(play())
            if(ready!=null){fresh=false;meter.start(ready.copy(startedAtMs=wallNow()-deltaMs.coerceAtLeast(0)),(positionMs-deltaMs).coerceAtLeast(0))}
        }
        process(meter.heard(deltaMs,playing,positionMs),playing)
    }
    @Synchronized fun observe(clock:ScrobbleClockSample,play:ScrobblePlay?){if(!historyOn()){restart();cancelSends();return};process(counter.sample(clock,eligible(play)),clock.playing)}
    private fun process(ready:ScrobblePlay?,playing:Boolean) {
        if(!historyOn()){cancelSends();return}
        val current=meter.play
        if(current!=null&&playing&&announced!=current.id&&settings.nowPlaying){announced=current.id
            active().forEach{(service,account)->val revision=settings.generation
                val valid={historyOn()&&settings.generation==revision&&settings.active(service)!=null}
                val client=clients[service]?:clientFactory?.invoke(service,valid)
                if(client!=null){val job=scope.launch(Dispatchers.IO){if(valid())try{client.nowPlaying(account.token,current)}catch(c:CancellationException){throw c}catch(_:Exception){}};announcements+=job;job.invokeOnCompletion{announcements-=job}}
            }
        }
        if(ready!=null&&(!ready.device||settings.phoneFiles)){var added=0;active().forEach{(s,_)->if(outbox.add(s,ready))added++};if(added>0){changed();flush(true)}}
        else if(wallNow()-lastFlush>60000)flush()
    }
    fun flush(force:Boolean=false){if(!historyOn()||(!force&&wallNow()-lastFlush<60000))return;lastFlush=wallNow();if(sender?.isActive==true)return
        sender=scope.launch(Dispatchers.IO){sending.withLock{sendDue()}}
    }
    internal suspend fun sendDue(){
        if(!historyOn())return
        for((service,account) in active()){
            if(!historyOn()||settings.pausedUntil(service)>wallNow())continue
            val revision=settings.generation
            val valid={historyOn()&&settings.generation==revision&&settings.active(service)!=null}
            val client=clients[service]?:clientFactory?.invoke(service,valid)?:continue
            val rows=outbox.due(service,includeDevice=settings.phoneFiles);if(rows.isEmpty()||!valid())continue
            val outcome=try{client.submit(account.token,rows.map{it.play})}catch(c:CancellationException){throw c}catch(_:Exception){ScrobbleOutcome(retry=rows.map{it.play.id}.toSet())}
            currentCoroutineContext().ensureActive();if(!valid())continue
            outbox.remove(service,outcome.sent+outcome.refused)
            val attempts=rows.filter{it.play.id in outcome.retry}.maxOfOrNull{it.attempts}?:0
            outbox.later(service,outcome.retry,outcome.waitMs?:scrobbleBackoffMs(attempts))
            outcome.waitMs?.let{settings.pause(service,wallNow()+it)}
            if(outcome.unauthorized)settings.markBroken(service)
            changed()
            events("scrobble_send kind=${service.key} count=${outcome.sent.size} rejected=${outcome.refused.size} waiting=${outcome.retry.size}")
        }
    }
}
