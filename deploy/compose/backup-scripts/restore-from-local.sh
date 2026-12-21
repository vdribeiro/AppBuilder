#!/usr/bin/env bash
# Restores a dump chosen from the server's own backup folder (BACKUP_DIR) with restore.sh.
# Usage: restore-from-local.sh
set -euo pipefail
source "$(dirname "$0")/common.sh"

dump="$(choose_dump "$(backup_dir)")"
"$(dirname "$0")/restore.sh" "$dump"
