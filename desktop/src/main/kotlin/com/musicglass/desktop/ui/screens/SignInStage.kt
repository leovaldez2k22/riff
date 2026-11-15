package com.musicglass.desktop
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@Composable internal fun SignInStage(state:MusicSignInView,dispatch:HostCommandSink,modifier:Modifier=Modifier){
    RiffLazyColumn(modifier.fillMaxSize().padding(RiffSignIn.cardPad),verticalArrangement=Arrangement.spacedBy(RiffSignIn.cardGap)){
        item{RiffText("Connect YouTube Music",style=RiffText.largeTitle)}
        item{RiffText(when(state.phase){
            MusicSignInPhase.Idle->"Ready to sign in"
            MusicSignInPhase.Opening->"Opening Google’s sign-in page…"
            MusicSignInPhase.Open->"Complete sign-in in the Google window"
            MusicSignInPhase.Checking->"Checking your YouTube Music account…"
            MusicSignInPhase.Failed->"Sign-in needs attention"
            MusicSignInPhase.Connected->"Account connected"
        },style=RiffText.sectionHeading,maxLines=4)}
        if(state.host.isNotBlank())item{RiffText(state.host,color=RiffColors.muted)}
        item{RiffText("Enter credentials only on Google’s page. Riff checks the selected Music account before replacing your previous session.",maxLines=5)}
        state.message?.let{item{RiffText(it,maxLines=5)}}
        if(state.phase in setOf(MusicSignInPhase.Open,MusicSignInPhase.Failed)&&state.available&&!state.cleanupRequired)item{RiffButton("Continue to Riff",{dispatch(DesktopCommand.FinishMusicSignIn)},emphasis=ButtonEmphasis.Primary)}
        if(state.phase in setOf(MusicSignInPhase.Idle,MusicSignInPhase.Failed)&&state.available&&!state.cleanupRequired)item{AccountSignInAction("Try sign-in again",dispatch)}
        item{RiffButton(if(state.phase==MusicSignInPhase.Connected)"Account"else"Cancel sign-in",{dispatch(DesktopCommand.CancelMusicSignIn)},emphasis=ButtonEmphasis.Quiet)}
    }
}
