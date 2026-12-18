import { devices, expect, test } from '@playwright/test'
import { signIn } from './auth.ts'

// The stack is fresh per run; the suffix only keeps retries from clashing on unique names.
const run = Date.now().toString(36).slice(-5).toUpperCase()
const prefix = `OP${run}`
const tags = [1, 2, 3].map((n) => `${prefix}-0000${n}`)

test('an audit is scanned offline on a phone, synced once, followed up and closed with a report', async ({ page, browser }) => {
  test.setTimeout(120_000)
  page.on('dialog', (d) => void d.accept())
  await signIn(page, 'admin', '/settings/categories')

  await page.getByRole('button', { name: 'Add category · IT' }).click()
  await page.getByLabel('Name', { exact: true }).fill(`Monitor ${run}`)
  await page.getByLabel('Code', { exact: true }).fill(`M${run}`)
  await page.getByLabel('Tag prefix', { exact: true }).fill(prefix)
  await page.getByRole('button', { name: 'Save' }).click()
  await expect(page.getByRole('row', { name: new RegExp(`Monitor ${run}`) })).toBeVisible()

  await page.getByRole('link', { name: 'Locations' }).click()
  await page.getByRole('button', { name: 'Add site' }).click()
  await page.getByLabel('Name', { exact: true }).fill(`Store ${run}`)
  await page.getByRole('button', { name: 'Save' }).click()
  await expect(page.getByText(`Store ${run}`)).toBeVisible()

  await page.getByRole('link', { name: 'Employees' }).click()
  await page.getByRole('button', { name: 'Add employee' }).click()
  await page.getByLabel('Name', { exact: true }).fill(`Budi ${run}`)
  await page.getByLabel('Email', { exact: true }).fill(`opname-${run.toLowerCase()}@example.com`)
  await page.getByRole('button', { name: 'Save' }).click()
  await expect(page.getByRole('cell', { name: `Budi ${run}` })).toBeVisible()

  for (let i = 0; i < 3; i++) {
    await page.getByRole('link', { name: 'Add asset' }).click()
    await page.getByRole('radio', { name: 'IT' }).check()
    await page.getByRole('combobox', { name: 'Category' }).selectOption({ label: `Monitor ${run}` })
    await page.getByRole('button', { name: 'Next' }).click()
    await page.getByLabel('Name', { exact: true }).fill(`Screen ${i + 1}`)
    for (let j = 0; j < 2; j++) await page.getByRole('button', { name: 'Next' }).click() // no custom fields
    await page.getByRole('combobox', { name: 'Location' }).selectOption({ label: `Store ${run}` })
    await page.getByRole('button', { name: 'Save', exact: true }).click()
    await expect(page.getByText(tags[i], { exact: true })).toBeVisible()
  }

  // Set up the audit and start it
  await page.getByRole('navigation').getByRole('link', { name: 'Audits' }).click()
  await page.getByRole('button', { name: 'New audit' }).click()
  await page.getByLabel('Name', { exact: true }).fill(`Q4 ${run}`)
  await page.getByLabel('From', { exact: true }).fill('2026-12-01')
  await page.getByLabel('To', { exact: true }).fill('2026-12-31')
  await page.getByRole('combobox', { name: 'Location' }).selectOption({ label: `Store ${run}` })
  await page.getByLabel('Add auditor').fill('Budi')
  await page.getByRole('button', { name: `Budi ${run}` }).click()
  await page.getByRole('button', { name: 'Save draft' }).click()
  await expect(page.getByRole('heading', { name: `Q4 ${run}` })).toBeVisible()
  await page.getByRole('button', { name: 'Start audit' }).click()
  await expect(page.getByText('In progress', { exact: true })).toBeVisible()
  await expect(page.getByText('0 / 3 (0 %)')).toBeVisible()

  // On a phone: open the audit while online, so its list is kept on the phone
  const context = await browser.newContext({ ...devices['Pixel 5'], viewport: { width: 360, height: 740 } })
  const phone = await context.newPage()
  phone.on('dialog', (d) => void d.accept())
  await signIn(phone, 'it.manager', '/m', '**/api/v1/me/assets')
  await phone.getByRole('link', { name: new RegExp(`Q4 ${run}`) }).click()
  await expect(phone.getByRole('tab', { name: 'Not scanned (3)' })).toBeVisible()

  // Offline (FR-AUD-04): every scan waits on the phone
  await context.setOffline(true)
  await expect(phone.getByText(/^Offline/)).toBeVisible()
  const lookUp = async (tag: string) => {
    await phone.getByLabel('Or type the tag').fill(tag)
    await phone.getByRole('button', { name: 'Look up' }).click()
  }
  await lookUp(tags[0].toLowerCase())
  await phone.getByRole('button', { name: 'Confirm found' }).click()
  await expect(phone.getByText(`${tags[0]}: Found saved.`)).toBeVisible()

  await lookUp(tags[1])
  await phone.getByRole('button', { name: 'Report a problem' }).click()
  await phone.getByRole('radio', { name: 'Damaged' }).check()
  await phone.getByLabel('Note').fill('Cracked screen')
  await phone.getByRole('button', { name: 'Save report' }).click()

  await lookUp(`NOPE${run}`)
  await expect(phone.getByText('Not on the list for this location.')).toBeVisible()
  await phone.getByRole('radio', { name: 'Not registered in AssetHub' }).check()
  await phone.getByRole('button', { name: 'Save report' }).click()

  await phone.getByRole('listitem').filter({ hasText: tags[2] }).getByRole('button', { name: 'Missing' }).click()
  await expect(phone.getByText('4 scans waiting to sync')).toBeVisible()
  await expect(phone.getByRole('tab', { name: 'Not scanned (0)' })).toBeVisible()

  // Back online: the queue empties by itself, each scan stored once
  await context.setOffline(false)
  await expect(phone.getByText('all scans sent')).toBeVisible()

  // Signing out leaves nothing of the audit on the phone, which may be shared
  await phone.getByRole('link', { name: 'Profile' }).click()
  await phone.getByRole('button', { name: 'Sign out' }).click()
  await expect(phone.locator('#username')).toBeVisible() // back at the sign-in page
  const cached = await phone.evaluate(
    () =>
      new Promise<number>((resolve, reject) => {
        const open = indexedDB.open('assethub-offline')
        open.onerror = () => reject(open.error)
        open.onsuccess = () => {
          const stores = ['opnames', 'expected', 'scanQueue']
          const tx = open.result.transaction(stores)
          const counts = stores.map((s) => tx.objectStore(s).count())
          tx.oncomplete = () => resolve(counts.reduce((sum, r) => sum + r.result, 0))
        }
      }),
  )
  expect(cached, 'rows left in IndexedDB').toBe(0)
  await context.close()

  // Tokens live in memory only, so move within the app instead of reloading
  await page.getByRole('link', { name: '← Audits' }).click()
  await page.getByRole('link', { name: `Q4 ${run}` }).click()
  await expect(page.getByText('2 / 3 (66 %)')).toBeVisible()
  const mismatches = page.getByRole('table').nth(1)
  await expect(mismatches.getByRole('row')).toHaveCount(4) // header + damaged, missing, not registered
  await expect(mismatches.getByText('“Cracked screen”')).toBeVisible()

  const unregistered = mismatches.getByRole('row').filter({ hasText: `NOPE${run}` })
  await unregistered.getByRole('button', { name: 'Resolve' }).click()
  await unregistered.getByRole('combobox', { name: 'Follow-up' }).selectOption('REVIEW')
  await unregistered.getByPlaceholder('Note').fill('Visitor laptop')
  await unregistered.getByRole('button', { name: 'Save' }).click()
  await expect(mismatches.getByRole('row')).toHaveCount(3) // open only

  await page.getByRole('button', { name: 'Close audit' }).click()
  await expect(page.getByText('Closed', { exact: true }).first()).toBeVisible()
  await expect(page.getByText('33.33 %')).toBeVisible()
  const download = page.waitForEvent('download')
  await page.getByRole('button', { name: 'Download report' }).click()
  expect((await download).suggestedFilename()).toBe(`opname-Q4-${run}.pdf`)
})
