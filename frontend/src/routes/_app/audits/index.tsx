import { createFileRoute } from '@tanstack/react-router'
import { Placeholder } from '@/components/placeholder'

export const Route = createFileRoute('/_app/audits/')({
  component: Page,
})

function Page() {
  return <Placeholder page="P12" title="audits" />
}
