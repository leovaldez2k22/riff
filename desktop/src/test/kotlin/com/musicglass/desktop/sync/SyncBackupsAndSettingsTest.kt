package com.musicglass.desktop.sync

import com.musicglass.data.SqliteLibraryRepository
import com.musicglass.desktop.DesktopCommand
import com.musicglass.desktop.EqMode
import com.musicglass.desktop.EqualizerConfig
import com.musicglass.desktop.HostSnapshot
import com.musicglass.desktop.ShellBackground
import com.musicglass.desktop.automix.BlendMode
import com.musicglass.sync.CopiedSettings
import com.musicglass.sync.FrameLink
import com.musicglass.sync.MemorySyncStore
import com.musicglass.sync.PhoneSync
import com.musicglass.sync.QueuedFrameLink
import com.musicglass.sync.SYNC_PATH
import com.musicglass.sync.SyncFailure
import com.musicglass.sync.SyncIdentity
import com.musicglass.sync.SyncKind
import com.musicglass.sync.SyncPeerHandler
import com.musicglass.sync.SyncRecord
import com.musicglass.sync.SyncSession
import com.musicglass.sync.backupsToKeep
import java.net.InetAddress
import java.net.URI
import java.net.http.HttpClient
import java.net.http.WebSocket
import java.nio.ByteBuffer
import java.time.LocalDate
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionStage
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** PLAN.md Tasks 14.7 & 14.8: dated phone backups (pruning + restore via sync) and one-time settings copy both ways. */
class SyncBackupsAndSettingsTest {
    @get:Rule val folder = TemporaryFolder()

    private fun openLoopbackLink(port: Int): FrameLink {
        val client = HttpClient.newHttpClient()
        lateinit var link: QueuedFrameLink
        val wsRef = arrayOfNulls<WebSocket>(1)
        link = QueuedFrameLink(
            sender = { frame ->
                val ws = wsRef[0] ?: throw SyncFailure.Closed()
                try {
                    ws.sendBinary(ByteBuffer.wrap(frame), true).get(10, TimeUnit.SECONDS)
                } catch (_: Throwable) {
                    throw SyncFailure.Closed()
                }
            },
            closer = {
                wsRef[0]?.let { runCatching { it.sendClose(WebSocket.NORMAL_CLOSURE, "").get(2, TimeUnit.SECONDS) } }
                wsRef[0]?.abort()
            },
        )
        val buffer = java.io.ByteArrayOutputStream()
        val ws = client.newWebSocketBuilder()
            .buildAsync(
                URI("ws://127.0.0.1:$port$SYNC_PATH"),
                object : WebSocket.Listener {
                    override fun onBinary(webSocket: WebSocket, data: ByteBuffer, last: Boolean): CompletionStage<*> {
                        val chunk = ByteArray(data.remaining())
                        data.get(chunk)
                        buffer.write(chunk)
                        if (last) {
                            link.deliver(buffer.toByteArray())
                            buffer.reset()
                        }
                        webSocket.request(1)
                        return CompletableFuture.completedFuture(null)
                    }

                    override fun onClose(webSocket: WebSocket, statusCode: Int, reason: String?): CompletionStage<*> {
                        link.closed()
                        return CompletableFuture.completedFuture(null)
                    }

                    override fun onError(webSocket: WebSocket, error: Throwable?) {
                        link.closed()
                    }
                },
            )
            .get(10, TimeUnit.SECONDS)
        wsRef[0] = ws
        return link
    }

    private fun noopAnnouncer(): SyncAnnouncer = object : SyncAnnouncer {
        override fun start(name: String, id: String, port: Int): Result<String> = Result.success("Desk")
        override fun stop() {}
    }

    private fun awaitCondition(timeoutMs: Long = 5_000L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (predicate()) return
            Thread.sleep(20L)
        }
        assertTrue(predicate(), "Timed out waiting for condition")
    }

    @Test fun datedBackupSchedulePrunesToDailyWeekAndWeeklyMonthAndRestoresClearedPhone() {
        val dir = folder.newFolder("sync-backups")
        val backups = SyncBackups(dir)
        val startDay = LocalDate.of(2026, 10, 1)
        val records = listOf(
            SyncRecord(
                SyncKind.History.key,
                "guest",
                "play-1",
                1_700_000_000_000L,
                "phone-1",
                false,
                """{"t":"play","e":"play-1","id":"yt:abcdefghijk","title":"Restored Song","artist":"Artist","at":1700000000000,"dur":200000}""".toByteArray(),
            ),
            SyncRecord(
                SyncKind.Playlist.key,
                "guest",
                "pl-keep",
                1_700_000_000_000L,
                "phone-1",
                false,
                """{"name":"Road Trip","at":1700000000000,"songs":[{"t":"phone_song","pid":"pl-keep","id":"abcdefghijk","title":"Restored Song","artist":"Artist"}]}""".toByteArray(),
            ),
            SyncRecord(
                SyncKind.NeverPlay.key,
                "guest",
                "song:zzzzzzzzzzz",
                1_700_000_000_000L,
                "phone-1",
                false,
                """{"t":"never_play","key":"zzzzzzzzzzz","artist":false,"name":"Skip Me","at":1700000000000}""".toByteArray(),
            ),
            SyncRecord(
                SyncKind.Setting.key,
                "device",
                SYNC_HISTORY_SETTING_ID,
                1_700_000_000_000L,
                "phone-1",
                false,
                DesktopSyncStore.encodeHistorySetting(true, 365),
            ),
        )
        val writtenDays = (0L..39L).map { startDay.plusDays(it) }
        for (day in writtenDays) {
            backups.writeBackup("phone-1", records, day)
        }
        val today = writtenDays.last()
        val kept = backups.listBackups("phone-1").map { it.date }.toSet()
        assertEquals(backupsToKeep(writtenDays, today), kept)

        // Restore to a completely cleared phone stand-in over a live SyncSession.
        val hostDir = folder.newFolder("restore-host")
        SqliteLibraryRepository(hostDir).use { db ->
            val controller = DesktopWifiSyncController(
                directory = hostDir,
                backups = backups,
                port = 0,
                addressProvider = { listOf(InetAddress.getLoopbackAddress()) },
                announcerFactory = ::noopAnnouncer,
                clock = { 1_700_999_000_000L },
                todayProvider = { today.plusDays(1) },
            )
            controller.syncStore = DesktopSyncStore(db, controller.phones.identity().id, clock = { 1_700_999_000_000L })
            try {
                controller.confirmFirewallAndEnable()
                val port = assertNotNull(controller.state.value.boundPort)
                val code = assertNotNull(controller.openPairing())
                val phoneId = SyncIdentity("phone-1", "Fresh Phone")
                val key = PhoneSync.pair(openLoopbackLink(port), phoneId, code)

                val clearedPhone = MemorySyncStore()
                val link = openLoopbackLink(port)
                val (ch, _) = PhoneSync.connect(link, phoneId, key)
                val session = SyncSession(key.id, ch, link, clearedPhone, object : SyncPeerHandler {})
                val reader = thread { session.run() }
                awaitCondition { controller.activeSession(phoneId.id) != null }

                val count = controller.restoreBackup(phoneId.id, today)
                assertEquals(4, count)

                awaitCondition {
                    clearedPhone.current(SyncKind.History.key, "guest", "play-1") != null &&
                        clearedPhone.current(SyncKind.Playlist.key, "guest", "pl-keep") != null &&
                        clearedPhone.current(SyncKind.NeverPlay.key, "guest", "song:zzzzzzzzzzz") != null &&
                        clearedPhone.current(SyncKind.Setting.key, "device", SYNC_HISTORY_SETTING_ID) != null
                }
                session.close()
                reader.join(3_000)
            } finally {
                controller.close()
            }
        }
    }

    @Test fun copySettingsOnceWorksBothWaysAndSkipsUnknownKeys() {
        // Pure codec check including unknown keys skipped cleanly.
        val snapshot = HostSnapshot(
            shellBackground = ShellBackground.Glow.key,
            crossfadeEnabled = true,
            blendMode = BlendMode.Automix,
            blendLengthMs = 8000,
            equalizerConfig = EqualizerConfig(
                enabled = true,
                mode = EqMode.Manual,
                preset = "Vocal",
                toneX = 2,
                toneY = -1,
                focused = true,
                balance = 0.25f,
                manual = listOf(1f, 2f, 3f, 0f, -1f, -2f, 1.5f),
            ),
        )
        val captured = SyncSettingsCopy.captureFromDesktop(snapshot)
        assertEquals(ShellBackground.Glow.key, captured[CopiedSettings.BACKGROUND])
        val commands = SyncSettingsCopy.commandsForIncoming(
            captured + ("unknown_future_key" to "ignored"),
            HostSnapshot(),
        )
        assertTrue(commands.contains(DesktopCommand.SetShellBackground(ShellBackground.Glow.key)))
        assertTrue(commands.contains(DesktopCommand.SetBlend(BlendMode.Automix, 8000, true)))
        assertTrue(commands.any { it is DesktopCommand.SetEqualizer && it.configuration.preset == "Vocal" && it.configuration.enabled })

        // Wire check both ways over SyncListener + SyncSession.
        val dir = folder.newFolder("copy-wire")
        val receivedOnDesktop = AtomicReference<Map<String, String>?>()
        val desktopLatch = CountDownLatch(1)
        val receivedOnPhone = AtomicReference<Map<String, String>?>()
        val phoneLatch = CountDownLatch(1)
        val controller = DesktopWifiSyncController(
            directory = dir,
            port = 0,
            addressProvider = { listOf(InetAddress.getLoopbackAddress()) },
            announcerFactory = ::noopAnnouncer,
        )
        controller.settingsCopyProvider = { choices -> SyncSettingsCopy.captureFromDesktop(snapshot, choices) }
        controller.onIncomingSettingsCopied = { _, values ->
            receivedOnDesktop.set(values)
            desktopLatch.countDown()
        }
        try {
            controller.confirmFirewallAndEnable()
            val port = assertNotNull(controller.state.value.boundPort)
            val code = assertNotNull(controller.openPairing())
            val phoneId = SyncIdentity("phone-copy", "Pixel")
            val key = PhoneSync.pair(openLoopbackLink(port), phoneId, code)

            val link = openLoopbackLink(port)
            val (ch, _) = PhoneSync.connect(link, phoneId, key)
            val phoneSession = SyncSession(
                key.id,
                ch,
                link,
                store = null,
                handler = object : SyncPeerHandler {
                    override fun onSettingsCopied(values: Map<String, String>) {
                        receivedOnPhone.set(values)
                        phoneLatch.countDown()
                    }
                },
            )
            val reader = thread { phoneSession.run() }
            awaitCondition { controller.activeSession(phoneId.id) != null }

            // Phone -> Desktop (includes an unknown key which CopiedSettings filters out safely)
            phoneSession.copySettings(
                mapOf(
                    CopiedSettings.BACKGROUND to ShellBackground.Nightshade.key,
                    "future_phone_setting" to "yes",
                ),
            )
            assertTrue(desktopLatch.await(5, TimeUnit.SECONDS))
            assertEquals(mapOf(CopiedSettings.BACKGROUND to ShellBackground.Nightshade.key), receivedOnDesktop.get())

            // Desktop -> Phone
            assertTrue(controller.copySettingsToPhone(phoneId.id, setOf(CopiedSettings.BACKGROUND, CopiedSettings.EQUALIZER)))
            assertTrue(phoneLatch.await(5, TimeUnit.SECONDS))
            assertEquals(ShellBackground.Glow.key, receivedOnPhone.get()?.get(CopiedSettings.BACKGROUND))
            assertNotNull(receivedOnPhone.get()?.get(CopiedSettings.EQUALIZER))

            phoneSession.close()
            reader.join(3_000)
        } finally {
            controller.close()
        }
    }

    @Test fun rePairedUpToDatePhoneAndSyncNowEnsureTodaysBackupExists() {
        val hostDir = folder.newFolder("repaired-backup-host")
        val backupDir = folder.newFolder("repaired-backups")
        val today = LocalDate.of(2026, 11, 23)
        SqliteLibraryRepository(hostDir).use { db ->
            val controller = DesktopWifiSyncController(
                directory = hostDir,
                backups = SyncBackups(backupDir),
                port = 0,
                addressProvider = { listOf(InetAddress.getLoopbackAddress()) },
                announcerFactory = ::noopAnnouncer,
                clock = { 1_795_438_000_000L },
                todayProvider = { today },
            )
            val store = DesktopSyncStore(db, controller.phones.identity().id, clock = { 1_795_438_000_000L })
            store.recordChange(
                SyncRecord(
                    SyncKind.History.key,
                    "guest",
                    "play-existing",
                    1_795_437_000_000L,
                    "phone-repaired",
                    false,
                    """{"t":"play","e":"play-existing","id":"yt:abcdefghijk","title":"Existing","artist":"Artist","at":1795437000000,"dur":180000}""".toByteArray(),
                ),
            )
            controller.syncStore = store
            try {
                controller.confirmFirewallAndEnable()
                val port = assertNotNull(controller.state.value.boundPort)
                val code = assertNotNull(controller.openPairing())
                val phoneId = SyncIdentity("phone-repaired", "Phone")
                val key = PhoneSync.pair(openLoopbackLink(port), phoneId, code)

                // Phone connects with 0 new records (already in desktop's change log); today's backup must still be written.
                val link = openLoopbackLink(port)
                val (ch, _) = PhoneSync.connect(link, phoneId, key)
                val session = SyncSession(key.id, ch, link, MemorySyncStore(), object : SyncPeerHandler {})
                val reader = thread { session.run() }
                awaitCondition {
                    controller.state.value.backupsByPhone[phoneId.id].orEmpty().any { it.date == today }
                }

                // Even if backups are removed and Sync now runs with 0 pending changes, syncNow recreates today's backup.
                controller.backups.deletePhoneBackups(phoneId.id)
                assertTrue(controller.backups.listBackups(phoneId.id).isEmpty())
                assertTrue(controller.syncNow(phoneId.id))
                assertTrue(controller.state.value.backupsByPhone[phoneId.id].orEmpty().any { it.date == today })

                session.close()
                reader.join(3_000)
            } finally {
                controller.close()
            }
        }
    }
}
