package games.paperballoon.controller.data

import android.content.Context
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class ManifestStoreTest {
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

    ManifestStore.refresh(context) { manifest }
    assertTrue(current.exists())
    assertFalse(orphan.exists())
  }
}
