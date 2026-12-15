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
  const res = await send(url, init, 'application/json, application/problem+json')
  if (res.status === 204) return undefined as T
  return res.json() as Promise<T>
}

/** For file endpoints (CSV export, label PDF, QR SVG), which the generated JSON client cannot read. */
export async function apiBlob(url: string, init: RequestInit = {}): Promise<Blob> {
  return (await send(url, init, '*/*')).blob()
}

/** Hands a downloaded file to the browser as a save. */
export function saveBlob(blob: Blob, filename: string) {
  const href = URL.createObjectURL(blob)
  const a = Object.assign(document.createElement('a'), { href, download: filename })
  a.click()
  setTimeout(() => URL.revokeObjectURL(href), 10_000)
}

async function send(url: string, init: RequestInit, accept: string): Promise<Response> {
  const headers = new Headers(init.headers)
  const token = await getAccessToken()
  if (token) headers.set('Authorization', `Bearer ${token}`)
  headers.set('Accept', accept)

  const res = await fetch(url, { ...init, headers })
  if (!res.ok) {
    const isProblem = res.headers.get('Content-Type')?.includes('json')
    throw new ApiError(isProblem ? await res.json() : { status: res.status, title: res.statusText })
  }
  return res
}
