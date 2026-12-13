package games.paperballoon.controller.ui.components

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.view.View
import android.view.Window
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.ViewCompat
import games.paperballoon.controller.theme.sheetGlass
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.flow.dropWhile

/**
 * House-style modal sheet: opens fully expanded, no drag handle (its tap ripple
 * reads as broken). A [maxWidth] replaces Material's 640dp cap where a sheet has a wide
 * layout of its own.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppSheet(
  onDismiss: () -> Unit,
  maxWidth: Dp? = null,
  content: @Composable ColumnScope.() -> Unit,
) {
  val sheetState = rememberBottomSheetState(
    initialValue = SheetValue.Hidden,
    enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
  )
  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    sheetMaxWidth = maxWidth ?: BottomSheetDefaults.SheetMaxWidth,
    dragHandle = null,
    // The glass is drawn by the content, which takes the insets inside it so the glass
    // reaches under the nav bar.
    containerColor = Color.Transparent,
    contentWindowInsets = { WindowInsets(0) },
  ) {
    // The sheet's window covers the screen until its slide-away settles, swallowing taps
    // meant for the screen beneath. Let touches through once the sheet heads for hidden
    // (and catch them again if a drag turns back).
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window
    LaunchedEffect(window) {
      snapshotFlow { sheetState.targetValue }
        .dropWhile { it == SheetValue.Hidden } // still opening
        .collect {
          val flag = WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
          if (it == SheetValue.Hidden) window?.addFlags(flag) else window?.clearFlags(flag)
        }
    }
    // Scrolls only when the content outgrows the screen (small displays,
    // large font scale) — ModalBottomSheet clips a plain Column otherwise.
    Column(
      Modifier
        .background(MaterialTheme.colorScheme.sheetGlass)
        .windowInsetsPadding(BottomSheetDefaults.modalWindowInsets)
        .verticalScroll(rememberScrollState()),
      content = content,
    )
  }
}

/**
 * The insets stance for everything outside a game: bars + display cutout,
 * IGNORING bar visibility — returning from the immersive game host the bars are
 * still animating back in, and visibility-tracking insets would lay out
 * full-bleed and then shift content as the bars fade back. Deliberately no IME
 * (in-sheet inputs handle that themselves via imePadding).
 */
val stableScreenInsets: WindowInsets
  @OptIn(ExperimentalLayoutApi::class)
  @Composable get() = WindowInsets.systemBarsIgnoringVisibility.union(WindowInsets.displayCutout)

/**
 * Hide the navigation bar only (revealable with a transient swipe). Nav hidden +
 * transient-by-swipe is exactly the state that lifts the system's 200dp-per-edge cap
 * on gesture-exclusion rects (the status bar is not part of that condition), which
 * the game host depends on — see GameHostScreen.
 */
fun hideNavigationBar(window: Window, view: View) {
  WindowCompat.getInsetsController(window, view).run {
    systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    hide(WindowInsetsCompat.Type.navigationBars())
  }
}

/**
 * True when the system is in full gesture navigation (no bar buttons). Reads the
 * framework's own interaction-mode resource (0 = 3-button, 1 = 2-button,
 * 2 = gestural). Missing on some OEM skins — that reads as not-gesture, which
 * errs toward showing the nav bar: a visible back beats a hidden one.
 */
fun gestureNavEnabled(context: Context): Boolean {
  val res = context.resources
  val id = res.getIdentifier("config_navBarInteractionMode", "integer", "android")
  return id != 0 && res.getInteger(id) == 2
}

/** The bar types (status, nav) the activity's window currently hides; 0 when none. */
fun hostHiddenBars(context: Context): Int {
  val hostDecor = context.findActivity()?.window?.decorView ?: return 0
  val insets = ViewCompat.getRootWindowInsets(hostDecor) ?: return 0
  // Probe status + nav bars individually. Type.systemBars() also covers the
  // caption bar, which phones never report visible — the combined isVisible()
  // was false even over the plain home screen, so every sheet went immersive.
  var hidden = 0
  if (!insets.isVisible(WindowInsetsCompat.Type.statusBars())) hidden = hidden or WindowInsetsCompat.Type.statusBars()
  if (!insets.isVisible(WindowInsetsCompat.Type.navigationBars())) hidden = hidden or WindowInsetsCompat.Type.navigationBars()
  return hidden
}

// LocalContext under Compose can be a ContextWrapper, not the Activity directly.
tailrec fun Context.findActivity(): Activity? = when (this) {
  is Activity -> this
  is ContextWrapper -> baseContext.findActivity()
  else -> null
}

/**
 * The bar-icon appearance the current theme wants: dark icons on the light theme,
 * light icons on the dark theme. MainActivity applies it on every configuration
 * change; MainNavigation falls back to it for a screen with no wish of its own.
 */
fun themeLightBarIcons(context: Context): Boolean =
  (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) !=
    Configuration.UI_MODE_NIGHT_YES

/**
 * Which way the status and navigation bar icons go: `true` = dark icons, for a light
 * surface under that bar (the platform's "light bars" sense). Screens only REPORT the
 * pair they want; the one place that applies it is MainNavigation.
 */
data class BarIcons(val lightStatus: Boolean, val lightNav: Boolean)

/** Both bars over the theme's own background. */
fun themeBarIcons(context: Context): BarIcons = themeLightBarIcons(context).let { BarIcons(it, it) }
