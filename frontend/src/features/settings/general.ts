import { useQuery } from '@tanstack/react-query'
import { useEffect } from 'react'
import { apiBlob } from '@/api/client'
import { useGetSettings } from '@/api/generated'
import { getGetLogoUrl } from '@/api/generated/settings/settings'
import { applyDefaultLanguage } from '@/i18n'

/** Company name, logo flag, tag format and default language (FR-SET-03); applies the default language. */
export function useGeneralSettings() {
  const query = useGetSettings({ query: { staleTime: 5 * 60_000 } })
  const language = query.data?.defaultLanguage
  useEffect(() => {
    if (language) applyDefaultLanguage(language)
  }, [language])
  return query
}

/** The logo as a data URL, fetched again when the settings change; undefined without a logo. */
export function useLogo(hasLogo?: boolean, updatedAt?: string) {
  const { data } = useQuery({
    queryKey: ['settings', 'logo', updatedAt],
    enabled: !!hasLogo,
    staleTime: Infinity,
    queryFn: async () => {
      const blob = await apiBlob(getGetLogoUrl())
      return await new Promise<string>((resolve, reject) => {
        const reader = new FileReader()
        reader.onload = () => resolve(String(reader.result))
        reader.onerror = () => reject(reader.error)
        reader.readAsDataURL(blob)
      })
    },
  })
  return hasLogo ? data : undefined
}
