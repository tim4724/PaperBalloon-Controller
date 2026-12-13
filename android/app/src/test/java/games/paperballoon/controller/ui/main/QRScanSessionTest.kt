package games.paperballoon.controller.ui.main

import games.paperballoon.controller.SharedSpec
import games.paperballoon.controller.objects
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class QRScanSessionTest {
  @Test fun scanSessions() {
    for (scenario in SharedSpec.load("qr-scan").objects("sessions")) {
      val session = QRScanSession()
      for ((index, step) in scenario.objects("steps").withIndex()) {
        val at = "${scenario.getString("name")}, step $index"
        var rejections = 0
        val result = when (step.optString("action")) {
          "cancel" -> session.finish(QRScanResult.Cancelled)
          "manual" -> session.finish(QRScanResult.EnterCode)
          "" -> {
            val codes = step.getJSONArray("codes")
            session.scan(List(codes.length(), codes::getString), emptyList()) { rejections++ }
          }
          else -> error(at)
        }
        val expected = step.getString("expect")
        assertEquals(at, if (expected == "reject") 1 else 0, rejections)
        val wanted = when (expected) {
          "reject", "ignore" -> null
          "manual" -> QRScanResult.EnterCode
          "cancel" -> QRScanResult.Cancelled
          else -> QRScanResult.Code(expected)
        }
        assertEquals(at, wanted, result)
      }
    }
  }
}
