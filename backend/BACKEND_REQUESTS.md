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

## Smaller copies of every image, for lists and thumbnails

**Built (Mo, 2026-12-10), waiting to be deployed and backfilled.** The app is slow on iPhone because every cover and
profile picture is served at up to 1000 × 1000 (about 100 to 190 KB) but lists show them at 48 to 96 px, so a screen
with 30 songs downloads about 4 MB and decodes 30 full-size bitmaps.

What the code now does (`UploadService`, `ThumbnailBackfill`):

- Storing a profile picture, artist picture, playlist cover, song cover or album cover also stores a **256 × 256 WebP**
  next to it with `_256` before the extension: `album-cover/3e3b….webp` and `album-cover/3e3b…_256.webp`. Same bucket,
  same `Cache-Control: public, max-age=31536000, immutable`. Banners get none. If the small copy fails to store, the
  upload still succeeds (lists just load the full image).
- `deleteImage` removes both, so replacing or deleting an image leaves nothing behind.
- Existing images have no small copy yet. **To create them:** set `AUX_IMAGES_BACKFILL_THUMBNAILS=true` and restart. It
  walks every stored image URL in the background, skips any that already have a copy (safe to run again or to stop
  part way) and logs `Thumbnail backfill finished: N images checked, M thumbnails made`. Set it back to `false`
  afterwards.
- No API change: every `...Url` field is unchanged. `UploadServiceTest` covers the size, no-upscaling, and which
  images get a copy.

**Still to do, in this order:**

1. Deploy, then run the backfill once. Check one with `curl -I` on a `_256.webp` URL (expect 200 and about 10 KB).
2. Tell Mo it's done. The frontend then inserts `_256` before `.webp` for images shown at 120 px or less, and falls
   back to the full image if the small one fails to load. It isn't switched on yet: until the copies exist, every
   list image would 404 first and be slower than today.
3. Delete this section.
