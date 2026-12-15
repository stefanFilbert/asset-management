import { createFileRoute, Link, Outlet } from '@tanstack/react-router'
import { useTranslation } from 'react-i18next'
import { type Permission, useCan } from '@/auth/permissions'

/** P14 Settings: one tab per settings page, shown by permission. */
export const Route = createFileRoute('/_app/settings')({
  component: SettingsLayout,
})

const tabs: { to: string; key: string; permission: Permission }[] = [
  { to: '/settings', key: 'settings', permission: 'SETTINGS_MANAGE' },
  { to: '/settings/roles', key: 'roles', permission: 'PERMISSION_MANAGE' },
  { to: '/settings/categories', key: 'categories', permission: 'CATEGORY_MANAGE' },
  { to: '/settings/departments', key: 'departments', permission: 'DEPARTMENT_MANAGE' },
  { to: '/settings/employees', key: 'employees', permission: 'DEPARTMENT_MANAGE' },
  { to: '/settings/locations', key: 'locations', permission: 'LOCATION_MANAGE' },
  { to: '/settings/audit-log', key: 'auditLog', permission: 'AUDIT_LOG_VIEW' },
]

function SettingsLayout() {
  const { t } = useTranslation()
  const can = useCan()
  return (
    <div>
      <nav className="flex gap-1 border-b bg-white px-6">
        {tabs
          .filter((tab) => can(tab.permission))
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
