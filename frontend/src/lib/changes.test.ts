import { describe, expect, it } from 'vitest'
import { changes } from './changes'

describe('changes', () => {
  it('lists changed fields, custom fields one by one, and skips bookkeeping', () => {
    const before = { name: 'A', serial: 'S1', version: 1, customFields: { ram_gb: 8, cpu: 'i5' } }
    const after = { name: 'B', serial: 'S1', version: 2, locationId: 7, customFields: { ram_gb: 16, cpu: 'i5' } }
    expect(changes(before, after)).toEqual([
      { field: 'name', before: 'A', after: 'B' },
      { field: 'customFields.ram_gb', before: 8, after: 16 },
      { field: 'locationId', before: undefined, after: 7 },
    ])
  })

  it('treats a missing value and null as the same', () => {
    expect(changes({ brand: null }, {})).toEqual([])
    expect(changes(null, { status: 'AVAILABLE' })).toEqual([{ field: 'status', before: undefined, after: 'AVAILABLE' }])
  })
})
