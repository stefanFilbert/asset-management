import { useId, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useSearchEmployees } from '@/api/generated'

/** Pick one employee by typing part of a name or email. */
export function EmployeePicker({ label, value, onChange }: {
  label: string
  value?: { id: number; name: string }
  onChange: (employee?: { id: number; name: string }) => void
}) {
  const { t } = useTranslation()
  const id = useId()
  const [q, setQ] = useState('')
  const search = q.trim().length >= 2
  const { data } = useSearchEmployees({ q: q.trim(), size: 8 }, { query: { enabled: search } })

  return (
    <div className="relative flex flex-col gap-1 text-sm">
      <label htmlFor={id}>{label}</label>
      {value ? (
        <div className="flex items-center gap-2 rounded border px-2 py-1.5">
          <span>{value.name}</span>
          <button type="button" onClick={() => onChange(undefined)} className="ml-auto text-xs underline">{t('picker.clear')}</button>
        </div>
      ) : (
        <input id={id} value={q} onChange={(e) => setQ(e.target.value)} placeholder={t('picker.search')} className="rounded border px-2 py-1.5" />
      )}
      {!value && search && data && (
        <ul className="absolute top-full z-10 mt-1 w-full rounded border bg-white shadow">
          {data.items?.length === 0 && <li className="px-2 py-1.5 text-slate-500">{t('picker.noMatch')}</li>}
          {data.items?.filter((e) => e.status === 'ACTIVE').map((e) => (
            <li key={e.id}>
              <button
                type="button"
                onClick={() => {
                  onChange({ id: e.id!, name: e.name! })
                  setQ('')
                }}
                className="w-full px-2 py-1.5 text-left hover:bg-slate-100"
              >
                {e.name} <span className="text-slate-500">{e.email}</span>
              </button>
            </li>
          ))}
        </ul>
      )}
    </div>
  )
}
