package com.musicglass.desktop

import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import java.io.File
import java.security.MessageDigest
import kotlinx.serialization.json.*

/** Keep composition, rendering, semantics and disposal on the same thread, including IO continuations. */
internal fun <T> withOffscreenUi(block:suspend CoroutineScope.(CoroutineDispatcher)->T):T {
    val ui=java.util.concurrent.Executors.newSingleThreadExecutor{task->Thread(task,"RiffOffscreenUi").apply{isDaemon=true}}.asCoroutineDispatcher()
    try {return runBlocking(ui){block(ui)}} finally {ui.close()}
}

internal fun ImageComposeScene.renderedText():List<String> {
    fun collect(node:SemanticsNode):List<String> = node.config.getOrNull(SemanticsProperties.Text).orEmpty().map{it.text}+node.children.flatMap(::collect)
    return semanticsOwners.flatMap{collect(it.rootSemanticsNode)}
}

/** Test-only real shell renders. No AWT window, OS coordinator, provider or native audio is constructed. */
internal object OffscreenGallery {
    var output=File("../artifacts/desktop/gallery/baseline")
    private val galleryCatalog=DesktopCatalog(FixtureTracks.all,FixtureTracks.all,listOf(PlaylistItem("gallery-playlist","Evening rotation","A local playlist",Color(0xff9b385a),FixtureTracks.all)))
    private val homeSections=listOf(ProviderHomeSection("Listen again",FixtureTracks.all.mapIndexed{index,song->ProviderHomeCard(song.title,song.artist,null,videoId="fixture"+index.toString().padStart(4,'0'))}),ProviderHomeSection("Albums",listOf(ProviderHomeCard("Gallery collection","Riff fixtures",null,browseId="VLgallery",kind=CatalogKind.Playlist)),ProviderMoreEndpoint("VLgallery")))
    private val renderTimes=linkedMapOf<String,Long>()
    fun renderScreen(name:String,size:IntSize,scale:Float,ready:()->Boolean={true},settled:(ImageComposeScene)->Boolean={true},exactName:Boolean=false,content:@Composable ()->Unit):File = withOffscreenUi { ui->
        check(java.awt.Window.getWindows().isEmpty())
        val scene=ImageComposeScene((size.width*scale).toInt(),(size.height*scale).toInt(),Density(scale),ui,content=content)
        try {
            var frame=0L
            // The 1920 x 1080 full-glass player needs more than 15 s for its 45 settled frames on the owner's laptop.
            val deadline=System.nanoTime()+30_000_000_000
            do {
                Snapshot.sendApplyNotifications();scene.render(frame++*16_000_000L).close()
                check(System.nanoTime()<deadline){"Gallery state did not become ready: $name"}
                if(!ready()||!settled(scene))delay(10)else yield()
            }while(frame<4||!ready()||!settled(scene))
            repeat(2){Snapshot.sendApplyNotifications();scene.render(frame++*16_000_000L).close();yield()}
            val file=File(output,if(exactName)"$name.png" else "$name-${size.width}x${size.height}-$scale.png").apply{parentFile.mkdirs()}
            val start=System.nanoTime();val rendered=scene.render(frame++*16_000_000L)
            renderTimes[file.name]=System.nanoTime()-start
            rendered.use {image->image.encodeToData()!!.use {file.writeBytes(it.bytes)}}
            println("RENDERED ${file.name} rasterMs=${renderTimes.getValue(file.name)/1_000_000.0}")
            check(java.awt.Window.getWindows().isEmpty());file
        }finally {scene.close()}
    }
    @JvmStatic fun main(args:Array<String>) {
        output=File(args.first());output.mkdirs()
        require(args.size in 1..2&&(args.size==1||args[1] in listOf("data-transfer","selection","never-play","background","lyrics-translations","lyrics-search","sharing-replay","playlist-import","scrobbling","autoeq","account","signed-in-feeds","account-library","account-writes","encore-mixes","m4a-export","blend","dj-order","output-routes","pitch","visualizer","sing","all-silence","phase4","phase4-selection","phase4-shell","phase4-player","phase4-mini","phase4-home","phase4-search","phase4-encore","mockup-revamp","redesign-v2","review","feature28")))
        if(args.getOrNull(1)=="all-silence"){finish(AllSilenceGallery.render());return}
        if(args.getOrNull(1)=="redesign-v2"){
            val target=if(output.name=="current")File(output.parentFile,"redesign-v2").apply{mkdirs()} else output
            output=target
            val fixtures=DesktopHostTestFixture();fixtures.before()
            try {
                RedesignGallery.output=target
                finish(RedesignGallery.render(fixtures.create(enableDataLayer=true)))
            }finally{fixtures.after()}
            return
        }
        if(args.getOrNull(1)=="review"){
            val fixtures=DesktopHostTestFixture();fixtures.before()
            try {
                ReviewGallery.output=output
                finish(ReviewGallery.render(fixtures.create(enableDataLayer=true)))
            }finally{fixtures.after()}
            return
        }
        if(args.getOrNull(1)=="mockup-revamp"){
            val fixtures=DesktopHostTestFixture();fixtures.before()
            try {
                MockupRevampGallery.output=output
                finish(MockupRevampGallery.render(fixtures.create(enableDataLayer=true)))
            }finally{fixtures.after()}
            return
        }
        if(args.getOrNull(1)=="feature28"){Feature28StatesGallery.output=output;finish(Feature28StatesGallery.render());return}
        if(args.getOrNull(1)=="phase4-search"){
            PhaseFourSearchGallery.output=output
            finish(PhaseFourSearchGallery.render());return
        }
        if(args.getOrNull(1)=="phase4-encore"){
            PhaseFourEncoreGallery.output=output
            finish(PhaseFourEncoreGallery.render());return
        }
        if(args.getOrNull(1)=="phase4-home"){
            PhaseFourHomeGallery.output=output
            finish(PhaseFourHomeGallery.render());return
        }
        if(args.getOrNull(1)=="phase4-selection"){
            PhaseFourDialogsGallery.output=output
            finish(PhaseFourDialogsGallery.renderSelection());return
        }
        if(args.getOrNull(1)=="phase4-shell"||args.getOrNull(1)=="phase4-player"||args.getOrNull(1)=="phase4-mini"){
            val which=args[1]
            val fixtures=DesktopHostTestFixture();fixtures.before()
            PhaseFourShellGallery.output=output;PhaseFourFullPlayerGallery.output=output
            PhaseFourPlayerBarGallery.output=output;PhaseFourMiniGallery.output=output
            val host=fixtures.create(enableDataLayer=true)
            val files=mutableListOf<File>()
            try {
                when(which){
                    "phase4-shell"->files+=PhaseFourShellGallery.render(host)
                    "phase4-player"->files+=PhaseFourFullPlayerGallery.render(host)
                    else->{files+=PhaseFourPlayerBarGallery.render(host);files+=PhaseFourMiniGallery.render(host)}
                }
                finish(files)
            } finally { fixtures.after() }
            return
        }
        if(args.getOrNull(1)=="phase4"){
            val fixtures=DesktopHostTestFixture();fixtures.before()
            PhaseFourGallery.output=output;PhaseFourGlassGallery.output=output;PhaseFourControlsGallery.output=output
            PhaseFourShellGallery.output=output;PhaseFourGlowGallery.output=output;PhaseFourSidebarGallery.output=output;PhaseFourPlayerBarGallery.output=output;PhaseFourFullPlayerGallery.output=output;PhaseFourPlayerPanelsGallery.output=output;PhaseFourMiniGallery.output=output;PhaseFourHomeGallery.output=output;PhaseFourSearchGallery.output=output;PhaseFourCatalogGallery.output=output;PhaseFourLibraryGallery.output=output;PhaseFourCollectionGallery.output=output;PhaseFourArtistGallery.output=output;PhaseFourDownloadsGallery.output=output;PhaseFourEncoreGallery.output=output;PhaseFourSettingsGallery.output=output;PhaseFourMenusGallery.output=output;PhaseFourDialogsGallery.output=output;PhaseFourStatesGallery.output=output
            // R4.6: the data layer gives the sidebar real playlists to list.
            val host=fixtures.create(enableDataLayer=true)
            val files=mutableListOf<File>()
            files+=PhaseFourGallery.render().also{renderTimes.putAll(PhaseFourGallery.renderTimes)}
            files+=PhaseFourGlassGallery.renderRoles().also{renderTimes.putAll(PhaseFourGlassGallery.renderTimes)}
            files+=listOf(PhaseFourGlassGallery.renderPopupSpike()).also{renderTimes.putAll(PhaseFourGlassGallery.renderTimes)}
            files+=PhaseFourGlassGallery.renderPopupImages().also{renderTimes.putAll(PhaseFourGlassGallery.renderTimes)}
            files+=PhaseFourGlassGallery.renderPopupStrips().also{renderTimes.putAll(PhaseFourGlassGallery.renderTimes)}
            files+=PhaseFourControlsGallery.renderControls().also{renderTimes.putAll(PhaseFourControlsGallery.renderTimes)}
            files+=PhaseFourControlsGallery.renderStrips().also{renderTimes.putAll(PhaseFourControlsGallery.renderTimes)}
            files+=listOf(PhaseFourControlsGallery.renderSettingsToday()).also{renderTimes.putAll(PhaseFourControlsGallery.renderTimes)}
            files+=PhaseFourShellGallery.render(host).also{renderTimes.putAll(PhaseFourShellGallery.renderTimes)}
            files+=PhaseFourGlowGallery.render(host).also{renderTimes.putAll(PhaseFourGlowGallery.renderTimes)}
            files+=PhaseFourSidebarGallery.render(host).also{renderTimes.putAll(PhaseFourSidebarGallery.renderTimes)}
            files+=PhaseFourPlayerBarGallery.render(host).also{renderTimes.putAll(PhaseFourPlayerBarGallery.renderTimes)}
            files+=PhaseFourFullPlayerGallery.render(host).also{renderTimes.putAll(PhaseFourFullPlayerGallery.renderTimes)}
            files+=PhaseFourPlayerPanelsGallery.render(host).also{renderTimes.putAll(PhaseFourPlayerPanelsGallery.renderTimes)}
            files+=PhaseFourMiniGallery.render(host).also{renderTimes.putAll(PhaseFourMiniGallery.renderTimes)}
            files+=PhaseFourHomeGallery.render().also{renderTimes.putAll(PhaseFourHomeGallery.renderTimes)}
            files+=PhaseFourSearchGallery.render().also{renderTimes.putAll(PhaseFourSearchGallery.renderTimes)}
            files+=PhaseFourCatalogGallery.render().also{renderTimes.putAll(PhaseFourCatalogGallery.renderTimes)}
            files+=PhaseFourLibraryGallery.render().also{renderTimes.putAll(PhaseFourLibraryGallery.renderTimes)}
            files+=PhaseFourCollectionGallery.render().also{renderTimes.putAll(PhaseFourCollectionGallery.renderTimes)}
            files+=PhaseFourArtistGallery.render().also{renderTimes.putAll(PhaseFourArtistGallery.renderTimes)}
            files+=PhaseFourDownloadsGallery.render().also{renderTimes.putAll(PhaseFourDownloadsGallery.renderTimes)}
            files+=PhaseFourEncoreGallery.render().also{renderTimes.putAll(PhaseFourEncoreGallery.renderTimes)}
            files+=PhaseFourSettingsGallery.render().also{renderTimes.putAll(PhaseFourSettingsGallery.renderTimes)}
            files+=PhaseFourMenusGallery.render().also{renderTimes.putAll(PhaseFourMenusGallery.renderTimes)}
            files+=PhaseFourDialogsGallery.render().also{renderTimes.putAll(PhaseFourDialogsGallery.renderTimes)}
            files+=PhaseFourStatesGallery.render().also{renderTimes.putAll(PhaseFourStatesGallery.renderTimes)}
            finish(files);fixtures.after();return
        }
        if(args.getOrNull(1)=="sing"){finish(SingGallery.render());return}
        if(args.getOrNull(1)=="visualizer"){finish(VisualizerGallery.render());return}
        if(args.getOrNull(1)=="pitch"){finish(PitchGallery.render());return}
        if(args.getOrNull(1)=="output-routes"){finish(RouteGallery.render());return}
        if(args.getOrNull(1)=="dj-order"){finish(DjGallery.render());return}
        if(args.getOrNull(1)=="blend"){finish(BlendGallery.render());return}
        if(args.getOrNull(1)=="m4a-export"){finish(M4aExportGallery.render());return}
        if(args.getOrNull(1)=="encore-mixes"){finish(EncoreMixGallery.render());return}
        if(args.getOrNull(1)=="account-writes"){finish(AccountWriteGallery.render());return}
        if(args.getOrNull(1)=="account-library"){finish(AccountLibraryGallery.render());return}
        if(args.getOrNull(1)=="signed-in-feeds"){finish(SignedInFeedGallery.render());return}
        if(args.getOrNull(1)=="account"){finish(AccountGallery.render());return}
        if(args.getOrNull(1)=="autoeq"){finish(AutoEqGallery.render());return}
        if(args.getOrNull(1)=="scrobbling"){finish(ScrobbleGallery.render());return}
        if(args.getOrNull(1)=="playlist-import"){finish(PlaylistImportGallery.render());return}
        if(args.getOrNull(1)=="sharing-replay"){finish(SharingReplayGallery.render());return}
        if(args.getOrNull(1)=="lyrics-search"){finish(LyricsSearchGallery.render());return}
        if(args.getOrNull(1)=="lyrics-translations"){finish(LyricsTranslationGallery.render());return}
        if(args.getOrNull(1)=="background"){finish(BackgroundGallery.render());return}
        if(args.getOrNull(1)=="never-play"){finish(NeverPlayGallery.render());return}
        if(args.getOrNull(1)=="selection"){finish(SelectionGallery.render());return}
        if(args.getOrNull(1)=="data-transfer"){finish(DataTransferGallery.render());return}
        val fixtures=DesktopHostTestFixture();fixtures.before()
        val files=mutableListOf<File>()
        try {
            // R4.6: the data layer gives the sidebar real playlists to list.
            val host=fixtures.create(enableDataLayer=true);host.dispatch(DesktopCommand.SetReducedMotion(true))
            val sizes=listOf(IntSize(1280,800),IntSize(1920,1080),IntSize(800,600))
            for(route in WorkspaceRoute.entries)for(size in sizes)for(scale in listOf(1f,1.5f)) {
                val base=host.state.value
                val snapshot=base.copy(homeFeed=com.musicglass.data.PageState.Ready(homeSections),currentTrack=base.currentTrack.copy(deckMesh=deckMesh(IntArray(36){i->if(i%6<3)0xff9b385a.toInt() else 0xff234a75.toInt()})),currentRoute=route,inspectorTab=if(route in setOf(WorkspaceRoute.FocusedPlayer,WorkspaceRoute.AlbumDetail,WorkspaceRoute.ArtistDetail,WorkspaceRoute.PlaylistDetail,WorkspaceRoute.Settings,WorkspaceRoute.Encore))InspectorTab.None else InspectorTab.Queue,
                    navigationEntry=base.navigationEntry.copy(route=route,args=RouteArgs(albumId=galleryCatalog.albums.firstOrNull()?.id,artistId=galleryCatalog.artists.firstOrNull()?.id,playlistId="gallery-playlist")),activeAlbumId=galleryCatalog.albums.firstOrNull()?.id,activeArtistId=galleryCatalog.artists.firstOrNull()?.id,activePlaylistId="gallery-playlist",reducedMotion=true)
                files+=renderScreen(route.name,size,scale) { Shell(host,snapshot,size) }
            }
            for(expanded in listOf(false,true))for(scale in listOf(1f,1.5f)) {
                val size=IntSize(360,if(expanded)460 else 160)
                files+=renderScreen(if(expanded)"MiniExpanded" else "MiniCompact",size,scale) {
                    Shell(host,host.state.value.copy(currentTrack=host.state.value.currentTrack.copy(deckMesh=deckMesh(IntArray(36){i->if(i%6<3)0xff9b385a.toInt() else 0xff234a75.toInt()})),windowMode=if(expanded)WindowMode.MiniExpanded else WindowMode.MiniCompact),size)
                }
            }
            for((cover,rgb) in listOf("Dark" to 0xff151823.toInt(),"Bright" to 0xffd5a548.toInt(),"White" to 0xffffffff.toInt()))for(quality in GlassQuality.entries) {
                val snapshot=host.state.value.copy(homeFeed=com.musicglass.data.PageState.Ready(homeSections),currentTrack=host.state.value.currentTrack.copy(deckMesh=IntArray(36){rgb}),inspectorTab=InspectorTab.Queue,glassQuality=quality)
                files+=renderScreen("Cover-$cover-${quality.name}",IntSize(1280,800),1f){Shell(host,snapshot,IntSize(1280,800))}
            }
            files+=renderScreen("Queue-refresh",IntSize(1280,800),1f) {
                val songs=FixtureTracks.all
                val entries=listOf(QueueEntry("gallery-a",songs[0]),QueueEntry("gallery-b",songs[1],automatic=true),QueueEntry("gallery-c",songs[2]))
                val base=host.state.value
                val snapshot=base.copy(homeFeed=com.musicglass.data.PageState.Ready(homeSections),currentTrack=songs[0],currentEntryId="gallery-a",queueEntries=entries,inspectorTab=InspectorTab.Queue,reducedMotion=true)
                Shell(host,snapshot,IntSize(1280,800))
            }
            files+=renderScreen("Queue-time-left",IntSize(1280,800),1f) {
                val songs=FixtureTracks.all
                val entries=listOf(QueueEntry("time-a",songs[0]),QueueEntry("time-b",songs[1],automatic=true))
                val base=host.state.value
                val snapshot=base.copy(homeFeed=com.musicglass.data.PageState.Ready(homeSections),currentTrack=songs[0],currentEntryId="time-a",queueEntries=entries,inspectorTab=InspectorTab.Queue,reducedMotion=true)
                Shell(host,snapshot,IntSize(1280,800))
            }
            files+=renderScreen("Dock-seek-loaded",IntSize(1280,160),1f) {
                val song=FixtureTracks.all.first().copy(durationMs=200_000)
                Shell(host,host.state.value.copy(currentTrack=song,currentEntryId="loaded",queueEntries=listOf(QueueEntry("loaded",song)),inspectorTab=InspectorTab.None,reducedMotion=true),IntSize(1280,160),
                    loadedMs=remember{mutableStateOf(120_000L)},position=remember{mutableStateOf(60_000L)})
            }
            files+=renderScreen("Home-offline",IntSize(1280,800),1f) {
                val base=host.state.value
                val snapshot=base.copy(homeFeed=com.musicglass.data.PageState.Failed("Home feed unavailable (UnknownHostException)",true),homeOffline=true,
                    currentRoute=WorkspaceRoute.Home,inspectorTab=InspectorTab.None,reducedMotion=true)
                Shell(host,snapshot,IntSize(1280,800))
            }
            files+=renderScreen("Dock-failed",IntSize(1280,160),1f) {
                val song=FixtureTracks.all.first().copy(durationMs=200_000)
                Shell(host,host.state.value.copy(currentTrack=song,currentEntryId="dock-f",queueEntries=listOf(QueueEntry("dock-f",song)),inspectorTab=InspectorTab.None,reducedMotion=true,
                    playbackFailure="Audio could not be decoded (DECODE_FAILED)",playWhenReady=false,isPlaying=false,isBuffering=false),IntSize(1280,160),position=remember{mutableStateOf(60_000L)})
            }
            files+=renderScreen("Dock-loading",IntSize(1280,160),1f) {
                val song=FixtureTracks.all.first().copy(durationMs=200_000)
                Shell(host,host.state.value.copy(currentTrack=song,currentEntryId="dock-l",queueEntries=listOf(QueueEntry("dock-l",song)),inspectorTab=InspectorTab.None,reducedMotion=true,
                    playbackFailure=null,playWhenReady=true,isPlaying=false,isBuffering=true),IntSize(1280,160),position=remember{mutableStateOf(60_000L)})
            }
            // R3.22: the same dock through Kyant's glass, one image per quality, each over the cover that shows that
            // quality best (Full needs contrast for the lens, Frost a dark page for its veil, Solid the bright fallback).
            for((cover,rgb,quality) in listOf(Triple("Bright",0xffd5a548.toInt(),GlassQuality.Full),Triple("Dark",0xff151823.toInt(),GlassQuality.Frost),Triple("White",0xffffffff.toInt(),GlassQuality.Solid))) {
                val snapshot=host.state.value.copy(homeFeed=com.musicglass.data.PageState.Ready(homeSections),currentRoute=WorkspaceRoute.Home,
                    navigationEntry=host.state.value.navigationEntry.copy(route=WorkspaceRoute.Home,args=RouteArgs()),
                    currentTrack=host.state.value.currentTrack.copy(deckMesh=IntArray(36){rgb}),inspectorTab=InspectorTab.Queue,glassQuality=quality,reducedMotion=true)
                files+=renderScreen("Dock-Kyant-${quality.name}",IntSize(1280,800),1f){ Shell(host,snapshot,IntSize(1280,800)) }
            }
            files+=renderScreen("Search-updating",IntSize(1280,800),1f) {
                val base=host.state.value
                val card=ProviderHomeCard("All the Stars","Kendrick Lamar & SZA",null,videoId="ats00000001")
                val snapshot=base.copy(searchQuery="all the stars",searchCards=listOf(card),searchTopResult=null,searchStatus="Searching…",searchUpdating=true,searchOwner="guest",
                    currentRoute=WorkspaceRoute.Search,navigationEntry=base.navigationEntry.copy(route=WorkspaceRoute.Search,args=RouteArgs()),inspectorTab=InspectorTab.None,reducedMotion=true)
                Shell(host,snapshot,IntSize(1280,800))
            }
            files+=renderScreen("Accent-Violet",IntSize(800,600),1f) {
                RiffTheme(true){CompositionLocalProvider(LocalAccent provides Color(AccentPreset.Violet.ui)){
                    val songs=FixtureTracks.all.take(3);val keys=songs.indices.map{"accent:$it"}
                    RiffShellSurface({songs.first()},GlassQuality.Full){
                        RiffTrackSelectionScope(keys,keys.zip(songs).toMap(),dispatch={}){
                            val selection=checkNotNull(LocalRowSelection.current)
                            var seeded by remember{mutableStateOf(false)}
                            SideEffect{if(!seeded){selection.toggle(keys[1]);seeded=true}}
                            Column(Modifier.fillMaxSize().padding(RiffSpace.screenEdge),verticalArrangement=Arrangement.spacedBy(RiffSpace.item)){
                                RiffText("Songs · accent Violet",style=RiffText.sectionHeading)
                                songs.forEachIndexed{index,song->TrackListRow(song,selectionKey=keys[index]){}}
                            }
                        }
                    }
                }}
            }
            for(quality in listOf(GlassQuality.Full,GlassQuality.Solid))files+=renderScreen("Kit-Controls-${quality.name}",IntSize(900,640),1f) {
                RiffTheme(true){CompositionLocalProvider(LocalGlassStyle provides desktopGlassStyle(quality),LocalAccent provides Color(AccentPreset.Rose.ui)){
                    RiffShellSurface({FixtureTracks.all.first()},quality){
                        Box(Modifier.fillMaxSize().padding(RiffSpace.screenEdge)) {
                            Column(Modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
                                Row(horizontalArrangement=Arrangement.spacedBy(RiffSpace.item),verticalAlignment=Alignment.CenterVertically) {
                                    RiffButton("Primary",{},emphasis=ButtonEmphasis.Primary)
                                    RiffButton("Secondary",{})
                                    RiffButton("Quiet",{},emphasis=ButtonEmphasis.Quiet)
                                    RiffButton("With icon",{},icon=RiffIcons.Download)
                                }
                                Row(horizontalArrangement=Arrangement.spacedBy(RiffSpace.item),verticalAlignment=Alignment.CenterVertically) {
                                    RiffButton("Primary off",{},emphasis=ButtonEmphasis.Primary,enabled=false)
                                    RiffButton("Secondary off",{},enabled=false)
                                    RiffButton("Quiet off",{},emphasis=ButtonEmphasis.Quiet,enabled=false)
                                }
                                Row(horizontalArrangement=Arrangement.spacedBy(RiffSpace.item),verticalAlignment=Alignment.CenterVertically) {
                                    RiffChip("Unchosen",false,{})
                                    RiffChip("Chosen",true,{})
                                }
                                RiffChipGroup(listOf("One","Two","Three"),1,{})
                                RiffTabs(listOf("Songs","Albums","Artists","Playlists"),0,{},"kit_controls_tabs")
                                RiffLink("See all",{})
                                RiffSwitchRow("Switch on",true,{})
                                RiffSwitchRow("Switch off",false,{},description="A description under the label")
                                RiffSlider("Volume",30f,0f..100f,{})
                                RiffSegmentedRow("Quality",listOf("Low","High","Lossless"),1,{},"kit_controls_segmented")
                            }
                        }
                    }
                }}
            }
            for(section in listOf(SettingsSection.Appearance,SettingsSection.Sound,SettingsSection.Playback,SettingsSection.Privacy,SettingsSection.Desktop))files+=renderScreen("Settings-${section.label}",IntSize(1280,800),1f) {
                val settings=DesktopSettings.from(host.state.value)
                RiffTheme(true){CompositionLocalProvider(LocalDesktopHost provides host,LocalArtworkRepository provides host.artworkRepository,
                    LocalDesktopCatalog provides galleryCatalog,LocalMotionPolicy provides MotionPolicy(true,1f),
                    LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)){
                    RiffShellSurface({FixtureTracks.all.first()},GlassQuality.Full){
                        SettingsStage(settings,host::dispatch,initialSection=section)
                    }
                }}
            }
            val libraryTable=object:LibraryPageSource {
                override val revisions=kotlinx.coroutines.flow.MutableStateFlow(0L)
                override fun identities(sort:com.musicglass.data.TrackSort,descending:Boolean)=FixtureTracks.all.map{it.id}
                override fun page(sort:com.musicglass.data.TrackSort,descending:Boolean,offset:Int,limit:Int)=FixtureTracks.all.drop(offset).take(limit).mapIndexed{index,song->
                    // R3.7: recent stamps so the friendly "Added" column shows Today, a weekday and a date.
                    LibraryTableRecord(song,System.currentTimeMillis()-(offset+index+1)*86_400_000L)
                }
                override fun tracks(ids:List<String>)=FixtureTracks.all.filter{it.id in ids}
            }
            val libraryState=LibraryScreenState(galleryCatalog,emptyList(),null,libraryTable,null,AccountLibraryView(),accountAvailable=false)
            for((tab,name,size) in listOf(Triple("Playlists","Library-Playlists",IntSize(1280,800)),Triple("Songs","Library-Songs",IntSize(1280,800)),
                Triple("Albums","Library-Albums",IntSize(1280,800)),Triple("Songs","Library-Songs-narrow",IntSize(900,700))))files+=renderScreen(name,size,1f) {
                RiffTheme(true){CompositionLocalProvider(LocalDesktopHost provides host,LocalArtworkRepository provides host.artworkRepository,
                    LocalDesktopCatalog provides galleryCatalog,LocalMotionPolicy provides MotionPolicy(true,1f),
                    LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)){
                    RiffShellSurface({FixtureTracks.all.first()},GlassQuality.Full){
                        LibraryStage(libraryState,host::dispatch,{},{},initialTab=tab,modifier=Modifier.fillMaxSize())
                    }
                }}
            }
            files+=renderScreen("Library-Songs-hover",IntSize(1280,800),1f) {
                RiffTheme(true){CompositionLocalProvider(LocalDesktopHost provides host,LocalArtworkRepository provides host.artworkRepository,
                    LocalDesktopCatalog provides galleryCatalog,LocalMotionPolicy provides MotionPolicy(true,1f),
                    LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)){
                    RiffShellSurface({FixtureTracks.all.first()},GlassQuality.Full){
                        Column(Modifier.fillMaxSize().padding(horizontal=RiffSpace.screenEdge,vertical=RiffSpace.screenEdge),verticalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
                            RiffText("Library",style=RiffText.largeTitle)
                            LibraryTable(libraryTable,host::dispatch,Modifier.weight(1f),hoveredKey=songSelectionKey(FixtureTracks.all[1]))
                        }
                    }
                }}
            }
            // R3.9: a shelf long enough to need paging, and a tile hovered through ProviderTile's gallery flag.
            val shelfCards=(1..12).map{index->ProviderHomeCard("Song $index","Riff fixtures",null,videoId="fixture%04d".format(index))}
            files+=renderScreen("Home-shelves",IntSize(1280,800),1f) {
                val shelfState=HomeScreenState(com.musicglass.data.PageState.Ready(listOf(ProviderHomeSection("Made for you",shelfCards))),emptyList(),null,emptyList(),false,emptyList(),"guest")
                RiffTheme(true){CompositionLocalProvider(LocalDesktopHost provides host,LocalArtworkRepository provides host.artworkRepository,
                    LocalDesktopCatalog provides galleryCatalog,LocalMotionPolicy provides MotionPolicy(true,1f),
                    LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)){
                    RiffShellSurface({FixtureTracks.all.first()},GlassQuality.Full){
                        HomeStage(shelfState,host::dispatch,null)
                    }
                }}
            }
            files+=renderScreen("Home-tile-hover",IntSize(1280,800),1f) {
                RiffTheme(true){CompositionLocalProvider(LocalDesktopHost provides host,LocalArtworkRepository provides host.artworkRepository,
                    LocalDesktopCatalog provides galleryCatalog,LocalMotionPolicy provides MotionPolicy(true,1f),
                    LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)){
                    RiffShellSurface({FixtureTracks.all.first()},GlassQuality.Full){
                        Box(Modifier.fillMaxSize().padding(RiffSpace.screenEdge)) {
                            RiffShelf("Listen again") {
                                items(4){index->ProviderTile(shelfCards[index],false,host::dispatch,forcedHover=index==1)}
                            }
                        }
                    }
                }}
            }
            files+=renderScreen("TitleBar-back-forward",IntSize(1280,80),1f) {
                RiffTheme(true){CompositionLocalProvider(LocalDesktopHost provides host,LocalMotionPolicy provides MotionPolicy(true,1f),
                    LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)){
                    RiffShellSurface({FixtureTracks.all.first()},GlassQuality.Full){
                        Box(Modifier.fillMaxSize()){TitleBar(TitleBarState(mini=false,maximized=false,canGoBack=true,canGoForward=false),{})}
                    }
                }}
            }
            // R3.8: the same track at the three queue positions; the play button must sit in the same place in all three.
            val playerTrack=FixtureTracks.all[1]
            val playerCases=listOf<Pair<String,Pair<Int?,Int?>>>("Player-first-song" to (null to 1),"Player-middle" to (0 to 2),"Player-last-song" to (1 to null))
            for((name,neighbours) in playerCases)files+=renderScreen(name,IntSize(1280,800),1f) {
                val (previous,next)=neighbours
                val playerState=NowPlayingState(playerTrack,previous?.let{FixtureTracks.all[it]},next?.let{FixtureTracks.all[it]},playing=false,buffering=false,
                    canGoBack=true,entryId="gallery",previousId=previous?.let{"prev"},nextId=next?.let{"next"},revision=0,queueOpen=false)
                RiffTheme(true){CompositionLocalProvider(LocalDesktopHost provides host,LocalArtworkRepository provides host.artworkRepository,
                    LocalDesktopCatalog provides galleryCatalog,LocalMotionPolicy provides MotionPolicy(true,1f),
                    LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)){
                    RiffShellSurface({playerTrack},GlassQuality.Full){
                        NowPlayingStage(playerState,remember{mutableStateOf(42_000L)},host::dispatch)
                    }
                }}
            }
            files+=renderScreen("Player-lyrics-tools",IntSize(1280,800),1f) {
                val song=FixtureTracks.all.first()
                // Romanised lines and one translation language, so the timing, translation, romanisation and share tools all show.
                val lines=song.lyrics.mapIndexed{index,line->line.copy(romanized="Line ${index+1} in Latin letters",translations=mapOf("es" to "Línea ${index+1}"))}
                val loaded=LyricsLoadState.Loaded(LyricsDocument("Fixture word source","",lines),200,documentId="fixture")
                RiffTheme(true){CompositionLocalProvider(LocalDesktopHost provides host,LocalArtworkRepository provides host.artworkRepository,
                    LocalMotionPolicy provides MotionPolicy(true,1f),LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)){
                    RiffShellSurface({song},GlassQuality.Full){
                        Box(Modifier.fillMaxSize().padding(RiffSpace.screenEdge)) {
                            LyricsPanel(song,loaded,loaded,{42_000L},{},{_,_->},{})
                        }
                    }
                }}
            }
            val sidebarCards=(1..8).map{index->ProviderHomeCard("Mix ${index}","Riff fixture",null,browseId="VLsidebar$index",kind=CatalogKind.Playlist)}
            // R3.5: at 800 px the list viewport reaches Downloads, so a second shot starts at Encore to show the playlists group.
            for((name,size,route) in listOf(Triple("Sidebar-full",IntSize(1280,800),WorkspaceRoute.Home),Triple("Sidebar-short",IntSize(1280,600),WorkspaceRoute.Home),Triple("Sidebar-rail",IntSize(900,720),WorkspaceRoute.Home),Triple("Sidebar-playlists",IntSize(1280,800),WorkspaceRoute.Encore)))files+=renderScreen(name,size,1f) {
                val base=host.state.value
                val snapshot=base.copy(homeFeed=com.musicglass.data.PageState.Ready(homeSections),currentRoute=route,
                    navigationEntry=base.navigationEntry.copy(route=route,args=RouteArgs()),
                    accountState=AccountState.SignedIn(AccountProfile("Riff listener","@riff")),
                    accountLibrary=AccountLibraryView("account_gallery",mapOf(AccountLibraryKind.Playlists to com.musicglass.data.PageState.Ready(sidebarCards)),connected=true),
                    inspectorTab=InspectorTab.None,reducedMotion=true)
                Shell(host,snapshot,size)
            }
            for(quality in GlassQuality.entries)files+=renderScreen("Glass-${quality.name}",IntSize(480,240),1f) {
                CompositionLocalProvider(LocalGlassStyle provides desktopGlassStyle(quality)) {
                    Box(Modifier.fillMaxSize()) {
                        androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {drawRect(Color(0xff214b83));drawCircle(Color(0xffed7eaa),100f)}
                        Box(Modifier.padding(40.dp).size(300.dp,120.dp)
                            .riffGlass(RiffGlassRole.Card, androidx.compose.foundation.shape.RoundedCornerShape(14.dp)))
                    }
                }
            }
            files+=LyricsTranslationGallery.render()
            files+=BackgroundGallery.render()
            files+=PhaseSixGallery.render()
            files+=PhaseFourGallery.render()
            renderTimes.putAll(PhaseFourGallery.renderTimes)
            files+=PhaseFourGlassGallery.renderRoles()
            renderTimes.putAll(PhaseFourGlassGallery.renderTimes)
            files+=PhaseEightGallery.render(host)
            files+=DataTransferGallery.render()
            files+=SelectionGallery.render()
            files+=NeverPlayGallery.render().filter{it !in files}
        }finally {fixtures.after()}
        finish(files)
    }
    private fun finish(files:List<File>) {
        val manifest=buildJsonObject {
            put("windowCount",java.awt.Window.getWindows().size);put("audio","test-memory-output-only");put("backend","ImageComposeScene / Skia raster")
            put("images",JsonArray(files.map {file->buildJsonObject {
                put("file",file.name);put("bytes",file.length());put("rasterRenderNs",renderTimes[file.name]?:0L);put("sha256",MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString(""){"%02x".format(it)})
            }}))
        }
        File(output,"manifest.json").writeText(manifest.toString())
        check(java.awt.Window.getWindows().isEmpty());println("GALLERY_PASS ${files.size} PNGs, zero windows")
    }
    @Composable internal fun Shell(host:DesktopHost,snapshot:HostSnapshot,size:IntSize,loadedMs:State<Long?>?=null,position:State<Long>?=null,
        glow:LivingGlow?=null,catalog:DesktopCatalog=galleryCatalog,shellBackground:ShellBackground=ShellBackground.Glow) {
        CompositionLocalProvider(LocalDesktopHost provides host,LocalArtworkRepository provides host.artworkRepository,
            LocalDesktopCatalog provides catalog,LocalMotionPolicy provides MotionPolicy(true,1f),
            LocalGlassStyle provides desktopGlassStyle(snapshot.glassQuality)) {
            RiffShellSurface({snapshot.currentTrack},snapshot.glassQuality,glow?.let{remember{mutableStateOf(it)}},shellBackground) {
                Box(Modifier.fillMaxSize()) {
                    RiffPlayerHost(snapshot, position?:remember{mutableStateOf(42000L)}, host::dispatch) {
                    Column(Modifier.fillMaxSize()) {
                        DesktopWorkspace(host, snapshot, position?:remember {mutableStateOf(42000L)}, WorkspaceLayoutCalculator.calculate(size.width.dp,size.height.dp,snapshot.inspectorTab), remember{FocusRequester()}, 0, loadedMs)
                    }
                    }
                    // R4.5: the bar and its gradient float over the page, exactly as in Main.
                    Box(Modifier.fillMaxWidth().height(RiffDesktop.titleBarHeight + RiffEdgeFade.topExtra)
                        .background(androidx.compose.ui.graphics.Brush.verticalGradient(*edgeFadeStops(RiffEdgeFade.topPeak))))
                    TitleBar(TitleBarState(snapshot.windowMode!=WindowMode.Main,false,canGoBack=snapshot.canNavigateBack,canGoForward=snapshot.canNavigateForward),{})
                }
            }
        }
    }
}