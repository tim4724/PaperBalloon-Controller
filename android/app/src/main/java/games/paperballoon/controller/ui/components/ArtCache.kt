package games.paperballoon.controller.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import games.paperballoon.controller.data.ArtworkCache
import games.paperballoon.controller.data.remoteArtUrl
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private const val MAX_ART_WIDTH = 1280
private const val ART_RETRY_MS = 60_000L
const val ART_LUMINANCE_ROWS = 16

/** A full screen covers both cards and sheets. Round up to a 16:9 size, capped at 720p. */
internal fun posterWidth(pixels: Int): Int =
  if (pixels in 1 until MAX_ART_WIDTH) (pixels + 15) / 16 * 16 else MAX_ART_WIDTH

class Art(val image: ImageBitmap, val rowLuminance: FloatArray, internal val widthLimit: Int)

/** Serialize misses per path. The file cache shares downloads, but bundled art and
 * the decode itself also need to be shared when a card and sheet appear together. */
internal class ArtCache {
  private class Entry {
    val mutex = Mutex()
    @Volatile var image: Art? = null
    var retryAt = 0L
  }

  private val entries = ConcurrentHashMap<String, Entry>()

  fun cached(path: String): Art? = entries[path]?.image

  suspend fun load(context: Context, path: String, width: Int): Art? = withContext(Dispatchers.IO) {
    val entry = entries.getOrPut(path) { Entry() }
    entry.mutex.withLock {
      val cached = entry.image
      if (cached != null && cached.widthLimit >= width) return@withLock cached
      if (SystemClock.elapsedRealtime() < entry.retryAt) return@withLock cached

      val decoded = decode(context, path, width)
      if (decoded != null) entry.image = decoded
      else entry.retryAt = SystemClock.elapsedRealtime() + ART_RETRY_MS
      // Keep a smaller poster if a larger window requested an upgrade that failed.
      entry.image
    }
  }

  private fun decode(context: Context, path: String, width: Int): Art? {
    // Match bundled artwork by filename. Changed images ship under new names (README).
    val asset = "artwork/" + path.substringAfterLast('/')
    val bitmap = decodeScaled(width) { runCatching { context.assets.open(asset) }.getOrNull() }
      ?: remoteArtUrl(path)?.let { ArtworkCache.fetch(context, it) }
        ?.let { file -> decodeScaled(width) { runCatching { file.inputStream() }.getOrNull() } }
      ?: return null
    return Art(bitmap.asImageBitmap(), rowLuminance(bitmap), width)
  }
}

private val artCache = ArtCache()

@Composable
fun rememberArt(path: String?): Art? {
  if (path == null) return null
  val width = posterWidth(LocalResources.current.displayMetrics.widthPixels)
  val cached = artCache.cached(path)
  if (cached != null && cached.widthLimit >= width) return cached
  val context = LocalContext.current.applicationContext
  // A new manifest path must clear the old image immediately. A resize can keep it.
  return key(path) {
    produceState(cached, width) { value = artCache.load(context, path, width) }.value
  }
}

/** Mean relative luminance of each horizontal band for the status-bar icons.
 * Read a scanline at a time instead of crossing JNI once for each sample. */
private fun rowLuminance(bitmap: Bitmap): FloatArray {
  val columns = 32
  val lines = 4
  val pixels = IntArray(bitmap.width)
  return FloatArray(ART_LUMINANCE_ROWS) { row ->
    var sum = 0f
    repeat(lines) { line ->
      val y = (bitmap.height * (row * lines + line + 0.5f) / (ART_LUMINANCE_ROWS * lines)).toInt()
      bitmap.getPixels(pixels, 0, bitmap.width, 0, y, bitmap.width, 1)
      repeat(columns) { column ->
        val x = (bitmap.width * (column + 0.5f) / columns).toInt()
        sum += Color(pixels[x]).luminance()
      }
    }
    sum / (columns * lines)
  }
}

/** Sample on the limiting axis so even very wide or tall images decode within
 * twice the target dimensions. Density scaling then preserves the aspect ratio. */
internal fun decodeScaled(maxWidth: Int, open: () -> InputStream?): Bitmap? {
  val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
  (open() ?: return null).use { BitmapFactory.decodeStream(it, null, bounds) }
  val width = bounds.outWidth
  val height = bounds.outHeight
  if (width <= 0 || height <= 0) return null

  val widthBinds = width * 9L >= height * 16L
  val source = if (widthBinds) width else height
  val target = if (widthBinds) maxWidth else maxWidth * 9 / 16
  val opts = BitmapFactory.Options().apply {
    inSampleSize = (source / target).coerceAtLeast(1).takeHighestOneBit()
    if (source > target) {
      inDensity = (source - 1) / inSampleSize + 1
      inTargetDensity = target
    }
  }
  return open()?.use { BitmapFactory.decodeStream(it, null, opts) }
}
