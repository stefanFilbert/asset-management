import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useListLocations } from '@/api/generated'
import type { OpnameRequest, OpnameRequestGroup, OpnameView } from '@/api/generated/openAPIDefinition.schemas'
import { useScopes } from '@/auth/permissions'
import { EmployeePicker } from '@/components/employee-picker'
import { treeOrder } from '@/lib/tree'

type Auditor = { id: number; name: string }
type Row = { locationId: string; auditors: Auditor[] }

/** '' stands for both groups, which needs the ALL scope. */
type GroupChoice = OpnameRequestGroup | ''

/** Name, period, group and the locations in scope with their auditors (FR-AUD-01). Used to create and to edit a draft. */
export function OpnameForm({ initial, submitLabel, busy, onSubmit, onCancel }: {
  initial?: OpnameView
  submitLabel: string
  busy: boolean
  onSubmit: (body: OpnameRequest) => void
  onCancel?: () => void
}) {
  const { t } = useTranslation()
  const scopes = useScopes('OPNAME_MANAGE')
  const { data: locations = [] } = useListLocations()
  const groups: GroupChoice[] = scopes.includes('ALL') ? ['IT', 'COMPANY', ''] : (['IT', 'COMPANY'] as const).filter((g) => scopes.includes(g))
  const [name, setName] = useState(initial?.name ?? '')
  const [periodStart, setPeriodStart] = useState(initial?.periodStart ?? '')
  const [periodEnd, setPeriodEnd] = useState(initial?.periodEnd ?? '')
  const [group, setGroup] = useState<GroupChoice>(initial ? (initial.group ?? '') : (groups[0] ?? 'IT'))
  const [rows, setRows] = useState<Row[]>(
    initial?.locations?.map((l) => ({
      locationId: String(l.locationId),
      auditors: (l.auditors ?? []).map((a) => ({ id: a.id!, name: a.name! })),
    })) ?? [{ locationId: '', auditors: [] }],
  )
  const options = treeOrder(locations.filter((l) => l.active))
  const update = (i: number, patch: Partial<Row>) => setRows(rows.map((r, j) => (j === i ? { ...r, ...patch } : r)))

  return (
    <form className="flex max-w-3xl flex-col gap-4 text-sm" onSubmit={(e) => {
      e.preventDefault()
      onSubmit({
        name: name.trim(),
        periodStart,
        periodEnd,
        group: group || undefined,
        locations: rows.filter((r) => r.locationId).map((r) => ({
          locationId: Number(r.locationId),
          auditorIds: r.auditors.map((a) => a.id),
        })),
      })
    }}>
      <div className="flex flex-wrap gap-4">
        <label className="flex grow flex-col gap-1">
          {t('audits.name')}
          <input required maxLength={160} value={name} onChange={(e) => setName(e.target.value)} className="rounded border px-2 py-1.5" />
        </label>
        <label className="flex flex-col gap-1">
          {t('audits.periodStart')}
          <input required type="date" value={periodStart} onChange={(e) => setPeriodStart(e.target.value)} className="rounded border px-2 py-1.5" />
        </label>
        <label className="flex flex-col gap-1">
          {t('audits.periodEnd')}
          <input required type="date" min={periodStart || undefined} value={periodEnd} onChange={(e) => setPeriodEnd(e.target.value)} className="rounded border px-2 py-1.5" />
        </label>
        <label className="flex flex-col gap-1">
          {t('audits.group')}
          <select value={group} onChange={(e) => setGroup(e.target.value as GroupChoice)} className="rounded border px-2 py-1.5">
            {groups.map((g) => <option key={g} value={g}>{t(`audits.groups.${g || 'BOTH'}`)}</option>)}
          </select>
        </label>
      </div>

      <fieldset className="flex flex-col gap-3">
        <legend className="mb-2 font-medium">{t('audits.locationsInScope')}</legend>
        <p className="text-slate-600">{t('audits.locationsHint')}</p>
        {rows.map((r, i) => (
          <div key={i} className="flex flex-wrap items-start gap-3 rounded border p-3">
            <label className="flex min-w-64 flex-col gap-1">
              {t('audits.location')}
              <select required value={r.locationId} onChange={(e) => update(i, { locationId: e.target.value })} className="rounded border px-2 py-1.5">
                <option value="">{t('audits.chooseLocation')}</option>
                {options.map(({ item, depth }) => <option key={item.id} value={item.id}>{`${'  '.repeat(depth)}${item.name}`}</option>)}
              </select>
            </label>
            <div className="flex min-w-64 grow flex-col gap-2">
              {r.auditors.length > 0 && (
                <ul className="flex flex-wrap gap-2">
                  {r.auditors.map((a) => (
                    <li key={a.id} className="flex items-center gap-1 rounded-full bg-slate-100 px-2 py-0.5">
                      {a.name}
                      <button type="button" aria-label={t('audits.removeAuditor', { name: a.name })}
                        onClick={() => update(i, { auditors: r.auditors.filter((x) => x.id !== a.id) })}>×</button>
                    </li>
                  ))}
                </ul>
              )}
              <EmployeePicker label={t('audits.addAuditor')} onChange={(e) => {
                if (e && !r.auditors.some((a) => a.id === e.id)) update(i, { auditors: [...r.auditors, e] })
              }} />
            </div>
            {rows.length > 1 && (
              <button type="button" onClick={() => setRows(rows.filter((_, j) => j !== i))} className="self-end underline">
                {t('audits.removeLocation')}
              </button>
            )}
          </div>
        ))}
        <button type="button" onClick={() => setRows([...rows, { locationId: '', auditors: [] }])} className="self-start rounded border px-3 py-1.5">
          {t('audits.addLocation')}
        </button>
      </fieldset>

      <div className="flex gap-2">
        <button type="submit" disabled={busy} className="rounded bg-slate-900 px-4 py-1.5 text-white disabled:opacity-50">{submitLabel}</button>
        {onCancel && <button type="button" onClick={onCancel} className="rounded border px-4 py-1.5">{t('common.cancel')}</button>}
      </div>
    </form>
  )
}
