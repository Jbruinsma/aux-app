import { beforeEach, expect, it } from 'vitest'
import { DEFAULT_LISTENING_PRIVACY, readListeningPrivacy, saveListeningPrivacy } from './listeningPrivacy.js'

beforeEach(() => localStorage.clear())

it('starts with friends only, for both choices', () => {
  expect(readListeningPrivacy('u1')).toEqual(DEFAULT_LISTENING_PRIVACY)
  expect(DEFAULT_LISTENING_PRIVACY).toEqual({ listeningVisibility: 'FRIENDS', listenAlongAudience: 'FRIENDS' })
})

it('keeps each choice separately, per account', () => {
  expect(saveListeningPrivacy('u1', { listeningVisibility: 'EVERYONE' })).toEqual({ listeningVisibility: 'EVERYONE', listenAlongAudience: 'FRIENDS' })
  saveListeningPrivacy('u1', { listenAlongAudience: 'NO_ONE' })
  expect(readListeningPrivacy('u1')).toEqual({ listeningVisibility: 'EVERYONE', listenAlongAudience: 'NO_ONE' })
  expect(readListeningPrivacy('u2')).toEqual(DEFAULT_LISTENING_PRIVACY)
})

it('ignores a saved value it does not know', () => {
  localStorage.setItem('listeningPrivacy:u1', JSON.stringify({ listeningVisibility: 'SOMEONE' }))
  expect(readListeningPrivacy('u1').listeningVisibility).toBe('FRIENDS')
  localStorage.setItem('listeningPrivacy:u1', '{not json')
  expect(readListeningPrivacy('u1')).toEqual(DEFAULT_LISTENING_PRIVACY)
})
