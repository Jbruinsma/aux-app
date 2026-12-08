import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { flushPromises, mount } from '@vue/test-utils'
import { useUserStore } from '@/stores/user.js'
import { useNotificationStore } from '@/stores/notification.js'
import { deleteAccount, fetchSettings } from '@/utils/account.js'
import { request } from '@/utils/api.js'
import Settings from './Settings.vue'

const replace = vi.fn()
const { route } = vi.hoisted(() => ({ route: { params: {} } }))
vi.mock('vue-router', () => ({ useRoute: () => route, useRouter: () => ({ push: vi.fn(), replace }) }))
vi.mock('@/router/index.js', () => ({ default: { push: vi.fn(), replace: vi.fn() } }))
vi.mock('@/utils/api.js', () => ({ fetchAPI: vi.fn(), postToAPI: vi.fn(), request: vi.fn() }))
vi.mock('@/utils/account.js', async (original) => ({
  ...(await original()),
  fetchSettings: vi.fn().mockResolvedValue({ email: 'me@example.com', username: 'me', profileDetails: {} }),
  deleteAccount: vi.fn(),
}))

let wrapper
beforeEach(() => {
  vi.useFakeTimers()
  setActivePinia(createPinia())
  useUserStore().login({ userId: 'u1', username: 'me', onboardingStep: 'DONE' }, 'token')
  replace.mockClear()
  route.params = { tab: 'account' }
  request.mockReset()
  deleteAccount.mockReset()
})
afterEach(() => {
  wrapper?.unmount()
  wrapper = null
  vi.useRealTimers()
})

// Opens the delete dialog and waits out the countdown
async function openDelete() {
  wrapper = mount(Settings, { global: { stubs: { AppHeader: true, AppFooter: true, RouterLink: { template: '<a><slot /></a>' } } } })
  await flushPromises()
  const dialog = wrapper.get('dialog.confirm').element
  dialog.showModal = vi.fn()
  dialog.close = vi.fn()
  await wrapper.get('.delete-field button').trigger('click')
  await vi.advanceTimersByTimeAsync(6000)
  return dialog
}

const submit = () => wrapper.get('dialog.confirm .confirm-actions .btn.primary')

it('needs the countdown and the current password before deleting', async () => {
  wrapper = mount(Settings, { global: { stubs: { AppHeader: true, AppFooter: true, RouterLink: { template: '<a><slot /></a>' } } } })
  await flushPromises()
  const dialog = wrapper.get('dialog.confirm').element
  dialog.showModal = vi.fn()
  await wrapper.get('.delete-field button').trigger('click')
  await wrapper.get('#delete-password').setValue('hunter22!')
  expect(submit().attributes('disabled')).toBeDefined()
  await vi.advanceTimersByTimeAsync(6000)
  expect(submit().attributes('disabled')).toBeUndefined()
  await wrapper.get('#delete-password').setValue('')
  expect(submit().attributes('disabled')).toBeDefined()
})

it('deletes with the current password, then logs out and goes to the landing page', async () => {
  deleteAccount.mockResolvedValue(null)
  const dialog = await openDelete()
  await wrapper.get('#delete-password').setValue('hunter22!')
  await wrapper.get('dialog.confirm form').trigger('submit')
  await flushPromises()
  expect(deleteAccount).toHaveBeenCalledWith('hunter22!')
  expect(dialog.close).toHaveBeenCalled()
  expect(useUserStore().loggedIn).toBe(false)
  expect(replace).toHaveBeenCalledWith({ name: 'Home' })
})

it('shows a wrong password on the field and stays logged in', async () => {
  deleteAccount.mockRejectedValue(Object.assign(new Error('Wrong password'), { status: 403, code: 'WRONG_PASSWORD' }))
  const dialog = await openDelete()
  const notify = vi.spyOn(useNotificationStore(), 'success')
  await wrapper.get('#delete-password').setValue('not-it-123')
  await wrapper.get('dialog.confirm form').trigger('submit')
  await flushPromises()
  expect(wrapper.get('#delete-password-error').text()).toBe("That isn't your current password. Try again.")
  expect(wrapper.get('#delete-password').attributes('aria-invalid')).toBe('true')
  expect(dialog.close).not.toHaveBeenCalled()
  expect(useUserStore().loggedIn).toBe(true)
  expect(notify).not.toHaveBeenCalled()
  await wrapper.get('#delete-password').setValue('another-try')
  expect(wrapper.find('#delete-password-error').exists()).toBe(false)
})

it('asks the user to wait when rate limited', async () => {
  deleteAccount.mockRejectedValue(Object.assign(new Error('Too many'), { status: 429, code: 'RATE_LIMITED' }))
  await openDelete()
  await wrapper.get('#delete-password').setValue('hunter22!')
  await wrapper.get('dialog.confirm form').trigger('submit')
  await flushPromises()
  expect(wrapper.get('dialog.confirm [role="alert"]').text()).toBe("You've tried too many times. Wait a minute, then try again.")
  expect(useUserStore().loggedIn).toBe(true)
})

it('loads who can see your followers from settings and saves a new choice', async () => {
  route.params = { tab: 'profile' }
  fetchSettings.mockResolvedValueOnce({ email: 'me@example.com', username: 'me', profileDetails: {}, followsVisibility: 'FRIENDS' })
  request.mockResolvedValue({ followsVisibility: 'NO_ONE' })
  wrapper = mount(Settings, { global: { stubs: { AppHeader: true, AppFooter: true, RouterLink: { template: '<a><slot /></a>' } } } })
  await flushPromises()
  const choice = (id) => wrapper.get(`input[name="follows-visibility"][value="${id}"]`)
  expect(choice('FRIENDS').element.checked).toBe(true)
  await choice('NO_ONE').trigger('change')
  await flushPromises()
  expect(request).toHaveBeenCalledWith('PUT', expect.stringMatching(/\/api\/users\/me\/follows-visibility$/), { followsVisibility: 'NO_ONE' }, { notifyOnError: false })
  expect(choice('NO_ONE').element.checked).toBe(true)
  expect(wrapper.get('#follows-hint').text()).not.toContain('this browser')
})

it('puts the old choice back when saving fails', async () => {
  route.params = { tab: 'profile' }
  request.mockRejectedValue(new Error('down'))
  wrapper = mount(Settings, { global: { stubs: { AppHeader: true, AppFooter: true, RouterLink: { template: '<a><slot /></a>' } } } })
  await flushPromises()
  await wrapper.get('input[name="follows-visibility"][value="NO_ONE"]').trigger('change')
  await flushPromises()
  expect(wrapper.get('input[name="follows-visibility"][value="EVERYONE"]').element.checked).toBe(true)
  expect(wrapper.get('[role="alert"]').text()).toContain("We couldn't save who can see your followers")
})

it('lets you choose who sees what you listen to and who can Listen Along, saved on the server', async () => {
  fetchSettings.mockResolvedValueOnce({ email: 'me@example.com', username: 'me', profileDetails: {}, listeningVisibility: 'FOLLOWERS', listenAlongAudience: 'FRIENDS' })
  route.params = { tab: 'profile' }
  wrapper = mount(Settings, { global: { stubs: { AppHeader: true, AppFooter: true, RouterLink: { template: '<a><slot /></a>' } } } })
  await flushPromises()
  const see = (id) => wrapper.get(`input[name="listening-visibility"][value="${id}"]`)
  const along = (id) => wrapper.get(`input[name="listen-along-audience"][value="${id}"]`)
  expect(wrapper.findAll('input[name="listening-visibility"]').map((input) => input.element.value)).toEqual(['EVERYONE', 'FOLLOWERS', 'FOLLOWING', 'FRIENDS', 'NO_ONE'])
  expect(see('FOLLOWERS').element.checked).toBe(true)
  expect(along('FRIENDS').element.checked).toBe(true)

  request.mockResolvedValueOnce({ listeningVisibility: 'EVERYONE', listenAlongAudience: 'FRIENDS' })
  await see('EVERYONE').trigger('change')
  await flushPromises()
  expect(request).toHaveBeenLastCalledWith('PUT', '/api/users/me/listening-privacy', { listeningVisibility: 'EVERYONE' }, { notifyOnError: false })
  expect(see('EVERYONE').element.checked).toBe(true)

  // A failed save goes back to what was saved
  request.mockRejectedValueOnce(new Error('down'))
  await along('NO_ONE').trigger('change')
  await flushPromises()
  expect(along('FRIENDS').element.checked).toBe(true)
  expect(wrapper.get('#along-heading').element.parentElement.querySelector('[role="alert"]').textContent).toContain("We couldn't save that")
})
