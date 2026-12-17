import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useErrorMessage } from '@/api/errors'
import type { SigningView } from '@/api/generated/openAPIDefinition.schemas'
import { SignaturePad } from '@/components/signature-pad'
import { formatDate, formatDateTime } from '@/lib/format'

export type SignBody = { signature?: string; typedName?: string }

/**
 * A BAST as its receiver reads and signs it (FR-CHK-04, FR-CHK-05, FR-ESS-02): the details, the PDF, and a drawn
 * signature or typed name. Used by the emailed link and by self-service; the caller owns the API calls.
 */
export function BastSigning({ doc, onDownload, onSign, signing, signError }: {
  doc: SigningView
  onDownload: () => Promise<void>
  onSign: (body: SignBody) => void
  signing: boolean
  signError: unknown
}) {
  const { t } = useTranslation()
  const errorMessage = useErrorMessage()
  const [method, setMethod] = useState<'DRAW' | 'TYPE'>('DRAW')
  const [drawn, setDrawn] = useState<string>()
  const [typed, setTyped] = useState('')
  const [agreed, setAgreed] = useState(false)
  const [fileError, setFileError] = useState<unknown>(null)

  const b = doc.content!
  const ready = agreed && (method === 'DRAW' ? !!drawn : typed.trim().length > 0)
  const rows: [string, string | undefined][] = [
    [t('sign.number'), doc.number],
    [t('sign.date'), doc.createdAt && formatDate(doc.createdAt)],
    [t('sign.giver'), b.giverName],
    [t('sign.receiver'), b.receiverName],
    [t('sign.asset'), `${b.assetTag} · ${b.assetName}`],
    [t('sign.brandModel'), [b.brand, b.model].filter(Boolean).join(' ') || undefined],
    [t('sign.serial'), b.serial],
    [t('sign.condition'), b.condition && t(`assets.conditions.${b.condition}`)],
    [t('sign.accessories'), b.accessories],
    [t('sign.location'), b.location],
    ...(b.dueBack ? [[t('sign.dueBack'), formatDate(b.dueBack)] as [string, string]] : []),
    [t('sign.notes'), b.notes],
  ]

  return (
    <>
      <dl className="mt-4 grid grid-cols-1 gap-x-4 gap-y-1 rounded border bg-white p-4 text-sm sm:grid-cols-[11rem_1fr]">
        {rows.map(([label, v]) => [
          <dt key={`${label}-t`} className="text-slate-500">{label}</dt>,
          <dd key={`${label}-d`} className="mb-2 sm:mb-0">{v || '—'}</dd>,
        ])}
      </dl>
      <button type="button" onClick={() => onDownload().catch(setFileError)} className="mt-2 min-h-11 text-sm underline">
        {doc.status === 'SIGNED' ? t('sign.downloadSigned') : t('sign.downloadDocument')}
      </button>
      {fileError != null && <p role="alert" className="mt-1 text-sm text-red-700">{errorMessage(fileError)}</p>}

      {doc.status === 'SIGNED' && (
        <p role="status" className="mt-4 rounded bg-green-50 p-3 text-sm text-green-900">
          {t('sign.signed', { at: doc.signedAt && formatDateTime(doc.signedAt) })}
        </p>
      )}
      {doc.status === 'VOID' && <p className="mt-4 rounded bg-slate-100 p-3 text-sm">{t('sign.void')}</p>}
      {doc.status === 'WAITING' && doc.expired && <p className="mt-4 rounded bg-amber-50 p-3 text-sm text-amber-900">{t('sign.expired')}</p>}

      {doc.status === 'WAITING' && !doc.expired && (
        <form
          aria-label={t('pages.sign')}
          className="mt-6 flex flex-col gap-3 text-sm"
          onSubmit={(e) => {
            e.preventDefault()
            if (ready) onSign(method === 'DRAW' ? { signature: drawn } : { typedName: typed.trim() })
          }}
        >
          <p>{t('sign.statement')}</p>
          <fieldset className="flex flex-wrap gap-x-4">
            <legend className="mb-1 font-medium">{t('sign.how')}</legend>
            {(['DRAW', 'TYPE'] as const).map((v) => (
              <label key={v} className="flex min-h-11 items-center gap-2">
                <input type="radio" name="method" checked={method === v} onChange={() => setMethod(v)} />
                {t(`sign.methods.${v}`)}
              </label>
            ))}
          </fieldset>
          {method === 'DRAW' ? (
            <SignaturePad onChange={setDrawn} />
          ) : (
            <label className="flex flex-col gap-1">
              {t('sign.typedName')}
              <input value={typed} maxLength={120} onChange={(e) => setTyped(e.target.value)} autoComplete="name"
                className="max-w-sm rounded border px-2 py-1.5 font-serif text-lg italic" />
            </label>
          )}
          <label className="flex min-h-11 items-start gap-2">
            <input type="checkbox" checked={agreed} onChange={(e) => setAgreed(e.target.checked)} className="mt-0.5" />
            {t('sign.agree')}
          </label>
          {signError != null && <p role="alert" className="text-red-700">{errorMessage(signError)}</p>}
          <div>
            <button type="submit" disabled={!ready || signing} className="min-h-11 rounded bg-slate-900 px-4 py-2 text-white disabled:opacity-50">
              {t('sign.submit')}
            </button>
          </div>
          <p className="text-xs text-slate-500">{t('sign.evidence')}</p>
        </form>
      )}
    </>
  )
}
