import { describe, expect, it } from 'vitest'
import { fieldKeyFromLabel } from './field-key'

describe('fieldKeyFromLabel', () => {
  it('makes a valid key from any label', () => {
    expect(fieldKeyFromLabel('Kapasitas RAM (GB)')).toBe('kapasitas_ram_gb')
    expect(fieldKeyFromLabel('Résumé date')).toBe('resume_date')
    expect(fieldKeyFromLabel('4G modem')).toBe('f_4g_modem')
    expect(fieldKeyFromLabel('x'.repeat(60))).toHaveLength(40)
  })
})
