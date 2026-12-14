package games.paperballoon.controller

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import games.paperballoon.controller.data.Profile
import games.paperballoon.controller.theme.PaperBalloonTheme
import games.paperballoon.controller.ui.main.ProfileSheet
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProfileResizeTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @Test fun resizingKeepsTheDraftAndInputFocus() {
    val height = mutableStateOf(480.dp)
    compose.setContent {
      val window = object : WindowInfo by LocalWindowInfo.current {
        override val containerDpSize = DpSize(400.dp, height.value)
      }
      CompositionLocalProvider(LocalWindowInfo provides window) {
        PaperBalloonTheme { ProfileSheet(Profile("Alex"), {}, {}) }
      }
    }
    val field = compose.onNode(hasSetTextAction())
    val close = compose.onNodeWithContentDescription(compose.activity.getString(R.string.cancel))
    close.assertDoesNotExist()
    // The sheet asks for focus once its window has it, a frame or more after setContent.
    compose.waitUntil(5_000) { compose.onAllNodes(hasSetTextAction() and isFocused()).fetchSemanticsNodes().isNotEmpty() }
    field.performTextInput("a")
    compose.runOnIdle { height.value = 479.dp }
    close.assertExists()
    field.assertIsFocused().assertTextContains("Alexa")
    compose.runOnIdle { height.value = 600.dp }
    close.assertDoesNotExist()
    field.assertIsFocused().assertTextContains("Alexa")
  }
}
