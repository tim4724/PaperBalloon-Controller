package games.paperballoon.controller.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.SystemClock
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import games.paperballoon.controller.R
import games.paperballoon.controller.data.ArtworkCache
import games.paperballoon.controller.data.Game
import games.paperballoon.controller.data.PLATFORM_ANDROID_TV
import games.paperballoon.controller.data.PLATFORM_TVOS
import games.paperballoon.controller.data.PLATFORM_WEB
import games.paperballoon.controller.data.remoteArtUrl
import games.paperballoon.controller.theme.ActionSunset
import games.paperballoon.controller.theme.betaTag
import games.paperballoon.controller.theme.frosted
import games.paperballoon.controller.theme.ghost
import games.paperballoon.controller.theme.ghostLine
import games.paperballoon.controller.theme.onBetaTag
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

// The tappable player identity in the home header: a frosted pill over the sky, like
// iOS's glass toolbar chip.
@Composable
fun PlayerChip(name: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
  Surface(
    onClick = onClick,
    modifier = modifier,
    shape = CircleShape,
    color = MaterialTheme.colorScheme.frosted,
    contentColor = MaterialTheme.colorScheme.onSurface,
  ) {
    Row(
      Modifier.heightIn(min = 44.dp).padding(start = 8.dp, end = 16.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Icon(
        Icons.Filled.AccountCircle,
        contentDescription = null,
        Modifier.size(28.dp),
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Text(
        name,
        style = MaterialTheme.typography.bodyLarge,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

/**
 * Decoded-bitmap ceiling, matching iOS's ArtCache: a poster card renders at most
 * ~410dp wide (~1230px at 3x), so 720p covers every device. The bundled covers are
 * encoded to exactly this (tools/encode_artwork.sh); the ceiling is what stops a
 * larger one — served art, or a future master — from decoding at full size.
 */
private const val MAX_ART_WIDTH = 1280
private const val MAX_ART_HEIGHT = 720

/** How long a failed decode is remembered before it is tried again. */
private const val ART_RETRY_MS = 60_000L

/**
 * Decoded artwork plus what the status-bar icons need to know when a poster scrolls
 * under them: the mean relative luminance of each of [ART_LUMINANCE_ROWS] horizontal
 * bands, top to bottom.
 */
class Art(val image: ImageBitmap, val rowLuminance: FloatArray)

const val ART_LUMINANCE_ROWS = 16

/**
 * Process-wide memoized decode of artwork, keyed by manifest art path. Decoding runs
 * off the main thread, so opening a sheet never decodes mid-animation, and a path
 * that FAILS is remembered for [ART_RETRY_MS] — otherwise every composable showing a
 * game whose art this build didn't ship (and whose download failed) re-probes assets,
 * disk and network. After that it is tried again, so a download that failed offline
 * isn't missing for the rest of the process.
 * Follows iOS's ArtCache (UI/Components/SharedComponents.swift), minus its
 * in-flight coalescing: two composables wanting the same path at the same moment
 * would each decode it. Only reachable in the window before the first decode
 * memoizes, and the cost is one wasted decode, so it doesn't earn a task map.
 */
private object ArtCache {
  private val images = ConcurrentHashMap<String, Art>()
  // When each failed, on the elapsedRealtime clock.
  private val failures = ConcurrentHashMap<String, Long>()

  /** Non-null only after a successful decode has been memoized. */
  fun cached(art: String): Art? = images[art]

  suspend fun load(context: Context, art: String): Art? {
    images[art]?.let { return it }
    failures[art]?.let { if (SystemClock.elapsedRealtime() - it < ART_RETRY_MS) return null }
    val decoded = withContext(Dispatchers.IO) { decode(context, art) }
    if (decoded == null) failures[art] = SystemClock.elapsedRealtime() else images[art] = decoded
    return decoded
  }

  /**
   * The bundled asset when one ships under artwork/<file> (matched by file name —
   * the bundled and served manifests root the same art differently), else the
   * ArtworkCache copy downloaded from the manifest URL. Both lookups key on the
   * URL/name, never on content, so a changed image must ship under a new file
   * name. See “Where things live” in the README.
   */
  private fun decode(context: Context, art: String): Art? {
    val assetPath = "artwork/" + art.substringAfterLast('/')
    val bitmap = decodeScaled { runCatching { context.assets.open(assetPath) }.getOrNull() }
      ?: remoteArtUrl(art)?.let { url -> ArtworkCache.fetch(context, url) }
        ?.let { file -> decodeScaled { runCatching { file.inputStream() }.getOrNull() } }
      ?: return null
    return Art(bitmap.asImageBitmap(), rowLuminance(bitmap))
  }
}

/**
 * Mean relative luminance (sRGB-linearized, 0..1) of each band, off a coarse grid: 32
 * columns by 4 scanlines per band is plenty for a yes/no on icon contrast.
 */
private fun rowLuminance(bitmap: Bitmap): FloatArray {
  val columns = 32
  val lines = 4
  return FloatArray(ART_LUMINANCE_ROWS) { row ->
    var sum = 0f
    repeat(lines) { line ->
      val y = (bitmap.height * (row * lines + line + 0.5f) / (ART_LUMINANCE_ROWS * lines)).toInt()
      repeat(columns) { column ->
        val x = (bitmap.width * (column + 0.5f) / columns).toInt()
        sum += Color(bitmap.getPixel(x, y)).luminance()
      }
    }
    sum / (columns * lines)
  }
}

/**
 * The decoded [Art] for a manifest path: null until decoded. One that can't be is tried
 * again every [ART_RETRY_MS] while it's shown.
 */
@Composable
fun rememberArt(path: String?): Art? {
  val context = LocalContext.current
  val art by produceState(initialValue = path?.let(ArtCache::cached), path) {
    if (path == null) {
      value = null
      return@produceState
    }
    while (true) {
      value = ArtCache.load(context, path)
      if (value != null) return@produceState
      delay(ART_RETRY_MS)
    }
  }
  return art
}

/**
 * Decodes [open]'s bytes scaled down inside the decoder, so an oversized source
 * never materializes at full size: a power-of-two prepass (all `inSampleSize`
 * offers) gets within 2x of the ceiling, then inDensity/inTargetDensity lands the
 * exact aspect-preserving fit. Needs TWO streams — the bounds pass consumes one.
 */
private fun decodeScaled(open: () -> InputStream?): Bitmap? {
  val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
  // The bounds pass returns null BY DESIGN — the dimensions land on `bounds`, so
  // the stream, not the decode result, is what says whether there was anything read.
  (open() ?: return null).use { BitmapFactory.decodeStream(it, null, bounds) }
  val width = bounds.outWidth
  val height = bounds.outHeight
  if (width <= 0 || height <= 0) return null
  val opts = BitmapFactory.Options().apply { inSampleSize = 1 }
  while (width / (opts.inSampleSize * 2) >= MAX_ART_WIDTH &&
    height / (opts.inSampleSize * 2) >= MAX_ART_HEIGHT
  ) {
    opts.inSampleSize *= 2
  }
  val sampledWidth = width / opts.inSampleSize
  val sampledHeight = height / opts.inSampleSize
  if (sampledWidth > MAX_ART_WIDTH || sampledHeight > MAX_ART_HEIGHT) {
    opts.inScaled = true
    // Whichever axis binds first supplies the one ratio, so the aspect holds.
    if (sampledWidth * MAX_ART_HEIGHT >= sampledHeight * MAX_ART_WIDTH) {
      opts.inDensity = sampledWidth
      opts.inTargetDensity = MAX_ART_WIDTH
    } else {
      opts.inDensity = sampledHeight
      opts.inTargetDensity = MAX_ART_HEIGHT
    }
  }
  return open()?.use { BitmapFactory.decodeStream(it, null, opts) }
}

/**
 * Cover art or, when a game has none yet, its accent as a soft gradient. The
 * accent is the one place a game's own branding shows outside the WebView.
 */
@Composable
fun GameArt(game: Game, modifier: Modifier = Modifier) = GameArt(game, rememberArt(game.art), modifier)

/** [GameArt] with the art already in hand, for a caller that needs the [Art] itself too. */
@Composable
fun GameArt(game: Game, art: Art?, modifier: Modifier = Modifier) {
  Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant)) {
    if (art != null) {
      Image(art.image, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    } else {
      Box(
        Modifier.fillMaxSize().background(
          Brush.linearGradient(listOf(game.accentColor.copy(alpha = 0.50f), game.accentColor.copy(alpha = 0.14f))),
        ),
      )
    }
  }
}

/**
 * The display's name for a `pbp` platform code, rendered by the launcher and never by
 * the wire, so the wording stays localized and consistent. Null when the URL declared
 * nothing usable.
 */
@Composable
fun deviceName(platform: String?): String? = when (platform) {
  PLATFORM_TVOS -> stringResource(R.string.device_apple_tv)
  PLATFORM_ANDROID_TV -> stringResource(R.string.device_android_tv)
  PLATFORM_WEB -> stringResource(R.string.device_web)
  else -> null
}

/**
 * A game's square brand mark — the manifest `icon`, not the 16:9 cover (a poster crop is
 * unreadable this small). Falls back to the TV glyph for a game with no icon, or an
 * advert that resolved to an unknown launcher subdomain. The mark fills the tile and is
 * clipped to it: icons ship in their own app-icon frame (rounded square, own backdrop),
 * so a plate underneath would only show as a ring around a frame.
 */
@Composable
fun GameIcon(game: Game, tint: Color, modifier: Modifier = Modifier) {
  val bitmap = rememberArt(game.icon)?.image
  if (bitmap != null) {
    Image(
      bitmap,
      contentDescription = null,
      modifier.size(48.dp).clip(RoundedCornerShape(12.dp)),
      contentScale = ContentScale.Fit,
    )
  } else {
    Box(modifier.size(48.dp), contentAlignment = Alignment.Center) {
      Icon(painterResource(R.drawable.ic_tv), contentDescription = null, Modifier.size(34.dp), tint = tint)
    }
  }
}

/** Numbered instruction row. */
@Composable
private fun StepRow(n: Int, text: AnnotatedString) {
  Row(
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Box(
      // Solid primary, not primaryContainer — the pale container tint is nearly
      // invisible against the sheet's surface in light mode.
      Modifier.size(28.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary),
      contentAlignment = Alignment.Center,
    ) {
      Text(
        "$n",
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onPrimary,
      )
    }
    Text(text, style = MaterialTheme.typography.bodyLarge)
  }
}

/**
 * The two-step "start on your TV, then scan" how-to for a playable game's info sheet —
 * the app is the controller, so a first-timer who taps the card learns they need
 * the game running on a big screen first.
 */
@Composable
fun PlaySteps(game: Game) {
  Column(Modifier.padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
    // Deliberately path-free ("start it", not "open the app / the site") — where
    // the game runs is the platform-chip row's job (PlatformChips).
    StepRow(1, AnnotatedString(stringResource(R.string.play_step_start, game.name)))
    StepRow(2, AnnotatedString(stringResource(R.string.play_step_scan)))
  }
}

/**
 * The two join actions in one row: scan, and the keyboard for a typed code. The home dock
 * and a playable game's info sheet, so joining looks the same wherever it's offered.
 */
@Composable
fun JoinButtons(onScan: () -> Unit, onEnterCode: () -> Unit, modifier: Modifier = Modifier) {
  Row(
    modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    ScanButton(onScan, Modifier.weight(1f))
    // The ghost button: the card fill with a 1.5dp line, as a circle.
    OutlinedIconButton(
      onClick = onEnterCode,
      modifier = Modifier.size(56.dp),
      colors = IconButtonDefaults.outlinedIconButtonColors(
        containerColor = MaterialTheme.colorScheme.ghost,
        contentColor = MaterialTheme.colorScheme.onSurface,
      ),
      border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.ghostLine),
    ) {
      Icon(
        painterResource(R.drawable.ic_keyboard),
        contentDescription = stringResource(R.string.enter_code_manually),
        Modifier.size(24.dp),
      )
    }
  }
}

/** The one primary action: scan. The lead of JoinButtons. */
@Composable
fun ScanButton(onScan: () -> Unit, modifier: Modifier = Modifier) {
  SunsetButton(onScan, modifier.heightIn(min = 56.dp)) {
    Icon(painterResource(R.drawable.ic_qr_scan), contentDescription = null, Modifier.size(22.dp))
    Spacer(Modifier.width(10.dp))
    Text(stringResource(R.string.scan_code), style = MaterialTheme.typography.titleMedium)
  }
}

/**
 * The sunset pill. It fills a screen's one primary button and nothing else. M3 buttons take
 * only a solid container, so the gradient is painted under a transparent one.
 */
@Composable
fun SunsetButton(onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
  Button(
    onClick = onClick,
    modifier = modifier.background(Brush.verticalGradient(ActionSunset), CircleShape),
    colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent, contentColor = Color.White),
    content = content,
  )
}

/**
 * A quiet tint beside a game's name: amber for Beta, the chip grey for Coming soon. A live
 * game has no tag at all. Used by the home cards.
 */
@Composable
fun StatusTag(game: Game, modifier: Modifier = Modifier) {
  if (game.isPlayable && !game.isBeta) return
  val scheme = MaterialTheme.colorScheme
  val bg = if (game.isBeta) scheme.betaTag else scheme.surfaceVariant
  val ink = if (game.isBeta) scheme.onBetaTag else scheme.onSurfaceVariant
  Text(
    stringResource(if (game.isBeta) R.string.status_beta else R.string.status_coming_soon),
    style = MaterialTheme.typography.labelLarge,
    fontWeight = FontWeight.SemiBold,
    color = ink,
    modifier = modifier.clip(CircleShape).background(bg).padding(horizontal = 10.dp, vertical = 4.dp),
  )
}
