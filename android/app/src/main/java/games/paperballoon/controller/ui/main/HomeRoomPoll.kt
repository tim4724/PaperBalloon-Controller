package games.paperballoon.controller.ui.main

import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import games.paperballoon.controller.data.AdvertLinger
import games.paperballoon.controller.data.Game
import games.paperballoon.controller.data.NearbyAdvert
import games.paperballoon.controller.data.NearbyRoom
import games.paperballoon.controller.data.ROOM_POLL_MS
import games.paperballoon.controller.data.RecentRoom
import games.paperballoon.controller.data.RecentRoomStore
import games.paperballoon.controller.data.RoomDirectory
import games.paperballoon.controller.data.RoomLookup
import games.paperballoon.controller.data.nearbyRoom
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

/** Main-thread state. Each visible room has its own relay request and refresh interval. */
internal class HomeRoomPoll(private val lookup: suspend (String) -> RoomLookup = RoomDirectory::lookup) {
  private val linger = AdvertLinger()
  private val jobs = mutableMapOf<String, Job>()
  private val answers = mutableStateMapOf<String, RoomLookup>()
  private var held by mutableStateOf(emptyList<NearbyAdvert>())
  private var recent by mutableStateOf<RecentRoom?>(null)
  /** The room the player just left, known open until the relay says otherwise. */
  private var justLeft by mutableStateOf<String?>(null)
  /** The page closes only after the exit fade, so the first count can still hold the
   * player's own seat. */
  private var ownSeatCounted = false
  private var pausedAt: Long? = null

  // An ended room leaves on the first frame back, before [update] runs.
  val rejoin: RecentRoom?
    get() = recent?.takeIf {
      !RecentRoomStore.isEnded(it.roomCode) &&
        (it.roomCode == justLeft || answers[it.roomCode]?.hasSpace == true)
    }

  fun rooms(games: List<Game>): List<NearbyRoom> = held.mapNotNull { advert ->
    if (RecentRoomStore.isEnded(advert.code)) return@mapNotNull null
    answers[advert.code]?.let { nearbyRoom(advert, it, games) }
  }

  /**
   * Call when a game hands back to home, after recording how it ended. If its page loaded
   * (it gave the room a title), the rejoin card needn't wait for the relay. Without a
   * page only a relay answer says the room exists.
   */
  fun offerRejoin() {
    recent = RecentRoomStore.current()?.takeIf { it.roomCode.isNotEmpty() }
    justLeft = recent?.takeIf { it.title != null }?.roomCode
    ownSeatCounted = true
  }

  /** Return true while a held advert or remembered room could expire without a discovery event. */
  fun update(adverts: List<NearbyAdvert>, scope: CoroutineScope): Boolean {
    // Discovery was off, not the rooms: the pause doesn't count against their grace period.
    pausedAt?.let {
      linger.postpone(SystemClock.elapsedRealtime() - it)
      pausedAt = null
    }
    held = linger.hold(adverts).filterNot { RecentRoomStore.isEnded(it.code) }
    recent = RecentRoomStore.current()?.takeIf { it.roomCode.isNotEmpty() }
    val codes = held.mapTo(mutableSetOf()) { it.code }
    recent?.let { codes.add(it.roomCode) }
    for (code in jobs.keys - codes) jobs.remove(code)?.cancel()
    // Not keyed on jobs: a pause cancels them all but keeps the answers.
    for (code in answers.keys - codes) answers.remove(code)
    for (code in codes - jobs.keys) {
      jobs[code] = scope.launch {
        while (true) {
          val answer = lookup(code)
          ensureActive()
          // A failed request says nothing about the room just left.
          if (code == justLeft && answer != RoomLookup.Error) {
            val full = answer is RoomLookup.Found && !answer.hasSpace
            if (!full || !ownSeatCounted) justLeft = null
            ownSeatCounted = false
          }
          answers[code] = answer
          if (recent?.roomCode == code) recent = RecentRoomStore.applyLookup(code, answer)
          delay(ROOM_POLL_MS)
        }
      }
    }
    return codes.isNotEmpty()
  }

  /**
   * Stops polling but keeps the cards, so leaving for a game and coming back shows home
   * as it was. The next [update] probes every room again.
   */
  fun pause() {
    jobs.values.forEach { it.cancel() }
    jobs.clear()
    if (pausedAt == null) pausedAt = SystemClock.elapsedRealtime()
  }
}
