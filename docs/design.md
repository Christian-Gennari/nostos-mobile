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
5. **One of everything.** See the calm rules below.
6. **No streaks, badges or nagging.** Notifications exist only for playback and
   downloads that the person started.

### Calm rules

New features join a screen without adding to what is always visible.

- **Top of a screen:** the title, at most three icons, and one row of filters.
  Search opens in place of the title. Anything rarer goes in the one ⋮ menu.
- **One primary button per screen or sheet.** A sheet closes with its ✕, so it
  has no second Cancel button.
- **Row actions live in one place.** A tap opens the row. The rest sits behind a
  long press or one ⋮ per row, never as a line of buttons under it.
- **Say things once.** No box explains normal behaviour, no count or date is
  shown twice, and an empty section is left out with its heading.
- **Rare fields fold.** Forms show what most people fill in, then "More details".
- **Intent first, method second.** When one user intent has multiple ways to
  accomplish it (for example, adding a book to To read manually or from the
  library, or listening to an ebook via read-along, the full audiobook player,
  or read-aloud), show **one** control for the intent — never two or more
  competing buttons on the same screen. Tapping that control reveals the
  methods in a polished `NostosSheet` with `NostosChoiceRow` items (icon tile,
  clear title, short description, chevron), not a bare floating dropdown. Never
  duplicate the same action across the top bar, bottom bar, overflow menu, and
  floating bars at once.

`NostosTopHeader`, `NostosSelectionBar`, `NostosIconAction`, `NostosListAction` and
`NostosValueRow` draw these patterns. Use them before you add a new layout.

Settings are rows in named groups: `NostosSettingRow` puts an icon, a title, one
quiet line and one control on each row. A row has a second line only when that
line says something the title does not. A step that needs a decision (sign out)
is a dialog, a list of links is a sheet, and a notice is on top of the page only
while there is something to do.

While somebody reads and listens, the page shows the audio bar and at most one
card above it. A line that only informs leaves by itself. The app retries a busy
service by itself and never shows a raw server message.

## Structure

Five symmetric slots at the bottom on phones (and in the rail on tablets):
**Books**, **Brain**, **Ask** (centred), **Studio** (when writings are supported),
and **You**.

- **Books** opens the reading desk (**Home**): the current book with one
  Continue button, the other open books in a short list, an **Open Library**
  link to the full catalogue (**Library**, with collections, filters and
  downloads), and one highlight that comes back from an earlier month. Leaving
  Books and tapping **Books** returns to the last active Books view; re-tapping
  **Books** or pressing Back from Library returns to **Home**.
- **Brain** shows highlights, notes and topics, by book, by topic or on the map.
- **Ask** opens Ask Nostos from the centre slot.
- **Studio** lists writing studio documents and folders when supported by the
  paired server.
- **You** opens account, search, downloads and settings. Its header says whose
  account it is and carries two marks: the plan, when the server knows it, and
  **Cloud** or **Self-hosted**. A self-hosted server has no accounts, so its
  header shows the server address.

On Home the current book is the title of the page. The greeting above it is a
small muted label, never a second title.

Capture saves a thought, a quote or a photographed page. It opens from the **+**
in Brain and from a book's own page, where the note already has its book. Home
has no floating button: it covered the last rows of the desk.

Photographing a page takes the whole screen, and the page stays in view from the
photo to the saved quote. The steps are aim, say, find and kept; one round button
in one place takes the photo, listens and saves. The app asks one thing, "What do
you want to keep?", while it reads the photo. What it finds is highlighted on the
photo itself. Marking by hand works there too: a tap keeps a sentence, another tap
keeps more, and hold and drag keeps exact words. It stays one tap away, and is the
only way when the server has no AI or the phone is offline.

Words selected in an EPUB or a PDF show one small popup beside them. A tap on a pen
highlights at once; Note, Copy, Passage and Ask sit in one row under the pens. The
popup stays above the words, or below them and clear of the selection handles, and
never covers them. It steps aside while a handle moves and comes back when the words
rest. Only a tap outside it, Back or a finished action ends the selection. A note that
is closed without saving returns to the popup, with the words still selected and the
text kept. Words that run over a PDF page break are offered as a passage.

A mini player sits above the bottom bar while a book is loaded. Its ✕ saves the
place, stops playback and removes the bar.

## Look

- Colours, highlight pens and topic kinds come from the web app's tokens.
  They are not picked again here.
- Hanken Grotesk for the interface and Newsreader for reading and titles.
- Libron is the default EPUB reading face (matching the web app and Ruelle), with Newsreader and Hanken Grotesk as alternates.
  Readers can choose another reading typeface.
- Reading themes: paper, white, dark and true black.
- Phosphor icons, as on the web.
- Launcher icon from `brand/`, with a monochrome layer for themed icons.
- Android's dynamic colour is off. A book cover and the paper set the tone.

## Approved screens

The owner approved these on 2026-12-22, with "The desk" as Home. Build from them.
They were drawn at 360 by 780 dp. "One book" is kept only as a record.

![Home](design/home.png)
![Library, book page, player and photo quote](design/screens.png)
![Reader](design/reader.png)

The HTML source is in `design/source/`. Run `python3 gen.py` there to rebuild the
pages. It reads Phosphor icons from a Nostos checkout. The books and covers in
the pictures are sample data.

## Tokens

The shared components follow the web app's primitives. The mapping and the few
deliberate differences are in [web-parity.md](web-parity.md).

| Token | Light | Paper | Dark |
| --- | --- | --- | --- |
| background | `#FBFBFC` | `#FBF5EB` | `#0D0E11` |
| surface | `#FFFFFF` | `#FEFBF5` | `#121318` |
| text | `#121316` | `#2B2118` | `#F0F1F4` |
| muted text | `#4A4D54` | `#574A3E` | `#C4C7D0` |
| light text | `#6A6B6F` | `#716558` | `#8B909F` |
| border | `#E5E7EB` | `#E6DFD3` | `#2A2D37` |
| primary CTA | `#121316` | `#382B21` | `#F0F1F4` |
| accent | `#293E32` | `#293E32` | `#8FBFAE` |

Highlight pens: sage `#B7E4CF`, amber `#FFDA00`, blue `#BCD9F2`, rose `#F7C6D9`.
Every pen picker shows them in this order, as on the web.
Highlighted quotes sit beside a square vertical rail in their pen colour across
all themes, matching the web app.

| Use | Type |
| --- | --- |
| Screen title | Newsreader Medium 28 sp |
| Book or section title | Newsreader Medium 23 to 28 sp |
| Quote | Newsreader Regular 19 sp, line height 1.5 |
| Body | Hanken Grotesk Regular 15 sp |
| Button | Hanken Grotesk Medium 15 sp |
| Row title | Hanken Grotesk SemiBold 15 sp |
| Detail | Hanken Grotesk Regular 13 sp |

Side margin 24 dp. Spacing in steps of 4 dp. Buttons and inputs use 8 dp
corners (buttons 44 dp high in a 48 dp target). Covers have 6 dp corners and keep a 2:3 shape.
A book without a cover shows a sibling edition's, or a generated one: title and author
on a cloth whose colour follows the title, the same colour as in the web app and in
every theme (`NostosCoverCloth`). A cover too narrow for a title shows the title's first letter
after a leading article ("The Metamorphosis" shows M), centred on the cover.
Rows are separated by a line, not put in cards. A highlighted quote is drawn in
Newsreader beside a 3 dp square rail in its pen colour (or the hairline border
when no pen is stored), matching the web app.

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
