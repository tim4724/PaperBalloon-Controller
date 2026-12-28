package games.paperballoon.controller.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings

/** Keep the current screen if the device has no handler or refuses the hand-off. */
private fun Context.launchExternal(intent: Intent) {
  try {
    startActivity(intent)
  } catch (_: RuntimeException) {
    // Includes missing or restricted activities and unsupported URI schemes.
  }
}

internal fun Context.openUrl(uri: Uri, newTask: Boolean = false) {
  val view = Intent(Intent.ACTION_VIEW, uri)
  if (newTask) view.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
  launchExternal(view)
}

internal fun Context.shareUrl(url: String) {
  val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, url)
  launchExternal(Intent.createChooser(send, null))
}

internal fun Context.openAppSettings() {
  val app = Uri.fromParts("package", packageName, null)
  launchExternal(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, app))
}
