import { useTranslation } from 'react-i18next'

/** Stand-in for a page that is not built yet. Delete once the page's feature exists. */
export function Placeholder({ page, title, params }: { page: string; title: string; params?: Record<string, string> }) {
  const { t } = useTranslation()
  return (
    <section className="p-6">
      <h1 className="text-xl font-semibold">{t(`pages.${title}`, params ?? {})}</h1>
      <p className="mt-2 text-sm text-slate-500">{t('placeholder', { page })}</p>
    </section>
  )
}
