// Who can see what you're listening to, and who can Listen Along with you. The backend has neither setting yet (see
// "Listening privacy" in ../backend/BACKEND_REQUESTS.md), so the choices are kept on this browser until it does. When it
// does, read them from GET /api/users/settings and save them with PUT /api/users/me/listening-privacy in place of the
// two functions below. Listen Along needs seeing, so the audience that can see is the most that can listen along
export const LISTENING_AUDIENCES = [
  { id: 'EVERYONE', label: 'Everyone' },
  { id: 'FOLLOWERS', label: 'Followers', hint: 'People who follow you.' },
  { id: 'FOLLOWING', label: 'People You Follow', hint: 'Even if they don’t follow you back.' },
  { id: 'FRIENDS', label: 'Friends', hint: 'People you follow who follow you back.' },
  { id: 'NO_ONE', label: 'No One', hint: 'Only you.' },
]

export const DEFAULT_LISTENING_PRIVACY = { listeningVisibility: 'FRIENDS', listenAlongAudience: 'FRIENDS' }

const keyFor = (userId) => `listeningPrivacy:${userId ?? 'me'}`
const isAudience = (value) => LISTENING_AUDIENCES.some((audience) => audience.id === value)

// { listeningVisibility, listenAlongAudience }; the defaults when nothing was chosen or what's saved is unreadable
export function readListeningPrivacy(userId) {
  try {
    const saved = JSON.parse(localStorage.getItem(keyFor(userId)) ?? '{}')
    return {
      listeningVisibility: isAudience(saved.listeningVisibility) ? saved.listeningVisibility : DEFAULT_LISTENING_PRIVACY.listeningVisibility,
      listenAlongAudience: isAudience(saved.listenAlongAudience) ? saved.listenAlongAudience : DEFAULT_LISTENING_PRIVACY.listenAlongAudience,
    }
  } catch {
    return { ...DEFAULT_LISTENING_PRIVACY }
  }
}

// Saves `change` ({ listeningVisibility } and/or { listenAlongAudience }) and returns everything now chosen
export function saveListeningPrivacy(userId, change) {
  const next = { ...readListeningPrivacy(userId), ...change }
  try {
    localStorage.setItem(keyFor(userId), JSON.stringify(next))
  } catch {
    // Storage is full or blocked: the choice lasts until the page is closed
  }
  return next
}

export const audienceLabel = (id) => LISTENING_AUDIENCES.find((audience) => audience.id === id)?.label ?? id
