import { describe, expect, it } from 'vitest'
import { sampleTag } from './tag-format'

describe('sampleTag', () => {
  it('renders the tokens like the server', () => {
    expect(sampleTag('{PREFIX}-{NNNNN}')).toBe('AST-LPT-00042')
    expect(sampleTag('{PREFIX}.{YYYY}.{NNNN}', 'FUR', 7, 2026)).toBe('FUR.2026.0007')
    expect(sampleTag('ID_{PREFIX}-{YY}{NNN}', 'CAR', 1234, 2026)).toBe('ID_CAR-261234')
  })
})
