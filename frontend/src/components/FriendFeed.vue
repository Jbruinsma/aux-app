<template>
  <section v-if="top" class="spot" :style="glow ? { '--glow': glow } : null" aria-label="Latest play">
    <router-link class="spot-art" :to="pieceRoute(top)" tabindex="-1" aria-hidden="true">
      <img v-if="cover" :src="cover" alt="" loading="lazy" decoding="async" />
      <span v-else class="art-empty">
        <svg viewBox="0 0 24 24"><path d="M9 18V5l12-2v13" /><circle cx="6" cy="18" r="3" /><circle cx="18" cy="16" r="3" /></svg>
      </span>
    </router-link>
    <div class="spot-text">
      <p class="spot-who">
        <img v-if="top.pfpUrl" class="av small" :src="resolveCoverURL(top.pfpUrl)" alt="" loading="lazy" decoding="async" />
        <span v-else class="av small" aria-hidden="true">{{ initial(top) }}</span>
        <span><router-link class="spot-name" :to="profileRoute(top)">{{ top.username }}</router-link> played this {{ playedWhen }}</span>
      </p>
      <router-link class="spot-title" :to="pieceRoute(top)">{{ top.listen.musicPiece.name }}</router-link>
      <p v-if="top.listen.musicPiece.artistSummary" class="spot-sub">
        <router-link class="link" :to="artistRoute(top)">{{ top.listen.musicPiece.artistSummary.artistName }}</router-link>
        <template v-if="top.listen.musicPiece.album?.albumName"> · {{ top.listen.musicPiece.album.albumName }}</template>
      </p>
      <button type="button" class="btn primary spot-play" :aria-label="`Play ${top.listen.musicPiece.name}`" @click="play(0)">
        <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M7 4.5v15l12.5-7.5z" /></svg>Play
      </button>
    </div>
  </section>

  <section v-if="rows.length" class="activity" aria-labelledby="friends-activity">
    <h2 id="friends-activity">Friend Activity</h2>
    <ul>
      <li v-for="(row, index) in shown" :key="`${row.userId} ${row.listen.musicPiece.musicPieceId}`" class="row">
        <router-link class="av-wrap" :to="profileRoute(row)" tabindex="-1" aria-hidden="true">
          <img v-if="row.pfpUrl" class="av" :src="resolveCoverURL(row.pfpUrl)" alt="" loading="lazy" decoding="async" />
          <span v-else class="av">{{ initial(row) }}</span>
          <span v-if="online.has(row.userId)" class="dot"></span>
        </router-link>
        <router-link class="row-art" :to="pieceRoute(row)" tabindex="-1" aria-hidden="true">
          <img v-if="row.listen.musicPiece.coverUrl" :src="resolveCoverURL(row.listen.musicPiece.coverUrl)" alt="" loading="lazy" decoding="async" />
          <span v-else class="art-empty">
            <svg viewBox="0 0 24 24"><path d="M9 18V5l12-2v13" /><circle cx="6" cy="18" r="3" /><circle cx="18" cy="16" r="3" /></svg>
          </span>
        </router-link>
        <div class="row-song">
          <router-link class="row-title" :class="{ on: isCurrent(row) }" :to="pieceRoute(row)" :title="row.listen.musicPiece.name">{{ row.listen.musicPiece.name }}</router-link>
          <router-link v-if="row.listen.musicPiece.artistSummary" class="row-artist" :to="artistRoute(row)">{{ row.listen.musicPiece.artistSummary.artistName }}</router-link>
        </div>
        <div class="row-who">
          <router-link class="row-name" :to="profileRoute(row)" :title="row.username">{{ row.username }}</router-link>
          <span class="row-when">{{ playedAway(row.listen.at, now) }}</span>
        </div>
        <button type="button" class="row-play" :aria-label="`Play ${row.listen.musicPiece.name}`" @click="play(index + (top ? 1 : 0))">
          <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M7 4.5v15l12.5-7.5z" /></svg>
        </button>
      </li>
    </ul>
    <button v-if="rows.length > shown.length" type="button" class="activity-more" @click="expanded = true">Show more</button>
  </section>
</template>

<script setup>
import { computed, ref } from 'vue'
import { useMusicStore } from '@/stores/music.js'
import { useCoverColor } from '@/utils/coverColor.js'
import { resolveCoverURL } from '@/utils/display.js'
import { playedAgo, playedAway } from '@/utils/friends.js'

// What friends have played, newest first. With `spotlight` (nobody is listening right now) the newest play is shown
// big, tinted with its cover's color, and the list starts after it
const props = defineProps({
  // [{ userId, username, pfpUrl, listen: { musicPiece, at } }], newest first
  items: { type: Array, required: true },
  // userIds of friends who are online
  online: { type: Set, default: () => new Set() },
  now: { type: Number, required: true },
  spotlight: { type: Boolean, default: false },
})

const SHOWN = 5
const musicStore = useMusicStore()
const expanded = ref(false)

const top = computed(() => (props.spotlight ? props.items[0] ?? null : null))
const rows = computed(() => props.items.slice(top.value ? 1 : 0))
const shown = computed(() => (expanded.value ? rows.value : rows.value.slice(0, SHOWN)))
const cover = computed(() => {
  const url = top.value?.listen.musicPiece.coverUrl
  return url ? resolveCoverURL(url) : ''
})
const glow = useCoverColor(() => cover.value)
// "just now", "8 hours ago", "yesterday", "on November 3"
const playedWhen = computed(() => {
  const ago = playedAgo(top.value?.listen.at, props.now)
  if (/^(Just|Yesterday)/.test(ago)) return ago.toLowerCase()
  return /^\D/.test(ago) ? `on ${ago}` : ago
})

const play = (index) => musicStore.playPieces(props.items.map((row) => row.listen.musicPiece), index)
const pieceRoute = (row) => ({ name: 'Piece', params: { musicPieceId: row.listen.musicPiece.musicPieceId } })
const artistRoute = (row) => ({ name: 'Artist', params: { artistId: row.listen.musicPiece.artistSummary.artistId } })
const profileRoute = (row) => ({ name: 'Profile', params: { username: row.username } })
const initial = (row) => row.username.charAt(0).toUpperCase()
const isCurrent = (row) => musicStore.currentMusicPiece?.uuid === row.listen.musicPiece.musicPieceId
</script>

<style scoped>
a { text-decoration: none; }
a:focus-visible, button:focus-visible { outline: 2px solid var(--focus-ring); outline-offset: 2px; }
h2 { font: 700 20px/28px var(--font-sans); margin: 0 0 var(--space-3); }
ul { list-style: none; margin: 0; padding: 0; }
.av { align-items: center; background: var(--primary); border-radius: var(--radius-pill); color: var(--on-primary); display: flex; font: 700 14px/1 var(--font-sans); height: 100%; justify-content: center; object-fit: cover; width: 100%; }
.av.small { flex: none; font-size: 11px; height: 24px; width: 24px; }
.art-empty { align-items: center; background: var(--surface-alt); color: var(--ink-muted); display: flex; height: 100%; justify-content: center; }
.art-empty svg { fill: none; height: 40%; stroke: currentColor; stroke-linecap: round; stroke-linejoin: round; stroke-width: 1.5; width: 40%; }

.spot { align-items: center; background: linear-gradient(110deg, color-mix(in srgb, var(--glow, var(--primary)) 38%, var(--surface-alt)), var(--surface-alt) 75%); border-radius: var(--radius-md); display: flex; gap: var(--space-6); padding: var(--space-6); }
.spot-art { aspect-ratio: 1; border-radius: var(--radius-sm); box-shadow: 0 12px 32px rgba(0, 0, 0, 0.35); flex: none; overflow: hidden; width: 200px; }
.spot-art img { display: block; height: 100%; object-fit: cover; width: 100%; }
.spot-text { align-items: flex-start; display: flex; flex-direction: column; gap: var(--space-2); min-width: 0; }
.spot-who { align-items: center; display: flex; font: 500 14px/20px var(--font-sans); gap: var(--space-2); margin: 0; overflow-wrap: anywhere; }
.spot-name { color: var(--ink); font-weight: 700; }
.spot-name:hover, .spot-title:hover, .link:hover { text-decoration: underline; }
.spot-title { color: var(--ink); display: -webkit-box; font: 800 32px/40px var(--font-sans); overflow: hidden; overflow-wrap: anywhere; -webkit-box-orient: vertical; -webkit-line-clamp: 2; }
.spot-sub { font: 500 14px/20px var(--font-sans); margin: 0; overflow-wrap: anywhere; }
.link { color: var(--ink); }
.spot .btn.spot-play { align-items: center; display: inline-flex; gap: var(--space-2); margin-top: var(--space-2); }
.spot-play svg { fill: currentColor; height: 14px; width: 14px; }

.row { align-items: center; border-top: 1px solid var(--line); display: flex; gap: var(--space-3); padding: var(--space-2) 0; }
.av-wrap { display: block; flex: none; height: 32px; position: relative; width: 32px; }
.dot { background: var(--link); border: 2px solid var(--surface); border-radius: var(--radius-pill); bottom: -2px; box-sizing: border-box; height: 12px; position: absolute; right: -2px; width: 12px; }
.row-art { border-radius: var(--radius-sm); flex: none; height: 48px; overflow: hidden; width: 48px; }
.row-art img { display: block; height: 100%; object-fit: cover; width: 100%; }
.row-song { align-items: flex-start; display: flex; flex: 1; flex-direction: column; min-width: 0; }
.row-who { align-items: flex-end; display: flex; flex-direction: column; max-width: 35%; min-width: 0; }
.row-title, .row-artist, .row-name { font: 500 14px/20px var(--font-sans); max-width: 100%; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.row-title, .row-name { color: var(--ink); font-weight: 700; }
.row-title.on { color: var(--link); }
.row-artist, .row-when { color: var(--ink-muted); }
.row-title:hover, .row-artist:hover, .row-name:hover { text-decoration: underline; }
.row-when { font: 500 14px/20px var(--font-sans); white-space: nowrap; }
.row-play { align-items: center; background: none; border: 1px solid var(--line-strong); border-radius: var(--radius-pill); color: var(--ink); cursor: pointer; display: flex; flex: none; height: 32px; justify-content: center; padding: 0; width: 32px; }
.row-play:hover { background: var(--surface-alt); }
.row-play svg { fill: currentColor; height: 14px; width: 14px; }
.activity-more { background: none; border: 0; color: var(--link); cursor: pointer; font: 600 14px/20px var(--font-sans); margin-top: var(--space-2); padding: 0; }
.activity-more:hover { text-decoration: underline; }

@media (max-width: 720px) {
  .spot { flex-direction: column; text-align: center; }
  .spot-art { width: min(200px, 100%); }
  .spot-text { align-items: center; max-width: 100%; }
  .row-play { display: none; }
}
</style>
