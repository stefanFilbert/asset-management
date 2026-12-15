import { createFileRoute } from '@tanstack/react-router'
import { Placeholder } from '@/components/placeholder'

export const Route = createFileRoute('/m/profile')({
  component: Page,
})

function Page() {
  return <Placeholder page="P05" title="mProfile" />
}
