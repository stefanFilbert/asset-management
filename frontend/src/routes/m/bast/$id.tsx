import { useQueryClient } from '@tanstack/react-query'
import { createFileRoute } from '@tanstack/react-router'
import { useTranslation } from 'react-i18next'
import { useErrorMessage } from '@/api/errors'
import { downloadMyBast } from '@/api/files'
import { getGetMyHandoverQueryKey, getListMyAssetsQueryKey, useGetMyHandover, useSignMyHandover } from '@/api/generated'
import { BastSigning } from '@/features/handover/bast-signing'

export const Route = createFileRoute('/m/bast/$id')({
  component: MobileSignPage,
})

/** Sign a pending BAST in the app, found through home or My assets instead of the emailed link (FR-ESS-02). */
function MobileSignPage() {
  const { t } = useTranslation()
  const errorMessage = useErrorMessage()
  const queryClient = useQueryClient()
  const id = Number(Route.useParams().id)
  const { data: doc, isPending, isError, error } = useGetMyHandover(id, { query: { retry: false } })
  const sign = useSignMyHandover({
    mutation: {
      onSuccess: (signed) => {
        queryClient.setQueryData(getGetMyHandoverQueryKey(id), signed)
        void queryClient.invalidateQueries({ queryKey: getListMyAssetsQueryKey() })
      },
    },
  })

  return (
    <section className="p-4">
      <h1 className="text-xl font-semibold">{t('pages.sign')}</h1>
      {isPending && <p className="mt-4 text-slate-500">{t('common.loading')}</p>}
      {isError && <p role="alert" className="mt-4 text-red-700">{errorMessage(error)}</p>}
      {doc && (
        <BastSigning
          doc={doc}
          onDownload={() => downloadMyBast(id, doc.number!)}
          onSign={(data) => sign.mutate({ id, data })}
          signing={sign.isPending}
          signError={sign.isError ? sign.error : null}
        />
      )}
    </section>
  )
}
