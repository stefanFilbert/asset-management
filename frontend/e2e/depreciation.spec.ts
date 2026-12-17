import { deflateSync } from 'node:zlib'
import { expect, type Page, test } from '@playwright/test'
import { signIn } from './auth.ts'

// The stack is fresh per run, and only this spec calculates depreciation months.
const run = Date.now().toString(36).slice(-5).toUpperCase()
const prefix = `DP${run}`
const tag = `${prefix}-00001`

const monthLabel = new Intl.DateTimeFormat('id-ID', { month: 'short', year: 'numeric', timeZone: 'UTC' })
const ym = (d: Date) => `${d.getUTCFullYear()}-${String(d.getUTCMonth() + 1).padStart(2, '0')}`
const now = new Date(new Date().toLocaleString('en-US', { timeZone: 'Asia/Jakarta' }))
const lastEnded = new Date(Date.UTC(now.getFullYear(), now.getMonth() - 1, 1))
const first = new Date(Date.UTC(now.getFullYear(), now.getMonth() - 2, 1))
const label = (d: Date) => monthLabel.format(d)
// straight line over 4 years from January 2025: Rp 250.000 a month
const monthsUpToFirst = (first.getUTCFullYear() - 2025) * 12 + first.getUTCMonth() + 1
const rupiah = (n: number) => new RegExp(`Rp\\s?${n.toLocaleString('id-ID').replaceAll('.', '\\.')}(?!\\d)`)

/** A 2 × 2 PNG, enough for the logo check. */
function png() {
  const crc = (buf: Buffer) => {
    let c = ~0
    for (const b of buf) {
      c ^= b
      for (let k = 0; k < 8; k++) c = (c >>> 1) ^ (0xedb88320 & -(c & 1))
    }
    return ~c >>> 0
  }
  const chunk = (type: string, data: Buffer) => {
    const body = Buffer.concat([Buffer.from(type), data])
    const out = Buffer.alloc(12 + data.length)
    out.writeUInt32BE(data.length, 0)
    body.copy(out, 4)
    out.writeUInt32BE(crc(body), 8 + data.length)
    return out
  }
  const header = Buffer.alloc(13)
  header.writeUInt32BE(2, 0)
  header.writeUInt32BE(2, 4)
  header.set([8, 2, 0, 0, 0], 8) // 8-bit RGB
  const pixels = Buffer.from([0, 200, 0, 0, 200, 0, 0, 0, 0, 0, 200, 0, 0, 200, 0, 0])
  return Buffer.concat([
    Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]),
    chunk('IHDR', header),
    chunk('IDAT', deflateSync(pixels)),
    chunk('IEND', Buffer.alloc(0)),
  ])
}

const accept = (page: Page) => page.once('dialog', (d) => void d.accept())

test('admin sets the company name and logo, and a depreciating asset', async ({ page }) => {
  await signIn(page, 'admin', '/settings', '**/api/v1/settings')

  // General settings: a bad tag format is refused, the preview follows the field
  const format = page.getByLabel('Asset tag format')
  await expect(format).toHaveValue('{PREFIX}-{NNNNN}')
  await expect(page.getByText('AST-LPT-00042')).toBeVisible()
  await format.fill('{PREFIX}{NNNNN}')
  await expect(page.getByText('AST-LPT00042')).toBeVisible()
  await page.getByRole('button', { name: 'Save' }).click()
  await expect(page.getByRole('alert')).toContainText('next to {PREFIX}')
  await format.fill('{PREFIX}-{NNNNN}')
  await page.getByLabel('Company name').fill(`PT Uji ${run}`)
  await page.getByRole('button', { name: 'Save' }).click()
  await expect(page.getByRole('status')).toHaveText('Settings saved.')
  await expect(page.getByRole('complementary').getByText(`PT Uji ${run}`)).toBeVisible()

  await page.getByText('Upload logo').locator('input[type=file]').setInputFiles({ name: 'logo.png', mimeType: 'image/png', buffer: png() })
  await expect(page.getByRole('img', { name: 'Company logo' })).toBeVisible()
  accept(page)
  await page.getByRole('button', { name: 'Remove logo' }).click()
  await expect(page.getByText('No logo yet.')).toBeVisible()

  // A category depreciating over 4 years and an asset bought in January 2025
  await page.getByRole('link', { name: 'Categories' }).click()
  await page.getByRole('button', { name: 'Add category · IT' }).click()
  await page.getByLabel('Name', { exact: true }).fill(`Printer ${run}`)
  await page.getByLabel('Code', { exact: true }).fill(`P${run}`)
  await page.getByLabel('Tag prefix', { exact: true }).fill(prefix)
  await page.getByRole('combobox', { name: 'Method' }).selectOption('STRAIGHT_LINE')
  await page.getByRole('combobox', { name: 'Tax group' }).selectOption({ label: 'Group 1 (4 yrs)' })
  await page.getByRole('button', { name: 'Save' }).click()
  await expect(page.getByRole('row', { name: new RegExp(`Printer ${run}`) })).toBeVisible()

  await page.getByRole('link', { name: 'Add asset' }).click()
  await page.getByRole('radio', { name: 'IT' }).check()
  await page.getByRole('combobox', { name: 'Category' }).selectOption({ label: `Printer ${run}` })
  await page.getByRole('button', { name: 'Next' }).click()
  await page.getByLabel('Name', { exact: true }).fill(`Printer ${run}`)
  await page.getByRole('button', { name: 'Next' }).click()
  await page.getByLabel('Purchase cost').fill('12000000')
  await page.getByLabel('Purchase date').fill('2025-01-15')
  await page.getByRole('button', { name: 'Next' }).click()
  await page.getByRole('button', { name: 'Save', exact: true }).click()
  await expect(page.getByText(tag, { exact: true })).toBeVisible()
  await expect(page.getByText('Not calculated yet').first()).toBeVisible()
})

test('finance calculates, closes and continues months; book values show on the asset', async ({ page }) => {
  await signIn(page, 'finance', '/depreciation', '**/api/v1/depreciation/periods')
  await expect(page.getByText('No month has been calculated yet.')).toBeVisible()

  // The first month catches up from the purchase date
  await page.getByLabel('First month').fill(ym(first))
  await page.getByRole('button', { name: `Calculate ${label(first)}` }).click()
  const firstRow = page.getByRole('row', { name: new RegExp(label(first)) })
  await expect(firstRow).toContainText('Open')
  await page.getByLabel('Tag or name').fill(tag)
  await page.getByRole('button', { name: 'Search' }).click()
  const entry = page.getByRole('row', { name: new RegExp(tag) })
  await expect(entry).toContainText(rupiah(250_000))
  await expect(entry).toContainText(rupiah(12_000_000 - 250_000 * monthsUpToFirst))

  // Close it for good, then the next month continues from it
  accept(page)
  await page.getByRole('button', { name: `Close ${label(first)}` }).click()
  await expect(firstRow).toContainText('Closed')
  await page.getByRole('button', { name: `Calculate ${label(lastEnded)}` }).click()
  await expect(page.getByRole('row', { name: new RegExp(label(lastEnded)) })).toContainText('Open')
  await expect(page.getByText(`${label(lastEnded)} is open.`, { exact: false })).toBeVisible()

  // Asset detail: book value now, stored months, and the book value on a date
  await page.getByLabel('Tag or name').fill(tag)
  await page.getByRole('button', { name: 'Search' }).click()
  await page.getByRole('link', { name: tag }).click()
  const after = 12_000_000 - 250_000 * (monthsUpToFirst + 1)
  await expect(page.getByText(rupiah(after)).first()).toBeVisible()
  // the end of the first month, and a day before the next one ends, give the first month's figure
  const firstEnd = new Date(Date.UTC(first.getUTCFullYear(), first.getUTCMonth() + 1, 0)).toISOString().slice(0, 10)
  await page.getByLabel('Book value on').fill(firstEnd)
  await expect(page.getByTestId('book-value-on')).toHaveText(rupiah(12_000_000 - 250_000 * monthsUpToFirst))
  await page.getByLabel('Book value on').fill(`${ym(lastEnded)}-15`)
  await expect(page.getByTestId('book-value-on')).toHaveText(rupiah(12_000_000 - 250_000 * monthsUpToFirst))
  await page.getByLabel('Book value on').fill('2024-12-31')
  await expect(page.getByTestId('book-value-on')).toHaveText('Not calculated yet')

  // Register: book value next to the cost
  const topSearch = page.getByRole('banner').getByRole('searchbox')
  await topSearch.fill(tag)
  await topSearch.press('Enter')
  await expect(page.getByRole('row', { name: new RegExp(tag) })).toContainText(rupiah(after))
})
