package com.musicglass.desktop

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.sql.DriverManager

/**
 * Report P5-05 and F3 step 2 (Task 11.5): each installed build runs against its own compatible data generation, so a
 * candidate that migrates the library never leaves the previous build facing a database it cannot read. The previous
 * generation stays untouched until the candidate has been accepted; rollback points back at it.
 *
 * Layout under [root]: `generations/<id>/library.db` plus `generations/<id>/generation.properties` (schema, source
 * generation, state). Ids are generated here, never taken from a path or the network.
 */
internal class CompatibleDataGenerationStore(val root: File, private val usableSpace: (File) -> Long = { it.usableSpace }) {
    internal data class Generation(val id: String, val directory: File, val schemaVersion: Int, val from: String?, val state: State) {
        val database: File get() = File(directory, DATABASE)
    }
    internal enum class State { Candidate, Accepted, Quarantined }
    internal class InsufficientSpace(val needed: Long, val available: Long) : IOException("INSUFFICIENT_SPACE")
    internal class SnapshotInvalid(reason: String) : IOException(reason)

    private val generations = File(root, "generations")
    init { check(generations.mkdirs() || generations.isDirectory) { "Cannot create data generations" } }

    fun all(): List<Generation> = generations.listFiles().orEmpty().filter { it.isDirectory && ID.matches(it.name) }.mapNotNull(::read).sortedBy { it.id }
    fun find(id: String): Generation? = all().firstOrNull { it.id == id }

    /** Bytes a candidate needs: a copy of the database plus room for its WAL and a migration, with a fixed margin. */
    fun spaceNeeded(source: File): Long = source.length() * 2 + listOf("-wal", "-shm").sumOf { File(source.path + it).length() } + MARGIN_BYTES

    /**
     * A consistent snapshot of [source] (WAL included: `VACUUM INTO` reads through the open log) as a new candidate
     * generation. The source is only read. Fails before writing when free space is short, and removes a snapshot that
     * does not pass `PRAGMA integrity_check`.
     */
    fun prepareCandidate(source: File, sourceGeneration: String?, schemaVersion: Int): Generation {
        require(source.isFile) { "No database to snapshot" }
        val needed = spaceNeeded(source); val available = usableSpace(generations)
        if (available < needed) throw InsufficientSpace(needed, available)
        val id = newId()
        val directory = File(generations, id); check(directory.mkdir()) { "Generation already exists" }
        val target = File(directory, DATABASE)
        try {
            DriverManager.getConnection("jdbc:sqlite:${source.absolutePath}?open_mode=1").use { connection ->
                connection.createStatement().use { it.execute("VACUUM INTO '${target.absolutePath.replace("'", "''")}'") }
            }
            val check = integrity(target)
            if (check != "ok") throw SnapshotInvalid("INTEGRITY_FAILED")
            write(Generation(id, directory, schemaVersion, sourceGeneration, State.Candidate))
            return read(directory)!!
        } catch (error: Exception) {
            directory.deleteRecursively(); throw error
        }
    }

    /** The candidate passed its health check: it becomes the accepted generation. Older ones are kept for cleanup. */
    fun accept(id: String): Generation = transition(id, State.Accepted)
    /** A failed candidate is kept for diagnosis, never reused, and never deleted here. */
    fun quarantine(id: String): Generation = transition(id, State.Quarantined)

    /**
     * Report F3 step 8: removes generations that are neither [keep] nor the newest accepted one. Only call it after the
     * second successful start and with no Riff process holding a file.
     */
    fun cleanup(keep: Set<String>): List<String> {
        val generations = all()
        val newestAccepted = generations.lastOrNull { it.state == State.Accepted }?.id
        val newestQuarantined = generations.lastOrNull { it.state == State.Quarantined }?.id
        // Candidates may still be activating; the newest quarantined generation is kept for diagnosis; older
        // quarantined and superseded accepted generations go. HOST-09: a failed delete is not reported as removed.
        val removed = mutableListOf<String>()
        for (generation in generations) {
            if (generation.id in keep) continue
            val removable = when (generation.state) {
                State.Accepted -> generation.id != newestAccepted
                State.Quarantined -> generation.id != newestQuarantined
                State.Candidate -> false
            }
            if (removable && generation.directory.deleteRecursively()) removed += generation.id
        }
        return removed
    }

    private fun transition(id: String, state: State): Generation {
        val current = find(id) ?: throw IOException("UNKNOWN_GENERATION")
        write(current.copy(state = state)); return find(id)!!
    }

    private fun integrity(database: File): String = DriverManager.getConnection("jdbc:sqlite:${database.absolutePath}").use { connection ->
        connection.createStatement().use { statement -> statement.executeQuery("PRAGMA integrity_check").use { if (it.next()) it.getString(1) else "" } }
    }

    private fun write(generation: Generation) {
        val text = buildString {
            append("version=1\n"); append("schema=${generation.schemaVersion}\n")
            generation.from?.let { append("from=$it\n") }; append("state=${generation.state.name}\n")
        }
        val temporary = File(generation.directory, "generation.properties.tmp")
        temporary.outputStream().use { it.write(text.toByteArray(Charsets.US_ASCII)); it.fd.sync() }
        Files.move(temporary.toPath(), File(generation.directory, PROPERTIES).toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    }

    private fun read(directory: File): Generation? {
        val file = File(directory, PROPERTIES)
        if (!file.isFile || file.length() > 1024) return null
        val fields = file.readLines(Charsets.US_ASCII).mapNotNull { line -> line.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0] to it[1] } }.toMap()
        if (fields["version"] != "1") return null
        val schema = fields["schema"]?.toIntOrNull() ?: return null
        val state = State.entries.firstOrNull { it.name == fields["state"] } ?: return null
        val from = fields["from"]?.takeIf { ID.matches(it) }
        return Generation(directory.name, directory, schema, from, state)
    }

    private fun newId(): String {
        val existing = all().map { it.id }.toSet()
        var number = (existing.maxOfOrNull { it.removePrefix("g").toLong() } ?: 0) + 1
        while ("g%06d".format(number) in existing || File(generations, "g%06d".format(number)).exists()) number++
        return "g%06d".format(number)
    }

    companion object {
        const val DATABASE = "library.db"
        private const val PROPERTIES = "generation.properties"
        private const val MARGIN_BYTES = 64L * 1024 * 1024
        val ID = Regex("g\\d{6}")
    }
}
