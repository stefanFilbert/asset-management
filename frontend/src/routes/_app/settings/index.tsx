import { createFileRoute } from '@tanstack/react-router'
import { Placeholder } from '@/components/placeholder'

export const Route = createFileRoute('/_app/settings/')({
  component: Page,
})

function Page() {
  return <Placeholder page="P14" title="settings" />
}
