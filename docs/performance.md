# Performance

The 1.0 speed budget is measured on a mid-range phone with a release build and
a library of 1,000 books. It comes from the "What polished means" checklist in
[design.md](design.md):

| Journey | Budget |
| --- | --- |
| Cold start to a usable Home | under 1 second |
| A downloaded book opens on its page | under 1 second |
| Page turns, scrolling and transitions | no visible stutter |
| Library with 1,000 books | smooth browse, filter, sort and search |

## The CI budget gate

Every pull request runs the budget tests as part of `./gradlew check`, so a
regression fails CI before it reaches `main`.

### Shared database and search budgets

`shared/src/jvmTest/kotlin/page/nostos/shared/perf/SpeedBudgetTest.kt` seeds a
real SQLite Room database with 1,000 books, 5,000 notes, local files, progress,
collections and topics. It warms each query once, measures the best of three
runs, and enforces:

| Operation | Budget |
| --- | --- |
| Home desk (current book, open books, resurfacing highlight) | under 150 ms |
| Library query and filter/sort (all, downloaded, audiobooks, collection) | under 150 ms |
| Open a downloaded book (detail, files, progress, notes) | under 100 ms |
| Offline search (prefix, Swedish diacritic, typo) | under 100 ms |
| Pagination and scroll windows (books and notes) | under 50 ms |

The existing `SearchPerformanceTest` also guards 10,000-note search under
100 ms, and `PerformanceTest` guards first sync and list queries.

### Compose startup and interaction budgets

`android/src/test/kotlin/page/nostos/app/perf/StartupAndScrollBudgetTest.kt`
runs under Robolectric with `@Config(sdk = [35], application = Application::class)`.
It checks:

- `android/src/main/baseline-prof.txt` exists, is non-empty, and every
  non-comment rule is valid ART Human-Readable Profile (HRF) syntax with
  `H`/`S`/`P` flags and a valid JVM class or method descriptor.
- `androidx.profileinstaller.ProfileInstaller` is on the release classpath.
- First composition of `HomeScreen` and `LibraryScreen` with 1,000 books stays
  under 1,000 ms in Robolectric (after a warm-up composition of the screen with
  an empty state, so class loading does not make CI flaky).
- A short burst of rapid page-turn or library scroll/filter state updates
  stays under 500 ms.

These Robolectric limits are deliberately CI-safe; the real 1-second budgets
are verified on a physical phone with the release build.

### Release build in CI

`.github/workflows/ci.yml` runs:

```sh
./gradlew --no-daemon check :android:assembleDebug :android:assembleRelease :android:verifyReleaseBaselineProfile
```

It then checks the unsigned release APK with `unzip -l` to prove that
`assets/dexopt/baseline.prof` and `assets/dexopt/baseline.profm` are packaged.
This means every pull request compiles R8, compiles the Baseline Profile and
passes every speed-budget test.

## Baseline Profile

The Baseline Profile lives at `android/src/main/baseline-prof.txt`. It covers
cold start and the critical journeys: `NostosApplication`, `MainActivity`,
`AppContainer`, `NostosApp`, Home, Library, Book, the EPUB and PDF readers, the
audio player and service, Search, Capture, To read, the shared Room database,
repositories, sync engine and search, plus Compose runtime/UI/Material 3,
Room/SQLite bundled driver, OkHttp/Ktor, Coil, Media3 ExoPlayer and Readium.

AGP compiles the text profile into `assets/dexopt/baseline.prof` and
`assets/dexopt/baseline.profm`. `androidx.profileinstaller:profileinstaller`
installs it on Android 12+ (and the release build uses ART's cloud/profile
compilation on older versions).

The release build type is minified and resource-shrunk:

```kotlin
release {
    isMinifyEnabled = true
    isShrinkResources = true
    proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
}
```

`android/proguard-rules.pro` keeps the app entry points, services, receivers,
widgets, WebView JavaScript bridges, Room generated classes, kotlinx
serialization serializers, Ktor/OkHttp, Coil, Media3, Readium, Tesseract JNI,
ZXing and CameraX surfaces. The build must finish with zero R8 missing-class
errors.

To verify the packaged profile locally:

```sh
export JAVA_HOME=/home/dev/.jdks/temurin-17 ANDROID_HOME=/home/dev/Android/Sdk
./gradlew --no-daemon :android:assembleRelease :android:verifyReleaseBaselineProfile
unzip -l android/build/outputs/apk/release/android-release-unsigned.apk | grep baseline.prof
```

## On-device profiling

Use a release build on a mid-range physical phone with a library of 1,000
books. Keep the phone plugged in for frame profiling, then unplug for battery.

### Cold start

```sh
adb shell am force-stop page.nostos.app
adb shell am start -W -n page.nostos.app/.MainActivity
```

Record `TotalTime` and `WaitTime` from several runs. The target is a usable
Home in under 1 second. After the first run, ART should use the Baseline
Profile; `adb shell cmd package compile -m speed-profile -f page.nostos.app`
forces a profile-guided compile for comparison.

### Opening a downloaded book

Time from tapping Continue on Home to the reader showing its page. Use screen
recording or `adb shell am start -W` for the reader activity, and repeat with
the book already downloaded and airplane mode on. The target is under 1 second.

### Page turns and scrolling

Reset frame stats, perform a fixed scroll or page-turn sequence, then read the
frame times:

```sh
adb shell dumpsys gfxinfo page.nostos.app reset
# Scroll the 1,000-book Library or turn 20 pages in the EPUB reader.
adb shell dumpsys gfxinfo page.nostos.app framestats
```

Look at the 90th and 99th percentile frame times. A 60 Hz phone has a 16.7 ms
frame budget; no frame should visibly exceed it during a steady scroll or page
turn. Repeat in the Library grid, the Library list, the EPUB reader and the
PDF reader.

### Macrobenchmark

The repository does not yet include a `macrobenchmark` module. When one is
added, run `./gradlew :macrobenchmark:pixel6Api35Benchmark` on a device or
emulator and compare `StartupTimingMetric`, `FrameTimingMetric` and
`CompilationMode.Partial(baselineProfileMode = BaselineProfileMode.Require)`
against the same budgets.

## Battery over two hours of offline listening

This is the protocol for the two-hour audiobook battery check in issue #34.

1. Install the release build on the phone and download one multi-track
   audiobook while online.
2. Turn on airplane mode and confirm the audiobook plays from local files.
3. Set media volume to a normal listening level and connect headphones or a
   Bluetooth speaker if that is the normal use.
4. Charge the phone to 100%, then unplug it.
5. Reset battery stats:

   ```sh
   adb shell dumpsys batterystats --reset
   ```

6. Start playback in Nostos, turn the screen off, and let it play for two
   hours without touching the phone. Note the start time and battery level.
7. After two hours, stop playback and collect the report:

   ```sh
   adb shell dumpsys batterystats page.nostos.app > batterystats-nostos.txt
   adb shell dumpsys batterystats --charged > batterystats-charged.txt
   adb shell dumpsys power > power.txt
   ```

8. Record in the issue:
   - battery percentage before and after two hours,
   - estimated mAh used and screen-off time,
   - `NostosAudioService` partial wakelock time and count,
   - CPU time and wakeups attributed to `page.nostos.app`,
   - any `AudioTrack`, `MediaCodec` or `ExoPlayer` errors in `adb logcat`.

Pass criteria: playback never stops, the position is within 5 seconds of the
expected two-hour mark, and the app has no unexplained wakeups or wakelocks
beyond the active media playback session. Compare with airplane mode off only
if you also want to measure sync overhead; the offline number is the one that
matters for the battery budget.
