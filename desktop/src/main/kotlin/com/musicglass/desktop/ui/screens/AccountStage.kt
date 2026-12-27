package com.musicglass.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import com.sun.jna.Native
import com.sun.jna.Pointer

internal fun accountSummary(account:AccountState):String=when(account){
    AccountState.SignedOut->"Signed out"
    AccountState.Restoring->"Restoring session…"
    is AccountState.SignedIn->account.profile.name.ifBlank{"Connected"}
    is AccountState.Expired->"Reconnect needed"
}
internal fun sessionProblemText(reason:SessionProblem)=when(reason){
    SessionProblem.Refused->"YouTube Music ended your sign-in. Songs still play; reconnect for your playlists and likes."
    SessionProblem.Unverified->"Your session could not be verified. Check your connection or reconnect."
    SessionProblem.Corrupt->"Your saved session could not be read. Reconnect to use your account."
}
@Composable internal fun AccountSignInAction(label:String,dispatch:HostCommandSink,emphasis:ButtonEmphasis=ButtonEmphasis.Secondary){
    val owner=LocalDesktopWindow.current
    RiffButton(label,{dispatch(DesktopCommand.BeginMusicSignIn(owner?.let{runCatching{Pointer.nativeValue(Native.getWindowPointer(it))}.getOrDefault(0L)}?:0L))},emphasis=emphasis)
}
@Composable internal fun AccountStage(account:AccountState,signIn:MusicSignInView,token:AccountToken,dispatch:HostCommandSink,modifier:Modifier=Modifier,savedAccounts:List<SavedDesktopAccount> = emptyList()){
    var confirm by remember(token){mutableStateOf(false)}
    val ownerWindow = LocalDesktopWindow.current
    val ownerHandle = ownerWindow?.let { runCatching { Pointer.nativeValue(Native.getWindowPointer(it)) }.getOrDefault(0L) } ?: 0L
    val nowMs = remember(savedAccounts) { System.currentTimeMillis() }
    val busy = signIn.signingOut || signIn.phase == MusicSignInPhase.Checking
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopStart) {
    RiffLazyColumn(Modifier.widthIn(max = RiffAccount.maxWidth).fillMaxHeight().padding(RiffSpace.screenEdge),verticalArrangement=Arrangement.spacedBy(RiffSignIn.cardGap)){
        item{RiffText("Account",style=RiffPage.title)}
        if(!signIn.available)item{Row(Modifier.fillMaxWidth().testTag("webview_notice"),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
            RiffIcon(RiffIcons.Info,tint=RiffColors.muted)
            RiffText("Sign-in needs Microsoft WebView2",color=RiffColors.muted,modifier=Modifier.weight(1f,fill=false),maxLines=1)
            RiffLink("How to fix",{runCatching{java.awt.Desktop.getDesktop().browse(java.net.URI(WEBVIEW2_HELP))}})
        }}
        item{Column(Modifier.fillMaxWidth().riffGlass(RiffGlassRole.Card, androidx.compose.foundation.shape.RoundedCornerShape(RiffRadius.card)).padding(RiffSignIn.cardPad),verticalArrangement=Arrangement.spacedBy(RiffSignIn.cardGap)){
            if(account is AccountState.SignedIn) Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,
                horizontalArrangement=Arrangement.spacedBy(RiffSignIn.cardGap)) {
                AccountPortrait(account,Modifier.size(RiffRevamp.accountPortrait))
                Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(RiffSpace.tight)) {
                    RiffText(accountSummary(account),style=RiffPage.title,modifier=Modifier.testTag("account_state"),maxLines=1)
                    account.profile.handle?.let{RiffText(it,color=RiffColors.muted)}
                    RiffText("YouTube Music connected",color=RiffColors.muted)
                }
            }else RiffText(accountSummary(account),style=RiffText.subtitle,color=RiffColors.muted,modifier=Modifier.testTag("account_state"))
            when(account){
                AccountState.SignedOut->{RiffText("Connect YouTube Music",style=RiffText.sectionHeading);if(signIn.available&&!signIn.signingOut&&!signIn.cleanupRequired)AccountSignInAction("Sign in with Google",dispatch)}
                AccountState.Restoring->RiffText("Checking the saved session…")
                is AccountState.SignedIn->Row(horizontalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
                    if(signIn.available&&!signIn.signingOut&&!signIn.cleanupRequired)AccountSignInAction("Change account",dispatch)
                    if(!signIn.signingOut)RiffButton("Sign out",{confirm=true},emphasis=ButtonEmphasis.Secondary,icon=RiffIcons.Close)
                }
                is AccountState.Expired->{account.profile?.let{RiffText(it.name)};RiffText(sessionProblemText(account.reason),maxLines=5);if(signIn.available&&!signIn.signingOut&&!signIn.cleanupRequired)AccountSignInAction("Reconnect",dispatch,ButtonEmphasis.Primary);if(!signIn.signingOut)RiffButton("Sign out",{confirm=true})}
            }
            if(signIn.cleanupRequired&&!signIn.signingOut)RiffButton("Retry sign-out cleanup",{confirm=true})
            if(signIn.signingOut)RiffText("Signing out…")
            // Under the profile "YouTube Music connected" already stands; the sign-in's own word for it is not said again.
            signIn.message?.takeUnless{account is AccountState.SignedIn&&signIn.phase==MusicSignInPhase.Connected}?.let{RiffText(it,maxLines=5)}
            if(confirm&&!signIn.signingOut){
                RiffGlassDialog("Sign out on this PC?",
                    "The YouTube Music session and sign-in browser data will be removed. Your local library, files and listening history stay on this PC.",
                    "Confirm sign out", dismiss="Keep signed in",
                    onConfirm={confirm=false;dispatch(DesktopCommand.ConfirmSignOut(token))},
                    onDismiss={confirm=false})
            }
        }}
        if (savedAccounts.isNotEmpty()) {
            item {
                Column(
                    Modifier.fillMaxWidth()
                        .riffGlass(RiffGlassRole.Card, androidx.compose.foundation.shape.RoundedCornerShape(RiffRadius.card))
                        .padding(RiffSignIn.cardPad)
                        .testTag("saved_accounts_card"),
                    verticalArrangement = Arrangement.spacedBy(RiffSignIn.cardGap),
                ) {
                    RiffText("Saved accounts", style = RiffText.sectionHeading)
                    savedAccounts.forEach { saved ->
                        // Its sign-in may have ended; there is still nothing to switch to.
                        val isCurrent = saved.scope == token.scope && account !is AccountState.SignedOut
                        Row(
                            Modifier.fillMaxWidth().testTag("saved_account_${saved.scope}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(RiffSpace.item),
                        ) {
                            SavedAccountAvatar(saved, Modifier.size(RiffDesktop.iconTarget))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(RiffSpace.tight)) {
                                RiffText(saved.name.ifBlank { "YouTube Music" }, style = RiffText.body, maxLines = 1)
                                val meta = listOfNotNull(
                                    saved.handle,
                                    if (isCurrent) (if (account is AccountState.Expired) "Reconnect needed" else "Current") else desktopAccountLastUsedLabel(nowMs, saved.lastUsedMs),
                                ).joinToString(" · ")
                                RiffText(meta, style = RiffText.subtitle, color = if (isCurrent) LocalAccent.current else RiffColors.muted, maxLines = 1)
                            }
                            if (!isCurrent) {
                                RiffButton(
                                    "Switch",
                                    { dispatch(DesktopCommand.SwitchSavedAccount(saved.scope, token, ownerHandle)) },
                                    emphasis = ButtonEmphasis.Secondary,
                                    enabled = !busy && !signIn.cleanupRequired,
                                )
                                RiffButton(
                                    "Remove",
                                    { dispatch(DesktopCommand.RemoveSavedAccount(saved.scope)) },
                                    emphasis = ButtonEmphasis.Quiet,
                                    enabled = !busy,
                                )
                            }
                        }
                    }
                    if (signIn.available && !busy && !signIn.cleanupRequired) {
                        AccountSignInAction("Add another account", dispatch)
                    }
                }
            }
        }
    }
    }
}

@Composable private fun SavedAccountAvatar(saved: SavedDesktopAccount, modifier: Modifier = Modifier) {
    val repository = LocalArtworkRepository.current
    val initialKey = remember(saved.avatarUrl, repository) { saved.avatarUrl?.let { repository?.cachedKeyInMemory(it) } }
    val key by androidx.compose.runtime.produceState(initialKey, saved.avatarUrl, repository) {
        if (value == null) {
            val url = saved.avatarUrl ?: return@produceState
            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { repository?.cachedKeyForUrl(url) }
        }
    }
    Box(
        modifier.clip(CircleShape).background(RiffColors.brandRose)
            .then(if (key != null) Modifier.trackArtwork(EmptyDesktopTrack.copy(artworkKey = key)) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        if (key == null) {
            if (saved.name.isNotBlank()) RiffText(saved.name.take(1).uppercase(), style = RiffText.body)
            else RiffIcon(RiffIcons.Account)
        }
    }
}
/** Microsoft's WebView2 page, opened in the browser only when the person presses "How to fix". */
internal const val WEBVIEW2_HELP="https://developer.microsoft.com/microsoft-edge/webview2/"

@Composable internal fun SessionExpiredBanner(reason:SessionProblem,dispatch:HostCommandSink){
    // One line: what happened on the left, what to do about it on the right.
    Row(Modifier.fillMaxWidth().riffGlass(RiffGlassRole.Card, androidx.compose.foundation.shape.RoundedCornerShape(RiffRadius.card))
        .padding(horizontal=RiffSignIn.cardPad,vertical=RiffSpace.item),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(RiffSpace.item)){
        RiffText(sessionProblemText(reason),modifier=Modifier.weight(1f),maxLines=3)
        RiffButton("Dismiss",{dispatch(DesktopCommand.DismissSessionBanner)},emphasis=ButtonEmphasis.Quiet)
        RiffButton("Review account",{dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Account))},emphasis=ButtonEmphasis.Secondary)
        AccountSignInAction("Reconnect",dispatch,ButtonEmphasis.Primary)
    }
}

/** Uses only an already-cached account portrait; otherwise the person's initial remains visible. */
@Composable internal fun AccountPortrait(account:AccountState,modifier:Modifier=Modifier) {
    val profile=when(account){is AccountState.SignedIn->account.profile;is AccountState.Expired->account.profile;else->null}
    val repository=LocalArtworkRepository.current
    val initialKey=remember(profile?.avatarUrl,repository){profile?.avatarUrl?.let{repository?.cachedKeyInMemory(it)}}
    val key by androidx.compose.runtime.produceState(initialKey,profile?.avatarUrl,repository) {
        if (value == null) {
            val url = profile?.avatarUrl ?: return@produceState
            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { repository?.cachedKeyForUrl(url) }
        }
    }
    Box(modifier.clip(CircleShape).background(RiffColors.brandRose)
        .then(if(key!=null)Modifier.trackArtwork(EmptyDesktopTrack.copy(artworkKey=key))else Modifier),contentAlignment=Alignment.Center) {
        if(key==null)if(profile?.name?.isNotBlank()==true)RiffText(profile.name.take(1).uppercase(),style=RiffText.sectionHeading)
        else RiffIcon(RiffIcons.Account)
    }
}
