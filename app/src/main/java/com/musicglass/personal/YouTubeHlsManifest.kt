package com.musicglass.personal
import com.metrolist.innertubex.models.response.PlayerResponse.StreamingData.Format
import okhttp3.HttpUrl.Companion.toHttpUrl

/** A live manifest's challenge address as a format, so the solver treats it as it treats a song's. */
internal fun hlsChallengeFormat(challengeUrl: String) = Format(itag = 0, url = challengeUrl, mimeType = "application/x-mpegURL")

/** Asks [players] one after the other until one's answer solves the challenge. One that cannot be fetched is passed over; when none could, its failure counts. */
internal suspend fun solveWithPlayers(players: List<suspend () -> String>, solve: suspend (String) -> String?): String? {
    var failed: Exception? = null; var asked = false
    for (player in players) {
        val url = try { player() } catch (e: IllegalStateException) { if (e is kotlinx.coroutines.CancellationException) throw e; failed = e; continue }
        asked = true; solve(url)?.let { return it }
    }
    if (!asked) failed?.let { throw it }
    return null
}

/** YouTube HLS authentication and n challenges live in the path, before the playlist suffix. */
internal suspend fun prepareYoutubeHlsManifest(raw: String, solveN: suspend (String) -> String?): String {
    val url=raw.toHttpUrl()
    require(url.isHttps && (url.host=="googlevideo.com" || url.host.endsWith(".googlevideo.com")))
    var path=url.encodedPath
    Regex("/n/([^/]+)").find(path)?.let { match ->
        val challenge=match.groupValues[1]
        val solved=solveN(challenge)?.takeIf {it.matches(Regex("[A-Za-z0-9_-]{1,512}"))}
            ?: error("Live manifest challenge could not be solved")
        path=path.replaceRange(match.range,"/n/$solved")
    }
    val token=url.queryParameter("pot")
    if(!token.isNullOrBlank() && !path.contains("/pot/")) {
        require(token.matches(Regex("[A-Za-z0-9_=-]{1,8192}")))
        val suffix=Regex("/(?:file|playlist)/index\\.m3u8$").find(path)?.value.orEmpty()
        path=path.removeSuffix(suffix).trimEnd('/')+"/pot/$token"+suffix
    }
    return url.newBuilder().encodedPath(path).removeAllQueryParameters("pot").build().toString()
}
