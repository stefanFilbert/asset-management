import { createFileRoute } from '@tanstack/react-router'
import { Placeholder } from '@/components/placeholder'

export const Route = createFileRoute('/_app/settings/categories_/$id')({
  component: Page,
})

function Page() {
  return <Placeholder page="P15" title="categories" />
}
