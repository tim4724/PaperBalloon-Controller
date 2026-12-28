package games.paperballoon.controller

import android.content.Intent
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import games.paperballoon.controller.testing.RelayRoom
import org.junit.Assert.assertEquals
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
        // The sheet asks for focus once its window has it, a frame or more after it opens.
        compose.waitUntil(5_000) { compose.onAllNodes(hasSetTextAction() and isFocused()).fetchSemanticsNodes().isNotEmpty() }
        field.performTextInput(expired)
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

  // Outlasts one lost room lookup: 5 s to time out, then ROOM_POLL_MS until the next.
  private fun awaitText(text: String) = compose.waitUntil(30_000) {
    compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
  }

  @Test fun lostRoomShowsRejoinInstructions() {
    val html = instrumentation.context.assets.open("room-lost.html").bufferedReader().use { it.readText() }
    LoopbackPage("/LOST01", html).use { page ->
      val intent = Intent(Intent.ACTION_VIEW, page.url.toUri(), context, MainActivity::class.java)
      ActivityScenario.launch(MainActivity::class.java).use { scenario ->
        // The dock can open a game while the top of the catalog is off screen.
        awaitText(context.getString(R.string.games_title))
        compose.onNode(hasScrollAction()).performSemanticsAction(SemanticsActions.ScrollBy) { scrollBy ->
          check(scrollBy(0f, context.resources.displayMetrics.heightPixels.toFloat()))
        }
        compose.waitForIdle()
        scenario.onActivity { activity ->
          // onNewIntent replaces the intent ActivityScenario uses to identify this activity.
          val launch = activity.intent
          instrumentation.callActivityOnNewIntent(activity, intent)
          activity.intent = launch
        }
        compose.waitUntil(30_000) { scenario.evalJs("document.title") == "Room recovery" }
        scenario.evalJs("document.querySelector('#lose').click()")
        val message = context.getString(R.string.game_end_room_lost)
        awaitText(message)
        compose.onNodeWithText(message).assertIsDisplayed()
        // The banner's LaunchedEffect runs on Compose's test clock.
        compose.mainClock.advanceTimeBy(5_000)
        compose.onNodeWithText(message).assertDoesNotExist()
      }
    }
  }

  @Test fun backgroundDisconnectsAndReturnReclaimsThePlayerSlot() {
    val html = instrumentation.context.assets.open("reconnect.html").bufferedReader().use { it.readText() }
    RelayRoom(CONTRACT_PAGE).use { room ->
      LoopbackPage("/controller", html).use { page ->
        val url = "${page.url}#${room.code}"
        val intent = Intent(Intent.ACTION_VIEW, url.toUri(), context, MainActivity::class.java)
        ActivityScenario.launch<MainActivity>(intent).use { scenario ->
          compose.waitUntil(30_000) { scenario.evalJs("document.title") == "Connected" }
          val slot = room.await("peer_joined").getInt("index")
          // A stopped activity dispatches pagehide. Wait for the display to see the
          // disconnect before bringing the controller back into the foreground.
          scenario.moveToState(Lifecycle.State.CREATED)
          assertEquals(slot, room.await("peer_left", 10).getInt("index"))
          scenario.moveToState(Lifecycle.State.RESUMED)
          compose.waitUntil(10_000) { scenario.evalJs("document.title") == "Reconnected 1" }
          assertEquals(slot, room.await("peer_joined").getInt("index"))
        }
      }
    }
  }
}
