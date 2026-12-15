import { readFile } from 'node:fs/promises'
import { expect, test } from '@playwright/test'
import { signIn } from './auth.ts'

// The stack is fresh per run; the suffix only keeps retries from clashing on unique names.
const run = Date.now().toString(36).slice(-5).toUpperCase()
const prefix = `LT${run}`
const tag = `${prefix}-00001`

test('asset life: add with custom fields, view, edit, history, status, label, register, export', async ({ page }) => {
  await signIn(page, 'admin', '/settings/categories')

  // Category with a required number and an encrypted field
  await page.getByRole('button', { name: 'Add category · IT' }).click()
  await page.getByLabel('Name', { exact: true }).fill(`Laptop ${run}`)
  await page.getByLabel('Code', { exact: true }).fill(`C${run}`)
  await page.getByLabel('Tag prefix', { exact: true }).fill(prefix)
  await page.getByRole('combobox', { name: 'Method' }).selectOption('STRAIGHT_LINE')
  await page.getByRole('button', { name: 'Save' }).click()
  await page.getByRole('row', { name: new RegExp(`Laptop ${run}`) }).getByRole('link', { name: 'Fields' }).click()
  await page.getByRole('button', { name: 'Add field' }).click()
  await page.getByLabel('Label', { exact: true }).fill('RAM (GB)')
  await page.getByRole('combobox', { name: 'Type' }).selectOption('NUMBER')
  await page.getByLabel('Required', { exact: true }).check()
  await page.getByRole('button', { name: 'Add field' }).click()
  await page.getByLabel('Label', { exact: true }).nth(1).fill('BIOS password')
  await page.getByRole('combobox', { name: 'Type' }).nth(1).selectOption('ENCRYPTED_TEXT')
  await page.getByRole('button', { name: 'Save' }).click()
  await expect(page.getByText('Saved.')).toBeVisible()

  await page.getByRole('link', { name: 'Locations' }).click()
  await page.getByRole('button', { name: 'Add site' }).click()
  await page.getByLabel('Name', { exact: true }).fill(`HQ ${run}`)
  await page.getByRole('button', { name: 'Save' }).click()
  await expect(page.getByText(`HQ ${run}`)).toBeVisible()

  // Add asset, four steps
  await page.getByRole('link', { name: 'Add asset' }).click()
  await page.getByRole('radio', { name: 'IT' }).check()
  await page.getByRole('combobox', { name: 'Category' }).selectOption({ label: `Laptop ${run}` })
  await page.getByRole('button', { name: 'Next' }).click()
  await page.getByLabel('Name', { exact: true }).fill(`Dell ${run}`)
  await page.getByLabel('Serial number').fill(`SN-${run}`)
  await page.getByRole('button', { name: 'Next' }).click()
  await expect(page.getByLabel('RAM (GB)')).toHaveJSProperty('validity.valueMissing', true) // browser stops on the required field
  await page.getByLabel('RAM (GB)').fill('16')
  await page.getByLabel('BIOS password').fill('hunter2')
  await page.getByRole('button', { name: 'Next' }).click()
  await page.getByLabel('Purchase cost').fill('15000000')
  await page.getByLabel('Warranty ends').fill('2028-12-31')
  await page.getByRole('button', { name: 'Next' }).click()
  await page.getByRole('combobox', { name: 'Location' }).selectOption({ label: `HQ ${run}` })
  await page.getByRole('button', { name: 'Save', exact: true }).click()

  // Detail
  await expect(page.getByRole('heading', { name: `Dell ${run}` })).toBeVisible()
  await expect(page.getByText(tag, { exact: true })).toBeVisible()
  await expect(page.getByText('Available', { exact: true })).toBeVisible()
  await expect(page.getByText(/Rp\s?15\.000\.000/)).toBeVisible()
  await expect(page.getByText('•••••• (stored encrypted)')).toBeVisible()
  await expect(page.getByText('hunter2')).toHaveCount(0)
  await expect(page.getByRole('img', { name: `QR code for ${tag}` })).toBeVisible()

  // Edit keeps the secret without retyping it; history shows the change
  await page.getByRole('link', { name: 'Edit' }).click()
  await page.getByRole('button', { name: 'Next' }).click()
  await page.getByLabel('Name', { exact: true }).fill(`Dell ${run} 2`)
  for (let i = 0; i < 2; i++) await page.getByRole('button', { name: 'Next' }).click()
  await page.getByRole('button', { name: 'Save', exact: true }).click()
  await expect(page.getByRole('heading', { name: `Dell ${run} 2` })).toBeVisible()
  await expect(page.getByText('•••••• (stored encrypted)')).toBeVisible()
  await expect(page.getByText(`Name: Dell ${run} → Dell ${run} 2`)).toBeVisible()

  // Status change with a reason
  await page.getByRole('button', { name: 'Send to maintenance' }).click()
  await page.getByLabel('Reason (optional)').fill('Battery swollen')
  await page.getByRole('button', { name: /Change status/ }).click()
  await expect(page.getByText('Maintenance', { exact: true }).first()).toBeVisible()
  await expect(page.getByText('Status: Available → Maintenance')).toBeVisible()

  // Label PDF
  const label = page.waitForEvent('download')
  await page.getByRole('button', { name: 'Print label' }).click()
  const pdf = await (await label).path()
  expect((await readFile(pdf)).subarray(0, 5).toString()).toBe('%PDF-')

  // Register: top-bar search, then CSV export of the result
  await page.getByRole('searchbox', { name: /Search tag/ }).first().fill(run)
  await page.getByRole('searchbox', { name: /Search tag/ }).first().press('Enter')
  await expect(page.getByRole('link', { name: tag })).toBeVisible()
  await expect(page.getByRole('button', { name: /^IT/ })).toContainText('(1)')
  const csv = page.waitForEvent('download')
  await page.getByRole('button', { name: 'Export CSV' }).click()
  expect(await readFile(await (await csv).path(), 'utf8')).toContain(`"${tag}","Dell ${run} 2","IT"`)
})

test('a GA manager does not see IT assets', async ({ page }) => {
  await signIn(page, 'ga.manager', `/assets?q=${run}`)
  await expect(page.getByText('Nothing here yet.')).toBeVisible()
  await page.goto(`/assets/${tag}`)
  await expect(page.getByText('Not found, or outside what you can see.')).toBeVisible()
})
