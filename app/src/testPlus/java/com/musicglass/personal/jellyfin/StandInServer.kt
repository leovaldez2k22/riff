package com.musicglass.personal.jellyfin

import java.io.Closeable
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

/** One question a [StandInServer] was asked. */
internal class Asked(val method: String, val uri: URI, val headers: Map<String, String>, val body: String) { val path: String get() = uri.path; val query: String? get() = uri.query; val auth get() = headers["authorization"] }
internal class Said(val code: Int, val text: String = "", val location: String? = null)

/** A server for tests, on this computer only: [answer] says what it replies. */
internal class StandInServer(private val answer: (Asked) -> Said) : Closeable {
    private val socket = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
    val url = "http://127.0.0.1:${socket.localPort}"; val asked = CopyOnWriteArrayList<Asked>()
    init { thread(isDaemon = true, name = "jellyfin-stand-in") { while (!socket.isClosed) try { socket.accept().use(::serve) } catch (_: java.io.IOException) { } } }
    private fun serve(client: Socket) {
        client.soTimeout = 3_000; val input = client.getInputStream(); val head = StringBuilder()
        while (!head.endsWith("\r\n\r\n")) { val next = input.read(); if (next < 0 || head.length > 16_384) return; head.append(next.toChar()) }
        val lines = head.trim().lines(); val (method, path) = lines.first().split(" "); val headers = lines.drop(1).associate { it.substringBefore(':').trim().lowercase() to it.substringAfter(':').trim() }
        val question = Asked(method, URI(path), headers, String(input.readNBytes(headers["content-length"]?.toInt() ?: 0))); asked += question
        val said = answer(question); val body = said.text.toByteArray()
        client.getOutputStream().apply { write("HTTP/1.1 ${said.code} Said\r\nContent-Length: ${body.size}\r\nConnection: close\r\n${said.location?.let { "Location: $it\r\n" }.orEmpty()}\r\n".toByteArray()); write(body); flush() }
    }
    override fun close() = socket.close()
}
