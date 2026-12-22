# Design

The app is Nostos, not a new brand. Quiet, typographic, warm on paper. It should
also feel at home on Android.

## Principles

1. **The book is the interface.** Controls appear on a tap and leave again.
2. **Quiet over chrome.** Solve crowding with fewer things and plain text, not
   with more cards and tiles.
3. **One thumb.** The main actions are in the lower half of the screen.
4. **Offline is normal.** No error banners for a missing connection. A small
   mark shows what is on the phone.
5. **No streaks, badges or nagging.** Notifications exist only for playback and
   downloads that the person started.

## Structure

Four places at the bottom: **Home**, **Library**, **Notes** and **Search**.

- **Home** shows the current book, one tap from the page or the playhead, then the next few books.
- **Library** shows collections, filters and downloads.
- **Notes** shows highlights and notes, by book or by topic.
- **Search** covers books, notes and topics, and works offline.

One capture button saves a thought, a quote or a photographed page. A mini
player sits above the bottom bar while a book plays.

## Look

- Colours, highlight pens and topic kinds come from the web app's tokens.
  They are not picked again here.
- Hanken Grotesk for the interface and Newsreader for reading and titles.
  Readers can choose another reading typeface.
- Reading themes: paper, white, dark and true black.
- Phosphor icons, as on the web.
- Launcher icon from `brand/`, with a monochrome layer for themed icons.
- Android's dynamic colour is off. A book cover and the paper set the tone.

Before any screen is built, the key screens (Home, Library, book page, reader,
selection, player and capture) are designed as pictures and approved by the owner.

## What "polished" means

All of these must hold before 1.0. Speeds are measured on a mid-range phone
with a release build and a library of 1,000 books.

- [ ] Cold start to a usable Home in under 1 second
- [ ] A downloaded book opens on its page in under 1 second
- [ ] No visible stutter in page turns, scrolling or transitions
- [ ] Edge-to-edge layout and predictive back on every screen
- [ ] Rotation, split screen and a closed app return to the same place
- [ ] Usable with TalkBack, at 200% text size, and with reduced motion
- [ ] Touch targets of at least 48 dp and AA contrast in every theme
- [ ] Layouts designed for tablets and foldables, not stretched
- [ ] Every empty, loading, offline and error state is designed
- [ ] English and Swedish, with no hard-coded text
