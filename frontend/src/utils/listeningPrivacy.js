import { request } from '@/utils/api.js'
import { API_BASE_URL } from '@/utils/variables.js'

// Who can see what you're listening to, and who can Listen Along with you. Listen Along needs seeing, so the audience
// that can see is the most that can listen along
export const LISTENING_AUDIENCES = [
  { id: 'EVERYONE', label: 'Everyone' },
  { id: 'FOLLOWERS', label: 'Followers', hint: 'People who follow you.' },
  { id: 'FOLLOWING', label: 'People You Follow', hint: 'Even if they don’t follow you back.' },
  { id: 'FRIENDS', label: 'Friends', hint: 'People you follow who follow you back.' },
  { id: 'NO_ONE', label: 'No One', hint: 'Only you.' },
]

export const DEFAULT_LISTENING_PRIVACY = { listeningVisibility: 'FRIENDS', listenAlongAudience: 'FRIENDS' }

const isAudience = (value) => LISTENING_AUDIENCES.some((audience) => audience.id === value)

// { listeningVisibility, listenAlongAudience } from GET /api/users/settings; the defaults for anything missing
export function readListeningPrivacy(settings) {
  return {
    listeningVisibility: isAudience(settings?.listeningVisibility) ? settings.listeningVisibility : DEFAULT_LISTENING_PRIVACY.listeningVisibility,
    listenAlongAudience: isAudience(settings?.listenAlongAudience) ? settings.listenAlongAudience : DEFAULT_LISTENING_PRIVACY.listenAlongAudience,
  }
}

// PUT /api/users/me/listening-privacy with `change` ({ listeningVisibility } and/or { listenAlongAudience }); returns
// both saved values
export async function saveListeningPrivacy(change) {
  const saved = await request('PUT', `${API_BASE_URL}/api/users/me/listening-privacy`, change, { notifyOnError: false })
  return readListeningPrivacy(saved)
}

export const audienceLabel = (id) => LISTENING_AUDIENCES.find((audience) => audience.id === id)?.label ?? id
