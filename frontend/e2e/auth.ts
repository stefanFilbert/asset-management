import { expect, type Page } from '@playwright/test'

/**
 * Signs in through the Keycloak login page as a dev user (password "dev"), with the UI in English. Waits for
 * {@code firstCall}, the first API call of the page at {@code path}, to check that the API accepts the token.
 */
export async function signIn(page: Page, username: string, path = '/', firstCall = '**/api/v1/me') {
  await page.addInitScript(() => localStorage.setItem('assethub.language', 'en'))
  await page.goto(path)
  await page.locator('#username').fill(username)
  await page.locator('#password').fill('dev')
  const me = page.waitForResponse(firstCall)
  await page.locator('#kc-login').click()
  expect((await me).status(), 'API must accept the token').toBe(200)
}
