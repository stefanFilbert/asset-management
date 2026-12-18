import type { Permission } from '@/auth/permissions'

/** P14 Settings: one tab per settings page, shown when the user has any of its permissions. */
export const settingsTabs: { to: string; key: string; anyOf: Permission[] }[] = [
  { to: '/settings', key: 'settings', anyOf: ['SETTINGS_MANAGE'] },
  { to: '/settings/roles', key: 'roles', anyOf: ['PERMISSION_MANAGE'] },
  { to: '/settings/categories', key: 'categories', anyOf: ['CATEGORY_MANAGE', 'CATEGORY_DEPRECIATION_EDIT'] },
  { to: '/settings/departments', key: 'departments', anyOf: ['DEPARTMENT_MANAGE', 'DEPARTMENT_COST_CENTRE_EDIT'] },
  { to: '/settings/employees', key: 'employees', anyOf: ['DEPARTMENT_MANAGE'] },
  { to: '/settings/locations', key: 'locations', anyOf: ['LOCATION_MANAGE'] },
  { to: '/settings/audit-log', key: 'auditLog', anyOf: ['AUDIT_LOG_VIEW'] },
]
