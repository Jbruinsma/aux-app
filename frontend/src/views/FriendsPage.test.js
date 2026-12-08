import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { flushPromises, mount } from '@vue/test-utils'
import { fetchAPI, request } from '@/utils/api.js'
import { useEventsStore } from '@/stores/events.js'
import { useListenAlongStore } from '@/stores/listenAlong.js'
import { useMusicStore } from '@/stores/music.js'
import { useNotificationStore } from '@/stores/notification.js'
import FriendsPage from './FriendsPage.vue'

vi.mock('vue-router', () => ({ useRoute: () => ({ params: {}, name: 'Friends' }), useRouter: () => ({ push: vi.fn(), replace: vi.fn() }) }))
vi.mock('@/router/index.js', () => ({ default: { push: vi.fn(), replace: vi.fn() } }))
vi.mock('@/utils/api.js', () => ({ fetchAPI: vi.fn(), postToAPI: vi.fn(), request: vi.fn() }))

const piece = (id, name, artistName = 'Kendrick Lamar') => ({ musicPieceId: id, name, coverUrl: `/covers/${id}.webp`, artistSummary: { artistId: `a_${id}`, artistName } })
const at = (minutesAgo) => new Date(Date.now() - minutesAgo * 60_000).toISOString()
const friend = (username, { online = false, now = null, last = null, minutes = 0 } = {}) => ({
  userId: `u_${username}`, username, pfpUrl: null, isOnline: online, canListenAlong: true, lastActiveAt: null,
  nowPlaying: now ? { musicPiece: now, at: at(1) } : null,
  lastPlayed: last ? { musicPiece: last, at: at(minutes) } : null,
})
const FRIENDS = [
  friend('getty', { online: true, now: piece('m1', 'Violent Crimes', 'Kanye West') }),
  friend('tow', { online: true, last: piece('m2', 'Bando'), minutes: 18 }),
  friend('test1', { last: piece('m3', 'Swimming Pools (Drank)'), minutes: 190 }),
  friend('test3'),
]

let wrapper
beforeEach(() => {
  setActivePinia(createPinia())
  fetchAPI.mockReset()
  request.mockReset().mockResolvedValue(undefined)
})
afterEach(() => {
  wrapper?.unmount()
  useListenAlongStore().stop({ quiet: true })
  useNotificationStore().hide()
})

async function render(response = { totalResults: FRIENDS.length, friends: FRIENDS }) {
  fetchAPI.mockResolvedValue(response)
  wrapper = mount(FriendsPage, { global: { stubs: { AppHeader: true, AppFooter: true, RouterLink: { props: ['to'], template: '<a :href="JSON.stringify(to)"><slot /></a>' } } } })
  await flushPromises()
}

it("lists friends with who's online, what they're playing or last played, and links", async () => {
  await render()
  expect(fetchAPI.mock.calls[0][0]).toContain('/api/users/me/friends?limit=20&offset=0')
  expect(wrapper.get('.meta').text()).toBe('4 friends')
  const rows = wrapper.findAll('.fr')
  expect(rows.map((row) => row.get('.name').text())).toEqual(['getty', 'tow', 'test1', 'test3'])
  expect(rows.map((row) => row.get('.status').text().replace(', online', ''))).toEqual(['Listening Now', 'Online', '3 hours ago', 'No plays yet'])
  // Spotify's listening activity: the short time on the right of the name (an equalizer while they're listening)
  expect(rows.map((row) => row.get('.when').text())).toEqual(['', '18 minutes', '3 hours', ''])
  expect(rows[0].find('.when .eq').exists()).toBe(true)
  expect(rows.map((row) => row.get('.track').text())).toEqual(['Violent Crimes•Kanye West', 'Bando•Kendrick Lamar', 'Swimming Pools (Drank)•Kendrick Lamar', 'No plays yet'])
  expect(rows.map((row) => row.find('.dot').exists())).toEqual([true, true, false, false])
  expect(rows.map((row) => row.find('.ti').exists() ? row.get('.ti').text() : null)).toEqual(['Violent Crimes', 'Bando', 'Swimming Pools (Drank)', null])
  // The third line names the album when the song is on one, else says what it does
  expect(rows.map((row) => row.find('.ctx-text').exists() ? row.get('.ctx-text').text() : null)).toEqual(['Listening Now', null, null, null])
  expect(JSON.parse(rows[0].get('.ti').attributes('href'))).toEqual({ name: 'Piece', params: { musicPieceId: 'm1' } })
  expect(JSON.parse(rows[0].get('.ar').attributes('href'))).toEqual({ name: 'Artist', params: { artistId: 'a_m1' } })
  expect(JSON.parse(rows[0].get('.name').attributes('href'))).toEqual({ name: 'Profile', params: { username: 'getty' } })
  // Only friends who are listening get Listen Along
  expect(rows.map((row) => row.find('.act button').exists())).toEqual([true, false, false, false])
})

it('opens the exact song from its title and never starts playing it from the row', async () => {
  await render()
  const playPieces = vi.spyOn(useMusicStore(), 'playPieces').mockResolvedValue(true)
  expect(wrapper.find('.ctx button').exists()).toBe(false)
  expect(wrapper.find('button.cover-btn').exists()).toBe(false)
  await wrapper.findAll('.ctx')[0].trigger('click')
  await wrapper.findAll('.ti')[1].trigger('click')
  expect(playPieces).not.toHaveBeenCalled()
  expect(JSON.parse(wrapper.findAll('.ti')[1].attributes('href'))).toEqual({ name: 'Piece', params: { musicPieceId: 'm2' } })
})

it('listens along: shows the bar and highlights the row, and Stop ends it', async () => {
  await render()
  const music = useMusicStore()
  vi.spyOn(music, 'playPieces').mockImplementation(async (pieces) => {
    music.currentMusicPiece = { ...music.currentMusicPiece, uuid: pieces[0].musicPieceId, mp3File: 'x' }
    music.isPlaying = true
    return true
  })
  request.mockResolvedValueOnce({ username: 'getty', serverTime: new Date().toISOString(), nowPlaying: FRIENDS[0].nowPlaying, endedReason: null })
  await wrapper.get('.act button').trigger('click')
  await flushPromises()
  expect(wrapper.get('.along-bar').text()).toContain('Listening Along with getty')
  expect(wrapper.get('.along-bar').text()).toContain('Violent Crimes · Kanye West')
  expect(wrapper.get('.fr.along .name').text()).toBe('getty')
  expect(wrapper.find('.fr.along .act button').exists()).toBe(false)
  expect(wrapper.get('.fr.along .badge').text()).toBe("You're Listening Along")
  await wrapper.get('.along-bar button').trigger('click')
  expect(wrapper.find('.along-bar').exists()).toBe(false)
})

it('shows Show more until every friend is loaded', async () => {
  await render({ totalResults: 5, friends: FRIENDS })
  fetchAPI.mockResolvedValueOnce({ totalResults: 5, friends: [friend('juno')] })
  await wrapper.get('.more').trigger('click')
  await flushPromises()
  expect(fetchAPI.mock.calls.at(-1)[0]).toContain('offset=4')
  expect(wrapper.findAll('.fr')).toHaveLength(5)
  expect(wrapper.find('.more').exists()).toBe(false)
})

it('says when there are no friends yet, or the list fails', async () => {
  await render({ totalResults: 0, friends: [] })
  expect(wrapper.text()).toContain('No friends yet')
  expect(wrapper.text()).toContain('Search above to follow people')
  wrapper.unmount()
  fetchAPI.mockReset()
  fetchAPI.mockRejectedValue(new Error('down'))
  wrapper = mount(FriendsPage, { global: { stubs: { AppHeader: true, AppFooter: true, RouterLink: { template: '<a><slot /></a>' } } } })
  await flushPromises()
  expect(wrapper.text()).toContain("We couldn't load your friends")
  expect(wrapper.text()).toContain('Try again')
})

it('names the album on the third line when the song is on one', async () => {
  const song = { ...piece('m9', 'Nights', 'Frank Ocean'), album: { albumId: 'l1', albumName: 'Blonde' } }
  await render({ totalResults: 1, friends: [friend('juno', { last: song, minutes: 5 })] })
  expect(wrapper.get('.ctx-text').text()).toBe('Blonde')
  expect(wrapper.get('.when').text()).toBe('5 minutes')
})

it("shows who is listening along with you, and doesn't let you listen along with them", async () => {
  await render()
  const events = (await import('@/stores/events.js')).useEventsStore()
  events.listeners = { listeners: [{ userId: 'u_getty', username: 'getty', pfpUrl: null }] }
  await flushPromises()
  const row = wrapper.findAll('.fr')[0]
  expect(row.get('.badge').text()).toBe('Listening Along with You')
  expect(row.find('.act button').exists()).toBe(false)
  const music = useMusicStore()
  const play = vi.spyOn(music, 'playPieces')
  expect(await useListenAlongStore().start(FRIENDS[0])).toBe(false)
  expect(play).not.toHaveBeenCalled()
  expect(useNotificationStore().message).toContain("getty is listening along with you, so you can't listen along with them.")
})

it("hides Listen Along when the friend's settings leave you out", async () => {
  await render({ totalResults: 1, friends: [{ ...FRIENDS[0], canListenAlong: false }] })
  expect(wrapper.find('.act button').exists()).toBe(false)
})

it('replaces a friend\'s row from the friends event and keeps the order', async () => {
  await render()
  expect(wrapper.findAll('.fr .name').map((n) => n.text())).toEqual(['getty', 'tow', 'test1', 'test3'])
  useEventsStore().friendChange = { ...FRIENDS[2], isOnline: true, nowPlaying: { musicPiece: piece('m9', 'Alright'), at: new Date().toISOString() } }
  await flushPromises()
  expect(wrapper.findAll('.fr .name').map((n) => n.text())).toEqual(['test1', 'getty', 'tow', 'test3'])
  expect(wrapper.findAll('.fr')[0].text()).toContain('Alright')
  expect(fetchAPI).toHaveBeenCalledTimes(1)
})
