import { readFile } from 'node:fs/promises'
import { expect, test } from '@playwright/test'
import { signIn } from './auth.ts'

// The stack is fresh per run; the suffix only keeps retries from clashing on unique names.
const run = Date.now().toString(36).slice(-5).toUpperCase()
const prefix = `PH${run}`
const tag = `${prefix}-00001`
const MAILPIT = 'http://localhost:28025/api/v1'

test('check-out with BAST signed by email link, then check-in', async ({ page, browser, request }) => {
  await signIn(page, 'admin', '/settings/employees')

  // The receiver: an employee record with the email of the dev user "employee", so their sign-in links to it
  await page.getByRole('button', { name: 'Add employee' }).click()
  await page.getByLabel('Name', { exact: true }).fill(`Eko ${run}`)
  await page.getByLabel('Email', { exact: true }).fill('employee@assethub.local')
  await page.getByRole('button', { name: 'Save' }).click()
  await expect(page.getByRole('cell', { name: `Eko ${run}` })).toBeVisible()

  await page.getByRole('link', { name: 'Categories' }).click()
  await page.getByRole('button', { name: 'Add category · IT' }).click()
  await page.getByLabel('Name', { exact: true }).fill(`Phone ${run}`)
  await page.getByLabel('Code', { exact: true }).fill(`P${run}`)
  await page.getByLabel('Tag prefix', { exact: true }).fill(prefix)
  await page.getByRole('button', { name: 'Save' }).click()
  await expect(page.getByRole('row', { name: new RegExp(`Phone ${run}`) })).toBeVisible()

  await page.getByRole('link', { name: 'Add asset' }).click()
  await page.getByRole('radio', { name: 'IT' }).check()
  await page.getByRole('combobox', { name: 'Category' }).selectOption({ label: `Phone ${run}` })
  await page.getByRole('button', { name: 'Next' }).click()
  await page.getByLabel('Name', { exact: true }).fill(`Pixel ${run}`)
  for (let i = 0; i < 2; i++) await page.getByRole('button', { name: 'Next' }).click() // no custom fields
  await page.getByRole('button', { name: 'Save', exact: true }).click()
  await expect(page.getByRole('heading', { name: `Pixel ${run}` })).toBeVisible()

  // Check out to the employee: the BAST waits for their signature
  await page.getByRole('link', { name: 'Check out' }).click()
  await page.getByLabel('Employee').fill('Eko')
  await page.getByRole('button', { name: `Eko ${run}` }).click()
  await page.getByLabel('Accessories').fill('Charger, case')
  await page.getByRole('button', { name: 'Check out and create BAST' }).click()
  const heading = page.getByRole('heading', { name: /^BAST BAST\/IT\/\d{4}\/\d{2}\/\d{4} created$/ })
  await expect(heading).toBeVisible()
  const number = (await heading.textContent())!.match(/BAST\/IT\/\S+/)![0]
  await expect(page.getByText(`A signing link has been emailed to Eko ${run}.`)).toBeVisible()

  // The email carries the link
  let text = ''
  await expect(async () => {
    const list = await (await request.get(`${MAILPIT}/search?query=${encodeURIComponent(`subject:"${number}"`)}`)).json()
    expect(list.messages.length).toBe(1)
    text = (await (await request.get(`${MAILPIT}/message/${list.messages[0].ID}`)).json()).Text
  }).toPass()
  const signPath = new URL(text.match(/http\S+\/sign\/\S+/)![0]).pathname

  // The receiver signs on their own device after SSO, drawing with the pointer
  const receiver = await (await browser.newContext()).newPage()
  await signIn(receiver, 'employee', signPath, '**/api/v1/sign/*')
  await expect(receiver.getByText(`${tag} · Pixel ${run}`)).toBeVisible()
  await expect(receiver.getByText('Charger, case')).toBeVisible()
  const pad = (await receiver.getByRole('img', { name: /Signature area/ }).boundingBox())!
  await receiver.mouse.move(pad.x + 30, pad.y + 100)
  await receiver.mouse.down()
  await receiver.mouse.move(pad.x + 120, pad.y + 40, { steps: 5 })
  await receiver.mouse.move(pad.x + 220, pad.y + 110, { steps: 5 })
  await receiver.mouse.up()
  await expect(receiver.getByRole('button', { name: 'Sign BAST' })).toBeDisabled() // not yet agreed
  await receiver.getByLabel('I have checked the details above and agree with them.').check()
  await receiver.getByRole('button', { name: 'Sign BAST' }).click()
  await expect(receiver.getByText(/^Signed on .+\. Thank you\.$/)).toBeVisible()
  const signed = receiver.waitForEvent('download')
  await receiver.getByRole('button', { name: 'Download the signed BAST (PDF)' }).click()
  expect((await readFile(await (await signed).path())).subarray(0, 4).toString()).toBe('%PDF')

  // Staff see it signed, check it in, and the asset is available again
  await page.getByRole('navigation').getByRole('link', { name: 'Assignments' }).click()
  const row = page.getByRole('row', { name: new RegExp(tag) })
  await expect(row.getByText('signed', { exact: true })).toBeVisible()
  await row.getByRole('button', { name: 'Check in' }).click()
  const form = page.getByRole('form', { name: `Check in ${tag}` })
  await form.getByRole('combobox', { name: 'Condition' }).selectOption('FAIR')
  await form.getByRole('button', { name: 'Check in and create return BAST' }).click()
  await expect(page.getByText(new RegExp(`^${tag} checked in\\. Return BAST BAST/IT/`))).toBeVisible()
  await page.getByRole('tab', { name: 'History' }).click()
  await expect(page.getByRole('row', { name: new RegExp(tag) })).toBeVisible()

  await page.getByRole('link', { name: tag }).click()
  await expect(page.getByText('Available', { exact: true })).toBeVisible()
  for (const action of ['Checked out', 'BAST signed', 'Checked in']) {
    await expect(page.getByText(action, { exact: true })).toBeVisible()
  }
})
