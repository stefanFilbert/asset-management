import { readFile } from 'node:fs/promises'
import { expect, test } from '@playwright/test'
import { signIn } from './auth.ts'

// The stack is fresh per run; the suffix only keeps retries from clashing on unique names.
const run = Date.now().toString(36).slice(-5).toUpperCase()
const prefix = `MN${run}`

test('import: template, dry run with row errors, import of the valid rows, labels', async ({ page }) => {
  await signIn(page, 'admin', '/settings/categories')

  // Category with a required number field ("Size (inch)" gets the key size_inch), and a site
  await page.getByRole('button', { name: 'Add category · IT' }).click()
  await page.getByLabel('Name', { exact: true }).fill(`Monitor ${run}`)
  await page.getByLabel('Code', { exact: true }).fill(`M${run}`)
  await page.getByLabel('Tag prefix', { exact: true }).fill(prefix)
  await page.getByRole('button', { name: 'Save' }).click()
  await page.getByRole('row', { name: new RegExp(`Monitor ${run}`) }).getByRole('link', { name: 'Fields' }).click()
  await page.getByRole('button', { name: 'Add field' }).click()
  await page.getByLabel('Label', { exact: true }).fill('Size (inch)')
  await page.getByRole('combobox', { name: 'Type' }).selectOption('NUMBER')
  await page.getByLabel('Required', { exact: true }).check()
  await page.getByRole('button', { name: 'Save' }).click()
  await expect(page.getByText('Saved.')).toBeVisible()
  await page.getByRole('link', { name: 'Locations' }).click()
  await page.getByRole('button', { name: 'Add site' }).click()
  await page.getByLabel('Name', { exact: true }).fill(`Depot ${run}`)
  await page.getByRole('button', { name: 'Save' }).click()
  await expect(page.getByText(`Depot ${run}`)).toBeVisible()

  // From the register to the import page; the template is an Excel workbook
  await page.getByRole('link', { name: 'Asset register' }).click()
  await page.getByRole('link', { name: 'Import' }).click()
  await page.getByRole('combobox', { name: 'Category' }).selectOption({ label: `Monitor ${run} (M${run})` })
  const template = page.waitForEvent('download')
  await page.getByRole('button', { name: 'Download template (.xlsx)' }).click()
  const xlsx = await template
  expect(xlsx.suggestedFilename()).toBe(`import-M${run}.xlsx`)
  expect((await readFile(await xlsx.path())).subarray(0, 2).toString()).toBe('PK')

  // Semicolons and Indonesian number and date formats, as Excel with Indonesian settings saves them
  const csv = [
    'name;serial;location;purchase_cost;purchase_date;custom.size_inch',
    `Dell P2422H;${run}-1;Depot ${run};2.750.000;15/01/2025;24`,
    `LG 27UL;${run}-2;Nowhere;abc;;`,
    `Dell P2422H spare;${run}-1;;;;24`,
  ].join('\r\n')
  await page.getByLabel('File', { exact: true }).setInputFiles({ name: `monitors-${run}.csv`, mimeType: 'text/csv', buffer: Buffer.from(csv) })

  await page.getByRole('button', { name: 'Check file' }).click()
  await expect(page.getByText('Checked only, nothing saved: 1 of 3 rows are valid.')).toBeVisible()
  const problems = page.getByRole('table', { name: /Problems/ })
  await expect(problems.getByRole('row', { name: /3 location Not found, or inactive/ })).toBeVisible()
  await expect(problems.getByRole('row', { name: /3 purchase_cost Must be an amount/ })).toBeVisible()
  await expect(problems.getByRole('row', { name: /3 custom.size_inch Required/ })).toBeVisible()
  await expect(problems.getByRole('row', { name: /4 serial This serial number is already used/ })).toBeVisible()

  // Import nothing (the default) leaves everything out; valid rows only imports row 2
  await page.getByRole('button', { name: 'Import', exact: true }).click()
  await expect(page.getByText('Nothing imported. Fix the rows below and upload the file again.')).toBeVisible()
  await page.getByLabel('Import the valid rows, skip the others').check()
  await page.getByRole('button', { name: 'Import', exact: true }).click()
  await expect(page.getByText('Imported 1 of 3 rows; the rows below were skipped.')).toBeVisible()
  await expect(page.getByText(`Tags ${prefix}-00001 to ${prefix}-00001`)).toBeVisible()

  const labels = page.waitForEvent('download')
  await page.getByRole('button', { name: 'Print labels (1)' }).click()
  expect((await readFile(await (await labels).path())).subarray(0, 5).toString()).toBe('%PDF-')

  // History keeps every run; an earlier one can be shown again
  const history = page.getByRole('table').filter({ hasText: 'Valid rows' })
  await expect(history.getByRole('row', { name: new RegExp(`monitors-${run}`) })).toHaveCount(3)
  await history.getByRole('row', { name: /Checked/ }).getByRole('button', { name: `Show result for monitors-${run}.csv` }).click()
  await expect(page.getByText('Checked only, nothing saved: 1 of 3 rows are valid.')).toBeVisible()

  // The imported asset is in the register with the values as typed
  await page.goto(`/assets/${prefix}-00001`)
  await expect(page.getByRole('heading', { name: 'Dell P2422H' })).toBeVisible()
  await expect(page.getByText(/Rp\s?2\.750\.000/).first()).toBeVisible() // cost; book value repeats it (no depreciation)
  await expect(page.getByText(`Depot ${run}`)).toBeVisible()
})

test('a GA manager cannot import IT categories', async ({ page }) => {
  await signIn(page, 'ga.manager', '/assets/import')
  await expect(page.getByRole('heading', { name: 'Import assets' })).toBeVisible()
  await expect(page.getByRole('option', { name: `Monitor ${run} (M${run})` })).toHaveCount(0)
})
