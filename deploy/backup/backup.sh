#!/bin/sh
# Backs up the database (task 10.1). Runs in the backup container:
#   backup.sh           one backup now
#   backup.sh --daily   one backup every day at $CLUBNESH_BACKUP_TIME (local time), forever
# Writes /backups/clubnesh-<stamp>.dump (pg_dump custom format; logos are in the database) and copies it to
# $CLUBNESH_BACKUP_REMOTE when set. Backups older than $CLUBNESH_BACKUP_KEEP_DAYS days are deleted locally and remotely.
set -eu

keep=${CLUBNESH_BACKUP_KEEP_DAYS:-14}

backup_once() {
	stamp=$(date +%Y-%m-%d_%H%M)
	name="clubnesh-$stamp.dump"
	# A temporary name first, so a half-written file never looks like a backup.
	pg_dump --format=custom --file="/backups/.$name.tmp" || return 1
	mv "/backups/.$name.tmp" "/backups/$name" || return 1
	find /backups -maxdepth 1 -name 'clubnesh-*.dump' -mtime "+$keep" -delete
	if [ -n "${CLUBNESH_BACKUP_REMOTE:-}" ]; then
		rclone copy "/backups/$name" "$CLUBNESH_BACKUP_REMOTE" || return 1
		rclone delete "$CLUBNESH_BACKUP_REMOTE" --include 'clubnesh-*.dump' --min-age "${keep}d" || return 1
	fi
	echo "$(date -Iseconds) backup $name written${CLUBNESH_BACKUP_REMOTE:+ and copied to $CLUBNESH_BACKUP_REMOTE}"
}

if [ "${1:-}" != "--daily" ]; then
	backup_once
	exit $?
fi

[ -n "${CLUBNESH_BACKUP_REMOTE:-}" ] || echo "WARNING: CLUBNESH_BACKUP_REMOTE is empty, backups stay on this server only" >&2
while true; do
	now=$(date +%s)
	next=$(date -d "$CLUBNESH_BACKUP_TIME" +%s)
	[ "$next" -gt "$now" ] || next=$((next + 86400))
	echo "$(date -Iseconds) next backup at $(date -d "@$next" '+%Y-%m-%d %H:%M')"
	sleep $((next - now))
	backup_once || echo "$(date -Iseconds) BACKUP FAILED" >&2
done
