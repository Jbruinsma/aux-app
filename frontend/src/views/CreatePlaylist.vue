<template>
  <div class="aux-page with-player">
    <AppHeader />

    <main class="stage">
      <div class="create-card" :class="{ split: step === 'COVER' }">
        <StepBanner ref="banner" class="banner" :alt="step === 'COVER'" :finishing="finishing" :replay-key="step" />

        <Transition name="cover-in">
          <div v-if="step === 'COVER'" class="cover">
            <span class="frame">
              <label
                for="cover-input"
                class="drop"
                :class="{ over: dragOver, filled: coverPreview }"
                @dragover.prevent="dragOver = true"
                @dragleave="dragOver = false"
                @drop.prevent="onDropCover"
              >
                <img v-if="coverPreview" :src="coverPreview" alt="Cover preview" />
                <span v-else class="drop-hint">
                  <svg class="icon" viewBox="0 0 24 24" aria-hidden="true">
                    <rect x="3" y="3" width="18" height="18" rx="2" /><circle cx="9" cy="9" r="2" /><path d="m21 15-3.09-3.09a2 2 0 0 0-2.82 0L6 21" />
                  </svg>
                  Drop a cover or click to choose
                </span>
              </label>
            </span>
            <input
              id="cover-input"
              ref="coverInput"
              class="visually-hidden"
              type="file"
              accept="image/jpeg,image/png"
              aria-describedby="cover-hint"
              @change="onPickCover($event.target.files[0])"
            />
            <button v-if="coverFile" type="button" class="btn text" @click="coverInput.click()">Choose a different cover</button>
          </div>
        </Transition>

        <div class="side">
          <form v-if="step === 'NAME'" class="step" @submit.prevent="toCoverStep">
            <p class="eyebrow">Step 1 of 3</p>
            <h1 ref="heading" tabindex="-1">Name Your Playlist</h1>
            <p class="lead">You can change the name and who can see it later.</p>

            <label class="label" for="playlist-name">Name</label>
            <input
              id="playlist-name"
              ref="nameEl"
              v-model="name"
              class="input"
              type="text"
              :maxlength="NAME_MAX"
              required
              autofocus
              autocomplete="off"
              aria-describedby="name-hint"
            />
            <p id="name-hint" class="hint">{{ name.length }} / {{ NAME_MAX }} characters</p>
            <p v-if="songId" class="hint song-note">It will start with {{ songName ? `"${songName}"` : 'the song you picked' }}.</p>

            <label class="check">
              <input v-model="isPublic" type="checkbox" aria-describedby="public-hint" />
              Make this playlist public
            </label>
            <p id="public-hint" class="hint">
              {{ isPublic ? 'Anyone on Aux can find and play it.' : 'Only you and the people you invite can see it.' }}
            </p>

            <TagPicker ref="tagPicker" v-model="tags" :error="tagsError" :disabled="creating" @update:model-value="tagsError = ''" />

            <p v-if="error" class="error" role="alert">{{ error }}</p>

            <div class="actions">
              <button type="submit" class="btn primary" :disabled="!name.trim()">Next</button>
              <router-link :to="{ name: 'Dashboard' }" class="btn text">Cancel</router-link>
            </div>
          </form>

          <form v-else-if="step === 'COVER'" class="step" @submit.prevent="toPeopleStep">
            <p ref="nameEl" class="title">
              <span class="title-text">{{ name.trim() }}</span>
              <svg class="icon" viewBox="0 0 24 24" aria-label="Name set"><path d="M20 6 9 17l-5-5" /></svg>
            </p>
            <p class="eyebrow">Step 2 of 3</p>
            <h1 ref="heading" tabindex="-1">Add a Cover</h1>
            <p id="cover-hint" class="lead">A JPEG or PNG, at least 256 × 256 pixels and up to 5MB. We'll crop it to a square.</p>

            <p v-if="error" class="error" role="alert">{{ error }}</p>

            <div class="actions">
              <button type="submit" class="btn primary" :disabled="!coverFile">Next</button>
              <button type="button" class="btn text" @click="toNameStep">Back</button>
            </div>
          </form>

          <form v-else class="step" @submit.prevent="createPlaylist">
            <p class="eyebrow">Step 3 of 3</p>
            <h1 ref="heading" tabindex="-1">Invite People</h1>
            <p class="lead">Optional. Listeners can play the playlist; editors can also add songs and change its name and cover. Invites go out once the playlist is created.</p>

            <PeoplePicker :exclude="excludedPeople" @pick="addPerson" />

            <ul v-if="people.length" class="chosen" aria-label="People to invite">
              <li v-for="person in people" :key="person.userId" class="chosen-row">
                <img v-if="person.profilePictureUrl" class="avatar" :src="resolveCoverURL(person.profilePictureUrl)" alt="" />
                <span v-else class="avatar avatar-initial" aria-hidden="true">{{ person.username.charAt(0).toUpperCase() }}</span>
                <span class="chosen-name">{{ person.username }}</span>
                <label class="visually-hidden" :for="`invite-${person.userId}`">Access for {{ person.username }}</label>
                <span class="select-wrap permission-wrap">
                  <select :id="`invite-${person.userId}`" v-model="person.permission" class="input select permission">
                    <option value="LISTENER">Listener</option>
                    <option value="EDITOR">Editor</option>
                  </select>
                </span>
                <button type="button" class="btn text remove" :aria-label="`Don't invite ${person.username}`" @click="removePerson(person)">Remove</button>
              </li>
            </ul>

            <p v-if="error" class="error" role="alert">{{ error }}</p>

            <div class="actions">
              <button type="submit" class="btn primary" :disabled="creating">
                {{ creating ? 'Creating…' : people.length ? 'Create and send invites' : 'Create playlist' }}
              </button>
              <button type="button" class="btn text" :disabled="creating" @click="toCoverStep">Back</button>
            </div>
          </form>
        </div>
      </div>
    </main>

    <AppFooter />
  </div>
</template>

<script setup>
import { useNotificationStore } from '@/stores/notification.js'

import { computed, nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import AppHeader from '@/components/AppHeader.vue'
import AppFooter from '@/components/AppFooter.vue'
import StepBanner from '@/components/StepBanner.vue'
import PeoplePicker from '@/components/PeoplePicker.vue'
import TagPicker from '@/components/TagPicker.vue'
import { appendTags, isTagsError, tagsErrorMessage } from '@/utils/tags.js'
import { resolveCoverURL } from '@/utils/display.js'
import { inviteMember } from '@/utils/playlist.js'
import { addPiecesToPlaylist } from '@/utils/music.js'
import { postToAPI } from '@/utils/api.js'
import { API_BASE_URL } from '@/utils/variables.js'
import { PHOTO_ERRORS, photoProblem } from '@/utils/photo.js'
import { animationsDone, slideFrom } from '@/utils/motion.js'
import { useUserStore } from '@/stores/user.js'

// Same limit as the backend's PlaylistCreationDetails
const NAME_MAX = 36

const router = useRouter()
const route = useRoute()
const userStore = useUserStore()
// Coming from a song's menu: "New Playlist" brings the song along, added once the playlist exists
const songId = typeof route.query?.add === 'string' ? route.query.add : ''
const songName = typeof route.query?.addName === 'string' ? route.query.addName : ''
const notification = useNotificationStore()

// The steps only live on this page; nothing reaches the server until "Create playlist" sends everything in one request
const step = ref('NAME')
const finishing = ref(false)
const banner = ref(null)
const heading = ref(null)
const nameEl = ref(null)

const name = ref('')
const isPublic = ref(false)
const coverInput = ref(null)
const coverFile = ref(null)
const coverPreview = ref('')
const dragOver = ref(false)
const creating = ref(false)
const error = ref('')
const tags = ref([])
const tagsError = ref('')
const tagPicker = ref(null)
const people = ref([])
const excludedPeople = computed(() => [userStore.userData?.userId, ...people.value.map((person) => person.userId)])

onMounted(() => {
  if (!userStore.loggedIn) router.replace({ name: 'Login' })
})

onBeforeUnmount(() => URL.revokeObjectURL(coverPreview.value))

async function toCoverStep() {
  if (!name.value.trim()) return
  error.value = ''
  const from = step.value === 'NAME' ? nameEl.value.getBoundingClientRect() : null
  step.value = 'COVER'
  await nextTick()
  heading.value?.focus()
  if (from) slideFrom(nameEl.value, from, 16)
}

async function toPeopleStep() {
  if (!coverFile.value) return
  error.value = ''
  step.value = 'PEOPLE'
  await nextTick()
  heading.value?.focus()
}

function addPerson(user) {
  people.value.push({ ...user, permission: 'LISTENER' })
}

function removePerson(person) {
  people.value = people.value.filter((item) => item.userId !== person.userId)
}

// Invites need the new playlist's id, so they go out one by one after it exists. Failures don't undo the playlist;
// the owner can retry from Manage access
// The song that came with "New Playlist" in a song's menu. Never stops the playlist from being made
async function addSong(playlistId) {
  if (!songId) return false
  try {
    const result = await addPiecesToPlaylist(playlistId, [songId])
    return result.addedCount > 0
  } catch {
    return false
  }
}

async function sendInvites(playlistId) {
  const failed = []
  for (const person of people.value) {
    try {
      await inviteMember(playlistId, person.userId, person.permission, { notifyOnError: false })
    } catch (err) {
      if (err.sessionEnded) throw err
      failed.push(person.username)
    }
  }
  return failed
}

async function toNameStep() {
  error.value = ''
  step.value = 'NAME'
  await nextTick()
  nameEl.value?.focus()
}

function onDropCover(event) {
  dragOver.value = false
  onPickCover(event.dataTransfer.files[0])
}

async function onPickCover(file) {
  if (!file) return
  error.value = ''
  const problem = await photoProblem(file)
  if (coverInput.value) coverInput.value.value = ''
  if (problem) {
    error.value = problem
    return
  }
  URL.revokeObjectURL(coverPreview.value)
  coverFile.value = file
  coverPreview.value = URL.createObjectURL(file)
}

// The server crops and resizes the cover, so the original file is sent
async function createPlaylist() {
  if (!coverFile.value || creating.value) return
  error.value = ''
  creating.value = true
  try {
    const form = new FormData()
    form.append('playlistName', name.value.trim())
    form.append('isPublic', isPublic.value)
    form.append('playlistCover', coverFile.value)
    appendTags(form, tags.value)
    const playlist = await postToAPI(`${API_BASE_URL}/api/playlists`, form)
    const failed = await sendInvites(playlist.playlistId)
    const songAdded = await addSong(playlist.playlistId)
    if (failed.length) notification.error(`Playlist created, but the invite to ${failed.join(', ')} didn't send. Try again from Manage access.`)
    else if (people.value.length) notification.success(people.value.length === 1 ? 'Playlist created and invite sent.' : 'Playlist created and invites sent.')
    else if (songAdded) notification.success(songName ? `Playlist created with "${songName}".` : 'Playlist created with your song.')
    else if (songId) notification.neutral("Playlist created, but the song couldn't be added. Add it from the song's page.")
    else notification.success('Playlist created.')
    finishing.value = true
    await nextTick()
    await animationsDone(banner.value.$el)
    await router.push({ name: 'Playlist', params: { username: playlist.playlistOwner.username, id: playlist.playlistId } })
  } catch (err) {
    if (err.sessionEnded) return
    // Tags are on the first step; go back there so the error shows under them
    if (isTagsError(err)) {
      await toNameStep()
      tagsError.value = tagsErrorMessage(err)
      tagPicker.value?.focus()
    }
    else if (PHOTO_ERRORS[err.code]) {
      await toCoverStep()
      error.value = PHOTO_ERRORS[err.code]
    }
    else if (err.code === 'INVALID_FIELD') {
      await toNameStep()
      error.value = `Give your playlist a name of 1 to ${NAME_MAX} characters.`
    }
    else if (err.code === 'RATE_LIMITED') error.value = "You're creating playlists too quickly. Wait a minute, then try again."
    else error.value = "We couldn't create your playlist. Check that the server is running, then try again."
  } finally {
    creating.value = false
  }
}
</script>

<style scoped>
.stage { align-items: center; display: flex; flex-direction: column; padding: 56px var(--space-6) var(--space-8); }

.create-card { animation: card-in var(--dur-med) var(--ease-pop) both; background: var(--surface); border: 1px solid var(--line); border-radius: var(--radius-md); display: grid; gap: var(--space-8); grid-template-columns: minmax(0, 1fr); max-width: 720px; padding: var(--space-8) var(--space-6); width: 100%; }
.create-card.split { align-items: center; grid-template-columns: 252px minmax(0, 1fr); }
.banner { grid-column: 1 / -1; margin: calc(-1 * var(--space-8)) calc(-1 * var(--space-6)) 0; }
.side { justify-self: center; max-width: 360px; width: 100%; }
.split .side { max-width: none; }

.step { display: flex; flex-direction: column; gap: var(--space-2); }
.eyebrow { color: var(--ink-muted); font: 600 12px/16px var(--font-sans); margin: 0; }
h1 { font: 700 28px/34px var(--font-sans); margin: 0 0 var(--space-2); }
h1:focus { outline: none; }
.lead { color: var(--ink-muted); margin: 0 0 var(--space-4); }
.label { font: 600 14px/20px var(--font-sans); }
.input { background: var(--surface); border: 1px solid var(--line-strong); border-radius: var(--radius-sm); color: var(--ink); font: 400 16px/24px var(--font-sans); padding: 8px 12px; }
.hint { color: var(--ink-muted); font: 500 12px/16px var(--font-sans); margin: 0; }
.hint + .check { margin-top: var(--space-3); }
.song-note { margin-top: var(--space-2); }
.check { align-items: center; cursor: pointer; display: flex; font: 600 14px/20px var(--font-sans); gap: var(--space-2); }
.check input { accent-color: var(--primary); height: 16px; margin: 0; width: 16px; }
.error { color: var(--danger); font: 500 14px/20px var(--font-sans); margin: 0; }
.actions { align-items: center; display: flex; flex-wrap: wrap; gap: var(--space-3); margin-top: var(--space-4); }

.title { align-items: center; color: var(--link); display: flex; font: 700 20px/28px var(--font-sans); gap: var(--space-2); margin: 0 0 var(--space-2); min-width: 0; transform-origin: left center; }
.chosen { border-top: 1px solid var(--line); list-style: none; margin: var(--space-2) 0 0; padding: 0; }
.chosen-row { align-items: center; border-bottom: 1px solid var(--line); display: flex; gap: var(--space-3); padding: var(--space-2) 0; }
.avatar { border-radius: var(--radius-pill); flex: none; height: 32px; object-fit: cover; width: 32px; }
.avatar-initial { background: var(--primary); color: var(--on-primary); display: grid; font: 700 14px/1 var(--font-sans); place-items: center; }
.chosen-name { flex: 1; font: 600 16px/24px var(--font-sans); min-width: 0; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.permission-wrap { flex: none; }
.permission { font-size: 14px; padding-bottom: 6px; padding-left: 10px; padding-top: 6px; }
.remove { flex: none; font-size: 14px; }
.title-text { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.title .icon { color: var(--success); height: 20px; width: 20px; }
.icon { fill: none; flex: none; stroke: currentColor; stroke-linecap: round; stroke-linejoin: round; stroke-width: 2; }

.cover { align-items: center; display: flex; flex-direction: column; gap: var(--space-2); margin-top: -88px; position: relative; z-index: 1; }
.frame { background: var(--surface); border-radius: var(--radius-md); display: block; padding: 6px; }
.drop { background: var(--surface-alt); border: 2px dashed var(--line-strong); border-radius: var(--radius-sm); cursor: pointer; display: grid; height: 240px; overflow: hidden; place-items: center; transition: border-color var(--dur-fast) var(--ease), background var(--dur-fast) var(--ease); width: 240px; }
.drop:hover, .drop.over { background: var(--purple-soft); border-color: var(--primary); }
.drop.filled { border-color: var(--line); border-style: solid; }
.cover:has(input:focus-visible) .drop { outline: 2px solid var(--focus-ring); outline-offset: 2px; }
.drop img { animation: cover-pop var(--dur-med) var(--ease-pop) both; height: 100%; object-fit: cover; width: 100%; }
.drop-hint { align-items: center; color: var(--ink-muted); display: flex; flex-direction: column; font: 500 14px/20px var(--font-sans); gap: var(--space-2); padding: var(--space-6); text-align: center; }
.drop-hint .icon { height: 32px; stroke-width: 1.5; width: 32px; }
.visually-hidden { clip-path: inset(50%); height: 1px; overflow: hidden; position: absolute; white-space: nowrap; width: 1px; }

.cover-in-enter-active { transition: opacity var(--dur-med) var(--ease), transform var(--dur-med) var(--ease); }
.cover-in-enter-from { opacity: 0; transform: scale(0.96); }
@keyframes cover-pop {
  from { opacity: 0; transform: scale(1.04); }
}

@media (max-width: 720px) {
  .stage { padding: var(--space-6) var(--space-4); }
  .create-card { padding: var(--space-6) var(--space-4); }
  .banner { margin: calc(-1 * var(--space-6)) calc(-1 * var(--space-4)) 0; }
  .create-card.split { grid-template-columns: minmax(0, 1fr); }
  .drop { height: 200px; width: 200px; }
}
</style>
