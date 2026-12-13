package games.paperballoon.controller.ui.game

import androidx.core.net.toUri
import games.paperballoon.controller.SharedSpec
import games.paperballoon.controller.objects
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class GameNavigationTest {
  @Test
  fun navigationPolicy() {
    val spec = SharedSpec.load("game-navigation")
    val domains = spec.getJSONArray("allowedDomains").let { List(it.length(), it::getString) }
    for (case in spec.objects("cases")) {
      val action = gameNavigation(case.getString("url").toUri(), domains, case.getBoolean("tap"))
      assertEquals("$case", case.getString("action"), action.name.lowercase())
    }
  }
}
