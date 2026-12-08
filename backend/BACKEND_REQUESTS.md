# Backend requests

What the frontend needs that isn't in `docs/openapi.json` yet, most needed first. Where a page already uses an
endpoint before it exists, it's mocked in the frontend and the flag to switch it off is noted. All endpoints below need
`Authorization: Bearer <token>` unless marked public, and errors use the usual `AuxServerError` body.

The Dashboard and the header get their data from the live event stream (`GET /api/users/me/events`), so changes to
that data are asked for on the event, not on the REST endpoint it mirrors.

Last checked against `main` on 2026-12-07 (`docs/openapi.json` last changed 2026-11-29).

Sections are referred to by title, not number, from the frontend's code and `ROADMAP.md`, so they stay findable when
finished ones are removed. These were built on the frontend (Mo, 2026-11-13) against mocked data and are listed most
visible first; the frontend switches each one on by turning off the flag named in it.

______________________________________________________

## Chart time frames, and uploaders' own plays

**Frontend:** `ChartsPage.vue`, `src/utils/charts.js` (`CHART_PERIODS_LIVE`). Added 2026-12-07.

The Charts page has a "Time Frame" dropdown, up to a year. Only "Last 7 Days" works today; the other four are greyed out
until this exists, and the frontend turns them on by setting `CHART_PERIODS_LIVE` to true.

### `period` on GET /api/core/top

Optional `period`: `7d` (the default, as today), `30d`, `90d`, `180d` or `365d`. `playCount` on each `TopMusicPiece`
is its plays in that period. `400 INVALID_FIELD` for any other value. Keep the 5 minute cache, per period.

### Count the uploader's own plays

`GET /api/core/top` leaves out an uploader's plays of their own pieces. Please count them: the team wants an artist's
own listening to show in the chart. This applies to `GET /api/tags/overview` and `GET /api/tags/{tag}/music-pieces` too
if they leave them out the same way, so every chart agrees. The "Uploaders' own plays don't count" line is already off
the Charts page.

### `GET /api/core/top-artists?period=`

Public, same `period` values. `[ { "artistSummary": ArtistSummary, "playCount": 1280 } ]`, up to 10, most played first.
Today the Charts page adds the top 10 songs up by artist, which only covers artists with a song in the song chart and
gets less true the longer the period. The frontend switches to this when it exists.

______________________________________________________

## Every artist, paged

**Frontend:** `ExplorePage.vue` (Artists tab), `src/utils/artist.js` (`ARTIST_DIRECTORY_MOCKED`). Roadmap task 31.

### GET /api/artists/all?cursor=

Public. `{ "artists": [ArtistSummary], "nextCursor": "…" }`, 50 per page, sorted by name (case-insensitive). The
Artists tab on Explore shows it when nothing is typed. `GET /api/artists?q=` stays as the search: it requires `q` and stops at 20.

______________________________________________________

## Album track order (`discNumber`, `trackNumber`)

**Frontend:** `ArtistPage.vue`, `src/utils/albumOrder.js` (`ALBUM_ORDER_FROM_CATALOG`). Roadmap task 39.

Today `GET /api/albums/{albumId}/music-pieces` is most played first, so in practice an album plays in upload order. It
should play in the album's real tracklist order, with "Disc 1" / "Disc 2" dividers when the album has more than one
disc. Until this exists the frontend looks every album up in Apple's public catalog from each viewer's browser and
sorts the songs itself; it switches that off on its own as soon as pieces carry `trackNumber`.

### `discNumber` and `trackNumber` on MusicPieceOverview

Both integers, 1-based, null when unknown (and always null on a single). Add them wherever `MusicPieceOverview` is
returned. `GET /api/albums/{albumId}/music-pieces` sorts by `discNumber`, then `trackNumber`, nulls last, then the
order it uses today. The frontend shows a divider per disc when the album's songs are on more than one.

### How the numbers get filled

1. **From the MP3's tags at upload.** `UploadService` already reads the ID3v2 header before it strips the tags. Read
   `TRCK` (`"3"` or `"3/12"`) and `TPOS` (`"1"` or `"1/2"`) there and keep the first number of each. Only when the
   piece goes on an album; a missing `TPOS` with a `TRCK` means disc 1.
2. **From Apple's catalog when the tags don't have them** (YouTube imports never do, and many MP3s don't). Apple's
   iTunes Search API is public, needs no key, and is what the frontend uses now:
   - `GET https://itunes.apple.com/search?term=<artist>&entity=musicArtist&limit=5` finds the artist's `artistId`.
   - `GET https://itunes.apple.com/lookup?id=<artistId>&entity=album&limit=200` lists the artist's albums
     (`collectionId`, `collectionName`, `trackCount`, `collectionExplicitness`). Searching for the album by name
     directly misses some ("Blonde", "Currents" come back as singles and remixes only), so use it only as a fallback.
   - `GET https://itunes.apple.com/lookup?id=<collectionId>&entity=song` lists its songs with `discNumber`,
     `trackNumber` and `trackName`.
   - Apple allows about 20 calls a minute per IP, so do it once per album (three calls) when a song is added to it (or in the
     background), store the numbers, and don't look the album up again. The matching rules for titles and editions
     are in `src/utils/albumOrder.js` and can be ported as they are.
   - Apple's editions don't always match Spotify's: Apple's "good kid, m.A.A.d city (Deluxe Version)" is one disc of
     13 songs, while Spotify's deluxe has a second disc. The editor's order (next section) fixes those.
3. **Optional `trackNumber` and `discNumber` fields** on `POST /api/music-pieces/create` and `PUT
   /api/music-pieces/{id}` (multipart, like the other fields) override 1 and 2. Track 1-99, disc 1-20,
   `400 INVALID_FIELD` otherwise. Moving a piece to another album or making it a single clears both unless new ones
   are sent with the move.

### PUT /api/albums/{albumId}/track-order

For the album's editors (`canEdit`), including songs other people uploaded to the album: the frontend will let them
drag the songs into order in the album's Edit dialog.

```json
{ "tracks": [ { "musicPieceId": "m_92kd0Z", "discNumber": 1, "trackNumber": 1 } ] }
```

Returns the album's `{ "musicPieces": [MusicPieceOverview] }` in the new order. Pieces left out keep their numbers.
`403 NOT_ALBUM_EDITOR`, `404 ALBUM_NOT_FOUND`, `400 INVALID_FIELD` for a piece that isn't on the album, the same
disc and track twice, or numbers out of range.

______________________________________________________

## Song titles and album names aren't masked

**Frontend:** nothing to change.

Song titles and album names should be stored exactly as typed, because real titles contain words the filter masks, and the
lyrics service looks a song up by its title as written, so a masked title (`####`) never finds its lyrics. Remove
`ProfanityFilter.mask(...)` from these four, keeping the trim and blank handling around it:

- `MusicPieceCreationDetails` (`name`)
- `MusicPieceDetailsUpdate` (`name`)
- `AlbumCreationDetails` (`albumName`)
- `AlbumDetailsUpdate` (`albumName`)

Also drop "Profanity is masked" from their `@Schema` descriptions (and from `docs/openapi.json`), and "masks profanity"
from the comment on `YoutubeImportService.cleanTitle`. Everything else stays filtered: usernames, playlist names, artist
names and tags. Names already saved stay masked: the next section fixes the 22 song titles.

______________________________________________________

## Fix the 22 song titles the filter already masked

**Frontend:** nothing to change. Run this after "Song titles and album names aren't masked" above is deployed, so nothing
masks them again.

22 public songs were saved with their curse word replaced by `#`s, which also stops lyrics from loading (the lyrics
service looks the title up as written). This puts the title back with one letter of the word starred (`B*tch`, not
`Bitch`), the way we agreed for the site. The three `Skit #1`, `#2` and `#4` songs have a real `#` and are left alone.

Run it on the server's database, after a backup (`sqlite3 aux.db ".backup aux-before-rename.db"`). Each `UPDATE` matches
by `public_id` (the `m_…` id in the app) and only when the name still reads as the masked one, so a title someone has
already fixed is skipped. Paste it into the `sqlite3` shell up to the `SELECT` and read the count before the `COMMIT;`: it should be `22`; if it
isn't, type `ROLLBACK;` instead and check which `UPDATE` matched nothing. Songs that were private when the list was made aren't in it: `SELECT public_id, name FROM
music_pieces WHERE name LIKE '%#%';` afterwards should list only the three skits. The top songs are cached, so a title
can show the old name for a few minutes.

Two things to know: `Forgiveless (feat. Ol' Dirty B*stard)` is on the server twice (`m_6FOqE0` and `m_rlnAYt`), so one of
them could be deleted. `Nude`, `XXX.` and `PERRO NEGRO` are on the filter's list but aren't curse words as titles; they
are starred here as asked, and could be restored to `Nude`, `XXX.` and `PERRO NEGRO` instead.

```sql
BEGIN;
UPDATE music_pieces SET name = 'F*K SUMN' WHERE public_id = 'm_hVflgU' AND name = '### SUMN';
UPDATE music_pieces SET name = 'F*K U X2' WHERE public_id = 'm_OHjs5C' AND name = '### U X2';
UPDATE music_pieces SET name = 'N*de' WHERE public_id = 'm_0vvNgJ' AND name = '####';
UPDATE music_pieces SET name = 'R*pe Me' WHERE public_id = 'm_mVz8IU' AND name = '#### Me';
UPDATE music_pieces SET name = 'P*ss On Your Grave (feat. Kanye West)' WHERE public_id = 'm_dz9yXy' AND name = '#### On Your Grave (feat. Kanye West)';
UPDATE music_pieces SET name = 'P*ssy & Millions' WHERE public_id = 'm_eNlv0I' AND name = '##### & Millions';
UPDATE music_pieces SET name = 'F*CKING YOUNG / PERFECT (feat. Charlie Wilson, Chaz Bundick, Sydney Bennett & Kali Uchis)' WHERE public_id = 'm_sr24pF' AND name = '####### YOUNG / PERFECT (feat. Charlie Wilson, Chaz Bundick, Sydney Bennett & Kali Uchis)';
UPDATE music_pieces SET name = 'B*tch, Don’t Kill My Vibe' WHERE public_id = 'm_NK4KB5' AND name = '#####, Don’t Kill My Vibe';
UPDATE music_pieces SET name = 'B*tch, Don’t Kill My Vibe (Remix)' WHERE public_id = 'm_bChg7D' AND name = '#####, Don’t Kill My Vibe (Remix)';
UPDATE music_pieces SET name = 'X*X.' WHERE public_id = 'm_tG62I2' AND name = '###.';
UPDATE music_pieces SET name = 'Dubai Sh*t' WHERE public_id = 'm_irxDw5' AND name = 'Dubai ####';
UPDATE music_pieces SET name = 'Forgiveless (feat. Ol'' Dirty B*stard)' WHERE public_id = 'm_6FOqE0' AND name = 'Forgiveless (feat. Ol'' Dirty #######)';
UPDATE music_pieces SET name = 'Forgiveless (feat. Ol'' Dirty B*stard)' WHERE public_id = 'm_rlnAYt' AND name = 'Forgiveless (feat. Ol'' Dirty #######)';
UPDATE music_pieces SET name = 'GOODBYE B*TCH!' WHERE public_id = 'm_EyJ0Nn' AND name = 'GOODBYE #####!';
UPDATE music_pieces SET name = 'HYFR (Hell Ya F*cking Right)' WHERE public_id = 'm_9SizP1' AND name = 'HYFR (Hell Ya ####### Right)';
UPDATE music_pieces SET name = 'I Guess It’s F*ck Me' WHERE public_id = 'm_TEV8X4' AND name = 'I Guess It’s #### Me';
UPDATE music_pieces SET name = 'Ignant Sh*t' WHERE public_id = 'm_7nC7Gq' AND name = 'Ignant ####';
UPDATE music_pieces SET name = 'Janice ST*U' WHERE public_id = 'm_wYGsid' AND name = 'Janice ####';
UPDATE music_pieces SET name = 'Jumbotron Sh*t Poppin' WHERE public_id = 'm_kOYkYA' AND name = 'Jumbotron #### Poppin';
UPDATE music_pieces SET name = 'PERRO N*GRO' WHERE public_id = 'm_2RRw1u' AND name = 'PERRO #####';
UPDATE music_pieces SET name = 'That''s My B*tch' WHERE public_id = 'm_D6b3gB' AND name = 'That''s My #####';
UPDATE music_pieces SET name = 'Vigilante Sh*t' WHERE public_id = 'm_doCn5Z' AND name = 'Vigilante ####';
-- Expect 22 here. Fewer means a title was already edited (its UPDATE matched nothing): ROLLBACK; and look.
SELECT count(*) FROM music_pieces WHERE public_id IN ('m_hVflgU', 'm_OHjs5C', 'm_0vvNgJ', 'm_mVz8IU', 'm_dz9yXy', 'm_eNlv0I', 'm_sr24pF', 'm_NK4KB5', 'm_bChg7D', 'm_tG62I2', 'm_irxDw5', 'm_6FOqE0', 'm_rlnAYt', 'm_EyJ0Nn', 'm_9SizP1', 'm_TEV8X4', 'm_7nC7Gq', 'm_wYGsid', 'm_kOYkYA', 'm_2RRw1u', 'm_D6b3gB', 'm_doCn5Z') AND name LIKE '%*%';
COMMIT;
```

______________________________________________________

## Listening along

**Frontend:** `src/views/FriendsPage.vue`, `src/stores/listenAlong.js`, `src/utils/friends.js`. Roadmap task 34.

On the Friends page, "Listen Along" on a friend who's listening plays their song from where they are, then follows them:
a new song, a skip, a pause. It stops when the caller presses Stop or plays anything themselves. Until the parts below
exist, the frontend starts it from `nowPlaying` on `GET /api/users/me/friends` and checks that list every 3 seconds
while it's on, which costs 20 of the 120 requests a minute and lags up to 3 seconds behind every change. The Friends
page itself asks for the list every 5 seconds while it's open (12 more a minute), so a friend starting a song shows up
without a reload: someone with the page open and Listening Along together use 32 of the 120. Most needed first:

### A `friends` event, so the Friends page stops asking

Same idea as the `listen-along` event below, for the list: send a `friends` event on `GET /api/users/me/events` carrying
the changed `Friend` (`{ userId, username, pfpUrl, isOnline, nowPlaying, lastPlayed }`) whenever a friend starts, pauses
or finishes a song, or goes online or offline. The frontend then drops its 5 second polling on the Friends page.

### `serverTime` on GET /api/users/me/friends, and milliseconds on `at`

The position is now minus `nowPlaying.at`, but "now" has to be the server's clock: a phone's clock can be seconds off.
The browser can't read the `Date` header on a cross-origin response (the app on phones calls the API cross-origin, and
`Date` isn't in `Access-Control-Expose-Headers`), so send the time in the body:

```json
{ "totalResults": 6, "serverTime": "2026-11-29T18:04:31.412Z", "friends": [ … ] }
```

Also send `at` (on `nowPlaying` and `lastPlayed`) with milliseconds, like `"2026-11-13T14:05:12.250Z"`; seconds alone
put the two players up to a second apart.

### PUT /api/users/me/listen-along

Starts listening along with a friend, replacing any earlier one.

```json
{ "username": "getty" }
```

Returns `{ "username": "getty", "serverTime": "…", "nowPlaying": FriendListen | null }`, the same `nowPlaying` as on
the friends list. Errors:

- `404 FRIEND_NOT_FOUND`: not a friend (they don't follow each other), or no such user.
- `403 LISTEN_ALONG_OFF`: the friend turned listening along off (see "Listening privacy" below).

It ends on `DELETE /api/users/me/listen-along` (`204`), when the caller reports a different piece with
`PUT /api/users/me/now-playing` (they played something themselves), when the friend turns listening along off or they
stop being friends, or when the caller goes offline (no open events stream). Reports the caller makes while it's on are
of the same piece the friend is playing, so they shouldn't end it.

### `listen-along` event on GET /api/users/me/events

The main one: sent on connect, then whenever the followed friend's `nowPlaying` changes (new piece, pause, resume,
seek), so the player follows right away instead of every 5 seconds.

```json
{ "username": "getty", "serverTime": "2026-11-29T18:04:31.412Z", "nowPlaying": FriendListen | null, "endedReason": null }
```

- `nowPlaying` null means the friend paused, went offline or is playing a private piece; the caller's player pauses
  and waits.
- When it ends, one last event with `"username": null` and `endedReason`: `"STOPPED"` (the caller stopped or played
  something else), `"FRIEND_TURNED_OFF"`, `"NOT_FRIENDS"` or `"OFFLINE"`. `endedReason` is null otherwise. On connect
  with nothing going on, `{ "username": null, "endedReason": null }`.

### `listeners` event: who's listening along with you

Sent on connect and whenever it changes, so the player can show "Muaz is Listening Along":

```json
{ "listeners": [PlaylistOwner] }
```

Empty when nobody is. `PlaylistOwner` is the existing `{ userId, username, pfpUrl }`.

The Friends page and profiles use it now (`stores/events.js`, `listeners`): a friend who's listening along with you shows
"Listening Along with You" instead of a Listen Along button, since two people listening along with each other would each
wait on the other forever. Until the event exists nothing shows, so the rule has to be the backend's too:
`PUT /api/users/me/listen-along` should answer `409 LISTENING_ALONG_WITH_YOU` when that friend is already listening along
with the caller. And a new `listeners` event shouldn't be able to arrive for someone the caller is following: whoever
started second is the one refused.

### When a friend was last active

`lastPlayed.at` is when a *counted* play was recorded, and a play only counts after `minListenSeconds`. A friend who
listens to part of a song and stops shows as away for weeks (seen while testing: "2 weeks" a minute after stopping).
Please add `lastActiveAt` to `Friend`: when `nowPlaying` last ended or their player last reported anything, whichever is
later. The frontend uses it for "5 minutes" on the right of each row. Until then it remembers the moment it saw a friend
stop, which only works if the Friends page was open at the time.

### Listening privacy: who can see what you play, and who can listen along

Two choices per user, each one of `EVERYONE`, `FOLLOWERS` (people who follow
them), `FOLLOWING` (people they follow, even if those don't follow back), `FRIENDS` (both ways) or `NO_ONE`. Defaults
`FRIENDS` for both, which is how it works today.

- `listeningVisibility`: who can see their `nowPlaying` and `lastPlayed`: on `GET /api/users/me/friends`, in the
  `listen-along` event, and on their profile (below). Someone who can't see them gets `null` for both.
- `listenAlongAudience`: who can listen along with them. Listening along shows what they play as they play it, so
  nobody outside `listeningVisibility` can, whatever this says (the backend should apply the narrower of the two).
- `PUT /api/users/me/listening-privacy` with either or both fields, returning `{ listeningVisibility,
  listenAlongAudience }`. `400 INVALID_FIELD` on an unknown value. Turning `listenAlongAudience` down ends the
  listening along of anyone it no longer includes.
- Both fields on `GET /api/users/settings`, next to `followsVisibility`.
- `canListenAlong` (boolean) on each `Friend` in `GET /api/users/me/friends`: false when they don't allow the caller. The
  frontend only shows the button when it's true, and treats a missing field as true.

**Frontend today:** Settings has both choices (`src/utils/listeningPrivacy.js`), saved only on the browser until these
exist. Swap its two functions for the endpoint.

### Listen along from a profile

Anyone a user lets see and listen along can do it from the user's profile page, followed or not. On
`GET /api/users/profile/{username}` add:

- `userId`, so the frontend can track who it's listening along with.
- `nowPlaying`: `{ musicPiece, at }` as on `Friend`, or `null`, and only when `listeningVisibility` includes the caller.
- `canListenAlong` (boolean): true when `listenAlongAudience` also includes the caller.
- `serverTime`, as on the friends response, so the caller's player can line up.

The frontend shows "Listening to …" with a Listen Along button on the profile, and checks the same endpoint every 3
seconds while listening along with someone who isn't a friend (friends are still checked through
`GET /api/users/me/friends`). A lighter `GET /api/users/{username}/now-playing` returning just `{ nowPlaying,
canListenAlong, serverTime }` would suit that better: say if you add it and the frontend will use it.

### `isFollowing` and `followsMe` on user search results

The Friends page searches people with `GET /api/core/search?category=USERS` and follows them from the results. The
results don't say whether the caller already follows each person, so every row starts as "Follow" (following twice does
nothing). Please add `isFollowing` and `followsMe` to `UserSearchResult`, as on `FollowUser`.

______________________________________________________

## Open questions

- Should a password change end the user's other sessions? Tokens are stateless JWTs, so they stay valid until they
  expire.
- Should editors be able to reorder songs? If so, something like `PUT /api/playlists/{playlistId}/order` with
  `{ "musicPieceIds": [...] }` in the new order. Removing a song leaves a gap in `playlist_position` (cursors are
  positions, so renumbering would make a client holding one skip a song); a reorder would need its own answer for
  cursors handed out before it.
- **Autoplay** (frontend roadmap task 16, not decided). If the team wants Apple Music-style autoplay when a queue ends
  with repeat `OFF`, the frontend could build it on `GET /api/music-pieces/{musicPieceId}/discover` (seeded with the
  last song played), with no new endpoint. A dedicated `GET /api/users/me/autoplay?after={musicPieceId}` that leaves
  out recently played songs would give better results. Which does the backend prefer, if any?
