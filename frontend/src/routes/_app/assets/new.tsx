import { createFileRoute } from '@tanstack/react-router'
import { useTranslation } from 'react-i18next'
import { AssetForm } from '@/components/asset-form'

/** P06 Add asset. */
export const Route = createFileRoute('/_app/assets/new')({
  component: NewAssetPage,
})

function NewAssetPage() {
  const { t } = useTranslation()
  return (
    <section className="p-6">
      <h1 className="mb-4 text-xl font-semibold">{t('pages.assetNew')}</h1>
      <AssetForm />
    </section>
  )
}
