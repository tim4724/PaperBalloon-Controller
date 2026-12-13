package games.paperballoon.controller.data

import games.paperballoon.controller.SharedSpec
import games.paperballoon.controller.objects
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Runs the shared cases in tests/nearby-label.json — the iOS port runs the same file
 * (NearbyLabelTests.swift). Robolectric only for org.json, which reads the cases.
 */
@RunWith(RobolectricTestRunner::class)
class NearbyLabelTest {

  private val cases = SharedSpec.load("nearby-label").objects("cases")

  @Test
  fun sanitizeLabel() {
    for (case in cases) {
      val input = case.getString("input")
      assertEquals(input, case.getString("label"), sanitizeLabel(input))
    }
  }
}
