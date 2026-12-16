import { keepPreviousData, useQueryClient } from '@tanstack/react-query'
import { createFileRoute, Link } from '@tanstack/react-router'
import { Fragment, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useErrorMessage } from '@/api/errors'
import { downloadBast } from '@/api/files'
import { useCheckIn, useListAssignments, useListLocations, useResendLink, useSendReminder } from '@/api/generated'
import {
  type AssignmentView,
  type CheckInRequestCondition,
  ListAssignmentsTab,
} from '@/api/generated/openAPIDefinition.schemas'
import { Pager } from '@/components/pager'
import { formatDate, formatDateTime, todayIso } from '@/lib/format'
import { treeOrder } from '@/lib/tree'

type Tab = keyof typeof ListAssignmentsTab

type Search = { tab?: Tab; q?: string; assetTag?: string; page?: number; size?: number }

const TABS = Object.keys(ListAssignmentsTab) as Tab[]

const CONDITIONS: CheckInRequestCondition[] = ['GOOD', 'FAIR', 'POOR', 'BROKEN']

const num = (v: unknown) => (typeof v === 'number' || (typeof v === 'string' && v !== '') ? Number(v) || undefined : undefined)

/** P08 Assignments (FR-CHK-06, 07): tabs, check in, resend the signing link, remind overdue holders. */
export const Route = createFileRoute('/_app/assignments')({
  validateSearch: (s: Record<string, unknown>): Search => ({
    tab: typeof s.tab === 'string' && s.tab in ListAssignmentsTab ? (s.tab as Tab) : undefined,
    q: typeof s.q === 'string' && s.q.trim() ? s.q : undefined,
    assetTag: typeof s.assetTag === 'string' && s.assetTag.trim() ? s.assetTag : undefined,
    page: num(s.page),
    size: num(s.size),
  }),
  component: AssignmentsPage,
})

function AssignmentsPage() {
  const { t } = useTranslation()
  const errorMessage = useErrorMessage()
  const search = Route.useSearch()
  const navigate = Route.useNavigate()
  const tab = search.tab ?? 'ACTIVE'
  const page = search.page ?? 0
  const size = search.size ?? 25
  const [q, setQ] = useState(search.q ?? '')
  const [openId, setOpenId] = useState<number>()
  const [error, setError] = useState<unknown>(null)
  const [notice, setNotice] = useState('')
  const { data, isPending, isError, error: listError } = useListAssignments(
    { tab, q: search.q, assetTag: search.assetTag, page, size },
    { query: { placeholderData: keepPreviousData } },
  )
  const resend = useResendLink()
  const remind = useSendReminder()
  const set = (patch: Partial<Search>) => {
    setOpenId(undefined)
    void navigate({ search: (prev) => ({ ...prev, page: undefined, ...patch }) })
  }
  const act = (run: Promise<unknown>, message: string) => {
    setError(null)
    setNotice('')
    run.then(() => setNotice(message), setError)
  }
  const holder = (a: AssignmentView) => [a.employeeName, a.locationName].filter(Boolean).join(' · ')
  const history = tab === 'HISTORY'

  return (
    <section className="p-6">
      <h1 className="text-xl font-semibold">{t('pages.assignments')}</h1>

      <div role="tablist" aria-label={t('pages.assignments')} className="mt-4 flex flex-wrap gap-1 border-b text-sm">
        {TABS.map((v) => (
          <button key={v} type="button" role="tab" aria-selected={tab === v} onClick={() => set({ tab: v })}
            className={`-mb-px border-b-2 px-3 py-2 ${tab === v ? 'border-slate-900 font-medium' : 'border-transparent text-slate-600'}`}>
            {t(`assignments.tabs.${v}`)}
          </button>
        ))}
      </div>

      <form className="mt-4 flex flex-wrap items-end gap-2 text-sm" onSubmit={(e) => {
        e.preventDefault()
        set({ q: q.trim() || undefined })
      }}>
        <label className="flex flex-col gap-1">
          {t('assignments.search')}
          <input type="search" value={q} onChange={(e) => setQ(e.target.value)} className="w-72 rounded border px-2 py-1.5" />
        </label>
        <button type="submit" className="rounded border px-3 py-1.5">{t('assignments.searchButton')}</button>
        {search.assetTag && (
          <button type="button" onClick={() => set({ assetTag: undefined })} className="rounded border px-3 py-1.5">
            {t('assignments.clearAsset', { tag: search.assetTag })} ×
          </button>
        )}
      </form>

      {notice && <p role="status" className="mt-3 text-sm text-green-800">{notice}</p>}
      {error != null && <p role="alert" className="mt-3 text-sm text-red-700">{errorMessage(error)}</p>}
      {isError && <p role="alert" className="mt-3 text-sm text-red-700">{errorMessage(listError)}</p>}
      {isPending && <p className="mt-3 text-sm text-slate-500">{t('common.loading')}</p>}
      {data?.items?.length === 0 && <p className="mt-4 text-sm text-slate-500">{t('assignments.empty')}</p>}

      {!!data?.items?.length && (
        <table className="mt-4 w-full border-collapse text-sm">
          <thead>
            <tr className="border-b text-left text-slate-600">
              <th className="py-2 pr-3 font-medium">{t('assignments.asset')}</th>
              <th className="py-2 pr-3 font-medium">{t('assignments.heldBy')}</th>
              <th className="py-2 pr-3 font-medium">{t('assignments.out')}</th>
              <th className="py-2 pr-3 font-medium">{history ? t('assignments.in') : t('assignments.dueBack')}</th>
              <th className="py-2 font-medium"><span className="sr-only">{t('assignments.actions')}</span></th>
            </tr>
          </thead>
          <tbody>
            {data.items.map((a) => (
              <Fragment key={a.id}>
                <tr className="border-b align-top">
                  <td className="py-2 pr-3">
                    <Link to="/assets/$tag" params={{ tag: a.assetTag! }} className="font-mono underline">{a.assetTag}</Link>
                    <div>{a.assetName}</div>
                  </td>
                  <td className="py-2 pr-3">
                    {holder(a)}
                    <div className="text-slate-500">{t(`checkOut.types.${a.type}`)}</div>
                  </td>
                  <td className="py-2 pr-3">
                    {a.checkedOutAt && formatDateTime(a.checkedOutAt)}
                    <div>
                      <button type="button" onClick={() => downloadBast(a.outDocumentId!, a.outNumber!).catch(setError)} className="underline">{a.outNumber}</button>{' '}
                      <span className={a.outStatus === 'WAITING' ? 'text-amber-800' : 'text-slate-500'}>{t(`assignments.bastStatus.${a.outStatus}`)}</span>
                    </div>
                  </td>
                  <td className="py-2 pr-3">
                    {history ? (
                      <>
                        {a.checkedInAt && formatDateTime(a.checkedInAt)}
                        <div>
                          <button type="button" onClick={() => downloadBast(a.inDocumentId!, a.inNumber!).catch(setError)} className="underline">{a.inNumber}</button>
                        </div>
                      </>
                    ) : a.dueBack ? (
                      <span className={a.dueBack < todayIso() ? 'font-medium text-red-700' : ''}>{formatDate(a.dueBack)}</span>
                    ) : '—'}
                  </td>
                  <td className="py-2">
                    {!history && (
                      <div className="flex flex-wrap justify-end gap-2">
                        <button type="button" aria-expanded={openId === a.id} onClick={() => setOpenId(openId === a.id ? undefined : a.id)}
                          className="rounded bg-slate-900 px-3 py-1 text-white">
                          {t('assignments.checkIn')}
                        </button>
                        {a.outStatus === 'WAITING' && (
                          <button type="button" disabled={resend.isPending} className="rounded border px-3 py-1"
                            onClick={() => act(resend.mutateAsync({ id: a.id! }), t('assignments.linkResent', { name: a.employeeName }))}>
                            {t('assignments.resendLink')}
                          </button>
                        )}
                        {a.employeeId != null && a.dueBack != null && a.dueBack < todayIso() && (
                          <button type="button" disabled={remind.isPending} className="rounded border px-3 py-1"
                            onClick={() => act(remind.mutateAsync({ id: a.id! }), t('assignments.reminded', { name: a.employeeName }))}>
                            {t('assignments.remind')}
                          </button>
                        )}
                      </div>
                    )}
                  </td>
                </tr>
                {openId === a.id && (
                  <tr className="border-b bg-slate-50">
                    <td colSpan={5} className="p-3">
                      <CheckInForm assignment={a} onDone={(number) => {
                        setOpenId(undefined)
                        setNotice(t('assignments.checkedIn', { tag: a.assetTag, number }))
                      }} />
                    </td>
                  </tr>
                )}
              </Fragment>
            ))}
          </tbody>
        </table>
      )}
      {data && (data.total ?? 0) > 0 && (
        <Pager page={page} size={size} total={data.total ?? 0} onPage={(p) => set({ page: p })} onSize={(s) => set({ size: s })} />
      )}
    </section>
  )
}

/** Check in (FR-CHK-06): return condition and accessories; the asset goes back to available or to maintenance. */
function CheckInForm({ assignment, onDone }: { assignment: AssignmentView; onDone: (returnNumber: string) => void }) {
  const { t } = useTranslation()
  const errorMessage = useErrorMessage()
  const queryClient = useQueryClient()
  const { data: locations = [] } = useListLocations()
  const [target, setTarget] = useState<'AVAILABLE' | 'MAINTENANCE'>('AVAILABLE')
  const [condition, setCondition] = useState<CheckInRequestCondition>(assignment.conditionOut as CheckInRequestCondition)
  const [accessories, setAccessories] = useState(assignment.accessoriesOut ?? '')
  const [locationId, setLocationId] = useState('')
  const [notes, setNotes] = useState('')
  const checkIn = useCheckIn({
    mutation: {
      onSuccess: (a) => {
        void queryClient.invalidateQueries({ predicate: (q) => /^\/api\/v1\/(assets|assignments)/.test(String(q.queryKey[0])) })
        onDone(a.inNumber!)
      },
    },
  })
  return (
    <form
      aria-label={t('assignments.checkInOf', { tag: assignment.assetTag })}
      className="flex flex-wrap items-end gap-3 text-sm"
      onSubmit={(e) => {
        e.preventDefault()
        checkIn.mutate({
          id: assignment.id!,
          data: { target, condition, accessories: accessories || undefined, notes: notes || undefined, locationId: locationId ? Number(locationId) : undefined },
        })
      }}
    >
      <fieldset className="flex gap-3">
        <legend className="mb-1">{t('assignments.returnTo')}</legend>
        {(['AVAILABLE', 'MAINTENANCE'] as const).map((v) => (
          <label key={v} className="flex items-center gap-1">
            <input type="radio" name={`target-${assignment.id}`} checked={target === v} onChange={() => setTarget(v)} />
            {t(`assets.statuses.${v}`)}
          </label>
        ))}
      </fieldset>
      <label className="flex flex-col gap-1">
        {t('checkOut.condition')}
        <select value={condition} onChange={(e) => setCondition(e.target.value as CheckInRequestCondition)} className="rounded border px-2 py-1.5">
          {CONDITIONS.map((c) => <option key={c} value={c}>{t(`assets.conditions.${c}`)}</option>)}
        </select>
      </label>
      <label className="flex flex-col gap-1">
        {t('assignments.accessoriesReturned')}
        <input maxLength={500} value={accessories} onChange={(e) => setAccessories(e.target.value)} className="w-56 rounded border px-2 py-1.5" />
      </label>
      <label className="flex flex-col gap-1">
        {t('checkOut.location')}
        <select value={locationId} onChange={(e) => setLocationId(e.target.value)} className="rounded border px-2 py-1.5 whitespace-pre">
          <option value="">{t('checkOut.keepLocation')}</option>
          {treeOrder(locations).map(({ item, depth }) => <option key={item.id} value={item.id}>{`${'  '.repeat(depth)}${item.name}`}</option>)}
        </select>
      </label>
      <label className="flex flex-col gap-1">
        {t('checkOut.notes')}
        <input maxLength={1000} value={notes} onChange={(e) => setNotes(e.target.value)} className="w-56 rounded border px-2 py-1.5" />
      </label>
      <button type="submit" disabled={checkIn.isPending} className="rounded bg-slate-900 px-3 py-1.5 text-white">{t('assignments.confirmCheckIn')}</button>
      {checkIn.isError && <p role="alert" className="w-full text-red-700">{errorMessage(checkIn.error)}</p>}
    </form>
  )
}
