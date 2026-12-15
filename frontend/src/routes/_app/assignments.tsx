import { createFileRoute } from '@tanstack/react-router'
import { Placeholder } from '@/components/placeholder'

export const Route = createFileRoute('/_app/assignments')({
  component: Page,
})

function Page() {
  return <Placeholder page="P08" title="assignments" />
}
