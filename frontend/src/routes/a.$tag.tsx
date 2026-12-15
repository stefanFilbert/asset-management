import { createFileRoute, redirect } from '@tanstack/react-router'

/** Target of the QR label URL https://<host>/a/<tag> (FR-QR-01): phones get the mobile view. */
export const Route = createFileRoute('/a/$tag')({
  beforeLoad: ({ params }) => {
    const isPhone = window.matchMedia('(pointer: coarse) and (max-width: 768px)').matches
    throw redirect(
      isPhone
        ? { to: '/m/assets/$tag', params: { tag: params.tag } }
        : { to: '/assets/$tag', params: { tag: params.tag } },
    )
  },
})
