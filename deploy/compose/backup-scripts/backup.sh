#!/bin/sh
# Entry point of the compose backup service: dumps the database into /backups on start and every BACKUP_INTERVAL_HOURS
# after, deleting dumps older than BACKUP_KEEP_DAYS. Connection settings come from the PG* variables.
while true; do
  file="/backups/$PGDATABASE-$(date +%Y%m%d-%H%M%S).dump"
  # Written under a temporary name, so an interrupted dump is never taken for a complete one.
  if pg_dump --format=custom --file="$file.partial"; then
    mv "$file.partial" "$file"
    echo "Backup written to $file"
  else
    rm -f "$file.partial"
    echo "Backup failed" >&2
  fi
  find /backups -name '*.dump' -mtime +"$BACKUP_KEEP_DAYS" -delete
  sleep $((BACKUP_INTERVAL_HOURS * 3600))
done
