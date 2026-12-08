import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { flushPromises, mount } from '@vue/test-utils'
import { useEventsStore } from '@/stores/events.js'
import { useMusicStore } from '@/stores/music.js'
import { useUserStore } from '@/stores/user.js'
import { fetchAPI } from '@/utils/api.js'
import ChartsPage from './ChartsPage.vue'

vi.mock('vue-router', () => ({ useRoute: () => ({ params: {}, query: {} }), useRouter: () => ({ push: vi.fn(), replace: vi.fn() }) }))
vi.mock('@/router/index.js', () => ({ default: { push: vi.fn(), replace: vi.fn() } }))
vi.mock('@/utils/api.js', () => ({ fetchAPI: vi.fn(), postToAPI: vi.fn(), request: vi.fn() }))

const artist = (n) => ({ artistId: `a${n}`, artistName: `Artist ${n}`, artistPfpUrl: null })
const topPiece = (n, artistN = n, playCount = 100 - n) => ({
  musicPieceId: `m${n}`, name: `Top ${n}`, coverUrl: null, artistSummary: artist(artistN), playCount,
  uploader: { userId: `u${n}`, pfpUrl: null, username: `user${n}` },
})
const album = (n) => ({ albumId: `l${n}`, albumName: `Album ${n}`, coverUrl: null, artistSummary: artist(n), pieceCount: 3, canEdit: false })

// Answers each GET by its path
function backend(answers) {
  fetchAPI.mockImplementation(async (url) => {
    const path = new URL(url, 'http://x').pathname
    const answer = Object.entries(answers).find(([key]) => path.endsWith(key))
    if (!answer) throw new Error(`Unexpected call: ${url}`)
    if (answer[1] instanceof Error) throw answer[1]
    return typeof answer[1] === 'function' ? answer[1](url) : answer[1]
  })
}

const EMPTY = {
  '/api/core/top': [],
  '/api/core/top-artists': [],
  '/api/tags': [],
  '/api/tags/overview': [],
  '/api/albums/top/me': { albums: [] },
}

let wrapper
beforeEach(() => {
  setActivePinia(createPinia())
  useUserStore().login({ userId: 'u1', username: 'me', onboardingStep: 'DONE' }, 'token')
  fetchAPI.mockReset()
})
afterEach(() => {
  wrapper?.unmount()
  wrapper = null
})

async function render({ stream = true } = {}) {
  if (stream) useEventsStore().topArtists = { artists: [] }
  wrapper = mount(ChartsPage, {
    global: { stubs: { AppHeader: true, AppFooter: true, RouterLink: { props: ['to'], template: '<a :data-to="JSON.stringify(to)"><slot /></a>' } } },
  })
  await flushPromises()
}

const section = (heading) => wrapper.find(`section[aria-labelledby="${heading}"]`)
// Top tracks and top artists are the two columns of one section
const tracks = () => wrapper.findAll('.chart')[0]
const topArtists = () => wrapper.findAll('.chart')[1]

it('features first place and ranks the rest of the top tracks with a plain plays column and no bar', async () => {
  backend({ ...EMPTY, '/api/core/top': [topPiece(1, 1, 1280), topPiece(2), topPiece(3)] })
  await render()
  const feature = tracks().get('.feature')
  expect(feature.get('.ti').text()).toBe('Top 1')
  expect(feature.get('.sub').text()).toBe('Artist 1')
  expect(feature.get('.num').text()).toContain('1,280')

  expect(tracks().get('.col-head').text()).toBe('Plays')
  const rows = tracks().findAll('.tr')
  expect(rows.map((row) => [row.get('.rk').text(), row.get('.ti').text(), row.get('.num').text()])).toEqual([
    ['2', 'Top 2', '98'],
    ['3', 'Top 3', '97'],
  ])
  expect(tracks().find('.cnt').exists()).toBe(false)
  expect(tracks().find('.ctrk').exists()).toBe(false)
})

it('plays from the feature, a row or Play all, with the right song in the queue', async () => {
  const pieces = [topPiece(1), topPiece(2), topPiece(3)]
  backend({ ...EMPTY, '/api/core/top': pieces })
  await render()
  const playPieces = vi.spyOn(useMusicStore(), 'playPieces').mockResolvedValue(true)
  // The feature's button is first, then second place onwards
  await tracks().findAll('button.play')[1].trigger('click')
  expect(playPieces).toHaveBeenLastCalledWith(pieces, 1)
  await tracks().findAll('button.play')[2].trigger('click')
  expect(playPieces).toHaveBeenLastCalledWith(pieces, 2)
  await tracks().get('.feature button.play').trigger('click')
  expect(playPieces).toHaveBeenLastCalledWith(pieces, 0)
  await tracks().get('button.btn.primary').trigger('click')
  expect(playPieces).toHaveBeenLastCalledWith(pieces, 0)
})

it('features the top artist and ranks the rest', async () => {
  backend({ ...EMPTY, '/api/core/top': [topPiece(1, 1, 40)], '/api/core/top-artists': [
    { artistSummary: artist(2), playCount: 50 }, { artistSummary: artist(1), playCount: 40 },
  ] })
  await render()
  expect(topArtists().get('.feature .ti').text()).toBe('Artist 2')
  expect(topArtists().get('.feature .num').text()).toContain('50')
  const rows = topArtists().findAll('li.row')
  expect(rows.map((row) => [row.get('.rk').text(), row.get('.name').text(), row.get('.num').text()])).toEqual([['2', 'Artist 1', '40']])
  expect(JSON.parse(rows[0].get('a').attributes('data-to'))).toEqual({ name: 'Artist', params: { artistId: 'a1' } })
})

it('has no rows under first place when only one song was played', async () => {
  backend({ ...EMPTY, '/api/core/top': [topPiece(1)] })
  await render()
  expect(tracks().find('.feature').exists()).toBe(true)
  expect(tracks().find('.tr').exists()).toBe(false)
  expect(tracks().find('.col-head').exists()).toBe(false)
})

it('offers time frames up to a year and reloads both charts for the one picked', async () => {
  backend({ ...EMPTY, '/api/core/top': [topPiece(1)] })
  await render()
  const options = wrapper.findAll('#chart-period option')
  expect(options.map((o) => o.element.value)).toEqual(['7d', '30d', '90d', '180d', '365d'])
  expect(options.some((o) => o.element.disabled)).toBe(false)
  expect(options[4].text()).toBe('Last Year')
  await wrapper.get('#chart-period').setValue('365d')
  await flushPromises()
  expect(fetchAPI.mock.calls.filter(([url]) => url.includes('/api/core/top')).map(([url]) => url)).toEqual([
    '/api/core/top-artists?period=7d', '/api/core/top?period=7d',
    '/api/core/top-artists?period=365d', '/api/core/top?period=365d',
  ])
})

it('says nothing was played yet, and leaves the artists out', async () => {
  backend(EMPTY)
  await render()
  expect(tracks().text()).toContain('Nothing played in this time frame yet')
  expect(tracks().find('button.btn.primary').exists()).toBe(false)
  expect(wrapper.find('#artists-heading').exists()).toBe(false)
  expect(section('genre-heading').exists()).toBe(false)
})

it('shows an error for the tracks without breaking the rest of the page', async () => {
  backend({ ...EMPTY, '/api/core/top': new Error('down') })
  await render()
  expect(tracks().text()).toContain("We couldn't load the top tracks.")
  expect(wrapper.find('#artists-heading').exists()).toBe(false)
  expect(section('mine-albums-heading').text()).toContain('No top albums yet')
})

it('opens on the first genre and switches its songs and artists when another is picked', async () => {
  backend({
    ...EMPTY,
    '/api/tags': ['hip-hop', 'lo-fi'],
    '/api/tags/overview': [
      { tag: 'hip-hop', topArtists: [artist(1), artist(2)] },
      { tag: 'lo-fi', topArtists: [artist(3)] },
    ],
    '/music-pieces': (url) => ({
      musicPieces: url.includes('/hip-hop/') ? [topPiece(1), topPiece(2)] : [topPiece(3)],
      nextCursor: null,
    }),
  })
  await render()
  const genre = section('genre-heading')
  expect(genre.findAll('[role="tab"]').map((tab) => tab.text())).toEqual(['Hip-Hop', 'Lo-Fi'])
  expect(genre.get('[aria-selected="true"]').text()).toBe('Hip-Hop')
  expect(genre.findAll('.tr')).toHaveLength(2)
  // Their counts are all-time while the order is the last 30 days, so no counts are shown
  expect(genre.find('.cnt').exists()).toBe(false)
  expect(genre.find('.num').exists()).toBe(false)
  expect(genre.findAll('li.row').map((row) => row.get('.name').text())).toEqual(['Artist 1', 'Artist 2'])
  expect(genre.get('.see-all').text()).toBe('See every Hip-Hop song')

  await genre.findAll('[role="tab"]')[1].trigger('click')
  await flushPromises()
  expect(genre.get('[aria-selected="true"]').text()).toBe('Lo-Fi')
  expect(genre.findAll('.tr').map((row) => row.get('.ti').text())).toEqual(['Top 3'])
  expect(genre.findAll('li.row').map((row) => row.get('.name').text())).toEqual(['Artist 3'])
})

it('says so when a genre has no songs or artists yet', async () => {
  backend({
    ...EMPTY,
    '/api/tags': ['jazz'],
    '/api/tags/overview': [{ tag: 'jazz', topArtists: [] }],
    '/music-pieces': { musicPieces: [], nextCursor: null },
  })
  await render()
  expect(section('genre-heading').text()).toContain('No Jazz songs yet')
  expect(section('genre-heading').text()).toContain('No Jazz artists yet')
})

it('shows only the first ten of a genre\'s songs', async () => {
  backend({
    ...EMPTY,
    '/api/tags': ['pop'],
    '/music-pieces': { musicPieces: Array.from({ length: 50 }, (_, i) => topPiece(i + 1)), nextCursor: '50' },
  })
  await render()
  expect(section('genre-heading').findAll('.tr')).toHaveLength(10)
})

it('shows your top artists five at first, and your top albums', async () => {
  backend({ ...EMPTY, '/api/albums/top/me': { albums: [album(1), album(2)] } })
  await render({ stream: false })
  useEventsStore().topArtists = { artists: [1, 2, 3, 4, 5, 6, 7].map(artist) }
  await flushPromises()
  const mine = section('mine-artists-heading')
  expect(mine.findAll('li.row')).toHaveLength(5)
  await mine.get('button.more').trigger('click')
  expect(mine.findAll('li.row')).toHaveLength(7)
  expect(mine.get('button.more').text()).toBe('Show less')

  expect(fetchAPI.mock.calls.map(([url]) => url)).toContain('/api/albums/top/me')
  expect(section('mine-albums-heading').findAll('li')).toHaveLength(2)
})

it('gives a brand-new account a next step instead of a blank area', async () => {
  backend(EMPTY)
  await render()
  expect(section('mine-artists-heading').text()).toContain('No top artists yet')
  expect(section('mine-artists-heading').find('a.btn').exists()).toBe(true)
  expect(section('mine-albums-heading').text()).toContain('No top albums yet')
})

it('shows loading while the event stream has not answered, and an error when it cannot connect', async () => {
  backend(EMPTY)
  await render({ stream: false })
  expect(section('mine-artists-heading').text()).toContain('Loading your top artists…')
  useEventsStore().status = 'error'
  await flushPromises()
  expect(section('mine-artists-heading').text()).toContain("We couldn't load your top artists.")
})
