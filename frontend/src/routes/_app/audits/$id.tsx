import { keepPreviousData, useQueryClient } from '@tanstack/react-query'
import { createFileRoute, Link } from '@tanstack/react-router'
import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useErrorMessage } from '@/api/errors'
import { downloadOpnameReport, scanPhotoUrl } from '@/api/files'
import {
  getGetOpnameQueryKey,
  getListMismatchesQueryKey,
  getListOpnamesQueryKey,
  useCloseOpname,
  useDeleteOpname,
  useGetOpname,
  useListLocations,
  useListMismatches,
  useResolveMismatch,
  useStartOpname,
  useUpdateOpname,
} from '@/api/generated'
import { type MismatchView, type OpnameView, ResolveRequestResolution } from '@/api/generated/openAPIDefinition.schemas'
import { Pager } from '@/components/pager'
import { OpnameForm } from '@/features/opname/opname-form'
import { StatusBadge } from '@/features/opname/status-badge'
import { formatDate, formatDateTime } from '@/lib/format'
import { treeOrder } from '@/lib/tree'

/** How often an audit in progress is reloaded. */
const LIVE_MS = 30_000

const RESOLUTIONS = Object.keys(ResolveRequestResolution) as (keyof typeof ResolveRequestResolution)[]

/** P12 Audit detail (FR-AUD-01, 02, 07…09): edit and start a draft, follow progress, resolve mismatches, close. */
export const Route = createFileRoute('/_app/audits/$id')({
  component: AuditPage,
})

function AuditPage() {
  const { t } = useTranslation()
  const errorMessage = useErrorMessage()
  const queryClient = useQueryClient()
  const navigate = Route.useNavigate()
  const id = Number(Route.useParams().id)
  // While auditors scan, progress keeps moving: always fresh on open, then every 30 s (FR-AUD-07).
  const { data: o, isPending, isError, error } = useGetOpname(id, {
    query: { staleTime: 0, refetchInterval: (q) => (q.state.data?.status === 'IN_PROGRESS' ? LIVE_MS : false) },
  })
  const update = useUpdateOpname()
  const start = useStartOpname()
  const close = useCloseOpname()
  const remove = useDeleteOpname()
  const [actionError, setActionError] = useState<unknown>(null)

  const refresh = (view?: OpnameView) => {
    if (view) queryClient.setQueryData(getGetOpnameQueryKey(id), view)
    void queryClient.invalidateQueries({ queryKey: getListOpnamesQueryKey() })
  }
  const run = (ask: string, action: () => Promise<OpnameView | void>) => {
    if (!window.confirm(ask)) return
    setActionError(null)
    action().then((v) => refresh(v ?? undefined), setActionError)
  }

  if (isPending) return <p className="p-6 text-sm text-slate-500">{t('common.loading')}</p>
  if (isError) return <p role="alert" className="p-6 text-sm text-red-700">{errorMessage(error)}</p>

  return (
    <section className="p-6">
      <Link to="/audits" className="text-sm underline">← {t('pages.audits')}</Link>
      <div className="mt-2 flex flex-wrap items-center gap-3">
        <h1 className="text-xl font-semibold">{o.name}</h1>
        <StatusBadge status={o.status!} />
        <div className="ml-auto flex flex-wrap gap-2 text-sm">
          {o.status === 'DRAFT' && (
            <>
              <button type="button" disabled={remove.isPending}
                onClick={() => run(t('audits.confirmDelete'), () => remove.mutateAsync({ id }).then(() => {
                  void navigate({ to: '/audits' })
                }))}
                className="rounded border px-3 py-1.5">{t('audits.delete')}</button>
              <button type="button" disabled={start.isPending}
                onClick={() => run(t('audits.confirmStart'), () => start.mutateAsync({ id }))}
                className="rounded bg-slate-900 px-3 py-1.5 text-white">{t('audits.start')}</button>
            </>
          )}
          {o.status === 'IN_PROGRESS' && (
            <button type="button" disabled={close.isPending}
              onClick={() => run(t('audits.confirmClose'), () => close.mutateAsync({ id }))}
              className="rounded bg-slate-900 px-3 py-1.5 text-white">{t('audits.close')}</button>
          )}
          {o.status === 'CLOSED' && (
            <button type="button" onClick={() => downloadOpnameReport(id, o.name!).catch(setActionError)}
              className="rounded bg-slate-900 px-3 py-1.5 text-white">{t('audits.report')}</button>
          )}
        </div>
      </div>

      <dl className="mt-3 flex flex-wrap gap-x-8 gap-y-1 text-sm">
        <div><dt className="inline text-slate-600">{t('audits.period')}: </dt><dd className="inline">{formatDate(o.periodStart!)} – {formatDate(o.periodEnd!)}</dd></div>
        <div><dt className="inline text-slate-600">{t('audits.group')}: </dt><dd className="inline">{t(`audits.groups.${o.group ?? 'BOTH'}`)}</dd></div>
        {o.startedAt && <div><dt className="inline text-slate-600">{t('audits.startedAt')}: </dt><dd className="inline">{formatDateTime(o.startedAt)}</dd></div>}
        {o.closedAt && <div><dt className="inline text-slate-600">{t('audits.closedAt')}: </dt><dd className="inline">{formatDateTime(o.closedAt)} · {o.closedBy}</dd></div>}
        {o.accuracy != null && <div><dt className="inline text-slate-600">{t('audits.accuracy')}: </dt><dd className="inline font-medium">{o.accuracy.toFixed(2)} %</dd></div>}
      </dl>

      {actionError != null && <p role="alert" className="mt-3 text-sm text-red-700">{errorMessage(actionError)}</p>}

      {o.status === 'DRAFT' ? (
        <div className="mt-6">
          {update.isError && <p role="alert" className="mb-3 text-sm text-red-700">{errorMessage(update.error)}</p>}
          {update.isSuccess && <p role="status" className="mb-3 text-sm text-green-800">{t('audits.saved')}</p>}
          <OpnameForm key={o.id} initial={o} submitLabel={t('common.save')} busy={update.isPending}
            onSubmit={(body) => update.mutate({ id, data: body }, { onSuccess: (v) => refresh(v) })} />
        </div>
      ) : (
        <>
          <Progress o={o} />
          <Mismatches o={o} />
        </>
      )}
    </section>
  )
}

/** Verified / expected per location (FR-AUD-07). */
function Progress({ o }: { o: OpnameView }) {
  const { t } = useTranslation()
  const rows = o.locations ?? []
  const sum = (k: 'expected' | 'verified' | 'found' | 'mismatches') => rows.reduce((n, l) => n + (l[k] ?? 0), 0)
  const pct = (part: number, whole: number) => (whole ? Math.floor((part / whole) * 100) : 100)

  return (
    <div className="mt-6">
      <h2 className="font-medium">{t('audits.progress')}</h2>
      <table className="mt-2 w-full border-collapse text-sm">
        <thead>
          <tr className="border-b text-left text-slate-600">
            <th className="py-2 pr-3 font-medium">{t('audits.location')}</th>
            <th className="py-2 pr-3 font-medium">{t('audits.auditors')}</th>
            <th className="py-2 pr-3 font-medium">{t('audits.verified')}</th>
            <th className="py-2 pr-3 text-right font-medium">{t('audits.found')}</th>
            <th className="py-2 text-right font-medium">{t('audits.openMismatches')}</th>
          </tr>
        </thead>
        <tbody>
          {rows.map((l) => (
            <tr key={l.locationId} className="border-b">
              <td className="py-2 pr-3">{l.locationName}</td>
              <td className="py-2 pr-3">{l.auditors?.map((a) => a.name).join(', ')}</td>
              <td className="py-2 pr-3"><Bar part={l.verified ?? 0} whole={l.expected ?? 0} pct={pct(l.verified ?? 0, l.expected ?? 0)} /></td>
              <td className="py-2 pr-3 text-right tabular-nums">{l.found}</td>
              <td className={`py-2 text-right tabular-nums ${l.mismatches ? 'font-medium text-amber-800' : ''}`}>{l.mismatches}</td>
            </tr>
          ))}
          {rows.length > 1 && (
            <tr className="font-medium">
              <td className="py-2 pr-3" colSpan={2}>{t('audits.total')}</td>
              <td className="py-2 pr-3"><Bar part={sum('verified')} whole={sum('expected')} pct={pct(sum('verified'), sum('expected'))} /></td>
              <td className="py-2 pr-3 text-right tabular-nums">{sum('found')}</td>
              <td className="py-2 text-right tabular-nums">{sum('mismatches')}</td>
            </tr>
          )}
        </tbody>
      </table>
    </div>
  )
}

function Bar({ part, whole, pct }: { part: number; whole: number; pct: number }) {
  return (
    <div className="flex items-center gap-2">
      <div className="h-2 w-32 overflow-hidden rounded bg-slate-200" role="presentation">
        <div className="h-full bg-blue-600" style={{ width: `${pct}%` }} />
      </div>
      <span className="tabular-nums">{part} / {whole} ({pct} %)</span>
    </div>
  )
}

/** What the auditors reported other than a plain "found", and how each was followed up (FR-AUD-08). */
function Mismatches({ o }: { o: OpnameView }) {
  const { t } = useTranslation()
  const errorMessage = useErrorMessage()
  const [locationId, setLocationId] = useState<number>()
  const [openOnly, setOpenOnly] = useState(true)
  const [page, setPage] = useState(0)
  const [size, setSize] = useState(25)
  const [resolving, setResolving] = useState<number>()
  const { data, isError, error } = useListMismatches(o.id!, { locationId, openOnly, page, size }, {
    query: { placeholderData: keepPreviousData, staleTime: 0, refetchInterval: o.status === 'IN_PROGRESS' ? LIVE_MS : false },
  })

  return (
    <div className="mt-8">
      <h2 className="font-medium">{t('audits.mismatches')}</h2>
      <div className="mt-2 flex flex-wrap items-end gap-4 text-sm">
        <label className="flex flex-col gap-1">
          {t('audits.location')}
          <select value={locationId ?? ''} onChange={(e) => {
            setLocationId(e.target.value ? Number(e.target.value) : undefined)
            setPage(0)
          }} className="rounded border px-2 py-1.5">
            <option value="">{t('audits.allLocations')}</option>
            {o.locations?.map((l) => <option key={l.locationId} value={l.locationId}>{l.locationName}</option>)}
          </select>
        </label>
        <label className="flex items-center gap-2 py-1.5">
          <input type="checkbox" checked={openOnly} onChange={(e) => {
            setOpenOnly(e.target.checked)
            setPage(0)
          }} />
          {t('audits.openOnly')}
        </label>
      </div>

      {isError && <p role="alert" className="mt-3 text-sm text-red-700">{errorMessage(error)}</p>}
      {data?.items?.length === 0 && <p className="mt-3 text-sm text-slate-500">{t('audits.noMismatches')}</p>}
      {!!data?.items?.length && (
        <table className="mt-3 w-full border-collapse text-sm">
          <thead>
            <tr className="border-b text-left text-slate-600">
              <th className="py-2 pr-3 font-medium">{t('audits.asset')}</th>
              <th className="py-2 pr-3 font-medium">{t('audits.result')}</th>
              <th className="py-2 pr-3 font-medium">{t('audits.scanned')}</th>
              <th className="py-2 font-medium">{t('audits.followUp')}</th>
            </tr>
          </thead>
          <tbody>
            {data.items.map((m) => (
              <tr key={m.scanId} className="border-b align-top">
                <td className="py-2 pr-3">
                  {m.result === 'NOT_REGISTERED'
                    ? <span className="font-mono">{m.tag}</span>
                    : <Link to="/assets/$tag" params={{ tag: m.tag! }} className="font-mono underline">{m.tag}</Link>}
                  {m.assetName && <div>{m.assetName}</div>}
                  {m.holderName && <div className="text-slate-500">{t('audits.heldBy', { name: m.holderName })}</div>}
                </td>
                <td className="py-2 pr-3">
                  <div className="font-medium">{t(`audits.results.${m.result}`)}</div>
                  <div className="text-slate-600">{t('audits.scannedAt', { location: m.locationName })}</div>
                  {m.expectedLocationName && m.expectedLocationName !== m.locationName && (
                    <div className="text-slate-600">{t('audits.expectedAt', { location: m.expectedLocationName })}</div>
                  )}
                  {m.note && <div className="mt-1 italic">“{m.note}”</div>}
                  {m.hasPhoto && <Photo opnameId={o.id!} scanId={m.scanId!} />}
                </td>
                <td className="py-2 pr-3">
                  {m.scannedBy}
                  <div className="text-slate-500">{m.scannedAt && formatDateTime(m.scannedAt)}</div>
                </td>
                <td className="py-2">
                  {m.resolution ? (
                    <>
                      <div className="font-medium">{t(`audits.resolutions.${m.resolution}`)}</div>
                      {m.resolutionNote && <div>{m.resolutionNote}</div>}
                      <div className="text-slate-500">{m.resolvedBy} · {m.resolvedAt && formatDateTime(m.resolvedAt)}</div>
                    </>
                  ) : resolving === m.scanId ? (
                    <ResolveForm o={o} m={m} onDone={() => setResolving(undefined)} />
                  ) : (
                    <button type="button" onClick={() => setResolving(m.scanId)} className="rounded border px-3 py-1">{t('audits.resolve')}</button>
                  )}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
      {data && <Pager page={page} size={size} total={data.total ?? 0} onPage={setPage} onSize={(s) => {
        setSize(s)
        setPage(0)
      }} />}
    </div>
  )
}

function ResolveForm({ o, m, onDone }: { o: OpnameView; m: MismatchView; onDone: () => void }) {
  const { t } = useTranslation()
  const errorMessage = useErrorMessage()
  const queryClient = useQueryClient()
  const resolve = useResolveMismatch()
  const { data: locations = [] } = useListLocations()
  const choices = RESOLUTIONS.filter((r) => r !== 'UPDATE_LOCATION' || m.result !== 'NOT_REGISTERED')
  const [resolution, setResolution] = useState(choices[0])
  const [locationId, setLocationId] = useState(String(m.locationId ?? ''))
  const [note, setNote] = useState('')

  return (
    <form className="flex flex-col gap-2" onSubmit={(e) => {
      e.preventDefault()
      resolve.mutate({
        id: o.id!,
        scanId: m.scanId!,
        data: { resolution, note: note.trim() || undefined, locationId: resolution === 'UPDATE_LOCATION' ? Number(locationId) : undefined },
      }, {
        onSuccess: () => {
          void queryClient.invalidateQueries({ queryKey: getListMismatchesQueryKey(o.id!) })
          void queryClient.invalidateQueries({ queryKey: getGetOpnameQueryKey(o.id!) })
          onDone()
        },
      })
    }}>
      <select aria-label={t('audits.followUp')} value={resolution} onChange={(e) => setResolution(e.target.value as typeof resolution)} className="rounded border px-2 py-1">
        {choices.map((r) => <option key={r} value={r}>{t(`audits.resolutions.${r}`)}</option>)}
      </select>
      {resolution === 'UPDATE_LOCATION' && (
        <select aria-label={t('audits.moveTo')} required value={locationId} onChange={(e) => setLocationId(e.target.value)} className="rounded border px-2 py-1">
          {treeOrder(locations.filter((l) => l.active)).map(({ item, depth }) => <option key={item.id} value={item.id}>{`${'  '.repeat(depth)}${item.name}`}</option>)}
        </select>
      )}
      {resolution === 'REGISTER_ASSET' && (
        <Link to="/assets/new" target="_blank" className="underline">{t('audits.openAddAsset')}</Link>
      )}
      <textarea aria-label={t('audits.note')} placeholder={t('audits.note')} maxLength={1000} value={note} onChange={(e) => setNote(e.target.value)} className="rounded border px-2 py-1" rows={2} />
      {resolve.isError && <p role="alert" className="text-red-700">{errorMessage(resolve.error)}</p>}
      <div className="flex gap-2">
        <button type="submit" disabled={resolve.isPending} className="rounded bg-slate-900 px-3 py-1 text-white">{t('common.save')}</button>
        <button type="button" onClick={onDone} className="rounded border px-3 py-1">{t('common.cancel')}</button>
      </div>
    </form>
  )
}

/** Loaded on demand: photos are fetched with the access token, so a plain img src cannot be used. */
function Photo({ opnameId, scanId }: { opnameId: number; scanId: number }) {
  const { t } = useTranslation()
  const [url, setUrl] = useState<string>()
  const [failed, setFailed] = useState(false)
  useEffect(() => () => {
    if (url) URL.revokeObjectURL(url)
  }, [url])

  if (url) return <a href={url} target="_blank" rel="noreferrer"><img src={url} alt={t('audits.photo')} className="mt-2 max-h-40 rounded border" /></a>
  return (
    <button type="button" onClick={() => scanPhotoUrl(opnameId, scanId).then(setUrl, () => setFailed(true))} className="mt-1 block underline">
      {failed ? t('audits.photoFailed') : t('audits.showPhoto')}
    </button>
  )
}
