package com.musicglass.desktop
import androidx.compose.ui.unit.IntSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
internal object ScrobbleGallery {
    fun render():List<java.io.File>{
        val connected=ScrobblingState(services=listOf(ScrobbleServiceView(ScrobbleService.ListenBrainz,true,"Fixture listener",true,pending=12)))
        val states=listOf("Disconnected" to ScrobblingState(),"Connected" to connected,"Reconnect" to connected.copy(services=connected.services.map{it.copy(broken=true)}),"HistoryOff" to connected.copy(historyOn=false),"LastFmConfigured" to connected.copy(services=connected.services+ScrobbleServiceView(ScrobbleService.LastFm)),"Authorizing" to ScrobblingState(services=listOf(ScrobbleServiceView(ScrobbleService.ListenBrainz),ScrobbleServiceView(ScrobbleService.LastFm)),finishLastFm=true,message="Allow Riff in your browser, then choose I have allowed Riff"))
        return states.flatMap{(name,state)->listOf(IntSize(800,600),IntSize(1280,800)).map{size->OffscreenGallery.renderScreen("Scrobbling-$name",size,1f){RiffTheme(true){Box(Modifier.fillMaxSize().background(RiffColors.ink)){ScrobblingPanel(state,{})}}}}}
    }
}
