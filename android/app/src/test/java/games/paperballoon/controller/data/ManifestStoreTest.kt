package games.paperballoon.controller.data

import android.content.Context
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class ManifestStoreTest {
  private val store = ManifestStore()

  @Test
  fun jsonDownloadsBoundDeclaredAndStreamedSizes() {
    val limit = 1 shl 20
    val body = ByteArray(limit + 1)
    assertEquals(limit, readJsonText(body.inputStream(0, limit), -1)?.length)
    assertNull(readJsonText(body.inputStream(), -1))
    assertNull(readJsonText(body.inputStream(0, 1), limit + 1L))
  }

  @Test
  fun refreshPublishesOnceAndSeedsNextLaunch() = runBlocking {
    val context = RuntimeEnvironment.getApplication()
    val games = store.games(context)
    store.refresh(context) { """{"games":[{"id":"demo","name":"Demo"}]}""" }
    store.refresh(context) { error("Unexpected second fetch") }
    assertEquals("demo", games.value.single().id)
    assertEquals(games.value, ManifestStore().games(context).value)
  }

  @Test
  fun duplicateGameDoesNotReplaceCachedCatalog() = runBlocking {
    val context = RuntimeEnvironment.getApplication()
    val prefs = context.getSharedPreferences("pb_manifest", Context.MODE_PRIVATE)
    val game = """{"id":"demo","name":"Demo"}"""
    val valid = """{"games":[$game]}"""
    prefs.edit().putString("json", valid).commit()
    store.refresh(context) { """{"games":[$game,$game]}""" }
    assertEquals(valid, prefs.getString("json", null))
    assertEquals("demo", store.games(context).value.single().id)
  }

  @Test
  fun refreshBeforeHomePreservesMediaInCachedManifest() = runBlocking {
    val context = RuntimeEnvironment.getApplication()
    val url = "https://games.example/clip.mp4"
    val manifest = """{"games":[{"id":"new","name":"New","video":"$url"}]}"""
    context.getSharedPreferences("pb_manifest", Context.MODE_PRIVATE).edit().putString("json", manifest).commit()
    val dir = File(context.cacheDir, "trailers").apply { mkdirs() }
    val key = MessageDigest.getInstance("SHA-256").digest(url.toByteArray()).take(8).joinToString("") { "%02x".format(it) }
    val current = File(dir, "$key.mp4").apply { writeText("current") }
    val orphan = File(dir, "old.mp4").apply { writeText("old") }

    store.refresh(context) { manifest }
    assertTrue(current.exists())
    assertFalse(orphan.exists())
  }
}
