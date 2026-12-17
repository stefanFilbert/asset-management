import { keepPreviousData, useQueryClient } from '@tanstack/react-query'
import { createFileRoute, Link } from '@tanstack/react-router'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useErrorMessage } from '@/api/errors'
import {
  getListAssetsQueryKey,
  getListDepreciationEntriesQueryKey,
  getListDepreciationPeriodsQueryKey,
  useCalculateDepreciation,
  useCloseDepreciationPeriod,
  useListDepreciationEntries,
  useListDepreciationPeriods,
} from '@/api/generated'
import type { DepreciationOverview, Total } from '@/api/generated/openAPIDefinition.schemas'
import { useCan } from '@/auth/permissions'
import { Pager } from '@/components/pager'
import { formatDateTime, formatMoney, formatMonth } from '@/lib/format'

type Group = 'IT' | 'COMPANY'

type Search = { period?: string; group?: Group; q?: string; page?: number; size?: number }

const num = (v: unknown) => (typeof v === 'number' || (typeof v === 'string' && v !== '') ? Number(v) || undefined : undefined)

/** Monthly depreciation (FR-DPR-01…03): calculate and close months, and each asset's figures for a month. */
export const Route = createFileRoute('/_app/depreciation')({
  validateSearch: (s: Record<string, unknown>): Search => ({
    period: typeof s.period === 'string' && /^\d{4}-\d{2}$/.test(s.period) ? s.period : undefined,
    group: s.group === 'IT' || s.group === 'COMPANY' ? s.group : undefined,
    q: typeof s.q === 'string' && s.q.trim() ? s.q : undefined,
    page: num(s.page),
    size: num(s.size),
  }),
  component: DepreciationPage,
})

const money = (v?: number, currency?: string) => (v == null ? '—' : formatMoney(v, currency === 'USD' ? 'USD' : 'IDR'))

/** One line per currency, so Rupiah and dollars are never added together. */
function PerCurrency({ totals, value }: { totals?: Total[]; value: (t: Total) => number | undefined }) {
  if (!totals?.length) return <>—</>
  return <>{totals.map((t) => <div key={t.currency}>{money(value(t), t.currency)}</div>)}</>
}

function DepreciationPage() {
  const { t } = useTranslation()
  const errorMessage = useErrorMessage()
  const can = useCan()
  const search = Route.useSearch()
  const navigate = Route.useNavigate()
  const { data, isPending, isError, error } = useListDepreciationPeriods()
  const set = (patch: Partial<Search>) => void navigate({ search: (prev) => ({ ...prev, page: undefined, ...patch }) })
  const periods = data?.periods ?? []
  const selected = search.period ?? periods[0]?.period

  return (
    <section className="p-6">
      <h1 className="text-xl font-semibold">{t('depreciation.title')}</h1>
      <p className="mt-1 max-w-3xl text-sm text-slate-600">{t('depreciation.intro')}</p>

      {isError && <p role="alert" className="mt-3 text-sm text-red-700">{errorMessage(error)}</p>}
      {isPending && <p className="mt-3 text-sm text-slate-500">{t('common.loading')}</p>}
      {data && can('DEPRECIATION_MANAGE') && <Actions overview={data} />}

      {data && periods.length === 0 && <p className="mt-4 text-sm text-slate-500">{t('depreciation.noPeriods')}</p>}
      {periods.length > 0 && (
        <table className="mt-4 w-full border-collapse text-sm">
          <thead>
            <tr className="border-b text-left text-slate-600">
              <th className="py-2 pr-3 font-medium">{t('depreciation.month')}</th>
              <th className="py-2 pr-3 font-medium">{t('depreciation.status')}</th>
              <th className="py-2 pr-3 text-right font-medium">{t('depreciation.assets')}</th>
              <th className="py-2 pr-3 text-right font-medium">{t('depreciation.amount')}</th>
              <th className="py-2 pr-3 text-right font-medium">{t('depreciation.bookValue')}</th>
              <th className="py-2 pr-3 font-medium">{t('depreciation.calculated')}</th>
              <th className="py-2 font-medium">{t('depreciation.closed')}</th>
            </tr>
          </thead>
          <tbody>
            {periods.map((p) => (
              <tr key={p.period} className={`border-b align-top ${p.period === selected ? 'bg-slate-100' : ''}`}>
                <td className="py-2 pr-3">
                  <button type="button" onClick={() => set({ period: p.period, q: undefined })} aria-pressed={p.period === selected} className="underline">
                    {formatMonth(p.period!)}
                  </button>
                </td>
                <td className="py-2 pr-3">
                  <span className={`rounded px-2 py-0.5 text-xs ${p.closedAt ? 'bg-slate-200' : 'bg-amber-100 text-amber-900'}`}>
                    {t(p.closedAt ? 'depreciation.statusClosed' : 'depreciation.statusOpen')}
                  </span>
                </td>
                <td className="py-2 pr-3 text-right tabular-nums">{p.assets}</td>
                <td className="py-2 pr-3 text-right tabular-nums"><PerCurrency totals={p.totals} value={(x) => x.amount} /></td>
                <td className="py-2 pr-3 text-right tabular-nums"><PerCurrency totals={p.totals} value={(x) => x.bookValue} /></td>
                <td className="py-2 pr-3">{formatDateTime(p.calculatedAt!)} · {p.calculatedBy ?? t('depreciation.monthlyJob')}</td>
                <td className="py-2">{p.closedAt ? `${formatDateTime(p.closedAt)} · ${p.closedBy}` : '—'}</td>
              </tr>
            ))}
          </tbody>
        </table>
      )}

      {selected && <Entries period={selected} search={search} set={set} />}
    </section>
  )
}

/** What may be done next: the first month, the next month, or calculating again and closing the open month. */
function Actions({ overview }: { overview: DepreciationOverview }) {
  const { t } = useTranslation()
  const errorMessage = useErrorMessage()
  const queryClient = useQueryClient()
  const navigate = Route.useNavigate()
  const latest = overview.periods?.[0]
  const first = !latest
  const [month, setMonth] = useState(overview.lastEnded ?? '')
  const onSuccess = () => {
    void queryClient.invalidateQueries({ queryKey: getListDepreciationPeriodsQueryKey() })
    void queryClient.invalidateQueries({ queryKey: getListDepreciationEntriesQueryKey(latest?.period ?? month) })
    void queryClient.invalidateQueries({ queryKey: getListAssetsQueryKey() })
  }
  const calculate = useCalculateDepreciation({ mutation: { onSuccess } })
  const close = useCloseDepreciationPeriod({ mutation: { onSuccess } })
  const run = (period: string) =>
    calculate.mutate({ period }, { onSuccess: () => void navigate({ search: (prev) => ({ ...prev, period: undefined, page: undefined }) }) })
  const error = calculate.error ?? close.error
  const busy = calculate.isPending || close.isPending

  return (
    <div className="mt-4 flex max-w-3xl flex-col gap-3 rounded border bg-white p-4 text-sm">
      {first && (
        <>
          <p>{t('depreciation.firstHelp')}</p>
          <div className="flex flex-wrap items-end gap-2">
            <label className="flex flex-col gap-1">
              {t('depreciation.firstMonth')}
              <input type="month" value={month} max={overview.lastEnded} onChange={(e) => setMonth(e.target.value)} required className="rounded border px-2 py-1.5" />
            </label>
            <button type="button" disabled={!month || busy} onClick={() => run(month)} className="rounded bg-slate-900 px-3 py-1.5 text-white disabled:opacity-50">
              {t('depreciation.calculateMonth', { month: month ? formatMonth(month) : '' })}
            </button>
          </div>
        </>
      )}
      {latest && !latest.closedAt && (
        <>
          <p>{t('depreciation.openHelp', { month: formatMonth(latest.period!) })}</p>
          <div className="flex flex-wrap gap-2">
            <button type="button" disabled={busy} onClick={() => run(latest.period!)} className="rounded border px-3 py-1.5 disabled:opacity-50">
              {t('depreciation.recalculate', { month: formatMonth(latest.period!) })}
            </button>
            <button
              type="button"
              disabled={busy}
              onClick={() => window.confirm(t('depreciation.closeConfirm', { month: formatMonth(latest.period!) })) && close.mutate({ period: latest.period! })}
              className="rounded bg-slate-900 px-3 py-1.5 text-white disabled:opacity-50"
            >
              {t('depreciation.close', { month: formatMonth(latest.period!) })}
            </button>
          </div>
        </>
      )}
      {latest?.closedAt && overview.nextPeriod && (
        <div>
          <button type="button" disabled={busy} onClick={() => run(overview.nextPeriod!)} className="rounded bg-slate-900 px-3 py-1.5 text-white disabled:opacity-50">
            {t('depreciation.calculateMonth', { month: formatMonth(overview.nextPeriod) })}
          </button>
        </div>
      )}
      {latest?.closedAt && !overview.nextPeriod && <p className="text-slate-600">{t('depreciation.upToDate', { month: formatMonth(latest.period!) })}</p>}
      {busy && <p role="status" className="text-slate-500">{t('depreciation.working')}</p>}
      {error != null && <p role="alert" className="text-red-700">{errorMessage(error)}</p>}
    </div>
  )
}

function Entries({ period, search, set }: { period: string; search: Search; set: (patch: Partial<Search>) => void }) {
  const { t } = useTranslation()
  const errorMessage = useErrorMessage()
  const page = search.page ?? 0
  const size = search.size ?? 25
  const [q, setQ] = useState(search.q ?? '')
  const { data, isPending, isError, error } = useListDepreciationEntries(
    period,
    { group: search.group, q: search.q, page, size },
    { query: { placeholderData: keepPreviousData } },
  )

  return (
    <div className="mt-8">
      <h2 className="font-medium">{t('depreciation.entriesTitle', { month: formatMonth(period) })}</h2>
      <form className="mt-2 flex flex-wrap items-end gap-2 text-sm" onSubmit={(e) => {
        e.preventDefault()
        set({ q: q.trim() || undefined })
      }}>
        <label className="flex flex-col gap-1">
          {t('depreciation.search')}
          <input type="search" value={q} onChange={(e) => setQ(e.target.value)} className="w-64 rounded border px-2 py-1.5" />
        </label>
        <label className="flex flex-col gap-1">
          {t('depreciation.group')}
          <select value={search.group ?? ''} onChange={(e) => set({ group: (e.target.value || undefined) as Group | undefined })} className="rounded border px-2 py-1.5">
            <option value="">{t('depreciation.allGroups')}</option>
            <option value="IT">{t('assets.IT')}</option>
            <option value="COMPANY">{t('assets.COMPANY')}</option>
          </select>
        </label>
        <button type="submit" className="rounded border px-3 py-1.5">{t('assignments.searchButton')}</button>
      </form>

      {isError && <p role="alert" className="mt-3 text-sm text-red-700">{errorMessage(error)}</p>}
      {isPending && <p className="mt-3 text-sm text-slate-500">{t('common.loading')}</p>}
      {data?.items?.length === 0 && <p className="mt-3 text-sm text-slate-500">{t('depreciation.noEntries')}</p>}
      {!!data?.items?.length && (
        <table className="mt-3 w-full border-collapse text-sm">
          <thead>
            <tr className="border-b text-left text-slate-600">
              <th className="py-2 pr-3 font-medium">{t('assets.tag')}</th>
              <th className="py-2 pr-3 font-medium">{t('assets.name')}</th>
              <th className="py-2 pr-3 font-medium">{t('assets.category')}</th>
              <th className="py-2 pr-3 text-right font-medium">{t('assets.cost')}</th>
              <th className="py-2 pr-3 text-right font-medium">{t('depreciation.thisMonth')}</th>
              <th className="py-2 pr-3 text-right font-medium">{t('depreciation.accumulated')}</th>
              <th className="py-2 text-right font-medium">{t('depreciation.bookValue')}</th>
            </tr>
          </thead>
          <tbody>
            {data.items.map((e) => (
              <tr key={e.tag} className="border-b">
                <td className="py-2 pr-3 font-mono"><Link to="/assets/$tag" params={{ tag: e.tag! }} className="underline">{e.tag}</Link></td>
                <td className="py-2 pr-3">{e.name}</td>
                <td className="py-2 pr-3">{e.categoryName}</td>
                <td className="py-2 pr-3 text-right tabular-nums whitespace-nowrap">{money(e.cost, e.currency)}</td>
                <td className="py-2 pr-3 text-right tabular-nums whitespace-nowrap">{money(e.amount, e.currency)}</td>
                <td className="py-2 pr-3 text-right tabular-nums whitespace-nowrap">{money(e.accumulated, e.currency)}</td>
                <td className="py-2 text-right tabular-nums whitespace-nowrap">{money(e.bookValue, e.currency)}</td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
      {data && <Pager page={page} size={size} total={data.total ?? 0} onPage={(p) => set({ page: p })} onSize={(s) => set({ size: s })} />}
    </div>
  )
}
