package com.musicglass.desktop.automix

import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

internal const val SILENCE_DBFS = -50.0
internal enum class BlendMode(val wire: String) { Crossfade("crossfade"), Smart("smart"), Automix("automix") }

/** Equal-power curves keep the blend about as loud as either song: (outgoing, incoming). */
internal fun crossfadeGains(progress: Float): Pair<Float, Float> {
    val t = progress.coerceIn(0f, 1f) * (PI / 2).toFloat()
    return cos(t).coerceIn(0f, 1f) to sin(t).coerceIn(0f, 1f)
}

/** Decibels to amplitude ratio. */
internal fun dbToGain(db: Float): Float = 10.0.pow(db / 20.0).toFloat()

/** Task 13.2 / Automix plan 1.2: loudness trim clamp (0.25 to 2) through desktop's normalisation path. */
internal const val TRIM_GAIN_MIN = 0.25f
internal const val TRIM_GAIN_MAX = 2f
internal fun clampedTrimGain(db: Float): Float = dbToGain(db).coerceIn(TRIM_GAIN_MIN, TRIM_GAIN_MAX)

/** How long the incoming song takes to come in at an echo-out's cut: short enough to land on its downbeat, without a click. */
internal const val ECHO_ENTRY_MS = 30L

/** Report 1.5, an echo-out: outgoing stays at 1 while echo cuts and rings; incoming ramps in at [cut] over [ramp]. */
internal fun echoGains(progress: Float, cut: Float, ramp: Float): Pair<Float, Float> =
    1f to ((progress - cut) / ramp.coerceAtLeast(1e-4f)).coerceIn(0f, 1f)

/**
 * Automix plan 1.3: how long a blend of [overlapMs] of song takes on the clock at [speed]. A speed that is not a
 * positive finite number counts as 1.
 */
internal fun blendClockMs(overlapMs: Long, speed: Float): Long =
    (overlapMs / (if (speed.isFinite() && speed > 0f) speed else 1f)).toLong().coerceAtLeast(1)

/** Automix plan 1.5: how far ahead a late plan must still start to replace fallback timing. */
internal const val LATE_PLAN_LEAD_MS = 13_000L

/** Automix plan 1.5: whether a plan that arrived during the wait fits the song and starts at least [LATE_PLAN_LEAD_MS] ahead. */
internal fun adoptLatePlan(plan: SmartPlan, positionMs: Long, durationMs: Long): Boolean =
    durationMs > 0 && plan.endMs <= durationMs && plan.startMs - positionMs >= LATE_PLAN_LEAD_MS

/** Automix plan 1.5: a failed analysis is tried again after a minute, at most twice. */
internal const val ANALYSIS_RETRY_MS = 60_000L
internal const val ANALYSIS_MAX_RETRIES = 2

internal fun analysisRetryDue(attempts: Int, failedAtMs: Long, nowMs: Long): Boolean =
    attempts in 1..ANALYSIS_MAX_RETRIES && nowMs - failedAtMs >= ANALYSIS_RETRY_MS

/** Local/download tail and head window lengths matching the phone's 1.7 settled windows. */
internal const val ANALYSIS_LOCAL_TAIL_MS = 64_000L
internal const val ANALYSIS_HEAD_MS = 30_000L

/** Automix plan 1.7: true when a local tail was read with the older 45 s window on a song long enough for 64 s. */
internal fun shortLocalTail(e: TrackEnvelope): Boolean =
    e.durationMs > 55_000L && e.endMs - e.startMs < 55_000L

/** Automix plan 2.1: unbroken cached stream prefix thresholds for early head analysis. */
internal const val PARTIAL_HEAD_MIN_MS = 8_000L
internal const val PARTIAL_HEAD_BEATS_MS = 12_000L
internal const val PARTIAL_HEAD_GROWTH = 1.25
internal const val PARTIAL_HEAD_FULL_MS = 29_000L

/** Automix plan 0.1: measures how long the incoming song took to be heard after the seek/start, in ms. */
internal class SeekToSound(private val seekAtMs: Long, private val targetMs: Long) {
    var soundMs: Long? = null; private set
    fun observe(nowMs: Long, playing: Boolean, positionMs: Long): Long? {
        if (soundMs != null || !playing || positionMs <= targetMs) return null
        return (nowMs - seekAtMs - (positionMs - targetMs)).coerceAtLeast(0).also { soundMs = it }
    }
}

/** Automix plan 3.4: how far the incoming song is ahead (+) or behind (-) of its planned meeting with the outgoing one. */
internal fun meetErrorMs(incomingMs: Long, entryMs: Long, outgoingMs: Long, startMs: Long): Long =
    (incomingMs - entryMs) - (outgoingMs - startMs)

/** Automix plan 0.1: phone-identical crossfade timing diagnostic line. */
internal fun crossfadeTimingLine(
    handoverDeltaMs: Long,
    seekToSoundMs: Long?,
    source: String,
    leadMs: Long? = null,
    why: String? = null,
    meetMs: Long? = null,
    deck: Boolean = true,
): String =
    "crossfade_timing handover_delta_ms=$handoverDeltaMs seek_to_sound_ms=${seekToSoundMs ?: "none"} source=$source" +
        (leadMs?.let { " lead_ms=$it" } ?: "") + (why?.let { " why=$it" } ?: "") +
        (meetMs?.let { " meet_ms=$it" } ?: "") + (if (deck) " deck=1" else "")

/** Automix plan 0.1 / 1.9 / 2.8 / 4.2: phone-identical `automix_plan` diagnostic line. */
internal fun automixPlanLine(
    plan: SmartPlan,
    tail: String = "ready",
    head: String = "ready",
    beats: String = "model",
    song: Boolean = false,
    deck: Boolean = true,
): String {
    val trimLow = plan.trimDb?.minOrNull()
    val trimStr = trimLow?.let { String.format(Locale.ROOT, "%.1f", it) } ?: "none"
    val whyStr = plan.why.ifEmpty { if (plan.echo != null) PlanWhy.ECHO else if (plan.onBeat) PlanWhy.ALIGNED else PlanWhy.SMART }
    return "automix_plan blend_ms=${plan.blendMs} start_ms=${plan.startMs} end_ms=${plan.endMs} " +
        "entry_ms=${plan.incomingStartMs} on_beat=${plan.onBeat} phrase=${plan.phrase} " +
        "echo=${plan.echo != null} sweep=${plan.sweep} trim_low_db=$trimStr " +
        "why=$whyStr tail=$tail head=$head beats=$beats song=$song deck=${if (deck) 1 else 0}"
}
