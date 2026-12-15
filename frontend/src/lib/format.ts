const ZONE = 'Asia/Jakarta'

const rupiah = new Intl.NumberFormat('id-ID', { style: 'currency', currency: 'IDR', maximumFractionDigits: 0 })
const date = new Intl.DateTimeFormat('id-ID', { day: '2-digit', month: 'short', year: 'numeric', timeZone: ZONE })

/** Rp 1.234.567 (NFR-USA-04) */
export const formatRupiah = (amount: number) => rupiah.format(amount).replace(/\s/g, ' ')

/** DD MMM YYYY in WIB, e.g. 14 Des 2026 (NFR-USA-04) */
export const formatDate = (value: string | Date) => date.format(new Date(value))
