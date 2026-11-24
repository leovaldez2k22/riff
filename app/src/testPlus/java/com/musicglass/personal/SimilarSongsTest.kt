package com.musicglass.personal

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SimilarSongsTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun nearestNeighbourOrderRanksClosestVectorsFirst() {
        val seed = AudioProfile("yt:seed", normalizeVector(floatArrayOf(1f, 0f, 0f, 0f)), 0.8f, setOf("energetic"))
        val close = AudioProfile("yt:close", normalizeVector(floatArrayOf(0.95f, 0.25f, 0f, 0f)), 0.78f, setOf("energetic"))
        val mid = AudioProfile("yt:mid", normalizeVector(floatArrayOf(0.6f, 0.8f, 0f, 0f)), 0.5f, setOf("steady"))
        val far = AudioProfile("yt:far", normalizeVector(floatArrayOf(0f, 0f, 1f, 0f)), 0.2f, setOf("calm"))

        val neighbours = findSimilarSongs("yt:seed", listOf(far, seed, mid, close), limit = 3)
        assertEquals(listOf("yt:close", "yt:mid", "yt:far"), neighbours.map { it.first.mediaId })
        assertTrue(neighbours[0].second > neighbours[1].second)
        assertTrue(neighbours[1].second > neighbours[2].second)
    }

    @Test fun acousticEmbeddingDerivesDistinctMoodTagsAndPersistsRoundTrip() {
        val calm = AcousticFeatureEmbedding.embed("yt:calm", bpm = 72.0, keyNumber = 0, major = false, loudnessDb = -18.0, structure = null)
        val workout = AcousticFeatureEmbedding.embed("yt:run", bpm = 136.0, keyNumber = 7, major = true, loudnessDb = -6.0, structure = null)

        assertTrue("Expected calm/sleep tags: ${calm.moodTags}", "calm" in calm.moodTags && "sleep" in calm.moodTags)
        assertTrue("Expected energetic/workout tags: ${workout.moodTags}", "energetic" in workout.moodTags && "workout" in workout.moodTags)
        assertTrue(calm.energy < workout.energy)

        val store = AudioTagStore(temp.newFolder("tags"))
        store.write(calm)
        store.write(workout)
        assertEquals(calm, store.read("yt:calm"))
        assertEquals(workout, store.read("yt:run"))
        assertEquals(2, store.all().size)
    }
}
