package games.paperballoon.controller.ui.main

import android.content.Context
import android.content.Intent
import android.graphics.SurfaceTexture
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.OrientationEventListener
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.TextureView
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.util.lerp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.net.toUri
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import games.paperballoon.controller.R
import games.paperballoon.controller.data.Game
import games.paperballoon.controller.data.TrailerCache
import games.paperballoon.controller.theme.DisplayFont
import games.paperballoon.controller.ui.components.AppSheet
import games.paperballoon.controller.ui.components.GameArt
import games.paperballoon.controller.ui.components.JoinButtons
import games.paperballoon.controller.ui.components.PlaySteps
import java.io.File
import java.text.NumberFormat
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Game info — name, media, players — over the same join buttons as the home dock. A
 * game with a trailer shows its gameplay loop, muted until the user unmutes it; one
 * without shows its cover art instead.
 */
@Composable
fun GameInfoSheet(
  game: Game,
  maxWidth: Dp?,
  onDismiss: () -> Unit,
  onScan: () -> Unit,
  onEnterCode: () -> Unit,
) {
  val wide = maxWidth != null
  val header = @Composable {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Text(
        game.name,
        Modifier.weight(1f),
        style = MaterialTheme.typography.headlineMedium,
        fontWeight = FontWeight.SemiBold,
        fontFamily = DisplayFont,
      )
      game.playersRange?.let { PlayersChip(it) }
    }
  }
  val media = @Composable {
    if (game.video != null) {
      GameplayLoop(game, game.video)
    } else {
      GameArt(game, Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(MaterialTheme.shapes.large))
    }
  }
  val play = @Composable {
    if (game.tvApps.isNotEmpty() || game.displayHost != null) PlatformChips(game, stacked = wide || usesLargeText())
    if (game.isPlayable) {
      PlaySteps(game)
      JoinButtons(onScan = onScan, onEnterCode = onEnterCode)
    }
  }
  // The sheet adds the navigation bar's room below this already (AppSheet). iOS matches.
  val padding = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 12.dp)
  // Wider than tall (a tablet, an unfolded foldable turned), the phone's stack is too tall:
  // the trailer goes beside one column holding the rest, half and half, on a sheet in
  // home's 16dp margins so the trailer stays about a poster wide. iOS matches.
  AppSheet(onDismiss = onDismiss, maxWidth = maxWidth) {
    if (wide) {
      Row(padding, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(14.dp)) {
          header()
          media()
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(14.dp)) {
          play()
        }
      }
    } else {
      Column(padding, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        header()
        media()
        play()
      }
    }
  }
}

// Platforms with native TV apps (manifest tvApps): id -> the nearby-card device
// label, reused. Unknown manifest ids simply have no chip (and no home-card mention).
// Deliberately no brand logos: Apple licenses only its word marks to third parties, and Google's
// Android TV guidance excludes the robot — the neutral TV glyph + name is the
// compliant version of the same message on both platforms.
internal val TV_PLATFORMS = listOf(
  "appletv" to R.string.device_apple_tv,
  "androidtv" to R.string.device_android_tv,
)

// The one TV platform whose store this app links: Google Play installs onto an Android TV
// from the phone, where an App Store link would open a web page that can't install
// anything. iOS links appletv.
private const val OWN_STORE_PLATFORM = "androidtv"

/**
 * Where the game runs, as a row of equal chips: one per declared TV app plus one for the
 * browser path, whose address drops to a full-width row of its own when it doesn't fit its
 * share on one line. [stacked], every chip is a full-width row. A chip with somewhere to go
 * is itself the button, marked by a corner glyph: this app's own store once that TV app is
 * live (manifest tvStores), the share sheet for the game's address. A not-yet-live TV app
 * is a dimmed chip tagged "Soon". This is the sheet's only mention of platforms and host,
 * so the play steps stay path-free (PlaySteps). iOS matches.
 */
@Composable
private fun PlatformChips(game: Game, stacked: Boolean) {
  val context = LocalContext.current
  val tvChips = @Composable { chip: Modifier ->
    TV_PLATFORMS.forEach { (id, nameRes) ->
      val status = game.tvApps[id] ?: return@forEach
      val soon = status != "live"
      val store = game.tvStores[id]?.takeIf { id == OWN_STORE_PLATFORM && !soon }
      if (store != null) {
        PlatformChip(
          R.drawable.ic_tv,
          stringResource(nameRes),
          chip,
          stacked,
          corner = R.drawable.ic_arrow_outward,
          onClickLabel = stringResource(R.string.get_tv_app),
          onClick = { context.openUrl(store) },
        )
      } else {
        PlatformChip(R.drawable.ic_tv, stringResource(nameRes), chip, stacked, soon = soon)
      }
    }
  }
  val host = game.displayHost
  val webChip = @Composable { chip: Modifier, asRow: Boolean ->
    val url = game.controllerBaseUrl
    if (url != null && host != null) {
      // The zero-width space before each dot is an invisible break hint for
      // a row too narrow for the whole address.
      PlatformChip(
        R.drawable.ic_globe,
        host.replace(".", "\u200B."),
        chip,
        asRow,
        corner = R.drawable.ic_share,
        onClickLabel = stringResource(R.string.share_link, host),
        onClick = { context.shareUrl(url) },
      )
    }
  }
  if (stacked) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      tvChips(Modifier.fillMaxWidth())
      webChip(Modifier.fillMaxWidth(), true)
    }
    return
  }
  val gap = 9.dp
  val measurer = rememberTextMeasurer()
  val style = MaterialTheme.typography.labelMedium
  BoxWithConstraints(Modifier.fillMaxWidth()) {
    val count = TV_PLATFORMS.count { (id, _) -> id in game.tvApps } + 1
    // In pixels, each gap and padding rounded on its own, as the row lays them out.
    val share = with(LocalDensity.current) {
      (constraints.maxWidth - gap.roundToPx() * (count - 1)) / count - CHIP_PADDING.roundToPx() * 2
    }
    val hostFits = host == null || measurer.measure(host, style, maxLines = 1).size.width <= share
    Column(verticalArrangement = Arrangement.spacedBy(gap)) {
      Row(
        Modifier.fillMaxWidth().height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(gap),
      ) {
        tvChips(Modifier.weight(1f))
        if (hostFits) webChip(Modifier.weight(1f), false)
      }
      if (!hostFits) webChip(Modifier.fillMaxWidth(), true)
    }
  }
}

// A chip's side padding with its glyph over its name.
private val CHIP_PADDING = 6.dp

/**
 * One chip: glyph over name, top-aligned so they line up across chips when one name
 * wraps; [stacked], a row with the glyph before the name. With [onClick] the whole chip
 * is the button, marked by its [corner] glyph. A [soon] chip dims its glyph and name to
 * 45% — the state the poster's "Coming soon" chip marks — and wears the "Soon" tag
 * across its top edge, where it can't cover the glyph (at a row's end when stacked).
 */
@Composable
private fun PlatformChip(
  iconRes: Int,
  label: String,
  modifier: Modifier,
  stacked: Boolean,
  soon: Boolean = false,
  corner: Int? = null,
  onClickLabel: String? = null,
  onClick: (() -> Unit)? = null,
) {
  val base = MaterialTheme.colorScheme.onSurface
  val content = if (soon) base.copy(alpha = 0.45f) else base
  val surface = Modifier
    .clip(MaterialTheme.shapes.large)
    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
    .then(
      if (onClick != null) {
        Modifier.clickable(onClickLabel = onClickLabel, role = Role.Button, onClick = onClick)
      } else {
        Modifier
      },
    )
  val icon = @Composable {
    Icon(painterResource(iconRes), contentDescription = null, Modifier.size(20.dp), tint = content)
  }
  val mark = if (stacked) Alignment.CenterEnd else Alignment.TopEnd
  Box((if (stacked) modifier else modifier.fillMaxHeight()).semantics(mergeDescendants = true) {}) {
    if (stacked) {
      // The end of the row is kept for the mark.
      Row(
        Modifier.fillMaxWidth().then(surface).padding(start = 16.dp, end = 44.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        icon()
        Text(
          label,
          style = MaterialTheme.typography.labelMedium,
          color = content,
        )
      }
    } else {
      Column(
        Modifier.fillMaxSize().then(surface).padding(vertical = 12.dp, horizontal = CHIP_PADDING),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        icon()
        Text(
          label,
          style = MaterialTheme.typography.labelMedium,
          color = content,
          textAlign = TextAlign.Center,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
    if (corner != null) {
      Icon(
        painterResource(corner),
        contentDescription = null,
        Modifier.align(mark).padding(if (stacked) 16.dp else 8.dp).size(16.dp),
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    if (soon) {
      Text(
        stringResource(R.string.status_soon),
        Modifier
          .align(mark)
          .offset(x = if (stacked) (-12).dp else 4.dp, y = if (stacked) 0.dp else (-6).dp)
          .background(MaterialTheme.colorScheme.primary, CircleShape)
          .padding(horizontal = 6.dp, vertical = 2.dp),
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onPrimary,
      )
    }
  }
}

// A store page: whatever handles it (Google Play for its own pages), else nothing —
// there's no in-app fallback worth a dialog.
private fun Context.openUrl(url: String) {
  runCatching { startActivity(Intent(Intent.ACTION_VIEW, url.toUri())) }
}

// The system share sheet with the bare address, so any target gets a working link.
private fun Context.shareUrl(url: String) {
  val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, url)
  runCatching { startActivity(Intent.createChooser(send, null)) }
}

@Composable
private fun PlayersChip(range: String) {
  Row(
    Modifier.padding(horizontal = 4.dp, vertical = 5.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    Icon(
      painterResource(R.drawable.ic_people),
      contentDescription = stringResource(R.string.players),
      Modifier.size(20.dp),
      tint = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Text(
      range,
      style = MaterialTheme.typography.labelLarge,
      color = MaterialTheme.colorScheme.onSurface,
    )
  }
}

// A gameplay loop, fetched to cache on demand (TrailerCache) and played from
// disk. Cover art fills the slot immediately and stays on top until the video
// renders its first frame — the SurfaceView shows through as black until then.
// A bare MediaPlayer over ExoPlayer: a local 30s loop doesn't justify the Media3
// dependency.
//
// Every open starts muted; a clip with an audio track gets a mute toggle. Unmuted
// sound still takes no audio focus, so it layers over the user's music the way
// game audio does — iOS mixes the same way (GameAudioSession). A tap plays the
// clip fullscreen (TrailerFullscreen), pausing this one meanwhile.
@Composable
private fun GameplayLoop(game: Game, url: String) {
  val context = LocalContext.current
  var videoRendering by remember { mutableStateOf(false) }
  // Null until the player has started, and again once its surface is gone.
  var player by remember { mutableStateOf<MediaPlayer?>(null) }
  var hasAudio by remember { mutableStateOf(false) }
  var muted by remember { mutableStateOf(true) }
  var fullscreen by remember { mutableStateOf(false) }
  // On screen — where the fullscreen clip grows from and shrinks back to.
  var bounds by remember { mutableStateOf(Rect.Zero) }
  var progress by remember { mutableStateOf<Float?>(null) }
  // Starts no sooner than 0.6s after the sheet opens, cached or not, so the clip
  // never starts under the sheet's slide-in. Any longer reads as loading.
  val file by produceState<File?>(initialValue = null, url) {
    val fetched = async(Dispatchers.IO) { TrailerCache.fetch(context, url) { progress = it } }
    delay(600)
    value = fetched.await()
    // A failed download: back to the bare cover, not a bar stuck part-way.
    if (value == null) progress = null
  }
  Box(
    Modifier
      .fillMaxWidth()
      .aspectRatio(16f / 9f)
      .onGloballyPositioned { bounds = Rect(it.positionOnScreen(), it.size.toSize()) }
      .clip(MaterialTheme.shapes.large)
      .clickable(enabled = videoRendering, onClickLabel = stringResource(R.string.trailer_fullscreen)) {
        fullscreen = true
        player?.pause()
      },
  ) {
    file?.let { trailer ->
      AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { ctx ->
          SurfaceView(ctx).apply {
            // What VideoView's setScreenOnWhilePlaying did: the loop is something to watch.
            keepScreenOn = true
            holder.addCallback(object : SurfaceHolder.Callback {
              private var playing: TrailerPlayer? = null

              // Again when the surface comes back after the app was backgrounded: a new
              // player from the start, keeping the mute toggle's state — and staying
              // paused under a fullscreen clip.
              override fun surfaceCreated(holder: SurfaceHolder) {
                val startMuted = muted
                playing = TrailerPlayer(
                  trailer,
                  holder.surface,
                  setup = {
                    setOnInfoListener { _, what, _ ->
                      if (what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) videoRendering = true
                      true
                    }
                    isLooping = true
                    applyMuted(startMuted)
                  },
                ) { mp, audio ->
                  player = mp
                  hasAudio = audio
                  // Either may have changed while the player was starting.
                  mp.applyMuted(muted)
                  if (fullscreen) mp.pause()
                }
              }

              override fun surfaceDestroyed(holder: SurfaceHolder) {
                player = null
                playing?.release()
                playing = null
              }

              override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {}
            })
          }
        },
      )
    }
    AnimatedVisibility(visible = !videoRendering, exit = fadeOut()) {
      GameArt(game, Modifier.fillMaxSize())
    }
    // A download in flight — never shown for a cached clip. Stays full from the
    // last byte until the first frame replaces the art. Inset as a pill on its own
    // track, clear of the rounded corners.
    progress?.let {
      if (!videoRendering) {
        Box(
          Modifier
            .align(Alignment.BottomCenter)
            .padding(start = 14.dp, end = 14.dp, bottom = 6.dp)
            .fillMaxWidth()
            .height(4.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.35f)),
        ) {
          Box(Modifier.fillMaxWidth(it).fillMaxHeight().clip(CircleShape).background(Color.White.copy(alpha = 0.9f)))
        }
      }
    }
    // The icon shows the state, the label names the action.
    if (videoRendering && hasAudio) {
      IconButton(
        onClick = {
          muted = !muted
          // A player that hasn't started yet takes `muted` once it has.
          player?.applyMuted(muted)
        },
        modifier = Modifier
          .align(Alignment.TopEnd)
          .padding(8.dp)
          .background(Color.Black.copy(alpha = 0.35f), CircleShape),
      ) {
        Icon(
          painterResource(if (muted) R.drawable.ic_volume_off else R.drawable.ic_volume_up),
          contentDescription = stringResource(if (muted) R.string.trailer_unmute else R.string.trailer_mute),
          tint = Color.White,
        )
      }
    }
  }
  val trailer = file
  if (fullscreen && trailer != null) {
    TrailerFullscreen(trailer, bounds) { position ->
      fullscreen = false
      // Picks up where the fullscreen clip was left. A player rebuilt meanwhile (surface
      // recreated) starts over instead.
      player?.seekToNearestKeyframe(position)
      player?.start()
    }
  }
}

// The clip fullscreen in landscape, with sound, played once from the start —
// closing itself at the end. Unlike the inline loop it takes transient audio
// focus: this is the user asking to watch, so their music pauses and resumes on
// close. `onClose` gets where the clip got to — 0 once it played to the end.
//
// Landscape is drawn, not rotated into, as on iOS: the activity stays portrait and
// the clip grows out of the inline loop's `source` (screen coordinates) while
// turning 90° toward the side the phone is held, and shrinks back on close.
// Rotating the activity re-laid out the whole app twice and janked. A TextureView,
// not VideoView: a SurfaceView can't be rotated. The animation is all graphicsLayer,
// so no frame of it re-measures anything.
@Composable
private fun TrailerFullscreen(file: File, source: Rect, onClose: (positionMs: Int) -> Unit) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val progress = remember { Animatable(0f) }
  val angle = remember { Animatable(90f) }
  var player by remember { mutableStateOf<MediaPlayer?>(null) }
  var rendering by remember { mutableStateOf(false) }
  val videoAlpha by animateFloatAsState(if (rendering) 1f else 0f, tween(300), label = "video")
  var closing by remember { mutableStateOf(false) }
  // Hidden only while the backdrop is fully black: hiding or showing the bars
  // re-lays out the windows beneath, which would show as a jump mid-transition.
  var bars by remember { mutableStateOf<WindowInsetsControllerCompat?>(null) }
  val morph = spring<Float>(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow)
  val close = { positionMs: Int ->
    if (!closing) {
      closing = true
      player?.pause()
      bars?.show(WindowInsetsCompat.Type.systemBars())
      scope.launch {
        progress.animateTo(0f, morph)
        onClose(positionMs)
      }
    }
  }
  LaunchedEffect(Unit) {
    progress.animateTo(1f, morph)
    if (!closing) bars?.hide(WindowInsetsCompat.Type.systemBars())
  }
  // Turns toward the side the phone is held; the first reading only settles it.
  DisposableEffect(Unit) {
    var first = true
    val listener = object : OrientationEventListener(context) {
      override fun onOrientationChanged(degrees: Int) {
        if (degrees == ORIENTATION_UNKNOWN) return
        val target = when (degrees) {
          in 45..135 -> -90f
          in 225..315 -> 90f
          else -> null
        }
        val animate = !first
        first = false
        if (target == null || target == angle.targetValue) return
        scope.launch { if (animate) angle.animateTo(target, tween(300)) else angle.snapTo(target) }
      }
    }
    listener.enable()
    onDispose { listener.disable() }
  }
  DisposableEffect(Unit) {
    val audio = context.getSystemService(AudioManager::class.java)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).build()
      audio.requestAudioFocus(request)
      onDispose { audio.abandonAudioFocusRequest(request) }
    } else {
      @Suppress("DEPRECATION")
      audio.requestAudioFocus(null, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
      @Suppress("DEPRECATION")
      onDispose { audio.abandonAudioFocus(null) }
    }
  }
  Dialog(
    onDismissRequest = { close(player?.currentPosition ?: 0) },
    properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
  ) {
    val view = LocalView.current
    LaunchedEffect(Unit) {
      (view.parent as? DialogWindowProvider)?.window?.let { window ->
        // The transition is drawn below; the window itself neither animates nor dims.
        window.setWindowAnimations(0)
        window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
          window.attributes = window.attributes.apply {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
          }
        }
        bars = WindowCompat.getInsetsController(window, view).apply {
          systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
      }
    }
    var origin by remember { mutableStateOf(Offset.Zero) }
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = progress.value }.background(Color.Black))
    BoxWithConstraints(
      Modifier.fillMaxSize().onGloballyPositioned { origin = it.positionOnScreen() },
      contentAlignment = Alignment.Center,
    ) {
      // The 16:9 video as large as the turned screen allows, like the inline slot.
      // Source and target share the aspect, so the grow is a uniform scale.
      val screenW = constraints.maxWidth.toFloat()
      val screenH = constraints.maxHeight.toFloat()
      val fullW = minOf(screenH, screenW * 16f / 9f)
      val fullH = fullW * 9f / 16f
      val density = LocalDensity.current
      val corner = with(density) { 16.dp.toPx() }
      Box(
        Modifier
          .requiredSize(with(density) { fullW.toDp() }, with(density) { fullH.toDp() })
          .graphicsLayer {
            val p = progress.value
            val scale = lerp(source.width / fullW, 1f, p)
            scaleX = scale
            scaleY = scale
            translationX = lerp(source.center.x - origin.x - screenW / 2, 0f, p)
            translationY = lerp(source.center.y - origin.y - screenH / 2, 0f, p)
            rotationZ = angle.value * p
            shape = RoundedCornerShape(corner * (1 - p) / scale)
            clip = true
          },
      ) {
        AndroidView(
          modifier = Modifier.fillMaxSize().graphicsLayer { alpha = videoAlpha },
          factory = { ctx ->
            TextureView(ctx).apply {
              surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                private var surface: Surface? = null
                private var playing: TrailerPlayer? = null

                override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
                  val target = Surface(texture).also { surface = it }
                  playing = TrailerPlayer(
                    file,
                    target,
                    setup = {
                      setOnInfoListener { _, what, _ ->
                        if (what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) rendering = true
                        false
                      }
                      setOnCompletionListener { close(0) }
                    },
                  ) { mp, _ -> player = mp }
                }

                // The texture outlives this call (false) until the player is done with it.
                override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
                  player = null
                  val target = surface
                  playing?.release {
                    target?.release()
                    texture.release()
                  }
                  playing = null
                  return false
                }

                override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) {}

                override fun onSurfaceTextureUpdated(texture: SurfaceTexture) {}
              }
            }
          },
        )
        // The X sits on the video's corner rather than the screen's, where it would
        // straddle the pillarbox edge on a wider screen.
        IconButton(
          onClick = { close(player?.currentPosition ?: 0) },
          modifier = Modifier
            .align(Alignment.TopStart)
            .padding(12.dp)
            .graphicsLayer { alpha = progress.value }
            .background(Color.Black.copy(alpha = 0.35f), CircleShape),
        ) {
          Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.trailer_close), tint = Color.White)
        }
        player?.let {
          TrailerSeekBar(
            durationMs = remember(it) { it.duration },
            player = { player.takeIf { !closing } },
            Modifier
              .align(Alignment.BottomCenter)
              .padding(12.dp)
              .graphicsLayer { alpha = progress.value },
          )
        }
      }
    }
  }
}

// Holds the clip while it is dragged. The picture follows by keyframe, which is instant,
// and lands on the exact frame on release. Stops just short of the end: a player started
// at the very end begins again instead of completing. `player` is asked at each use: null
// once the clip is closing or its player is on the way to release, where any call throws.
@Composable
private fun TrailerSeekBar(durationMs: Int, player: () -> MediaPlayer?, modifier: Modifier) {
  val label = stringResource(R.string.trailer_position)
  val percent = remember { NumberFormat.getPercentInstance() }
  val end = (durationMs - 200).coerceAtLeast(1).toFloat()
  var position by remember { mutableFloatStateOf(0f) }
  var dragging by remember { mutableStateOf(false) }
  LaunchedEffect(dragging) {
    // The player's own position jitters, even backwards, and stands still after a seek. So
    // the thumb runs on the frame clock, sped up or slowed down toward the player's.
    var last = withFrameMillis { it }
    while (!dragging) {
      withFrameMillis { now ->
        val elapsed = (now - last).toFloat()
        last = now
        val drift = (player() ?: return@withFrameMillis).currentPosition - (position + elapsed)
        position += if (abs(drift) > 1000) {
          elapsed + drift
        } else {
          (elapsed + drift * (elapsed / 200).coerceAtMost(1f)).coerceAtLeast(0f)
        }
      }
    }
  }
  Slider(
    value = position,
    onValueChange = {
      position = it
      player()?.run {
        if (!dragging) pause()
        seekToNearestKeyframe(it.toInt())
      }
      dragging = true
    },
    onValueChangeFinished = {
      dragging = false
      player()?.run {
        seekToExact(position.toInt())
        start()
      }
    },
    modifier = modifier
      .background(Color.Black.copy(alpha = 0.35f), CircleShape)
      .padding(horizontal = 16.dp)
      .semantics {
        contentDescription = label
        // Material's own is the bare value, in milliseconds here.
        stateDescription = percent.format(position / end)
      },
    valueRange = 0f..end,
    colors = SliderDefaults.colors(
      thumbColor = Color.White,
      activeTrackColor = Color.White,
      inactiveTrackColor = Color.White.copy(alpha = 0.35f),
    ),
  )
}

// A MediaPlayer's setup and release are chains of blocking calls into the media server,
// long enough on the main thread to freeze the sheet as its trailer starts and on the
// frame it closes. So both run on this thread, one at a time. It has no Looper, so the
// player delivers its events on the main one.
private val trailerThread = Executors.newSingleThreadExecutor()
private val mainHandler = Handler(Looper.getMainLooper())

/**
 * Prepares and starts [file] on [surface] on [trailerThread], then hands the playing
 * player — and whether the clip has an audio track — to [onStarted] on the main thread.
 * [setup] runs on [trailerThread] before the player prepares. [release], called on the
 * main thread, returns at once: the player is torn down on [trailerThread], started or
 * not, and [after] runs there once it is.
 */
private class TrailerPlayer(
  file: File,
  surface: Surface,
  setup: MediaPlayer.() -> Unit,
  onStarted: (MediaPlayer, hasAudio: Boolean) -> Unit,
) {
  @Volatile private var released = false
  private var player: MediaPlayer? = null // trailerThread only

  init {
    trailerThread.execute {
      if (released) return@execute
      val mp = MediaPlayer().also { player = it }
      // A clip that won't open leaves the cover art up, as a slow one does.
      runCatching {
        mp.setSurface(surface)
        mp.setDataSource(file.absolutePath)
        mp.setup()
        mp.prepare()
        val audio = mp.trackInfo.any { it.trackType == MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_AUDIO }
        mp.start()
        mainHandler.post { if (!released) onStarted(mp, audio) }
      }
    }
  }

  fun release(after: () -> Unit = {}) {
    released = true
    trailerThread.execute {
      player?.release()
      player = null
      after()
    }
  }
}

// The nearest keyframe rather than the default previous one: the trailers' keyframes
// are ~4s apart, and an exact seek first decodes up to that much — a loop hides the
// difference. The mode needs API 26; below it, the previous keyframe.
private fun MediaPlayer.seekToNearestKeyframe(positionMs: Int) {
  if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
    seekTo(positionMs.toLong(), MediaPlayer.SEEK_CLOSEST_SYNC)
  } else {
    seekTo(positionMs)
  }
}

// Below API 26, the previous keyframe.
private fun MediaPlayer.seekToExact(positionMs: Int) {
  if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
    seekTo(positionMs.toLong(), MediaPlayer.SEEK_CLOSEST)
  } else {
    seekTo(positionMs)
  }
}

private fun MediaPlayer.applyMuted(muted: Boolean) {
  val volume = if (muted) 0f else 1f
  setVolume(volume, volume)
}
