import { keepPreviousData, useQueryClient } from '@tanstack/react-query'
import { createFileRoute, Link } from '@tanstack/react-router'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useErrorMessage } from '@/api/errors'
import { getListOpnamesQueryKey, useCreateOpname, useListOpnames } from '@/api/generated'
import { ListOpnamesStatus } from '@/api/generated/openAPIDefinition.schemas'
import { Pager } from '@/components/pager'
import { OpnameForm } from '@/features/opname/opname-form'
import { StatusBadge } from '@/features/opname/status-badge'
import { formatDate } from '@/lib/format'

type Status = keyof typeof ListOpnamesStatus

type Search = { status?: Status; q?: string; page?: number; size?: number }

const num = (v: unknown) => (typeof v === 'number' || (typeof v === 'string' && v !== '') ? Number(v) || undefined : undefined)

/** P12 Audits (FR-AUD-01, 09): every stock opname in the user's scope, and a new one. */
export const Route = createFileRoute('/_app/audits/')({
  validateSearch: (s: Record<string, unknown>): Search => ({
    status: typeof s.status === 'string' && s.status in ListOpnamesStatus ? (s.status as Status) : undefined,
    q: typeof s.q === 'string' && s.q.trim() ? s.q : undefined,
    page: num(s.page),
    size: num(s.size),
  }),
  component: AuditsPage,
})

function AuditsPage() {
  const { t } = useTranslation()
  const errorMessage = useErrorMessage()
  const queryClient = useQueryClient()
  const search = Route.useSearch()
  const navigate = Route.useNavigate()
  const page = search.page ?? 0
  const size = search.size ?? 25
  const [q, setQ] = useState(search.q ?? '')
  const [creating, setCreating] = useState(false)
  const { data, isPending, isError, error } = useListOpnames(
    { status: search.status, q: search.q, page, size },
    { query: { placeholderData: keepPreviousData } },
  )
  const create = useCreateOpname()
  const set = (patch: Partial<Search>) => void navigate({ search: (prev) => ({ ...prev, page: undefined, ...patch }) })

  return (
    <section className="p-6">
      <div className="flex flex-wrap items-center gap-3">
        <h1 className="text-xl font-semibold">{t('pages.audits')}</h1>
        {!creating && (
          <button type="button" onClick={() => setCreating(true)} className="ml-auto rounded bg-slate-900 px-3 py-1.5 text-sm text-white">
            {t('audits.new')}
          </button>
        )}
      </div>

      {creating && (
        <div className="mt-4 rounded border p-4">
          <h2 className="mb-3 font-medium">{t('audits.new')}</h2>
          {create.isError && <p role="alert" className="mb-3 text-sm text-red-700">{errorMessage(create.error)}</p>}
          <OpnameForm submitLabel={t('audits.saveDraft')} busy={create.isPending} onCancel={() => setCreating(false)}
            onSubmit={(body) => create.mutate({ data: body }, {
              onSuccess: (o) => {
                void queryClient.invalidateQueries({ queryKey: getListOpnamesQueryKey() })
                void navigate({ to: '/audits/$id', params: { id: String(o.id) } })
              },
            })} />
        </div>
      )}

      <div role="tablist" aria-label={t('pages.audits')} className="mt-4 flex flex-wrap gap-1 border-b text-sm">
        {([undefined, 'IN_PROGRESS', 'DRAFT', 'CLOSED'] as const).map((v) => (
          <button key={v ?? 'ALL'} type="button" role="tab" aria-selected={search.status === v} onClick={() => set({ status: v })}
            className={`-mb-px border-b-2 px-3 py-2 ${search.status === v ? 'border-slate-900 font-medium' : 'border-transparent text-slate-600'}`}>
            {t(`audits.tabs.${v ?? 'ALL'}`)}
          </button>
        ))}
      </div>

      <form className="mt-4 flex flex-wrap items-end gap-2 text-sm" onSubmit={(e) => {
        e.preventDefault()
        set({ q: q.trim() || undefined })
      }}>
        <label className="flex flex-col gap-1">
          {t('audits.search')}
          <input type="search" value={q} onChange={(e) => setQ(e.target.value)} className="w-72 rounded border px-2 py-1.5" />
        </label>
        <button type="submit" className="rounded border px-3 py-1.5">{t('assignments.searchButton')}</button>
      </form>

      {isError && <p role="alert" className="mt-3 text-sm text-red-700">{errorMessage(error)}</p>}
      {isPending && <p className="mt-3 text-sm text-slate-500">{t('common.loading')}</p>}
      {data?.items?.length === 0 && <p className="mt-4 text-sm text-slate-500">{t('audits.empty')}</p>}

      {!!data?.items?.length && (
        <table className="mt-4 w-full border-collapse text-sm">
          <thead>
            <tr className="border-b text-left text-slate-600">
              <th className="py-2 pr-3 font-medium">{t('audits.name')}</th>
              <th className="py-2 pr-3 font-medium">{t('audits.period')}</th>
              <th className="py-2 pr-3 font-medium">{t('audits.group')}</th>
              <th className="py-2 pr-3 font-medium">{t('audits.locations')}</th>
              <th className="py-2 pr-3 font-medium">{t('audits.status')}</th>
              <th className="py-2 text-right font-medium">{t('audits.accuracy')}</th>
            </tr>
          </thead>
          <tbody>
            {data.items.map((o) => (
              <tr key={o.id} className="border-b">
                <td className="py-2 pr-3">
                  <Link to="/audits/$id" params={{ id: String(o.id) }} className="underline">{o.name}</Link>
                </td>
                <td className="py-2 pr-3">{formatDate(o.periodStart!)} – {formatDate(o.periodEnd!)}</td>
                <td className="py-2 pr-3">{t(`audits.groups.${o.group ?? 'BOTH'}`)}</td>
                <td className="py-2 pr-3">{o.locationCount}</td>
                <td className="py-2 pr-3"><StatusBadge status={o.status!} /></td>
                <td className="py-2 text-right tabular-nums">{o.accuracy != null ? `${o.accuracy.toFixed(2)} %` : '—'}</td>
              </tr>
            ))}
          </tbody>
        </table>
      )}

      {data && <Pager page={page} size={size} total={data.total ?? 0} onPage={(p) => set({ page: p })} onSize={(s) => set({ size: s })} />}
    </section>
  )
}
