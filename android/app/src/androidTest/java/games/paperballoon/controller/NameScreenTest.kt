package games.paperballoon.controller

import android.content.Context
import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import games.paperballoon.controller.data.ProfileStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The name a player is asked for before their first game, and never again. */
@RunWith(AndroidJUnit4::class)
class NameScreenTest {
  @get:Rule val compose = createEmptyComposeRule()
  @get:Rule val settings = TestDeviceSettings()
  private val context = InstrumentationRegistry.getInstrumentation().targetContext

  @Before fun seed() {
    settings.prepare()
    seedDevice()
    context.getSharedPreferences("pb_profile", Context.MODE_PRIVATE).edit(commit = true) { clear() }
  }

  @Test fun firstGameAsksOnceAndJoinsUnderTheName() {
    val intent = Intent(Intent.ACTION_VIEW, CONTRACT_PAGE.toUri(), context, MainActivity::class.java)
    ActivityScenario.launch<MainActivity>(intent).use { scenario ->
      awaitNameField()
      compose.onNode(hasSetTextAction()).performTextInput("Sam")
      compose.onNodeWithText(context.getString(R.string.join)).assertIsEnabled().performClick()
      compose.awaitContractPage(scenario)
      assertEquals("Sam", scenario.evalJs("PaperBalloonHost.name"))
    }
    compose.inContractPage { assertEquals("Sam", it.evalJs("PaperBalloonHost.name")) }
  }

  @Test fun backGoesHomeWithoutSavingAName() {
    val intent = Intent(Intent.ACTION_VIEW, "https://hexstacker.com/ABCD".toUri(), context, MainActivity::class.java)
    ActivityScenario.launch<MainActivity>(intent).use {
      awaitNameField()
      compose.onNodeWithText("HexStacker").assertIsDisplayed()
      val field = compose.onNode(hasSetTextAction())
      field.assertTextEquals("")
      val play = compose.onNodeWithText(context.getString(R.string.join))
      play.assertIsNotEnabled()
      field.performTextInput("   ")
      play.assertIsNotEnabled()
      compose.onNodeWithContentDescription(context.getString(R.string.random_name)).performClick()
      play.assertIsEnabled()
      compose.onNodeWithContentDescription(context.getString(R.string.back)).performClick()
      compose.waitUntil(5_000) { compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isEmpty() }
      assertNull(ProfileStore.picked(context))
      compose.onNodeWithContentDescription(context.getString(R.string.name)).performClick()
      awaitNameField()
      compose.onNode(hasSetTextAction()).assertTextEquals("")
    }
  }

  private fun awaitNameField() =
    compose.waitUntil(15_000) { compose.onAllNodes(hasSetTextAction() and isFocused()).fetchSemanticsNodes().isNotEmpty() }
}
