import { useQueryClient } from '@tanstack/react-query'
import { createFileRoute } from '@tanstack/react-router'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useErrorMessage } from '@/api/errors'
import { downloadImportTemplate, downloadLabels } from '@/api/files'
import { getGetImportQueryKey, getListImportsQueryKey, useGetImport, useImportAssets, useListCategories, useListImports } from '@/api/generated'
import type { ImportResult } from '@/api/generated/openAPIDefinition.schemas'
import { useCan, useScopes } from '@/auth/permissions'
import { Pager } from '@/components/pager'
import { formatDateTime } from '@/lib/format'
import { treeOrder } from '@/lib/tree'

type Mode = 'ALL_OR_NOTHING' | 'VALID_ROWS'

/** The label API takes at most this many tags per PDF. */
const LABEL_CHUNK = 500

/** P06 Import (FR-ADD-10, FR-QR-03): template, dry run, import, then labels for the new assets. Also the go-live migration. */
export const Route = createFileRoute('/_app/assets/import')({
  component: ImportPage,
})

function ImportPage() {
  const { t } = useTranslation()
  const errorMessage = useErrorMessage()
  const queryClient = useQueryClient()
  const scopes = useScopes('ASSET_IMPORT')
  const { data: allCategories = [] } = useListCategories()
  const categories = allCategories.filter((c) => scopes.includes('ALL') || scopes.includes(c.group ?? ''))
  const [categoryId, setCategoryId] = useState('')
  const [file, setFile] = useState<File>()
  const [mode, setMode] = useState<Mode>('ALL_OR_NOTHING')
  const [shownId, setShownId] = useState<number>()
  const [error, setError] = useState<unknown>(null)
  const [page, setPage] = useState(0)
  const [size, setSize] = useState(10)
  const upload = useImportAssets()
  const { data: history } = useListImports({ page, size })
  const { data: shown } = useGetImport(shownId ?? 0, { query: { enabled: shownId != null } })

  const category = categories.find((c) => String(c.id) === categoryId)
  const template = () => {
    setError(null)
    if (category) downloadImportTemplate(category.id!, category.code!).catch(setError)
  }
  const run = (dryRun: boolean) => {
    if (!category || !file) return
    setError(null)
    upload.mutate(
      { params: { categoryId: category.id!, mode, dryRun }, data: { file } },
      {
        onSuccess: (result) => {
          queryClient.setQueryData(getGetImportQueryKey(result.batch!.id!), result)
          setShownId(result.batch!.id)
          void queryClient.invalidateQueries({ queryKey: getListImportsQueryKey() })
          if (!dryRun) void queryClient.invalidateQueries({ predicate: (q) => String(q.queryKey[0]).startsWith('/api/v1/assets') })
        },
        onError: setError,
      },
    )
  }

  return (
    <section className="max-w-5xl p-6">
      <h1 className="mb-1 text-xl font-semibold">{t('pages.assetImport')}</h1>
      <p className="mb-4 text-sm text-slate-600">{t('imports.intro')}</p>

      <form
        aria-label={t('imports.form')}
        className="mb-6 grid gap-4 rounded border p-4 md:grid-cols-2"
        onSubmit={(e) => {
          e.preventDefault()
          run(false)
        }}
      >
        <div className="flex flex-col gap-1 text-sm">
          <label htmlFor="import-category">{t('assets.category')}</label>
          <select
            id="import-category"
            required
            aria-describedby="import-category-hint"
            value={categoryId}
            onChange={(e) => setCategoryId(e.target.value)}
            className="rounded border px-2 py-1.5 whitespace-pre"
          >
            <option value="" />
            {(['IT', 'COMPANY'] as const).map((group) => {
              const inGroup = categories.filter((c) => c.group === group)
              return inGroup.length === 0 ? null : (
                <optgroup key={group} label={t(`assets.${group}`)}>
                  {treeOrder(inGroup).map(({ item, depth }) => (
                    <option key={item.id} value={item.id}>{`${'  '.repeat(depth)}${item.name} (${item.code})`}</option>
                  ))}
                </optgroup>
              )
            })}
          </select>
          <span id="import-category-hint" className="text-slate-500">{t('imports.categoryHint')}</span>
        </div>
        <div className="flex items-start pt-6">
          <button type="button" disabled={!category} onClick={template} className="rounded border px-3 py-1.5 text-sm disabled:opacity-40">
            {t('imports.template')}
          </button>
        </div>

        <div className="flex flex-col gap-1 text-sm">
          <label htmlFor="import-file">{t('imports.file')}</label>
          <input
            id="import-file"
            required
            type="file"
            aria-describedby="import-file-hint"
            accept=".xlsx,.xls,.csv"
            onChange={(e) => setFile(e.target.files?.[0])}
            className="rounded border px-2 py-1.5"
          />
          <span id="import-file-hint" className="text-slate-500">{t('imports.fileHint')}</span>
        </div>
        <fieldset className="flex flex-col gap-1 text-sm">
          <legend className="mb-1">{t('imports.mode')}</legend>
          {(['ALL_OR_NOTHING', 'VALID_ROWS'] as const).map((m) => (
            <label key={m} className="flex items-center gap-2">
              <input type="radio" name="mode" value={m} checked={mode === m} onChange={() => setMode(m)} />
              {t(`imports.modes.${m}`)}
            </label>
          ))}
        </fieldset>

        <div className="flex gap-2 md:col-span-2">
          <button
            type="button"
            disabled={!category || !file || upload.isPending}
            onClick={() => run(true)}
            className="rounded border px-3 py-1.5 text-sm disabled:opacity-40"
          >
            {t('imports.check')}
          </button>
          <button
            type="submit"
            disabled={!category || !file || upload.isPending}
            className="rounded bg-slate-900 px-3 py-1.5 text-sm text-white disabled:opacity-40"
          >
            {t('imports.run')}
          </button>
          {upload.isPending && <span role="status" className="self-center text-sm text-slate-600">{t('imports.working')}</span>}
        </div>
        {error != null && <p role="alert" className="text-sm text-red-700 md:col-span-2">{errorMessage(error)}</p>}
      </form>

      {shown && <Report result={shown} />}

      <h2 className="mt-8 mb-2 font-semibold">{t('imports.history')}</h2>
      {history?.items?.length ? (
        <>
          <table className="w-full text-left text-sm">
            <thead className="border-b text-slate-600">
              <tr>
                <th className="py-2 pr-3 font-medium">{t('imports.when')}</th>
                <th className="py-2 pr-3 font-medium">{t('imports.file')}</th>
                <th className="py-2 pr-3 font-medium">{t('assets.category')}</th>
                <th className="py-2 pr-3 font-medium">{t('assets.status')}</th>
                <th className="py-2 pr-3 font-medium">{t('imports.rows')}</th>
                <th className="py-2 pr-3 font-medium">{t('imports.by')}</th>
                <th />
              </tr>
            </thead>
            <tbody>
              {history.items.map((b) => (
                <tr key={b.id} className={`border-b ${b.id === shownId ? 'bg-slate-50' : ''}`}>
                  <td className="py-2 pr-3 whitespace-nowrap">{formatDateTime(b.createdAt!)}</td>
                  <td className="py-2 pr-3 break-all">{b.fileName}</td>
                  <td className="py-2 pr-3">{b.categoryName}</td>
                  <td className="py-2 pr-3">{t(`imports.status.${b.status}`)}</td>
                  <td className="py-2 pr-3">{t('imports.validOfTotal', { valid: b.validRows, total: b.totalRows })}</td>
                  <td className="py-2 pr-3">{b.createdBy}</td>
                  <td className="py-2 text-right">
                    <button type="button" onClick={() => setShownId(b.id)} className="underline" aria-label={t('imports.showOne', { file: b.fileName })}>
                      {t('imports.show')}
                    </button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
          <Pager page={page} size={size} total={history.total ?? 0} onPage={setPage} onSize={setSize} />
        </>
      ) : (
        <p className="text-sm text-slate-600">{t('imports.noHistory')}</p>
      )}
    </section>
  )
}

/** The outcome of one import or dry run: a summary, labels for what was created, and the errors per row. */
function Report({ result }: { result: ImportResult }) {
  const { t } = useTranslation()
  const errorMessage = useErrorMessage()
  const can = useCan()
  const [labelError, setLabelError] = useState<unknown>(null)
  const batch = result.batch!
  const errors = result.errors ?? []
  const tags = result.tags ?? []
  const chunks = Array.from({ length: Math.ceil(tags.length / LABEL_CHUNK) }, (_, i) => tags.slice(i * LABEL_CHUNK, (i + 1) * LABEL_CHUNK))

  return (
    <section aria-labelledby="import-report" className="rounded border p-4">
      <h2 id="import-report" className="font-semibold">{t('imports.report', { file: batch.fileName })}</h2>
      <p className="mt-1 text-sm">
        {t(`imports.summary.${batch.status}`, { valid: batch.validRows, total: batch.totalRows, errors: batch.errorCount })}
      </p>

      {tags.length > 0 && (
        <div className="mt-3 flex flex-wrap items-center gap-2 text-sm">
          <span>{t('imports.tags', { first: tags[0], last: tags[tags.length - 1] })}</span>
          {can('LABEL_PRINT') &&
            chunks.map((chunk, i) => (
              <button
                key={chunk[0]}
                type="button"
                onClick={() => {
                  setLabelError(null)
                  downloadLabels(chunk).catch(setLabelError)
                }}
                className="rounded border px-3 py-1.5"
              >
                {chunks.length === 1
                  ? t('assets.printLabels', { n: chunk.length })
                  : t('imports.labelsPart', { from: i * LABEL_CHUNK + 1, to: i * LABEL_CHUNK + chunk.length })}
              </button>
            ))}
        </div>
      )}
      {labelError != null && <p role="alert" className="mt-2 text-sm text-red-700">{errorMessage(labelError)}</p>}

      {errors.length > 0 && (
        <table className="mt-4 w-full text-left text-sm">
          <caption className="mb-1 text-left text-slate-600">{t('imports.errorsCaption')}</caption>
          <thead className="border-b text-slate-600">
            <tr>
              <th className="py-1.5 pr-3 font-medium">{t('imports.row')}</th>
              <th className="py-1.5 pr-3 font-medium">{t('imports.column')}</th>
              <th className="py-1.5 font-medium">{t('imports.problem')}</th>
            </tr>
          </thead>
          <tbody>
            {errors.map((e, i) => (
              <tr key={i} className="border-b align-top">
                <td className="py-1.5 pr-3">{e.row}</td>
                <td className="py-1.5 pr-3 font-mono text-xs">{e.column ?? '—'}</td>
                <td className="py-1.5">{t(`imports.errors.${e.code}`, { defaultValue: e.detail })}</td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
      {(batch.errorCount ?? 0) > errors.length && (
        <p className="mt-2 text-sm text-slate-600">{t('imports.moreErrors', { shown: errors.length, total: batch.errorCount })}</p>
      )}
    </section>
  )
}
