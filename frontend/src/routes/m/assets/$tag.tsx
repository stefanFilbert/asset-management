import { createFileRoute, Link } from '@tanstack/react-router'
import { useTranslation } from 'react-i18next'
import { useErrorMessage } from '@/api/errors'
import { useGetAsset, useListMyAssets } from '@/api/generated'
import { StatusBadge } from '@/components/status-badge'
import { BastBadge } from '@/features/self-service/bast-badge'
import { formatDate, todayIso } from '@/lib/format'

export const Route = createFileRoute('/m/assets/$tag')({
  component: MobileAssetPage,
})

/**
 * An asset on the phone, also the target of a scanned QR label (/a/$tag). The holder sees since when and the BAST
 * even when their role cannot view assets; anyone else sees what their asset permission allows.
 */
function MobileAssetPage() {
  const { t } = useTranslation()
  const errorMessage = useErrorMessage()
  const { tag } = Route.useParams()
  const myAssets = useListMyAssets()
  const { data: asset, isPending, isError, error } = useGetAsset(tag, { query: { retry: false } })
  const mine = myAssets.data?.find((a) => a.assetTag === tag)

  if (myAssets.isPending || (!mine && isPending)) return <p className="p-4 text-slate-500">{t('common.loading')}</p>
  if (!mine && isError) return <p role="alert" className="p-4 text-red-700">{errorMessage(error)}</p>

  const overdue = !!mine?.dueBack && mine.dueBack < todayIso()
  const condition = asset?.condition ?? mine?.condition
  const rows: [string, string | undefined][] = [
    [t('self.category'), asset?.categoryName ?? mine?.categoryName],
    [t('sign.brandModel'), [asset?.brand ?? mine?.brand, asset?.model ?? mine?.model].filter(Boolean).join(' ') || undefined],
    [t('sign.serial'), asset?.serial ?? mine?.serial],
    [t('sign.condition'), condition && t(`assets.conditions.${condition}`)],
    ...(asset ? [[t('sign.location'), asset.locationName] as [string, string | undefined]] : []),
    ...(asset && !mine ? [[t('self.holder'), asset.holderName] as [string, string | undefined]] : []),
  ]

  return (
    <section className="flex flex-col gap-4 p-4">
      <div>
        <h1 className="text-xl font-semibold break-words">{asset?.name ?? mine?.assetName}</h1>
        <p className="flex items-center gap-2 text-sm text-slate-500">{tag} <StatusBadge status={asset?.status} /></p>
      </div>

      {mine && (
        <div className="flex flex-col gap-2 rounded border p-3 text-sm">
          <p className="font-medium">{mine.since && t('self.heldSince', { date: formatDate(mine.since) })}</p>
          {mine.dueBack && (
            <p className={overdue ? 'font-medium text-red-700' : ''}>
              {t(overdue ? 'self.overdue' : 'self.dueBack', { date: formatDate(mine.dueBack) })}
            </p>
          )}
          {mine.accessories && <p>{t('sign.accessories')}: {mine.accessories}</p>}
          <p className="flex items-center gap-2">{t('assets.bast')} {mine.bastNumber} <BastBadge status={mine.bastStatus} /></p>
          <Link to="/m/bast/$id" params={{ id: String(mine.bastId) }}
            className={mine.bastStatus === 'WAITING'
              ? 'flex min-h-11 items-center justify-center rounded bg-slate-900 px-4 text-white'
              : 'flex min-h-11 items-center underline'}>
            {t(mine.bastStatus === 'WAITING' ? 'self.reviewAndSign' : 'self.viewBast')}
          </Link>
        </div>
      )}

      <dl className="grid grid-cols-[8rem_1fr] gap-x-3 gap-y-2 text-sm">
        {rows.map(([label, v]) => [
          <dt key={`${label}-t`} className="text-slate-500">{label}</dt>,
          <dd key={`${label}-d`} className="break-words">{v || '—'}</dd>,
        ])}
      </dl>
    </section>
  )
}
