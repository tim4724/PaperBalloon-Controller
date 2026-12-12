# Profiling the Android start page

Measure the first swipe and steady scrolling separately. Restarting the process leaves graphics caches warm. A pipeline compilation stall on first use can disappear from every subsequent run.

## Compare two builds

1. Use minified release APKs on the same physical phone. Keep the display refresh rate, density, theme, font scale, catalog and nearby room state the same. Use a separate test application ID to protect player data.
2. For a rendering comparison, run `adb shell cmd package compile -f -m speed <package>` after installing each build. Then restart with `adb shell am start -S -W -n <package>/games.paperballoon.controller.MainActivity`. An already running process can keep compiling code during the test.
3. For the first swipe, record a Perfetto trace with FrameTimeline, graphics, view and runtime events. Inspect late frames on the UI thread and RenderThread together. A long UI thread wait in `postAndWait` can follow expensive graphics work on the preceding frame.
4. For steady scrolling, warm up with three round trips. Reset counters with `adb shell dumpsys gfxinfo <package> reset`, then repeat three round trips. Swipe vertically from about 80% to 20% of screen height and back over 620 ms each way, allowing 750 ms after each swipe for the spring to settle. Avoid starting on the dock. Run both builds in both orders to check for drift.
5. Collect `adb shell dumpsys gfxinfo <package> framestats` after each swipe. The frame history is a rolling buffer. Deduplicate by intended vsync, exclude flagged and incomplete frames, and compare the median and 95th percentile of `FrameCompleted − IntendedVsync`. Use the final cumulative Android counters for missed deadlines. Summing consecutive dumps double-counts frames.

## Check the rendering tradeoffs

- Compare graphics memory at the same point in the scroll sequence. [DockPanel](../android/app/src/main/java/games/paperballoon/controller/ui/main/MainScreen.kt) reduces the blurred copy to save texture memory. Watch high-contrast poster details through the dock during a slow drag. Check the bottom edge with gesture navigation and three-button navigation, especially at lower densities.
- Compare idle frame counts at the top and after scrolling past the animated sky. [SkyBackdrop](../android/app/src/main/java/games/paperballoon/controller/ui/main/SkyBackdrop.kt) should stop ticking when its moving content is out of view. Check the transition to the activity background in both themes and during a pull-down.
