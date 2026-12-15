import { useGetMe } from '@/api/generated'
import type { GrantPermission } from '@/api/generated/openAPIDefinition.schemas'

export type Permission = GrantPermission

/** The signed-in user (GET /api/v1/me), cached for 5 minutes. */
export const useMe = () => useGetMe({ query: { staleTime: 5 * 60_000 } })

/** For showing or hiding controls only; the server checks every call itself (FR-AUTH-04). */
export function useCan() {
  const { data } = useMe()
  return (permission: Permission) => (data?.permissions?.[permission]?.length ?? 0) > 0
}
