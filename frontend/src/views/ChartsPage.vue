<template>
  <div class="aux-page with-player">
    <AppHeader />
    <main>
      <section class="hero">
        <div class="wrap hero-row">
          <div>
            <h1>Charts</h1>
            <p class="meta">What users on Aux are listening to, and what you keep coming back to.</p>
          </div>
          <div class="period">
            <label class="period-label" for="chart-period">Time Frame</label>
            <select id="chart-period" v-model="period" class="select">
              <option v-for="item in CHART_PERIODS" :key="item.id" :value="item.id">{{ item.label }}</option>
            </select>
          </div>
        </div>
      </section>

      <div class="wrap below">
        <section class="block" aria-labelledby="songs-heading">
          <div class="charts">
            <div class="chart">
              <div class="section-head">
                <div>
                  <h2 id="songs-heading">Top Tracks</h2>
                </div>
                <button v-if="top.items.length" type="button" class="btn primary" @click="playTop(0)">Play all</button>
              </div>
              <EmptyState v-if="top.error" tone="error" :title="top.error" />
              <EmptyState v-else-if="top.loading" tone="loading" title="Loading the top tracks…" />
              <EmptyState
                v-else-if="!top.items.length"
                title="Nothing played in this time frame yet"
                text="Songs show up here once people start playing them. The chart refreshes every few minutes."
              />
              <template v-else>
                <ChartFeature
                  :image="top.items[0].coverUrl"
                  :title="top.items[0].name"
                  :subtitle="top.items[0].artistSummary?.artistName ?? ''"
                  :to="{ name: 'Piece', params: { musicPieceId: top.items[0].musicPieceId } }"
                  :subtitle-to="top.items[0].artistSummary?.artistId ? { name: 'Artist', params: { artistId: top.items[0].artistSummary.artistId } } : null"
                  :count="top.items[0].playCount ?? null"
                  :play-label="`Play ${top.items[0].name}`"
                  @play="playTop(0)"
                />
                <template v-if="top.items.length > 1">
                  <p class="col-head">Plays</p>
                  <TrackRows
                    :pieces="top.items.slice(1)"
                    label="Top tracks, second place onwards"
                    ranked
                    linked
                    counts="number"
                    :start="2"
                    @play="(index) => playTop(index + 1)"
                  />
                </template>
              </template>
            </div>

            <div v-if="topArtists.loading || topArtists.items.length" class="chart">
              <div class="section-head">
                <div>
                  <h2 id="artists-heading">Top Artists</h2>
                </div>
              </div>
              <EmptyState v-if="topArtists.loading" tone="loading" icon="mic" title="Loading the top artists…" />
              <template v-else>
                <ChartFeature
                  :image="topArtists.items[0].artistPfpUrl ?? ''"
                  :title="topArtists.items[0].artistName"
                  :to="{ name: 'Artist', params: { artistId: topArtists.items[0].artistId } }"
                  :count="topArtists.items[0].playCount"
                  round
                />
                <template v-if="topArtists.items.length > 1">
                  <p class="col-head">Plays</p>
                  <ArtistRank :artists="topArtists.items.slice(1)" label="Top artists, second place onwards" :start="2" />
                </template>
              </template>
            </div>
          </div>
        </section>

        <section v-if="tags.loading || tags.error || tags.items.length" class="block" aria-labelledby="genre-heading">
          <div class="section-head">
            <div>
              <h2 id="genre-heading">Top in a Genre</h2>
              <p class="meta">Pick a genre or mood. Songs and artists are the most played in it over the last 30 days.</p>
            </div>
          </div>
          <EmptyState v-if="tags.error" tone="error" :title="tags.error" />
          <EmptyState v-else-if="tags.loading" tone="loading" title="Loading genres and moods…" />
          <template v-else>
            <div class="chips" role="tablist" aria-label="Genres and moods">
              <button
                v-for="tag in tags.items"
                :id="`genre-tab-${tag}`"
                :key="tag"
                type="button"
                role="tab"
                class="chip"
                :class="{ active: tag === genre }"
                :aria-selected="tag === genre ? 'true' : 'false'"
                aria-controls="genre-panel"
                @click="genre = tag"
              >{{ tagLabel(tag) }}</button>
            </div>

            <div id="genre-panel" class="genre" role="tabpanel" :aria-labelledby="`genre-tab-${genre}`">
              <div class="genre-col">
                <h3>Songs</h3>
                <EmptyState v-if="genreSongs.error" tone="error" :title="genreSongs.error" />
                <EmptyState v-else-if="genreSongs.loading" tone="loading" :title="`Loading ${tagLabel(genre)} songs…`" />
                <EmptyState
                  v-else-if="!genreSongs.items.length"
                  :title="`No ${tagLabel(genre)} songs yet`"
                  text="Tag your uploads so they show up here."
                />
                <template v-else>
                  <TrackRows
                    :pieces="genreSongs.items"
                    :label="`Top ${tagLabel(genre)} songs`"
                    ranked
                    linked
                    counts="none"
                    @play="(index) => musicStore.playPieces(genreSongs.items, index)"
                  />
                  <router-link class="see-all" :to="{ name: 'ExploreTag', params: { tag: genre } }">See every {{ tagLabel(genre) }} song</router-link>
                </template>
              </div>
              <div class="genre-col">
                <h3>Artists</h3>
                <EmptyState v-if="overview.loading" tone="loading" icon="mic" title="Loading artists…" />
                <EmptyState v-else-if="overview.error" tone="error" icon="mic" :title="overview.error" />
                <EmptyState
                  v-else-if="!genreArtists.length"
                  icon="mic"
                  :title="`No ${tagLabel(genre)} artists yet`"
                  text="Artists appear here once people play songs tagged this way."
                />
                <ArtistRank v-else :artists="genreArtists" :label="`Top ${tagLabel(genre)} artists`" />
              </div>
            </div>
          </template>
        </section>

        <div class="split">
          <section class="block" aria-labelledby="mine-artists-heading">
            <div class="section-head">
              <div>
                <h2 id="mine-artists-heading">Your Top Artists</h2>
                <p class="meta">The artists you've played most, all time.</p>
              </div>
            </div>
            <EmptyState v-if="myArtists.error" tone="error" icon="mic" :title="myArtists.error" :text="STREAM_RETRY" />
            <EmptyState v-else-if="myArtists.loading" tone="loading" icon="mic" title="Loading your top artists…" />
            <EmptyState
              v-else-if="!myArtists.items.length"
              icon="mic"
              title="No top artists yet"
              text="Your most-played artists appear here once you've listened to a few songs."
            >
              <router-link class="btn secondary" :to="{ name: 'Explore' }">Find music</router-link>
            </EmptyState>
            <template v-else>
              <ArtistRank :artists="shownMyArtists" label="Your top artists" />
              <button
                v-if="myArtists.items.length > MY_ARTISTS_COLLAPSED"
                type="button"
                class="btn secondary more"
                :aria-expanded="myArtistsExpanded ? 'true' : 'false'"
                @click="myArtistsExpanded = !myArtistsExpanded"
              >{{ myArtistsExpanded ? 'Show less' : `Show all (${myArtists.items.length})` }}</button>
            </template>
          </section>

          <section class="block" aria-labelledby="mine-albums-heading">
            <div class="section-head">
              <div>
                <h2 id="mine-albums-heading">Your Top Albums</h2>
                <p class="meta">The albums you've played most, all time.</p>
              </div>
            </div>
            <EmptyState v-if="myAlbums.error" tone="error" icon="disc" :title="myAlbums.error" />
            <EmptyState v-else-if="myAlbums.loading" tone="loading" icon="disc" title="Loading your top albums…" />
            <EmptyState
              v-else-if="!myAlbums.items.length"
              icon="disc"
              title="No top albums yet"
              text="Play songs that are on an album and your most played albums show up here."
            />
            <AlbumGrid v-else class="album-grid" :albums="myAlbums.items" />
          </section>
        </div>
      </div>
    </main>
    <AppFooter />
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref, watch } from 'vue'
import AlbumGrid from '@/components/AlbumGrid.vue'
import AppFooter from '@/components/AppFooter.vue'
import AppHeader from '@/components/AppHeader.vue'
import ArtistRank from '@/components/ArtistRank.vue'
import ChartFeature from '@/components/ChartFeature.vue'
import EmptyState from '@/components/EmptyState.vue'
import TrackRows from '@/components/TrackRows.vue'
import { useMusicStore } from '@/stores/music.js'
import { useUserStore } from '@/stores/user.js'
import { CHART_PERIODS, DEFAULT_PERIOD, fetchChartArtists, fetchChartSongs, fetchTopAlbums } from '@/utils/charts.js'
import { fetchTagOverview, fetchTagPieces, fetchTopTags, tagLabel } from '@/utils/explore.js'
import { STREAM_RETRY, useStreamRow } from '@/utils/streamRow.js'

// Every chart here is real data from the backend; nothing is mocked. The top tracks and artists come from
// GET /api/core/top and /api/core/top-artists (the backend works them out every 5 minutes) for the picked time frame,
// genres from the tag endpoints (30 days), and the "Your" charts from the account
const GENRE_COUNT = 12
const GENRE_SONGS = 10
const MY_ARTISTS_COLLAPSED = 5

const musicStore = useMusicStore()
const userStore = useUserStore()

async function load(state, fetcher, what, shape = (items) => items) {
  try {
    state.items = shape((await fetcher()) ?? [])
  } catch (err) {
    if (err.sessionEnded) return
    state.error = `We couldn't load ${what}.`
  } finally {
    state.loading = false
  }
}

// Top tracks and artists for the picked time frame. A failed artist chart just hides its column
const top = reactive({ items: [], loading: true, error: '' })
const topArtists = reactive({ items: [], loading: true })
const period = ref(DEFAULT_PERIOD)
let topRequest = 0

async function loadTop() {
  const id = ++topRequest
  Object.assign(top, { items: [], loading: true, error: '' })
  Object.assign(topArtists, { items: [], loading: true })
  fetchChartArtists(period.value)
    .then((items) => { if (id === topRequest) topArtists.items = items })
    .catch(() => {})
    .finally(() => { if (id === topRequest) topArtists.loading = false })
  try {
    const items = (await fetchChartSongs(period.value)) ?? []
    if (id === topRequest) top.items = items
  } catch (err) {
    if (id !== topRequest || err.sessionEnded) return
    top.error = "We couldn't load the top tracks."
  } finally {
    if (id === topRequest) top.loading = false
  }
}
watch(period, loadTop)

function playTop(index) {
  musicStore.playPieces(top.items, index)
}

// A genre: its songs (most played in the last 30 days) and artists (the tag overview), for the picked tag
const tags = reactive({ items: [], loading: true, error: '' })
const overview = reactive({ items: [], loading: true, error: '' })
const genre = ref('')
const genreSongs = reactive({ items: [], loading: true, error: '' })
const genreArtists = computed(() => overview.items.find((entry) => entry.tag === genre.value)?.topArtists ?? [])
let genreRequest = 0

watch(genre, async (tag) => {
  if (!tag) return
  const id = ++genreRequest
  Object.assign(genreSongs, { items: [], loading: true, error: '' })
  try {
    const page = await fetchTagPieces(tag)
    if (id !== genreRequest) return
    genreSongs.items = (page?.musicPieces ?? []).slice(0, GENRE_SONGS)
  } catch (err) {
    if (id !== genreRequest || err.sessionEnded) return
    genreSongs.error = `We couldn't load ${tagLabel(tag)} songs.`
  } finally {
    if (id === genreRequest) genreSongs.loading = false
  }
})

// You: the `top-artists` event for artists, and the albums endpoint for albums
const myArtists = useStreamRow('topArtists', 'artists', 'your top artists')
const myArtistsExpanded = ref(false)
const shownMyArtists = computed(() =>
  myArtistsExpanded.value ? myArtists.value.items : myArtists.value.items.slice(0, MY_ARTISTS_COLLAPSED),
)
const myAlbums = reactive({ items: [], loading: true, error: '' })

onMounted(async () => {
  loadTop()
  load(overview, fetchTagOverview, 'artists')
  load(myAlbums, () => fetchTopAlbums(userStore.userData?.username ?? ''), 'your top albums')
  await load(tags, fetchTopTags, 'genres and moods', (items) => items.slice(0, GENRE_COUNT))
  genre.value = tags.items[0] ?? ''
})
</script>

<style scoped>
h1 { font: 700 28px/34px var(--font-sans); margin: 0; }
h2 { font: 700 20px/28px var(--font-sans); margin: 0; }
h3 { font: 700 16px/24px var(--font-sans); margin: 0 0 var(--space-3); }
.meta { color: var(--ink-muted); font: 500 14px/20px var(--font-sans); margin: 0; }
.wrap { padding-left: var(--page-gutter); padding-right: var(--page-gutter); }
.below { padding-bottom: var(--space-8); }
.block { border-bottom: 1px solid var(--line); min-width: 0; padding: var(--space-8) 0; }
.block:last-child { border-bottom: 0; }
.section-head { align-items: flex-end; display: flex; flex-wrap: wrap; gap: var(--space-3) var(--space-6); justify-content: space-between; margin-bottom: var(--space-6); }
.hero { padding-top: var(--space-8); }
.hero .meta { margin-top: var(--space-1); }
.hero-row { align-items: flex-end; display: flex; flex-wrap: wrap; gap: var(--space-4) var(--space-6); justify-content: space-between; }
.period { align-items: center; display: flex; gap: var(--space-3); }
.period-label { color: var(--ink-muted); font: 600 14px/20px var(--font-sans); }
.select { background: var(--surface); border: 1px solid var(--line-strong); border-radius: var(--radius-sm); color: var(--ink); cursor: pointer; font: 600 14px/20px var(--font-sans); padding: 8px var(--space-3); }
.select:focus-visible { outline: 2px solid var(--focus-ring); outline-offset: 2px; }
.charts { column-gap: var(--space-8); display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); row-gap: var(--space-8); }
.chart { min-width: 0; }
.chart .section-head { align-items: flex-start; min-height: 56px; }
.col-head { color: var(--ink-muted); font: 600 12px/16px var(--font-sans); margin: var(--space-4) 0 var(--space-2); padding-right: var(--space-3); text-align: right; }
.see-all { color: var(--link); display: inline-block; font: 600 14px/20px var(--font-sans); margin-top: var(--space-4); text-decoration: none; }
.see-all:hover { text-decoration: underline; }
.see-all:focus-visible { outline: 2px solid var(--focus-ring); outline-offset: 2px; }
.more { margin-top: var(--space-6); }

.chips { display: flex; flex-wrap: wrap; gap: var(--space-2); margin-bottom: var(--space-6); }
.chip { background: var(--surface-alt); border: 0; border-radius: var(--radius-pill); color: var(--ink-muted); cursor: pointer; font: 600 14px/20px var(--font-sans); padding: var(--space-1) var(--space-4); transition: background var(--dur-fast) var(--ease), color var(--dur-fast) var(--ease); }
.chip:hover { color: var(--ink); }
.chip.active { background: var(--purple-soft); color: var(--link); }
.chip:focus-visible { outline: 2px solid var(--focus-ring); outline-offset: 2px; }
.genre { column-gap: var(--space-8); display: grid; grid-template-columns: minmax(0, 3fr) minmax(0, 2fr); row-gap: var(--space-6); }
.genre-col { min-width: 0; }

.split { column-gap: var(--space-8); display: grid; grid-template-columns: minmax(0, 3fr) minmax(0, 2fr); }
.split .block { border-bottom: 0; }
.below .album-grid { gap: var(--space-4); grid-template-columns: repeat(auto-fill, minmax(130px, 1fr)); }

@media (prefers-reduced-motion: reduce) {
  .chip { transition: none; }
}
@media (max-width: 1000px) {
  .charts, .genre, .split { grid-template-columns: minmax(0, 1fr); }
  .chart .section-head { min-height: 0; }
  .split .block { border-bottom: 1px solid var(--line); }
  .split .block:last-child { border-bottom: 0; }
}
@media (max-width: 720px) {
  .hero { padding-top: var(--space-6); }
  .block { padding: var(--space-6) 0; }
  .section-head { margin-bottom: var(--space-4); }
  .chips { flex-wrap: nowrap; margin-left: calc(var(--page-gutter) * -1); margin-right: calc(var(--page-gutter) * -1); overflow-x: auto; padding: 0 var(--page-gutter) var(--space-2); scrollbar-width: none; }
  .chip { flex: none; }
}
</style>
