package games.paperballoon.controller

import android.graphics.BitmapFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import games.paperballoon.controller.ui.main.roomCodeReader
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** Exercise the packaged JNI library and the scanner's options without a camera. */
@RunWith(AndroidJUnit4::class)
class QRDecoderTest {
  @Test fun readsRoomLinkInBothThemes() {
    // qrencode -s 5 -m 4 -o room-code.png 'https://hexstacker.com/A3KX9p'
    val reader = roomCodeReader()
    val assets = InstrumentationRegistry.getInstrumentation().context.assets
    val bitmap = assets.open("room-code.png").use {
      BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inMutable = true })!!
    }
    val link = "https://hexstacker.com/A3KX9p"
    assertEquals(link, reader.read(bitmap).single().text)
    val pixels = IntArray(bitmap.width * bitmap.height)
    bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
    for (i in pixels.indices) pixels[i] = pixels[i] xor 0xFFFFFF
    bitmap.setPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
    assertEquals(link, reader.read(bitmap, rotation = 90).single().text)
  }
}
