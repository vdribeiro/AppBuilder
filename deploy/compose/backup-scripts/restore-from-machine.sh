#!/usr/bin/env bash
# Runs on the backup machine: sends a dump chosen from LOCAL_DIR to the server and restores it there with restore.sh.
# Uses the same settings as pull-backups.sh.
set -euo pipefail

# Settings from backup-machine.env next to this script, when present; unset ones take the defaults below.
settings="$(dirname "$0")/backup-machine.env"
if [[ -f "$settings" ]]; then source "$settings"; fi

BACKUP_SSH_HOST="${BACKUP_SSH_HOST:-pi@raspberrypi.local}"
# Relative paths start at the SSH user's home folder.
SERVER_COMPOSE_DIR="${SERVER_COMPOSE_DIR:-AppBuilder/deploy/compose}"
LOCAL_DIR="${LOCAL_DIR:-$HOME/appbuilder-backups}"

dumps=()
while IFS= read -r line; do dumps+=("$line"); done < <(ls -1t "$LOCAL_DIR"/*.dump 2>/dev/null)
if ((${#dumps[@]} == 0)); then
  echo "No dumps in $LOCAL_DIR" >&2
  exit 1
fi
for i in "${!dumps[@]}"; do
  printf '%3d) %s\n' $((i + 1)) "$(basename "${dumps[$i]}")"
done
read -r -p "Dump to restore [1 = newest]: " choice
choice="${choice:-1}"
if ! [[ "$choice" =~ ^[0-9]+$ ]] || ((choice < 1 || choice > ${#dumps[@]})); then
  echo "Invalid choice: $choice" >&2
  exit 1
fi
dump="${dumps[$((choice - 1))]}"

remote="/tmp/$(basename "$dump")"
scp "$dump" "$BACKUP_SSH_HOST:$remote"
ssh -t "$BACKUP_SSH_HOST" "$SERVER_COMPOSE_DIR/backup-scripts/restore.sh '$remote'; status=\$?; rm -f '$remote'; exit \$status"
