import { describe, expect, it } from 'vitest'
import { pathOf, treeOrder } from './tree'

const items = [
  { id: 3, parentId: 2, name: 'Room 201' },
  { id: 1, parentId: null, name: 'HQ' },
  { id: 2, parentId: 1, name: 'Floor 2' },
  { id: 4, parentId: 99, name: 'Orphan' },
]

describe('tree helpers', () => {
  it('orders parents before children with depth', () => {
    expect(treeOrder(items).map(({ item, depth }) => `${depth}:${item.name}`)).toEqual(['0:HQ', '1:Floor 2', '2:Room 201', '0:Orphan'])
  })

  it('builds a path from the root', () => {
    expect(pathOf(items, 3)).toBe('HQ › Floor 2 › Room 201')
    expect(pathOf(items, undefined)).toBeUndefined()
  })
})
