import { useQueryClient } from '@tanstack/react-query'
import { createFileRoute } from '@tanstack/react-router'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useErrorMessage } from '@/api/errors'
import {
  getListDepartmentsQueryKey,
  useCreateDepartment,
  useListDepartments,
  useListLocations,
  useUpdateDepartment,
  useUpdateDepartmentCostCentre,
} from '@/api/generated'
import type { DepartmentView } from '@/api/generated/openAPIDefinition.schemas'
import { useCan } from '@/auth/permissions'
import { EmployeePicker } from '@/components/employee-picker'

/** P16 (FR-DEP-01/02/04/07). Admin edits everything; Finance only the cost centre. */
export const Route = createFileRoute('/_app/settings/departments')({
  component: DepartmentsPage,
})

function DepartmentsPage() {
  const { t } = useTranslation()
  const can = useCan()
  const canManage = can('DEPARTMENT_MANAGE')
  const [editing, setEditing] = useState<DepartmentView | 'new' | null>(null)
  const { data: departments, isPending, isError } = useListDepartments({ includeInactive: true })
  const { data: locations } = useListLocations({ includeInactive: true })
  const name = (id?: number) => departments?.find((d) => d.id === id)?.name
  const siteNames = (ids?: number[]) => ids?.map((id) => locations?.find((l) => l.id === id)?.name).join(', ')

  return (
    <section className="p-6">
      <div className="mb-4 flex items-center gap-3">
        <h1 className="text-xl font-semibold">{t('pages.departments')}</h1>
        {canManage && (
          <button type="button" onClick={() => setEditing('new')} className="rounded bg-slate-900 px-3 py-1.5 text-sm text-white">
            {t('departments.add')}
          </button>
        )}
      </div>

      {editing && canManage && (
        <DepartmentForm key={editing === 'new' ? 'new' : editing.id} department={editing === 'new' ? null : editing} departments={departments ?? []} onDone={() => setEditing(null)} />
      )}
      {editing && editing !== 'new' && !canManage && <CostCentreForm key={editing.id} department={editing} onDone={() => setEditing(null)} />}

      <div className="overflow-x-auto rounded border bg-white">
        <table className="w-full text-left text-sm">
          <thead className="bg-slate-100">
            <tr>
              {(['code', 'name', 'parent', 'head', 'backup', 'costCentre', 'sites', 'status'] as const).map((col) => (
                <th key={col} scope="col" className="px-3 py-2 font-medium">{col === 'name' ? t('common.name') : t(`departments.${col}`)}</th>
              ))}
              <th scope="col"><span className="sr-only">{t('common.edit')}</span></th>
            </tr>
          </thead>
          <tbody>
            {isPending && <tr><td colSpan={9} className="px-3 py-6 text-center text-slate-500">{t('common.loading')}</td></tr>}
            {isError && <tr><td colSpan={9} className="px-3 py-6 text-center text-red-700">{t('common.loadError')}</td></tr>}
            {departments?.length === 0 && <tr><td colSpan={9} className="px-3 py-6 text-center text-slate-500">{t('common.empty')}</td></tr>}
            {departments?.map((d) => (
              <tr key={d.id} className={`border-t ${d.active ? '' : 'text-slate-400'}`}>
                <td className="px-3 py-2 font-mono">{d.code}</td>
                <td className="px-3 py-2">{d.name}</td>
                <td className="px-3 py-2">{name(d.parentId) ?? t('departments.none')}</td>
                <td className="px-3 py-2">
                  {d.headName ?? t('departments.none')}
                  {d.headAway && <span className="ml-2 rounded bg-amber-100 px-1.5 text-xs text-amber-900">{t('departments.away')}</span>}
                </td>
                <td className="px-3 py-2">{d.backupApproverName ?? t('departments.none')}</td>
                <td className="px-3 py-2 font-mono">{d.costCentre}</td>
                <td className="px-3 py-2">{siteNames(d.siteIds)}</td>
                <td className="px-3 py-2">{d.active ? t('common.active') : t('common.inactive')}</td>
                <td className="px-3 py-2 text-right">
                  <button type="button" onClick={() => setEditing(d)} className="underline">{t('common.edit')}</button>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </section>
  )
}

function useSaveOptions(onDone: () => void) {
  const queryClient = useQueryClient()
  return {
    mutation: {
      onSuccess: () => {
        void queryClient.invalidateQueries({ queryKey: getListDepartmentsQueryKey() })
        onDone()
      },
    },
  }
}

function DepartmentForm({ department, departments, onDone }: { department: DepartmentView | null; departments: DepartmentView[]; onDone: () => void }) {
  const { t } = useTranslation()
  const errorMessage = useErrorMessage()
  const { data: locations } = useListLocations()
  const sites = locations?.filter((l) => l.kind === 'SITE') ?? []
  const [form, setForm] = useState({
    code: department?.code ?? '',
    name: department?.name ?? '',
    parentId: department?.parentId,
    head: department?.headEmployeeId ? { id: department.headEmployeeId, name: department.headName ?? '' } : undefined,
    backup: department?.backupApproverId ? { id: department.backupApproverId, name: department.backupApproverName ?? '' } : undefined,
    headAway: department?.headAway ?? false,
    costCentre: department?.costCentre ?? '',
    siteIds: department?.siteIds ?? [],
    active: department?.active ?? true,
  })
  const set = (patch: Partial<typeof form>) => setForm({ ...form, ...patch })
  const options = useSaveOptions(onDone)
  const create = useCreateDepartment(options)
  const update = useUpdateDepartment(options)
  const error = create.error ?? update.error

  return (
    <form
      className="mb-4 grid grid-cols-2 gap-3 rounded border bg-white p-4 lg:grid-cols-4"
      onSubmit={(e) => {
        e.preventDefault()
        const data = {
          code: form.code,
          name: form.name,
          parentId: form.parentId,
          headEmployeeId: form.head?.id,
          backupApproverId: form.backup?.id,
          headAway: form.headAway,
          costCentre: form.costCentre || undefined,
          siteIds: form.siteIds,
          active: form.active,
        }
        if (department) update.mutate({ id: department.id!, data })
        else create.mutate({ data })
      }}
    >
      <label className="flex flex-col gap-1 text-sm">
        {t('departments.code')}
        <input required maxLength={20} value={form.code} onChange={(e) => set({ code: e.target.value })} className="rounded border px-2 py-1.5" />
      </label>
      <label className="flex flex-col gap-1 text-sm">
        {t('common.name')}
        <input required maxLength={120} value={form.name} onChange={(e) => set({ name: e.target.value })} className="rounded border px-2 py-1.5" />
      </label>
      <label className="flex flex-col gap-1 text-sm">
        {t('departments.parent')}
        <select value={form.parentId ?? ''} onChange={(e) => set({ parentId: e.target.value ? Number(e.target.value) : undefined })} className="rounded border px-2 py-1.5">
          <option value="">{t('departments.none')}</option>
          {departments.filter((d) => d.active && d.id !== department?.id).map((d) => <option key={d.id} value={d.id}>{d.name}</option>)}
        </select>
      </label>
      <label className="flex flex-col gap-1 text-sm">
        {t('departments.costCentre')}
        <input maxLength={32} value={form.costCentre} onChange={(e) => set({ costCentre: e.target.value })} className="rounded border px-2 py-1.5" />
      </label>
      <EmployeePicker label={t('departments.head')} value={form.head} onChange={(head) => set({ head })} />
      <EmployeePicker label={t('departments.backup')} value={form.backup} onChange={(backup) => set({ backup })} />
      <label className="flex items-center gap-2 self-end text-sm">
        <input type="checkbox" checked={form.headAway} onChange={(e) => set({ headAway: e.target.checked })} />
        {t('departments.headAway')}
      </label>
      {department && (
        <label className="flex items-center gap-2 self-end text-sm">
          <input type="checkbox" checked={form.active} onChange={(e) => set({ active: e.target.checked })} />
          {t('common.active')}
        </label>
      )}
      <fieldset className="col-span-full">
        <legend className="mb-1 text-sm">{t('departments.sites')}</legend>
        <div className="flex flex-wrap gap-4">
          {sites.map((s) => (
            <label key={s.id} className="flex items-center gap-2 text-sm">
              <input
                type="checkbox"
                checked={form.siteIds.includes(s.id!)}
                onChange={(e) => set({ siteIds: e.target.checked ? [...form.siteIds, s.id!] : form.siteIds.filter((id) => id !== s.id) })}
              />
              {s.name}
            </label>
          ))}
        </div>
      </fieldset>
      <div className="col-span-full flex items-center gap-2">
        <button type="submit" disabled={create.isPending || update.isPending} className="rounded bg-slate-900 px-4 py-1.5 text-sm text-white">{t('common.save')}</button>
        <button type="button" onClick={onDone} className="rounded border px-4 py-1.5 text-sm">{t('common.cancel')}</button>
        {error != null && <span role="alert" className="text-sm text-red-700">{errorMessage(error)}</span>}
      </div>
    </form>
  )
}

function CostCentreForm({ department, onDone }: { department: DepartmentView; onDone: () => void }) {
  const { t } = useTranslation()
  const errorMessage = useErrorMessage()
  const [costCentre, setCostCentre] = useState(department.costCentre ?? '')
  const save = useUpdateDepartmentCostCentre(useSaveOptions(onDone))
  return (
    <form
      className="mb-4 flex items-end gap-2 rounded border bg-white p-4"
      onSubmit={(e) => {
        e.preventDefault()
        save.mutate({ id: department.id!, data: { costCentre: costCentre || undefined } })
      }}
    >
      <label className="flex flex-col gap-1 text-sm">
        {t('departments.costCentre')} · {department.name}
        <input autoFocus maxLength={32} value={costCentre} onChange={(e) => setCostCentre(e.target.value)} className="rounded border px-2 py-1.5" />
      </label>
      <button type="submit" disabled={save.isPending} className="rounded bg-slate-900 px-4 py-1.5 text-sm text-white">{t('common.save')}</button>
      <button type="button" onClick={onDone} className="rounded border px-4 py-1.5 text-sm">{t('common.cancel')}</button>
      {save.isError && <span role="alert" className="text-sm text-red-700">{errorMessage(save.error)}</span>}
    </form>
  )
}
