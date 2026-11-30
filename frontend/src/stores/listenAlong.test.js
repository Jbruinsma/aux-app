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

it('asks for the friends list on each check, once every 5 seconds', async () => {
  fetchAPI.mockResolvedValue({ totalResults: 1, friends: [friend(listen('m1', 10))] })
  await along.start(friend(listen('m1', 5)))
  vi.advanceTimersByTime(5_000)
  expect(fetchAPI).toHaveBeenCalledTimes(1)
  expect(fetchAPI.mock.calls[0][0]).toContain('/api/users/me/friends?limit=50&offset=0')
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
