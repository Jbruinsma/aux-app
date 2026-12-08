import { beforeEach, expect, it, vi } from 'vitest'
import { fetchAPI } from '@/utils/api.js'
import { clockOffset, fetchFriendsUpTo, friendStatus, lastActiveAt, playedAgo, playedAway, positionOf, sortFriends } from './friends.js'

vi.mock('@/utils/api.js', () => ({ fetchAPI: vi.fn() }))

const NOW = Date.parse('2026-11-29T18:00:00Z')
const ago = (ms) => new Date(NOW - ms).toISOString()
const MIN = 60_000

beforeEach(() => fetchAPI.mockReset())

it('says how long ago a song was played', () => {
  expect(playedAgo(ago(20_000), NOW)).toBe('Just now')
  expect(playedAgo(ago(18 * MIN), NOW)).toBe('18 minutes ago')
  expect(playedAgo(ago(65 * MIN), NOW)).toBe('1 hour ago')
  expect(playedAgo(ago(190 * MIN), NOW)).toBe('3 hours ago')
  expect(playedAgo(ago(26 * 60 * MIN), NOW)).toBe('Yesterday')
  expect(playedAgo(ago(4 * 24 * 60 * MIN), NOW)).toBe('4 days ago')
  expect(playedAgo(ago(12 * 24 * 60 * MIN), NOW)).toBe('November 17')
})

it('gives how long they have been away in whole words, never abbreviated', () => {
  const day = 24 * 60 * MIN
  expect([20_000, 18 * MIN, 190 * MIN, 26 * 60 * MIN, 4 * day, 12 * day, 70 * day, 800 * day].map((ms) => playedAway(ago(ms), NOW)))
    .toEqual(['Just now', '18 minutes', '3 hours', '1 day', '4 days', '1 week', '2 months', '2 years'])
  expect(playedAway(undefined, NOW)).toBe('')
})

it('shows nothing for a time that cannot be real, instead of "56 years"', () => {
  expect(playedAway('1970-01-01T00:00:00Z', NOW)).toBe('')
  expect(playedAgo('1970-01-01T00:00:00Z', NOW)).toBe('')
  expect(playedAway(null, NOW)).toBe('')
  // A clock a few seconds behind the server's
  expect(playedAway(new Date(NOW + 30_000).toISOString(), NOW)).toBe('Just now')
  expect(playedAway(new Date(NOW + 3 * 24 * 60 * MIN).toISOString(), NOW)).toBe('')
})

it('shows Listening Now, Online, or when they last played', () => {
  const song = { musicPiece: { musicPieceId: 'm1' }, at: ago(190 * MIN) }
  expect(friendStatus({ isOnline: true, nowPlaying: song, lastPlayed: song }, NOW)).toBe('Listening Now')
  expect(friendStatus({ isOnline: true, nowPlaying: null, lastPlayed: song }, NOW)).toBe('Online')
  expect(friendStatus({ isOnline: false, nowPlaying: null, lastPlayed: song }, NOW)).toBe('3 hours ago')
  expect(friendStatus({ isOnline: false, nowPlaying: null, lastPlayed: null }, NOW)).toBe('No plays yet')
})

it("works out the friend's position, on the server's clock once it sends serverTime", () => {
  const listen = { at: ago(42_000) }
  expect(positionOf(listen, 0, NOW)).toBe(42)
  // Our clock is 2 seconds behind the server's
  const offset = clockOffset({ serverTime: new Date(NOW + 2000).toISOString() }, NOW)
  expect(offset).toBe(2000)
  expect(positionOf(listen, offset, NOW)).toBe(44)
  expect(clockOffset({}, NOW)).toBe(0)
  expect(positionOf({ at: null }, 0, NOW)).toBe(0)
})

it('reloads everything shown in pages of 50, and keeps a friend who moved between pages once', async () => {
  const friend = (n) => ({ userId: `u${n}`, username: `user${n}` })
  fetchAPI
    .mockResolvedValueOnce({ totalResults: 60, friends: Array.from({ length: 50 }, (_, i) => friend(i)) })
    .mockResolvedValueOnce({ totalResults: 60, friends: [friend(49), ...Array.from({ length: 9 }, (_, i) => friend(50 + i))] })
  const response = await fetchFriendsUpTo(59)
  expect(fetchAPI.mock.calls.map(([url]) => url.split('?')[1])).toEqual(['limit=50&offset=0', 'limit=9&offset=50'])
  expect(response.friends).toHaveLength(59)
  expect(response.totalResults).toBe(60)
})

it("uses the server's lastActiveAt, and the last counted play without one", () => {
  const lastPlayed = { at: ago(14 * 24 * 60 * MIN) }
  expect(lastActiveAt({ userId: 'u2', lastPlayed, lastActiveAt: ago(2 * MIN) })).toBe(ago(2 * MIN))
  expect(lastActiveAt({ userId: 'u2', lastPlayed, lastActiveAt: null })).toBe(lastPlayed.at)
  expect(lastActiveAt({ userId: 'u2', lastPlayed: null, lastActiveAt: null })).toBeUndefined()
})

it("sorts friends the server's way: online, then latest listen, then name", () => {
  const f = (username, isOnline, nowAgo, lastAgo) => ({
    username, isOnline,
    nowPlaying: nowAgo === null ? null : { at: ago(nowAgo) },
    lastPlayed: lastAgo === null ? null : { at: ago(lastAgo) },
  })
  const sorted = sortFriends([f('bo', false, null, MIN), f('Al', false, null, null), f('cy', true, null, null), f('di', true, 5 * MIN, null), f('al', false, null, null)])
  expect(sorted.map((x) => x.username)).toEqual(['di', 'cy', 'bo', 'Al', 'al'])
})
