#!/usr/bin/env bash
# Restores a dump chosen from appbuilder-backups/ on a pen drive with restore.sh, then unmounts the drive.
# Usage: restore-from-pen.sh [partition]   (default /dev/sda1; find it with lsblk)
set -euo pipefail
source "$(dirname "$0")/common.sh"

pen_mount "${1:-/dev/sda1}"
trap pen_unmount EXIT

dump="$(choose_dump "$pen_dir/appbuilder-backups")"
"$(dirname "$0")/restore.sh" "$dump"
