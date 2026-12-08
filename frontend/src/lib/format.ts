const ACRONYMS = new Set(['AI', 'SLA'])

/** IN_PROGRESS -> In progress */
export function label(value: string | null | undefined): string {
  if (!value) return '–'
  return value
    .split('_')
    .map((word, i) => (ACRONYMS.has(word) ? word : i === 0 ? word[0] + word.slice(1).toLowerCase() : word.toLowerCase()))
    .join(' ')
}

const dateTime = new Intl.DateTimeFormat(undefined, { dateStyle: 'medium', timeStyle: 'short' })
const shortDay = new Intl.DateTimeFormat(undefined, { day: 'numeric', month: 'short', timeZone: 'UTC' })
const relative = new Intl.RelativeTimeFormat(undefined, { numeric: 'auto' })

/** Shown in the viewer's own time zone; the API always speaks UTC. */
export const formatDateTime = (iso: string) => dateTime.format(new Date(iso))
export const formatDay = (isoDay: string) => shortDay.format(new Date(isoDay))

export function timeAgo(iso: string): string {
  const seconds = (new Date(iso).getTime() - Date.now()) / 1000
  const size = Math.abs(seconds)
  if (size < 60) return relative.format(0, 'minute').replace(/^this minute$/, 'just now')
  if (size < 3600) return relative.format(Math.round(seconds / 60), 'minute')
  if (size < 86400) return relative.format(Math.round(seconds / 3600), 'hour')
  return relative.format(Math.round(seconds / 86400), 'day')
}

/** 'due in 2 hours' or 'was due 2 hours ago' */
export const dueText = (iso: string) => `${new Date(iso).getTime() < Date.now() ? 'was due' : 'due'} ${timeAgo(iso)}`

export function formatMinutes(minutes: number | null | undefined): string {
  if (minutes === null || minutes === undefined) return '–'
  if (minutes < 60) return `${Math.round(minutes)} min`
  if (minutes < 1440) return `${trim(minutes / 60)} h`
  return `${trim(minutes / 1440)} d`
}
const trim = (n: number) => n.toFixed(1).replace(/\.0$/, '')

export const formatBytes = (bytes: number) =>
  bytes < 1024 ? `${bytes} B` : bytes < 1048576 ? `${Math.round(bytes / 1024)} KB` : `${(bytes / 1048576).toFixed(1)} MB`

export const percent = (ratio: number | null | undefined) =>
  ratio === null || ratio === undefined ? '–' : `${Math.round(ratio * 100)}%`

export const initials = (name: string) =>
  name.split(/\s+/).map((part) => part[0]).slice(0, 2).join('').toUpperCase()
