import { createFileRoute } from '@tanstack/react-router'
import { Placeholder } from '@/components/placeholder'

export const Route = createFileRoute('/m/audits/$id/scan')({
  component: Page,
})

function Page() {
  const params = Route.useParams()
  return <Placeholder page="P04" title="mOpnameScan" params={params} />
}
