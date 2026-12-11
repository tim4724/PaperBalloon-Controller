package games.paperballoon.controller.ui.main

import android.view.MotionEvent
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChangeIgnoreConsumed
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlinx.coroutines.flow.collectLatest

/**
 * Whether the home list moves slowly on screen, fling and band alike. While either runs, the
 * list takes every touch to stop it, however slowly it is moving, so a tap on a card
 * crawling to rest (most often the band settling after a fling hit an end) only stops
 * it. [isSlow] lets [tapThroughSlowList] open the card then.
 *
 * Android only, on purpose: the slow tail is our own iOS-style band, which stock Android
 * lists don't have. iOS keeps its system scroll view, whose bounce its users know.
 */
internal class SlowList {
  // Read on a touch-down, before the list stops.
  var isSlow = false
}

@Composable
internal fun rememberSlowList(scroll: ScrollState, band: RubberBand): SlowList {
  val slowSpeed = with(LocalDensity.current) { SLOW_LIST.toPx() }
  val list = remember { SlowList() }
  LaunchedEffect(list, scroll, band, slowSpeed) {
    snapshotFlow { scroll.isScrollInProgress || band.isInProgress }.collectLatest { moving ->
      list.isSlow = false
      if (!moving) return@collectLatest
      // Speed over the last two frames, so a frame sampled before the list moved, or one
      // of the scroll's whole-pixel steps, weighs half.
      val ys = FloatArray(2)
      val times = LongArray(2)
      var frames = 0
      while (true) {
        withFrameNanos { now ->
          val y = scroll.value - band.offset
          val slot = frames % 2
          if (frames >= 2) list.isSlow = abs(y - ys[slot]) * 1e9f / (now - times[slot]) < slowSpeed
          ys[slot] = y
          times[slot] = now
          frames++
        }
      }
    }
  }
  return list
}

/**
 * A tap that lands while [list] is slow: the list stops, as for any touch, and [onTap]
 * runs too. The list consumes that touch, so the card's own click never sees it; this
 * reads it regardless. Only a touch the list took: on a list at rest the card's own click
 * has it, and both would open the card.
 */
internal fun Modifier.tapThroughSlowList(list: SlowList, onTap: () -> Unit) = pointerInput(list) {
  awaitEachGesture {
    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
    if (!down.isConsumed || !list.isSlow) return@awaitEachGesture
    // The card moves with a finger that drags the list, so a drag is told by the finger's
    // own travel, not by where it is on the card.
    var travel = Offset.Zero
    while (true) {
      val event = awaitPointerEvent(PointerEventPass.Initial)
      // A second finger makes it no tap. Neither does a touch the system took back: Compose
      // ends that with a made-up release, with no MotionEvent behind it.
      if ((event.motionEvent?.pointerCount ?: 1) > 1) return@awaitEachGesture
      val change = event.changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
      travel += change.positionChangeIgnoreConsumed()
      if (travel.getDistance() > viewConfiguration.touchSlop) return@awaitEachGesture
      if (!change.pressed) {
        if (event.motionEvent?.actionMasked == MotionEvent.ACTION_UP) onTap()
        return@awaitEachGesture
      }
    }
  }
}

// Below this the list is close enough to still that a tap means the card under it.
// 90 dp a second is a dp a frame at 90 Hz.
private val SLOW_LIST = 90.dp
