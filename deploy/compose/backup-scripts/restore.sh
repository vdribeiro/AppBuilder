#!/usr/bin/env bash
# Replaces the database contents with a dump made by the backup service.
# Stops the server, dumps the current database into the backup folder as a safety copy, restores in one transaction
# (a failure leaves the database as it was) and starts the server again.
# Usage: restore.sh <file.dump>
set -euo pipefail
source "$(dirname "$0")/common.sh"

dump="${1:?usage: restore.sh <file.dump>}"
if [[ ! -f "$dump" ]]; then
  echo "No such file: $dump" >&2
  exit 1
fi
cd "$compose_dir"

echo "This replaces everything in the database with $(basename "$dump")."
read -r -p "Type 'restore' to continue: " answer </dev/tty
if [[ "$answer" != restore ]]; then
  echo "Cancelled."
  exit 1
fi

docker compose stop server
trap 'docker compose start server' EXIT

echo "Saving the current database as a safety copy..."
docker compose exec -T backup sh -c \
  'pg_dump --format=custom --file="/backups/$PGDATABASE-pre-restore-$(date +%Y%m%d-%H%M%S).dump"'

echo "Restoring..."
docker compose exec -T database sh -c \
  'pg_restore --clean --if-exists --no-owner --single-transaction -U "$POSTGRES_USER" -d "$POSTGRES_DB"' <"$dump"
echo "Restore finished."
