package com.musicglass.desktop.automix

/**
 * 0.51.0: how a song sounds, in the phone's words and by its arithmetic (AudioTagging.kt, deriveMoodTags): from its
 * tempo, how loud it is and whether it is in a minor key. Null when neither tempo nor loudness was ever measured.
 */
internal fun songMoods(bpm: Double?, loudnessDb: Double?, minor: Boolean?): Set<String>? {
    val measured = bpm?.takeIf { it in 35.0..240.0 }; val loud = loudnessDb?.takeIf { it.isFinite() }
    if (measured == null && loud == null) return null
    val tempo = measured ?: 105.0; val lufs = (loud ?: -12.0).coerceIn(-30.0, -2.0)
    val fast = ((tempo - 60) / 100).coerceIn(0.0, 1.0); val full = ((lufs + 26) / 20).coerceIn(0.0, 1.0)
    val energy = (.45 * full + .40 * fast + .15 * .35).coerceIn(0.0, 1.0)
    return buildSet {
        when {
            energy <= .38 || tempo <= 88 && lufs <= -14 -> { add("calm"); add("chill"); if (energy <= .34 && tempo <= 84) add("sleep") }
            energy >= .70 || tempo >= 124 && lufs >= -9.5 -> { add("energetic"); if (tempo >= 120) add("workout"); if (minor != true) add("upbeat") }
            else -> { add("steady"); if (minor == false && tempo >= 100) add("upbeat"); if (minor == true && energy < .55) add("mellow") }
        }
        if (minor == true) add("moody")
        if (minor == false && energy >= .50) add("bright")
    }
}
