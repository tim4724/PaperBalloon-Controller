package games.paperballoon.controller.ui.main

import games.paperballoon.controller.data.JoinOutcome
import games.paperballoon.controller.data.RoomLookup
import kotlin.coroutines.Continuation
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class JoinCoordinatorTest {
  @Test
  fun dismissedAndSupersededJoinsIgnoreLateAnswers() = runBlocking {
    val pending = mutableListOf<Continuation<RoomLookup>>()
    val joins = JoinCoordinator(this) { suspendCoroutine { pending += it } }
    val results = mutableListOf<JoinOutcome>()
    joins.openCodeEntry()
    joins.resolve("ABCDEF", emptyList(), true) { results += it }
    yield()
    assertTrue(joins.codeLoading)
    joins.closeCodeEntry()
    pending[0].resume(RoomLookup.NotFound)
    yield()
    assertTrue(results.isEmpty())
    assertNull(joins.codeError)
    joins.dismissCodeEntry()

    joins.resolve("ABCDEF", emptyList(), false) { results += it }
    yield()
    joins.resolve("UVWXYZ", emptyList(), false) { results += it }
    yield()
    val answer = RoomLookup.Found("https://demo.paperballoon.games/controller")
    pending[1].resume(answer)
    yield()
    assertTrue(joins.joining)
    assertTrue(results.isEmpty())
    pending[2].resume(answer)
    yield()
    assertEquals("UVWXYZ", (results.single() as JoinOutcome.Success).roomCode)
    assertFalse(joins.joining)
  }
}
