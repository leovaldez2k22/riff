package com.musicglass.personal.jellyfin

import com.musicglass.personal.watch.get
import com.musicglass.personal.watch.list
import com.musicglass.personal.watch.string
import java.time.Instant
import java.time.format.DateTimeParseException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/** One programme of a channel. [timer] is the recording planned of it, if there is one. */
internal data class JellyfinProgram(val id: String, val channel: String, val title: String, val startMs: Long, val endMs: Long, val about: String = "", val timer: String? = null) {
    /** How much of it is over at [now], 0 to 1. */
    fun part(now: Long) = if (endMs <= startMs) 0f else ((now - startMs).toFloat() / (endMs - startMs)).coerceIn(0f, 1f)
}
/** A TV channel; [id] carries the server's mark, as a film's does. */
internal data class JellyfinChannel(val id: String, val name: String, val number: String, val picture: Boolean, val now: JellyfinProgram?)
/** A recording to come. */
internal data class JellyfinTimer(val id: String, val title: String, val channel: String, val startMs: Long, val endMs: Long, val running: Boolean)

/** The live TV of a server that has a tuner. Every call blocks and throws only [JellyfinException]. */
internal class JellyfinLive(api: JellyfinApi, account: JellyfinAccount) : JellyfinAsk(api, account) {
    fun channels(): List<JellyfinChannel> = ask("/LiveTv/Channels", "addCurrentProgram" to "true", "enableUserData" to "false", "limit" to "$MOST")["Items"].list.mapNotNull { one ->
        val id = one["Id"].string?.takeIf(ID::matches) ?: return@mapNotNull null
        JellyfinChannel(mark(id), one["Name"].string.orEmpty().take(120), one["ChannelNumber"].string.orEmpty().take(12), one["ImageTags"]["Primary"].string != null, program(one["CurrentProgram"])) }
    /** What [channel] shows from [now] on. */
    fun programs(channel: String, now: Long, limit: Int = 60): List<JellyfinProgram> =
        ask("/LiveTv/Programs", "channelIds" to channel, "minEndDate" to Instant.ofEpochMilli(now).toString(), "sortBy" to "StartDate", "limit" to "$limit", "fields" to "Overview", "enableUserData" to "false")["Items"].list.mapNotNull(::program)
    /** Asks the server to record [program], with the server's own margins before and after. */
    fun record(program: String) { val plan = ask("/LiveTv/Timers/Defaults", "programId" to program) as? JsonObject ?: throw JellyfinException(JellyfinTrouble.Failed); tell("/LiveTv/Timers", plan) }
    fun unrecord(timer: String) = tell("/LiveTv/Timers/$timer", null, "DELETE")
    fun timers(): List<JellyfinTimer> = ask("/LiveTv/Timers")["Items"].list.mapNotNull { JellyfinTimer(it["Id"].string?.takeIf(ID::matches) ?: return@mapNotNull null, it["Name"].string.orEmpty().take(180), it["ChannelName"].string.orEmpty().take(120), time(it["StartDate"].string), time(it["EndDate"].string), it["Status"].string == "InProgress") }.sortedBy { it.startMs }

    /** A channel is always sent in pieces by the server, so a phone can fall behind or pause a little; [profile] says what need not be converted. */
    fun open(channel: String, profile: JsonObject): JellyfinStream {
        val all = playing(channel, profile, "autoOpenLiveStream" to "true", "enableDirectPlay" to "false", "enableDirectStream" to "true"); val source = all["MediaSources"].list.firstOrNull()
        val made = source["TranscodingUrl"].string?.takeIf { it.startsWith("/") } ?: throw JellyfinException(JellyfinTrouble.Failed)
        return JellyfinStream(url + withoutToken(made), true, emptyList(), JellyfinSession(all["PlaySessionId"].string, source["Id"].string, source["LiveStreamId"].string))
    }

    private fun program(item: JsonElement?): JellyfinProgram? { val id = item["Id"].string?.takeIf(ID::matches) ?: return null
        return JellyfinProgram(id, item["ChannelId"].string.orEmpty(), item["Name"].string.orEmpty().take(180), time(item["StartDate"].string), time(item["EndDate"].string), item["Overview"].string.orEmpty().take(2_000), item["TimerId"].string?.takeIf(ID::matches)) }
    private companion object { const val MOST = 1_000 }
}
internal fun time(text: String?): Long = try { if (text == null) 0 else Instant.parse(text).toEpochMilli() } catch (_: DateTimeParseException) { 0 }
