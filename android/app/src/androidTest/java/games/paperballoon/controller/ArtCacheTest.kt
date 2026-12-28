package games.paperballoon.controller

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import games.paperballoon.controller.data.GamesManifest
import games.paperballoon.controller.ui.components.ArtCache
import games.paperballoon.controller.ui.components.decodeScaled
import games.paperballoon.controller.ui.components.posterWidth
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ArtCacheTest {
  @Test fun squareArtFitsTheShorterSideOfThePoster() {
    val context = InstrumentationRegistry.getInstrumentation().targetContext
    val icon = GamesManifest.loadBundled(context).firstNotNullOf { it.icon }
    val bitmap = requireNotNull(decodeScaled(96) { context.assets.open("artwork/" + icon.substringAfterLast('/')) })
    assertEquals(54, bitmap.width)
    assertEquals(54, bitmap.height)
  }

  @Test fun sharedPostersOnlyGrowWithTheWindow() = runBlocking {
    val context = InstrumentationRegistry.getInstrumentation().targetContext
    val cover = GamesManifest.loadBundled(context).firstNotNullOf { it.art }
    val cache = ArtCache()
    val first = async { cache.load(context, cover, posterWidth(750)) }
    val second = async { cache.load(context, cover, posterWidth(750)) }
    val small = requireNotNull(first.await())
    assertSame(small, second.await())
    assertSame(small, cache.cached(cover))
    assertEquals(752, small.image.width)
    assertEquals(423, small.image.height)
    assertTrue(small.rowLuminance.all { it in 0f..1f })
    val phone = requireNotNull(cache.load(context, cover, posterWidth(1080)))
    assertEquals(1088, phone.image.width)
    assertEquals(612, phone.image.height)
    val large = requireNotNull(cache.load(context, cover, posterWidth(1440)))
    assertEquals(1280, large.image.width)
    assertEquals(720, large.image.height)
    assertSame(large, cache.load(context, cover, posterWidth(720)))
  }
}
