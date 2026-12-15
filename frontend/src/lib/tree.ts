type Node = { id?: number; parentId?: number | null; name?: string }

/** Items in tree order with their depth, for indented select options. Orphans (parent missing) show at the top level. */
export function treeOrder<T extends Node>(items: T[]): { item: T; depth: number }[] {
  const ids = new Set(items.map((i) => i.id))
  const children = (parentId?: number | null) =>
    items.filter((i) => (i.parentId != null && ids.has(i.parentId) ? i.parentId : undefined) === (parentId ?? undefined))
  const walk = (parentId: number | undefined, depth: number): { item: T; depth: number }[] =>
    children(parentId).flatMap((item) => [{ item, depth }, ...walk(item.id, depth + 1)])
  return walk(undefined, 0)
}

/** "HQ › Floor 2 › Room 201" */
export function pathOf<T extends Node>(items: T[], id?: number | null): string | undefined {
  const byId = new Map(items.map((i) => [i.id, i]))
  const names: string[] = []
  for (let node = byId.get(id ?? undefined); node && names.length < 10; node = byId.get(node.parentId ?? undefined)) {
    names.unshift(node.name ?? '')
  }
  return names.length ? names.join(' › ') : undefined
}
