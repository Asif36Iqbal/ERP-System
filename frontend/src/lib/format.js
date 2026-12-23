import { useSession } from './session'

const number = new Intl.NumberFormat(undefined, { maximumFractionDigits: 4 })
const dateFormat = new Intl.DateTimeFormat(undefined, { dateStyle: 'medium' })
const dateTimeFormat = new Intl.DateTimeFormat(undefined, { dateStyle: 'medium', timeStyle: 'short' })
const monthFormat = new Intl.DateTimeFormat(undefined, { month: 'long', year: 'numeric' })

const isEmpty = (v) => v === null || v === undefined || v === ''

export const qty = (v) => (isEmpty(v) ? '' : number.format(v))
/** Dates come as yyyy-mm-dd and are shown as that calendar day in every time zone. */
export const date = (v) => (isEmpty(v) ? '' : dateFormat.format(new Date(`${v}T00:00`)))
export const month = (v) => (isEmpty(v) ? '' : monthFormat.format(new Date(`${v}T00:00`)))
export const dateTime = (v) => (isEmpty(v) ? '' : dateTimeFormat.format(new Date(v)))

export function isoDate(d = new Date()) {
  const pad = (n) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`
}

/** PARTIALLY_PAID becomes "Partially paid". */
export const label = (code) => {
  const s = String(code ?? '').replaceAll('_', ' ').toLowerCase()
  return s.charAt(0).toUpperCase() + s.slice(1)
}

export const options = (...codes) => codes.map((c) => ({ value: c, label: label(c) }))

/** Returns a formatter for amounts in the company currency. */
export function useMoney() {
  const currency = useSession().settings.currency
  return (v, compact) =>
    isEmpty(v)
      ? ''
      : new Intl.NumberFormat(undefined, {
          style: 'currency',
          currency,
          ...(compact ? { notation: 'compact', maximumFractionDigits: 1 } : { minimumFractionDigits: 2, maximumFractionDigits: 2 }),
        }).format(v)
}

/** Same rounding as the server: half up, to cents. */
export const round2 = (v) => Math.round((Number(v) + Number.EPSILON) * 100) / 100
