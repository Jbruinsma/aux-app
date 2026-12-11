import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { flushPromises, mount } from '@vue/test-utils'
import { useEventsStore } from '@/stores/events.js'
import { useMusicStore } from '@/stores/music.js'
import { fetchAPI } from '@/utils/api.js'
import Discover from './Discover.vue'

const { route, push } = vi.hoisted(() => ({ route: { params: {} }, push: vi.fn() }))
vi.mock('vue-router', () => ({ useRoute: () => route, useRouter: () => ({ back: vi.fn(), push }) }))
vi.mock('@/router/index.js', () => ({ default: { push, replace: vi.fn() } }))
vi.mock('@/utils/api.js', () => ({ fetchAPI: vi.fn(), request: vi.fn() }))

let wrapper
beforeEach(() => {
  setActivePinia(createPinia())
  route.params = { id: 'm_seed' }
  vi.stubGlobal('ResizeObserver', class { observe() {} unobserve() {} disconnect() {} })
})
afterEach(() => {
  wrapper?.unmount()
  wrapper = null
  vi.unstubAllGlobals()
})

const piece = (n) => ({ musicPieceId: `m${n}`, name: `Song ${n}`, coverUrl: `/c${n}.webp`, artistSummary: { artistName: 'Artist' }, tags: [] })
const response = (count) => ({ seed: piece('seed'), musicPieces: Array.from({ length: count }, (_, i) => piece(i)) })

async function render() {
  wrapper = mount(Discover, { global: { stubs: { AppHeader: true, RouterLink: { template: '<a><slot /></a>' } } } })
  await flushPromises()
  return wrapper
}

it('fills in with popular songs when there are too few matches', async () => {
  fetchAPI.mockImplementation(async (url) => (url.endsWith('/api/core/top') ? [piece('seed'), piece(0), piece('top')] : response(1)))
  await render()
  expect(wrapper.find('.viewport').exists()).toBe(true)
  expect(wrapper.text()).toContain('Songs like Song seed · Artist, plus popular this week')
})

it('asks for uploads when there is nothing to recommend or fill in with', async () => {
  fetchAPI.mockImplementation(async (url) => (url.endsWith('/api/core/top') ? [] : response(0)))
  await render()
  expect(fetchAPI).toHaveBeenCalledWith(expect.stringContaining('/api/music-pieces/m_seed/discover'), { notifyOnError: false })
  expect(wrapper.text()).toContain('Not enough songs to recommend yet')
  expect(wrapper.text()).toContain('Upload song')
  expect(wrapper.find('.viewport').exists()).toBe(false)
})

it('shows the grid once there are enough songs', async () => {
  fetchAPI.mockResolvedValue(response(8))
  await render()
  expect(wrapper.find('.viewport').exists()).toBe(true)
  expect(wrapper.text()).toContain('Songs like Song seed')
})

it("explains a song that can't be used", async () => {
  fetchAPI.mockRejectedValue({ status: 404, code: 'MUSIC_PIECE_NOT_FOUND' })
  await render()
  expect(wrapper.text()).toContain("This Song Can't Be Used for Discover")
})

it('starts from the last song played when the tab has no song in its address', async () => {
  route.params = { id: '' }
  useEventsStore().recents = { recents: [{ musicPiece: piece('last') }] }
  fetchAPI.mockResolvedValue(response(8))
  await render()
  expect(fetchAPI).toHaveBeenCalledWith(expect.stringContaining('/api/music-pieces/mlast/discover'), { notifyOnError: false })
  expect(wrapper.find('.viewport').exists()).toBe(true)
  // There's nothing to go back to from a tab
  expect(wrapper.find('.back').exists()).toBe(false)
})

it("falls back to this week's top song, and asks for a play when there's nothing at all", async () => {
  route.params = { id: '' }
  useEventsStore().recents = { recents: [] }
  fetchAPI.mockImplementation(async (url) => (url.endsWith('/api/core/top') ? [piece('top')] : response(8)))
  await render()
  expect(fetchAPI).toHaveBeenCalledWith(expect.stringContaining('/api/music-pieces/mtop/discover'), { notifyOnError: false })
  wrapper.unmount()

  fetchAPI.mockReset()
  fetchAPI.mockResolvedValue([])
  await render()
  expect(wrapper.text()).toContain('Play a song to start discovering')
})

it('starts from the song in the player first, since recents only holds plays that counted', async () => {
  route.params = { id: '' }
  useMusicStore().currentMusicPiece = { ...useMusicStore().currentMusicPiece, uuid: 'mplaying' }
  useEventsStore().recents = { recents: [{ musicPiece: piece('last') }] }
  fetchAPI.mockResolvedValue(response(8))
  await render()
  expect(fetchAPI).toHaveBeenCalledWith(expect.stringContaining('/api/music-pieces/mplaying/discover'), { notifyOnError: false })
  expect(wrapper.find('.viewport').exists()).toBe(true)
})

it('tries again when a song starts while there is nothing to show', async () => {
  route.params = { id: '' }
  useEventsStore().recents = { recents: [] }
  fetchAPI.mockResolvedValue([])
  await render()
  fetchAPI.mockResolvedValue(response(8))
  useMusicStore().currentMusicPiece = { ...useMusicStore().currentMusicPiece, uuid: 'mplaying' }
  await flushPromises()
  expect(wrapper.find('.viewport').exists()).toBe(true)
})

it('uses a song the player restores while the page is still looking for one', async () => {
  route.params = { id: '' }
  useEventsStore().recents = { recents: [] }
  fetchAPI.mockImplementation(async (url) => {
    if (!url.endsWith('/api/core/top')) return response(8)
    useMusicStore().currentMusicPiece = { ...useMusicStore().currentMusicPiece, uuid: 'mrestored' }
    return []
  })
  await render()
  expect(fetchAPI).toHaveBeenCalledWith(expect.stringContaining('/api/music-pieces/mrestored/discover'), { notifyOnError: false })
  expect(wrapper.find('.viewport').exists()).toBe(true)
})

it('moves on to the next latest song when the newest one cannot be used', async () => {
  route.params = {}
  useMusicStore().currentMusicPiece = { ...useMusicStore().currentMusicPiece, uuid: 'mprivate' }
  useEventsStore().recents = { recents: [{ musicPiece: piece('private') }, { musicPiece: piece('ok') }] }
  fetchAPI.mockImplementation(async (url) => {
    if (url.includes('/mprivate/')) throw { status: 404, code: 'MUSIC_PIECE_NOT_FOUND' }
    return response(8)
  })
  await render()
  const asked = fetchAPI.mock.calls.map(([url]) => url.match(/music-pieces\/(\w+)\/discover/)?.[1]).filter(Boolean)
  expect(asked).toEqual(['mprivate', 'mok'])
  expect(wrapper.find('.viewport').exists()).toBe(true)
})
