package games.paperballoon.controller.data

import games.paperballoon.controller.R
import games.paperballoon.controller.SharedSpec
import games.paperballoon.controller.objects
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Runs the shared cases in tests/join-resolver.json — the iOS port runs the same file
 * (JoinResolverTests.swift). Robolectric only for android.net.Uri, which the resolver parses with.
 */
@RunWith(RobolectricTestRunner::class)
class JoinResolverTest {

  private val cases = SharedSpec.load("join-resolver")

  private val games = cases.objects("games").map { g ->
    Game(
      id = g.getString("id"),
      name = g.getString("id"),
      status = "live",
      accentColor = DefaultAccent,
      art = null,
      controllerBaseUrl = null,
      hosts = g.getJSONArray("hosts").let { h -> List(h.length()) { h.getString(it) } },
    )
  }

  @Test
  fun resolve() {
    for (case in cases.objects("resolve")) {
      val input = case.getString("input")
      val outcome = JoinResolver.resolve(input, games)
      if (case.optBoolean("reject")) {
        assertTrue("$input: expected a rejection, got $outcome", outcome is JoinOutcome.Failure)
      } else {
        val success = outcome as? JoinOutcome.Success
          ?: throw AssertionError("$input: expected a join, got $outcome")
        assertEquals(input, case.getString("game"), success.game.id)
        assertEquals(input, case.getString("room"), success.roomCode)
        assertEquals(input, input.trim(), success.joinUrl)
      }
    }
  }

  @Test
  fun roomResponses() {
    for (case in cases.objects("roomResponses")) {
      val expected = if (case.optBoolean("error")) RoomLookup.Error else RoomLookup.Found(
        url = case.opt("url") as? String,
        clients = case.optInt("clients"),
        maxClients = case.optInt("maxClients"),
      )
      assertEquals("$case", expected, RoomDirectory.parse(case.getString("body")))
    }
  }

  @Test
  fun resolveLookup() {
    for (case in cases.objects("resolveLookup")) {
      val l = case.getJSONObject("lookup")
      val lookup = when (val kind = l.getString("kind")) {
        "found" -> RoomLookup.Found(
          url = if (l.isNull("url")) null else l.getString("url"),
          clients = l.optInt("clients"),
          maxClients = l.optInt("maxClients"),
        )
        "notFound" -> RoomLookup.NotFound
        "error" -> RoomLookup.Error
        else -> throw AssertionError("unknown lookup kind $kind")
      }
      if (case.has("hasSpace")) assertEquals("$case", case.getBoolean("hasSpace"), lookup.hasSpace)
      val outcome = resolveLookup(lookup, case.getString("code"), games)
      if (case.has("fail")) {
        val message = when (val fail = case.getString("fail")) {
          "notARoom" -> R.string.error_not_paperballoon_room
          "unmatched" -> R.string.error_code_unmatched
          "notFound" -> R.string.error_room_not_found
          "unreachable" -> R.string.error_server_unreachable
          else -> throw AssertionError("unknown failure $fail")
        }
        assertEquals("$case", JoinOutcome.Failure(message), outcome)
      } else {
        val success = outcome as? JoinOutcome.Success ?: throw AssertionError("$case: expected a join, got $outcome")
        assertEquals("$case", case.getString("game"), success.game.id)
        assertEquals("$case", case.getString("code"), success.roomCode)
        assertEquals("$case", case.getString("url"), success.joinUrl)
      }
    }
  }

  @Test
  fun codeEdits() {
    for (case in cases.objects("codeEdits")) {
      val expected = if (case.optBoolean("reject")) null else CodeEdit(
        case.getString("shown"),
        if (case.has("submit")) case.getString("submit") else null,
      )
      assertEquals("$case", expected, roomCodeEdit(case.getString("old"), case.getString("new")))
    }
  }

  @Test
  fun originlessCode() {
    for (case in cases.objects("originlessCode")) {
      val input = case.getString("input")
      val expected = if (case.isNull("code")) null else case.getString("code")
      assertEquals(input, expected, originlessCode(input))
    }
  }
}
