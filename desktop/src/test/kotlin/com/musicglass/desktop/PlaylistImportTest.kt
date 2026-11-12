package com.musicglass.desktop

import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.Assert.*

class PlaylistImportTest {
    @Test fun aSpotifyStyleCsvKeepsOrderRepeatsAndQuotedCommas() {
        val csv = "\uFEFF\"Track URI\",\"Track Name\",\"Artist Name(s)\",\"Album Name\",\"Duration (ms)\"\r\n" +
            "spotify:track:1,\"Hello, Again\",\"Fixture Band, Guest\",Album One,201000\r\n" +
            "spotify:track:2,\"Say \"\"Yes\"\"\",Fixture Band,Album Two,180500\r\n" +
            "spotify:track:1,\"Hello, Again\",\"Fixture Band, Guest\",Album One,201000\r\n" +
            ",,,,\r\n" + "spotify:track:3,,,Nothing,1\r\n"
        val list = readImportFile("Road trip.csv", csv.toByteArray()).single()
        assertEquals("Road trip", list.name)
        assertEquals(listOf("Hello, Again", "Say \"Yes\"", "Hello, Again"), list.rows.map { it.title })
        assertEquals(listOf(1, 2, 3), list.rows.map { it.position })
        assertEquals("Fixture Band, Guest", list.rows[0].artist)
        assertEquals(201_000L, list.rows[0].durationMs)
        assertEquals("A row with no title and no link", 1, list.unreadable)
    }

    @Test fun youtubeLinksAreTakenAsTheyAreAndNothingElseIsALink() {
        assertEquals("Ab-_12345cd", importVideoId("https://music.youtube.com/watch?v=Ab-_12345cd&list=RDAMVM"))
        assertEquals("Ab-_12345cd", importVideoId("https://youtu.be/Ab-_12345cd?si=x"))
        assertEquals("Ab-_12345cd", importVideoId("https://www.youtube.com/shorts/Ab-_12345cd"))
        assertNull(importVideoId("https://example.com/watch?v=Ab-_12345cd"))
        assertNull(importVideoId("file:///sdcard/Music/song.mp3"))
        assertNull("A title can be eleven letters", importVideoId("Bulletproof"))
        assertEquals("Ab-_12345cd", importVideoId("Ab-_12345cd", bare = true))
        val csv = "title,artist,link\nBulletproof,Fixture,https://youtu.be/Ab-_12345cd\nParadise123,Fixture,\n"
        assertEquals(listOf("Ab-_12345cd", null), readImportFile("x.csv", csv.toByteArray()).single().rows.map { it.videoId })
    }

    @Test fun m3uNamesComeFromExtinfOrTheFileNameAndPathsAreNeverOpened() {
        val m3u = "#EXTM3U\n#PLAYLIST:Evening\n#EXTINF:215,Fixture Band - First Light\n/storage/emulated/0/Music/a.mp3\n" +
            "C:\\Music\\Other Band - Second Song.flac\n#EXTINF:-1,Radio\nhttps://youtu.be/Ab-_12345cd\n"
        val list = readM3uImport("whatever", m3u)
        assertEquals("Evening", list.name)
        assertEquals(listOf("First Light", "Second Song", "Radio"), list.rows.map { it.title })
        assertEquals(listOf("Fixture Band", "Other Band", ""), list.rows.map { it.artist })
        assertEquals(215_000L, list.rows[0].durationMs)
        assertEquals("Ab-_12345cd", list.rows[2].videoId)
    }

    @Test fun spotifyAccountDataHoldsSeveralLists() {
        val json = """{"playlists":[{"name":"Gym","items":[{"track":{"trackName":"Lift","artistName":"Fixture","albumName":"A"}},{"episode":{}}]},
            {"name":"Empty","items":[]}]}"""
        val lists = readImportFile("Playlist1.json", json.toByteArray())
        assertEquals(listOf("Gym"), lists.map { it.name })
        assertEquals(1, lists[0].unreadable)
        assertTrue(readImportFile("big.csv", ByteArray(IMPORT_MAX_BYTES + 1) { 'a'.code.toByte() }).isEmpty())
    }

    private fun candidate(id: String, title: String, artist: String, ms: Long? = null) = ImportCandidate(ImportTrack(id, title, artist), ms)

    @Test fun aClearMatchIsTakenACloseCallIsAskedAndAVersionIsNotTheSong() {
        val row = ImportRow(1, "First Light (feat. Guest)", "Fixture Band", durationMs = 215_000)
        val clear = classifyImport(row, listOf(candidate("song0000001", "First Light", "Fixture Band", 214_000), candidate("song0000002", "Other", "Someone")))
        assertEquals(ImportStatus.Matched, clear.status); assertEquals("song0000001", clear.chosen?.videoId)
        val twins = classifyImport(row, listOf(candidate("song0000001", "First Light", "Fixture Band"), candidate("song0000003", "First Light", "Fixture Band")))
        assertEquals(ImportStatus.Ambiguous, twins.status); assertNull(twins.chosen); assertEquals(2, twins.options.size)
        val live = classifyImport(ImportRow(1, "First Light", "Fixture Band"), listOf(candidate("song0000004", "First Light (Live)", "Fixture Band")))
        assertNotEquals(ImportStatus.Matched, live.status)
        assertEquals(ImportStatus.Missing, classifyImport(row, listOf(candidate("song0000005", "Unrelated", "Nobody"))).status)
        assertEquals(ImportStatus.Missing, classifyImport(row, emptyList()).status)
    }

    @Test fun repeatsAreSearchedOnceLinksNotAtAllAndAFailedSearchCanBeRetried() = runBlocking {
        val asked = mutableListOf<String>()
        val rows = listOf(ImportRow(1, "First Light", "Fixture Band"), ImportRow(2, "Linked", videoId = "Ab-_12345cd"),
            ImportRow(3, "First Light", "Fixture Band"), ImportRow(4, "Broken", "Fixture Band"))
        val found = matchImport(rows, { q -> asked += q
            if (q.startsWith("broken")) Result.failure(java.io.IOException("offline")) else Result.success(listOf(candidate("song0000001", "First Light", "Fixture Band"))) }, pauseMs = 0)
        assertEquals(listOf("first light Fixture Band", "broken Fixture Band"), asked)
        assertEquals(listOf("song0000001", "Ab-_12345cd", "song0000001", null), found.map { it.chosen?.videoId })
        assertTrue(found[3].failed)
    }


    @Test fun strictDesktopM3uRejectsEveryUrlAndUnreadableOrNonAudioPath() {
        val root=kotlin.io.path.createTempDirectory("riff-m3u-").toFile()
        try {
            val audio=java.io.File(root,"Band - Song.mp3").apply{writeBytes(byteArrayOf(1))}
            val document=java.io.File(root,"secret.txt").apply{writeText("no")}
            val list=readImportFile("mix.m3u8",("#EXTM3U\n"+audio.name).toByteArray(),root).single()
            assertEquals(audio.canonicalPath,list.rows.single().localPath)
            for(line in listOf("https://youtu.be/Ab-_12345cd","https://example.com/a.mp3","file:///tmp/a.mp3",document.path,"missing.mp3"))assertTrue(line,readImportFile("mix.m3u",line.toByteArray(),root).isEmpty())
        }finally{root.deleteRecursively()}
    }
    @Test fun rowLimitsAndMalformedCsvFailWithoutTruncatingAPlaylist() {
        assertTrue(readImportFile("big.csv",("title,artist\n"+(1..5001).joinToString("\n"){"Song,Artist"}).toByteArray()).isEmpty())
        assertEquals(5000,readImportFile("edge.csv",("title\n"+(1..5000).joinToString("\n"){"Song"}).toByteArray()).single().rows.size)
        assertTrue(readImportFile("bad.csv","title\n\"unclosed".toByteArray()).isEmpty())
        assertTrue(readImportFile("bad.json","{bad}".toByteArray()).isEmpty())
        assertEquals(listOf(listOf("A","B"),listOf("one\ntwo","a\"b")),csvRows("A;B\n\"one\ntwo\";\"a\"\"b\""))
    }
    @Test fun cancelledSearchIsNeverTurnedIntoAMissingRow()=runBlocking {
        try {matchImport(listOf(ImportRow(1,"A","B")),{throw kotlinx.coroutines.CancellationException("stop")},0);fail("cancel expected")}catch(_:kotlinx.coroutines.CancellationException){}
    }
}
