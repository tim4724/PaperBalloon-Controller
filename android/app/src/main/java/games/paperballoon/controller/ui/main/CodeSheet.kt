package games.paperballoon.controller.ui.main

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import games.paperballoon.controller.R
import games.paperballoon.controller.data.ROOM_CODE_LENGTH
import games.paperballoon.controller.data.roomCodeEdit
import games.paperballoon.controller.ui.components.KeyboardSheet
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Six boxes share one text field. The sixth character submits the code. A full
 * pasted code replaces partial input after trimming, and a pasted link works like
 * a scan. Invalid or overlong edits nudge the row and preserve the previous input.
 * While [loading], the field keeps focus and ignores edits. A relay [error] shakes
 * and clears the row for another attempt.
 */
@Composable
fun CodeSheet(
  loading: Boolean,
  error: String?,
  /** The player changed the code after an error, which no longer applies. */
  onEdit: () -> Unit,
  onSubmit: (String) -> Unit,
  /** Closing has begun: a code still resolving no longer joins. */
  onClosing: () -> Unit,
  onDismiss: () -> Unit,
) {
  val code = remember { TextFieldState() }
  var focused by remember { mutableStateOf(false) }
  val shake = remember { Animatable(0f) }
  val scope = rememberCoroutineScope()
  val density = LocalDensity.current
  val reduceMotion = scope.coroutineContext[MotionDurationScale]?.scaleFactor == 0f
  fun nudge(width: Dp) {
    if (reduceMotion) return
    scope.launch { shake.shake(with(density) { width.toPx() }) }
  }
  LaunchedEffect(error) {
    if (error == null) return@LaunchedEffect
    // A fresh start rather than hunting for the wrong character.
    code.clearText()
    // In `scope`: the next keystroke clears the error, and a shake cancelled with this
    // effect would leave the row off-centre.
    nudge(12.dp)
  }

  val accept = InputTransformation {
    val old = originalText.toString()
    val new = asCharSequence().toString()
    if (loading || new == old) {
      revertAllChanges()
      return@InputTransformation
    }
    val edit = roomCodeEdit(old, new)
    if (edit == null) {
      revertAllChanges()
      nudge(5.dp)
      return@InputTransformation
    }
    if (edit.shown != new) replace(0, length, edit.shown)
    selection = TextRange(length)
    if (error != null) onEdit()
    edit.submit?.let(onSubmit)
  }

  KeyboardSheet(fullHeight = false, color = null, onClosed = onDismiss, onClosing = onClosing) { _, focus ->
    Column(
      Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 28.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      Text(stringResource(R.string.enter_room_code), style = MaterialTheme.typography.titleLarge)
      val label = stringResource(R.string.room_code)
      BasicTextField(
        // The caret always at the end: the boxes fill left to right.
        state = code,
        inputTransformation = accept,
        lineLimits = TextFieldLineLimits.SingleLine,
        // A Base58 code is not a word: the password layout keeps suggestions, correction
        // and the keyboard's learning out of it (the boxes show it in the clear).
        keyboardOptions = KeyboardOptions(
          keyboardType = KeyboardType.Password,
          capitalization = KeyboardCapitalization.None,
          autoCorrectEnabled = false,
          imeAction = ImeAction.Done,
        ),
        textStyle = TextStyle(color = Color.Transparent),
        cursorBrush = SolidColor(Color.Transparent),
        modifier = Modifier
          .fillMaxWidth()
          .focusRequester(focus)
          .onFocusChanged { focused = it.isFocused }
          .graphicsLayer { translationX = shake.value }
          .semantics { contentDescription = label },
        decorator = { field ->
          Box {
            Box(Modifier.clearAndSetSemantics { }) {
              CodeBoxes(code.text.toString(), active = focused && !loading, failed = error != null)
            }
            // The real field, drawn clear: it takes the input, the boxes show it.
            Box(Modifier.alpha(0f)) { field() }
          }
        },
      )
      // The hint keeps its room under whatever stands in for it, so the sheet never
      // changes height.
      Box {
        val style = MaterialTheme.typography.bodyMedium
        val color = MaterialTheme.colorScheme.onSurfaceVariant
        Text(
          stringResource(R.string.code_hint),
          style = style,
          color = color,
          modifier = if (loading || error != null) Modifier.alpha(0f).clearAndSetSemantics { } else Modifier,
        )
        if (loading) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            Text(stringResource(R.string.joining), style = style, color = color)
          }
        } else if (error != null) {
          Text(
            error,
            style = style,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
          )
        }
      }
    }
  }
}

@Composable
private fun CodeBoxes(code: String, active: Boolean, failed: Boolean) {
  Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    repeat(ROOM_CODE_LENGTH) { i ->
      CodeBox(code.getOrNull(i), active = active && i == code.length, failed = failed, Modifier.weight(1f))
    }
  }
}

// One character's box: it pops in when typed; the next box to fill carries a blinking
// caret.
@Composable
private fun CodeBox(character: Char?, active: Boolean, failed: Boolean, modifier: Modifier) {
  val scheme = MaterialTheme.colorScheme
  val shape = RoundedCornerShape(12.dp)
  val border by animateColorAsState(
    when {
      failed -> scheme.error
      active -> scheme.primary
      else -> Color.Transparent
    },
    tween(150),
    label = "codeBoxBorder",
  )
  Box(
    modifier.heightIn(min = 58.dp).background(scheme.surfaceContainerHighest, shape).border(2.dp, border, shape),
    contentAlignment = Alignment.Center,
  ) {
    if (character != null) {
      // Keyed on the character, so a new one pops in from small.
      val pop = remember(character) { Animatable(0.4f) }
      LaunchedEffect(pop) { pop.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow)) }
      Text(
        character.toString(),
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.SemiBold,
        fontSize = 28.sp,
        modifier = Modifier.graphicsLayer {
          scaleX = pop.value
          scaleY = pop.value
          alpha = ((pop.value - 0.4f) / 0.6f).coerceIn(0f, 1f)
        },
      )
    } else if (active) {
      Caret()
    }
  }
}

@Composable
private fun Caret() {
  // On and off like Android's own text cursor. A fade would redraw the sheet on every
  // frame it is up; a toggle redraws it only when it flips.
  var on by remember { mutableStateOf(true) }
  LaunchedEffect(Unit) {
    if (coroutineContext[MotionDurationScale]?.scaleFactor == 0f) return@LaunchedEffect
    while (true) {
      delay(CARET_BLINK_MS)
      on = !on
    }
  }
  Box(
    Modifier
      .width(2.dp)
      .height(26.dp)
      .alpha(if (on) 1f else 0f)
      .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(1.dp)),
  )
}

// The platform cursor's half period (android.widget.Editor's BLINK).
private const val CARET_BLINK_MS = 500L

// A quick side-to-side that settles back.
private suspend fun Animatable<Float, AnimationVector1D>.shake(widthPx: Float) {
  for ((i, x) in listOf(-1f, 1f, -0.8f, 0.8f, -0.4f, 0f).withIndex()) {
    animateTo(x * widthPx, tween(if (i == 0) 50 else 70))
  }
}
