<template>
  <div ref="root" class="piece-menu">
    <button
      ref="button"
      type="button"
      class="btn secondary more"
      :aria-label="`More options for ${piece.name}`"
      aria-haspopup="menu"
      :aria-expanded="open ? 'true' : 'false'"
      @click="toggle"
    >
      <svg class="dots" viewBox="0 0 24 24" aria-hidden="true"><circle cx="5" cy="12" r="1.8" /><circle cx="12" cy="12" r="1.8" /><circle cx="19" cy="12" r="1.8" /></svg>
    </button>

    <div v-if="open" ref="menu" class="menu" role="menu" aria-label="Add to playlist" @keydown="onKeydown">
      <p class="menu-title" aria-hidden="true">Add to Playlist</p>
      <button type="button" class="menu-item new" role="menuitem" tabindex="-1" @click="newPlaylist">
        <span class="new-icon" aria-hidden="true"><svg viewBox="0 0 24 24"><path d="M12 5v14" /><path d="M5 12h14" /></svg></span>
        <span class="menu-name">New Playlist</span>
      </button>
      <p v-if="library === null" class="menu-empty">Loading your playlists…</p>
      <p v-else-if="!playlists.length" class="menu-empty">You don't have any playlists yet.</p>
      <div v-else class="menu-list">
        <button
          v-for="target in playlists"
          :key="target.playlistId"
          type="button"
          class="menu-item"
          role="menuitem"
          tabindex="-1"
          :disabled="adding === target.playlistId"
          @click="addTo(target)"
        >
          <img v-if="target.playlistCoverUrl" class="menu-cover" :src="resolveCoverURL(target.playlistCoverUrl)" alt="" loading="lazy" decoding="async" />
          <span v-else class="menu-cover" aria-hidden="true"></span>
          <span class="menu-text">
            <span class="menu-name">{{ target.playlistName }}</span>
            <span class="menu-count">{{ target.totalPieces === 1 ? '1 song' : `${target.totalPieces} songs` }}</span>
          </span>
          <svg v-if="added.has(target.playlistId)" class="tick" viewBox="0 0 24 24" aria-label="Added"><path d="M20 6 9 17l-5-5" /></svg>
        </button>
      </div>
    </div>
  </div>
</template>

<script setup>
// The three dots beside a song's Play button: add it to one of your playlists, or start a new playlist with it
// (the create page takes the song along and adds it once the playlist exists)
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { useEventsStore } from '@/stores/events.js'
import { useNotificationStore } from '@/stores/notification.js'
import { useUserStore } from '@/stores/user.js'
import { resolveCoverURL } from '@/utils/display.js'
import { addPiecesToPlaylist } from '@/utils/music.js'
import { addablePlaylists } from '@/utils/recommendations.js'

// { musicPieceId, name }
const props = defineProps({ piece: { type: Object, required: true } })

const router = useRouter()
const eventsStore = useEventsStore()
const notification = useNotificationStore()
const userStore = useUserStore()

const root = ref(null)
const button = ref(null)
const menu = ref(null)
const open = ref(false)
const adding = ref(null)
// Playlists this song was added to from this menu, for the check marks
const added = reactive(new Set())

const library = computed(() => eventsStore.library)
const playlists = computed(() => addablePlaylists(library.value, userStore.userData?.username))

const items = () => (menu.value ? [...menu.value.querySelectorAll('[role="menuitem"]:not([disabled])')] : [])

async function toggle() {
  if (open.value) return close(true)
  open.value = true
  await nextTick()
  items()[0]?.focus()
}

function close(refocus = false) {
  if (!open.value) return
  open.value = false
  if (refocus) button.value?.focus()
}

function onKeydown(e) {
  const list = items()
  const i = list.indexOf(document.activeElement)
  if (e.key === 'Escape') {
    e.preventDefault()
    e.stopPropagation()
    close(true)
  } else if (e.key === 'ArrowDown' && list.length) {
    e.preventDefault()
    list[(i + 1) % list.length].focus()
  } else if (e.key === 'ArrowUp' && list.length) {
    e.preventDefault()
    list[(i - 1 + list.length) % list.length].focus()
  } else if (e.key === 'Tab') {
    close()
  }
}

async function addTo(target) {
  if (adding.value) return
  adding.value = target.playlistId
  try {
    const result = await addPiecesToPlaylist(target.playlistId, [props.piece.musicPieceId])
    close(true)
    if (result.failedCount) {
      notification.neutral(`"${props.piece.name}" is already in ${target.playlistName}, or can't be added to it.`)
      return
    }
    added.add(target.playlistId)
    notification.success(`Added "${props.piece.name}" to ${target.playlistName}.`)
  } catch (err) {
    if (err.sessionEnded) return
    close(true)
    notification.error(`We couldn't add "${props.piece.name}" to ${target.playlistName}. Check that the server is running, then try again.`)
  } finally {
    adding.value = null
  }
}

function newPlaylist() {
  close()
  router.push({ name: 'Create', query: { add: props.piece.musicPieceId, addName: props.piece.name } })
}

function closeOnOutside(e) {
  if (open.value && !root.value?.contains(e.target)) close()
}

onMounted(() => document.addEventListener('pointerdown', closeOnOutside))
onBeforeUnmount(() => document.removeEventListener('pointerdown', closeOnOutside))
</script>

<style scoped>
.piece-menu { position: relative; }
.more { padding-left: var(--space-3); padding-right: var(--space-3); }
.dots { fill: currentColor; height: 20px; width: 20px; }

/* Same menu look as the playlist page's menus */
.menu { background: var(--surface); border: 1px solid var(--line); border-radius: var(--radius-md); box-shadow: 0 8px 24px rgba(0, 0, 0, 0.16); min-width: 280px; padding: var(--space-1) 0; position: absolute; right: 0; top: calc(100% + var(--space-1)); z-index: 20; }
.menu-title { color: var(--ink-muted); font: 600 12px/16px var(--font-sans); margin: 0; padding: var(--space-2) var(--space-4) var(--space-1); }
.menu-empty { color: var(--ink-muted); font: 500 14px/20px var(--font-sans); margin: 0; padding: var(--space-2) var(--space-4) var(--space-3); }
.menu-list { border-top: 1px solid var(--line); max-height: 248px; overflow-y: auto; }
.menu-item { align-items: center; background: none; border: 0; color: var(--ink); cursor: pointer; display: grid; gap: var(--space-3); grid-template-columns: 32px minmax(0, 1fr) 20px; min-height: 44px; padding: var(--space-1) var(--space-4); text-align: left; width: 100%; }
.menu-item:hover, .menu-item:focus-visible { background: var(--surface-alt); outline: none; }
.menu-item:disabled { cursor: wait; opacity: 0.6; }
.menu-item.new { grid-template-columns: 32px minmax(0, 1fr); }
.new-icon { align-items: center; background: var(--purple-soft); border-radius: var(--radius-sm); color: var(--link); display: flex; height: 32px; justify-content: center; width: 32px; }
.new-icon svg { fill: none; height: 18px; stroke: currentColor; stroke-linecap: round; stroke-width: 2.5; width: 18px; }
.menu-cover { background: var(--surface-alt); border-radius: var(--radius-sm); display: block; height: 32px; object-fit: cover; width: 32px; }
.menu-text { min-width: 0; }
.menu-name { display: block; font: 600 14px/20px var(--font-sans); overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.menu-count { color: var(--ink-muted); display: block; font: 500 12px/16px var(--font-sans); }
.tick { color: var(--success); fill: none; height: 20px; stroke: currentColor; stroke-linecap: round; stroke-linejoin: round; stroke-width: 2.5; width: 20px; }

/* On a phone the menu rises from the bottom, above the player, so it can't run off either side */
@media (max-width: 720px) {
  .menu { bottom: calc(var(--tab-bar-space, 0px) + var(--space-4)); left: var(--space-4); max-height: 70dvh; min-width: 0; overflow-y: auto; position: fixed; right: var(--space-4); top: auto; z-index: 150; }
  .menu-list { max-height: none; overflow: visible; }
}
</style>
