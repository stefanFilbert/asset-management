import { useQuery, useQueryClient } from '@tanstack/react-query'
import { createFileRoute, Link } from '@tanstack/react-router'
import { type ReactNode, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { apiBlob } from '@/api/client'
import { useErrorMessage } from '@/api/errors'
import { downloadLabels } from '@/api/files'
import { useChangeAssetStatus, useGetAsset, useGetAssetDepreciation, useGetAssetHistory, useGetCategory, useListLocations } from '@/api/generated'
import { getGetQrCodeUrl } from '@/api/generated/labels/labels'
import type { AssetView, StatusRequestStatus } from '@/api/generated/openAPIDefinition.schemas'
import { useCan, useScopes } from '@/auth/permissions'
import { Pager } from '@/components/pager'
import { StatusBadge } from '@/components/status-badge'
import { changes } from '@/lib/changes'
import { formatDate, formatDateTime, formatMoney, formatMonth, todayIso } from '@/lib/format'
import { pathOf } from '@/lib/tree'

/** P03 Asset detail (FR-AST-06, 07). Transfer and report issue arrive with their modules. */
export const Route = createFileRoute('/_app/assets/$tag/')({
  component: AssetDetailPage,
})

/** Moves a user may make by hand; the server enforces the full state machine (FR-AST-09). */
const MANUAL_MOVES: Record<string, StatusRequestStatus[]> = {
  DRAFT: ['AVAILABLE'],
  AVAILABLE: ['MAINTENANCE', 'RETIRED'],
  IN_USE: [], // check-in moves it out of use
  MAINTENANCE: ['AVAILABLE', 'RETIRED'],
  RETIRED: ['AVAILABLE', 'DISPOSED'],
  DISPOSED: [],
}

function AssetDetailPage() {
  const { t } = useTranslation()
  const errorMessage = useErrorMessage()
  const { tag } = Route.useParams()
  const can = useCan()
  const editScopes = useScopes('ASSET_EDIT')
  const checkOutScopes = useScopes('ASSET_CHECKOUT')
  const { data: asset, isPending, isError, error } = useGetAsset(tag)
  const { data: locations = [] } = useListLocations({ includeInactive: true })
  const [labelError, setLabelError] = useState<unknown>(null)

  if (isPending) return <p className="p-6 text-slate-500">{t('common.loading')}</p>
  if (isError) return <p className="p-6 text-red-700">{errorMessage(error)}</p>

  const canEdit = editScopes.includes('ALL') || editScopes.includes(asset.group ?? '')
  const canCheckOut = checkOutScopes.includes('ALL') || checkOutScopes.includes(asset.group ?? '')
  const value = (v?: ReactNode) => v ?? <span className="text-slate-400">—</span>

  return (
    <section className="p-6">
      <Link to="/assets" className="text-sm underline">← {t('pages.assets')}</Link>
      <div className="mt-2 flex flex-wrap items-start gap-6">
        <div className="flex-1">
          <p className="font-mono text-sm text-slate-600">{asset.tag}</p>
          <h1 className="text-xl font-semibold">{asset.name}</h1>
          <p className="mt-1 flex flex-wrap items-center gap-2 text-sm">
            <StatusBadge status={asset.status} />
            <span>{t(`assets.conditions.${asset.condition}`)}</span>
            <span className="text-slate-500">· {t(`assets.${asset.group}`)} · {asset.categoryName}</span>
          </p>
          <div className="mt-3 flex flex-wrap gap-2 text-sm">
            {canEdit && asset.status !== 'DISPOSED' && (
              <Link to="/assets/$tag/edit" params={{ tag }} className="rounded bg-slate-900 px-3 py-1.5 text-white">{t('common.edit')}</Link>
            )}
            {canCheckOut && asset.status === 'AVAILABLE' && (
              <Link to="/assets/$tag/check-out" params={{ tag }} className="rounded bg-slate-900 px-3 py-1.5 text-white">{t('assetDetail.checkOut')}</Link>
            )}
            {canCheckOut && asset.status === 'IN_USE' && (
              <Link to="/assignments" search={{ tab: 'ACTIVE', assetTag: tag }} className="rounded bg-slate-900 px-3 py-1.5 text-white">{t('assetDetail.checkIn')}</Link>
            )}
            {canCheckOut && (
              <Link to="/assignments" search={{ tab: 'HISTORY', assetTag: tag }} className="rounded border px-3 py-1.5">{t('assetDetail.assignments')}</Link>
            )}
            {can('LABEL_PRINT') && (
              <button type="button" onClick={() => downloadLabels([tag]).catch(setLabelError)} className="rounded border px-3 py-1.5">
                {t('assetDetail.printLabel')}
              </button>
            )}
          </div>
          {labelError != null && <p role="alert" className="mt-2 text-sm text-red-700">{errorMessage(labelError)}</p>}
          {canEdit && <StatusActions asset={asset} />}
        </div>
        <QrCode tag={tag} />
      </div>

      <div className="mt-6 grid gap-4 lg:grid-cols-2">
        <Section title={t('assetDetail.identity')} rows={[
          [t('assetForm.serial'), value(asset.serial)],
          [t('assetForm.brand'), value(asset.brand)],
          [t('assetForm.model'), value(asset.model)],
          ...(asset.group === 'IT' ? [[t('assetForm.hostname'), value(asset.hostname)] as [string, ReactNode]] : []),
        ]} />
        <Section title={t('assetDetail.place')} rows={[
          [t('assets.location'), value(pathOf(locations, asset.locationId) ?? asset.locationName)],
          [t('assets.department'), value(asset.departmentName)],
          [t('assets.holder'), value(asset.holderName)],
        ]} />
        <Section title={t('assetDetail.purchase')} rows={[
          [t('assetForm.purchaseDate'), value(asset.purchaseDate && formatDate(asset.purchaseDate))],
          ...(asset.purchaseCost != null ? [[t('assets.cost'), formatMoney(asset.purchaseCost, asset.purchaseCurrency)] as [string, ReactNode]] : []),
          [t('assetForm.vendor'), value(asset.vendor)],
          [t('assetForm.poNumber'), value(asset.poNumber)],
          [t('assets.warrantyEnd'), value(asset.warrantyEnd && formatDate(asset.warrantyEnd))],
        ]} />
        <DepreciationSection asset={asset} />
        <CustomFields asset={asset} />
      </div>

      <History tag={tag} />
    </section>
  )
}

function Section({ title, rows }: { title: string; rows: [string, ReactNode][] }) {
  return (
    <div className="rounded border bg-white p-4">
      <h2 className="mb-2 font-medium">{title}</h2>
      <dl className="grid grid-cols-[10rem_1fr] gap-x-4 gap-y-1 text-sm">
        {rows.map(([label, v]) => [<dt key={`${label}-t`} className="text-slate-500">{label}</dt>, <dd key={`${label}-d`}>{v}</dd>])}
      </dl>
    </div>
  )
}

/** Method, life and book value; with the cost permission also the stored months and the book value on a date (FR-DPR-03). */
function DepreciationSection({ asset }: { asset: AssetView }) {
  const { t } = useTranslation()
  const errorMessage = useErrorMessage()
  const costScopes = useScopes('ASSET_COST_VIEW')
  const canSeeCost = costScopes.includes('ALL') || costScopes.includes(asset.group ?? '')
  const [at, setAt] = useState(todayIso())
  const [all, setAll] = useState(false)
  const { data, error } = useGetAssetDepreciation(asset.tag!, { at }, { query: { enabled: canSeeCost && !!at } })
  const money = (v?: number) => (v == null ? <span className="text-slate-400">—</span> : formatMoney(v, asset.purchaseCurrency))
  const entries = data?.entries ?? []
  const shown = all ? entries : entries.slice(0, 12)

  return (
    <div className="rounded border bg-white p-4">
      <h2 className="mb-2 font-medium">{t('assetDetail.depreciation')}</h2>
      <dl className="grid grid-cols-[10rem_1fr] gap-x-4 gap-y-1 text-sm">
        <dt className="text-slate-500">{t('assetForm.depreciationMethod')}</dt>
        <dd>{asset.depreciationMethod ? t(`categories.${asset.depreciationMethod}`) : <span className="text-slate-400">—</span>}</dd>
        <dt className="text-slate-500">{t('assetForm.usefulLife')}</dt>
        <dd>{asset.usefulLifeMonths ?? <span className="text-slate-400">—</span>}</dd>
        {canSeeCost && (
          <>
            <dt className="text-slate-500">{t('depreciation.bookValue')}</dt>
            <dd>{asset.bookValue != null ? money(asset.bookValue) : <span className="text-slate-500">{t('assetDetail.notCalculated')}</span>}</dd>
          </>
        )}
      </dl>
      {canSeeCost && (
        <div className="mt-3 border-t pt-3 text-sm">
          <label className="flex flex-wrap items-center gap-2">
            {t('assetDetail.bookValueOn')}
            <input type="date" value={at} onChange={(e) => setAt(e.target.value)} className="rounded border px-2 py-1" />
            <span className="font-medium" data-testid="book-value-on">
              {data && (data.bookValue != null ? money(data.bookValue) : <span className="font-normal text-slate-500">{t('assetDetail.notCalculated')}</span>)}
            </span>
          </label>
          {error != null && <p role="alert" className="mt-2 text-red-700">{errorMessage(error)}</p>}
          {entries.length > 0 && (
            <table className="mt-3 w-full border-collapse">
              <thead>
                <tr className="border-b text-left text-slate-600">
                  <th className="py-1 pr-2 font-medium">{t('depreciation.month')}</th>
                  <th className="py-1 pr-2 text-right font-medium">{t('depreciation.amount')}</th>
                  <th className="py-1 pr-2 text-right font-medium">{t('depreciation.accumulated')}</th>
                  <th className="py-1 text-right font-medium">{t('depreciation.bookValue')}</th>
                </tr>
              </thead>
              <tbody>
                {shown.map((e) => (
                  <tr key={e.period} className="border-b">
                    <td className="py-1 pr-2">{formatMonth(e.period!)}{!e.closed && <span className="ml-1 text-xs text-amber-800">({t('depreciation.statusOpen')})</span>}</td>
                    <td className="py-1 pr-2 text-right tabular-nums">{money(e.amount)}</td>
                    <td className="py-1 pr-2 text-right tabular-nums">{money(e.accumulated)}</td>
                    <td className="py-1 text-right tabular-nums">{money(e.bookValue)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
          {entries.length > 12 && (
            <button type="button" onClick={() => setAll(!all)} className="mt-2 underline">
              {t(all ? 'assetDetail.fewerMonths' : 'assetDetail.allMonths', { count: entries.length })}
            </button>
          )}
        </div>
      )}
    </div>
  )
}

/** Labels come from the category; encrypted values are never sent to the browser, only that they are set. */
function CustomFields({ asset }: { asset: AssetView }) {
  const { t } = useTranslation()
  const { data: category } = useGetCategory(asset.categoryId!, { query: { enabled: asset.categoryId != null } })
  const fields = category?.fields ?? []
  if (fields.length === 0) return null
  const show = (key: string, type?: string) => {
    if (asset.secretFields?.includes(key)) return t('assetDetail.secret')
    const v = asset.customFields?.[key]
    if (v == null) return <span className="text-slate-400">—</span>
    if (type === 'BOOLEAN') return t(v ? 'assetForm.yes' : 'assetForm.no')
    if (type === 'DATE') return formatDate(String(v))
    return String(v)
  }
  return <Section title={t('assetDetail.customFields')} rows={fields.map((f) => [f.label ?? f.key!, show(f.key!, f.type)])} />
}

/** The QR from the label, fetched with the token and shown as a data: URL (allowed by the CSP). */
function QrCode({ tag }: { tag: string }) {
  const { t } = useTranslation()
  const { data: src } = useQuery({
    queryKey: ['qr', tag],
    queryFn: async () => `data:image/svg+xml;charset=utf-8,${encodeURIComponent(await (await apiBlob(getGetQrCodeUrl(tag))).text())}`,
    staleTime: Infinity,
  })
  return src ? <img src={src} alt={t('assetDetail.qr', { tag })} className="h-32 w-32 rounded border bg-white" /> : <div className="h-32 w-32" />
}

function StatusActions({ asset }: { asset: AssetView }) {
  const { t } = useTranslation()
  const errorMessage = useErrorMessage()
  const queryClient = useQueryClient()
  const [target, setTarget] = useState<StatusRequestStatus>()
  const [reason, setReason] = useState('')
  const change = useChangeAssetStatus({
    mutation: {
      onSuccess: () => {
        setTarget(undefined)
        setReason('')
        void queryClient.invalidateQueries({ predicate: (q) => String(q.queryKey[0]).startsWith('/api/v1/assets') })
      },
    },
  })
  const moves = MANUAL_MOVES[asset.status ?? ''] ?? []
  if (moves.length === 0) return null
  return (
    <div className="mt-3 text-sm">
      <div className="flex flex-wrap gap-2">
        {moves.map((m) => (
          <button key={m} type="button" aria-pressed={target === m} onClick={() => setTarget(target === m ? undefined : m)}
            className={`rounded border px-3 py-1.5 ${target === m ? 'bg-slate-100' : ''}`}>
            {asset.status === 'DRAFT' ? t('assetDetail.publish') : t(`assetDetail.moveTo.${m}`)}
          </button>
        ))}
      </div>
      {target && (
        <form
          className="mt-2 flex flex-wrap items-end gap-2"
          onSubmit={(e) => {
            e.preventDefault()
            change.mutate({ tag: asset.tag!, data: { status: target, reason: reason || undefined } })
          }}
        >
          <label className="flex flex-col gap-1">
            {t('assetDetail.reason')}
            <input maxLength={500} value={reason} onChange={(e) => setReason(e.target.value)} className="w-72 rounded border px-2 py-1.5" />
          </label>
          <button type="submit" disabled={change.isPending} className="rounded bg-slate-900 px-3 py-1.5 text-white">
            {t('assetDetail.confirm')}: {t(`assets.statuses.${target}`)}
          </button>
          {target === 'DISPOSED' && <p className="w-full text-amber-800">{t('assetDetail.disposeWarning')}</p>}
        </form>
      )}
      {change.isError && <p role="alert" className="mt-2 text-red-700">{errorMessage(change.error)}</p>}
    </div>
  )
}

function History({ tag }: { tag: string }) {
  const { t, i18n } = useTranslation()
  const [page, setPage] = useState(0)
  const [size, setSize] = useState(10)
  const { data } = useGetAssetHistory(tag, { page, size })
  const label = (field: string) => {
    if (field.startsWith('customFields.')) return field.slice('customFields.'.length)
    for (const key of [`assets.${field}`, `assetForm.${field}`]) if (i18n.exists(key)) return t(key)
    return field
  }
  const show = (v: unknown) => (v == null || v === '' ? '—' : typeof v === 'object' ? JSON.stringify(v) : String(v))
  return (
    <div className="mt-6">
      <h2 className="mb-2 font-medium">{t('assetDetail.history')}</h2>
      {data?.items?.length === 0 && <p className="text-sm text-slate-500">{t('assetDetail.noHistory')}</p>}
      <ol className="space-y-2">
        {data?.items?.map((e, i) => (
          <li key={i} className="rounded border bg-white p-3 text-sm">
            <p>
              <span className="font-medium">{t(`assetDetail.actions.${e.action}`, { defaultValue: e.action })}</span>{' '}
              <span className="text-slate-500">{e.at && formatDateTime(e.at)} {e.actorName && t('assetDetail.by', { name: e.actorName })}</span>
            </p>
            {e.action !== 'CREATE' && (
              <ul className="mt-1 text-slate-700">
                {changes(e.before, e.after).map((c) => (
                  <li key={c.field}>
                    {label(c.field)}: {show(c.field === 'status' ? c.before && t(`assets.statuses.${c.before}`) : c.before)} →{' '}
                    {show(c.field === 'status' ? c.after && t(`assets.statuses.${c.after}`) : c.after)}
                  </li>
                ))}
              </ul>
            )}
          </li>
        ))}
      </ol>
      {data && (data.total ?? 0) > 10 && (
        <Pager page={page} size={size} total={data.total ?? 0} onPage={setPage} onSize={setSize} />
      )}
    </div>
  )
}
