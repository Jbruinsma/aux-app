import { expect, it } from 'vitest'
import { arrangeAlbum } from './albumOrder.js'

const piece = (name, extra = {}) => ({ musicPieceId: name, name, ...extra })

it('puts numbered songs under Disc 1 in track order, and the rest after them as the next disc', () => {
  const pieces = [piece('C', { trackNumber: 9 }), piece('Extra'), piece('B', { trackNumber: 5 }), piece('A', { trackNumber: 2 })]
  const { ordered, groups, inOrder } = arrangeAlbum(pieces)
  expect(inOrder).toBe(true)
  expect(ordered.map((p) => p.name)).toEqual(['A', 'B', 'C', 'Extra'])
  expect(groups.map(({ label, numbers, start }) => [label, numbers, start])).toEqual([['Disc 1', [2, 5, 9], 0], ['Disc 2', [1], 3]])
})

it('splits a multi-disc album into a group per disc', () => {
  const pieces = [piece('C', { discNumber: 2, trackNumber: 1 }), piece('A', { trackNumber: 1 })]
  expect(arrangeAlbum(pieces).groups.map(({ label, pieces, numbers }) => [label, pieces.map((p) => p.name), numbers]))
    .toEqual([['Disc 1', ['A'], [1]], ['Disc 2', ['C'], [1]]])
})

it('keeps the order given when no song has a track number', () => {
  const plain = [piece('Z'), piece('Y', { trackNumber: null })]
  expect(arrangeAlbum(plain)).toEqual({ ordered: plain, groups: [{ key: 'all', label: null, pieces: plain, numbers: null, start: 0 }], inOrder: false })
})
