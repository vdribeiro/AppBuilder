#!/usr/bin/env bash
# Runs on the backup machine: copies new dumps from the server over SSH and deletes local dumps older than KEEP_DAYS.
# Fails when no local dump is newer than two days, which means the server stopped making them.
# Needs key-based SSH login to BACKUP_SSH_HOST (ssh-copy-id). Settings come from backup-machine.env
# (see backup-machine.env.example), the environment or the defaults below.
# Cron, every day at 04:00:
#   0 4 * * * /path/to/pull-backups.sh >> "$HOME/appbuilder-pull.log" 2>&1
set -euo pipefail

# Settings from backup-machine.env next to this script, when present; unset ones take the defaults below.
settings="$(dirname "$0")/backup-machine.env"
if [[ -f "$settings" ]]; then source "$settings"; fi

BACKUP_SSH_HOST="${BACKUP_SSH_HOST:-pi@raspberrypi.local}"
# Relative paths start at the SSH user's home folder.
SERVER_BACKUP_DIR="${SERVER_BACKUP_DIR:-AppBuilder/deploy/compose/backups}"
LOCAL_DIR="${LOCAL_DIR:-$HOME/appbuilder-backups}"
KEEP_DAYS="${KEEP_DAYS:-30}"

mkdir -p "$LOCAL_DIR"
echo "$(date '+%F %T') pulling dumps from $BACKUP_SSH_HOST"
rsync -rt --include='*.dump' --exclude='*' -e 'ssh -o BatchMode=yes' "$BACKUP_SSH_HOST:$SERVER_BACKUP_DIR/" "$LOCAL_DIR/"
find "$LOCAL_DIR" -name '*.dump' -mtime +"$KEEP_DAYS" -delete

if [[ -z "$(find "$LOCAL_DIR" -name '*.dump' -mtime -2)" ]]; then
  echo "WARNING: no dump newer than 2 days in $LOCAL_DIR" >&2
  exit 1
fi
echo "$(date '+%F %T') done, $(ls -1 "$LOCAL_DIR"/*.dump | wc -l | tr -d ' ') dumps kept"
