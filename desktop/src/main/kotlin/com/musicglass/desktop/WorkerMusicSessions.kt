package com.musicglass.desktop


/** One worker-owned credential/client; no disk storage, CLI, environment or public diagnostics. */
internal class WorkerMusicSessions(private val create:(MusicSession)->AccountAudioClient,private val refused:(String,Long)->Unit={_,_->}):AutoCloseable {
    internal interface AccountAudioClient:AutoCloseable { fun open(id:String):CachedByteSource }
    private val guard=Any()
    private var session:MusicSession?=null
    private var client:AccountAudioClient?=null
    private var sequence=0L
    fun update(command:AudioCommand.MusicSessionUpdate):Boolean=synchronized(guard){
        if(command.sequence<=sequence)return false
        client?.close();client=null;session=null;sequence=command.sequence
        command.session?.let{secret->val replacement=create(secret);session=secret;client=replacement}
        true
    }
    fun open(scope:String,id:String):CachedByteSource {
        checkedAudioScope(scope);require(scope.startsWith("account_")&&id.matches(Regex("[A-Za-z0-9_-]{11}")))
        val captured=synchronized(guard){Triple(session,client,sequence)}
        val secret=captured.first
        if(secret==null||musicScopeFor(secret.syncId)!=scope)throw AccountAudioUnavailable()
        val source=try{checkNotNull(captured.second).open(id)}catch(e:Exception){
            if(musicAuthenticationRefusal(e)){refused(scope,captured.third);throw AccountAudioExpired(scope,captured.third)}else throw AccountAudioSourceFailure(e)
        }
        val current=synchronized(guard){session===secret&&sequence==captured.third}
        if(!current){source.close();throw AccountAudioUnavailable()}
        return object:CachedByteSource(source.durationMs){
            init{loudnessDb=source.loudnessDb}
            private fun current(){if(!synchronized(guard){session===secret&&sequence==captured.third})throw AccountAudioUnavailable()}
            override fun readAt(position:Long,target:ByteArray,offset:Int,count:Int):Int {current();return try{source.readAt(position,target,offset,count)}catch(e:Exception){if(musicAuthenticationRefusal(e)){refused(scope,captured.third);throw AccountAudioExpired(scope,captured.third)};throw AccountAudioSourceFailure(e)}}
            override fun length():Long {current();return source.length()}
            override fun cachedEncodedSnapshot(destination:java.io.File):Boolean{current();return source.cachedEncodedSnapshot(destination)}
            override fun cachedTailSnapshot():CachedTailByteSource?{current();return source.cachedTailSnapshot()}
            override fun cachedHeadSnapshot():CachedTailByteSource?{current();return source.cachedHeadSnapshot()}
            override fun loadedThroughByte():Long?{current();return source.loadedThroughByte()}
            override fun byteLength():Long?{current();return source.byteLength()}
            override fun close()=source.close()
        }
    }
    override fun close(){synchronized(guard){try{client?.close()}finally{client=null;session=null;sequence++}}}
}
internal class AccountAudioExpired(val scope:String,val sessionSequence:Long):AudioOperationException("ACCOUNT_SESSION_EXPIRED","Music session expired; reconnect to continue",java.io.IOException("Session refused"))
internal class AccountAudioUnavailable:AudioOperationException("ACCOUNT_SESSION_REQUIRED","Connect the source's Music account to play this track",java.io.IOException("Session unavailable"))

internal class AccountAudioSourceFailure(cause:Throwable):AudioOperationException("SOURCE_IO_FAILED","The account audio source could not be read",cause)
