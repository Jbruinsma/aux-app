import { fetchAPI } from '@/utils/api.js'
import { API_BASE_URL } from '@/utils/variables.js'

// The charts' time frames, up to a year: the `period` values of GET /api/core/top and /api/core/top-artists
export const CHART_PERIODS = [
  { id: '7d', label: 'Last 7 Days' },
  { id: '30d', label: 'Last 30 Days' },
  { id: '90d', label: 'Last 3 Months' },
  { id: '180d', label: 'Last 6 Months' },
  { id: '365d', label: 'Last Year' },
]
export const DEFAULT_PERIOD = CHART_PERIODS[0].id

// [TopMusicPiece]: the most played public songs of a time frame, most played first, each with its `playCount`
export function fetchChartSongs(period = DEFAULT_PERIOD) {
  return fetchAPI(`${API_BASE_URL}/api/core/top?${new URLSearchParams({ period })}`, { notifyOnError: false })
}

// [{ artistId, artistName, artistPfpUrl, playCount }]: the artists most played in a time frame, most played first (up
// to 10), flattened from the backend's { artistSummary, playCount } so ArtistRank can show them
export async function fetchChartArtists(period = DEFAULT_PERIOD) {
  const result = await fetchAPI(`${API_BASE_URL}/api/core/top-artists?${new URLSearchParams({ period })}`, { notifyOnError: false })
  return (result ?? []).map(({ artistSummary, playCount }) => ({ ...artistSummary, playCount }))
}

// [AlbumOverview]: the user's most played albums, all time, most played first (up to 10). Empty when none are played
export async function fetchTopAlbums(username) {
  const result = await fetchAPI(`${API_BASE_URL}/api/albums/top/${encodeURIComponent(username)}`, { notifyOnError: false })
  return result?.albums ?? []
}

// "1 play" / "42 plays"
export function playsLabel(count) {
  return count === 1 ? '1 play' : `${count} plays`
}
