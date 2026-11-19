package com.musicglass.personal

import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi

/** Edition effects before the shared booster; the light edition owns no effects or preference listeners. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal interface EditionAudio {
    val beforeBoost: List<AudioProcessor>
    /** Automix plan 3.1: the outgoing (tail) and incoming (main) players' shelf lanes; null where the edition has no shelves. */
    val shelfLanes: ((BlendLanes?, BlendLanes?) -> Unit)?
    val echo: ((EchoOut?) -> Unit)?
    fun start()
    fun createTail(): TailAudio
    fun release()
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal data class TailAudio(val processors: List<AudioProcessor>, val release: () -> Unit)
