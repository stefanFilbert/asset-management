import { useQueryClient } from '@tanstack/react-query'
import { createFileRoute } from '@tanstack/react-router'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { ApiError } from '@/api/client'
import { getGetMeQueryKey, getGetPermissionMatrixQueryKey, useGetPermissionMatrix, useReplaceRoleGrants } from '@/api/generated'
import type { GrantRequest, PermissionMatrix } from '@/api/generated/openAPIDefinition.schemas'

/** FR-SET-01: edit which permissions, with which scopes, each role has. */
export const Route = createFileRoute('/_app/settings/roles')({
  component: RolesPage,
})

function RolesPage() {
  const { t } = useTranslation()
  const { data: matrix, isPending, isError } = useGetPermissionMatrix()
  const [role, setRole] = useState('admin')

  if (isPending) return <p className="p-6 text-slate-500">{t('auditLog.loading')}</p>
  if (isError) return <p className="p-6 text-red-700">{t('auditLog.error')}</p>

  return (
    <section className="p-6">
      <h1 className="mb-4 text-xl font-semibold">{t('pages.roles')}</h1>
      <label className="mb-4 flex items-center gap-2 text-sm">
        {t('rolesPage.role')}
        <select value={role} onChange={(e) => setRole(e.target.value)} className="rounded border px-2 py-1.5">
          {matrix.roles?.map((r) => <option key={r} value={r}>{t(`roles.${r}`, { defaultValue: r })}</option>)}
        </select>
      </label>
      {/* key resets the draft when another role is picked */}
      <RoleEditor key={role} role={role} matrix={matrix} />
    </section>
  )
}

const keyOf = (g: { permission?: string; scope?: string }) => `${g.permission}:${g.scope}`

function RoleEditor({ role, matrix }: { role: string; matrix: PermissionMatrix }) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const saved = new Set(matrix.grants?.filter((g) => g.role === role).map(keyOf))
  const [draft, setDraft] = useState(saved)
  const save = useReplaceRoleGrants({
    mutation: {
      onSuccess: () => {
        void queryClient.invalidateQueries({ queryKey: getGetPermissionMatrixQueryKey() })
        void queryClient.invalidateQueries({ queryKey: getGetMeQueryKey() })
      },
    },
  })
  const errorCode = save.error instanceof ApiError ? save.error.problem.code : undefined

  const toggle = (key: string) => {
    const next = new Set(draft)
    if (!next.delete(key)) next.add(key)
    setDraft(next)
    save.reset()
  }

  return (
    <form
      onSubmit={(e) => {
        e.preventDefault()
        const data = [...draft].map((k) => {
          const [permission, scope] = k.split(':')
          return { permission, scope } as GrantRequest
        })
        save.mutate({ role, data })
      }}
    >
      <div className="overflow-x-auto rounded border bg-white">
        <table className="w-full text-sm">
          <thead className="bg-slate-100">
            <tr>
              <th scope="col" className="px-3 py-2 text-left font-medium">{t('rolesPage.permission')}</th>
              {matrix.scopes?.map((s) => <th key={s} scope="col" className="px-3 py-2 font-medium">{t(`scopes.${s}`)}</th>)}
            </tr>
          </thead>
          <tbody>
            {matrix.permissions?.map((p) => (
              <tr key={p} className="border-t">
                <th scope="row" className="px-3 py-2 text-left font-normal">{t(`permissions.${p}`, { defaultValue: p })}</th>
                {matrix.scopes?.map((s) => {
                  const key = `${p}:${s}`
                  return (
                    <td key={s} className="px-3 py-2 text-center">
                      <input
                        type="checkbox"
                        aria-label={`${t(`permissions.${p}`, { defaultValue: p })}: ${t(`scopes.${s}`)}`}
                        checked={draft.has(key)}
                        onChange={() => toggle(key)}
                        className="size-4"
                      />
                    </td>
                  )
                })}
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      <div className="mt-3 flex items-center gap-3">
        <button type="submit" disabled={save.isPending} className="rounded bg-slate-900 px-4 py-2 text-sm text-white disabled:opacity-50">
          {save.isPending ? t('rolesPage.saving') : t('rolesPage.save')}
        </button>
        <p role="status" className="text-sm">
          {save.isSuccess && <span className="text-green-700">{t('rolesPage.saved')}</span>}
          {save.isError && (
            <span className="text-red-700">
              {errorCode ? t(`rolesPage.${errorCode}`, { defaultValue: t('rolesPage.error') }) : t('rolesPage.error')}
            </span>
          )}
        </p>
      </div>
    </form>
  )
}
