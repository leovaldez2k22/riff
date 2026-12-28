package com.musicglass.personal

import io.ktor.client.request.HttpRequestData
import io.ktor.http.content.TextContent

/** What is asked of YouTube about a video, or for [more] of its comments, as it will be sent instead. */
internal typealias NextRequestEdit = suspend (body: String, more: Boolean) -> String

/**
 * Lets [edit] change what is asked of the ordinary YouTube about a video. Music's own requests are left alone. This happens
 * where requests leave the app and not in a plugin: InnerTube asks for whoever is not signed in with a client of its own
 * (since 0.14.0), which shares this transport with ours but none of our plugins.
 */
@OptIn(io.ktor.utils.io.InternalAPI::class)
internal suspend fun HttpRequestData.editedNext(edit: NextRequestEdit?): HttpRequestData {
    val text = body as? TextContent
    if (edit == null || text == null || url.host != "www.youtube.com" || url.encodedPath != "/youtubei/v1/next") return this
    return HttpRequestData(url, method, headers, TextContent(edit(text.text, CONTINUES.containsMatchIn(text.text)), text.contentType), executionContext, attributes)
}
private val CONTINUES = Regex("\"continuation\"\\s*:\\s*\"")
