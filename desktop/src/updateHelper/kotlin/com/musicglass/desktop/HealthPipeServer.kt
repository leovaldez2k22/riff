package com.musicglass.desktop

import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.WString
import com.sun.jna.ptr.IntByReference
import com.sun.jna.ptr.PointerByReference
import java.io.File
import java.io.IOException

internal sealed interface HealthPipeResult {
    data class Received(val receipt: HealthReceipt) : HealthPipeResult
    data class Failed(val reason: String) : HealthPipeResult
}

/**
 * The helper's half of the health channel (report F3 step 6). Made before the candidate starts: one instance, the
 * first of its name, byte mode, remote clients refused, and a DACL granting only the current user. Overlapped I/O so
 * every wait ends at the deadline or when the candidate exits.
 */
internal class HealthPipeServer private constructor(val name: String, private val pipe: Pointer) : AutoCloseable {
    private val k = HealthPipeNative.kernel32
    /** Clients that connected but were not the launched candidate, each disconnected without a challenge. */
    var rejectedPeers = 0; private set

    companion object {
        fun open(name: String = HealthPipeProtocol.freshName()): HealthPipeServer {
            require(HealthPipeProtocol.validName(name))
            val descriptor = PointerByReference()
            check(HealthPipeNative.advapi32.ConvertStringSecurityDescriptorToSecurityDescriptorW(
                WString("D:P(A;;GA;;;${HealthPipeNative.currentUserSid()})"), 1, descriptor, null)) { "Pipe DACL failed (${Native.getLastError()})" }
            try {
                // SECURITY_ATTRIBUTES on x64: DWORD nLength, pointer descriptor at 8, BOOL inherit at 16.
                val attributes = Memory(24).also { it.clear(); it.setInt(0, 24); it.setPointer(8, descriptor.value); it.setInt(16, 0) }
                val pipe = HealthPipeNative.kernel32.CreateNamedPipeW(WString(name),
                    0x3 /* DUPLEX */ or 0x00080000 /* FIRST_PIPE_INSTANCE */ or 0x40000000 /* OVERLAPPED */,
                    0x8 /* BYTE, WAIT, REJECT_REMOTE_CLIENTS */, 1, 4096, 4096, 0, attributes)
                    ?.takeIf(HealthPipeNative::valid) ?: throw IOException("Health pipe not created (${Native.getLastError()})")
                return HealthPipeServer(name, pipe)
            } finally { HealthPipeNative.kernel32.LocalFree(descriptor.value) }
        }
    }

    private enum class Wait { Done, Timeout, Exited }

    /** Starts one overlapped call and waits for it in short slices; on timeout or exit the call is cancelled. */
    private fun overlapped(deadline: Long, alive: () -> Boolean, start: (Pointer) -> Boolean, transferred: IntByReference = IntByReference()): Wait {
        val event = k.CreateEventW(null, true, false, null)?.takeIf(HealthPipeNative::valid) ?: throw IOException("Event not created")
        val ov = Memory(32).also { it.clear(); it.setPointer(24, event) }
        try {
            if (!start(ov)) {
                when (val error = Native.getLastError()) {
                    535 /* PIPE_CONNECTED */ -> return Wait.Done
                    997 /* IO_PENDING */ -> Unit
                    else -> throw IOException("Pipe call failed ($error)")
                }
                while (true) {
                    val left = deadline - System.currentTimeMillis()
                    if (left <= 0 || !alive()) {
                        k.CancelIoEx(pipe, ov); k.GetOverlappedResult(pipe, ov, transferred, true)
                        return if (left <= 0) Wait.Timeout else Wait.Exited
                    }
                    if (k.WaitForSingleObject(event, minOf(left, 100L).toInt()) == 0) break
                }
            }
            if (!k.GetOverlappedResult(pipe, ov, transferred, false)) throw IOException("Pipe call failed (${Native.getLastError()})")
            return Wait.Done
        } finally { k.CloseHandle(event) }
    }

    /** Waits for [expected] to connect and answer [nonce]. Never logs the nonce. */
    fun await(expected: ProcessIdentity, nonce: String, timeoutMs: Long = HealthCheck.TIMEOUT_MS, alive: () -> Boolean = { true }): HealthPipeResult {
        val deadline = System.currentTimeMillis() + timeoutMs
        fun stopped(wait: Wait) = HealthPipeResult.Failed(if (wait == Wait.Exited) "HEALTH_EXITED" else "HEALTH_TIMEOUT")
        while (true) {
            overlapped(deadline, alive, { ov -> k.ConnectNamedPipe(pipe, ov) }).takeIf { it != Wait.Done }?.let { return stopped(it) }
            val pid = IntByReference()
            val peer = if (k.GetNamedPipeClientProcessId(pipe, pid)) HealthPipeNative.processIdentity(pid.value.toLong()) else null
            if (peer == expected) break
            rejectedPeers++; k.DisconnectNamedPipe(pipe)
        }
        val challenge = HealthPipeProtocol.challenge(nonce).toByteArray(Charsets.US_ASCII)
        val out = Memory(challenge.size.toLong()).also { it.write(0, challenge, 0, challenge.size) }
        overlapped(deadline, alive, { ov -> k.WriteFile(pipe, out, challenge.size, null, ov) }).takeIf { it != Wait.Done }?.let { return stopped(it) }
        val text = StringBuilder()
        val buffer = Memory(HealthPipeProtocol.MAX_MESSAGE_BYTES.toLong())
        while (!text.endsWith("\n\n")) {
            val read = IntByReference()
            val wait = try { overlapped(deadline, alive, { ov -> k.ReadFile(pipe, buffer, HealthPipeProtocol.MAX_MESSAGE_BYTES, null, ov) }, read) }
                catch (_: IOException) { return HealthPipeResult.Failed(if (alive()) "HEALTH_MALFORMED" else "HEALTH_EXITED") }
            if (wait != Wait.Done) return stopped(wait)
            if (read.value == 0) return HealthPipeResult.Failed("HEALTH_MALFORMED")
            text.append(String(buffer.getByteArray(0, read.value), Charsets.US_ASCII))
            if (text.length > HealthPipeProtocol.MAX_MESSAGE_BYTES) return HealthPipeResult.Failed("HEALTH_MALFORMED")
        }
        return HealthPipeProtocol.decode(text.toString())?.let { HealthPipeResult.Received(it) } ?: HealthPipeResult.Failed("HEALTH_MALFORMED")
    }

    override fun close() { k.DisconnectNamedPipe(pipe); k.CloseHandle(pipe) }
}

/**
 * [InstallHelperPorts.launchCandidate] on Windows: makes the pipe, starts [command] with only the pipe's name added,
 * binds the health answer to that process, and stops it on a failed or missing answer so rollback can proceed.
 */
internal class WindowsHealthCandidateLauncher(private val command: List<String>, private val output: File? = null,
    private val timeoutMs: Long = HealthCheck.TIMEOUT_MS) {
    var lastResult: HealthPipeResult? = null; private set
    var lastRejectedPeers = 0; private set

    fun launch(nonce: String): HealthReceipt? = HealthPipeServer.open().use { server ->
        val builder = ProcessBuilder(command + "--riff-health-pipe=${server.name}")
        output?.let { builder.redirectErrorStream(true).redirectOutput(it) } ?: builder.redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD)
        val process = builder.start()
        val identity = HealthPipeNative.processIdentity(process.pid())
        val result = if (identity == null) HealthPipeResult.Failed("HEALTH_EXITED") else server.await(identity, nonce, timeoutMs) { process.isAlive }
        lastResult = result; lastRejectedPeers = server.rejectedPeers
        if (result !is HealthPipeResult.Received) process.destroyForcibly()
        (result as? HealthPipeResult.Received)?.receipt
    }
}
