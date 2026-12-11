import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { flushPromises, mount } from '@vue/test-utils'
import LyricsPanel from './LyricsPanel.vue'

// The player views show who is listening along, which comes from a store
beforeEach(() => setActivePinia(createPinia()))

const synced = '[00:01.00] First line\n[00:05.00] Second line\n[00:09.00] Third line'

let wrapper
beforeEach(() => {
  localStorage.clear()
  Element.prototype.scrollTo = vi.fn()
  vi.stubGlobal('fetch', vi.fn(async () => ({ ok: true, status: 200, json: async () => ({ duration: 200, syncedLyrics: synced, plainLyrics: 'x' }) })))
})
afterEach(() => {
  wrapper?.unmount()
  vi.unstubAllGlobals()
})

async function render(props = {}) {
  wrapper = mount(LyricsPanel, { props: { open: true, piece: { uuid: `m${Math.random()}`, title: 'Song', artist: 'Artist' }, position: 6, duration: 200, ...props } })
  await flushPromises()
}

it('highlights the line being sung, and seeks to a line when it is clicked', async () => {
  await render()
  const lines = wrapper.findAll('.line')
  expect(lines.map((line) => line.text())).toEqual(['First line', 'Second line', 'Third line'])
  expect(wrapper.get('.line.now').text()).toBe('Second line')
  expect(lines[0].classes()).toContain('past')
  await lines[2].trigger('click')
  expect(wrapper.emitted('seek')).toEqual([[9]])
  await wrapper.setProps({ position: 9.5 })
  expect(wrapper.get('.line.now').text()).toBe('Third line')
})

it('stops following when scrolled by hand, and Sync brings it back', async () => {
  await render()
  expect(wrapper.find('.resync').exists()).toBe(false)
  await wrapper.get('.body').trigger('wheel')
  expect(wrapper.get('.resync').text()).toBe('Sync')
  Element.prototype.scrollTo.mockClear()
  await wrapper.get('.resync').trigger('click')
  expect(wrapper.find('.resync').exists()).toBe(false)
  expect(Element.prototype.scrollTo).toHaveBeenCalled()
})

it('has no timing controls or credit line', async () => {
  await render()
  expect(wrapper.find('.timing').exists()).toBe(false)
  expect(wrapper.text()).not.toContain('LRCLIB')
})

it('says so when LRCLIB has nothing for the song', async () => {
  fetch.mockImplementation(async () => ({ ok: false, status: 404, json: async () => ({}) }))
  await render()
  expect(wrapper.text()).toContain('No lyrics found for this song')
  expect(wrapper.get('.body').classes()).toContain('centered')
})

it('shows the cover, title and artist at the top on the phone page', async () => {
  await render({ piece: { uuid: 'm-head', title: 'Summer Friends', artist: 'Chance the Rapper', cover: 'https://img/c.webp' }, isPlaying: true })
  expect(wrapper.get('.head .art').attributes('src')).toBe('https://img/c.webp')
  expect(wrapper.get('.head .title').text()).toBe('Summer Friends')
  expect(wrapper.get('.head .artist').text()).toBe('Chance the Rapper')
  await wrapper.get('.art-btn').trigger('click')
  expect(wrapper.emitted('close')).toHaveLength(1)
})

it('has play and pause, skip and seek on the phone page, folded away with the chevron', async () => {
  await render({ variant: 'page', isPlaying: true, canPlay: true, canSkip: true })
  const pause = wrapper.get('.controls .play')
  expect(pause.attributes('aria-label')).toBe('Pause')
  await pause.trigger('click')
  expect(wrapper.emitted('toggle-play')).toHaveLength(1)
  await wrapper.get('.controls button[aria-label="Next"]').trigger('click')
  expect(wrapper.emitted('next')).toHaveLength(1)
  await wrapper.get('.controls .slider').setValue('42')
  expect(wrapper.emitted('scrub')).toEqual([[42]])

  await wrapper.get('.fold').trigger('click')
  expect(wrapper.get('.controls').classes()).toContain('folded')
  expect(wrapper.get('.fold').attributes('aria-label')).toBe('Show controls')
})

it('leaves the controls to the full-screen player on desktop', async () => {
  await render({ variant: 'stage' })
  expect(wrapper.find('.controls').exists()).toBe(false)
})

it('shows the turning ring with "Finding Lyrics" while LRCLIB answers', async () => {
  fetch.mockImplementation(() => new Promise(() => {}))
  await render()
  expect(wrapper.get('.finding[role="status"]').text()).toContain('Finding Lyrics')
  expect(wrapper.find('.ring-arrow').exists()).toBe(true)
  expect(wrapper.get('.body').classes()).toContain('centered')
})

it('lets the phone lyrics be light or dark, whatever the site is, and remembers the choice', async () => {
  document.documentElement.dataset.theme = 'light'
  await render()
  const root = wrapper.get('section.lyrics')
  expect(root.attributes('data-theme')).toBe('light')

  await wrapper.get('button[aria-label="Use dark lyrics"]').trigger('click')
  expect(root.attributes('data-theme')).toBe('dark')
  expect(localStorage.getItem('aux-lyrics-theme')).toBe('dark')
  expect(document.documentElement.dataset.theme).toBe('light')

  await wrapper.get('button[aria-label="Use light lyrics"]').trigger('click')
  expect(root.attributes('data-theme')).toBe('light')
  delete document.documentElement.dataset.theme
})

it('has no theme button in the embedded lyrics, which are the desktop queue view\'s', async () => {
  await render({ variant: 'embedded' })
  expect(wrapper.find('button[aria-label="Use dark lyrics"]').exists()).toBe(false)
  expect(wrapper.get('section.lyrics').attributes('data-theme')).toBeUndefined()
})
