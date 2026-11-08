package com.musicglass.data

import java.io.File
import kotlin.test.*

/** Production SQLite pages, not an in-memory list, at the Phase 6 100k library size. */
class LibraryTableLoadAcceptanceTest {
    @Test fun productionPagesStayWithinTheExistingHundredMillisecondTarget() {
        val root=kotlin.io.path.createTempDirectory("library-table-load").toFile()
        try{SqliteLibraryRepository(root).use{store->
            store.transaction {
                execute("""WITH RECURSIVE rows(n) AS(SELECT 0 UNION ALL SELECT n+1 FROM rows WHERE n<99999)
                    INSERT INTO track(scope,id,title,artist,album,duration_ms,source_kind,available,added_ms,is_episode)
                    SELECT 'local',printf('id-%06d',n),printf('Title %06d',n),printf('Artist %04d',n%1000),printf('Album %04d',n%5000),180000+n,'local',1,n,0 FROM rows""")
            }
            val times=mutableListOf<Double>()
            for(sort in TrackSort.entries)for(desc in listOf(false,true)) {
                val ids=store.trackIdentities(Scopes.LOCAL,sort,desc);assertEquals(100000,ids.size)
                for(offset in listOf(0,128,20000,50000,99872)) {
                    val start=System.nanoTime();val page=store.pagedTracks(Scopes.LOCAL,sort,offset,128,desc)
                    times+=(System.nanoTime()-start)/1_000_000.0
                    assertEquals(ids.subList(offset,offset+128),page.map{it.id})
                }
            }
            val receipt=File(checkNotNull(System.getProperty("riff.library.table.benchmark")));receipt.parentFile.mkdirs()
            receipt.writeText("""{"rows":100000,"pageSize":128,"sorts":5,"directions":2,"pageMs":${times.joinToString(",","[","]")},"targetMs":100,"targetMet":${times.max()<=100}}""")
            assertTrue(times.max()<=100,"Production page exceeded the unchanged 100 ms target: $times")
        }}finally{root.deleteRecursively()}
    }
}
