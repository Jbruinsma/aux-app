import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { mount } from '@vue/test-utils'
import SongCards from './SongCards.vue'

vi.mock('@/utils/api.js', () => ({ fetchAPI: vi.fn(), postToAPI: vi.fn(), request: vi.fn() }))
vi.mock('@/router/index.js', () => ({ default: { push: vi.fn(), replace: vi.fn() } }))

const pieces = [
  { musicPieceId: 'm1', name: 'Nights', coverUrl: null, artistSummary: { artistId: 'a1', artistName: 'Frank Ocean' } },
  { musicPieceId: 'm2', name: 'Old Song', coverUrl: null, artistSummary: { artistName: 'No Page' } },
]

let wrapper
beforeEach(() => setActivePinia(createPinia()))
afterEach(() => wrapper?.unmount())

it("opens the artist's page from their name, and plays the song from the card, not both", async () => {
  wrapper = mount(SongCards, {
    props: { pieces, label: 'Songs like Nights' },
    global: { stubs: { RouterLink: { props: ['to'], template: '<a :data-to="JSON.stringify(to)"><slot /></a>' } } },
  })
  const link = wrapper.get('a.card-artist')
  expect(link.text()).toBe('Frank Ocean')
  expect(JSON.parse(link.attributes('data-to'))).toEqual({ name: 'Artist', params: { artistId: 'a1' } })
  // The artist link sits outside the play button
  expect(wrapper.get('button.card-main').find('a').exists()).toBe(false)
  await link.trigger('click')
  expect(wrapper.emitted('play')).toBeUndefined()
  await wrapper.get('button.card-main').trigger('click')
  expect(wrapper.emitted('play')).toEqual([[0]])
  // An artist without an id shows as plain text
  expect(wrapper.findAll('.card-artist')[1].element.tagName).toBe('SPAN')
})
