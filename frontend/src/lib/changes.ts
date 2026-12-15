/** Bookkeeping keys that change on every save and say nothing to the reader. */
const IGNORED = new Set(['id', 'version', 'createdAt', 'updatedAt', 'secretFields'])

export type Change = { field: string; before: unknown; after: unknown }

/**
 * Top-level differences between two audit-log snapshots; custom fields are compared one by one as "customFields.<key>".
 */
export function changes(before: unknown, after: unknown): Change[] {
  const b = (before ?? {}) as Record<string, unknown>
  const a = (after ?? {}) as Record<string, unknown>
  const result: Change[] = []
  for (const field of new Set([...Object.keys(b), ...Object.keys(a)])) {
    if (IGNORED.has(field)) continue
    if (field === 'customFields') {
      result.push(...changes(b[field], a[field]).map((c) => ({ ...c, field: `customFields.${c.field}` })))
    } else if (JSON.stringify(b[field] ?? null) !== JSON.stringify(a[field] ?? null)) {
      result.push({ field, before: b[field], after: a[field] })
    }
  }
  return result
}
