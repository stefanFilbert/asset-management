import { createFileRoute } from '@tanstack/react-router'
import { useTranslation } from 'react-i18next'
import { useErrorMessage } from '@/api/errors'
import { useListMyAssets } from '@/api/generated'
import { MyAssetCard } from '@/features/self-service/my-asset-card'

export const Route = createFileRoute('/m/assets/')({
  component: MyAssetsPage,
})

/** P05 My assets: what the employee holds, since when, and the BAST status (FR-ESS-01). */
function MyAssetsPage() {
  const { t } = useTranslation()
  const errorMessage = useErrorMessage()
  const { data: assets, isPending, isError, error } = useListMyAssets()
  return (
    <section className="flex flex-col gap-4 p-4">
      <h1 className="text-xl font-semibold">{t('pages.mAssets')}</h1>
      {isPending && <p className="text-slate-500">{t('common.loading')}</p>}
      {isError && <p role="alert" className="text-red-700">{errorMessage(error)}</p>}
      {assets?.length === 0 && <p className="text-slate-500">{t('self.none')}</p>}
      <ul className="flex flex-col gap-2">
        {assets?.map((a) => <li key={a.bastId}><MyAssetCard asset={a} /></li>)}
      </ul>
    </section>
  )
}
