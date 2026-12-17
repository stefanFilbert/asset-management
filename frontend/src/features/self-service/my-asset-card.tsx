import { Link } from '@tanstack/react-router'
import { useTranslation } from 'react-i18next'
import type { MyAssetView } from '@/api/generated/openAPIDefinition.schemas'
import { formatDate, todayIso } from '@/lib/format'
import { BastBadge } from './bast-badge'

/** One held asset in a list: a whole-card link to its detail, big enough to tap one-handed (FR-ESS-05). */
export function MyAssetCard({ asset }: { asset: MyAssetView }) {
  const { t } = useTranslation()
  const overdue = !!asset.dueBack && asset.dueBack < todayIso()
  return (
    <Link
      to="/m/assets/$tag"
      params={{ tag: asset.assetTag! }}
      className="flex flex-col gap-1 rounded border p-3 active:bg-slate-50"
    >
      <span className="flex items-start justify-between gap-2">
        <span className="font-medium break-words">{asset.assetName}</span>
        <BastBadge status={asset.bastStatus} />
      </span>
      <span className="text-sm text-slate-500">{asset.assetTag} · {asset.categoryName}</span>
      <span className="text-sm text-slate-500">
        {asset.since && t('self.since', { date: formatDate(asset.since) })}
        {asset.dueBack && (
          <span className={overdue ? 'font-medium text-red-700' : ''}>
            {' · '}{t(overdue ? 'self.overdue' : 'self.dueBack', { date: formatDate(asset.dueBack) })}
          </span>
        )}
      </span>
    </Link>
  )
}
