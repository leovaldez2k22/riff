package com.musicglass.desktop

import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.coroutines.coroutineContext

/** One start-time budget for every desktop MusicBrainz feature. Cancellation never spends a turn. */
internal class MusicBrainzGate(private val now:()->Long={System.nanoTime()/1000000}, private val pause:suspend(Long)->Unit={delay(it)}) {
    companion object { val shared=MusicBrainzGate() }
    private val guard=Mutex()
    private var last=Long.MIN_VALUE/2
    @Volatile private var coolingUntil=Long.MIN_VALUE/2
    suspend fun awaitTurn(allowed:()->Boolean={true})=guard.withLock {
        while(true) {
            val wait=maxOf(last+1100,coolingUntil)-now()
            check(wait<=30000) { "MusicBrainz temporarily unavailable; retry later" }
            if(wait<=0)break
            pause(wait)
        }
        coroutineContext.ensureActive()
        check(allowed()) { "Genre lookup is disabled or the connection is metered/unknown" }
        last=now()
    }
    @Synchronized fun coolDown(ms:Long) { coolingUntil=maxOf(coolingUntil,now()+ms.coerceIn(1000,86400000)) }
}
