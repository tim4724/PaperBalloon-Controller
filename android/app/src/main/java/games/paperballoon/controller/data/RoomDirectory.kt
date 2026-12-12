package games.paperballoon.controller.data

import games.paperballoon.controller.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

// One relay for every game. It doubles as the room→controller directory: a room
// stores the controller-URL template its host declared on create, and the probe
// below hands it back filled in (see the Party-Sockets `url` field).
const val RELAY_BASE = "https://ws.paperballoon.games"

/**
 * How often the rooms on screen are re-checked against the relay. One cadence for both
 * card kinds — a rejoin card and a nearby card make the same promise ("you can enter
 * this"), so they go stale the same way and are refreshed by the same probe.
 */
const val ROOM_POLL_MS = 10_000L

sealed interface RoomLookup {
  /**
   * Room exists. [url] is the host-declared controller-URL template (§6), and the only
   * thing that says where the room lives — it is UNTRUSTED, so resolve it through the
   * manifest allow-list before loading. Null when the display registered none, which
   * leaves nothing to resolve the code with.
   *
   * [clients]/[maxClients] are the room's live occupancy, as declared at create. Both
   * are 0 when the relay omitted them; [isFull] is false in that case rather than
   * guessing, so a relay that doesn't report occupancy never hides a joinable room.
   */
  data class Found(
    val url: String?,
    val clients: Int = 0,
    val maxClients: Int = 0,
  ) : RoomLookup {
    /** The display occupies a slot too, so this is exact, not off by one. */
    val isFull: Boolean get() = maxClients > 0 && clients >= maxClients
  }
  data object NotFound : RoomLookup
  data object Error : RoomLookup
}

object RoomDirectory {
  /** Probe the relay for a room code. Never throws; network failure → [RoomLookup.Error]. */
  suspend fun lookup(code: String): RoomLookup = withContext(Dispatchers.IO) {
    val room = originlessCode(code) ?: return@withContext RoomLookup.NotFound
    val conn = runCatching {
      (URL("$RELAY_BASE/room/$room").openConnection() as HttpURLConnection).apply {
        requestMethod = "GET"
        connectTimeout = 5000
        readTimeout = 5000
      }
    }.getOrElse { return@withContext RoomLookup.Error }
    try {
      when (conn.responseCode) {
        200 -> {
          val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
          RoomLookup.Found(
            // Not optString: that reads a JSON null as the string "null".
            url = (json.opt("url") as? String)?.ifBlank { null },
            clients = json.optInt("clients", 0),
            maxClients = json.optInt("maxClients", 0),
          )
        }
        404 -> RoomLookup.NotFound
        else -> RoomLookup.Error
      }
    } catch (_: Exception) {
      RoomLookup.Error
    } finally {
      conn.disconnect()
    }
  }
}

/** Only bare codes need a directory request. Nearby cards reuse the poll's answer via [resolveLookup]. */
suspend fun resolveJoin(raw: String, games: List<Game>): JoinOutcome {
  val trimmed = raw.trim()
  if (trimmed.isEmpty()) return JoinOutcome.Failure(R.string.error_enter_room_code)
  if (!validRoomCode(trimmed)) return JoinResolver.resolve(trimmed, games)
  return resolveLookup(RoomDirectory.lookup(trimmed), games)
}

/** Validate the display's URL with the same rules as a direct link. */
fun resolveLookup(lookup: RoomLookup, games: List<Game>): JoinOutcome {
  // A full room can still take back a returning player. Only the home cards
  // check capacity before offering a seat. The relay decides on an explicit join.
  return when (lookup) {
    is RoomLookup.Found -> lookup.url?.let { JoinResolver.resolve(it, games) }
      ?: JoinOutcome.Failure(R.string.error_code_unmatched)
    RoomLookup.NotFound -> JoinOutcome.Failure(R.string.error_room_not_found)
    RoomLookup.Error -> JoinOutcome.Failure(R.string.error_server_unreachable)
  }
}
