import { createFileRoute, Link } from '@tanstack/react-router'
import { useTranslation } from 'react-i18next'
import { useGetAsset } from '@/api/generated'
import { AssetForm } from '@/components/asset-form'

/** P06 Edit asset; saves with If-Match so a parallel change is not overwritten. */
export const Route = createFileRoute('/_app/assets/$tag/edit')({
  component: EditAssetPage,
})

function EditAssetPage() {
  const { t } = useTranslation()
  const { tag } = Route.useParams()
  const { data: asset, isPending, isError } = useGetAsset(tag)
  return (
    <section className="p-6">
      <Link to="/assets/$tag" params={{ tag }} className="text-sm underline">← {tag}</Link>
      <h1 className="mt-2 mb-4 text-xl font-semibold">{t('pages.assetEdit', { tag })}</h1>
      {isPending && <p className="text-slate-500">{t('common.loading')}</p>}
      {isError && <p className="text-red-700">{t('common.loadError')}</p>}
      {asset && <AssetForm key={asset.version} asset={asset} />}
    </section>
  )
}
