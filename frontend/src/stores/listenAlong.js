import { defineStore } from 'pinia'
import { ref, watch } from 'vue'
import { useMusicStore } from '@/stores/music.js'
import { useNotificationStore } from '@/stores/notification.js'
import { clockOffset, fetchFriends, positionOf } from '@/utils/friends.js'

// How often to check the friend while listening along, until the backend sends their changes live (the
// `listen-along` event in ../backend/BACKEND_REQUESTS.md). One request each time, out of 120 a minute
export const ALONG_CHECK_MS = 5_000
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

  // `offset`: clockOffset() of the response `target` came in
  async function start(target, offset = 0) {
    stop({ quiet: true })
    friend.value = target
    friendWasPlaying = false
    await follow(target.nowPlaying, offset)
    if (friend.value?.userId !== target.userId) return
    timer = setInterval(check, ALONG_CHECK_MS)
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
      // Worked out after the stream arrives, so the wait for it counts
      musicStore.seekOnLoad = positionOf(listen, offset)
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

  return { friend, start, stop, check }
})
