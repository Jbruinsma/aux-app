import { afterEach, expect, it, vi } from 'vitest'
import { additionMessage, groupByArtist, mp3Problem } from './music.js'

afterEach(() => vi.unstubAllGlobals())

function fakeAudio(duration) {
  vi.stubGlobal('URL', { ...URL, createObjectURL: () => 'blob:x', revokeObjectURL: () => {} })
  vi.stubGlobal('Audio', class {
    set src(_) { queueMicrotask(() => (duration === null ? this.onerror() : (this.duration = duration, this.onloadedmetadata()))) }
  })
}

const mp3 = (bytes = 1000, name = 'song.mp3', type = 'audio/mpeg') => {
  const file = new File(['x'], name, { type })
  Object.defineProperty(file, 'size', { value: bytes })
  return file
}

it.each([
  ['not an MP3', mp3(1000, 'cover.png', 'image/png'), 60, "That file isn't an MP3. Choose an MP3 file."],
  ['over 32MB', mp3(32 * 1024 * 1024 + 1), 60, 'That file is too big. MP3s can be up to 32MB.'],
  ['unreadable', mp3(), null, "We couldn't read that MP3. It may be damaged; try another file."],
  ['under 30 seconds', mp3(), 29, 'That song is too short. Songs need to be at least 30 seconds long.'],
  ['over 13 minutes', mp3(), 781, 'That song is too long. Songs can be up to 13 minutes long.'],
])('rejects an upload that is %s before sending it', async (_, file, seconds, message) => {
  fakeAudio(seconds)
  expect((await mp3Problem(file)).problem).toBe(message)
})

it('accepts an MP3 within the limits and reports its length, even without a MIME type', async () => {
  fakeAudio(212.4)
  expect(await mp3Problem(mp3(5_000_000, 'Track.MP3', ''))).toEqual({ problem: null, seconds: 212.4 })
})

it('accepts an MP3 at both the size and duration limits', async () => {
  fakeAudio(780)
  expect(await mp3Problem(mp3(32 * 1024 * 1024))).toEqual({ problem: null, seconds: 780 })
})

it('sums up what was added and skipped', () => {
  expect(additionMessage({ addedCount: 1, failedCount: 0 })).toBe('Added 1 song.')
  expect(additionMessage({ addedCount: 3, failedCount: 1 })).toBe("Added 3 songs. 1 song couldn't be added (already in the playlist, private, or the playlist is full).")
  expect(additionMessage({ addedCount: 0, failedCount: 2 })).toBe("2 songs couldn't be added (already in the playlist, private, or the playlist is full).")
})

it('groups uploads by artist, the most played artist first and the most played piece first inside each', () => {
  const piece = (id, artistId, playCount) => ({ tags: [], musicPieceId: id, artistSummary: { artistId, artistName: artistId.toUpperCase() }, playCount })
  const groups = groupByArtist([piece('m1', 'a', 5), piece('m2', 'b', 30), piece('m3', 'a', 40), piece('m4', 'b', 1)])
  expect(groups.map((group) => [group.artist.artistId, group.plays, group.pieces.map((p) => p.musicPieceId)]))
    .toEqual([['a', 45, ['m3', 'm1']], ['b', 31, ['m2', 'm4']]])
  expect(groupByArtist([piece('m1', 'a'), piece('m2', 'b'), piece('m3', 'a')]).map((group) => group.pieces.map((p) => p.musicPieceId)))
    .toEqual([['m1', 'm3'], ['m2']])
})
