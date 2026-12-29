package com.musicglass.personal

import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/**
 * The backup on this phone (owner's request, 20 Oct 2026). One file per owner (this phone, signed-out listening,
 * each account) in Documents, in the local data file format, so it stays when Riff is uninstalled. Android gives a
 * new install no access to files an earlier install made, so restoring takes one choice of the folder in the
 * system picker; Riff offers it on the first start of a new install. Not encrypted (owner's choice).
 *
 * The backup is a mirror: each file is rewritten whole, and a file for an owner whose data was deleted here is
 * removed. Restoring only adds, like an import. An account's file is restored when that account is signed in; until
 * then a private copy waits. Downloads' audio, sign-ins and caches are never in it.
 */
internal class LocalBackup(context: Context, private val transfer: LocalDataTransfer, private val io: CoroutineDispatcher,
    private val wallTime: () -> Long, private val event: (String) -> Unit = {},
    /** The folder Riff can write without asking: its own files in Documents. */
    private val shared: () -> BackupFolder,
    /** The folder the user chose in the picker, or null when that access is gone. */
    private val picked: (String) -> BackupFolder?,
    private val pendingDir: File = File(context.applicationContext.filesDir, "backup-pending")) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("local_backup", Context.MODE_PRIVATE)
    private val lock = Mutex()
    var enabled by mutableStateOf(prefs.getBoolean("enabled", true)); private set
    var lastBackupAt by mutableLongStateOf(prefs.getLong("last_at", 0L)); private set
    /** Sections of restored files whose account has not been signed in here yet. */
    var waiting by mutableStateOf(pendingFiles().size); private set

    private fun folder(): BackupFolder = prefs.getString("tree", null)?.let(picked) ?: shared()
    private fun pendingFiles() = pendingDir.listFiles { f -> f.name.endsWith(BACKUP_SUFFIX) }?.toList().orEmpty()

    /** Writes every owner's file. Without [force], at most once in [BACKUP_GAP_MS]. */
    suspend fun backUp(force: Boolean = false): BackupOutcome = withContext(io) {
        lock.withLock {
            if (!enabled) return@withLock BackupOutcome.Off
            if (!force && wallTime() - lastBackupAt in 0 until BACKUP_GAP_MS) return@withLock BackupOutcome.Skipped
            // A new install with nothing in it, not yet offered the earlier backup, writes nothing: its empty files
            // would sit beside the earlier install's and, being newer, be restored in their place (Q18-053).
            if (!prefs.getBoolean("restore_offered", false) && transfer.inventory().sumOf { it.counts.total } == 0)
                return@withLock BackupOutcome.Skipped
            val folder = folder()
            val written = mutableSetOf<String>(); val failedNames = mutableSetOf<String>(); var failed = 0
            for (owner in transfer.inventory()) {
                // The account's opaque key, the same after a reinstall, so its file is found again.
                val name = backupFileName(owner.kind, if (owner.kind == OwnerKind.Provider) exportScopeDigest(app, owner.key) else null)
                if (writeGeneration(folder, name) { sink -> transfer.export(setOf(owner.key), sink) }) written += name
                else { failed++; failedNames += name }
            }
            // Q18-078: copies Android numbered ("riff-backup-phone (1)") while an earlier install's file held the name
            // go once the name itself is written, which the folder the user chose allows. Only a copy that a restore
            // would never use goes: older than the file just written, which holds something.
            val seen = try { folder.list() } catch (_: IOException) { emptyMap() } catch (_: SecurityException) { emptyMap() }
            suspend fun dated(open: () -> java.io.InputStream): Pair<Long, Boolean>? =
                (transfer.open(open) as? ImportOpen.Ready)?.plan?.let { plan -> (plan.exportedAt to (plan.total == 0)).also { transfer.discard(plan) } }
            for ((name, open) in seen) {
                val base = backupBaseName(name) ?: continue
                if (name == base || base !in written) continue
                val mine = seen[base]?.let { dated(it) } ?: continue
                val copy = dated(open) ?: continue
                if (!mine.second && copy.first <= mine.first) try { folder.delete(name) } catch (_: IOException) {} catch (_: SecurityException) {}
            }
            // A mirror: what this install wrote for an owner whose data is gone is removed. A file waiting for its
            // account, one whose export just failed, or one this install never wrote is left alone.
            val waitingNames = pendingFiles().mapTo(HashSet()) { it.name }
            val before = prefs.getStringSet("written", emptySet()).orEmpty()
            (before - written - failedNames - waitingNames).forEach { runCatching { folder.delete(it) }; runCatching { folder.delete(backupStagingName(it)) } }
            val now = wallTime()
            val kept = written + (before intersect failedNames)
            prefs.edit { putStringSet("written", kept); if (failed == 0) putLong("last_at", now) }
            if (failed == 0) lastBackupAt = now
            event("local_backup action=write files=${written.size} failed=$failed")
            if (failed == 0) BackupOutcome.Done(written.size) else BackupOutcome.Failed(failed)
        }
    }

    /**
     * Writes one owner's file without ever leaving it with no complete copy (audit revision, 30 November 2026, High:
     * "an interrupted automatic backup can truncate the last good copy"). The new copy is written whole beside the old
     * one first, under [backupStagingName]; only then is [name] rewritten from it, and the staged copy removed last.
     * Cut short at any moment, the folder still holds a complete file a restore picks: the old [name], or the staged
     * new copy. A cut-short file has no end line, so a restore skips it ([RejectReason.Truncated]).
     */
    private suspend fun writeGeneration(folder: BackupFolder, name: String,
        export: suspend (sink: () -> OutputStream) -> ExportOutcome): Boolean {
        val staged = backupStagingName(name)
        if (export { folder.output(staged) } !is ExportOutcome.Done) {
            // Whatever the failed export left under the staged name is incomplete: it goes, and [name] is untouched.
            try { folder.delete(staged) } catch (_: IOException) {} catch (_: SecurityException) {}
            return false
        }
        val copied = try {
            val files = folder.list()
            val open = files[staged] ?: files.entries.firstOrNull { backupUnnumberedName(it.key) == staged }?.value
                ?: throw IOException("staged copy missing")
            folder.output(name).use { out -> open().use { it.copyTo(out, 1 shl 16) } }
            true
        } catch (error: CancellationException) { throw error } catch (_: Exception) { false }
        // A failed rewrite keeps the complete staged copy, which a restore uses in place of the cut-short [name].
        if (copied) try { folder.delete(staged) } catch (_: IOException) {} catch (_: SecurityException) {}
        return copied
    }

    /**
     * Restores from [folder]: for each owner the newest file. This phone's and signed-out listening's sections are
     * added now, an account's when it is the account signed in; another account's file waits for that account.
     */
    suspend fun restore(folder: BackupFolder, tree: String? = null): RestoreOutcome = withContext(io) {
        lock.withLock {
            if (tree != null) prefs.edit { putString("tree", tree) }
            prefs.edit { putBoolean("restore_offered", true) }
            val files = folder.list().filterKeys { backupBaseName(it) != null }
            if (files.isEmpty()) return@withLock RestoreOutcome(found = 0)
            var restored = 0; var waitingNow = 0; var unreadable = 0; var added = SectionCounts()
            // Two files of one owner (Android numbers a name it cannot reuse): the newest that holds anything is
            // used. Each file is read for its date first; only the chosen one of each owner is opened again.
            class Dated(val base: String, val name: String, val at: Long, val empty: Boolean)
            val unreadableBases = mutableSetOf<String>()
            val dated = files.mapNotNull { (name, open) ->
                when (val opened = transfer.open(open)) {
                    is ImportOpen.Ready -> Dated(backupBaseName(name)!!, name, opened.plan.exportedAt, opened.plan.total == 0)
                        .also { transfer.discard(opened.plan) }
                    else -> { unreadableBases += backupBaseName(name)!!; null }
                }
            }
            // An owner counts as unreadable only when none of its copies reads: a copy cut short by an interrupted
            // backup beside a complete staged one is expected, and the complete one is used.
            unreadable += (unreadableBases - dated.mapTo(HashSet()) { it.base }).size
            val newest = dated.groupBy { it.base }.mapValues { (_, all) -> all.maxWith(compareBy({ !it.empty }, { it.at })).name }
            for ((base, name) in newest) {
                val plan = (transfer.open(files.getValue(name)) as? ImportOpen.Ready)?.plan ?: run { unreadable++; null } ?: continue
                if (plan.sections.any { it.destination == Destination.Other }) {
                    pendingDir.mkdirs(); plan.file.copyTo(File(pendingDir, base), overwrite = true)
                    transfer.discard(plan); waitingNow++; continue
                }
                when (val outcome = transfer.import(plan)) {
                    is ImportOutcome.Finished -> { restored++; added += outcome.report.added }
                    else -> unreadable++
                }
            }
            waiting = pendingFiles().size
            event("local_backup action=restore found=${files.size} restored=$restored waiting=$waitingNow failed=$unreadable")
            RestoreOutcome(files.size, restored, waitingNow, unreadable, added)
        }
    }

    /** Called when the signed-in account changes: a waiting file of that account is restored now. */
    suspend fun restoreWaiting(): Int = withContext(io) {
        lock.withLock {
            var restored = 0
            for (file in pendingFiles()) {
                val opened = transfer.open({ file.inputStream() }) as? ImportOpen.Ready ?: continue
                if (opened.plan.sections.any { it.destination == Destination.Other }) { transfer.discard(opened.plan); continue }
                if (transfer.import(opened.plan) is ImportOutcome.Finished) { file.delete(); restored++ }
            }
            waiting = pendingFiles().size
            if (restored > 0) event("local_backup action=restore_waiting restored=$restored")
            restored
        }
    }

    /** True once, on the first start of an install that holds no data yet: the moment to offer a restore. */
    suspend fun shouldOfferRestore(): Boolean = withContext(io) {
        if (!enabled || prefs.getBoolean("restore_offered", false)) return@withContext false
        // An update over an earlier version keeps its data, however little: nothing to restore (Q18-054).
        val empty = !updatedInPlace() && transfer.inventory().sumOf { it.counts.total } == 0
        if (!empty) prefs.edit { putBoolean("restore_offered", true) }
        empty
    }
    fun restoreDeclined() = prefs.edit { putBoolean("restore_offered", true) }
    private fun updatedInPlace() = runCatching {
        app.packageManager.getPackageInfo(app.packageName, 0).let { it.lastUpdateTime > it.firstInstallTime }
    }.getOrDefault(false)

    /** Off removes the files this install wrote, so nothing it no longer keeps up to date is left behind. */
    suspend fun turnBackup(on: Boolean): Int = withContext(io) {
        lock.withLock {
            prefs.edit { putBoolean("enabled", on) }; enabled = on
            if (on) return@withLock 0
            val folder = folder(); val names = prefs.getStringSet("written", emptySet()).orEmpty()
            val removed = names.count { name ->
                runCatching { folder.delete(backupStagingName(name)) }
                runCatching { folder.delete(name) }.isSuccess
            }
            prefs.edit { remove("written"); remove("last_at") }; lastBackupAt = 0L
            removed
        }
    }

    /**
     * Q18-078: backup files still in the folder once the backup is off: an earlier install's, which Off does not
     * remove on its own. Listed only while the backup is off.
     */
    suspend fun leftovers(): List<String> = withContext(io) {
        if (enabled) return@withContext emptyList()
        try { folder().list().keys.filter { backupBaseName(it) != null }.sorted() } catch (_: IOException) { emptyList() } catch (_: SecurityException) { emptyList() }
    }
    /** Removes [leftovers], when the user says so; never anything that is not a Riff backup file. */
    suspend fun removeLeftovers(): Int = withContext(io) {
        lock.withLock {
            if (enabled) return@withLock 0
            val folder = folder()
            val names = try { folder.list().keys.filter { backupBaseName(it) != null } } catch (_: IOException) { emptyList() } catch (_: SecurityException) { emptyList() }
            names.count { try { folder.delete(it); true } catch (_: IOException) { false } catch (_: SecurityException) { false } }.also { event("local_backup action=remove_leftovers files=$it") }
        }
    }

    /** Where the files are, in the words the phone's Files app uses. */
    val place: String get() = "Documents/${backupFolderName(app.packageName)}"
}

internal sealed interface BackupOutcome {
    data class Done(val files: Int) : BackupOutcome
    data class Failed(val files: Int) : BackupOutcome
    data object Skipped : BackupOutcome
    data object Off : BackupOutcome
}

internal data class RestoreOutcome(val found: Int, val restored: Int = 0, val waiting: Int = 0, val failed: Int = 0,
    val added: SectionCounts = SectionCounts())

/** Changes are backed up when Riff leaves the screen, at most this often; a deletion is backed up at once. */
internal const val BACKUP_GAP_MS = 10 * 60_000L
internal const val BACKUP_SUFFIX = ".jsonl"
private const val BACKUP_PREFIX = "riff-backup-"
private const val BACKUP_MIME = "application/octet-stream"
/** Numbers Riff gives a name Android refuses, far from the (1), (2) Android gives itself. */
private val REFUSED_NUMBERS = 101..104

/** riff-backup-phone, riff-backup-signed-out, riff-backup-account-<16 hex of the account's opaque key>. */
internal fun backupFileName(kind: OwnerKind, accountDigest: String?): String = BACKUP_PREFIX + when (kind) {
    OwnerKind.Device -> "phone"
    OwnerKind.Guest -> "signed-out"
    OwnerKind.Provider -> "account-" + accountDigest.orEmpty().removePrefix("s2_").filter(Char::isLetterOrDigit).take(16)
} + BACKUP_SUFFIX

/** The name without the " (1)" Android adds when it cannot reuse one. */
internal fun backupUnnumberedName(name: String): String = name.replace(Regex("""( \(\d+\))+(?=\.jsonl$)"""), "")

/** Where an owner's new copy is written whole before it replaces [name] (see LocalBackup.writeGeneration). */
internal fun backupStagingName(name: String): String = name.removeSuffix(BACKUP_SUFFIX) + BACKUP_STAGING_MARK + BACKUP_SUFFIX
private const val BACKUP_STAGING_MARK = ".next"

/**
 * The owner's file name: without the " (1)" Android adds when it cannot reuse one, and without the staging mark, so a
 * staged copy is read as one more copy of its owner's file. Null for a file that is not a backup.
 */
internal fun backupBaseName(name: String): String? {
    val base = backupUnnumberedName(name).replace(Regex("""${Regex.escape(BACKUP_STAGING_MARK)}(?=\.jsonl$)"""), "")
    return base.takeIf { it.startsWith(BACKUP_PREFIX) && it.endsWith(BACKUP_SUFFIX) && '/' !in it }
}

/** Each build keeps its own folder, so Riff Preview never writes over Riff's backup. */
internal fun backupFolderName(packageName: String): String =
    packageName.removePrefix("com.musicglass.personal").trimStart('.').let { if (it.isEmpty()) "Riff Backup" else "Riff Backup ($it)" }

/** A folder of backup files: their names, and a way to read, write and remove each. */
internal interface BackupFolder {
    fun list(): Map<String, () -> InputStream>
    fun output(name: String): OutputStream
    fun delete(name: String)
}

/** Riff's own files in Documents/<folder>. A new install cannot see an earlier install's files here. */
internal class MediaStoreBackupFolder(private val resolver: ContentResolver, folderName: String) : BackupFolder {
    private val collection = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
    private val path = "Documents/$folderName/"
    private fun uris(): Map<String, Uri> = buildMap {
        resolver.query(collection, arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME),
            "${MediaStore.MediaColumns.RELATIVE_PATH}=?", arrayOf(path), null)?.use { c ->
            while (c.moveToNext()) put(c.getString(1), ContentUris.withAppendedId(collection, c.getLong(0)))
        }
    }
    override fun list() = uris().mapValues { (_, uri) -> { resolver.openInputStream(uri) ?: throw IOException("unavailable") } }
    /** Riff's own file for [name], also when Android had to number it because an earlier install's file has the name. */
    // Only Android's numbering is ignored here, never the staging mark: [name]'s staged copy is a different file.
    private fun own(name: String) = uris().let { all -> all[name] ?: all.entries.firstOrNull { backupUnnumberedName(it.key) == name }?.value }
    /**
     * Android looks at a file again just after it was written. When Riff removes the file at that moment, Android can keep
     * an entry for it that belongs to nobody: the name is then refused, with a database error, until Android next goes
     * through the whole storage (measured on Android 12, 29 December 2026). A refused name is written under a number instead.
     */
    override fun output(name: String): OutputStream {
        var refused: Exception? = null
        own(name)?.let { uri ->
            try { return write(uri) } catch (error: Exception) { refused = error }
            // Left in the list, its old content could be taken for the new copy.
            runCatching { resolver.delete(uri, null, null) }
            if (own(name) != null) throw IOException("unavailable", refused)
        }
        for (number in listOf(null) + REFUSED_NUMBERS)
            try { return create(if (number == null) name else name.removeSuffix(BACKUP_SUFFIX) + " ($number)" + BACKUP_SUFFIX) }
            catch (error: Exception) { refused = error }
        throw IOException("not created", refused)
    }
    private fun write(uri: Uri) = resolver.openOutputStream(uri, "wt") ?: throw IOException("unavailable")
    private fun create(name: String): OutputStream {
        val uri = resolver.insert(collection, ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name); put(MediaStore.MediaColumns.MIME_TYPE, BACKUP_MIME)
            put(MediaStore.MediaColumns.RELATIVE_PATH, path)
        }) ?: throw IOException("not created")
        return try { write(uri) } catch (error: Exception) { runCatching { resolver.delete(uri, null, null) }; throw error }
    }
    override fun delete(name: String) { own(name)?.let { resolver.delete(it, null, null) } }
}

/** A folder the user chose in the system picker; Riff keeps its permission until it is uninstalled. */
internal class PickedBackupFolder(private val resolver: ContentResolver, private val tree: Uri) : BackupFolder {
    private val parent get() = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
    private fun uris(): Map<String, Uri> = buildMap {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        resolver.query(children, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME),
            null, null, null)?.use { c -> while (c.moveToNext()) put(c.getString(1), DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0))) }
    }
    override fun list() = uris().mapValues { (_, uri) -> { resolver.openInputStream(uri) ?: throw IOException("unavailable") } }
    override fun output(name: String): OutputStream {
        val uri = uris()[name] ?: DocumentsContract.createDocument(resolver, parent, BACKUP_MIME, name) ?: throw IOException("not created")
        return resolver.openOutputStream(uri, "wt") ?: throw IOException("unavailable")
    }
    override fun delete(name: String) { uris()[name]?.let { DocumentsContract.deleteDocument(resolver, it) } }
    companion object {
        /** The picked folder while Riff still holds write access to it. */
        fun reopen(resolver: ContentResolver, tree: String): PickedBackupFolder? {
            val uri = Uri.parse(tree)
            return if (resolver.persistedUriPermissions.any { it.uri == uri && it.isWritePermission }) PickedBackupFolder(resolver, uri) else null
        }
        /** Where the picker opens: Documents/<folder> on the phone's own storage. */
        fun initialUri(folderName: String): Uri =
            DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:Documents/$folderName")
    }
}
