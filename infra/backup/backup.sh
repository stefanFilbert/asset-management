#!/bin/sh
# One backup run (NFR-REL-02/03): a compressed base backup of the whole PostgreSQL cluster (AssetHub and Keycloak),
# a copy of the object storage, then old backups pruned. WAL is archived by PostgreSQL itself into /backup/wal.
# Run by backup-loop.sh every day; run by hand with: docker compose exec backup /scripts/backup.sh
set -eu
keep=${KEEP_DAYS:-7}
stamp=$(date +%Y%m%d-%H%M%S)
mkdir -p /backup/base /backup/objects /backup/wal

echo "$(date -Iseconds) base backup $stamp"
pg_basebackup -D "/backup/base/$stamp.partial" -Ft -z -X none -c fast -l "assethub $stamp"
mv "/backup/base/$stamp.partial" "/backup/base/$stamp"

echo "$(date -Iseconds) object storage"
tar -czf "/backup/objects/$stamp.tar.gz.partial" -C /objects .
mv "/backup/objects/$stamp.tar.gz.partial" "/backup/objects/$stamp.tar.gz"

# Keep the newest $keep of each, and the WAL needed from the oldest kept base backup on.
ls -1d /backup/base/*/ | grep -v partial | head -n "-$keep" | xargs -r rm -rf
ls -1 /backup/objects/*.tar.gz | head -n "-$keep" | xargs -r rm -f
rm -rf /backup/base/*.partial /backup/objects/*.partial
oldest=$(ls -1 /backup/base | head -1)
label=$(grep -l "LABEL: assethub $oldest" /backup/wal/*.backup 2>/dev/null | head -1 || true)
if [ -n "$label" ]; then
  pg_archivecleanup /backup/wal "$(basename "$label")"
fi

date -Iseconds > /backup/last-success
echo "$(date -Iseconds) done: $(du -sh /backup | cut -f1) in /backup"
