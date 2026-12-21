# Helpers sourced by the backup scripts that run on the server machine.

compose_dir="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
pen_mount_point=/mnt/pen
pen_dir=""
pen_mounted_here=false

# Prints the host folder the backup service writes dumps to, read from BACKUP_DIR in .env.
backup_dir() {
  local dir
  dir="$(sed -n 's/^BACKUP_DIR=//p' "$compose_dir/.env" 2>/dev/null | tail -n 1)"
  dir="${dir%\"}"
  dir="${dir#\"}"
  dir="${dir:-./backups}"
  [[ "$dir" == /* ]] || dir="$compose_dir/${dir#./}"
  echo "$dir"
}

# Lists the dumps in a folder, newest first, asks for one and prints its path.
choose_dump() {
  local dir="$1" dumps=() line i choice
  while IFS= read -r line; do dumps+=("$line"); done < <(ls -1t "$dir"/*.dump 2>/dev/null)
  if ((${#dumps[@]} == 0)); then
    echo "No dumps in $dir" >&2
    return 1
  fi
  for i in "${!dumps[@]}"; do
    printf '%3d) %s\n' $((i + 1)) "$(basename "${dumps[$i]}")" >&2
  done
  read -r -p "Dump to restore [1 = newest]: " choice </dev/tty
  choice="${choice:-1}"
  if ! [[ "$choice" =~ ^[0-9]+$ ]] || ((choice < 1 || choice > ${#dumps[@]})); then
    echo "Invalid choice: $choice" >&2
    return 1
  fi
  echo "${dumps[$((choice - 1))]}"
}

# Mounts the pen drive partition at /mnt/pen, or reuses its mount point when it is already mounted, and sets pen_dir.
# Refuses a partition on the disk the system runs from.
pen_mount() {
  local dev="$1" root_disk dev_disk
  if [[ ! -b "$dev" ]]; then
    echo "No device $dev. Plug in the pen drive and find its partition with lsblk." >&2
    return 1
  fi
  root_disk="$(lsblk -no PKNAME "$(findmnt -no SOURCE /)" 2>/dev/null || true)"
  dev_disk="$(lsblk -no PKNAME "$dev" 2>/dev/null || true)"
  dev_disk="${dev_disk:-$(basename "$dev")}"
  if [[ -n "$root_disk" && "$dev_disk" == "$root_disk" ]]; then
    echo "$dev is on the system disk, not a pen drive." >&2
    return 1
  fi
  pen_dir="$(findmnt -rno TARGET "$dev" | head -n 1 || true)"
  if [[ -z "$pen_dir" ]]; then
    sudo mkdir -p "$pen_mount_point"
    sudo mount "$dev" "$pen_mount_point"
    pen_dir="$pen_mount_point"
    pen_mounted_here=true
  fi
  echo "Pen drive at $pen_dir"
}

# Flushes pending writes and unmounts the pen drive when pen_mount mounted it.
pen_unmount() {
  sync
  if [[ "$pen_mounted_here" == true ]]; then
    sudo umount "$pen_mount_point"
    echo "Pen drive unmounted; it is safe to remove."
  elif [[ -n "$pen_dir" ]]; then
    echo "Pen drive still mounted at $pen_dir; eject it before removing."
  fi
}
