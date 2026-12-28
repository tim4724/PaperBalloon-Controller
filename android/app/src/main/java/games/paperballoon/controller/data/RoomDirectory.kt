package games.paperballoon.controller.data

import games.paperballoon.controller.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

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
   * The display counts as one client. Missing occupancy counts default to zero.
   */
  data class Found(
    val url: String?,
    val clients: Int = 0,
    val maxClients: Int = 0,
  ) : RoomLookup
  data object NotFound : RoomLookup
  data object Error : RoomLookup

  /** Home offers only live rooms. An unknown capacity does not hide a room. */
  val hasSpace: Boolean get() = this is Found && (maxClients <= 0 || clients < maxClients)
}

object RoomDirectory {
  /** Probe the relay for a room code. Never throws; network failure → [RoomLookup.Error]. */
  suspend fun lookup(code: String): RoomLookup {
    val room = originlessCode(code) ?: return RoomLookup.NotFound
    return withContext(Dispatchers.IO) {
      httpGet<RoomLookup>("$RELAY_BASE/room/$room", connectTimeoutMs = 5_000, notFound = RoomLookup.NotFound) { input, length ->
        readJsonText(input, length)?.let(::parse)
      } ?: RoomLookup.Error
    }
  }

  internal fun parse(text: String): RoomLookup {
    val json = runCatching { JSONObject(text) }.getOrNull() ?: return RoomLookup.Error
    return RoomLookup.Found(
      url = json.optNonBlank("url"),
      clients = json.optPositiveInt("clients") ?: 0,
      maxClients = json.optPositiveInt("maxClients") ?: 0,
    )
  }
}

/** Only bare codes need a directory request. Nearby cards reuse the poll's answer via [resolveLookup]. */
suspend fun resolveJoin(
  raw: String,
  games: List<Game>,
  lookup: suspend (String) -> RoomLookup = RoomDirectory::lookup,
): JoinOutcome {
  val trimmed = raw.trim()
  if (trimmed.isEmpty()) return JoinOutcome.Failure(R.string.error_enter_room_code)
  if (!validRoomCode(trimmed)) return JoinResolver.resolve(trimmed, games)
  return resolveLookup(lookup(trimmed), trimmed, games)
}

/** Validate the display's URL with the same rules as a direct link. */
fun resolveLookup(lookup: RoomLookup, code: String, games: List<Game>): JoinOutcome {
  // A full room can still take back a returning player. Only the home cards
  // check capacity before offering a seat. The relay decides on an explicit join.
  return when (lookup) {
    is RoomLookup.Found -> lookup.url?.let { JoinResolver.resolve(it, games, knownRoomCode = code) }
      ?: JoinOutcome.Failure(R.string.error_code_unmatched)
    RoomLookup.NotFound -> JoinOutcome.Failure(R.string.error_room_not_found)
    RoomLookup.Error -> JoinOutcome.Failure(R.string.error_server_unreachable)
  }
}
