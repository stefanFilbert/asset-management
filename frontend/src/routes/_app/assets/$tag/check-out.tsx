import { createFileRoute } from '@tanstack/react-router'
import { Placeholder } from '@/components/placeholder'

export const Route = createFileRoute('/_app/assets/$tag/check-out')({
  component: Page,
})

function Page() {
  const params = Route.useParams()
  return <Placeholder page="P07" title="checkOut" params={params} />
}
