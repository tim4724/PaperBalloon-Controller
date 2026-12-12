package games.paperballoon.controller.ui.legal

import games.paperballoon.controller.ui.components.shouldRetryDocument
import org.json.JSONArray
import org.json.JSONObject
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

  // tests/ is on the unit-test resource path (app/build.gradle.kts).
  private val spec = JSONObject(javaClass.getResource("/legal-links.json")!!.readText())

  @Test
  fun legalDocUrl() {
    for (case in spec.getJSONArray("cases").objects()) {
      val input = case.getString("input")
      assertEquals(input, input.takeIf { case.getBoolean("legal") }, LegalLinks.legalDocUrl(input))
    }
  }

  @Test
  fun documentErrors() {
    for (case in spec.getJSONArray("responses").objects()) {
      val retry = shouldRetryDocument(case.getBoolean("mainFrame"), case.getInt("status"))
      assertEquals("$case", case.getBoolean("retry"), retry)
    }
  }

  private fun JSONArray.objects() = List(length()) { getJSONObject(it) }
}
