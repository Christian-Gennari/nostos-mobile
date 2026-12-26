# Alpha Chaos Testing

Nostos Mobile includes a seeded, persona-driven chaotic testing harness designed to simulate unpredictable alpha users before Play Store release: flaky train commutes, malformed ebooks/PDFs, impatient double-tapping, extensionless Android share intents, and corrupted network/input boundaries.

## Personas & Test Suites

1. **Persona 1 — Flaky Commuter (Multi-Device Sync & Offline Chaos)**
   - [`AlphaChaosFuzzTest.kt`](../shared/src/jvmTest/kotlin/page/nostos/shared/chaos/AlphaChaosFuzzTest.kt)
   - Runs a 100-step randomized multi-device sync campaign across two independent Room databases (phone + tablet) talking to `FakeNostosServer` with mid-flight HTTP 500s, 429 rate limits, invalid JSON, network cuts, offline edits, highlights, topic edits, deletions, undos, and status flips, verifying full convergence with zero data loss.
   - Also verifies `CaptureSyncEngine.syncReadingList` propagates coroutine cancellation rather than silently swallowing it.

2. **Persona 2 — Adversarial Content & Math Chaos**
   - [`AlphaChaosFuzzTest.kt`](../shared/src/jvmTest/kotlin/page/nostos/shared/chaos/AlphaChaosFuzzTest.kt) (`ServerAddressParser`, `Isbn`, `AudioPlaybackMath`, `IsoTime`, `EditionHandoff`, `WritingCitations`, `NoteConnections`)
   - [`AlphaChaosEdgeCaseTest.kt`](../android/src/test/kotlin/page/nostos/app/chaos/AlphaChaosEdgeCaseTest.kt) (`DocumentParser` HTML & Markdown deep nesting / fuzz, `BookMetadataReader` invalid XML numeric entities & UTF-16BE PDF titles, `ReadingStartMath` NaN boundaries, `Notices` `Retry-After` overflow, `PdfPageCodec` & `AudioTimeInput` bounds).

3. **Persona 3 — Impatient Tapper (ViewModel & Share UI Chaos)**
   - [`AlphaChaosEdgeCaseTest.kt`](../android/src/test/kotlin/page/nostos/app/chaos/AlphaChaosEdgeCaseTest.kt)
   - Rapidly fires interleaved queries, errors, retries, and connection attempts against `SearchViewModel` and `ConnectViewModel`, verifying no stuck spinners or leaked error states.

4. **Persona 4 — Android Runtime Share & Local PDF Server Chaos**
   - [`AlphaChaosAndroidRuntimeTest.kt`](../android/src/test/kotlin/page/nostos/app/chaos/AlphaChaosAndroidRuntimeTest.kt)
   - Uses Robolectric + a custom `ContentProvider` to simulate sharing extensionless files with MIME types (Google Drive / Gmail / Chrome / Telegram style), missing display names, >255-byte filenames, and NUL/path-separator injection into `stageSharedFile` and `stageBookFile`.
   - Fuzzes `PdfAssetServer` with path traversal attempts, malformed `Range:` headers, wrong tokens, and unknown endpoints.

## Running the Chaos Suites

Run with the deterministic default seed (`0x4E05705`) used in CI:

```bash
./gradlew :shared:jvmTest --tests "*AlphaChaos*" :android:testDebugUnitTest --tests "*AlphaChaos*"
```

Run a fresh randomized alpha session with a new seed (every assertion logs the seed so failures are 100% reproducible):

```bash
./gradlew :shared:jvmTest --tests "*AlphaChaos*" :android:testDebugUnitTest --tests "*AlphaChaos*" -Dnostos.chaos.seed=$(date +%s)
```

Replay a specific seed that uncovered a failure:

```bash
./gradlew :shared:jvmTest --tests "*AlphaChaos*" :android:testDebugUnitTest --tests "*AlphaChaos*" -Dnostos.chaos.seed=1735214400
```
