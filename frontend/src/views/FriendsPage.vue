<template>
  <div class="aux-page with-player">
    <AppHeader />
    <main class="wrap">
      <div class="inner">
        <header class="head">
          <h1>Friends</h1>
          <p class="meta">{{ countText }}</p>
        </header>

        <div v-if="along.friend" class="along-bar" role="status">
          <img v-if="along.friend.pfpUrl" class="av small" :src="resolveCoverURL(along.friend.pfpUrl)" alt="" />
          <span v-else class="av small" aria-hidden="true">{{ initial(along.friend) }}</span>
          <div class="along-text">
            <span class="along-title">Listening Along with {{ along.friend.username }}</span>
            <span class="along-sub">
              <template v-if="along.friend.nowPlaying">
                {{ along.friend.nowPlaying.musicPiece.name }}<template v-if="artistName(along.friend.nowPlaying)"> · {{ artistName(along.friend.nowPlaying) }}</template>
              </template>
              <template v-else>{{ along.friend.username }} paused. You'll pick up when they play again.</template>
            </span>
          </div>
          <button type="button" class="btn secondary small" :aria-label="`Stop Listening Along with ${along.friend.username}`" @click="along.stop()">Stop</button>
        </div>

        <EmptyState v-if="list.error && !list.items.length" tone="error" icon="users" :title="list.error" text="Check your connection, then try again.">
          <button type="button" class="btn secondary" @click="load()">Try again</button>
        </EmptyState>
        <EmptyState v-else-if="list.loading && !list.items.length" tone="loading" icon="users" title="Loading your friends…" />
        <EmptyState
          v-else-if="!list.items.length"
          icon="users"
          title="No friends yet"
          text="Friends are people you follow who follow you back. Follow people from their profiles, and they show up here once they follow you too."
        >
          <router-link class="btn primary" :to="{ name: 'Explore' }">Find people</router-link>
        </EmptyState>

        <template v-else>
          <ol class="friends" aria-label="Your friends">
            <li v-for="friend in rows" :key="friend.userId" class="fr" :class="{ along: isAlong(friend) }">
              <router-link class="av-wrap" :to="profileRoute(friend)" tabindex="-1" aria-hidden="true">
                <img v-if="friend.pfpUrl" class="av" :src="resolveCoverURL(friend.pfpUrl)" alt="" loading="lazy" />
                <span v-else class="av">{{ initial(friend) }}</span>
                <span v-if="friend.isOnline" class="dot"></span>
              </router-link>

              <div class="who">
                <router-link class="name" :to="profileRoute(friend)">{{ friend.username }}</router-link>
                <p class="status" :class="{ live: friend.nowPlaying }">
                  <span v-if="friend.nowPlaying" class="eq" aria-hidden="true"><i></i><i></i><i></i></span>
                  <span>{{ friendStatus(friend, now) }}</span>
                  <span v-if="friend.isOnline && friend.nowPlaying" class="sr-only">, online</span>
                </p>
              </div>

              <div v-if="songOf(friend)" class="song">
                <button
                  type="button"
                  class="cover-btn"
                  :class="{ on: isCurrent(songOf(friend)) }"
                  :aria-label="`${isPlaying(songOf(friend)) ? 'Pause' : 'Play'} ${songOf(friend).name}${songOf(friend).artistSummary?.artistName ? ` by ${songOf(friend).artistSummary.artistName}` : ''}`"
                  @click="onPlay(songOf(friend))"
                >
                  <img v-if="songOf(friend).coverUrl" class="cover" :src="resolveCoverURL(songOf(friend).coverUrl)" alt="" loading="lazy" />
                  <span v-else class="cover cover-empty">
                    <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M9 18V5l12-2v13" /><circle cx="6" cy="18" r="3" /><circle cx="18" cy="16" r="3" /></svg>
                  </span>
                  <span class="cover-play" aria-hidden="true">
                    <svg v-if="isPlaying(songOf(friend))" viewBox="0 0 14 14"><path d="M3 1.5h3v11H3zM8 1.5h3v11H8z" /></svg>
                    <svg v-else viewBox="0 0 14 14"><path d="M3 1.5v11l9-5.5z" /></svg>
                  </span>
                </button>
                <span class="song-text">
                  <router-link class="ti" :class="{ on: isCurrent(songOf(friend)) }" :to="{ name: 'Piece', params: { musicPieceId: songOf(friend).musicPieceId } }" :title="songOf(friend).name">
                    {{ songOf(friend).name }}
                  </router-link>
                  <router-link
                    v-if="songOf(friend).artistSummary?.artistId"
                    class="ar"
                    :to="{ name: 'Artist', params: { artistId: songOf(friend).artistSummary.artistId } }"
                  >{{ songOf(friend).artistSummary.artistName }}</router-link>
                </span>
              </div>
              <div v-else class="song" aria-hidden="true"></div>

              <div class="act">
                <button
                  v-if="friend.nowPlaying && !isAlong(friend)"
                  type="button"
                  class="btn secondary small"
                  :aria-label="`Listen Along with ${friend.username}`"
                  @click="along.start(friend, list.offset)"
                >Listen Along</button>
              </div>
            </li>
          </ol>
          <button v-if="list.items.length < list.total" type="button" class="btn secondary more" :disabled="list.loadingMore" @click="loadMore()">
            {{ list.loadingMore ? 'Loading…' : 'Show more' }}
          </button>
        </template>
      </div>
    </main>
    <AppFooter />
  </div>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import AppHeader from '@/components/AppHeader.vue'
import AppFooter from '@/components/AppFooter.vue'
import EmptyState from '@/components/EmptyState.vue'
import { resolveCoverURL } from '@/utils/display.js'
import { FRIENDS_PAGE, REFRESH_MS, clockOffset, fetchFriends, fetchFriendsUpTo, friendStatus, uniqueFriends } from '@/utils/friends.js'
import { useListenAlongStore } from '@/stores/listenAlong.js'
import { useMusicStore } from '@/stores/music.js'

// /friends: people you follow who follow you back (GET /api/users/me/friends), online ones first, then by their latest
// listen. Each row shows what they're playing now, or else the last song they played; the cover plays it. Listen Along
// follows a friend who's listening (stores/listenAlong.js). There's no friends event on the stream, so the list is
// asked for again every 30 seconds while the page is visible, and right away on coming back to the tab
const musicStore = useMusicStore()
const along = useListenAlongStore()

const list = reactive({ items: [], total: 0, offset: 0, loading: true, loadingMore: false, error: '' })
const now = ref(Date.now())

// The followed friend is checked more often than the list, so their row shows that
const rows = computed(() => list.items.map((friend) => (along.friend?.userId === friend.userId ? along.friend : friend)))
const countText = computed(() => {
  if (list.loading && !list.items.length) return 'Loading your friends…'
  if (!list.total) return 'People you follow who follow you back.'
  return list.total === 1 ? '1 friend' : `${list.total} friends`
})

let loadId = 0
async function load(count = Math.max(FRIENDS_PAGE, list.items.length)) {
  const id = ++loadId
  list.loading = true
  try {
    const response = await fetchFriendsUpTo(count)
    if (id !== loadId) return
    list.items = response.friends
    list.total = response.totalResults
    list.offset = clockOffset(response)
    list.error = ''
    now.value = Date.now()
  } catch (err) {
    if (err.sessionEnded || id !== loadId) return
    // A failed refresh keeps the list it had
    if (!list.items.length) list.error = "We couldn't load your friends"
  } finally {
    if (id === loadId) list.loading = false
  }
}

async function loadMore() {
  list.loadingMore = true
  const id = loadId
  try {
    const page = await fetchFriends({ offset: list.items.length })
    if (id !== loadId) return
    list.items = uniqueFriends([...list.items, ...(page?.friends ?? [])])
    list.total = page?.totalResults ?? list.total
  } catch {
    // The button stays, so it can be pressed again
  } finally {
    list.loadingMore = false
  }
}

function songOf(friend) {
  return (friend.nowPlaying ?? friend.lastPlayed)?.musicPiece ?? null
}

function artistName(listen) {
  return listen?.musicPiece?.artistSummary?.artistName ?? ''
}

function initial(friend) {
  return friend.username.charAt(0).toUpperCase()
}

function profileRoute(friend) {
  return { name: 'Profile', params: { username: friend.username } }
}

function isAlong(friend) {
  return along.friend?.userId === friend.userId
}

function isCurrent(piece) {
  return Boolean(piece?.musicPieceId) && musicStore.currentMusicPiece?.uuid === piece.musicPieceId
}

function isPlaying(piece) {
  return isCurrent(piece) && musicStore.isPlaying
}

// Like a track row: the song that's on pauses and resumes; any other starts. Playing a song yourself ends Listen Along
function onPlay(piece) {
  if (!isCurrent(piece)) {
    musicStore.playPieces([piece], 0)
    return
  }
  if (musicStore.isPlaying) musicStore.isPlaying = false
  else if (musicStore.currentMusicPiece?.mp3File) musicStore.isPlaying = true
  else musicStore.resume()
}

let timer = null
function onVisibility() {
  if (document.visibilityState === 'visible') load()
}

onMounted(() => {
  load()
  timer = setInterval(() => {
    if (document.visibilityState === 'visible') load()
  }, REFRESH_MS)
  document.addEventListener('visibilitychange', onVisibility)
})

onBeforeUnmount(() => {
  clearInterval(timer)
  document.removeEventListener('visibilitychange', onVisibility)
})
</script>

<style scoped>
.wrap { padding: var(--space-8) var(--page-gutter); width: 100%; }
.inner { margin: 0 auto; max-width: 960px; }
.head { margin-bottom: var(--space-6); }
h1 { font: 700 28px/34px var(--font-sans); margin: 0 0 var(--space-1); }
.meta { color: var(--ink-muted); font: 500 14px/20px var(--font-sans); margin: 0; }
.sr-only { clip: rect(0 0 0 0); height: 1px; overflow: hidden; position: absolute; white-space: nowrap; width: 1px; }
.btn.small { font-size: 14px; padding: 6px 12px; }

.along-bar { align-items: center; background: var(--surface-alt); border-radius: var(--radius-md); display: flex; flex-wrap: wrap; gap: var(--space-3); margin-bottom: var(--space-4); padding: var(--space-3) var(--space-4); }
.along-text { display: flex; flex: 1; flex-direction: column; min-width: 0; }
.along-title { font: 600 15px/22px var(--font-sans); }
.along-sub { color: var(--ink-muted); font: 500 14px/20px var(--font-sans); overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }

.friends { border-top: 1px solid var(--line); list-style: none; margin: 0; padding: 0; }
.fr { align-items: center; border-bottom: 1px solid var(--line); display: grid; gap: var(--space-4); grid-template-columns: 48px minmax(0, 1fr) minmax(0, 1.2fr) 140px; padding: var(--space-4) var(--space-3); transition: background var(--dur-fast) var(--ease); }
.fr.along { background: var(--purple-soft); }
.av-wrap { display: block; height: 48px; position: relative; text-decoration: none; width: 48px; }
.av { align-items: center; background: var(--primary); border-radius: var(--radius-pill); color: var(--on-primary); display: flex; font: 700 18px/1 var(--font-sans); height: 48px; justify-content: center; object-fit: cover; width: 48px; }
.av.small { flex: none; font-size: 14px; height: 36px; width: 36px; }
.dot { background: var(--link); border: 2px solid var(--surface); border-radius: var(--radius-pill); bottom: 0; height: 14px; position: absolute; right: 0; width: 14px; }
.fr.along .dot { border-color: var(--purple-soft); }
.who { min-width: 0; }
.name { color: var(--ink); display: block; font: 600 16px/24px var(--font-sans); overflow: hidden; text-decoration: none; text-overflow: ellipsis; white-space: nowrap; }
.name:hover { color: var(--link); text-decoration: underline; }
.status { align-items: center; color: var(--ink-muted); display: flex; font: 500 14px/20px var(--font-sans); gap: var(--space-2); margin: 0; min-width: 0; }
.status span { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.status.live { color: var(--link); font-weight: 600; }
.eq { align-items: flex-end; display: inline-flex; flex: none; gap: 2px; height: 12px; width: 14px; }
.eq i { animation: eq 900ms var(--ease) infinite alternate; background: currentColor; border-radius: 1px; display: block; height: 100%; transform-origin: bottom; width: 3px; }
.eq i:nth-child(2) { animation-delay: -300ms; }
.eq i:nth-child(3) { animation-delay: -600ms; }
@keyframes eq { from { transform: scaleY(0.3); } to { transform: scaleY(1); } }
@media (prefers-reduced-motion: reduce) { .eq i { animation: none; } }

.song { align-items: center; display: grid; gap: var(--space-3); grid-template-columns: 48px minmax(0, 1fr); min-width: 0; }
.cover-btn { background: none; border: 0; border-radius: var(--radius-sm); cursor: pointer; display: block; height: 48px; padding: 0; position: relative; width: 48px; }
.cover-btn:focus-visible { outline: 2px solid var(--focus-ring); outline-offset: 2px; }
.cover { background: var(--surface-alt); border-radius: var(--radius-sm); display: block; height: 48px; object-fit: cover; width: 48px; }
.cover-empty { align-items: center; color: var(--ink-muted); display: flex; justify-content: center; }
.cover-empty svg { fill: none; height: 18px; stroke: currentColor; stroke-linecap: round; stroke-linejoin: round; stroke-width: 2; width: 18px; }
.cover-play { align-items: center; background: var(--primary); border-radius: var(--radius-pill); color: var(--on-primary); display: flex; height: 28px; justify-content: center; left: 10px; opacity: 0; position: absolute; top: 10px; transition: opacity var(--dur-fast) var(--ease); width: 28px; }
.cover-play svg { fill: currentColor; height: 11px; width: 11px; }
.cover-btn:hover .cover-play, .cover-btn:focus-visible .cover-play, .cover-btn.on .cover-play { opacity: 1; }
.cover-btn:hover .cover-play { background: var(--purple-hover); }
.song-text { display: flex; flex-direction: column; min-width: 0; }
.ti { color: var(--ink); font: 600 15px/22px var(--font-sans); overflow: hidden; text-decoration: none; text-overflow: ellipsis; white-space: nowrap; }
.ti:hover { color: var(--link); text-decoration: underline; }
.ti.on { color: var(--link); }
.ar { color: var(--ink-muted); font: 500 14px/20px var(--font-sans); overflow: hidden; text-decoration: none; text-overflow: ellipsis; white-space: nowrap; }
.ar:hover { color: var(--link); text-decoration: underline; }
.act { display: flex; justify-content: flex-end; }
.more { display: flex; margin: var(--space-6) auto 0; }

@media (max-width: 720px) {
  .fr { align-items: start; gap: var(--space-3); grid-template-columns: 48px minmax(0, 1fr); padding: var(--space-4) 0; }
  .song, .act { grid-column: 2; }
  .act { justify-content: flex-start; }
  .act:empty { display: none; }
}
</style>
