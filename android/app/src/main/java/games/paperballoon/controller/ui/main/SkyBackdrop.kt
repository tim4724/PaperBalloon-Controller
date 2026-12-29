package games.paperballoon.controller.ui.main

import android.app.ActivityManager
import android.content.Context
import android.os.PowerManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import games.paperballoon.controller.R
import games.paperballoon.controller.theme.Fleet
import games.paperballoon.controller.theme.FleetDeep
import games.paperballoon.controller.theme.hills
import games.paperballoon.controller.theme.isDark
import games.paperballoon.controller.theme.orb
import games.paperballoon.controller.theme.sky
import games.paperballoon.controller.ui.components.stableScreenInsets
import games.paperballoon.controller.ui.game.GameHaptics
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

// The home sky behind the catalog, scrolling with it: a landscape cut from paper. The sun
// stands behind three hills by day, a crescent moon and the stars over them by night; the
// front hill is the page itself, which the first section stands on. Three balloons fly
// beside the large title. Placed in dp from the bottom of the status bar, keeping station
// with the title (the stars from the top of the screen), and from the right edge; iOS's
// SkyBackdrop draws the same sky around its own title.
// It is alive while it's [moving] and on screen: the balloons bob on their strings, some stars
// twinkle, and once a launch a shooting star may cross the night. A tapped balloon
// swings; tap one five times running and it slips away, and a new one inflates in its
// place. The bob and twinkle hold still with animations switched off, in Battery Saver
// and on a low-RAM phone. Above the top of the screen, for a pull-down to find, waits
// [HiddenSky].
@Composable
internal fun SkyBackdrop(scrolled: () -> Float, taps: Flow<Offset>, moving: Boolean) {
  val scheme = MaterialTheme.colorScheme
  val dark = scheme.isDark
  val density = LocalDensity.current
  val statusTop = with(density) { stableScreenInsets.getTop(this).toDp() }
  // Not where the title, on a narrow screen or in large text, would reach the first balloon.
  val titleEnd = 16.dp + with(density) { MaterialTheme.typography.headlineLarge.fontSize.toDp() } * TITLE_ASPECT
  val showFleet = titleEnd <= LocalWindowInfo.current.containerDpSize.width - SKY_FLEET_REACH_IN
  // The insets arrive after the first frame; the long-lived collectors must see them.
  val fleetTop by rememberUpdatedState(statusTop)
  val context = LocalContext.current
  // Seconds of sky time, read only in the draw phase, so the motion never recomposes. It
  // runs only while the sky moves (the frame clock pauses with the activity too) and
  // carries on from where it stopped, so the fleet never jumps. It ticks every frame.
  var time by remember { mutableFloatStateOf(0f) }
  // The hidden sky's craft flies only while a pull shows it: the seconds it flew in
  // earlier pulls, and the sky time this one brought it into view.
  var craftFlown by remember { mutableFloatStateOf(0f) }
  var hiddenSkyAt by remember { mutableStateOf<Float?>(null) }
  LaunchedEffect(Unit) {
    // The next pull finds it where this one left it.
    snapshotFlow { -scrolled() > with(density) { (HIDDEN_SKY_BELOW + fleetTop + HIDDEN_SKY_LIFT).toPx() } }.collect { revealed ->
      hiddenSkyAt?.let { if (!revealed) craftFlown += time - it }
      hiddenSkyAt = if (revealed) time else null
    }
  }
  // It ticks only while something that moves is on screen: the fleet, and at night the
  // stars. Scrolled past them, a tick would redraw the whole window to show nothing new.
  val fleetReach = statusTop + SKY_FLEET_REACH
  val reach = with(density) { maxOf(if (showFleet) fleetReach else 0.dp, if (dark) SKY_STARS_REACH else 0.dp).toPx() }
  val inView by remember(reach) { derivedStateOf { scrolled() < reach } }
  val reduceMotion = rememberCoroutineScope().coroutineContext[MotionDurationScale]?.scaleFactor == 0f
  val alive = moving && inView && !reduceMotion
  LaunchedEffect(alive) {
    if (!alive || skyHeldStill(context)) return@LaunchedEffect
    val origin = withInfiniteAnimationFrameNanos { it } - (time * 1e9f).toLong()
    while (true) withInfiniteAnimationFrameNanos { time = (it - origin) / 1e9f }
  }
  val shootingStar = remember { Animatable(0f) }
  val shootingFrom = remember { Offset(Random.nextFloat() * 0.4f + 0.05f, Random.nextFloat() * 100f + 20f) }
  LaunchedEffect(dark, alive) {
    // First, so a flight this effect's last run was cancelled in doesn't stay drawn.
    shootingStar.snapTo(0f)
    if (!dark || !alive || shootingStarShown) return@LaunchedEffect
    delay(SHOOTING_STAR_AFTER_MS.random())
    shootingStarShown = true
    shootingStar.animateTo(1f, tween(SHOOTING_STAR_MS, easing = LinearEasing))
  }
  // A tap swings a balloon (degrees) and bounces it (px); a balloon can also slip away
  // (0 tied, 1 gone off the top) and be replaced by one inflating (scale).
  val swing = remember { List(SKY_FLEET.size) { Animatable(0f) } }
  val bounce = remember { List(SKY_FLEET.size) { Animatable(0f) } }
  val escape = remember { List(SKY_FLEET.size) { Animatable(0f) } }
  val inflate = remember { List(SKY_FLEET.size) { Animatable(1f) } }
  var widthPx by remember { mutableIntStateOf(0) }
  val haptics = LocalHapticFeedback.current
  val slipHaptics = remember { GameHaptics(context, touch = true) }
  LaunchedEffect(taps, showFleet) {
    if (!showFleet) return@LaunchedEffect
    // The run of taps on one balloon; a tap on another starts a new one.
    var runBalloon = -1
    var runTaps = 0
    var lastTap = 0L
    taps.collect { at ->
      if (coroutineContext[MotionDurationScale]?.scaleFactor == 0f) return@collect
      // A balloon's target is its whole outline, widened to a fingertip for the small ones;
      // where two overlap, the nearer middle wins.
      val (i, center) = with(density) {
        SKY_FLEET.mapIndexedNotNull { i, (width, end, y) ->
          val height = width / SKY_BALLOON_ASPECT
          val left = widthPx - (end + width).dp.toPx()
          val top = (fleetTop + y.dp).toPx() - scrolled()
          val padX = (maxOf(SKY_BALLOON_TARGET - width.dp, 0.dp) / 2).toPx()
          val padY = (maxOf(SKY_BALLOON_TARGET - height.dp, 0.dp) / 2).toPx()
          val target = Rect(left - padX, top - padY, left + width.dp.toPx() + padX, top + height.dp.toPx() + padY)
          if (target.contains(at)) i to target.center else null
        }.minByOrNull { (_, c) -> (c - at).getDistance() }
      } ?: return@collect
      // Gone off the top: nothing there to tap until its replacement starts to inflate.
      if (escape[i].isRunning || escape[i].value > 0f) return@collect
      haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
      // Pushed from the left it swings right, about its knot.
      val push = if (at.x < center.x) 1f else -1f
      launch { swing[i].animateTo(0f, spring(dampingRatio = 0.25f, stiffness = Spring.StiffnessLow), push * 140f) }
      launch {
        bounce[i].animateTo(0f, spring(dampingRatio = 0.4f, stiffness = Spring.StiffnessLow), with(density) { -60.dp.toPx() })
      }
      val now = System.currentTimeMillis()
      runTaps = if (i == runBalloon && now - lastTap < TAP_RUN_GAP_MS) runTaps + 1 else 1
      runBalloon = i
      lastTap = now
      if (runTaps < TAPS_TO_SLIP) return@collect
      runTaps = 0
      launch {
        slipHaptics.play(GameHaptics.parseComposition(SLIP_HAPTIC))
        escape[i].animateTo(1f, tween(SLIP_RISE_MS, easing = SLIP_EASING))
        delay(SLIP_PAUSE_MS)
        inflate[i].snapTo(0f)
        escape[i].snapTo(0f)
        inflate[i].animateTo(1f, spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessLow))
      }
    }
  }
  // Moved in the draw phase (graphicsLayer reads the offset there), so scrolling never
  // recomposes it.
  Box(
    Modifier
      .fillMaxSize()
      .onSizeChanged { widthPx = it.width }
      .graphicsLayer { translationY = -scrolled() },
  ) {
    val hillsBottom = statusTop + HILLS_TOP + HILLS_HEIGHT
    Canvas(Modifier.fillMaxSize()) {
      // Past the top of the screen, as far as a pull can reach, and a little under the
      // gradient: a pull rarely rests on a whole pixel, and the seam would show as a line.
      val above = SKY_ABOVE.toPx()
      drawRect(scheme.sky[0], Offset(0f, -above), Size(size.width, above + 2))
      // Below the hills' foot the activity's Surface already supplies the paper colour.
      val foot = hillsBottom.toPx()
      drawRect(skyBrush(scheme.sky, foot), size = Size(size.width, foot))
    }
    if (dark) {
      // On a layer of their own: the twinkle redraws them every tick, and the sky under
      // them needn't be.
      Canvas(Modifier.fillMaxWidth().height(SKY_STARS_REACH).graphicsLayer()) {
        SKY_STARS.forEachIndexed { i, (x, y, r) ->
          // Every third star twinkles, each on its own slow beat.
          val alpha = if (i % 3 == 0) 0.45f + 0.3f * sin(time * TWO_PI / (2.4f + i % 4 * 0.6f) + i) else 0.75f
          drawCircle(scheme.onSurface.copy(alpha = alpha), r.dp.toPx(), Offset(x * size.width, y.dp.toPx()))
        }
        val p = shootingStar.value
        if (p > 0f && p < 1f) {
          // A streak falling right at 25°: its tail grows as it goes, and it flares and fades.
          val dir = Offset(cos(SHOOTING_STAR_ANGLE), sin(SHOOTING_STAR_ANGLE))
          val head = Offset(shootingFrom.x * size.width, shootingFrom.y.dp.toPx()) + dir * (p * 260.dp.toPx())
          val tail = head - dir * (minOf(1f, p * 3) * 90.dp.toPx())
          drawLine(
            Brush.linearGradient(listOf(Color.Transparent, scheme.onSurface.copy(alpha = sin(p * PI.toFloat()))), tail, head),
            tail,
            head,
            strokeWidth = 1.5.dp.toPx(),
            cap = StrokeCap.Round,
          )
        }
      }
    }
    // The sun or the moon, the hills in front of it and the still sparkles. Kept as a texture:
    // every tick redraws the window, and would cut these paths again.
    val hills = scheme.hills + scheme.background
    Canvas(
      Modifier.fillMaxWidth().height(hillsBottom + 2.dp)
        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen },
    ) {
      val (x, top, diameter) = if (dark) SKY_MOON else SKY_SUN
      val r = (diameter / 2).dp.toPx()
      val middle = Offset(x * size.width, (statusTop + top.dp).toPx() + r)
      if (dark) {
        // A crescent: a disc with another cut out of its upper right.
        val moon = Path.combine(
          PathOperation.Difference,
          Path().apply { addOval(Rect(middle, r)) },
          Path().apply { addOval(Rect(middle + Offset(0.4f * r, -0.42f * r), 0.92f * r)) },
        )
        drawPath(moon, scheme.orb)
        for ((x, y, height) in SKY_SPARKLES) {
          translate(x * size.width, y.dp.toPx()) {
            scale(height.dp.toPx() / 20, pivot = Offset.Zero) { drawPath(SPARKLE, scheme.orb) }
          }
        }
      } else {
        drawCircle(scheme.orb, r, middle)
      }
      drawHills(hills, (statusTop + HILLS_TOP).toPx())
      // The foot rarely lands on a whole pixel: cover the seam where the layers show through.
      // The layer clips at its edge, so it reaches 2dp past the foot.
      drawRect(scheme.background, Offset(0f, hillsBottom.toPx() - 2), size)
    }
    if (showFleet) SKY_FLEET.forEachIndexed { i, (width, end, top) ->
      val period = SKY_FLEET_BOB_S[i]
      val paper = painterResource(R.drawable.sky_balloon_paper)
      val folds = painterResource(R.drawable.sky_balloon_folds)
      Image(
        painterResource(R.drawable.sky_balloon),
        contentDescription = null,
        modifier = Modifier
          .align(Alignment.TopEnd)
          .padding(top = statusTop + top.dp, end = end.dp)
          .width(width.dp)
          .aspectRatio(SKY_BALLOON_ASPECT)
          // On a layer of its own, so its ticks redraw only it.
          .graphicsLayer()
          // Moved while drawing, not by moving its layer: Compose counts a moved layer as a
          // layout change, and re-checks the whole screen for content capture after each.
          .drawWithContent {
            // The smaller, further balloons bob less. All of it pivots on the knot.
            val knot = Offset(size.width / 2, size.height)
            var dy = sin(time * TWO_PI / period + i * 1.7f) * (width * SKY_FLEET_BOB).dp.toPx() + bounce[i].value
            // Slipping away: rising, swaying as it goes, far past the top of the screen.
            dy -= escape[i].value * (statusTop + top.dp + (width / SKY_BALLOON_ASPECT).dp + SLIP_BEYOND).toPx()
            val dx = sin(escape[i].value * 3 * PI.toFloat()) * (width * 0.2f).dp.toPx()
            withTransform({
              translate(dx, dy)
              rotate(3f * sin(time * TWO_PI / (period * 1.4f) + i) + swing[i].value, knot)
              scale(inflate[i].value, inflate[i].value, knot)
            }) {
              with(paper) { draw(size, colorFilter = FLEET_PAPER[i]) }
              with(folds) { draw(size, colorFilter = FLEET_FOLDS[i]) }
              this@drawWithContent.drawContent()
            }
          },
      )
    }
    HiddenSky(
      dark,
      flight = { craftFlown + (hiddenSkyAt?.let { time - it } ?: 0f) },
      width = { widthPx },
      lift = statusTop + HIDDEN_SKY_LIFT,
    )
  }
}

// Above the top of the screen, for a pull-down to find: a craft towing a banner just out
// of sight, flying right a little further with each pull, among a few more stars by night.
// It starts at the left: the chips a pull draws it past sit at the right, and the name chip
// grows with the name. Laid out from its own top, HIDDEN_SKY_ABOVE over the top of the screen
// and [lift] further. iOS: SkyBackdrop.swift's HiddenSky.
@Composable
private fun HiddenSky(dark: Boolean, flight: () -> Float, width: () -> Int, lift: Dp) {
  val craft = if (dark) NIGHT_CRAFT else DAY_CRAFT
  val onSurface = MaterialTheme.colorScheme.onSurface
  Box(
    Modifier
      .fillMaxWidth()
      .height(HIDDEN_SKY_ABOVE - HIDDEN_SKY_BELOW)
      .offset(y = -HIDDEN_SKY_ABOVE - lift),
  ) {
    if (dark) {
      Canvas(Modifier.fillMaxSize()) {
        for ((x, y, r) in HIDDEN_SKY_STARS) drawCircle(onSurface.copy(alpha = 0.75f), r.dp.toPx(), Offset(x * size.width, y.dp.toPx()))
      }
    }
    TowedBanner(
      craft,
      flight,
      // Moved while drawing, as the fleet is: a moved layer would count as a layout change.
      Modifier.graphicsLayer().drawWithContent {
        val t = flight()
        val room = CRAFT_ROOM.toPx()
        val flown = (CRAFT_START.toPx() + room + craft.speed.dp.toPx() * t) % (width() + room)
        translate(flown - room, (CRAFT_TOP + craft.bob(t).dp).toPx()) { this@drawWithContent.drawContent() }
      },
    )
  }
}

// The hidden sky's reach above the top of the screen, and its bottom's: a pull past that
// starts to show it. It sits higher by the status bar and the lift: iOS's bars soften the
// top of the screen, so a pull there must bring it further before it shows; Android's
// clear bars show it at once, so here it waits further up.
private val HIDDEN_SKY_ABOVE = 200.dp
private val HIDDEN_SKY_BELOW = 10.dp
private val HIDDEN_SKY_LIFT = 24.dp
// From the hidden sky's top: the craft's top edge, 26dp above its bottom.
private val CRAFT_TOP = 164.dp
// Where the first pull finds the craft; it flies right from there, wrapping round once it
// has left on the right, with room past the edge for any craft and its banner.
private val CRAFT_START = 18.dp
private val CRAFT_ROOM = 240.dp
// x as a fraction of the width, y and radius in dp from the hidden sky's top.
private val HIDDEN_SKY_STARS = listOf(
  Triple(0.08f, 40f, 1f), Triple(0.42f, 22f, 1.2f), Triple(0.55f, 90f, 0.9f),
  Triple(0.86f, 46f, 1.1f), Triple(0.94f, 120f, 0.8f), Triple(0.3f, 112f, 1f),
)
// Once a launch: which of each sky's craft tows the banner.
private val DAY_CRAFT = SkyCraft.entries.filter { !it.night }.random()
private val NIGHT_CRAFT = SkyCraft.entries.filter { it.night }.random()

/** The sky's colours down to [foot], the hills': its lightest band is what shows behind them. */
internal fun skyBrush(sky: List<Color>, foot: Float) =
  Brush.verticalGradient(0f to sky[0], 0.5f to sky[1], 0.82f to sky[2], endY = foot)

/** The hills, back to front in [colors], [HILLS_HEIGHT] tall from [top]. */
internal fun DrawScope.drawHills(colors: List<Color>, top: Float) =
  translate(top = top) {
    scale(size.width / 1440, HILLS_HEIGHT.toPx() / 320, pivot = Offset.Zero) {
      HILLS.forEachIndexed { i, hill -> drawPath(hill, colors[i]) }
    }
  }

// How far the sky reaches past the top of the screen, for a pull to show.
private val SKY_ABOVE = 1000.dp
// The hills, from the bottom of the status bar.
private val HILLS_TOP = 126.dp
internal val HILLS_HEIGHT = 72.dp
// The room the home list leaves under the header, so its first section clears the hills.
internal val SKY_BELOW_HEADER = 78.dp
// The sun and the moon: the middle as a fraction of the width, top dp below the status bar,
// diameter dp.
private val SKY_SUN = Triple(0.52f, 124f, 68f)
private val SKY_MOON = Triple(0.57f, 126f, 26f)
// The hills, back to front, each a curve across the site's 1440×320 landscape, stretched to
// fit (iOS: SkyBackdrop.swift `Hill`).
private val HILLS = listOf(
  "M0 130C170 40 330 40 520 120S900 170 1090 70s280-40 350 0V320H0Z",
  "M0 190C220 230 330 110 560 150s360 110 560 40 260-50 320-20V320H0Z",
  "M0 250c180-60 390-50 610 0s560 30 830-30V320H0Z",
).map { PathParser().parsePathString(it).toPath() }
// A four-pointed star, 20 units tall about its middle.
private val SPARKLE = PathParser().parsePathString("M0-10Q1-1 8 0Q1 1 0 10Q-1 1-8 0Q-1-1 0-10").toPath()
// x as a fraction of the width, y in dp from the top of the screen, height dp.
private val SKY_SPARKLES = listOf(Triple(0.155f, 80f, 12f), Triple(0.385f, 74f, 9f))
// x as a fraction of the width, y in dp from the top of the screen, radius dp.
private val SKY_STARS = listOf(
  Triple(0.08f, 40f, 1.2f), Triple(0.31f, 90f, 1f), Triple(0.51f, 30f, 1.3f), Triple(0.77f, 70f, 1f),
  Triple(0.92f, 150f, 1.2f), Triple(0.15f, 20f, 0.8f), Triple(0.41f, 60f, 1.2f), Triple(0.62f, 120f, 0.9f),
  Triple(0.87f, 30f, 1f), Triple(0.05f, 110f, 1.3f), Triple(0.74f, 160f, 1.1f),
  Triple(0.95f, 100f, 0.8f),
)
private val SKY_STARS_REACH = SKY_STARS.maxOf { (_, y, r) -> y + r }.dp
// The fleet in colour order (Fleet): width dp, end margin dp, top dp below the
// status bar. The coral leads; the rest fly smaller and further off.
private val SKY_FLEET = listOf(
  Triple(50f, 66f, 86f), Triple(28f, 31f, 87f), Triple(17f, 8f, 99f),
)
// How far in from the right edge the fleet reaches.
private val SKY_FLEET_REACH_IN = SKY_FLEET.maxOf { (width, end, _) -> width + end }.dp
// "Paper Balloon" in the display face: its width over its font size.
private const val TITLE_ASPECT = 6.375f
// Made once: the fleet is drawn every frame.
private val FLEET_PAPER = Fleet.map { ColorFilter.tint(it) }
private val FLEET_FOLDS = FleetDeep.map { ColorFilter.tint(it) }
private const val SKY_BALLOON_ASPECT = 60f / 87.45f // res/drawable/sky_balloon.xml's viewport
// How far a balloon bobs either way, as a share of its width.
private const val SKY_FLEET_BOB = 0.06f
// How far below the status bar the fleet reaches at the bottom of its bob.
private val SKY_FLEET_REACH = SKY_FLEET.maxOf { (width, _, top) -> top + width / SKY_BALLOON_ASPECT + width * SKY_FLEET_BOB }.dp
// Each balloon's bob, in seconds per cycle — no two alike, so the fleet never moves as one.
private val SKY_FLEET_BOB_S = listOf(6.2f, 5.1f, 7.3f)
// The smallest target a balloon gets: the small ones are far narrower than a finger.
private val SKY_BALLOON_TARGET = 48.dp
private const val TAPS_TO_SLIP = 5
// A slipped balloon's rise: slow off the knot and quickening, and as far past the top of
// the screen as iOS's sky reaches, where a pull-down can show it going. The same pace as
// iOS's slipRise / slipCurve.
private const val SLIP_RISE_MS = 5000
// The moment it's gone before a new one inflates; taps on it count again from then (iOS:
// slipAway − slipRise).
private const val SLIP_PAUSE_MS = 300L
private val SLIP_EASING = CubicBezierEasing(0.55f, 0f, 1f, 1f)
private val SLIP_BEYOND = 800.dp
private const val TAP_RUN_GAP_MS = 1500L
private const val TWO_PI = 2 * PI.toFloat()
private const val SHOOTING_STAR_ANGLE = 25 * PI.toFloat() / 180
private const val SHOOTING_STAR_MS = 900
// Late enough that a quick visit never sees it, early enough that a lingering one might.
private val SHOOTING_STAR_AFTER_MS = 10_000L..40_000L
// Once a launch: a second visit to the night sky doesn't get another.
private var shootingStarShown = false
// A weak phone, or one saving power, keeps the bob and twinkle still; read when the sky
// starts moving.
private fun skyHeldStill(context: Context): Boolean =
  context.getSystemService(PowerManager::class.java).isPowerSaveMode ||
    context.getSystemService(ActivityManager::class.java).isLowRamDevice

// A balloon slipping its string swells slowly, in CONTRACT.md §12's notation.
private const val SLIP_HAPTIC = "slow_rise,0.5,0"
