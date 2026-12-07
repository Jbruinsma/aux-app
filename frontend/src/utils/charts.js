import { fetchAPI } from '@/utils/api.js'
import { API_BASE_URL } from '@/utils/variables.js'

// The time frames of the weekly charts, up to a year. Only the first is something the backend can work out today
// (GET /api/core/top is always the last 7 days). The rest stay greyed out in the dropdown until the backend takes a
// `period`: set this to true then ("Chart time frames" in ../backend/BACKEND_REQUESTS.md)
export const CHART_PERIODS_LIVE = false
export const CHART_PERIODS = [
  { id: '7d', label: 'Last 7 Days' },
  { id: '30d', label: 'Last 30 Days' },
  { id: '90d', label: 'Last 3 Months' },
  { id: '180d', label: 'Last 6 Months' },
  { id: '365d', label: 'Last Year' },
]
export const DEFAULT_PERIOD = CHART_PERIODS[0].id

export const periodAvailable = (id) => id === DEFAULT_PERIOD || CHART_PERIODS_LIVE

// [TopMusicPiece]: the most played public songs of a time frame, most played first, each with its `playCount`
export function fetchChartSongs(period = DEFAULT_PERIOD) {
  const query = CHART_PERIODS_LIVE && period !== DEFAULT_PERIOD ? `?${new URLSearchParams({ period })}` : ''
  return fetchAPI(`${API_BASE_URL}/api/core/top${query}`, { notifyOnError: false })
}

// [AlbumOverview]: the user's most played albums, all time, most played first (up to 10). Empty when none are played
export async function fetchTopAlbums(username) {
  const result = await fetchAPI(`${API_BASE_URL}/api/albums/top/${encodeURIComponent(username)}`, { notifyOnError: false })
  return result?.albums ?? []
}

// This week's top artists, added up from the top songs (GET /api/core/top has no artist list of its own): one entry per
// artist with its songs' plays added together, most played first. Ties keep the order the songs came in.
// [{ artistId, artistName, artistPfpUrl, playCount, songCount }]
export function artistChart(pieces) {
  const byArtist = new Map()
  for (const piece of pieces) {
    const artist = piece.artistSummary
    if (!artist?.artistId) continue
    const entry = byArtist.get(artist.artistId) ?? { ...artist, playCount: 0, songCount: 0 }
    entry.playCount += piece.playCount ?? 0
    entry.songCount += 1
    byArtist.set(artist.artistId, entry)
  }
  return [...byArtist.values()].sort((a, b) => b.playCount - a.playCount)
}

// "1 play" / "42 plays"
export function playsLabel(count) {
  return count === 1 ? '1 play' : `${count} plays`
}
