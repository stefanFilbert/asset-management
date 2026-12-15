import { describe, expect, it } from 'vitest'
import { formatDate, formatRupiah } from './format'

describe('format', () => {
  it('formats Rupiah with dot separators and no decimals', () => {
    expect(formatRupiah(1234567)).toBe('Rp 1.234.567')
  })

  it('formats dates in WIB, so 20:00 UTC is already the next day', () => {
    expect(formatDate('2026-12-14T20:00:00Z')).toBe('15 Des 2026')
  })
})
