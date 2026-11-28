package com.musicglass.desktop
import androidx.compose.ui.unit.IntSize
internal object SingGallery {
 fun render()=listOf(IntSize(800,600),IntSize(1280,800)).flatMap{size->listOf("prepare","running","ready","loading","unsupported","failed").map{kind->
  val status=when(kind){"ready"->SingSongStatus.Ready;"loading"->SingSongStatus.Loading;"unsupported"->SingSongStatus.Unavailable;else->SingSongStatus.CanPrepare}
  val job=when(kind){"running"->SingJob("song",.45f);"failed"->SingJob("song",null,false,"Preparation failed; the original is still available");else->null}
  OffscreenGallery.renderScreen("Sing-$kind",size,1f){RiffTheme(true){SingPanel(SingView("song","Fixture song",status=status,job=job,bytes=if(kind=="ready")100 else 0)){}}}
 }}
}
