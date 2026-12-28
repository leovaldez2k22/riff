package com.musicglass.personal

import android.content.Context
import android.util.Log
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** 1.0: Sing's model is more than half of what Riff would weigh, so it is fetched when Sing is first used. */
internal val SING_MODEL = ReleaseAsset("spleeter-2stems.onnx", 78_610_631L,
    // A release of its own, that stays when Riff's own releases move on.
    "https://github.com/leovaldez2k22/riff/releases/download/models-1/spleeter-2stems.onnx",
    "6fab07d704beb79a562f4f2244583400a688d34606e3108a8d6ff05a1640e4ce")

internal data class SingFetch(val part: Float, val failure: InstallFailure? = null) { val running get() = failure == null }

/** The model on the phone: fetched once, checked against its SHA-256, and gone when the user deletes it. */
internal class SingModelFile(private val folder: File, private val asset: ReleaseAsset = SING_MODEL, private val free: () -> Long = { folder.usableSpace }) {
    private val file = File(folder, asset.name)
    /** The checked model, or null. It gets its name only after the check, so its length is enough here. */
    fun kept(): File? = file.takeIf { it.isFile && it.length() == asset.bytes }
    fun delete() { file.delete(); changed.value++ }
    /** Bumped when the model comes or goes. */
    val changed = MutableStateFlow(0)

    suspend fun fetch(from: suspend (ReleaseAsset, File, (Long) -> Unit) -> InstallFailure?, progress: (Float) -> Unit): InstallFailure? {
        if (kept() != null) return null
        folder.mkdirs(); val half = File(folder, "${asset.name}.part"); half.delete()
        if (free() < asset.bytes + SPARE_BYTES) return InstallFailure.NoSpace
        try { from(asset, half) { got -> progress(got.toFloat() / asset.bytes) }?.let { return it }
            if (!half.renameTo(file)) return InstallFailure.NoSpace; changed.value++; return null
        } finally { half.delete() }
    }

    companion object {
        private const val SPARE_BYTES = 50L * 1024 * 1024
        @Volatile private var shared: SingModelFile? = null
        fun get(context: Context): SingModelFile = shared ?: synchronized(this) { shared ?: SingModelFile(File(context.applicationContext.noBackupFilesDir, "sing-model")).also { shared = it } }
    }
}

/** The one fetch at a time; it goes on when the panel closes. */
internal object SingModelWork {
    val state = MutableStateFlow<SingFetch?>(null)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    @Synchronized fun start(context: Context) {
        if (state.value?.running == true) return
        val model = SingModelFile.get(context); val http = AppContainer.get(context).runtime.httpCalls; state.value = SingFetch(0f)
        job = scope.launch {
            val failure = try { model.fetch({ asset, to, got -> ApkTransfer(http).fetch(asset, to, got) }) { state.value = SingFetch(it) } }
                catch (e: CancellationException) { state.value = null; throw e } catch (e: Exception) { Log.w("RiffSing", "model", e); InstallFailure.Unreachable }
            state.value = failure?.let { SingFetch(0f, it) }
        }
    }
    @Synchronized fun cancel() { job?.cancel(); job = null }
}
