package games.paperballoon.controller.ui.game

import android.content.Context
import android.os.Looper
import android.webkit.WebView
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewOutcomeReceiver
import androidx.webkit.WebViewStartUpConfig
import java.util.concurrent.Executor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor

/**
 * Starts the WebView engine at launch so the first game join doesn't pay provider load +
 * Chromium start-up on top of the network load.
 *
 * Asynchronously: the provider's classes and native library load on a background thread,
 * beside the launch frames, and a WebView that supports async start-up runs its
 * main-thread part as short tasks. A throwaway `WebView` alone would do all of it as one
 * main-thread block in the middle of home's first frames. Mirrors iOS's WebViewWarmer
 * (WebViewWarmer.swift).
 */
object WebViewWarmer {
  // Once per process; only touched from onCreate, on the main thread.
  private var started = false

  fun start(context: Context) {
    if (started) return
    started = true
    val appContext = context.applicationContext
    // Never let a broken/updating WebView provider crash the launcher over an
    // optimization. The provider loads inside the library's background task, so that is
    // what the catch wraps.
    val io = Dispatchers.IO.asExecutor()
    val background = Executor { task ->
      io.execute { val _ = runCatching { task.run() } }
    }
    WebViewCompat.startUpWebView(
      appContext,
      WebViewStartUpConfig.Builder(background).build(),
      WebViewOutcomeReceiver {
        // Start-up leaves out the first instance's own one-time setup, which must be on
        // the main thread: a throwaway takes it off the first join.
        Looper.getMainLooper().queue.addIdleHandler {
          val _ = runCatching { WebView(appContext).destroy() }
          false
        }
      },
    )
  }
}
