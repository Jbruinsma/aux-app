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

async function render(response = { totalResults: FRIENDS.length, friends: FRIENDS }, activity = []) {
  fetchAPI.mockImplementation(async (url) => (url.includes('/friends/activity') ? { activity } : response))
  wrapper = mount(FriendsPage, { global: { stubs: { AppHeader: true, AppFooter: true, RouterLink: { props: ['to'], template: '<a :href="JSON.stringify(to)"><slot /></a>' } } } })
  await flushPromises()
}

const href = (el) => JSON.parse(el.attributes('href'))

it("shows who's listening in cards, what the others played in the activity list, and the rest by name", async () => {
  await render()
  expect(fetchAPI.mock.calls[0][0]).toContain('/api/users/me/friends?limit=20&offset=0')
  expect(wrapper.get('.meta').text()).toBe('4 friends · 1 listening now')
  expect(wrapper.findAll('h2').map((h) => h.text())).toEqual(expect.arrayContaining(['Listening Now', 'Friend Activity', 'No Plays Yet']))
  const cards = wrapper.findAll('.fr')
  expect(cards.map((row) => row.get('.name').text())).toEqual(['getty', 'test3'])
  expect(cards.map((row) => row.get('.status').text().replace(', online', ''))).toEqual(['Listening Now', 'No plays yet'])
  expect(cards[0].get('.ti').text()).toBe('Violent Crimes')
  expect(href(cards[0].get('.ti'))).toEqual({ name: 'Piece', params: { musicPieceId: 'm1' } })
  expect(href(cards[0].get('.ar'))).toEqual({ name: 'Artist', params: { artistId: 'a_m1' } })
  expect(href(cards[0].get('.name'))).toEqual({ name: 'Profile', params: { username: 'getty' } })
  // Only friends who are listening get Listen Along
  expect(cards.map((row) => row.find('.act button').exists())).toEqual([true, false])
  // Someone is listening, so nothing is spotlighted
  expect(wrapper.find('.spot').exists()).toBe(false)
  const rows = wrapper.findAll('.row')
  expect(rows.map((row) => [row.get('.row-name').text(), row.get('.row-title').text(), row.get('.row-when').text()]))
    .toEqual([['tow', 'Bando', '18 minutes'], ['test1', 'Swimming Pools (Drank)', '3 hours']])
  expect(rows.map((row) => row.find('.dot').exists())).toEqual([true, false])
})

it('spotlights the newest play when nobody is listening, and lists the rest without repeats', async () => {
  const song = { ...piece('m9', 'Nights', 'Frank Ocean'), album: { albumId: 'l1', albumName: 'Blonde' } }
  const juno = friend('juno', { last: song, minutes: 5 })
  const older = { userId: 'u_juno', username: 'juno', pfpUrl: null, listen: { musicPiece: piece('m8', 'Ivy', 'Frank Ocean'), at: at(60) } }
  await render({ totalResults: 1, friends: [juno] }, [{ ...older, listen: juno.lastPlayed }, older])
  expect(wrapper.get('.spot-who').text()).toContain('juno played this 5 minutes ago')
  expect(wrapper.get('.spot-title').text()).toBe('Nights')
  expect(wrapper.get('.spot-sub').text()).toBe('Frank Ocean · Blonde')
  expect(wrapper.findAll('.row-title').map((t) => t.text())).toEqual(['Ivy'])
  const play = vi.spyOn(useMusicStore(), 'playPieces').mockResolvedValue(true)
  await wrapper.get('.row-play').trigger('click')
  expect(play.mock.calls[0][0].map((p) => p.musicPieceId)).toEqual(['m9', 'm8'])
  expect(play.mock.calls[0][1]).toBe(1)
})

it("still lists each friend's last play when the activity can't be read", async () => {
  fetchAPI.mockImplementation(async (url) => {
    if (url.includes('/friends/activity')) throw new Error('404')
    return { totalResults: FRIENDS.length, friends: FRIENDS }
  })
  wrapper = mount(FriendsPage, { global: { stubs: { AppHeader: true, AppFooter: true, RouterLink: { template: '<a><slot /></a>' } } } })
  await flushPromises()
  expect(wrapper.findAll('.row-title').map((t) => t.text())).toEqual(['Bando', 'Swimming Pools (Drank)'])
})

it('suggests people with similar taste and follows them', async () => {
  await render()
  useEventsStore().matches = { matches: [{ user: { userId: 'u_maya', username: 'maya', pfpUrl: null }, compatibility: 87, sharedArtists: [{ artistId: 'a1', artistName: 'Yeat' }], sharedTags: [] }] }
  await flushPromises()
  const person = wrapper.get('.person')
  expect(person.text()).toContain('Super · 87%')
  expect(person.text()).toContain('Yeat')
  await person.get('button').trigger('click')
  await flushPromises()
  expect(request.mock.calls[0][0]).toBe('PUT')
  expect(request.mock.calls[0][1]).toContain('/api/users/maya/follow')
  expect(person.get('button').text()).toBe('Following')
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
  expect(wrapper.findAll('.fr .name').map((n) => n.text())).toEqual(['getty', 'test3', 'juno'])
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
  const calls = fetchAPI.mock.calls.length
  useEventsStore().friendChange = { ...FRIENDS[2], isOnline: true, nowPlaying: { musicPiece: piece('m9', 'Alright'), at: new Date().toISOString() } }
  await flushPromises()
  expect(wrapper.findAll('.fr .name').map((n) => n.text())).toEqual(['test1', 'getty', 'test3'])
  expect(wrapper.findAll('.fr')[0].text()).toContain('Alright')
  expect(fetchAPI).toHaveBeenCalledTimes(calls)
})

it('shows a group listening together as one card, and who is listening along with you in a bar', async () => {
  const song = piece('m1', 'Violent Crimes', 'Kanye West')
  const along = (username, host) => ({ ...friend(username, { online: true, now: song }), listeningAlongWith: host })
  const people = [friend('getty', { online: true, now: song }), along('ExO', 'getty'), along('burner', 'getty'), along('cal', 'someone_else'), along('dee', 'me')]
  const { useUserStore } = await import('@/stores/user.js')
  useUserStore().login({ userId: 'u_me', username: 'me', onboardingStep: 'DONE' }, 'token')
  useEventsStore().listeners = { listeners: [{ userId: 'u_dee', username: 'dee', pfpUrl: null }] }
  await render({ totalResults: people.length, friends: people })

  const cards = wrapper.findAll('.live .fr')
  expect(cards.map((card) => card.get('.name').text())).toEqual(['getty', 'cal'])
  expect(cards[0].get('.joiners-text').text()).toBe('ExO and burner listening along')
  expect(cards[0].find('.act button').exists()).toBe(true)
  // A friend following someone who isn't on the page can't be followed in turn
  expect(cards[1].find('.act button').exists()).toBe(false)
  expect(cards[1].get('.badge').text()).toBe('Listening Along with someone_else')
  expect(wrapper.get('.along-bar').text()).toContain('dee is listening along with you')
})
