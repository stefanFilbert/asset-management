#!/bin/sh
# Entry point of the backup container: a backup every day at $BACKUP_AT (Asia/Jakarta), and one at start when there
# is none yet. A failed run is logged and retried the next day; /backup/last-success shows the last good one.
set -u
mkdir -p /backup/base /backup/objects /backup/wal
chown 70:70 /backup/wal   # PostgreSQL (uid 70 in the alpine image) writes the WAL archive
[ -s /backup/last-success ] || /scripts/backup.sh || echo "$(date -Iseconds) BACKUP FAILED"
while true; do
  now=$(date +%s)
  next=$(date -d "$(date +%Y-%m-%d) ${BACKUP_AT:-01:00}" +%s)
  [ "$next" -gt "$now" ] || next=$((next + 86400))
  sleep $((next - now))
  /scripts/backup.sh || echo "$(date -Iseconds) BACKUP FAILED"
done
