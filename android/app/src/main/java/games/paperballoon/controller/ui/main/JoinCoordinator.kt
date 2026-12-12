package games.paperballoon.controller.ui.main

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import games.paperballoon.controller.data.Game
import games.paperballoon.controller.data.JoinOutcome
import games.paperballoon.controller.data.RoomDirectory
import games.paperballoon.controller.data.RoomLookup
import games.paperballoon.controller.data.resolveJoin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

/** One pending join per home screen. Only the latest request may navigate or report an error. */
internal class JoinCoordinator(
  private val scope: CoroutineScope,
  private val lookup: suspend (String) -> RoomLookup = RoomDirectory::lookup,
) {
  private enum class Progress { Cover, CodeSheet }

  private var job: Job? = null
  private var progress by mutableStateOf<Progress?>(null)
  val joining get() = progress == Progress.Cover
  val codeLoading get() = progress == Progress.CodeSheet
  var showCodeEntry by mutableStateOf(false)
    private set
  var codeError by mutableStateOf<Int?>(null)
    private set

  fun openCodeEntry() {
    codeError = null
    showCodeEntry = true
  }

  fun clearError() {
    codeError = null
  }

  // Cancel as the sheet starts sliding out. Its final dismissal must leave a
  // subsequent deep link alone.
  fun closeCodeEntry() {
    if (codeLoading) cancel()
  }

  fun dismissCodeEntry() {
    closeCodeEntry()
    showCodeEntry = false
    codeError = null
  }

  fun cancel() {
    job?.cancel()
    job = null
    progress = null
  }

  fun resolve(raw: String, games: List<Game>, fromCodeSheet: Boolean, complete: (JoinOutcome) -> Unit) {
    cancel()
    progress = if (fromCodeSheet) Progress.CodeSheet else Progress.Cover
    codeError = null
    if (!fromCodeSheet) showCodeEntry = false
    job = scope.launch {
      val result = resolveJoin(raw, games, lookup)
      ensureActive()
      progress = null
      job = null
      if (result is JoinOutcome.Success) showCodeEntry = false
      if (fromCodeSheet && result is JoinOutcome.Failure) codeError = result.messageRes
      complete(result)
    }
  }
}
