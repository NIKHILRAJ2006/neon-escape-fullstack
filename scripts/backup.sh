#!/usr/bin/env bash
# NEON ESCAPE MySQL backup (run on the server, from the project root).
# Usage:  ./scripts/backup.sh [backup-dir]     (default: ./backups)
# Cron example (daily 03:15):  15 3 * * * cd /opt/neon-escape && ./scripts/backup.sh >> backups/backup.log 2>&1
set -euo pipefail
DIR="${1:-./backups}"; mkdir -p "$DIR"
STAMP="$(date +%Y%m%d-%H%M%S)"
# Password is read inside the container from its own environment,
# so no credential appears in this script or the host process list.
docker compose -f docker-compose.prod.yml exec -T mysql \
  sh -c 'exec mysqldump -u root -p"$MYSQL_ROOT_PASSWORD" --single-transaction neon_escape' \
  | gzip > "$DIR/neon_escape-$STAMP.sql.gz"
# Keep the last 14 backups.
ls -1t "$DIR"/neon_escape-*.sql.gz | tail -n +15 | xargs -r rm --
echo "Backup written: $DIR/neon_escape-$STAMP.sql.gz"
