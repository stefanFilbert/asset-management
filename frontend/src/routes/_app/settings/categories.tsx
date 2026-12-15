import { useQueryClient } from '@tanstack/react-query'
import { createFileRoute, Link } from '@tanstack/react-router'
import { type ReactNode, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useErrorMessage } from '@/api/errors'
import {
  getListCategoriesQueryKey,
  useCreateCategory,
  useListCategories,
  useUpdateCategory,
  useUpdateCategoryDepreciation,
} from '@/api/generated'
import type { CategoryView, DepreciationRequest } from '@/api/generated/openAPIDefinition.schemas'
import { useScopes } from '@/auth/permissions'

/** P15 (FR-CAT-01…06, 09): IT and company category trees. */
export const Route = createFileRoute('/_app/settings/categories')({
  component: CategoriesPage,
})

const GROUPS = ['IT', 'COMPANY'] as const
type Group = (typeof GROUPS)[number]
type Editing = { mode: 'new'; group: Group; parentId?: number } | { mode: 'edit'; category: CategoryView } | { mode: 'depreciation'; category: CategoryView }

function useGroupAccess() {
  const manage = useScopes('CATEGORY_MANAGE')
  const depreciation = useScopes('CATEGORY_DEPRECIATION_EDIT')
  const has = (scopes: string[], group: Group) => scopes.includes('ALL') || scopes.includes(group)
  return {
    canManage: (group: Group) => has(manage, group),
    canEditDepreciation: (group: Group) => has(manage, group) || has(depreciation, group),
  }
}

function CategoriesPage() {
  const { t } = useTranslation()
  const access = useGroupAccess()
  const [editing, setEditing] = useState<Editing | null>(null)
  const { data: categories, isPending, isError } = useListCategories({ includeInactive: true })
  const children = (parentId?: number, group?: Group) =>
    (categories ?? []).filter((c) => (c.parentId ?? undefined) === parentId && (parentId !== undefined || c.group === group))

  const renderNode = (c: CategoryView, depth: number): ReactNode[] => {
    const group = c.group as Group
    return [
      <tr key={c.id} className={`border-t ${c.active ? '' : 'text-slate-400'}`}>
        <td className="px-3 py-2" style={{ paddingLeft: `${0.75 + depth * 1.5}rem` }}>{c.name}</td>
        <td className="px-3 py-2 font-mono">{c.code}</td>
        <td className="px-3 py-2 font-mono">{c.tagPrefix}</td>
        <td className="px-3 py-2"><DepreciationSummary depreciation={c.depreciation} /></td>
        <td className="px-3 py-2">
          {c.bastRequired == null ? <span className="text-slate-500">{t('categories.inherited')}</span> : c.bastRequired ? t('categories.yes') : t('categories.no')}
        </td>
        <td className="px-3 py-2">{c.active ? t('common.active') : t('common.inactive')}</td>
        <td className="space-x-3 px-3 py-2 text-right whitespace-nowrap">
          <Link to="/settings/categories/$id" params={{ id: String(c.id) }} className="underline">{t('categories.fields')}</Link>
          {access.canManage(group) && c.active && (
            <button type="button" onClick={() => setEditing({ mode: 'new', group, parentId: c.id })} className="underline">{t('categories.addChild')}</button>
          )}
          {access.canManage(group) ? (
            <button type="button" onClick={() => setEditing({ mode: 'edit', category: c })} className="underline">{t('common.edit')}</button>
          ) : access.canEditDepreciation(group) && (
            <button type="button" onClick={() => setEditing({ mode: 'depreciation', category: c })} className="underline">{t('categories.depreciation')}</button>
          )}
        </td>
      </tr>,
      ...children(c.id).flatMap((child) => renderNode(child, depth + 1)),
    ]
  }

  return (
    <section className="p-6">
      <div className="mb-4 flex items-center gap-3">
        <h1 className="text-xl font-semibold">{t('pages.categories')}</h1>
        {GROUPS.filter(access.canManage).map((group) => (
          <button key={group} type="button" onClick={() => setEditing({ mode: 'new', group })} className="rounded bg-slate-900 px-3 py-1.5 text-sm text-white">
            {t('categories.add')} · {t(`categories.${group}`)}
          </button>
        ))}
      </div>

      {editing?.mode === 'depreciation' && <DepreciationForm key={editing.category.id} category={editing.category} onDone={() => setEditing(null)} />}
      {editing && editing.mode !== 'depreciation' && (
        <CategoryForm key={editing.mode === 'edit' ? editing.category.id : `new-${editing.parentId}`} editing={editing} categories={categories ?? []} onDone={() => setEditing(null)} />
      )}

      {isPending && <p className="text-slate-500">{t('common.loading')}</p>}
      {isError && <p className="text-red-700">{t('common.loadError')}</p>}
      {GROUPS.map((group) => (
        <div key={group} className="mb-6">
          <h2 className="mb-2 font-medium">{t(`categories.${group}`)}</h2>
          <div className="overflow-x-auto rounded border bg-white">
            <table className="w-full text-left text-sm">
              <thead className="bg-slate-100">
                <tr>
                  {(['name', 'code', 'tagPrefix', 'depreciation', 'bast', 'status'] as const).map((col) => (
                    <th key={col} scope="col" className="px-3 py-2 font-medium">
                      {col === 'name' ? t('common.name') : col === 'status' ? t('departments.status') : t(`categories.${col}`)}
                    </th>
                  ))}
                  <th scope="col"><span className="sr-only">{t('common.edit')}</span></th>
                </tr>
              </thead>
              <tbody>
                {categories && children(undefined, group).length === 0 && (
                  <tr><td colSpan={7} className="px-3 py-6 text-center text-slate-500">{t('common.empty')}</td></tr>
                )}
                {children(undefined, group).flatMap((c) => renderNode(c, 0))}
              </tbody>
            </table>
          </div>
        </div>
      ))}
    </section>
  )
}

function DepreciationSummary({ depreciation }: { depreciation?: DepreciationRequest }) {
  const { t } = useTranslation()
  if (!depreciation?.method) return <span className="text-slate-500">{t('categories.inherited')}</span>
  const life = depreciation.taxGroup
    ? t('categories.taxGroupN', { n: depreciation.taxGroup, years: [4, 8, 16, 20][depreciation.taxGroup - 1] })
    : depreciation.usefulLifeMonths && t('categories.months', { n: depreciation.usefulLifeMonths })
  return <>{t(`categories.${depreciation.method}`)}{life && ` · ${life}`}</>
}

/** Method, then either a tax group or a custom useful life; an empty method means "inherit". */
function DepreciationFields({ value, onChange }: { value: DepreciationRequest; onChange: (d: DepreciationRequest) => void }) {
  const { t } = useTranslation()
  const depreciates = value.method === 'STRAIGHT_LINE' || value.method === 'DECLINING_BALANCE'
  return (
    <>
      <label className="flex flex-col gap-1 text-sm">
        {t('categories.method')}
        <select
          value={value.method ?? ''}
          onChange={(e) => {
            const method = (e.target.value || undefined) as DepreciationRequest['method']
            onChange(method === 'STRAIGHT_LINE' || method === 'DECLINING_BALANCE' ? { method, taxGroup: value.taxGroup ?? 1 } : { method })
          }}
          className="rounded border px-2 py-1.5"
        >
          <option value="">{t('categories.inherit')}</option>
          {(['STRAIGHT_LINE', 'DECLINING_BALANCE', 'NONE'] as const).map((m) => <option key={m} value={m}>{t(`categories.${m}`)}</option>)}
        </select>
      </label>
      {depreciates && (
        <label className="flex flex-col gap-1 text-sm">
          {t('categories.taxGroup')}
          <select
            value={value.taxGroup ?? ''}
            onChange={(e) => onChange(e.target.value ? { method: value.method, taxGroup: Number(e.target.value) } : { method: value.method, usefulLifeMonths: 12 })}
            className="rounded border px-2 py-1.5"
          >
            {[1, 2, 3, 4].map((n) => <option key={n} value={n}>{t('categories.taxGroupN', { n, years: [4, 8, 16, 20][n - 1] })}</option>)}
            <option value="">{t('categories.custom')}</option>
          </select>
        </label>
      )}
      {depreciates && !value.taxGroup && (
        <label className="flex flex-col gap-1 text-sm">
          {t('categories.usefulLife')}
          <input
            type="number"
            min={1}
            max={600}
            required
            value={value.usefulLifeMonths ?? ''}
            onChange={(e) => onChange({ method: value.method, usefulLifeMonths: e.target.value ? Number(e.target.value) : undefined })}
            className="rounded border px-2 py-1.5"
          />
        </label>
      )}
    </>
  )
}

function useSaveOptions(onDone: () => void) {
  const queryClient = useQueryClient()
  return {
    mutation: {
      onSuccess: () => {
        void queryClient.invalidateQueries({ queryKey: getListCategoriesQueryKey() })
        onDone()
      },
    },
  }
}

function CategoryForm({ editing, categories, onDone }: { editing: Exclude<Editing, { mode: 'depreciation' }>; categories: CategoryView[]; onDone: () => void }) {
  const { t } = useTranslation()
  const errorMessage = useErrorMessage()
  const existing = editing.mode === 'edit' ? editing.category : undefined
  const group = (existing?.group ?? (editing.mode === 'new' ? editing.group : 'IT')) as Group
  const [form, setForm] = useState({
    code: existing?.code ?? '',
    name: existing?.name ?? '',
    parentId: existing?.parentId ?? (editing.mode === 'new' ? editing.parentId : undefined),
    tagPrefix: existing?.tagPrefix ?? '',
    description: existing?.description ?? '',
    depreciation: (existing?.depreciation ?? {}) as DepreciationRequest,
    bastRequired: existing?.bastRequired,
    active: existing?.active ?? true,
  })
  const set = (patch: Partial<typeof form>) => setForm({ ...form, ...patch })
  const options = useSaveOptions(onDone)
  const create = useCreateCategory(options)
  const update = useUpdateCategory(options)
  const error = create.error ?? update.error

  return (
    <form
      className="mb-4 grid grid-cols-2 gap-3 rounded border bg-white p-4 lg:grid-cols-4"
      onSubmit={(e) => {
        e.preventDefault()
        const fields = {
          code: form.code,
          name: form.name,
          parentId: form.parentId,
          tagPrefix: form.tagPrefix,
          description: form.description || undefined,
          depreciation: form.depreciation,
          bastRequired: form.bastRequired,
        }
        if (existing) update.mutate({ id: existing.id!, data: { fields, active: form.active } })
        else create.mutate({ data: { group, fields } })
      }}
    >
      <p className="col-span-full text-sm font-medium">{t(`categories.${group}`)}</p>
      <label className="flex flex-col gap-1 text-sm">
        {t('common.name')}
        <input required maxLength={120} value={form.name} onChange={(e) => set({ name: e.target.value })} className="rounded border px-2 py-1.5" />
      </label>
      <label className="flex flex-col gap-1 text-sm">
        {t('categories.code')}
        <input required maxLength={20} value={form.code} onChange={(e) => set({ code: e.target.value })} className="rounded border px-2 py-1.5" />
      </label>
      <label className="flex flex-col gap-1 text-sm">
        {t('categories.tagPrefix')}
        <input
          required
          maxLength={16}
          pattern="[A-Z0-9]+(-[A-Z0-9]+)*"
          placeholder="AST-IT"
          value={form.tagPrefix}
          onChange={(e) => set({ tagPrefix: e.target.value.toUpperCase() })}
          className="rounded border px-2 py-1.5 font-mono"
        />
      </label>
      <label className="flex flex-col gap-1 text-sm">
        {t('categories.parent')}
        <select value={form.parentId ?? ''} onChange={(e) => set({ parentId: e.target.value ? Number(e.target.value) : undefined })} className="rounded border px-2 py-1.5">
          <option value="">{t('categories.none')}</option>
          {categories.filter((c) => c.group === group && c.active && c.id !== existing?.id).map((c) => <option key={c.id} value={c.id}>{c.name}</option>)}
        </select>
      </label>
      <DepreciationFields value={form.depreciation} onChange={(depreciation) => set({ depreciation })} />
      <label className="flex flex-col gap-1 text-sm">
        {t('categories.bast')}
        <select
          value={form.bastRequired == null ? '' : String(form.bastRequired)}
          onChange={(e) => set({ bastRequired: e.target.value === '' ? undefined : e.target.value === 'true' })}
          className="rounded border px-2 py-1.5"
        >
          <option value="">{t('categories.inherit')}</option>
          <option value="true">{t('categories.yes')}</option>
          <option value="false">{t('categories.no')}</option>
        </select>
      </label>
      {existing && (
        <label className="flex items-center gap-2 self-end text-sm">
          <input type="checkbox" checked={form.active} onChange={(e) => set({ active: e.target.checked })} />
          {t('common.active')}
        </label>
      )}
      <label className="col-span-full flex flex-col gap-1 text-sm">
        {t('categories.description')}
        <textarea maxLength={2000} rows={2} value={form.description} onChange={(e) => set({ description: e.target.value })} className="rounded border px-2 py-1.5" />
      </label>
      <div className="col-span-full flex items-center gap-2">
        <button type="submit" disabled={create.isPending || update.isPending} className="rounded bg-slate-900 px-4 py-1.5 text-sm text-white">{t('common.save')}</button>
        <button type="button" onClick={onDone} className="rounded border px-4 py-1.5 text-sm">{t('common.cancel')}</button>
        {error != null && <span role="alert" className="text-sm text-red-700">{errorMessage(error)}</span>}
      </div>
    </form>
  )
}

function DepreciationForm({ category, onDone }: { category: CategoryView; onDone: () => void }) {
  const { t } = useTranslation()
  const errorMessage = useErrorMessage()
  const [depreciation, setDepreciation] = useState<DepreciationRequest>(category.depreciation ?? {})
  const save = useUpdateCategoryDepreciation(useSaveOptions(onDone))
  return (
    <form
      className="mb-4 flex flex-wrap items-end gap-3 rounded border bg-white p-4"
      onSubmit={(e) => {
        e.preventDefault()
        save.mutate({ id: category.id!, data: depreciation })
      }}
    >
      <p className="w-full text-sm font-medium">{t('categories.depreciation')} · {category.name}</p>
      <DepreciationFields value={depreciation} onChange={setDepreciation} />
      <button type="submit" disabled={save.isPending} className="rounded bg-slate-900 px-4 py-1.5 text-sm text-white">{t('common.save')}</button>
      <button type="button" onClick={onDone} className="rounded border px-4 py-1.5 text-sm">{t('common.cancel')}</button>
      {save.isError && <span role="alert" className="text-sm text-red-700">{errorMessage(save.error)}</span>}
    </form>
  )
}
