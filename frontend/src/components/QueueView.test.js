import { beforeEach, afterEach, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { flushPromises, mount } from '@vue/test-utils'
import { createMemoryHistory, createRouter } from 'vue-router'
import QueueView from '@/components/QueueView.vue'

// The player views show who is listening along, which comes from a store
beforeEach(() => setActivePinia(createPinia()))

const Stub = { template: '<div />' }

function makeRouter() {
  return createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/', component: Stub },
      { path: '/playlist/:username/:id', name: 'Playlist', component: Stub },
      { path: '/artist/:artistId', name: 'Artist', component: Stub },
      { path: '/:username', name: 'Profile', component: Stub },
    ],
  })
}

const overview = (n) => ({ musicPieceId: `m${n}`, name: `Song ${n}`, coverUrl: null, artistSummary: { artistName: `Artist ${n}` }, uploader: { username: 'up' } })
const queue = [1, 2, 3, 4, 5].map(overview)
const piece = { uuid: 'm3', title: 'Song 3', artist: 'Artist 3', cover: '' }
const playlistLink = { to: { name: 'Playlist', params: { username: 'owner', id: 'p1' } }, name: 'Road trip' }

let wrapper
afterEach(() => wrapper?.unmount())

async function render(props = {}) {
  const router = makeRouter()
  router.push('/')
  await router.isReady()
  wrapper = mount(QueueView, {
    props: { open: true, queue, index: 2, piece, playlistLink, canPlay: true, canSkip: true, canShuffle: true, ...props },
    global: { plugins: [router] },
    attachTo: document.body,
  })
  await flushPromises()
  return router
}

const slots = () => wrapper.findAll('.slot')

it('shows played songs before the current one and up next after it', async () => {
  await render()
  expect(slots().map(s => s.attributes('aria-label'))).toEqual([
    'Play Song 1 by Artist 1',
    'Play Song 2 by Artist 2',
    'Now playing: Song 3 by Artist 3',
    'Play Song 4 by Artist 4',
    'Play Song 5 by Artist 5',
  ])
  expect(slots().map(s => s.classes().includes('past'))).toEqual([true, true, false, false, false])
  expect(slots()[2].attributes('aria-current')).toBe('true')
  expect(wrapper.get('.label').text()).toBe('Playing from Road trip')
})

it('plays a cover when it is clicked, past or upcoming, but not the one playing', async () => {
  await render()
  await slots()[0].trigger('click')
  await slots()[2].trigger('click')
  await slots()[4].trigger('click')
  expect(wrapper.emitted('play-at')).toEqual([[0], [4]])
})

it('browses with the arrows and keys without changing the song, and comes back', async () => {
  await render()
  const view = () => wrapper.get('.queue-view').attributes('style')
  expect(view()).toContain('--view: 2')
  expect(wrapper.get('.queue-view').classes()).not.toContain('browsing')
  await wrapper.get('button[aria-label="Show later songs"]').trigger('click')
  await wrapper.get('.queue-view').trigger('keydown', { key: 'ArrowRight' })
  expect(view()).toContain('--view: 4')
  expect(wrapper.get('button[aria-label="Show later songs"]').attributes('disabled')).toBeDefined()
  expect(wrapper.get('.queue-view').classes()).toContain('browsing')
  expect(wrapper.emitted('play-at')).toBeUndefined()
  await wrapper.get('.back').trigger('click')
  expect(view()).toContain('--view: 2')
})

it('recenters on the new song when the queue moves on', async () => {
  await render()
  await wrapper.get('.queue-view').trigger('keydown', { key: 'ArrowLeft' })
  await wrapper.setProps({ index: 3 })
  expect(wrapper.get('.queue-view').attributes('style')).toContain('--view: 3')
})

it('shows the current song on its own when there is no queue', async () => {
  await render({ queue: [], index: null })
  expect(slots().map(s => s.attributes('aria-label'))).toEqual(['Now playing: Song 3 by Artist 3'])
})

it('closes with Escape, the chevron, or by following the playlist link', async () => {
  const router = await render()
  await wrapper.get('.queue-view').trigger('keydown', { key: 'Escape' })
  await wrapper.get('button[aria-label="Close queue"]').trigger('click')
  expect(wrapper.emitted('close')).toHaveLength(2)
  await wrapper.get('.label a').trigger('click')
  await flushPromises()
  expect(router.currentRoute.value.fullPath).toBe('/playlist/owner/p1')
  expect(wrapper.emitted('close')).toHaveLength(3)
})

it('sends the controls up to BottomPlayer', async () => {
  await render()
  await wrapper.get('button[aria-label="Play"]').trigger('click')
  await wrapper.get('button[aria-label="Previous"]').trigger('click')
  await wrapper.get('button[aria-label="Next"]').trigger('click')
  await wrapper.get('button[aria-label="Shuffle"]').trigger('click')
  await wrapper.get('input[aria-label="Seek"]').setValue(12)
  await wrapper.get('input[aria-label="Volume"]').setValue(0.25)
  for (const event of ['toggle-play', 'prev', 'next', 'shuffle']) expect(wrapper.emitted(event)).toHaveLength(1)
  expect(wrapper.emitted('seek')[0]).toEqual([12])
  expect(wrapper.emitted('volume')[0]).toEqual([0.25])
})

it('is inert while closed', async () => {
  await render({ open: false })
  expect(wrapper.get('.queue-view').attributes('inert')).toBeDefined()
  await wrapper.setProps({ open: true })
  expect(wrapper.get('.queue-view').attributes('inert')).toBeUndefined()
})

it('shows the cover and the lyrics full screen in lyrics mode, and sends a clicked line to seek', async () => {
  Element.prototype.scrollTo = vi.fn()
  vi.stubGlobal('fetch', vi.fn(async () => ({ ok: true, status: 200, json: async () => ({ duration: 200, syncedLyrics: '[00:01.00] Hello\n[00:04.00] World', plainLyrics: 'x' }) })))
  await render({ lyricsOpen: true, progress: 4.5, duration: 200 })
  expect(wrapper.attributes('aria-label')).toBe('Lyrics')
  expect(wrapper.find('.track').exists()).toBe(false)
  expect(wrapper.get('.now-title').text()).toBe('Song 3')
  expect(wrapper.get('.line.now').text()).toBe('World')
  await wrapper.findAll('.line')[0].trigger('click')
  expect(wrapper.emitted('lyrics-seek')).toEqual([[1]])
  await wrapper.get('button[aria-label="Lyrics"]').trigger('click')
  expect(wrapper.emitted('lyrics')).toHaveLength(1)
  await wrapper.get('.now-cover-btn').trigger('click')
  expect(wrapper.emitted('lyrics')).toHaveLength(2)
  vi.unstubAllGlobals()
})

it("links each name under a cover to the artist's page, or the uploader's profile when there's no artist", async () => {
  const withArtist = queue.map((p, i) => (i === 2 ? { ...p, artistSummary: { artistId: 'a3', artistName: 'Artist 3' } } : p))
  const router = await render({ queue: withArtist })
  const names = wrapper.findAll('a.cap-artist')
  const current = names.find((name) => name.classes().includes('on'))
  expect(current.text()).toBe('Artist 3')
  expect(current.attributes('href')).toBe('/artist/a3')
  // An artist with no page isn't a link; only an uploader's own name links to their profile
  expect(names.some((name) => name.text() === 'Artist 2')).toBe(false)
  await wrapper.setProps({ queue: withArtist.map((p, i) => (i === 1 ? { ...p, artistSummary: null } : p)) })
  expect(wrapper.findAll('a.cap-artist').find((name) => name.text() === 'up').attributes('href')).toBe('/up')
  await current.trigger('click')
  await flushPromises()
  expect(router.currentRoute.value.fullPath).toBe('/artist/a3')
  expect(wrapper.emitted('close')).toHaveLength(1)
})

it('lets the lyrics view be light or dark whatever the site is, and remembers it', async () => {
  localStorage.clear()
  document.documentElement.dataset.theme = 'light'
  const { setLyricsTheme } = await import('@/utils/lyricsTheme.js')
  setLyricsTheme(null)
  await render({ lyricsOpen: true })
  const root = () => wrapper.get('section.queue-view')
  const toggle = () => wrapper.get('.controls .left button')
  // Starts from the site's theme, and sits at the left end of the bottom bar
  expect(root().attributes('data-theme')).toBe('light')
  expect(toggle().attributes('aria-label')).toBe('Use dark lyrics')

  await toggle().trigger('click')
  expect(root().attributes('data-theme')).toBe('dark')
  expect(toggle().attributes('aria-label')).toBe('Use light lyrics')
  expect(localStorage.getItem('aux-lyrics-theme')).toBe('dark')
  // The site itself stays as it was
  expect(document.documentElement.dataset.theme).toBe('light')

  await wrapper.setProps({ lyricsOpen: false })
  expect(root().attributes('data-theme')).toBeUndefined()
  expect(wrapper.find('.controls .left button').exists()).toBe(false)
  setLyricsTheme(null)
  localStorage.clear()
})
