import { createFileRoute } from '@tanstack/react-router'
import { Placeholder } from '@/components/placeholder'

export const Route = createFileRoute('/m/assets/')({
  component: Page,
})

function Page() {
  return <Placeholder page="P05" title="mAssets" />
}
