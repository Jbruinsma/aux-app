import { defineStore } from 'pinia'
import { ref, watch } from 'vue'
import { useEventsStore } from '@/stores/events.js'
import { useMusicStore } from '@/stores/music.js'
import { useNotificationStore } from '@/stores/notification.js'
import { fetchAPI } from '@/utils/api.js'
import { clockOffset, fetchFriends, positionOf } from '@/utils/friends.js'
import { API_BASE_URL } from '@/utils/variables.js'

// How often to check the friend while listening along, until the backend sends their changes live (the
// `listen-along` event in ../backend/BACKEND_REQUESTS.md). One request each time, out of 120 a minute (20 of them)
export const ALONG_CHECK_MS = 3_000
// Online, listening friends come first, so the friend is on the first page unless more than 50 are listening
const CHECK_LIMIT = 50
// Further apart than this and the player jumps to where the friend is: they seeked, or the two drifted
const DRIFT_SECONDS = 3

// Listen Along: plays a friend's song from where they are, then follows them (a new song, a pause, a seek). It keeps
// going on other pages, since the player is app-wide. Playing anything else yourself ends it
export const useListenAlongStore = defineStore('listenAlong', () => {
  const musicStore = useMusicStore()
  const notify = () => useNotificationStore()

  // The friend being followed (a Friend from GET /api/users/me/friends, as of the last check), or null
  const friend = ref(null)
  // The piece Listen Along put on, so a different one means the listener chose something else
  let expectedId = null
  let friendWasPlaying = false
  let timer = null
  let checking = false

  // Whether this person is listening along with the caller right now (the `listeners` event). Two people can't listen
  // along with each other: they'd each wait on the other forever. Matches by id or, from a profile, by username
  function isListeningToYou(person) {
    const listeners = useEventsStore().listeners?.listeners ?? []
    return listeners.some((l) => l.userId === person?.userId || l.username === person?.username)
  }

  // `offset`: clockOffset() of the response `target` came in. `target` is a Friend, or someone from their profile
  // ({ userId, username, pfpUrl, nowPlaying }) with `fromProfile`: not a friend, so they aren't in the friends list and
  // are checked on their profile instead ("Listen Along from a profile" in ../backend/BACKEND_REQUESTS.md)
  async function start(target, offset = 0, { fromProfile = false } = {}) {
    if (isListeningToYou(target)) {
      notify().neutral(`${target.username} is listening along with you, so you can't listen along with them.`)
      return false
    }
    stop({ quiet: true })
    friend.value = fromProfile ? { ...target, fromProfile: true } : target
    friendWasPlaying = false
    await follow(target.nowPlaying, offset)
    if (friend.value?.userId !== target.userId) return
    timer = setInterval(check, ALONG_CHECK_MS)
    return true
  }

  function stop({ quiet = false } = {}) {
    clearInterval(timer)
    timer = null
    expectedId = null
    const was = friend.value
    friend.value = null
    if (was && !quiet) notify().neutral(`Stopped Listening Along with ${was.username}. The song keeps playing.`)
  }

  // Matches the player to what the friend is doing now
  async function follow(listen, offset) {
    const piece = listen?.musicPiece
    if (!piece) {
      // Paused, offline or on a private song: wait for them
      if (friendWasPlaying && musicStore.isPlaying) musicStore.isPlaying = false
      friendWasPlaying = false
      return
    }
    const name = friend.value?.username
    if (musicStore.currentMusicPiece.uuid !== piece.musicPieceId) {
      const switching = friendWasPlaying || expectedId !== null
      expectedId = piece.musicPieceId
      friendWasPlaying = true
      const started = await musicStore.playPieces([piece], 0)
      if (!started || !friend.value) return
      // Worked out again when the audio is ready and when it starts (musicStore.seekClock), so the time the audio takes to
      // load, which is long on a slow connection, doesn't leave the listener behind
      musicStore.seekOnLoad = positionOf(listen, offset)
      musicStore.seekClock = () => positionOf(listen, offset)
      if (switching) notify().neutral(`${name} changed songs: now playing ${piece.name}`)
      return
    }
    expectedId = piece.musicPieceId
    const target = positionOf(listen, offset)
    if (!friendWasPlaying) {
      // They pressed play again
      friendWasPlaying = true
      musicStore.position = target
      if (musicStore.currentMusicPiece.mp3File) musicStore.isPlaying = true
      else await musicStore.resume()
      return
    }
    if (musicStore.isPlaying && Math.abs(musicStore.position - target) > DRIFT_SECONDS) musicStore.position = target
  }

  async function check() {
    if (!friend.value || checking) return
    checking = true
    const following = friend.value
    try {
      if (following.fromProfile) {
        const profile = await fetchAPI(`${API_BASE_URL}/api/users/profile/${encodeURIComponent(following.username)}`, { notifyOnError: false })
        if (friend.value !== following) return
        // No longer allowed to see them, or they stopped: paused
        friend.value = { ...following, nowPlaying: profile?.canListenAlong === false ? null : (profile?.nowPlaying ?? null) }
        await follow(friend.value.nowPlaying, clockOffset(profile))
        return
      }
      const response = await fetchFriends({ limit: CHECK_LIMIT })
      if (friend.value !== following) return
      const latest = (response?.friends ?? []).find((f) => f.userId === following.userId)
      if (!latest) {
        // Past the first page, or no longer friends: treat them as paused rather than guess
        await follow(null, 0)
        return
      }
      friend.value = latest
      await follow(latest.nowPlaying, clockOffset(response))
    } catch (err) {
      if (err?.sessionEnded) stop({ quiet: true })
      // Otherwise try again on the next check
    } finally {
      checking = false
    }
  }

  // Playing something else (from anywhere in the app) ends it
  watch(
    () => musicStore.currentMusicPiece.uuid,
    (uuid) => {
      if (friend.value && expectedId && uuid !== expectedId) stop()
    },
  )

  return { friend, start, stop, check, isListeningToYou }
})
