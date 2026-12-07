// Small words that stay lowercase inside a title: "Top in a Genre", "Songs of the Summer". The first word is always capitalized
const SMALL_WORDS = new Set(['a', 'an', 'and', 'as', 'at', 'but', 'by', 'for', 'in', 'of', 'on', 'or', 'the', 'to'])

// "late night" → "Late Night", "drum & bass" → "Drum & Bass", "songs of the summer" → "Songs of the Summer". Every main
// word of a word joined by hyphens or ampersands is capitalized as well ("hip-hop" → "Hip-Hop", "r&b" → "R&B"). Letters
// that stand for words stay all capitals (EDM).
const ALL_CAPS = new Set(['edm', 'dj', 'uk'])

export function titleCase(text) {
  let first = true
  return String(text ?? '').replace(/\S+/g, (word) => {
    const lower = word.toLowerCase()
    const small = !first && SMALL_WORDS.has(lower.replace(/[^a-z]/g, ''))
    first = false
    if (small) return word
    // Capitalize the first letter of the word and of each part after a hyphen or ampersand ("Hip-Hop", "R&B")
    return word.replace(/(^|[-&])([\p{L}\p{N}]+)/gu, (match, joiner, part) => {
      if (ALL_CAPS.has(part.toLowerCase())) return joiner + part.toUpperCase()
      return joiner + part.charAt(0).toUpperCase() + part.slice(1)
    })
  })
}
