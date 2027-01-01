# Architecture

## Decisions

| Question | Choice | Why |
| --- | --- | --- |
| UI on Android | Kotlin, Jetpack Compose | Best feel and least friction with media, widgets and system gestures |
| Shared code | Kotlin Multiplatform module with no UI | Sync and storage are the hard parts, and iOS can reuse them |
| UI on iOS, later | SwiftUI | The reader is native on each platform anyway, so shared UI would save little |
| EPUB engine | Readium Kotlin toolkit (3.4.0 at the time of writing, BSD-3-Clause) | Maintained, with pagination, search, highlights and text-to-speech, and a Swift sibling for iOS |
| PDF engine | pdf.js (legacy build) in a local WebView | The web reader's own engine, so highlights land on the same words. See [the spike](spikes/pdf-highlights.md). PDFium found 55 of 70, pdf.js 70 of 70 |
| Audio | Media3 with a `MediaSessionService` | Handles background play, lock screen, headset, Bluetooth and Android Auto |
| Local data | Room (multiplatform) with SQLite full-text search; a separate `CaptureDatabase` (`nostos-capture.db`) for the To read list and capture queues | Offline search and safe local writes without changing the library schema for each capture feature |
| Network | Ktor and kotlinx.serialization | Multiplatform |
| Background work | WorkManager | Survives restarts and respects battery and Wi-Fi rules |

Considered and rejected:

- **Capacitor.** See [plan.md](plan.md#why-not-wrap-the-web-app).
- **Flutter and React Native.** Both would wrap the same native Readium and media
  libraries through a bridge, in the two places where the app must be best.
- **Compose Multiplatform for iOS.** Stable, but the reader and the player would
  still need native iOS code. Can be reconsidered at milestone 5.

## Platform

- Application id `page.nostos.app`
- `minSdk` 26, `targetSdk` 36, `compileSdk` 37. Readium 3.4.0 needs at least
  24 and compiles against 37. Google Play requires new apps to target 36.
- No Google Play Services in the app, so that one build can go to Play, direct
  download and F-Droid.

## Modules

```text
android/        Compose app: screens, navigation, theme, widget, share target
  reader/       Readium host, selection, decorations, typography
  player/       Media3 service and player screen
shared/         Kotlin Multiplatform, no UI
  protocol/     Wire types and API client
  store/        Room database, file store index, search
  sync/         Outbox, cursors, merge, download queue
ios/            Added at milestone 5
docs/
```

Start with these modules. Split further only when build time or a real boundary
asks for it.

## Data rules

1. **The screen reads only from the local database.** The network fills the
   database. No screen waits for the server.
2. **Every change is written locally first**, in one transaction with an outbox
   row. Killing the app a moment later loses nothing.
3. **Sync is safe to repeat.** Ids are made on the device (UUIDv7), and a retry
   never creates a duplicate.
4. **Nothing a person wrote is overwritten silently.** If a note changed in two
   places, both texts are kept, as in Ruelle's lossless rule.
5. **Position moves by most recent time.** If another device is ahead while the
   book is open in the reader, the reader offers a quiet "Jump to 42%". When the
   book is closed, the newer position is applied to the local progress at once.
6. **Order of a sync:** new topics (`/topics/sync`), kind writes, then topic
   renames, merges, descriptions, kind assignments and deletes, then
   annotations, collections created or changed, progress, book edits, covers,
   book deletes, library, downloads. Progress goes before book edits so an
   explicit finished date applies after the status. Rating, favourite and
   review are the work's: a local edit writes every local edition with the
   same work id, and a pending edit wins over the library snapshot until the
   server confirms it. A note belongs to the edition it was made in, but the
   book page shows the notes of every edition with the same work id, as the
   web does, with a filter for one edition. Readers and the player show only
   their own edition's notes, because a place exists in one file.
7. **Library writes are optimistic and safe to reject.** Books, covers and
   collections are written to Room with an outbox row in one transaction, and
   repeated edits merge into one pending patch. A network error keeps the row;
   a definite server rejection (400, 404, 409, 422) drops the row without
   blocking the queue, records the refusal for a screen to show, and makes the
   next snapshot restore the server's version. Editions link, unlink and
   suggestions use the network directly and refresh the library afterwards.
   A paper book's page is saved as locator `{"page":n}` with
   `floor(page / pageCount * 100)` percent (clamped 1..100, 0 without a page
   count); the last page counts as finished. A paper note anchor is sent as
   `physical_page`; older local `page` rows still read and sync the same way.
   Topic and kind writes use the same optimistic outbox and refusal handling:
   rename, merge and delete rewrite local note text with the server's
   `[[Name]]` rules without queueing note edits, and an unsent local note edit
   keeps its row and is rewritten in place. A rename onto an existing folded
   name becomes a merge. A created kind adopts the server's id in topics,
   pending rows and the kind order. To read unlink and acquire live in
   `CaptureDatabase`'s outbox; acquiring removes the entry locally at once.
   Reading list entries keep the wire's suggested books plus a local record of
   dismissed suggestions. ISBN lookup uses the paired server when it advertises
   `isbn_lookup` and the phone is online; without the feature or offline it
   keeps the Open Library lookup.
8. **Capture has its own database and queues.** To read list entries, offline
   paper book creation and resumable shared-file uploads live in
   `CaptureDatabase` (`nostos-capture.db`). Notes still go through the
   `AnnotationRepository` outbox; their capture source and any pending local
   book id travel with the note when it syncs. An offline paper book is an
   optimistic local book until `POST /mobile/v1/books` returns the server id,
   then its notes and list links move to that id before they sync, and a page
   opened under the phone's id moves to the server's. The phone sends its own id
   for the book as `client_id`, so a repeated request adds the book once. A new
   edition also keeps the book it belongs to (`editionOfBookId`); it shows on
   that book's page at once, and a book that is still only on the phone is
   created before its editions. A file transfer holds its own lock, so notes
   and lists keep syncing while a long audiobook uploads. Discover
   pages, opened Discover books, preferences and a small outbox
   (`PREFERENCES`, `DISMISS`, `RESTORE`, `RESET`) also live in
   `CaptureDatabase`. The screens read the cached page and the local To read
   list; a refresh stores the page and server preferences in one transaction,
   keeps pending local preferences ahead of the server copy, and sync drains a
   reset first, then preference updates, then restores and
   dismissals. A 404/405 for a Discover route drops the queued row instead of
   blocking the queue. Each sync round also refreshes the stored
   `server_account.features` and `serverVersion` from
   `/mobile/v1/capabilities` without losing the account state, clock offset or
   pairing time; a missing connection keeps the stored capabilities.
9. **Capture tools work offline and free of Google Play Services.** Photo OCR
   uses bundled Tesseract fast models (`eng` and `swe`) and barcode scanning
   uses ZXing with CameraX `ImageAnalysis`; the page viewfinder is CameraX too.
   Every word keeps its place on the photo (`PageWord`), which is what the
   highlight on the page is drawn from. When the server can find a passage
   by itself (`page_capture`), `PageCaptureController` sends it the OCR text and
   the reader's words. It runs in the app's scope, so leaving the screen does
   not lose a capture; words that cannot be placed then become a plain note.
10. **Downloads are a persistent local queue.** Each book has one row in
   `local_files` with its state (`QUEUED`, `RUNNING`, `PAUSED`,
   `WAITING_WIFI`, `FAILED`, `DONE`), bytes, total, etag and `.part` path.
   Resuming sends an HTTP Range request, completion renames the `.part` file
   atomically, and Wi-Fi-only is the default with a per-download mobile-data
   override. Removing a file never deletes book metadata, notes or progress.
11. **Documents are a copy; document writes are phone data.** The tree, cached
   content and kept notes live in `NostosDatabase` because they copy the
   paired server. Creates, note attaches and detaches queue in
   `CaptureDatabase`'s outbox with the same retry and refusal rules as the
   other capture writes: a client UUID makes a create idempotent, creates
   send before attaches and detaches, a definite refusal drops the row and
   records a `LibraryWriteFailure`, and a 404 for a document deleted on the
   web drops its local copy. Every opened document and its kept notes stay
   readable offline. Without the `writings` feature the app hides Studio
   and queues nothing.
12. **Looking something up never moves a saved place.** Notes, highlights,
    citations, search results, contents jumps, page jumps, in-book searches
    and read-along detached browsing enter lookup mode on a started EPUB or
    PDF, keeping the original saved place across repeated jumps. While lookup
    mode is active, readers and the audiobook player write no progress, so
    offline lookup creates no PROGRESS outbox rows and pushes no progress
    entries. `Go back` restores the saved place with no write; `Read from here`
    commits the new place with a temporary Undo that restores the previous
    one. A finished book opens in finished lookup, and `Read again` needs
    explicit confirmation: it clears the finished date locally, sets
    `reopenPending`, and sends `reopen: true` on the next progress push until
    the server confirms it. Five consecutive page turns one way or two minutes
    of active listening emphasize `Read from here`; closing without acting
    records a once-only local resume offer (never synced, never in the
    outbox) shown the next time the book opens at its saved place. Audiobook
    scrubbing, skips and chapter jumps remain ordinary listening.
13. **A switch between the ebook and its audiobook keeps the sentence, as on
    the web.** The place is where the person is now: the player's live playhead
    or the first text on the visible page, also when the other edition was used
    later. Only a finished source leaves the target where it was. The cached
    sync map or `locate-text` names a chapter and an offset into its prose;
    `heardSentenceFor` keeps that offset until the EPUB reader has the chapter,
    goes to the sentence and saves its exact CFI. `locate-audio` gives the
    second for the page, and the player goes there even when it already holds
    the book. The server may have to transcribe first, so a switch waits up to
    30 seconds, the sheet says so, and closing the sheet gives it up. Without an
    answer the percentage is mapped on the length of the text, not on the
    number of chapters.

## Highlight anchors

A highlight stores three things: the EPUB CFI range, the selected text, and
about 64 characters before and after it.

- **Phone to web:** the app builds a CFI in the reader's web view. The server
  checks it against the book, finds the words and stores the exact range. It
  already does this for Ruelle.
- **Web to phone:** the app resolves the CFI in the chapter. If the words there
  do not match, it searches for the text with its context.
- If neither works, the note stays in the list and is marked as not placed. It
  is never drawn on the wrong words.

Android ends and restarts its text selection mode each time a selection handle is
dropped, so the readers never take the end of that mode as the end of the
selection. They ask the page itself which words are selected.

A place in an EPUB is saved as the CFI of the first word on screen, not of the
paragraph it belongs to, because that paragraph can start on the page before.

## Security

- One token per phone, from pairing. It can be revoked in Nostos under
  **Settings → Devices**.
- The token is encrypted with a key in the Android Keystore and is left out of
  system backups.
- HTTPS by default. Plain HTTP is allowed only for private network addresses,
  after a clear warning, because many people self-host on a home network.
- Self-hosted servers may use a private CA. The app trusts both system and
  user-installed CA certificates (Android's user certificate store), while
  hostname verification and certificate chain checks stay enforced.
- Unpairing deletes books, notes and the token from the phone. If changes have
  not synced, the app says so first.
- No analytics or trackers. Crash reports are shared only if the person chooses to.
- Ask Nostos voice notes are recorded only into the app cache and deleted after transcription, on cancel and at app start. The app asks for `RECORD_AUDIO` on the first tap and never logs audio or text.
- Settings links to the web app carry only the paired server's origin and a fixed section path; feedback opens `https://nostos.page/feedback?from=app` only on Nostos Cloud. No token, email or personal value goes in a URL.

## Tests

- `shared`: unit tests on the JVM, including two devices editing the same data
  and a connection lost at every step.
- Contract tests against a real Nostos container, for the oldest supported
  release and the latest one.
- A small set of public-domain books as reader fixtures, with expected anchors.
- Screenshot tests for each screen in light and dark, at 100% and 200% text size.
- A short emulator run of the milestone gates before every release.
