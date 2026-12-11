import { defineStore } from 'pinia'
import { ref, watch } from 'vue'
import { useEventsStore } from '@/stores/events.js'
import { useMusicStore } from '@/stores/music.js'
import { useNotificationStore } from '@/stores/notification.js'
import { request } from '@/utils/api.js'
import { clockOffset, positionOf } from '@/utils/friends.js'
import { API_BASE_URL } from '@/utils/variables.js'

const ALONG_URL = `${API_BASE_URL}/api/users/me/listen-along`
// Further apart than this and the player jumps to where the friend is: they seeked, or the two drifted
const DRIFT_SECONDS = 3

const START_ERRORS = {
  LISTEN_ALONG_OFF: (name) => `${name} turned Listen Along off.`,
  FRIEND_NOT_FOUND: (name) => `You can't listen along with ${name}.`,
  LISTENING_ALONG_WITH_YOU: (name) => `${name} is listening along with you, so you can't listen along with them.`,
  HOST_LISTENING_ALONG: (name) => `${name} is listening along with someone else. Listen along with them instead.`,
}
const ENDED = {
  STOPPED: (name) => `Stopped Listening Along with ${name}. The song keeps playing.`,
  FRIEND_TURNED_OFF: (name) => `${name} turned Listen Along off. The song keeps playing.`,
  NOT_FRIENDS: (name) => `You can no longer listen along with ${name}. The song keeps playing.`,
  OFFLINE: (name) => `Listen Along with ${name} ended while you were offline.`,
  HOST_LISTENING_ALONG: (name) => `${name} started listening along with someone else. The song keeps playing.`,
}

// Listen Along: plays someone's song from where they are, then follows them (a new song, a pause, a seek). The backend
// keeps the session (PUT/DELETE /api/users/me/listen-along) and sends each change as the `listen-along` event. It keeps
// going on other pages, since the player is app-wide. Playing anything else yourself ends it
export const useListenAlongStore = defineStore('listenAlong', () => {
  const musicStore = useMusicStore()
  const events = useEventsStore()
  const notify = () => useNotificationStore()

  // Who's being followed ({ userId, username, pfpUrl, nowPlaying }, nowPlaying as of the last event), or null
  const friend = ref(null)
  // The piece Listen Along put on, so a different one means the listener chose something else
  let expectedId = null
  let friendWasPlaying = false
  // serverTime of the start; an event older than that was sent before it and is about an earlier session
  let startedAt = 0
  let stopping = Promise.resolve()

  // Whether this person is listening along with the caller right now (the `listeners` event). Two people can't listen
  // along with each other: they'd each wait on the other forever. Matches by id or by username
  function isListeningToYou(person) {
    const listeners = events.listeners?.listeners ?? []
    return listeners.some((l) => l.userId === person?.userId || l.username === person?.username)
  }

  // `target` is a Friend, or someone from their profile ({ userId, username, pfpUrl }). Returns whether it started
  async function start(target) {
    if (isListeningToYou(target)) {
      notify().neutral(START_ERRORS.LISTENING_ALONG_WITH_YOU(target.username))
      return false
    }
    // A Stop still on its way would end this one if it landed after
    await stopping
    let state
    try {
      state = await request('PUT', ALONG_URL, { username: target.username }, { notifyOnError: false })
    } catch (err) {
      if (!err.sessionEnded) notify().neutral(START_ERRORS[err.code]?.(target.username) ?? `We couldn't start Listen Along with ${target.username}.`)
      return false
    }
    reset()
    startedAt = Date.parse(state?.serverTime ?? '') || 0
    friend.value = { userId: target.userId, username: state?.username ?? target.username, pfpUrl: target.pfpUrl ?? null, nowPlaying: state?.nowPlaying ?? null }
    await follow(friend.value.nowPlaying, clockOffset(state))
    return true
  }

  function reset() {
    expectedId = null
    friendWasPlaying = false
    friend.value = null
  }

  function stop({ quiet = false } = {}) {
    const was = friend.value
    reset()
    if (!was) return
    stopping = request('DELETE', ALONG_URL, undefined, { notifyOnError: false }).catch(() => {})
    if (!quiet) notify().neutral(ENDED.STOPPED(was.username))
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

  // The `listen-along` event: the friend's latest playback, or the end of the session
  async function onEvent(state) {
    const following = friend.value
    if (!state || !following || (Date.parse(state.serverTime ?? '') || 0) < startedAt) return
    if (!state.username) {
      reset()
      // No reason: the server forgot the session (it restarted)
      notify().neutral((ENDED[state.endedReason] ?? ENDED.STOPPED)(following.username))
      return
    }
    if (state.username.toLowerCase() !== following.username.toLowerCase()) return
    friend.value = { ...following, nowPlaying: state.nowPlaying ?? null }
    await follow(state.nowPlaying, clockOffset(state))
  }
  watch(() => events.listenAlong, onEvent)

  // Playing something else (from anywhere in the app) ends it
  watch(
    () => musicStore.currentMusicPiece.uuid,
    (uuid) => {
      if (friend.value && expectedId && uuid !== expectedId) stop()
    },
  )

  return { friend, start, stop, onEvent, isListeningToYou }
})
