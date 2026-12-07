import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { nextTick } from 'vue'
import { fetchAPI } from '@/utils/api.js'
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
  fetchAPI.mockReset()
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

const check = (nowPlaying) => {
  fetchAPI.mockResolvedValueOnce({ totalResults: 1, friends: [friend(nowPlaying)] })
  return along.check()
}

it("plays the friend's song from where they are", async () => {
  await along.start(friend(listen('m1', 42)))
  expect(music.playPieces).toHaveBeenCalledWith([piece('m1')], 0)
  expect(music.seekOnLoad).toBe(42)
  expect(along.friend.username).toBe('Muaz')
})

it('follows them to a new song, then pauses and plays again with them', async () => {
  await along.start(friend(listen('m1', 10)))
  await check(listen('m2', 3))
  expect(music.currentMusicPiece.uuid).toBe('m2')
  expect(music.seekOnLoad).toBe(3)
  expect(useNotificationStore().message).toBe('Muaz changed songs: now playing Song m2')

  await check(null)
  expect(music.isPlaying).toBe(false)
  expect(along.friend.nowPlaying).toBeNull()

  await check(listen('m2', 20))
  expect(music.isPlaying).toBe(true)
  expect(music.position).toBe(20)
  expect(music.playPieces).toHaveBeenCalledTimes(2)
})

it('jumps to where they are when they seek, but not for small drift', async () => {
  await along.start(friend(listen('m1', 10)))
  music.position = 11
  await check(listen('m1', 12))
  expect(music.position).toBe(11)
  await check(listen('m1', 90))
  expect(music.position).toBe(90)
})

it('asks for the friends list on each check, once every 3 seconds', async () => {
  fetchAPI.mockResolvedValue({ totalResults: 1, friends: [friend(listen('m1', 10))] })
  await along.start(friend(listen('m1', 5)))
  vi.advanceTimersByTime(3_000)
  expect(fetchAPI).toHaveBeenCalledTimes(1)
  expect(fetchAPI.mock.calls[0][0]).toContain('/api/users/me/friends?limit=50&offset=0')
})

it('catches up to the friend when the audio is ready, however long it took to load', async () => {
  await along.start(friend(listen('m1', 10)))
  // The player asks again as it starts, so loading time is not lost
  expect(typeof music.seekClock).toBe('function')
  expect(music.seekClock()).toBeGreaterThanOrEqual(10)
  vi.setSystemTime(Date.now() + 5_000)
  expect(music.seekClock()).toBeGreaterThanOrEqual(15)
})

it('ends when you play something else, and on Stop, keeping the song', async () => {
  await along.start(friend(listen('m1', 10)))
  music.currentMusicPiece = { ...music.currentMusicPiece, uuid: 'm9' }
  await nextTick()
  expect(along.friend).toBeNull()
  expect(useNotificationStore().message).toBe('Stopped Listening Along with Muaz. The song keeps playing.')

  await along.start(friend(listen('m1', 10)))
  along.stop()
  expect(along.friend).toBeNull()
  expect(music.isPlaying).toBe(true)
})

it('follows someone who is not a friend through their profile, and treats losing permission as a pause', async () => {
  const stranger = { userId: 'u_s', username: 'sam', pfpUrl: null, nowPlaying: listen('m1', 10) }
  await along.start(stranger, 0, { fromProfile: true })
  expect(music.playPieces).toHaveBeenCalledWith([piece('m1')], 0)
  expect(along.friend.fromProfile).toBe(true)

  fetchAPI.mockResolvedValueOnce({ username: 'sam', nowPlaying: listen('m2', 5), canListenAlong: true })
  await along.check()
  expect(fetchAPI.mock.calls.at(-1)[0]).toContain('/api/users/profile/sam')
  expect(music.playPieces).toHaveBeenLastCalledWith([piece('m2')], 0)

  fetchAPI.mockResolvedValueOnce({ username: 'sam', nowPlaying: listen('m2', 8), canListenAlong: false })
  await along.check()
  expect(along.friend.nowPlaying).toBeNull()
  expect(music.isPlaying).toBe(false)
})
