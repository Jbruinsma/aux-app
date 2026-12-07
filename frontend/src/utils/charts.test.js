import { beforeEach, expect, it, vi } from 'vitest'
import { fetchAPI } from '@/utils/api.js'
import { artistChart, fetchTopAlbums, playsLabel } from './charts.js'

vi.mock('@/utils/api.js', () => ({ fetchAPI: vi.fn() }))

const piece = (id, artistId, playCount) => ({
  musicPieceId: id,
  name: id,
  playCount,
  artistSummary: artistId ? { artistId, artistName: `Artist ${artistId}`, artistPfpUrl: null } : null,
})

beforeEach(() => fetchAPI.mockReset())

it('adds up an artist\'s songs and ranks artists by plays', () => {
  const chart = artistChart([piece('m1', 'a', 40), piece('m2', 'b', 30), piece('m3', 'b', 20), piece('m4', 'c', 5)])
  expect(chart.map((a) => [a.artistId, a.playCount, a.songCount])).toEqual([['b', 50, 2], ['a', 40, 1], ['c', 5, 1]])
})

it('keeps the order songs came in when plays tie, and skips songs with no artist', () => {
  const chart = artistChart([piece('m1', 'a', 10), piece('m2', null, 99), piece('m3', 'b', 10)])
  expect(chart.map((a) => a.artistId)).toEqual(['a', 'b'])
})

it('is empty when nothing was played', () => {
  expect(artistChart([])).toEqual([])
})

it('says plays in the singular for one', () => {
  expect(playsLabel(1)).toBe('1 play')
  expect(playsLabel(0)).toBe('0 plays')
  expect(playsLabel(12)).toBe('12 plays')
})

it('fetches a user\'s top albums quietly and returns the list', async () => {
  fetchAPI.mockResolvedValue({ albums: [{ albumId: 'l1' }] })
  expect(await fetchTopAlbums('mo kay')).toEqual([{ albumId: 'l1' }])
  expect(fetchAPI).toHaveBeenCalledWith('/api/albums/top/mo%20kay', { notifyOnError: false })
})

it('treats an empty response as no albums', async () => {
  fetchAPI.mockResolvedValue(undefined)
  expect(await fetchTopAlbums('mo')).toEqual([])
})
