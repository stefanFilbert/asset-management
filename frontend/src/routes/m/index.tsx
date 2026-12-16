import { createFileRoute, Link } from '@tanstack/react-router'
import { useTranslation } from 'react-i18next'
import { useErrorMessage } from '@/api/errors'
import { useListMyAssets } from '@/api/generated'
import { useMe } from '@/auth/permissions'
import { todayIso } from '@/lib/format'

export const Route = createFileRoute('/m/')({
  component: MobileHome,
})

/** P05 home: BASTs waiting for the employee's signature first, then what they hold (FR-ESS-01, FR-ESS-02). */
function MobileHome() {
  const { t } = useTranslation()
  const errorMessage = useErrorMessage()
  const { data: me } = useMe()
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

      {assets && (
        <Link to="/m/assets" className="flex min-h-11 flex-col gap-1 rounded border p-3 active:bg-slate-50">
          <span className="font-medium">{t('self.holding', { count: assets.length })}</span>
          {overdue > 0 && <span className="text-sm font-medium text-red-700">{t('self.overdueCount', { count: overdue })}</span>}
        </Link>
      )}
    </section>
  )
}
