import { fetchAPI } from '@/utils/api.js'
import { durationWords, elapsedSince } from '@/utils/time.js'
import { API_BASE_URL } from '@/utils/variables.js'

export const FRIENDS_PAGE = 20
// The most the endpoint returns at once
const MAX_PAGE = 50
const MINUTE = 60_000
const HOUR = 60 * MINUTE
const DAY = 24 * HOUR

// FriendsResponse: { totalResults, serverTime, friends: [Friend] }, online friends first, then by latest listen. Friend:
// { userId, username, pfpUrl, isOnline, nowPlaying, lastPlayed, canListenAlong, lastActiveAt }, where each listen is
// { musicPiece, at } or null
export function fetchFriends({ limit = FRIENDS_PAGE, offset = 0 } = {}) {
  const query = new URLSearchParams({ limit: String(limit), offset: String(offset) })
  return fetchAPI(`${API_BASE_URL}/api/users/me/friends?${query}`, { notifyOnError: false })
}

// { activity: [{ userId, username, pfpUrl, listen: { musicPiece, at } }] }: friends' latest plays, newest first
export function fetchFriendActivity(limit = 20) {
  return fetchAPI(`${API_BASE_URL}/api/users/me/friends/activity?limit=${limit}`, { notifyOnError: false })
}

// The activity plus each friend's `lastPlayed`, newest first, one row per friend and song. So everyone who has played
// something shows up, the list moves with the `friends` event, and there's still a list if the activity can't be read.
// A loaded friend with no `lastPlayed` is hiding their listening, so their older rows go too
export function mergeActivity(activity, friends) {
  const hidden = new Set(friends.filter((friend) => !friend.lastPlayed).map((friend) => friend.userId))
  const latest = friends.filter((friend) => friend.lastPlayed)
    .map(({ userId, username, pfpUrl, lastPlayed }) => ({ userId, username, pfpUrl, listen: lastPlayed }))
  const seen = new Set()
  return [...latest, ...activity.filter((row) => !hidden.has(row.userId))]
    .sort((a, b) => Date.parse(b.listen.at) - Date.parse(a.listen.at))
    .filter((row) => {
      const key = `${row.userId} ${row.listen.musicPiece.musicPieceId}`
      return !seen.has(key) && seen.add(key)
    })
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

// Milliseconds the server's clock is ahead of ours, from a response's `serverTime`; 0 without one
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

// When a friend was last active, as an ISO time. The server's `lastActiveAt` already counts their last counted play
export function lastActiveAt(friend) {
  return friend.lastActiveAt ?? friend.lastPlayed?.at ?? undefined
}

const latestListen = (friend) => Date.parse((friend.nowPlaying ?? friend.lastPlayed)?.at ?? '') || -Infinity

// The server's order, for a list with a row replaced by the `friends` event: online first, then the latest listen
// (playing now or last played), friends with none last, then username
export function sortFriends(friends) {
  return [...friends].sort((a, b) => Number(b.isOnline) - Number(a.isOnline)
    || latestListen(b) - latestListen(a)
    || a.username.localeCompare(b.username, undefined, { sensitivity: 'base' }))
}

// The line under a friend's name: "Listening Now", "Online", or when they last played
export function friendStatus(friend, now = Date.now()) {
  if (friend.nowPlaying) return 'Listening Now'
  if (friend.isOnline) return 'Online'
  const active = lastActiveAt(friend)
  return active ? playedAgo(active, now) : 'No plays yet'
}
