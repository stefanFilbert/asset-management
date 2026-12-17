import { createFileRoute, Link, Outlet } from '@tanstack/react-router'
import { useTranslation } from 'react-i18next'
import { requireUser } from '@/auth/oidc'
import { useGeneralSettings } from '@/features/settings/general'

/**
 * Mobile shell for /m/*: one-handed use at 360 px, touch targets ≥ 44 px (FR-ESS-05, NFR-USA-03). Without a
 * connection it opens without signing in, so opname scans can still be queued (FR-AUD-04); they are sent after the
 * auditor signs in again.
 */
export const Route = createFileRoute('/m')({
  beforeLoad: ({ location }) => (navigator.onLine ? requireUser(location.href) : undefined),
  component: MobileShell,
})

const tabs = [
  { to: '/m', key: 'home' },
  { to: '/m/scan', key: 'scan' },
  { to: '/m/assets', key: 'myAssets' },
  { to: '/m/profile', key: 'profile' },
] as const

function MobileShell() {
  const { t } = useTranslation()
  useGeneralSettings() // the company's default language
  return (
    <div className="flex min-h-dvh flex-col bg-white text-slate-900">
      <main className="flex-1 pb-16">
        <Outlet />
      </main>
      <nav className="fixed inset-x-0 bottom-0 grid grid-cols-4 border-t bg-white pb-[env(safe-area-inset-bottom)]">
        {tabs.map((tab) => (
          <Link
            key={tab.to}
            to={tab.to}
            activeOptions={{ exact: tab.to === '/m' }}
            className="flex h-14 items-center justify-center text-sm [&.active]:font-semibold"
          >
            {t(`mobile.${tab.key}`)}
          </Link>
        ))}
      </nav>
    </div>
  )
}
