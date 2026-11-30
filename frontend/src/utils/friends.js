import { fetchAPI } from '@/utils/api.js'
import { API_BASE_URL } from '@/utils/variables.js'

export const FRIENDS_PAGE = 20
// The most the endpoint returns at once
const MAX_PAGE = 50
// The events stream has nothing for friends, so the page asks again this often while it's open
export const REFRESH_MS = 30_000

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

// "Just now", "5 min ago", "1 hour ago", "Yesterday", "3 days ago", then the date
export function playedAgo(isoDate, now = Date.now()) {
  const elapsed = now - Date.parse(isoDate ?? '')
  if (!(elapsed >= 0)) return ''
  if (elapsed < MINUTE) return 'Just now'
  if (elapsed < HOUR) return `${Math.floor(elapsed / MINUTE)} min ago`
  if (elapsed < DAY) {
    const hours = Math.floor(elapsed / HOUR)
    return hours === 1 ? '1 hour ago' : `${hours} hours ago`
  }
  const days = Math.floor(elapsed / DAY)
  if (days === 1) return 'Yesterday'
  if (days < 7) return `${days} days ago`
  return new Date(now - elapsed).toLocaleDateString('en-US', { month: 'short', day: 'numeric' })
}

// The line under a friend's name: "Listening Now", "Online", or when they last played
export function friendStatus(friend, now = Date.now()) {
  if (friend.nowPlaying) return 'Listening Now'
  if (friend.isOnline) return 'Online'
  return friend.lastPlayed ? playedAgo(friend.lastPlayed.at, now) : 'No plays yet'
}
