<template>
  <div class="feature">
    <router-link class="pic" :to="to" tabindex="-1" aria-hidden="true">
      <img v-if="image" class="img" :src="resolveCoverURL(image)" alt="" loading="lazy" decoding="async" />
      <span v-else class="img img-empty">{{ title.charAt(0).toUpperCase() }}</span>
    </router-link>
    <div class="band">
      <span class="rk">1</span>
      <img v-if="image" class="thumb" :class="{ round }" :src="resolveCoverURL(image)" alt="" loading="lazy" decoding="async" />
      <span class="text">
        <router-link class="ti" :to="to">{{ title }}</router-link>
        <router-link v-if="subtitle && subtitleTo" class="sub" :to="subtitleTo">{{ subtitle }}</router-link>
        <span v-else-if="subtitle" class="sub">{{ subtitle }}</span>
      </span>
      <span v-if="count !== null" class="num">{{ count.toLocaleString('en-US') }}<span class="num-label"> plays</span></span>
      <button v-if="playLabel" type="button" class="play" :aria-label="playLabel" @click="$emit('play')">
        <svg width="14" height="14" viewBox="0 0 14 14" aria-hidden="true"><path d="M3 1.5v11l9-5.5z" fill="currentColor" /></svg>
      </button>
    </div>
  </div>
</template>

<script setup>
import { resolveCoverURL } from '@/utils/display.js'

// The first place of a chart, as Last.fm does it: a wide picture with a dark band along the bottom holding its rank,
// a small picture, the name and who it's by. `to` opens it; `playLabel` adds a play button that emits `play`
defineProps({
  image: { type: String, default: '' },
  title: { type: String, required: true },
  subtitle: { type: String, default: '' },
  to: { type: Object, required: true },
  subtitleTo: { type: Object, default: null },
  // The small picture is round, for an artist
  round: Boolean,
  count: { type: Number, default: null },
  playLabel: { type: String, default: '' },
})
defineEmits(['play'])
</script>

<style scoped>
.feature { aspect-ratio: 16 / 9; background: var(--purple-soft); border-radius: var(--radius-md); overflow: hidden; position: relative; }
.pic { display: block; height: 100%; width: 100%; }
.img { display: block; height: 100%; object-fit: cover; object-position: center 30%; width: 100%; }
.img-empty { align-items: center; color: var(--link); display: flex; font: 800 96px/1 var(--font-sans); justify-content: center; }
.band { align-items: center; background: var(--scrim); bottom: 0; color: var(--white); display: flex; gap: var(--space-3); left: 0; padding: var(--space-3) var(--space-4); position: absolute; right: 0; }
.rk { font: 700 14px/20px var(--font-sans); text-align: center; width: 20px; }
.thumb { border-radius: var(--radius-sm); flex: none; height: 48px; object-fit: cover; width: 48px; }
.thumb.round { border-radius: var(--radius-pill); }
.text { display: flex; flex: 1; flex-direction: column; min-width: 0; }
.ti { color: var(--white); font: 700 18px/26px var(--font-sans); overflow: hidden; text-decoration: none; text-overflow: ellipsis; white-space: nowrap; }
.sub { color: var(--white); font: 500 14px/20px var(--font-sans); opacity: 0.85; overflow: hidden; text-decoration: none; text-overflow: ellipsis; white-space: nowrap; }
a.ti:hover, a.sub:hover { text-decoration: underline; }
a.ti:focus-visible, a.sub:focus-visible, .play:focus-visible { outline: 2px solid var(--white); outline-offset: 2px; }
.num { flex: none; font: 600 14px/20px var(--font-sans); }
.num-label { font-weight: 500; opacity: 0.85; }
.play { align-items: center; background: var(--primary); border: 0; border-radius: var(--radius-pill); color: var(--on-primary); cursor: pointer; display: flex; flex: none; height: 40px; justify-content: center; padding: 0; width: 40px; }
.play:hover { background: var(--purple-hover); }

@media (max-width: 720px) {
  .band { gap: var(--space-2); padding: var(--space-2) var(--space-3); }
  .thumb { height: 40px; width: 40px; }
  .ti { font-size: 16px; line-height: 24px; }
  .num-label { display: none; }
}
</style>
