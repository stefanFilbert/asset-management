import { keepPreviousData } from '@tanstack/react-query'
import { createFileRoute, Link } from '@tanstack/react-router'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useErrorMessage } from '@/api/errors'
import { downloadAssetsCsv, downloadLabels } from '@/api/files'
import { useCountAssets, useListAssets, useListCategories, useListDepartments, useListLocations } from '@/api/generated'
import { AssetViewStatus, type ListAssetsParams } from '@/api/generated/openAPIDefinition.schemas'
import { useCan, useScopes } from '@/auth/permissions'
import { Pager } from '@/components/pager'
import { StatusBadge } from '@/components/status-badge'
import { formatDate, formatMoney } from '@/lib/format'
import { pathOf, treeOrder } from '@/lib/tree'

type Group = 'IT' | 'COMPANY'
type Status = keyof typeof AssetViewStatus

type Search = {
  q?: string
  group?: Group
  categoryId?: number
  status?: Status
  locationId?: number
  departmentId?: number
  page?: number
  size?: number
  sort?: string
}

const num = (v: unknown) => (typeof v === 'number' || (typeof v === 'string' && v !== '') ? Number(v) || undefined : undefined)

/** P02 Asset register (FR-AST-01…04, 08; FR-QR-03). Filters live in the URL so a view can be shared and bookmarked. */
export const Route = createFileRoute('/_app/assets/')({
  validateSearch: (s: Record<string, unknown>): Search => ({
    q: typeof s.q === 'string' && s.q.trim() ? s.q : undefined,
    group: s.group === 'IT' || s.group === 'COMPANY' ? s.group : undefined,
    categoryId: num(s.categoryId),
    status: typeof s.status === 'string' && s.status in AssetViewStatus ? (s.status as Status) : undefined,
    locationId: num(s.locationId),
    departmentId: num(s.departmentId),
    page: num(s.page),
    size: num(s.size),
    sort: typeof s.sort === 'string' ? s.sort : undefined,
  }),
  component: AssetRegister,
})

const SORTABLE = ['tag', 'name', 'status', 'warrantyEnd'] as const

function AssetRegister() {
  const { t } = useTranslation()
  const errorMessage = useErrorMessage()
  const search = Route.useSearch()
  const navigate = Route.useNavigate()
  const can = useCan()
  const showCost = useScopes('ASSET_COST_VIEW').length > 0
  const [selected, setSelected] = useState<Set<string>>(new Set())
  const [fileError, setFileError] = useState<unknown>(null)

  const page = search.page ?? 0
  const size = search.size ?? 25
  const sort = search.sort ?? 'tag,asc'
  const filters = {
    q: search.q,
    categoryId: search.categoryId,
    status: search.status ? [search.status] : undefined,
    locationId: search.locationId,
    departmentId: search.departmentId,
  }
  const params: ListAssetsParams = { ...filters, group: search.group, page, size, sort }
  const { data, isPending, isError } = useListAssets(params, { query: { placeholderData: keepPreviousData } })
  const { data: counts } = useCountAssets(filters)
  const { data: categories = [] } = useListCategories({ includeInactive: true })
  const { data: locations = [] } = useListLocations({ includeInactive: true })
  const { data: departments = [] } = useListDepartments({ includeInactive: true })

  /** Any filter change goes back to the first page and clears the selection. */
  const set = (patch: Partial<Search>) => {
    setSelected(new Set())
    void navigate({ search: (prev) => ({ ...prev, page: undefined, ...patch }) })
  }
  const items = data?.items ?? []
  const allSelected = items.length > 0 && items.every((a) => selected.has(a.tag!))
  const toggle = (tag: string) => {
    const next = new Set(selected)
    if (next.has(tag)) next.delete(tag)
    else next.add(tag)
    setSelected(next)
  }
  const file = (action: () => Promise<void>) => {
    setFileError(null)
    action().catch(setFileError)
  }
  const [sortField, sortDir] = sort.split(',')
  const columns = ['tag', 'name', 'category', 'status', 'location', 'holder', ...(showCost ? ['cost', 'bookValue'] : []), 'warrantyEnd']

  return (
    <section className="p-6">
      <div className="mb-4 flex flex-wrap items-center gap-3">
        <h1 className="text-xl font-semibold">{t('pages.assets')}</h1>
        <div className="ml-auto flex gap-2">
          {can('LABEL_PRINT') && (
            <button
              type="button"
              disabled={selected.size === 0}
              onClick={() => file(() => downloadLabels([...selected]))}
              className="rounded border px-3 py-1.5 text-sm disabled:opacity-40"
            >
              {t('assets.printLabels', { n: selected.size })}
            </button>
          )}
          <button type="button" onClick={() => file(() => downloadAssetsCsv({ ...filters, group: search.group, sort }))} className="rounded border px-3 py-1.5 text-sm">
            {t('assets.export')}
          </button>
          {can('ASSET_IMPORT') && (
            <Link to="/assets/import" className="rounded border px-3 py-1.5 text-sm">{t('assets.import')}</Link>
          )}
        </div>
      </div>
      {fileError != null && <p role="alert" className="mb-3 text-sm text-red-700">{errorMessage(fileError)}</p>}

      <nav aria-label={t('assets.filters')} className="mb-3 flex gap-1 border-b">
        {([undefined, 'IT', 'COMPANY'] as const).map((group) => {
          const count = group === 'IT' ? counts?.it : group === 'COMPANY' ? counts?.company : counts?.all
          const active = search.group === group
          return (
            <button
              key={group ?? 'all'}
              type="button"
              aria-current={active ? 'page' : undefined}
              onClick={() => set({ group })}
              className={`-mb-px border-b-2 px-3 py-2 text-sm ${active ? 'border-slate-900 font-medium' : 'border-transparent text-slate-600'}`}
            >
              {t(group ? `assets.${group}` : 'assets.all')} {count != null && <span className="text-slate-500">({count})</span>}
            </button>
          )
        })}
      </nav>

      <form
        className="mb-3 flex flex-wrap items-end gap-2 text-sm"
        onSubmit={(e) => {
          e.preventDefault()
          set({ q: String(new FormData(e.currentTarget).get('q') ?? '') || undefined })
        }}
      >
        <input key={search.q} name="q" type="search" defaultValue={search.q} aria-label={t('topbar.search')} placeholder={t('topbar.search')} className="w-72 rounded border px-2 py-1.5" />
        <Filter label={t('assets.category')} value={search.categoryId} onChange={(categoryId) => set({ categoryId })}
          options={treeOrder(categories.filter((c) => !search.group || c.group === search.group)).map(({ item, depth }) => [item.id!, `${'  '.repeat(depth)}${item.name}`])} />
        <Filter label={t('assets.status')} value={search.status} onChange={(status) => set({ status: status as Status | undefined })}
          options={Object.keys(AssetViewStatus).map((s) => [s, t(`assets.statuses.${s}`)])} />
        <Filter label={t('assets.location')} value={search.locationId} onChange={(locationId) => set({ locationId })}
          options={treeOrder(locations).map(({ item, depth }) => [item.id!, `${'  '.repeat(depth)}${item.name}`])} />
        <Filter label={t('assets.department')} value={search.departmentId} onChange={(departmentId) => set({ departmentId })}
          options={departments.map((d) => [d.id!, d.name!])} />
        <button type="button" onClick={() => set({ q: undefined, categoryId: undefined, status: undefined, locationId: undefined, departmentId: undefined })} className="px-2 py-1.5 underline">
          {t('assets.clearFilters')}
        </button>
      </form>

      <div className="overflow-x-auto rounded border bg-white">
        <table className="w-full text-left text-sm">
          <thead className="bg-slate-100">
            <tr>
              <th scope="col" className="w-8 px-3 py-2">
                <input type="checkbox" aria-label={t('assets.selectAll')} checked={allSelected}
                  onChange={() => setSelected(allSelected ? new Set() : new Set(items.map((a) => a.tag!)))} />
              </th>
              {columns.map((col) => {
                const sortable = (SORTABLE as readonly string[]).includes(col)
                const current = sortField === col
                return (
                  <th key={col} scope="col" className="px-3 py-2 font-medium" aria-sort={current ? (sortDir === 'desc' ? 'descending' : 'ascending') : undefined}>
                    {sortable ? (
                      <button type="button" onClick={() => set({ sort: `${col},${current && sortDir !== 'desc' ? 'desc' : 'asc'}` })} className="font-medium">
                        {t(`assets.${col}`)} {current && (sortDir === 'desc' ? '↓' : '↑')}
                      </button>
                    ) : t(`assets.${col}`)}
                  </th>
                )
              })}
            </tr>
          </thead>
          <tbody>
            {isPending && <tr><td colSpan={columns.length + 1} className="px-3 py-6 text-center text-slate-500">{t('common.loading')}</td></tr>}
            {isError && <tr><td colSpan={columns.length + 1} className="px-3 py-6 text-center text-red-700">{t('common.loadError')}</td></tr>}
            {data && items.length === 0 && <tr><td colSpan={columns.length + 1} className="px-3 py-6 text-center text-slate-500">{t('common.empty')}</td></tr>}
            {items.map((a) => (
              <tr key={a.id} className="border-t">
                <td className="px-3 py-2">
                  <input type="checkbox" aria-label={t('assets.select', { tag: a.tag })} checked={selected.has(a.tag!)} onChange={() => toggle(a.tag!)} />
                </td>
                <td className="px-3 py-2 font-mono whitespace-nowrap">
                  <Link to="/assets/$tag" params={{ tag: a.tag! }} className="underline">{a.tag}</Link>
                </td>
                <td className="px-3 py-2">{a.name}</td>
                <td className="px-3 py-2">{a.categoryName}</td>
                <td className="px-3 py-2"><StatusBadge status={a.status} /></td>
                <td className="px-3 py-2">{pathOf(locations, a.locationId) ?? a.locationName}</td>
                <td className="px-3 py-2">{a.holderName}</td>
                {showCost && <td className="px-3 py-2 text-right whitespace-nowrap">{a.purchaseCost != null && formatMoney(a.purchaseCost, a.purchaseCurrency)}</td>}
                {showCost && <td className="px-3 py-2 text-right whitespace-nowrap">{a.bookValue != null && formatMoney(a.bookValue, a.purchaseCurrency)}</td>}
                <td className="px-3 py-2 whitespace-nowrap">{a.warrantyEnd && formatDate(a.warrantyEnd)}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      {data && (
        <Pager page={page} size={size} total={data.total ?? 0} onPage={(p) => void navigate({ search: (prev) => ({ ...prev, page: p || undefined }) })}
          onSize={(s) => set({ size: s })} />
      )}
    </section>
  )
}

/** A labelled select where the empty option means "no filter". */
function Filter<V extends string | number>({ label, value, onChange, options }: {
  label: string
  value?: V
  onChange: (value?: V) => void
  options: [V, string][]
}) {
  const { t } = useTranslation()
  return (
    <label className="flex flex-col gap-1">
      {label}
      <select
        value={value ?? ''}
        onChange={(e) => {
          const raw = e.target.value
          const match = options.find(([v]) => String(v) === raw)
          onChange(match?.[0])
        }}
        className="rounded border px-2 py-1.5 whitespace-pre"
      >
        <option value="">{t('assets.any')}</option>
        {options.map(([v, text]) => <option key={v} value={v}>{text}</option>)}
      </select>
    </label>
  )
}
