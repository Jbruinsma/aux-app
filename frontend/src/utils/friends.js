import { fetchAPI } from '@/utils/api.js'
import { durationWords, elapsedSince } from '@/utils/time.js'
import { API_BASE_URL } from '@/utils/variables.js'

export const FRIENDS_PAGE = 20
// The most the endpoint returns at once
const MAX_PAGE = 50
// The events stream has nothing for friends, so the page asks again this often while it's open: a friend who starts a
// song shows as listening within a few seconds. One request each time, out of 120 a minute
export const REFRESH_MS = 5_000

const MINUTE = 60_000
const HOUR = 60 * MINUTE
const DAY = 24 * HOUR

// FriendsResponse: { totalResults, friends: [Friend] }, online friends first, then by latest listen. Friend:
// { userId, username, pfpUrl, isOnline, nowPlaying, lastPlayed }, where each listen is { musicPiece, at } or null.
// `serverTime` comes along once the backend sends it ("Listening along" in ../backend/BACKEND_REQUESTS.md)
export function fetchFriends({ limit = FRIENDS_PAGE, offset = 0 } = {}) {
  const query = new URLSearchParams({ limit: String(limit), offset: String(offset) })
  return fetchAPI(`${API_BASE_URL}/api/users/me/friends?${query}`, { notifyOnError: false })
}

// The first `count` friends, in pages of 50, for refreshing everything already shown. Returns a FriendsResponse
export async function fetchFriendsUpTo(count) {
  const friends = []
  let total = 0
  let serverTime
  do {
    const page = await fetchFriends({ limit: Math.min(MAX_PAGE, count - friends.length), offset: friends.length })
    total = page?.totalResults ?? 0
    serverTime ??= page?.serverTime
    const items = page?.friends ?? []
    friends.push(...items)
    if (!items.length) break
  } while (friends.length < Math.min(count, total))
  return { totalResults: total, friends: uniqueFriends(friends), serverTime }
}

// The order follows live state, so a friend can show up on two pages read a moment apart: keep the first
export function uniqueFriends(friends) {
  const seen = new Set()
  return friends.filter((friend) => !seen.has(friend.userId) && seen.add(friend.userId))
}

// Milliseconds the server's clock is ahead of ours, from `serverTime` once the backend sends it; 0 until then
export function clockOffset(response, receivedAt = Date.now()) {
  const server = Date.parse(response?.serverTime ?? '')
  return Number.isFinite(server) ? server - receivedAt : 0
}

// Seconds into the song a friend is playing: `nowPlaying.at` is when it started, moved by their seeks
export function positionOf(listen, offset = 0, now = Date.now()) {
  const started = Date.parse(listen?.at ?? '')
  if (!Number.isFinite(started)) return 0
  return Math.max(0, (now + offset - started) / 1000)
}

// "Just now", "5 minutes ago", "1 hour ago", "Yesterday", "3 days ago", then the date (month written out). Empty when
// the time is missing or can't be real
export function playedAgo(isoDate, now = Date.now()) {
  const elapsed = elapsedSince(isoDate, now)
  if (elapsed === null) return ''
  if (elapsed < MINUTE) return 'Just now'
  if (elapsed < DAY) return `${durationWords(elapsed)} ago`
  const days = Math.floor(elapsed / DAY)
  if (days === 1) return 'Yesterday'
  if (days < 7) return `${days} days ago`
  return new Date(now - elapsed).toLocaleDateString('en-US', { month: 'long', day: 'numeric' })
}

// How long a friend has been away, for the right of their row: "Just now", "5 minutes", "2 hours", "3 days",
// "2 weeks", "4 months", "1 year". Empty when the time is missing or can't be real
export function playedAway(isoDate, now = Date.now()) {
  const elapsed = elapsedSince(isoDate, now)
  if (elapsed === null) return ''
  return durationWords(elapsed) ?? 'Just now'
}

// `lastPlayed.at` is when their last *counted* play was recorded, and a play only counts once enough of the song has
// played. A friend who just stopped a song they only half-heard would read as away for weeks. So when the list is read
// and a friend who was playing isn't any more, remember that moment: it's when they were last active, if it's later
// than their last counted play. Kept across page visits; a friend who stopped before the page opened has no such moment
// and keeps what the server says ("Friends' last active time" in ../backend/BACKEND_REQUESTS.md)
const playing = new Set()
const stoppedAt = new Map()

export function noteListening(friends, now = Date.now()) {
  for (const friend of friends) {
    if (friend.nowPlaying) {
      playing.add(friend.userId)
      stoppedAt.delete(friend.userId)
    } else if (playing.delete(friend.userId)) {
      stoppedAt.set(friend.userId, now)
    }
  }
}

export function forgetListening() {
  playing.clear()
  stoppedAt.clear()
}

// When a friend was last active, as an ISO time: the latest of what the server says (`lastActiveAt`, once it sends it),
// their last counted play, and the moment they were seen stopping
export function lastActiveAt(friend) {
  const times = [Date.parse(friend.lastActiveAt ?? ''), Date.parse(friend.lastPlayed?.at ?? ''), stoppedAt.get(friend.userId)]
  const latest = Math.max(...times.filter(Number.isFinite), -Infinity)
  if (latest === -Infinity) return undefined
  return latest === times[1] ? friend.lastPlayed.at : new Date(latest).toISOString()
}

// The line under a friend's name: "Listening Now", "Online", or when they last played
export function friendStatus(friend, now = Date.now()) {
  if (friend.nowPlaying) return 'Listening Now'
  if (friend.isOnline) return 'Online'
  const active = lastActiveAt(friend)
  return active ? playedAgo(active, now) : 'No plays yet'
}
