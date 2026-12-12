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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import games.paperballoon.controller.R
import games.paperballoon.controller.theme.FleetDusk
import games.paperballoon.controller.theme.FleetDuskNight
import games.paperballoon.controller.theme.FleetGold
import games.paperballoon.controller.theme.FleetSea
import games.paperballoon.controller.theme.FleetSunset
import games.paperballoon.controller.theme.FleetSunsetNight
import games.paperballoon.controller.theme.SkyLight
import games.paperballoon.controller.theme.SkyNight
import games.paperballoon.controller.theme.isDark
import games.paperballoon.controller.ui.components.stableScreenInsets
import games.paperballoon.controller.ui.game.GameHaptics
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

// The home sky behind the catalog, scrolling with it. One dusk: lilac at the zenith, peach
// at the horizon, fading into the paper by the first card — with flat white clouds by day;
// by night its afterglow, a faint rose low and wide at the horizon, with the clouds gone
// and the stars out. The fleet flies beside the large title: the sunset
// balloon leads, sea, gold and dusk follow. Placed in dp from the top of the screen (sky)
// or the bottom of the status bar (the fleet, which keeps station with the title) and
// from the right edge; iOS's SkyBackdrop draws the same sky around its own title.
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
  val reach = with(density) { (if (dark) maxOf(fleetReach, SKY_STARS_REACH) else fleetReach).toPx() }
  val inView by remember(reach) { derivedStateOf { scrolled() < reach } }
  val reduceMotion = rememberCoroutineScope().coroutineContext[MotionDurationScale]?.scaleFactor == 0f
  val alive = moving && inView && !reduceMotion
  LaunchedEffect(alive) {
    if (!alive || skyHeldStill(context)) {
      return@LaunchedEffect
    }
    val origin = withInfiniteAnimationFrameNanos { it } - (time * 1e9f).toLong()
    while (true) withInfiniteAnimationFrameNanos { time = (it - origin) / 1e9f }
  }
  val shootingStar = remember { Animatable(0f) }
  val shootingFrom = remember { Offset(Random.nextFloat() * 0.4f + 0.05f, Random.nextFloat() * 100f + 20f) }
  LaunchedEffect(dark, alive) {
    // First, so a flight this effect's last run was cancelled in doesn't stay drawn.
    shootingStar.snapTo(0f)
    if (!dark || !alive || shootingStarShown) return@LaunchedEffect
    delay(Random.nextLong(SHOOTING_STAR_AFTER_MS.first, SHOOTING_STAR_AFTER_MS.last))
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
  LaunchedEffect(taps) {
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
    Canvas(Modifier.fillMaxSize()) {
      val paperAt = SKY_PAPER_DP.dp.toPx()
      // Past the top of the screen, as far as a pull can reach.
      val above = SKY_ABOVE.toPx()
      drawRect(if (dark) SkyNight[0] else SkyLight[0], Offset(0f, -above), Size(size.width, above))
      drawRect(
        if (dark) {
          Brush.verticalGradient(
            0f to SkyNight[0], SKY_NIGHT_MID_DP / SKY_PAPER_DP to SkyNight[1],
            SKY_NIGHT_HORIZON_DP / SKY_PAPER_DP to SkyNight[2], 1f to scheme.background, endY = paperAt,
          )
        } else {
          Brush.verticalGradient(
            0f to SkyLight[0], SKY_HORIZON_DP / SKY_PAPER_DP to SkyLight[1], 1f to scheme.background, endY = paperAt,
          )
        },
        // Below the last stop the activity's Surface already supplies the paper colour.
        size = Size(size.width, minOf(size.height, paperAt)),
      )
      if (!dark) {
        for (cloud in SKY_CLOUDS) {
          // A puff: a rounded bar with three circles rising from it, on a 200×90 grid.
          val s = cloud.width.dp.toPx() / 200f
          val left = if (cloud.fromRight) size.width + cloud.x.dp.toPx() - cloud.width.dp.toPx() else cloud.x.dp.toPx()
          val top = cloud.y.dp.toPx()
          drawRoundRect(Color.White, Offset(left + 16 * s, top + 52 * s), Size(168 * s, 34 * s), CornerRadius(17 * s))
          drawCircle(Color.White, 30 * s, Offset(left + 62 * s, top + 54 * s))
          drawCircle(Color.White, 38 * s, Offset(left + 106 * s, top + 44 * s))
          drawCircle(Color.White, 24 * s, Offset(left + 150 * s, top + 58 * s))
        }
      }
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
    val fleet = listOf(
      if (dark) FleetSunsetNight else FleetSunset,
      FleetSea,
      FleetGold,
      if (dark) FleetDuskNight else FleetDusk,
    )
    SKY_FLEET.forEachIndexed { i, (width, end, top) ->
      val brush = Brush.verticalGradient(fleet[i])
      val period = SKY_FLEET_BOB_S[i]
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
              this@drawWithContent.drawContent()
            }
          }
          // The silhouette becomes a mask for the balloon's gradient.
          .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
          .drawWithContent {
            drawContent()
            drawRect(brush, blendMode = BlendMode.SrcIn)
          },
      )
    }
    HiddenSky(
      dark,
      craft = if (dark) NIGHT_CRAFT else DAY_CRAFT,
      flight = { craftFlown + (hiddenSkyAt?.let { time - it } ?: 0f) },
      width = { widthPx },
      lift = statusTop + HIDDEN_SKY_LIFT,
    )
  }
}

// Above the top of the screen, for a pull-down to find: a craft towing a banner just out
// of sight, flying right a little further with each pull, and above it, for a firmer
// pull, the sun by day or a crescent moon among a few more stars by night. Both start at
// the left: the chips a pull draws them past sit at the right, and the name chip grows
// with the name. Laid out from its own top, HIDDEN_SKY_ABOVE over the top of the screen
// and [lift] further. iOS: SkyBackdrop.swift's HiddenSky.
@Composable
private fun HiddenSky(dark: Boolean, craft: SkyCraft, flight: () -> Float, width: () -> Int, lift: Dp) {
  val onSurface = MaterialTheme.colorScheme.onSurface
  Box(
    Modifier
      .fillMaxWidth()
      .height(HIDDEN_SKY_ABOVE - HIDDEN_SKY_BELOW)
      .offset(y = -HIDDEN_SKY_ABOVE - lift),
  ) {
    Canvas(Modifier.fillMaxSize()) {
      if (dark) {
        for ((x, y, r) in HIDDEN_SKY_STARS) drawCircle(onSurface.copy(alpha = 0.75f), r.dp.toPx(), Offset(x * size.width, y.dp.toPx()))
      }
      val orb = Offset(size.width * 0.13f, HIDDEN_SKY_ORB.toPx())
      if (dark) {
        // The moon: a crescent cut from a full disc.
        val r = 19.dp.toPx()
        val moon = Path.combine(
          PathOperation.Difference,
          Path().apply { addOval(Rect(orb, r)) },
          Path().apply { addOval(Rect(orb + Offset(12.dp.toPx(), -9.dp.toPx()), r)) },
        )
        drawPath(moon, onSurface)
      } else {
        drawCircle(FleetGold[1].copy(alpha = 0.25f), 33.dp.toPx(), orb)
        val r = 22.dp.toPx()
        drawCircle(Brush.verticalGradient(FleetGold.reversed(), startY = orb.y - r, endY = orb.y + r), r, orb)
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
// From the hidden sky's top: the craft's top edge, 26dp above its bottom, and the sun or
// moon's middle, 70 above it.
private val CRAFT_TOP = 164.dp
private val HIDDEN_SKY_ORB = 120.dp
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

// How far the sky reaches past the top of the screen, for a pull to show.
private val SKY_ABOVE = 1000.dp
// The sky's stops, in dp from the top of the screen: the horizon (peach), the night's
// halfway colour and its rose horizon, and where either sky has become the paper.
private const val SKY_HORIZON_DP = 220f
private const val SKY_NIGHT_MID_DP = 150f
private const val SKY_NIGHT_HORIZON_DP = 330f
private const val SKY_PAPER_DP = 520f
// x as a fraction of the width, y in dp from the top of the screen, radius dp.
private val SKY_STARS = listOf(
  Triple(0.08f, 40f, 1.2f), Triple(0.31f, 90f, 1f), Triple(0.51f, 30f, 1.3f), Triple(0.77f, 70f, 1f),
  Triple(0.92f, 150f, 1.2f), Triple(0.18f, 190f, 1f), Triple(0.64f, 210f, 1.1f), Triple(0.85f, 300f, 1f),
  Triple(0.10f, 330f, 1.2f), Triple(0.46f, 390f, 1f), Triple(0.15f, 20f, 0.8f), Triple(0.41f, 60f, 1.2f),
  Triple(0.62f, 120f, 0.9f), Triple(0.87f, 30f, 1f), Triple(0.05f, 110f, 1.3f), Triple(0.28f, 150f, 0.8f),
  Triple(0.74f, 160f, 1.1f), Triple(0.95f, 210f, 0.9f), Triple(0.38f, 230f, 1f), Triple(0.21f, 260f, 1.2f),
  Triple(0.56f, 280f, 0.8f), Triple(0.77f, 250f, 1.3f), Triple(0.08f, 370f, 0.9f), Triple(0.33f, 340f, 1.1f),
  Triple(0.67f, 350f, 0.8f), Triple(0.90f, 380f, 1.2f), Triple(0.49f, 410f, 0.9f), Triple(0.95f, 100f, 0.8f),
)
private val SKY_STARS_REACH = SKY_STARS.maxOf { (_, y, r) -> y + r }.dp
// Clouds: left dp (from the screen's right edge when fromRight), top dp from the top of
// the screen, width dp. One overflows the left edge, one drifts behind the fleet at the
// right — never behind the chips or over the status line below the title.
private class Cloud(val x: Float, val y: Float, val width: Float, val fromRight: Boolean)
private val SKY_CLOUDS = listOf(
  Cloud(-12f, 46f, 118f, fromRight = false), Cloud(-10f, 96f, 150f, fromRight = true), Cloud(118f, 24f, 54f, fromRight = false),
)
// The fleet in colour order (sunset, sea, gold, dusk): width dp, end margin dp, top dp
// below the status bar. The sunset is the biggest; the rest fly smaller and further off.
private val SKY_FLEET = listOf(
  Triple(40f, 48f, 62f), Triple(24f, 104f, 94f), Triple(15f, 20f, 56f), Triple(17f, 5f, 92f),
)
private const val SKY_BALLOON_ASPECT = 58f / 82.43f // res/drawable/sky_balloon.xml's viewport
// How far a balloon bobs either way, as a share of its width.
private const val SKY_FLEET_BOB = 0.06f
// How far below the status bar the fleet reaches at the bottom of its bob.
private val SKY_FLEET_REACH = SKY_FLEET.maxOf { (width, _, top) -> top + width / SKY_BALLOON_ASPECT + width * SKY_FLEET_BOB }.dp
// Each balloon's bob, in seconds per cycle — no two alike, so the fleet never moves as one.
private val SKY_FLEET_BOB_S = listOf(6.2f, 5.1f, 7.3f, 5.7f)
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
