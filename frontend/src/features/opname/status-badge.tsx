import { useTranslation } from 'react-i18next'
import type { ListOpnamesStatus } from '@/api/generated/openAPIDefinition.schemas'

export function StatusBadge({ status }: { status: ListOpnamesStatus }) {
  const { t } = useTranslation()
  const tone = status === 'IN_PROGRESS' ? 'bg-blue-100 text-blue-900' : status === 'DRAFT' ? 'bg-amber-100 text-amber-900' : 'bg-slate-100 text-slate-700'
  return <span className={`rounded-full px-2 py-0.5 text-xs font-medium ${tone}`}>{t(`audits.statuses.${status}`)}</span>
}
