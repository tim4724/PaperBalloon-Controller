package games.paperballoon.controller.data

import android.net.Uri
import androidx.annotation.StringRes
import androidx.core.net.toUri
import games.paperballoon.controller.BuildConfig
import games.paperballoon.controller.R

/** Id of the stand-in game used when a launcher subdomain matches no real game. */
const val SYNTHETIC_GAME_ID = "paperballoon"

/** The suite's canonical launcher domain (paperballoon.games links, display fallback). */
const val LAUNCHER_HOST = "paperballoon.games"

/** True when [host] is [domain] itself or any subdomain of it (case-insensitive).
 * The host arrives percent-DECODED from the URI parser, so anything outside the
 * hostname alphabet (an embedded '/', say, from "evil.com%2f.example.com") must
 * never suffix-match — the raw string is what gets loaded. */
fun hostInDomain(host: String?, domain: String): Boolean {
  val h = host?.lowercase() ?: return false
  if (h.any { it !in 'a'..'z' && it !in '0'..'9' && it != '.' && it != '-' }) return false
  val d = domain.lowercase()
  return h == d || h.endsWith(".$d")
}

/**
 * A private/LAN host: an RFC-1918 IPv4 literal (10/8, 172.16/12, 192.168/16), loopback
 * (127/8), link-local (169.254/16), "localhost", or an mDNS ".local" name. Debug builds
 * relax the https-only join/navigation gates for these so a controller served off a dev
 * machine on the local network (http://192.168.x.y:PORT/…) can be scanned and loaded;
 * release builds ignore this entirely — public hosts are never matched here.
 */
fun isPrivateHost(host: String?): Boolean {
  val h = host?.lowercase() ?: return false
  if (h == "localhost" || h.endsWith(".local")) return true
  val octets = h.split(".")
  if (octets.size != 4) return false
  val nums = octets.map { it.toIntOrNull() ?: return false }
  if (nums.any { it !in 0..255 }) return false
  val (a, b) = nums[0] to nums[1]
  return a == 10 ||
    (a == 172 && b in 16..31) ||
    (a == 192 && b == 168) ||
    a == 127 ||
    (a == 169 && b == 254)
}

/** Only a complete, bare room code belongs in a directory request. */
fun originlessCode(raw: String?): String? = raw?.trim()?.takeIf(::validRoomCode)

sealed interface JoinOutcome {
  data class Success(
    val game: Game,
    val roomCode: String,
    val joinUrl: String,
  ) : JoinOutcome

  data class Failure(@param:StringRes val messageRes: Int) : JoinOutcome
}

/**
 * Resolves a scanned/typed value into a controller join target. Never throws.
 *
 * Principle: a trusted host IS the controller. A scanned URL on a game's own domain
 * (or a launcher preview subdomain) loads VERBATIM — we vouch for the host and
 * the https scheme but never presume its path/query layout. The room code is then
 * best-effort ([extractRoomCode]), used only to label and liveness-poll the rejoin
 * card; a URL that hides it still joins fine.
 *
 * An input with no origin of its own — a bare code — names a room but no controller, so
 * it has nothing to resolve here and belongs to the relay directory ([resolveJoin]).
 */
object JoinResolver {

  fun resolve(raw: String?, games: List<Game>, knownRoomCode: String? = null): JoinOutcome {
    val s = raw?.trim().orEmpty()
    if (s.isEmpty()) return JoinOutcome.Failure(R.string.error_empty_code)

    val uri = runCatching { s.toUri() }.getOrNull()
    val host = uri?.host
    val scheme = uri?.scheme?.lowercase()
    if (scheme == null || host.isNullOrEmpty()) {
      return JoinOutcome.Failure(R.string.error_not_paperballoon_room)
    }

    // A game's own domain, or a launcher subdomain (preview/branch deployment). The
    // subdomain prefix names the game when it can ("tinytrack-…"), purely for
    // title/metadata — the scanned URL itself is what gets loaded. The launcher domain
    // itself (and www) is the website: no room lives there.
    val game = games.firstOrNull { g -> g.hosts.any { hostInDomain(host, it) } }
      ?: when {
        hostInDomain(host, LAUNCHER_HOST) &&
          !host.equals(LAUNCHER_HOST, true) && !host.equals("www.$LAUNCHER_HOST", true) ->
          games.firstOrNull { host.lowercase().startsWith(it.id) } ?: launcherGame
        // Debug only: a LAN dev server isn't any known game's host — load it as its
        // own trusted controller so a locally served page can be tested end-to-end.
        BuildConfig.DEBUG && isPrivateHost(host) -> launcherGame
        else -> return JoinOutcome.Failure(R.string.error_not_paperballoon_room)
      }
    // https always; plain http only for a LAN host in debug (see [isPrivateHost]).
    val schemeOk = scheme == "https" ||
      (BuildConfig.DEBUG && scheme == "http" && isPrivateHost(host))
    if (!schemeOk || uri.userInfo != null) {
      return JoinOutcome.Failure(R.string.error_not_paperballoon_room)
    }
    // A directory lookup already identified the room, even for a static controller URL.
    return JoinOutcome.Success(game, knownRoomCode ?: extractRoomCode(uri), s)
  }

  // Best-effort room code: the first room-code-shaped token (Base58, exact length) in a
  // path segment, else a query value. "" when the URL surfaces none — the join still
  // loads; the rejoin card just can't show or liveness-poll the room.
  private fun extractRoomCode(uri: Uri): String {
    uri.pathSegments.firstOrNull(::validRoomCode)?.let { return it }
    // Grouping by name reorders repeated keys and misses percent-encoded names.
    return uri.encodedQuery?.splitToSequence('&')
      ?.map { Uri.decode(it.substringAfter('=', "")) }
      ?.firstOrNull(::validRoomCode).orEmpty()
  }

  // Fallback metadata for trusted deployments without a manifest entry.
  private val launcherGame = Game(
    id = SYNTHETIC_GAME_ID,
    name = "Paper Balloon",
    status = "live",
    accentColor = DefaultAccent,
    art = null,
    controllerBaseUrl = null,
    hosts = emptyList(),
  )
}

/** The suite's room-code shape: exact length, Base58, case-SENSITIVE. */
fun validRoomCode(code: String): Boolean =
  code.length == ROOM_CODE_LENGTH && code.all { it in BASE58 }

internal data class CodeEdit(val shown: String, val submit: String? = null)

/** A complete paste replaces a partial code. Reject other invalid edits whole:
 * filtering or truncating could silently submit a different room. */
internal fun roomCodeEdit(old: String, new: String): CodeEdit? {
  val inserted = new.removePrefix(old).trim()
  if (validRoomCode(inserted)) return CodeEdit(inserted, inserted)
  if (new.length <= ROOM_CODE_LENGTH && new.all { it in BASE58 }) {
    return CodeEdit(new, new.takeIf { it.length == ROOM_CODE_LENGTH })
  }
  val uri = inserted.toUri()
  if (uri.scheme != null && !uri.host.isNullOrEmpty()) return CodeEdit(old, inserted)
  return null
}
