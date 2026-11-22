package com.musicglass.desktop

import com.musicglass.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.*
import java.io.File
import java.util.concurrent.atomic.AtomicLong

/** Private credential value; never put this class in HostSnapshot, diagnostics, receipts or a command line. */
internal class MusicSession(cookie:String,val visitor:String?,val syncId:String,val accountIndex:String,val revision:Long=0) {
    @Volatile var cookie: String = cookie
        private set

    init {
        require(cookie.toByteArray().size in 1..32768&&!cookie.any{it=='\r'||it=='\n'||it=='\u0000'})
        require(cookie.split(';').any{it.trim().substringBefore('=') in setOf("SAPISID","__Secure-3PAPISID","__Secure-1PAPISID")&&it.substringAfter('=',"").isNotBlank()})
        require(visitor==null||visitor.length<=8192&&!visitor.any{it<' '})
        require(syncId.length in 1..512&&syncId!="null"&&!syncId.contains("||")&&!syncId.any{it<' '})
        require(accountIndex.matches(Regex("[0-9]{1,2}"))&&accountIndex.toInt() in 0..31&&revision>=0)
    }
    fun rotated(rotation: MusicCookieRotation): MusicSession? {
        val previous = cookie
        val next = rotation.applyTo(previous)
        if (next == previous) return null
        return runCatching { MusicSession(next, visitor, syncId, accountIndex, revision) }.getOrNull()
    }

    fun replaceCookie(updated: MusicSession) {
        cookie = updated.cookie
    }

    override fun toString()="MusicSession([redacted])"
    internal fun bytes():ByteArray=buildJsonObject{put("version",1);put("cookie",cookie);visitor?.let{put("visitor",it)};put("sync",syncId);put("index",accountIndex);put("revision",revision)}.toString().toByteArray().also{require(it.size<=60000)}
}
internal fun musicSessionFromBytes(bytes:ByteArray):MusicSession {
    require(bytes.size<=60000);val o=Json.parseToJsonElement(bytes.toString(Charsets.UTF_8)).jsonObject
    require(o.getValue("version").jsonPrimitive.int==1)
    return MusicSession(o.getValue("cookie").jsonPrimitive.content,o["visitor"]?.jsonPrimitive?.contentOrNull,o.getValue("sync").jsonPrimitive.content,o.getValue("index").jsonPrimitive.content,o.getValue("revision").jsonPrimitive.long)
}
internal fun musicScopeFor(stableId:String):String {
    require(stableId.length in 1..512&&stableId!="null"&&!stableId.any{it<' '}&&!stableId.contains("||"))
    // Keep Music data-sync identities distinct from the retired OAuth channel-ID namespace.
    return "account_"+SqliteLibraryRepository.digest("riff-music-account-scope:v2:$stableId")
}
internal interface MusicSessionVault {
    fun store(scope:String,kind:String,bytes:ByteArray)
    fun load(scope:String,kind:String):ByteArray?
    fun delete(scope:String,kind:String)
}
internal class DpapiMusicSessionVault(directory:File):MusicSessionVault {
    private val vault by lazy{DpapiCredentialVault(directory)}
    override fun store(scope:String,kind:String,bytes:ByteArray)=vault.store(scope,kind,bytes)
    override fun load(scope:String,kind:String)=vault.load(scope,kind)
    override fun delete(scope:String,kind:String)=vault.delete(scope,kind)
}
internal sealed interface MusicProbeResult {
    data class Accepted(val profile:AccountProfile):MusicProbeResult
    data object Refused:MusicProbeResult
    data object Unverified:MusicProbeResult
}
internal fun interface MusicSessionProbe {
    suspend fun verify(session: MusicSession): MusicProbeResult
    suspend fun verify(session: MusicSession, rotated: (MusicCookieRotation) -> Unit): MusicProbeResult = verify(session)
}
internal class MusicSessionLease(val token:AccountToken,val session:MusicSession) {override fun toString()="MusicSessionLease([redacted])"}
/** Owns sealed cookies and active pointer, not the future WebView surface. All production acquisition is explicit. */
internal class DesktopMusicSessions(directory:File,private val accounts:AccountSessionCoordinator,
    private val vault:MusicSessionVault=DpapiMusicSessionVault(File(directory,"music-credentials")),
    private val probe:MusicSessionProbe=DesktopMusicSessionProbe(),private val clearBrowser:suspend()->Unit={},
    private val healthClock: () -> Long = { System.nanoTime() / 1_000_000 },
    private val healthWait: suspend (Long) -> Unit = { delay(it) }) :AutoCloseable {
    @Volatile internal var quiesce:suspend()->Unit={}
    @Volatile private var retiring=false
    private val gate=Mutex();private val operation=AtomicLong()
    @Volatile private var credential:MusicSession?=null
    @Volatile private var activeScope:String?=null
    private var profile:AccountProfile?=null
    private var lastCheck: Long? = null
    private val healthProbeGate = Mutex()

    private suspend fun verify(session: MusicSession, rotated: (MusicCookieRotation) -> Unit = {}): MusicProbeResult =
        try { probe.verify(session, rotated) }
        catch (cancel: CancellationException) { throw cancel }
        catch (failure: Exception) {
            if (musicAuthenticationRefusal(failure)) MusicProbeResult.Refused else MusicProbeResult.Unverified
        }
    fun lease(expected:AccountToken=accounts.token.value):MusicSessionLease? {
        if(retiring)return null
        val secret=credential?:return null
        return if(accounts.isCurrent(expected)&&expected.scope==activeScope&&accounts.state.value is AccountState.SignedIn)MusicSessionLease(expected,secret)else null
    }
    fun accepts(lease:MusicSessionLease)=!retiring&&accounts.isCurrent(lease.token)&&credential===lease.session&&lease.token.scope==activeScope&&accounts.state.value is AccountState.SignedIn
    fun cancelAttempt(){operation.incrementAndGet()}
    suspend fun accept(candidate:MusicSession,expected:AccountToken=accounts.token.value):Boolean {
        val ticket=operation.incrementAndGet()
        var checkedCandidate = candidate
        val result = verify(candidate) { rotation ->
            checkedCandidate = checkedCandidate.rotated(rotation) ?: checkedCandidate
        }
        if(result !is MusicProbeResult.Accepted)return false
        return gate.withLock {
            if(ticket!=operation.get()||!accounts.isCurrent(expected))return@withLock false
            retiring=true;try{quiesce()}finally{retiring=false}
            currentCoroutineContext().ensureActive()
            if(ticket!=operation.get()||!accounts.isCurrent(expected))return@withLock false
            val owner=musicScopeFor(candidate.syncId);val old=activeScope
            accounts.commitMusic(expected,owner,result.profile) {
                val bytes=checkedCandidate.bytes()
                try{vault.store(owner,"cookies",bytes)}finally{bytes.fill(0)}
                val pointer=buildJsonObject{put("scope",owner);put("profile",result.profile.toSessionJson())}.toString().toByteArray()
                try{vault.store(Scopes.GUEST,"music_active",pointer)}catch(e:Exception){if(owner!=old)vault.delete(owner,"cookies");throw e}finally{pointer.fill(0)}
                credential=checkedCandidate;activeScope=owner;profile=result.profile;lastCheck=healthClock()
            }.also{ok->if(ok&&old!=null&&old!=owner)runCatching{vault.delete(old,"cookies")}}
        }
    }
    suspend fun restore() {
        val ticket=operation.incrementAndGet();val expected=accounts.token.value
        var owner:String?=null;var display:AccountProfile?=null
        try {
            val pointer=vault.load(Scopes.GUEST,"music_active")
            if(pointer==null){accounts.finishWithoutSession(expected);return}
            accounts.restoring(expected)
            try{require(pointer.size<=8192);val index=Json.parseToJsonElement(pointer.toString(Charsets.UTF_8)).jsonObject
                owner=index.getValue("scope").jsonPrimitive.content.also{Scopes.validate(it);require(it.startsWith("account_"))}
                if(index["signedOut"]?.jsonPrimitive?.booleanOrNull==true){
                    gate.withLock{if(ticket==operation.get()&&accounts.isCurrent(expected)){
                        credential=null;activeScope=owner;accounts.finishWithoutSession(expected)
                        runCatching{clearBrowser();vault.delete(owner,"cookies");vault.delete(Scopes.GUEST,"music_active");activeScope=null}
                    }}
                    return
                }
                display=profileFromSessionJson(index.getValue("profile").jsonObject)
            }finally{pointer.fill(0)}
            val bytes=checkNotNull(vault.load(owner,"cookies"))
            val stored=try{musicSessionFromBytes(bytes)}finally{bytes.fill(0)}
            check(musicScopeFor(stored.syncId)==owner)
            var restoredSession = stored
            val result = verify(stored) { rotation ->
                restoredSession = restoredSession.rotated(rotation) ?: restoredSession
            }
            gate.withLock {
                if(ticket!=operation.get()||!accounts.isCurrent(expected))return@withLock
                if (result == MusicProbeResult.Refused) {
                    credential = null
                    activeScope = owner
                    profile = display
                    accounts.expireMusic(expected, owner, display, SessionProblem.Refused)
                } else {
                    val restoredProfile = (result as? MusicProbeResult.Accepted)?.profile ?: checkNotNull(display)
                    accounts.commitMusic(expected, owner, restoredProfile) {
                        if (restoredSession !== stored) sealRotation(owner, stored, restoredSession)
                        credential = stored
                        activeScope = owner
                        profile = restoredProfile
                        lastCheck = healthClock()
                    }
                }
            }
        }catch(c:CancellationException){throw c}catch(_:Exception){gate.withLock{if(ticket==operation.get()&&accounts.isCurrent(expected)){credential=null;activeScope=owner;profile=display;accounts.expireMusic(expected,owner,display,SessionProblem.Corrupt)}}}
    }
    suspend fun recheck(expected: AccountToken, forced: Boolean = false): MusicProbeResult? {
        if (lease(expected) == null) return null
        if (forced) healthWait(30_000)
        return healthProbeGate.withLock {
            val capture = gate.withLock capture@{
                val lease = lease(expected) ?: return@capture null
                val now = healthClock()
                if (!forced && lastCheck?.let { now - it < 6 * 60 * 60_000L } == true) return@capture null
                lastCheck = now
                lease to operation.get()
            } ?: return@withLock null
            val (lease, ticket) = capture
            val rotated = mutableMapOf<String, String>()
            val result = verify(lease.session) { rotated.putAll(it.values) }
            gate.withLock result@{
                if (!accepts(lease) || operation.get() != ticket) return@result null
                if (result == MusicProbeResult.Refused) expireLocked(expected, ticket)
                else if (rotated.isNotEmpty()) persistRotationLocked(lease, MusicCookieRotation(rotated))
                result
            }
        }
    }

    suspend fun persistRotatedCookies(
        lease: MusicSessionLease,
        rotation: MusicCookieRotation,
        stillCurrent: () -> Boolean = { true }
    ): Boolean = gate.withLock {
        if (!accepts(lease) || !stillCurrent()) return@withLock false
        persistRotationLocked(lease, rotation)
    }

    private fun persistRotationLocked(lease: MusicSessionLease, rotation: MusicCookieRotation): Boolean {
        val updated = lease.session.rotated(rotation) ?: return false
        return sealRotation(lease.token.scope, lease.session, updated)
    }

    private fun sealRotation(scope: String, old: MusicSession, updated: MusicSession): Boolean {
        val bytes = updated.bytes()
        return try {
            vault.store(scope, "cookies", bytes)
            old.replaceCookie(updated)
            true
        } catch (_: Exception) {
            false
        } finally {
            bytes.fill(0)
        }
    }

    private suspend fun expireLocked(expected: AccountToken, ticket: Long) {
        retiring = true
        try {
            quiesce()
            currentCoroutineContext().ensureActive()
            if (!accounts.isCurrent(expected) || operation.get() != ticket) return
            credential = null
            operation.incrementAndGet()
            accounts.expireMusic(expected, activeScope, profile, SessionProblem.Refused)
        } finally {
            retiring = false
        }
    }
    suspend fun signOut() {
        operation.incrementAndGet()
        gate.withLock {
            retiring=true
            try {
            quiesce()
            val owner=activeScope?:accounts.token.value.scope.takeIf{it.startsWith("account_")}
            if(owner!=null){
                val intent=buildJsonObject{put("scope",owner);put("signedOut",true)}.toString().toByteArray()
                try{vault.store(Scopes.GUEST,"music_active",intent)}finally{intent.fill(0)}
            }
            credential=null
            accounts.signOut()
            // An interrupted/failed cleanup leaves the sealed logout intent, never a reusable active pointer.
            clearBrowser()
            owner?.let{vault.delete(it,"cookies")}
            vault.delete(Scopes.GUEST,"music_active");activeScope=null;profile=null
            }finally{retiring=false}
        }
    }
    override fun close(){operation.incrementAndGet();credential=null}
}
