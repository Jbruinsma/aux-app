import { expect, it } from 'vitest'
import { durationWords, elapsedSince } from './time.js'

const NOW = Date.parse('2026-12-07T18:00:00Z')
const MIN = 60_000
const DAY = 24 * 60 * MIN

it('writes every unit out in full, singular for one', () => {
  expect([30_000, MIN, 18 * MIN, 61 * MIN, 190 * MIN, 25 * 60 * MIN, 4 * DAY, 8 * DAY, 15 * DAY, 45 * DAY, 400 * DAY, 800 * DAY].map(durationWords))
    .toEqual([null, '1 minute', '18 minutes', '1 hour', '3 hours', '1 day', '4 days', '1 week', '2 weeks', '1 month', '1 year', '2 years'])
})

it('measures from a real time, and treats missing or impossible ones as unknown', () => {
  expect(elapsedSince('2026-12-07T17:00:00Z', NOW)).toBe(60 * MIN)
  expect(elapsedSince(undefined, NOW)).toBeNull()
  expect(elapsedSince(null, NOW)).toBeNull()
  expect(elapsedSince('nonsense', NOW)).toBeNull()
  // Epoch zero would otherwise read as 56 years
  expect(elapsedSince('1970-01-01T00:00:00Z', NOW)).toBeNull()
  expect(elapsedSince(0, NOW)).toBeNull()
})

it('forgives a device clock that is a little behind, but not a time far in the future', () => {
  expect(elapsedSince('2026-12-07T18:02:00Z', NOW)).toBe(0)
  expect(elapsedSince('2026-12-08T18:00:00Z', NOW)).toBeNull()
})
