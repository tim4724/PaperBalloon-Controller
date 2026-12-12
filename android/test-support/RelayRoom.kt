package games.paperballoon.controller.testing

import java.util.UUID
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject

/** The display side of a short-lived real room. Only test APKs include this client. */
class RelayRoom(controllerUrl: String) : AutoCloseable {
  private val events = LinkedBlockingQueue<JSONObject>()
  private val socket = client.newWebSocket(
    Request.Builder().url("wss://ws.paperballoon.games").build(),
    object : WebSocketListener() {
      override fun onMessage(webSocket: WebSocket, text: String) {
        events.add(JSONObject(text))
      }

      override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
        webSocket.close(1000, null)
        events.add(JSONObject().put("type", "closed").put("code", code))
      }

      override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
        events.add(JSONObject().put("type", "error").put("message", t.toString()))
      }
    },
  )
  val code: String

  init {
    val create = JSONObject().put("type", "create")
      .put("clientId", "controller-test-${UUID.randomUUID()}")
      .put("maxClients", 9)
      .put("url", controllerUrl)
    try {
      check(socket.send(create.toString()))
      code = await("created").getString("room")
    } catch (failure: Throwable) {
      socket.cancel()
      throw failure
    }
  }

  fun await(type: String, timeoutSeconds: Long = 15): JSONObject {
    val event = events.poll(timeoutSeconds, TimeUnit.SECONDS) ?: error("No relay $type within ${timeoutSeconds}s")
    check(event.getString("type") == type) { "Expected relay $type, received $event" }
    return event
  }

  /** Wait for the relay's close acknowledgement before submitting an expired code. */
  fun expire() {
    check(socket.send("""{"type":"close_room"}"""))
    check(await("closed").getInt("code") == 4001)
  }

  override fun close() {
    socket.send("""{"type":"close_room"}""")
    socket.close(1000, null)
  }

  private companion object {
    val client = OkHttpClient.Builder().readTimeout(0, TimeUnit.MILLISECONDS).build()
  }
}
