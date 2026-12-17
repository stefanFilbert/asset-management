import { useQueryClient } from '@tanstack/react-query'
import { createFileRoute, Link } from '@tanstack/react-router'
import { useId, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useErrorMessage } from '@/api/errors'
import { downloadBast } from '@/api/files'
import { useCheckOut, useGetAsset, useListLocations } from '@/api/generated'
import type { AssignmentView, CheckOutRequestCondition, CheckOutRequestType } from '@/api/generated/openAPIDefinition.schemas'
import { EmployeePicker } from '@/components/employee-picker'
import { todayIso } from '@/lib/format'
import { treeOrder } from '@/lib/tree'

const CONDITIONS: CheckOutRequestCondition[] = ['GOOD', 'FAIR', 'POOR', 'BROKEN']

/** P07 Check out (FR-CHK-01…04): to an employee, a location or both; permanent or a loan. Creates the BAST. */
export const Route = createFileRoute('/_app/assets/$tag/check-out')({
  component: CheckOutPage,
})

function CheckOutPage() {
  const { t } = useTranslation()
  const errorMessage = useErrorMessage()
  const queryClient = useQueryClient()
  const { tag } = Route.useParams()
  const ids = { due: useId(), hint: useId() }
  const { data: asset, isPending, isError, error } = useGetAsset(tag)
  const { data: locations = [] } = useListLocations()
  const [employee, setEmployee] = useState<{ id: number; name: string }>()
  const [locationId, setLocationId] = useState('')
  const [type, setType] = useState<CheckOutRequestType>('PERMANENT')
  const [dueBack, setDueBack] = useState('')
  const [condition, setCondition] = useState<CheckOutRequestCondition>()
  const [accessories, setAccessories] = useState('')
  const [notes, setNotes] = useState('')
  const [done, setDone] = useState<AssignmentView>()
  const [downloadError, setDownloadError] = useState<unknown>(null)
  const checkOut = useCheckOut({
    mutation: {
      onSuccess: (a) => {
        setDone(a)
        void queryClient.invalidateQueries({ predicate: (q) => /^\/api\/v1\/(assets|assignments)/.test(String(q.queryKey[0])) })
      },
    },
  })

  if (isPending) return <p className="p-6 text-slate-500">{t('common.loading')}</p>
  if (isError) return <p className="p-6 text-red-700">{errorMessage(error)}</p>

  const back = <Link to="/assets/$tag" params={{ tag }} className="text-sm underline">← {asset.tag} · {asset.name}</Link>

  if (done) {
    return (
      <section className="max-w-2xl p-6">
        {back}
        <h1 className="mt-2 text-xl font-semibold">{t('checkOut.done', { number: done.outNumber })}</h1>
        <p className="mt-2 text-sm" role="status">
          {done.outStatus === 'WAITING' ? t('checkOut.linkSent', { name: done.employeeName }) : t('checkOut.recorded')}
        </p>
        <div className="mt-4 flex flex-wrap gap-2 text-sm">
          <button type="button" onClick={() => downloadBast(done.outDocumentId!, done.outNumber!).catch(setDownloadError)} className="rounded border px-3 py-1.5">
            {t('assignments.downloadBast')}
          </button>
          <Link to="/assignments" className="rounded bg-slate-900 px-3 py-1.5 text-white">{t('pages.assignments')}</Link>
        </div>
        {downloadError != null && <p role="alert" className="mt-2 text-sm text-red-700">{errorMessage(downloadError)}</p>}
      </section>
    )
  }

  if (asset.status !== 'AVAILABLE') {
    return (
      <section className="max-w-2xl p-6">
        {back}
        <p className="mt-4 text-sm">{t('checkOut.notAvailable', { status: t(`assets.statuses.${asset.status}`) })}</p>
      </section>
    )
  }

  const noReceiver = !employee && !locationId
  return (
    <section className="max-w-2xl p-6">
      {back}
      <h1 className="mt-2 text-xl font-semibold">{t('pages.checkOut', { tag })}</h1>
      <form
        aria-label={t('pages.checkOut', { tag })}
        className="mt-4 flex flex-col gap-4 text-sm"
        onSubmit={(e) => {
          e.preventDefault()
          if (noReceiver) return
          checkOut.mutate({
            data: {
              assetTag: tag,
              employeeId: employee?.id,
              locationId: locationId ? Number(locationId) : undefined,
              type,
              dueBack: type === 'LOAN' ? dueBack : undefined,
              condition: condition ?? (asset.condition as CheckOutRequestCondition),
              accessories: accessories || undefined,
              notes: notes || undefined,
            },
          })
        }}
      >
        <p id={ids.hint} className="text-slate-600">{t('checkOut.receiverHint')}</p>
        <EmployeePicker label={t('checkOut.employee')} value={employee} onChange={setEmployee} />
        <label className="flex flex-col gap-1">
          {t('checkOut.location')}
          <select value={locationId} onChange={(e) => setLocationId(e.target.value)} aria-describedby={ids.hint} className="rounded border px-2 py-1.5 whitespace-pre">
            <option value="">{t('checkOut.keepLocation')}</option>
            {treeOrder(locations).map(({ item, depth }) => <option key={item.id} value={item.id}>{`${'  '.repeat(depth)}${item.name}`}</option>)}
          </select>
        </label>

        <fieldset className="flex flex-wrap gap-4">
          <legend className="mb-1">{t('checkOut.type')}</legend>
          {(['PERMANENT', 'LOAN'] as const).map((v) => (
            <label key={v} className="flex items-center gap-2">
              <input type="radio" name="type" checked={type === v} onChange={() => setType(v)} />
              {t(`checkOut.types.${v}`)}
            </label>
          ))}
        </fieldset>
        {type === 'LOAN' && (
          <label htmlFor={ids.due} className="flex flex-col gap-1">
            {t('checkOut.dueBack')}
            <input id={ids.due} type="date" required min={todayIso()} value={dueBack}
              onChange={(e) => setDueBack(e.target.value)} className="w-48 rounded border px-2 py-1.5" />
          </label>
        )}

        <label className="flex flex-col gap-1">
          {t('checkOut.condition')}
          <select value={condition ?? asset.condition} onChange={(e) => setCondition(e.target.value as CheckOutRequestCondition)} className="w-48 rounded border px-2 py-1.5">
            {CONDITIONS.map((c) => <option key={c} value={c}>{t(`assets.conditions.${c}`)}</option>)}
          </select>
        </label>
        <label className="flex flex-col gap-1">
          {t('checkOut.accessories')}
          <input maxLength={500} value={accessories} onChange={(e) => setAccessories(e.target.value)} placeholder={t('checkOut.accessoriesExample')} className="rounded border px-2 py-1.5" />
        </label>
        <label className="flex flex-col gap-1">
          {t('checkOut.notes')}
          <textarea maxLength={1000} rows={3} value={notes} onChange={(e) => setNotes(e.target.value)} className="rounded border px-2 py-1.5" />
        </label>

        {checkOut.isError && <p role="alert" className="text-red-700">{errorMessage(checkOut.error)}</p>}
        <div>
          <button type="submit" disabled={noReceiver || checkOut.isPending} className="rounded bg-slate-900 px-3 py-1.5 text-white disabled:opacity-50">
            {t('checkOut.submit')}
          </button>
        </div>
      </form>
    </section>
  )
}
