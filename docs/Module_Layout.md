# AssetHub: Module Layout

| Item | Value |
|------|-------|
| Document version | 1.0 (draft) |
| Date | 14 December 2026 |
| Author | Stefan Filbert |
| Source | *Asset_Management_System_SRS.md* v1.0 |
| Status | For review |

This document turns the SRS into a code layout: the repository folders, the backend modules (with the tables, endpoints and requirements each one owns), the frontend feature folders and routes, and the rules for how modules may depend on each other.

---

## 1. Architecture in one paragraph

AssetHub is a **modular monolith**: one Spring Boot deployable, split into business modules by Java package, plus one React SPA. This fits a single developer (one runtime, one deploy, one database, see SRS §2.4) and keeps the code divided along the SRS feature lines, so Phase 2 and 3 modules can be added without touching MVP internals. Module boundaries are checked in a test with **Spring Modulith** (`ApplicationModules.verify()`). Spring Modulith is a library, not a new runtime, so it respects the "no second server runtime" constraint. It should be added to the SRS §3.1 stack table.

---

## 2. Repository layout

```
asset-management/
├── backend/                  Spring Boot API (Maven, Java 21)
├── frontend/                 React 19 + Vite + TypeScript SPA / PWA
├── infra/                    Docker Compose, Caddy, Keycloak realm, backup scripts
├── docs/
│   ├── Asset_Management_System_SRS.md
│   ├── Module_Layout.md      (this document)
│   ├── adr/                  Architecture decision records (0001-frontend-react-spa.md, …)
│   ├── architecture.md       Overview for handover (NFR-MNT-05)
│   └── runbook.md            Deploy, backup, restore (NFR-MNT-05, NFR-REL-02)
├── .github/workflows/        CI: backend, frontend, contract-drift, security scan
└── README.md
```

**Build tool: Maven.** The Testcontainers jOOQ codegen Maven plugin starts a throwaway PostgreSQL, runs the Flyway migrations and generates jOOQ classes in one build step. That gives NFR-MNT-01 ("jOOQ classes regenerated in the build") with no running database needed on the build machine.

---

## 3. Backend

### 3.1 Folder tree

```
backend/
├── pom.xml
└── src/
    ├── main/
    │   ├── java/com/assethub/                 (rename to the company's reverse domain)
    │   │   ├── AssetHubApplication.java
    │   │   │
    │   │   ├── shared/                        Shared kernel: technical code, no business rules
    │   │   │   ├── web/                       ProblemDetails handler, PageResponse {items,page,size,total},
    │   │   │   │                              sort/filter parsing, ETag / If-Match support
    │   │   │   ├── idempotency/               Idempotency-Key filter and store (§7.2, FR-AUD-05)
    │   │   │   ├── numbering/                 Gap-free sequences: asset tags, BAST, WO/REQ/TRF/DSP (FR-CAT-03)
    │   │   │   ├── storage/                   S3 client, signed short-lived URLs, attachment table (NFR-SEC-07)
    │   │   │   ├── pdf/                       OpenPDF helpers, fonts, letterhead
    │   │   │   ├── spreadsheet/               Apache POI / OpenCSV readers and writers
    │   │   │   ├── crypto/                    AES-256-GCM for licence keys and secrets (NFR-SEC-05)
    │   │   │   ├── time/                      Clock, Asia/Jakarta zone, Rupiah money type
    │   │   │   └── jobs/                      ShedLock configuration (NFR-REL-05)
    │   │   │
    │   │   ├── access/                        MVP    Auth, roles, permissions, scopes
    │   │   ├── auditlog/                      MVP    Append-only audit log
    │   │   ├── notification/                  MVP    Email (WhatsApp later), notification rules
    │   │   ├── settings/                      MVP    General settings, integration config
    │   │   ├── organisation/                  MVP    Departments and employees
    │   │   ├── location/                      MVP    Site › floor › room
    │   │   ├── category/                      MVP    Categories and the custom-field engine
    │   │   ├── asset/                         MVP    Register, detail, status machine, search, export
    │   │   ├── importing/                     MVP    CSV/Excel import and go-live migration
    │   │   ├── label/                         MVP    QR codes and label PDFs
    │   │   ├── handover/                      MVP    BAST documents, signing links, evidence
    │   │   ├── assignment/                    MVP    Check-out, check-in, loans, reminders
    │   │   ├── depreciation/                  MVP    Monthly run, book value, journal export
    │   │   ├── stockopname/                   MVP    Physical audits with offline scan sync
    │   │   ├── selfservice/                   MVP    Employee "my assets / my requests" facade
    │   │   ├── approval/                      Ph 2   Requests, transfers, disposals, workflow
    │   │   ├── maintenance/                   Ph 2   Work orders, preventive schedules
    │   │   ├── reporting/                     Ph 2   Dashboard KPIs, report library, scheduled reports
    │   │   ├── integration/                   Ph 2/3 hr/, erp/, mdm/, helpdesk/ adapters
    │   │   └── licence/                       Ph 3   Licences, seats, renewals
    │   │
    │   └── resources/
    │       ├── application.yml
    │       ├── db/migration/                  Flyway: V001__access_init.sql, V010__category_init.sql, …
    │       ├── templates/pdf/                 BAST, return BAST, opname report, label layouts
    │       ├── templates/mail/                Email templates (id, en)
    │       └── i18n/                          messages_id.properties, messages_en.properties
    │
    └── test/java/com/assethub/
        ├── ModularityTests.java               ApplicationModules.of(...).verify() + generated module docs
        ├── RbacMatrixTest.java                Every endpoint × every role (NFR-MNT-03)
        ├── support/                           Testcontainers Postgres base class, JWT test tokens
        └── <module>/                          Tests mirror the module packages
```

Folders for Phase 2 and 3 modules are created when that phase starts, not now.

### 3.2 Inside a module

Every business module has the same shape. Spring Modulith treats the module's top-level package as its **public API** and everything in sub-packages as **internal**.

```
asset/
├── package-info.java          @ApplicationModule: display name and allowed dependencies (§3.4)
├── AssetApi.java              Public facade: the only class other modules may call
├── AssetStatus.java           Public types used in the API (enums, records)
├── AssetStatusChanged.java    Events this module publishes, also in the top-level package
├── web/                       @RestController classes and request/response DTOs
└── internal/
    ├── AssetService.java      Use cases, transactions, permission checks
    ├── AssetRepository.java   jOOQ queries (scope conditions applied here)
    ├── AssetStateMachine.java Valid status transitions (FR-AST-09)
    └── …
```

- `web/` calls the module's own `internal/` services; it never calls another module's internals.
- Repositories are the only classes that use the jOOQ `DSLContext` for writes to the module's own tables.
- Events stay in the top-level package so other modules can listen to them. A sub-package such as `events/` would be internal unless marked with `@NamedInterface`.
- Generated jOOQ classes are in `com.assethub.shared.jooq` (under `target/generated-sources`) and are shared by all modules.

### 3.3 Module catalogue

| Module | Responsibility | SRS requirements | Tables owned (SRS §6.1) | REST base (`/api/v1/…`) | Phase |
|--------|----------------|------------------|-------------------------|-------------------------|-------|
| `access` | JWT resource server, Keycloak role mapping, `CurrentUser`, permission checks, jOOQ scope conditions (all / IT / company / own dept / own), role–permission matrix | FR-AUTH-01…06, FR-SET-01, NFR-SEC-02/03 | `role_permission` | `me`, `permissions` | M |
| `auditlog` | Append-only log of every change with before/after values; search and export | FR-LOG-01/02 | `audit_log` | `audit-log` | M |
| `notification` | Send email from templates; per-event routing rules; delivery log; WhatsApp channel later | FR-NTF-01…03 | `notification_rule`, `notification_delivery` | `notification-rules` | M (rules S, WhatsApp C) |
| `settings` | Company name, logo, tag format, default language; encrypted integration credentials | FR-SET-02/03 | `setting`, `integration_config` | `settings` | M |
| `organisation` | Departments (head, backup approver, cost centre, sites) and employees; merge/rename; HR sync target | FR-DEP-01…07 | `department`, `employee` | `departments`, `employees` | M (sync, merge S) |
| `location` | Site › floor › room hierarchy | FR-LOC-01/02 | `location` | `locations` | M |
| `category` | Category tree, tag prefixes, defaults, **custom-field definitions and the validator** used by `asset` and `importing` | FR-CAT-01…09 | `category`, `category_field` | `categories` | M |
| `asset` | Register list/search/filter, detail, add/edit, status state machine, document uploads, history timeline, list export, cost-field masking | FR-AST-01…09, FR-ADD-01…09, FR-ADD-11 | `asset` | `assets` | M (MDM link C) |
| `importing` | Template download, row validation, dry run, all-or-nothing or valid-rows import, go-live migration | FR-ADD-10, FR-CAT-10 | `import_batch`, `import_row_error` | `imports` | M |
| `label` | QR URL `https://<host>/a/<tag>`, single/bulk/batch label PDFs (50 × 25 mm) | FR-QR-01…03 | none | `labels` | M |
| `handover` | BAST PDF generation and numbering, signing tokens and links, signature capture, evidence (SSO identity, time, IP, UA, SHA-256), rate limiting on signing | FR-CHK-03…05, FR-ESS-02, NFR-SEC-09 | `handover_document`, `signing_token` | `handovers`, `sign/{token}` | M |
| `assignment` | Check-out (employee, location, loan), check-in, assignments tabs, reminders, pool car booking, joiners/leavers | FR-CHK-01/02, 06…10 | `assignment`, `booking` | `assignments` | M (reminders, booking S; leavers C) |
| `depreciation` | Monthly job, immutable closed months, book value on a date, ERP journal per cost centre | FR-DPR-01…04, FR-CAT-07 (recalc) | `depreciation_entry`, `depreciation_period` | `depreciation` | M (journal S) |
| `stockopname` | Audit setup, expected snapshot, idempotent scan intake, progress, mismatch resolution, close + PDF report | FR-AUD-01…09 | `opname`, `opname_expected`, `opname_scan` | `opnames` | M |
| `selfservice` | Thin read facade for employees: my assets, pending BAST, my requests, report issue | FR-ESS-01…04 | none | `me/assets`, `me/requests` | M (requests S) |
| `approval` | Request/transfer/disposal types, configurable step chains, state machine, "waiting for you" inbox, disposal recording | FR-APR-01…07 | `request`, `approval_step`, `approval_chain` | `requests`, `approvals` | S |
| `maintenance` | Work orders, statuses, out-of-service link to asset status, preventive schedules | FR-MNT-01…06 | `work_order`, `maintenance_schedule` | `work-orders`, `maintenance-schedules` | S (helpdesk C) |
| `reporting` | Dashboard KPIs, needs-attention list, activity feed, report library, scheduled reports | FR-RPT-01…05 | `report_schedule` | `dashboard`, `reports` | S (scheduled C) |
| `integration` | Adapters: `hr/` (departments, employees, leavers), `erp/` (journal delivery), `mdm/` (specs, installed software), `helpdesk/` (tickets) | §7.3 | `sync_run` | `integrations` | S / C |
| `licence` | Licences, seats, encrypted keys with view logging, renewals, compliance | FR-LIC-01…05 | `licence`, `licence_seat` | `licences` | C |

**Naming change from the SRS:** the stock opname tables are named `opname`, `opname_expected` and `opname_scan` instead of `audit`, `audit_expected` and `audit_scan`. This avoids confusion with `audit_log` in code, logs and the API. The UI can still say "Audits".

### 3.4 Dependency rules

Modules depend downward only. Each module's `package-info.java` lists its allowed dependencies, and `ModularityTests` fails the build when code breaks them. A module may call the public API of any module in a lower layer. It may never call a module in a higher layer or a module's `internal` package.

```
Layer 5  Facades     selfservice · reporting (read-only)
Layer 4  Workflows   approval · maintenance · stockopname · licence · importing · label
Layer 3  Operations  assignment → handover
Layer 2  Core        asset · depreciation
Layer 1  Master data category · location · organisation
Layer 0  Platform    access · auditlog · notification · settings · integration (adapters only) · shared
```

How the cross-module cases in the SRS fit these rules:

| Situation | How it is done |
|-----------|----------------|
| Check-out sets asset to *In use*; work order sets *Maintenance*; disposal sets *Disposed* | The caller uses `AssetApi.changeStatus(...)`. `asset` owns the state machine and rejects invalid transitions (FR-AST-09). |
| Check-out needs a BAST | `assignment` calls `HandoverApi.create(...)`. When the receiver signs, `handover` publishes `HandoverSigned`; `assignment` listens to it. |
| Approving a request starts a check-out (FR-APR-05) | `approval` calls `AssignmentApi.checkOut(...)` with the request ID. |
| Category depreciation default changed with "recalculate" (FR-CAT-07) | `category` publishes `CategoryDepreciationChanged`; `depreciation` listens to it. |
| Every change must be in the audit log (FR-LOG-01) | Services call `AuditLog.record(...)` **in the same transaction** as the change, so the log can never disagree with the data. |
| Notifications | Services call `NotificationApi.send(eventCode, recipients, model)` and the message is sent **after commit**. Spring Modulith's event publication registry keeps the message until it is sent, so a crash or SMTP outage does not lose it. |
| Register list shows book value and holder name (FR-AST-01/04) | **Read-side exception:** list and search queries may use jOOQ to join other modules' tables read-only (for example `depreciation_entry`, `employee`). Writes always go through the owning module. Every such join is listed in the module's `package-info.java`. |
| `reporting` | Read-only jOOQ queries across all tables. It never writes to another module's tables. |
| Department and type scope (NFR-SEC-03) | `access` gives the user's scopes per permission (`CurrentUser.scopes`); each module turns them into jOOQ `Condition`s on its own columns (for assets: `asset/internal/AssetAccess`) and adds them to every query. Own-department and own scopes find the user's employee through `OrganisationApi.employeeOf`, linked by verified email. `RbacMatrixTest` checks the result. |

### 3.5 Database migrations

- One Flyway folder: `backend/src/main/resources/db/migration`.
- One global version sequence, with the module name in the file name: `V{nnn}__{module}_{change}.sql`, for example `V012__category_add_bast_required.sql`.
- `V001` enables the extensions (`pg_trgm`) and creates shared tables (`attachment`, numbering sequences, ShedLock).
- Each module's tables appear in the order of the build plan in §6.

---

## 4. Frontend

### 4.1 Folder tree

```
frontend/
├── package.json
├── vite.config.ts                vite-plugin-pwa, route-level code splitting
├── orval.config.ts               Generates src/api from the backend OpenAPI document
└── src/
    ├── main.tsx
    ├── app/                      Providers (QueryClient, auth, i18n), router instance, error boundary
    ├── routes/                   TanStack Router file routes: thin, they only compose features (§4.2)
    ├── routeTree.gen.ts          Generated by the router plugin on dev/build; committed so editors type-check
    ├── api/
    │   ├── generated/            orval output: do not edit (NFR-MNT-02)
    │   └── client.ts             Fetch wrapper: bearer token, ProblemDetails → typed errors, If-Match
    ├── auth/                     oidc-client-ts setup, in-memory tokens, useMe(), <Can permission=…>
    ├── components/
    │   ├── ui/                   shadcn/ui components
    │   ├── data-table/           Server-paginated table (NFR-MNT-04 #1)
    │   ├── schema-form/          Multi-step form + custom-field renderer (#2)
    │   ├── detail-page/          Detail layout + history timeline (#3)
    │   ├── approval-inbox/       Inbox list + decision dialog (#4, Phase 2)
    │   ├── kpi/                  KPI card and chart wrappers (#5)
    │   ├── qr-scanner/           @zxing/browser or BarcodeDetector camera view
    │   └── signature-pad/        signature_pad wrapper
    ├── features/                 One folder per backend module: components, hooks, Zod schemas
    │   ├── assets/  categories/  departments/  locations/  imports/  labels/
    │   ├── assignments/  handover/  depreciation/  opname/  self-service/
    │   ├── settings/  audit-log/  notifications/
    │   └── approvals/  maintenance/  reports/  licences/        (Phase 2/3)
    ├── offline/
    │   ├── db.ts                 Dexie schema: cached expected assets, scan queue
    │   ├── scan-queue.ts         Enqueue with client UUID; delete only on server confirmation (NFR-REL-04)
    │   └── sync.ts               Sync on reconnect, on app open, and "Sync now" (FR-AUD-04)
    ├── i18n/                     id.json (default), en.json
    └── lib/                      Formatting (Rp 1.234.567, DD MMM YYYY, WIB), utilities
```

### 4.2 Routes

Desktop routes use the app shell (left navigation and top bar). Mobile routes under `/m/*` use the mobile shell and form their own code-split bundle, which must stay under 250 KB gzip (NFR-PER-02).

| Route | Page | Feature folder |
|-------|------|----------------|
| `/` | P01 Dashboard | `reports` (Phase 2; MVP shows a simple start page) |
| `/assets` | P02 Asset register | `assets` |
| `/assets/new`, `/assets/$tag/edit` | P06 Add / edit asset | `assets` |
| `/assets/import` | P06 Import | `imports` |
| `/assets/$tag` | P03 Asset detail | `assets` |
| `/assets/$tag/check-out` | P07 Check out / BAST | `assignments`, `handover` |
| `/assignments` | P08 Assignments | `assignments` |
| `/approvals` | P09 Approvals | `approvals` |
| `/maintenance` | P10 Maintenance | `maintenance` |
| `/licences` | P11 Licences | `licences` |
| `/audits`, `/audits/$id` | P12 Stock opname | `opname` |
| `/reports` | P13 Reports | `reports` |
| `/settings/*` | P14 Settings (general, locations, roles, notifications, integrations, audit log) | `settings`, `locations`, `audit-log` |
| `/settings/categories` | P15 Category management | `categories` |
| `/settings/departments` | P16 Department management | `departments` |
| `/a/$tag` | QR landing: opens `/m/assets/$tag` on phones, `/assets/$tag` on desktop | `assets` |
| `/sign/$token` | BAST signing page (after SSO, FR-AUTH-06) | `handover` |
| `/signin-callback` | Return from Keycloak sign-in, then back to the page asked for | `auth/` |
| `/m` | P05 Mobile home | `self-service` |
| `/m/assets`, `/m/assets/$tag` | P05 My assets | `self-service` |
| `/m/bast/$id` | P05 Sign a pending BAST in the app (FR-ESS-02) | `handover` |
| `/m/scan` | QR scan | `assets` |
| `/m/audits/$id/scan` | P04 Opname scan (works offline) | `opname` |
| `/m/profile` | Profile, language | `self-service` |

---

## 5. Infrastructure

```
infra/
├── docker-compose.yml            caddy, api, postgres, keycloak, object-storage
├── docker-compose.dev.yml        Local dependencies only: Postgres, Keycloak + dev users, object storage, Mailpit
├── caddy/Caddyfile               Serves frontend/dist, proxies /api → api, /auth → keycloak; HSTS, CSP
├── keycloak/realm-assethub.json  Realm, SPA client (PKCE), API audience, 7 roles, 15-min access tokens
├── keycloak/dev/                 Dev users, one per role (password "dev"); never mounted in production
├── postgres/init/                Creates the Keycloak database on first start
└── backup/                       Daily full backup + WAL, object storage copy, restore script (NFR-REL-02/03)
```

CI (`.github/workflows/`):

| Workflow | Steps |
|----------|-------|
| `backend.yml` | Build, jOOQ codegen via Testcontainers, unit + integration tests, `ModularityTests`, `RbacMatrixTest`, coverage gate ≥ 70% on services |
| `frontend.yml` | Type check, lint, Vitest, build, bundle-size check for `/m/*` |
| `contract.yml` (later) | Export OpenAPI from the backend, run orval, fail if `src/api/generated` changes (NFR-MNT-02) |
| `security.yml` (later) | OWASP Dependency-Check, `npm audit`, Trivy image scan (NFR-SEC-08) |
| `e2e.yml` (later) | Playwright against the Compose stack (acceptance criteria in SRS §10) |

---

## 6. Build order (MVP)

The order follows the dependency layers and the SRS risk list (custom-field engine before register filters, offline scanning tested early on real phones).

| Step | Modules | Delivers |
|------|---------|----------|
| 1 | `shared`, `access`, `auditlog`, infra | Sign-in through Keycloak, `/api/v1/me`, scope conditions, audit log, CI with `ModularityTests` |
| 2 | `organisation`, `location`, `category` | Master data, custom-field engine and validator (SRS §8 risk 3) |
| 3 | `asset`, `label` | Register, detail, add/edit, status machine, QR labels |
| 4 | `importing` | Import template and go-live migration dry run |
| 5 | `handover`, `assignment`, `notification` | Check-out/in, BAST PDF, signing by email link |
| 6 | `selfservice` + `/m/*` shell | My assets, sign BAST on phone, PWA install |
| 7 | `stockopname` + `offline/` | Opname with offline scan queue (spike on iOS and low-end Android in week 1, SRS §8 risk 2) |
| 8 | `depreciation`, `settings` | Monthly run, book values, general settings |
| 9 | Hardening | Load test with 50,000 assets, RBAC matrix complete, runbook, acceptance tests |

Phase 2 adds `approval`, `maintenance`, `reporting` and `integration/hr`, `integration/erp`. Phase 3 adds `licence` and the remaining adapters.

---

## 7. Open points

1. **Base package name**: `com.assethub` is a placeholder; replace it with the company's reverse domain before the first commit of code.
2. **Spring Modulith** must be added to SRS §3.1 if this layout is accepted.
3. **Table renames** (`audit*` → `opname*`) must be reflected in SRS §6.1.
4. **Spring Boot 4.2, not 3.x**: the 3.x line no longer gets open-source support and Spring Initializr no longer offers it. The skeleton uses Boot 4.2.0 on Java 21; SRS §3.1 must be updated.
