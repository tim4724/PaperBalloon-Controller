package games.paperballoon.controller.data

import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MediaCacheTest {
  @get:Rule val folder = TemporaryFolder()

  @Test fun boundedTransfers() {
    val spec = JSONObject(javaClass.getResource("/media-cache.json")!!.readText())
    val cache = MediaCache("artwork", "img", spec.getLong("limit"))
    val cases = spec.getJSONArray("cases")
    for (i in 0 until cases.length()) {
      val case = cases.getJSONObject(i)
      val input = ByteArray(case.getInt("bytes")).inputStream()
      val file = folder.newFile()
      val accepted = cache.copyToFile(input, case.getLong("length"), file) {}
      assertEquals("$case", case.getBoolean("accept"), accepted)
      assertTrue(file.length() <= spec.getLong("limit"))
    }
  }

  @Test fun concurrentMissesShareOneTransferAndPruningRemovesOrphans() {
    val root = folder.root
    val cache = MediaCache("trailers", "mp4", 8)
    val dir = folder.newFolder("trailers")
    val orphan = File(dir, "abandoned.part").apply { writeText("partial") }
    val workers = Executors.newFixedThreadPool(2)
    try {
      ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server ->
        server.soTimeout = 5_000
        val url = "http://127.0.0.1:${server.localPort}/clip"
        val ready = CountDownLatch(2)
        val results = List(2) {
          workers.submit<File?> {
            ready.countDown()
            ready.await(5, TimeUnit.SECONDS)
            cache.fetch(root, url)
          }
        }
        server.accept().use { socket ->
          socket.soTimeout = 5_000
          val reader = socket.getInputStream().bufferedReader()
          while (!reader.readLine().isNullOrEmpty()) { /* drain headers */ }
          socket.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Length: 4\r\nConnection: close\r\n\r\nclip".toByteArray())
        }
        val files = results.map { it.get(5, TimeUnit.SECONDS) }
        val cached = requireNotNull(files.first())
        assertEquals(cached, files.last())
        assertEquals("clip", cached.readText())
        assertFalse(orphan.exists())
        assertEquals(listOf(cached), dir.listFiles()?.toList())
        cache.prune(root, listOf(url))
        assertTrue(cached.exists())
        // A cache hit must work even after the server shuts down.
        server.close()
        assertEquals(cached, cache.fetch(root, url))
        cache.prune(root, emptyList())
        assertFalse(cached.exists())
      }
    } finally {
      workers.shutdownNow()
    }
  }
}
