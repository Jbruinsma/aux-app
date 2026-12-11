<template>
  <ol class="rows" :class="{ counted: hasCounts }" :aria-label="label">
    <li v-for="(artist, index) in artists" :key="artist.artistId" class="row">
      <router-link class="link" :to="{ name: 'Artist', params: { artistId: artist.artistId } }">
        <span class="rk">{{ start + index }}</span>
        <img v-if="artist.artistPfpUrl" class="av" :src="resolveCoverURL(artist.artistPfpUrl)" alt="" loading="lazy" decoding="async" />
        <span v-else class="av av-empty" aria-hidden="true">{{ artist.artistName.charAt(0).toUpperCase() }}</span>
        <span class="name">{{ artist.artistName }}</span>
        <span v-if="hasCounts" class="num">{{ (artist.playCount ?? 0).toLocaleString('en-US') }}</span>
      </router-link>
    </li>
  </ol>
</template>

<script setup>
import { computed } from 'vue'
import { resolveCoverURL } from '@/utils/display.js'

// A ranked list of artists, each linking to its page: rank, round picture, name. When the artists carry `playCount`,
// the number sits in a column at the end of the row (the caller labels the column), like TrackRows' number mode
const props = defineProps({
  // [ArtistSummary], with `playCount` when there is one
  artists: { type: Array, required: true },
  label: { type: String, required: true },
  // Rank of the first row, for a list that starts below a featured first place
  start: { type: Number, default: 1 },
})

const hasCounts = computed(() => props.artists.some((artist) => typeof artist.playCount === 'number'))
</script>

<style scoped>
.rows { --cols: 20px 44px minmax(0, 1fr); list-style: none; margin: 0; padding: 0; }
.rows.counted { --cols: 20px 44px minmax(0, 1fr) 80px; }
.row { border-bottom: 1px solid var(--line); }
.row:first-child { border-top: 1px solid var(--line); }
.link { align-items: center; color: var(--ink); display: grid; gap: var(--space-3); grid-template-columns: var(--cols); padding: var(--space-2) var(--space-3); text-decoration: none; }
.link:hover { background: var(--surface-alt); }
.link:hover .name { color: var(--link); }
.link:focus-visible { outline: 2px solid var(--focus-ring); outline-offset: -2px; }
.rk, .num { color: var(--ink-muted); font: 500 14px/20px var(--font-sans); text-align: right; }
.av { aspect-ratio: 1; background: var(--surface-alt); border-radius: var(--radius-pill); display: block; height: 44px; object-fit: cover; width: 44px; }
.av-empty { background: var(--purple-soft); color: var(--link); display: grid; font: 700 17px/1 var(--font-sans); place-items: center; }
.name { font: 600 15px/22px var(--font-sans); overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }

@media (max-width: 720px) {
  .rows.counted { --cols: 20px 44px minmax(0, 1fr) 64px; }
}
</style>
