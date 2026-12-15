import { createFileRoute } from '@tanstack/react-router'
import { Placeholder } from '@/components/placeholder'

export const Route = createFileRoute('/_app/assets/')({
  component: Page,
})

function Page() {
  return <Placeholder page="P02" title="assets" />
}
