package com.musicglass.desktop

import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import org.junit.Test
import kotlin.test.*

    internal fun replayAnswer(scores: List<Double>, video: String = "Ab-_12345cd", type: String = "MARKER_TYPE_HEATMAP", bucket: Long = 2_000) = buildJsonObject {
        put("frameworkUpdates", buildJsonObject { put("entityBatchUpdate", buildJsonObject { putJsonArray("mutations") {
            add(buildJsonObject { put("payload", buildJsonObject { put("somethingElse", 1) }) })
            add(buildJsonObject { put("payload", buildJsonObject { put("macroMarkersListEntity", buildJsonObject {
                put("externalVideoId", video)
                put("markersList", buildJsonObject {
                    put("markerType", type)
                    putJsonArray("markers") { scores.forEachIndexed { i, s -> add(buildJsonObject {
                        put("startMillis", (i * bucket).toString()); put("durationMillis", bucket.toString()); put("intensityScoreNormalized", s) }) } }
                })
            }) }) })
        } }) })
    }
    internal fun replayScores(vararg peaks: Pair<Int, Double>) = List(100) { i -> peaks.firstOrNull { it.first == i }?.second ?: .3 }.toMutableList().also { it[0] = 1.0 }


class ReplayPeakTest {
    private val id="Ab-_12345cd"
    @Test fun theOpeningNeverWinsAndTheEarliestTiedPeakDoes() {
        val buckets = parseReplayHeatmap(replayAnswer(replayScores(30 to .8, 60 to .8)), id, 200_000)!!
        assertEquals(100, buckets.size)
        assertEquals(60_000L, replayPeakMs(buckets))
        // A flat song, or one whose only peak is its opening, has no most-replayed part.
        assertNull(replayPeakMs(parseReplayHeatmap(replayAnswer(List(100) { if (it == 0) 1.0 else .4 }), id, 200_000)!!))
    }

    @Test fun anotherVideoAnotherMarkerOrCorruptBucketsGiveNothing() {
        assertNull(parseReplayHeatmap(replayAnswer(replayScores(30 to .8), video = "zzzzzzzzzzz"), id, 200_000))
        assertNull(parseReplayHeatmap(replayAnswer(replayScores(30 to .8), type = "MARKER_TYPE_CHAPTERS"), id, 200_000))
        assertNull(parseReplayHeatmap(replayAnswer(replayScores(30 to 1.5)), id, 200_000))
        assertNull(parseReplayHeatmap(replayAnswer(replayScores(30 to Double.NaN)), id, 200_000))
        assertNull(parseReplayHeatmap(replayAnswer(listOf(.5)), id, 200_000))
        // Buckets running past the song: a different recording.
        assertNull(parseReplayHeatmap(replayAnswer(replayScores(30 to .8)), id, 150_000))
        assertNull(parseReplayHeatmap(JsonObject(emptyMap()), id, 200_000))
    }


    @Test fun onlyPublicSongsAreLookedUp(){assertEquals(id,replayVideoId("yt:$id"));assertEquals(id,replayVideoId("youtube:$id"));for(media in listOf("local:42","yt:short",id,"yt:$id/x","C:/music/file.flac"))assertNull(replayVideoId(media))}
    @Test fun eachSongIsAskedOnceAndAMissIsRemembered():Unit=runBlocking {
        var asked=0;var connected=true
        val source=ReplayPeaks(ReplayNextHttp{request->asked++;val video=replayRequestText(request).let{Json.parseToJsonElement(it).jsonObject.getValue("videoId").jsonPrimitive.content}
            ReplayReply(if(video.startsWith("Miss"))404 else 200,replayAnswer(replayScores(40 to .9),video=video).toString().toByteArray())},{connected})
        source.use {
            assertEquals(80000L,source.lookup("Peak0000001",200000));assertEquals(80000L,source.lookup("Peak0000001",200000))
            assertNull(source.lookup("Miss0000001",200000));assertNull(source.lookup("Miss0000001",200000));assertEquals(2,asked)
            connected=false;assertNull(source.lookup("Offline0001",200000));assertEquals(2,asked);assertFalse(source.cached("Offline0001").second)
        }
    }
    @Test fun missesExpireAtTenMinutesAndCacheIsBoundedWithAccessOrder():Unit=runBlocking {
        var now=0L;var asked=0
        ReplayPeaks(ReplayNextHttp{asked++;ReplayReply(404,byteArrayOf())},{true},{now}).use {source->
            source.lookup("Miss0000001",200000);now=REPLAY_MISS_RETRY_MS-1;source.lookup("Miss0000001",200000);assertEquals(1,asked)
            now++;source.lookup("Miss0000001",200000);assertEquals(2,asked)
            for(i in 0 until 64)source.lookup("Cache"+i.toString().padStart(6,'0'),200000)
            assertFalse(source.cached("Miss0000001").second)
            assertTrue(source.cached("Cache000000").second);source.lookup("Cache000064",200000)
            assertTrue(source.cached("Cache000000").second);assertFalse(source.cached("Cache000001").second)
        }
    }
    @Test fun invalidIdsAndDurationsNeverFetchAndCancellationDoesNotRememberAMiss():Unit=runBlocking {
        var asked=0;val entered=CompletableDeferred<Unit>();var cancelled=false
        ReplayPeaks(ReplayNextHttp{asked++;entered.complete(Unit);try{awaitCancellation()}finally{cancelled=true}},{true}).use {source->
            assertNull(source.lookup("bad",200000));assertNull(source.lookup(id,0));assertEquals(0,asked)
            val job=launch{source.lookup(id,200000)};entered.await();job.cancelAndJoin();assertTrue(cancelled);assertFalse(source.cached(id).second)
        }
    }
    @Test fun malformedTypesOverlapNegativeOverflowAndBucketBoundsAreRejected(){
        fun altered(edit:(MutableList<JsonElement>)->Unit):JsonObject {
            val root=replayAnswer(replayScores(30 to .8));val fw=root.getValue("frameworkUpdates").jsonObject;val batch=fw.getValue("entityBatchUpdate").jsonObject
            val mutations=batch.getValue("mutations").jsonArray.toMutableList();val payload=mutations[1].jsonObject.getValue("payload").jsonObject
            val entity=payload.getValue("macroMarkersListEntity").jsonObject;val list=entity.getValue("markersList").jsonObject
            val markers=list.getValue("markers").jsonArray.toMutableList();edit(markers)
            mutations[1]=buildJsonObject{put("payload",buildJsonObject{put("macroMarkersListEntity",JsonObject(entity+ ("markersList" to JsonObject(list+("markers" to JsonArray(markers))))))})}
            return buildJsonObject{put("frameworkUpdates",JsonObject(fw+("entityBatchUpdate" to JsonObject(batch+("mutations" to JsonArray(mutations))))))}
        }
        for(fields in listOf(mapOf("startMillis" to JsonPrimitive(-1)),mapOf("startMillis" to JsonPrimitive(0)),mapOf("durationMillis" to JsonPrimitive(0)),mapOf("durationMillis" to JsonPrimitive(Long.MAX_VALUE)),mapOf("intensityScoreNormalized" to JsonPrimitive(-.1)),mapOf("intensityScoreNormalized" to JsonObject(emptyMap())))){
            assertNull(parseReplayHeatmap(altered{it[1]=JsonObject(it[1].jsonObject+fields)},id,200000))
        }
        assertNull(parseReplayHeatmap(altered{it.clear()},id,200000))
        assertNull(parseReplayHeatmap(replayAnswer(List(1001){.3}),id,Long.MAX_VALUE))
        assertNotNull(parseReplayHeatmap(replayAnswer(replayScores(30 to .8)),id,197000));assertNull(parseReplayHeatmap(replayAnswer(replayScores(30 to .8)),id,196999))
    }
}
