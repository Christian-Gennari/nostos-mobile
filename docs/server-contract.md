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
