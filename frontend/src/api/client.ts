import { getAccessToken } from '@/auth/oidc'

/** RFC 7807 Problem Details with the stable `code` from SRS §7.2. */
export interface ProblemDetails {
  type?: string
  title?: string
  status: number
  detail?: string
  code?: string
  [key: string]: unknown
}

export class ApiError extends Error {
  readonly problem: ProblemDetails

  constructor(problem: ProblemDetails) {
    super(problem.detail ?? problem.title ?? `HTTP ${problem.status}`)
    this.problem = problem
  }
}

/** Fetch used by every orval-generated hook: adds the bearer token and turns errors into ApiError. */
export async function apiFetch<T>(url: string, init: RequestInit = {}): Promise<T> {
  const headers = new Headers(init.headers)
  const token = await getAccessToken()
  if (token) headers.set('Authorization', `Bearer ${token}`)
  headers.set('Accept', 'application/json, application/problem+json')

  const res = await fetch(url, { ...init, headers })
  if (!res.ok) {
    const isProblem = res.headers.get('Content-Type')?.includes('json')
    throw new ApiError(isProblem ? await res.json() : { status: res.status, title: res.statusText })
  }
  if (res.status === 204) return undefined as T
  return res.json() as Promise<T>
}
