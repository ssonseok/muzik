#!/bin/bash
# DB 백업: 매일 덤프해서 ~/backups 에 압축 저장하고, 14일 지난 것은 지운다.
# 실행 위치와 상관없이 동작한다 (cron 에서 호출).
set -euo pipefail

cd "$(dirname "$0")/.."
BACKUP_DIR="${BACKUP_DIR:-$HOME/backups}"
mkdir -p "$BACKUP_DIR"

FILE="$BACKUP_DIR/muzik-$(date +%F-%H%M).sql.gz"

# 어디서든 실패하면 쓰다 만 파일을 남기지 않고 오류를 알린다
trap 'rc=$?; if [ $rc -ne 0 ]; then rm -f "$FILE"; echo "백업 실패 (코드 $rc)" >&2; fi' EXIT

docker compose exec -T db sh -c 'mysqldump -uroot -p"$MYSQL_ROOT_PASSWORD" --single-transaction --routines --no-tablespaces muzik' | gzip > "$FILE"

# 덤프가 비정상적으로 작으면 실패로 본다
if [ "$(stat -c %s "$FILE")" -lt 1000 ]; then
    echo "백업 파일이 비정상적으로 작습니다: $FILE" >&2
    exit 1
fi

find "$BACKUP_DIR" -name 'muzik-*.sql.gz' -mtime +14 -delete
echo "백업 완료: $FILE ($(du -h "$FILE" | cut -f1))"
