package games.paperballoon.controller.ui.main

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.editableText
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import games.paperballoon.controller.R
import games.paperballoon.controller.data.FunnyName
import games.paperballoon.controller.data.Profile
import games.paperballoon.controller.theme.DisplayFont
import games.paperballoon.controller.theme.isDark
import games.paperballoon.controller.ui.components.KeyboardSheet

/** Below this window height the keyboard leaves too little room to stack — see [ProfileSheet]. */
internal val COMPACT_HEIGHT_BREAKPOINT = 480.dp

/**
 * Name-only identity sheet. The primary button stays disabled until a non-blank
 * name is entered — you can't persist an empty profile.
 *
 * Two layouts: stacked, and — on a screen too short to fit it above the keyboard — the
 * field and button sharing a row with the title dropped. The title is what goes because
 * the field can show its own placeholder.
 *
 * Opens with the keyboard up in both. Portrait is content-height and rides on top of
 * the keyboard; landscape fills the screen at the keyboard's width and the keyboard
 * slides in over its lower part, as on iOS, with a close button in the row since there
 * is no backdrop left to tap.
 *
 * [KeyboardSheet], not Material's: see there for why.
 */
@Composable
fun ProfileSheet(
  initial: Profile?,
  onDismiss: () -> Unit,
  onSave: (Profile) -> Unit,
  // In-game: the host passes the game's theme-color to tint the sheet surface.
  surfaceTint: Color? = null,
) {
  // A TextFieldValue so the cursor starts at the end: the sheet focuses the field
  // itself, and a String field would put it at the start.
  var name by remember {
    val text = initial?.name.orEmpty()
    mutableStateOf(TextFieldValue(text, TextRange(text.length)))
  }

  val compact = LocalWindowInfo.current.containerDpSize.height < COMPACT_HEIGHT_BREAKPOINT

  // Set by Save; read once the sheet has slid out, so a save and a dismissal both get
  // to play the slide-out before the caller tears the sheet down.
  var saved by remember { mutableStateOf<Profile?>(null) }

  KeyboardSheet(
    fullHeight = compact,
    color = surfaceTint,
    onClosed = {
      val profile = saved
      if (profile != null) onSave(profile) else onDismiss()
    },
  ) { close, focus ->
    val save = {
      if (name.text.isNotBlank()) {
        saved = Profile(name.text.trim())
        close()
      }
    }
    Column(
      Modifier.fillMaxWidth().padding(
        start = if (compact) 8.dp else 20.dp,
        end = 20.dp,
        top = if (compact) 16.dp else 24.dp,
        bottom = if (compact) 20.dp else 28.dp,
      ),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      if (!compact) Text(stringResource(R.string.name), style = MaterialTheme.typography.titleLarge)

      // Keep the field in the same Row as the window resizes so it retains focus
      // and the keyboard stays open when the buttons move.
      Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        if (compact) {
          FilledTonalIconButton(onClick = close, modifier = Modifier.size(52.dp)) {
            Icon(Icons.Default.Close, contentDescription = stringResource(R.string.cancel))
          }
        }
        NameField(name, { name = it }, save, Modifier.weight(1f).focusRequester(focus))
        if (compact) SaveButton(name.text.isNotBlank(), save)
      }
      if (!compact) SaveButton(name.text.isNotBlank(), save, Modifier.fillMaxWidth())
    }
  }
}

/** The name's one field, with its rules and the dice. [large] is [NameScreen]'s look. */
@Composable
internal fun NameField(
  name: TextFieldValue,
  onName: (TextFieldValue) -> Unit,
  onSave: () -> Unit,
  modifier: Modifier = Modifier,
  large: Boolean = false,
) {
  val label = stringResource(R.string.name)
  val scheme = MaterialTheme.colorScheme
  val centered = MaterialTheme.typography.headlineSmall.copy(fontFamily = DisplayFont, textAlign = TextAlign.Center)
  // At night the cards' near-black would be a hole in the sky.
  val field = if (scheme.isDark) scheme.surfaceContainerHighest else scheme.surfaceContainerLow
  OutlinedTextField(
    value = name,
    onValueChange = { if (it.text.length <= 16) onName(it) },
    singleLine = true,
    textStyle = if (large) centered else LocalTextStyle.current,
    placeholder = {
      if (!large && LocalWindowInfo.current.containerDpSize.height < COMPACT_HEIGHT_BREAKPOINT) {
        Text(label, Modifier.fillMaxWidth())
      }
    },
    // A centred field's cursor would stand in the middle of a placeholder. As the empty
    // field's own text, the label has the cursor in front of it.
    visualTransformation = if (large && name.text.isEmpty()) {
      VisualTransformation {
        TransformedText(
          AnnotatedString(label, SpanStyle(color = scheme.onSurfaceVariant)),
          object : OffsetMapping {
            override fun originalToTransformed(offset: Int) = 0
            override fun transformedToOriginal(offset: Int) = 0
          },
        )
      }
    } else {
      VisualTransformation.None
    },
    // As wide as the dice and its margin, so the name stands in the middle.
    leadingIcon = if (large) { { Spacer(Modifier.size(56.dp)) } } else null,
    shape = if (large) CircleShape else OutlinedTextFieldDefaults.shape,
    colors = if (large) {
      OutlinedTextFieldDefaults.colors(
        focusedContainerColor = field,
        unfocusedContainerColor = field,
        focusedBorderColor = Color.Transparent,
        unfocusedBorderColor = Color.Transparent,
        cursorColor = scheme.tertiary,
        selectionColors = TextSelectionColors(scheme.tertiary, scheme.tertiary.copy(alpha = 0.4f)),
      )
    } else {
      OutlinedTextFieldDefaults.colors()
    },
    // A player name is a proper noun — correcting it is always wrong.
    keyboardOptions = KeyboardOptions(
      capitalization = KeyboardCapitalization.Words,
      autoCorrectEnabled = false,
      imeAction = ImeAction.Done,
    ),
    keyboardActions = KeyboardActions(onDone = { onSave() }),
    trailingIcon = {
      IconButton(onClick = {
        val random = FunnyName.random()
        onName(TextFieldValue(random, TextRange(random.length)))
      }, modifier = Modifier.padding(end = if (large) 8.dp else 0.dp)) {
        Icon(painterResource(R.drawable.ic_dice), contentDescription = stringResource(R.string.random_name))
      }
    },
    // Not every layout has a title, so the field names itself.
    modifier = modifier.semantics {
      contentDescription = label
      // What is typed, not the label the empty field shows.
      editableText = name.annotatedString
    },
  )
}

@Composable
private fun SaveButton(
  enabled: Boolean,
  onSave: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Button(
    onClick = onSave,
    enabled = enabled,
    modifier = modifier.heightIn(min = 52.dp),
  ) {
    Text(stringResource(R.string.save))
  }
}
