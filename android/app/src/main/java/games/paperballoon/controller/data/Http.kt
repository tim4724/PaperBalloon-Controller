package games.paperballoon.controller.data

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

/** Blocking GET for the IO dispatcher. A room lookup distinguishes 404 from
 * a failed request. Only a 200 passes a body to [read]. */
internal fun <T> httpGet(
  url: String,
  connectTimeoutMs: Int = 10_000,
  readTimeoutMs: Int = connectTimeoutMs,
  notFound: T? = null,
  read: (input: InputStream, length: Long) -> T?, // length -1: the server sent none
): T? = runCatching {
  val conn = (URL(url).openConnection() as HttpURLConnection).apply {
    connectTimeout = connectTimeoutMs
    readTimeout = readTimeoutMs
  }
  try {
    when (conn.responseCode) {
      HttpURLConnection.HTTP_OK -> conn.inputStream.use { read(it, conn.contentLengthLong) }
      HttpURLConnection.HTTP_NOT_FOUND -> notFound
      else -> null
    }
  } finally {
    conn.disconnect()
  }
}.getOrNull()

private const val MAX_JSON_BYTES = 1 shl 20

/** Both the catalog and the relay directory serve small JSON documents. Bound
 * the actual bytes too, since a response may be compressed or chunked. */
internal fun readJsonText(input: InputStream, length: Long): String? {
  if (length > MAX_JSON_BYTES) return null
  val out = ByteArrayOutputStream(length.coerceAtLeast(1024).toInt())
  val buf = ByteArray(DEFAULT_BUFFER_SIZE)
  while (true) {
    val n = input.read(buf)
    if (n < 0) return out.toString(Charsets.UTF_8.name())
    if (out.size() + n > MAX_JSON_BYTES) return null
    out.write(buf, 0, n)
  }
}
