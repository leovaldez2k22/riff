package com.musicglass.desktop
import com.musicglass.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.io.File
import java.util.concurrent.atomic.AtomicLong

internal enum class MusicSignInPhase { Idle,Opening,Open,Checking,Failed,Connected }
internal data class MusicSignInView(val phase:MusicSignInPhase=MusicSignInPhase.Idle,val available:Boolean=false,val host:String="",val message:String?=null,val signingOut:Boolean=false,val cleanupRequired:Boolean=false)
internal class DesktopAccountRuntime(directory:File,private val accounts:AccountSessionCoordinator,private val scope:CoroutineScope,
    private val browser:MusicSignInBrowser=NativeMusicSignInBrowser(directory),vault:MusicSessionVault=DpapiMusicSessionVault(File(directory,"music-credentials")),probe:MusicSessionProbe=DesktopMusicSessionProbe(),
    healthWait: suspend (Long) -> Unit = { delay(it) }) :AutoCloseable {
    val sessions=DesktopMusicSessions(directory,accounts,vault,probe,{browser.clearData()},healthWait=healthWait)
    private val healthRequests = mutableMapOf<Pair<AccountToken, Boolean>, Deferred<MusicProbeResult?>>()

    fun checkSession(token: AccountToken, forced: Boolean = false): Deferred<MusicProbeResult?> =
        synchronized(healthRequests) {
            val key = token to forced
            healthRequests[key]?.takeUnless { it.isCompleted } ?: scope.async(Dispatchers.IO, start = CoroutineStart.LAZY) {
                sessions.recheck(token, forced)
            }.also { check ->
                healthRequests[key] = check
                check.invokeOnCompletion {
                    synchronized(healthRequests) { if (healthRequests[key] === check) healthRequests.remove(key) }
                }
                check.start()
            }
        }
    // Lag audit (11 December 2026): finding the WebView2 runtime loads a native library and reads the registry, which held
    // up the host's construction at launch. The view starts hopeful and is corrected as soon as the check is done; sign-in
    // itself still checks again before it opens anything.
    private val mutable=MutableStateFlow(MusicSignInView(available=true));val state:StateFlow<MusicSignInView> = mutable
    init {
        scope.launch(Dispatchers.IO) {
            val found = runCatching { browser.available }.getOrDefault(false)
            if (!found) mutable.update { if (it.phase == MusicSignInPhase.Idle) it.copy(available = false) else it }
        }
    }
    val savedAccounts: StateFlow<List<SavedDesktopAccount>> get() = sessions.savedAccounts
    private val generation=AtomicLong();private var active:MusicBrowserAttempt?=null
    var authenticationJob:Job?=null;private set
    private var signingOut:Job?=null
    fun begin(owner:Long) {
        if(signingOut?.isActive==true||mutable.value.cleanupRequired)return
        val ticket=generation.incrementAndGet();sessions.cancelAttempt();val previous=authenticationJob;previous?.cancel()
        authenticationJob=scope.launch(Dispatchers.IO){
            previous?.join();val expected=accounts.token.value;val attemptJob=currentCoroutineContext().job;var terminal=false;var deadline:Job?=null
            fun current()=generation.get()==ticket
            if(!browser.available){if(current())mutable.value=MusicSignInView(MusicSignInPhase.Failed,false,message="The WebView2 sign-in integration or Runtime is unavailable. Local music remains available.");return@launch}
            mutable.value=MusicSignInView(MusicSignInPhase.Opening,true)
            var attempt:MusicBrowserAttempt?=null;var captureAfterOpen=false;val changing=accounts.state.value is AccountState.SignedIn;var choseOnGoogle=false
            try {
                attempt=browser.open(owner,changing){event->if(current())when(event){
                    is MusicBrowserEvent.Navigation->{deadline?.cancel();mutable.value=mutable.value.copy(phase=MusicSignInPhase.Opening,host=runCatching{java.net.URI(event.url).host}.getOrNull().orEmpty(),message=null)
                        deadline=scope.launch{delay(45000);if(current()&&mutable.value.phase==MusicSignInPhase.Opening)mutable.value=mutable.value.copy(phase=MusicSignInPhase.Failed,message="Google’s page did not load. Try again or cancel.")}}
                    is MusicBrowserEvent.Loaded->{deadline?.cancel();mutable.value=mutable.value.copy(phase=MusicSignInPhase.Open,host=runCatching{java.net.URI(event.url).host}.getOrNull().orEmpty());if(googleAccountsPage(event.url))choseOnGoogle=true;if(shouldFinishMusicSignIn(event.url,changing,choseOnGoogle)){captureAfterOpen=true;active?.capture()}}
                    is MusicBrowserEvent.Failed->mutable.value=mutable.value.copy(phase=MusicSignInPhase.Failed,message=event.reason)
                    MusicBrowserEvent.Closed->{if(!terminal){sessions.cancelAttempt();attemptJob.cancel()}}
                }}
                active=attempt;if(captureAfterOpen)attempt.capture()
                while(current()){
                    val candidate=attempt.nextCandidate();if(!current())break
                    mutable.value=mutable.value.copy(phase=MusicSignInPhase.Checking,message=null)
                    if(sessions.accept(candidate,expected)){terminal=true;mutable.value=MusicSignInView(MusicSignInPhase.Connected,true,message="YouTube Music account connected");break}
                    mutable.value=mutable.value.copy(phase=MusicSignInPhase.Failed,message="The account could not be verified. Your previous account was kept. Try again or cancel.")
                }
            }catch(c:CancellationException){if(current()&&mutable.value.phase!=MusicSignInPhase.Failed)mutable.value=MusicSignInView(available=browser.available,message="Sign-in stopped");throw c}
            catch(_:Exception){if(current())mutable.value=MusicSignInView(MusicSignInPhase.Failed,browser.available,message="The sign-in could not be completed. Try again or cancel.")}
            finally{deadline?.cancel();withContext(NonCancellable){
                val stopped=runCatching{attempt?.stop()}
                if(!terminal){val cleared=runCatching{browser.clearData()};if(stopped.isFailure||cleared.isFailure)mutable.value=MusicSignInView(MusicSignInPhase.Failed,browser.available,message="Sign-in stopped, but browser cleanup did not finish. Use sign-out cleanup before trying again.",cleanupRequired=true)}
            };if(active===attempt)active=null}
        }
    }
    fun finish(){active?.capture()}
    fun cancel(){generation.incrementAndGet();sessions.cancelAttempt();authenticationJob?.cancel();if(!mutable.value.cleanupRequired)mutable.value=MusicSignInView(available=browser.available,message="Sign-in stopped")}
    fun switchAccount(targetScope: String, expected: AccountToken, owner: Long = 0L): Job {
        if (signingOut?.isActive == true || mutable.value.cleanupRequired) return CompletableDeferred(Unit)
        val ticket = generation.incrementAndGet()
        sessions.cancelAttempt()
        val previous = authenticationJob
        previous?.cancel()
        return scope.launch(Dispatchers.IO) {
            previous?.join()
            fun current() = generation.get() == ticket
            if (!current()) return@launch
            mutable.value = MusicSignInView(MusicSignInPhase.Checking, browser.available, message = "Switching account…")
            when (sessions.switchTo(targetScope, expected)) {
                SwitchAccountResult.Switched -> if (current()) {
                    mutable.value = MusicSignInView(MusicSignInPhase.Connected, browser.available, message = "Switched YouTube Music account")
                }
                SwitchAccountResult.AlreadyCurrent -> if (current()) {
                    mutable.value = MusicSignInView(available = browser.available)
                }
                SwitchAccountResult.Stale -> if (current()) {
                    mutable.value = MusicSignInView(available = browser.available, message = "The account changed. Review it before switching.")
                }
                SwitchAccountResult.NeedsSignIn -> if (current()) {
                    mutable.value = MusicSignInView(MusicSignInPhase.Failed, browser.available, message = "That saved session expired. Sign in to reconnect it.")
                    if (owner != 0L && browser.available) begin(owner)
                }
            }
        }.also { authenticationJob = it }
    }
    fun removeSavedAccount(targetScope: String): Job = scope.launch(Dispatchers.IO) {
        if (signingOut?.isActive == true) return@launch
        sessions.removeSavedAccount(targetScope)
    }
    fun signOut(expected:AccountToken):Job {
        signingOut?.takeIf{it.isActive}?.let{return it}
        generation.incrementAndGet();sessions.cancelAttempt();val previous=authenticationJob;previous?.cancel()
        return scope.launch(Dispatchers.IO){
            mutable.value=MusicSignInView(available=browser.available,signingOut=true)
            previous?.join()
            if(!accounts.isCurrent(expected)){mutable.value=MusicSignInView(available=browser.available,message="The account changed. Review it before signing out.");return@launch}
            try{sessions.signOut();mutable.value=MusicSignInView(available=browser.available,message="Signed out on this PC. Your local library and history were kept.")}
            catch(c:CancellationException){throw c}catch(_:Exception){mutable.value=MusicSignInView(MusicSignInPhase.Failed,browser.available,message="Sign-out cleanup could not finish. Try again; local files and history were kept.",cleanupRequired=true)}
        }.also{signingOut=it}
    }
    override fun close(){generation.incrementAndGet();authenticationJob?.cancel();signingOut?.cancel();sessions.close();browser.close()}
}
