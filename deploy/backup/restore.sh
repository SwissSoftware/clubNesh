#!/bin/sh
# Restores a backup written by backup.sh (task 10.2). Stop the backend first (see docs/operations.md):
#   docker compose stop backend
#   docker compose exec backup /scripts/restore.sh <stamp>    # e.g. 2027-01-15_0330
#   docker compose start backend
# Fetches the file from $CLUBNESH_BACKUP_REMOTE if it is not on the server. Replaces the whole database; the restore
# runs in one transaction and leaves the database unchanged on an error. The roles must exist (initdb/01-roles.sh).
set -eu

stamp=${1:?usage: restore.sh <stamp>, e.g. 2027-01-15_0330 (see ls /backups)}
dump="/backups/clubnesh-$stamp.dump"
if [ ! -f "$dump" ] && [ -n "${CLUBNESH_BACKUP_REMOTE:-}" ]; then
	rclone copy "$CLUBNESH_BACKUP_REMOTE" /backups --include "clubnesh-$stamp.dump"
fi
[ -f "$dump" ] || { echo "missing $dump" >&2; exit 1; }

pg_restore --clean --if-exists --exit-on-error --single-transaction --dbname="$PGDATABASE" "$dump"
echo "restored clubnesh-$stamp"
