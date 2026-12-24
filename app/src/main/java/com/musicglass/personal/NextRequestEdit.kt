package com.musicglass.personal

import io.ktor.client.plugins.api.Send
import io.ktor.client.plugins.api.createClientPlugin
import io.ktor.client.request.setBody
import io.ktor.http.content.TextContent

/** What is asked of YouTube about a video, or for [more] of its comments, as it will be sent instead. */
internal typealias NextRequestEdit = suspend (body: String, more: Boolean) -> String

/**
 * Lets [edit] change what is asked of the ordinary YouTube about a video. Music's own requests are left alone. It is a plugin
 * because InnerTube makes a client of its own from the one it is given: that copy has the plugins, but not what was
 * added to HttpSend afterwards.
 */
internal fun nextRequestPlugin(edit: () -> NextRequestEdit?) = createClientPlugin("RiffNextRequest") {
    on(Send) { request ->
        val change = edit(); val body = request.body as? TextContent
        if (change != null && body != null && request.url.host == "www.youtube.com" && request.url.build().encodedPath == "/youtubei/v1/next")
            request.setBody(TextContent(change(body.text, CONTINUES.containsMatchIn(body.text)), body.contentType))
        proceed(request)
    }
}
private val CONTINUES = Regex("\"continuation\"\\s*:\\s*\"")
