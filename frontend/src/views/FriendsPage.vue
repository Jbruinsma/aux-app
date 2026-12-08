<template>
  <div class="aux-page with-player">
    <AppHeader />
    <main class="wrap">
      <div class="inner">
        <header class="head">
          <h1>Friends</h1>
          <p class="meta">{{ countText }}</p>
        </header>

        <FindPeople :friend-ids="list.items.map((friend) => friend.userId)" @followed="load()" />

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
          text="Friends are people you follow who follow you back. Search above to follow people, and they show up here once they follow you too."
        />

        <template v-else>
          <ol class="friends" aria-label="Your friends">
            <li v-for="friend in rows" :key="friend.userId" class="fr" :class="{ along: isAlong(friend) }">
              <router-link class="av-wrap" :to="profileRoute(friend)" tabindex="-1" aria-hidden="true">
                <img v-if="friend.pfpUrl" class="av" :src="resolveCoverURL(friend.pfpUrl)" alt="" loading="lazy" />
                <span v-else class="av">{{ initial(friend) }}</span>
                <span v-if="friend.isOnline" class="dot"></span>
              </router-link>

              <div class="body">
                <div class="line">
                  <router-link class="name" :to="profileRoute(friend)">{{ friend.username }}</router-link>
                  <span class="when" :class="{ live: friend.nowPlaying }">
                    <span v-if="friend.nowPlaying" class="eq" aria-hidden="true"><i></i><i></i><i></i></span>
                    <template v-else>{{ playedAway(lastActiveAt(friend), now) }}</template>
                  </span>
                </div>
                <span class="sr-only status">{{ friendStatus(friend, now) }}</span>

                <template v-if="songOf(friend)">
                  <p class="track">
                    <router-link class="ti" :class="{ on: isCurrent(songOf(friend)) }" :to="{ name: 'Piece', params: { musicPieceId: songOf(friend).musicPieceId } }" :title="songOf(friend).name">{{ songOf(friend).name }}</router-link>
                    <span v-if="songOf(friend).artistSummary?.artistId" class="dot-sep" aria-hidden="true">•</span>
                    <router-link
                      v-if="songOf(friend).artistSummary?.artistId"
                      class="ar"
                      :to="{ name: 'Artist', params: { artistId: songOf(friend).artistSummary.artistId } }"
                    >{{ songOf(friend).artistSummary.artistName }}</router-link>
                  </p>
                  <p v-if="songOf(friend).album?.albumName || friend.nowPlaying" class="ctx">
                    <svg class="ctx-icon" viewBox="0 0 24 24" aria-hidden="true"><path d="M9 18V5l12-2v13" /><circle cx="6" cy="18" r="3" /><circle cx="18" cy="16" r="3" /></svg>
                    <span class="ctx-text">{{ songOf(friend).album?.albumName || 'Listening Now' }}</span>
                  </p>
                </template>
                <p v-else class="track none">No plays yet</p>
                <div v-if="isAlong(friend)" class="act">
                  <span class="badge">You're Listening Along</span>
                </div>
                <div v-else-if="along.isListeningToYou(friend)" class="act">
                  <span class="badge">Listening Along with You</span>
                </div>
                <div v-else-if="friend.nowPlaying" class="act">
                  <button
                    type="button"
                    class="btn secondary small"
                    :aria-label="`Listen Along with ${friend.username}`"
                    @click="along.start(friend, list.offset)"
                  >Listen Along</button>
                </div>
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
import FindPeople from '@/components/FindPeople.vue'
import { resolveCoverURL } from '@/utils/display.js'
import { FRIENDS_PAGE, REFRESH_MS, clockOffset, fetchFriends, fetchFriendsUpTo, friendStatus, lastActiveAt, noteListening, playedAway, uniqueFriends } from '@/utils/friends.js'
import { useListenAlongStore } from '@/stores/listenAlong.js'
import { useMusicStore } from '@/stores/music.js'

// /friends: people you follow who follow you back (GET /api/users/me/friends), online ones first, then by their latest
// listen. Each row shows what they're playing now, or else the last song they played; the cover plays it. Listen Along
// follows a friend who's listening (stores/listenAlong.js). There's no friends event on the stream, so the list is
// asked for again every few seconds while the page is visible (REFRESH_MS), so a friend starting a song shows up without a reload, and right away on coming back to the tab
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
let inFlight = false
async function load(count = Math.max(FRIENDS_PAGE, list.items.length)) {
  const id = ++loadId
  list.loading = true
  inFlight = true
  try {
    const response = await fetchFriendsUpTo(count)
    if (id !== loadId) return
    noteListening(response.friends)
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
    inFlight = false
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

// Playing a song yourself from the song's page ends Listen Along, like anywhere else in the app

let timer = null
function onVisibility() {
  if (document.visibilityState === 'visible') load()
}

onMounted(() => {
  load()
  timer = setInterval(() => {
    // A slow answer isn't cut off by the next check
    if (document.visibilityState === 'visible' && !inFlight) load()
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
.fr { align-items: start; border-bottom: 1px solid var(--line); display: grid; gap: var(--space-3) var(--space-4); grid-template-columns: 48px minmax(0, 1fr); padding: var(--space-4) var(--space-3); transition: background var(--dur-fast) var(--ease); }
.fr.along { background: var(--purple-soft); }
.av-wrap { display: block; height: 48px; position: relative; text-decoration: none; width: 48px; }
.av { align-items: center; background: var(--primary); border-radius: var(--radius-pill); color: var(--on-primary); display: flex; font: 700 18px/1 var(--font-sans); height: 48px; justify-content: center; object-fit: cover; width: 48px; }
.av.small { flex: none; font-size: 14px; height: 36px; width: 36px; }
.dot { background: var(--link); border: 2px solid var(--surface); border-radius: var(--radius-pill); bottom: 0; height: 14px; position: absolute; right: 0; width: 14px; }
.fr.along .dot { border-color: var(--purple-soft); }
.body { display: flex; flex-direction: column; min-width: 0; }
.line { align-items: baseline; display: flex; gap: var(--space-3); justify-content: space-between; min-width: 0; }
.name { color: var(--ink); font: 700 16px/24px var(--font-sans); min-width: 0; overflow: hidden; text-decoration: none; text-overflow: ellipsis; white-space: nowrap; }
.name:hover { color: var(--link); text-decoration: underline; }
.when { color: var(--ink-muted); flex: none; font: 500 14px/20px var(--font-sans); white-space: nowrap; }
.when.live { color: var(--link); }
.track { align-items: baseline; color: var(--ink-muted); display: flex; font: 500 14px/20px var(--font-sans); gap: var(--space-2); margin: 0; min-width: 0; }
.track.none { font-style: normal; }
.eq { align-items: flex-end; display: inline-flex; flex: none; gap: 2px; height: 12px; width: 14px; }
.eq i { animation: eq 900ms var(--ease) infinite alternate; background: currentColor; border-radius: 1px; display: block; height: 100%; transform-origin: bottom; width: 3px; }
.eq i:nth-child(2) { animation-delay: -300ms; }
.eq i:nth-child(3) { animation-delay: -600ms; }
@keyframes eq { from { transform: scaleY(0.3); } to { transform: scaleY(1); } }
@media (prefers-reduced-motion: reduce) { .eq i { animation: none; } }

.ti { color: var(--ink-muted); flex: 0 1 auto; min-width: 0; overflow: hidden; text-decoration: none; text-overflow: ellipsis; white-space: nowrap; }
.ti:hover, .ar:hover { color: var(--link); text-decoration: underline; }
.ti.on { color: var(--link); }
.ar { color: var(--ink-muted); flex: 0 1 auto; min-width: 0; overflow: hidden; text-decoration: none; text-overflow: ellipsis; white-space: nowrap; }
.dot-sep { flex: none; }
.ti:focus-visible, .ar:focus-visible { outline: 2px solid var(--focus-ring); outline-offset: 2px; }
/* The third line says which album it's from, or that they're listening now */
.ctx { align-items: center; color: var(--ink-muted); display: flex; font: 500 14px/20px var(--font-sans); gap: var(--space-1); margin: 0; max-width: 100%; }
.ctx-icon { fill: none; flex: none; height: 14px; stroke: currentColor; stroke-linecap: round; stroke-linejoin: round; stroke-width: 2; width: 14px; }
.ctx-text { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.act { align-items: center; display: flex; flex-wrap: wrap; gap: var(--space-3); margin-top: var(--space-2); }
.badge { background: var(--purple-soft); border-radius: var(--radius-pill); color: var(--link); font: 600 13px/20px var(--font-sans); padding: 2px var(--space-3); }
.fr.along .badge { background: var(--surface); }
.more { display: flex; margin: var(--space-6) auto 0; }

@media (max-width: 720px) {
  .fr { gap: var(--space-3); grid-template-columns: 48px minmax(0, 1fr); padding: var(--space-4) 0; }
}
</style>
