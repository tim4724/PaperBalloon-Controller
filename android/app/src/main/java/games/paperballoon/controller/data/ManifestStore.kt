package games.paperballoon.controller.data

import android.content.Context
import androidx.core.content.edit
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

/**
 * The games list the launcher renders: the last manifest fetched from
 * paperballoon.games (persisted verbatim), seeded from the bundled copy until a
 * fetch has ever succeeded. [refresh] pulls at most once per process launch —
 * a launch-fresh list is fresh enough, and every failure silently keeps the
 * current list. Served art paths may name files this build didn't ship; GameArt
 * pulls those through ArtworkCache.
 */
internal class ManifestStore {
  companion object {
    val shared = ManifestStore()

    private const val MANIFEST_URL = "https://$LAUNCHER_HOST/games-manifest.json"
    private const val PREFS = "pb_manifest"
    private const val KEY_JSON = "json"
    private const val MAX_BYTES = 1 shl 20
  }

  // Composition-driven, so main-thread only.
  private var catalog: MutableStateFlow<List<Game>>? = null
  private var refreshed = false

  /** Seed synchronously on first use, including a refresh before home appears. */
  private fun state(context: Context): MutableStateFlow<List<Game>> {
    catalog?.let { return it }
    val cached = prefs(context).getString(KEY_JSON, null)?.let(GamesManifest::parse)
    return MutableStateFlow(cached ?: GamesManifest.loadBundled(context)).also { catalog = it }
  }

  fun games(context: Context): StateFlow<List<Game>> = state(context)

  /** Fetches the served manifest and, when it validates, persists + publishes it live. */
  internal suspend fun refresh(context: Context, fetch: () -> String? = ::fetchText) {
    if (refreshed) return
    refreshed = true
    val flow = state(context)
    val fresh = withContext(Dispatchers.IO) {
      val text = fetch() ?: return@withContext null
      val prefs = prefs(context)
      // The usual case after the first launch needs no parsing or disk write.
      if (text == prefs.getString(KEY_JSON, null)) return@withContext flow.value
      val parsed = GamesManifest.parse(text) ?: return@withContext null
      prefs.edit { putString(KEY_JSON, text) }
      parsed
    } ?: return
    flow.value = fresh
    // Every launch, not only on a change: a download the old list started can land
    // after the prune that orphaned it.
    withContext(Dispatchers.IO) { pruneDownloadCaches(context, fresh) }
  }

  private fun fetchText(): String? = httpGet(MANIFEST_URL) { input, length ->
    if (length > MAX_BYTES) return@httpGet null
    val out = ByteArrayOutputStream()
    val buf = ByteArray(16 * 1024)
    while (true) {
      val n = input.read(buf)
      if (n < 0) break
      out.write(buf, 0, n)
      if (out.size() > MAX_BYTES) return@httpGet null
    }
    out.toString(Charsets.UTF_8.name())
  }

  private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
