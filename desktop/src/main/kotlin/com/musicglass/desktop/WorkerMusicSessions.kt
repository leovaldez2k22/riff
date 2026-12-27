package com.musicglass.desktop

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger


/** One worker-owned credential/client; no disk storage, CLI, environment or public diagnostics. */
internal class WorkerMusicSessions(
    private val create: (MusicSession, (MusicCookieRotation) -> Unit) -> AccountAudioClient,
    private val refused: (String, Long) -> Unit = { _, _ -> },
    private val rotated: (AudioEvent.MusicCookiesRotated) -> Unit = {}
):AutoCloseable {
    internal interface AccountAudioClient:AutoCloseable { fun open(id:String):CachedByteSource; fun lookAhead(id:String){} }
    private val guard=Any()
    private var session:MusicSession?=null
    private var client:AccountAudioClient?=null
    private var sequence=0L
    /**
     * AUDIO-08: the clients with an open (or look-ahead) call in flight. A rotation used to close the old client while a
     * decoder was still opening from it, which surfaced as `AccountAudioUnavailable` after an account switch or restart.
     * The close is now deferred until the last in-flight call returns.
     */
    private val inFlight=ConcurrentHashMap<AccountAudioClient,AtomicInteger>()
    private val retiring=ConcurrentHashMap.newKeySet<AccountAudioClient>()
    private fun retain(value:AccountAudioClient){inFlight.computeIfAbsent(value){AtomicInteger()}.incrementAndGet()}
    private fun release(value:AccountAudioClient){
        val counter=inFlight[value]?:return
        if(counter.decrementAndGet()>0)return
        inFlight.remove(value)
        if(retiring.remove(value))runCatching{value.close()}
    }
    /** Closes now when nothing uses the client, otherwise when its last in-flight call returns. */
    private fun retire(value:AccountAudioClient?){
        if(value==null)return
        if(inFlight.containsKey(value)){retiring.add(value);return}
        runCatching{value.close()}
    }
    /**
     * AUDIO-08: the session now installed for [scope], when it replaced [captured] with a different instance for the
     * same account. A cross-scope replacement returns null so an open for the old scope is still refused at once.
     */
    private fun sameScopeReplacement(scope:String,captured:MusicSession):MusicSession?=synchronized(guard){
        val current=session?:return null
        if(current===captured)return null
        if(musicScopeFor(current.syncId)!=scope)return null
        if(client==null)return null
        current
    }
    /** Startup plan Phase 5: a look-ahead for the signed-in account's song; false when that account is not installed. */
    fun lookAhead(scope:String,id:String):Boolean {
        val active=synchronized(guard){
            val secret=session?:return false
            val current=client?:return false
            if(musicScopeFor(secret.syncId)!=scope)return false
            current
        }
        retain(active)
        try{active.lookAhead(id)}finally{release(active)}
        return true
    }
    fun update(command:AudioCommand.MusicSessionUpdate):Boolean=synchronized(guard){
        if(command.sequence<=sequence)return false
        retire(client);client=null;session=null;sequence=command.sequence
        command.session?.let { incoming ->
            val secret = MusicSession(incoming.cookie, incoming.visitor, incoming.syncId, incoming.accountIndex, incoming.revision)
            val installed = command.sequence
            val owner = musicScopeFor(secret.syncId)
            val replacement = create(secret) { rotation ->
                synchronized(guard) {
                    if (session === secret && sequence == installed) {
                        secret.rotated(rotation)?.let {
                            secret.replaceCookie(it)
                            rotated(AudioEvent.MusicCookiesRotated(owner, installed, rotation))
                        }
                    }
                }
            }
            session = secret
            client = replacement
        }
        true
    }
    /** [report]: whether a refusal is told to the host, which then checks the account. */
    fun open(scope:String,id:String,report:Boolean=true):CachedByteSource {
        checkedAudioScope(scope);require(scope.startsWith("account_")&&id.matches(Regex("[A-Za-z0-9_-]{11}")))
        // AUDIO-08: a same-scope rotation may land while the decoder opens. It is retried once against the newly
        // installed client; a cross-scope change is still refused immediately and never shares another account's client.
        for(attempt in 0..1){
            val captured=synchronized(guard){Triple(session,client,sequence)}
            val secret=captured.first
            if(secret==null||musicScopeFor(secret.syncId)!=scope)throw AccountAudioUnavailable()
            val active=captured.second?:throw AccountAudioUnavailable()
            retain(active)
            var source:CachedByteSource?=null
            try {
                // AUDIO-08: re-checked after the retain, so a rotation that landed between the capture and here is a
                // clean retry (or refusal), never an open on a client that was just retired.
                if(!synchronized(guard){session===secret&&sequence==captured.third}){
                    if(attempt==0&&sameScopeReplacement(scope,secret)!=null)continue
                    throw AccountAudioUnavailable()
                }
                val opened=try{active.open(id)}catch(e:Exception){
                    if(musicAuthenticationRefusal(e)){if(report)refused(scope,captured.third);throw AccountAudioExpired(scope,captured.third)}else throw AccountAudioSourceFailure(e)
                }
                source=opened
                val current=synchronized(guard){session===secret&&sequence==captured.third}
                if(current){source=null;return wrap(scope,secret,captured.third,opened)}
                val replacement=sameScopeReplacement(scope,secret)
                if(attempt==0&&replacement!=null){source=null;runCatching{opened.close()};continue}
                source=null
                runCatching{opened.close()}
                throw AccountAudioUnavailable()
            } finally {
                source?.let{runCatching{it.close()}}
                release(active)
            }
        }
        throw AccountAudioUnavailable()
    }
    /** The returned source fails as soon as its session is replaced, whatever the replacing account is. */
    private fun wrap(scope:String,secret:MusicSession,installed:Long,source:CachedByteSource):CachedByteSource=object:CachedByteSource(source.durationMs){
        init{loudnessDb=source.loudnessDb}
        private fun current(){if(!synchronized(guard){session===secret&&sequence==installed})throw AccountAudioUnavailable()}
        override fun readAt(position:Long,target:ByteArray,offset:Int,count:Int):Int {current();return try{source.readAt(position,target,offset,count)}catch(e:Exception){if(musicAuthenticationRefusal(e)){refused(scope,installed);throw AccountAudioExpired(scope,installed)};throw AccountAudioSourceFailure(e)}}
        override fun length():Long {current();return source.length()}
        override fun cachedEncodedSnapshot(destination:java.io.File):Boolean{current();return source.cachedEncodedSnapshot(destination)}
        override fun cachedTailSnapshot():CachedTailByteSource?{current();return source.cachedTailSnapshot()}
        override fun cachedHeadSnapshot():CachedTailByteSource?{current();return source.cachedHeadSnapshot()}
        override fun loadedThroughByte():Long?{current();return source.loadedThroughByte()}
        override fun byteLength():Long?{current();return source.byteLength()}
        override fun close()=source.close()
    }
    override fun close(){
        val previous=synchronized(guard){val old=client;client=null;session=null;sequence++;old}
        retire(previous)
    }
}
internal class AccountAudioExpired(val scope:String,val sessionSequence:Long):AudioOperationException("ACCOUNT_SESSION_EXPIRED","YouTube Music refused the playback request",java.io.IOException("Session refused"))
internal class AccountAudioUnavailable:AudioOperationException("ACCOUNT_SESSION_REQUIRED","Connect the source's Music account to play this track",java.io.IOException("Session unavailable"))

internal class AccountAudioSourceFailure(cause:Throwable):AudioOperationException("SOURCE_IO_FAILED","This could not be played. Press Play to try again.",cause)
