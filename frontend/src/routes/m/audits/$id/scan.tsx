import { createFileRoute, Link } from '@tanstack/react-router'
import { useCallback, useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useErrorMessage } from '@/api/errors'
import { userManager } from '@/auth/oidc'
import { QrScanner } from '@/components/qr-scanner'
import { shrinkPhoto } from '@/features/opname/photo'
import { tagFromQr } from '@/lib/asset-tag'
import { type ExpectedAsset, offlineDb, type ScanResult } from '@/offline/db'
import {
  cacheExpected,
  queueScan,
  refreshOpnames,
  type SyncOutcome,
  syncScans,
  tagKey,
  useAutoSync,
  useLive,
  useOutbox,
} from '@/offline/opname'

type Search = { location?: number }

/** P04 Opname scan (FR-AUD-03…06): works without a connection once the location's list is on the phone. */
export const Route = createFileRoute('/m/audits/$id/scan')({
  validateSearch: (s: Record<string, unknown>): Search => ({
    location: typeof s.location === 'number' || (typeof s.location === 'string' && s.location) ? Number(s.location) || undefined : undefined,
  }),
  component: ScanPage,
})

/** What was read, waiting for the auditor to say what they see. */
type Reading = { tag: string; asset?: ExpectedAsset }

function ScanPage() {
  const { t } = useTranslation()
  const opnameId = Number(Route.useParams().id)
  const search = Route.useSearch()
  const navigate = Route.useNavigate()
  const online = useOnline()
  const [loadError, setLoadError] = useState<unknown>(null)
  const opname = useLive(() => offlineDb.opnames.get(opnameId), [opnameId])
  const locations = opname?.locations ?? []
  const locationId = search.location ?? (locations.length === 1 ? locations[0].locationId : undefined)
  const location = locations.find((l) => l.locationId === locationId)

  useEffect(() => {
    if (navigator.onLine) refreshOpnames().catch(setLoadError)
  }, [online])

  // The phone keeps scans until the server has them; leaving with some unsent is allowed but warned about (SRS §8 risk 2).
  const outbox = useOutbox(opnameId)
  useEffect(() => {
    if (!outbox.pending) return
    const warn = (e: BeforeUnloadEvent) => e.preventDefault()
    window.addEventListener('beforeunload', warn)
    return () => window.removeEventListener('beforeunload', warn)
  }, [outbox.pending])

  return (
    <section className="flex flex-col gap-4 p-4">
      <Link to="/m" className="text-sm underline">← {t('mobile.home')}</Link>
      <h1 className="text-xl font-semibold break-words">{opname?.name ?? t('opnameScan.title')}</h1>
      <SyncBar opnameId={opnameId} online={online} />

      {opname === undefined && (
        loadError != null || !online
          ? <p role="alert" className="text-red-700">{t('opnameScan.notCached')}</p>
          : <p className="text-slate-500">{t('common.loading')}</p>
      )}

      {opname && !location && (
        <div className="flex flex-col gap-2">
          <h2 className="font-medium">{t('opnameScan.chooseLocation')}</h2>
          {locations.length === 0 && <p className="text-slate-600">{t('opnameScan.noLocations')}</p>}
          {locations.map((l) => (
            <button key={l.locationId} type="button" onClick={() => void navigate({ search: { location: l.locationId } })}
              className="flex min-h-11 flex-col items-start rounded border p-3 text-left active:bg-slate-50">
              <span className="font-medium break-words">{l.locationName}</span>
              <span className="text-sm text-slate-600">{t('opnameScan.verifiedOf', { verified: l.verified, expected: l.expected })}</span>
            </button>
          ))}
        </div>
      )}

      {opname && location && (
        <LocationScan key={location.locationId} opnameId={opnameId} locationId={location.locationId!}
          locationName={location.locationName ?? ''} canSwitch={locations.length > 1} online={online}
          onSwitch={() => void navigate({ search: {} })} />
      )}
    </section>
  )
}

function LocationScan({ opnameId, locationId, locationName, canSwitch, online, onSwitch }: {
  opnameId: number
  locationId: number
  locationName: string
  canSwitch: boolean
  online: boolean
  onSwitch: () => void
}) {
  const { t } = useTranslation()
  const errorMessage = useErrorMessage()
  const expected = useLive(() => offlineDb.expected.where({ opnameId, locationId }).sortBy('tag'), [opnameId, locationId])
  const [downloading, setDownloading] = useState(false)
  const [downloadError, setDownloadError] = useState<unknown>(null)
  const [reading, setReading] = useState<Reading>()
  const [manual, setManual] = useState('')
  const [saved, setSaved] = useState('')
  const [showAll, setShowAll] = useState(false)
  const [unreadable, setUnreadable] = useState(false)

  const download = () => {
    setDownloading(true)
    setDownloadError(null)
    cacheExpected(opnameId, locationId).catch(setDownloadError).finally(() => setDownloading(false))
  }

  // Fetch the list the first time this location is opened with a connection (FR-AUD-06).
  const empty = expected?.length === 0
  const fetching = downloading || (empty && online && downloadError == null)
  useEffect(() => {
    if (!empty || !navigator.onLine) return
    let current = true
    cacheExpected(opnameId, locationId).catch((e: unknown) => {
      if (current) setDownloadError(e)
    })
    return () => {
      current = false
    }
  }, [empty, opnameId, locationId])

  const read = useCallback(async (text: string) => {
    const tag = tagFromQr(text)
    if (!tag) {
      setUnreadable(true)
      return
    }
    setUnreadable(false)
    setSaved('')
    const asset = await offlineDb.expected.get({ opnameId, locationId, tagKey: tagKey(tag) })
    setReading({ tag: asset?.tag ?? tag, asset })
  }, [opnameId, locationId])

  const record = async (r: Reading, result: ScanResult, note?: string, photo?: Blob) => {
    await queueScan({ opnameId, locationId, tag: r.tag, result, note, photo })
    setReading(undefined)
    setSaved(t('opnameScan.saved', { tag: r.tag, result: t(`audits.results.${result}`) }))
  }

  const list = expected ?? []
  const seen = list.filter((e) => e.lastResult && e.lastResult !== 'MISSING').length
  const shown = showAll ? list : list.filter((e) => !e.lastResult)

  return (
    <div className="flex flex-col gap-4">
      <div className="flex flex-wrap items-center gap-2">
        <h2 className="min-w-0 flex-1 font-medium break-words">{locationName}</h2>
        {canSwitch && <button type="button" onClick={onSwitch} className="min-h-11 px-2 text-sm underline">{t('opnameScan.switchLocation')}</button>}
      </div>
      <p className="text-sm">
        <span className="font-medium">{t('opnameScan.verifiedOf', { verified: seen, expected: list.length })}</span>
        {' · '}
        <button type="button" disabled={!online || fetching} onClick={download} className="underline disabled:no-underline disabled:opacity-60">
          {fetching ? t('opnameScan.downloading') : t('opnameScan.refreshList')}
        </button>
      </p>
      {downloadError != null && <p role="alert" className="text-sm text-red-700">{errorMessage(downloadError)}</p>}

      {reading ? (
        <ResultSheet key={reading.tag} reading={reading} onCancel={() => setReading(undefined)} onRecord={record} />
      ) : (
        <>
          <QrScanner onResult={(text) => void read(text)} />
          {unreadable && <p role="alert" className="text-sm text-amber-900">{t('opnameScan.notALabel')}</p>}
          <form className="flex gap-2" onSubmit={(e) => {
            e.preventDefault()
            if (manual.trim()) void read(manual).then(() => setManual(''))
          }}>
            <label className="sr-only" htmlFor="manual-tag">{t('opnameScan.typeTag')}</label>
            <input id="manual-tag" value={manual} onChange={(e) => setManual(e.target.value)} placeholder={t('opnameScan.typeTag')}
              autoCapitalize="characters" autoComplete="off" className="min-h-11 min-w-0 flex-1 rounded border px-3" />
            <button type="submit" className="min-h-11 rounded border px-4">{t('opnameScan.lookUp')}</button>
          </form>
          {saved && <p role="status" className="rounded bg-green-50 p-3 text-sm text-green-900">{saved}</p>}
        </>
      )}

      <div>
        <div className="mb-2 flex gap-1 text-sm" role="tablist">
          {[false, true].map((all) => (
            <button key={String(all)} type="button" role="tab" aria-selected={showAll === all} onClick={() => setShowAll(all)}
              className={`min-h-11 flex-1 rounded border px-2 ${showAll === all ? 'bg-slate-900 text-white' : ''}`}>
              {all ? t('opnameScan.all', { count: list.length }) : t('opnameScan.notScanned', { count: list.length - list.filter((e) => e.lastResult).length })}
            </button>
          ))}
        </div>
        {expected && list.length === 0 && !fetching && <p className="text-sm text-slate-600">{t('opnameScan.emptyList')}</p>}
        <ul className="flex flex-col divide-y rounded border">
          {shown.map((e) => (
            <li key={e.tagKey} className="flex items-center gap-2 p-3">
              <button type="button" onClick={() => setReading({ tag: e.tag, asset: e })} className="min-w-0 flex-1 text-left">
                <span className="block font-mono text-sm">{e.tag}</span>
                <span className="block break-words">{e.name}</span>
                {e.holderName && <span className="block text-sm text-slate-600">{e.holderName}</span>}
              </button>
              {e.lastResult
                ? <ResultChip result={e.lastResult} />
                : (
                  <button type="button" onClick={() => {
                    if (window.confirm(t('opnameScan.confirmMissing', { tag: e.tag }))) void record({ tag: e.tag, asset: e }, 'MISSING')
                  }} className="min-h-11 shrink-0 rounded border px-3 text-sm">{t('opnameScan.markMissing')}</button>
                )}
            </li>
          ))}
        </ul>
      </div>
    </div>
  )
}

/** Confirm found, or report what is wrong with a note and an optional photo (FR-AUD-03). */
function ResultSheet({ reading, onCancel, onRecord }: {
  reading: Reading
  onCancel: () => void
  onRecord: (r: Reading, result: ScanResult, note?: string, photo?: Blob) => Promise<void>
}) {
  const { t } = useTranslation()
  const a = reading.asset
  const problems: ScanResult[] = a ? ['DAMAGED', 'SERIAL_DIFFERS'] : ['WRONG_LOCATION', 'NOT_REGISTERED']
  const [reporting, setReporting] = useState(!a)
  const [result, setResult] = useState<ScanResult>(problems[0])
  const [note, setNote] = useState('')
  const [photo, setPhoto] = useState<Blob>()
  const [busy, setBusy] = useState(false)
  const save = (r: ScanResult) => {
    setBusy(true)
    void onRecord(reading, r, note.trim() || undefined, photo).finally(() => setBusy(false))
  }

  return (
    <div className="flex flex-col gap-3 rounded border-2 border-slate-900 p-4">
      <div>
        <span className="block font-mono text-sm">{reading.tag}</span>
        {a ? (
          <>
            <span className="block text-lg font-medium break-words">{a.name}</span>
            {a.serial && <span className="block text-sm text-slate-600">{t('opnameScan.serial', { serial: a.serial })}</span>}
            {a.holderName && <span className="block text-sm text-slate-600">{t('audits.heldBy', { name: a.holderName })}</span>}
            {a.locationName && <span className="block text-sm text-slate-600">{a.locationName}</span>}
            {a.lastResult && <span className="mt-1 block text-sm">{t('opnameScan.alreadyScanned')} <ResultChip result={a.lastResult} /></span>}
          </>
        ) : (
          <span className="block font-medium text-amber-900">{t('opnameScan.notOnList')}</span>
        )}
      </div>

      {!reporting ? (
        <div className="flex flex-col gap-2">
          <button type="button" disabled={busy} onClick={() => save('FOUND')} className="min-h-12 rounded bg-green-700 px-4 font-medium text-white">
            {t('opnameScan.confirmFound')}
          </button>
          <button type="button" onClick={() => setReporting(true)} className="min-h-11 rounded border px-4">{t('opnameScan.reportProblem')}</button>
          <button type="button" onClick={onCancel} className="min-h-11 px-4 underline">{t('common.cancel')}</button>
        </div>
      ) : (
        <form className="flex flex-col gap-3" onSubmit={(e) => {
          e.preventDefault()
          save(result)
        }}>
          <fieldset className="flex flex-col gap-1">
            <legend className="mb-1 font-medium">{t('opnameScan.whatIsWrong')}</legend>
            {problems.map((p) => (
              <label key={p} className="flex min-h-11 items-center gap-3 rounded border px-3">
                <input type="radio" name="result" checked={result === p} onChange={() => setResult(p)} />
                {t(`opnameScan.problems.${p}`)}
              </label>
            ))}
          </fieldset>
          <label className="flex flex-col gap-1">
            {t('audits.note')}
            <textarea value={note} maxLength={1000} onChange={(e) => setNote(e.target.value)} rows={2} className="rounded border px-3 py-2" />
          </label>
          <label className="flex flex-col gap-1">
            {t('opnameScan.photo')}
            <input type="file" accept="image/*" capture="environment" onChange={(e) => {
              const file = e.target.files?.[0]
              if (file) void shrinkPhoto(file).then(setPhoto)
              else setPhoto(undefined)
            }} className="text-sm" />
          </label>
          <button type="submit" disabled={busy} className="min-h-12 rounded bg-slate-900 px-4 font-medium text-white">{t('opnameScan.saveReport')}</button>
          <button type="button" onClick={a ? () => setReporting(false) : onCancel} className="min-h-11 px-4 underline">{t('common.cancel')}</button>
        </form>
      )}
    </div>
  )
}

function ResultChip({ result }: { result: ScanResult }) {
  const { t } = useTranslation()
  const tone = result === 'FOUND' ? 'bg-green-100 text-green-900' : result === 'MISSING' ? 'bg-red-100 text-red-900' : 'bg-amber-100 text-amber-900'
  return <span className={`shrink-0 rounded-full px-2 py-0.5 text-xs font-medium ${tone}`}>{t(`audits.results.${result}`)}</span>
}

/** Connection state, what waits on the phone, and the manual "Sync now" that iOS needs (FR-AUD-04). */
function SyncBar({ opnameId, online }: { opnameId: number; online: boolean }) {
  const { t } = useTranslation()
  const outbox = useOutbox(opnameId)
  const [outcome, setOutcome] = useState<SyncOutcome>()
  const [syncing, setSyncing] = useState(false)
  useAutoSync(setOutcome)
  const syncNow = () => {
    setSyncing(true)
    void syncScans().then(setOutcome).finally(() => setSyncing(false))
  }

  return (
    <div className="flex flex-col gap-2 rounded bg-slate-50 p-3 text-sm">
      <div className="flex flex-wrap items-center gap-2">
        <span className={`inline-block h-2.5 w-2.5 rounded-full ${online ? 'bg-green-600' : 'bg-slate-400'}`} aria-hidden />
        <span className="flex-1">
          {online ? t('opnameScan.online') : t('opnameScan.offline')}
          {' · '}
          {outbox.pending ? t('opnameScan.waiting', { count: outbox.pending }) : t('opnameScan.allSent')}
        </span>
        {outbox.pending > 0 && (
          <button type="button" disabled={!online || syncing} onClick={syncNow} className="min-h-11 rounded border bg-white px-3 disabled:opacity-60">
            {syncing ? t('opnameScan.syncing') : t('opnameScan.syncNow')}
          </button>
        )}
      </div>
      {outcome === 'signIn' && outbox.pending > 0 && (
        <p role="alert" className="text-amber-900">
          {t('opnameScan.signInToSync')}{' '}
          <button type="button" onClick={() => void userManager.signinRedirect({ state: { returnTo: window.location.pathname + window.location.search } })}
            className="underline">{t('opnameScan.signIn')}</button>
        </p>
      )}
      {outbox.rejected.length > 0 && (
        <div role="alert" className="text-red-800">
          <p>{t('opnameScan.rejected', { count: outbox.rejected.length })}</p>
          <ul className="mt-1 list-disc pl-5">
            {outbox.rejected.map((s) => <li key={s.clientUuid}>{s.tag}: {t(`errors.${s.error}`, { defaultValue: t('errors.generic') })}</li>)}
          </ul>
          <button type="button" onClick={() => void offlineDb.scanQueue.bulkDelete(outbox.rejected.map((s) => s.clientUuid))}
            className="mt-1 min-h-11 underline">{t('opnameScan.dismiss')}</button>
        </div>
      )}
    </div>
  )
}

function useOnline() {
  const [online, setOnline] = useState(navigator.onLine)
  useEffect(() => {
    const update = () => setOnline(navigator.onLine)
    window.addEventListener('online', update)
    window.addEventListener('offline', update)
    return () => {
      window.removeEventListener('online', update)
      window.removeEventListener('offline', update)
    }
  }, [])
  return online
}
