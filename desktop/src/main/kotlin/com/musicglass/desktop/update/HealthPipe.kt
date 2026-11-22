package com.musicglass.desktop

import com.sun.jna.Library
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.WString
import com.sun.jna.ptr.IntByReference
import com.sun.jna.ptr.LongByReference
import com.sun.jna.ptr.PointerByReference
import java.io.IOException
import java.security.SecureRandom

/*
 * Task 11.5, report F3 step 6 (night of 23 November 2026): the candidate's private health channel. The helper makes a
 * fresh local-only pipe for each candidate launch, readable only by the current user, refuses remote clients, and
 * answers only the process it started (PID and creation time). The 32-byte nonce goes to that peer over the pipe as a
 * challenge; it never appears in a command line, the environment or a log. The pipe name is not a secret.
 * Off by default like the rest of updating: nothing in the shipped app starts a candidate or opens this pipe.
 */

/** Report Phase 5 data contract: what the candidate reports on its private pipe once it is really running. */
internal data class HealthReceipt(val nonce: String, val buildVersion: String, val nativeAbi: Int, val databaseGeneration: String,
    val controllerReady: Boolean, val uiResponsive: Boolean, val storageIntact: Boolean)

/** A process named by PID and its Windows creation time (FILETIME ticks), so a reused PID is never taken for it. */
internal data class ProcessIdentity(val pid: Long, val createdTicks: Long)

internal object HealthPipeProtocol {
    const val MAX_MESSAGE_BYTES = 1024
    private val namePattern = Regex("""\\\\\.\\pipe\\riff-health-[0-9a-f]{32}""")
    private val noncePattern = Regex("[0-9a-f]{64}")
    private val buildPattern = Regex("[0-9A-Za-z.+-]{1,40}")
    private val generationPattern = Regex("g[0-9]{6}")
    private val keys = listOf("nonce", "build", "abi", "data", "storage", "controller", "ui")

    fun freshName(random: SecureRandom = SecureRandom()): String =
        """\\.\pipe\riff-health-""" + ByteArray(16).also(random::nextBytes).joinToString("") { "%02x".format(it) }
    fun validName(name: String) = namePattern.matches(name)

    fun challenge(nonce: String): String { require(noncePattern.matches(nonce)); return "challenge=$nonce\n" }
    fun readChallenge(text: String): String? =
        text.removeSuffix("\n").takeIf { text.endsWith("\n") && it.startsWith("challenge=") }?.removePrefix("challenge=")?.takeIf(noncePattern::matches)

    fun encode(receipt: HealthReceipt): String {
        fun flag(value: Boolean) = if (value) "1" else "0"
        return "nonce=${receipt.nonce}\nbuild=${receipt.buildVersion}\nabi=${receipt.nativeAbi}\ndata=${receipt.databaseGeneration}\n" +
            "storage=${flag(receipt.storageIntact)}\ncontroller=${flag(receipt.controllerReady)}\nui=${flag(receipt.uiResponsive)}\n\n"
    }

    /** Exactly the seven fields in order, each checked; anything else is no receipt. */
    fun decode(text: String): HealthReceipt? {
        if (text.length > MAX_MESSAGE_BYTES || !text.endsWith("\n\n")) return null
        val lines = text.removeSuffix("\n\n").split('\n')
        if (lines.size != keys.size) return null
        val values = lines.mapIndexed { index, line -> if (line.substringBefore('=', "") != keys[index]) return null; line.substringAfter('=') }
        fun flag(value: String) = when (value) { "1" -> true; "0" -> false; else -> null }
        val nonce = values[0].takeIf(noncePattern::matches) ?: return null
        val build = values[1].takeIf(buildPattern::matches) ?: return null
        val abi = values[2].takeIf { it.matches(Regex("[0-9]{1,6}")) }?.toInt() ?: return null
        val data = values[3].takeIf(generationPattern::matches) ?: return null
        return HealthReceipt(nonce, build, abi, data, controllerReady = flag(values[5]) ?: return null,
            uiResponsive = flag(values[6]) ?: return null, storageIntact = flag(values[4]) ?: return null)
    }
}

@Suppress("FunctionName")
internal interface HealthPipeKernel32 : Library {
    fun CreateNamedPipeW(name: WString, openMode: Int, pipeMode: Int, instances: Int, outSize: Int, inSize: Int, timeout: Int, attributes: Pointer?): Pointer?
    fun ConnectNamedPipe(pipe: Pointer, overlapped: Pointer?): Boolean
    fun DisconnectNamedPipe(pipe: Pointer): Boolean
    fun GetNamedPipeClientProcessId(pipe: Pointer, pid: IntByReference): Boolean
    fun CreateEventW(attributes: Pointer?, manualReset: Boolean, initialState: Boolean, name: WString?): Pointer?
    fun WaitForSingleObject(handle: Pointer, milliseconds: Int): Int
    fun GetOverlappedResult(handle: Pointer, overlapped: Pointer, transferred: IntByReference, wait: Boolean): Boolean
    fun CancelIoEx(handle: Pointer, overlapped: Pointer?): Boolean
    fun ReadFile(handle: Pointer, buffer: Pointer, size: Int, read: IntByReference?, overlapped: Pointer?): Boolean
    fun WriteFile(handle: Pointer, buffer: Pointer, size: Int, written: IntByReference?, overlapped: Pointer?): Boolean
    fun CreateFileW(name: WString, access: Int, share: Int, attributes: Pointer?, disposition: Int, flags: Int, template: Pointer?): Pointer?
    fun CloseHandle(handle: Pointer): Boolean
    fun OpenProcess(access: Int, inherit: Boolean, pid: Int): Pointer?
    fun GetProcessTimes(process: Pointer, creation: LongByReference, exit: LongByReference, kernel: LongByReference, user: LongByReference): Boolean
    fun GetCurrentProcess(): Pointer
    fun LocalFree(memory: Pointer): Pointer?
}

@Suppress("FunctionName")
internal interface HealthPipeAdvapi32 : Library {
    fun OpenProcessToken(process: Pointer, access: Int, token: PointerByReference): Boolean
    fun GetTokenInformation(token: Pointer, type: Int, buffer: Pointer?, size: Int, returned: IntByReference): Boolean
    fun ConvertSidToStringSidW(sid: Pointer, text: PointerByReference): Boolean
    fun ConvertStringSecurityDescriptorToSecurityDescriptorW(sddl: WString, revision: Int, descriptor: PointerByReference, size: IntByReference?): Boolean
}

internal object HealthPipeNative {
    val kernel32: HealthPipeKernel32 by lazy { Native.load("kernel32", HealthPipeKernel32::class.java) }
    val advapi32: HealthPipeAdvapi32 by lazy { Native.load("advapi32", HealthPipeAdvapi32::class.java) }
    val INVALID_HANDLE: Pointer = Pointer.createConstant(-1L)
    fun valid(handle: Pointer?) = handle != null && handle != INVALID_HANDLE && Pointer.nativeValue(handle) != 0L

    /** The PID's creation time, or null when the process cannot be opened (gone, or not ours to query). */
    fun processIdentity(pid: Long): ProcessIdentity? {
        val process = kernel32.OpenProcess(0x1000 /* PROCESS_QUERY_LIMITED_INFORMATION */, false, pid.toInt())?.takeIf(::valid) ?: return null
        try {
            val created = LongByReference(); val unused = LongByReference()
            return if (kernel32.GetProcessTimes(process, created, unused, LongByReference(), LongByReference())) ProcessIdentity(pid, created.value) else null
        } finally { kernel32.CloseHandle(process) }
    }

    /** The current user's SID as text, for the pipe's only access entry. */
    fun currentUserSid(): String {
        val token = PointerByReference()
        check(advapi32.OpenProcessToken(kernel32.GetCurrentProcess(), 0x0008 /* TOKEN_QUERY */, token)) { "OpenProcessToken failed (${Native.getLastError()})" }
        try {
            val size = IntByReference()
            advapi32.GetTokenInformation(token.value, 1 /* TokenUser */, null, 0, size)
            check(size.value in 1..4096) { "TokenUser size ${size.value}" }
            val buffer = Memory(size.value.toLong())
            check(advapi32.GetTokenInformation(token.value, 1, buffer, size.value, size)) { "GetTokenInformation failed (${Native.getLastError()})" }
            val text = PointerByReference()
            check(advapi32.ConvertSidToStringSidW(buffer.getPointer(0), text)) { "ConvertSidToStringSid failed (${Native.getLastError()})" }
            try { return text.value.getWideString(0).also { require(it.matches(Regex("S-1-[0-9-]{1,180}"))) } } finally { kernel32.LocalFree(text.value) }
        } finally { kernel32.CloseHandle(token.value) }
    }
}

/**
 * The candidate's half: answers the helper's challenge with this run's facts, once. [facts] is asked only after a
 * well-formed challenge arrived, and the nonce it is given is only echoed back over the pipe.
 */
internal fun reportCandidateHealth(pipeName: String, facts: (nonce: String) -> HealthReceipt) {
    require(HealthPipeProtocol.validName(pipeName)) { "Not a Riff health pipe" }
    val k = HealthPipeNative.kernel32
    // SECURITY_SQOS_PRESENT | SECURITY_IDENTIFICATION: the helper may identify this client but never act as it.
    val pipe = k.CreateFileW(WString(pipeName), 0x80000000.toInt() or 0x40000000, 0, null, 3 /* OPEN_EXISTING */, 0x00100000 or 0x00010000, null)
        ?.takeIf(HealthPipeNative::valid) ?: throw IOException("Health pipe unavailable (${Native.getLastError()})")
    try {
        val buffer = Memory(HealthPipeProtocol.MAX_MESSAGE_BYTES.toLong())
        val text = StringBuilder()
        while (!text.endsWith("\n")) {
            val read = IntByReference()
            if (!k.ReadFile(pipe, buffer, 128, read, null) || read.value == 0) throw IOException("Health challenge ended early")
            text.append(String(buffer.getByteArray(0, read.value), Charsets.US_ASCII))
            if (text.length > 128) throw IOException("Health challenge too long")
        }
        val nonce = HealthPipeProtocol.readChallenge(text.toString()) ?: throw IOException("Malformed health challenge")
        val reply = HealthPipeProtocol.encode(facts(nonce)).toByteArray(Charsets.US_ASCII)
        val out = Memory(reply.size.toLong()).also { it.write(0, reply, 0, reply.size) }
        val written = IntByReference()
        if (!k.WriteFile(pipe, out, reply.size, written, null) || written.value != reply.size) throw IOException("Health reply not sent")
    } finally { k.CloseHandle(pipe) }
}
