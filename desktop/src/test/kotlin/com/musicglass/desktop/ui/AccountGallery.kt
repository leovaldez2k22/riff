package com.musicglass.desktop
import androidx.compose.ui.unit.IntSize
internal object AccountGallery {
 fun render():List<java.io.File> = listOf(IntSize(800,600),IntSize(1280,800)).flatMap{size->
    listOf(AccountState.SignedOut,AccountState.Restoring,AccountState.SignedIn(fakeMusicProfile),AccountState.Expired(fakeMusicProfile,SessionProblem.Unverified)).mapIndexed{i,account->
        OffscreenGallery.renderScreen("Account-$i",size,1f){RiffTheme(true){AccountStage(account,MusicSignInView(available=true),AccountToken("guest",0,"fixture"),{})}}
    }+listOf(MusicSignInPhase.Opening,MusicSignInPhase.Open,MusicSignInPhase.Checking,MusicSignInPhase.Failed).map{phase->
        OffscreenGallery.renderScreen("SignIn-$phase",size,1f){RiffTheme(true){SignInStage(MusicSignInView(phase,true,"accounts.google.com"),{})}}
    }
 }
}
