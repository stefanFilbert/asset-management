import { describe, expect, it } from 'vitest'
import { tagFromQr } from './asset-tag'

describe('tagFromQr', () => {
  it('reads the tag from a label URL', () => {
    expect(tagFromQr('https://assets.example.co.id/a/AST-IT-00412')).toBe('AST-IT-00412')
    expect(tagFromQr('https://assets.example.co.id/a/AST-IT-00412/?x=1')).toBe('AST-IT-00412')
    expect(tagFromQr('http://localhost:5173/a/LAP%2D001#top')).toBe('LAP-001')
  })

  it('takes a bare tag as it is', () => {
    expect(tagFromQr('  lap-0001 ')).toBe('lap-0001')
  })

  it('refuses other content', () => {
    expect(tagFromQr('WIFI:S:office;T:WPA;P:secret;;')).toBe('')
    expect(tagFromQr('https://example.com/promo')).toBe('')
    expect(tagFromQr('')).toBe('')
  })
})
