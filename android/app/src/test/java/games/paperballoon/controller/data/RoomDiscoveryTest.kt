package games.paperballoon.controller.data

import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import games.paperballoon.controller.ui.main.HomeRoomPoll
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.produceIn
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements

@RunWith(RobolectricTestRunner::class)
class RoomDiscoveryTest {
  @Test
  fun sharedControllerUrlKeepsDistinctRooms() {
    val url = "https://demo.paperballoon.games/controller"
    val rooms = listOf("UVWXYZ", "ABCDEF").map { code ->
      nearbyRoom(NearbyAdvert("", code, true), RoomLookup.Found(url), emptyList())!!
    }
    val recent = RecentRoom(rooms.first().game, url, "ABCDEF", null, null)
    val home = homeRooms(rooms, recent)
    assertEquals("ABCDEF", home.rejoinAdvert?.roomCode)
    assertEquals("UVWXYZ", home.nearby.single().target.roomCode)
    assertEquals(url, home.nearby.single().joinUrl)
  }

  @Test
  fun relayUpdatesOnlyTheRememberedRoom() {
    val code = "ABCDEF"
    val url = "https://demo.paperballoon.games/$code"
    val game = (JoinResolver.resolve(url, emptyList()) as JoinOutcome.Success).game
    val open = RoomLookup.Found("$url?pbp=web")
    val full = open.copy(clients = 4, maxClients = 4)
    RecentRoomStore.remember(game, url, code)
    try {
      RecentRoomStore.putTitle("  Party   time ")
      val initial = RecentRoomStore.current()!!
      assertEquals("Party time", initial.title)
      assertEquals(initial, RecentRoomStore.applyLookup(code, full))
      assertEquals(initial, RecentRoomStore.applyLookup(code, RoomLookup.Error))
      val updated = RecentRoomStore.applyLookup(code, open)
      assertEquals(initial.copy(platform = PLATFORM_WEB), updated)
      assertEquals(updated, RecentRoomStore.applyLookup(code, RoomLookup.Found("$url?pbp=tvos")))

      RecentRoomStore.remember(game, "https://demo.paperballoon.games/UVWXYZ", "UVWXYZ")
      RecentRoomStore.applyLookup(code, RoomLookup.NotFound)
      val next = RecentRoomStore.current()!!
      assertEquals("UVWXYZ", next.roomCode)
      assertNull(next.title)
      assertNull(next.platform)
      RecentRoomStore.applyLookup(next.roomCode, RoomLookup.NotFound)
      assertNull(RecentRoomStore.current())
    } finally {
      RecentRoomStore.clear()
    }
  }

  @Test
  fun expiryTimerStopsWhenLastRoomDisappears() = runBlocking {
    val code = "ABCDEF"
    val url = "https://demo.paperballoon.games/$code"
    val game = (JoinResolver.resolve(url, emptyList()) as JoinOutcome.Success).game
    val poll = HomeRoomPoll { RoomLookup.Found(url) }
    try {
      assertFalse(poll.update(emptyList(), this))
      RecentRoomStore.remember(game, url, code)
      assertTrue(poll.update(emptyList(), this))
      yield()
      assertEquals(code, poll.rejoin?.roomCode)
      RecentRoomStore.clear()
      assertFalse(poll.update(emptyList(), this))
      assertNull(poll.rejoin)
      val tv = NearbyAdvert("TV", code, false)
      assertTrue(poll.update(listOf(tv), this))
      assertTrue(poll.update(emptyList(), this)) // The advert still has a grace period.
    } finally {
      poll.pause()
      RecentRoomStore.clear()
    }
  }

  @Test
  fun pauseKeepsCardsAndResumeProbesAgain() = runBlocking {
    var calls = 0
    val poll = HomeRoomPoll { code -> calls++; RoomLookup.Found("https://demo.paperballoon.games/$code") }
    try {
      poll.update(listOf(NearbyAdvert("TV", "ABCDEF", false)), this)
      yield()
      poll.pause()
      assertEquals(listOf("TV"), poll.rooms(emptyList()).map { it.label })
      // Discovery restarts empty; the room stays and is probed again.
      assertTrue(poll.update(emptyList(), this))
      assertEquals(listOf("TV"), poll.rooms(emptyList()).map { it.label })
      yield()
      assertEquals(2, calls)
    } finally {
      poll.pause()
    }
  }

  @Test
  fun endedRoomLeavesHomeUntilJoinedAgain() = runBlocking {
    val code = "ABCDEF"
    val url = "https://demo.paperballoon.games/$code"
    val game = (JoinResolver.resolve(url, emptyList()) as JoinOutcome.Success).game
    val tv = NearbyAdvert("TV", code, false)
    // The relay still lists the room as joinable.
    val poll = HomeRoomPoll { RoomLookup.Found(url) }
    try {
      RecentRoomStore.remember(game, url, code)
      RecentRoomStore.end()
      // Ending a second room keeps the first one ended.
      RecentRoomStore.remember(game, url, "QRSTUV")
      RecentRoomStore.end()
      assertFalse(poll.update(listOf(tv, tv.copy(code = "QRSTUV")), this))
      yield()
      assertNull(poll.rejoin)
      assertTrue(poll.rooms(emptyList()).isEmpty())
      RecentRoomStore.remember(game, url, code)
      assertTrue(poll.update(listOf(tv), this))
      yield()
      assertEquals(code, poll.rejoin?.roomCode)
    } finally {
      poll.pause()
      RecentRoomStore.clear()
    }
  }

  @Test
  fun leavingALoadedGameOffersRejoinBeforeTheRelayAnswers() = runBlocking {
    val code = "ABCDEF"
    val url = "https://demo.paperballoon.games/$code"
    val game = (JoinResolver.resolve(url, emptyList()) as JoinOutcome.Success).game
    var answer: RoomLookup = RoomLookup.Error
    val poll = HomeRoomPoll { answer }
    // Each update after a pause probes again, like a return to home.
    suspend fun probe(next: RoomLookup) {
      answer = next
      poll.pause()
      poll.update(listOf(NearbyAdvert("TV", code, false)), this)
      yield()
    }
    try {
      // The page never loaded: only the relay can say the room is there.
      RecentRoomStore.remember(game, url, code)
      poll.offerRejoin()
      assertNull(poll.rejoin)

      RecentRoomStore.putTitle("Demo")
      poll.offerRejoin()
      assertEquals(code, poll.rejoin?.roomCode)
      probe(RoomLookup.Error)
      assertEquals(code, poll.rejoin?.roomCode)
      // The first count can still include the player who left, a later one can't.
      val full = RoomLookup.Found(url, clients = 4, maxClients = 4)
      probe(full)
      assertEquals(code, poll.rejoin?.roomCode)
      // That benefit of the doubt is the leaver's alone, not a seat for anyone nearby.
      assertTrue(poll.rooms(emptyList()).isEmpty())
      probe(full)
      assertNull(poll.rejoin)

      poll.offerRejoin()
      probe(RoomLookup.NotFound)
      assertNull(poll.rejoin)

      RecentRoomStore.remember(game, url, code)
      RecentRoomStore.putTitle("Demo")
      RecentRoomStore.end()
      poll.offerRejoin()
      assertNull(poll.rejoin)
    } finally {
      poll.pause()
      RecentRoomStore.remember(game, url, code) // un-ends the code for other tests
      RecentRoomStore.clear()
    }
  }

  @Test
  fun duplicateAdvertsSharePendingAndFreshLookups() = runBlocking {
    val calls = mutableListOf<String>()
    val release = CompletableDeferred<Unit>()
    val poll = HomeRoomPoll { code ->
      calls += code
      if (code == "ABCDEF") release.await()
      RoomLookup.Found("https://demo.paperballoon.games/$code")
    }
    val phone = NearbyAdvert("Phone", "ABCDEF", true)
    val tv = phone.copy(label = "TV", relayed = false)
    val other = tv.copy(label = "Other", code = "UVWXYZ")
    try {
      poll.update(listOf(phone), this)
      yield()
      poll.update(listOf(phone, tv, other, phone, tv.copy(code = "BAD")), this)
      yield()
      assertEquals(listOf("Other"), poll.rooms(emptyList()).map { it.label })
      release.complete(Unit)
      yield()
      assertEquals(setOf("TV", "Other"), poll.rooms(emptyList()).map { it.label }.toSet())
      poll.update(listOf(phone, other), this)
      yield()
      assertEquals(setOf("", "Other"), poll.rooms(emptyList()).map { it.label }.toSet())
      assertEquals(listOf("ABCDEF", "UVWXYZ"), calls)
    } finally {
      poll.pause()
    }
  }

  @Test
  @Config(shadows = [FakeNsd::class])
  fun pendingResolvesKeepOnlyTheLatestRecordAndStopWithDiscovery() = runBlocking {
    val updates = nearbyAdverts(RuntimeEnvironment.getApplication()).produceIn(this)
    fun announce(name: String) = NsdServiceInfo().apply {
      serviceName = name
      FakeNsd.discovery.onServiceFound(this)
    }
    try {
      assertTrue(withTimeout(2_000) { updates.receive() }.isEmpty())
      val first = announce("TV")
      announce("Other")
      val newest = announce("Other")
      val last = announce("Last")
      FakeNsd.resolver.onResolveFailed(first, 0)
      assertSame(newest, FakeNsd.resolving)
      FakeNsd.resolver.onResolveFailed(newest, 0)
      assertSame(last, FakeNsd.resolving)

      announce("Queued")
      updates.cancel()
      yield()
      FakeNsd.resolver.onResolveFailed(last, 0)
      announce("Late")
      assertSame(last, FakeNsd.resolving)
    } finally {
      updates.cancel()
    }
  }

  @Test
  @Config(shadows = [FakeNsd::class])
  fun lostWhileResolvingCannotPublishEvenIfRediscovered() = runBlocking {
    val updates = nearbyAdverts(RuntimeEnvironment.getApplication()).produceIn(this)
    try {
      assertTrue(withTimeout(2_000) { updates.receive() }.isEmpty())
      val service = NsdServiceInfo().apply {
        serviceName = "TV"
        setAttribute("c", "ABCDEF")
      }
      FakeNsd.discovery.onServiceFound(service)
      val old = FakeNsd.resolver
      FakeNsd.discovery.onServiceLost(service)
      FakeNsd.discovery.onServiceFound(service)
      old.onServiceResolved(service)
      assertTrue(updates.tryReceive().isFailure)
      FakeNsd.resolver.onServiceResolved(service)
      assertEquals("ABCDEF", withTimeout(2_000) { updates.receive() }.single().code)
    } finally {
      updates.cancel()
    }
  }

  @Implements(NsdManager::class)
  class FakeNsd {
    companion object {
      lateinit var discovery: NsdManager.DiscoveryListener
      lateinit var resolver: NsdManager.ResolveListener
      lateinit var resolving: NsdServiceInfo
    }

    @Implementation
    fun discoverServices(type: String, protocol: Int, listener: NsdManager.DiscoveryListener) {
      discovery = listener
    }

    @Implementation
    fun resolveService(info: NsdServiceInfo, listener: NsdManager.ResolveListener) {
      resolving = info
      resolver = listener
    }
  }
}
