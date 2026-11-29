# Stories (MiaLuna kind 1418)

Postilla reads and writes stories in the format defined by MiaLuna
(`docs/stories.md` and `docs/nostr-compatibility.md` in the MiaLuna repository).
A story published by one app shows up, with its texts and its shared-post card,
in the other. This page describes the format as Postilla implements it, where
the code lives, and the few places where Postilla is deliberately stricter.

## Event

```json
{
  "kind": 1418,
  "content": "caption, may be empty",
  "tags": [
    ["imeta", "url https://…", "m image/jpeg", "x <sha256>", "dim 1080x1920"],
    ["published_at", "<created_at>"],
    ["L", "mialuna.story"],
    ["l", "story", "mialuna.story"],
    ["expiration", "<created_at + 86400>"],
    ["t", "<hashtag>"],
    ["client", "Postilla", "…"]
  ]
}
```

- One story is one event with one photo or one video; `m` says which.
- `expiration` (NIP-40) and the `L`/`l` labels (NIP-32) are always written.
- Optional tags: `title`, `duration`, `content-warning` (NIP-36),
  `story-text` (up to 8 texts laid over the picture), `story-keep`, and
  `q` + `story-card` for a story that shows a post.
- The `client` tag follows the existing "client tag" setting.

### `story-text`

`["story-text", "{\"t\":…,\"x\":…,\"y\":…,\"s\":…,\"r\":…,\"c\":\"rrggbb\",\"f\":…,\"b\":…}"]`

| Key | Meaning | Reader rule |
|-----|---------|-------------|
| `t` | text, at most 200 characters | control characters removed; a tag without text is ignored |
| `x`, `y` | centre of the text, as a fraction of the **picture** | clamped to 0–1 |
| `s` | size: 1 = 6.2 % of the picture's width | clamped to 0.4–5 |
| `r` | rotation in radians | clamped to ±2π |
| `c` | colour `rrggbb` | invalid → white |
| `f` | `classic`, `bold`, `serif`, `mono`, `italic` | unknown → `classic` |
| `b` | `none`, `solid`, `veil` | unknown → `none` |

The texts are not baked into the picture, so their `#hashtags` stay text; they
are also published as `t` tags. Texts wrap at 86 % of the picture's width and
ignore the user's font-size setting, so they wrap identically for everybody.
The geometry and look are ported from MiaLuna's `story_text_view.dart` into
`StoryCanvas.kt`, and the composer draws with the same code as the viewer.

### A story that shows a post

"Share as story" on any note renders a 1080×1920 card (ebony page, ivory card,
orange margin rule) with the author and the text of the note, and adds:

```json
["q", "<event id>", "<relay the note was seen on>", "<author>"],
["story-card", "0.1000,0.2708,0.8000,0.4583"]
```

`story-card` is `left,top,width,height` as fractions of the picture. A tap
there, or on "Open the shared post", opens the note. A story never uses `p`
tags for this: on a close-friends story they are its audience.

### `story-keep`

`["story-keep", "true"]` means the author does not want this story deleted when
it expires: no device of theirs sends a deletion request or deletes its files.
Readers ignore it; the story still ends after 24 hours.

## Reading

```json
{"kinds": [1418, 20, 22], "#L": ["mialuna.story"], "authors": ["<me>", "<follows…>"], "since": <now - 86400>}
```

- Sent through the outbox router to the authors' NIP-65 write relays, plus the
  indexer relays, as one subscription. Without an account nothing is requested:
  strangers' stories are never fetched globally.
- Kinds 20 and 22 are the MiaLuna ≤ 0.25 format, read only when labeled.
- A story is shown for 24 hours from `created_at`. An earlier `expiration`
  ends it earlier; a later, missing or malformed one does not extend it. A
  story dated more than ten minutes in the future is not shown.
- A public event claiming `["audience", "close-friends"]` is dropped, so a
  relay cannot make a public event look private.
- A story is only shown as a story: never in the home, relay or trending
  feeds, nor in profile grids. A profile shows a ring around the picture when
  its owner has a story up, whether you follow them or not (a one-shot REQ,
  closed after EOSE).
- Blocked and muted authors and deleted events are filtered as everywhere else.

### Media URLs

A story is rejected unless its media URL is HTTPS (or HTTP to a `.onion`
host), not a web page (YouTube, Instagram, X, …) and not a local or private
address: `localhost`, `*.local`/`*.lan`/`*.internal`/`*.home.arpa`, loopback,
RFC 1918, link-local, CGNAT, multicast, IPv6 ULA/link-local/mapped, and
numeric hosts in non-dotted spellings (`2130706433`, `0x7f.1`). MiaLuna also
accepts plain HTTP; Postilla does not, in line with its HTTPS-only network
policy. Images go through the app's Coil loader and video through
`HttpClientFactory.createExoPlayer`, so Tor routing and the "load media
automatically" setting apply. A `content-warning` hides the story until it
is revealed.

## Deleting

NIP-40 only works on relays that honour it. Every story of the account,
whether published by Postilla, MiaLuna or another device, is recorded (per
account, in SharedPreferences, up to 200 entries kept 30 days after deletion).
Once a story has expired and is not to be kept:

1. One NIP-09 request is sent per batch of up to 50 stories: one `e` tag per
   story and one `k` tag per kind (`1418`, or `20`/`22` for old ones). It goes
   to every connected relay, since a story may have reached a read relay
   through another client, and counts only once a relay answers `OK`.
2. Only then are the files deleted from their Blossom servers
   (BUD-02 `DELETE /<sha256>`, signed with a `t=delete` auth event). Before
   that, Postilla reads the account's other posts, live stories and profile
   from its relays (kinds 0, 1, 20, 21, 22, 1063, 1418, 30023, 30402, 34235,
   34236). Every hash they mention is left alone: Blossom keeps one file per
   hash, so the same photo posted twice is one file. Kept stories protect
   their files too. If no relay answers, no file is deleted and the attempt
   is retried.
3. Failures are retried with a backoff from 15 minutes to 6 hours, up to 8
   times; the manager then shows which hosts still hold a file.

Whether stories are deleted is decided per story: `story-keep` from the author
wins, then the choice made on this phone, then the default setting
("Delete my expired stories", on by default).

**Nobody is bothered for it.** With a key stored on the phone the clean-up
runs by itself every 10 minutes. With a remote signer (Amber, NIP-46) nothing
is signed in the background, which would raise an approval prompt from a
timer: the user presses "Delete the expired stories now" in the stories
manager. A story can also be deleted at once from the viewer or the manager.

Deletion is a request; see [PRIVACY.md](PRIVACY.md).

## Publishing

- Photos up to 25 MB, videos up to 80 MB. Photos are re-encoded by
  `MediaCompressor` (EXIF orientation applied, metadata stripped, long side
  ≤ 1920 px); `dim` is measured on the uploaded file. Video `dim` accounts for
  the rotation flag of portrait recordings.
- The file is uploaded to the user's Blossom server, then the event is signed
  and sent to the write relays. The composer reports an error if no relay
  confirms it, instead of pretending it was published.
- Text fields go through `NsecPasteGuard`.

## Interface

- **Rail** above the home feed: "Your story" first (tap to view, `+` to add),
  then follows with unseen stories, newest first, then the ones already seen.
  Unseen stories have a solid orange ring, seen ones a muted ring. A last
  bubble opens the manager and counts the stories waiting for clean-up.
  Hidden with "Hide the stories bar" in Interface settings, and in the
  trending feed.
- **Viewer**: segmented progress, tap right/left for next/previous, hold to
  pause, photos for 6 seconds and videos for their length. Texts and the
  shared-post card are placed on the picture's own rectangle. Quick reactions
  (🔥 🧡 ⚡ 😂, NIP-25 on the story), zap, and a reply that opens a private
  message to the author prefilled with `nostr:nevent…` of the story. On your
  own story: keep and delete.
- **Composer**: photo or video picker, draggable texts with font, background,
  colour and size, caption, "Keep after 24 hours" and "Sensitive content".
- **Manager**: every story of the account with its state (live, waiting,
  kept, deleted, not fully deleted), keep toggle, delete now, batch clean-up.
- Visual identity: ebony, ivory and the Postilla orange only. No gradients.

Strings are in `values/strings.xml` (English) and `values-it/strings.xml`.
Other languages fall back to English.

## Not implemented

- Close-friends stories (NIP-59 gift-wrapped rumors) and story views
  (kind 1417): Postilla neither publishes nor reads them. A public event
  pretending to be a close-friends story is dropped.
- Rotation gesture for texts in the composer (rotated texts from MiaLuna are
  shown rotated).

## Code map

| File | Role |
|------|------|
| `nostr/Stories.kt` | Wire format: parsing, validation, tag building, deletion tags, hashtag and hash helpers |
| `nostr/Filter.kt` | `#L` filter support (`bigLTags`) |
| `nostr/Blossom.kt`, `repo/BlossomRepository.kt` | BUD-02 delete auth and `DELETE /<sha256>` |
| `repo/StoryRepository.kt` | In-memory stories, seen state, publishing, clean-up ledger, NIP-09 + BUD-02 |
| `repo/EventRepository.kt`, `viewmodel/EventRouter.kt` | Route story events to the repository, keep them out of feeds |
| `viewmodel/FeedSubscriptionManager.kt` | Rail and profile-ring subscriptions |
| `viewmodel/StartupCoordinator.kt` | Account switch, periodic purge and background clean-up |
| `viewmodel/UserProfileViewModel.kt` | Keeps old labeled kind 20/22 stories out of profile grids |
| `ui/component/StoryCanvas.kt` | Picture frame and story-text rendering shared by viewer and composer |
| `ui/component/StoryRail.kt` | Rail, ring avatar, manager sheet |
| `ui/component/StoryViewerDialog.kt` | Full-screen viewer |
| `ui/component/StoryComposerDialog.kt` | Composer and shared-post card |
| `test/.../StoriesTest.kt` | Format, validation, expiry, overlay, host, hashtag and hash tests |
