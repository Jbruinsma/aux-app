import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { flushPromises, mount } from '@vue/test-utils'
import { useNotificationStore } from '@/stores/notification.js'
import { fetchAPI, request } from '@/utils/api.js'
import EditPieceDialog from './EditPieceDialog.vue'
import TagPicker from './TagPicker.vue'

vi.mock('@/utils/api.js', () => ({ fetchAPI: vi.fn(), postToAPI: vi.fn(), request: vi.fn() }))

const piece = (overrides) => ({
  tags: [],
  musicPieceId: 'm1', name: 'Song', coverUrl: null, artistSummary: { artistId: 'a1', artistName: 'Artist', artistPfpUrl: null },
  uploader: { userId: 'u1', pfpUrl: null, username: 'me' }, isAvailable: true, ...overrides,
})

let wrapper
beforeEach(() => {
  setActivePinia(createPinia())
  request.mockReset()
  fetchAPI.mockReset()
  HTMLDialogElement.prototype.showModal = vi.fn()
  HTMLDialogElement.prototype.close = vi.fn()
})
afterEach(() => {
  wrapper?.unmount()
  useNotificationStore().hide()
})

async function open(target) {
  wrapper = mount(EditPieceDialog)
  wrapper.vm.open(target)
  await flushPromises()
}

const sent = () => Object.fromEntries(request.mock.calls[0][2].entries())

it('sends repeated tags, supports clearing, and surfaces server tag errors inline', async () => {
  await open(piece({ tags: ['chill'] }))
  const picker = wrapper.getComponent(TagPicker)
  picker.vm.$emit('update:modelValue', ['r&b', 'late night'])
  await flushPromises()
  request.mockRejectedValueOnce({ status: 400, code: 'INVALID_FIELD', parameter: 'tags', message: 'Choose another tag' })
  await wrapper.get('form').trigger('submit')
  await flushPromises()
  expect(request.mock.calls[0][2].getAll('tags')).toEqual(['r&b', 'late night'])
  expect(picker.props('error')).toBe('Choose another tag')
  picker.vm.$emit('update:modelValue', [])
  await flushPromises()
  request.mockResolvedValueOnce(piece({ tags: [] }))
  await wrapper.get('form').trigger('submit')
  await flushPromises()
  expect(request.mock.calls[1][2].getAll('tags')).toEqual([''])
})

it('sends only the fields that changed', async () => {
  request.mockResolvedValue(piece({ name: 'New name' }))
  await open(piece())
  const save = wrapper.get('button[type="submit"]')
  expect(save.attributes('disabled')).toBeDefined()
  await wrapper.get('#edit-title').setValue('New name')
  await wrapper.get('form').trigger('submit')
  await flushPromises()
  expect(request.mock.calls[0][0]).toBe('PUT')
  expect(request.mock.calls[0][1]).toContain('/api/music-pieces/m1')
  expect(sent()).toEqual({ name: 'New name' })
  expect(useNotificationStore().message).toBe('Saved changes to “New name”.')
  expect(HTMLDialogElement.prototype.close).toHaveBeenCalled()
  expect(wrapper.emitted('saved')[0][0].name).toBe('New name')
})

it("keeps the visibility unless it's picked, and warns before making a piece private", async () => {
  request.mockResolvedValue(piece())
  await open(piece())
  expect(wrapper.text()).toContain('Keep as it is')
  expect(wrapper.find('.warning').exists()).toBe(false)
  await wrapper.findAll('input[type="radio"]')[2].setValue(true)
  expect(wrapper.get('.warning').text()).toContain('unavailable on public playlists')
  await wrapper.get('form').trigger('submit')
  await flushPromises()
  expect(sent()).toEqual({ isPublic: 'false' })
})

it('starts on the current visibility when the piece has one', async () => {
  await open(piece({ isPublic: false }))
  expect(wrapper.text()).not.toContain('Keep as it is')
  expect(wrapper.findAll('input[type="radio"]')[1].element.checked).toBe(true)
  expect(wrapper.find('.warning').exists()).toBe(false)
})

it('stays open and explains a server rejection', async () => {
  request.mockRejectedValue({ status: 400, code: 'INVALID_FIELD' })
  await open(piece())
  await wrapper.get('#edit-title').setValue('x')
  await wrapper.get('form').trigger('submit')
  await flushPromises()
  expect(wrapper.get('[role="alert"]').text()).toContain('Give the song a title')
  expect(HTMLDialogElement.prototype.close).not.toHaveBeenCalled()
})

const ALBUMS = [
  { albumId: 'l1', albumName: 'Blonde', coverUrl: '/blonde.webp', artistSummary: { artistId: 'a1' }, pieceCount: 3, canEdit: false },
  { albumId: 'l2', albumName: 'Endless', coverUrl: '/endless.webp', artistSummary: { artistId: 'a1' }, pieceCount: 2, canEdit: false },
]

it('offers the artist\'s albums and puts a single on one, using its cover', async () => {
  fetchAPI.mockResolvedValue(ALBUMS)
  await open(piece())
  expect(fetchAPI.mock.calls[0][0]).toContain('/api/artists/a1/albums')
  const select = wrapper.get('#edit-album')
  expect(select.findAll('option').map((o) => o.text())).toEqual(["None, it's a single", 'Blonde', 'Endless'])
  expect(wrapper.find('input[type="checkbox"]').exists()).toBe(false)
  await select.setValue('l2')
  expect(wrapper.get('.check input[type="checkbox"]').element.checked).toBe(true)
  request.mockResolvedValueOnce(piece())
  await wrapper.get('form').trigger('submit')
  await flushPromises()
  expect(sent()).toEqual({ albumId: 'l2', useAlbumCover: 'true' })
})

it('takes a song off its album, or keeps its own cover on the album', async () => {
  fetchAPI.mockResolvedValue(ALBUMS)
  const onAlbum = piece({ album: { albumId: 'l1', albumName: 'Blonde', coverUrl: '/blonde.webp' }, usesAlbumCover: true })
  await open(onAlbum)
  expect(wrapper.get('#edit-album').element.value).toBe('l1')
  expect(wrapper.get('.check input[type="checkbox"]').element.checked).toBe(true)
  // Nothing changed, nothing to save
  expect(wrapper.get('button[type="submit"]').element.disabled).toBe(true)

  await wrapper.get('.check input[type="checkbox"]').setValue(false)
  request.mockResolvedValueOnce(onAlbum)
  await wrapper.get('form').trigger('submit')
  await flushPromises()
  expect(sent()).toEqual({ useAlbumCover: 'false' })

  request.mockReset()
  wrapper.unmount()
  await open(onAlbum)
  await wrapper.get('#edit-album').setValue('')
  request.mockResolvedValueOnce(piece())
  await wrapper.get('form').trigger('submit')
  await flushPromises()
  expect(sent()).toEqual({ removeFromAlbum: 'true' })
})

it('keeps the current album listed even when the albums fail to load, and leaves it when the artist changes', async () => {
  fetchAPI.mockRejectedValue(new Error('down'))
  await open(piece({ album: { albumId: 'l1', albumName: 'Blonde', coverUrl: null }, usesAlbumCover: false }))
  expect(wrapper.get('#edit-album').findAll('option').map((o) => o.text())).toEqual(["None, it's a single", 'Blonde'])
  expect(wrapper.get('#edit-album').element.value).toBe('l1')
  wrapper.getComponent({ name: 'ArtistPicker' }).vm.$emit('update:modelValue', { artistId: 'a2', artistName: 'Other', artistPfpUrl: null })
  await flushPromises()
  expect(wrapper.get('#edit-album').element.value).toBe('')
  request.mockResolvedValueOnce(piece())
  await wrapper.get('form').trigger('submit')
  await flushPromises()
  expect(sent()).toEqual({ artistId: 'a2', removeFromAlbum: 'true' })
})
