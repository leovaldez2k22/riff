package com.musicglass.personal

import kotlinx.serialization.json.*

/** Public timed-lyrics metadata uses the native music identity and no account fields. */
internal fun youtubeTimedLyricsBody(browseId: String, language: String, region: String): JsonObject {
    require(browseId.startsWith("MPLY"))
    return buildJsonObject {
        put("browseId", browseId)
        putJsonObject("context") { putJsonObject("client") {
            put("clientName", "ANDROID_MUSIC"); put("clientVersion", "7.21.50")
            put("hl", language); put("gl", region)
        } }
    }
}

/** What a channel has under "Live", from YouTube itself: the list alone, as its page has it. */
internal fun channelStreamsBody(channelId: String): JsonObject = buildJsonObject {
    put("browseId", channelId); put("params", "EgdzdHJlYW1z8gYECgJ6AA%3D%3D")
    putJsonObject("context") { putJsonObject("client") { put("clientName", "WEB"); put("clientVersion", "2.20251201.00.00"); put("hl", "en"); put("gl", "US") } }
}
