#!/usr/bin/env bash
# Restores PostgreSQL (AssetHub and Keycloak) from a base backup plus archived WAL, and optionally the object storage
# (NFR-REL-02/03). Run from the server, in infra/, with the production stack; see docs/runbook.md, Restore.
#
#   backup/restore.sh                                  latest state the WAL archive holds
#   backup/restore.sh --time "2026-12-18 09:30:00"     as it was at that time (WIB)
#   backup/restore.sh --objects                        also the object storage, from the newest daily copy
#   backup/restore.sh --base 20261218-010000           from that base backup (default: newest that fits)
#   backup/restore.sh --no-start                       leave the API, Keycloak and Caddy stopped, to check first
#
# The current database is kept first as $BACKUP_DIR/pre-restore-<time>.tar.gz. Stops the API, Keycloak and the
# backup container while it works and starts the whole stack again at the end (unless --no-start).
set -euo pipefail
cd "$(dirname "$0")/.."
compose=(docker compose ${COMPOSE_FILE:+-f "$COMPOSE_FILE"})
backup_dir=${BACKUP_DIR:-$(grep -s '^BACKUP_DIR=' .env | cut -d= -f2- || true)}
backup_dir=${backup_dir:-./backup-data}

target= base= objects=false start=true
while [ $# -gt 0 ]; do
  case $1 in
    --time) target=$2; shift 2 ;;
    --base) base=$2; shift 2 ;;
    --objects) objects=true; shift ;;
    --no-start) start=false; shift ;;
    *) echo "Unknown option $1"; exit 2 ;;
  esac
done

if [ -z "$base" ]; then
  limit=${target//[!0-9]/}           # "2026-12-18 09:30:00" → 20261218093000; stamps are 20261218-010000
  for b in $(ls -1 "$backup_dir/base" | grep -v partial | sort -r); do
    if [ -z "$limit" ] || [ "${b//-/}" \< "$limit" ]; then base=$b; break; fi
  done
fi
[ -n "$base" ] && [ -d "$backup_dir/base/$base" ] || { echo "No base backup found in $backup_dir/base"; exit 1; }

stamp=$(date +%Y%m%d-%H%M%S)
echo "Restore PostgreSQL from base backup $base, then WAL up to ${target:-the end of the archive}."
$objects && echo "Also replace the object storage with $(ls -1 "$backup_dir/objects" | tail -1)."
echo "The current database is saved to $backup_dir/pre-restore-$stamp.tar.gz first."
read -r -p "Type RESTORE to go on: " answer
[ "$answer" = RESTORE ] || { echo "Stopped."; exit 1; }

"${compose[@]}" stop api keycloak backup postgres

recovery="restore_command = 'cp /backup/wal/%f %p'
recovery_target_action = 'promote'"
[ -n "$target" ] && recovery="$recovery
recovery_target_time = '$target Asia/Jakarta'"

"${compose[@]}" run --rm --no-deps -T --entrypoint sh -e BASE="$base" -e STAMP="$stamp" -e RECOVERY="$recovery" postgres -c '
  set -eu
  data=/var/lib/postgresql/data
  [ -f "/backup/base/$BASE/base.tar.gz" ] || { echo "/backup/base/$BASE/base.tar.gz is missing"; exit 1; }
  tar -czf "/backup/pre-restore-$STAMP.tar.gz" -C "$data" .
  find "$data" -mindepth 1 -delete
  tar -xzf "/backup/base/$BASE/base.tar.gz" -C "$data"
  printf "%s\n" "$RECOVERY" >> "$data/postgresql.auto.conf"
  touch "$data/recovery.signal"
  chown -R postgres:postgres "$data"
  chmod 700 "$data"'

if $objects; then
  latest=$(ls -1 "$backup_dir/objects" | grep -v partial | tail -1)
  "${compose[@]}" stop object-storage
  "${compose[@]}" run --rm --no-deps -T --entrypoint sh -v "$(cd "$backup_dir" && pwd)/objects:/restore:ro" object-storage -c "
    set -eu; find /data -mindepth 1 -delete; tar -xzf /restore/$latest -C /data"
fi

"${compose[@]}" up -d postgres
echo "Replaying WAL…"
until "${compose[@]}" exec -T postgres psql -U assethub -d assethub -tAc "SELECT NOT pg_is_in_recovery()" 2>/dev/null | grep -q t; do
  sleep 5
done
# The recovery settings have done their job; leave postgresql.auto.conf as it was.
"${compose[@]}" exec -T postgres psql -q -U assethub -d assethub \
  -c "ALTER SYSTEM RESET restore_command" -c "ALTER SYSTEM RESET recovery_target_action" -c "ALTER SYSTEM RESET recovery_target_time" \
  -c "SELECT pg_reload_conf()" >/dev/null
"${compose[@]}" exec -T postgres psql -U assethub -d assethub -tAc \
  "SELECT 'restored; newest change: ' || coalesce(max(at)::text, 'none') FROM audit_log"

if $start; then
  "${compose[@]}" up -d
  echo "Done. Check the app, then take a fresh backup: ${compose[*]} exec backup /scripts/backup.sh"
else
  "${compose[@]}" up -d object-storage
  echo "Done. PostgreSQL and the object storage run; start the rest with: ${compose[*]} up -d"
fi
