import { useTranslation } from 'react-i18next'

const COLOURS: Record<string, string> = {
  WAITING: 'bg-amber-100 text-amber-900',
  SIGNED: 'bg-green-100 text-green-900',
  RECORDED: 'bg-slate-100 text-slate-800',
}

/** BAST status of an asset the employee holds; the text carries the meaning, colour only helps. */
export function BastBadge({ status }: { status?: string }) {
  const { t } = useTranslation()
  if (!status) return null
  return <span className={`rounded px-2 py-0.5 text-xs font-medium ${COLOURS[status] ?? ''}`}>{t(`self.bast.${status}`)}</span>
}
