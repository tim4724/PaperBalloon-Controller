package games.paperballoon.controller

import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import games.paperballoon.controller.testing.RelayRoom
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RoomJourneyTest {
  @get:Rule val compose = createEmptyComposeRule()
  @get:Rule val settings = TestDeviceSettings()
  private val instrumentation = InstrumentationRegistry.getInstrumentation()
  private val context = instrumentation.targetContext

  @Before fun seed() {
    settings.prepare()
    seedDevice()
  }

  @Test fun expiredCodeThenJoinLeaveAndRejoin() {
    val expired = RelayRoom(CONTRACT_PAGE).use {
      it.expire()
      it.code
    }
    // The static controller URL deliberately omits the code. Rejoin must keep the typed one.
    RelayRoom(CONTRACT_PAGE).use { room ->
      ActivityScenario.launch(MainActivity::class.java).use { scenario ->
        val enter = context.getString(R.string.enter_code_manually)
        compose.onNodeWithContentDescription(enter).performClick()
        val field = compose.onNode(hasSetTextAction())
        field.assertIsFocused().performTextInput(expired)
        awaitText(context.getString(R.string.error_room_not_found))
        field.assertIsFocused().performTextInput(room.code.take(5))
        field.performTextInput(room.code.takeLast(1))
        compose.awaitContractPage(scenario)
        scenario.evalJs("document.querySelector('#leave').click()")
        awaitText(room.code)
        compose.onNodeWithText(room.code, substring = true).performClick()
        compose.awaitContractPage(scenario)
        // Nearby discovery can still find a live room, even without a rejoin card.
        room.expire()
        scenario.evalJs("document.querySelector('#endfirst').click()")
        awaitText(context.getString(R.string.game_end_room_full))
        compose.waitUntil(5_000) {
          compose.onAllNodesWithText(room.code, substring = true).fetchSemanticsNodes().isEmpty()
        }
      }
    }
  }

  private fun awaitText(text: String) = compose.waitUntil(15_000) {
    compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
  }
}
