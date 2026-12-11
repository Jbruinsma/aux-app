import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { flushPromises, mount } from '@vue/test-utils'
import { useListenAlongStore } from '@/stores/listenAlong.js'
import { useMusicStore } from '@/stores/music.js'
import { useNotificationStore } from '@/stores/notification.js'
import { useUserStore } from '@/stores/user.js'
import BottomPlayer from './BottomPlayer.vue'

vi.mock('vue-router', () => ({ useRoute: () => ({ params: {}, query: {} }), useRouter: () => ({ push: vi.fn(), replace: vi.fn() }) }))
vi.mock('@/router/index.js', () => ({ default: { push: vi.fn(), replace: vi.fn() } }))
vi.mock('@/utils/api.js', () => ({ fetchAPI: vi.fn(), postToAPI: vi.fn(), request: vi.fn(async () => undefined) }))

let wrapper
beforeEach(() => {
  setActivePinia(createPinia())
  useUserStore().login({ userId: 'u1', username: 'me', onboardingStep: 'DONE' }, 'token')
  useMusicStore().currentMusicPiece = { uuid: 'm1', title: 'Song', artist: 'Artist', mp3File: 'https://audio/x.mp3' }
})
afterEach(() => {
  wrapper?.unmount()
  useListenAlongStore().stop({ quiet: true })
  useNotificationStore().hide()
})

async function render() {
  wrapper = mount(BottomPlayer, { global: { stubs: { QueueView: true, MobilePlayer: true, LyricsPanel: true, RouterLink: true } } })
  await flushPromises()
}

it('leaves Listen Along when you move the song yourself, from a lyric line or the slider', async () => {
  await render()
  const along = useListenAlongStore()
  const music = useMusicStore()
  music.isPlaying = true

  along.friend = { userId: 'u2', username: 'getty', nowPlaying: null }
  wrapper.findComponent({ name: 'QueueView' }).vm.$emit('lyrics-seek', 42)
  await flushPromises()
  expect(along.friend).toBeNull()
  expect(music.position).toBe(42)
  expect(useNotificationStore().message ?? '').toContain('Stopped Listening Along with getty')

  along.friend = { userId: 'u2', username: 'getty', nowPlaying: null }
  wrapper.findComponent({ name: 'QueueView' }).vm.$emit('seek', 10)
  await flushPromises()
  expect(along.friend).toBeNull()
  expect(music.position).toBe(10)
})

it('seeks without a notice when nobody is being listened along with', async () => {
  await render()
  wrapper.findComponent({ name: 'QueueView' }).vm.$emit('seek', 7)
  await flushPromises()
  expect(useMusicStore().position).toBe(7)
  expect(useNotificationStore().message ?? '').toBe('')
})

it('stops and empties the audio between songs, and uses the same element for every song', async () => {
  await render()
  const music = useMusicStore()
  const audio = wrapper.find('audio').element
  const pause = vi.spyOn(audio, 'pause').mockImplementation(() => {})
  vi.spyOn(audio, 'load').mockImplementation(() => {})
  expect(audio.getAttribute('src')).toBe('https://audio/x.mp3')

  // Choosing another song clears the address first, while the next one's is fetched
  music.currentMusicPiece = { uuid: 'm2', title: 'Next', artist: 'Artist', mp3File: null }
  await flushPromises()
  expect(pause).toHaveBeenCalled()
  expect(audio.hasAttribute('src')).toBe(false)

  music.currentMusicPiece = { uuid: 'm2', title: 'Next', artist: 'Artist', mp3File: 'https://audio/y.mp3' }
  await flushPromises()
  expect(wrapper.findAll('audio')).toHaveLength(1)
  expect(wrapper.find('audio').element).toBe(audio)
  expect(audio.getAttribute('src')).toBe('https://audio/y.mp3')
})

it('does not start the audio or reload the song for an emptied element between songs', async () => {
  await render()
  const music = useMusicStore()
  const audio = wrapper.find('audio').element
  const play = vi.spyOn(audio, 'play').mockResolvedValue()
  vi.spyOn(audio, 'pause').mockImplementation(() => {})
  vi.spyOn(audio, 'load').mockImplementation(() => {})
  const recover = vi.spyOn(music, 'recoverStream').mockImplementation(() => {})

  music.currentMusicPiece = { uuid: 'm2', title: 'Next', artist: 'Artist', mp3File: null }
  await flushPromises()
  music.isPlaying = true
  await flushPromises()
  audio.dispatchEvent(new Event('error'))
  expect(play).not.toHaveBeenCalled()
  expect(recover).not.toHaveBeenCalled()
})

it('stops the audio when the player goes away', async () => {
  await render()
  const audio = wrapper.find('audio').element
  const pause = vi.spyOn(audio, 'pause').mockImplementation(() => {})
  vi.spyOn(audio, 'load').mockImplementation(() => {})
  wrapper.unmount()
  wrapper = null
  expect(pause).toHaveBeenCalled()
})
