#!/bin/sh
# A copy of the database (state/tommytube.db: each person's library, the verified songs) somewhere else, nightly.
# On the machine that runs TommyTube, from cron:
#   30 4 * * * $HOME/tommytube/deploy/backup.sh >> $HOME/tommytube/state/backup.log 2>&1
#
# sqlite3's .backup takes a consistent copy while the server runs (plain cp or rsync of a database in use can
# give a broken one); gzip; rclone puts it at TT_BACKUP_REMOTE, the same name every night. On Google Drive the
# earlier nights stay as the file's versions for about 30 days, so there is no rotation here.
#
# Once:  sudo apt install sqlite3 rclone
#        rclone config     a remote named "gdrive", type drive, scope drive.file (rclone then sees only its own
#                          files). On a machine without a browser: ssh -L 53682:127.0.0.1:53682 <it> from one
#                          that has, and open the address rclone prints there.
# Back:  rclone copyto gdrive:tommytube-backup/tommytube.db.gz . && gunzip tommytube.db.gz, the server stopped,
#        the file into state/ (and no tommytube.db-wal / -shm beside it).
set -eu
cd "$(dirname "$0")/.."
REMOTE="${TT_BACKUP_REMOTE:-gdrive:tommytube-backup}"
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT

sqlite3 state/tommytube.db ".timeout 20000" ".backup '$tmp/tommytube.db'"
[ "$(sqlite3 "$tmp/tommytube.db" 'PRAGMA quick_check')" = ok ] || { echo "$(date -Is) backup: the copy fails quick_check, not sent"; exit 1; }
gzip "$tmp/tommytube.db"
rclone copyto "$tmp/tommytube.db.gz" "$REMOTE/tommytube.db.gz"
echo "$(date -Is) backup: $(du -h "$tmp/tommytube.db.gz" | cut -f1) to $REMOTE"
