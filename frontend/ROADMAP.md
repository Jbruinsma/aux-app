# Frontend roadmap

Work top to bottom. Only unfinished work is listed: delete each item as you finish it, and delete a task once none of
its items are left. Git history keeps what's done. Exact request and response shapes are in the OpenAPI docs
(`../backend/docs/index.html`); check them before wiring up an endpoint. If something the frontend needs isn't there,
add it to `../backend/BACKEND_REQUESTS.md`.

Last updated 2026-12-07.

______________________________________________________

## P1: Do next

### 34. Friends page: Listen Along

The Friends page, profiles and the player follow the backend's `listen-along`, `listeners` and `friends` events
(`src/stores/listenAlong.js`).

**Files:** `src/components/BottomPlayer.vue`, `src/stores/listenAlong.js`, `src/views/FriendsPage.vue`,
`src/views/PublicProfile.vue`
**API:** `PUT`/`DELETE /api/users/me/listen-along`, the `listen-along`, `listeners` and `friends` events

- [ ] Check it with two real accounts: a friend's song shows as Listening Now and clears when they pause, Listen Along
      follows them to a new song, and it ends with a notice when they turn it off in Settings.
- [ ] Check Listen Along from a profile with a stranger's account set to `EVERYONE`.
- [ ] Show who's listening along with you (the `listeners` event) in the player. No mock yet: check the style guide and
      ask before designing it.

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

Album songs play in track order, with "Disc 1" / "Disc 2" dividers (`arrangeAlbum` in `src/utils/albumOrder.js`). The
backend fills in track numbers from the MP3's tags or Apple's catalog.

**Files:** `src/components/AlbumDialog.vue`, `src/components/EditPieceDialog.vue`, `src/views/UploadMusic.vue`
**API:** `PUT /api/albums/{albumId}/track-order`; `trackNumber` and `discNumber` on upload and
`PUT /api/music-pieces/{musicPieceId}`

- [ ] Album Edit dialog: drag the songs into order with `PUT /api/albums/{albumId}/track-order`.
- [ ] Upload and Edit Song: track and disc number fields for a song on an album, for albums Apple doesn't have.

## P2: Later

### 16. Autoplay

When the queue ends with repeat `OFF`, keep playing songs like the last one, like Apple Music's infinity button. Decided
2026-12-07: use `GET /api/music-pieces/{musicPieceId}/discover` seeded with the last song played (it already leaves out
songs played in the last 7 days, your uploads and your favorites); no new endpoint.

**Files:** `src/stores/music.js`, `src/components/BottomPlayer.vue`, `src/utils/discover.js`

- [ ] Queue the Discover songs when the last song ends with repeat `OFF`. Check the style guide and ask before adding
      a control to turn it off.
