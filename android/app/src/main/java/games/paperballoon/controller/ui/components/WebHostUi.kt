package games.paperballoon.controller.ui.components

import android.webkit.WebView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import games.paperballoon.controller.R

/**
 * Deny a hardened top-level WebView any local-file access — belt-and-suspenders for
 * the remote content it hosts (the game controller, the legal pages). Kept in one
 * place so both hosts stay locked down identically.
 */
fun WebView.denyLocalFileAccess() {
  settings.allowFileAccess = false
  settings.allowContentAccess = false
  @Suppress("DEPRECATION")
  settings.allowFileAccessFromFileURLs = false
  @Suppress("DEPRECATION")
  settings.allowUniversalAccessFromFileURLs = false
}

/** HTTP errors complete a navigation, but the main document still needs Retry. */
internal fun shouldRetryDocument(mainFrame: Boolean, status: Int) = mainFrame && status >= 400

/**
 * Opaque "couldn't reach the server / try again" cover shown over a dead WebView
 * (host unreachable) — same copy and shape in the game host and the legal doc viewer.
 * [background] differs: the surface over a live game page, the screen background as a
 * standalone state; the text color follows it. It takes the touches, so the dead page
 * beneath can't be tapped.
 */
@Composable
fun ServerUnreachableRetry(
  onRetry: () -> Unit,
  modifier: Modifier = Modifier,
  background: Color = MaterialTheme.colorScheme.background,
) {
  Column(
    modifier
      .pointerInput(Unit) {}
      .fillMaxSize()
      .background(background)
      .padding(horizontal = 32.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.Center,
  ) {
    Text(
      // Short form — the Retry button already says "try again".
      stringResource(R.string.error_server_unreachable_short),
      style = MaterialTheme.typography.bodyLarge,
      color = contentColorFor(background),
      textAlign = TextAlign.Center,
    )
    Spacer(Modifier.height(24.dp))
    Button(onClick = onRetry, modifier = Modifier.heightIn(min = 52.dp)) {
      Text(stringResource(R.string.action_retry), style = MaterialTheme.typography.titleMedium)
    }
  }
}

/**
 * "Joining…" cover over a page that hasn't painted yet: home shows it while the relay
 * resolves a code, the game host while the controller loads, so one join reads as a
 * single loading screen. Only [message] differs — home hasn't discovered the game yet,
 * the host names it. It takes the touches: home beneath it must not open a sheet or start
 * another join, nor the page be tapped before it has painted.
 */
@Composable
fun JoiningCover(message: String, modifier: Modifier = Modifier) {
  Box(
    modifier.pointerInput(Unit) {}.fillMaxSize().background(MaterialTheme.colorScheme.surface),
    contentAlignment = Alignment.Center,
  ) {
    Column(
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      CircularProgressIndicator()
      Text(
        message,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}
