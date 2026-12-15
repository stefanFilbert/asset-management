import { createFileRoute } from '@tanstack/react-router'
import { Placeholder } from '@/components/placeholder'

export const Route = createFileRoute('/_app/audits/$id')({
  component: Page,
})

function Page() {
  const params = Route.useParams()
  return <Placeholder page="P12" title="auditDetail" params={params} />
}
