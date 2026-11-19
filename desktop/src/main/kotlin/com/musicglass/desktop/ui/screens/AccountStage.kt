package com.musicglass.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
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
    SessionProblem.Refused->"YouTube Music refused this session. Reconnect to use your account."
    SessionProblem.Unverified->"Your session could not be verified. Check your connection or reconnect."
    SessionProblem.Corrupt->"Your saved session could not be read. Reconnect to use your account."
}
@Composable internal fun AccountSignInAction(label:String,dispatch:HostCommandSink){
    val owner=LocalDesktopWindow.current
    RiffButton(label,{dispatch(DesktopCommand.BeginMusicSignIn(owner?.let{runCatching{Pointer.nativeValue(Native.getWindowPointer(it))}.getOrDefault(0L)}?:0L))})
}
@Composable internal fun AccountStage(account:AccountState,signIn:MusicSignInView,token:AccountToken,dispatch:HostCommandSink,modifier:Modifier=Modifier){
    var confirm by remember(token){mutableStateOf(false)}
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    RiffLazyColumn(Modifier.widthIn(max = RiffAccount.maxWidth).fillMaxHeight().padding(RiffSignIn.cardPad),verticalArrangement=Arrangement.spacedBy(RiffSignIn.cardGap)){
        item{RiffButton("Back",{dispatch(DesktopCommand.NavigateBack)})}
        item{RiffText("Account",style=RiffPage.title)}
        item{Column(Modifier.fillMaxWidth().riseIn(1).riffGlass(RiffGlassRole.Card, androidx.compose.foundation.shape.RoundedCornerShape(RiffRadius.card)).padding(RiffSignIn.cardPad),verticalArrangement=Arrangement.spacedBy(RiffSignIn.cardGap)){
            if(account is AccountState.SignedIn) Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,
                horizontalArrangement=Arrangement.spacedBy(RiffSignIn.cardGap)) {
                AccountPortrait(account,Modifier.size(RiffSignIn.avatar))
                Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(RiffSpace.tight)) {
                    RiffText(accountSummary(account),style=RiffText.sectionHeading,modifier=Modifier.testTag("account_state"))
                    account.profile.handle?.let{RiffText(it,color=RiffColors.muted)}
                    RiffText("YouTube Music account connected",style=RiffText.subtitle)
                }
                if(!signIn.signingOut)RiffButton("Sign out",{confirm=true},emphasis=ButtonEmphasis.Quiet)
            }else RiffText(accountSummary(account),style=RiffText.subtitle,color=RiffColors.muted,modifier=Modifier.testTag("account_state"))
            when(account){
                AccountState.SignedOut->{RiffText("Connect YouTube Music",style=RiffText.sectionHeading);RiffText("Sign-in happens on Google's own page in a separate window. Your local music remains available without signing in.",maxLines=5);if(signIn.available&&!signIn.signingOut&&!signIn.cleanupRequired)AccountSignInAction("Sign in with Google",dispatch)}
                AccountState.Restoring->RiffText("Checking the saved session…")
                is AccountState.SignedIn->{if(signIn.available&&!signIn.signingOut&&!signIn.cleanupRequired)AccountSignInAction("Change account",dispatch)}
                is AccountState.Expired->{account.profile?.let{RiffText(it.name)};RiffText(sessionProblemText(account.reason),maxLines=5);if(signIn.available&&!signIn.signingOut&&!signIn.cleanupRequired)AccountSignInAction("Reconnect",dispatch);if(!signIn.signingOut)RiffButton("Sign out",{confirm=true})}
            }
            if(!signIn.available)RiffText("WebView2 sign-in is unavailable. The installed WebView2 Runtime and Riff’s sign-in integration are required.",color=RiffColors.muted,maxLines=5)
            if(signIn.cleanupRequired&&!signIn.signingOut)RiffButton("Retry sign-out cleanup",{confirm=true})
            if(signIn.signingOut)RiffText("Signing out…")
            signIn.message?.let{RiffText(it,maxLines=5)}
            if(confirm&&!signIn.signingOut){
                RiffGlassDialog("Sign out on this PC?",
                    "The YouTube Music session and sign-in browser data will be removed. Your local library, files and listening history stay on this PC.",
                    "Confirm sign out", dismiss="Keep signed in",
                    onConfirm={confirm=false;dispatch(DesktopCommand.ConfirmSignOut(token))},
                    onDismiss={confirm=false})
            }
        }}
    }
    }
}
@Composable internal fun SessionExpiredBanner(reason:SessionProblem,dispatch:HostCommandSink){
    Column(Modifier.fillMaxWidth().riffGlass(RiffGlassRole.Card, androidx.compose.foundation.shape.RoundedCornerShape(RiffRadius.card)).padding(RiffSignIn.cardPad)){
        RiffText(sessionProblemText(reason),maxLines=4)
        Row(horizontalArrangement=Arrangement.spacedBy(RiffSignIn.cardGap)){
            RiffButton("Review account",{dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Account))})
            RiffButton("Dismiss",{dispatch(DesktopCommand.DismissSessionBanner)})
        }
    }
}

/** Uses only an already-cached account portrait; otherwise the person's initial remains visible. */
@Composable internal fun AccountPortrait(account:AccountState,modifier:Modifier=Modifier) {
    val profile=when(account){is AccountState.SignedIn->account.profile;is AccountState.Expired->account.profile;else->null}
    val repository=LocalArtworkRepository.current
    val key=remember(profile?.avatarUrl,repository){profile?.avatarUrl?.let{repository?.cachedKeyForUrl(it)}}
    Box(modifier.clip(CircleShape).background(RiffColors.brandRose)
        .then(if(key!=null)Modifier.trackArtwork(EmptyDesktopTrack.copy(artworkKey=key))else Modifier),contentAlignment=Alignment.Center) {
        if(key==null)if(profile?.name?.isNotBlank()==true)RiffText(profile.name.take(1).uppercase(),style=RiffText.sectionHeading)
        else RiffIcon(RiffIcons.Account)
    }
}
