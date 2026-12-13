package games.paperballoon.controller.data

import games.paperballoon.controller.SharedSpec
import games.paperballoon.controller.objects
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class GamesManifestTest {
  private val spec = SharedSpec.load("manifest-parsing")

  @Test fun invalidCatalogsAreRejectedWhole() {
    for (input in spec.objects("reject")) {
      assertNull(input.toString(), GamesManifest.parse(input.toString()))
    }
  }

  @Test fun acceptsWholeNumberDecimals() {
    val game = GamesManifest.parse(spec.getString("wholeNumberDecimal"))?.single()
    assertEquals(8, game?.maxPlayers)
  }

  @Test fun optionalFieldsAreParsedWithoutCoercion() {
    val cases = spec.objects("accept")
    val entries = JSONArray(cases.map { it.getJSONObject("game") })
    val games = requireNotNull(GamesManifest.parse(JSONObject().put("games", entries).toString()))
    assertEquals(cases.size, games.size)
    for ((expected, game) in cases.zip(games)) {
      val hosts = expected.optJSONArray("hosts") ?: JSONArray()
      assertEquals(expected.getJSONObject("game").getString("id"), game.id)
      assertEquals(expected.getString("status"), game.status)
      assertEquals(expected.opt("minPlayers"), game.minPlayers)
      assertEquals(expected.opt("maxPlayers"), game.maxPlayers)
      assertEquals(expected.opt("art"), game.art)
      assertEquals(expected.opt("icon"), game.icon)
      assertEquals(expected.opt("video"), game.video)
      assertEquals(List(hosts.length(), hosts::getString), game.hosts)
    }
  }
}
