package games.paperballoon.controller

import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketException
import kotlin.concurrent.thread

/** Serves one document to the device's real WebView, with optional HTTP 503 responses. */
internal class LoopbackPage(path: String, html: String, @Volatile var available: Boolean = true) : AutoCloseable {
  private val server = ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"))
  val url = "http://127.0.0.1:${server.localPort}$path"

  init {
    thread(isDaemon = true, name = "test-page") {
      while (!server.isClosed) {
        val socket = try { server.accept() } catch (_: SocketException) { break }
        try {
          socket.use {
            it.soTimeout = 5_000
            val reader = it.getInputStream().bufferedReader()
            val document = reader.readLine()?.startsWith("GET $path ") == true
            while (!reader.readLine().isNullOrEmpty()) { /* drain headers */ }
            val status = when {
              !document -> "404 Not Found"
              available -> "200 OK"
              else -> "503 Service Unavailable"
            }
            val body = (if (status == "200 OK") html else "<title>Failed document</title><p>Failed document</p>").toByteArray()
            val out = it.getOutputStream()
            out.write(("HTTP/1.1 $status\r\nContent-Type: text/html; charset=utf-8\r\nCache-Control: no-store\r\n" +
              "Content-Length: ${body.size}\r\nConnection: close\r\n\r\n").toByteArray())
            out.write(body)
          }
        } catch (_: IOException) {
          // A WebView can abandon a speculative connection before sending a request.
        }
      }
    }
  }

  override fun close() = server.close()
}
