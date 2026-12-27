package com.musicglass.desktop

import com.musicglass.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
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
    private val healthWait: suspend (Long) -> Unit = { delay(it) },
    private val wallClock: () -> Long = System::currentTimeMillis) :AutoCloseable {
    /** Before an account goes: whether the owner stays, as when YouTube ends the sign-in. */
    @Volatile internal var quiesce:suspend(ownerStays:Boolean)->Unit={}
    /** The same person is signing in again: the new session takes the old one's place in one step, with no signed-out moment between. */
    @Volatile internal var renewing=false
        private set
    @Volatile internal var onVerifiedAccount: (stableId: String, localScope: String) -> Unit = { _, _ -> }
    @Volatile private var retiring=false
    private val gate=Mutex();private val operation=AtomicLong()
    @Volatile private var credential:MusicSession?=null
    @Volatile private var activeScope:String?=null
    private var profile:AccountProfile?=null
    private var lastCheck: Long? = null
    private val healthProbeGate = Mutex()
    private val mutableSavedAccounts = MutableStateFlow<List<SavedDesktopAccount>>(emptyList())
    val savedAccounts: StateFlow<List<SavedDesktopAccount>> = mutableSavedAccounts

    private fun loadSavedAccountsLocked(): List<SavedDesktopAccount> {
        val bytes = runCatching { vault.load(Scopes.GUEST, "saved_accounts") }.getOrNull() ?: return emptyList()
        return try { DesktopSavedAccountsCodec.decode(bytes) } finally { bytes.fill(0) }
    }

    private fun saveSavedAccountsLocked(list: List<SavedDesktopAccount>) {
        val merged = DesktopSavedAccountsCodec.merge(list).take(DESKTOP_SAVED_ACCOUNTS_LIMIT)
        if (merged.isEmpty()) {
            runCatching { vault.delete(Scopes.GUEST, "saved_accounts") }
        } else {
            val bytes = DesktopSavedAccountsCodec.encode(merged)
            try { vault.store(Scopes.GUEST, "saved_accounts", bytes) } finally { bytes.fill(0) }
        }
        mutableSavedAccounts.value = merged
    }

    private fun recordSavedAccountLocked(scope: String, accountProfile: AccountProfile, accountIndex: String? = null) {
        val existing = if (mutableSavedAccounts.value.isNotEmpty()) mutableSavedAccounts.value else loadSavedAccountsLocked()
        val updated = DesktopSavedAccountsCodec.recordUsed(existing, scope, accountProfile, wallClock(), accountIndex)
        runCatching { saveSavedAccountsLocked(updated) }.onFailure { mutableSavedAccounts.value = updated }
    }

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
            // The same person signing in again keeps their queue, and what is playing goes on.
            val owner=musicScopeFor(candidate.syncId);val old=activeScope
            retiring=true;renewing=owner==old;try{quiesce(owner==old)}finally{retiring=false;renewing=false}
            currentCoroutineContext().ensureActive()
            if(ticket!=operation.get()||!accounts.isCurrent(expected))return@withLock false
            accounts.commitMusic(expected,owner,result.profile) {
                val bytes=checkedCandidate.bytes()
                try{vault.store(owner,"cookies",bytes)}finally{bytes.fill(0)}
                val pointer=buildJsonObject{put("scope",owner);put("profile",result.profile.toSessionJson())}.toString().toByteArray()
                try{vault.store(Scopes.GUEST,"music_active",pointer)}catch(e:Exception){if(owner!=old)vault.delete(owner,"cookies");throw e}finally{pointer.fill(0)}
                credential=checkedCandidate;activeScope=owner;profile=result.profile;lastCheck=healthClock()
                recordSavedAccountLocked(owner, result.profile, checkedCandidate.accountIndex)
                runCatching { onVerifiedAccount(checkedCandidate.syncId, owner) }
            }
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
                        val remaining = loadSavedAccountsLocked()
                        runCatching{
                            clearBrowser()
                            remaining.forEach { runCatching { vault.delete(it.scope, "cookies") } }
                            vault.delete(owner,"cookies")
                            vault.delete(Scopes.GUEST, "saved_accounts")
                            vault.delete(Scopes.GUEST,"music_active")
                            activeScope=null
                            mutableSavedAccounts.value = emptyList()
                        }
                    }}
                    return
                }
                display=profileFromSessionJson(index.getValue("profile").jsonObject)
            }finally{pointer.fill(0)}
            val bytes=checkNotNull(vault.load(owner,"cookies"))
            val stored=try{musicSessionFromBytes(bytes)}finally{bytes.fill(0)}
            check(musicScopeFor(stored.syncId)==owner)
            /*
             * Lag audit (11 December 2026): the saved account is signed in at once from its saved profile, and the network
             * check (up to 25 s on a slow connection) runs after, instead of everything signed-in waiting for it. A
             * refused check expires the session exactly as before; a newer profile from the check is taken in.
             */
            val savedProfile=display
            if(savedProfile!=null){
                var committed:AccountToken?=null
                gate.withLock {
                    if(ticket!=operation.get()||!accounts.isCurrent(expected))return@withLock
                    val loadedList=loadSavedAccountsLocked()
                    if(accounts.commitMusic(expected,owner,savedProfile){credential=stored;activeScope=owner;profile=savedProfile;mutableSavedAccounts.value=loadedList})
                        committed=accounts.token.value
                }
                val signedIn=committed?:return
                var rotatedSession=stored
                val checked=verify(stored){rotation->rotatedSession=rotatedSession.rotated(rotation)?:rotatedSession}
                gate.withLock {
                    if(ticket!=operation.get()||!accounts.isCurrent(signedIn)||credential!==stored)return@withLock
                    if(checked==MusicProbeResult.Refused){
                        // A song may be playing by now.
                        expireLocked(signedIn,ticket)
                        return@withLock
                    }
                    if(rotatedSession!==stored)sealRotation(owner,stored,rotatedSession)
                    val verifiedProfile=(checked as? MusicProbeResult.Accepted)?.profile?:savedProfile
                    lastCheck=healthClock()
                    if(verifiedProfile!=savedProfile)accounts.commitMusic(signedIn,owner,verifiedProfile){profile=verifiedProfile}
                    recordSavedAccountLocked(owner,verifiedProfile,stored.accountIndex)
                    runCatching{onVerifiedAccount(stored.syncId,owner)}
                }
                return
            }
            var restoredSession = stored
            val result = verify(stored) { rotation ->
                restoredSession = restoredSession.rotated(rotation) ?: restoredSession
            }
            gate.withLock {
                if(ticket!=operation.get()||!accounts.isCurrent(expected))return@withLock
                val loadedList = loadSavedAccountsLocked()
                if (result == MusicProbeResult.Refused) {
                    credential = null
                    activeScope = owner
                    profile = display
                    mutableSavedAccounts.value = if (loadedList.any { it.scope == owner } || display == null) loadedList
                        else DesktopSavedAccountsCodec.recordUsed(loadedList, owner, display, wallClock(), stored.accountIndex)
                    accounts.expireMusic(expected, owner, display, SessionProblem.Refused)
                } else {
                    val restoredProfile = (result as? MusicProbeResult.Accepted)?.profile ?: checkNotNull(display)
                    accounts.commitMusic(expected, owner, restoredProfile) {
                        if (restoredSession !== stored) sealRotation(owner, stored, restoredSession)
                        credential = stored
                        activeScope = owner
                        profile = restoredProfile
                        lastCheck = healthClock()
                        mutableSavedAccounts.value = loadedList
                        recordSavedAccountLocked(owner, restoredProfile, stored.accountIndex)
                        runCatching { onVerifiedAccount(stored.syncId, owner) }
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
            quiesce(true)
            currentCoroutineContext().ensureActive()
            if (!accounts.isCurrent(expected) || operation.get() != ticket) return
            credential = null
            operation.incrementAndGet()
            accounts.expireMusic(expected, activeScope, profile, SessionProblem.Refused)
        } finally {
            retiring = false
        }
    }
    /**
     * 6d (Q18-087 / Q18-110): switches directly to a previously saved account using its DPAPI-sealed session.
     * Verifies scope identity before committing; never alters the current account if verification is refused or corrupt.
     */
    suspend fun switchTo(targetScope: String, expected: AccountToken = accounts.token.value): SwitchAccountResult {
        if (!targetScope.startsWith("account_") || runCatching { Scopes.validate(targetScope); true }.getOrDefault(false).not()) {
            return SwitchAccountResult.NeedsSignIn
        }
        if (accounts.isCurrent(expected) && expected.scope == targetScope && accounts.state.value is AccountState.SignedIn) {
            return SwitchAccountResult.AlreadyCurrent
        }
        val ticket = operation.incrementAndGet()
        val savedList = gate.withLock {
            if (mutableSavedAccounts.value.isNotEmpty()) mutableSavedAccounts.value else loadSavedAccountsLocked()
        }
        val savedMeta = savedList.firstOrNull { it.scope == targetScope }
        val stored = try {
            val bytes = vault.load(targetScope, "cookies") ?: return SwitchAccountResult.NeedsSignIn
            try { musicSessionFromBytes(bytes) } finally { bytes.fill(0) }
        } catch (_: Exception) {
            runCatching { vault.delete(targetScope, "cookies") }
            return SwitchAccountResult.NeedsSignIn
        }
        // Strict scope verification (Q18-087 / Q18-110): never commit a session whose syncId hashes to another scope.
        if (musicScopeFor(stored.syncId) != targetScope) {
            runCatching { vault.delete(targetScope, "cookies") }
            return SwitchAccountResult.NeedsSignIn
        }
        var checkedSession = stored
        val result = verify(stored) { rotation ->
            checkedSession = checkedSession.rotated(rotation) ?: checkedSession
        }
        if (result == MusicProbeResult.Refused) {
            runCatching { vault.delete(targetScope, "cookies") }
            return SwitchAccountResult.NeedsSignIn
        }
        val targetProfile = when (result) {
            is MusicProbeResult.Accepted -> result.profile
            MusicProbeResult.Unverified -> savedMeta?.toProfile() ?: return SwitchAccountResult.NeedsSignIn
            MusicProbeResult.Refused -> return SwitchAccountResult.NeedsSignIn
        }
        return gate.withLock {
            if (ticket != operation.get() || !accounts.isCurrent(expected)) return@withLock SwitchAccountResult.Stale
            retiring = true
            try { quiesce(false) } finally { retiring = false }
            currentCoroutineContext().ensureActive()
            if (ticket != operation.get() || !accounts.isCurrent(expected)) return@withLock SwitchAccountResult.Stale
            val committed = accounts.commitMusic(expected, targetScope, targetProfile) {
                if (checkedSession !== stored) sealRotation(targetScope, stored, checkedSession)
                val pointer = buildJsonObject {
                    put("scope", targetScope)
                    put("profile", targetProfile.toSessionJson())
                }.toString().toByteArray()
                try { vault.store(Scopes.GUEST, "music_active", pointer) } finally { pointer.fill(0) }
                credential = stored
                activeScope = targetScope
                profile = targetProfile
                lastCheck = healthClock()
                recordSavedAccountLocked(targetScope, targetProfile, stored.accountIndex)
                runCatching { onVerifiedAccount(stored.syncId, targetScope) }
            }
            if (committed) SwitchAccountResult.Switched else SwitchAccountResult.Stale
        }
    }

    /** Removes a non-active saved account and its DPAPI-sealed cookies without touching the active session or Google. */
    suspend fun removeSavedAccount(targetScope: String): Boolean = gate.withLock {
        if (targetScope == activeScope) return@withLock false
        val existing = if (mutableSavedAccounts.value.isNotEmpty()) mutableSavedAccounts.value else loadSavedAccountsLocked()
        if (existing.none { it.scope == targetScope }) return@withLock false
        runCatching { vault.delete(targetScope, "cookies") }
        val updated = DesktopSavedAccountsCodec.remove(existing, targetScope)
        saveSavedAccountsLocked(updated)
        true
    }

    suspend fun signOut() {
        operation.incrementAndGet()
        gate.withLock {
            retiring=true
            try {
            quiesce(false)
            val owner=activeScope?:accounts.token.value.scope.takeIf{it.startsWith("account_")}
            val savedScopes = (if (mutableSavedAccounts.value.isNotEmpty()) mutableSavedAccounts.value else loadSavedAccountsLocked())
                .map { it.scope }.toSet()
            if(owner!=null){
                val intent=buildJsonObject{put("scope",owner);put("signedOut",true)}.toString().toByteArray()
                try{vault.store(Scopes.GUEST,"music_active",intent)}finally{intent.fill(0)}
            }
            credential=null
            accounts.signOut()
            // An interrupted/failed cleanup leaves the sealed logout intent, never a reusable active pointer.
            clearBrowser()
            val allScopes = (savedScopes + listOfNotNull(owner))
            for (scope in allScopes) {
                vault.delete(scope, "cookies")
            }
            vault.delete(Scopes.GUEST, "saved_accounts")
            vault.delete(Scopes.GUEST,"music_active");activeScope=null;profile=null
            mutableSavedAccounts.value = emptyList()
            }finally{retiring=false}
        }
    }
    override fun close(){operation.incrementAndGet();credential=null}
}
