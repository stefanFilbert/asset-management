// k6 load test for SRS §5.1 (NFR-PER-01/03/04/05) against the seeded 50,000 assets. Started by run.sh.
// Each target is a threshold, so k6 exits non-zero when one is missed.
import http from 'k6/http'
import crypto from 'k6/crypto'
import { check, fail, sleep } from 'k6'

const API = __ENV.API || 'http://localhost:38080/api/v1'
const OIDC = __ENV.OIDC || 'http://localhost:38180/auth/realms/assethub/protocol/openid-connect'
const REDIRECT = __ENV.REDIRECT || 'http://localhost:38080/signin-callback'
const DURATION = __ENV.DURATION || '5m'
const VUS = Number(__ENV.VUS || 50)
const THINK = Number(__ENV.THINK ?? 1) // mean seconds between one user's requests; 0 = as fast as possible
const MONTH = __ENV.MONTH // the month run.sh calculated, yyyy-MM

// Desktop users of the register, each with a different scope: all, IT only, company only, own department, all + costs.
const BROWSERS = ['admin', 'it.manager', 'ga.manager', 'dept.head', 'finance']

const after = (d, s) => `${parseDuration(d) + s}s`

export const options = {
  setupTimeout: '5m',
  scenarios: {
    browse: { executor: 'constant-vus', exec: 'browse', vus: VUS, duration: DURATION },
    import: { executor: 'per-vu-iterations', exec: 'importCsv', vus: 1, iterations: 1, startTime: after(DURATION, 15), maxDuration: '3m' },
    bast: { executor: 'per-vu-iterations', exec: 'bast', vus: 1, iterations: 20, startTime: after(DURATION, 15), maxDuration: '3m' },
  },
  thresholds: {
    'http_req_duration{endpoint:list}': ['p(95)<500'], // NFR-PER-01, 50 concurrent users
    'http_req_duration{endpoint:detail}': ['p(95)<1000'], // NFR-PER-03 online: scan → asset shown
    'http_req_duration{endpoint:import}': ['max<60000'], // NFR-PER-04: 5,000 rows
    'http_req_duration{endpoint:bast-pdf}': ['p(95)<3000'], // NFR-PER-05
    'http_req_failed{scenario:browse}': ['rate<0.01'],
    checks: ['rate>0.99'],
  },
  summaryTrendStats: ['avg', 'med', 'p(90)', 'p(95)', 'p(99)', 'max'],
}

export function setup() {
  const tokens = {}
  for (const user of [...BROWSERS, 'auditor']) tokens[user] = signIn(user)
  const categories = get(tokens.admin, '/categories', 'setup').json()
  const laptop = categories.find((c) => c.code === 'LAPTOP')
  if (!laptop) fail('Seed data missing: run seed.sql first')
  const employees = get(tokens.admin, '/employees?q=Santoso&size=50', 'setup').json('items')
  if (MONTH) { // the first month catches up from each purchase date: the heaviest calculation there is
    const started = Date.now()
    const res = http.post(`${API}/depreciation/periods/${MONTH}/calculate`, null,
      { headers: auth(tokens.finance), tags: { endpoint: 'depreciation-calculate' }, timeout: '240s' })
    console.log(`depreciation ${MONTH}: ${res.status}, ${res.json('assets')} assets in ${Date.now() - started} ms`)
  }
  return { tokens, laptopId: laptop.id, employeeIds: employees.map((e) => e.id) }
}

// --- browse: what people do on the register all day ---

const SEARCHES = ['LT-0', 'MON-01', 'lenovo', 'Dell', 'Budi', 'Siti Wijaya', 'SN1A', 'lt-12', 'printer', 'Core i7', 'B 12']
const STATUSES = ['IN_USE', 'AVAILABLE', 'MAINTENANCE']
const SORTS = ['tag,asc', 'name,asc', 'name,desc', 'purchaseDate,desc', 'updatedAt,desc', 'status,asc']
const PREFIXES = { LT: 10000, PC: 4000, MON: 6000, HP: 4000, PRN: 2000, NET: 2000, SRV: 2000, FUR: 8000, VEH: 2000, AC: 4000, OEQ: 4000, TLS: 4000 }

export function browse(data) {
  const user = BROWSERS[(__VU - 1) % BROWSERS.length]
  const token = data.tokens[user]
  const roll = Math.random()

  if (roll < 0.25) {
    list(token, `page=${rand(20)}&size=25&sort=tag,asc`)
  } else if (roll < 0.4) {
    list(token, `q=${encodeURIComponent(pick(SEARCHES))}&size=25`)
  } else if (roll < 0.55) {
    list(token, `status=${pick(STATUSES)}&group=${pick(['IT', 'COMPANY'])}&locationId=${1 + rand(145)}&size=25&sort=${pick(SORTS)}`)
  } else if (roll < 0.6) {
    list(token, `departmentId=${1 + rand(25)}&categoryId=${1 + rand(12)}&size=100&sort=${pick(SORTS)}`)
  } else if (roll < 0.65) {
    list(token, `page=${200 + rand(1700)}&size=25&sort=${pick(SORTS)}`) // deep pages: large offsets
  } else if (roll < 0.7) {
    get(token, `/assets/counts?status=IN_USE`, 'counts')
  } else if (roll < 0.9) {
    const res = get(token, `/assets/${randomTag()}`, 'detail', [200, 404]) // 404: outside the user's scope
    check(res, { 'detail 200 or 404': (r) => r.status === 200 || r.status === 404 })
  } else if (roll < 0.95) {
    get(token, `/assets/${randomTag()}/history?size=25`, 'history', [200, 404])
  } else if (MONTH && user === 'finance') {
    get(token, `/depreciation/periods/${MONTH}/entries?page=${rand(100)}&size=50`, 'depreciation')
  } else {
    get(token, `/me/assets`, 'me')
  }
  if (THINK > 0) sleep(THINK * (0.5 + Math.random()))
}

function list(token, query) {
  const res = get(token, `/assets?${query}`, 'list')
  check(res, { 'list has items array': (r) => Array.isArray(r.json('items')) })
}

function randomTag() {
  const prefix = pick(Object.keys(PREFIXES))
  return `${prefix}-${String(1 + rand(PREFIXES[prefix] * 0.95)).padStart(5, '0')}`
}

// --- NFR-PER-04: one import of 5,000 rows ---

export function importCsv(data) {
  const run = Date.now().toString(36).toUpperCase()
  let csv = 'name,brand,model,serial,condition,location,department,purchase_cost,purchase_date,custom.ram_gb,custom.cpu\n'
  for (let i = 1; i <= 5000; i++) {
    csv += `Laptop import ${i},Lenovo,ThinkPad T14,IMP-${run}-${i},GOOD,Head Office / 2F / Room 202,D0${1 + (i % 9)},`
      + `"15.500.000",2026-0${1 + (i % 9)}-15,16,Core i5\n`
  }
  const res = http.post(`${API}/imports?categoryId=${data.laptopId}&mode=ALL_OR_NOTHING&dryRun=false`,
    { file: http.file(csv, 'load-test.csv', 'text/csv') },
    { headers: auth(data.tokens['it.manager']), tags: { endpoint: 'import' }, timeout: '120s' })
  check(res, {
    'import 200': (r) => r.status === 200,
    'import created 5,000 assets': (r) => r.status === 200 && r.json('tags').length === 5000,
  }) || console.error(`import: ${res.status} ${res.body.slice(0, 500)}`)
}

// --- NFR-PER-05: check out, then the BAST PDF ---

export function bast(data) {
  const token = data.tokens['it.manager']
  const available = get(token, `/assets?status=AVAILABLE&categoryId=${data.laptopId}&size=1&page=${__ITER}`, 'setup').json('items')[0]
  const out = http.post(`${API}/assignments`, JSON.stringify({
    assetTag: available.tag, employeeId: data.employeeIds[__ITER % data.employeeIds.length], type: 'PERMANENT', condition: 'GOOD',
  }), { headers: { ...auth(token), 'Content-Type': 'application/json' }, tags: { endpoint: 'check-out' } })
  if (!check(out, { 'check-out 201': (r) => r.status === 201 })) return console.error(`check-out: ${out.status} ${out.body}`)
  const pdf = get(token, `/handovers/${out.json('outDocumentId')}/pdf`, 'bast-pdf')
  check(pdf, { 'BAST is a PDF': (r) => r.status === 200 && String(r.headers['Content-Type']).startsWith('application/pdf') })
}

// --- helpers ---

function get(token, path, endpoint, expected = [200]) {
  return http.get(`${API}${path}`, {
    headers: auth(token), tags: { endpoint },
    responseCallback: http.expectedStatuses(...expected),
  })
}

const auth = (token) => ({ Authorization: `Bearer ${token}` })
const rand = (n) => Math.floor(Math.random() * n)
const pick = (xs) => xs[rand(xs.length)]

/** Authorization Code + PKCE through the Keycloak login form, as the SPA does; the realm allows no password grant. */
export function signIn(username) {
  const jar = new http.CookieJar()
  const verifier = hex(crypto.randomBytes(48))
  const challenge = crypto.sha256(verifier, 'base64rawurl')
  const form = http.get(`${OIDC}/auth?client_id=assethub-spa&response_type=code&scope=openid`
    + `&redirect_uri=${encodeURIComponent(REDIRECT)}&code_challenge=${challenge}&code_challenge_method=S256&state=load`,
  { jar, tags: { endpoint: 'sign-in' } })
  const action = form.html().find('#kc-form-login').attr('action')
  if (!action) fail(`No Keycloak login form for ${username}: ${form.status}`)
  const login = http.post(action, { username, password: 'dev', credentialId: '' }, { jar, redirects: 0, tags: { endpoint: 'sign-in' } })
  const code = /[?&]code=([^&]+)/.exec(login.headers.Location || '')
  if (!code) fail(`Sign-in failed for ${username}: ${login.status}`)
  const token = http.post(`${OIDC}/token`, {
    grant_type: 'authorization_code', client_id: 'assethub-spa', code: code[1], redirect_uri: REDIRECT, code_verifier: verifier,
  }, { tags: { endpoint: 'sign-in' } })
  return token.json('access_token')
}

function hex(buffer) {
  return Array.from(new Uint8Array(buffer), (b) => b.toString(16).padStart(2, '0')).join('')
}

function parseDuration(d) {
  const m = /^(\d+)(s|m|h)$/.exec(d)
  if (!m) fail(`DURATION must look like 30s, 5m or 1h, not ${d}`)
  return Number(m[1]) * { s: 1, m: 60, h: 3600 }[m[2]]
}
