import { beforeEach, expect, it, vi } from 'vitest'
import { fetchAPI } from '@/utils/api.js'
import { fetchChartArtists, fetchChartSongs, fetchTopAlbums, playsLabel } from './charts.js'

vi.mock('@/utils/api.js', () => ({ fetchAPI: vi.fn() }))

beforeEach(() => fetchAPI.mockReset())

it('asks for the picked time frame', async () => {
  fetchAPI.mockResolvedValue([])
  await fetchChartSongs('90d')
  expect(fetchAPI).toHaveBeenCalledWith('/api/core/top?period=90d', { notifyOnError: false })
})

it('flattens the top artists for ArtistRank', async () => {
  fetchAPI.mockResolvedValue([{ artistSummary: { artistId: 'a1', artistName: 'A', artistPfpUrl: null }, playCount: 12 }])
  expect(await fetchChartArtists('30d')).toEqual([{ artistId: 'a1', artistName: 'A', artistPfpUrl: null, playCount: 12 }])
  expect(fetchAPI).toHaveBeenCalledWith('/api/core/top-artists?period=30d', { notifyOnError: false })
})

it('treats an empty top artists response as none', async () => {
  fetchAPI.mockResolvedValue(undefined)
  expect(await fetchChartArtists()).toEqual([])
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
