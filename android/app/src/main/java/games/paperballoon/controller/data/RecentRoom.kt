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

  private var room: RecentRoom? = null
  private var savedAt = 0L
  private var inRoom = false

  @Synchronized
  fun remember(game: Game, joinUrl: String, roomCode: String) {
    room = RecentRoom(game, joinUrl, roomCode, title = null, platform = devicePlatform(joinUrl))
    savedAt = System.currentTimeMillis()
  }

  @Synchronized
  fun putTitle(raw: String) {
    val current = room ?: return
    val clean = raw.trim().replace(whitespace, " ").take(MAX_TITLE_LEN)
    if (clean.isNotEmpty()) room = current.copy(title = clean)
  }

  /** A late answer may only update the room it probed. Keep full or unreachable
   * rooms so their card can return when a subsequent probe finds space. */
  @Synchronized
  fun applyLookup(code: String, answer: RoomLookup): RecentRoom? {
    val current = current()?.takeIf { it.roomCode == code } ?: return null
    if (answer == RoomLookup.NotFound) {
      room = null
    } else if (answer is RoomLookup.Found && answer.hasSpace && current.platform == null) {
      answer.url?.let(::devicePlatform)?.let { room = current.copy(platform = it) }
    }
    return room
  }

  @Synchronized
  fun enter() {
    inRoom = true
  }

  @Synchronized
  fun leave() {
    inRoom = false
    savedAt = System.currentTimeMillis()
  }

  @Synchronized
  fun current(): RecentRoom? {
    if (!inRoom && System.currentTimeMillis() - savedAt > TTL_MS) room = null
    return room
  }

  @Synchronized
  fun clear() {
    room = null
  }
}
