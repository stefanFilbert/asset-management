import { devices, expect, test } from '@playwright/test'
import { signIn } from './auth.ts'

// The stack is fresh per run; the suffix only keeps retries from clashing on unique names.
const run = Date.now().toString(36).slice(-5).toUpperCase()
const prefix = `TB${run}`
const tag = `${prefix}-00001`

test('an employee signs a pending BAST on their phone and sees what they hold', async ({ page, browser }) => {
  // The holder is the dev user "auditor": a role with no asset permission still gets self-service
  await signIn(page, 'admin', '/settings/employees')
  await page.getByRole('button', { name: 'Add employee' }).click()
  await page.getByLabel('Name', { exact: true }).fill(`Ani ${run}`)
  await page.getByLabel('Email', { exact: true }).fill('auditor@assethub.local')
  await page.getByRole('button', { name: 'Save' }).click()
  await expect(page.getByRole('cell', { name: `Ani ${run}` })).toBeVisible()

  await page.getByRole('link', { name: 'Categories' }).click()
  await page.getByRole('button', { name: 'Add category · IT' }).click()
  await page.getByLabel('Name', { exact: true }).fill(`Tablet ${run}`)
  await page.getByLabel('Code', { exact: true }).fill(`T${run}`)
  await page.getByLabel('Tag prefix', { exact: true }).fill(prefix)
  await page.getByRole('button', { name: 'Save' }).click()
  await expect(page.getByRole('row', { name: new RegExp(`Tablet ${run}`) })).toBeVisible()

  await page.getByRole('link', { name: 'Add asset' }).click()
  await page.getByRole('radio', { name: 'IT' }).check()
  await page.getByRole('combobox', { name: 'Category' }).selectOption({ label: `Tablet ${run}` })
  await page.getByRole('button', { name: 'Next' }).click()
  await page.getByLabel('Name', { exact: true }).fill(`Tab ${run}`)
  for (let i = 0; i < 2; i++) await page.getByRole('button', { name: 'Next' }).click() // no custom fields
  await page.getByRole('button', { name: 'Save', exact: true }).click()
  await expect(page.getByRole('heading', { name: `Tab ${run}` })).toBeVisible()

  await page.getByRole('link', { name: 'Check out' }).click()
  await page.getByLabel('Employee').fill('Ani')
  await page.getByRole('button', { name: `Ani ${run}` }).click()
  await page.getByLabel('Accessories').fill('Stylus')
  await page.getByRole('button', { name: 'Check out and create BAST' }).click()
  await expect(page.getByRole('heading', { name: /^BAST BAST\/IT\/\S+ created$/ })).toBeVisible()

  // On a 360 px phone: the waiting BAST is on the home page
  const phone = await (await browser.newContext({ ...devices['Pixel 5'], viewport: { width: 360, height: 740 } })).newPage()
  await signIn(phone, 'auditor', '/m', '**/api/v1/me/assets')
  await expect(phone.getByRole('heading', { name: '1 BAST waiting for your signature' })).toBeVisible()
  await expect(phone.getByText('You hold 1 asset')).toBeVisible()
  await phone.getByRole('link', { name: 'Review and sign' }).click()

  await expect(phone.getByText(`${tag} · Tab ${run}`)).toBeVisible()
  await expect(phone.getByText('Stylus')).toBeVisible()
  await phone.getByRole('radio', { name: 'Type my name' }).check()
  await phone.getByLabel('Your full name').fill(`Ani ${run}`)
  await phone.getByLabel('I have checked the details above and agree with them.').check()
  await phone.getByRole('button', { name: 'Sign BAST' }).click()
  await expect(phone.getByText(/^Signed on .+\. Thank you\.$/)).toBeVisible()

  await phone.getByRole('navigation').getByRole('link', { name: 'My assets' }).click()
  const card = phone.getByRole('link', { name: new RegExp(`Tab ${run}`) })
  await expect(card.getByText('Signed', { exact: true })).toBeVisible()
  await card.click()
  await expect(phone.getByRole('heading', { name: `Tab ${run}` })).toBeVisible()
  await expect(phone.getByText(/^Held by you since /)).toBeVisible()
  await expect(phone.getByRole('link', { name: 'View BAST' })).toBeVisible()

  // A scanned QR label opens the mobile view on a phone
  await phone.goto(`/a/${tag}`)
  await expect(phone).toHaveURL(new RegExp(`/m/assets/${tag}$`))
  await expect(phone.getByRole('heading', { name: `Tab ${run}` })).toBeVisible()

  // Nothing to scroll sideways at 360 px (FR-ESS-05)
  expect(await phone.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(360)
})
