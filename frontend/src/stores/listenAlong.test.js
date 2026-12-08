import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { nextTick } from 'vue'
import { request } from '@/utils/api.js'
import { useEventsStore } from './events.js'
import { useListenAlongStore } from './listenAlong.js'
import { useMusicStore } from './music.js'
import { useNotificationStore } from './notification.js'

vi.mock('@/utils/api.js', () => ({ fetchAPI: vi.fn(), postToAPI: vi.fn(), request: vi.fn() }))

const NOW = Date.parse('2026-11-29T18:00:00Z')
const piece = (id, name = `Song ${id}`) => ({ musicPieceId: id, name, coverUrl: null, artistSummary: { artistId: 'a1', artistName: 'Kendrick Lamar' } })
// Started `seconds` ago
const listen = (id, seconds) => ({ musicPiece: piece(id), at: new Date(NOW - seconds * 1000).toISOString() })
const friend = (nowPlaying) => ({ userId: 'u_m', username: 'Muaz', pfpUrl: null, isOnline: true, nowPlaying, lastPlayed: null })

let music
let along
beforeEach(() => {
  vi.useFakeTimers({ now: NOW, toFake: ['Date', 'setInterval', 'clearInterval'] })
  setActivePinia(createPinia())
  request.mockReset().mockResolvedValue(undefined)
  music = useMusicStore()
  along = useListenAlongStore()
  // Starting a song: its details show at once and the audio "arrives"
  vi.spyOn(music, 'playPieces').mockImplementation(async (pieces) => {
    music.currentMusicPiece = { ...music.currentMusicPiece, uuid: pieces[0].musicPieceId, title: pieces[0].name, mp3File: 'https://audio/x.mp3' }
    music.isPlaying = true
    return true
  })
})
afterEach(() => {
  along.stop({ quiet: true })
  useNotificationStore().hide()
  vi.useRealTimers()
})

const SERVER = new Date(NOW).toISOString()
// What the server answers the PUT, or sends as the `listen-along` event
const state = (nowPlaying, extra = {}) => ({ username: 'Muaz', serverTime: SERVER, nowPlaying, endedReason: null, ...extra })
async function start(nowPlaying) {
  request.mockResolvedValueOnce(state(nowPlaying))
  return along.start(friend(nowPlaying))
}
const event = (nowPlaying, extra) => along.onEvent(state(nowPlaying, extra))
const apiError = (status, code) => Object.assign(new Error(code), { status, code })

it("asks the server, then plays the friend's song from where they are", async () => {
  expect(await start(listen('m1', 42))).toBe(true)
  expect(request).toHaveBeenCalledWith('PUT', '/api/users/me/listen-along', { username: 'Muaz' }, { notifyOnError: false })
  expect(music.playPieces).toHaveBeenCalledWith([piece('m1')], 0)
  expect(music.seekOnLoad).toBe(42)
  expect(along.friend.username).toBe('Muaz')
})

it('follows them to a new song, then pauses and plays again with them', async () => {
  await start(listen('m1', 10))
  await event(listen('m2', 3))
  expect(music.currentMusicPiece.uuid).toBe('m2')
  expect(music.seekOnLoad).toBe(3)
  expect(useNotificationStore().message).toBe('Muaz changed songs: now playing Song m2')

  await event(null)
  expect(music.isPlaying).toBe(false)
  expect(along.friend.nowPlaying).toBeNull()

  await event(listen('m2', 20))
  expect(music.isPlaying).toBe(true)
  expect(music.position).toBe(20)
  expect(music.playPieces).toHaveBeenCalledTimes(2)
})

it('reads the event from the events store', async () => {
  await start(listen('m1', 10))
  useEventsStore().listenAlong = state(listen('m2', 3))
  await vi.waitFor(() => expect(music.currentMusicPiece.uuid).toBe('m2'))
})

it('jumps to where they are when they seek, but not for small drift', async () => {
  await start(listen('m1', 10))
  music.position = 11
  await event(listen('m1', 12))
  expect(music.position).toBe(11)
  await event(listen('m1', 90))
  expect(music.position).toBe(90)
})

it('catches up to the friend when the audio is ready, however long it took to load', async () => {
  await start(listen('m1', 10))
  // The player asks again as it starts, so loading time is not lost
  expect(typeof music.seekClock).toBe('function')
  expect(music.seekClock()).toBeGreaterThanOrEqual(10)
  vi.setSystemTime(Date.now() + 5_000)
  expect(music.seekClock()).toBeGreaterThanOrEqual(15)
})

it('ends when you play something else, and on Stop, keeping the song and telling the server', async () => {
  await start(listen('m1', 10))
  music.currentMusicPiece = { ...music.currentMusicPiece, uuid: 'm9' }
  await nextTick()
  expect(along.friend).toBeNull()
  expect(request).toHaveBeenLastCalledWith('DELETE', '/api/users/me/listen-along', undefined, { notifyOnError: false })
  expect(useNotificationStore().message).toBe('Stopped Listening Along with Muaz. The song keeps playing.')

  await start(listen('m1', 10))
  along.stop()
  expect(along.friend).toBeNull()
  expect(music.isPlaying).toBe(true)
})

it('says why the server ended it, and ignores events from before it started', async () => {
  await start(listen('m1', 10))
  await event(null, { username: null, endedReason: 'STOPPED', serverTime: new Date(NOW - 1000).toISOString() })
  expect(along.friend.username).toBe('Muaz')

  await event(null, { username: null, endedReason: 'FRIEND_TURNED_OFF' })
  expect(along.friend).toBeNull()
  expect(useNotificationStore().message).toBe('Muaz turned Listen Along off. The song keeps playing.')
  expect(music.isPlaying).toBe(true)
})

it("explains when the server won't start it", async () => {
  request.mockRejectedValueOnce(apiError(403, 'LISTEN_ALONG_OFF'))
  expect(await along.start(friend(listen('m1', 10)))).toBe(false)
  expect(useNotificationStore().message).toBe('Muaz turned Listen Along off.')
  expect(along.friend).toBeNull()

  request.mockRejectedValueOnce(apiError(409, 'LISTENING_ALONG_WITH_YOU'))
  await along.start(friend(listen('m1', 10)))
  expect(useNotificationStore().message).toBe("Muaz is listening along with you, so you can't listen along with them.")
  expect(music.playPieces).not.toHaveBeenCalled()
})
