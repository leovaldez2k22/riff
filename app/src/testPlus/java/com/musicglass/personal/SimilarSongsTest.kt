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

    @Test fun bundledYamnetInt8OnnxRunsInferenceAndProducesUnit1024Embedding() {
        val asset = java.io.File("src/plus/assets/$YAMNET_MODEL_ASSET")
        assertTrue("Bundled YAMNet model missing at ${asset.absolutePath}", asset.isFile)
        assertTrue("Expected ~5 MiB model, got ${asset.length()}", asset.length() in 3_500_000L..6_000_000L)

        // Two distinct 2-second 16 kHz waveforms: pure harmonic tone vs percussive pulse train
        val n = YAMNET_SAMPLE_RATE * 2
        val smooth = FloatArray(n) { i ->
            (0.35 * kotlin.math.sin(2.0 * kotlin.math.PI * 261.63 * i / YAMNET_SAMPLE_RATE)).toFloat()
        }
        val percussive = FloatArray(n) { i ->
            val phase = i % (YAMNET_SAMPLE_RATE / 4)
            if (phase < 400) (0.8 * kotlin.math.sin(2.0 * kotlin.math.PI * 110.0 * phase / YAMNET_SAMPLE_RATE)).toFloat() else 0f
        }

        OrtYamnetRunner(asset.readBytes()).use { runner ->
            val r1 = runner.run(smooth)
            val r2 = runner.run(percussive)
            assertNotNull(r1); assertNotNull(r2)
            assertEquals(1024, r1!!.embedding.size)
            assertEquals(521, r1.scores.size)
            val norm = kotlin.math.sqrt(r1.embedding.sumOf { (it * it).toDouble() })
            assertEquals("Embedding should be L2-normalized", 1.0, norm, 0.01)
            val selfSim = cosineSimilarity(r1.embedding, r1.embedding)
            val crossSim = cosineSimilarity(r1.embedding, r2!!.embedding)
            assertEquals(1f, selfSim, 0.001f)
            assertTrue("Distinct sounds should yield distinct YAMNet embeddings: cross=$crossSim", crossSim < 0.99f)
        }
    }
}
