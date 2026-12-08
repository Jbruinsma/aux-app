import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { flushPromises, mount } from '@vue/test-utils'
import { useNotificationStore } from '@/stores/notification.js'
import { useUserStore } from '@/stores/user.js'
import { useMusicStore } from '@/stores/music.js'
import { useEventsStore } from '@/stores/events.js'
import { fetchAPI, request } from '@/utils/api.js'
import PublicProfile from './PublicProfile.vue'

const { route } = vi.hoisted(() => ({ route: { params: {} } }))
vi.mock('vue-router', () => ({ useRoute: () => route, useRouter: () => ({ push: vi.fn(), replace: vi.fn() }) }))
vi.mock('@/router/index.js', () => ({ default: { push: vi.fn(), replace: vi.fn() } }))
vi.mock('@/utils/api.js', () => ({ fetchAPI: vi.fn(), postToAPI: vi.fn(), request: vi.fn() }))

const profile = (overrides) => ({
  username: 'pal', pfpUrl: null, bannerUrl: null, profileDetails: null, playlists: [], isMe: false, isFollowing: false,
  followingMe: false, followersCount: '12', followingCount: '8', uploadsCount: '3', ...overrides,
})
const piece = (id, artistId, playCount) => ({ tags: [],
  musicPieceId: id, name: `Song ${id}`, coverUrl: null, artistSummary: { artistId, artistName: `Artist ${artistId}`, artistPfpUrl: null }, playCount,
})

// The profile and uploads endpoints
function backend(data, uploads = [], publicUploads = {}) {
  fetchAPI.mockImplementation(async (url) => {
    if (url.includes('/api/music-pieces')) return { uploadedPiecesCount: uploads.length, uploadedMusicPieces: uploads }
    if (url.includes('/music-pieces')) {
      const cursor = new URL(url, 'http://localhost').searchParams.get('cursor') ?? 'first'
      return publicUploads[cursor] ?? { musicPieces: [], nextCursor: null }
    }
    return data
  })
}

let wrapper
beforeEach(() => {
  setActivePinia(createPinia())
  useUserStore().login({ userId: 'u1', username: 'me', onboardingStep: 'DONE' }, 'token')
  route.params = { username: 'pal' }
  fetchAPI.mockReset()
  request.mockReset()
})
afterEach(() => {
  wrapper?.unmount()
  useNotificationStore().hide()
  vi.unstubAllGlobals()
})

async function render() {
  wrapper = mount(PublicProfile, {
    global: { stubs: { AppHeader: true, AppFooter: true, FollowListDialog: { template: '<div />', methods: { open: vi.fn() } }, RouterLink: { template: '<a><slot /></a>' } } },
  })
  await flushPromises()
}

it('follows and unfollows, says Follow back to a follower, and marks friends', async () => {
  backend(profile({ followingMe: true }))
  request.mockResolvedValue(null)
  await render()
  const button = () => wrapper.get('button[aria-pressed]')
  expect(button().text()).toBe('Follow back')
  expect(wrapper.get('.badge').text()).toBe('Follows you')
  await button().trigger('click')
  await flushPromises()
  expect(request).toHaveBeenCalledWith('PUT', expect.stringContaining('/api/users/pal/follow'), undefined, { notifyOnError: false })
  expect(button().text()).toBe('Following')
  expect(wrapper.get('.badge').text()).toBe('Friends')
})

it('opens follower and following lists from the counts, unless canViewFollows is false', async () => {
  route.params = { username: 'me' }
  backend(profile({ username: 'me', isMe: true }))
  await render()
  const counts = wrapper.findAll('.stats button.stat-link')
  expect(counts.map((count) => count.text())).toEqual(['12', '8'])

  wrapper.unmount()
  route.params = { username: 'pal' }
  backend(profile())
  await render()
  expect(wrapper.findAll('.stats button.stat-link')).toHaveLength(2)

  wrapper.unmount()
  backend(profile({ canViewFollows: false }))
  await render()
  expect(wrapper.findAll('.stats button.stat-link')).toHaveLength(0)
  expect(wrapper.get('.stats').text()).toContain('12')
})

it('groups your uploads by artist, most played first, and plays them in that order', async () => {
  route.params = { username: 'me' }
  const uploads = [piece('1', 'a', 5), piece('2', 'b', 30), piece('3', 'a', 40)]
  backend(profile({ username: 'me', isMe: true }), uploads)
  await render()
  const groups = wrapper.findAll('.artist-group')
  expect(groups.map((group) => group.get('.group-name').text())).toEqual(['Artist a', 'Artist b'])
  expect(groups[0].text()).toContain('Plays')
  expect(groups[0].get('.bar .ct').text()).toBe('40')
  const music = useMusicStore()
  const playPieces = vi.spyOn(music, 'playPieces').mockReturnValue(true)
  await groups[1].get('button.play').trigger('click')
  expect(playPieces).toHaveBeenCalledWith([uploads[2], uploads[0], uploads[1]], 2)
})

it('fills recent tracks, top artists, favorite artists and top albums from the one profile call', async () => {
  const recent = [piece('r1', 'a'), piece('r2', 'b')]
  backend(profile({
    recentPlays: recent.map((musicPiece) => ({ musicPiece, playlistId: null, playlistOwnerUsername: null, playlistName: null })),
    topArtists: [{ artistId: 'a', artistName: 'Top One', artistPfpUrl: null }],
    favoriteArtists: [{ artistId: 'f', artistName: 'Fave', artistPfpUrl: null }],
    topAlbums: [{ albumId: 'l1', albumName: 'Currents', coverUrl: null, artistSummary: { artistId: 'a', artistName: 'Top One' }, pieceCount: 3, canEdit: false }],
  }))
  await render()
  const section = (id) => wrapper.get(`section[aria-labelledby="${id}"]`)
  expect(section('recent-heading').findAll('.tr').map((row) => row.get('.ti').text())).toEqual(['Song r1', 'Song r2'])
  expect(section('artists-heading').text()).toContain('Top One')
  expect(section('favorites-heading').text()).toContain('Fave')
  expect(section('albums-heading').text()).toContain('Currents')
  expect(fetchAPI.mock.calls.filter(([url]) => !url.endsWith('/music-pieces')).map(([url]) => url)).toEqual([expect.stringContaining('/api/users/profile/pal')])

  const playPieces = vi.spyOn(useMusicStore(), 'playPieces').mockReturnValue(true)
  await section('recent-heading').findAll('button.play')[1].trigger('click')
  expect(playPieces).toHaveBeenCalledWith(recent, 1)
})

it('loads another user’s uploads and appends the next page', async () => {
  backend(profile(), [], {
    first: { musicPieces: [piece('1', 'a', 0)], nextCursor: 'next' },
    next: { musicPieces: [piece('2', 'a', 4)], nextCursor: null },
  })
  await render()
  const uploads = wrapper.get('section[aria-labelledby="uploads-heading"]')
  // A song nobody has played shows no count
  expect(uploads.text()).not.toContain('0 plays')
  expect(uploads.find('.bar').exists()).toBe(false)
  await uploads.get('button.more').trigger('click')
  await flushPromises()
  expect(fetchAPI).toHaveBeenCalledWith(expect.stringContaining('/api/users/pal/music-pieces?cursor=next'), { notifyOnError: false })
  expect(uploads.findAll('.ti').map((row) => row.text())).toEqual(['Song 2', 'Song 1'])
  expect(uploads.find('button.more').exists()).toBe(false)
})

it('shows the empty state when another user has no visible uploads', async () => {
  backend(profile())
  await render()
  expect(wrapper.get('section[aria-labelledby="uploads-heading"]').text()).toContain('No uploads yet')
})

it('puts the Follow button back and explains when the user is gone', async () => {
  backend(profile())
  request.mockRejectedValue({ status: 404, code: 'USER_NOT_FOUND' })
  await render()
  await wrapper.get('button[aria-pressed]').trigger('click')
  await flushPromises()
  expect(wrapper.get('button[aria-pressed]').text()).toBe('Follow')
  expect(wrapper.get('[role="alert"]').text()).toContain("@pal isn't on Aux anymore")
})

it.each([
  [0, 'Low', 1], [19, 'Low', 1], [20, 'Medium', 2], [39, 'Medium', 2],
  [40, 'High', 3], [59, 'High', 3], [60, 'Very High', 4], [79, 'Very High', 4],
  [80, 'Super', 5], [100, 'Super', 5],
])('shows score %s with level %s and a bar filled to the score', async (score, label) => {
  backend(profile({ compatibility: score, sharedArtists: [], sharedTags: [] }))
  await render()
  expect(wrapper.get('.compatibility-level').text()).toBe(label)
  expect(wrapper.get('.compatibility-meter').attributes('aria-label')).toBe(`${score} percent compatible`)
  expect(wrapper.get('.compatibility-percent').text()).toBe(`${score}%`)
  expect(wrapper.get('.compatibility-fill').attributes('style')).toContain(`width: ${score}%`)
  expect(wrapper.find('.compatibility-shared').exists()).toBe(false)
})

it('prefers shared artists to tags and formats up to three names', async () => {
  backend(profile({ compatibility: 87, sharedArtists: [
    { artistId: 'a1', artistName: 'Frank Ocean' }, { artistId: 'a2', artistName: 'SZA' },
    { artistId: 'a3', artistName: 'Mitski' },
  ], sharedTags: ['r&b'] }))
  await render()
  expect(wrapper.get('.compatibility-shared').text()).toBe('You both listen to Frank Ocean, SZA and Mitski.')
})

it.each([['chill'], ['chill', 'r&b'], ['chill', 'r&b', 'soul']])('uses shared tags when no artists are shared: %j', async (...tags) => {
  backend(profile({ compatibility: 35, sharedArtists: [], sharedTags: tags }))
  await render()
  expect(wrapper.findAll('.compatibility-shared b').map((name) => name.text())).toEqual(tags)
})

it.each(['signed out', 'own profile', 'no listening data', 'older response'])('hides compatibility for %s', async (reason) => {
  if (reason === 'signed out') useUserStore().logout()
  const data = profile({ isMe: reason === 'own profile', compatibility: null, sharedArtists: null, sharedTags: null })
  if (reason === 'older response') delete data.compatibility
  backend(data)
  await render()
  expect(wrapper.find('.compatibility').exists()).toBe(false)
})

it('shows zero without shared names even if stale names are present', async () => {
  backend(profile({ compatibility: 0, sharedArtists: [{ artistName: 'Stale artist' }], sharedTags: ['chill'] }))
  await render()
  expect(wrapper.get('.compatibility-level').text()).toBe('Low')
  expect(wrapper.find('.compatibility-shared').exists()).toBe(false)
})

it('keeps the profile score until the profile loads again, ignoring live matches', async () => {
  backend(profile({ compatibility: 87 }))
  await render()
  useEventsStore().matches = { matches: [{ user: { username: 'pal' }, compatibility: 20 }] }
  await flushPromises()
  expect(wrapper.get('.compatibility-percent').text()).toBe('87%')
  backend(profile({ compatibility: 20 }))
  await wrapper.vm.loadProfile()
  await flushPromises()
  expect(wrapper.get('.compatibility-percent').text()).toBe('20%')
})

it('offers Listen Along on a profile that is listening, followed or not, and stops it from there', async () => {
  const nowPlaying = { musicPiece: { musicPieceId: 'm1', name: 'Nights', coverUrl: null, artistSummary: { artistId: 'a1', artistName: 'Frank Ocean' } }, at: new Date().toISOString() }
  backend(profile({ nowPlaying, canListenAlong: true }))
  await render()
  expect(wrapper.get('.now').text()).toContain('Listening to Nights · Frank Ocean')
  const along = (await import('@/stores/listenAlong.js')).useListenAlongStore()
  const start = vi.spyOn(along, 'start').mockResolvedValue()
  await wrapper.get('button[aria-label="Listen Along with pal"]').trigger('click')
  expect(start).toHaveBeenCalledWith(expect.objectContaining({ username: 'pal' }))
  along.friend = { username: 'pal' }
  await flushPromises()
  const stop = vi.spyOn(along, 'stop').mockImplementation(() => {})
  await wrapper.get('button[aria-label="Stop Listening Along with pal"]').trigger('click')
  expect(stop).toHaveBeenCalled()
})

it('shows what they are listening to without Listen Along when they do not allow it, and nothing when it is hidden', async () => {
  const nowPlaying = { musicPiece: { musicPieceId: 'm1', name: 'Nights', coverUrl: null, artistSummary: null }, at: new Date().toISOString() }
  backend(profile({ nowPlaying, canListenAlong: false }))
  await render()
  expect(wrapper.get('.now').text()).toContain('Listening to Nights')
  expect(wrapper.find('.listening button').exists()).toBe(false)
  wrapper.unmount()

  backend(profile({ nowPlaying: null }))
  await render()
  expect(wrapper.find('.listening').exists()).toBe(false)
})

it('asks what they are playing every 15 seconds while the page is open', async () => {
  vi.useFakeTimers({ toFake: ['setInterval', 'clearInterval'] })
  try {
    backend(profile({ nowPlaying: null, canListenAlong: false }))
    await render()
    const nowPlaying = { musicPiece: { musicPieceId: 'm2', name: 'Ivy', coverUrl: null, artistSummary: null }, at: new Date().toISOString() }
    fetchAPI.mockResolvedValueOnce({ nowPlaying, canListenAlong: true, serverTime: new Date().toISOString() })
    vi.advanceTimersByTime(15_000)
    await flushPromises()
    expect(fetchAPI.mock.calls.at(-1)[0]).toBe('/api/users/pal/now-playing')
    expect(wrapper.get('.now').text()).toContain('Listening to Ivy')
    expect(wrapper.find('button[aria-label="Listen Along with pal"]').exists()).toBe(true)
  } finally {
    vi.useRealTimers()
  }
})
