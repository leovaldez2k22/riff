package com.musicglass.personal

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsRun
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.core.content.ContextCompat
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Phase 6.2 (Riff+, feature 14): Running mode cadence engine, tempo-matching queue filter, pitch-preserving
 * playback speed nudge, and Automix non-1.0x beat-timing check.
 *
 * Owner approved `ACTIVITY_RECOGNITION` (25 Nov): permission is requested ONLY when Running mode is first turned on.
 */
internal const val RUNNING_TOLERANCE = 0.08
internal const val RUNNING_MIN_CADENCE_SPM = 100.0
internal const val RUNNING_MAX_CADENCE_SPM = 220.0

/** Rolling step-cadence estimator (steps per minute) from monotonic step timestamps in ms, resistant to outliers. */
internal class StepCadenceTracker(private val windowSteps: Int = 8) {
    private val timestamps = ArrayDeque<Long>()

    fun reset() = timestamps.clear()

    /** Records a step at [timestampMs] and returns the current smoothed cadence in SPM, or null until 4 steps arrive. */
    fun onStep(timestampMs: Long): Double? {
        if (timestamps.isNotEmpty() && timestampMs <= timestamps.last()) return cadenceSpm()
        // Reset window on a pause longer than 2 seconds between steps.
        if (timestamps.isNotEmpty() && timestampMs - timestamps.last() > 2_000L) timestamps.clear()
        timestamps.addLast(timestampMs)
        while (timestamps.size > windowSteps + 1) timestamps.removeFirst()
        return cadenceSpm()
    }

    fun cadenceSpm(): Double? {
        if (timestamps.size < 4) return null
        val intervals = (1 until timestamps.size)
            .map { timestamps[it] - timestamps[it - 1] }
            .filter { it in 220L..900L } // 66..272 SPM plausible step range
            .sorted()
        if (intervals.size < 3) return null
        val medianMs = intervals[intervals.size / 2].toDouble()
        val spm = 60_000.0 / medianMs
        return spm.takeIf { it in RUNNING_MIN_CADENCE_SPM..RUNNING_MAX_CADENCE_SPM }
    }
}

internal data class TempoMatch(
    val multiplier: Double, // 1.0 (direct), 2.0 (half-time song), or 0.5 (double-time song)
    val effectiveBpm: Double,
    val speedRatio: Float, // playback speed to match cadence exactly (pitch stays 1.0f)
    val relativeError: Double,
)

/**
 * Checks whether [songBpm] matches [cadenceSpm] within [tolerance] (±8% default) directly, at half tempo,
 * or at double tempo. Returns the best [TempoMatch] including the pitch-preserving speed nudge ratio.
 */
internal fun matchBpmToCadence(songBpm: Double, cadenceSpm: Double, tolerance: Double = RUNNING_TOLERANCE): TempoMatch? {
    if (songBpm !in 35.0..250.0 || cadenceSpm !in RUNNING_MIN_CADENCE_SPM..RUNNING_MAX_CADENCE_SPM) return null
    val candidates = listOf(1.0, 2.0, 0.5).map { mult ->
        val eff = songBpm * mult
        val err = abs(eff - cadenceSpm) / cadenceSpm
        val speed = (cadenceSpm / eff).toFloat()
        TempoMatch(mult, eff, speed, err)
    }
    return candidates.filter { it.relativeError <= tolerance }.minByOrNull { it.relativeError }
}

internal data class RunningTrackCandidate(val track: ProviderTrack, val bpm: Double?)

/** Filters and orders [candidates] that match [cadenceSpm] within ±8% (or half/double), closest match first. */
internal fun pickRunningTracks(
    candidates: List<RunningTrackCandidate>,
    cadenceSpm: Double,
    limit: Int = 30,
): List<Pair<ProviderTrack, TempoMatch>> =
    candidates
        .asSequence()
        .filter { !it.track.isLive && it.bpm != null }
        .mapNotNull { c -> matchBpmToCadence(c.bpm!!, cadenceSpm)?.let { m -> c.track to m } }
        .sortedBy { it.second.relativeError }
        .take(limit)
        .toList()

/**
 * Automix beat-timing check at non-1.0x playback speeds:
 * When Media3 plays at [speed] (pitch = 1.0f), wall-clock time between two song positions scales by `1 / speed`,
 * and effective BPM becomes `bpm * speed`. Returns the wall-clock duration in ms for a [songDeltaMs] beat span.
 */
internal fun automixWallTimeAtSpeed(songDeltaMs: Long, speed: Float): Long {
    val safeSpeed = speed.coerceIn(0.5f, 2.0f)
    return (songDeltaMs / safeSpeed.toDouble()).toLong()
}

/** Adjusts a song's [BeatGrid] effective BPM and beat wall-clock spacing for playback at [speed]. */
internal fun effectiveAutomixBpm(grid: BeatGrid, speed: Float): Double = grid.bpm * speed.coerceIn(0.5f, 2.0f)

/** Live step-sensor controller for Running mode (Riff+ only). */
internal object RunningModeController : SensorEventListener {
    var active by mutableStateOf(false); private set
    var cadenceSpm by mutableStateOf<Double?>(null); private set
    var sensorUnavailable by mutableStateOf(false); private set
    private val tracker = StepCadenceTracker()
    private var sensorManager: SensorManager? = null

    fun hasPermission(context: Context): Boolean =
        Build.VERSION.SDK_INT < 29 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACTIVITY_RECOGNITION) == PackageManager.PERMISSION_GRANTED

    fun start(context: Context): Boolean {
        if (!hasPermission(context)) return false
        val sm = context.applicationContext.getSystemService(SensorManager::class.java)
        val step = sm?.getDefaultSensor(Sensor.TYPE_STEP_DETECTOR)
        if (sm == null || step == null) {
            sensorUnavailable = true
            active = false
            return false
        }
        sensorUnavailable = false
        tracker.reset()
        cadenceSpm = null
        sensorManager = sm
        sm.unregisterListener(this)
        sm.registerListener(this, step, SensorManager.SENSOR_DELAY_NORMAL)
        active = true
        return true
    }

    fun stop() {
        sensorManager?.unregisterListener(this)
        sensorManager = null
        tracker.reset()
        cadenceSpm = null
        active = false
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event?.sensor?.type != Sensor.TYPE_STEP_DETECTOR) return
        cadenceSpm = tracker.onStep(SystemClock.elapsedRealtime())
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}

/** Settings -> Playback tile for Running mode (Riff+ only); asks Physical activity permission only on first turn-on. */
@Composable internal fun RunningModeTile(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var permissionDenied by androidx.compose.runtime.remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            permissionDenied = false
            RunningModeController.start(context)
        } else {
            permissionDenied = true
            RunningModeController.stop()
        }
    }
    fun toggle(on: Boolean) {
        if (!on) {
            permissionDenied = false
            RunningModeController.stop()
            return
        }
        if (RunningModeController.hasPermission(context)) {
            permissionDenied = false
            RunningModeController.start(context)
        } else {
            launcher.launch(Manifest.permission.ACTIVITY_RECOGNITION)
        }
    }
    val active = RunningModeController.active
    val spm = RunningModeController.cadenceSpm
    val subtitle = when {
        permissionDenied -> string(R.string.running_mode_permission_needed)
        RunningModeController.sensorUnavailable -> string(R.string.running_mode_no_sensor)
        active && spm != null -> string(R.string.running_mode_cadence, spm.roundToInt())
        active -> string(R.string.running_mode_waiting)
        else -> string(R.string.running_mode_detail)
    }
    BentoTile(
        modifier.fillMaxWidth().toggleable(active, role = Role.Switch, onValueChange = hapticToggle(::toggle)).testTag("settings_running_mode"),
        lit = active,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(RiffSpace.tight)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                SettingIcon(Icons.AutoMirrored.Rounded.DirectionsRun, active)
                Spacer(Modifier.weight(1f))
                GlassSwitch(active, onCheckedChange = ::toggle)
            }
            BentoTitle(string(R.string.running_mode))
            BentoHelp(subtitle)
        }
    }
}
