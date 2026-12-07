import { expect, it } from 'vitest'
import { titleCase } from './titleCase.js'

it('capitalizes every main word and leaves the small ones lowercase', () => {
  expect(titleCase('late night')).toBe('Late Night')
  expect(titleCase('songs of the summer')).toBe('Songs of the Summer')
  expect(titleCase('top in a genre')).toBe('Top in a Genre')
  expect(titleCase('people who hear it too')).toBe('People Who Hear It Too')
  expect(titleCase('the end')).toBe('The End')
})

it('capitalizes across hyphens and ampersands, and keeps acronyms in capitals', () => {
  expect(titleCase('hip-hop')).toBe('Hip-Hop')
  expect(titleCase('r&b')).toBe('R&B')
  expect(titleCase('drum & bass')).toBe('Drum & Bass')
  expect(titleCase('edm')).toBe('EDM')
  expect(titleCase('uk drill')).toBe('UK Drill')
})

it('copes with apostrophes, question marks and nothing', () => {
  expect(titleCase("we couldn't load this artist")).toBe("We Couldn't Load This Artist")
  expect(titleCase('what do you want to make?')).toBe('What Do You Want to Make?')
  expect(titleCase('')).toBe('')
  expect(titleCase(undefined)).toBe('')
})
