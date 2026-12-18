import { createFileRoute, Link, Outlet, useNavigate } from '@tanstack/react-router'
import { useTranslation } from 'react-i18next'
import { requireUser, signOut } from '@/auth/oidc'
import { type Permission, useCan, useMe } from '@/auth/permissions'
import { useGeneralSettings, useLogo } from '@/features/settings/general'

/** Desktop app shell: left navigation and top bar (SRS §7.1). */
export const Route = createFileRoute('/_app')({
  beforeLoad: ({ location }) => requireUser(location.href),
  component: DesktopShell,
})

// An item shows when the user has any of its permissions; none listed = everyone.
const nav: { to: string; key: string; anyOf: Permission[] }[] = [
  { to: '/', key: 'dashboard', anyOf: [] },
  { to: '/assets', key: 'assets', anyOf: ['ASSET_VIEW'] },
  { to: '/assignments', key: 'assignments', anyOf: ['ASSET_CHECKOUT'] },
  { to: '/audits', key: 'audits', anyOf: ['OPNAME_MANAGE'] },
  { to: '/depreciation', key: 'depreciation', anyOf: ['DEPRECIATION_VIEW'] },
  {
    to: '/settings',
    key: 'settings',
    anyOf: [
      'SETTINGS_MANAGE', 'PERMISSION_MANAGE', 'AUDIT_LOG_VIEW', 'CATEGORY_MANAGE', 'CATEGORY_DEPRECIATION_EDIT',
      'DEPARTMENT_MANAGE', 'DEPARTMENT_COST_CENTRE_EDIT', 'LOCATION_MANAGE',
    ],
  },
]

function DesktopShell() {
  const { t } = useTranslation()
  const { data: me } = useMe()
  const can = useCan()
  const navigate = useNavigate()
  const { data: settings } = useGeneralSettings()
  const logo = useLogo(settings?.hasLogo, settings?.updatedAt)
  return (
    <div className="flex min-h-screen bg-slate-50 text-slate-900">
      <aside className="w-60 shrink-0 bg-slate-900 p-4 text-slate-100">
        <div className="mb-6 flex items-center gap-2">
          {logo && <img src={logo} alt="" className="h-8 max-w-16 rounded bg-white object-contain p-0.5" />}
          <span className="text-lg font-bold">{settings?.companyName ?? 'AssetHub'}</span>
        </div>
        <nav className="flex flex-col gap-1">
          {nav
            .filter((item) => item.anyOf.length === 0 || item.anyOf.some(can))
            .map((item) => (
              <Link
                key={item.to}
                to={item.to}
                activeOptions={{ exact: item.to === '/' }}
                className="rounded px-3 py-2 hover:bg-slate-800 [&.active]:bg-slate-700"
              >
                {t(`nav.${item.key}`)}
              </Link>
            ))}
        </nav>
      </aside>
      <div className="flex flex-1 flex-col">
        <header className="flex items-center gap-3 border-b bg-white px-6 py-3">
          <form
            role="search"
            className="flex-1"
            onSubmit={(e) => {
              e.preventDefault()
              const q = String(new FormData(e.currentTarget).get('q') ?? '').trim()
              void navigate({ to: '/assets', search: q ? { q } : {} })
            }}
          >
            <input name="q" type="search" aria-label={t('topbar.search')} placeholder={t('topbar.search')} className="w-full rounded border px-3 py-2" />
          </form>
          <Link to="/m/scan" className="rounded border px-3 py-2">{t('topbar.scanQr')}</Link>
          {can('ASSET_EDIT') && (
            <Link to="/assets/new" className="rounded bg-slate-900 px-3 py-2 text-white">{t('topbar.addAsset')}</Link>
          )}
          <span className="text-sm text-slate-600">{me?.name ?? me?.username}</span>
          <button type="button" onClick={() => void signOut((count) => window.confirm(t('topbar.unsentScans', { count })))} className="rounded border px-3 py-2">
            {t('topbar.signOut')}
          </button>
        </header>
        <main className="flex-1">
          <Outlet />
        </main>
      </div>
    </div>
  )
}
