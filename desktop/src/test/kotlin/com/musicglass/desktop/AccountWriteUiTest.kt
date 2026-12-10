package com.musicglass.desktop
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import androidx.compose.ui.semantics.*
import androidx.compose.ui.input.pointer.*
import com.musicglass.desktop.sync.PendingOneTapPair
import kotlinx.coroutines.delay
import org.junit.Test
import kotlin.test.*

internal val accountWriteUiToken=AccountToken(musicScopeFor("ui-fixture"),1,"fixture")
internal fun accountWriteUiFixture(phase:AccountWritePhase)=AccountWriteView(phase,accountWriteUiToken,
    playlists=listOf(ProviderHomeCard("Fixture destination","",null,browseId="VLfixture",kind=CatalogKind.Playlist)),
    sources=listOf(AccountCopySource("guest","00000000-0000-0000-0000-000000000001","Device mix",3)),
    copy=AccountCopyRequest("guest","00000000-0000-0000-0000-000000000001","Device mix",3),accountName="Fixture listener",
    message=when(phase){AccountWritePhase.ConfirmCopy->"Review the account and confirm this copy.";AccountWritePhase.Working->"2 of 3 songs confirmed in the account copy";AccountWritePhase.Result->"Playlist creation was not confirmed. Review your account library; another will not be created.";else->"Choose a playlist."})
class AccountWriteUiTest {
 private suspend fun frames(scene:ImageComposeScene){repeat(6){Snapshot.sendApplyNotifications();scene.render(System.nanoTime()).close();delay(10)}}
 private fun nodes(scene:ImageComposeScene):List<SemanticsNode>{
    fun walk(n:SemanticsNode):List<SemanticsNode> = listOf(n)+n.children.flatMap(::walk)
    return scene.semanticsOwners.flatMap{walk(it.rootSemanticsNode)}
 }
 private suspend fun click(scene:ImageComposeScene,label:String){val n=nodes(scene).firstOrNull{it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().contains(label)}?:nodes(scene).first{it.config.getOrNull(SemanticsProperties.Text).orEmpty().any{t->t.text==label}};scene.sendPointerEvent(PointerEventType.Press,n.boundsInRoot.center,buttons=PointerButtons(isPrimaryPressed=true));scene.sendPointerEvent(PointerEventType.Release,n.boundsInRoot.center,buttons=PointerButtons());delay(350);frames(scene)}
 @Test fun copyConfirmationNamesTheAccountAndSendsOnlyAnExplicitConfirmation()=withOffscreenUi{ui->
    val commands=mutableListOf<DesktopCommand>();val scene=ImageComposeScene(800,600,Density(1f),ui){RiffTheme(true){AccountWritePanel(accountWriteUiFixture(AccountWritePhase.ConfirmCopy),{commands+=it})}}
    try{frames(scene);assertTrue(scene.renderedText().contains("Account: Fixture listener"));assertTrue(commands.isEmpty());click(scene,"Confirm copy")
        assertEquals(AccountWriteAction.ConfirmCopy(accountWriteUiToken),assertIs<DesktopCommand.AccountWrite>(commands.single()).action)
    }finally{scene.close()};assertTrue(java.awt.Window.getWindows().isEmpty())
 }
 /** Owner, 10 December 2026: no glass on desktop, so no pop-up reads either screen's layer. */
 @Test fun sharedPopupsReadNoBackdrop() = withOffscreenUi { ui ->
    var snapshot by mutableStateOf(HostSnapshot(
        currentTrack = FixtureTracks.all.first(),
        accountWrite = accountWriteUiFixture(AccountWritePhase.Playlists),
    ))
    lateinit var workspace: RiffBackdrop
    lateinit var player: RiffBackdrop
    val scene = ImageComposeScene(1000, 800, Density(1f), ui) {
        RiffTheme(true) {
            workspace = rememberRiffBackdrop()
            player = rememberRiffBackdrop()
            CompositionLocalProvider(LocalRiffBackdrop provides workspace, LocalPageBackdrop provides workspace) {
                RiffPlayerHost(snapshot, remember { mutableStateOf(0L) }, {}, overlayBackdrop = player) {}
            }
        }
    }
    try {
        frames(scene)
        assertEquals(0, workspace.pageReaders)
        assertEquals(0, player.pageReaders)

        snapshot = snapshot.copy(playerOpen = true)
        frames(scene)
        assertEquals(0, workspace.pageReaders)
        assertEquals(0, player.pageReaders)

        val playerState = snapshot.copy(accountWrite = AccountWriteView())
        val popups = listOf(
            "M4A export" to playerState.copy(m4aExport = M4aView(phase = M4aPhase.Inspecting)),
            "Sing" to playerState.copy(sing = SingView(open = true)),
            "About this song" to playerState.copy(backgroundPanelOpen = true),
            "Pairing approval" to playerState.copy(wifiSync = playerState.wifiSync.copy(
                pendingOneTapPair = PendingOneTapPair("fixture", "phone", "Fixture phone", "0123", Long.MAX_VALUE),
            )),
        )
        for ((label, popup) in popups) {
            snapshot = popup
            frames(scene)
            assertEquals(0, workspace.pageReaders, label)
            assertEquals(0, player.pageReaders, label)

            snapshot = popup.copy(playerOpen = false)
            frames(scene)
            assertEquals(0, workspace.pageReaders, label)
            assertEquals(0, player.pageReaders, label)
        }
    } finally {
        scene.close()
    }
 }

 @Test fun playlistRowsKeepDuplicateStatusSeparateAndDispatchTheChosenPlaylist() = withOffscreenUi { ui ->
    val fixture = accountWriteUiFixture(AccountWritePhase.Playlists)
    val view = fixture.copy(
        playlists = fixture.playlists + fixture.playlists.single().copy(title = "Already in this mix", browseId = "VLfull"),
        tracks = listOf(FixtureTracks.all.first()),
        playlistMatches = mapOf("VLfull" to 1),
        message = null,
    )
    val commands = mutableListOf<DesktopCommand>()
    val scene = ImageComposeScene(800, 600, Density(1f), ui) {
        RiffTheme(true) { AccountWritePanel(view, commands::add) }
    }
    try {
        frames(scene)
        val rows = nodes(scene).filter { it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("account_playlist_VL") == true }
        assertEquals(2, rows.size)
        assertEquals(rows[0].boundsInRoot.width, rows[1].boundsInRoot.width)
        assertTrue(rows[1].config.contains(SemanticsProperties.Disabled))
        assertTrue(scene.renderedText().containsAll(listOf("Already in this mix", "Already added", "Cancel")))
        click(scene, "Fixture destination")
        assertEquals(AccountWriteAction.Add("VLfixture", accountWriteUiToken), assertIs<DesktopCommand.AccountWrite>(commands.single()).action)
    } finally {
        scene.close()
    }
 }

 @Test fun accountSelectionActionIsHiddenWithoutAConnectionAndVisibleWithOne()=withOffscreenUi{ui->
    var connected by mutableStateOf(false);var calls=0;val scene=ImageComposeScene(900,800,Density(1f),ui){RiffTheme(true){SelectionActionBar(2,onClear={},onNext={},onQueue={},onDownload={},onPlaylist={},onAccountPlaylist=if(connected)({calls++})else null)}}
    try{frames(scene);assertFalse(scene.renderedText().contains("Add to playlist (account)"));connected=true;frames(scene);click(scene,"Add to playlist (account)");assertEquals(1,calls)}finally{scene.close()};assertTrue(java.awt.Window.getWindows().isEmpty())
 }
 @Test fun shortcutCapturesTheDisplayedAccountAndReconnectsPrivateSourcesWhenExpired(){
    val song=FixtureTracks.all.first().copy(id="youtube:fx000000001",scope="guest")
    val state=HostSnapshot(currentTrack=song,accountState=AccountState.SignedIn(fakeMusicProfile),accountToken=accountWriteUiToken,accountLikes=mapOf("fx000000001" to true))
    val commands=mutableListOf<DesktopCommand>();assertTrue(ShortcutRegistry.execute("save",state,0,{commands+=it}))
    assertEquals(AccountWriteAction.Like(song,false,accountWriteUiToken),assertIs<DesktopCommand.AccountWrite>(commands.single()).action);commands.clear()
    ShortcutRegistry.execute("save",state.copy(currentTrack=song.copy(scope=accountWriteUiToken.scope),accountState=AccountState.Expired(fakeMusicProfile,SessionProblem.Refused)),0,{commands+=it})
    assertEquals(DesktopCommand.SetRoute(WorkspaceRoute.Account),commands.single())
 }
 @Test fun songMenusKeepLocalAndRemoteIntentsDistinctAndCaptureTheOwner(){
    val song=FixtureTracks.all.first().copy(id="youtube:fx000000001",scope="guest");val commands=mutableListOf<DesktopCommand>()
    val local=songActions(song,ActionContext({commands+=it})).first{it.id=="save"};local.run();assertIs<DesktopCommand.ToggleSavedTrack>(commands.removeAt(0))
    val remote=songActions(song,ActionContext({commands+=it},accountToken=accountWriteUiToken,accountConnected=true,accountLiked=true)).first{it.id=="save"}
    assertEquals("Unlike on YouTube Music",remote.label);remote.run();assertEquals(AccountWriteAction.Like(song,false,accountWriteUiToken),assertIs<DesktopCommand.AccountWrite>(commands.single()).action)
    assertTrue(songActions(song.copy(scope=musicScopeFor("other")),ActionContext({},accountToken=accountWriteUiToken,accountConnected=true)).none{it.id=="save"||it.id=="account-playlist"})
 }
}
