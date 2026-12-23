import com.android.build.api.variant.HostTestBuilder
import java.util.Properties

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.aboutlibraries)
  alias(libs.plugins.baselineprofile)
  alias(libs.plugins.compose.compiler)
}

// Release signing is driven by a gitignored `android/keystore.properties` (see
// keystore.properties.example; release-build.yml materializes it from secrets).
// Where it is absent, `hasReleaseKeystore` is false and the release build falls
// back to debug signing — the project still builds and tests. A real Play Store
// upload needs the file present with the upload keystore it points at.
val keystorePropsFile = rootProject.file("keystore.properties")
val keystoreProps = Properties().apply {
    if (keystorePropsFile.exists()) keystorePropsFile.inputStream().use { load(it) }
}
// storeFile may be absolute (a keystore anywhere on the machine, outside the repo)
// or relative to android/ as keystore.properties.example documents — hence
// rootProject.file(), which `file()` would re-root under this module (android/app).
val releaseStoreFile = keystoreProps.getProperty("storeFile")?.let { rootProject.file(it) }
val hasReleaseKeystore = releaseStoreFile != null

// zxing-cpp is built from source (third_party/zxing-cpp submodule) rather than taken from its
// published AAR: that AAR ships all six decoder families and re-exports its static libc++,
// which blocks --gc-sections. Building it here lets us keep only QR — the sole format
// ScanScreen asks for — and take the upstream fixes for the rest, which together shrink the
// .so several-fold. Nothing is vendored; the Kotlin wrapper and JNI glue are
// compiled straight out of the submodule.
// The fixes are upstream as of zxing-cpp/zxing-cpp#1151 (std::locale out of the reader path,
// no re-exported libc++) and #1152 (libc++abi's demangler no longer linked in), so the
// submodule tracks upstream releases. A bump moves both the submodule and its tag in
// .gitmodules; Renovate does the two together.
val zxingCppWrapperSrc = rootProject.file("../third_party/zxing-cpp/wrappers/android/zxingcpp/src/main")

android {
    // Kotlin package / R+BuildConfig namespace — compile-time only, kept identical
    // to the applicationId below.
    namespace = "games.paperballoon.controller"
    compileSdk = 37
    compileSdkMinor = 2
    // Pinned because zxing-cpp is compiled here: the NDK decides the shipped .so's contents,
    // so leaving it to AGP's default would make the native build vary between machines and CI.
    ndkVersion = "30.0.16248370"
    defaultConfig {
        // Play Store identity, reverse-DNS of paperballoon.games. A one-way door once
        // a build is uploaded (a new applicationId is a new listing), and it must
        // match the package_name in the assetlinks.json served on every App Link
        // host, or link verification silently fails.
        applicationId = "games.paperballoon.controller"
        minSdk = 24
        // 37 = Android 17. Local Network Protections are ENFORCED from this target:
        // mDNS room discovery (NearbyRooms.kt) needs ACCESS_LOCAL_NETWORK granted or
        // it is silently blocked — no exception, just no results.
        targetSdk = 37
        // CI overrides both via -P (release-build.yml): versionCode from the run
        // number — Play rejects a reused code — and versionName from the release tag.
        versionCode = (findProperty("pbVersionCode") as String?)?.toInt() ?: 1
        versionName = findProperty("pbVersionName") as String? ?: "1.0"
        externalNativeBuild {
            cmake {
                arguments(
                    "-DCMAKE_BUILD_TYPE=RelWithDebInfo",
                    "-DANDROID_ARM_NEON=ON",
                    // QR is the only format ScanScreen decodes; the other five decoder
                    // families are dead code here and are by far the largest saving.
                    "-DZXING_ENABLE_1D=OFF",
                    "-DZXING_ENABLE_AZTEC=OFF",
                    "-DZXING_ENABLE_DATAMATRIX=OFF",
                    "-DZXING_ENABLE_MAXICODE=OFF",
                    "-DZXING_ENABLE_PDF417=OFF",
                    // Drops libzueci's legacy charset tables (GBK, Big5, Shift_JIS, …).
                    // UTF-8 and pure-ASCII payloads — every join code and URL — still
                    // decode; anything else comes back as empty text, which JoinResolver
                    // would reject anyway.
                    "-DZXING_ENABLE_UNICODE=OFF",
                    // APS2 relocation packing needs API 23; minSdk is 24 above.
                    "-DCMAKE_C_FLAGS=-flto=thin",
                    "-DCMAKE_CXX_FLAGS=-flto=thin",
                    "-DCMAKE_SHARED_LINKER_FLAGS=-flto=thin -Wl,--pack-dyn-relocs=android",
                )
            }
        }
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (hasReleaseKeystore) {
            create("release") {
                storeFile = releaseStoreFile
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    // Instrumentation seeds a profile and exercises real permission grants.
    // Give it a separate data container from both the app and local debug installs.
    testBuildType = "instrumented"
    buildTypes {
        create("instrumented") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".uitest"
            matchingFallbacks.add("debug")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Signed with the real upload keystore when android/keystore.properties
            // is present; otherwise debug-signed so the release build stays
            // installable for testing on machines/CI without the keystore.
            signingConfig = signingConfigs.getByName(if (hasReleaseKeystore) "release" else "debug")
        }
    }
    // Compile the wrapper's Kotlin (zxingcpp.BarcodeReader) and its JNI glue out of the
    // submodule — see the zxingCppWrapperSrc comment above.
    sourceSets["main"].kotlin.directories.add("$zxingCppWrapperSrc/java")
    // The same seed manifest and artwork ship in the iOS app and App Clip.
    sourceSets["main"].assets.directories.add("../../catalog")
    // The cross-platform test cases in tests/, shared with the iOS unit tests.
    sourceSets["test"].resources.directories.add("../../tests")
    sourceSets["androidTest"].kotlin.directories.add("../test-support")
    sourceSets["androidTest"].assets.directories.add("../../tests/ui")
    externalNativeBuild {
        cmake {
            path = file("$zxingCppWrapperSrc/cpp/CMakeLists.txt")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
      compose = true
      aidl = false
      buildConfig = true
      shaders = false
    }

    packaging {
      resources {
        excludes += "/META-INF/{AL2.0,LGPL2.1}"
        // Per-artifact copies of the Apache-2.0 text and NOTICE, one from every
        // dependency that ships them. Attribution and the license text itself already
        // ship in R.raw.aboutlibraries, which the About screen renders, so nothing
        // reads these.
        excludes += "/META-INF/**/LICENSE.txt"
        excludes += "/META-INF/NOTICE.md"
        // At runtime, Kotlin builtins metadata is read only by kotlin-reflect, and the probes file
        // only by the coroutines debug agent; the app uses neither.
        excludes += "/kotlin/**"
        excludes += "/DebugProbesKt.bin"
      }
    }

    testOptions {
      // Zero the device animation scales while instrumented tests run — sheets and
      // dialogs settle instantly instead of racing the screenshot capture.
      animationsDisabled = true
    }

    installation {
        // pm's default is INSTALL_ALL_USERS, so installDebug and connected tests
        // would show up in every user on the device. "current" is whoever is in
        // the foreground. `adb install` does not read this; that command has to
        // pass the same flag itself.
        installOptions.addAll(listOf("--user", "current"))
    }
}

// Only device tests need the isolated install. Keep the existing JVM test task.
androidComponents.beforeVariants { variant ->
    variant.hostTests[HostTestBuilder.UNIT_TEST_TYPE]?.enable = variant.buildType == "debug"
}

kotlin {
    jvmToolchain(17)
}

baselineProfile {
    // Reorder the release dex so the classes in the startup profile (the generator's
    // startup() journey) sit contiguously — fewer page faults on cold start.
    dexLayoutOptimization = true
}

// Attribution list generation. Only collect the release classpath (what actually
// ships — drops debug/test-only tooling like ui-tooling, ui-test-manifest), and
// merge duplicate artifacts that resolve to the same library.
aboutLibraries {
    collect {
        filterVariants.addAll("release")
        // zxing-cpp is compiled from source, so it is not on the dependency graph the plugin
        // scans — without this it would ship Apache-2.0 code with no attribution. The entry
        // in config/libraries/ puts it back on the About screen, as another does for the bundled
        // Outfit font. Path is relative to this module.
        configPath = file("../config")
    }
    library {
        duplicationMode = com.mikepenz.aboutlibraries.plugin.DuplicateMode.MERGE
        duplicationRule = com.mikepenz.aboutlibraries.plugin.DuplicateRule.SIMPLE
    }
}

dependencies {
  implementation(platform(libs.androidx.compose.bom))

  // Core Android dependencies
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.activity.compose)

  // Baseline profile: profileinstaller compiles the checked-in profile into ART on
  // install/first run; :baselineprofile is the generator (its build.gradle.kts
  // header says how to regenerate).
  implementation(libs.androidx.profileinstaller)
  baselineProfile(project(":baselineprofile"))

  // QR scanning — in-app CameraX preview decoded by zxing-cpp. Fully on-device
  // and telemetry-free (unlike ML Kit), works without Google Play Services, and
  // opens instantly with no first-use module download; see ScanScreen.kt.
  // Deliberately no camera-view: PreviewView pulls AppCompat, Fragment, ViewPager
  // and camera-video into the APK, and CameraPreviewView.kt covers the one thing
  // this app wanted from it.
  implementation(libs.androidx.camera.camera2)
  implementation(libs.androidx.camera.lifecycle)
  implementation(libs.androidx.camera.core)

  // Open-source license list (About screen)
  implementation(libs.aboutlibraries.compose.m3)

  // Arch Components
  implementation(libs.androidx.lifecycle.runtime.compose)

  // Compose
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.material.icons.core)

  // Card-state previews (HomeRoomSection.kt, fed by ui/preview/CardSamples.kt). @Preview is
  // declared on main because it annotates the private composables it renders; the
  // renderer behind it is debug-only and never ships. (ui-tooling-preview already
  // arrives transitively via aboutlibraries-compose-m3 — declared anyway, because
  // compiling against another library's transitive dependency breaks silently.)
  implementation(libs.androidx.compose.ui.tooling.preview)
  debugImplementation(libs.androidx.compose.ui.tooling)

  // Navigation
  implementation(libs.androidx.navigation3.ui)
  implementation(libs.androidx.navigation3.runtime)

  // WebView compat — document-start script injection (game host and legal viewer).
  implementation(libs.androidx.webkit)

  // Play install referrer — the first launch after a game page's store link joins that
  // room (CONTRACT.md §13). Asks the on-device Play Store; nothing leaves the device.
  implementation(libs.android.installreferrer)

  // JVM unit tests (src/test), over the shared cases in tests/
  testImplementation(libs.junit)
  testImplementation(libs.robolectric)

  // Instrumented smoke test + store-screenshot capture (androidTest/StoreScreenshotTest.kt)
  androidTestImplementation(platform(libs.androidx.compose.bom))
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  androidTestImplementation(libs.androidx.test.ext.junit)
  androidTestImplementation(libs.androidx.espresso.core)
  // OkHttp's AndroidX Startup provider must share the instrumented app's
  // classpath. The standalone test APK has no copy of AndroidX Startup.
  add("instrumentedImplementation", libs.okhttp)
  // System permission dialogs (androidTest/LocalNetworkGateTest.kt)
  androidTestImplementation(libs.androidx.uiautomator)
}
