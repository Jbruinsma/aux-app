<template>
  <div>
    <MobilePlayer
      ref="mobilePlayer"
      v-if="isMobile && shouldShowPlayer"
      :piece="currentMusicPiece"
      :uploader="uploader"
      :playlist-link="playlistLink"
      :is-playing="isPlaying"
      :can-play="canPlay"
      :can-skip="canSkip"
      :can-shuffle="canShuffle"
      :shuffle-on="shuffleOn"
      :repeat-mode="repeatMode"
      :repeat-label="REPEAT_LABELS[repeatMode]"
      :progress="progress"
      :duration="duration"
      :progress-fill="progressFill"
      :current-time-label="formattedCurrentTime"
      :duration-label="formattedDuration"
      @toggle-play="togglePlay"
      @prev="prevTrack"
      @next="nextTrack"
      @shuffle="toggleShuffle"
      @repeat="musicStore.cycleRepeat()"
      @seek="userSeek"
      :lyrics-open="lyricsOpen"
      @lyrics="setMobileLyrics(!lyricsOpen)"
    />
    <QueueView
      v-if="shouldShowPlayer && !isMobile"
      :open="queueOpen"
      :queue="musicStore.playlist"
      :index="musicStore.queueIndex"
      :piece="currentMusicPiece"
      :playlist-link="playlistLink"
      :is-playing="isPlaying"
      :can-play="canPlay"
      :can-skip="canSkip"
      :can-shuffle="canShuffle"
      :shuffle-on="shuffleOn"
      :repeat-mode="repeatMode"
      :repeat-label="REPEAT_LABELS[repeatMode]"
      :progress="progress"
      :duration="duration"
      :progress-fill="progressFill"
      :current-time-label="formattedCurrentTime"
      :duration-label="formattedDuration"
      :volume="Number(volume)"
      :muted="muted"
      @mute="musicStore.toggleMute()"
      :volume-fill="volumeFill"
      @close="closeFullView"
      @play-at="playQueueAt"
      @toggle-play="togglePlay"
      @prev="prevTrack"
      @next="nextTrack"
      @shuffle="toggleShuffle"
      @repeat="musicStore.cycleRepeat()"
      @seek="userSeek"
      @volume="v => volume = v"
      :lyrics-open="lyricsOpen"
      @lyrics="lyricsOpen = !lyricsOpen"
      @lyrics-seek="seekTo"
    />
    <LyricsPanel
      :open="lyricsOpen && shouldShowPlayer && isMobile"
      :piece="currentMusicPiece"
      :position="progress"
      :duration="duration"
      :is-playing="isPlaying"
      :can-play="canPlay"
      :can-skip="canSkip"
      @close="setMobileLyrics(false)"
      @scrub="userSeek"
      @toggle-play="togglePlay"
      @prev="prevTrack"
      @next="nextTrack"
      @seek="seekTo"
    />
    <button
      v-if="showArrow && !isMobile && !queueOpen"
      type="button"
      class="collapse-toggle"
      :class="{ collapsed }"
      :aria-label="collapsed ? 'Show player' : 'Hide player'"
      :aria-expanded="collapsed ? 'false' : 'true'"
      @click="collapsed = !collapsed"
    >
      <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
        <path v-if="collapsed" d="m18 15-6-6-6 6" />
        <path v-else d="m6 9 6 6 6-6" />
      </svg>
    </button>

    <!-- With the player hidden, who's listening along still shows, beside the button that brings it back -->
    <ListenersPill v-if="shouldShowPlayer && !isMobile && collapsed && !queueOpen" class="collapsed-listeners" variant="chip" />

    <div class="bottom-player" :class="{ collapsed, 'queue-open': queueOpen }" v-if="shouldShowPlayer && !isMobile" :inert="queueOpen">
      <div class="now-playing-info">
        <!-- The cover and the title both open the queue; only the title is a tab stop, so keyboard users meet it once -->
        <button type="button" class="cover-btn" tabindex="-1" aria-hidden="true" :disabled="!canOpenQueue" @click="setQueueOpen(true)">
          <img v-if="currentMusicPiece?.cover" class="song-cover" :src="currentMusicPiece.cover" alt="" loading="lazy" decoding="async" />
          <span v-else class="song-cover cover-empty">
            <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
              <path d="M9 18V5l12-2v13" /><circle cx="6" cy="18" r="3" /><circle cx="18" cy="16" r="3" />
            </svg>
          </span>
        </button>
        <div class="song-details">
          <button
            ref="queueBtnRef"
            type="button"
            class="title-btn"
            :disabled="!canOpenQueue"
            aria-haspopup="dialog"
            :aria-expanded="queueOpen ? 'true' : 'false'"
            :aria-label="`Show queue: ${currentMusicPiece?.title || 'No song playing'}`"
            @click="setQueueOpen(true)"
          >
            <span class="song-title">{{ currentMusicPiece?.title || 'No song playing' }}</span>
            <svg class="title-chev" width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="m18 15-6-6-6 6" /></svg>
          </button>
          <p v-if="currentMusicPiece?.artist || uploader" class="song-artist">
            <router-link
              v-if="currentMusicPiece.artist && currentMusicPiece.artistId"
              class="artist-name artist-link"
              :to="{ name: 'Artist', params: { artistId: currentMusicPiece.artistId } }"
            >{{ currentMusicPiece.artist }}</router-link>
            <span v-else-if="currentMusicPiece.artist" class="artist-name">{{ currentMusicPiece.artist }}</span>
            <template v-if="uploader">
              <span v-if="currentMusicPiece.artist" aria-hidden="true">·</span>
              <router-link
                class="uploader"
                :to="{ name: 'Profile', params: { username: uploader.username } }"
                :aria-label="`Uploaded by ${uploader.username}`"
                :title="`Uploaded by ${uploader.username}`"
              >
                <img v-if="uploader.pfpUrl" class="uploader-pfp" :src="resolveCoverURL(uploader.pfpUrl)" alt="" loading="lazy" decoding="async" />
                <span v-else class="uploader-pfp uploader-initial" aria-hidden="true">{{ uploader.username.charAt(0).toUpperCase() }}</span>
                <span class="uploader-name">{{ uploader.username }}</span>
              </router-link>
            </template>
          </p>
        </div>
        <ListenersPill class="song-listeners" variant="bar" />
      </div>

      <div class="controls">
        <button type="button" class="icon-btn" :disabled="!canSkip" aria-label="Previous" @click="prevTrack">
          <svg width="20" height="20" viewBox="0 0 24 24" fill="currentColor" aria-hidden="true">
            <path d="M6 5h2v14H6zM19 5.5v13a.5.5 0 0 1-.77.42L9 12.42a.5.5 0 0 1 0-.84l9.23-6.5a.5.5 0 0 1 .77.42z" />
          </svg>
        </button>
        <button type="button" class="play" :disabled="!canPlay" :aria-label="isPlaying ? 'Pause' : 'Play'" @click="togglePlay">
          <svg v-if="!isPlaying" width="16" height="16" viewBox="0 0 14 14" aria-hidden="true"><path d="M3 1.5v11l9-5.5z" fill="currentColor" /></svg>
          <svg v-else width="16" height="16" viewBox="0 0 14 14" aria-hidden="true"><path d="M3 1.5h3v11H3zM8 1.5h3v11H8z" fill="currentColor" /></svg>
        </button>
        <button type="button" class="icon-btn" :disabled="!canSkip" aria-label="Next" @click="nextTrack">
          <svg width="20" height="20" viewBox="0 0 24 24" fill="currentColor" aria-hidden="true">
            <path d="M16 5h2v14h-2zM5 5.5v13a.5.5 0 0 0 .77.42L15 12.42a.5.5 0 0 0 0-.84L5.77 5.08A.5.5 0 0 0 5 5.5z" />
          </svg>
        </button>
      </div>

      <div class="right-side">
        <button
          type="button"
          class="icon-btn toggle"
          :class="{ active: lyricsOpen }"
          :disabled="!currentMusicPiece?.uuid"
          aria-label="Lyrics"
          title="Lyrics"
          :aria-pressed="lyricsOpen ? 'true' : 'false'"
          @click="openLyrics"
        >
          <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="m11 7.601-5.994 8.19a1 1 0 0 0 .1 1.298l.817.818a1 1 0 0 0 1.314.087L15.09 12" /><path d="M16.5 21.174C15.5 20.5 14.372 20 13 20c-2.058 0-3.928 2.356-6 2-2.072-.356-2.775-3.369-1.5-4.5" /><circle cx="16" cy="7" r="5" /></svg>
        </button>
        <button type="button" class="icon-btn toggle" :class="{ active: shuffleOn }" :disabled="!canShuffle" aria-label="Shuffle" :aria-pressed="shuffleOn ? 'true' : 'false'" @click="toggleShuffle">
          <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
            <path d="m18 14 4 4-4 4" /><path d="m18 2 4 4-4 4" />
            <path d="M2 18h1.97a4 4 0 0 0 3.3-1.7l5.46-8.6a4 4 0 0 1 3.3-1.7H22" />
            <path d="M2 6h1.97a4 4 0 0 1 3.3 1.7l.47.73M22 18h-5.97a4 4 0 0 1-3.3-1.7l-.47-.73" />
          </svg>
        </button>
        <button
          type="button"
          class="icon-btn toggle"
          :class="{ active: repeatMode !== 'OFF' }"
          :disabled="!canPlay"
          :aria-label="REPEAT_LABELS[repeatMode]"
          :title="REPEAT_LABELS[repeatMode]"
          @click="musicStore.cycleRepeat()"
        >
          <svg v-if="repeatMode === 'PIECE'" width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
            <path d="m17 2 4 4-4 4" /><path d="M3 11v-1a4 4 0 0 1 4-4h14" />
            <path d="m7 22-4-4 4-4" /><path d="M21 13v1a4 4 0 0 1-4 4H3" /><path d="M11 10h1v4" />
          </svg>
          <svg v-else-if="repeatMode === 'PLAYLIST'" width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
            <path d="m17 2 4 4-4 4" /><path d="M3 11v-1a4 4 0 0 1 4-4h14" />
            <path d="m7 22-4-4 4-4" /><path d="M21 13v1a4 4 0 0 1-4 4H3" />
          </svg>
          <svg v-else width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
            <path d="m17 2 4 4-4 4" /><path d="M3 11v-1a4 4 0 0 1 4-4h14" />
            <path d="m7 22-4-4 4-4" /><path d="M21 13v1a4 4 0 0 1-4 4H3" /><path d="m3 3 18 18" />
          </svg>
        </button>
        <div class="volume">
          <button type="button" class="icon-btn" :aria-label="muted ? 'Unmute' : 'Mute'" :title="muted ? 'Unmute' : 'Mute'" :aria-pressed="muted ? 'true' : 'false'" @click="musicStore.toggleMute()">
            <svg class="volume-icon" width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
              <path d="M11 4.7a.7.7 0 0 0-1.2-.5L6.4 7.6A1.4 1.4 0 0 1 5.4 8H3a1 1 0 0 0-1 1v6a1 1 0 0 0 1 1h2.4a1.4 1.4 0 0 1 1 .4l3.4 3.4a.7.7 0 0 0 1.2-.5z" />
              <template v-if="muted"><path d="m22 9-6 6" /><path d="m16 9 6 6" /></template>
              <template v-else><path d="M16 9a5 5 0 0 1 0 6" /><path d="M19.4 18.4a9 9 0 0 0 0-12.8" /></template>
            </svg>
          </button>
          <input class="slider" type="range" min="0" max="1" step="0.01" v-model="volume" aria-label="Volume" :style="{ '--fill': volumeFill }" />
        </div>
      </div>
    </div>

    <audio ref="audioRef" :src="currentMusicPiece?.mp3File || undefined" preload="metadata" controls @loadedmetadata="onLoadedMetadata" @timeupdate="onTimeUpdate" @ended="onTrackEnd" @error="onAudioError" @seeking="onSeeking" @playing="onPlaying" @pause="nowPlaying.schedule()" @seeked="nowPlaying.schedule()" style="width:0; height:0; opacity:0;"></audio>

    <div class="progress-bar-container" :class="{ collapsed, 'queue-open': queueOpen }" v-if="shouldShowPlayer && !isMobile" :inert="queueOpen">
      <span class="time">{{ formattedCurrentTime }}</span>
      <input
        class="slider"
        type="range"
        min="0"
        :max="Math.floor(duration)"
        step="any"
        :value="progress"
        :disabled="!canPlay" aria-label="Seek"
        :aria-valuetext="`${formattedCurrentTime} of ${formattedDuration}`"
        :style="{ '--fill': progressFill }"
        @input="e => userSeek(parseFloat(e.target.value))"
      />
      <span class="time">{{ formattedDuration }}</span>
    </div>
  </div>
</template>

<script setup>
import { computed, watch, watchEffect, nextTick, onBeforeUnmount, ref } from 'vue'
import { useMusicStore } from '@/stores/music.js'
import { useUserStore } from '@/stores/user.js'
import { useListenAlongStore } from '@/stores/listenAlong.js'
import { resolveCoverURL } from '@/utils/display.js'
import { nowPlayingReporter } from '@/utils/playback.js'
import MobilePlayer from '@/components/MobilePlayer.vue'
import QueueView from '@/components/QueueView.vue'
import LyricsPanel from '@/components/LyricsPanel.vue'
import ListenersPill from '@/components/ListenersPill.vue'
import { glide } from '@/utils/glide.js'

const userStore = useUserStore()
const musicStore = useMusicStore()

const collapsed = ref(false)

// Desktop queue (QueueView.vue): opened from the song in the bar, it takes the whole window and the bar steps aside
const queueOpen = ref(false)
const queueBtnRef = ref(null)
const canOpenQueue = computed(() => Boolean(musicStore.currentMusicPiece?.uuid))

async function setQueueOpen(value) {
  if (value && !canOpenQueue.value) return
  queueOpen.value = value
  document.body.classList.toggle('player-sheet-open', value)
  if (value) return
  await nextTick()
  queueBtnRef.value?.focus({ preventScroll: true })
}

function playQueueAt(index) {
  musicStore.playAt(index)
  musicStore.saveLastPlayback()
}

// At 720px and below the player is a mini player that opens a full-screen one (MobilePlayer.vue), with no collapse
const MOBILE_QUERY = '(max-width: 720px)'
const mobileQuery = window.matchMedia?.(MOBILE_QUERY) ?? null
const isMobile = ref(mobileQuery?.matches ?? false)
const onMobileChange = e => { isMobile.value = e.matches }
mobileQuery?.addEventListener?.('change', onMobileChange)

// Tells the page how much room to leave under its footer (aux_styles.css)
watchEffect(() => {
  const root = document.documentElement.classList
  const isCollapsed = collapsed.value && !isMobile.value
  root.toggle('player-open', !isCollapsed)
  root.toggle('player-collapsed', isCollapsed)
})
// The queue is desktop only; the mobile player has its own full-screen view. It also closes if the song goes away
watch([isMobile, canOpenQueue], ([mobile, canOpen]) => { if (queueOpen.value && (mobile || !canOpen)) setQueueOpen(false) })
// Lyrics left open across a resize stay full screen: in the queue view on desktop, over the open player on a phone
watch(isMobile, async (mobile) => {
  if (!lyricsOpen.value) return
  if (!mobile && !queueOpen.value) return setQueueOpen(true)
  await nextTick()
  if (mobile) mobilePlayer.value?.setOpen(true)
})
onBeforeUnmount(() => {
  releaseAudio(audioRef.value)
  nowPlaying.cancel()
  if (queueOpen.value) document.body.classList.remove('player-sheet-open')
  mobileQuery?.removeEventListener?.('change', onMobileChange)
  document.documentElement.classList.remove('player-open', 'player-collapsed')
})
const duration = ref(0)
const audioRef = ref(null)

// One <audio> element for the life of the player, never swapped. A removed element isn't reliably stopped on iPhone: it
// keeps playing with nothing left that can pause it, and its leftover handlers still skip songs and reload the current one.
// Between songs, and when the player goes away, the element is stopped and emptied instead
const hasSource = (audio) => Boolean(audio?.getAttribute('src'))
function releaseAudio(audio) {
  if (!audio) return
  audio.pause()
  audio.removeAttribute('src')
  audio.load()
}

// Lyrics, from the button next to shuffle. On desktop they open full screen in the queue view (cover on the left,
// lyrics on the right, over the cover's color); its lyrics button switches back to the queue. On phones they cover
// the mobile player. A clicked line seeks there and plays
const lyricsOpen = ref(false)

function openLyrics() {
  lyricsOpen.value = true
  setQueueOpen(true)
}

// On a phone the cover glides between the player's big cover and the small one at the top of the lyrics. Closing
// lyrics always lands on the full player with the cover in front, even when they were opened without it (lyrics left
// open on desktop, then the window narrowed): then the player slides up instead
const mobilePlayer = ref(null)

async function setMobileLyrics(value) {
  const sheetOpen = mobilePlayer.value?.isOpen() ?? false
  const from = document.querySelector(value ? '.sheet .sheet-cover' : '.lyrics.page .art')?.getBoundingClientRect()
  if (!value && !sheetOpen) mobilePlayer.value?.setOpen(true)
  lyricsOpen.value = value
  await nextTick()
  if (sheetOpen) glide(document.querySelector(value ? '.lyrics.page .art' : '.sheet .sheet-cover'), from)
}

function closeFullView() {
  lyricsOpen.value = false
  setQueueOpen(false)
}

const listenAlong = useListenAlongStore()

// Moving the song yourself (the slider, a lyric line) leaves Listen Along: otherwise the next `listen-along` event would pull you
// back to where your friend is
function userSeek(seconds) {
  if (listenAlong.friend) listenAlong.stop()
  progress.value = seconds
}

function seekTo(seconds) {
  userSeek(seconds)
  if (!isPlaying.value) togglePlay()
}

// Tells friends what's playing (PUT /api/users/me/now-playing) on start, pause, resume and after a seek, from the
// audio element itself so it matches what's heard. Not from /stream: streams are fetched ahead of time
const nowPlaying = nowPlayingReporter(() => {
  const audio = audioRef.value
  if (!audio || !userStore.loggedIn) return null
  return { musicPieceId: currentMusicPiece.value?.uuid, positionSeconds: audio.currentTime, isPlaying: !audio.paused && !audio.ended }
})
const progress  = computed({
    get: () => musicStore.position,
    set: v  => { musicStore.position = v }
})

const showArrow = computed(() => musicStore.forceShowPlayerActive || musicStore.currentMusicPiece !== null)
const shouldShowPlayer = showArrow

const currentMusicPiece = computed(() => musicStore.currentMusicPiece)
const uploader = computed(() => currentMusicPiece.value?.uploader ?? null)
// A restored song has no audio yet, but Play can fetch it
const canPlay = computed(() => Boolean(currentMusicPiece.value?.mp3File || (currentMusicPiece.value?.uuid && musicStore.playlist.length)))
const canSkip = computed(() => canPlay.value && musicStore.playlist.length > 0)
const canShuffle = computed(() => canSkip.value && Boolean(musicStore.currentPlaylistUUID))
// "Go to playlist" needs the owner's username for the route; the name is only shown when known
const playlistLink = computed(() => {
  const info = musicStore.playlistInfo
  const playlistId = musicStore.currentPlaylistUUID
  if (!playlistId || info?.playlistId !== playlistId || !info.ownerUsername) return null
  return { to: { name: 'Playlist', params: { username: info.ownerUsername, id: playlistId } }, name: info.name }
})
const isPlaying = computed(() => musicStore.isPlaying)
const shuffleOn = computed(() => musicStore.shuffleOn)
const repeatMode = computed(() => musicStore.repeatMode)
const REPEAT_LABELS = { OFF: 'Repeat: off', PLAYLIST: 'Repeat: playlist', PIECE: 'Repeat: this song' }
const volume = computed({
  get: () => musicStore.volume,
  set: val => (musicStore.volume = val)
})

const saveLastPlayback = musicStore.saveLastPlayback

watch(isPlaying, playing => {
  const audio = audioRef.value
  if (!audio) return
  if (playing) {
    if (!hasSource(audio)) return
    audio.play().catch(onPlayBlocked)
  } else {
    audio.pause()
  }
}, { immediate: true })

watch(volume, v => {
  const audio = audioRef.value
  if (audio) audio.volume = v
}, { immediate: true })

const progressFill = computed(() => (duration.value ? `${Math.min(100, (progress.value / duration.value) * 100)}%` : '0%'))
const volumeFill = computed(() => `${volume.value * 100}%`)
const muted = computed(() => Number(volume.value) === 0)

const formattedDuration = computed(() => {
  const m = Math.floor(duration.value / 60)
  const s = String(Math.floor(duration.value % 60)).padStart(2, '0')
  return `${m}:${s}`
})
const formattedCurrentTime = computed(() => {
  const m = Math.floor(progress.value / 60)
  const s = String(Math.floor(progress.value % 60)).padStart(2, '0')
  return `${m}:${s}`
})

watch(progress, val => {
  const audio = audioRef.value
  if (audio && Math.abs(audio.currentTime - val) > 0.5) {
    audio.currentTime = val
  }
})

watch(
  () => currentMusicPiece.value?.mp3File,
  async newUrl => {
    if (!newUrl) return releaseAudio(audioRef.value)
    if (!audioRef.value) return
    await nextTick()
    if (!audioRef.value) return
    audioRef.value.load()
    audioRef.value.volume = volume.value
    if (isPlaying.value) {
      audioRef.value.play().catch(onPlayBlocked)
    }
  },
  { immediate: false }
)

watch(
  () => musicStore.forceShowPlayerActive,
  async (nowVisible) => {
    if (nowVisible && hasSource(audioRef.value)) {
      await nextTick()
      audioRef.value.load()
      audioRef.value.currentTime = musicStore.position
    }
  }
)

watch(() => musicStore.position,
  async (newPos) => {
  const audio = audioRef.value
    if (!audio || isPlaying.value) return
    await nextTick()
    audio.currentTime = newPos
})

async function onLoadedMetadata() {
  const audio = audioRef.value
  duration.value = audio.duration
  musicStore.duration = audio.duration
  lastTime = null
  // Listen Along asks where the friend is now, not where they were when the song was picked
  const target = musicStore.seekClock?.() ?? musicStore.seekOnLoad ?? musicStore.position
  musicStore.seekOnLoad = null

  if (target > 0 && target < duration.value) {
    musicStore.position = target
    audio.currentTime = target
  } else {
    musicStore.position = 0
    audio.currentTime = 0
  }

  audio.volume = volume.value
  if (isPlaying.value) {
    audio.play().catch(onPlayBlocked)
  }
}

// Playback can begin a while after the metadata arrives. Listen Along catches up to the friend once, as it starts
const START_DRIFT_SECONDS = 1
function onPlaying() {
  nowPlaying.schedule()
  const audio = audioRef.value
  const clock = musicStore.seekClock
  if (!audio || !clock) return
  musicStore.seekClock = null
  const target = clock()
  if (target < audio.duration && Math.abs(audio.currentTime - target) > START_DRIFT_SECONDS) {
    audio.currentTime = target
    musicStore.position = target
  }
}

function onTrackEnd() {
  if (!audioRef.value) return
  lastTime = null
  if (musicStore.repeatMode === 'PIECE') {
    musicStore.startRepeat()
    progress.value = 0
    audioRef.value.play().catch(onPlayBlocked)
  } else {
    musicStore.finishListening()
    nextTrack()
  }
}

const PREFETCH_BEFORE_END = 20
// Steps between timeupdate events are about a quarter second; anything bigger is a seek, not listening
const MAX_LISTEN_STEP = 1.5
let lastTime = null

function onTimeUpdate() {
  const audio = audioRef.value
  // A timeupdate that was already queued when a seek began (a clicked lyric line, the slider) still carries the old
  // time: taking it would write it back as `progress` and send the audio back to where it was
  if (!audio || audio.seeking || musicStore.seekOnLoad !== null) return
  if (lastTime !== null) {
    const step = audio.currentTime - lastTime
    if (step > 0 && step < MAX_LISTEN_STEP) musicStore.recordListening(step)
  }
  lastTime = audio.currentTime
  progress.value = audio.currentTime
  if (audio.duration - audio.currentTime < PREFETCH_BEFORE_END) musicStore.prefetchNext()
}

// The browser refused to start audio (no click yet, for example after a reload): show Play instead of a stuck Pause
function onPlayBlocked(err) {
  if (err?.name === 'NotAllowedError') musicStore.isPlaying = false
}

function onSeeking() {
  lastTime = null
}

function onAudioError() {
  // An emptied element between songs isn't a song that failed
  if (!hasSource(audioRef.value)) return
  musicStore.recoverStream()
}

function togglePlay() {
  if (!canPlay.value) return
  if (!currentMusicPiece.value?.mp3File) {
    musicStore.resume()
    return
  }
  if (!musicStore.isEmpty()) {
    musicStore.isPlaying = !musicStore.isPlaying
    const currentUser = userStore.userData?.username
    if (currentUser === null || currentUser === undefined) {
      return
    }
    if (!musicStore.isPlaying) {
      saveLastPlayback(currentUser)
    }
  }
}

function toggleShuffle() {
  musicStore.toggleShuffle()
}


function prevTrack() {
  const currentUser = userStore.userData?.username
  musicStore.moveBackward()
  musicStore.saveLastPlayback(currentUser)
}

function nextTrack() {
  const currentUser = userStore.userData?.username
  musicStore.moveForward()
  musicStore.saveLastPlayback(currentUser)
}
</script>

<style scoped>
button:disabled, input:disabled { cursor: not-allowed; opacity: 0.4; }
.bottom-player,
.progress-bar-container { position: fixed; left: 0; right: 0; background: var(--surface-alt); color: var(--ink); font-family: var(--font-sans); transition: transform var(--dur-med) var(--ease); }
.bottom-player { bottom: 32px; z-index: 100; display: flex; align-items: center; justify-content: space-between; gap: var(--space-4); padding: var(--space-3) var(--page-gutter) var(--space-1); border-top: 1px solid var(--line); }
.bottom-player.collapsed { transform: translateY(calc(100% + 32px)); }
.progress-bar-container { bottom: 0; z-index: 99; height: 32px; display: flex; align-items: center; gap: var(--space-3); padding: 0 var(--page-gutter); }
.progress-bar-container.collapsed { transform: translateY(100%); }
/* While the queue is open it has all of these controls, so the bar drops away underneath it */
.bottom-player.queue-open { transform: translateY(calc(100% + 32px)); transition: transform var(--dur-med) var(--ease), visibility 0s linear var(--dur-med); visibility: hidden; }
.progress-bar-container.queue-open { transform: translateY(100%); transition: transform var(--dur-med) var(--ease), visibility 0s linear var(--dur-med); visibility: hidden; }
.time { font: 500 12px/16px var(--font-sans); color: var(--ink-muted); font-variant-numeric: tabular-nums; min-width: 32px; }
.time:last-child { text-align: right; }

.collapse-toggle { position: fixed; right: var(--page-gutter); bottom: 108px; z-index: 101; display: grid; place-items: center; width: 36px; height: 36px; padding: 0; border-radius: var(--radius-pill); border: 1px solid var(--line-strong); background: var(--surface); color: var(--ink-muted); cursor: pointer; }
.collapse-toggle:hover { color: var(--ink); background: var(--surface-alt); }
.collapse-toggle.collapsed { bottom: var(--space-4); }

/* Stops short of the play controls, which are centered on top of the bar */
.now-playing-info { align-items: center; container: player-song / inline-size; display: flex; flex: 1; gap: var(--space-3); max-width: calc(50% - 80px); min-width: 0; }
.song-listeners { flex: 0 1 auto; }
/* The song keeps its room; the listeners pill is what shortens */
.now-playing-info:has(.song-listeners) .song-details { flex: none; max-width: 36%; }
/* Short on room, the pill is only faces (ListenersPill.vue), so the song can have the rest */
@container player-song (max-width: 480px) {
  .now-playing-info:has(.song-listeners) .song-details { flex: 0 1 auto; max-width: none; }
  .song-listeners { flex: none; }
}
.collapsed-listeners { bottom: var(--space-4); max-width: min(360px, 60vw); position: fixed; right: calc(var(--page-gutter) + 36px + var(--space-3)); z-index: 101; }
.song-cover { width: 48px; height: 48px; flex: none; border-radius: var(--radius-sm); object-fit: cover; background: var(--surface); display: block; }
.cover-empty { display: grid; place-items: center; color: var(--ink-muted); border: 1px solid var(--line); }
.song-details { flex: 0 1 auto; min-width: 0; }
.song-title { margin: 0; font: 600 15px/22px var(--font-sans); overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.cover-btn { background: none; border: 0; border-radius: var(--radius-sm); cursor: pointer; flex: none; padding: 0; }
.cover-btn:disabled, .title-btn:disabled { cursor: default; }
.title-btn { align-items: center; background: none; border: 0; border-radius: var(--radius-sm); color: inherit; cursor: pointer; display: flex; gap: var(--space-1); max-width: 100%; min-width: 0; padding: 0; text-align: left; }
.title-btn:hover:not(:disabled) .song-title { text-decoration: underline; }
.title-chev { color: var(--ink-muted); flex: none; }
.title-btn:disabled .title-chev { display: none; }
.song-artist { align-items: center; color: var(--ink-muted); display: flex; font: 500 14px/20px var(--font-sans); gap: var(--space-2); margin: 0; min-width: 0; white-space: nowrap; }
.artist-name { min-width: 0; overflow: hidden; text-overflow: ellipsis; }
.artist-link { color: inherit; text-decoration: none; }
.artist-link:hover { color: var(--link); text-decoration: underline; }
.uploader { align-items: center; color: inherit; display: inline-flex; flex: none; gap: var(--space-1); max-width: 20ch; text-decoration: none; }
.uploader:hover { color: var(--link); text-decoration: underline; }
.uploader-pfp { border-radius: var(--radius-pill); flex: none; height: 16px; object-fit: cover; width: 16px; }
.uploader-initial { background: var(--primary); color: var(--on-primary); display: grid; font: 700 10px/1 var(--font-sans); place-items: center; }
.uploader-name { overflow: hidden; text-overflow: ellipsis; }

.controls { position: absolute; left: 50%; transform: translateX(-50%); display: flex; align-items: center; gap: var(--space-4); }
.icon-btn { position: relative; display: grid; place-items: center; width: 36px; height: 36px; padding: 0; border: 0; border-radius: var(--radius-pill); background: none; color: var(--ink-muted); cursor: pointer; }
.icon-btn:hover { color: var(--ink); background: var(--surface); }
.play { display: grid; place-items: center; width: 44px; height: 44px; padding: 0; border: 0; border-radius: var(--radius-pill); background: var(--primary); color: var(--on-primary); cursor: pointer; }
.play:hover { background: var(--purple-hover); }

.right-side { display: flex; align-items: center; justify-content: flex-end; gap: var(--space-2); flex: 1; }
.toggle.active { color: var(--link); }
.toggle.active::after { content: ''; position: absolute; bottom: 2px; width: 4px; height: 4px; border-radius: var(--radius-pill); background: currentColor; }
.volume { display: flex; align-items: center; gap: var(--space-2); margin-left: var(--space-2); color: var(--ink-muted); }
.volume .slider { width: 100px; }

.slider { -webkit-appearance: none; appearance: none; flex: 1; height: 16px; margin: 0; background: transparent; cursor: pointer; }
.slider::-webkit-slider-runnable-track { height: 4px; border-radius: var(--radius-pill); background: linear-gradient(to right, var(--purple) var(--fill, 0%), var(--line) var(--fill, 0%)); }
.slider::-moz-range-track { height: 4px; border-radius: var(--radius-pill); background: var(--line); }
.slider::-moz-range-progress { height: 4px; border-radius: var(--radius-pill); background: var(--purple); }
.slider::-webkit-slider-thumb { -webkit-appearance: none; width: 12px; height: 12px; margin-top: -4px; border-radius: var(--radius-pill); background: var(--purple); border: 0; }
.slider::-moz-range-thumb { width: 12px; height: 12px; border-radius: var(--radius-pill); background: var(--purple); border: 0; }

/* A narrow window has no room for the volume slider between the controls and the edge; mute stays */
@media (max-width: 900px) {
  .volume .slider { display: none; }
  .right-side { gap: 0; }
}

.bottom-player :focus-visible,
.progress-bar-container :focus-visible,
.collapse-toggle:focus-visible { outline: 2px solid var(--focus-ring); outline-offset: 2px; }
</style>
