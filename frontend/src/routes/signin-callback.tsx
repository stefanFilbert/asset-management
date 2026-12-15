import { createFileRoute, redirect } from '@tanstack/react-router'
import { userManager } from '@/auth/oidc'

/** Keycloak redirects here after sign-in; go back to the page the user asked for. */
export const Route = createFileRoute('/signin-callback')({
  beforeLoad: async () => {
    const user = await userManager.signinRedirectCallback()
    const returnTo = (user.state as { returnTo?: string } | undefined)?.returnTo ?? '/'
    throw redirect({ href: returnTo })
  },
})
