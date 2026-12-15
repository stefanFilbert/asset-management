import { useTranslation } from 'react-i18next'

const COLOURS: Record<string, string> = {
  DRAFT: 'bg-slate-200 text-slate-800',
  AVAILABLE: 'bg-green-100 text-green-900',
  IN_USE: 'bg-blue-100 text-blue-900',
  MAINTENANCE: 'bg-amber-100 text-amber-900',
  RETIRED: 'bg-slate-300 text-slate-800',
  DISPOSED: 'bg-red-100 text-red-900',
}

/** Asset status as a coloured pill; the text carries the meaning, colour only helps. */
export function StatusBadge({ status }: { status?: string }) {
  const { t } = useTranslation()
  if (!status) return null
  return <span className={`rounded px-2 py-0.5 text-xs font-medium ${COLOURS[status] ?? ''}`}>{t(`assets.statuses.${status}`)}</span>
}
