import { expect, test } from '@playwright/test'
import { signIn } from './auth.ts'

// SRS §10 criterion 1: each role sees only the pages of the default access matrix. That the API refuses the rest
// with 403 is checked for every endpoint and role by the backend's RbacMatrixTest. Every dev user also holds the
// employee role, which may see its own assets, so everyone has the asset register.
const expected: Record<string, { sidebar: string[]; settings?: string[] }> = {
  admin: {
    sidebar: ['Dashboard', 'Asset register', 'Assignments', 'Audits', 'Depreciation', 'Settings'],
    settings: ['General settings', 'Roles & permissions', 'Categories', 'Departments', 'Employees', 'Locations', 'Audit log'],
  },
  'it.manager': { sidebar: ['Dashboard', 'Asset register', 'Assignments', 'Audits', 'Settings'], settings: ['Categories'] },
  'ga.manager': {
    sidebar: ['Dashboard', 'Asset register', 'Assignments', 'Audits', 'Settings'],
    settings: ['Categories', 'Locations'],
  },
  finance: { sidebar: ['Dashboard', 'Asset register', 'Depreciation', 'Settings'], settings: ['Categories', 'Departments'] },
  'dept.head': { sidebar: ['Dashboard', 'Asset register'] },
  employee: { sidebar: ['Dashboard', 'Asset register'] },
  auditor: { sidebar: ['Dashboard', 'Asset register'] },
}

for (const [user, pages] of Object.entries(expected)) {
  test(`${user} sees only the pages of the access matrix`, async ({ page }) => {
    await signIn(page, user)
    const sidebar = page.locator('aside nav').getByRole('link')
    await expect(sidebar).toHaveText(pages.sidebar)

    if (pages.settings) {
      await sidebar.filter({ hasText: 'Settings' }).click()
      await expect(page.locator('aside ~ div nav').getByRole('link')).toHaveText(pages.settings)
    }
  })
}
