# Frontend roadmap

Work top to bottom. Only unfinished work is listed: delete each item as you finish it, and delete a task once none of
its items are left. Git history keeps what's done. Exact request and response shapes are in the OpenAPI docs
(`../backend/docs/index.html`); check them before wiring up an endpoint. If something the frontend needs isn't there,
add it to `../backend/BACKEND_REQUESTS.md`.

Last updated 2026-11-29.

______________________________________________________

## P1: Do next

### 9. Finish the empty states

**Files:** `src/views/Dashboard.vue`

- [ ] Go through every Dashboard section with a brand-new account; none may show a blank area.

### 31. Artists tab

**Files:** new `src/views/ArtistsPage.vue`, new `src/components/ArtistGrid.vue`, `src/components/AppHeader.vue`,
`src/router/index.js`, `src/views/UploadMusic.vue`, `src/views/ArtistPage.vue`
**API:** `GET /api/artists?q=`, `GET /api/artists/favorites/{username}`; listing every artist needs "Every artist, paged"

- [ ] List every artist when nothing is typed: turn off `ARTIST_DIRECTORY_MOCKED` in `src/utils/artist.js` once
      `GET /api/artists/all` is in the docs.

### 34. Friends page: Listen Along

The Friends page is built (`src/views/FriendsPage.vue`). Listen Along works by checking the friends list every 5
seconds (`src/stores/listenAlong.js`); the backend parts below make it instant and let people turn it off.

**Files:** `src/stores/listenAlong.js`, `src/views/FriendsPage.vue`, `src/utils/friends.js`, `src/views/Settings.vue`,
`src/components/BottomPlayer.vue`
**API:** "Listening along" in `../backend/BACKEND_REQUESTS.md`

- [ ] Check it with two real accounts: a friend's song shows as Listening Now and clears when they pause, and Listen
      Along follows them to a new song.
- [ ] Once the backend has them: `PUT`/`DELETE /api/users/me/listen-along` and the `listen-along` event instead of
      checking, hide the button when `canListenAlong` is false, show the `listeners` event in the player, and add the
      `allowListenAlong` setting to Settings. (`serverTime` is already used as soon as it's sent.)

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
- [ ] Album page: Edit (rename, new cover) and Delete for editors (`canEdit`). Say that deleting keeps the songs as
      singles, and that a new cover changes it for every song using it, including other people's.
- [ ] Show `404 ALBUM_NOT_FOUND` as a not-found state. Albums with no song you can play are hidden this way.
- [ ] Edit piece dialog: change or remove the album, and switch between the album's cover and an uploaded one.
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

### 40. Songs up to 13 minutes

**Files:** `src/utils/music.js`, `src/utils/youtube.js`, `src/utils/music.test.js`
**API:** the upload and YouTube import limits ("Songs up to 13 minutes")

- [ ] Once the backend allows it, set `MAX_SECONDS` to 13 minutes and `MAX_MP3_BYTES` to 32MB, and change the "10
      minutes" and "25MB" messages.

## P2: Later

### 16. Autoplay (not decided)

- [ ] Decide whether to play recommended music when the queue ends with repeat `OFF`, like Apple Music's infinity
      button. The backend has nothing for it yet. Options are in `../backend/BACKEND_REQUESTS.md` (Open questions).

## Blocked: waiting on the backend

Don't start these until the endpoint is in the OpenAPI docs.

- **Task 31:** a paged list of every artist.
- **Task 34:** `serverTime`, the listen-along endpoints and events, and `allowListenAlong`.
- **Task 39:** `discNumber`/`trackNumber` and the track order endpoint.
- **Task 40:** the 13 minute and 32MB upload limits.

All are in `../backend/BACKEND_REQUESTS.md`.
