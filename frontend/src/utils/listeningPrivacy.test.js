import { beforeEach, expect, it, vi } from 'vitest'
import { request } from '@/utils/api.js'
import { DEFAULT_LISTENING_PRIVACY, readListeningPrivacy, saveListeningPrivacy } from './listeningPrivacy.js'

vi.mock('@/utils/api.js', () => ({ request: vi.fn() }))

beforeEach(() => request.mockReset())

it('starts with friends only, for both choices', () => {
  expect(readListeningPrivacy(null)).toEqual(DEFAULT_LISTENING_PRIVACY)
  expect(DEFAULT_LISTENING_PRIVACY).toEqual({ listeningVisibility: 'FRIENDS', listenAlongAudience: 'FRIENDS' })
})

it('reads both from the settings, ignoring a value it does not know', () => {
  expect(readListeningPrivacy({ listeningVisibility: 'EVERYONE', listenAlongAudience: 'NO_ONE' })).toEqual({ listeningVisibility: 'EVERYONE', listenAlongAudience: 'NO_ONE' })
  expect(readListeningPrivacy({ listeningVisibility: 'SOMEONE' }).listeningVisibility).toBe('FRIENDS')
})

it('saves one choice and returns both as the server has them', async () => {
  request.mockResolvedValue({ listeningVisibility: 'EVERYONE', listenAlongAudience: 'FRIENDS' })
  expect(await saveListeningPrivacy({ listeningVisibility: 'EVERYONE' })).toEqual({ listeningVisibility: 'EVERYONE', listenAlongAudience: 'FRIENDS' })
  expect(request).toHaveBeenCalledWith('PUT', '/api/users/me/listening-privacy', { listeningVisibility: 'EVERYONE' }, { notifyOnError: false })
})
