<template>
  <section class="find" aria-labelledby="find-heading">
    <h2 id="find-heading">Find People to Follow</h2>
    <label class="visually-hidden" :for="inputId">Search by username</label>
    <input
      :id="inputId"
      v-model="query"
      class="input"
      type="search"
      autocomplete="off"
      maxlength="200"
      placeholder="Search by username"
      :aria-describedby="`${inputId}-status`"
    />
    <p :id="`${inputId}-status`" class="hint" aria-live="polite">{{ statusText }}</p>

    <ul v-if="shown.length" class="results" aria-label="People matching your search">
      <li v-for="user in shown" :key="user.userId" class="result">
        <router-link class="who" :to="{ name: 'Profile', params: { username: user.username } }">
          <img v-if="user.profilePictureUrl" class="avatar" :src="resolveCoverURL(user.profilePictureUrl)" alt="" />
          <span v-else class="avatar avatar-initial" aria-hidden="true">{{ user.username.charAt(0).toUpperCase() }}</span>
          <span class="name">{{ user.username }}</span>
        </router-link>
        <span v-if="isFriendOf(user)" class="state">Friends</span>
        <button
          v-else
          type="button"
          class="btn small"
          :class="isFollowing(user) ? 'secondary' : 'primary'"
          :aria-pressed="isFollowing(user) ? 'true' : 'false'"
          :aria-label="`${isFollowing(user) ? 'Unfollow' : 'Follow'} ${user.username}`"
          :disabled="busy.has(user.userId)"
          @click="toggle(user)"
        >{{ isFollowing(user) ? 'Following' : 'Follow' }}</button>
      </li>
    </ul>
    <p v-if="followError" class="error" role="alert">{{ followError }}</p>
  </section>
</template>

<script setup>
import { computed, onBeforeUnmount, reactive, ref, useId, watch } from 'vue'
import { useUserStore } from '@/stores/user.js'
import { fetchAPI } from '@/utils/api.js'
import { resolveCoverURL } from '@/utils/display.js'
import { setFollowing } from '@/utils/follows.js'
import { API_BASE_URL } from '@/utils/variables.js'

// Finds people by username (GET /api/core/search, category USERS) and follows them from the result. The search results
// don't say who the caller already follows ("User search" in ../backend/BACKEND_REQUESTS.md asks for `isFollowing` and
// `followsMe`); until then everyone starts as "Follow", except the caller's friends, and following twice does nothing
const props = defineProps({
  // userIds of the caller's friends, already following each other
  friendIds: { type: Array, default: () => [] },
})
const emit = defineEmits(['followed'])

const userStore = useUserStore()
const inputId = `find-${useId()}`
const query = ref('')
const results = ref([])
const loading = ref(false)
const error = ref('')
const followError = ref('')
// What the caller chose here, by userId: true once followed, false once unfollowed. Beats what the search said
const chosen = reactive({})
const busy = reactive(new Set())
let timer = null
let requestId = 0

const trimmed = computed(() => query.value.trim())
const shown = computed(() => results.value.filter((user) => user.username !== userStore.userData.username))
const statusText = computed(() => {
  if (!trimmed.value) return 'Type a username to find someone, then follow them from here.'
  if (error.value) return error.value
  if (loading.value) return 'Searching…'
  if (!shown.value.length) return `No one matches “${trimmed.value}”.`
  return shown.value.length === 1 ? '1 person found.' : `${shown.value.length} people found.`
})

const isFriendOf = (user) => props.friendIds.includes(user.userId)
const isFollowing = (user) => chosen[user.userId] ?? Boolean(user.isFollowing)

async function search(text) {
  const id = ++requestId
  loading.value = true
  error.value = ''
  try {
    const params = new URLSearchParams({ category: 'USERS', query: text, limit: 8, offset: 0 })
    const page = await fetchAPI(`${API_BASE_URL}/api/core/search?${params}`, { notifyOnError: false })
    if (id === requestId) results.value = page?.results ?? []
  } catch (err) {
    if (id !== requestId || err.sessionEnded) return
    results.value = []
    error.value = err.code === 'RATE_LIMITED'
      ? 'Too many searches at once. Wait a few seconds, then try again.'
      : "Search isn't working right now. Check that the server is running, then try again."
  } finally {
    if (id === requestId) loading.value = false
  }
}

watch(trimmed, (text) => {
  clearTimeout(timer)
  followError.value = ''
  if (!text) {
    requestId++
    results.value = []
    loading.value = false
    error.value = ''
    return
  }
  loading.value = true
  timer = setTimeout(() => search(text), 300)
})

onBeforeUnmount(() => clearTimeout(timer))

async function toggle(user) {
  const follow = !isFollowing(user)
  followError.value = ''
  busy.add(user.userId)
  try {
    await setFollowing(user.username, follow)
    chosen[user.userId] = follow
    // They may now be a friend, so the list above can ask again
    emit('followed', { user, follow })
  } catch (err) {
    if (err.sessionEnded) return
    followError.value = `We couldn't ${follow ? 'follow' : 'unfollow'} ${user.username}. Try again in a moment.`
  } finally {
    busy.delete(user.userId)
  }
}
</script>

<style scoped>
.visually-hidden { clip-path: inset(50%); height: 1px; overflow: hidden; position: absolute; white-space: nowrap; width: 1px; }
.find { display: flex; flex-direction: column; gap: var(--space-2); margin-bottom: var(--space-6); }
h2 { font: 700 20px/28px var(--font-sans); margin: 0; }
.input { background: var(--surface); border: 1px solid var(--line-strong); border-radius: var(--radius-sm); color: var(--ink); font: 400 16px/24px var(--font-sans); padding: 8px 12px; width: 100%; }
.hint { color: var(--ink-muted); font: 500 14px/20px var(--font-sans); margin: 0; }
.error { color: var(--danger); font: 500 14px/20px var(--font-sans); margin: 0; }
.results { border-top: 1px solid var(--line); list-style: none; margin: 0; padding: 0; }
.result { align-items: center; border-bottom: 1px solid var(--line); display: flex; gap: var(--space-3); justify-content: space-between; padding: var(--space-2) var(--space-3); }
.who { align-items: center; color: var(--ink); display: flex; flex: 1; gap: var(--space-3); min-width: 0; text-decoration: none; }
.who:hover .name { color: var(--link); text-decoration: underline; }
.avatar { border-radius: var(--radius-pill); flex: none; height: 40px; object-fit: cover; width: 40px; }
.avatar-initial { background: var(--primary); color: var(--on-primary); display: grid; font: 700 16px/1 var(--font-sans); place-items: center; }
.name { font: 600 16px/24px var(--font-sans); min-width: 0; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.state { color: var(--ink-muted); flex: none; font: 600 14px/20px var(--font-sans); }
.btn.small { flex: none; font-size: 14px; padding: 6px 12px; }
</style>
