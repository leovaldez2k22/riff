package com.musicglass.personal

import android.content.ContentProvider
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.database.MatrixCursor
import android.database.sqlite.SQLiteConstraintException
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID

/** The backup on this phone (owner's request, 20 Oct 2026): synthetic owners and songs, a folder on disk. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LocalBackupTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val clock = FakeClock()
    private val accountA = "s2_" + "a".repeat(64)
    private val accountB = "s2_" + "b".repeat(64)
    private val store = OfflineMusicStore::class.java.getDeclaredConstructor(Context::class.java).apply { isAccessible = true }.newInstance(context)
    private val opened = mutableListOf<LibraryStateDb>()
    private lateinit var documents: File
    private val prefsFiles = listOf("music_collections", "search_history", "not_interested", "accessibility_display", "speed_dial_pins",
        "local_backup", "offline_settings", "account_scopes", AUDIO_BOOST_PREFS, CROSSFADE_PREFS, DATA_SAVER_PREFS)
    @Before fun folder() { documents = File(context.cacheDir, "documents-${UUID.randomUUID()}").apply { mkdirs() } }
    @After fun close() { opened.forEach { it.close() }; documents.deleteRecursively() }

    /** Documents/Riff Backup as a plain folder: it outlives the "install" that wrote it. */
    private class DiskFolder(private val dir: File) : BackupFolder {
        override fun list() = dir.listFiles().orEmpty().associate { f -> f.name to { f.inputStream() as InputStream } }
        override fun output(name: String): OutputStream = File(dir, name).outputStream()
        override fun delete(name: String) { File(dir, name).delete() }
        fun names() = dir.list().orEmpty().sorted()
    }

    /** One install of Riff. A new one after [uninstall] has nothing but what the folder kept. */
    private inner class Install(var current: CurrentOwner = CurrentOwner(accountA, setOf(accountA))) {
        val db = LibraryStateDb(context, "state-${UUID.randomUUID()}.db").also { opened += it }
        val history = HistoryRepository(db, ScopeEpochs(db).also { it.warm() }, clock::wallTimeMillis, HISTORY_ROW_CAP) { historyRetentionDays(context) }
        val hidden = NotInterestedStore(context)
        val pins = SpeedDialPins(context)
        val transfer = LocalDataTransfer(context, db, history, { store }, { SearchHistory(context, Dispatchers.Unconfined) },
            { hidden }, { current }, Dispatchers.Unconfined, clock::wallTimeMillis, Mutex()) { pins }
        val folder = DiskFolder(documents)
        val backup = LocalBackup(context, transfer, Dispatchers.Unconfined, clock::wallTimeMillis, shared = { folder }, picked = { null },
            pendingDir = File(context.filesDir, "backup-pending-test"))
        private var serial = 0
        fun play(owner: String, n: Int) = assertEquals(StoreOutcome.Done, history.record(HistoryEntry(if (owner == DEVICE_LOCAL_SCOPE_KEY) "local:$n" else "yt:fixture%04d".format(n), "Song $n", "Artist",
            null, clock.wall - 1000L * ++serial, eventId = "e-${owner.hashCode().toUInt()}-$n", durationMs = 200_000), history.ticket(owner)))
        fun plays(owner: String) = history.page(owner, null).entries.map { it.title }.toSet()
    }
    private fun uninstall() {
        prefsFiles.forEach { context.getSharedPreferences(it, Context.MODE_PRIVATE).edit().clear().commit() }
        store.scopes().forEach { store.deleteScope(it) }
        File(context.filesDir, "backup-pending-test").deleteRecursively()
    }
    private fun digest16(key: String) = key.removePrefix("s2_").take(16)

    @Test fun eachOwnerGetsAFileAndANewInstallGetsItAllBackWithOneAccountWaitingForItsSignIn() = runBlocking {
        val first = Install()
        context.getSharedPreferences("accessibility_display", Context.MODE_PRIVATE).edit().putBoolean("reduce_motion", true).commit()
        first.hidden.add(NotInterestedEntry("fixture0031", "Hidden"))
        first.pins.pin(ProviderHomeCard("Pinned", "Show", null, browseId = "MPSPPLtest", kind = CatalogKind.Podcast))
        first.play(DEVICE_LOCAL_SCOPE_KEY, 1); first.play(accountA, 2); first.play(accountB, 3)
        assertEquals(BackupOutcome.Done(3), first.backup.backUp(force = true))
        assertEquals(listOf("riff-backup-account-${digest16(accountA)}.jsonl", "riff-backup-account-${digest16(accountB)}.jsonl", "riff-backup-phone.jsonl"),
            first.folder.names())

        uninstall()
        val second = Install()
        assertTrue("a new install with nothing in it offers the restore", second.backup.shouldOfferRestore())
        val outcome = second.backup.restore(second.folder)
        assertEquals(3, outcome.found); assertEquals(2, outcome.restored); assertEquals(1, outcome.waiting)
        assertEquals(setOf("Song 1"), second.plays(DEVICE_LOCAL_SCOPE_KEY)); assertEquals(setOf("Song 2"), second.plays(accountA))
        assertTrue(second.plays(accountB).isEmpty())
        assertTrue(context.getSharedPreferences("accessibility_display", Context.MODE_PRIVATE).getBoolean("reduce_motion", false))
        assertEquals(listOf("fixture0031"), second.hidden.entries.map { it.key }); assertEquals(listOf("MPSPPLtest"), second.pins.cards.map { it.key() })
        assertFalse("offered once", second.backup.shouldOfferRestore())

        assertEquals("not this account", 0, second.backup.restoreWaiting()); assertEquals(1, second.backup.waiting)
        second.current = CurrentOwner(accountB, setOf(accountB))
        assertEquals(1, second.backup.restoreWaiting()); assertEquals(setOf("Song 3"), second.plays(accountB)); assertEquals(0, second.backup.waiting)
    }

    @Test fun theBackupIsAMirrorButAFileWaitingForItsAccountIsKept() = runBlocking {
        val install = Install()
        install.play(accountA, 1); install.play(accountB, 2)
        install.backup.backUp(force = true)
        install.history.clearCounted(accountB)
        assertEquals(BackupOutcome.Done(2), install.backup.backUp(force = true))
        assertFalse("deleted here, so gone from the backup", "riff-backup-account-${digest16(accountB)}.jsonl" in install.folder.names())

        install.play(accountB, 3); install.backup.backUp(force = true)
        uninstall()
        val again = Install()
        again.backup.restore(again.folder)
        // B has not signed in on this install yet: its data is not here, and its file must survive the next backup.
        again.backup.backUp(force = true)
        assertTrue("riff-backup-account-${digest16(accountB)}.jsonl" in again.folder.names())
    }

    @Test fun ofTwoFilesForOneOwnerTheNewestIsRestored() = runBlocking {
        val old = Install(); old.play(DEVICE_LOCAL_SCOPE_KEY, 1); old.backup.backUp(force = true)
        val first = File(documents, "riff-backup-phone.jsonl").readBytes()
        clock.advance(60_000); old.play(DEVICE_LOCAL_SCOPE_KEY, 2); old.backup.backUp(force = true)
        // Put beside the newer file after it was written: a backup would have removed it (Q18-078).
        File(documents, "riff-backup-phone (1).jsonl").writeBytes(first)
        File(documents, "notes.txt").writeText("not a backup")
        uninstall()
        val fresh = Install()
        assertEquals(2, fresh.backup.restore(fresh.folder).found)
        assertEquals(setOf("Song 1", "Song 2"), fresh.plays(DEVICE_LOCAL_SCOPE_KEY))
    }

    @Test fun changesWaitBetweenBackupsAndTurningItOffRemovesItsFiles() = runBlocking {
        val install = Install(); install.play(accountA, 1)
        assertEquals(BackupOutcome.Done(2), install.backup.backUp())
        assertEquals(BackupOutcome.Skipped, install.backup.backUp())
        clock.advance(BACKUP_GAP_MS); assertEquals(BackupOutcome.Done(2), install.backup.backUp())
        File(documents, "someone-elses.txt").writeText("kept")
        assertEquals(2, install.backup.turnBackup(false))
        assertEquals(listOf("someone-elses.txt"), install.folder.names()); assertEquals(BackupOutcome.Off, install.backup.backUp(force = true))
    }

    @Test fun anInstallWithDataIsNotOfferedARestore() = runBlocking {
        val install = Install(); install.play(DEVICE_LOCAL_SCOPE_KEY, 1)
        assertFalse(install.backup.shouldOfferRestore())
        uninstall(); val empty = Install(); empty.backup.restoreDeclined(); assertFalse(empty.backup.shouldOfferRestore())
    }

    /** Found by the emulator lane (C7): a backup started by a privacy clear removed the copy a waiting import had opened. */
    @Test fun aBackupWrittenWhileAnImportWaitsLeavesTheImportsCopyAlone() = runBlocking {
        val source = Install(); source.play(accountA, 1); source.backup.restoreDeclined()
        val bytes = java.io.ByteArrayOutputStream().also { out -> source.transfer.export(setOf(accountA), { out }) }.toByteArray()
        source.history.clearCounted(accountA)
        val plan = (source.transfer.open({ bytes.inputStream() }) as ImportOpen.Ready).plan
        assertTrue(source.backup.backUp(force = true) is BackupOutcome.Done)
        assertTrue("the import's copy is still there", plan.file.exists())
        assertTrue(source.transfer.import(plan) is ImportOutcome.Finished); assertEquals(setOf("Song 1"), source.plays(accountA))
    }

    /** Q18-053, found on the emulator (C7): the new install's empty file was newer, so it was restored instead. */
    @Test fun anEmptyNewInstallNeverOutrunsTheRealBackup() = runBlocking {
        val old = Install(); old.play(DEVICE_LOCAL_SCOPE_KEY, 1); old.backup.backUp(force = true)
        uninstall()
        val fresh = Install()
        clock.advance(60_000)
        assertEquals("leaving the screen to open the picker", BackupOutcome.Skipped, fresh.backup.backUp(force = true))
        assertEquals(listOf("riff-backup-phone.jsonl"), fresh.folder.names())
        // Had an empty one been written beside it (Android numbers the name), the file with data is still the one used.
        File(documents, "riff-backup-phone.jsonl").renameTo(File(documents, "riff-backup-phone (1).jsonl"))
        fresh.backup.restoreDeclined(); assertTrue(fresh.backup.backUp(force = true) is BackupOutcome.Done)
        assertEquals(2, fresh.folder.names().size)
        assertEquals(1, fresh.backup.restore(fresh.folder).restored)
        assertEquals(setOf("Song 1"), fresh.plays(DEVICE_LOCAL_SCOPE_KEY))
    }

    /** Q18-054, found in C6 on the emulator: rc4 over rc20 that held next to nothing offered a restore. */
    @Test fun anUpdateIsNeverOfferedARestore() = runBlocking {
        val info = org.robolectric.Shadows.shadowOf(context.packageManager).getInternalMutablePackageInfo(context.packageName)
        val first = info.firstInstallTime; val last = info.lastUpdateTime
        try {
            info.firstInstallTime = 1_000L; info.lastUpdateTime = 2_000L
            val updated = Install()
            assertFalse(updated.backup.shouldOfferRestore())
            assertTrue("its backup is not held back either", updated.backup.backUp(force = true) is BackupOutcome.Done)
        } finally { info.firstInstallTime = first; info.lastUpdateTime = last }
    }

    @Test fun namesAndFolders() {
        assertEquals("riff-backup-phone.jsonl", backupFileName(OwnerKind.Device, null))
        assertEquals("riff-backup-signed-out.jsonl", backupFileName(OwnerKind.Guest, null))
        assertEquals("riff-backup-account-aaaaaaaaaaaaaaaa.jsonl", backupFileName(OwnerKind.Provider, accountA))
        assertEquals("riff-backup-phone.jsonl", backupBaseName("riff-backup-phone (12).jsonl"))
        assertNull(backupBaseName("riff-local-data-2026-10-20.jsonl")); assertNull(backupBaseName("riff-backup-phone.txt"))
        assertEquals("Riff Backup", backupFolderName("com.musicglass.personal"))
        assertEquals("Riff Backup (preview)", backupFolderName("com.musicglass.personal.preview"))
    }

    /** Q18-078 (1): a copy Android numbered while an earlier install's file held the name goes once the name is written. */
    @Test fun writingTheNameRemovesTheNumberedCopy() = runBlocking {
        val install = Install(); install.play(DEVICE_LOCAL_SCOPE_KEY, 1)
        install.backup.backUp(force = true)
        File(documents, "riff-backup-phone.jsonl").renameTo(File(documents, "riff-backup-phone (1).jsonl"))
        File(documents, "riff-backup-account-0123456789abcdef (1).jsonl").writeText("no file of that name here: kept")
        clock.advance(BACKUP_GAP_MS); install.play(DEVICE_LOCAL_SCOPE_KEY, 2)
        assertTrue(install.backup.backUp(force = true) is BackupOutcome.Done)
        val names = install.folder.names()
        assertTrue(names.toString(), "riff-backup-phone.jsonl" in names && "riff-backup-phone (1).jsonl" !in names)
        assertTrue(names.toString(), "riff-backup-account-0123456789abcdef (1).jsonl" in names)
    }

    /** Q18-078 (3): Off removes what it wrote; an earlier install's files are offered, and removed only when asked. */
    @Test fun offOffersTheEarlierInstallsFilesAndRemovesOnlyBackups() = runBlocking {
        val install = Install(); install.play(accountA, 1)
        assertTrue("nothing to offer while on", install.backup.leftovers().isEmpty())
        install.backup.backUp(force = true)
        File(documents, "riff-backup-account-0123456789abcdef.jsonl").writeText("earlier install")
        File(documents, "someone-elses.txt").writeText("kept")
        assertEquals(0, install.backup.removeLeftovers())
        install.backup.turnBackup(false)
        assertEquals(listOf("riff-backup-account-0123456789abcdef.jsonl"), install.backup.leftovers())
        assertEquals(1, install.backup.removeLeftovers())
        assertEquals(listOf("someone-elses.txt"), install.folder.names())
    }

    /** Q18-078 (2): after a restore the open Settings show what it stored, without a restart. */
    @Test fun aRestoredSettingShowsAtOnce() {
        val settings = AccessibilitySettings(context)
        settings.updateReduceMotion(false)
        context.getSharedPreferences("accessibility_display", Context.MODE_PRIVATE).edit().putBoolean("reduce_motion", true).commit()
        assertFalse(settings.reduceMotion)
        readAgainAfterRestore(context, settings)
        assertTrue(settings.reduceMotion)
    }

    /**
     * Audit revision, 30 November 2026 (High): the phone dies halfway through rewriting an owner's file. The folder
     * still holds a complete copy (the staged one), a new install restores everything from it, and reports no failure.
     */
    @Test fun aRewriteCutShortStillLeavesACompleteCopyThatIsRestored() = runBlocking {
        var cutShort: String? = null
        val dyingFolder = object : BackupFolder {
            override fun list() = documents.listFiles().orEmpty().associate { f -> f.name to { f.inputStream() as InputStream } }
            override fun output(name: String): OutputStream {
                val out = File(documents, name).outputStream()
                if (name != cutShort) return out
                // Truncated on open, a few bytes land, then the phone dies.
                return object : OutputStream() {
                    var bytes = 0
                    override fun write(b: Int) { if (++bytes > 40) { out.close(); throw java.io.IOException("process killed") }; out.write(b) }
                    override fun close() = out.close()
                }
            }
            override fun delete(name: String) { File(documents, name).delete() }
        }
        val install = Install()
        val backup = LocalBackup(context, install.transfer, Dispatchers.Unconfined, clock::wallTimeMillis, shared = { dyingFolder }, picked = { null },
            pendingDir = File(context.filesDir, "backup-pending-test"))
        install.play(DEVICE_LOCAL_SCOPE_KEY, 1)
        assertEquals(BackupOutcome.Done(1), backup.backUp(force = true))
        assertEquals("a finished backup leaves no staged copy", listOf("riff-backup-phone.jsonl"), install.folder.names())

        clock.advance(60_000); install.play(DEVICE_LOCAL_SCOPE_KEY, 2)
        cutShort = "riff-backup-phone.jsonl"
        assertEquals(BackupOutcome.Failed(1), backup.backUp(force = true))
        assertEquals(listOf("riff-backup-phone.jsonl", backupStagingName("riff-backup-phone.jsonl")), install.folder.names())
        assertTrue("the real file was cut short", File(documents, "riff-backup-phone.jsonl").length() <= 40)

        uninstall()
        val fresh = Install()
        val outcome = fresh.backup.restore(fresh.folder)
        assertEquals(1, outcome.restored); assertEquals("the cut-short copy is not reported as a failure", 0, outcome.failed)
        assertEquals(setOf("Song 1", "Song 2"), fresh.plays(DEVICE_LOCAL_SCOPE_KEY))
    }

    @Test fun aStagedCopyIsReadAsOneMoreCopyOfItsOwnersFile() {
        assertEquals("riff-backup-phone.next.jsonl", backupStagingName("riff-backup-phone.jsonl"))
        assertEquals("riff-backup-phone.jsonl", backupBaseName("riff-backup-phone.next.jsonl"))
        assertEquals("riff-backup-phone.jsonl", backupBaseName("riff-backup-phone.next (1).jsonl"))
        assertEquals("riff-backup-phone.next.jsonl", backupUnnumberedName("riff-backup-phone.next (1).jsonl"))
        assertEquals(null, backupBaseName("notes.next.txt"))
    }

    /** M3 H6: a transient export failure for one owner must keep that owner's last good backup file on disk. */
    @Test fun aFailedExportKeepsThatOwnersLastGoodBackupFile() = runBlocking {
        var failFor: String? = null
        val flakyFolder = object : BackupFolder {
            override fun list() = documents.listFiles().orEmpty().associate { f -> f.name to { f.inputStream() as InputStream } }
            override fun output(name: String): OutputStream {
                if (name == failFor) throw java.io.IOException("simulated transient I/O error")
                return File(documents, name).outputStream()
            }
            override fun delete(name: String) { File(documents, name).delete() }
        }
        val install = Install()
        val backup = LocalBackup(context, install.transfer, Dispatchers.Unconfined, clock::wallTimeMillis, shared = { flakyFolder }, picked = { null },
            pendingDir = File(context.filesDir, "backup-pending-test"))
        install.play(accountA, 1); install.play(accountB, 2)
        assertEquals(BackupOutcome.Done(3), backup.backUp(force = true))
        val accountBFile = "riff-backup-account-${digest16(accountB)}.jsonl"
        val original = File(documents, accountBFile).readText()
        assertTrue(original.isNotEmpty())

        failFor = accountBFile
        assertEquals(BackupOutcome.Failed(1), backup.backUp(force = true))
        assertTrue("last good backup file must not be deleted on failed export", File(documents, accountBFile).exists())
        assertEquals(original, File(documents, accountBFile).readText())
    }

    /** Android's media store as far as the backup uses it. A name in [blocked] is refused as by an entry that belongs to nobody. */
    class MediaEntries : ContentProvider() {
        val names = LinkedHashMap<Long, String>(); val blocked = mutableSetOf<String>(); val lost = mutableSetOf<String>(); private var next = 1L
        fun file(id: Long) = File(context!!.cacheDir, "media-entry-$id")
        fun text(name: String) = file(names.entries.single { it.value == name }.key).readText()
        override fun onCreate() = true
        override fun query(uri: Uri, projection: Array<String>?, selection: String?, args: Array<String>?, sort: String?) =
            MatrixCursor(arrayOf("_id", "_display_name")).apply { names.forEach { (id, name) -> addRow(arrayOf<Any>(id, name)) } }
        override fun insert(uri: Uri, values: ContentValues?): Uri {
            val name = values!!.getAsString("_display_name")
            if (name in blocked) throw SQLiteConstraintException("UNIQUE constraint failed: files._data")
            names[next] = name; file(next).writeText("")
            return ContentUris.withAppendedId(uri, next++)
        }
        override fun delete(uri: Uri, selection: String?, args: Array<String>?) = ContentUris.parseId(uri).let { file(it).delete(); if (names.remove(it) == null) 0 else 1 }
        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
            val id = ContentUris.parseId(uri); if (names[id] in lost) throw SecurityException("no access")
            return ParcelFileDescriptor.open(file(id), ParcelFileDescriptor.parseMode(mode))
        }
        override fun getType(uri: Uri) = null
        override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<String>?) = 0
    }
    private fun media() = Robolectric.buildContentProvider(MediaEntries::class.java).create(MediaStore.AUTHORITY).get()

    /** 29 December 2026: an entry Android left behind for a removed file refused the name, and with it every backup after it. */
    @Test fun aNameAndroidRefusesIsWrittenUnderANumber() = runBlocking {
        val media = media(); val install = Install(); install.play(accountA, 1)
        val backup = LocalBackup(context, install.transfer, Dispatchers.Unconfined, clock::wallTimeMillis, picked = { null },
            shared = { MediaStoreBackupFolder(context.contentResolver, "Riff Backup") }, pendingDir = File(context.filesDir, "backup-pending-test"))
        assertEquals(BackupOutcome.Done(2), backup.backUp(force = true))
        // The staged copy's name first, then the file's own name as well.
        media.blocked += "riff-backup-phone.next.jsonl"
        assertEquals(BackupOutcome.Done(2), backup.backUp(force = true))
        assertEquals(2, media.names.size)
        media.names.entries.removeIf { it.value == "riff-backup-phone.jsonl" }; media.blocked += "riff-backup-phone.jsonl"
        assertEquals(BackupOutcome.Done(2), backup.backUp(force = true))
        assertTrue(media.text("riff-backup-phone (101).jsonl").trimEnd().lines().last().contains("\"end\""))
        // The name is free again: the next backups go on, and no copy is left beside the files.
        media.blocked.clear()
        assertEquals(BackupOutcome.Done(2), backup.backUp(force = true))
        assertEquals(2, media.names.size)
        assertEquals(2, backup.turnBackup(false)); assertTrue(media.names.isEmpty())
    }

    /** Riff may no longer write a file it made: a fresh one takes its place, and the old content is never read as the new. */
    @Test fun aFileRiffLostIsReplacedAndNothingEscapesWhenEveryNameIsRefused() = runBlocking {
        val media = media(); val folder = MediaStoreBackupFolder(context.contentResolver, "Riff Backup"); val name = "riff-backup-phone.jsonl"
        folder.output(name).use { it.write("old".toByteArray()) }
        media.lost += name
        folder.output(name).use { it.write("new".toByteArray()) }
        assertEquals("new", folder.list().values.single()().use { it.readBytes().decodeToString() })

        val install = Install(); install.play(DEVICE_LOCAL_SCOPE_KEY, 1); media.names.clear(); media.lost.clear()
        val backup = LocalBackup(context, install.transfer, Dispatchers.Unconfined, clock::wallTimeMillis, picked = { null }, shared = { folder },
            pendingDir = File(context.filesDir, "backup-pending-test"))
        media.blocked += name; (101..104).forEach { media.blocked += "riff-backup-phone ($it).jsonl" }
        // The staged copy goes well, the file itself does not: a failed backup, not a crash, and the staged copy stays.
        assertEquals(BackupOutcome.Failed(1), backup.backUp(force = true))
        assertEquals(listOf("riff-backup-phone.next.jsonl"), media.names.values.toList())
    }
}
