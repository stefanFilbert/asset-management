import { createFileRoute, Link, Outlet } from '@tanstack/react-router'
import { useTranslation } from 'react-i18next'
import { requireUser } from '@/auth/oidc'

/** Desktop app shell: left navigation and top bar (SRS §7.1). */
export const Route = createFileRoute('/_app')({
  beforeLoad: ({ location }) => requireUser(location.href),
  component: DesktopShell,
})

const nav = [
  { to: '/', key: 'dashboard' },
  { to: '/assets', key: 'assets' },
  { to: '/assignments', key: 'assignments' },
  { to: '/audits', key: 'audits' },
  { to: '/settings', key: 'settings' },
] as const

function DesktopShell() {
  const { t } = useTranslation()
  return (
    <div className="flex min-h-screen bg-slate-50 text-slate-900">
      <aside className="w-60 shrink-0 bg-slate-900 p-4 text-slate-100">
        <div className="mb-6 text-lg font-bold">AssetHub</div>
        <nav className="flex flex-col gap-1">
          {nav.map((item) => (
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
          <input
            type="search"
            aria-label={t('topbar.search')}
            placeholder={t('topbar.search')}
            className="flex-1 rounded border px-3 py-2"
          />
          <Link to="/m/scan" className="rounded border px-3 py-2">{t('topbar.scanQr')}</Link>
          <Link to="/assets/new" className="rounded bg-slate-900 px-3 py-2 text-white">{t('topbar.addAsset')}</Link>
        </header>
        <main className="flex-1">
          <Outlet />
        </main>
      </div>
    </div>
  )
}
