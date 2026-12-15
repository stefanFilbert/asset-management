import { useTranslation } from 'react-i18next'

const PAGE_SIZES = [10, 25, 50, 100]

/** Rows-per-page select plus previous/next for server-paginated lists. {@code page} is zero-based. */
export function Pager({ page, size, total, onPage, onSize }: {
  page: number
  size: number
  total: number
  onPage: (page: number) => void
  onSize: (size: number) => void
}) {
  const { t } = useTranslation()
  return (
    <div className="mt-3 flex items-center justify-between text-sm">
      <label className="flex items-center gap-2">
        {t('auditLog.perPage')}
        <select
          value={size}
          onChange={(e) => {
            onSize(Number(e.target.value))
            onPage(0)
          }}
          className="rounded border px-2 py-1"
        >
          {PAGE_SIZES.map((s) => <option key={s} value={s}>{s}</option>)}
        </select>
      </label>
      <div className="flex items-center gap-3">
        <span>
          {t('auditLog.range', { from: total === 0 ? 0 : page * size + 1, to: Math.min((page + 1) * size, total), total })}
        </span>
        <button type="button" disabled={page === 0} onClick={() => onPage(page - 1)} className="rounded border px-3 py-1 disabled:opacity-40">
          {t('auditLog.prev')}
        </button>
        <button type="button" disabled={(page + 1) * size >= total} onClick={() => onPage(page + 1)} className="rounded border px-3 py-1 disabled:opacity-40">
          {t('auditLog.next')}
        </button>
      </div>
    </div>
  )
}
