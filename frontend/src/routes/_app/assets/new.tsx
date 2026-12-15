import { createFileRoute } from '@tanstack/react-router'
import { Placeholder } from '@/components/placeholder'

export const Route = createFileRoute('/_app/assets/new')({
  component: Page,
})

function Page() {
  return <Placeholder page="P06" title="assetNew" />
}
