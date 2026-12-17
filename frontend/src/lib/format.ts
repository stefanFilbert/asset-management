const ZONE = 'Asia/Jakarta'

const date = new Intl.DateTimeFormat('id-ID', { day: '2-digit', month: 'short', year: 'numeric', timeZone: ZONE })

const money = {
  IDR: new Intl.NumberFormat('id-ID', { style: 'currency', currency: 'IDR', maximumFractionDigits: 0 }),
  USD: new Intl.NumberFormat('id-ID', { style: 'currency', currency: 'USD' }),
}

/** Rp 1.234.567 or US$1.234,50 (NFR-USA-04) */
export const formatMoney = (amount: number, currency: keyof typeof money = 'IDR') => money[currency].format(amount).replace(/\s/g, ' ')

/** Today in WIB as YYYY-MM-DD, to compare with API dates (SRS §2.4). */
export const todayIso = () => new Date().toLocaleDateString('sv-SE', { timeZone: ZONE })

/** DD MMM YYYY in WIB, e.g. 14 Des 2026 (NFR-USA-04) */
export const formatDate = (value: string | Date) => date.format(new Date(value))

const dateTime = new Intl.DateTimeFormat('id-ID', {
  day: '2-digit', month: 'short', year: 'numeric', hour: '2-digit', minute: '2-digit', timeZone: ZONE,
})

/** DD MMM YYYY HH.mm in WIB */
export const formatDateTime = (value: string | Date) => dateTime.format(new Date(value))

/** Start of a calendar day in WIB as ISO, for API date filters. {@code endOfDay} gives the next day's start (exclusive). */
export const wibDayStart = (day: string, endOfDay = false) =>
  new Date(new Date(`${day}T00:00:00+07:00`).getTime() + (endOfDay ? 86_400_000 : 0)).toISOString()

const month = new Intl.DateTimeFormat('id-ID', { month: 'short', year: 'numeric', timeZone: 'UTC' })

/** A month from yyyy-MM, e.g. Nov 2026 */
export const formatMonth = (period: string) => month.format(new Date(`${period}-01T00:00:00Z`))
