<template>
  <section v-if="people.length" class="suggest" aria-labelledby="friends-suggest">
    <h2 id="friends-suggest">People Who Hear It Too</h2>
    <ul>
      <li v-for="{ user, compatibility, sharedArtists, sharedTags } in people" :key="user.userId" class="person">
        <router-link class="who" :to="{ name: 'Profile', params: { username: user.username } }" :title="user.username">
          <img v-if="user.pfpUrl" class="av" :src="resolveCoverURL(user.pfpUrl)" alt="" loading="lazy" decoding="async" />
          <span v-else class="av" aria-hidden="true">{{ user.username.charAt(0).toUpperCase() }}</span>
          <span class="name">{{ user.username }}</span>
        </router-link>
        <div class="meter" role="img" :aria-label="`${compatibility} percent compatible`"><span class="fill" :style="{ width: `${compatibility}%` }"></span></div>
        <p class="score"><b>{{ compatibilityLevel(compatibility).label }}</b> · {{ compatibility }}%</p>
        <p class="shared" :title="sharedText(sharedArtists, sharedTags)">{{ sharedText(sharedArtists, sharedTags) }}</p>
        <button
          type="button"
          class="btn secondary small"
          :aria-pressed="followed[user.userId] ? 'true' : 'false'"
          :aria-label="`${followed[user.userId] ? 'Unfollow' : 'Follow'} ${user.username}`"
          :disabled="busy.has(user.userId)"
          @click="toggle(user)"
        >{{ followed[user.userId] ? 'Following' : 'Follow' }}</button>
      </li>
    </ul>
    <p v-if="error" class="error" role="alert">{{ error }}</p>
  </section>
</template>

<script setup>
import { computed, reactive, ref } from 'vue'
import { resolveCoverURL } from '@/utils/display.js'
import { setFollowing } from '@/utils/follows.js'
import { compatibilityLevel } from '@/utils/matches.js'
import { useStreamRow } from '@/utils/streamRow.js'

// People with similar taste that you don't follow yet (the `matches` event). Hidden until there are some
const emit = defineEmits(['followed'])

const SHOWN = 4
const matches = useStreamRow('matches', 'matches', 'people who hear it too')
const people = computed(() => matches.value.items.slice(0, SHOWN))
const followed = reactive({})
const busy = reactive(new Set())
const error = ref('')

const sharedText = (artists, tags) => (artists?.length ? artists.map((artist) => artist.artistName) : tags ?? []).join(', ')

async function toggle(user) {
  const follow = !followed[user.userId]
  error.value = ''
  busy.add(user.userId)
  try {
    await setFollowing(user.username, follow)
    followed[user.userId] = follow
    // They may now be a friend, so the page can ask again
    emit('followed')
  } catch (err) {
    if (!err.sessionEnded) error.value = `We couldn't ${follow ? 'follow' : 'unfollow'} ${user.username}. Try again in a moment.`
  } finally {
    busy.delete(user.userId)
  }
}
</script>

<style scoped>
h2 { font: 700 20px/28px var(--font-sans); margin: 0 0 var(--space-3); }
ul { display: grid; gap: var(--space-4); grid-template-columns: repeat(4, minmax(0, 1fr)); list-style: none; margin: 0; padding: 0; }
.person { align-items: center; background: var(--surface-alt); border-radius: var(--radius-md); display: flex; flex-direction: column; gap: var(--space-2); min-width: 0; padding: var(--space-4) var(--space-3); text-align: center; }
.who { align-items: center; color: var(--ink); display: flex; flex-direction: column; gap: var(--space-2); max-width: 100%; text-decoration: none; }
.who:focus-visible { outline: 2px solid var(--focus-ring); outline-offset: 2px; }
.who:hover .name { color: var(--link); text-decoration: underline; }
.av { align-items: center; background: var(--primary); border-radius: var(--radius-pill); color: var(--on-primary); display: flex; font: 700 22px/1 var(--font-sans); height: 64px; justify-content: center; object-fit: cover; width: 64px; }
.name { font: 700 15px/22px var(--font-sans); max-width: 100%; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.meter { background: var(--line); border-radius: var(--radius-pill); height: 8px; overflow: hidden; width: 100%; }
.fill { background: var(--primary); display: block; height: 100%; }
.score { color: var(--ink-muted); font: 500 14px/20px var(--font-sans); margin: 0; }
.score b { color: var(--link); font-weight: 600; }
.shared { color: var(--ink-muted); font: 500 14px/20px var(--font-sans); margin: 0; max-width: 100%; min-height: 20px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.btn.small { font-size: 14px; padding: 6px 16px; }
.error { color: var(--ink); font: 500 14px/20px var(--font-sans); margin: var(--space-2) 0 0; }

@media (max-width: 720px) {
  ul { display: flex; overflow-x: auto; padding: 2px; scroll-snap-type: x mandatory; }
  .person { flex: 0 0 150px; scroll-snap-align: start; }
}
</style>
