// An album's songs in their tracklist order, with a group per disc. The backend sends `discNumber` and `trackNumber`
// (from the MP3's tags, Apple's catalog, or an editor) and already sorts numbered songs first

function backendTrack(piece) {
  return typeof piece.trackNumber === 'number' ? { disc: piece.discNumber ?? 1, track: piece.trackNumber } : null
}

// { ordered, groups, inOrder }. `ordered` is every piece in play order; `groups` splits it for display, each
// { key, disc, label, pieces, numbers, start }: one per disc, always labeled ("Disc 1", even when it's the only one),
// then pieces with no track number as the next disc, numbered 1, 2, 3 in the order they came. `numbers` are track
// numbers for the rank column and `start` is the group's first index in `ordered`. With no `trackNumber` at all, it's
// the pieces as given (most played first)
export function arrangeAlbum(pieces) {
  const tracks = new Map(pieces.map((piece, index) => [index, backendTrack(piece)]).filter(([, track]) => track))
  if (!tracks.size) return { ordered: pieces, groups: [{ key: 'all', label: null, pieces, numbers: null, start: 0 }], inOrder: false }

  const matched = [...tracks].sort(([, a], [, b]) => a.disc - b.disc || a.track - b.track)
  const others = pieces.filter((_, index) => !tracks.has(index))
  const groups = []
  for (const [index, track] of matched) {
    let group = groups.at(-1)
    if (group?.disc !== track.disc) {
      group = { key: `disc-${track.disc}`, disc: track.disc, label: `Disc ${track.disc}`, pieces: [], numbers: [] }
      groups.push(group)
    }
    group.pieces.push(pieces[index])
    group.numbers.push(track.track)
  }
  if (others.length) {
    const disc = groups.at(-1).disc + 1
    groups.push({ key: 'other', disc, label: `Disc ${disc}`, pieces: others, numbers: others.map((_, index) => index + 1) })
  }
  let start = 0
  for (const group of groups) {
    group.start = start
    start += group.pieces.length
  }
  return { ordered: groups.flatMap((group) => group.pieces), groups, inOrder: true }
}
