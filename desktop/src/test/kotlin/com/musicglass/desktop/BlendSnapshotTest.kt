package com.musicglass.desktop
import com.musicglass.data.*
import com.musicglass.data.encore.*
import java.time.*
import org.junit.Test
import kotlin.test.*
internal fun seedBlendHistory(directory:java.io.File,count:Int=8,owner:String=Scopes.GUEST){
 SqliteLibraryRepository(java.io.File(directory,"library")).use{store->
  store.setPrivacy(owner,PrivacyPreferences(retentionDays=0));val history=HistoryRepository(store)
  val at=LocalDate.now().minusDays(1).atTime(12,0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
  blendTestIds(count).forEachIndexed{i,id->store.upsert(TrackRecord(owner,"youtube:$id","My song $i","My artist",sourceKind="youtube"));history.record(ListeningSpan(owner,"blend-$i","blend-$i","youtube:$id",at,5000))}
 }
}
class BlendSnapshotTest {
 @Test fun rankingScopeLookbackBlocksAndLocalExclusionUseTheRealStoreWithoutWrites(){
  val dir=kotlin.io.path.createTempDirectory("riff-blend-snapshot-").toFile()
  try{seedBlendHistory(dir);SqliteLibraryRepository(java.io.File(dir,"library")).use{store->
   val history=HistoryRepository(store);val today=LocalDate.now();val ids=blendTestIds(8)
   history.record(ListeningSpan(Scopes.GUEST,"extra","extra","youtube:${ids[1]}",today.atTime(12,0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),5000))
   store.upsert(TrackRecord(Scopes.GUEST,"file:local","Local file",sourceKind="local"))
   history.record(ListeningSpan(Scopes.GUEST,"file","file","file:local",System.currentTimeMillis(),5000))
   val old=unpackVideoId(99);store.upsert(TrackRecord(Scopes.GUEST,"youtube:$old","Too old",sourceKind="youtube"))
   history.record(ListeningSpan(Scopes.GUEST,"old","old","youtube:$old",today.minusDays(366).atTime(12,0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),5000))
   val before=store.revisions.value
   EncoreRepository(EncoreReadDatabase(store)).use{repo->val list=blendSnapshot(repo.database(),listOf(Scopes.GUEST,Scopes.LOCAL),today){it==ids[0]}
    assertEquals(ids[1],list.first().id);assertEquals(7,list.size);assertTrue(list.none{it.id==old});assertEquals(before,store.revisions.value)
    assertTrue(blendSnapshot(repo.database(),listOf(musicScopeFor("other")),today){false}.isEmpty())
   }
  }}finally{dir.deleteRecursively()}
 }
}
