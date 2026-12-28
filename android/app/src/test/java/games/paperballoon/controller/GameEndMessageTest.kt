package games.paperballoon.controller

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class GameEndMessageTest {
  @Test fun sessionEndBanners() {
    val banners = mapOf(
      "lost" to R.string.game_end_room_lost,
      "notFound" to R.string.game_end_room_not_found,
      "full" to R.string.game_end_room_full,
      "replaced" to R.string.game_end_replaced,
      "ended" to R.string.game_end_generic,
    )
    for (case in SharedSpec.load("game-end").objects("cases")) {
      val reason = if (case.isNull("reason")) null else case.getString("reason")
      assertEquals("$case", banners.getValue(case.getString("banner")), gameEndMessage(reason))
    }
  }
}
