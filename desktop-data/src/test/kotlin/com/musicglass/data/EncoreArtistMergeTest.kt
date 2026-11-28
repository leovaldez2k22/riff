package com.musicglass.data

import com.musicglass.data.encore.*
import java.nio.file.Files
import java.time.*
import kotlin.test.*

class EncoreArtistMergeTest {
    @Test fun abbaChannelAndNameShareCountsRanksAndHistory() {
        val root=Files.createTempDirectory("encore-merge").toFile()
        try{SqliteLibraryRepository(root).use{store->
            store.setPrivacy(Scopes.LOCAL,PrivacyPreferences(retentionDays=0))
            store.upsert(TrackRecord(Scopes.LOCAL,"a","Dancing","ABBA",artistId="channel-abba"))
            store.upsert(TrackRecord(Scopes.LOCAL,"b","Duet","Other & ABBA",artistId="channel-other"))
            val history=HistoryRepository(store,ZoneId.of("UTC"));val at=Instant.parse("2026-11-07T12:00:00Z").toEpochMilli()
            history.record(ListeningSpan(Scopes.LOCAL,"one","one","a",at,5000))
            history.record(ListeningSpan(Scopes.LOCAL,"two","two","b",at+10000,5000))
            EncoreRepository(EncoreReadDatabase(store),zone={ZoneId.of("UTC")}).use{repo->
                val period=EncorePeriod(EncoreRange.Week,LocalDate.parse("2026-11-02"),LocalDate.parse("2026-11-09"))
                val result=repo.summary(listOf(Scopes.LOCAL),period,at+20000)
                assertEquals(2,result.artists)
                val abba=result.top(EncoreKind.ARTIST).single{it.title=="ABBA"}
                assertEquals(2,abba.plays);assertEquals(10000,abba.listenedMs)
                assertEquals(10000,repo.history(listOf(Scopes.LOCAL),EncoreKind.ARTIST,abba.key,LocalDate.parse("2026-11-08"))?.listenedMs)
                val all=repo.summary(listOf(Scopes.LOCAL),EncorePeriod(EncoreRange.All,LocalDate.parse("2026-11-07"),LocalDate.parse("2026-11-09")),at+20000)
                assertEquals(2,all.artists);assertEquals(2,all.top(EncoreKind.ARTIST).size)
            }
        }}finally{root.deleteRecursively()}
    }
}
