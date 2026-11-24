package com.musicglass.desktop
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import androidx.compose.ui.semantics.*
import androidx.compose.ui.input.pointer.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Test
import java.io.File
import kotlin.test.*

internal class FakeMusicBrowser(override val available:Boolean=true,private val pages:List<String> = listOf("https://music.youtube.com/")):MusicSignInBrowser {
    val candidates=Channel<MusicSession>(Channel.UNLIMITED)
    var failClear=false;var opens=0;var captures=0;var stops=0;var clears=0;var lastChanging:Boolean?=null
    override fun open(owner:Long,changingAccount:Boolean,event:(MusicBrowserEvent)->Unit):MusicBrowserAttempt {
        opens++;lastChanging=changingAccount;pages.forEach{event(MusicBrowserEvent.Loaded(it))}
        return object:MusicBrowserAttempt {
            override suspend fun nextCandidate()=candidates.receive()
            override fun capture(){captures++}
            override suspend fun stop(){stops++}
        }
    }
    override suspend fun clearData(){clears++;if(failClear)error("Fake cleanup failure")}
    override fun close(){}
}
class AccountScreenTest {
    @Test fun changingAccountNeverFinishesSilentlyOnACachedGoogleSession() {
        assertTrue(shouldFinishMusicSignIn("https://music.youtube.com/",changingAccount=false,choseOnGoogle=false))
        assertTrue(shouldFinishMusicSignIn("https://music.youtube.com/?authuser=1",changingAccount=true,choseOnGoogle=true))
        assertFalse(shouldFinishMusicSignIn("https://music.youtube.com/",changingAccount=true,choseOnGoogle=false))
        assertFalse(shouldFinishMusicSignIn("https://music.youtube.com/signin?action_handle_signin=true",changingAccount=false,choseOnGoogle=false))
        assertFalse(shouldFinishMusicSignIn("http://music.youtube.com/",changingAccount=false,choseOnGoogle=false))
        assertFalse(shouldFinishMusicSignIn("https://music.youtube.com.example/",changingAccount=false,choseOnGoogle=false))
        assertTrue(googleAccountsPage("https://accounts.google.com/AccountChooser"));assertTrue(googleAccountsPage("https://accounts.google.co.in/v3/signin"))
        assertFalse(googleAccountsPage("https://accounts.google.example/"));assertFalse(googleAccountsPage("https://myaccount.google.com/"))
    }
    @Test fun changingAccountWaitsForGooglesPageOrContinueToRiff():Unit=runBlocking {
        val a=AccountSessionCoordinator();val vault=FakeMusicVault()
        DesktopMusicSessions(File("unused"),a,vault,acceptingMusicProbe).accept(fakeMusicSession())
        val cached=FakeMusicBrowser();val runtime=DesktopAccountRuntime(File("unused"),a,this,cached,vault,acceptingMusicProbe)
        try{runtime.begin(0);withTimeout(5000){while(cached.opens==0||runtime.state.value.phase!=MusicSignInPhase.Open)delay(10)};delay(100)
            assertEquals(true,cached.lastChanging);assertEquals(0,cached.captures,"a cached session must not finish by itself")
            runtime.finish();assertEquals(1,cached.captures,"Continue to Riff still finishes");runtime.cancel();runtime.authenticationJob!!.join()
        }finally{runtime.close()}
        val chose=FakeMusicBrowser(pages=listOf("https://accounts.google.com/AccountChooser?service=youtube","https://music.youtube.com/"))
        val other=DesktopAccountRuntime(File("unused"),a,this,chose,vault,acceptingMusicProbe)
        try{other.begin(0);withTimeout(5000){while(chose.captures==0)delay(10)};other.cancel();other.authenticationJob!!.join()}finally{other.close()}
    }
    @Test fun fakeBrowserCommitsVerifiedAccountAndStopsWithoutExposingCredentials():Unit=runBlocking {
        val a=AccountSessionCoordinator();val b=FakeMusicBrowser();val runtime=DesktopAccountRuntime(File("unused"),a,this,b,FakeMusicVault(),acceptingMusicProbe)
        try{runtime.begin(0);withTimeout(5000){while(b.captures==0)delay(10)};b.candidates.send(fakeMusicSession());runtime.authenticationJob!!.join()
            assertEquals(MusicSignInPhase.Connected,runtime.state.value.phase);assertIs<AccountState.SignedIn>(a.state.value);assertEquals(1,b.stops)
            assertFalse(runtime.state.value.toString().contains("invented-token"));runtime.signOut(a.token.value).join();assertEquals(AccountState.SignedOut,a.state.value);assertEquals(1,b.clears)
        }finally{runtime.close()}
    }
    @Test fun cancellingBlockedVerificationKeepsPreviousAccountAndStopsBrowser():Unit=runBlocking {
        val entered=CompletableDeferred<Unit>();val release=CompletableDeferred<Unit>();val a=AccountSessionCoordinator();val vault=FakeMusicVault();val b=FakeMusicBrowser()
        val runtime=DesktopAccountRuntime(File("unused"),a,this,b,vault,MusicSessionProbe{entered.complete(Unit);withContext(NonCancellable){release.await()};MusicProbeResult.Accepted(fakeMusicProfile)})
        val seed=DesktopMusicSessions(File("unused"),a,vault,acceptingMusicProbe);seed.accept(fakeMusicSession());val before=a.token.value
        try{runtime.begin(0);b.candidates.send(fakeMusicSession("another-owner"));entered.await();runtime.cancel();release.complete(Unit);runtime.authenticationJob!!.join();assertEquals(before,a.token.value);assertEquals(1,b.stops)}finally{runtime.close()}
    }
    @Test fun failedVerificationAndUnavailableBrowserNeverPublishSuccess():Unit=runBlocking {
        val a=AccountSessionCoordinator();val vault=FakeMusicVault();val b=FakeMusicBrowser();val runtime=DesktopAccountRuntime(File("unused"),a,this,b,vault,MusicSessionProbe{MusicProbeResult.Refused})
        try{runtime.begin(0);b.candidates.send(fakeMusicSession());withTimeout(5000){while(runtime.state.value.phase!=MusicSignInPhase.Failed)delay(10)};assertEquals(AccountState.SignedOut,a.state.value);runtime.cancel();runtime.authenticationJob!!.join()}finally{runtime.close()}
        val unavailable=FakeMusicBrowser(false);val other=DesktopAccountRuntime(File("unused"),a,this,unavailable,vault,acceptingMusicProbe)
        try{other.begin(0);other.authenticationJob!!.join();assertEquals(0,unavailable.opens);assertEquals(MusicSignInPhase.Failed,other.state.value.phase)}finally{other.close()}
    }
    @Test fun failedLogoutMarkerPreservesSessionAndLocalData():Unit=runBlocking {
        val a=AccountSessionCoordinator();val vault=FakeMusicVault();val b=FakeMusicBrowser();val runtime=DesktopAccountRuntime(File("unused"),a,this,b,vault,acceptingMusicProbe)
        try{runtime.sessions.accept(fakeMusicSession());val before=a.token.value;val lease=runtime.sessions.lease()!!;vault.failPointer=true
            runtime.signOut(before).join();assertEquals(before,a.token.value);assertTrue(runtime.sessions.accepts(lease));assertEquals(0,b.clears);assertEquals(MusicSignInPhase.Failed,runtime.state.value.phase)
        }finally{runtime.close()}
    }
    @Test fun cleanupFailureIsVisibleAndCanBeRetriedAfterTheSessionIsRetired():Unit=runBlocking {
        val a=AccountSessionCoordinator();val b=FakeMusicBrowser();val runtime=DesktopAccountRuntime(File("unused"),a,this,b,FakeMusicVault(),acceptingMusicProbe)
        try{runtime.sessions.accept(fakeMusicSession());b.failClear=true;runtime.signOut(a.token.value).join()
            assertEquals(AccountState.SignedOut,a.state.value);assertTrue(runtime.state.value.cleanupRequired)
            runtime.begin(0);assertEquals(0,b.opens)
            b.failClear=false;runtime.signOut(a.token.value).join();assertFalse(runtime.state.value.cleanupRequired);assertEquals(2,b.clears)
        }finally{runtime.close()}
    }
    @Test fun emptyVaultDoesNotPublishATransientRestoringState():Unit=runBlocking {
        val a=AccountSessionCoordinator();val vault=object:MusicSessionVault {
            override fun load(scope:String,kind:String):ByteArray?{assertEquals(AccountState.SignedOut,a.state.value);return null}
            override fun store(scope:String,kind:String,bytes:ByteArray)=error("Unexpected store")
            override fun delete(scope:String,kind:String)=error("Unexpected delete")
        }
        DesktopMusicSessions(File("unused"),a,vault,acceptingMusicProbe).restore();assertEquals(AccountState.SignedOut,a.state.value)
    }
    @Test fun strictNavigationAndSelectedAccountMatchAndroidRules(){
        listOf("https://accounts.google.com/ServiceLogin","https://accounts.google.co.in/","https://music.youtube.com/","https://x.gstatic.com/").forEach{assertTrue(allowedMusicSignInUrl(it),it)}
        listOf("http://accounts.google.com/","https://google.com.evil.test/","https://evil-google.com/","https://a@google.com/","https://google.com:444/","file:///C:/secret").forEach{assertFalse(allowedMusicSignInUrl(it),it)}
        assertEquals("2",selectedMusicAccount("https://music.youtube.com/?authuser=2"));assertNull(selectedMusicAccount("https://evil.test/?authuser=2"));assertNull(selectedMusicAccount("https://music.youtube.com/?authuser=1&authuser=2"))
        val payload="""{"source":"https://music.youtube.com/","cookie":"SAPISID=fake-cookie","config":{"v":"fake-visitor","d":"stable||page","a":"2"}}"""
        assertEquals("stable",browserMusicCandidate(payload,"2")!!.syncId);assertNull(browserMusicCandidate(payload,"1"));assertNull(browserMusicCandidate(payload.replace("music.youtube.com","evil.test"),null))
    }
    @Test fun ownedProfileDeletionPreservesOtherFiles():Unit=runBlocking {
        val root=kotlin.io.path.createTempDirectory("riff-browser-clear-").toFile()
        try{File(root,"webview2-profile/sub").mkdirs();File(root,"webview2-profile/sub/cookie").writeText("fake");File(root,"history").writeText("keep")
            clearOwnedMusicBrowserData(root);assertFalse(File(root,"webview2-profile").exists());assertEquals("keep",File(root,"history").readText())
        }finally{root.deleteRecursively()}
    }
    @Test fun progressFailureAndSessionBannerOfferRecoveryWithoutBrowserConstruction()=withOffscreenUi{ui->
        val commands=mutableListOf<DesktopCommand>();var state by mutableStateOf(MusicSignInView(MusicSignInPhase.Checking,true))
        var banner by mutableStateOf(false)
        val scene=ImageComposeScene(800,700,Density(1f),ui){RiffTheme(true){if(banner)SessionExpiredBanner(SessionProblem.Refused,{commands+=it})else SignInStage(state,{commands+=it})}}
        var tick=0L
        suspend fun frames(){repeat(6){Snapshot.sendApplyNotifications();scene.render(tick++*16000000).close();delay(10)}}
        fun nodes():List<SemanticsNode>{
            fun walk(n:SemanticsNode):List<SemanticsNode> = listOf(n)+n.children.flatMap(::walk)
            return scene.semanticsOwners.flatMap{walk(it.rootSemanticsNode)}
        }
        suspend fun click(label:String){val n=nodes().first{label in it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()};scene.sendPointerEvent(PointerEventType.Press,n.boundsInRoot.center,buttons=PointerButtons(isPrimaryPressed=true));scene.sendPointerEvent(PointerEventType.Release,n.boundsInRoot.center,buttons=PointerButtons());frames()}
        try{frames();assertTrue(scene.renderedText().any{it.contains("Checking your")});click("Cancel sign-in");assertEquals(DesktopCommand.CancelMusicSignIn,commands.single());commands.clear()
            state=MusicSignInView(MusicSignInPhase.Failed,true,message="Could not finish");frames();assertTrue(scene.renderedText().contains("Could not finish"));click("Try sign-in again");assertIs<DesktopCommand.BeginMusicSignIn>(commands.single());commands.clear()
            banner=true;frames();assertTrue(scene.renderedText().any{it.contains("refused this session")});click("Review account");assertEquals(DesktopCommand.SetRoute(WorkspaceRoute.Account),commands.single());commands.clear();click("Dismiss");assertEquals(DesktopCommand.DismissSessionBanner,commands.single())
        }finally{scene.close()}
    }
    @Test fun fourAccountStatesConfirmationAndSidebarUseCommands()=withOffscreenUi{ui->
        val account=MutableStateFlow<AccountState>(AccountState.SignedOut);val commands=mutableListOf<DesktopCommand>();val token=AccountToken("guest",0,"fake")
        val scene=ImageComposeScene(1000,1000,Density(1f),ui){val value by account.collectAsState();RiffTheme(true){AccountStage(value,MusicSignInView(available=true),token,{commands+=it})}}
        var tick=0L
        suspend fun frames(){repeat(6){Snapshot.sendApplyNotifications();scene.render(tick++*16000000).close();delay(10)}}
        fun nodes():List<SemanticsNode>{fun walk(n:SemanticsNode):List<SemanticsNode> = listOf(n)+n.children.flatMap(::walk)
            return scene.semanticsOwners.flatMap{walk(it.rootSemanticsNode)}}
        suspend fun click(label:String){val n=nodes().first{label in it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()};scene.sendPointerEvent(PointerEventType.Press,n.boundsInRoot.center,buttons=PointerButtons(isPrimaryPressed=true));scene.sendPointerEvent(PointerEventType.Release,n.boundsInRoot.center,buttons=PointerButtons());frames()}
        try{frames();assertTrue(scene.renderedText().contains("Signed out"));click("Sign in with Google");assertIs<DesktopCommand.BeginMusicSignIn>(commands.single());commands.clear()
            account.value=AccountState.Restoring;frames();assertTrue(scene.renderedText().contains("Checking the saved session…"))
            account.value=AccountState.SignedIn(fakeMusicProfile);frames();assertTrue(scene.renderedText().contains(fakeMusicProfile.name));click("Sign out");assertTrue(commands.isEmpty());assertTrue(scene.renderedText().any{it.contains("history stay")});click("Keep signed in");assertTrue(commands.isEmpty())
            click("Sign out");click("Confirm sign out");assertEquals(DesktopCommand.ConfirmSignOut(token),commands.single());commands.clear()
            account.value=AccountState.Expired(fakeMusicProfile,SessionProblem.Unverified);frames();assertTrue(scene.renderedText().any{it.contains("could not be verified")});click("Reconnect");assertIs<DesktopCommand.BeginMusicSignIn>(commands.single())
        }finally{scene.close()}
        // The account picture lives in the top bar (owner, 19 November 2026); it opens Settings, whose account row opens Account.
        var opened=0;val bar=ImageComposeScene(1000,60,Density(1f),ui){RiffTheme(true){TitleBar(TitleBarState(false,false),{},account=AccountState.SignedIn(fakeMusicProfile),onAccount={opened++})}}
        try{repeat(6){bar.render(tick++*16000000).close()};fun all(n:SemanticsNode):List<SemanticsNode> = listOf(n)+n.children.flatMap(::all)
            val n=bar.semanticsOwners.flatMap{all(it.rootSemanticsNode)}.first{"Account and settings" in it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()}
            bar.sendPointerEvent(PointerEventType.Press,n.boundsInRoot.center,buttons=PointerButtons(isPrimaryPressed=true));bar.sendPointerEvent(PointerEventType.Release,n.boundsInRoot.center,buttons=PointerButtons())
            repeat(3){bar.render(tick++*16000000).close()}
            assertEquals(1,opened,"the top bar's account picture opens the account path")
        }finally{bar.close()};assertTrue(java.awt.Window.getWindows().isEmpty())
    }

    @Test fun savedAccountsCardShowsCurrentAndDispatchesSwitchAndRemove() = withOffscreenUi { ui ->
        val scopeA = musicScopeFor("saved-a")
        val scopeB = musicScopeFor("saved-b")
        val token = AccountToken(scopeA, 2, "nonce-a")
        val saved = listOf(
            SavedDesktopAccount(scopeA, "Personal", "@personal", null, System.currentTimeMillis()),
            SavedDesktopAccount(scopeB, "Work", "@work", null, System.currentTimeMillis() - 86_400_000L),
        )
        val commands = mutableListOf<DesktopCommand>()
        val scene = ImageComposeScene(1000, 1000, Density(1f), ui) {
            RiffTheme(true) {
                AccountStage(
                    account = AccountState.SignedIn(AccountProfile("Personal", "@personal", null)),
                    signIn = MusicSignInView(available = true),
                    token = token,
                    dispatch = { commands += it },
                    savedAccounts = saved,
                )
            }
        }
        var tick = 0L
        suspend fun frames() { repeat(6) { Snapshot.sendApplyNotifications(); scene.render(tick++ * 16_000_000).close(); delay(10) } }
        fun nodes(): List<SemanticsNode> {
            fun walk(n: SemanticsNode): List<SemanticsNode> = listOf(n) + n.children.flatMap(::walk)
            return scene.semanticsOwners.flatMap { walk(it.rootSemanticsNode) }
        }
        suspend fun click(label: String) {
            val n = nodes().first { label in it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }
            scene.sendPointerEvent(PointerEventType.Press, n.boundsInRoot.center, buttons = PointerButtons(isPrimaryPressed = true))
            scene.sendPointerEvent(PointerEventType.Release, n.boundsInRoot.center, buttons = PointerButtons())
            frames()
        }
        try {
            frames()
            val text = scene.renderedText()
            assertTrue("Saved accounts" in text, "expected Saved accounts card: $text")
            assertTrue(text.any { it.contains("Current") }, "expected Current badge: $text")
            assertTrue("Work" in text, "expected Work saved account: $text")
            click("Switch")
            assertEquals(DesktopCommand.SwitchSavedAccount(scopeB, token, 0L), commands.single())
            commands.clear()
            click("Remove")
            assertEquals(DesktopCommand.RemoveSavedAccount(scopeB), commands.single())
        } finally {
            scene.close()
        }
    }
}
