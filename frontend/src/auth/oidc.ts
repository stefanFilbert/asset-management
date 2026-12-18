import { InMemoryWebStorage, UserManager, WebStorageStateStore } from 'oidc-client-ts'

const origin = window.location.origin

/**
 * OIDC Authorization Code + PKCE against Keycloak (FR-AUTH-01).
 * Tokens are kept in memory only (NFR-SEC-04); renewal uses the refresh token, so no iframe is needed.
 */
export const userManager = new UserManager({
  authority: `${origin}/auth/realms/assethub`,
  client_id: 'assethub-spa',
  redirect_uri: `${origin}/signin-callback`,
  post_logout_redirect_uri: origin,
  scope: 'openid profile email',
  userStore: new WebStorageStateStore({ store: new InMemoryWebStorage() }),
  automaticSilentRenew: true,
})

export async function getAccessToken(): Promise<string | undefined> {
  const user = await userManager.getUser()
  return user && !user.expired ? user.access_token : undefined
}

/** Use in a route's beforeLoad. Sends the user to SSO and back to the page they asked for (FR-AUTH-06). */
export async function requireUser(returnTo: string) {
  const user = await userManager.getUser()
  if (user && !user.expired) return user
  await userManager.signinRedirect({ state: { returnTo } })
  return new Promise<never>(() => {}) // the browser is leaving the page
}

/**
 * Ends the Keycloak session too, not just the local one (FR-AUTH-05), and removes the audits and scans cached on
 * this device. Scans the server has not confirmed would be lost, so the user is asked first.
 */
export async function signOut(confirmLosingScans: (count: number) => boolean) {
  const { clearOfflineData, unsentScans } = await import('@/offline/db') // keeps Dexie out of the entry chunk
  const unsent = await unsentScans()
  if (unsent > 0 && !confirmLosingScans(unsent)) return
  await clearOfflineData()
  await userManager.signoutRedirect()
}
