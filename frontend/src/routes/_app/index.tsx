import { createFileRoute } from '@tanstack/react-router'
import { Placeholder } from '@/components/placeholder'

export const Route = createFileRoute('/_app/')({
  component: Page,
})

function Page() {
  return <Placeholder page="P01" title="dashboard" />
}
