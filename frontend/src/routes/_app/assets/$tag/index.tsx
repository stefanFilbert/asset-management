import { createFileRoute } from '@tanstack/react-router'
import { Placeholder } from '@/components/placeholder'

export const Route = createFileRoute('/_app/assets/$tag/')({
  component: Page,
})

function Page() {
  const params = Route.useParams()
  return <Placeholder page="P03" title="assetDetail" params={params} />
}
