<template>
  <div class="aux-page with-player">
    <AppHeader />

    <main class="wrap">
      <p v-if="status === 'loading'" class="meta page-state">Loading @{{ username }}…</p>

      <section v-else-if="status === 'missing'" class="page-state">
        <h1>No One Here Goes by @{{ username }}</h1>
        <p class="meta">Check the spelling, or find people from your home screen.</p>
        <router-link :to="{ name: 'Dashboard' }" class="btn secondary">Go home</router-link>
      </section>

      <section v-else-if="status === 'error'" class="page-state">
        <h1>We Couldn't Load This Profile</h1>
        <p class="meta">Check that the server is running, then try again.</p>
        <button type="button" class="btn secondary" @click="loadProfile">Try again</button>
      </section>

      <div v-else class="layout">
        <aside class="side">
          <ProfileCard
            flat
            :username="profile.username"
            :display-name="profile.profileDetails?.displayName ?? ''"
            :picture-url="pictureUrl"
            :banner-url="bannerUrl"
            :country="countryName"
            :about="profile.profileDetails?.about ?? ''"
            :website="profile.profileDetails?.website ?? ''"
          >
            <p v-if="!profile.isMe && isFriend(followState)" class="badge">Friends</p>
            <p v-else-if="profile.followingMe && !profile.isMe" class="badge">Follows you</p>
            <dl class="stats">
              <div v-for="stat in stats" :key="stat.id">
                <dt>{{ stat.label }}</dt>
                <dd>
                  <a v-if="stat.id === 'uploads'" class="stat-link" href="#uploads-heading" :aria-label="`${stat.value} uploads, go to uploads`" @click.prevent="goToUploads">{{ stat.value }}</a>
                  <button
                    v-else-if="canSeeFollows"
                    type="button"
                    class="stat-link"
                    :aria-label="`${stat.value} ${stat.label.toLowerCase()}, show the list`"
                    @click="followDialog.open(stat.id)"
                  >{{ stat.value }}</button>
                  <template v-else>{{ stat.value }}</template>
                </dd>
              </div>
            </dl>
            <router-link
              v-if="profile.isMe"
              :to="{ name: 'Settings', params: { username: profile.username } }"
              class="btn secondary action"
            >Edit profile</router-link>
            <router-link v-else-if="!loggedIn" to="/login" class="btn secondary action">Log in to follow</router-link>
            <template v-else>
              <button
                type="button"
                class="btn action"
                :class="profile.isFollowing ? 'secondary' : 'primary'"
                :aria-pressed="profile.isFollowing ? 'true' : 'false'"
                :disabled="following"
                @click="toggleFollow"
              >{{ profile.isFollowing ? 'Following' : profile.followingMe ? 'Follow back' : 'Follow' }}</button>
              <p v-if="followError" class="error" role="alert">{{ followError }}</p>
            </template>
            <div v-if="listening" class="listening">
              <p class="now">
                <span class="eq" aria-hidden="true"><i></i><i></i><i></i></span>
                <span class="now-text">Listening to <b>{{ listening.musicPiece.name }}</b><template v-if="listening.musicPiece.artistSummary?.artistName"> · {{ listening.musicPiece.artistSummary.artistName }}</template></span>
              </p>
              <button
                v-if="alongHere"
                type="button"
                class="btn secondary action"
                :aria-label="`Stop Listening Along with ${profile.username}`"
                @click="along.stop()"
              >Stop Listening Along</button>
              <p v-else-if="along.isListeningToYou(profile)" class="along-note">{{ profile.username }} is listening along with you.</p>
              <p v-else-if="profile.listeningAlongWith" class="along-note">Listening Along with {{ profile.listeningAlongWith }}</p>
              <button
                v-else-if="profile.canListenAlong"
                type="button"
                class="btn primary action"
                :aria-label="`Listen Along with ${profile.username}`"
                @click="startAlong"
              >Listen Along</button>
            </div>
          </ProfileCard>
        </aside>

        <div class="main-col">
          <section v-if="compatibility" class="compatibility" aria-labelledby="compatibility-heading">
            <h2 id="compatibility-heading">Your Compatibility</h2>
            <div class="compatibility-body">
              <p class="compatibility-score">
                <span class="compatibility-percent">{{ profile.compatibility }}<span class="compatibility-unit">%</span></span>
                <span class="compatibility-level">{{ compatibility.label }}</span>
              </p>
              <div class="compatibility-meter" role="img" :aria-label="`${profile.compatibility} percent compatible`">
                <span class="compatibility-fill" :style="{ width: `${profile.compatibility}%` }"></span>
              </div>
              <p v-if="sharedNames.length" class="compatibility-shared">
                You both listen to
                <template v-for="(item, index) in sharedNames" :key="item.name"><router-link
                  v-if="item.artistId"
                  class="compatibility-artist"
                  :to="{ name: 'Artist', params: { artistId: item.artistId } }"
                ><b>{{ item.name }}</b></router-link><b v-else>{{ item.name }}</b>{{ nameSeparator(index, sharedNames.length) }}</template>.
              </p>
            </div>
          </section>

          <section aria-labelledby="recent-heading">
            <h2 id="recent-heading">Recent Tracks</h2>
            <TrackRows
              v-if="recentPieces.length"
              :pieces="recentPieces"
              :label="`Songs @${profile.username} played recently, newest first`"
              linked
              @play="(index) => musicStore.playPieces(recentPieces, index)"
            />
            <EmptyState
              v-else
              title="No plays yet"
              :text="profile.isMe ? 'Play a song and it shows up here.' : `Songs @${profile.username} plays show up here.`"
            />
          </section>

          <section aria-labelledby="artists-heading">
            <h2 id="artists-heading">Top Artists</h2>
            <ArtistGrid v-if="profile.topArtists?.length" :artists="profile.topArtists" :add-music="false" />
            <EmptyState
              v-else
              icon="mic"
              title="No top artists yet"
              :text="profile.isMe
                ? 'Your most-played artists appear here once you’ve listened to a few songs.'
                : `@${profile.username}’s most-played artists appear here once they’ve listened to a few songs.`"
            />
          </section>

          <section aria-labelledby="favorites-heading">
            <h2 id="favorites-heading">Favorite Artists</h2>
            <ArtistGrid v-if="profile.favoriteArtists?.length" :artists="profile.favoriteArtists" :add-music="false" />
            <EmptyState
              v-else
              icon="mic"
              title="No favorite artists yet"
              :text="profile.isMe
                ? 'Favorite an artist from their page and they show up here.'
                : `Artists @${profile.username} favorites show up here.`"
            />
          </section>

          <section aria-labelledby="albums-heading">
            <h2 id="albums-heading">Top Albums</h2>
            <AlbumGrid v-if="profile.topAlbums?.length" :albums="profile.topAlbums" />
            <EmptyState
              v-else
              icon="disc"
              title="No top albums yet"
              :text="profile.isMe
                ? 'Your most-played albums appear here once you’ve listened to a few songs.'
                : `@${profile.username}’s most-played albums appear here once they’ve listened to a few songs.`"
            />
          </section>

          <section aria-labelledby="playlists-heading">
            <h2 id="playlists-heading">Playlists</h2>
            <PlaylistGrid v-if="profile.playlists.length" :playlists="profile.playlists" :owner="profile.username" />
            <EmptyState
              v-else
              title="No playlists yet"
              :text="profile.isMe ? 'Create a playlist and it shows up here.' : `@${profile.username} hasn’t shared any playlists yet.`"
            />
          </section>

          <section aria-labelledby="uploads-heading">
            <h2 id="uploads-heading" tabindex="-1">Uploads</h2>
            <EmptyState v-if="uploads.error && !uploads.items.length" tone="error" :title="uploads.error" text="Check that the server is running, then try again.">
              <button type="button" class="btn secondary" @click="loadUploads()">Try again</button>
            </EmptyState>
            <EmptyState v-else-if="uploads.loading && !uploads.items.length" tone="loading" title="Loading uploads…" />
            <EmptyState
              v-else-if="!uploads.items.length"
              title="No uploads yet"
              :text="profile.isMe
                ? 'Songs you upload show up here, where others can play and download them.'
                : `Songs @${profile.username} uploads show up here, ready to play and download.`"
            >
              <router-link v-if="profile.isMe" :to="{ name: 'Upload' }" class="btn secondary">Upload music</router-link>
            </EmptyState>
            <template v-else>
              <div v-for="group in uploadGroups" :key="group.artist.artistId || group.artist.artistName" class="artist-group">
                <component
                  :is="group.artist.artistId ? 'router-link' : 'div'"
                  class="group-head"
                  :to="group.artist.artistId ? { name: 'Artist', params: { artistId: group.artist.artistId } } : null"
                >
                  <img v-if="group.artist.artistPfpUrl" class="group-av" :src="resolveCoverURL(group.artist.artistPfpUrl)" alt="" loading="lazy" decoding="async" />
                  <span v-else class="group-av group-av-empty" aria-hidden="true">{{ group.artist.artistName.charAt(0).toUpperCase() }}</span>
                  <span class="group-name">{{ group.artist.artistName }}</span>
                </component>
                <TrackRows
                  :pieces="group.pieces"
                  :label="`Uploads by ${group.artist.artistName}`"
                  :link-artists="false"
                  ranked
                  @play="(index) => playUpload(group.pieces[index])"
                />
              </div>
              <p v-if="uploads.error" role="alert">{{ uploads.error }}</p>
              <button v-if="uploads.nextCursor" type="button" class="btn secondary more" :disabled="uploads.loading" @click="loadUploads(uploads.nextCursor)">
                {{ uploads.loading ? 'Loading…' : uploads.error ? 'Try again' : 'Show more' }}
              </button>
            </template>
          </section>
        </div>
      </div>
    </main>

    <FollowListDialog
      v-if="profile"
      ref="followDialog"
      :username="profile.username"
      :counts="{ followers: profile.followersCount ?? '0', following: profile.followingCount ?? '0' }"
      @changed="refreshProfile"
    />
    <AppFooter />
  </div>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import AppHeader from '@/components/AppHeader.vue'
import AppFooter from '@/components/AppFooter.vue'
import AlbumGrid from '@/components/AlbumGrid.vue'
import ArtistGrid from '@/components/ArtistGrid.vue'
import EmptyState from '@/components/EmptyState.vue'
import FollowListDialog from '@/components/FollowListDialog.vue'
import TrackRows from '@/components/TrackRows.vue'
import PlaylistGrid from '@/components/PlaylistGrid.vue'
import ProfileCard from '@/components/ProfileCard.vue'
import { fetchAPI } from '@/utils/api.js'
import { resolveCoverURL } from '@/utils/display.js'
import { useUserStore } from '@/stores/user.js'
import { API_BASE_URL } from '@/utils/variables.js'
import { COUNTRIES } from '@/utils/countries.js'
import { compatibilityLevel, nameSeparator } from '@/utils/matches.js'
import { isFriend, setFollowing } from '@/utils/follows.js'
import { fetchUploads, fetchUserUploads, groupByArtist } from '@/utils/music.js'
import { useMusicStore } from '@/stores/music.js'
import { useListenAlongStore } from '@/stores/listenAlong.js'

const route = useRoute()
const userStore = useUserStore()
const musicStore = useMusicStore()
const along = useListenAlongStore()

const username = computed(() => route.params.username)
const loggedIn = computed(() => userStore.loggedIn)

const profile = ref(null)
const status = ref('loading')

// A snapshot from the profile response, not the live matches event. Zero is a real score.
const compatibility = computed(() => profile.value?.compatibility == null ? null : compatibilityLevel(profile.value.compatibility))
const sharedNames = computed(() => {
  if (!profile.value?.compatibility) return []
  const artists = profile.value.sharedArtists ?? []
  const items = artists.length
    ? artists.map((artist) => ({ name: artist.artistName, artistId: artist.artistId }))
    : (profile.value.sharedTags ?? []).map((tag) => ({ name: tag }))
  return items.slice(0, 3)
})

// Counts come formatted by the server ("1.2K"). Followers and Following open their lists, unless the user's
// followsVisibility leaves the caller out (`canViewFollows`, not sent yet, so treated as true until it is)
const stats = computed(() => [
  { id: 'uploads', label: 'Uploads', value: profile.value.uploadsCount ?? '0' },
  { id: 'followers', label: 'Followers', value: profile.value.followersCount ?? '0' },
  { id: 'following', label: 'Following', value: profile.value.followingCount ?? '0' },
])
const canSeeFollows = computed(() => profile.value.isMe || profile.value.canViewFollows !== false)
const followState = computed(() => ({ isFollowing: profile.value?.isFollowing, followsMe: profile.value?.followingMe }))
const followDialog = ref(null)

const pictureUrl = computed(() => (profile.value?.pfpUrl ? resolveCoverURL(profile.value.pfpUrl) : ''))
const bannerUrl = computed(() => (profile.value?.bannerUrl ? resolveCoverURL(profile.value.bannerUrl) : ''))
const countryName = computed(() => COUNTRIES.find((c) => c.code === profile.value?.profileDetails?.country)?.name ?? '')

// One call for everything but uploads. Playlists are already filtered by the backend: other people only see public ones
async function loadProfile() {
  const requested = username.value
  status.value = 'loading'
  try {
    const data = await fetchAPI(`${API_BASE_URL}/api/users/profile/${encodeURIComponent(requested)}`)
    if (requested !== username.value) return
    profile.value = data
    status.value = 'ready'
    glideToTopAfterRefresh()
  } catch (err) {
    if (requested !== username.value) return
    status.value = err.code === 'USER_NOT_FOUND' || err.status === 404 ? 'missing' : 'error'
  }
}

// What they're playing right now (`nowPlaying`, { musicPiece, at }), when their privacy lets the caller see it. Listen
// Along shows when `canListenAlong`, followed or not
const listening = computed(() => {
  const p = profile.value
  if (!p || p.isMe || !loggedIn.value) return null
  return p.nowPlaying?.musicPiece ? p.nowPlaying : null
})
const alongHere = computed(() => Boolean(profile.value) && along.friend?.username === profile.value.username)

function startAlong() {
  const p = profile.value
  along.start({ userId: p.userId, username: p.username, pfpUrl: p.pfpUrl })
}

// While the page is open, what they're playing is asked for again every so often (GET /api/users/{username}/now-playing),
// so the button follows the music
const NOW_PLAYING_REFRESH_MS = 15_000
let nowTimer = null
async function refreshNowPlaying() {
  const requested = username.value
  try {
    const data = await fetchAPI(`${API_BASE_URL}/api/users/${encodeURIComponent(requested)}/now-playing`, { notifyOnError: false })
    if (requested === username.value && profile.value) {
      profile.value = { ...profile.value, nowPlaying: data?.nowPlaying ?? null, canListenAlong: Boolean(data?.canListenAlong), listeningAlongWith: data?.listeningAlongWith ?? null }
    }
  } catch {
    // The page keeps what it has
  }
}
onMounted(() => {
  nowTimer = setInterval(() => {
    if (document.visibilityState === 'visible' && status.value === 'ready' && loggedIn.value && profile.value && !profile.value.isMe) refreshNowPlaying()
  }, NOW_PLAYING_REFRESH_MS)
})
onBeforeUnmount(() => clearInterval(nowTimer))

// Picks up new counts after a follow, without showing the loading state
async function refreshProfile() {
  const requested = username.value
  try {
    const data = await fetchAPI(`${API_BASE_URL}/api/users/profile/${encodeURIComponent(requested)}`, { notifyOnError: false })
    if (requested === username.value) profile.value = data
  } catch {
    // The page keeps what it has
  }
}

const following = ref(false)
const followError = ref('')

// The button flips straight away and goes back if the request fails. The counts are strings ("1.2K"), so the new ones
// come from loading the profile again rather than adding 1
async function toggleFollow() {
  const current = profile.value
  const follow = !current.isFollowing
  followError.value = ''
  following.value = true
  current.isFollowing = follow
  try {
    await setFollowing(current.username, follow)
    refreshProfile()
  } catch (err) {
    current.isFollowing = !follow
    if (err.sessionEnded) return
    followError.value = err.code === 'USER_NOT_FOUND'
      ? `@${current.username} isn't on Aux anymore. They may have changed their username.`
      : `We couldn't ${follow ? 'follow' : 'unfollow'} @${current.username}. Check that the server is running, then try again.`
  } finally {
    following.value = false
  }
}

let glidePending = performance.getEntriesByType('navigation')[0]?.type === 'reload'

async function glideToTopAfterRefresh() {
  if (!glidePending) return
  glidePending = false
  const saved = history.state?.scroll?.top ?? 0
  if (saved <= 0 || matchMedia('(prefers-reduced-motion: reduce)').matches) return
  await nextTick()
  window.scrollTo({ top: saved, behavior: 'instant' })
  requestAnimationFrame(() => window.scrollTo({ top: 0, behavior: 'smooth' }))
}

// The listening sections (recent plays, top artists and albums, favorite artists) come with the profile. The server
// caches them, so refreshProfile after a follow doesn't redo them. Recent plays play as a queue from the one clicked
const recentPieces = computed(() => (profile.value?.recentPlays ?? []).map((play) => play.musicPiece))

// Uploads are grouped by artist and sorted by play count as pages are loaded.
const uploads = reactive({ items: [], nextCursor: null, loading: true, error: '' })
const uploadGroups = computed(() => groupByArtist(uploads.items))
const uploadQueue = computed(() => uploadGroups.value.flatMap((group) => group.pieces))

function isOwnProfile(requested) {
  return requested?.toLowerCase() === userStore.userData?.username?.toLowerCase()
}

async function loadUploads(cursor = null) {
  const requested = username.value
  const own = isOwnProfile(requested)
  if (!cursor) Object.assign(uploads, { items: [], nextCursor: null })
  uploads.error = ''
  uploads.loading = true
  try {
    const page = own
      ? { musicPieces: (await fetchUploads()).uploadedMusicPieces ?? [], nextCursor: null }
      : await fetchUserUploads(requested, cursor)
    if (requested !== username.value) return
    uploads.items = cursor ? [...uploads.items, ...page.musicPieces] : page.musicPieces
    uploads.nextCursor = page.nextCursor ?? null
  } catch (err) {
    if (err.sessionEnded || requested !== username.value) return
    uploads.error = "We couldn't load uploads."
  } finally {
    if (requested === username.value) uploads.loading = false
  }
}

// Plays the upload with the rest queued after it, in the order shown
function playUpload(piece) {
  musicStore.playPieces(uploadQueue.value, uploadQueue.value.indexOf(piece))
}

async function goToUploads() {
  const heading = document.getElementById('uploads-heading')
  heading?.scrollIntoView({ behavior: matchMedia('(prefers-reduced-motion: reduce)').matches ? 'auto' : 'smooth', block: 'start' })
  heading?.focus({ preventScroll: true })
}

watch(username, () => {
  loadProfile()
  loadUploads()
}, { immediate: true })
</script>

<style scoped>
.wrap { width: 100%; padding: 0 var(--page-gutter); display: flex; flex-direction: column; }
.wrap:has(.layout) { padding-left: 0; }
h1 { font: 700 28px/34px var(--font-sans); margin: 0 0 var(--space-2); }
h2 { font: 700 20px/28px var(--font-sans); margin: 0 0 var(--space-3); }
.meta { font: 500 14px/20px var(--font-sans); color: var(--ink-muted); margin: 0; }
.hint { margin: var(--space-1) 0 0; font: 500 12px/16px var(--font-sans); color: var(--ink-muted); }

.page-state { display: flex; flex-direction: column; align-items: flex-start; gap: var(--space-3); padding: var(--space-8) 0; }
p.page-state { display: block; }

.layout { flex: 1; display: grid; grid-template-columns: calc(400px + var(--page-gutter)) minmax(0, 1fr); }
.side :deep(.body) { padding-left: var(--page-gutter); }
.side { position: sticky; top: calc(var(--header-height) + env(safe-area-inset-top, 0px)); align-self: start; height: calc(100dvh - var(--header-height) - env(safe-area-inset-top, 0px)); overflow-y: auto; }
.main-col { display: flex; flex-direction: column; gap: var(--space-8); padding: var(--space-8) 0 var(--space-8) var(--space-8); border-left: 1px solid var(--line); }

/* Same panel treatment as the other sections' content (EmptyState): hairline border, no fill */
.compatibility-body { align-items: center; border: 1px solid var(--line); border-radius: var(--radius-md); column-gap: var(--space-6); display: grid; grid-template-columns: auto minmax(0, 1fr); padding: var(--space-4); row-gap: var(--space-4); }
.compatibility-score { align-items: baseline; display: flex; gap: var(--space-2); margin: 0; }
.compatibility-percent { font: 700 32px/36px var(--font-sans); font-variant-numeric: tabular-nums; }
.compatibility-unit { color: var(--ink-muted); font-size: 18px; font-weight: 600; margin-left: 1px; }
.compatibility-level { color: var(--link); font: 600 16px/24px var(--font-sans); }
.compatibility-meter { background: var(--surface-alt); border-radius: var(--radius-pill); height: 8px; overflow: hidden; }
.compatibility-fill { background: var(--purple); border-radius: var(--radius-pill); display: block; height: 100%; }
.compatibility-shared { border-top: 1px solid var(--line); color: var(--ink-muted); font: 500 14px/20px var(--font-sans); grid-column: 1 / -1; margin: 0; overflow-wrap: anywhere; padding-top: var(--space-3); }
.compatibility-shared b { color: var(--ink); font-weight: 600; }
.compatibility-artist { border-radius: var(--radius-sm); text-decoration: none; }
.compatibility-artist:hover b { color: var(--link); text-decoration: underline; }

.badge { align-self: flex-start; margin: var(--space-2) 0 0; padding: var(--space-1) var(--space-3); border-radius: var(--radius-pill); background: var(--purple-soft); font: 600 12px/16px var(--font-sans); }
.stats { display: flex; flex-wrap: wrap; gap: var(--space-2) var(--space-4); margin: var(--space-4) 0 0; padding-top: var(--space-4); border-top: 1px solid var(--line); }
.stats div { display: flex; flex-direction: column-reverse; }
.stats dt { font: 600 12px/16px var(--font-sans); color: var(--ink-muted); }
.stats dd { margin: 0; font: 700 20px/28px var(--font-sans); font-variant-numeric: tabular-nums; }
.action { margin-top: var(--space-4); text-align: center; }
.listening { display: flex; flex-direction: column; }
.now { align-items: center; color: var(--ink-muted); display: flex; font: 500 14px/20px var(--font-sans); gap: var(--space-2); margin: var(--space-4) 0 0; }
.now-text { min-width: 0; overflow-wrap: anywhere; }
.now b { color: var(--ink); font-weight: 600; }
.listening .action { margin-top: var(--space-2); }
.along-note { color: var(--ink-muted); font: 500 14px/20px var(--font-sans); margin: var(--space-2) 0 0; }
.eq { align-items: flex-end; color: var(--link); display: inline-flex; flex: none; gap: 2px; height: 12px; width: 14px; }
.eq i { animation: eq 900ms var(--ease) infinite alternate; background: currentColor; border-radius: 1px; display: block; height: 100%; transform-origin: bottom; width: 3px; }
.eq i:nth-child(2) { animation-delay: -300ms; }
.eq i:nth-child(3) { animation-delay: -600ms; }
@keyframes eq { from { transform: scaleY(0.3); } to { transform: scaleY(1); } }
@media (prefers-reduced-motion: reduce) { .eq i { animation: none; } }
.error { color: var(--danger); font: 500 14px/20px var(--font-sans); margin: var(--space-2) 0 0; }
.stat-link { background: none; border: 0; border-radius: var(--radius-sm); color: inherit; cursor: pointer; font: inherit; padding: 0; text-decoration: none; }
.stat-link:hover { color: var(--link); text-decoration: underline; }
#uploads-heading { scroll-margin-top: calc(var(--header-height) + var(--space-4)); }
#uploads-heading:focus { outline: none; }

.artist-group + .artist-group { margin-top: var(--space-6); }
.group-head { align-items: center; color: var(--ink); display: flex; gap: var(--space-3); margin-bottom: var(--space-3); text-decoration: none; width: fit-content; }
a.group-head:hover .group-name { color: var(--link); text-decoration: underline; }
.group-av { border-radius: var(--radius-pill); flex: none; height: 32px; object-fit: cover; width: 32px; }
.group-av-empty { background: var(--purple-soft); color: var(--link); display: grid; font: 700 14px/1 var(--font-sans); place-items: center; }
.group-name { font: 600 16px/24px var(--font-sans); }
.more { margin-top: var(--space-6); }

@media (max-width: 900px) {
  .layout { grid-template-columns: 1fr; }
  .side { position: static; height: auto; overflow: visible; margin-right: calc(-1 * var(--page-gutter)); border-bottom: 1px solid var(--line); }
  .side :deep(.body) { padding-right: var(--page-gutter); }
  .main-col { padding-left: var(--page-gutter); border-left: 0; }
}
@media (max-width: 480px) {
  .compatibility-body { grid-template-columns: minmax(0, 1fr); }
}
</style>
