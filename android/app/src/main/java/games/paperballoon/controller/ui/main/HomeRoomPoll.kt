package games.paperballoon.controller.ui.main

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
import games.paperballoon.controller.data.distinctAdverts
import games.paperballoon.controller.data.nearbyRoom
import games.paperballoon.controller.data.validRoomCode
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

  val rejoin: RecentRoom? get() = recent?.takeIf { (answers[it.roomCode] as? RoomLookup.Found)?.isFull == false }

  fun rooms(games: List<Game>): List<NearbyRoom> = held.mapNotNull { advert ->
    answers[advert.code]?.let { nearbyRoom(advert, it, games) }
  }

  fun update(adverts: List<NearbyAdvert>, scope: CoroutineScope) {
    held = linger.hold(distinctAdverts(adverts)).filter { validRoomCode(it.code) }
    recent = RecentRoomStore.current()?.takeIf { it.roomCode.isNotEmpty() }
    val codes = held.mapTo(mutableSetOf()) { it.code }
    recent?.let { codes.add(it.roomCode) }
    for (code in jobs.keys - codes) {
      jobs.remove(code)?.cancel()
      answers.remove(code)
    }
    for (code in codes - jobs.keys) {
      jobs[code] = scope.launch {
        while (true) {
          val answer = lookup(code)
          ensureActive()
          answers[code] = answer
          if (RecentRoomStore.current()?.roomCode == code) {
            when (answer) {
              RoomLookup.NotFound -> RecentRoomStore.clear()
              is RoomLookup.Found -> if (!answer.isFull) RecentRoomStore.putPlatform(answer.url)
              RoomLookup.Error -> Unit
            }
            recent = RecentRoomStore.current()
          }
          delay(ROOM_POLL_MS)
        }
      }
    }
  }

  fun stop() {
    jobs.values.forEach { it.cancel() }
    jobs.clear()
    answers.clear()
    held = emptyList()
    recent = null
  }
}
