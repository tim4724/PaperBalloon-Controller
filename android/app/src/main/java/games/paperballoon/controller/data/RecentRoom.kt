package games.paperballoon.controller.data

/** The rejoin card learns the title from the page and the platform from the first
 * URL that declares it (the join link or the relay's controller template). */
data class RecentRoom(
  val game: Game,
  val joinUrl: String,
  val roomCode: String,
  val title: String?,
  val platform: String?,
)

/** One room per process. Keep it throughout play and for 20 minutes after leaving. */
object RecentRoomStore {
  private const val TTL_MS = 20L * 60 * 1000
  private const val MAX_TITLE_LEN = 64
  private val whitespace = Regex("\\s+")

  // Main-thread only: a caller on the WebView's bridge thread must hop to main first.
  private var room: RecentRoom? = null
  private var savedAt = 0L
  private var inRoom = false

  /** Rooms whose game said they were over. The relay can list a room for a while after
   * that, so home keeps these codes' cards off rather than wait for it. */
  private val endedCodes = mutableSetOf<String>()

  fun remember(game: Game, joinUrl: String, roomCode: String) {
    endedCodes.remove(roomCode)
    room = RecentRoom(game, joinUrl, roomCode, title = null, platform = devicePlatform(joinUrl))
    savedAt = System.currentTimeMillis()
  }

  fun putTitle(raw: String) {
    val current = room ?: return
    val clean = raw.trim().replace(whitespace, " ").take(MAX_TITLE_LEN)
    if (clean.isNotEmpty()) room = current.copy(title = clean)
  }

  /** A late answer may only update the room it probed. Keep full or unreachable
   * rooms so their card can return when a subsequent probe finds space. */
  fun applyLookup(code: String, answer: RoomLookup): RecentRoom? {
    val current = current()?.takeIf { it.roomCode == code } ?: return null
    if (answer == RoomLookup.NotFound) {
      room = null
    } else if (answer is RoomLookup.Found && answer.hasSpace && current.platform == null) {
      answer.url?.let(::devicePlatform)?.let { room = current.copy(platform = it) }
    }
    return room
  }

  fun enter() {
    inRoom = true
  }

  fun leave() {
    inRoom = false
    savedAt = System.currentTimeMillis()
  }

  fun current(): RecentRoom? {
    if (!inRoom && System.currentTimeMillis() - savedAt > TTL_MS) room = null
    return room
  }

  fun clear() {
    room = null
  }

  fun end() {
    room?.roomCode?.takeIf { it.isNotEmpty() }?.let { endedCodes.add(it) }
    room = null
  }

  fun isEnded(code: String): Boolean = code in endedCodes
}
