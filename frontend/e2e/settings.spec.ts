import { expect, test } from '@playwright/test'
import { signIn } from './auth.ts'

// The stack is fresh per run; the suffix only keeps retries from clashing on unique names.
const run = Date.now().toString(36).slice(-5).toUpperCase()

test('admin builds locations, employees, a department and a category with custom fields', async ({ page }) => {
  await signIn(page, 'admin', '/settings/locations')

  // Locations: site › floor › room
  await page.getByRole('button', { name: 'Add site' }).click()
  await page.getByLabel('Name', { exact: true }).fill(`HQ ${run}`)
  await page.getByRole('button', { name: 'Save' }).click()
  // Other specs add sites to the same stack, so stay inside this one
  const site = page.getByRole('listitem').filter({ has: page.getByText(`HQ ${run}`, { exact: true }) }).first()
  await site.getByRole('button', { name: 'Add floor' }).first().click()
  await page.getByLabel('Name', { exact: true }).fill('Floor 1')
  await page.getByRole('button', { name: 'Save' }).click()
  await site.getByRole('button', { name: 'Add room' }).click()
  await page.getByLabel('Name', { exact: true }).fill('Room 101')
  await page.getByRole('button', { name: 'Save' }).click()
  await expect(page.getByText('Room 101')).toBeVisible()

  // Employees
  await page.getByRole('link', { name: 'Employees' }).click()
  for (const name of ['Budi', 'Sari']) {
    await page.getByRole('button', { name: 'Add employee' }).click()
    await page.getByLabel('Name', { exact: true }).fill(`${name} ${run}`)
    await page.getByLabel('Email', { exact: true }).fill(`${name.toLowerCase()}.${run}@example.com`.toLowerCase())
    await page.getByRole('button', { name: 'Save' }).click()
    await expect(page.getByRole('cell', { name: `${name} ${run}` })).toBeVisible()
  }

  // Department with head and backup picked by search, on the new site
  await page.getByRole('link', { name: 'Departments' }).click()
  await page.getByRole('button', { name: 'Add department' }).click()
  await page.getByLabel('Code', { exact: true }).fill(`FIN${run}`)
  await page.getByLabel('Name', { exact: true }).fill(`Finance ${run}`)
  await page.getByLabel('Head', { exact: true }).fill('Budi')
  await page.getByRole('button', { name: new RegExp(`Budi ${run}`) }).click()
  await page.getByLabel('Backup approver', { exact: true }).fill('Sari')
  await page.getByRole('button', { name: new RegExp(`Sari ${run}`) }).click()
  await page.getByLabel(`HQ ${run}`, { exact: true }).check()
  await page.getByRole('button', { name: 'Save' }).click()
  const department = page.getByRole('row', { name: new RegExp(`Finance ${run}`) })
  await expect(department).toContainText(`Budi ${run}`)
  await expect(department).toContainText(`Sari ${run}`)

  // Category with depreciation, a sub-category that inherits, and custom fields on both
  await page.getByRole('link', { name: 'Categories' }).click()
  await page.getByRole('button', { name: 'Add category · IT' }).click()
  await page.getByLabel('Name', { exact: true }).fill(`Laptop ${run}`)
  await page.getByLabel('Code', { exact: true }).fill(`LAP${run}`)
  await page.getByLabel('Tag prefix', { exact: true }).fill(`it-lap${run}`)
  await page.getByRole('combobox', { name: 'Method' }).selectOption('STRAIGHT_LINE')
  await page.getByRole('button', { name: 'Save' }).click()
  const laptop = page.getByRole('row', { name: new RegExp(`Laptop ${run}`) })
  await expect(laptop).toContainText(`IT-LAP${run}`)
  await expect(laptop).toContainText('Straight-line · Group 1 (4 yrs)')

  await laptop.getByRole('link', { name: 'Fields' }).click()
  await page.getByRole('button', { name: 'Add field' }).click()
  await page.getByLabel('Label', { exact: true }).fill('RAM (GB)')
  await expect(page.getByLabel('Key', { exact: true })).toHaveValue('ram_gb')
  await page.getByRole('combobox', { name: 'Type' }).selectOption('NUMBER')
  await page.getByLabel('Required', { exact: true }).check()
  await page.getByRole('button', { name: 'Save' }).click()
  await expect(page.getByText('Saved.')).toBeVisible()

  await page.getByRole('link', { name: '← Categories' }).click()
  await page.getByRole('row', { name: new RegExp(`Laptop ${run}`) }).getByRole('button', { name: 'Add sub-category' }).click()
  await page.getByLabel('Name', { exact: true }).fill(`Gaming laptop ${run}`)
  await page.getByLabel('Code', { exact: true }).fill(`GLP${run}`)
  await page.getByLabel('Tag prefix', { exact: true }).fill(`IT-GLP${run}`)
  await page.getByRole('button', { name: 'Save' }).click()
  const gaming = page.getByRole('row', { name: new RegExp(`Gaming laptop ${run}`) })
  await expect(gaming).toContainText('inherited')

  await gaming.getByRole('link', { name: 'Fields' }).click()
  await expect(page.getByText('Inherited fields')).toBeVisible()
  await expect(page.getByText('ram_gb')).toBeVisible()
  await expect(page.getByText('Straight-line')).toBeVisible()
  await page.getByRole('button', { name: 'Add field' }).click()
  await page.getByLabel('Label', { exact: true }).fill('RAM')
  await page.getByLabel('Key', { exact: true }).fill('ram_gb')
  await page.getByRole('button', { name: 'Save' }).click()
  await expect(page.getByRole('status')).toContainText('A parent or sub-category already uses this key.')
})

test('finance edits depreciation and cost centre only', async ({ page }) => {
  await signIn(page, 'finance', '/settings/categories')
  await expect(page.getByRole('button', { name: /Add category/ })).toHaveCount(0)
  const laptop = page.getByRole('row', { name: /Laptop/ }).first()
  await laptop.getByRole('button', { name: 'Depreciation' }).click()
  await page.getByRole('combobox', { name: 'Tax group' }).selectOption({ label: 'Group 2 (8 yrs)' })
  await page.getByRole('button', { name: 'Save' }).click()
  await expect(page.getByRole('row', { name: /Laptop/ }).first()).toContainText('Group 2 (8 yrs)')

  await page.getByRole('link', { name: 'Departments' }).click()
  await expect(page.getByRole('button', { name: 'Add department' })).toHaveCount(0)
  await page.getByRole('row', { name: /Finance/ }).getByRole('button', { name: 'Edit' }).click()
  await page.getByLabel(/Cost centre/).fill('CC-100')
  await page.getByRole('button', { name: 'Save' }).click()
  await expect(page.getByRole('row', { name: /Finance/ })).toContainText('CC-100')
})

test('employee has no settings', async ({ page }) => {
  await signIn(page, 'employee')
  await expect(page.getByRole('link', { name: 'Settings' })).toHaveCount(0)
})
