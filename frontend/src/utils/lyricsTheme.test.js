import { beforeEach, expect, it, vi } from 'vitest'

beforeEach(() => {
  localStorage.clear()
  vi.resetModules()
})

it('follows the site until a choice is made, then keeps it on this browser', async () => {
  const first = await import('./lyricsTheme.js')
  expect(first.lyricsTheme.value).toBeNull()
  first.setLyricsTheme('dark')
  expect(first.lyricsTheme.value).toBe('dark')
  expect(localStorage.getItem('aux-lyrics-theme')).toBe('dark')

  vi.resetModules()
  const again = await import('./lyricsTheme.js')
  expect(again.lyricsTheme.value).toBe('dark')
  again.setLyricsTheme('sepia')
  expect(again.lyricsTheme.value).toBeNull()
  expect(localStorage.getItem('aux-lyrics-theme')).toBeNull()
})
