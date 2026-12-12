package games.paperballoon.controller.ui.game

import androidx.core.net.toUri
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class GameNavigationTest {
  @Test
  fun navigationPolicy() {
    val spec = JSONObject(javaClass.getResource("/game-navigation.json")!!.readText())
    val domains = spec.getJSONArray("allowedDomains").let { List(it.length(), it::getString) }
    val cases = spec.getJSONArray("cases")
    for (i in 0 until cases.length()) {
      val case = cases.getJSONObject(i)
      val action = gameNavigation(case.getString("url").toUri(), domains, case.getBoolean("tap"))
      assertEquals("$case", case.getString("action"), action.name.lowercase())
    }
  }
}
