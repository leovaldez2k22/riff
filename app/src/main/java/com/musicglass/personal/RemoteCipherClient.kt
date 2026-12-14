package com.musicglass.personal

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.DeadObjectException
import android.os.IBinder
import android.os.Parcel
import android.os.RemoteException
import android.os.SystemClock
import com.metrolist.innertubex.models.response.PlayerResponse.StreamingData.Format
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Main-process side of [SolverService]. Binds on first use, retries a call once if the solver died
 * during it, stops restarting it after repeated crashes ([SolverHealth]), and unbinds after
 * [idleMs] without requests so its memory is released.
 */
internal const val SOLVER_IDLE_MS = 2 * 60_000L

internal class RemoteCipherClient(context: Context, private val onEvent: (String) -> Unit,
                                  private val idleMs: Long = SOLVER_IDLE_MS) : CipherBackend {
    private val app = context.applicationContext
    private val health = SolverHealth(SystemClock::elapsedRealtime)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val connectLock = Mutex()
    @Volatile private var binder: IBinder? = null
    private var connection: ServiceConnection? = null
    private var idleJob: Job? = null
    /** Guarded by connectLock; idle release must not race an in-flight Binder transaction. */
    private var activeCalls = 0
    private var idleGeneration = 0L
    private var bindGeneration = 0L

    override suspend fun initialize() { call(SolverProtocol.INITIALIZE) {} }

    override suspend fun preloadPlayerCode(playerUrl: String) { call(SolverProtocol.PRELOAD) { it.writeString(playerUrl) } }

    override suspend fun prewarmEjs() { call(SolverProtocol.PREWARM) {} }

    override suspend fun processFormats(playerUrl: String, formats: List<Format>): List<Format> {
        if (formats.isEmpty()) return formats
        solveCount++
        val encoded = SolverProtocol.encodeFormats(formats)
        val result = call(SolverProtocol.PROCESS_FORMATS) { it.writeString(playerUrl); it.writeString(encoded) }
        return SolverProtocol.decodeFormats(checkNotNull(result) { "Solver returned no formats" })
    }

    override suspend fun processNParameter(playerUrl: String, url: String): String? {
        solveCount++
        return call(SolverProtocol.PROCESS_N) { it.writeString(playerUrl); it.writeString(url) }
    }

    /** How many requests have ended as [SolverUnavailableException]; the resolver reads it around a lookup (Q18-022). */
    @Volatile internal var unavailableCount = 0L
        private set
    /** How many lookups actually required a cipher solve in :solver (Phase 4: gates eager foreground solver prewarm). */
    @Volatile internal var solveCount = 0L
        private set

    private suspend fun call(code: Int, write: (Parcel) -> Unit): String? =
        try { callOnce(code, write) } catch (e: SolverUnavailableException) { unavailableCount++; throw e }

    private suspend fun callOnce(code: Int, write: (Parcel) -> Unit): String? = withContext(Dispatchers.IO) {
        connectLock.withLock { activeCalls++; idleGeneration++; idleJob?.cancel(); idleJob = null }
        try {
        var lost: DeadObjectException? = null
        repeat(2) { attempt ->
            val target = StartupDiagnostics.await(StartupDiagnostics.Stage.SolverBind, StartupDiagnostics.Kind.Solver) { connect() }
            try {
                return@withContext StartupDiagnostics.measure(StartupDiagnostics.Stage.SolverRpc, StartupDiagnostics.Kind.Solver) { transact(target, code, write) }
            } catch (died: DeadObjectException) {
                // Retry once on a fresh process; the death itself is counted in connect()/onSolverDeath().
                onEvent("solver_call_lost code=${code - SolverProtocol.INITIALIZE} attempt=$attempt")
                lost = died
                awaitProcessGone(target)
            } catch (failed: RemoteException) {
                throw SolverUnavailableException("Solver request failed (${failed.javaClass.simpleName})", failed)
            }
        }
        throw SolverUnavailableException("Solver process died during the request", lost)
        } finally {
            withContext(kotlinx.coroutines.NonCancellable) {
                connectLock.withLock { activeCalls--; if (activeCalls == 0) scheduleIdleUnbind() }
            }
        }
    }

    /**
     * A crashing solver is held by the crash reporter (debuggerd) for a few hundred ms while it writes
     * the tombstone, and Android keeps handing out its binder until the process really exits. Wait
     * for that before reconnecting, or the retry lands on the same dying process (seen on device).
     */
    private suspend fun awaitProcessGone(target: IBinder) {
        withTimeoutOrNull(5_000) { while (target.isBinderAlive) delay(50) }
        delay(250) // let the system process the death and schedule a fresh solver
    }

    private fun transact(target: IBinder, code: Int, write: (Parcel) -> Unit): String? {
        val data = Parcel.obtain(); val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken(SolverProtocol.DESCRIPTOR)
            write(data)
            if (!target.transact(code, data, reply, 0)) throw SolverUnavailableException("Solver rejected the request")
            val status = reply.readInt()
            val payload = reply.readString()
            if (status != SolverProtocol.STATUS_OK) throw SolverUnavailableException("Solver failed ($payload)")
            return payload
        } finally {
            data.recycle(); reply.recycle()
        }
    }

    private suspend fun connect(): IBinder = connectLock.withLock {
        val current = binder
        if (current != null) {
            if (current.isBinderAlive) return current
            // Died before its death notification arrived: count it here instead.
            if (clearIfCurrent(current)) recordDeath()
        }
        unbindLocked()
        if (!health.available()) throw SolverUnavailableException("Solver paused after repeated crashes")
        val ready = CompletableDeferred<IBinder>()
        val conn = object : ServiceConnection {
            // The platform declares the binder without saying it is never null, so one that is absent is a
            // failed start like any other and not a crash on the main thread.
            override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                if (service == null) { ready.completeExceptionally(SolverUnavailableException("Solver refused to bind")); return }
                val linked = runCatching { service.linkToDeath({ onSolverDeath(service) }, 0) }.isSuccess
                if (linked) ready.complete(service) else ready.completeExceptionally(SolverUnavailableException("Solver died while starting"))
            }
            override fun onServiceDisconnected(name: ComponentName?) = Unit // the death recipient handles it
            override fun onBindingDied(name: ComponentName?) { ready.completeExceptionally(SolverUnavailableException("Solver binding died")) }
            override fun onNullBinding(name: ComponentName?) { ready.completeExceptionally(SolverUnavailableException("Solver refused to bind")) }
        }
        // A unique identity per binding: Android caches the binder per (filter-equal) Intent and, while a
        // crashed solver's restart is pending, hands that dead binder to new bindings (seen on device).
        val intent = Intent(app, SolverService::class.java).setIdentifier("solver-${++bindGeneration}")
        val bound = runCatching { app.bindService(intent, conn, Context.BIND_AUTO_CREATE) }.getOrDefault(false)
        if (!bound) { runCatching { app.unbindService(conn) }; throw SolverUnavailableException("Solver could not be started") }
        connection = conn
        try {
            withTimeout(15_000) { ready.await() }.also { synchronized(this) { binder = it }; onEvent("solver_connected") }
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            unbindLocked()
            throw SolverUnavailableException("Solver did not start in time", e)
        } catch (e: kotlinx.coroutines.CancellationException) {
            unbindLocked()
            throw e
        } catch (e: Exception) {
            unbindLocked()
            throw if (e is IOException) e else SolverUnavailableException("Solver did not start in time", e)
        }
    }

    /** Runs on a binder thread. Only the current solver's death counts: an idle unbind is not a crash. */
    private fun onSolverDeath(dead: IBinder) {
        if (!clearIfCurrent(dead)) return
        recordDeath()
        scope.launch { connectLock.withLock { if (binder == null) unbindLocked() } }
    }

    /** Exactly one of connect() and onSolverDeath() wins for a given dead binder, so each crash counts once. */
    private fun clearIfCurrent(dead: IBinder): Boolean = synchronized(this) {
        if (binder === dead) { binder = null; true } else false
    }

    private fun recordDeath() { health.recordDeath(); onEvent("solver_died") }

    private fun scheduleIdleUnbind() {
        idleJob?.cancel()
        val generation = ++idleGeneration
        idleJob = scope.launch {
            delay(idleMs)
            StartupDiagnostics.point(StartupDiagnostics.Stage.SolverIdle, StartupDiagnostics.Kind.Solver)
            connectLock.withLock {
                if (activeCalls == 0 && generation == idleGeneration) {
                    synchronized(this@RemoteCipherClient) { binder = null }
                    unbindLocked(); onEvent("solver_idle_release")
                }
            }
        }
    }

    private fun unbindLocked() {
        connection?.let { runCatching { app.unbindService(it) } }
        connection = null
    }
}
