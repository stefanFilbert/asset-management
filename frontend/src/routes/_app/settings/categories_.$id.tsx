import { useQueryClient } from '@tanstack/react-query'
import { createFileRoute, Link } from '@tanstack/react-router'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useErrorMessage } from '@/api/errors'
import { getGetCategoryQueryKey, useGetCategory, useReplaceCategoryFields } from '@/api/generated'
import type { CategoryDetail, FieldRequest } from '@/api/generated/openAPIDefinition.schemas'
import { useScopes } from '@/auth/permissions'
import { fieldKeyFromLabel } from '@/lib/field-key'

/** P15 detail: effective defaults and custom fields of one category (FR-CAT-02, FR-CAT-04). */
export const Route = createFileRoute('/_app/settings/categories_/$id')({
  component: CategoryDetailPage,
})

const TYPES = ['TEXT', 'NUMBER', 'DATE', 'DROPDOWN', 'BOOLEAN', 'ENCRYPTED_TEXT'] as const

function CategoryDetailPage() {
  const { t } = useTranslation()
  const id = Number(Route.useParams().id)
  const { data, isPending, isError } = useGetCategory(id)
  const scopes = useScopes('CATEGORY_MANAGE')

  if (isPending) return <p className="p-6 text-slate-500">{t('common.loading')}</p>
  if (isError || !data.category) return <p className="p-6 text-red-700">{t('common.loadError')}</p>

  const { category } = data
  const canManage = scopes.includes('ALL') || scopes.includes(category.group ?? '')
  const inherited = data.fields?.filter((f) => f.categoryId !== id) ?? []
  const dep = data.effectiveDepreciation

  return (
    <section className="p-6">
      <Link to="/settings/categories" className="text-sm underline">{t('categoryDetail.back')}</Link>
      <h1 className="mt-2 text-xl font-semibold">
        {category.name} <span className="font-mono text-base text-slate-500">{category.code} · {category.tagPrefix}</span>
      </h1>

      <dl className="mt-4 grid max-w-xl grid-cols-2 gap-x-6 gap-y-1 rounded border bg-white p-4 text-sm">
        <dt className="col-span-2 mb-1 font-medium">{t('categoryDetail.effective')}</dt>
        <dt className="text-slate-500">{t('categories.method')}</dt>
        <dd>{dep?.method && t(`categories.${dep.method}`)}</dd>
        <dt className="text-slate-500">{t('categories.usefulLife')}</dt>
        <dd>{data.effectiveUsefulLifeMonths ?? t('categories.none')}</dd>
        <dt className="text-slate-500">{t('categories.bast')}</dt>
        <dd>{data.effectiveBastRequired ? t('categories.yes') : t('categories.no')}</dd>
      </dl>

      {inherited.length > 0 && (
        <>
          <h2 className="mt-6 mb-2 font-medium">{t('categoryDetail.inheritedFields')}</h2>
          <ul className="max-w-xl rounded border bg-white text-sm">
            {inherited.map((f) => (
              <li key={f.key} className="flex gap-3 border-t px-3 py-2 first:border-t-0">
                <span>{f.label}</span>
                <span className="font-mono text-slate-500">{f.key}</span>
                <span className="ml-auto text-slate-500">{t(`categoryDetail.types.${f.type}`)}{f.required && ` · ${t('categoryDetail.required')}`}</span>
              </li>
            ))}
          </ul>
        </>
      )}

      <h2 className="mt-6 mb-2 font-medium">{t('categoryDetail.ownFields')}</h2>
      <FieldsEditor key={id} categoryId={id} detail={data} readOnly={!canManage} />
    </section>
  )
}

type Row = FieldRequest & { optionsText: string; keyTouched: boolean }

function FieldsEditor({ categoryId, detail, readOnly }: { categoryId: number; detail: CategoryDetail; readOnly: boolean }) {
  const { t } = useTranslation()
  const errorMessage = useErrorMessage()
  const queryClient = useQueryClient()
  const [rows, setRows] = useState<Row[]>(
    (detail.fields ?? [])
      .filter((f) => f.categoryId === categoryId)
      .map((f) => ({
        key: f.key ?? '', label: f.label ?? '', type: f.type ?? 'TEXT', required: f.required,
        optionsText: f.options?.join(', ') ?? '', keyTouched: true,
      })),
  )
  const save = useReplaceCategoryFields({
    mutation: { onSuccess: (data) => queryClient.setQueryData(getGetCategoryQueryKey(categoryId), data) },
  })
  const change = (i: number, patch: Partial<Row>) => {
    setRows(rows.map((r, j) => (j === i ? { ...r, ...patch } : r)))
    save.reset()
  }
  const move = (i: number, to: number) => {
    const next = [...rows]
    next.splice(to, 0, next.splice(i, 1)[0])
    setRows(next)
  }

  return (
    <form
      onSubmit={(e) => {
        e.preventDefault()
        save.mutate({
          id: categoryId,
          data: rows.map(({ key, label, type, required, optionsText }) => ({
            key, label, type, required,
            options: type === 'DROPDOWN' ? optionsText.split(',').map((o) => o.trim()).filter(Boolean) : undefined,
          })),
        })
      }}
    >
      {rows.length === 0 && <p className="text-sm text-slate-500">{t('categoryDetail.noFields')}</p>}
      <fieldset disabled={readOnly} className="flex flex-col gap-2">
        {rows.map((row, i) => (
          <div key={i} className="flex flex-wrap items-end gap-2 rounded border bg-white p-3 text-sm">
            <label className="flex flex-col gap-1">
              {t('categoryDetail.label')}
              <input
                required
                maxLength={120}
                value={row.label}
                onChange={(e) => change(i, { label: e.target.value, ...(row.keyTouched ? {} : { key: fieldKeyFromLabel(e.target.value) }) })}
                className="rounded border px-2 py-1.5"
              />
            </label>
            <label className="flex flex-col gap-1">
              {t('categoryDetail.key')}
              <input
                required
                pattern="[a-z][a-z0-9_]{0,39}"
                value={row.key}
                onChange={(e) => change(i, { key: e.target.value, keyTouched: true })}
                className="w-40 rounded border px-2 py-1.5 font-mono"
              />
            </label>
            <label className="flex flex-col gap-1">
              {t('categoryDetail.type')}
              <select value={row.type} onChange={(e) => change(i, { type: e.target.value as Row['type'] })} className="rounded border px-2 py-1.5">
                {TYPES.map((type) => <option key={type} value={type}>{t(`categoryDetail.types.${type}`)}</option>)}
              </select>
            </label>
            {row.type === 'DROPDOWN' && (
              <label className="flex grow flex-col gap-1">
                {t('categoryDetail.options')}
                <input required value={row.optionsText} onChange={(e) => change(i, { optionsText: e.target.value })} className="rounded border px-2 py-1.5" />
              </label>
            )}
            <label className="flex items-center gap-2 pb-2">
              <input type="checkbox" checked={row.required ?? false} onChange={(e) => change(i, { required: e.target.checked })} />
              {t('categoryDetail.required')}
            </label>
            <div className="ml-auto flex gap-2 pb-1.5">
              <button type="button" disabled={i === 0} onClick={() => move(i, i - 1)} className="underline disabled:opacity-30">{t('categoryDetail.up')}</button>
              <button type="button" disabled={i === rows.length - 1} onClick={() => move(i, i + 1)} className="underline disabled:opacity-30">{t('categoryDetail.down')}</button>
              <button type="button" onClick={() => setRows(rows.filter((_, j) => j !== i))} className="text-red-700 underline">{t('categoryDetail.remove')}</button>
            </div>
          </div>
        ))}
      </fieldset>
      {!readOnly && (
        <div className="mt-3 flex items-center gap-2">
          <button
            type="button"
            onClick={() => setRows([...rows, { key: '', label: '', type: 'TEXT', required: false, optionsText: '', keyTouched: false }])}
            className="rounded border px-3 py-1.5 text-sm"
          >
            {t('categoryDetail.addField')}
          </button>
          <button type="submit" disabled={save.isPending} className="rounded bg-slate-900 px-4 py-1.5 text-sm text-white">{t('common.save')}</button>
          <p role="status" className="text-sm">
            {save.isSuccess && <span className="text-green-700">{t('categoryDetail.saved')}</span>}
            {save.isError && <span className="text-red-700">{errorMessage(save.error)}</span>}
          </p>
        </div>
      )}
    </form>
  )
}
