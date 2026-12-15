import { expect, type Page } from '@playwright/test'

/** Signs in through the Keycloak login page as a dev user (password "dev"), with the UI in English. */
export async function signIn(page: Page, username: string, path = '/') {
  await page.addInitScript(() => localStorage.setItem('assethub.lang', 'en'))
  await page.goto(path)
  await page.locator('#username').fill(username)
  await page.locator('#password').fill('dev')
  const me = page.waitForResponse('**/api/v1/me')
  await page.locator('#kc-login').click()
  expect((await me).status(), 'API must accept the token').toBe(200)
}
