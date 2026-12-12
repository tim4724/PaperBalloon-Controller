package games.paperballoon.controller

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CodeEntryTest {
  @get:Rule val compose = createAndroidComposeRule<MainActivity>()

  @Test fun rejectedPastePreservesPartialCodeAndAcceptsNextEdit() {
    val label = compose.activity.getString(R.string.enter_code_manually)
    compose.onNodeWithContentDescription(label).performClick()
    val field = compose.onNode(hasSetTextAction())
    fun shown() = field.fetchSemanticsNode().config[SemanticsProperties.EditableText].text

    field.performTextInput("A3")
    field.performTextInput("KX9pq")
    assertEquals("A3", shown())
    field.performTextInput("K")
    assertEquals("A3K", shown())
  }
}
