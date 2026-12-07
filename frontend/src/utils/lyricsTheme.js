import { ref } from 'vue'

// The lyrics view on desktop can be light or dark whatever the rest of the site is, since lyrics read better to some
// people on dark and to others on light. Until a choice is made it follows the site. Saved on this browser
const STORAGE_KEY = 'aux-lyrics-theme'
const normalize = (value) => (value === 'light' || value === 'dark' ? value : null)

function read() {
  try { return normalize(localStorage.getItem(STORAGE_KEY)) } catch { return null }
}

// 'light', 'dark' or null (follow the site)
export const lyricsTheme = ref(read())

export function setLyricsTheme(value) {
  lyricsTheme.value = normalize(value)
  try {
    if (lyricsTheme.value) localStorage.setItem(STORAGE_KEY, lyricsTheme.value)
    else localStorage.removeItem(STORAGE_KEY)
  } catch { /* The choice still lasts until the page is closed */ }
}

// The theme the site is showing now, for the toggle to start from
export const siteTheme = () => (document.documentElement.dataset.theme === 'dark' ? 'dark' : 'light')
