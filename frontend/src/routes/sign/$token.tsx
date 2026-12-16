import { useQueryClient } from '@tanstack/react-query'
import { createFileRoute } from '@tanstack/react-router'
import { useTranslation } from 'react-i18next'
import { useErrorMessage } from '@/api/errors'
import { downloadSigningPdf } from '@/api/files'
import { getGetSigningQueryKey, useGetSigning, useSign } from '@/api/generated'
import { requireUser } from '@/auth/oidc'
import { BastSigning } from '@/features/handover/bast-signing'

/** BAST signing link from email/WhatsApp: SSO first, then back here (FR-AUTH-06, FR-CHK-04, FR-CHK-05). */
export const Route = createFileRoute('/sign/$token')({
  beforeLoad: ({ location }) => requireUser(location.href),
  component: SignPage,
})

function SignPage() {
  const { t } = useTranslation()
  const errorMessage = useErrorMessage()
  const queryClient = useQueryClient()
  const { token } = Route.useParams()
  const { data: doc, isPending, isError, error } = useGetSigning(token, { query: { retry: false } })
  const sign = useSign({
    mutation: { onSuccess: (signed) => queryClient.setQueryData(getGetSigningQueryKey(token), signed) },
  })

  return (
    <main className="mx-auto max-w-2xl p-4 sm:p-6">
      <h1 className="text-xl font-semibold">{t('pages.sign')}</h1>
      {isPending && <p className="mt-4 text-slate-500">{t('common.loading')}</p>}
      {isError && <p role="alert" className="mt-4 text-red-700">{errorMessage(error)}</p>}
      {doc && (
        <BastSigning
          doc={doc}
          onDownload={() => downloadSigningPdf(token, doc.number!)}
          onSign={(data) => sign.mutate({ token, data })}
          signing={sign.isPending}
          signError={sign.isError ? sign.error : null}
        />
      )}
    </main>
  )
}
