#!/bin/sh
# Runs once, on first start with an empty data volume: lets the backup container take base backups
# (pg_basebackup uses a replication connection). For a database created before this script existed, add the same
# line to pg_hba.conf by hand and reload (docs/runbook.md, Backups).
set -e
echo "host replication ${POSTGRES_USER} samenet scram-sha-256" >> "$PGDATA/pg_hba.conf"
