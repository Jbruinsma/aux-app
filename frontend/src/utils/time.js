const MINUTE = 60_000
const HOUR = 60 * MINUTE
const DAY = 24 * HOUR

// A time that can't be real (missing, before Aux existed, or a few minutes ahead of this device's clock) is treated as
// unknown, so a bad value from the server never shows as "56 years". Returns the milliseconds since it, or null
const EARLIEST = Date.UTC(2020, 0, 1)
export function elapsedSince(isoDate, now = Date.now()) {
  const then = typeof isoDate === 'string' ? Date.parse(isoDate) : NaN
  if (!Number.isFinite(then) || then < EARLIEST) return null
  const elapsed = now - then
  // A device clock a little behind the server's makes a play look like it's from the future
  if (elapsed < 0) return elapsed > -5 * MINUTE ? 0 : null
  return elapsed
}

const unit = (count, word) => `${count} ${word}${count === 1 ? '' : 's'}`

// How long a time of `elapsed` milliseconds is, in whole words: "5 minutes", "1 hour", "3 days", "2 weeks", "4 months",
// "1 year". Null under a minute. Never abbreviated
export function durationWords(elapsed) {
  if (elapsed < MINUTE) return null
  if (elapsed < HOUR) return unit(Math.floor(elapsed / MINUTE), 'minute')
  if (elapsed < DAY) return unit(Math.floor(elapsed / HOUR), 'hour')
  const days = Math.floor(elapsed / DAY)
  if (days < 7) return unit(days, 'day')
  if (days < 30) return unit(Math.floor(days / 7), 'week')
  if (days < 365) return unit(Math.floor(days / 30), 'month')
  return unit(Math.floor(days / 365), 'year')
}
