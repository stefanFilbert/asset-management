import { keepPreviousData, useQueryClient } from '@tanstack/react-query'
import { createFileRoute } from '@tanstack/react-router'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useErrorMessage } from '@/api/errors'
import {
  getSearchEmployeesQueryKey,
  useCreateEmployee,
  useListDepartments,
  useSearchEmployees,
  useUpdateEmployee,
} from '@/api/generated'
import type { EmployeeRequest, EmployeeView } from '@/api/generated/openAPIDefinition.schemas'
import { Pager } from '@/components/pager'
import { formatDate } from '@/lib/format'

/** Employees: asset holders, signers and approvers. Managed by Admin until the HR sync exists (FR-DEP-03). */
export const Route = createFileRoute('/_app/settings/employees')({
  component: EmployeesPage,
})

function EmployeesPage() {
  const { t } = useTranslation()
  const [q, setQ] = useState('')
  const [query, setQuery] = useState('')
  const [page, setPage] = useState(0)
  const [size, setSize] = useState(25)
  const [editing, setEditing] = useState<EmployeeView | 'new' | null>(null)
  const { data, isPending, isError } = useSearchEmployees(
    { q: query || undefined, page, size },
    { query: { placeholderData: keepPreviousData } },
  )
  const { data: departments } = useListDepartments({ includeInactive: true })
  const departmentName = (id?: number) => departments?.find((d) => d.id === id)?.name ?? t('employees.none')

  return (
    <section className="p-6">
      <div className="mb-4 flex flex-wrap items-center gap-3">
        <h1 className="text-xl font-semibold">{t('pages.employees')}</h1>
        <button type="button" onClick={() => setEditing('new')} className="rounded bg-slate-900 px-3 py-1.5 text-sm text-white">
          {t('employees.add')}
        </button>
        <form
          className="ml-auto"
          onSubmit={(e) => {
            e.preventDefault()
            setQuery(q)
            setPage(0)
          }}
        >
          <input
            type="search"
            aria-label={t('employees.search')}
            placeholder={t('employees.search')}
            value={q}
            onChange={(e) => setQ(e.target.value)}
            className="w-72 rounded border px-3 py-1.5"
          />
        </form>
      </div>

      {editing && <EmployeeForm key={editing === 'new' ? 'new' : editing.id} employee={editing === 'new' ? null : editing} onDone={() => setEditing(null)} />}

      <div className="overflow-x-auto rounded border bg-white">
        <table className="w-full text-left text-sm">
          <thead className="bg-slate-100">
            <tr>
              {(['name', 'email', 'jobTitle', 'department', 'status', 'lastDay'] as const).map((col) => (
                <th key={col} scope="col" className="px-3 py-2 font-medium">{col === 'name' ? t('common.name') : t(`employees.${col}`)}</th>
              ))}
              <th scope="col"><span className="sr-only">{t('common.edit')}</span></th>
            </tr>
          </thead>
          <tbody>
            {isPending && <tr><td colSpan={7} className="px-3 py-6 text-center text-slate-500">{t('common.loading')}</td></tr>}
            {isError && <tr><td colSpan={7} className="px-3 py-6 text-center text-red-700">{t('common.loadError')}</td></tr>}
            {data?.items?.length === 0 && <tr><td colSpan={7} className="px-3 py-6 text-center text-slate-500">{t('common.empty')}</td></tr>}
            {data?.items?.map((e) => (
              <tr key={e.id} className="border-t">
                <td className="px-3 py-2">{e.name}</td>
                <td className="px-3 py-2">{e.email}</td>
                <td className="px-3 py-2">{e.jobTitle}</td>
                <td className="px-3 py-2">{departmentName(e.departmentId)}</td>
                <td className="px-3 py-2">{t(`employees.${e.status}`)}</td>
                <td className="px-3 py-2">{e.lastDay && formatDate(e.lastDay)}</td>
                <td className="px-3 py-2 text-right">
                  <button type="button" onClick={() => setEditing(e)} className="underline">{t('common.edit')}</button>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      <Pager page={page} size={size} total={data?.total ?? 0} onPage={setPage} onSize={setSize} />
    </section>
  )
}

function EmployeeForm({ employee, onDone }: { employee: EmployeeView | null; onDone: () => void }) {
  const { t } = useTranslation()
  const errorMessage = useErrorMessage()
  const queryClient = useQueryClient()
  const { data: departments } = useListDepartments()
  const [form, setForm] = useState<EmployeeRequest>({
    name: employee?.name ?? '',
    email: employee?.email ?? '',
    phone: employee?.phone,
    jobTitle: employee?.jobTitle,
    departmentId: employee?.departmentId,
    status: employee?.status ?? 'ACTIVE',
    lastDay: employee?.lastDay,
  })
  const options = {
    mutation: {
      onSuccess: () => {
        void queryClient.invalidateQueries({ queryKey: getSearchEmployeesQueryKey() })
        onDone()
      },
    },
  }
  const create = useCreateEmployee(options)
  const update = useUpdateEmployee(options)
  const error = create.error ?? update.error
  const set = (patch: Partial<EmployeeRequest>) => setForm({ ...form, ...patch })
  const text = (key: 'name' | 'email' | 'phone' | 'jobTitle', type = 'text', required = false, max = 120) => (
    <label className="flex flex-col gap-1 text-sm">
      {key === 'name' ? t('common.name') : t(`employees.${key}`)}
      <input
        type={type}
        required={required}
        maxLength={max}
        value={form[key] ?? ''}
        onChange={(e) => set({ [key]: e.target.value || undefined })}
        className="rounded border px-2 py-1.5"
      />
    </label>
  )

  return (
    <form
      className="mb-4 grid grid-cols-2 gap-3 rounded border bg-white p-4 lg:grid-cols-4"
      onSubmit={(e) => {
        e.preventDefault()
        const data = { ...form, name: form.name ?? '', email: form.email ?? '' }
        if (employee) update.mutate({ id: employee.id!, data })
        else create.mutate({ data })
      }}
    >
      {text('name', 'text', true, 160)}
      {text('email', 'email', true, 254)}
      {text('phone', 'tel', false, 32)}
      {text('jobTitle')}
      <label className="flex flex-col gap-1 text-sm">
        {t('employees.department')}
        <select
          value={form.departmentId ?? ''}
          onChange={(e) => set({ departmentId: e.target.value ? Number(e.target.value) : undefined })}
          className="rounded border px-2 py-1.5"
        >
          <option value="">{t('employees.none')}</option>
          {departments?.map((d) => <option key={d.id} value={d.id}>{d.name}</option>)}
        </select>
      </label>
      <label className="flex flex-col gap-1 text-sm">
        {t('employees.status')}
        <select value={form.status} onChange={(e) => set({ status: e.target.value as EmployeeRequest['status'] })} className="rounded border px-2 py-1.5">
          <option value="ACTIVE">{t('employees.ACTIVE')}</option>
          <option value="LEFT">{t('employees.LEFT')}</option>
        </select>
      </label>
      <label className="flex flex-col gap-1 text-sm">
        {t('employees.lastDay')}
        <input type="date" value={form.lastDay ?? ''} onChange={(e) => set({ lastDay: e.target.value || undefined })} className="rounded border px-2 py-1.5" />
      </label>
      <div className="col-span-full flex items-center gap-2">
        <button type="submit" disabled={create.isPending || update.isPending} className="rounded bg-slate-900 px-4 py-1.5 text-sm text-white">
          {t('common.save')}
        </button>
        <button type="button" onClick={onDone} className="rounded border px-4 py-1.5 text-sm">{t('common.cancel')}</button>
        {error != null && <span role="alert" className="text-sm text-red-700">{errorMessage(error)}</span>}
      </div>
    </form>
  )
}
