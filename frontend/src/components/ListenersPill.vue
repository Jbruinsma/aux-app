<template>
  <div v-if="faces.length" class="listeners" :class="`listeners-${variant}`">
    <button ref="trigger" type="button" class="trigger" :popovertarget="listId" :aria-label="sentence" :title="sentence">
      <!-- Tells the two apart when there's only room for faces -->
      <svg v-if="following" class="headphones" viewBox="0 0 24 24" aria-hidden="true"><path d="M3 14h3a2 2 0 0 1 2 2v3a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-7a9 9 0 0 1 18 0v7a2 2 0 0 1-2 2h-1a2 2 0 0 1-2-2v-3a2 2 0 0 1 2-2h3" /></svg>
      <span class="faces" aria-hidden="true">
        <template v-for="person in faces.slice(0, MAX_FACES)" :key="person.userId">
          <img v-if="person.pfpUrl" class="face" :src="resolveCoverURL(person.pfpUrl)" alt="" loading="lazy" decoding="async" />
          <span v-else class="face">{{ initial(person) }}</span>
        </template>
        <span v-if="faces.length > MAX_FACES" class="face extra">+{{ faces.length - MAX_FACES }}</span>
      </span>
      <span class="text" aria-hidden="true">
        <template v-if="following"><span class="rest">Listening along with </span><span class="who">{{ following.username }}</span></template>
        <span v-else-if="variant === 'chip' && people.length > 1" class="rest">{{ people.length }} listening along</span>
        <template v-else>
          <span class="who">{{ people[0].username }}</span>
          <template v-if="people.length === 1"><span class="rest"> is listening along</span></template>
          <template v-else>
            <span class="rest short"> +{{ others }} listening along</span>
            <span class="rest long"> and {{ others }} {{ others === 1 ? 'other' : 'others' }} are listening along</span>
          </template>
        </template>
      </span>
    </button>

    <div :id="listId" ref="list" popover class="list" aria-label="Listen Along" @beforetoggle="place" @keydown.esc.stop>
      <template v-for="group in groups" :key="group.title">
        <p class="heading">{{ group.title }}</p>
        <ul>
          <li v-for="person in group.people" :key="person.userId">
            <router-link class="row" :to="{ name: 'Profile', params: { username: person.username } }" @click="list.hidePopover?.()">
              <img v-if="person.pfpUrl" class="face" :src="resolveCoverURL(person.pfpUrl)" alt="" loading="lazy" decoding="async" />
              <span v-else class="face" aria-hidden="true">{{ initial(person) }}</span>
              <span class="row-name">{{ person.username }}</span>
            </router-link>
          </li>
        </ul>
        <button v-if="group.canStop" type="button" class="stop" @click="stop">Stop Listening Along</button>
      </template>
    </div>
  </div>
</template>

<script setup>
// Listen Along, shown in every view of the player: who you're listening along with (stores/listenAlong.js), else who is
// listening along with you (the `listeners` event). Pressing it lists them, and is where you stop. Renders nothing while
// neither is happening. `variant`: 'bar' (desktop player, only faces when it's short on room), 'chip' (desktop player
// hidden), 'full' (full-screen views) or 'strip' (top of the mobile mini player)
import { computed, ref, useId } from 'vue'
import { useEventsStore } from '@/stores/events.js'
import { useListenAlongStore } from '@/stores/listenAlong.js'
import { resolveCoverURL } from '@/utils/display.js'

defineProps({
  variant: { type: String, default: 'bar' },
})

const MAX_FACES = 3
const LIST_WIDTH = 280

const events = useEventsStore()
const along = useListenAlongStore()
const following = computed(() => along.friend)
const people = computed(() => events.listeners?.listeners ?? [])
const faces = computed(() => (following.value ? [following.value] : people.value))
const others = computed(() => people.value.length - 1)
const sentence = computed(() => {
  if (following.value) return `Listening along with ${following.value.username}`
  const [first] = people.value
  if (!first) return ''
  if (!others.value) return `${first.username} is listening along`
  return `${first.username} and ${others.value} ${others.value === 1 ? 'other' : 'others'} are listening along`
})
// Both can be true at once: someone can follow you while you follow someone else
const groups = computed(() => [
  following.value && { title: "You're Listening Along with", people: [following.value], canStop: true },
  people.value.length && { title: 'Listening Along with You', people: people.value },
].filter(Boolean))

const listId = `listeners-${useId()}`
const trigger = ref(null)
const list = ref(null)

function initial(person) {
  return person.username.charAt(0).toUpperCase()
}

function stop() {
  list.value.hidePopover?.()
  along.stop()
}

// Opens beside the button, on whichever side has more room, and stays inside the window
function place(event) {
  if (event.newState !== 'open') return
  const at = trigger.value.getBoundingClientRect()
  const width = Math.min(LIST_WIDTH, window.innerWidth - 32)
  const above = at.top > window.innerHeight / 2
  Object.assign(list.value.style, {
    bottom: above ? `${window.innerHeight - at.top + 8}px` : 'auto',
    left: `${Math.max(16, Math.min(at.left, window.innerWidth - width - 16))}px`,
    top: above ? 'auto' : `${at.bottom + 8}px`,
    width: `${width}px`,
  })
}
</script>

<style scoped>
.listeners { display: flex; font-family: var(--font-sans); min-width: 0; }
.trigger { align-items: center; background: var(--purple-soft); border: 0; border-radius: var(--radius-pill); color: var(--link); cursor: pointer; display: flex; font: 600 13px/20px var(--font-sans); gap: var(--space-2); max-width: 100%; min-width: 0; padding: var(--space-1) var(--space-3) var(--space-1) var(--space-1); }
.trigger:hover .who { text-decoration: underline; }
.trigger:focus-visible, .row:focus-visible { outline: 2px solid var(--focus-ring); outline-offset: 2px; }
.headphones { fill: none; flex: none; height: 16px; margin-left: var(--space-1); stroke: currentColor; stroke-linecap: round; stroke-linejoin: round; stroke-width: 2; width: 16px; }
.faces { display: flex; flex: none; }
.face { align-items: center; background: var(--primary); border-radius: var(--radius-pill); color: var(--on-primary); display: flex; flex: none; font: 700 11px/1 var(--font-sans); height: 24px; justify-content: center; object-fit: cover; width: 24px; }
.faces .face { border: 2px solid var(--purple-soft); box-sizing: content-box; height: 20px; width: 20px; }
.faces .face + .face { margin-left: -8px; }
.faces .extra { font-size: 10px; }
.text { display: flex; min-width: 0; white-space: pre; }
/* A long username gives way first, so what's happening can always be read */
.who { flex: 0 1 auto; max-width: 18ch; min-width: 3ch; overflow: hidden; text-overflow: ellipsis; }
.rest { flex: none; }
.short { display: none; }
.listeners-bar .short, .listeners-strip .short { display: inline; }
.listeners-bar .long, .listeners-strip .long { display: none; }
.listeners-chip .trigger { border: 1px solid var(--primary); height: 36px; }
.listeners-chip .who { max-width: 14ch; }
.listeners-strip .trigger { border-radius: 0; font-size: 12px; height: 30px; line-height: 16px; padding: 0 var(--space-3) 0 var(--space-2); width: 100%; }
.listeners-strip .trigger:focus-visible { outline-offset: -2px; }
.listeners-strip .faces .face { height: 16px; width: 16px; }

.list { background: var(--surface); border: 1px solid var(--line); border-radius: var(--radius-md); box-shadow: 0 8px 24px rgba(0, 0, 0, 0.16); color: var(--ink); inset: auto; margin: 0; max-height: min(320px, 50vh); overflow-y: auto; padding: var(--space-3); position: fixed; }
.heading { font: 700 14px/20px var(--font-sans); margin: 0 0 var(--space-1); }
.list ul + .heading, .stop + .heading { margin-top: var(--space-3); }
.list ul { list-style: none; margin: 0; padding: 0; }
.row { align-items: center; border-radius: var(--radius-sm); color: var(--ink); display: flex; font: 600 14px/20px var(--font-sans); gap: var(--space-3); min-height: 44px; text-decoration: none; }
.row .face { font-size: 14px; height: 32px; width: 32px; }
.row-name { min-width: 0; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.row:hover .row-name { color: var(--link); text-decoration: underline; }
.stop { background: none; border: 1px solid var(--line-strong); border-radius: var(--radius-sm); color: var(--ink); cursor: pointer; font: 600 14px/20px var(--font-sans); margin-top: var(--space-2); min-height: 40px; width: 100%; }
.stop:hover { background: var(--surface-alt); }
.stop:focus-visible { outline: 2px solid var(--focus-ring); outline-offset: 2px; }

/* The desktop player's song side (BottomPlayer.vue) narrows with the window; there the faces stand on their own */
@container player-song (max-width: 480px) {
  .listeners-bar .text { display: none; }
  .listeners-bar .trigger { padding-right: var(--space-1); }
}
@media (max-width: 720px) {
  .listeners-full .short { display: inline; }
  .listeners-full .long { display: none; }
}
</style>
