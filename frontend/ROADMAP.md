# Frontend roadmap

Work top to bottom. Only unfinished work is listed: delete each item as you finish it, and delete a task once none of
its items are left. Git history keeps what's done. Exact request and response shapes are in the OpenAPI docs
(`../backend/docs/index.html`); check them before wiring up an endpoint. If something the frontend needs isn't there,
add it to `../backend/BACKEND_REQUESTS.md`.

Last updated 2026-12-07.

______________________________________________________

## P1: Do next

### 31. Browse every artist

**Files:** `src/views/ExplorePage.vue`, `src/components/ArtistGrid.vue`, `src/utils/artist.js`
**API:** `GET /api/artists?q=` (the search); listing every artist needs "Every artist, paged"

- [ ] List every artist on Explore's Artists tab when nothing is typed: show a paged `ArtistGrid` there and turn off
      `ARTIST_DIRECTORY_MOCKED` in `src/utils/artist.js` once `GET /api/artists/all` is in the docs.

### 34. Friends page: Listen Along

The Friends page is built (`src/views/FriendsPage.vue`). Listen Along works by checking the friends list every 3
seconds (`src/stores/listenAlong.js`); the backend parts below make it instant and let people turn it off.

**Files:** `src/stores/listenAlong.js`, `src/views/FriendsPage.vue`, `src/utils/friends.js`, `src/views/Settings.vue`,
`src/components/BottomPlayer.vue`
**API:** "Listening along" in `../backend/BACKEND_REQUESTS.md`

- [ ] Check it with two real accounts: a friend's song shows as Listening Now and clears when they pause, and Listen
      Along follows them to a new song.
- [ ] Once the backend sends a `friends` event, drop the Friends page's 5 second polling (`REFRESH_MS` in
      `src/utils/friends.js`).
- [ ] Once the backend has them: `PUT`/`DELETE /api/users/me/listen-along` and the `listen-along` event instead of
      checking, hide the button when `canListenAlong` is false, and show the `listeners` event in the player. (The
      Friends page and profiles already read `listeners`; `serverTime` is used as soon as it's sent.)
- [ ] Once the backend has `listeningVisibility` and `listenAlongAudience`: swap `src/utils/listeningPrivacy.js` (now
      saved on this browser) for `GET /api/users/settings` and `PUT /api/users/me/listening-privacy`.
- [ ] Once the profile carries `nowPlaying` and `canListenAlong`, check Listen Along from a profile with a stranger's
      account, and that it stops when they pause or turn it off. Once search results carry `isFollowing`, drop the
      "everyone starts as Follow" note in `FindPeople.vue`.

### 38. Albums

Anyone signed in can add an album to an artist. The album's creator and the artist's creator can rename it, change its
cover or delete it. A piece in an album shows the album's cover unless its uploader picks their own. No mock yet: check
the style guide and ask before designing the new screens.

**Files:** new `src/utils/album.js`, new album view and route, `src/views/ArtistPage.vue`, `src/views/UploadMusic.vue`,
`src/components/EditPieceDialog.vue`, `src/router/index.js`
**API:** `GET`/`POST /api/artists/{artistId}/albums`, `GET`/`PUT`/`DELETE /api/albums/{albumId}`,
`GET /api/albums/{albumId}/music-pieces`, `GET /api/albums/top/{username}`; `albumId` on upload, and `albumId`,
`removeFromAlbum` and `useAlbumCover` on `PUT /api/music-pieces/{musicPieceId}`

- [ ] Album page: cover, name, artist, who created it, and its songs in album order (`arrangeAlbum` in
      `src/utils/albumOrder.js`, with its disc dividers), with Play album.
- [ ] Album page: Edit and Delete buttons for editors (`canEdit`), opening the album dialog the artist page already has
      (`src/components/AlbumDialog.vue`, with its notes that deleting keeps the songs as singles and that a new cover
      changes it for every song using it).
- [ ] Show `404 ALBUM_NOT_FOUND` as a not-found state. Albums with no song you can play are hidden this way.
- [ ] Link the album name on song rows that carry `album`.

**Done when:** a song uploaded into an album shows the album's cover, changing the album's cover updates it, and
deleting the album leaves the song with the same cover.

### 39. Album track order

Album songs play in their tracklist order, with "Disc 1" / "Disc 2" dividers. For now each album is looked up in
Apple's public catalog from the viewer's browser; Apple's editions don't always match Spotify's (its "good kid,
m.A.A.d city" deluxe is one disc).

**Files:** `src/utils/albumOrder.js`, `src/views/ArtistPage.vue`, `src/components/AlbumDialog.vue`
**API:** `discNumber` and `trackNumber` on `MusicPieceOverview`, `PUT /api/albums/{albumId}/track-order` ("Album track
order")

- [ ] Once pieces carry `trackNumber`, check albums sort by it, then delete the catalog lookup
      (`fetchAlbumTracklist` and `ALBUM_ORDER_FROM_CATALOG`) and keep `arrangeAlbum`.
- [ ] Album Edit dialog: drag the songs into order with `PUT /api/albums/{albumId}/track-order`.

### 41. Chart time frames

The Charts page has the time-frame dropdown (up to a year); only "Last 7 Days" works until the backend takes a `period`.

**Files:** `src/utils/charts.js`, `src/views/ChartsPage.vue`
**API:** "Chart time frames, and uploaders' own plays" in `../backend/BACKEND_REQUESTS.md`

- [ ] Once `period` is in the docs, set `CHART_PERIODS_LIVE` to true and check each time frame loads.
- [ ] Once `GET /api/core/top-artists` is in the docs, use it for Top artists instead of adding up the top songs
      (`artistChart` in `src/utils/charts.js`), then delete `artistChart`.

## P2: Later

### 16. Autoplay (not decided)

- [ ] Decide whether to play recommended music when the queue ends with repeat `OFF`, like Apple Music's infinity
      button. The backend has nothing for it yet. Options are in `../backend/BACKEND_REQUESTS.md` (Open questions).

## Blocked: waiting on the backend

Don't start these until the endpoint is in the OpenAPI docs.

- **Task 31:** a paged list of every artist.
- **Task 34:** `serverTime`, the listen-along endpoints and events (including `listeners`, which the Friends page and profiles already read), `lastActiveAt` on friends, listening privacy, `nowPlaying` on profiles, and `isFollowing` on user search results.
- **Task 41:** `period` on `GET /api/core/top`, uploaders' own plays counted, and `GET /api/core/top-artists`.
- **Task 39:** `discNumber`/`trackNumber` and the track order endpoint.

All are in `../backend/BACKEND_REQUESTS.md`.
