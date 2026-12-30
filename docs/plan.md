# Plan

Decided 2026-12-22. This replaces the Capacitor proposal in Nostos#305 and
covers, on mobile, the offline mode described in Nostos#1104.

## The product in one paragraph

The phone is where people read on a train, listen on a walk and photograph a
page of a paper book. The desk is where they write. The app covers **read,
listen, keep and find again**. It does those offline and hands everything to
the web app, where the writing happens.

## Why not wrap the web app

The Nostos PWA already installs on Android and works well on a phone. A wrapper
would add a store listing and little else. The things the PWA cannot do well are
the reasons to have an app:

- open the library and a book with no connection
- play an audiobook for hours with the screen off, with lock-screen, headset and car controls
- receive a shared quote or file from another app
- feel instant when opening a book or turning a page

All four need native code at the centre, not at the edge.

## Scope of 1.0

| Area | In 1.0 | Not in 1.0 |
| --- | --- | --- |
| Library | Browse, collections (create, rename, move, delete), search, sort, filters with counts, quick actions, multi-select bulk actions, add book (file with a look at its title and author, paper book, ISBN scan), add an edition from the book page, download, reading status, To read list with suggestions, unlink, "I got this book" and ISBN lookup, full book page (status, finished date, paper page, rating, review, favourite, details, cover, editions, notes, delete, file upload/replace) | Bulk metadata editing, catalogue search, native imports, backups and server settings (linked from Settings) |
| EPUB | Read, typography, themes, contents, search in book, highlights, notes, passages, read aloud with device or server voices, live read-along sentence sync | — |
| PDF | Read, zoom, contents, page notes, text highlights ([spike](spikes/pdf-highlights.md)), read aloud with device or server voices | Highlights across two pages |
| Audio | M4B, M4A, MP3 and multi-track, chapters, speed in 0.05× steps shared with the web, sleep timer, background play, clips, continue in another edition | Casting |
| Keep | Quick note, share into Nostos, photo quote from paper books, note edit/topics/delete with undo on the book page | Handwriting recognition |
| Find again | All notes and highlights, topics (rename, merge, delete and kinds), `[[Topic]]` links, offline search with collections and commands | Topic map |
| Write | Ask Nostos by text or voice with topic suggestions, Documents list and reading offline, keep notes in them, "Used in" on topics, and "Continue in Nostos" opens the draft on the web | Writing Studio text editor, export, folder management |
| Account | Pair with Cloud or a self-hosted server, web settings links, feedback on Cloud | Sign-up, plans and payments in the app |

## Milestones

A milestone is done when its gate passes on a real phone, not only on an emulator.

### 0. Proof

Tracked in [#1](https://github.com/Christian-Gennari/nostos-mobile/issues/1).

Remove the risks that could change the stack. The code of a spike may be thrown away.

- Project scaffold, CI, and an app that starts on the emulator
- Mobile surface on the Nostos server
- **Spike: one highlight, two readers.** Highlights and reading positions must move both ways between Readium and the epub.js reader on the web.
- **Spike: PDF text selection and highlights.** Readium does not offer PDF highlighting yet.

**Gate:** 50 highlights in 5 real books made on the phone appear on the right
words on the web, and 50 made on the web appear on the right words on the
phone. A reading position opens on the same paragraph in both directions.
If this fails, stop and choose the reader again before milestone 1.

### 1. Read

Tracked in [#9](https://github.com/Christian-Gennari/nostos-mobile/issues/9).

Pairing, library, downloads, EPUB and PDF readers, highlights, notes, sync.

**Gate:** download a book, turn on airplane mode, restart the app, read a
chapter, highlight a passage, kill the app. Nothing is lost. Reconnect, and the
position and the highlight are on the web with no prompt.

### 2. Listen

Tracked in [#19](https://github.com/Christian-Gennari/nostos-mobile/issues/19).

Audiobook player with background play, media controls, chapters, sleep timer,
clips and offline tracks.

**Gate:** two hours of a multi-track audiobook with the screen off, through one
phone call and one Bluetooth disconnect. It never stops by itself or loses its
place by more than 5 seconds.

### 3. Keep and find again

Tracked in [#25](https://github.com/Christian-Gennari/nostos-mobile/issues/25).

Notes, topics, offline search with collections and commands, share target, photo quote, To read list with
suggestions, unlink, "I got this book" and ISBN lookup.

**Gate:** from the home screen, a sentence in a paper book is a saved quote with
book and page in under 20 seconds, with no connection.

### 4. Polish and launch

Tracked in [#31](https://github.com/Christian-Gennari/nostos-mobile/issues/31).

Design pass on every screen, accessibility, tablets and foldables, home-screen
widget, performance budget, store listing, closed test, Google Play.

**Gate:** the checklist in [design.md](design.md) passes, the closed test has
run, and the app is live on Google Play.

### 5. iOS

Tracked in [#40](https://github.com/Christian-Gennari/nostos-mobile/issues/40).

Starts only after Android 1.0 is live. It reuses the shared core and adds a
SwiftUI interface with the Readium Swift toolkit.

## Risks

| Risk | What we do |
| --- | --- |
| Highlights drift between two EPUB engines | Spike first. Store the CFI, the words and the text around them. The server already places Kobo highlights by finding the words in the file. |
| pdf.js is slower than a native PDF engine | Measure time and memory on a physical phone in #16. PDFium is the fallback. |
| Google Play asks new personal accounts for 12 testers during 14 days | Open the account and recruit testers during milestone 1, not at the end |
| A subscription app breaks Play payment rules | The app sells nothing and does not link to prices. See [release.md](release.md). |
| A self-hosted server is older than the app | The app asks for the server's capabilities and says which version is needed |
| Downloads raise Cloud hosting cost | Files download once and are kept. No background prefetch of whole libraries. |
| Two interfaces to maintain | The app stays smaller than the web on purpose. A feature needs a mobile reason to enter. |
