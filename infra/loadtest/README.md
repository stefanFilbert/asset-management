# Load test

Checks the performance targets of SRS §5.1 with 50,000 assets (SRS §10 criterion 7):

| Target | Requirement | How it is measured |
|--------|-------------|--------------------|
| NFR-PER-01 | Asset list < 500 ms p95, 50 concurrent users | 50 users for 5 minutes: pages, search, filters, sorts, deep pages |
| NFR-PER-03 | Scan → asset shown < 1 s online | Asset detail by tag, as the scan page calls it |
| NFR-PER-04 | 5,000-row CSV import < 60 s | One import into Laptop after the browsing |
| NFR-PER-05 | BAST PDF < 3 s | 20 check-outs, each followed by its BAST PDF |

Not covered here: NFR-PER-02 (bundle size, checked by the frontend build) and the offline part of NFR-PER-03
(the cached list on the phone; see the phone test list).

## Run

Needs Docker, JDK 21+ and free ports 35432, 38080, 38180 and 31025.

```sh
infra/loadtest/run.sh                          # 50 users, 5 minutes, about 10 minutes in all
DURATION=1m VUS=100 THINK=0 infra/loadtest/run.sh   # harder: 100 users without pauses
```

The script packages the API, starts a throwaway stack (`docker-compose.yml`: API, Postgres, Keycloak, Mailpit),
seeds `seed.sql`, calculates last month's depreciation (catching up from every purchase date, the heaviest
calculation there is), runs k6 (`assethub.js`) and removes the stack. k6 exits non-zero when a target is missed.
Results, with the API log, go to `results/<time>/` (not committed).

Each simulated user signs in through the Keycloak login page with PKCE, like the web app; the realm allows no
password grant. Users are spread over admin, IT manager, GA manager, department head and finance, so every scope
filter is exercised. Between requests a user waits 0.5–1.5 s (`THINK`, mean seconds).

## Seed data

`seed.sql` is deterministic: 5 sites with 145 locations, 25 departments, 2,000 employees (the seven dev users
among them, linked by e-mail), 12 categories with custom fields, 50,000 assets spread over five years of purchases
and all statuses, and one audit-log entry per asset. Seeded IN_USE assets have a holder but no assignment or BAST.

## Differences from production

- Everything runs on one machine, so k6, Keycloak and Postgres compete with the API for CPU. Results are on
  the pessimistic side.
- The API container is limited to 4 CPUs, as in SRS §5.6, but to 4 GB of memory instead of 8.
- Postgres keeps its data in memory (tmpfs) and uses the image defaults like `infra/docker-compose.yml`, but
  without its WAL archiving.

## Last results

18 Dec 2026, on one VM with 6 vCPU (AMD EPYC) and 11 GB RAM, everything on it; 50 users for 5 minutes,
14,074 requests, no errors.

| Target | Requirement | p95 | max |
|--------|-------------|-----|-----|
| NFR-PER-01 asset list | < 500 ms | 245 ms | 1.95 s |
| NFR-PER-03 asset by tag | < 1 s | 107 ms | 1.06 s |
| NFR-PER-04 import of 5,000 rows | < 60 s | | 6.4 s |
| NFR-PER-05 BAST PDF | < 3 s | 255 ms | 3.0 s |
| Depreciation, first month for 35,604 assets (no target) | | | 7.3 s |

Before step 9's fixes the list took 925 ms at p95 and the import about two minutes; see the commits
"perf(asset)" and "perf(importing)" for what changed.
