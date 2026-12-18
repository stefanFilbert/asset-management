# Acceptance criteria (SRS §10) and where they are tested

Status at the end of build step 9, 18 Dec 2026. **Automated** means it runs in CI: backend tests with
`./mvnw verify`, browser tests with `npm run e2e`. **On site** lists what can only be checked on the company's
infrastructure or on real phones; do those before go-live and note the result here.

| # | Criterion | Automated | On site |
|---|-----------|-----------|---------|
| 1 | Each of the 7 roles signs in through Keycloak and sees only its pages; API calls outside its permissions return 403 | yes | Entra ID sign-in |
| 2 | 1,000 assets imported with row errors; tags and QR labels generated and printed | yes | printing on the label printer |
| 3 | Check-out, e-mail link, signed on a phone, signed BAST with hash and evidence in the history | yes | signing on real phones |
| 4 | 50 scans in airplane mode reach the server exactly once | yes, at 3 scans in browser offline mode | 50 scans on real phones |
| 5 | Monthly depreciation gives correct book values for straight line and declining balance | yes | Finance confirms the rules |
| 6 | Every action in 2–5 is in the audit log with actor, time, before/after | yes | |
| 7 | All NFR-PER targets met with 50,000 assets | yes, load test | rerun on the production server |

## 1. Roles and access

- Pages: `frontend/e2e/access.spec.ts` signs in as each dev user (admin, it.manager, ga.manager, finance,
  dept.head, employee, auditor) and checks the sidebar and the settings tabs against the default matrix.
  `settings.spec.ts` (finance edits only depreciation and cost centre), `assets.spec.ts` and `imports.spec.ts`
  (a GA manager neither sees nor imports IT assets) check scopes inside pages.
- API: `RbacMatrixTest` calls every endpoint as every role: 401 without a token, 403 without the permission, and
  neither for roles that have it. It fails when a new endpoint has no rule. `RbacMatrixTest.theDatabaseHoldsTheDefaultMatrix`
  keeps the test's matrix equal to the migrations.
- On site: sign in once per role with an Entra ID account in the mapped group (runbook §2, Keycloak setup).

## 2. Import and labels

- `ImportControllerTest.importsMoreRowsThanOneInsertHoldsAndRejectsSerialsAlreadyStored`: 1,100 rows imported,
  a row with a serial already in the register rejected with its row number, consecutive tags.
- `imports.spec.ts`: template download, dry run with row errors, importing only the valid rows, labels for them.
- `LabelControllerTest`, `assets.spec.ts`: QR code on the asset page, label PDF with one 50 × 25 mm page per asset.
- Load test: 5,000 rows in 6.4 s while 50 users browse.
- On site: print a sheet on the label printer and scan a label with a phone.

## 3. Check-out and BAST

- `checkout.spec.ts`: check-out, the e-mail with the link (Mailpit), signing on the link page, the signed PDF,
  check-in, and Checked out / BAST signed / Checked in in the asset history.
- `self-service.spec.ts`: an employee signs a pending BAST in the app at phone size.
- `SignControllerTest.onlyTheReceiverSignsOnceAndTheStoredPdfMatchesItsHash`: SHA-256 of the stored PDF and the
  evidence (method, e-mail, IP).
- On site: the phone checklist below.

## 4. Offline audit

- `opname.spec.ts`: a phone-sized browser goes offline, scans 3 assets, comes back and syncs; the server has each
  scan once; mismatches followed up, audit closed with a report.
- `OpnameControllerTest.scansAreStoredOnceAndCountTowardsProgress`: the same batch sent twice is stored and logged
  once.
- On site: 50 scans on real phones in airplane mode (checklist below).

## 5. Depreciation

- `DepreciationCalculatorTest`: straight line, declining balance (twice the rate on the book value at the start
  of each year), bought mid-year, catching up, a changed cost.
- `DepreciationControllerTest`, `depreciation.spec.ts`: months calculated in order, closed for good, book values
  on the asset.
- On site: **Finance has not yet confirmed the rules**, which were read from PMK 72/2023: depreciation starts in
  the month of purchase with a full month, no residual value; declining balance on the book value at the start of
  the calendar year; what is left is written off in the last month of the useful life; a corrected cost is spread
  over the months left. Finance should check the test cases in `DepreciationCalculatorTest` against their own
  figures.

## 6. Audit log

Every change goes through `AuditLog`, in the same transaction, with the user, time, and before/after as JSON; the
table cannot be updated or deleted (`AuditLogTest`). Tests that check the entries of steps 2–5:

| Action | Test |
|--------|------|
| Import: one CREATE per asset | `ImportControllerTest` |
| Label printed | `LabelControllerTest` (PRINT in the asset history) |
| Check-out, BAST signed, check-in | `checkout.spec.ts` (asset history) |
| Scan received, once | `OpnameControllerTest` |
| Month calculated, recalculated, closed | `DepreciationControllerTest` |
| Asset changes, without secrets | `AssetControllerTest` |

## 7. Performance

`infra/loadtest/run.sh`, results in `infra/loadtest/README.md`: asset list 245 ms p95 (target 500), asset by tag
107 ms, BAST PDF 255 ms, 5,000-row import 6.4 s, 50 users, no errors, on one 6-vCPU VM running everything. Rerun
it on the production server before go-live.

## Phone checklist

On iOS Safari and a low-end Android phone, over HTTPS on the real domain:

- Install the PWA on both; open it offline.
- Sign a pending BAST in the app and from the e-mail link; My assets at 360 px wide.
- Scan QR labels with the camera (Android uses the built-in detector; iOS loads a 123 KB fallback the first time).
- Audit: scan 50 assets in airplane mode, take a photo of a damaged one, reconnect, press Sync now; the audit
  shows 50 scans, each once.
- Reopen the installed app offline: the scan screen opens without sign-in; syncing asks to sign in again.
- iOS: scans still stored after a few days without opening the app.
- Sign out with a scan not yet sent: the app warns first; after signing out, the audit list is gone from the phone.
