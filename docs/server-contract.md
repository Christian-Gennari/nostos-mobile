# Server contract

The app needs a mobile surface in
[Nostos](https://github.com/Christian-Gennari/Nostos), used by both the
self-hosted server and Nostos Cloud.

## What exists today

`/ruelle/v1` serves Kobo devices and does most of the job. It has pairing with a
short code, a device token, a library feed with cursors, book files with range
requests, topics, annotations with a lossless merge, and progress.

## What is missing for a phone

| Need | Today |
| --- | --- |
| Audiobooks, with tracks and chapters | Left out of the library feed on purpose |
| Collections, series, editions, rating and favourite | Only shelf tags and a work id |
| Cover thumbnails | Spec mentions `?w=`, the device route returns the full cover. `/api` has a thumbnail route |
| To read list | Not in the feed |
| Create a book and upload a photo quote's note | Web only |
| Audio positions and clips | Annotation anchors cover EPUB and PDF |
| Return to the app after approval | `/pair?code=…` fills in the code, but the page is made for a second device and has no way back |
| A token that works only on the phone's routes | All paired devices share one token type and policy |
| Capability and version check | None |

## Decision

Add `/mobile/v1` beside `/ruelle/v1`, on top of the same services.

- **Not `/api`.** Those routes belong to the web app and change with it. An
  installed app can be a year old, so it needs a surface with a promise.
- **Not a wider `/ruelle/v1`.** Kobo devices should not receive data they
  cannot use, and two clients with different needs would slow each other down.

The merge rules stay in one place in the server. The two routes only shape them.

Library book entries also carry optional file fingerprint fields (`file_etag`,
`file_size`, `file_hash`, `file_updated_at`). The app records the fingerprint
with each downloaded file; when a later snapshot changes it, the app refreshes
the local file from a `.part` file and replaces it atomically without touching
notes, reading progress or the outbox.

Library book entries also carry the additive metadata fields `page_count`,
`personal_review`, `edition_rating`, `edition_review`, `publisher`,
`place_of_publication`, `isbn`, `asin`, `edition`, `editor`, `translator`,
`categories`, `first_published`, `edition_description` and `edition_subtitle`.
A change to any of them changes the library revision and page ETag.

## Account

`GET /mobile/v1/account` answers `{ "account": "<opaque id>" }`. A host with
accounts adds `name`, `email` and `plan` (the plan name as the person reads it,
for example `Pro`). Each part is optional and left out when it is not known; a
self-hosted server sends only the id.

The app reads the profile at the end of a sync round, at most once an hour, and
stores it in `server_account`. A missing name or email keeps the stored one. A
missing plan clears it. A failed read never fails the round.

## Library writes

The paired phone protocol adds these features, in order, after the existing
ones: `book_edit`, `book_delete`, `cover_write`, `collections_write`,
`editions_write`, `topics_write`, `topic_kinds_write`, `reading_list_link`,
`assistant_voice`, `writings`, `isbn_lookup`, `discover` and `add_edition`. The
app does not require them to pair; it reads the stored feature list and refuses
to queue an edit the server does not advertise.

All write bodies are snake_case JSON. An absent or null PATCH/PUT field means
no change; the web clearing rules apply (`rating` 0 clears, an empty string
clears text, `collection_ids: []` empties membership). Every route stays in
the owner scope and uses the same auth and filters as the other `/mobile/v1`
routes.

- `PATCH /books/{id}` edits metadata, work-level `rating`, `favourite` and
  `personal_review` (shared by every edition), per-edition `edition_rating`,
  `edition_review`, `finished_at`, `is_finished` and the full replacement
  `collection_ids`. It returns the full library book; unknown book is 404 and
  invalid input is 400.
- `DELETE /books/{id}` answers 204 and also answers 204 when the book is
  already gone.
- `PUT /books/{id}/cover` sends raw `image/jpeg`, `image/png` or `image/webp`
  bytes and returns the book with its new `cover_version`.
  `DELETE /books/{id}/cover` removes the cover and returns the book.
- `POST /collections` takes `{id?, name, parent_id?}`; a client-made UUID lets
  a retry answer 200 with the existing collection. `PUT /collections/{id}`
  always carries `{name, parent_id}` (null moves to the root).
  `DELETE /collections/{id}` answers 204, also when gone, and never deletes
  books. Moving under a descendant is rejected as on the web.
- `POST /books/{id}/work/link`, `POST /books/{id}/work/unlink` and
  `GET /books/{id}/work/suggestions` link, split and suggest editions.

The app writes optimistically to Room and queues an outbox row in the same
transaction. Repeated edits merge into one pending patch; a pending edit wins
over the library snapshot until the server confirms it. Sending order is
collections created or changed, progress, book edits, covers, then deletes;
progress goes before book edits so `finished_at` applies after status. A
network error keeps the row. A definite rejection (400, 404, 409, 422) drops
the row without blocking the queue, exposes the refusal to the screen and
makes the next snapshot restore the server's version.

## Topic, kind and To read writes

`topics_write` adds the topic edit routes. All return `{ "topic": <topic>,
"merged_into": <id or null> }` except the bulk kind assignment and delete:

- `PUT /topics/{id}` `{name}` renames a topic. A name another topic already has
  (folded) merges into that topic and returns its id in `merged_into`. Rename,
  merge and delete rewrite `[[Name]]` references in note text on the server,
  and the next `/annotations/sync` pull carries the changed notes; a merged or
  deleted topic also reaches other phones as deleted in `/topics/sync`.
- `POST /topics/{id}/merge` `{target_id}` merges one topic into another. A
  topic cannot merge into itself.
- `PUT /topics/{id}/description` `{description}` sets or clears (`""`) the
  reader's words about a topic.
- `PUT /topics/kind` `{topic_ids: [...], kind_id: <id or null>}` assigns or
  clears one kind for the listed topics and answers `{topics: [...]}`.
- `DELETE /topics/{id}` answers 204, also when the topic is already gone, and
  turns its note references into plain words.

`topic_kinds_write` adds `POST /topic-kinds` `{name, color_key}` -> 201 kind
(the server chooses the id), `PUT /topic-kinds/{id}` `{name?, color_key?,
sort_order?, swap_color?}` and `PUT /topic-kinds/order` `{ids}` -> `{topic_kinds:
[...]}`, and `DELETE /topic-kinds/{id}` -> 204 also when gone. `swap_color`
exchanges colours with the kind that currently holds the requested one.

The app applies topic and kind writes optimistically in Room and queues outbox
rows in the same transaction. Rename, merge and delete rewrite local note text
with the server's `TopicReferences` rules, move links and merge descriptions
and missing kinds, but never queue those rewritten notes as note edits: the
server rewrites its own copies and the next annotations pull brings them. An
unsent local note edit keeps its outbox row and is rewritten in place. A rename
to an existing folded name becomes a merge. Sending order is new topics via
`/topics/sync`, renames, merges, descriptions, kind assignments, deletes, then
annotations; kind creates, updates, deletes and reorder run before topic kind
assignments. Every chain is idempotent, including create then rename offline,
rename then merge, merge into a topic that exists only on the phone, delete
after rename and a create whose id `remapped_ids` maps to an existing topic.
The app adopts a remapped topic id in its local row, note links, pending writes
and merge targets. A created kind adopts the server id it returns in topics,
pending assignment rows and the kind order. A definite refusal drops the row,
records the refusal for the screen and lets the next topic pull restore the
server's version.

The `reading_list_link` feature adds two To read routes:

- `PUT /reading-list/{id}/link` `{book_id: <id or null>}` links the entry to a
  library book, or unlinks it when `book_id` is null (which also suppresses
  automatic ISBN/title matching). It returns the updated entry.
- `POST /reading-list/{id}/acquired` `{book_id}` records the entry's reason and
  recommender as a note on the book and removes the entry; it answers 204,
  also when the entry is already gone.

The app unlinks optimistically and marks an entry acquired by removing it
locally at once, through `CaptureDatabase`'s outbox: pending creates and edits
are sent before link and acquired rows, link and acquired routes send before
deletes and order, and a definite refusal is recorded and reverted by the next
list pull. Reading list entries keep the server's `suggested_books`; locally
dismissed suggestions are kept as local records until cleared.

## Documents

`writings` adds the paired-phone Writing Studio routes. Every route answers in
snake_case and stays in the token owner's scope:

- `GET /writings` answers `{ "writings": [{ id, name, type, parent_id,
  updated_at }] }` for folders (`Folder`) and documents (`Document`) without
  their content.
- `GET /writings/{id}` answers the item with `content` (the Studio's body),
  `parent_id` and `updated_at`, or 404 when it was deleted.
- `POST /writings` takes `{ id?, name, type, parent_id? }`. A client-made UUID
  makes a retry answer 200 with the existing writing; a new one answers 201.
  A missing name, blank name, unknown type or missing parent is 400.
- `GET /writings/{id}/notes` answers the notes kept in a document, oldest
  added first, with the note's book, quote, text, anchor, kind and passage
  fields; an unknown writing is 404.
- `POST /writings/{id}/notes` `{ note_id }` keeps a note in a document and
  answers 201 with the kept note; a repeat answers 200 with the same row, an
  unknown writing or note is 404 and a folder is 400.
- `DELETE /writings/{id}/notes/{noteId}` removes one kept note and answers
  204, also when the note is not kept; an unknown writing is 404.

The app keeps a local copy of the tree and kept notes in `NostosDatabase` and
queues creates, attaches and detaches in `CaptureDatabase`'s outbox. The tree
list and every opened document (with its kept notes) read offline. Creates use
the local UUID, so a retry never makes a second document; creates send before
attaches and detaches, and every request is idempotent. A definite refusal
drops the row, records a `LibraryWriteFailure` for the screen and removes an
optimistic kept note; a 404 for a document deleted on the web drops the local
copy. Without `writings` the app hides the Studio tab and refuses to
queue document writes.

## Page capture

`page_capture` adds `POST /books/{bookId}/page-captures` with the camelCase body
`pageText`, `words`, `page`, `spoken`, `clientId`, `idempotencyKey` and `photo`.
The server finds the passage the words are about and saves it as a highlight
with a note. The answer has `outcome` (`saved`, `page_not_found`,
`no_digital_edition`, `text_not_ready` or `passage_unclear`), the saved `note`
and `readFromPhoto`. Only `saved` changes anything on the server.

The app offers this only when the paired server lists `page_capture` and
`GET /assistant/status` says AI is available. It sends `photo`, a base64 JPEG,
only when the reader allowed it and the page could not be placed without it. A
quote with `readFromPhoto` is shown beside the photo once, and a correction goes
through the ordinary annotation outbox.

## Assistant voice

`assistant_voice` adds `POST /assistant/transcribe` as multipart with a `file`
part (and optional `language`), answering the same camelCase body as the web
(`text`, `language`, `durationSeconds`). Failures use the mobile `{ "error":
"..." }` envelope; `503` means transcription is disabled or not configured.
`GET /assistant/status` adds `voiceAvailable`. The app shows the microphone
only when the paired server lists `assistant_voice` and `voiceAvailable` is
true. A recording stops at the web default maximum of 300 seconds; audio lives
only in the app cache and is deleted after transcription, on cancel and at app
start. A `503` shows the server's message and hides the microphone for the
session.

## Read along

`read_along` adds the sentence map between a text edition and an audiobook
edition of the same work:

- `GET /books/{textBookId}/sync/{audioBookId}/status` answers the state of the
  map (`NotStarted`, `Queued`, `Processing`, `Partial`, `Ready`, `Failed`).
- `POST /books/{textBookId}/sync/{audioBookId}/prepare` starts it. The server
  transcribes the audiobook, so the app sends this only when the person taps
  "Sync text".
- `GET /books/{textBookId}/sync/{audioBookId}/map` answers the map with an
  `ETag`; `If-None-Match` answers 304.

The app checks the status every 2.5 seconds while a map is being made and stops
when the reader or the companion bar closes. Matching the page and the audio
uses this map, so both need a synced text. Without the feature the readers do
not offer the paired audiobook.

## Adding books and editions

`POST /books` creates a book from the phone. `add_edition` adds three optional
fields to its body:

- `client_id`: the phone's id for the book. The same id gives the same book
  again, so a request whose answer was lost does not add it twice.
- `file_attached`: true when a file follows. The server then answers with an
  existing book only when that book has the same type and no file yet.
- `edition_of`: the id of a book in the library. The new book joins its work;
  an unknown id answers 404.

`POST /books/{id}/file/uploads/{upload}/complete` checks and stores the whole
file before it answers, which takes a while for a long audiobook. The server
finishes that work when the phone disconnects and gives the same answer to a
repeated request.

## ISBN lookup

`isbn_lookup` adds `GET /books/lookup/{isbn}`. It answers 200 with the web
app's lookup metadata in snake_case (`title`, `author`, `publisher`,
`published_date`, `page_count`, ...), 400 for an invalid ISBN, 404 when no
metadata is found and 503 when the metadata services are unavailable.

The app calls this route when the server advertises the feature and the phone
is online. Without the feature or offline it keeps its Open Library lookup.

## Discover

`discover` adds the paired-phone Discover page: books the reader's own books,
notes and authors lead to, each with the reason it is there. The app does not
require it to pair; its entry points appear only when the stored capabilities
list `discover`.

- `GET /mobile/v1/discover?seed={int}` answers `snake_case` JSON:
  `preferences` (the app uses `excluded_collection_ids` and
  `dismissed_count`), `spotlight`, `sections` (`{ id, title, picks }`),
  `collections` (`{ id, name, book_count }`) and `progress` (`books_read`,
  `books_total`, `details_pending`). `seed` is the page number: 0 is the first
  page, and each next one shows other books. A section id is `cited`, `notes`,
  `authors`, `topic:{name}` or `collection:{id}`; the app writes the heading in
  its own language and falls back to `title` for an id it does not know. Picks
  carry `key`, `title`, `author`, `isbn`, `published_date`, `length_label`,
  `why`, `description`, `quote`, `quote_from`, `recommended_by`, `cover_url`,
  `reading_list_entry_id` and `owned_book_id`.
- While `books_read` is below `books_total` the server is still reading the
  library for what it cites. While `details_pending` is true it is still
  fetching descriptions. The app asks again every 700 ms, at most 60 times.
- `GET /mobile/v1/discover/book?title={title}&author={author}` answers one
  book: `book` (the pick), `description`, `description_source`,
  `description_url`, `catalog_url`, and where the reader met it: `notes`,
  `passages` (`is_reference` marks a line of a bibliography) and `same_author`.
  The page opens with the description; the passages wait closed at its end.
- `GET /mobile/v1/discover/copies?title={title}&author={author}` lists free
  copies of exactly that book. An empty list means none was found.
- `POST /mobile/v1/discover/copies/import` `{ "provider_id": "...",
  "external_id": "..." }` answers `202 Accepted` and the server fetches the
  copy; the book reaches the phone with a later sync. 404 `provider_unknown`,
  503 `import_unavailable`.
- `PUT /mobile/v1/discover/preferences` takes a nullable update; the app sends
  `excluded_collection_ids`. It returns the full preferences.
- `POST /mobile/v1/discover/dismiss` and `POST /mobile/v1/discover/restore`
  `{ "key": "..." }` answer `204 No Content`.
- `POST /mobile/v1/discover/reset` with an empty body restores defaults and
  clears dismissed picks, returning the preferences.
- Cover URLs are already rewritten to same-origin `/mobile/v1/...` paths. The
  app loads covers only from those, with the normal mobile Bearer token,
  through the shared authenticated OkHttp client, preserving the path's
  existing encoding and rejecting third-party absolute URLs.

A server from before this version answers without `sections` and `progress`.
The app then shows its `table` picks as one section. `mood` is not sent any
more, and the fields that belong to it are ignored.

The last page, opened books, preferences and the outbound `PREFERENCES`,
`DISMISS`, `RESTORE` and `RESET` rows live in `CaptureDatabase`
(`nostos-capture.db`, since schema version 6).
The screens read only the local database, so the last page and every opened
book are there offline. Dismissing a pick removes it from the cached page and
queues its key; preference changes merge into one pending patch; reset clears
pending preferences and dismissals and queues a reset. Sync drains `RESET`
first, removing only confirmed generations; a 404 or 405 for an older server
drops that row quietly while other errors keep it for retry. Refresh stores
the page and server preferences in one transaction, but pending local
preferences win until they are confirmed. The app also refreshes
`server_account.features` and `serverVersion` on each sync round so already
paired devices pick up `discover` without pairing again.

## Rules

1. Within `v1`, changes only add. A field is never removed or given a new meaning.
2. The app ignores fields it does not know.
3. `GET /mobile/v1/capabilities` returns the server version and the supported features. It needs no token.
4. The library is a paged snapshot with a revision; the other lists use cursors and tombstones.
5. The server gives a phone its own device kind, and a phone token works only on the mobile routes.
6. Cloud and self-hosted pass the same contract tests.
7. Library pages and collections carry a strong `ETag` over their content only and
   `X-Nostos-Revision` on 200 and 304. A matching `If-None-Match` answers 304 with no
   body, so a progress save costs only the changed page.

## Pairing on one phone

1. The person chooses Nostos Cloud or types a server address.
2. The app asks for a pairing code and opens the server's `/pair` page in a
   browser tab, with the code filled in.
3. The person signs in if needed, sees the phone's name and taps **Approve**.
4. The page returns to the app, which collects its token.

The app never sees a password. The same flow works for Cloud sign-in and for a
self-hosted server without accounts. The return link carries no secret. The app
gets the token by asking for it with its pairing id, as Ruelle does.

Approval always needs a tap. A link that arrives with a code must never approve
a device by itself.
