package games.paperballoon.controller

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import games.paperballoon.controller.theme.PaperBalloonTheme
import games.paperballoon.controller.ui.legal.WebDocScreen
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LegalPageTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @Test fun retryLoadsTheOriginalDocumentAfterServiceRecovers() {
    val html = "<title>Recovered document</title><p>Recovered document</p>"
    LoopbackPage("/privacy", html, available = false).use { server ->
      compose.setContent {
        PaperBalloonTheme {
          WebDocScreen(server.url, "Privacy", "Imprint", {}, {})
        }
      }
      // Wait until the error document has finished. A late onPageStarted must
      // not erase the retry state set by onReceivedHttpError.
      fun awaitDocument(title: String) = compose.waitUntil(15_000) {
        compose.runOnIdle {
          val page = compose.activity.window.decorView.findWebView()
          page?.title == title && page.progress == 100
        }
      }
      awaitDocument("Failed document")
      val retry = compose.onNodeWithText(compose.activity.getString(R.string.action_retry))
      retry.assertIsDisplayed()
      server.available = true
      retry.performClick()
      awaitDocument("Recovered document")
      retry.assertDoesNotExist()
    }
  }
}
