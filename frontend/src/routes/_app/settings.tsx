import { createFileRoute, Link, Outlet } from '@tanstack/react-router'
import { useTranslation } from 'react-i18next'
import { type Permission, useCan } from '@/auth/permissions'

/** P14 Settings: one tab per settings page, shown by permission. */
export const Route = createFileRoute('/_app/settings')({
  component: SettingsLayout,
})

const tabs: { to: string; key: string; anyOf: Permission[] }[] = [
  { to: '/settings', key: 'settings', anyOf: ['SETTINGS_MANAGE'] },
  { to: '/settings/roles', key: 'roles', anyOf: ['PERMISSION_MANAGE'] },
  { to: '/settings/categories', key: 'categories', anyOf: ['CATEGORY_MANAGE', 'CATEGORY_DEPRECIATION_EDIT'] },
  { to: '/settings/departments', key: 'departments', anyOf: ['DEPARTMENT_MANAGE', 'DEPARTMENT_COST_CENTRE_EDIT'] },
  { to: '/settings/employees', key: 'employees', anyOf: ['DEPARTMENT_MANAGE'] },
  { to: '/settings/locations', key: 'locations', anyOf: ['LOCATION_MANAGE'] },
  { to: '/settings/audit-log', key: 'auditLog', anyOf: ['AUDIT_LOG_VIEW'] },
]

function SettingsLayout() {
  const { t } = useTranslation()
  const can = useCan()
  return (
    <div>
      <nav className="flex gap-1 border-b bg-white px-6">
        {tabs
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
