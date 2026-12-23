#!/usr/bin/env bash
# FracturedSMP Automated Off-Server Backup Script (Run every 6h via cron)
# Backs up world folders + MySQL database, uploads via rclone, keeps last 6 snapshots!
#
# Cron example (crontab -e):
#   0 */6 * * * /home/container/backup-offserver.sh >> /home/container/backup.log 2>&1

set -euo pipefail

SERVER_DIR="/home/container"
BACKUP_TMP="/tmp/fractured-backups"
RCLONE_REMOTE="gdrive:FracturedSMP-Backups"  # Configure once via: rclone config
KEEP_SNAPSHOTS=6

# MySQL Credentials (leave MYSQL_DB blank if using SQLite)
MYSQL_HOST="127.0.0.1"
MYSQL_PORT="3306"
MYSQL_USER="fractured"
MYSQL_PASS="CHANGE_ME"
MYSQL_DB="fracturedsmp"

STAMP=$(date +"%Y%m%d-%H%M%S")
ARCHIVE="fractured-full-${STAMP}.tar.gz"
mkdir -p "${BACKUP_TMP}"

# 1. Dump MySQL if configured
if [[ -n "${MYSQL_DB}" ]]; then
  mysqldump -h "${MYSQL_HOST}" -P "${MYSQL_PORT}" -u "${MYSQL_USER}" -p"${MYSQL_PASS}" \
    --single-transaction --quick "${MYSQL_DB}" > "${BACKUP_TMP}/mysql-${STAMP}.sql"
fi

# 2. Archive Worlds + Plugin Configs/SQLite + MySQL Dump
tar -czf "${BACKUP_TMP}/${ARCHIVE}" \
  -C "${SERVER_DIR}" world world_nether world_the_end plugins/FracturedSMP \
  $( [[ -f "${BACKUP_TMP}/mysql-${STAMP}.sql" ]] && echo "-C ${BACKUP_TMP} mysql-${STAMP}.sql" )

rm -f "${BACKUP_TMP}/mysql-${STAMP}.sql"

# 3. Upload Off-Server via rclone (Google Drive / S3 / Backblaze B2)
if command -v rclone >/dev/null 2>&1; then
  rclone copy "${BACKUP_TMP}/${ARCHIVE}" "${RCLONE_REMOTE}"
fi

# 4. Keep only the last 6 local snapshots
ls -1t "${BACKUP_TMP}"/fractured-full-*.tar.gz | tail -n +$((KEEP_SNAPSHOTS + 1)) | xargs -r rm -f
echo "[${STAMP}] Backup complete: ${ARCHIVE}"
