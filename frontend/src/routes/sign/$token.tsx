import { createFileRoute } from '@tanstack/react-router'
import { requireUser } from '@/auth/oidc'
import { Placeholder } from '@/components/placeholder'

/** BAST signing link from email/WhatsApp: SSO first, then back here (FR-AUTH-06, FR-CHK-04). */
export const Route = createFileRoute('/sign/$token')({
  beforeLoad: ({ location }) => requireUser(location.href),
  component: Page,
})

function Page() {
  return <Placeholder page="P07" title="sign" />
}
