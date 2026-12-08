import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { flushPromises, mount } from '@vue/test-utils'
import { useUserStore } from '@/stores/user.js'
import { fetchAPI, request } from '@/utils/api.js'
import FindPeople from './FindPeople.vue'

vi.mock('vue-router', () => ({ useRoute: () => ({ params: {} }), useRouter: () => ({ push: vi.fn() }) }))
vi.mock('@/router/index.js', () => ({ default: { push: vi.fn() } }))
vi.mock('@/utils/api.js', () => ({ fetchAPI: vi.fn(), postToAPI: vi.fn(), request: vi.fn() }))

const person = (name, extra = {}) => ({ userId: `u_${name}`, username: name, profilePictureUrl: null, ...extra })
let wrapper
beforeEach(() => {
  vi.useFakeTimers()
  setActivePinia(createPinia())
  useUserStore().login({ userId: 'u_me', username: 'me', onboardingStep: 'DONE' }, 'token')
  fetchAPI.mockReset()
  request.mockReset().mockResolvedValue(undefined)
})
afterEach(() => {
  wrapper?.unmount()
  vi.useRealTimers()
})

async function search(text, results, props = {}) {
  fetchAPI.mockResolvedValue({ results, totalResults: results.length })
  wrapper = mount(FindPeople, { props, global: { stubs: { RouterLink: { props: ['to'], template: '<a><slot /></a>' } } } })
  await wrapper.get('input').setValue(text)
  await vi.advanceTimersByTimeAsync(350)
  await flushPromises()
}

it('searches users by name, waits for typing to pause, and leaves yourself out', async () => {
  await search('ka', [person('kai'), person('me'), person('kat')])
  expect(fetchAPI).toHaveBeenCalledTimes(1)
  expect(fetchAPI.mock.calls[0][0]).toMatch(/\/api\/core\/search\?category=USERS&query=ka&limit=8&offset=0$/)
  expect(wrapper.findAll('.result .name').map((name) => name.text())).toEqual(['kai', 'kat'])
  expect(wrapper.get('.hint').text()).toBe('2 people found.')
})

it('follows and unfollows from the result, and tells the page', async () => {
  await search('kai', [person('kai')])
  const button = () => wrapper.get('.result button')
  expect(button().text()).toBe('Follow')
  await button().trigger('click')
  await flushPromises()
  expect(request).toHaveBeenLastCalledWith('PUT', expect.stringMatching(/\/api\/users\/kai\/follow$/), undefined, { notifyOnError: false })
  expect(button().text()).toBe('Following')
  expect(button().attributes('aria-pressed')).toBe('true')
  expect(wrapper.emitted('followed')).toHaveLength(1)
  await button().trigger('click')
  await flushPromises()
  expect(request).toHaveBeenLastCalledWith('DELETE', expect.stringMatching(/\/api\/users\/kai\/follow$/), undefined, { notifyOnError: false })
  expect(button().text()).toBe('Follow')
})

it('starts from what the search says about following, and shows friends as friends', async () => {
  await search('k', [person('kai', { isFollowing: true }), person('kat')], { friendIds: ['u_kat'] })
  const rows = wrapper.findAll('.result')
  expect(rows[0].get('button').text()).toBe('Following')
  expect(rows[1].find('button').exists()).toBe(false)
  expect(rows[1].get('.state').text()).toBe('Friends')
})

it('offers Follow back to someone who follows you, and shows both-ways follows as friends', async () => {
  await search('k', [person('kai', { followsMe: true }), person('kat', { isFollowing: true, followsMe: true })])
  const rows = wrapper.findAll('.result')
  expect(rows[0].get('button').text()).toBe('Follow back')
  expect(rows[1].get('.state').text()).toBe('Friends')
})

it('says so when nobody matches, when the search fails and when a follow fails', async () => {
  await search('zzz', [])
  expect(wrapper.get('.hint').text()).toBe('No one matches “zzz”.')
  fetchAPI.mockRejectedValue(new Error('down'))
  await wrapper.get('input').setValue('zz')
  await vi.advanceTimersByTimeAsync(350)
  await flushPromises()
  expect(wrapper.get('.hint').text()).toContain("Search isn't working right now")

  fetchAPI.mockResolvedValue({ results: [person('kai')], totalResults: 1 })
  await wrapper.get('input').setValue('kai')
  await vi.advanceTimersByTimeAsync(350)
  await flushPromises()
  request.mockRejectedValue(new Error('down'))
  await wrapper.get('.result button').trigger('click')
  await flushPromises()
  expect(wrapper.get('[role="alert"]').text()).toContain("We couldn't follow kai")
  expect(wrapper.get('.result button').text()).toBe('Follow')
})
