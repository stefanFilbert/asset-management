import { useQueryClient } from '@tanstack/react-query'
import { createFileRoute, Navigate } from '@tanstack/react-router'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useErrorMessage } from '@/api/errors'
import { getGetSettingsQueryKey, useDeleteLogo, useUpdateSettings, useUploadLogo } from '@/api/generated'
import type { GeneralSettings } from '@/api/generated/openAPIDefinition.schemas'
import { useCan, useMe } from '@/auth/permissions'
import { useGeneralSettings, useLogo } from '@/features/settings/general'
import { settingsTabs } from '@/features/settings/tabs'
import { formatDateTime } from '@/lib/format'
import { sampleTag } from '@/lib/tag-format'

/** P14 General settings (FR-SET-03): company name, logo, asset tag format, default language. */
export const Route = createFileRoute('/_app/settings/')({
  component: GeneralSettingsPage,
})

function GeneralSettingsPage() {
  const { t } = useTranslation()
  const can = useCan()
  const { data: me } = useMe()
  const { data: settings, isPending, isError } = useGeneralSettings()

  if (me && !can('SETTINGS_MANAGE')) {
    // The sidebar's Settings link lands here: go on to the first tab this user has.
    const first = settingsTabs.find((tab) => tab.anyOf.some(can))
    if (first) return <Navigate to={first.to} replace />
    return <p className="p-6 text-slate-500">{t('generalSettings.noAccess')}</p>
  }
  if (isPending) return <p className="p-6 text-slate-500">{t('common.loading')}</p>
  if (isError) return <p className="p-6 text-red-700">{t('common.loadError')}</p>

  return (
    <section className="max-w-2xl p-6">
      <h1 className="text-xl font-semibold">{t('pages.settings')}</h1>
      {settings.updatedAt && (
        <p className="mb-4 text-sm text-slate-500">{t('generalSettings.updatedAt', { at: formatDateTime(settings.updatedAt) })}</p>
      )}
      <SettingsForm settings={settings} />
      <LogoForm settings={settings} />
    </section>
  )
}

function SettingsForm({ settings }: { settings: GeneralSettings }) {
  const { t } = useTranslation()
  const errorMessage = useErrorMessage()
  const queryClient = useQueryClient()
  const [companyName, setCompanyName] = useState(settings.companyName ?? '')
  const [tagFormat, setTagFormat] = useState(settings.tagFormat ?? '')
  const [language, setLanguage] = useState(settings.defaultLanguage ?? 'id')
  const save = useUpdateSettings({
    mutation: { onSuccess: (data) => queryClient.setQueryData(getGetSettingsQueryKey(), data) },
  })
  const changed = companyName !== settings.companyName || tagFormat !== settings.tagFormat || language !== settings.defaultLanguage

  return (
    <form
      className="flex flex-col gap-4 rounded border bg-white p-4"
      onSubmit={(e) => {
        e.preventDefault()
        save.mutate({ data: { companyName, tagFormat, defaultLanguage: language } })
      }}
    >
      <label className="flex flex-col gap-1 text-sm">
        {t('generalSettings.companyName')}
        <input value={companyName} onChange={(e) => setCompanyName(e.target.value)} required maxLength={120} className="rounded border px-2 py-1.5" />
        <span className="text-slate-500">{t('generalSettings.companyNameHelp')}</span>
      </label>
      <label className="flex flex-col gap-1 text-sm">
        {t('generalSettings.tagFormat')}
        <input
          value={tagFormat}
          onChange={(e) => setTagFormat(e.target.value.toUpperCase())}
          required
          maxLength={40}
          spellCheck={false}
          className="rounded border px-2 py-1.5 font-mono"
        />
        <span className="text-slate-500">{t('generalSettings.tagFormatHelp')}</span>
        <span>
          {t('generalSettings.example')} <span className="font-mono">{sampleTag(tagFormat)}</span>
        </span>
        <span className="text-slate-500">{t('generalSettings.tagFormatNote')}</span>
      </label>
      <label className="flex flex-col gap-1 text-sm">
        {t('generalSettings.defaultLanguage')}
        <select value={language} onChange={(e) => setLanguage(e.target.value)} className="w-fit rounded border px-2 py-1.5">
          <option value="id">Bahasa Indonesia</option>
          <option value="en">English</option>
        </select>
        <span className="text-slate-500">{t('generalSettings.defaultLanguageHelp')}</span>
      </label>
      {save.isError && <p role="alert" className="text-sm text-red-700">{errorMessage(save.error)}</p>}
      {save.isSuccess && !changed && <p role="status" className="text-sm text-green-700">{t('generalSettings.saved')}</p>}
      <button type="submit" disabled={!changed || save.isPending} className="w-fit rounded bg-slate-900 px-3 py-1.5 text-sm text-white disabled:opacity-50">
        {t('common.save')}
      </button>
    </form>
  )
}

function LogoForm({ settings }: { settings: GeneralSettings }) {
  const { t } = useTranslation()
  const errorMessage = useErrorMessage()
  const queryClient = useQueryClient()
  const logo = useLogo(settings.hasLogo, settings.updatedAt)
  const onSuccess = (data: GeneralSettings) => queryClient.setQueryData(getGetSettingsQueryKey(), data)
  const upload = useUploadLogo({ mutation: { onSuccess } })
  const remove = useDeleteLogo({ mutation: { onSuccess } })
  const error = upload.error ?? remove.error

  return (
    <div className="mt-4 flex flex-col gap-3 rounded border bg-white p-4 text-sm">
      <h2 className="font-medium">{t('generalSettings.logo')}</h2>
      <p className="text-slate-500">{t('generalSettings.logoHelp')}</p>
      {logo ? (
        <img src={logo} alt={t('generalSettings.logoAlt')} className="h-12 w-fit max-w-60 object-contain" />
      ) : (
        <p className="text-slate-500">{t('generalSettings.noLogo')}</p>
      )}
      <div className="flex flex-wrap items-center gap-2">
        <label className="cursor-pointer rounded border px-3 py-1.5 has-[:focus-visible]:ring-2 has-[:focus-visible]:ring-slate-900">
          {t(settings.hasLogo ? 'generalSettings.replaceLogo' : 'generalSettings.uploadLogo')}
          <input
            type="file"
            accept="image/png,image/jpeg"
            className="sr-only"
            disabled={upload.isPending}
            onChange={(e) => {
              const file = e.target.files?.[0]
              e.target.value = ''
              if (file) upload.mutate({ data: { file } })
            }}
          />
        </label>
        {settings.hasLogo && (
          <button
            type="button"
            disabled={remove.isPending}
            onClick={() => window.confirm(t('generalSettings.removeLogoConfirm')) && remove.mutate()}
            className="rounded border border-red-600 px-3 py-1.5 text-red-700"
          >
            {t('generalSettings.removeLogo')}
          </button>
        )}
      </div>
      {error != null && <p role="alert" className="text-red-700">{errorMessage(error)}</p>}
    </div>
  )
}
