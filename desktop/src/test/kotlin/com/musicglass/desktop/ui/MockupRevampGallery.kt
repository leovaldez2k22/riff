package com.musicglass.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntSize
import java.io.File
import java.time.Duration
import java.time.LocalDateTime

internal object MockupRevampGallery {
    var output=File("../artifacts/desktop/gallery/mockup-revamp")
    private fun settled(frames:Int=30):(androidx.compose.ui.ImageComposeScene)->Boolean {
        var count=0
        return {count++>=frames}
    }
    @Composable private fun Surface(host:DesktopHost,content:@Composable ()->Unit) {
        RiffTheme(true) {
            CompositionLocalProvider(LocalDesktopHost provides host,LocalArtworkRepository provides null,
                LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)) {
                val glow=remember{mutableStateOf(glowFor(LocalDateTime.of(2026,11,17,21,0),null,null,Duration.ZERO,GlassQuality.Full))}
                RiffShellSurface({FixtureTracks.all.first()},GlassQuality.Full,glow){content()}
            }
        }
    }
    fun render(host:DesktopHost):List<File> {
        val files=mutableListOf<File>()
        fun page(name:String,size:IntSize=IntSize(1440,1000),body:@Composable ()->Unit) {
            files+=OffscreenGallery.renderScreen("revamp/$name",size,1f,settled=settled()){Surface(host,body)}
        }
        val glow=glowFor(LocalDateTime.of(2026,11,17,21,0),null,null,Duration.ZERO,GlassQuality.Full)
        val home=host.snapshot.copy(reducedMotion=true,accountState=AccountState.SignedIn(AccountProfile("Alex")),
            homeFeed=com.musicglass.data.PageState.Ready(listOf(ProviderHomeSection("Listen again",
                FixtureTracks.all.mapIndexed{index,song->ProviderHomeCard(song.title,song.artist,null,videoId="fixture"+index.toString().padStart(4,'0'))}))))
        page("Shell-Wide"){OffscreenGallery.Shell(host,home,IntSize(1440,1000),glow=glow)}
        page("Shell-Narrow",IntSize(880,720)){OffscreenGallery.Shell(host,home,IntSize(880,720),glow=glow)}
        val settings=home.copy(currentRoute=WorkspaceRoute.Settings,navigationEntry=home.navigationEntry.copy(route=WorkspaceRoute.Settings))
        page("Shell-Settings"){OffscreenGallery.Shell(host,settings,IntSize(1440,1000),glow=glow)}
        for(section in listOf(SettingsSection.Sound,SettingsSection.Playback,SettingsSection.WifiSync,
            SettingsSection.Appearance,SettingsSection.Lyrics,SettingsSection.Downloads,SettingsSection.Privacy,SettingsSection.About)) {
            page("Settings-${section.name}"){SettingsStage(DesktopSettings(),{},initialSection=section,embedded=true)}
        }
        page("Settings-Look-Narrow",IntSize(640,1000)){SettingsStage(DesktopSettings(),{},initialSection=SettingsSection.Appearance,embedded=true)}
        page("Import-Choose"){ImportStage(PlaylistImportState(),{})}
        page("Import-Review"){ImportStage(importPreviewFixture(),{})}
        page("Import-Saved"){ImportStage(importPreviewFixture().copy(saved=true),{})}
        page("Blend-Share",IntSize(1100,900)){BlendPanel(blendUiFixture(BlendPhase.Preview),{},paste={})}
        page("Blend-Code",IntSize(800,700)){BlendPanel(blendUiFixture(BlendPhase.Code,100),{},paste={})}
        page("Blend-Narrow",IntSize(640,1000)){BlendPanel(blendUiFixture(BlendPhase.Preview),{},paste={})}
        page("Account-SignedOut"){AccountStage(AccountState.SignedOut,MusicSignInView(available=true),AccountToken("guest",0,"gallery-only"),{})}
        page("Account-SignedIn"){AccountStage(AccountState.SignedIn(AccountProfile("Alex")),MusicSignInView(available=true),AccountToken("guest",0,"gallery-only"),{})}
        page("Tray",IntSize(360,400)){RiffTrayContent(host.snapshot,{}, {}, {})}
        page("Provider-Playlist"){CatalogBrowserStage(CatalogScreenState("Evening rotation","A playlist",null,emptyList(),
            com.musicglass.data.PageState.Ready(listOf(ProviderHomeCard("Cinnamon Girl","Lana Del Rey",null,videoId="abcdefghijk"))),DesktopCommand.BrowseProvider("VL-gallery")),{})}
        return files
    }
}
