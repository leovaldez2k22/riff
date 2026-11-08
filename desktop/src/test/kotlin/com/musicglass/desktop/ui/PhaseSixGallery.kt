package com.musicglass.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntSize
import com.musicglass.data.*
import com.musicglass.data.encore.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.runBlocking
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/** Deterministic presentation fixtures; these do not stand in for provider or playback acceptance. */
internal object PhaseSixGallery {
    private val songs=List(256){index->FixtureTracks.all[index%FixtureTracks.all.size].copy(id="gallery-$index",title="${index+1}. A song with a long title for responsive columns")}
    private val cards=songs.take(40).mapIndexed{index,song->ProviderHomeCard(song.title,song.artist,null,videoId="gallery%04d".format(index))}
    private val shelves=listOf(ProviderHomeSection("Listen again",cards.take(8)),ProviderHomeSection("For your evening",cards.drop(8)))
    private val moods=listOf(HomeMood("Relax","gallery-relax",null),HomeMood("Energy","gallery-energy",null),HomeMood("Focus","gallery-focus",null))
    fun render():List<File> {
        val files=mutableListOf<File>()
        for(size in listOf(IntSize(1280,800),IntSize(800,600)))for(scale in listOf(1f,1.5f)) {
            fun render(name:String,ready:()->Boolean={true},content:@Composable ()->Unit) {
                files+=OffscreenGallery.renderScreen("State-$name",size,scale,ready,settled={scene->name !in setOf("LibraryLoaded","AlbumsLoaded","ArtistsLoaded")||scene.renderedText().none{it=="Loading…"}}){RiffTheme(true){CompositionLocalProvider(LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)){RiffShellSurface({songs.first()},GlassQuality.Full){Box(Modifier.fillMaxSize()){content()}}}}}
            }
            fun home(feed:PageState<ProviderHomeSection>)=HomeScreenState(feed,moods,moods.first(),cards.take(2),true,songs.take(3))
            render("HomeLoading"){HomeStage(home(PageState.Loading),{},null)}
            render("HomeFailed"){HomeStage(home(PageState.Failed("Home could not be reached. Check the connection and try again.",true)),{},null)}
            render("HomeOffline"){HomeStage(home(PageState.Ready(shelves,cached=true)),{},null)}
            val photoRoot=kotlin.io.path.createTempDirectory("riff-gallery-mood-").toFile()
            try {
                val image=java.awt.image.BufferedImage(1000,600,java.awt.image.BufferedImage.TYPE_INT_RGB)
                val graphics=image.createGraphics()
                try {graphics.paint=java.awt.GradientPaint(0f,0f,java.awt.Color(35,74,117),1000f,600f,java.awt.Color(155,56,90));graphics.fillRect(0,0,1000,600)} finally {graphics.dispose()}
                val bytes=java.io.ByteArrayOutputStream().also{javax.imageio.ImageIO.write(image,"jpg",it)}.toByteArray()
                val photos=DailyMoodPhotos(photoRoot,fetch={_,picture->if(picture)bytes else """{"results":[{"id":"aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa","title":"Gallery photograph fixture","license":"cc0","license_version":"1.0","width":1000,"height":600,"url":"https://upload.wikimedia.org/gallery.jpg","creator":"Riff gallery fixture","foreign_landing_url":"https://example.invalid/gallery","license_url":"https://creativecommons.org/publicdomain/zero/1.0/"}]}""".toByteArray()})
                check(runBlocking{photos.obtain("Relax")}!=null)
                render("HomeMood"){HomeStage(home(PageState.Ready(shelves)),{},photos)}
            } finally {photoRoot.deleteRecursively()}
            val tableLoaded=AtomicBoolean()
            val table=object:LibraryPageSource {
                override val revisions=MutableStateFlow(0L)
                override fun identities(sort:TrackSort,descending:Boolean)=songs.map{it.id}
                override fun page(sort:TrackSort,descending:Boolean,offset:Int,limit:Int)=songs.drop(offset).take(limit).map{LibraryTableRecord(it,1794170000000L)}.also{tableLoaded.set(true)}
                override fun tracks(ids:List<String>)=songs.filter{it.id in ids}
            }
            render("LibraryLoaded",tableLoaded::get){LibraryTable(table,{},Modifier.padding(RiffSpace.screenEdge))}
            for(kind in LibraryCollectionKind.entries) {
                val loaded=AtomicBoolean()
                val source=object:CollectionPageSource {
                    override val revisions=MutableStateFlow(0L)
                    override fun identities(kind:LibraryCollectionKind,artistId:String?)=List(1200){"collection-$it"}
                    override fun records(kind:LibraryCollectionKind,ids:List<String>)=ids.map{CollectionCard(it,"Collection ${it.substringAfter('-')} with a long name","Various artists",12,songs.first())}.also{loaded.set(true)}
                }
                render(if(kind==LibraryCollectionKind.ALBUM)"AlbumsLoaded"else"ArtistsLoaded",loaded::get){LibraryCollectionGrid(source,kind,{},Modifier.padding(RiffSpace.screenEdge))}
            }
            val encoreLoaded=AtomicBoolean()
            val encore=object:EncoreDataSource {
                override val genreLookupState=MutableStateFlow<GenreLookupState>(GenreLookupState.Off)
                override suspend fun encoreGenreFacts(names:List<String>)=emptyMap<String,List<String>>()
                override suspend fun encoreHistory(kind:String,key:String):EncoreHistory?=null
                override suspend fun encoreTrack(id:String)=songs.firstOrNull{it.id==id}
                override suspend fun encoreArtistPhoto(artist:EncoreItem):String?=null
                override fun observeEncore(period:EncorePeriod):Flow<com.musicglass.data.encore.EncoreSummary?> {
                    val bars=List(period.days.toInt()){index->EncoreBar(period.start.plusDays(index.toLong()),null,(index+1)*600000L,null)}
                    val tops=listOf("song","album","artist").associateWith{kind->songs.take(8).mapIndexed{index,song->EncoreItem(kind,song.id,song.title,song.artist,null,12-index,(12-index)*180000L)}}
                    val summary=com.musicglass.data.encore.EncoreSummary(period,48*60000L,false,24,12,6,4,36*60000L,bars,LongArray(24){if(it in 18..22)600000L else 60000L},List(7){day->LongArray(24){hour->if(hour in 18..22)(day+1)*60000L else 0L}},EncoreSort.entries.associateWith{tops},EncoreHabits(7,8,24*60000L,.32f,.82f,"Evening song",6,mapOf("local" to 24)),bars.associate{it.start to it.listenedMs},20,EncorePersonality.NightOwl,listOf(EncoreMilestone.Hours10),period.start.minusDays(30))
                    return flowOf(summary).onEach{encoreLoaded.set(true)}
                }
            }
            render("EncoreLoaded",encoreLoaded::get){EncoreStage(EncoreScreenState(true,PrivacyPreferences(),emptySet()),encore,{})}
            val jobs=listOf(DownloadState.Complete,DownloadState.Transferring,DownloadState.Paused,DownloadState.Failed).mapIndexed{index,state->DesktopDownloadItem(DownloadJob(Scopes.LOCAL,songs[index].id,state,if(index==0)1000000 else 360000,1000000,errorCode=if(state==DownloadState.Failed)"network_unavailable"else null),songs[index])}
            render("DownloadsLoaded"){DownloadsStage(jobs,null,"C:/Music/Riff Downloads",{})}
        }
        return files
    }
}
