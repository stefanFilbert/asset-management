# AssetHub runbook

How to deploy, update, back up, restore and watch AssetHub (NFR-MNT-05). For the code layout see
[Module_Layout.md](Module_Layout.md); for requirements, [the SRS](Asset_Management_System_SRS.md).

## 1. What runs where

One Linux server with Docker runs `infra/docker-compose.yml`:

| Service | Image | Does | Reachable |
|---------|-------|------|-----------|
| `caddy` | caddy | HTTPS (automatic certificates), serves the web app, proxies `/api` and `/auth` | ports 80, 443 |
| `api` | built from `backend/` | Spring Boot API, runs database migrations at start | inside Docker only |
| `postgres` | postgres:16-alpine | Databases `assethub` and `keycloak`; archives WAL to the backup folder | inside Docker only |
| `keycloak` | keycloak 26.8 | Sign-in; federates Entra ID | admin console on 127.0.0.1:8180 only |
| `object-storage` | versitygw | S3-compatible files (signed BAST, scan photos) | inside Docker only |
| `backup` | postgres:16-alpine | Daily base backup and object-storage copy | none |

Sizing (SRS §5.6): 4 vCPU and 8 GB RAM for up to 50,000 assets, 2,000 users and 100 concurrent users.
The disk needs room for the database (about 1 GB at 50,000 assets with history) and the uploaded files;
backups go to a second disk or a NAS.

## 2. First deployment

1. Server: a recent Linux with Docker Engine and the Compose plugin, JDK 21 and Node 24 (to build), and a DNS
   name pointing at it with ports 80 and 443 open. Mount the backup disk or NAS, e.g. at `/mnt/backup`.
2. Code: `git clone` the repository to e.g. `/opt/assethub`.
3. Settings: `cd infra && cp .env.example .env`, then fill in every value:

   | Variable | Value |
   |----------|-------|
   | `DOMAIN` | the public host name, e.g. `assethub.company.co.id` |
   | `POSTGRES_PASSWORD`, `KEYCLOAK_DB_PASSWORD`, `KEYCLOAK_ADMIN_PASSWORD`, `S3_SECRET_KEY` | long random strings (`openssl rand -base64 24`) |
   | `ENCRYPTION_KEY` | `openssl rand -base64 32`. Encrypts licence keys and secret custom fields. **Losing it loses those values; store it in the company password manager.** |
   | `SMTP_HOST`, `SMTP_PORT`, `MAIL_FROM` | the company mail relay |
   | `BACKUP_DIR` | a folder on the backup disk or NAS, e.g. `/mnt/backup/assethub` |
   | `BACKUP_AT`, `BACKUP_KEEP_DAYS` | time of the daily backup (WIB) and how many days to keep; defaults 01:00 and 7 |

   Keep a copy of `.env` in the password manager too: a restore needs it.
4. Build: `(cd ../backend && ./mvnw -B package -DskipTests)` and `(cd ../frontend && npm ci && npm run build)`.
5. Start: `docker compose up -d --build`, then `docker compose ps` until every service is healthy.
   Caddy fetches the certificate on the first request.
6. Keycloak (through an SSH tunnel: `ssh -L 8180:127.0.0.1:8180 server`, then http://localhost:8180/auth/admin,
   user `admin` and `KEYCLOAK_ADMIN_PASSWORD`), realm `assethub`:
   - Identity providers → add **Microsoft** (Entra ID) with the app registration's client id and secret, so the
     login page shows a Microsoft button. Map Entra groups to the realm roles with mappers of type
     "Advanced claim to role" (FR-AUTH-02).
   - Give the first administrator the realm role `admin`. Everyone else gets roles from their Entra groups.
     The seven roles are admin, it-asset-manager, ga-asset-manager, finance, department-head, employee, auditor.
7. In AssetHub as admin: Settings (company name, logo, tag format), then departments, locations, categories,
   employees, and the import of existing assets (Assets → Import).

## 3. Updating to a new version

```sh
cd /opt/assethub && git pull
(cd backend && ./mvnw -B package -DskipTests) && (cd frontend && npm ci && npm run build)
cd infra && docker compose exec backup /scripts/backup.sh     # a fresh backup first
docker compose up -d --build api caddy
docker compose logs -f api                                     # migrations run at start; wait for "Started"
```

Migrations only move forward. If a release fails after its migration ran, restore the backup taken just before
(§5) and redeploy the previous version (`git checkout <tag>`, rebuild, `up -d --build`).

The web app updates itself: its service worker fetches the new version and uses it from the next page load.

## 4. Backups (NFR-REL-02/03)

| What | How | When | Kept |
|------|-----|------|------|
| Both databases (AssetHub and Keycloak) | `pg_basebackup`, compressed, in `BACKUP_DIR/base/<time>/` | daily at `BACKUP_AT` | `BACKUP_KEEP_DAYS` |
| Every change since | WAL archived by PostgreSQL into `BACKUP_DIR/wal/`, at least every 15 minutes | continuously | back to the oldest base backup |
| Object storage (signed BASTs, photos) | `tar` of the volume, `BACKUP_DIR/objects/<time>.tar.gz` | daily | `BACKUP_KEEP_DAYS` |

This gives at most 15 minutes of lost changes (RPO) if the server's disk dies, as long as `BACKUP_DIR` is on
another disk. To survive losing the whole server or room, copy `BACKUP_DIR` off-site every night as well, e.g.
with `rclone sync /mnt/backup/assethub remote:assethub-backup` in the host's crontab.

Check that backups run:

```sh
cat $BACKUP_DIR/last-success                 # time of the last good run; alert when older than 26 hours
docker compose logs --tail 50 backup         # "BACKUP FAILED" on errors
ls -lt $BACKUP_DIR/wal | head                # newest WAL file at most 15 minutes old
docker compose exec backup /scripts/backup.sh   # a backup now
```

A database created before the backup container existed needs replication access once:
`docker compose exec postgres sh -c 'echo "host replication assethub samenet scram-sha-256" >> $PGDATA/pg_hba.conf'`,
then `docker compose exec postgres psql -U assethub -c "SELECT pg_reload_conf()"`.

Not in the backup: `.env` (password manager, §2) and the Caddy certificates (fetched again on their own).

## 5. Restore (RTO ≤ 4 h)

On the server, in `infra/`:

```sh
backup/restore.sh                                # the latest state the WAL archive holds
backup/restore.sh --time "2026-12-18 09:30:00"   # as it was at that time (WIB), e.g. before a bad import
backup/restore.sh --objects                      # also the files, from the newest daily copy
backup/restore.sh --no-start                     # leave the API, Keycloak and Caddy stopped, to check the data first
```

The script asks for confirmation, keeps the current database as `BACKUP_DIR/pre-restore-<time>.tar.gz`, restores
the newest fitting base backup, replays the WAL, and starts the stack again. It prints the time of the newest change
in the audit log, so you can see how far the restore got. Then check the app and take a fresh backup
(`docker compose exec backup /scripts/backup.sh`). Delete the `pre-restore-*.tar.gz` file once you are happy with the
result; the daily clean-up leaves it alone.

On a **new server** (old one lost): do §2 steps 1–4 with the saved `.env` and the same `BACKUP_DIR` (copied back
from off-site), `docker compose up -d postgres`, then `backup/restore.sh --objects`.

**Test a restore every quarter** (NFR-REL-02) on a spare machine or a copy: restore, sign in, open a few assets
and a signed BAST, and note the time it took in the table below.

| Date | Base backup | Data | Took | By |
|------|-------------|------|------|----|
| 2026-12-18 | test stack | a few probe rows and one file: back to a time between two rows, then to the latest state after a second base backup; the later row was gone and came back as expected | 29 s / 32 s | build step 9 |

The test stack's time is mostly stopping and starting containers; WAL replay grows with the changes since the base
backup, at most one day's worth.

## 6. Monitoring (SRS §5.7)

- **Health**: `docker compose ps` (every service healthy). Inside the Docker network the API answers
  `http://api:8080/actuator/health`; Caddy does not route `/actuator`.
- **Metrics**: Prometheus format at `http://api:8080/actuator/prometheus` (scrape from the Docker network).
  Alert on:

  | Alert | Expression |
  |-------|------------|
  | A scheduled job failed | `increase(tasks_scheduled_execution_seconds_count{outcome="ERROR"}[1d]) > 0` |
  | E-mails not sent | `increase(assethub_notifications_failed_total[1h]) > 0` |
  | API errors | `sum(rate(http_server_requests_seconds_count{status=~"5.."}[5m])) > 0.1` |
  | Slow asset list (NFR-PER-01) | `histogram_quantile(0.95, sum by (le) (rate(http_server_requests_seconds_bucket{uri="/api/v1/assets"}[5m]))) > 0.5` |
  | Backup too old | `$BACKUP_DIR/last-success` older than 26 hours (host cron or the monitoring agent) |

- **Logs**: `docker compose logs api` prints one JSON object per line (ECS format). Every API response carries
  an `X-Request-Id` header, and every log line of that request has the same `request.id`: ask users for it
  with the time when they report an error (the browser's network tab shows the id).

## 7. Routine work

| When | What | Who |
|------|------|-----|
| 1st of the month, 02:00 | Depreciation job calculates last month (FR-DPR-02). If it logged "not due" or failed, calculate it on the Depreciation page. | automatic; Finance checks |
| After Finance has checked | Close the month on the Depreciation page; closed months cannot change | Finance |
| New employee / leaver | Comes from Entra ID at first sign-in; add or end the employee under Organisation → Employees | HR / admin |
| Someone needs another role | Add the Entra group, or the realm role in Keycloak | admin |
| Quarterly | Restore test (§5); `docker image prune` | admin |

## 8. Troubleshooting

| Symptom | Look at |
|---------|---------|
| Nobody can sign in | `docker compose logs keycloak`; is Entra ID reachable; is the server clock right (`timedatectl`) |
| Signed in, but every page says "no access" | The user has no AssetHub role: Keycloak → Users → Role mapping, or the Entra group mapping |
| API answers 401 to everything | `OIDC_ISSUER_URI` must be `https://<DOMAIN>/auth/realms/assethub` exactly; check `DOMAIN` in `.env` |
| BAST e-mails not arriving | `assethub_notifications_failed_total`, `docker compose logs api | grep "not sent"`; resend from Assignments |
| Opname scans "waiting to sync" on a phone | The phone must reach the server; ask the auditor to open the app online and press Sync now. Scans stay on the phone until the server confirms them. |
| Disk full | `du -sh /var/lib/docker/volumes/*`; `docker image prune`; the WAL archive grows when base backups fail |
| A user reports an error | Ask for the time and the `X-Request-Id`; `docker compose logs api | grep <id>` |

## 9. Performance

Load test with 50,000 assets: `infra/loadtest/run.sh` ([README](../infra/loadtest/README.md), with the last
results: every NFR-PER target met, asset list 245 ms at p95 for 50 users). Run it before releases that touch the
asset register, import or depreciation.
