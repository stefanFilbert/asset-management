import { describe, expect, it } from 'vitest'
import { formatDate, formatMoney, wibDayStart } from './format'

describe('format', () => {
  it('formats Rupiah with dot separators and no decimals', () => {
    expect(formatMoney(1234567)).toBe('Rp 1.234.567')
    expect(formatMoney(1234.5, 'USD')).toBe('US$1.234,50')
  })

  it('formats dates in WIB, so 20:00 UTC is already the next day', () => {
    expect(formatDate('2026-12-14T20:00:00Z')).toBe('15 Des 2026')
  })
})

describe('wibDayStart', () => {
  it('turns a WIB calendar day into UTC bounds', () => {
    expect(wibDayStart('2026-12-15')).toBe('2026-12-14T17:00:00.000Z')
    expect(wibDayStart('2026-12-15', true)).toBe('2026-12-15T17:00:00.000Z')
  })
})
