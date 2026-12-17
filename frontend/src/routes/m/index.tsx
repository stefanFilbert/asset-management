import { createFileRoute, Link } from '@tanstack/react-router'
import { useEffect } from 'react'
import { useTranslation } from 'react-i18next'
import { useErrorMessage } from '@/api/errors'
import { useListMyAssets } from '@/api/generated'
import { useCan, useMe } from '@/auth/permissions'
import { formatDate, todayIso } from '@/lib/format'
import { offlineDb } from '@/offline/db'
import { refreshOpnames, useLive, useOutbox } from '@/offline/opname'

export const Route = createFileRoute('/m/')({
  component: MobileHome,
})

/**
 * P05 home: BASTs waiting for the employee's signature first, then audits to scan for auditors (FR-AUD-03), then
 * what they hold (FR-ESS-01, FR-ESS-02).
 */
function MobileHome() {
  const { t } = useTranslation()
  const errorMessage = useErrorMessage()
  const { data: me } = useMe()
  const can = useCan()
  const { data: assets, isPending, isError, error } = useListMyAssets()
  const waiting = assets?.filter((a) => a.bastStatus === 'WAITING') ?? []
  const today = todayIso()
  const overdue = assets?.filter((a) => a.dueBack && a.dueBack < today).length ?? 0

  return (
    <section className="flex flex-col gap-6 p-4">
      <h1 className="text-xl font-semibold">{t('self.hello', { name: me?.name ?? me?.username ?? '' })}</h1>
      {isPending && <p className="text-slate-500">{t('common.loading')}</p>}
      {isError && <p role="alert" className="text-red-700">{errorMessage(error)}</p>}

      {waiting.length > 0 && (
        <div>
          <h2 className="mb-2 font-medium">{t('self.waitingTitle', { count: waiting.length })}</h2>
          <ul className="flex flex-col gap-2">
            {waiting.map((a) => (
              <li key={a.bastId} className="flex flex-col gap-2 rounded border border-amber-300 bg-amber-50 p-3">
                <span>
                  <span className="block font-medium break-words">{a.assetName}</span>
                  <span className="block text-sm text-slate-600">{a.assetTag} · {a.bastNumber}</span>
                </span>
                <Link to="/m/bast/$id" params={{ id: String(a.bastId) }}
                  className="flex min-h-11 items-center justify-center rounded bg-slate-900 px-4 text-white">
                  {t('self.reviewAndSign')}
                </Link>
              </li>
            ))}
          </ul>
        </div>
      )}

      {can('OPNAME_SCAN') && <AuditsToDo />}

      {assets && (
        <Link to="/m/assets" className="flex min-h-11 flex-col gap-1 rounded border p-3 active:bg-slate-50">
          <span className="font-medium">{t('self.holding', { count: assets.length })}</span>
          {overdue > 0 && <span className="text-sm font-medium text-red-700">{t('self.overdueCount', { count: overdue })}</span>}
        </Link>
      )}
    </section>
  )
}

/** Opnames in progress where the user scans, kept on the phone so the list shows offline too. */
function AuditsToDo() {
  const { t } = useTranslation()
  const opnames = useLive(() => offlineDb.opnames.toArray(), [])
  const outbox = useOutbox()
  useEffect(() => {
    if (navigator.onLine) refreshOpnames().catch(() => undefined) // offline or failed: the kept list still shows
  }, [])

  if (!opnames?.length && !outbox.pending) return null
  return (
    <div>
      <h2 className="mb-2 font-medium">{t('self.auditsTitle')}</h2>
      {outbox.pending > 0 && <p className="mb-2 text-sm font-medium text-amber-900">{t('opnameScan.waiting', { count: outbox.pending })}</p>}
      <ul className="flex flex-col gap-2">
        {opnames?.map((o) => (
          <li key={o.id}>
            <Link to="/m/audits/$id/scan" params={{ id: String(o.id) }} className="flex min-h-11 flex-col gap-1 rounded border p-3 active:bg-slate-50">
              <span className="font-medium break-words">{o.name}</span>
              <span className="text-sm text-slate-600">
                {t('self.auditLocations', { count: o.locations?.length ?? 0 })}
                {o.periodEnd && ` · ${t('self.auditUntil', { date: formatDate(o.periodEnd) })}`}
              </span>
            </Link>
          </li>
        ))}
      </ul>
    </div>
  )
}
