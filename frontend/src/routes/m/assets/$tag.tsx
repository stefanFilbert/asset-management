import { createFileRoute } from '@tanstack/react-router'
import { Placeholder } from '@/components/placeholder'

export const Route = createFileRoute('/m/assets/$tag')({
  component: Page,
})

function Page() {
  const params = Route.useParams()
  return <Placeholder page="P05" title="mAssetDetail" params={params} />
}
