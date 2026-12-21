#!/usr/bin/env bash
# Copies the database dumps to appbuilder-backups/ on a pen drive, checks the copies and unmounts the drive.
# Dumps already on the drive are kept, so it holds older dumps than the server does.
# Usage: backup-to-pen.sh [partition]   (default /dev/sda1; find it with lsblk)
set -euo pipefail
source "$(dirname "$0")/common.sh"

src="$(backup_dir)"
if ! ls "$src"/*.dump >/dev/null 2>&1; then
  echo "No dumps in $src" >&2
  exit 1
fi

pen_mount "${1:-/dev/sda1}"
trap pen_unmount EXIT

dest="$pen_dir/appbuilder-backups"
sudo mkdir -p "$dest"
sudo rsync -rt --modify-window=2 --include='*.dump' --exclude='*' "$src/" "$dest/"
sync

count=0
for file in "$src"/*.dump; do
  if ! sudo cmp -s "$file" "$dest/$(basename "$file")"; then
    echo "Copy differs from the original: $(basename "$file")" >&2
    exit 1
  fi
  count=$((count + 1))
done
echo "$count dumps checked on the pen drive."
