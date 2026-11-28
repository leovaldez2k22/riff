package com.musicglass.desktop

import kotlinx.serialization.json.*
import org.junit.Test
import kotlin.test.*
import java.nio.file.Files

class SupportParityTest {
    @Test fun exportStripsNestedPathsAddressesAndSecretsButKeepsMeasurements() {
        val source=buildJsonObject{put("device","Speakers");put("underruns",3);put("authorization","Bearer secret");put("nested",buildJsonArray{add("C:\\Users\\Someone\\Music\\private.flac");add("/home/person/music/private.flac");add("https://example.com/song?token=secret")})}
        val result=redactDiagnostics(source).jsonObject
        assertEquals(3,result.getValue("underruns").jsonPrimitive.int)
        assertEquals("Speakers",result.getValue("device").jsonPrimitive.content)
        for(secret in listOf("Someone","person","private.flac","example.com","Bearer secret"))assertFalse(result.toString().contains(secret),secret)
    }
    @Test fun changingDownloadFolderPreservesOldJobsAndSurvivesRestart() {
        val root=Files.createTempDirectory("download-folder").toFile()
        try {
            val first=root.resolve("first").apply{mkdirs()};val second=root.resolve("second").apply{mkdirs()}
            val locations=DownloadLocations(root)
            locations.select(first);locations.bind("guest","old")
            locations.select(second);locations.bind("guest","new")
            val restored=DownloadLocations(root)
            assertEquals(first.canonicalFile,restored.folder("guest","old"))
            assertEquals(second.canonicalFile,restored.folder("guest","new"))
            assertEquals(second.canonicalPath,restored.selectedFolder)
            restored.retain(setOf("guest" to "new"));restored.bind("guest","old")
            assertEquals(second.canonicalFile,restored.folder("guest","old"))
        }finally{root.deleteRecursively()}
    }
    /** Owner pass, 27 November 2026: the chosen folder was an old preview build's, since deleted; downloads failed to write. */
    @Test fun aChosenFolderThatIsGoneFallsBackToRiffsOwn() {
        val root=Files.createTempDirectory("download-folder").toFile()
        try {
            val gone=root.resolve("gone").apply{mkdirs()}
            val locations=DownloadLocations(root)
            locations.select(gone);locations.bind("guest","song")
            gone.deleteRecursively()
            val restored=DownloadLocations(root)
            assertEquals(root.canonicalPath,restored.selectedFolder)
            assertEquals(gone.canonicalFile,restored.folder("guest","song"),"a completed copy on a drive that is away keeps its place")
            restored.reroute("guest","song")
            assertEquals(root.canonicalFile,restored.folder("guest","song"),"a transfer writes to Riff's own folder")
            gone.mkdirs()
            assertEquals(gone.canonicalPath,DownloadLocations(root).selectedFolder,"the choice is kept for when it comes back")
        }finally{root.deleteRecursively()}
    }
    @Test fun bestSongKeepsExactArtistAndDoesNotDuplicateRecording() {
        val artist=ProviderHomeCard("ABBA","",null,browseId="UCabba",kind=CatalogKind.Artist)
        val song=ProviderHomeCard("ABBA song","ABBA",null,videoId="abcdefghijk")
        assertEquals(listOf(artist,song),searchWithBestSong(listOf(artist),listOf(song),"ABBA"))
        assertEquals(listOf(song,artist),searchWithBestSong(listOf(artist),listOf(song),"song"))
        val unchanged=listOf(song,artist);assertSame(unchanged,searchWithBestSong(unchanged,listOf(song),"song"))
    }
    @Test fun radioRejectsLocalEpisodesLivesAndDuplicateRecordings() {
        val song=FixtureTracks.all.first().copy(id="youtube:abcdefghijk",title="Same",artist="Artist")
        val entry=QueueEntry(song=song)
        assertEquals("abcdefghijk",radioSeed(entry))
        assertNull(radioSeed(QueueEntry(song=song.copy(id="C:/music.flac"))))
        assertNull(radioSeed(QueueEntry(song=song.copy(isEpisode=true))))
        val cards=listOf(ProviderHomeCard("Same (Official Audio)","Artist",null,videoId="newvideo001"),ProviderHomeCard("New","Artist",null,videoId="newvideo002"),ProviderHomeCard("Live","Artist",null,videoId="newvideo003",kind=CatalogKind.Live))
        assertEquals(listOf("youtube:newvideo002"),radioCandidates(cards,listOf(entry)).map{it.id})
    }
    @Test fun recordedSingleItemRadioAdvancesThenUsesActualArtistSearch()=kotlinx.coroutines.runBlocking {
        val raw=checkNotNull(javaClass.getResource("/phase6/radio-single-item.json")).readText()
        val first=parseDesktopCatalogPage(Json.parseToJsonElement(raw)).copy(next="next-token")
        val calls=mutableListOf<String?>();val artists=mutableListOf<String>()
        val result=resolveRadioPage("dQw4w9WgXcQ",null,next={cursor->calls+=cursor;if(cursor==null)first else DesktopCatalogPage(emptyList(),null)},related={error("No related endpoint was present")},artistSearch={artist->artists+=artist;listOf(ProviderHomeCard("Together Forever","Rick Astley",null,videoId="newvideo001"))})
        assertEquals(listOf(null,"next-token"),calls);assertEquals(listOf("Rick Astley"),artists)
        assertEquals(listOf("youtube:newvideo001"),radioCandidates(result.cards,listOf(QueueEntry(song=EmptyDesktopTrack.copy(id="youtube:dQw4w9WgXcQ",title=first.cards.single().title,artist="Rick Astley")))).map{it.id})
        assertNull(result.raw,"Artist fallback must not cache a raw first response that lacks its returned songs")
    }

    @Test fun encoreArtistFallbackKeepsLocalContentKeysDistinctFromPhotoUrls() {
        val artist=com.musicglass.data.encore.EncoreItem("artist","id:channel","ABBA","",null,1,5000)
        val hash="a".repeat(64)
        val song=com.musicglass.data.encore.EncoreItem("song","song","Song","ABBA",hash,1,5000)
        val fallback=listOf(artist).withArtistPhotos(emptyMap(),listOf(song)).single()
        assertEquals(hash,encoreArtworkSong(fallback,checkNotNull(fallback.artwork)).artworkKey)
        assertNull(encoreArtworkSong(fallback,hash).artworkUrl)
        val photo=listOf(artist).withArtistPhotos(mapOf("abba" to "https://yt3.ggpht.com/photo.jpg"),listOf(song)).single()
        assertNull(encoreArtworkSong(photo,checkNotNull(photo.artwork)).artworkKey)
        assertEquals(photo.artwork,encoreArtworkSong(photo,photo.artwork!!).artworkUrl)
    }

}
