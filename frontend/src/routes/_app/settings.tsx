import { createFileRoute, Link, Outlet } from '@tanstack/react-router'
import { useTranslation } from 'react-i18next'
import { useCan } from '@/auth/permissions'
import { settingsTabs } from '@/features/settings/tabs'

/** P14 Settings: the tabs of settingsTabs the user may see, above the page. */
export const Route = createFileRoute('/_app/settings')({
  component: SettingsLayout,
})


function SettingsLayout() {
  const { t } = useTranslation()
  const can = useCan()
  return (
    <div>
      <nav className="flex gap-1 border-b bg-white px-6">
        {settingsTabs
          .filter((tab) => tab.anyOf.some(can))
          .map((tab) => (
            <Link
              key={tab.to}
              to={tab.to}
              activeOptions={{ exact: true }}
              className="-mb-px border-b-2 border-transparent px-3 py-3 text-sm [&.active]:border-slate-900 [&.active]:font-semibold"
            >
              {t(`pages.${tab.key}`)}
            </Link>
          ))}
      </nav>
      <Outlet />
    </div>
  )
}
