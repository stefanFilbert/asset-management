import { useTranslation } from 'react-i18next'
import { ApiError } from './client'

/**
 * Turns an API error into a translated message: by constraint for duplicates, else by problem code, else the server's
 * detail. A message may quote the detail with {{detail}}.
 */
export function useErrorMessage() {
  const { t } = useTranslation()
  return (error: unknown) => {
    if (!(error instanceof ApiError)) return t('errors.generic')
    const { code, constraint, detail } = error.problem
    const fallback = detail ?? t('errors.generic')
    if (typeof constraint === 'string') return t(`errors.constraint.${constraint}`, { defaultValue: t('errors.DUPLICATE') })
    return code ? t(`errors.${code}`, { defaultValue: fallback, detail: fallback }) : fallback
  }
}
