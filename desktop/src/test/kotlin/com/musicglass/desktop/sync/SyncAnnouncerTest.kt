package com.musicglass.desktop.sync

import com.musicglass.sync.LaptopSync
import com.musicglass.sync.PairedPeer
import com.musicglass.sync.PairedPhones
import com.musicglass.sync.PairingWindow
import com.musicglass.sync.SYNC_VERSION
import com.musicglass.sync.SyncIdentity
import java.io.File
import java.net.InetAddress
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** PLAN.md Task 14.2: `_riff._tcp` DNS-SD announcement, fallback messaging, and native `riff_windows.dll` lifecycle. */
class SyncAnnouncerTest {
    private val emptyPhones = object : PairedPhones {
        override fun find(id: String): PairedPeer? = null
        override fun add(peer: PairedPeer) {}
    }

    @Test fun sanitizesInstanceNamesAndBuildsFallbackMessage() {
        assertEquals("Desk PC", sanitizeMdnsInstanceName("  Desk.PC\n\t "))
        assertEquals("Riff PC", sanitizeMdnsInstanceName("..."))
        val longName = "A".repeat(100)
        assertTrue(sanitizeMdnsInstanceName(longName).toByteArray(Charsets.UTF_8).size <= 63)

        val fallback = announceFailureFallbackText(listOf("192.168.1.20", "100.64.0.9"), 47120)
        assertTrue(fallback.contains("192.168.1.20:47120"))
        assertTrue(fallback.contains("100.64.0.9:47120"))
    }

    @Test fun listenerAnnouncesWhileRunningAndWithdrawsOnStop() {
        val events = mutableListOf<String>()
        val fakeAnnouncer = object : SyncAnnouncer {
            override fun start(name: String, id: String, port: Int): Result<String> {
                events += "start:$name:$id:$port"
                return Result.success(sanitizeMdnsInstanceName(name))
            }
            override fun stop() { events += "stop" }
        }
        val identity = SyncIdentity("laptop-abc", "My.Desk")
        val listener = SyncListener(
            sync = LaptopSync(identity, PairingWindow(), emptyPhones),
            port = 0,
            addressProvider = { listOf(InetAddress.getLoopbackAddress()) },
            announcer = fakeAnnouncer,
            announceIdentity = identity,
        )
        val boundPort = listener.start()
        try {
            val active = assertIs<AnnounceState.Active>(listener.announceState)
            assertEquals("My Desk", active.instanceName)
            assertEquals(boundPort, active.port)
            assertEquals(listOf("start:My.Desk:laptop-abc:$boundPort"), events)
        } finally {
            listener.stop()
        }
        assertEquals(AnnounceState.Stopped, listener.announceState)
        assertEquals("stop", events.last())
    }

    @Test fun announcerFailureLeavesListenerRunningWithFallbackAddressState() {
        val failingAnnouncer = object : SyncAnnouncer {
            override fun start(name: String, id: String, port: Int): Result<String> =
                Result.failure(IllegalStateException("DNS-SD disabled"))
            override fun stop() {}
        }
        val identity = SyncIdentity("laptop-fail", "Desk")
        val listener = SyncListener(
            sync = LaptopSync(identity, PairingWindow(), emptyPhones),
            port = 0,
            addressProvider = { listOf(InetAddress.getLoopbackAddress()) },
            announcer = failingAnnouncer,
            announceIdentity = identity,
        )
        val port = listener.start()
        try {
            assertTrue(listener.isRunning)
            val failed = assertIs<AnnounceState.Failed>(listener.announceState)
            assertEquals(port, failed.port)
            assertTrue(failed.reason.contains("DNS-SD disabled"))
        } finally {
            listener.stop()
        }
        assertEquals(AnnounceState.Stopped, listener.announceState)
    }

    @Test fun windowsAnnouncerPassesVersionAndUnregistersCleanlyWithFakeApi() {
        var registeredVersion: String? = null
        var active = 0
        val fakeApi = object : WindowsSyncAnnouncer.NativeMdnsApi {
            override fun register(instanceName: String, id: String, version: String, displayName: String, port: Int): Result<Long> {
                registeredVersion = version
                active++
                return Result.success(42L)
            }
            override fun unregister(handle: Long): Result<Unit> {
                assertEquals(42L, handle)
                active--
                return Result.success(Unit)
            }
            override fun activeCount(): Int = active
        }
        val announcer = WindowsSyncAnnouncer(fakeApi)
        val name = announcer.start("Desk.Laptop", "id-1", 47120).getOrThrow()
        assertEquals("Desk Laptop", name)
        assertEquals(SYNC_VERSION.toString(), registeredVersion)
        assertEquals(1, fakeApi.activeCount())
        announcer.stop()
        assertEquals(0, fakeApi.activeCount())
    }

    @Test fun nativeRiffWindowsDllRegistersAndUnregistersMdnsCleanly() {
        val dll = File(
            System.getProperty("riff.windows.native.dir")
                ?: System.getProperty("riff.native.dir")
                ?: "build/native",
            "riff_windows.dll",
        )
        if (!dll.isFile) return
        System.setProperty("riff.windows.native.dir", dll.parentFile.absolutePath)
        val before = WindowsSyncAnnouncer.JnaMdnsApi.activeCount()
        assertTrue(before >= 0, "rw_mdns_count must be exported by riff_windows.dll")
        val announcer = WindowsSyncAnnouncer(WindowsSyncAnnouncer.JnaMdnsApi)
        val started = announcer.start("RiffTestNode", "test-mdns-id-1", 47199)
        try {
            assertTrue(started.isSuccess, "Expected Windows DnsServiceRegister to succeed, got: ${started.exceptionOrNull()}")
            assertEquals(before + 1, WindowsSyncAnnouncer.JnaMdnsApi.activeCount())
        } finally {
            announcer.stop()
        }
        assertEquals(before, WindowsSyncAnnouncer.JnaMdnsApi.activeCount())
    }
}
