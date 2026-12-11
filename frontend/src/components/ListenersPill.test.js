import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { flushPromises, mount, RouterLinkStub } from '@vue/test-utils'
import { useEventsStore } from '@/stores/events.js'
import { useListenAlongStore } from '@/stores/listenAlong.js'
import ListenersPill from './ListenersPill.vue'

vi.mock('@/utils/api.js', () => ({ fetchAPI: vi.fn(), request: vi.fn().mockResolvedValue(undefined) }))

const person = (username) => ({ userId: `u_${username}`, username, pfpUrl: null })
let wrapper
beforeEach(() => setActivePinia(createPinia()))
afterEach(() => wrapper?.unmount())

const render = (variant) => (wrapper = mount(ListenersPill, { props: { variant }, global: { stubs: { RouterLink: RouterLinkStub } } }))

it('shows nothing while nobody is listening along', () => {
  render('bar')
  expect(wrapper.find('.listeners').exists()).toBe(false)
})

it('names one listener, then counts the rest and lists everyone with a link', async () => {
  render('bar')
  useEventsStore().listeners = { listeners: [person('maya')] }
  await flushPromises()
  expect(wrapper.get('.trigger').attributes('aria-label')).toBe('maya is listening along')

  useEventsStore().listeners = { listeners: ['maya', 'jordan', 'theo', 'sam', 'lee'].map(person) }
  await flushPromises()
  expect(wrapper.get('.trigger').attributes('aria-label')).toBe('maya and 4 others are listening along')
  expect(wrapper.get('.faces').text()).toBe('MJT+2')
  expect(wrapper.findAll('.row-name').map((n) => n.text())).toEqual(['maya', 'jordan', 'theo', 'sam', 'lee'])
  expect(wrapper.findAllComponents(RouterLinkStub)[1].props('to')).toEqual({ name: 'Profile', params: { username: 'jordan' } })
})

it("says who you're listening along with, and lets you stop", async () => {
  render('bar')
  const along = useListenAlongStore()
  along.friend = { ...person('getty'), nowPlaying: null }
  useEventsStore().listeners = { listeners: [person('maya')] }
  await flushPromises()
  expect(wrapper.get('.trigger').attributes('aria-label')).toBe('Listening along with getty')
  expect(wrapper.findAll('.row-name').map((n) => n.text())).toEqual(['getty', 'maya'])
  await wrapper.get('.stop').trigger('click')
  expect(along.friend).toBe(null)
  expect(wrapper.get('.trigger').attributes('aria-label')).toBe('maya is listening along')
})
