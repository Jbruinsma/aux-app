import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { flushPromises, mount } from '@vue/test-utils'
import { nextTick } from 'vue'
import { useEventsStore } from '@/stores/events.js'
import { useMusicStore } from '@/stores/music.js'
import { useUserStore } from '@/stores/user.js'
import { fetchAPI } from '@/utils/api.js'
import ExplorePage from './ExplorePage.vue'

const route = { params: {}, query: {} }
vi.mock('vue-router', () => ({ useRoute: () => route, useRouter: () => ({ push: vi.fn(), replace: vi.fn() }) }))
vi.mock('@/router/index.js', () => ({ default: { push: vi.fn(), replace: vi.fn() } }))
vi.mock('@/utils/api.js', () => ({ fetchAPI: vi.fn(), postToAPI: vi.fn(), request: vi.fn() }))

const piece = (n) => ({ tags: [],
  musicPieceId: `m${n}`, name: `Song ${n}`, coverUrl: null, artistSummary: { artistId: `a${n}`, artistName: `Artist ${n}` },
  uploader: { userId: `u${n}`, pfpUrl: null, username: `user${n}` }, isAvailable: true,
})
const topPiece = (n) => ({ ...piece(n), name: `Top ${n}`, playCount: 20 - n })

// Answers each GET by its path
function backend(answers) {
  fetchAPI.mockImplementation(async (url) => {
    const path = new URL(url, 'http://x').pathname
    const answer = Object.entries(answers).find(([key]) => path.endsWith(key))
    if (!answer) throw new Error(`Unexpected call: ${url}`)
    return typeof answer[1] === 'function' ? answer[1](url) : answer[1]
  })
}

let wrapper
beforeEach(() => {
  setActivePinia(createPinia())
  useUserStore().login({ userId: 'u1', username: 'me', onboardingStep: 'DONE' }, 'token')
  route.query = {}
  fetchAPI.mockReset()
})
afterEach(() => {
  wrapper?.unmount()
  wrapper = null
  vi.useRealTimers()
})

async function render() {
  wrapper = mount(ExplorePage, {
    global: { stubs: { AppHeader: true, AppFooter: true, RouterLink: { props: ['to'], template: '<a :data-to="JSON.stringify(to)"><slot /></a>' } } },
  })
  await flushPromises()
}

const section = (heading) => wrapper.find(`section[aria-labelledby="${heading}"]`)

it('shows linked tags on song results, and none on playlist tiles', async () => {
  vi.useFakeTimers()
  route.query = { category: 'MUSIC' }
  backend({ '/api/tags': [], '/api/core/top': [], '/api/core/search': { results: [{ ...piece(1), tags: ['chill', 'r&b'] }], totalResults: 1 } })
  await render()
  await wrapper.get('#explore-search').setValue('mix')
  await vi.advanceTimersByTimeAsync(400)
  await flushPromises()
  const tags = wrapper.get('.piece-tags').findAll('a.tag')
  expect(tags.map(t => t.text())).toEqual(['Chill', 'R&B'])
  expect(JSON.parse(tags[1].attributes('data-to'))).toEqual({ name: 'ExploreTag', params: { tag: 'r&b' } })
  wrapper.unmount()

  route.query = { category: 'PLAYLISTS' }
  backend({ '/api/tags': [], '/api/core/top': [], '/api/core/search': { results: [{ playlistId: 'p1', playlistName: 'Mix', ownerUsername: 'pal', tags: ['chill'] }], totalResults: 1 } })
  await render()
  await wrapper.get('#explore-search').setValue('mix')
  await vi.advanceTimersByTimeAsync(400)
  await flushPromises()
  expect(wrapper.text()).toContain('Mix')
  expect(wrapper.find('a.tag[data-to*="chill"]').exists()).toBe(false)
})

it('shows genre tiles that link to their tag page, and this week\'s top songs ranked across two lists', async () => {
  backend({
    '/api/tags': ['chill', 'lo-fi', 'r&b'],
    '/api/core/top': Array.from({ length: 10 }, (_, i) => topPiece(i + 1)),
  })
  await render()
  const tiles = section('tags-heading').findAll('a.tag')
  expect(tiles.map((t) => t.text())).toEqual(['Chill', 'Lo-Fi', 'R&B'])
  expect(JSON.parse(tiles[1].attributes('data-to'))).toEqual({ name: 'ExploreTag', params: { tag: 'lo-fi' } })

  const ranks = section('top-heading').findAll('.rk').map((r) => r.text())
  expect(ranks).toEqual(['1', '2', '3', '4', '5', '6', '7', '8', '9', '10'])
  expect(section('top-heading').findAll('button.play')).toHaveLength(10)
  expect(section('top-heading').find('.ct').text()).toBe('19')
})

it('puts a different top artist on each genre tile, with their photo', async () => {
  const kendrick = { artistId: 'a1', artistName: 'Kendrick Lamar', artistPfpUrl: 'https://cdn/k.webp' }
  const kanye = { artistId: 'a2', artistName: 'Kanye West', artistPfpUrl: null }
  backend({
    '/api/tags': ['hip-hop', 'rap', 'blues'],
    '/api/core/top': [],
    '/api/tags/overview': [
      { tag: 'hip-hop', topArtists: [kendrick, kanye] },
      { tag: 'rap', topArtists: [kendrick, kanye] },
      { tag: 'blues', topArtists: [] },
    ],
  })
  await render()
  const tiles = section('tags-heading').findAll('a.tag')
  expect(tiles.map((t) => t.text())).toEqual(['Hip-HopKendrick Lamar', 'RapKanye West', 'Blues'])
  expect(tiles[0].get('img.tag-photo').attributes('src')).toBe('https://cdn/k.webp')
  // No photo: the plain tile with the big note
  expect(tiles[1].find('img').exists()).toBe(false)
  expect(tiles[1].find('.tag-icon').exists()).toBe(true)
})

it('plays a top song with the rest queued', async () => {
  backend({ '/api/tags': [], '/api/core/top': [topPiece(1), topPiece(2)] })
  await render()
  const music = useMusicStore()
  const playPieces = vi.spyOn(music, 'playPieces').mockResolvedValue(true)
  await section('top-heading').findAll('button.play')[1].trigger('click')
  expect(playPieces).toHaveBeenCalledWith([topPiece(1), topPiece(2)], 1)
  // No tags: the genre section is left out
  expect(section('tags-heading').exists()).toBe(false)
})

it('suggests songs like the last one played, from Discover, and lists matches from the event stream', async () => {
  backend({ '/api/tags': [], '/api/core/top': [], '/m7/discover': { musicPieces: [piece(8), piece(9)] } })
  const events = useEventsStore()
  await render()
  expect(section('similar-heading').exists()).toBe(false)

  events.recents = { recents: [{ musicPiece: piece(7), playlistId: null }] }
  events.matches = { matches: [{ user: { userId: 'u5', username: 'jordan', pfpUrl: null }, compatibility: 87, sharedArtists: [], sharedTags: ['chill', 'r&b'] }] }
  await flushPromises()
  expect(section('similar-heading').text()).toContain('More Like Song 7')
  expect(section('similar-heading').text()).toContain('Song 8')
  expect(section('match-heading').text()).toContain('jordan')
  expect(section('match-heading').text()).toContain('Super')
  expect(section('match-heading').text()).toContain('You both listen to chill and r&b.')
})

it('searches from Explore, opening on the tab named in the link, and Cancel goes back to browsing', async () => {
  vi.useFakeTimers()
  route.query = { category: 'PLAYLISTS' }
  backend({
    '/api/tags': ['chill'],
    '/api/core/top': [],
    '/api/core/search': (url) => {
      expect(new URL(url, 'http://x').searchParams.get('category')).toBe('PLAYLISTS')
      return { results: [{ playlistId: 'p1', playlistName: 'Road trip', playlistCoverUrl: null, ownerUsername: 'maya', totalPieces: 3 }], totalResults: 1 }
    },
  })
  await render()
  await wrapper.get('#explore-search').setValue('road')
  await vi.advanceTimersByTimeAsync(400)
  await flushPromises()
  expect(section('results-heading').text()).toContain('Road trip')
  expect(section('tags-heading').exists()).toBe(false)

  await wrapper.get('button.cancel').trigger('click')
  await nextTick()
  expect(section('results-heading').exists()).toBe(false)
  expect(section('tags-heading').exists()).toBe(true)
})

it('searches artists first, then people, music and playlists, with artists from their own endpoint', async () => {
  vi.useFakeTimers()
  backend({
    '/api/tags': [],
    '/api/core/top': [],
    '/api/artists': [{ artistId: 'a1', artistName: 'Tame Impala', artistPfpUrl: null }],
    '/api/core/search': { results: [{ userId: 'u9', username: 'tamefan', profilePictureUrl: null }], totalResults: 1 },
  })
  await render()
  expect(wrapper.get('#explore-search').attributes('placeholder')).toBe('Search artists, people, music and playlists')
  await wrapper.get('#explore-search').setValue('tame')
  await vi.advanceTimersByTimeAsync(400)
  await flushPromises()
  expect(wrapper.findAll('[role="tab"]').map((tab) => tab.text())).toEqual(['Artists', 'People', 'Music', 'Playlists'])
  expect(wrapper.get('[aria-selected="true"]').text()).toBe('Artists')
  expect(fetchAPI.mock.calls.at(-1)[0]).toContain('/api/artists?q=tame')
  expect(wrapper.get('.artists .name').text()).toBe('Tame Impala')
  expect(wrapper.find('button.more').exists()).toBe(false)

  await wrapper.findAll('[role="tab"]')[1].trigger('click')
  await flushPromises()
  expect(fetchAPI.mock.calls.at(-1)[0]).toContain('category=USERS')
  expect(wrapper.get('.person-name').text()).toBe('tamefan')
})

it('lists every artist A to Z, a page at a time', async () => {
  const artist = (n) => ({ artistId: `a${n}`, artistName: `Artist ${n}`, artistPfpUrl: null })
  backend({
    '/api/tags': [],
    '/api/core/top': [],
    '/api/artists/all': (url) => (url.includes('cursor=')
      ? { artists: [artist(3)], nextCursor: null }
      : { artists: [artist(1), artist(2)], nextCursor: 'QXJ0aXN0IDI' }),
  })
  await render()
  const names = () => section('artists-heading').findAll('.name').map((n) => n.text())
  expect(names()).toEqual(['Artist 1', 'Artist 2'])
  await section('artists-heading').get('button.more').trigger('click')
  await flushPromises()
  expect(fetchAPI.mock.calls.at(-1)[0]).toBe('/api/artists/all?cursor=QXJ0aXN0IDI')
  expect(names()).toEqual(['Artist 1', 'Artist 2', 'Artist 3'])
  expect(section('artists-heading').find('button.more').exists()).toBe(false)
})

it('opens a song from its result, and plays it from the button', async () => {
  vi.useFakeTimers()
  route.query = { category: 'MUSIC' }
  backend({ '/api/tags': [], '/api/core/top': [], '/api/core/search': { results: [piece(1), piece(2)], totalResults: 2 } })
  await render()
  await wrapper.get('#explore-search').setValue('song')
  await vi.advanceTimersByTimeAsync(400)
  await flushPromises()
  const links = wrapper.findAll('.song-link')
  expect(links).toHaveLength(2)
  expect(JSON.parse(links[1].attributes('data-to'))).toEqual({ name: 'Piece', params: { musicPieceId: 'm2' } })

  const play = vi.spyOn(useMusicStore(), 'playPieces').mockImplementation(() => true)
  await wrapper.findAll('.song-play')[1].trigger('click')
  expect(play).toHaveBeenCalledWith(expect.any(Array), 1)
  wrapper.unmount()
})
