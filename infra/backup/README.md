# Backups

PostgreSQL (AssetHub and Keycloak) and the object storage, for NFR-REL-02/03: RPO ≤ 15 minutes, RTO ≤ 4 hours.
How to run, check and restore them: [docs/runbook.md](../../docs/runbook.md), sections 4 and 5.

| File | Runs in | Does |
|------|---------|------|
| `backup-loop.sh` | the `backup` container | First backup when there is none, then `backup.sh` daily at `BACKUP_AT` |
| `backup.sh` | the `backup` container | `pg_basebackup` to `base/<time>/`, the object storage to `objects/<time>.tar.gz`, removes what is older than `BACKUP_KEEP_DAYS` (WAL too), writes `last-success` |
| `restore.sh` | the server, from `infra/` | Point-in-time restore from a base backup plus the WAL archive, optionally the object storage |

PostgreSQL itself copies every finished WAL file to `wal/` (`archive_command` in `../docker-compose.yml`), and
switches files at least every 15 minutes. `../postgres/init/02-backup-access.sh` lets the backup container connect
for replication.
