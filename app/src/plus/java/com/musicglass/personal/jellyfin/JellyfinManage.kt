package com.musicglass.personal.jellyfin

import com.musicglass.personal.watch.get
import com.musicglass.personal.watch.list
import com.musicglass.personal.watch.string
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** How a server is doing. [free] and [used] are of the disk its films and songs are on, in bytes; 0 when it does not say. */
internal data class JellyfinState(val name: String, val version: String, val update: Boolean, val restartNeeded: Boolean, val restarts: Boolean, val free: Long, val used: Long)
/** Someone who uses the server now. [playing] is what they watch or hear. */
internal data class JellyfinGuest(val id: String, val user: String, val app: String, val device: String, val playing: String?, val paused: Boolean, val converted: Boolean, val remote: Boolean)
/** Something the server does by itself from time to time. [part] is how far it is, in percent, while it runs. */
internal data class JellyfinTask(val id: String, val name: String, val about: String, val part: Int?, val failed: Boolean)
/** Someone who may sign in, and what they may do. */
internal data class JellyfinPerson(val id: String, val name: String, val owner: Boolean, val off: Boolean, val downloads: Boolean, val tv: Boolean, val policy: JsonObject)
internal data class JellyfinFolder(val id: String, val name: String, val busy: Boolean)
internal data class JellyfinEvent(val id: String, val what: String, val atMs: Long, val bad: Boolean)
/** What one may be allowed: the server's own names for it. */
internal enum class JellyfinRight(val wire: String) { Off("IsDisabled"), Downloads("EnableContentDownloading"), Tv("EnableLiveTvAccess") }

/** What the owner of a server can see and do from the phone. Every call blocks and throws only [JellyfinException]. */
internal class JellyfinManage(api: JellyfinApi, account: JellyfinAccount) : JellyfinAsk(api, account) {
    fun state(): JellyfinState { val all = ask("/System/Info"); val disks = try { ask("/System/Info/Storage") } catch (e: JellyfinException) { if (e.trouble != JellyfinTrouble.Failed) throw e; null }
        val disk = disks["Libraries"].list.flatMap { it["Folders"].list }.firstOrNull { it["FreeSpace"].long > 0 } ?: disks["ProgramDataFolder"]
        return JellyfinState(all["ServerName"].string.orEmpty(), all["Version"].string.orEmpty(), all["HasUpdateAvailable"].yes, all["HasPendingRestart"].yes, all["CanSelfRestart"].string != "false", disk["FreeSpace"].long.coerceAtLeast(0), disk["UsedSpace"].long.coerceAtLeast(0)) }
    fun guests(): List<JellyfinGuest> = ask("/Sessions", "activeWithinSeconds" to "$RECENT").list.mapNotNull { val now = it["NowPlayingItem"]
        JellyfinGuest(it["Id"].string?.takeIf(ID::matches) ?: return@mapNotNull null, it["UserName"].string.orEmpty(), it["Client"].string.orEmpty(), it["DeviceName"].string.orEmpty(),
            now["Name"].string?.let { name -> listOfNotNull(now["SeriesName"].string, name).joinToString(" · ") }, it["PlayState"]["IsPaused"].yes, it["PlayState"]["PlayMethod"].string == "Transcode", it["SupportsRemoteControl"].yes) }.sortedBy { it.playing == null }
    fun pause(guest: String) = tell("/Sessions/$guest/Playing/PlayPause")
    fun stop(guest: String) = tell("/Sessions/$guest/Playing/Stop")
    fun say(guest: String, text: String, from: String) = tell("/Sessions/$guest/Message", buildJsonObject { put("Header", from); put("Text", text.take(500)); put("TimeoutMs", 8_000) })

    fun folders(): List<JellyfinFolder> = ask("/Library/VirtualFolders").list.mapNotNull { JellyfinFolder(it["ItemId"].string?.takeIf(ID::matches) ?: return@mapNotNull null, it["Name"].string.orEmpty(), it["RefreshStatus"].string.let { s -> s != null && s != "Idle" }) }
    /** Looks for what is new: everywhere, or in one library. */
    fun scan(folder: String? = null) = if (folder == null) tell("/Library/Refresh") else tell("/Items/$folder/Refresh", null, "POST", "recursive" to "true", "imageRefreshMode" to "Default", "metadataRefreshMode" to "Default")

    fun tasks(): List<JellyfinTask> = ask("/ScheduledTasks", "isHidden" to "false").list.mapNotNull { val runs = it["State"].string.let { s -> s == "Running" || s == "Cancelling" }
        JellyfinTask(it["Id"].string?.takeIf(ID::matches) ?: return@mapNotNull null, it["Name"].string.orEmpty(), it["Description"].string.orEmpty(), if (runs) it["CurrentProgressPercentage"].string?.toFloatOrNull()?.toInt() ?: 0 else null, it["LastExecutionResult"]["Status"].string == "Failed") }.sortedBy { it.part == null }
    fun run(task: String) = tell("/ScheduledTasks/Running/$task")
    fun halt(task: String) = tell("/ScheduledTasks/Running/$task", null, "DELETE")

    fun people(): List<JellyfinPerson> = ask("/Users").list.mapNotNull { val may = it["Policy"] as? JsonObject ?: return@mapNotNull null
        JellyfinPerson(it["Id"].string?.takeIf(ID::matches) ?: return@mapNotNull null, it["Name"].string.orEmpty(), may["IsAdministrator"].yes, may[JellyfinRight.Off.wire].yes, may[JellyfinRight.Downloads.wire].yes, may[JellyfinRight.Tv.wire].yes, may) }.sortedBy { it.name.lowercase() }
    /** Changes one thing [person] may do and leaves everything else the server said of them as it was. */
    fun allow(person: JellyfinPerson, right: JellyfinRight, yes: Boolean) = tell("/Users/${person.id}/Policy", JsonObject(person.policy + (right.wire to JsonPrimitive(yes))))
    fun addPerson(name: String, password: String) = tell("/Users/New", buildJsonObject { put("Name", name.trim()); put("Password", password) })

    fun events(limit: Int = 20): List<JellyfinEvent> = ask("/System/ActivityLog/Entries", "limit" to "$limit")["Items"].list.map { JellyfinEvent(it["Id"].string.orEmpty(), it["Name"].string.orEmpty(), time(it["Date"].string), it["Severity"].string.let { s -> s == "Error" || s == "Critical" }) }
    fun restart() = tell("/System/Restart")
    fun shutDown() = tell("/System/Shutdown")

    private val JsonElement?.yes get() = string == "true"
    private val JsonElement?.long get() = string?.toLongOrNull() ?: 0
    private companion object { const val RECENT = 960 }
}
