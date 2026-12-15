import { createFileRoute } from '@tanstack/react-router'
import { Placeholder } from '@/components/placeholder'

export const Route = createFileRoute('/_app/assets/$tag/edit')({
  component: Page,
})

function Page() {
  const params = Route.useParams()
  return <Placeholder page="P06" title="assetEdit" params={params} />
}
