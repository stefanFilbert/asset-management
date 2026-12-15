import { keepPreviousData } from '@tanstack/react-query'
import { createFileRoute } from '@tanstack/react-router'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useSearchAuditLog } from '@/api/generated'
import { formatDateTime, wibDayStart } from '@/lib/format'

/** FR-LOG-02: search the audit log by user, entity and date. */
export const Route = createFileRoute('/_app/settings/audit-log')({
  component: AuditLogPage,
})

const PAGE_SIZES = [10, 25, 50, 100]
const emptyFilters = { actor: '', entity: '', entityId: '', from: '', to: '' }

function AuditLogPage() {
  const { t } = useTranslation()
  const [draft, setDraft] = useState(emptyFilters)
  const [filters, setFilters] = useState(emptyFilters)
  const [page, setPage] = useState(0)
  const [size, setSize] = useState(25)

  const { data, isPending, isError } = useSearchAuditLog(
    {
      actor: filters.actor || undefined,
      entity: filters.entity || undefined,
      entityId: filters.entityId || undefined,
      from: filters.from ? wibDayStart(filters.from) : undefined,
      to: filters.to ? wibDayStart(filters.to, true) : undefined,
      page,
      size,
    },
    { query: { placeholderData: keepPreviousData } },
  )
  const total = data?.total ?? 0

  const field = (key: keyof typeof emptyFilters, type = 'text') => (
    <label className="flex flex-col gap-1 text-sm">
      {t(`auditLog.${key}`)}
      <input
        type={type}
        value={draft[key]}
        onChange={(e) => setDraft({ ...draft, [key]: e.target.value })}
        className="rounded border px-2 py-1.5"
      />
    </label>
  )

  return (
    <section className="p-6">
      <h1 className="mb-4 text-xl font-semibold">{t('pages.auditLog')}</h1>

      <form
        className="mb-4 flex flex-wrap items-end gap-3"
        onSubmit={(e) => {
          e.preventDefault()
          setFilters(draft)
          setPage(0)
        }}
      >
        {field('actor')}
        {field('entity')}
        {field('entityId')}
        {field('from', 'date')}
        {field('to', 'date')}
        <button type="submit" className="rounded bg-slate-900 px-4 py-2 text-sm text-white">
          {t('topbar.search')}
        </button>
      </form>

      <div className="overflow-x-auto rounded border bg-white">
        <table className="w-full text-left text-sm">
          <thead className="bg-slate-100">
            <tr>
              {(['at', 'actor', 'action', 'entity', 'entityId', 'ip', 'details'] as const).map((col) => (
                <th key={col} scope="col" className="px-3 py-2 font-medium">{t(`auditLog.${col}`)}</th>
              ))}
            </tr>
          </thead>
          <tbody>
            {isPending && <StatusRow text={t('auditLog.loading')} />}
            {isError && <StatusRow text={t('auditLog.error')} />}
            {data?.items?.length === 0 && <StatusRow text={t('auditLog.empty')} />}
            {data?.items?.map((e) => (
              <tr key={e.id} className="border-t align-top">
                <td className="whitespace-nowrap px-3 py-2">{e.at && formatDateTime(e.at)}</td>
                <td className="px-3 py-2">{e.actorName ?? t('auditLog.system')}</td>
                <td className="px-3 py-2">{e.action}</td>
                <td className="px-3 py-2">{e.entity}</td>
                <td className="px-3 py-2">{e.entityId}</td>
                <td className="px-3 py-2">{e.ip}</td>
                <td className="px-3 py-2">
                  {(e.before || e.after) && (
                    <details>
                      <summary className="cursor-pointer">{t('auditLog.details')}</summary>
                      <Json label={t('auditLog.before')} value={e.before} />
                      <Json label={t('auditLog.after')} value={e.after} />
                    </details>
                  )}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>

      <div className="mt-3 flex items-center justify-between text-sm">
        <label className="flex items-center gap-2">
          {t('auditLog.perPage')}
          <select
            value={size}
            onChange={(e) => {
              setSize(Number(e.target.value))
              setPage(0)
            }}
            className="rounded border px-2 py-1"
          >
            {PAGE_SIZES.map((s) => <option key={s} value={s}>{s}</option>)}
          </select>
        </label>
        <div className="flex items-center gap-3">
          <span>
            {t('auditLog.range', { from: total === 0 ? 0 : page * size + 1, to: Math.min((page + 1) * size, total), total })}
          </span>
          <button type="button" disabled={page === 0} onClick={() => setPage(page - 1)} className="rounded border px-3 py-1 disabled:opacity-40">
            {t('auditLog.prev')}
          </button>
          <button type="button" disabled={(page + 1) * size >= total} onClick={() => setPage(page + 1)} className="rounded border px-3 py-1 disabled:opacity-40">
            {t('auditLog.next')}
          </button>
        </div>
      </div>
    </section>
  )
}

function StatusRow({ text }: { text: string }) {
  return <tr><td colSpan={7} className="px-3 py-6 text-center text-slate-500">{text}</td></tr>
}

function Json({ label, value }: { label: string; value: unknown }) {
  if (value == null) return null
  return (
    <div className="mt-2">
      <div className="text-xs font-medium text-slate-500">{label}</div>
      <pre className="max-w-md overflow-x-auto rounded bg-slate-50 p-2 text-xs">{JSON.stringify(value, null, 2)}</pre>
    </div>
  )
}
