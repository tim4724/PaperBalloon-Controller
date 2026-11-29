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
      poll.update(listOf(phone, tv, other), this)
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
      poll.stop()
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
    }

    @Implementation
    fun discoverServices(type: String, protocol: Int, listener: NsdManager.DiscoveryListener) {
      discovery = listener
    }

    @Implementation
    fun resolveService(info: NsdServiceInfo, listener: NsdManager.ResolveListener) {
      resolver = listener
    }
  }
}
