package games.paperballoon.controller.ui.legal

import games.paperballoon.controller.SharedSpec
import games.paperballoon.controller.objects
import games.paperballoon.controller.ui.components.shouldRetryDocument
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Runs the shared cases in tests/legal-links.json — the iOS port runs the same file
 * (LegalLinksTests.swift). Robolectric for android.net.Uri, which the check parses with.
 */
@RunWith(RobolectricTestRunner::class)
class LegalLinksTest {

  private val spec = SharedSpec.load("legal-links")

  @Test
  fun legalDocUrl() {
    for (case in spec.objects("cases")) {
      val input = case.getString("input")
      assertEquals(input, input.takeIf { case.getBoolean("legal") }, LegalLinks.legalDocUrl(input))
    }
  }

  @Test
  fun documentErrors() {
    for (case in spec.objects("responses")) {
      val retry = shouldRetryDocument(case.getBoolean("mainFrame"), case.getInt("status"))
      assertEquals("$case", case.getBoolean("retry"), retry)
    }
  }
}
