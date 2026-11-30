import { expect, it } from 'vitest'
import { pickTileArtists } from './explore.js'

const artist = (id, photo = true) => ({ artistId: id, artistName: id, artistPfpUrl: photo ? `/${id}.webp` : null })

it('gives each tile its own artist, preferring ones with a photo', () => {
  const overview = [
    { tag: 'rap', topArtists: [artist('kendrick'), artist('kanye')] },
    { tag: 'hip-hop', topArtists: [artist('kendrick'), artist('ta2cute', false), artist('kanye')] },
    { tag: 'mellow', topArtists: [artist('kendrick'), artist('kanye')] },
    { tag: 'dark', topArtists: [artist('ta2cute', false)] },
  ]
  const picked = pickTileArtists(['hip-hop', 'rap', 'mellow', 'dark', 'blues'], overview)
  expect(picked.map((a) => a?.artistId ?? null)).toEqual(['kendrick', 'kanye', null, 'ta2cute', null])
})
