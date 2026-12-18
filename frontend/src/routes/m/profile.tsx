import { createFileRoute } from '@tanstack/react-router'
import { useTranslation } from 'react-i18next'
import { signOut } from '@/auth/oidc'
import { useMe } from '@/auth/permissions'
import { chooseLanguage } from '@/i18n'

export const Route = createFileRoute('/m/profile')({
  component: ProfilePage,
})

const languages = [
  { code: 'id', label: 'Bahasa Indonesia' },
  { code: 'en', label: 'English' },
]

function ProfilePage() {
  const { t, i18n } = useTranslation()
  const { data: me } = useMe()
  return (
    <section className="flex flex-col gap-6 p-4">
      <div>
        <h1 className="text-xl font-semibold">{me?.name ?? me?.username}</h1>
        <p className="text-sm text-slate-500">{me?.email}</p>
      </div>

      <div>
        <h2 className="mb-2 text-sm font-medium text-slate-500">{t('profile.roles')}</h2>
        <ul className="flex flex-wrap gap-2">
          {me?.roles?.map((role) => (
            <li key={role} className="rounded-full bg-slate-100 px-3 py-1 text-sm">
              {t(`roles.${role}`, { defaultValue: role })}
            </li>
          ))}
        </ul>
      </div>

      <fieldset>
        <legend className="mb-2 text-sm font-medium text-slate-500">{t('profile.language')}</legend>
        <div className="grid grid-cols-2 gap-2">
          {languages.map((lang) => (
            <label
              key={lang.code}
              className="flex min-h-11 items-center justify-center rounded border has-[:checked]:border-slate-900 has-[:checked]:font-semibold has-[:focus-visible]:ring-2 has-[:focus-visible]:ring-slate-900"
            >
              <input
                type="radio"
                name="language"
                value={lang.code}
                checked={i18n.language === lang.code}
                onChange={() => void chooseLanguage(lang.code)}
                className="sr-only"
              />
              {lang.label}
            </label>
          ))}
        </div>
      </fieldset>

      <button type="button" onClick={() => void signOut((count) => window.confirm(t('topbar.unsentScans', { count })))} className="min-h-11 rounded border border-red-600 text-red-700">
        {t('topbar.signOut')}
      </button>
    </section>
  )
}
