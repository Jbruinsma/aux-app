<template>
  <div class="aux-page with-player">
    <AppHeader />
    <main class="wrap">
      <div class="inner">
        <header class="head">
          <div class="head-text">
            <h1>Friends</h1>
            <p class="meta">{{ countText }}</p>
          </div>
          <FindPeople class="head-find" :friend-ids="list.items.map((friend) => friend.userId)" @followed="load()" />
        </header>

        <div v-if="along.friend" class="along-bar" role="status">
          <img v-if="along.friend.pfpUrl" class="av small" :src="resolveCoverURL(along.friend.pfpUrl)" alt="" loading="lazy" decoding="async" />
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

        <div v-if="myListeners.length" class="along-bar" role="status">
          <span class="stack" aria-hidden="true">
            <template v-for="person in myListeners.slice(0, 3)" :key="person.username">
              <img v-if="person.pfpUrl" class="av small" :src="resolveCoverURL(person.pfpUrl)" alt="" loading="lazy" decoding="async" />
              <span v-else class="av small">{{ initial(person) }}</span>
            </template>
          </span>
          <span class="along-title">{{ names(myListeners) }} {{ myListeners.length === 1 ? 'is' : 'are' }} listening along with you</span>
        </div>

        <EmptyState v-if="list.error && !list.items.length" tone="error" icon="users" :title="list.error" text="Check your connection, then try again.">
          <button type="button" class="btn secondary" @click="load()">Try again</button>
        </EmptyState>
        <EmptyState v-else-if="list.loading && !list.items.length" tone="loading" icon="users" title="Loading your friends…" />

        <div v-else class="cols" :class="{ split: quiet.length }">
          <div class="col">
            <EmptyState
              v-if="!list.items.length"
              icon="users"
              title="No friends yet"
              text="Friends are people you follow who follow you back. Search above to follow people, and they show up here once they follow you too."
            />

            <section v-if="live.length" class="group live" aria-labelledby="friends-live">
              <h2 id="friends-live">Listening Now</h2>
              <ul class="grid">
                <li v-for="friend in liveCards" :key="friend.userId" class="fr" :class="{ along: isAlong(friend) }">
                  <div class="art">
                    <!-- The cover opens the song like its title does, so only the title is a tab stop -->
                    <router-link class="cover-link" :to="pieceRoute(friend.nowPlaying.musicPiece)" tabindex="-1" aria-hidden="true">
                      <img v-if="friend.nowPlaying.musicPiece.coverUrl" class="cover" :src="resolveCoverURL(friend.nowPlaying.musicPiece.coverUrl)" alt="" loading="lazy" decoding="async" />
                      <span v-else class="cover cover-empty">
                        <svg viewBox="0 0 24 24"><path d="M9 18V5l12-2v13" /><circle cx="6" cy="18" r="3" /><circle cx="18" cy="16" r="3" /></svg>
                      </span>
                    </router-link>
                    <span class="when"><span class="eq" aria-hidden="true"><i></i><i></i><i></i></span>Listening Now</span>
                  </div>

                  <div class="who">
                    <router-link class="av-wrap" :to="profileRoute(friend)" tabindex="-1" aria-hidden="true">
                      <img v-if="friend.pfpUrl" class="av" :src="resolveCoverURL(friend.pfpUrl)" alt="" loading="lazy" decoding="async" />
                      <span v-else class="av">{{ initial(friend) }}</span>
                      <span v-if="friend.isOnline" class="dot"></span>
                    </router-link>
                    <router-link class="name" :to="profileRoute(friend)" :title="friend.username">{{ friend.username }}</router-link>
                  </div>
                  <span class="sr-only status">{{ friendStatus(friend, now) }}</span>

                  <div class="song">
                    <p class="track">
                      <router-link class="ti" :to="pieceRoute(friend.nowPlaying.musicPiece)" :title="friend.nowPlaying.musicPiece.name">{{ friend.nowPlaying.musicPiece.name }}</router-link>
                      <router-link
                        v-if="friend.nowPlaying.musicPiece.artistSummary?.artistId"
                        class="ar"
                        :to="{ name: 'Artist', params: { artistId: friend.nowPlaying.musicPiece.artistSummary.artistId } }"
                        :title="artistName(friend.nowPlaying)"
                      >{{ artistName(friend.nowPlaying) }}</router-link>
                    </p>
                  </div>

                  <div v-if="joinersOf(friend).length" class="joiners">
                    <span class="stack" aria-hidden="true">
                      <template v-for="person in joinersOf(friend).slice(0, 3)" :key="person.userId">
                        <img v-if="person.pfpUrl" class="av tiny" :src="resolveCoverURL(person.pfpUrl)" alt="" loading="lazy" decoding="async" />
                        <span v-else class="av tiny">{{ initial(person) }}</span>
                      </template>
                    </span>
                    <span class="joiners-text">{{ names(joinersOf(friend)) }} listening along</span>
                  </div>

                  <div v-if="isAlong(friend)" class="act">
                    <span class="badge">You're Listening Along</span>
                  </div>
                  <div v-else-if="along.isListeningToYou(friend)" class="act">
                    <span class="badge">Listening Along with You</span>
                  </div>
                  <div v-else-if="friend.listeningAlongWith" class="act">
                    <span class="badge">Listening Along with {{ friend.listeningAlongWith }}</span>
                  </div>
                  <div v-else-if="friend.canListenAlong" class="act">
                    <button
                      type="button"
                      class="btn secondary small"
                      :aria-label="`Listen Along with ${friend.username}`"
                      @click="along.start(friend)"
                    >Listen Along</button>
                  </div>
                </li>
              </ul>
            </section>

            <FriendFeed v-if="list.items.length" :items="feed" :online="online" :now="now" :spotlight="!live.length" />
            <FriendSuggestions @followed="load()" />
            <button v-if="list.items.length < list.total" type="button" class="btn secondary more" :disabled="list.loadingMore" @click="loadMore()">
              {{ list.loadingMore ? 'Loading…' : 'Show more friends' }}
            </button>
          </div>

          <aside v-if="quiet.length" class="group quiet" aria-labelledby="friends-quiet">
            <h2 id="friends-quiet">No Plays Yet</h2>
            <ul class="grid">
              <li v-for="friend in quiet" :key="friend.userId" class="fr">
                <div class="who">
                  <router-link class="av-wrap" :to="profileRoute(friend)" tabindex="-1" aria-hidden="true">
                    <img v-if="friend.pfpUrl" class="av" :src="resolveCoverURL(friend.pfpUrl)" alt="" loading="lazy" decoding="async" />
                    <span v-else class="av">{{ initial(friend) }}</span>
                    <span v-if="friend.isOnline" class="dot"></span>
                  </router-link>
                  <router-link class="name" :to="profileRoute(friend)" :title="friend.username">{{ friend.username }}</router-link>
                </div>
                <span class="sr-only status">{{ friendStatus(friend, now) }}</span>
              </li>
            </ul>
          </aside>
        </div>
      </div>
    </main>
    <AppFooter />
  </div>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import AppHeader from '@/components/AppHeader.vue'
import AppFooter from '@/components/AppFooter.vue'
import EmptyState from '@/components/EmptyState.vue'
import FindPeople from '@/components/FindPeople.vue'
import FriendFeed from '@/components/FriendFeed.vue'
import FriendSuggestions from '@/components/FriendSuggestions.vue'
import { resolveCoverURL } from '@/utils/display.js'
import { FRIENDS_PAGE, fetchFriendActivity, fetchFriends, fetchFriendsUpTo, friendStatus, mergeActivity, sortFriends, uniqueFriends } from '@/utils/friends.js'
import { useEventsStore } from '@/stores/events.js'
import { useListenAlongStore } from '@/stores/listenAlong.js'
import { useUserStore } from '@/stores/user.js'

// /friends: people you follow who follow you back (GET /api/users/me/friends). Big cards for those listening now,
// then what friends have been playing (the newest one shown big when nobody is listening), people with similar taste,
// and friends with no plays down the side. Listen Along follows a friend who's listening (stores/listenAlong.js). The
// `friends` event replaces a friend's row as it changes; everything is read again on coming back to the tab
const NOW_TICK_MS = 30_000
const events = useEventsStore()
const along = useListenAlongStore()

const list = reactive({ items: [], total: 0, loading: true, loadingMore: false, error: '' })
const now = ref(Date.now())

// A friend who isn't loaded (further down the list) shows up when the list is read again
watch(() => events.friendChange, (changed) => {
  if (!changed || !list.items.some((friend) => friend.userId === changed.userId)) return
  list.items = sortFriends(list.items.map((friend) => (friend.userId === changed.userId ? changed : friend)))
  now.value = Date.now()
})
const countText = computed(() => {
  if (list.loading && !list.items.length) return 'Loading your friends…'
  if (!list.total) return 'People you follow who follow you back.'
  const friends = list.total === 1 ? '1 friend' : `${list.total} friends`
  return live.value.length ? `${friends} · ${live.value.length} listening now` : friends
})

const live = computed(() => list.items.filter((friend) => friend.nowPlaying))
// Someone listening along shows on the card of whoever they follow (or in the bar when that's you), not as a card of
// their own: a group listening together is one card, not one per person playing the same song
const same = (a, b) => !!a && !!b && a.toLowerCase() === b.toLowerCase()
const me = computed(() => useUserStore().userData?.username)
const liveCards = computed(() => live.value.filter((friend) =>
  !same(friend.listeningAlongWith, me.value) && !live.value.some((host) => same(friend.listeningAlongWith, host.username))))
function joinersOf(host) {
  return live.value.filter((friend) => same(friend.listeningAlongWith, host.username))
}
const myListeners = computed(() => events.listeners?.listeners ?? [])
function names(people) {
  const all = people.map((person) => person.username)
  if (all.length <= 2) return all.join(' and ')
  return `${all.slice(0, 2).join(', ')} and ${all.length - 2} more`
}
const quiet = computed(() => list.items.filter((friend) => !friend.nowPlaying && !friend.lastPlayed))
const online = computed(() => new Set(list.items.filter((friend) => friend.isOnline).map((friend) => friend.userId)))
const activity = ref([])
const feed = computed(() => mergeActivity(activity.value, list.items))

// On failure the feed still has each friend's last play
async function loadActivity() {
  try {
    activity.value = (await fetchFriendActivity())?.activity ?? []
  } catch {
    // Keeps what it had
  }
}

let loadId = 0
async function load(count = Math.max(FRIENDS_PAGE, list.items.length)) {
  const id = ++loadId
  list.loading = true
  try {
    const response = await fetchFriendsUpTo(count)
    if (id !== loadId) return
    list.items = response.friends
    list.total = response.totalResults
    list.error = ''
    now.value = Date.now()
    loadActivity()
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

function pieceRoute(piece) {
  return { name: 'Piece', params: { musicPieceId: piece.musicPieceId } }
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

let timer = null
function onVisibility() {
  if (document.visibilityState === 'visible') load()
}

onMounted(() => {
  load()
  timer = setInterval(() => { now.value = Date.now() }, NOW_TICK_MS)
  document.addEventListener('visibilitychange', onVisibility)
})

onBeforeUnmount(() => {
  clearInterval(timer)
  document.removeEventListener('visibilitychange', onVisibility)
})
</script>

<style scoped>
.wrap { padding: var(--space-8) var(--page-gutter); width: 100%; }
.inner { margin: 0 auto; max-width: 1040px; }
.head { align-items: flex-start; display: flex; flex-wrap: wrap; gap: var(--space-4) var(--space-6); justify-content: space-between; margin-bottom: var(--space-6); }
.head-text { min-width: 0; }
h1 { font: 700 28px/34px var(--font-sans); margin: 0 0 var(--space-1); }
h2 { font: 700 20px/28px var(--font-sans); margin: 0 0 var(--space-3); }
.meta { color: var(--ink-muted); font: 500 14px/20px var(--font-sans); margin: 0; }
/* The search sits beside the title: its heading stays for screen readers, and its hint shows once something is typed */
.head-find { margin: 0; width: 320px; }
.head-find :deep(h2) { clip-path: inset(50%); height: 1px; overflow: hidden; position: absolute; white-space: nowrap; width: 1px; }
.head-find :deep(input:placeholder-shown + .hint) { display: none; }
.sr-only { clip: rect(0 0 0 0); height: 1px; overflow: hidden; position: absolute; white-space: nowrap; width: 1px; }
.btn.small { font-size: 14px; padding: 6px 12px; }

.along-bar { align-items: center; background: var(--surface-alt); border-radius: var(--radius-md); display: flex; flex-wrap: wrap; gap: var(--space-3); margin-bottom: var(--space-4); padding: var(--space-3) var(--space-4); }
.along-text { display: flex; flex: 1; flex-direction: column; min-width: 0; }
.along-title { font: 600 15px/22px var(--font-sans); overflow-wrap: anywhere; }
.along-sub { color: var(--ink-muted); font: 500 14px/20px var(--font-sans); overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }

.cols { align-items: start; display: grid; gap: var(--space-8); grid-template-columns: minmax(0, 1fr); }
.cols.split { grid-template-columns: minmax(0, 1fr) 220px; }
.col { display: flex; flex-direction: column; gap: var(--space-8); min-width: 0; }
.grid { display: grid; gap: var(--space-4); list-style: none; margin: 0; padding: 0; }
.fr { display: flex; flex-direction: column; min-width: 0; }
.art { aspect-ratio: 1; position: relative; }
.cover-link { display: block; height: 100%; }
.cover-link:focus-visible { outline: 2px solid var(--focus-ring); outline-offset: 2px; }
.cover { display: block; height: 100%; object-fit: cover; width: 100%; }
.cover-empty { align-items: center; background: var(--surface-alt); color: var(--ink-muted); display: flex; justify-content: center; }
.cover-empty svg { fill: none; height: 48px; stroke: currentColor; stroke-linecap: round; stroke-linejoin: round; stroke-width: 1.5; width: 48px; }

.who { align-items: center; display: flex; gap: var(--space-2); min-width: 0; }
.av-wrap { display: block; flex: none; height: 36px; position: relative; text-decoration: none; width: 36px; }
.av { align-items: center; background: var(--primary); border-radius: var(--radius-pill); color: var(--on-primary); display: flex; font: 700 14px/1 var(--font-sans); height: 100%; justify-content: center; object-fit: cover; width: 100%; }
.av.small { flex: none; height: 36px; width: 36px; }
.dot { background: var(--link); border: 2px solid var(--surface); border-radius: var(--radius-pill); bottom: -2px; height: 12px; position: absolute; right: -2px; width: 12px; box-sizing: border-box; }
.name { color: var(--ink); font: 700 15px/22px var(--font-sans); min-width: 0; overflow: hidden; text-decoration: none; text-overflow: ellipsis; white-space: nowrap; }
.name:hover { color: var(--link); text-decoration: underline; }
.name:focus-visible { outline: 2px solid var(--focus-ring); outline-offset: 2px; }

.song { min-width: 0; }
.track { display: flex; flex-direction: column; font: 500 14px/20px var(--font-sans); margin: 0; min-width: 0; }
.ti, .ar { max-width: 100%; overflow: hidden; text-decoration: none; text-overflow: ellipsis; white-space: nowrap; }
.ti:hover, .ar:hover { text-decoration: underline; }
.act { align-items: center; display: flex; }
.stack { display: flex; flex: none; }
.stack .av:not(:first-child) { margin-left: -10px; }
.stack .av { box-shadow: 0 0 0 2px var(--surface-alt); }
.av.tiny { flex: none; font-size: 11px; height: 24px; width: 24px; }
.joiners { align-items: center; color: var(--ink-muted); display: flex; flex: 0 0 100%; font: 500 13px/18px var(--font-sans); gap: var(--space-2); min-width: 0; order: 3; padding: var(--space-2) var(--space-3) 0; }
.joiners-text { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.badge { background: var(--purple-soft); border-radius: var(--radius-pill); color: var(--link); font: 600 13px/20px var(--font-sans); padding: 2px var(--space-3); }

/* Listening now: a big cover with the song across the bottom of it, and who underneath */
.live .grid { grid-template-columns: repeat(auto-fill, minmax(230px, 1fr)); }
.live .fr { background: var(--surface-alt); border-radius: var(--radius-md); overflow: hidden; position: relative; }
.live .fr.along { box-shadow: 0 0 0 2px var(--link); }
.live .song { align-self: stretch; background: var(--scrim); color: var(--white); margin-top: calc(-1 * var(--song-height)); min-height: var(--song-height); padding: var(--space-3) var(--space-4); position: relative; }
.live .fr { --song-height: 72px; }
.live .track { align-items: flex-start; }
.live .ti { color: var(--white); font: 700 18px/26px var(--font-sans); }
.live .ar { color: var(--white); opacity: 0.85; }
.live .ti:focus-visible, .live .ar:focus-visible { outline-color: var(--white); }
.live .when { align-items: center; background: var(--scrim); border-radius: var(--radius-pill); color: var(--white); display: flex; font: 600 12px/16px var(--font-sans); gap: var(--space-2); left: var(--space-3); padding: var(--space-1) var(--space-3); pointer-events: none; position: absolute; top: var(--space-3); }
/* Name and button share a line while they fit; a long name or badge drops the button to its own */
.live .fr { align-content: start; flex-direction: row; flex-wrap: wrap; padding-bottom: var(--space-3); }
.live .art, .live .song { flex: 0 0 100%; }
.live .who { flex: 1 0 auto; max-width: 100%; order: 1; padding: var(--space-3) var(--space-3) 0; }
.live .act { flex: none; margin-left: auto; order: 2; padding: var(--space-3) var(--space-3) 0; }
.live .dot { border-color: var(--surface-alt); }

/* No plays yet: names down the side */
.quiet .grid { display: flex; flex-direction: column; gap: var(--space-3); }
.quiet .fr { min-width: 0; }

.eq { align-items: flex-end; display: inline-flex; flex: none; gap: 2px; height: 10px; }
.eq i { animation: eq 900ms var(--ease) infinite alternate; background: currentColor; border-radius: 1px; display: block; height: 100%; transform-origin: bottom; width: 3px; }
.eq i:nth-child(2) { animation-delay: -300ms; }
.eq i:nth-child(3) { animation-delay: -600ms; }
@keyframes eq { from { transform: scaleY(0.3); } to { transform: scaleY(1); } }
@media (prefers-reduced-motion: reduce) { .eq i { animation: none; } }
.more { align-self: center; }

@media (max-width: 720px) {
  .head-find { width: 100%; }
  .cols.split { grid-template-columns: minmax(0, 1fr); }
  /* Swipe through who's listening; the next card peeks in */
  .live .grid { display: flex; overflow-x: auto; padding: 2px; scroll-snap-type: x mandatory; }
  .live .fr { flex: 0 0 min(78%, 300px); scroll-snap-align: start; }
}
</style>
