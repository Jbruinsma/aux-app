import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { flushPromises, mount } from '@vue/test-utils'
import { useEventsStore } from '@/stores/events.js'
import { useNotificationStore } from '@/stores/notification.js'
import { useUserStore } from '@/stores/user.js'
import { request } from '@/utils/api.js'
import PieceMenu from './PieceMenu.vue'

const { push } = vi.hoisted(() => ({ push: vi.fn() }))
vi.mock('vue-router', () => ({ useRoute: () => ({ params: {}, query: {} }), useRouter: () => ({ push, replace: vi.fn() }) }))
vi.mock('@/utils/api.js', () => ({ fetchAPI: vi.fn(), postToAPI: vi.fn(), request: vi.fn() }))

const mine = (id, name, extra = {}) => ({ playlistId: id, playlistName: name, playlistCoverUrl: null, totalPieces: 3, ownerUsername: 'me', access: 'OWNER', ...extra })
let wrapper
beforeEach(() => {
  setActivePinia(createPinia())
  useUserStore().login({ userId: 'u1', username: 'me', onboardingStep: 'DONE' }, 'token')
  useEventsStore().library = [mine('p1', 'Road trip'), mine('p2', 'Gym', { totalPieces: 1 }), mine('p3', 'Theirs', { ownerUsername: 'pal', access: 'LISTENER' })]
  push.mockReset()
  request.mockReset()
})
afterEach(() => {
  wrapper?.unmount()
  wrapper = null
  useNotificationStore().hide()
})

const render = () => {
  wrapper = mount(PieceMenu, { props: { piece: { musicPieceId: 'm1', name: 'Nikes' } }, attachTo: document.body })
}

it('lists only the playlists you can add to, after New Playlist', async () => {
  render()
  expect(wrapper.find('[role="menu"]').exists()).toBe(false)
  await wrapper.get('button[aria-label="More options for Nikes"]').trigger('click')
  const items = wrapper.findAll('[role="menuitem"]').map((item) => item.text())
  expect(items[0]).toBe('New Playlist')
  expect(items.slice(1).map((text) => text.replace(/\s+/g, ' '))).toEqual(['Road trip3 songs', 'Gym1 song'])
})

it('adds the song to the chosen playlist and says so', async () => {
  request.mockResolvedValue({ addedCount: 1, failedCount: 0, totalPieces: 4 })
  render()
  await wrapper.get('button[aria-label="More options for Nikes"]').trigger('click')
  await wrapper.findAll('[role="menuitem"]')[1].trigger('click')
  await flushPromises()
  expect(request).toHaveBeenCalledWith('POST', expect.stringContaining('/api/playlists/p1/pieces'), { musicPieceIds: ['m1'] }, { notifyOnError: false })
  expect(useNotificationStore().message).toBe('Added "Nikes" to Road trip.')
  expect(wrapper.find('[role="menu"]').exists()).toBe(false)
})

it('says so when the song is already there', async () => {
  request.mockResolvedValue({ addedCount: 0, failedCount: 1, totalPieces: 3 })
  render()
  await wrapper.get('button[aria-label="More options for Nikes"]').trigger('click')
  await wrapper.findAll('[role="menuitem"]')[1].trigger('click')
  await flushPromises()
  expect(useNotificationStore().message).toContain('already in Road trip')
})

it('New Playlist opens the create page with the song along', async () => {
  render()
  await wrapper.get('button[aria-label="More options for Nikes"]').trigger('click')
  await wrapper.findAll('[role="menuitem"]')[0].trigger('click')
  expect(push).toHaveBeenCalledWith({ name: 'Create', query: { add: 'm1', addName: 'Nikes' } })
})

it('closes on Escape and on a click elsewhere, and offers a new playlist to someone with none', async () => {
  useEventsStore().library = []
  render()
  await wrapper.get('button[aria-label="More options for Nikes"]').trigger('click')
  expect(wrapper.text()).toContain("You don't have any playlists yet.")
  expect(wrapper.text()).toContain('New Playlist')
  await wrapper.get('[role="menu"]').trigger('keydown', { key: 'Escape' })
  expect(wrapper.find('[role="menu"]').exists()).toBe(false)

  await wrapper.get('button[aria-label="More options for Nikes"]').trigger('click')
  document.body.dispatchEvent(new Event('pointerdown', { bubbles: true }))
  await flushPromises()
  expect(wrapper.find('[role="menu"]').exists()).toBe(false)
})
