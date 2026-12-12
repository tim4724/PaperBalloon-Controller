package games.paperballoon.controller.data

import android.content.Context
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

// URL-keyed files are immutable. Change the URL to publish new bytes (README).
private val trailers = MediaCache("trailers", "mp4", 64L shl 20)
private val artwork = MediaCache("artwork", "img", 8L shl 20)

object TrailerCache {
  /** Blocking. Each caller gets progress while the server supplies a length. */
  fun fetch(context: Context, url: String, onProgress: (Float) -> Unit): File? =
    trailers.fetch(context.cacheDir, url, onProgress)
}

object ArtworkCache {
  fun fetch(context: Context, url: String): File? = artwork.fetch(context.cacheDir, url)
}

/** The first caller streams a miss on its IO thread. Other callers wait for
 * that result without serializing unrelated files or starting extra workers. */
internal class MediaCache(private val folder: String, private val ext: String, private val limit: Long) {
  private class Download {
    val result = CompletableFuture<File?>()
    val listeners = CopyOnWriteArrayList<(Float) -> Unit>()
  }

  private val active = ConcurrentHashMap<File, Download>()
  private val initialized = mutableSetOf<File>()

  fun fetch(root: File, url: String, onProgress: (Float) -> Unit = {}): File? {
    prepare(root)
    val dir = File(root, folder)
    val key = cacheKey(url)
    val file = File(dir, "$key.$ext")
    val owner = Download()
    val existing = active.putIfAbsent(file, owner)
    if (existing != null) {
      existing.listeners.add(onProgress)
      return existing.result.join()
    }
    owner.listeners.add(onProgress)
    var result: File? = null
    try {
      // Check after claiming the key in case a prior transfer just finished.
      result = if (file.length() in 1..limit) file else download(url, file, owner)
      return result
    } finally {
      owner.result.complete(result)
      active.remove(file, owner)
    }
  }

  private fun download(url: String, file: File, owner: Download): File? {
    val dir = file.parentFile ?: return null
    dir.mkdirs()
    val tmp = runCatching { File.createTempFile(file.nameWithoutExtension, ".part", dir) }.getOrNull()
      ?: return null
    try {
      val complete = httpGet(url, readTimeoutMs = 30_000) { input, length ->
        copyToFile(input, length, tmp) { fraction -> owner.listeners.forEach { it(fraction) } }
      }
      return if (complete == true && tmp.renameTo(file)) file else null
    } finally {
      tmp.delete()
    }
  }

  internal fun copyToFile(input: InputStream, length: Long, tmp: File, progress: (Float) -> Unit): Boolean {
    if (length == 0L || length > limit) return false
    var done = 0L
    var lastPercent = 0L
    tmp.outputStream().use { out ->
      val buf = ByteArray(64 * 1024)
      while (true) {
        val n = input.read(buf)
        if (n < 0) break
        done += n
        if (done > limit || (length > 0 && done > length)) return false
        out.write(buf, 0, n)
        if (length > 0) {
          val percent = done * 100 / length
          if (percent == lastPercent) continue
          lastPercent = percent
          progress(done.toFloat() / length)
        }
      }
    }
    return done > 0 && (length < 0 || done == length)
  }

  fun prune(root: File, urls: List<String>) {
    prepare(root)
    val keep = urls.mapTo(mutableSetOf(), ::cacheKey)
    File(root, folder).listFiles()?.forEach { file ->
      if (file.extension == ext && !active.containsKey(file) &&
          (file.nameWithoutExtension !in keep || file.length() !in 1..limit)) file.delete()
    }
  }

  // First access per process, before this cache can have a live writer.
  @Synchronized
  private fun prepare(root: File) {
    if (!initialized.add(root)) return
    File(root, folder).listFiles()?.forEach { file ->
      if (file.extension == "part" && file.isFile) file.delete()
    }
  }
}

fun pruneDownloadCaches(context: Context, games: List<Game>) {
  artwork.prune(context.cacheDir, games.flatMap { listOfNotNull(it.art, it.icon) }.mapNotNull(::remoteArtUrl))
  trailers.prune(context.cacheDir, games.mapNotNull { it.video })
}

private fun cacheKey(url: String): String = MessageDigest.getInstance("SHA-256")
  .digest(url.toByteArray())
  .joinToString("") { "%02x".format(it) }
  .take(16)
