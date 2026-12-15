# Software Requirements Specification (SRS)
## AssetHub: Asset Management System (Company & IT Assets)

| Item | Value |
|------|-------|
| Document version | 1.0 (draft) |
| Date | 14 December 2026 |
| Author | Stefan Filbert |
| Source | *Asset_Management_System_Spec.md* (actors, pages, features F1–F16) and the AssetHub design canvas (pages 01–16) |
| Status | For review |

---

## 1. Introduction

### 1.1 Purpose
This document states the functional and non-functional requirements of **AssetHub**, a web and mobile-web system to register, assign, maintain, audit, depreciate and dispose of **company assets** (furniture, vehicles, facility equipment) and **IT assets** (laptops, monitors, phones, servers, network devices, software licences). It is the reference for design, development, testing and acceptance.

### 1.2 Scope
In scope:
- Asset register with per-category custom fields, QR labels and CSV import
- Check-out / check-in with a handover form (BAST) and signature
- Approval workflows for asset requests, transfers and disposals
- Maintenance work orders and preventive schedules
- Software licence and subscription tracking
- Stock opname (physical audit) with mobile QR scanning, including offline scanning
- Depreciation, reports and scheduled exports
- Master data: categories, departments, locations, roles and permissions
- Employee self-service on mobile

Out of scope (v1): procurement/purchase orders, accounting general ledger, native iOS/Android apps, multi-tenancy (multiple companies), AI features.

### 1.3 Definitions

| Term | Meaning |
|------|---------|
| **BAST** | *Berita Acara Serah Terima*, the asset handover form signed by giver and receiver |
| **Stock opname** | Periodic physical count of assets per location |
| **Asset tag** | Unique ID printed on the QR label, e.g. `AST-IT-00412` |
| **Book value** | Purchase cost minus accumulated depreciation |
| **STNK** | Indonesian vehicle registration certificate (yearly tax renewal) |
| **PWA** | Progressive Web App: a web app installable to the home screen, with offline support |
| **RBAC** | Role-based access control |
| **IdP** | Identity provider (Keycloak, federating Microsoft Entra ID) |
| **WO / REQ / TRF / DSP** | Work order / asset request / transfer / disposal number prefixes |

### 1.4 References
- Asset_Management_System_Spec.md (feature list F1–F16)
- AssetHub design canvas (screens 01–14, plus 15 Category Management and 16 Department Management)
- UU No. 11/2008 jo. UU No. 1/2024 on Electronic Information and Transactions (UU ITE); PP 71/2019 (electronic signatures)
- Indonesian income tax rules on fixed asset depreciation groups (PMK 72/2023)

---

## 2. Overall Description

### 2.1 Product perspective
AssetHub is a new, standalone internal system. It replaces spreadsheets and paper handover forms. It integrates with the company directory (Entra ID via Keycloak), MDM (Intune/Jamf), helpdesk, HR system, ERP/accounting and email/WhatsApp.

### 2.2 User classes

| Actor | Description | Device |
|-------|-------------|--------|
| Admin | System owner; full access, configuration | Desktop |
| IT Asset Manager | Manages IT assets and licences | Desktop, mobile for scanning |
| GA Asset Manager | Manages company assets, pool cars, facilities | Desktop, mobile for scanning |
| Finance | Cost, depreciation, disposal approval | Desktop |
| Department Head | Approves own department's requests; views own department's assets | Desktop, mobile |
| Employee | Own assets, signs BAST, requests and returns | Mobile (link from email/WhatsApp) |
| Auditor | IT/GA staff assigned to a stock opname | Mobile (often in low-signal areas) |

### 2.3 Operating environment
- **Server**: Linux host (company server or VPS) running Docker; Caddy as reverse proxy with automatic HTTPS.
- **Desktop browsers**: latest 2 versions of Chrome, Edge, Firefox, Safari.
- **Mobile browsers**: Chrome on Android 10+ (including low-to-mid-range phones), Safari on iOS 16.4+.
- **Network**: office LAN/Wi-Fi; warehouses and storerooms may have weak or no signal.

### 2.4 Design and implementation constraints
- Database **PostgreSQL**, backend **Spring Boot**, data access **jOOQ** (fixed by the developer).
- Frontend decision: **React + Vite + TypeScript SPA with a PWA for mobile flows** (see §3 and Appendix A).
- Single developer, so the stack must not add a second server runtime and must reuse skills already held (React, TypeScript).
- UI in **Bahasa Indonesia and English**; currency **Rupiah (Rp)**; time zone **Asia/Jakarta (WIB)**.
- All authorisation enforced on the server; the frontend only hides controls.

### 2.5 Assumptions and dependencies
- Keycloak is the only IdP the app talks to; Entra ID is federated behind Keycloak.
- The company owns or will buy a label printer for 50 × 25 mm QR stickers. **The printer model must be confirmed before label layout work.**
- Existing asset data is in spreadsheets and will be imported once at go-live.
- HR system and ERP integrations are available through an API or scheduled file export; if not, they are deferred.

---

## 3. Technology Stack

### 3.1 Summary

| Layer | Technology | Notes |
|-------|-----------|-------|
| Database | **PostgreSQL 16** | JSONB + GIN indexes for custom fields; `pg_trgm` for search |
| Migrations | **Flyway** | Versioned SQL; jOOQ code generated from the migrated schema |
| Backend | **Java 21, Spring Boot 3.x** | Spring Web (REST), Spring Security (OAuth2 Resource Server, JWT), Bean Validation |
| Data access | **jOOQ** (code generation) | Type-safe SQL, server-side paging/filtering/sorting, dynamic filters |
| API contract | **springdoc-openapi** (OpenAPI 3) | Source for generated frontend client |
| Identity | **Keycloak**, federating **Microsoft Entra ID** | OIDC Authorization Code + PKCE for the SPA |
| Jobs | Spring `@Scheduled` + **ShedLock** (or Quartz) | Depreciation run, reminders, scheduled reports, syncs |
| PDF | **OpenPDF** or **JasperReports** | BAST, audit reports, generated **server-side** |
| Files | **S3-compatible object storage** (e.g. Versity Gateway / MinIO) | Invoices, photos, signed BAST PDFs |
| Excel/CSV | Apache POI, OpenCSV | Import and export |
| Frontend | **React 19 + Vite + TypeScript** | SPA served as static files by Caddy |
| Routing / data | **TanStack Router**, **TanStack Query** | Typed routes; server-state caching |
| Tables | **TanStack Table** | Server-side pagination, sorting, filtering |
| UI kit | **shadcn/ui + Tailwind CSS** | Accessible components |
| Forms | **React Hook Form + Zod** | Multi-step and schema-driven forms (custom fields) |
| API client | **orval** (generated from OpenAPI) | Typed hooks; no hand-written fetch calls |
| Auth (browser) | **oidc-client-ts** | PKCE, silent token renewal |
| Charts | Recharts | Dashboard and reports |
| i18n | react-i18next | Bahasa Indonesia (default) and English |
| PWA | **vite-plugin-pwa (Workbox)** | Installable; offline shell |
| Offline store | **Dexie (IndexedDB)** | Offline stock-opname scan queue |
| QR scanning | **@zxing/browser** (or native BarcodeDetector where available) | Camera via `getUserMedia` over HTTPS |
| Signature | **signature_pad** | Canvas signature (see §7 open issue on legal weight) |
| Proxy / TLS | **Caddy** | Serves `dist/`, proxies `/api` to Spring Boot, automatic HTTPS |
| Containers | **Docker Compose** | `caddy`, `api`, `postgres`, `keycloak`, `object-storage` |
| Tests | JUnit 5, Testcontainers (Postgres), Vitest, Playwright | RBAC matrix tested per role |

### 3.2 Why this frontend (decision record)
- **React + Vite SPA** — Stefan already knows React and TypeScript, so all learning effort goes to Spring Boot and jOOQ. TanStack Table and React Hook Form + Zod match the app's two main patterns: large server-paginated tables and multi-step forms.
- **Not Next.js** — every page is behind SSO, so server rendering and SEO add nothing. It would add a second server runtime competing with Spring for routing and auth.
- **Not Thymeleaf + HTMX** — weak for dynamic custom-field forms, camera scanning and offline queues.
- **Not Flutter web** — poor for dense, selectable data tables, CSV import and print layouts, which make up most of the app.
- **Not Angular/Vue** — a new framework with no gain for this project.
- **PWA, not native** — employees open a link instead of installing an app; no app-store or MDM distribution. If camera scanning proves unreliable on target phones, wrap the same code with **Capacitor** instead of starting a second codebase.

### 3.3 Deployment view

```
Browser / PWA ──HTTPS──► Caddy ──► /            → React static files (dist/)
                               └─► /api/*       → Spring Boot (JWT resource server) ──► PostgreSQL
                               └─► /auth/*      → Keycloak ──(federation)──► Microsoft Entra ID
Spring Boot ──► S3-compatible storage (files) · SMTP / WhatsApp API · MDM · Helpdesk · HR · ERP
```

---

## 4. Functional Requirements

Priority: **M** = Must (MVP) · **S** = Should (Phase 2) · **C** = Could (Phase 3).
Each requirement maps to a feature (F#) and page (P#) from the spec.

### 4.1 Authentication and Authorisation (F16)

| ID | Requirement | Pri |
|----|-------------|-----|
| FR-AUTH-01 | Users sign in with SSO (OIDC Authorization Code + PKCE) through Keycloak; Entra ID accounts are federated. | M |
| FR-AUTH-02 | Roles are taken from Keycloak roles/groups mapped from Entra groups. A user may hold several roles. | M |
| FR-AUTH-03 | Every API endpoint checks permission on the server by role, **asset type** (IT / company) and **department scope**. | M |
| FR-AUTH-04 | `GET /api/me` returns the user's profile, roles and effective permissions; the UI uses it only to show or hide controls. | M |
| FR-AUTH-05 | Access tokens are short-lived (≤ 15 min) with silent renewal; sign-out ends the Keycloak session. | M |
| FR-AUTH-06 | Employees opening a BAST signing link are sent through SSO first, then returned to the signing page. | M |

### 4.2 Category Management (F14, P15)

| ID | Requirement | Pri |
|----|-------------|-----|
| FR-CAT-01 | Create, edit and deactivate categories with name, code, group (IT/Company), parent category, tag prefix, description. | M |
| FR-CAT-02 | Categories form a hierarchy; child categories inherit custom fields and defaults from the parent. | M |
| FR-CAT-03 | Tag prefix must be unique; the running number per prefix is generated by the server without gaps or duplicates under concurrency. | M |
| FR-CAT-04 | Define custom fields per category: label, key, type (text, number, date, dropdown, boolean, encrypted text), required flag, options, display order. | M |
| FR-CAT-05 | Set default depreciation (method, tax group, useful life), default maintenance schedule and "BAST required" per category. | M |
| FR-CAT-06 | A category with assets cannot be deleted, only deactivated; inactive categories are hidden from the Add Asset form. | M |
| FR-CAT-07 | Changing a tag prefix affects only new assets. Changing default depreciation asks: new assets only, or recalculate existing (the latter needs Finance role). | S |
| FR-CAT-08 | Move assets between categories in bulk with a recorded reason. | S |
| FR-CAT-09 | IT Asset Managers manage IT categories only; GA Asset Managers company categories only; Finance edits depreciation fields only. | M |
| FR-CAT-10 | Import/export categories by CSV. | C |

### 4.3 Department Management (F15, P16)

| ID | Requirement | Pri |
|----|-------------|-----|
| FR-DEP-01 | Create, edit and deactivate departments with code, name, parent department, department head, backup approver, cost centre code, sites. | M |
| FR-DEP-02 | Department head is the approver for that department's asset requests; the backup approver is used when the head is marked away. | M |
| FR-DEP-03 | Departments and members sync from the HR system / Entra ID when connected; synced fields are read-only in AssetHub. | S |
| FR-DEP-04 | A department with assets or employees cannot be deleted, only deactivated. | M |
| FR-DEP-05 | Merge or rename a department; assets, employees, open requests and report history move to the target department, old name kept in history. | S |
| FR-DEP-06 | Department detail shows members, assets, total book value, open requests. | S |
| FR-DEP-07 | Finance may edit the cost centre only; Admin has full control. | M |

### 4.4 Locations (F13)

| ID | Requirement | Pri |
|----|-------------|-----|
| FR-LOC-01 | Maintain a site › floor › room hierarchy; each asset has one current location. | M |
| FR-LOC-02 | A location with assets cannot be deleted, only deactivated. | M |

### 4.5 Asset Register and Detail (F2, F3; P02, P03)

| ID | Requirement | Pri |
|----|-------------|-----|
| FR-AST-01 | List assets with server-side pagination (10/25/50/100 per page), sorting and filters: type, category, status, location, department, holder. | M |
| FR-AST-02 | Global search by tag, name, serial, hostname, holder name (partial match). Results in < 1 s for 50,000 assets. | M |
| FR-AST-03 | Tabs: All · IT · Company · Software licences, with counts. | M |
| FR-AST-04 | Book value and cost columns are hidden for users without the "see costs" permission (removed from the API response, not only the UI). | M |
| FR-AST-05 | Filter on custom-field values for the selected category. | S |
| FR-AST-06 | Asset detail shows: header (status, condition, tag, serial, location), IT specs or company custom fields, purchase/warranty/depreciation, current holder and signed BAST, maintenance history, assigned licences, QR label, full history timeline. | M |
| FR-AST-07 | Actions on detail by permission: Edit, Check in, Transfer, Report issue, Print label. | M |
| FR-AST-08 | Export current filtered list to Excel/CSV. | M |
| FR-AST-09 | Asset statuses: Draft → Available → In use → Maintenance → Retired → Disposed. Only valid transitions are allowed (enforced on the server). | M |

### 4.6 Add / Edit Asset and Import (F4, P06)

| ID | Requirement | Pri |
|----|-------------|-----|
| FR-ADD-01 | Multi-step form: (1) type & category, (2) IT details (IT only) or category custom fields, (3) purchase, warranty, depreciation, (4) location & assignment. | M |
| FR-ADD-02 | Asset tag generated on save from the category prefix. | M |
| FR-ADD-03 | Serial number unique per category; duplicate blocks saving. | M |
| FR-ADD-04 | Custom fields render from the category definition; required fields validated on client and server. | M |
| FR-ADD-05 | Depreciation defaults pre-filled from category; editable by roles with permission. | M |
| FR-ADD-06 | Upload invoice/documents (PDF, JPG, PNG, ≤ 10 MB each). | M |
| FR-ADD-07 | "Assign now" option starts the check-out flow and creates a BAST. | M |
| FR-ADD-08 | Save as draft · save and add another · save and print label. | M |
| FR-ADD-09 | Pre-save warnings: missing invoice, empty warranty date. | S |
| FR-ADD-10 | Bulk import by CSV/Excel template: validate every row, show errors per row, import valid rows in one transaction or none (user choice), generate tags. Also used for **go-live data migration**. | M |
| FR-ADD-11 | Link to the MDM record by serial and sync specs (CPU, RAM, storage, OS, hostname, MAC, encryption). | C |

### 4.7 QR Labels

| ID | Requirement | Pri |
|----|-------------|-----|
| FR-QR-01 | Each asset has a QR code encoding a URL `https://<host>/a/<asset-tag>`; scanning opens the asset in the app. | M |
| FR-QR-02 | Print single or bulk labels as PDF sized to the label stock (default 50 × 25 mm), showing tag, name and company line. | M |
| FR-QR-03 | Bulk label printing for selected assets or a whole import batch. | M |

### 4.8 Check-out, Check-in and BAST (F5, F6; P07, P08)

| ID | Requirement | Pri |
|----|-------------|-----|
| FR-CHK-01 | Check out an *Available* asset to an employee, a location, or as a loan with return date. | M |
| FR-CHK-02 | Record check-out date, expected return, condition, location after check-out, accessories, notes. | M |
| FR-CHK-03 | Generate the BAST PDF on the server with a running number `BAST/<IT|GA>/<YYYY>/<MM>/<seq>`. | M |
| FR-CHK-04 | Send the receiver a signing link by email (and WhatsApp when configured). The receiver signs on any device; the signed PDF is stored and attached to the asset history. | M |
| FR-CHK-05 | Signature evidence stored with the PDF: signer identity (from SSO), timestamp, IP, user agent, document hash (SHA-256). | M |
| FR-CHK-06 | Check in: record return date, condition, accessories returned; create a return BAST; asset becomes *Available* or *Maintenance*. | M |
| FR-CHK-07 | Assignments page tabs: Active · Due back · Overdue · Waiting signature · History; row actions check in, send reminder, resend link. | M |
| FR-CHK-08 | Automatic reminders for overdue returns and unsigned BAST (configurable, default after 2 days). | S |
| FR-CHK-09 | Pool car booking as a time-boxed loan with no overlapping bookings. | S |
| FR-CHK-10 | Leavers list (from HR) with assets to return; joiners list with "prepare kit". | C |

### 4.9 Approvals (F7, P09)

| ID | Requirement | Pri |
|----|-------------|-----|
| FR-APR-01 | Three request types: **asset request**, **transfer**, **disposal**, each with a configurable ordered chain of steps. | S |
| FR-APR-02 | Default chains — Request: Dept Head → IT/GA fulfilment. Transfer: asset manager → receiving site confirms. Disposal: GA/IT review → (IT data wipe for IT assets) → Finance → retired. | S |
| FR-APR-03 | Workflow is a server-side state machine; each step stores actor, decision (approve/reject/comment), timestamp. Invalid transitions rejected. | S |
| FR-APR-04 | "Waiting for you" inbox per user; notifications at each step. | S |
| FR-APR-05 | Approving an asset request can start check-out with the request linked. | S |
| FR-APR-06 | Disposal records method (sale, scrap, donation, write-off) and proceeds; asset becomes *Disposed* and leaves active lists. | S |
| FR-APR-07 | Employees see status of their own requests. | S |

### 4.10 Maintenance (F8, P10)

| ID | Requirement | Pri |
|----|-------------|-----|
| FR-MNT-01 | Create work orders: asset, issue, priority, handled by (internal team or vendor), cost, attachments. | S |
| FR-MNT-02 | Statuses: Scheduled · Open · At vendor · Waiting parts · Completed · Cancelled; overdue flagged by due date. | S |
| FR-MNT-03 | While a work order is open and marked "out of service", the asset status is *Maintenance*. | S |
| FR-MNT-04 | Preventive schedules by time interval or usage (e.g. km); work orders auto-created before due date. | S |
| FR-MNT-05 | Employees "Report issue" from self-service → creates a work order request. | S |
| FR-MNT-06 | Helpdesk ticket → work order integration. | C |

### 4.11 Licences and Subscriptions (F9, P11)

| ID | Requirement | Pri |
|----|-------------|-----|
| FR-LIC-01 | Record licences: software, vendor, type (per user / device / host / named / core; subscription or perpetual), seats, cost, renewal date, owner. | C |
| FR-LIC-02 | Assign seats to users or devices; show used vs owned; flag over-allocation. | C |
| FR-LIC-03 | Licence keys stored encrypted at rest; visible only to permitted roles, every view logged. | C |
| FR-LIC-04 | Renewal reminders 60, 30 and 7 days before; renewal calendar. | C |
| FR-LIC-05 | Compliance check against MDM installed-software data; seats held by leavers flagged for reclaim. | C |

### 4.12 Stock Opname / Audits (F10, P12, P04)

| ID | Requirement | Pri |
|----|-------------|-----|
| FR-AUD-01 | Create an audit with name, period, locations in scope; assign auditors per location. | M |
| FR-AUD-02 | Snapshot of expected assets per location is taken when the audit starts. | M |
| FR-AUD-03 | Mobile scan page: scan QR → show asset → *Confirm found* or *Report mismatch* (missing, wrong location, damaged, not registered, serial differs) with optional photo and note. | M |
| FR-AUD-04 | **Offline scanning**: scans are saved in IndexedDB when there is no connection and synced automatically when back online, and by a manual "Sync now" button (iOS has no background sync). | M |
| FR-AUD-05 | Each scan carries a client-generated UUID; the server treats repeated submissions as idempotent. | M |
| FR-AUD-06 | Expected-asset list for the auditor's location is cached on the device when the audit is opened, so lookups work offline. | M |
| FR-AUD-07 | Progress per audit and location: verified / expected, % complete, mismatches. | M |
| FR-AUD-08 | Resolve mismatches with actions: contact holder, update location, open work order, register asset, review. | M |
| FR-AUD-09 | Close audit and produce a PDF report with accuracy %; past audits kept. | M |

### 4.13 Depreciation

| ID | Requirement | Pri |
|----|-------------|-----|
| FR-DPR-01 | Methods: straight-line, declining balance, none. Useful life by tax group (Group 1: 4 yrs, Group 2: 8 yrs, Group 3: 16 yrs, Group 4: 20 yrs) or custom. | M |
| FR-DPR-02 | Monthly depreciation job calculates and stores a row per asset per month (immutable once the month is closed). | M |
| FR-DPR-03 | Book value on any date is derived from stored depreciation rows. | M |
| FR-DPR-04 | Export monthly journal per cost centre for the ERP. | S |

### 4.14 Dashboard and Reports (F1, F11; P01, P13)

| ID | Requirement | Pri |
|----|-------------|-----|
| FR-RPT-01 | Dashboard KPIs: total assets (IT/company), in use + utilisation %, under maintenance, expiring in 30 days, total book value; site filter. Scoped by the user's permissions. | S |
| FR-RPT-02 | "Needs attention" list: warranty/licence expiry, service due, STNK renewal, overdue returns. | S |
| FR-RPT-03 | Recent activity feed from the audit log. | S |
| FR-RPT-04 | Report library: asset register, depreciation schedule, assets per employee, warranty & licence expiry, audit result, maintenance cost; Excel or PDF. | S |
| FR-RPT-05 | Scheduled reports: recipients, frequency, format; delivered by email. | C |

### 4.15 Employee Self-Service (F12, P05)

| ID | Requirement | Pri |
|----|-------------|-----|
| FR-ESS-01 | "My assets" list with since-date and BAST status. | M |
| FR-ESS-02 | Sign pending BAST in-app. | M |
| FR-ESS-03 | Request an asset, start a return, report an issue, scan a QR label. | S |
| FR-ESS-04 | "My requests" with live approval status. | S |
| FR-ESS-05 | Installable as a PWA; usable one-handed on a 360 px wide screen. | M |

### 4.16 Notifications

| ID | Requirement | Pri |
|----|-------------|-----|
| FR-NTF-01 | Email notifications for: BAST to sign, approval needed, decision made, overdue return, renewal/warranty due, maintenance due. | M |
| FR-NTF-02 | WhatsApp channel through a business API provider, configurable per event. | C |
| FR-NTF-03 | Admin configures which events notify which roles and channels. | S |

### 4.17 Audit Log and Settings (F13)

| ID | Requirement | Pri |
|----|-------------|-----|
| FR-LOG-01 | Every create, update, delete, status change, check-out/in, approval decision, permission change and licence-key view is written to an **append-only** audit log: who, when, what, before/after values, IP. | M |
| FR-LOG-02 | Audit log is searchable by user, entity, date; exportable. Only Admin can view it in full. | M |
| FR-SET-01 | Admin edits role-permission matrix (permissions × roles, with scopes: all / IT only / company only / own department / own). | M |
| FR-SET-02 | Admin configures integrations (credentials stored encrypted) and notification rules. | S |
| FR-SET-03 | General settings: company name, logo, tag number format, default language. | M |

---

## 5. Non-Functional Requirements

### 5.1 Performance

| ID | Requirement |
|----|-------------|
| NFR-PER-01 | Asset list API (filtered, paginated) responds in **< 500 ms p95** with 50,000 assets and 50 concurrent users. |
| NFR-PER-02 | Initial SPA load **< 3 s** on 4G for the mobile scan page (route-level code splitting; JS for `/m/*` < 250 KB gzip). |
| NFR-PER-03 | QR scan to "asset shown" **< 1 s** online, **< 300 ms** offline (from cached list). |
| NFR-PER-04 | CSV import of 5,000 rows completes in **< 60 s**. |
| NFR-PER-05 | BAST PDF generated in **< 3 s**. |

### 5.2 Security

| ID | Requirement |
|----|-------------|
| NFR-SEC-01 | HTTPS only (TLS 1.2+), HSTS; Caddy-managed certificates. |
| NFR-SEC-02 | JWT validated on every request (issuer, audience, signature, expiry); no session state on the API. |
| NFR-SEC-03 | Authorisation enforced in the service layer and in jOOQ queries (department/type scope added to every query), never only in the UI. |
| NFR-SEC-04 | Tokens held in memory in the SPA (not `localStorage`); strict Content-Security-Policy; no inline scripts. |
| NFR-SEC-05 | Licence keys and integration secrets encrypted at rest (AES-256-GCM, key from environment/secret store). |
| NFR-SEC-06 | Input validation on server (Bean Validation) for every request; jOOQ bind parameters only (no string-built SQL). |
| NFR-SEC-07 | File uploads: type and size checked, stored outside web root, served through signed short-lived URLs. |
| NFR-SEC-08 | Dependency and container scanning in CI (OWASP Dependency-Check / npm audit / Trivy); no high/critical findings at release. |
| NFR-SEC-09 | Rate limiting on public-facing endpoints (signing links, login redirects). |
| NFR-SEC-10 | Personal data handled under UU PDP (UU 27/2022): only needed employee fields stored; access logged. |

### 5.3 Reliability and Availability

| ID | Requirement |
|----|-------------|
| NFR-REL-01 | Availability **99.5%** during business hours (Mon–Sat, 07:00–20:00 WIB). |
| NFR-REL-02 | PostgreSQL daily full backup + WAL archiving; **RPO ≤ 15 min, RTO ≤ 4 h**; restore tested every quarter. |
| NFR-REL-03 | Object storage (signed BAST, invoices) backed up daily to a second location. |
| NFR-REL-04 | Offline scans are never lost: kept on the device until the server confirms receipt. |
| NFR-REL-05 | Scheduled jobs run once across instances (ShedLock). |

### 5.4 Usability and Accessibility

| ID | Requirement |
|----|-------------|
| NFR-USA-01 | UI in Bahasa Indonesia (default) and English; switchable per user. |
| NFR-USA-02 | WCAG 2.1 AA: keyboard navigation, labels on all inputs, contrast ≥ 4.5:1. |
| NFR-USA-03 | Mobile pages work at 360 px width with touch targets ≥ 44 px. |
| NFR-USA-04 | Dates `DD MMM YYYY`, currency `Rp 1.234.567` (Indonesian locale) by default. |

### 5.5 Maintainability

| ID | Requirement |
|----|-------------|
| NFR-MNT-01 | Database schema changes only through Flyway migrations; jOOQ classes regenerated in the build. |
| NFR-MNT-02 | Frontend API client generated from OpenAPI (orval) in CI; build fails on contract drift. |
| NFR-MNT-03 | Backend test coverage ≥ 70% on services; an automated **RBAC matrix test** checks every endpoint against every role. |
| NFR-MNT-04 | Five reusable UI building blocks: server-paginated table, schema-driven multi-step form, detail page with timeline, approval inbox, KPI card/chart. |
| NFR-MNT-05 | README, architecture overview, runbook (deploy, backup, restore) kept in the repository for handover. |

### 5.6 Scalability
- Up to **50,000 assets**, **2,000 users**, **100 concurrent users** on a single API instance (4 vCPU / 8 GB) and one PostgreSQL instance. The API is stateless so more instances can be added behind Caddy.

### 5.7 Observability
- Structured JSON logs with request ID; Spring Boot Actuator health and metrics (Prometheus format); alert on failed scheduled jobs and failed notification deliveries.

---

## 6. Data Requirements

### 6.1 Core entities

| Entity | Key attributes |
|--------|---------------|
| `asset` | id, tag (unique), name, type (IT/COMPANY), category_id, brand, model, serial, status, condition, location_id, department_id, holder_employee_id, purchase_cost, purchase_date, vendor_id, po_number, warranty_end, depreciation_method, useful_life_months, **custom_fields JSONB**, created/updated audit columns, version (optimistic lock) |
| `category` | id, code, name, group, parent_id, tag_prefix, next_seq, default depreciation, bast_required, active |
| `category_field` | id, category_id, key, label, type, required, options JSONB, sort_order, encrypted |
| `department` | id, code, name, parent_id, head_employee_id, backup_approver_id, cost_centre, source (manual/HR), active |
| `location` | id, parent_id, kind (site/floor/room), name, active |
| `employee` | id, idp_subject, name, email, phone, department_id, job_title, status, last_day |
| `assignment` | id, asset_id, assignee (employee or location), type (permanent/loan), checked_out_at, due_back_at, checked_in_at, condition_out/in, accessories |
| `handover_document` (BAST) | id, number, assignment_id, direction (out/in), pdf_object_key, sha256, status, signed_at, signer evidence JSONB |
| `request` | id, number, type (REQUEST/TRANSFER/DISPOSAL), requester_id, payload JSONB, state |
| `approval_step` | id, request_id, step_no, role/approver, decision, comment, decided_at |
| `work_order` | id, number, asset_id, issue, priority, handler, status, due_at, cost |
| `maintenance_schedule` | id, category_id or asset_id, interval, usage_threshold, next_due |
| `licence`, `licence_seat` | software, vendor, type, seats, cost, renewal_date, key_encrypted; seat → employee or asset |
| `audit` (stock opname), `audit_expected`, `audit_scan` | period, locations, auditors; expected snapshot; scan with client_uuid (unique), result, photo |
| `depreciation_entry` | asset_id, period (YYYY-MM), amount, accumulated, book_value, closed |
| `attachment` | owner entity, object_key, filename, mime, size |
| `audit_log` | id, at, actor_id, action, entity, entity_id, before JSONB, after JSONB, ip — **insert-only** |
| `role_permission` | role, permission, scope |

### 6.2 Data rules
- Custom-field values in `asset.custom_fields` (JSONB) validated on the server against `category_field`; GIN index for filtering.
- Soft delete (deactivate) for master data; hard delete not allowed for assets that have history.
- Optimistic locking (`version`) on asset, request and work order to prevent lost updates.
- **Retention**: assets, BAST and audit log kept for at least **10 years** (to match company document retention for accounting records); disposed assets stay read-only.
- **Go-live migration**: one-time spreadsheet import (FR-ADD-10) with a dry-run report, followed by a first labelling pass per location.

---

## 7. External Interface Requirements

### 7.1 User interfaces
As per the AssetHub design canvas: desktop app shell with left navigation (Dashboard, Asset register, Assignments, Maintenance, Licences, Audits, Approvals, Reports, Settings), top bar with global search, Scan QR and Add asset. Mobile routes under `/m/*`: Home, Scan, My assets, Profile.

### 7.2 API conventions
- REST, JSON, base path `/api/v1`; documented by OpenAPI.
- List endpoints: `?page=&size=&sort=field,asc&filter[...]=`; responses `{ items, page, size, total }`.
- Errors: RFC 7807 Problem Details with a stable `code`.
- Idempotency: `Idempotency-Key` header accepted on create endpoints; required on scan submission.
- Concurrency: `If-Match` with entity version on updates; 409 on conflict.

### 7.3 Integrations

| System | Direction | Purpose | Pri |
|--------|-----------|---------|-----|
| Keycloak (+ Entra ID federation) | In | SSO, users, groups → roles | M |
| SMTP | Out | Email notifications, signing links | M |
| WhatsApp Business API | Out | Reminders, signing links | C |
| MDM (Intune / Jamf) | In | Device specs, installed software | C |
| Helpdesk | In/Out | Tickets ↔ work orders | C |
| HR system | In | Departments, employees, joiners, leavers | S |
| ERP / accounting | Out | Monthly depreciation journal per cost centre | S |

### 7.4 Hardware interfaces
- Phone camera through the browser (`getUserMedia`, HTTPS required).
- Label printer printing PDF at 50 × 25 mm (model to be confirmed).

---

## 8. Open Issues and Risks

| # | Issue / risk | Impact | Action | Owner |
|---|--------------|--------|--------|-------|
| 1 | **Legal weight of the canvas signature.** A drawn signature is an *uncertified* electronic signature under UU ITE / PP 71/2019; it is valid but weaker as evidence than a certified one (e.g. via PSrE such as Privy or PERURI). | BAST may not be enough in a dispute | Confirm with Legal/HR whether SSO identity + drawn signature + hash evidence is acceptable for internal BAST; if not, integrate a certified e-signature provider | Stefan + Legal/HR |
| 2 | **Offline scanning on iOS** — no Background Sync; IndexedDB can be cleared after long inactivity. | Lost or late scans | Manual + on-open sync; warn when unsynced scans exist; test on iOS and low-end Android in week 1 | Stefan |
| 3 | **Custom fields in JSONB** complicate filtering, import and reports. | Slow queries, complex code | Limit filterable custom fields to dropdown/number/date; index with GIN; build the field engine before register filters | Stefan |
| 4 | **Scope vs. one developer.** | Late delivery | Ship MVP (register, add/import, labels, check-out + BAST, self-service, opname) first; Phase 2 and 3 after | Stefan |
| 5 | **Build vs. adopt** (e.g. Snipe-IT) not formally evaluated. | Wasted effort if an existing tool fits | One-page comparison against MVP requirements before coding | Stefan |
| 6 | **Label printer** model and label size unknown. | Label layout rework | Confirm printer with GA before FR-QR-02 | GA |
| 7 | **Bus factor**: system maintained by one person. | Hard to hand over | Runbook, ADRs, CI, generated API docs (NFR-MNT-05) | Stefan |
| 8 | HR and ERP integration availability unknown. | Manual department/employee data | Manual entry + CSV until APIs confirmed | IT / HR / Finance |

---

## 9. Release Plan

| Phase | Content | Requirements |
|-------|---------|--------------|
| **MVP** | Auth & RBAC, categories, departments, locations, asset register & detail, add/import (incl. data migration), QR labels, check-out/check-in + BAST signing, employee self-service, stock opname with offline scanning, depreciation, email notifications, audit log | FR-AUTH, FR-CAT, FR-DEP, FR-LOC, FR-AST, FR-ADD, FR-QR, FR-CHK-01…07, FR-ESS-01/02/05, FR-AUD, FR-DPR-01…03, FR-NTF-01, FR-LOG, FR-SET-01/03 |
| **Phase 2** | Approvals, maintenance, dashboard & reports, HR sync, ERP journal export, reminders | FR-APR, FR-MNT-01…05, FR-RPT-01…04, FR-DEP-03/05/06, FR-DPR-04, FR-CHK-08/09 |
| **Phase 3** | Licences, MDM, helpdesk, WhatsApp, scheduled reports, joiners/leavers | FR-LIC, FR-ADD-11, FR-MNT-06, FR-NTF-02, FR-RPT-05, FR-CHK-10 |

---

## 10. Acceptance Criteria (MVP)

1. A user from each of the 7 roles signs in with Entra ID through Keycloak and sees only the pages in the access matrix; direct API calls outside their permission return **403**.
2. 1,000 assets imported from the migration template with row-level error reporting; tags and QR labels generated and printed.
3. An asset is checked out to an employee; the employee receives the email link, signs on a phone, and the signed BAST PDF (with hash and evidence) appears in the asset history.
4. An auditor scans 50 assets with the phone in airplane mode, reconnects, and all 50 scans reach the server exactly once.
5. Monthly depreciation job produces correct book values for straight-line and declining-balance test cases.
6. Every action in steps 2–5 appears in the audit log with actor, time and before/after values.
7. All NFR-PER targets met in a load test with 50,000 seeded assets.

---

## Appendix A — Frontend Decision (LLM Council summary)

Five independent advisors reviewed the frontend choice. All five picked **React + Vite + TypeScript SPA with a PWA for mobile**, and rejected Next.js (second server, no SSR/SEO benefit behind SSO), Flutter web (weak data tables) and Thymeleaf + HTMX (weak for dynamic forms, camera and offline). Peer review flagged the real risks as backend and process rather than framework: offline opname on iOS, legal weight of drawn signatures, JSONB custom fields, data migration, build-vs-adopt, and maintainability. These are captured in §6.2 and §8.

## Appendix B — Traceability (Feature → Page → Requirements)

| Feature | Page | Requirement IDs |
|---------|------|-----------------|
| F1 Dashboard | P01 | FR-RPT-01…03 |
| F2 Asset register | P02 | FR-AST-01…05, 08, 09 |
| F3 Asset detail | P03 | FR-AST-06, 07 |
| F4 Add asset | P06 | FR-ADD-01…11, FR-QR-01…03 |
| F5 Check out / BAST | P07 | FR-CHK-01…05 |
| F6 Assignments | P08 | FR-CHK-06…10 |
| F7 Approvals | P09 | FR-APR-01…07 |
| F8 Maintenance | P10 | FR-MNT-01…06 |
| F9 Licences | P11 | FR-LIC-01…05 |
| F10 Audits | P12, P04 | FR-AUD-01…09 |
| F11 Reports | P13 | FR-RPT-04, 05, FR-DPR-04 |
| F12 Self-service | P05 | FR-ESS-01…05 |
| F13 Settings | P14 | FR-LOC, FR-SET, FR-LOG, FR-NTF-03 |
| F14 Categories | P15 | FR-CAT-01…10 |
| F15 Departments | P16 | FR-DEP-01…07 |
| F16 Cross-cutting | all | FR-AUTH, FR-NTF, FR-LOG, NFR-* |
